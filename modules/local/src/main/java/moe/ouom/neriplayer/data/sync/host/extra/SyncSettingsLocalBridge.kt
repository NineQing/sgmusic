package moe.ouom.neriplayer.data.sync.host.extra

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import moe.ouom.neriplayer.data.model.sync.SyncPreferenceEntry
import moe.ouom.neriplayer.data.model.sync.SyncSettingsSnapshot
import moe.ouom.neriplayer.data.settings.dataStore
import moe.ouom.neriplayer.data.sync.extra.SyncExtraLimits
import moe.ouom.neriplayer.data.sync.extra.mergeSyncedSettings
import moe.ouom.neriplayer.data.sync.store.github.SecureTokenStorage

/** 主设置 DataStore 与同步快照之间的类型安全桥接。 */
internal object SyncSettingsLocalBridge {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun readLocal(context: Context, baseline: Map<String, SyncPreferenceEntry>): List<SyncPreferenceEntry> {
        val prefs = context.dataStore.data.first()
        return prefs.asMap().mapNotNull { (key, value) ->
            val type = typeOf(value) ?: return@mapNotNull null
            if (key.name in SyncExtraLimits.EXCLUDED_SETTINGS_KEYS) return@mapNotNull null
            val encoded = encodeValue(value) ?: return@mapNotNull null
            if (encoded.toByteArray(Charsets.UTF_8).size > SyncExtraLimits.MAX_SETTING_VALUE_BYTES) return@mapNotNull null
            SyncPreferenceEntry(key.name, type, encoded, baseline[key.name]?.updatedAt ?: 0L)
        }.sortedBy { it.key }.take(SyncExtraLimits.MAX_SETTINGS_ENTRIES)
    }

    suspend fun buildSnapshot(
        context: Context,
        storage: SecureTokenStorage,
        enabled: Boolean,
        now: Long
    ): SyncSettingsSnapshot? {
        if (!enabled) return null
        val baseline = storage.getSettingsSyncBaseline()
        val entries = readLocal(context, baseline)
        return if (entries.isEmpty()) null else SyncSettingsSnapshot(entries, now)
    }

    /** 按三方合并结果写回本机设置；若合并期间本机设置版本变化则放弃本次写入。 */
    suspend fun apply(
        context: Context,
        remote: SyncSettingsSnapshot?,
        storage: SecureTokenStorage,
        expectedMutationVersion: Long,
        now: Long
    ): Boolean {
        val baseline = storage.getSettingsSyncBaseline()
        val local = readLocal(context, baseline)
        val merged = mergeSyncedSettings(local, remote, baseline, now)
        val baselineKeys = baseline.keys
        var conflict = false
        context.dataStore.edit { prefs ->
            if (storage.getSyncMutationVersion() != expectedMutationVersion) {
                conflict = true
                return@edit
            }
            val mergedKeys = merged.entries.mapTo(HashSet()) { it.key }
            (baselineKeys - mergedKeys).forEach { key ->
                prefs.remove(booleanPreferencesKey(key))
            }
            merged.entries.forEach { entry ->
                val (key, value) = decodeValue(entry) ?: return@forEach
                if (prefs[key] != value) {
                    @Suppress("UNCHECKED_CAST")
                    prefs.putTyped<Any>(key, value)
                }
            }
        }
        if (conflict) return false
        return storage.saveSettingsSyncBaseline(merged.entries)
    }

    private fun typeOf(value: Any): Int? = when (value) {
        is Boolean -> 1
        is Int -> 2
        is Float -> 3
        is Long -> 4
        is String -> 5
        is Set<*> -> 6
        else -> null
    }

    private fun encodeValue(value: Any): String? = when (value) {
        is Boolean, is Int, is Float, is Long, is String -> value.toString()
        is Set<*> -> runCatching { json.encodeToString(value.filterIsInstance<String>()) }.getOrNull()
        else -> null
    }

    private fun decodeValue(entry: SyncPreferenceEntry): kotlin.Pair<Preferences.Key<*>, Any>? = when (entry.type) {
        1 -> kotlin.Pair(booleanPreferencesKey(entry.key), entry.value.toBooleanStrictOrNull() ?: return null)
        2 -> kotlin.Pair(intPreferencesKey(entry.key), entry.value.toIntOrNull() ?: return null)
        3 -> kotlin.Pair(floatPreferencesKey(entry.key), entry.value.toFloatOrNull() ?: return null)
        4 -> kotlin.Pair(longPreferencesKey(entry.key), entry.value.toLongOrNull() ?: return null)
        5 -> kotlin.Pair(stringPreferencesKey(entry.key), entry.value)
        6 -> {
            val set = runCatching { json.decodeFromString<List<String>>(entry.value) }.getOrNull() ?: return null
            kotlin.Pair(stringSetPreferencesKey(entry.key), set.toSet())
        }
        else -> null
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> MutablePreferences.putTyped(key: Preferences.Key<*>, value: Any) {
        this[key as Preferences.Key<T>] = value as T
    }
}
