package moe.ouom.neriplayer.ui.screen.history.stats

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.ouom.neriplayer.data.model.stats.TrackStat
import java.io.File
import moe.ouom.neriplayer.R as AppR
import moe.ouom.neriplayer.common.R as CoreCommonR

/**
 * 听歌总结分享卡片。
 *
 * 参照主流音乐 App 的"听歌收据"：把统计数字渲染成一张可分享的竖版图片。
 */
internal object WrappedShareImage {

    private const val CardWidth = 1080
    private const val CardHeight = 1620
    private const val Padding = 72f
    private const val CacheDirName = "wrapped_share_cards"

    /**
     * 生成分享卡片并写入缓存目录，返回文件路径。
     */
    suspend fun create(
        context: Context,
        periodLabel: String,
        summary: WrappedShareSummary
    ): File = withContext(Dispatchers.IO) {
        val labels = WrappedShareLabels(
            brand = context.getString(CoreCommonR.string.app_name),
            title = context.getString(AppR.string.wrapped_share_card_title, periodLabel),
            playsUnit = context.getString(AppR.string.wrapped_share_plays_unit),
            listenLabel = context.getString(AppR.string.wrapped_share_listen_label),
            tracksUnit = context.getString(AppR.string.wrapped_share_tracks_unit),
            topTracks = context.getString(AppR.string.stats_top_tracks),
            topAlbums = context.getString(AppR.string.wrapped_story_album_label),
            topArtists = context.getString(AppR.string.wrapped_top_artists)
        )
        val bitmap = createBitmap(CardWidth, CardHeight)
        try {
            val canvas = Canvas(bitmap)
            val cardRect = RectF(0f, 0f, CardWidth.toFloat(), CardHeight.toFloat())
            val cardPath = Path().apply {
                addRoundRect(cardRect, 64f, 64f, Path.Direction.CW)
            }
            canvas.clipPath(cardPath)

            drawBackground(canvas, cardRect)
            drawHeader(canvas, labels)
            drawSummary(canvas, summary, labels)
            drawTopTracks(canvas, summary.topTracks, labels)
            drawTopAlbums(canvas, summary.topAlbums, labels)
            drawTopArtists(canvas, summary.topArtists, labels)

            val file = writeCardFile(context, bitmap)
            bitmap.recycle()
            file
        } catch (error: Throwable) {
            if (!bitmap.isRecycled) bitmap.recycle()
            throw error
        }
    }

    private fun drawBackground(canvas: Canvas, rect: RectF) {
        val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                intArrayOf(
                    AndroidColor.rgb(28, 24, 46),
                    AndroidColor.rgb(72, 44, 110),
                    AndroidColor.rgb(18, 16, 30)
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(rect, backgroundPaint)

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.top + rect.height() * 0.45f,
                intArrayOf(AndroidColor.argb(90, 255, 255, 255), AndroidColor.argb(0, 255, 255, 255)),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(rect, glowPaint)
    }

    private fun drawHeader(canvas: Canvas, labels: WrappedShareLabels) {
        val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(160, 255, 255, 255)
            textSize = 40f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(labels.brand, Padding, 130f, brandPaint)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 82f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(labels.title, Padding, 236f, titlePaint)
    }

    private fun drawSummary(canvas: Canvas, summary: WrappedShareSummary, labels: WrappedShareLabels) {
        val valuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 68f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(190, 255, 255, 255)
            textSize = 34f
        }

        val columnWidth = (CardWidth - Padding * 2) / 3f
        canvas.drawText(summary.totalPlayCount.toString(), Padding, 360f, valuePaint)
        canvas.drawText(labels.playsUnit, Padding, 408f, labelPaint)

        canvas.drawText(summary.totalListenLabel, Padding + columnWidth, 360f, valuePaint)
        canvas.drawText(labels.listenLabel, Padding + columnWidth, 408f, labelPaint)

        canvas.drawText(summary.trackCount.toString(), Padding + columnWidth * 2, 360f, valuePaint)
        canvas.drawText(labels.tracksUnit, Padding + columnWidth * 2, 408f, labelPaint)
    }

