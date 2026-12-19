package cc.sypianski.sfornatore.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.seenStore: DataStore<Preferences> by preferencesDataStore("sfornatore-seen")

/**
 * Trzyma zbiór już widzianych buildów jako `"<folderName>:<versionCode>"`.
 * Po każdym skanie worker sprawdza różnicę względem tego zbioru — świeże
 * elementy trafiają do powiadomienia, potem zbiór jest uzupełniany.
 */
class SeenBuilds(private val context: Context) {

    suspend fun snapshot(): Set<String> =
        context.seenStore.data.map { it[KEY] ?: emptySet() }.first()

    suspend fun mark(keys: Collection<String>) {
        if (keys.isEmpty()) return
        context.seenStore.edit { prefs ->
            val current = prefs[KEY]?.toMutableSet() ?: mutableSetOf()
            current.addAll(keys)
            prefs[KEY] = current
        }
    }

    companion object {
        private val KEY = stringSetPreferencesKey("seen_builds")

        fun key(folderName: String, versionCode: Long): String =
            "$folderName:$versionCode"
    }
}
