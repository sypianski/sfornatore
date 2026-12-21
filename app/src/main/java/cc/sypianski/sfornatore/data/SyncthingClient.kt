package cc.sypianski.sfornatore.data

import cc.sypianski.sfornatore.R
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Stan synchronizacji folderu z APK-ami, widziany z REST API Syncthinga. */
sealed interface SyncStatus {
    /** Jeszcze nie pytaliśmy. */
    data object Checking : SyncStatus

    /** Brak odpowiedzi z GUI Syncthinga — nie działa (albo zły adres). */
    data object NotRunning : SyncStatus

    /** Odpowiada, ale stanu folderu nie znamy (brak klucza API albo nie ma folderu pod naszą ścieżką). */
    data class Alive(val hint: UiText) : SyncStatus

    /** Wszystko pobrane; [peersOnline] z [peersTotal] urządzeń folderu jest połączonych. */
    data class Idle(val peersOnline: Int, val peersTotal: Int) : SyncStatus

    /** Skanuje albo pobiera. */
    data class Syncing(val detail: UiText) : SyncStatus

    /** Działa, ale coś jest nie tak (brak peerów, błąd folderu, wstrzymany, pliki do pobrania bez ruchu). */
    data class Problem(val text: UiText) : SyncStatus
}

/**
 * Odpytuje REST API Syncthinga (domyślnie localhost:8384 — Syncthing-Fork na tym samym urządzeniu).
 * `/rest/noauth/health` nie wymaga klucza, więc „działa / nie działa" znamy zawsze;
 * folder i urządzenia — dopiero z kluczem API.
 *
 * Bezpieczeństwo klucza: inna aplikacja na urządzeniu może zająć port 8384, gdy Syncthing stoi.
 * Dlatego GUI na loopbacku przez https przypinamy po odcisku certyfikatu (przy pierwszym użyciu),
 * zdalne hosty walidujemy normalnie (CA + nazwa hosta), a klucza nie wysyłamy po http,
 * chyba że user sam wpisał adres z `http://`.
 */
class SyncthingClient {

    @Volatile private var lastBase: String? = null

    /**
     * [pinned] to zapamiętany odcisk SHA-256 certyfikatu GUI (pusty = jeszcze nie ufamy żadnemu);
     * [onPin] dostaje odcisk przy pierwszym użyciu, do zapisania w ustawieniach.
     */
    suspend fun check(
        urlSetting: String,
        apiKey: String,
        folderPath: String,
        pinned: String,
        onPin: (String) -> Unit,
    ): SyncStatus =
        withContext(Dispatchers.IO) {
            val pins = PinSession(pinned, onPin)
            val base = try {
                findBase(urlSetting, pins)
            } catch (_: PinChanged) {
                return@withContext SyncStatus.Problem(UiText.res(R.string.sync_cert_changed))
            } ?: return@withContext SyncStatus.NotRunning
            if (apiKey.isBlank()) {
                return@withContext SyncStatus.Alive(UiText.res(R.string.sync_enter_api_key))
            }
            try {
                folderStatus(base, apiKey, folderPath, pins)
            } catch (_: PinChanged) {
                SyncStatus.Problem(UiText.res(R.string.sync_cert_changed_key_not_sent))
            } catch (e: HttpException) {
                if (e.code == 401 || e.code == 403) SyncStatus.Problem(UiText.res(R.string.sync_key_rejected))
                else SyncStatus.Problem(UiText.res(R.string.sync_http_code, e.code))
            } catch (_: IOException) {
                SyncStatus.NotRunning
            } catch (_: org.json.JSONException) {
                SyncStatus.Alive(UiText.res(R.string.sync_unexpected_response))
            }
        }

    private fun findBase(urlSetting: String, pins: PinSession): String? {
        val candidates = baseCandidates(urlSetting)
        val ordered = lastBase?.takeIf { it in candidates }?.let { listOf(it) + (candidates - it) } ?: candidates
        for (base in ordered) {
            val alive = try {
                get(base, "/rest/noauth/health", "", pins)
                true
            } catch (e: PinChanged) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (alive) {
                lastBase = base
                return base
            }
        }
        return null
    }