    private fun drawTopTracks(canvas: Canvas, tracks: List<TrackStat>, labels: WrappedShareLabels) {
        val sectionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val itemPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(225, 255, 255, 255)
            textSize = 34f
        }
        val rankPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(150, 255, 255, 255)
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        canvas.drawText(labels.topTracks, Padding, 520f, sectionPaint)
        var y = 590f
        tracks.take(WrappedShareTopLimit).forEachIndexed { index, track ->
            canvas.drawText("${index + 1}", Padding, y, rankPaint)
            canvas.drawText(
                buildTrackLine(track),
                Padding + 60f,
                y,
                itemPaint
            )
            y += 56f
        }
    }

    private fun drawTopAlbums(canvas: Canvas, albums: List<WrappedAlbum>, labels: WrappedShareLabels) {
        if (albums.isEmpty()) return
        val sectionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val itemPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(225, 255, 255, 255)
            textSize = 32f
        }
        val rankPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(150, 255, 255, 255)
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        canvas.drawText(labels.topAlbums, Padding, 900f, sectionPaint)
        var y = 966f
        albums.take(3).forEachIndexed { index, album ->
            val artist = album.artist.trim().ifEmpty { UnknownArtistName }
            canvas.drawText("${index + 1}", Padding, y, rankPaint)
            canvas.drawText(
                "${album.name} - $artist",
                Padding + 60f,
                y,
                itemPaint
            )
            y += 50f
        }
    }

    private fun drawTopArtists(canvas: Canvas, artists: List<WrappedArtist>, labels: WrappedShareLabels) {
        val sectionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val itemPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(225, 255, 255, 255)
            textSize = 34f
        }

        val sectionTop = CardHeight - Padding - 320f
        canvas.drawText(labels.topArtists, Padding, sectionTop, sectionPaint)
        var y = sectionTop + 70f
        artists.take(WrappedShareTopLimit).forEachIndexed { index, artist ->
            canvas.drawText("${index + 1}. ${artist.name}", Padding, y, itemPaint)
            y += 50f
        }
    }

    private fun buildTrackLine(track: TrackStat): String {
        val artist = track.artist.trim().ifEmpty { UnknownArtistName }
        return "${track.name} - $artist"
    }

    private fun writeCardFile(context: Context, bitmap: Bitmap): File {
        val dir = File(context.cacheDir, CacheDirName).apply {
            if (!exists()) mkdirs()
        }
        val file = File(dir, "wrapped-${System.currentTimeMillis()}.png")
        file.outputStream().use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, output)
        }
        wrappedShareCardFilesToDelete(
            files = dir.listFiles()?.toList().orEmpty(),
            nowMs = System.currentTimeMillis()
        ).forEach { it.delete() }
        return file
    }
}

private data class WrappedShareLabels(
    val brand: String,
    val title: String,
    val playsUnit: String,
    val listenLabel: String,
    val tracksUnit: String,
    val topTracks: String,
    val topAlbums: String,
    val topArtists: String
)

internal fun wrappedShareCardFilesToDelete(
    files: List<File>,
    nowMs: Long,
    maxFiles: Int = WrappedShareCardCacheMaxFiles,
    minAgeMs: Long = WrappedShareCardCacheMinAgeMs
): List<File> {
    require(maxFiles >= 0) { "Maximum cached wrapped cards must not be negative" }
    require(minAgeMs >= 0L) { "Minimum cached wrapped card age must not be negative" }
    return files
        .sortedByDescending { it.lastModified() }
        .drop(maxFiles)
        .filter { file -> nowMs - file.lastModified() >= minAgeMs }
}

internal const val WrappedShareCardCacheMaxFiles = 8
internal const val WrappedShareCardCacheMinAgeMs = 5 * 60 * 1000L

/** 分享卡片需要的数据快照。 */
internal data class WrappedShareSummary(
    val totalPlayCount: Long,
    val totalListenLabel: String,
    val trackCount: Long,
    val topTracks: List<TrackStat>,
    val topArtists: List<WrappedArtist>,
    val topAlbums: List<WrappedAlbum> = emptyList()
)

internal const val WrappedShareTopLimit = 5
