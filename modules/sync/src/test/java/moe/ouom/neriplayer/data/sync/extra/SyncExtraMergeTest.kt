@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package moe.ouom.neriplayer.data.sync.extra

import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import kotlinx.serialization.protobuf.ProtoBuf
import moe.ouom.neriplayer.data.model.sync.SyncData
import moe.ouom.neriplayer.data.model.sync.SyncLxScriptEntry
import moe.ouom.neriplayer.data.model.sync.SyncLxScriptSnapshot
import moe.ouom.neriplayer.data.model.sync.SyncPreferenceEntry
import moe.ouom.neriplayer.data.model.sync.SyncSettingsSnapshot
import moe.ouom.neriplayer.data.sync.archive.SyncArchiveRecords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class SyncExtraMergeTest {
    private fun pref(key: String, value: String, updatedAt: Long = 10L) =
        SyncPreferenceEntry(key, 5, value, updatedAt)

    private fun script(id: String, text: String, enabled: Boolean = true, updatedAt: Long = 10L) =
        SyncLxScriptEntry(id = id, name = "$id.js", scriptText = text, enabled = enabled, updatedAt = updatedAt)

    @Test fun settingsMergeUsesBaselineForThreeWayMerge() {
        val baseline = mapOf("a" to pref("a", "old"), "b" to pref("b", "old"), "c" to pref("c", "old"))
        val local = listOf(pref("a", "local", 0L), pref("b", "old", 0L), pref("c", "local", 0L))
        val remote = SyncSettingsSnapshot(listOf(pref("a", "old", 10L), pref("b", "remote", 20L), pref("c", "remote", 30L)))
        val merged = mergeSyncedSettings(local, remote, baseline, now = 100L).entries.associateBy { it.key }
        assertEquals("local", merged["a"]!!.value) // 仅本机变化
        assertEquals("remote", merged["b"]!!.value) // 仅远端变化
        assertEquals("local", merged["c"]!!.value) // 双方冲突，本机优先
        assertTrue(merged["a"]!!.updatedAt >= 100L)
    }

    @Test fun settingsMergePropagatesClearedKeyAndExcludesDeviceKeys() {
        val baseline = mapOf("a" to pref("a", "value"), "background_image_uri" to pref("background_image_uri", "content://x"))
        val local = listOf(pref("background_image_uri", "content://x", 0L))
        val remote = SyncSettingsSnapshot(listOf(pref("a", "value", 10L)))
        val merged = mergeSyncedSettings(local, remote, baseline, now = 100L)
        assertTrue(merged.entries.isEmpty())
        val sanitized = sanitizeSyncedSettings(
            SyncSettingsSnapshot(listOf(pref("download_directory_uri", "content://d"), pref("theme", "dark", 5L)))
        )
        assertEquals(listOf("theme"), sanitized!!.entries.map { it.key })
    }

    @Test fun lxScriptsMergeHandlesAddUpdateDeleteAndConflict() {
        val baseline = mapOf("keep" to script("keep", "v1"), "gone" to script("gone", "v1"), "conflict" to script("conflict", "v1"))
        val local = listOf(
            script("keep", "v1", updatedAt = 0L),
            script("conflict", "local", updatedAt = 0L),
            script("added", "new", updatedAt = 0L)
        )
        val remote = SyncLxScriptSnapshot(
            listOf(
                script("keep", "v1", updatedAt = 10L),
                script("gone", "v1", updatedAt = 10L),
                script("conflict", "remote", updatedAt = 20L),
                script("added", "new", updatedAt = 20L),
                SyncLxScriptEntry(id = "removedRemote", deleted = true, updatedAt = 20L)
            )
        )
        val merged = mergeSyncedLxScripts(local, remote, baseline, mapOf("gone" to 50L), now = 100L).scripts.associateBy { it.id }
        assertEquals("v1", merged["keep"]!!.scriptText)
        assertEquals(true, merged["gone"]!!.deleted) // 本机删除传播
        assertEquals(true, merged["removedRemote"]!!.deleted) // 远端删除传播
        assertEquals("local", merged["conflict"]!!.scriptText)
        assertEquals("new", merged["added"]!!.scriptText)
    }

    @Test fun sanitizeRejectsOversizedScripts() {
        val big = "x".repeat(SyncExtraLimits.MAX_LX_SCRIPT_BYTES + 1)
        assertNull(sanitizeSyncedLxScripts(SyncLxScriptSnapshot(listOf(script("big", big)))))
        val valid = sanitizeSyncedLxScripts(SyncLxScriptSnapshot(listOf(script("ok", "console.log(1)"))))
        assertEquals(listOf("ok"), activeSyncedLxScripts(valid).map { it.id })
    }

    @Test fun settingsAndLxScriptsRoundTripThroughProtobufAndArchiveRecords() {
        val input = SyncData(
            lastModified = 1L,
            settingsPreferences = SyncSettingsSnapshot(listOf(pref("lyric_font_scale", "1.2", 50L)), 50L),
            lxScripts = SyncLxScriptSnapshot(listOf(script("a", "return 1", enabled = false, updatedAt = 60L)), 60L)
        )
        assertEquals(input, ProtoBuf.decodeFromByteArray<SyncData>(ProtoBuf.encodeToByteArray(input)))
        val bytes = ByteArrayOutputStream()
        val count = SyncArchiveRecords.write(input, bytes)
        assertEquals(2L, count)
        val result = SyncArchiveRecords.read(
            SyncArchiveRecords.header(input), bytes.toByteArray().inputStream(), count, bytes.size().toLong()
        )
        assertEquals(input.settingsPreferences, result.settingsPreferences)
        assertEquals(input.lxScripts, result.lxScripts)
    }
}