    private fun folderStatus(base: String, key: String, folderPath: String, pins: PinSession): SyncStatus {
        val folders = JSONArray(get(base, "/rest/config/folders", key, pins))
        val folder = matchFolder(folders, folderPath)
            ?: return SyncStatus.Alive(UiText.res(R.string.sync_no_folder, folderPath))

        if (folder.optBoolean("paused")) return SyncStatus.Problem(UiText.res(R.string.sync_folder_paused))

        val id = folder.getString("id")
        val st = JSONObject(get(base, "/rest/db/status?folder=" + URLEncoder.encode(id, "UTF-8"), key, pins))
        val state = st.optString("state")
        val error = st.optString("error")
        if (state == "error" || error.isNotEmpty()) {
            return SyncStatus.Problem(if (error.isEmpty()) UiText.res(R.string.sync_folder_error) else UiText.Raw(error))
        }

        val connections = JSONObject(get(base, "/rest/system/connections", key, pins)).optJSONObject("connections")
        val peers = folder.optJSONArray("devices")
            ?.let { arr -> (0 until arr.length()).map { arr.getJSONObject(it).optString("deviceID") } }
            .orEmpty()
            .filter { connections?.has(it) == true } // własnego urządzenia nie ma wśród połączeń
        val online = peers.count { connections?.optJSONObject(it)?.optBoolean("connected") == true }
        if (peers.isNotEmpty() && online == 0) {
            return SyncStatus.Problem(UiText.res(R.string.sync_no_peers, peers.size))
        }

        val needBytes = st.optLong("needBytes")
        val needFiles = st.optLong("needFiles")
        val globalBytes = st.optLong("globalBytes")
        return when {
            state == "syncing" || state == "sync-preparing" || state == "sync-waiting" -> {
                val percent = if (globalBytes > 0) ((globalBytes - needBytes) * 100 / globalBytes).toInt() else 0
                SyncStatus.Syncing(UiText.plural(R.plurals.sync_downloading, needFiles.coerceIn(0, Int.MAX_VALUE.toLong()).toInt(), percent))
            }
            state == "scanning" || state == "scan-waiting" || state == "cleaning" || state == "clean-waiting" ->
                SyncStatus.Syncing(UiText.res(R.string.sync_scanning))
            needFiles > 0 ->
                SyncStatus.Problem(UiText.res(R.string.sync_need_files, needFiles))
            else -> SyncStatus.Idle(online, peers.size)
        }
    }

    /** Folder Syncthinga, którego ścieżka jest naszą ścieżką albo jej przodkiem; najdłuższe dopasowanie wygrywa. */
    private fun matchFolder(folders: JSONArray, folderPath: String): JSONObject? {
        val target = normalize(folderPath)
        return (0 until folders.length())
            .map { folders.getJSONObject(it) }
            .filter { f -> normalize(f.optString("path")).let { it.isNotEmpty() && (target == it || target.startsWith("$it/")) } }
            .maxByOrNull { normalize(it.optString("path")).length }
    }

    /**
     * TASK-20: dopisuje ([ignored] = true) albo zdejmuje wzorzec `/<podfolder>` z ignorowanych folderu Syncthinga
     * (`/rest/db/ignores`, czyli .stignore tego urządzenia; inne urządzenia nie widzą zmiany). Już pobrane pliki zostają.
     * Zwraca `null` przy powodzeniu, inaczej opis błędu (zaczyna się małą literą: wstawia się go po „Syncthing: ”).
     */
    suspend fun setFolderIgnored(
        urlSetting: String,
        apiKey: String,
        folderPath: String,
        appFolder: String,
        ignored: Boolean,
        pinned: String,
        onPin: (String) -> Unit,
    ): UiText? =
        withContext(Dispatchers.IO) {
            if (apiKey.isBlank()) return@withContext UiText.res(R.string.sync_err_no_key)
            val pins = PinSession(pinned, onPin)
            try {
                val base = findBase(urlSetting, pins) ?: return@withContext UiText.res(R.string.sync_err_not_responding)
                val folder = matchFolder(JSONArray(get(base, "/rest/config/folders", apiKey, pins)), folderPath)
                    ?: return@withContext UiText.res(R.string.sync_err_no_folder, folderPath)
                val id = URLEncoder.encode(folder.getString("id"), "UTF-8")
                val rel = normalize(folderPath).removePrefix(normalize(folder.optString("path"))).trim('/')
                // Wzorzec ma trafiać dokładnie w jeden folder: nazw ze znakami specjalnymi Syncthinga (glob, znaki sterujące) nie dopisujemy.
                if (listOf(rel, appFolder).any { UNSAFE_PATTERN_CHARS.containsMatchIn(it) }) {
                    return@withContext UiText.res(R.string.sync_err_special_chars)
                }
                val pattern = "/" + listOf(rel, appFolder).filter { it.isNotEmpty() }.joinToString("/")
                val current = JSONObject(get(base, "/rest/db/ignores?folder=$id", apiKey, pins))
                    .optJSONArray("ignore")
                    ?.let { arr -> (0 until arr.length()).map { arr.getString(it) } }
                    .orEmpty()
                val next = if (ignored) {
                    if (pattern in current) current else listOf(pattern) + current
                } else {
                    current - pattern
                }
                if (next != current) {
                    get(
                        base, "/rest/db/ignores?folder=$id", apiKey, pins,
                        method = "POST", body = JSONObject().put("ignore", JSONArray(next)).toString(),
                    )
                }
                null
            } catch (_: PinChanged) {
                UiText.res(R.string.sync_err_cert_changed)
            } catch (e: HttpException) {
                if (e.code == 401 || e.code == 403) UiText.res(R.string.sync_err_key_rejected) else UiText.res(R.string.sync_err_code, e.code)
            } catch (_: IOException) {
                UiText.res(R.string.sync_err_not_responding)
            } catch (_: org.json.JSONException) {
                UiText.res(R.string.sync_err_unexpected)
            }
        }

