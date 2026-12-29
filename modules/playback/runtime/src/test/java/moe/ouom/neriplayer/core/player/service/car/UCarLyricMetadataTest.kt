package moe.ouom.neriplayer.core.player.service.car

import android.media.MediaMetadata
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.ouom.neriplayer.data.model.lyrics.LyricEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UCarLyricMetadataTest {
    private val lyrics = listOf(
        LyricEntry("第二句", 3_456L, 5_000L),
        LyricEntry("第一句\r\n换行", 1_234L, 2_000L),
        LyricEntry("   ", 2_000L, 2_100L),
    )

    @Test
    fun `serializeUCarLrc sorts lines, drops blanks and applies offset`() {
        assertEquals(
            "[00:01.23]第一句 换行\n[00:03.45]第二句\n",
            serializeUCarLrc(lyrics, 0L),
        )
        assertEquals(
            "[00:00.00]第一句 换行\n[00:02.22]第二句\n",
            serializeUCarLrc(lyrics, 1_234L),
        )
        assertNull(serializeUCarLrc(emptyList(), 0L))
    }

    @Test
    fun `serializeUCarLrc rejects oversize whole lyrics`() {
        val huge = listOf(LyricEntry("词".repeat(70_000), 1_000L, 2_000L))
        assertNull(serializeUCarLrc(huge, 0L))
    }

    @Test
    fun `buildUCarLyricMetadata keeps title stable while line scrolls and guards song identity`() {
        val first = buildUCarLyricMetadata(
            title = "从前说",
            songKey = "song-1",
            lyrics = lyrics,
            lyricSongKey = "song-1",
            offsetMs = 0L,
            currentLine = "第一句",
            translationLine = "First line",
        )
        assertEquals("从前说", first.title)
        assertEquals("[00:01.23]第一句 换行\n[00:03.45]第二句\n", first.lyricsWhole)
        assertEquals("第一句\nFirst line", first.lyricsLine)

        val second = first.copy(lyricsLine = "第二句\nSecond line")
        assertEquals("从前说", second.title)
        assertEquals(first.lyricsWhole, second.lyricsWhole)

        val stale = buildUCarLyricMetadata(
            title = "从前说",
            songKey = "song-2",
            lyrics = lyrics,
            lyricSongKey = "song-1",
            offsetMs = 0L,
            currentLine = "第一句",
        )
        assertEquals("从前说", stale.title)
        assertNull(stale.lyricsWhole)
        assertNull(stale.lyricsLine)
    }

    @Test
    fun `addUCarLyricMetadata writes the three keys plus ready status`() {
        val builder = MediaMetadata.Builder()
        assertTrue(
            addUCarLyricMetadata(
                builder,
                UCarLyricMetadata("从前说", "[00:01.23]第一句\n", "第一句"),
            ),
        )
        val metadata = builder.build()
        assertEquals("从前说", metadata.getString(UCAR_METADATA_TITLE))
        assertEquals("[00:01.23]第一句\n", metadata.getString(UCAR_METADATA_LYRICS_WHOLE))
        assertEquals("第一句", metadata.getString(UCAR_METADATA_LYRICS_LINE))
        assertEquals(0L, metadata.getLong(UCAR_METADATA_LYRICS_STATUS))

        val lineOnly = MediaMetadata.Builder()
        addUCarLyricMetadata(lineOnly, UCarLyricMetadata("从前说", null, "第二句"))
        val withoutWhole = lineOnly.build()
        assertEquals("从前说", withoutWhole.getString(UCAR_METADATA_TITLE))
        assertEquals("第二句", withoutWhole.getString(UCAR_METADATA_LYRICS_LINE))
        assertNull(withoutWhole.getString(UCAR_METADATA_LYRICS_WHOLE))

        assertFalse(addUCarLyricMetadata(MediaMetadata.Builder(), UCarLyricMetadata()))
    }
}
