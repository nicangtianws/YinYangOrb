package top.himenosena.yinyangorb.platform.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import top.himenosena.yinyangorb.core.settings.SettingsCodec
import top.himenosena.yinyangorb.core.settings.SettingsPersistence
import top.himenosena.yinyangorb.core.settings.SettingsSnapshot

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "yinyang_settings")

/** core-settings 持久化契约的 DataStore 实现（读写、缺字段与脏值回落）。 */
class DataStoreSettingsRepository(
    private val dataStore: DataStore<Preferences>
) : SettingsPersistence {

    constructor(context: Context) : this(context.applicationContext.settingsDataStore)

    val snapshots: Flow<SettingsSnapshot> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { prefs -> decode(prefs) }

    override suspend fun load(): SettingsSnapshot = snapshots.first()

    override suspend fun save(snapshot: SettingsSnapshot) {
        dataStore.edit { prefs ->
            writeEncoded(prefs, snapshot)
        }
    }

    suspend fun update(transform: (SettingsSnapshot) -> SettingsSnapshot) {
        dataStore.edit { prefs ->
            val current = decode(prefs)
            writeEncoded(prefs, transform(current))
        }
    }

    private fun writeEncoded(prefs: androidx.datastore.preferences.core.MutablePreferences, snapshot: SettingsSnapshot) {
        prefs.clear()
        SettingsCodec.encode(snapshot).forEach { (key, value) ->
            prefs[stringPreferencesKey(key)] = value
        }
    }

    private fun decode(prefs: Preferences): SettingsSnapshot {
        val raw = HashMap<String, String?>()
        prefs.asMap().forEach { (key, value) ->
            raw[key.name] = value as? String
        }
        return SettingsCodec.decode(raw)
    }
}
