package moe.ouom.neriplayer.data.sync.host.extra

import moe.ouom.neriplayer.data.model.sync.SyncLxScriptEntry
import moe.ouom.neriplayer.data.model.sync.SyncLxScriptSnapshot
import moe.ouom.neriplayer.data.sync.extra.SyncExtraLimits
import moe.ouom.neriplayer.data.sync.extra.activeSyncedLxScripts
import moe.ouom.neriplayer.data.sync.extra.mergeSyncedLxScripts
import moe.ouom.neriplayer.data.sync.store.github.SecureTokenStorage
import moe.ouom.neriplayer.platform.lxsource.FileLxSourceStore
import moe.ouom.neriplayer.platform.lxsource.LxSourceItem
import moe.ouom.neriplayer.platform.lxsource.LxSourceState
import moe.ouom.neriplayer.platform.lxsource.LxSourceStore
import android.content.Context

/** 本机 lx_sources.json 与同步快照之间的桥接，含删除墓碑和三方合并。 */
internal object SyncLxScriptLocalBridge {
    suspend fun readLocal(
        store: LxSourceStore,
        baseline: Map<String, SyncLxScriptEntry>
    ): List<SyncLxScriptEntry> = store.loadAll()
        .asSequence()
        .filter { it.id.isNotBlank() && it.scriptText.isNotBlank() }
        .take(SyncExtraLimits.MAX_LX_SCRIPTS)
        .map { item ->
            SyncLxScriptEntry(
                id = item.id,
                name = item.name,
                scriptText = item.scriptText,
                enabled = item.enabled,
                remark = item.remark,
                updatedAt = baseline[item.id]?.updatedAt ?: 0L
            )
        }
        .sortedBy { it.id }
        .toList()

    suspend fun buildSnapshot(
        context: Context,
        storage: SecureTokenStorage,
        enabled: Boolean,
        now: Long
    ): SyncLxScriptSnapshot? {
        if (!enabled) return null
        val store = FileLxSourceStore(context)
        val baseline = storage.getLxScriptSyncBaseline()
        val local = readLocal(store, baseline)
        val localIds = local.mapTo(HashSet()) { it.id }
        val deletions = storage.getLxScriptSyncDeletions().toMutableMap()
        (baseline.keys - localIds).forEach { deletions[it] = now }
        val tombstones = deletions.toList()
            .sortedByDescending { it.second }
            .take(SyncExtraLimits.MAX_LX_DELETIONS)
            .map { (id, deletedAt) -> SyncLxScriptEntry(id = id, deleted = true, updatedAt = deletedAt) }
        val entries = local + tombstones
        return if (entries.isEmpty()) null else SyncLxScriptSnapshot(entries, now)
    }

    suspend fun apply(
        context: Context,
        remote: SyncLxScriptSnapshot?,
        storage: SecureTokenStorage,
        expectedMutationVersion: Long,
        now: Long
    ): Boolean {
        val store = FileLxSourceStore(context)
        val baseline = storage.getLxScriptSyncBaseline()
        val local = readLocal(store, baseline)
        val localIds = local.mapTo(HashSet()) { it.id }
        val deletions = storage.getLxScriptSyncDeletions().toMutableMap()
        (baseline.keys - localIds).forEach { deletions[it] = now }
        val merged = mergeSyncedLxScripts(local, remote, baseline, deletions, now)
        if (storage.getSyncMutationVersion() != expectedMutationVersion) return false

        val existing = store.loadAll().associateBy { it.id }
        val active = activeSyncedLxScripts(merged)
        val restored = active.map { entry ->
            val current = existing[entry.id]
            val unchanged = current != null &&
                current.name == entry.name &&
                current.scriptText == entry.scriptText &&
                current.enabled == entry.enabled &&
                current.remark == entry.remark
            LxSourceItem(
                id = entry.id,
                name = entry.name,
                scriptText = entry.scriptText,
                enabled = entry.enabled,
                remark = entry.remark,
                state = if (unchanged) current.state else LxSourceState.INIT,
                info = if (unchanged) current.info else null,
                error = if (unchanged) current.error else null
            )
        }
        store.saveAll(restored)
        val tombstones = merged.scripts.filter { it.deleted }.associate { it.id to it.updatedAt }
        return storage.mergeLxScriptSyncDeletions(tombstones) &&
            storage.saveLxScriptSyncBaseline(active)
    }
}
