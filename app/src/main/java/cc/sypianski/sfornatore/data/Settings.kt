package cc.sypianski.sfornatore.data

import android.content.Context
import android.os.Environment
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("sfornatore")

enum class ThemeMode { COLOR, EINK;
    companion object {
        fun parse(s: String?): ThemeMode = entries.firstOrNull { it.name == s } ?: COLOR
    }
}

/** Persystuje ustawienia aplikacji. */
class Settings(private val context: Context) {

    val folderPath: Flow<String> =
        context.dataStore.data.map { it[FOLDER_PATH] ?: defaultPath() }

    val themeMode: Flow<ThemeMode> =
        context.dataStore.data.map { ThemeMode.parse(it[THEME_MODE]) }

    val fontScale: Flow<Float> =
        context.dataStore.data.map { (it[FONT_SCALE] ?: 1.0f).coerceIn(0.75f, 1.75f) }

    val ignoredPackages: Flow<Set<String>> =
        context.dataStore.data.map { it[IGNORED] ?: emptySet() }

    /** Adres GUI Syncthinga; bez schematu próbujemy https, potem http. */
    val syncthingUrl: Flow<String> =
        context.dataStore.data.map { it[SYNCTHING_URL] ?: DEFAULT_SYNCTHING_URL }

    val syncthingApiKey: Flow<String> =
        context.dataStore.data.map { it[SYNCTHING_API_KEY].orEmpty() }

    suspend fun setFolderPath(path: String) {
        context.dataStore.edit { prefs -> prefs[FOLDER_PATH] = path }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[THEME_MODE] = mode.name }
    }

    /** Odcisk SHA-256 certyfikatu GUI Syncthinga, któremu ufamy (puste = jeszcze nie przypięty). */
    val syncthingPin: Flow<String> =
        context.dataStore.data.map { it[SYNCTHING_PIN].orEmpty() }

    suspend fun setSyncthingPin(fingerprint: String) {
        context.dataStore.edit { it[SYNCTHING_PIN] = fingerprint }
    }

    suspend fun setSyncthing(url: String, apiKey: String) {
        context.dataStore.edit {
            // Nowy adres albo klucz = nowe zaufanie: stary odcisk nie dotyczy innego serwera.
            it.remove(SYNCTHING_PIN)
            it[SYNCTHING_URL] = url.trim().ifEmpty { DEFAULT_SYNCTHING_URL }
            it[SYNCTHING_API_KEY] = apiKey.trim()
        }
    }

    suspend fun setFontScale(scale: Float) {
        context.dataStore.edit { it[FONT_SCALE] = scale.coerceIn(0.75f, 1.75f) }
    }

    suspend fun ignore(packageName: String) {
        if (packageName.isBlank()) return
        context.dataStore.edit { prefs ->
            val cur = prefs[IGNORED]?.toMutableSet() ?: mutableSetOf()
            cur.add(packageName)
            prefs[IGNORED] = cur
        }
    }

    /** Foldery aplikacji, którym dopisaliśmy wzorzec w ignorowanych Syncthinga (żeby go zdjąć przy „Śledź”). */
    val pausedFolders: Flow<Set<String>> =
        context.dataStore.data.map { it[PAUSED] ?: emptySet() }

    suspend fun setPaused(folderName: String, paused: Boolean) {
        context.dataStore.edit { prefs ->
            val cur = prefs[PAUSED]?.toMutableSet() ?: mutableSetOf()
            if (paused) cur.add(folderName) else cur.remove(folderName)
            prefs[PAUSED] = cur
        }
    }

    suspend fun unignore(packageName: String) {
        context.dataStore.edit { prefs ->
            val cur = prefs[IGNORED]?.toMutableSet() ?: return@edit
            cur.remove(packageName)
            prefs[IGNORED] = cur
        }
    }

    companion object {
        private val FOLDER_PATH = stringPreferencesKey("folder_path")
        private val THEME_MODE = stringPreferencesKey("theme_mode")
        private val FONT_SCALE = floatPreferencesKey("font_scale")
        private val IGNORED = stringSetPreferencesKey("ignored_packages")
        private val PAUSED = stringSetPreferencesKey("paused_folders")
        private val SYNCTHING_URL = stringPreferencesKey("syncthing_url")
        private val SYNCTHING_PIN = stringPreferencesKey("syncthing_pin")
        private val SYNCTHING_API_KEY = stringPreferencesKey("syncthing_api_key")

        const val DEFAULT_SYNCTHING_URL = "127.0.0.1:8384"

        fun defaultPath(): String =
            (Environment.getExternalStorageDirectory()?.absolutePath ?: "/storage/emulated/0") +
                "/apps"
    }
}