    private class HttpException(val code: Int) : IOException("HTTP $code")

    /** Certyfikat GUI różni się od przypiętego — przerywamy, zanim klucz API opuści aplikację. */
    private class PinMismatch : CertificateException("Certificate fingerprint differs from the pinned one")

    private class PinChanged : RuntimeException()

    /** Przypięcie przy pierwszym użyciu (TOFU) w obrębie jednego sprawdzenia: kolejne żądania muszą trafić na ten sam certyfikat. */
    private class PinSession(private var pin: String, private val onPin: (String) -> Unit) : X509TrustManager {
        val socketFactory: SSLSocketFactory by lazy {
            SSLContext.getInstance("TLS").apply { init(null, arrayOf(this@PinSession), SecureRandom()) }.socketFactory
        }

        @Synchronized
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            val fp = MessageDigest.getInstance("SHA-256").digest(chain[0].encoded)
                .joinToString("") { "%02x".format(it) }
            if (pin.isEmpty()) {
                pin = fp
                onPin(fp)
            } else if (!pin.equals(fp, ignoreCase = true)) {
                throw PinMismatch()
            }
        }

        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private fun get(
        base: String,
        path: String,
        apiKey: String,
        pins: PinSession,
        method: String = "GET",
        body: String? = null,
    ): String {
        val conn = URL(base + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
            }
            conn.connectTimeout = 2500
            conn.readTimeout = 4000
            if (apiKey.isNotEmpty()) conn.setRequestProperty("X-API-Key", apiKey)
            if (conn is HttpsURLConnection && isLoopback(conn.url.host)) {
                // GUI Syncthinga na tym samym urządzeniu ma certyfikat samopodpisany: zamiast łańcucha CA
                // sprawdzamy przypięty odcisk. Zdalne hosty zostają przy domyślnej walidacji platformy.
                conn.sslSocketFactory = pins.socketFactory
                conn.hostnameVerifier = HostnameVerifier { _, _ -> true }
            }
            val code = try {
                if (body != null) conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                conn.responseCode
            } catch (e: SSLException) {
                if (generateSequence<Throwable>(e) { it.cause }.any { it is PinMismatch }) throw PinChanged()
                throw e
            }
            if (code != HttpURLConnection.HTTP_OK) throw HttpException(code)
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        /** Metaznaki globów .stignore (`\\ * ? [ ] { }`) i znaki sterujące. */
        private val UNSAFE_PATTERN_CHARS = Regex("[\\\\*?\\[\\]{}\\u0000-\\u001f]")

        /**
         * Bez schematu tylko https (GUI Syncthing-Fork ma TLS): klucza API nie wysyłamy po http,
         * chyba że user sam wpisał `http://`.
         */
        fun baseCandidates(urlSetting: String): List<String> {
            val u = urlSetting.trim().trimEnd('/').ifEmpty { Settings.DEFAULT_SYNCTHING_URL }
            return if (u.startsWith("http://") || u.startsWith("https://")) listOf(u) else listOf("https://$u")
        }

        fun isLoopback(host: String): Boolean =
            host == "localhost" || host.startsWith("127.") || host == "[::1]" || host == "::1"

        private fun normalize(path: String) = path.trim().trimEnd('/')
    }
}
