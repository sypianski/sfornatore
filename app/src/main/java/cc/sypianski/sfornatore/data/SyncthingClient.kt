package cc.sypianski.sfornatore.data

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
    data class Alive(val hint: String) : SyncStatus

    /** Wszystko pobrane; [peersOnline] z [peersTotal] urządzeń folderu jest połączonych. */
    data class Idle(val peersOnline: Int, val peersTotal: Int) : SyncStatus

    /** Skanuje albo pobiera. */
    data class Syncing(val detail: String) : SyncStatus

    /** Działa, ale coś jest nie tak (brak peerów, błąd folderu, wstrzymany, pliki do pobrania bez ruchu). */
    data class Problem(val text: String) : SyncStatus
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
                return@withContext SyncStatus.Problem(
                    "Certyfikat GUI Syncthinga się zmienił. Jeśli to Twój Syncthing, w ustawieniach wybierz „Zaufaj certyfikatowi od nowa\".",
                )
            } ?: return@withContext SyncStatus.NotRunning
            if (apiKey.isBlank()) {
                return@withContext SyncStatus.Alive("Podaj klucz API w ustawieniach, żeby widzieć stan folderu.")
            }
            try {
                folderStatus(base, apiKey, folderPath, pins)
            } catch (_: PinChanged) {
                SyncStatus.Problem("Certyfikat GUI Syncthinga się zmienił — klucza API nie wysłano.")
            } catch (e: HttpException) {
                if (e.code == 401 || e.code == 403) SyncStatus.Problem("Syncthing odrzucił klucz API.")
                else SyncStatus.Problem("Syncthing odpowiedział kodem ${e.code}.")
            } catch (_: IOException) {
                SyncStatus.NotRunning
            } catch (_: org.json.JSONException) {
                SyncStatus.Alive("Nieoczekiwana odpowiedź Syncthinga.")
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
        val target = normalize(folderPath)
        // Folder Syncthinga, którego ścieżka jest naszą ścieżką albo jej przodkiem; najdłuższe dopasowanie wygrywa.
        val folder = (0 until folders.length())
            .map { folders.getJSONObject(it) }
            .filter { f -> normalize(f.optString("path")).let { it.isNotEmpty() && (target == it || target.startsWith("$it/")) } }
            .maxByOrNull { normalize(it.optString("path")).length }
            ?: return SyncStatus.Alive("Syncthing nie ma folderu dla $folderPath.")

        if (folder.optBoolean("paused")) return SyncStatus.Problem("Folder jest wstrzymany w Syncthingu.")

        val id = folder.getString("id")
        val st = JSONObject(get(base, "/rest/db/status?folder=" + URLEncoder.encode(id, "UTF-8"), key, pins))
        val state = st.optString("state")
        val error = st.optString("error")
        if (state == "error" || error.isNotEmpty()) {
            return SyncStatus.Problem(error.ifEmpty { "Folder zgłasza błąd." })
        }

        val connections = JSONObject(get(base, "/rest/system/connections", key, pins)).optJSONObject("connections")
        val peers = folder.optJSONArray("devices")
            ?.let { arr -> (0 until arr.length()).map { arr.getJSONObject(it).optString("deviceID") } }
            .orEmpty()
            .filter { connections?.has(it) == true } // własnego urządzenia nie ma wśród połączeń
        val online = peers.count { connections?.optJSONObject(it)?.optBoolean("connected") == true }
        if (peers.isNotEmpty() && online == 0) {
            return SyncStatus.Problem("Brak połączenia z innymi urządzeniami (0 z ${peers.size}).")
        }

        val needBytes = st.optLong("needBytes")
        val needFiles = st.optLong("needFiles")
        val globalBytes = st.optLong("globalBytes")
        return when {
            state == "syncing" || state == "sync-preparing" || state == "sync-waiting" -> {
                val percent = if (globalBytes > 0) ((globalBytes - needBytes) * 100 / globalBytes).toInt() else 0
                SyncStatus.Syncing("Pobiera: $percent% (zostało $needFiles plik.)")
            }
            state == "scanning" || state == "scan-waiting" || state == "cleaning" || state == "clean-waiting" ->
                SyncStatus.Syncing("Skanuje folder.")
            needFiles > 0 ->
                SyncStatus.Problem("Niezsynchronizowane pliki: $needFiles, a Syncthing nic nie pobiera.")
            else -> SyncStatus.Idle(online, peers.size)
        }
    }

    private class HttpException(val code: Int) : IOException("HTTP $code")

    /** Certyfikat GUI różni się od przypiętego — przerywamy, zanim klucz API opuści aplikację. */
    private class PinMismatch : CertificateException("Odcisk certyfikatu inny niż przypięty")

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

    private fun get(base: String, path: String, apiKey: String, pins: PinSession): String {
        val conn = URL(base + path).openConnection() as HttpURLConnection
        try {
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
