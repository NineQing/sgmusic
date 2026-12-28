package moe.ouom.neriplayer.data.sync.store.state.extra

import android.content.SharedPreferences
import moe.ouom.neriplayer.data.sync.store.state.SyncDeletionStateStorage
import moe.ouom.neriplayer.data.sync.store.state.SyncMutationVersionStore
import moe.ouom.neriplayer.data.sync.store.state.syncMutationLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import moe.ouom.neriplayer.data.model.sync.SyncLxScriptEntry
import moe.ouom.neriplayer.data.model.sync.SyncPreferenceEntry
import moe.ouom.neriplayer.data.sync.extra.SyncExtraLimits
import moe.ouom.neriplayer.data.sync.extra.sanitizeSyncedLxScripts
import moe.ouom.neriplayer.data.sync.extra.sanitizeSyncedSettings

/** 记录上次同步成功的扩展内容基线，以及本机已删除的 LX 脚本墓碑。 */
internal class SyncExtraContentStateStore(
    private val preferences: SharedPreferences,
    private val files: SyncDeletionStateStorage
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun settingsBaseline(): Map<String, SyncPreferenceEntry> = synchronized(syncMutationLock) {
        decodeBaseline(preferences.getString(KEY_SETTINGS_BASELINE, null)).associateBy { it.key }
    }

    fun saveSettingsBaseline(entries: List<SyncPreferenceEntry>): Boolean = synchronized(syncMutationLock) {
        val sanitized = sanitizeSyncedSettings(
            moe.ouom.neriplayer.data.model.sync.SyncSettingsSnapshot(entries = entries)
        )?.entries.orEmpty()
        files.commitEdit {
            putString(KEY_SETTINGS_BASELINE, json.encodeToString(BaselineWrapper(settings = sanitized)))
        }
    }

    fun lxScriptBaseline(): Map<String, SyncLxScriptEntry> = synchronized(syncMutationLock) {
        decodeScripts(preferences.getString(KEY_LX_BASELINE, null)).associateBy { it.id }
    }

    fun saveLxScriptBaseline(entries: List<SyncLxScriptEntry>): Boolean = synchronized(syncMutationLock) {
        val sanitized = sanitizeSyncedLxScripts(
            moe.ouom.neriplayer.data.model.sync.SyncLxScriptSnapshot(scripts = entries)
        )?.scripts.orEmpty()
        files.commitEdit {
            putString(KEY_LX_BASELINE, json.encodeToString(BaselineWrapper(lxScripts = sanitized)))
        }
    }

    fun lxDeletions(): Map<String, Long> = synchronized(syncMutationLock) {
        runCatching {
            json.decodeFromString<Map<String, Long>>(preferences.getString(KEY_LX_DELETIONS, null) ?: "{}")
        }.getOrDefault(emptyMap()).filterValues { it > 0L }
    }

    fun mergeLxDeletions(incoming: Map<String, Long>): Boolean = synchronized(syncMutationLock) {
        val current = lxDeletions()
        val merged = (current + incoming)
            .filterKeys { it.isNotBlank() }
            .toList()
            .sortedByDescending { it.second }
            .take(SyncExtraLimits.MAX_LX_DELETIONS)
            .toMap()
        if (merged == current) return@synchronized true
        val committed = files.commitEdit {
            putString(KEY_LX_DELETIONS, json.encodeToString(merged))
            if (incoming.isNotEmpty()) SyncMutationVersionStore(preferences).bump(this)
        }
        committed
    }

    private fun decodeBaseline(raw: String?): List<SyncPreferenceEntry> =
        runCatching { json.decodeFromString<BaselineWrapper>(raw ?: "{}").settings }.getOrDefault(emptyList())

    private fun decodeScripts(raw: String?): List<SyncLxScriptEntry> =
        runCatching { json.decodeFromString<BaselineWrapper>(raw ?: "{}").lxScripts }.getOrDefault(emptyList())

    @Serializable
    private data class BaselineWrapper(
        val settings: List<SyncPreferenceEntry> = emptyList(),
        val lxScripts: List<SyncLxScriptEntry> = emptyList()
    )

    private companion object {
        const val KEY_SETTINGS_BASELINE = "sync_extra_settings_baseline"
        const val KEY_LX_BASELINE = "sync_extra_lx_baseline"
        const val KEY_LX_DELETIONS = "sync_extra_lx_deletions"
    }
}
