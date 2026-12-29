package moe.ouom.neriplayer.core.player.service.car

import android.media.MediaMetadata
import moe.ouom.neriplayer.data.model.lyrics.LyricEntry
import moe.ouom.neriplayer.lyrics.parser.isLyricCreditOrNoticeLine
import java.util.Locale

/** uCar（ICCOA）车机媒体元数据扩展键；CarWith / Jovi InCar 等车机直接读取这些自定义键。 */
internal const val UCAR_METADATA_TITLE = "ucar.media.metadata.UCAR_TITLE"
internal const val UCAR_METADATA_LYRICS_WHOLE = "ucar.media.metadata.LYRICS_WHOLE"
internal const val UCAR_METADATA_LYRICS_LINE = "ucar.media.metadata.LYRICS_LINE"
/** 与 LYRICS_WHOLE 配套的状态键：0 表示歌词已就绪（见 lx-music-mobile PR #1188）。 */
internal const val UCAR_METADATA_LYRICS_STATUS = "ucar.media.metadata.LYRICS_STATUS"

private const val UCAR_LYRICS_WHOLE_MAX_CHARACTERS = 64 * 1024
private const val UCAR_METADATA_MAX_CHARACTERS = 240

internal data class UCarLyricMetadata(
    val title: String? = null,
    val lyricsWhole: String? = null,
    val lyricsLine: String? = null,
) {
    val hasValues: Boolean get() = title != null || lyricsWhole != null || lyricsLine != null
}

/**
 * 方案 A：UCAR_TITLE 始终为歌名，不参与逐句滚动；
 * LYRICS_WHOLE 提供整首 LRC，LYRICS_LINE 提供当前句（可选附翻译行）。
 */
internal fun buildUCarLyricMetadata(
    title: String?,
    songKey: String?,
    lyrics: List<LyricEntry>,
    lyricSongKey: String?,
    offsetMs: Long,
    currentLine: String?,
    translationLine: String? = null,
): UCarLyricMetadata {
    val safeTitle = title?.singleLine()?.trim()?.takeIf { it.isNotEmpty() }
        ?.take(UCAR_METADATA_MAX_CHARACTERS)
    val matchingSong = songKey != null && lyricSongKey == songKey
    return UCarLyricMetadata(
        title = safeTitle,
        lyricsWhole = if (matchingSong) serializeUCarLrc(lyrics, offsetMs) else null,
        lyricsLine = if (matchingSong) buildUCarLine(currentLine, translationLine) else null,
    )
}

internal fun serializeUCarLrc(lyrics: List<LyricEntry>, offsetMs: Long): String? {
    val lines = lyrics.filter { it.text.isNotBlank() && !isLyricCreditOrNoticeLine(it.text) }
        .sortedBy { it.startTimeMs }
    if (lines.isEmpty()) return null
    val builder = StringBuilder()
    for (line in lines) {
        val adjusted = try {
            Math.subtractExact(line.startTimeMs, offsetMs).coerceAtLeast(0L)
        } catch (_: ArithmeticException) {
            if (offsetMs < 0L) Long.MAX_VALUE else 0L
        }
        builder.append('[').append(uCarTimestamp(adjusted)).append(']')
            .append(line.text.singleLine()).append('\n')
        if (builder.length > UCAR_LYRICS_WHOLE_MAX_CHARACTERS) return null
    }
    return builder.toString().takeIf { it.isNotEmpty() }
}

private fun buildUCarLine(currentLine: String?, translationLine: String?): String? {
    val primary = currentLine?.singleLine()?.trim()?.takeIf { it.isNotEmpty() }
        ?.take(UCAR_METADATA_MAX_CHARACTERS) ?: return null
    val secondary = translationLine?.singleLine()?.trim()
        ?.takeIf { it.isNotEmpty() && it != primary }
        ?.take(UCAR_METADATA_MAX_CHARACTERS)
    return if (secondary == null) primary else "$primary\n$secondary"
}

private fun uCarTimestamp(timeMs: Long): String {
    val centiseconds = timeMs / 10L
    return String.format(
        Locale.ROOT, "%02d:%02d.%02d",
        centiseconds / 6000L, centiseconds / 100L % 60L, centiseconds % 100L,
    )
}

private fun String.singleLine(): String = replace("\r\n", " ").replace('\r', ' ').replace('\n', ' ')

internal fun addUCarLyricMetadata(builder: MediaMetadata.Builder, metadata: UCarLyricMetadata?): Boolean {
    if (metadata == null || !metadata.hasValues) return false
    metadata.title?.let { builder.putString(UCAR_METADATA_TITLE, it) }
    metadata.lyricsWhole?.let {
        builder.putString(UCAR_METADATA_LYRICS_WHOLE, it)
        builder.putLong(UCAR_METADATA_LYRICS_STATUS, 0L)
    }
    metadata.lyricsLine?.let { builder.putString(UCAR_METADATA_LYRICS_LINE, it) }
    return true
}
