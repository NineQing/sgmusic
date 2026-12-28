package moe.ouom.neriplayer.core.player.lyrics

import moe.ouom.neriplayer.core.player.metadata.findExternalBluetoothLyricLine
import moe.ouom.neriplayer.data.model.lyrics.LyricEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerManagerExternalBluetoothLyricsTest {
    @Test
    fun colorOsLoadsTranslationsIndependentlyOfOtherSurfaces() {
        assertTrue(
            shouldProvideExternalTranslatedLyricLine(
                externalBluetoothTranslationEnabled = false,
                floatingLyricsEnabled = false,
                floatingLyricsShowTranslation = false,
                dynamicIslandLyricsEnabled = false,
                colorOsLockscreenLyricsEnabled = true,
            )
        )
    }

    @Test
    fun dynamicIslandForcesExternalTranslatedLyrics() {
        assertTrue(
            shouldProvideExternalTranslatedLyricLine(
                externalBluetoothTranslationEnabled = false,
                floatingLyricsEnabled = false,
                floatingLyricsShowTranslation = false,
                dynamicIslandLyricsEnabled = true
            )
        )
    }

    @Test
    fun externalTranslatedLyricsStillFollowNormalAndFloatingRules() {
        assertTrue(
            shouldProvideExternalTranslatedLyricLine(
                externalBluetoothTranslationEnabled = true,
                floatingLyricsEnabled = false,
                floatingLyricsShowTranslation = false,
                dynamicIslandLyricsEnabled = false
            )
        )
        assertTrue(
            shouldProvideExternalTranslatedLyricLine(
                externalBluetoothTranslationEnabled = false,
                floatingLyricsEnabled = true,
                floatingLyricsShowTranslation = true,
                dynamicIslandLyricsEnabled = false
            )
        )
        assertFalse(
            shouldProvideExternalTranslatedLyricLine(
                externalBluetoothTranslationEnabled = false,
                floatingLyricsEnabled = true,
                floatingLyricsShowTranslation = false,
                dynamicIslandLyricsEnabled = false
            )
        )
        assertFalse(
            shouldProvideExternalTranslatedLyricLine(
                externalBluetoothTranslationEnabled = false,
                floatingLyricsEnabled = false,
                floatingLyricsShowTranslation = false,
                dynamicIslandLyricsEnabled = false
            )
        )
    }

    @Test
    fun carBluetoothLeadCompensatesHeadlineRefreshDelay() {
        val lyrics = listOf(
            LyricEntry("first", startTimeMs = 1_000L, endTimeMs = 5_000L),
            LyricEntry("second", startTimeMs = 5_000L, endTimeMs = 10_000L),
            LyricEntry("third", startTimeMs = 10_000L, endTimeMs = 15_000L)
        )
        assertEquals(5_000L, carBluetoothMetadataTargetMs(2_000L, 3_000L))
        assertEquals(0L, carBluetoothMetadataTargetMs(1_000L, -3_000L))
        assertEquals("first", findExternalBluetoothLyricLine(lyrics, 2_000L))
        assertEquals(
            "second",
            findExternalBluetoothLyricLine(lyrics, carBluetoothMetadataTargetMs(2_000L, 3_000L))
        )
        assertEquals(
            "first",
            findExternalBluetoothLyricLine(lyrics, carBluetoothMetadataTargetMs(6_000L, -3_000L))
        )
    }
}
