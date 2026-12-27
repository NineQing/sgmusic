package moe.ouom.neriplayer.ui.util

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import moe.ouom.neriplayer.common.logging.NPLogger
import moe.ouom.neriplayer.core.di.AppContainer
import moe.ouom.neriplayer.data.local.media.CustomSongCoverStorage
import moe.ouom.neriplayer.data.model.SongItem
import moe.ouom.neriplayer.data.identity.stableKey
import moe.ouom.neriplayer.platform.search.api.PlatformSearchType
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * 本地歌无内嵌/侧载封面时的在线补图：网易云 + QQ/酷狗/酷我/汽水多源并行搜索，
 * 按歌名/歌手/时长打分取最高，命中后下载落盘再显示（离线可用、之后走本地缓存）。
 * 查无结果写 7 天负缓存，避免列表每行反复探测；同歌单飞、全局限并发。
 */
internal object OnlineLocalCoverResolver {
    private const val PREFS = "online_local_cover_index"
    private const val NEGATIVE_TTL_MS = 7L * 24 * 60 * 60 * 1000
    private const val SOURCE_TIMEOUT_MS = 2_500L
    private const val MIN_SCORE = 70

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = ConcurrentHashMap<String, Deferred<String?>>()
    private val semaphore = Semaphore(3)

    private data class Candidate(
        val title: String,
        val artist: String,
        val durationMs: Long,
        val coverUrl: String
    )

    internal fun scoreCandidate(
        songName: String,
        songArtist: String,
        songDurationMs: Long,
        candidateTitle: String,
        candidateArtist: String,
        candidateDurationMs: Long
    ): Int {
        fun norm(value: String): String =
            value.lowercase().filter { it.isLetterOrDigit() }
        val title = norm(songName)
        val candTitle = norm(candidateTitle)
        if (title.isBlank() || candTitle.isBlank()) return 0
        var score = when {
            candTitle == title -> 60
            candTitle.startsWith(title) || title.startsWith(candTitle) -> 45
            candTitle.contains(title) || title.contains(candTitle) -> 35
            else -> return 0
        }
        val artist = norm(songArtist)
        val candArtist = norm(candidateArtist)
        val placeholderArtist = artist.isBlank() ||
            songArtist.trim() in setOf("未知歌手", "未知", "unknown", "Unknown Artist")
        if (!placeholderArtist && candArtist.isNotBlank()) {
            score += when {
                candArtist == artist -> 30
                candArtist.contains(artist) || artist.contains(candArtist) -> 20
                else -> -20
            }
        }
        if (songDurationMs > 0 && candidateDurationMs > 0) {
            val delta = abs(songDurationMs - candidateDurationMs)
            score += when {
                delta <= 3_000 -> 15
                delta <= 7_000 -> 8
                delta <= 15_000 -> 0
                else -> -25
            }
        }
        return score
    }

    suspend fun resolve(context: Context, song: SongItem): String? {
        val key = song.stableKey() + "|" + song.name.trim() + "|" + song.artist.trim()
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString("hit:$key", null)?.let { cached ->
            if (CustomSongCoverStorage.isRemoteReference(cached) ||
                java.io.File(cached.removePrefix("file://")).isFile
            ) {
                return cached
            }
            prefs.edit().remove("hit:$key").apply()
        }
        val negativeAt = prefs.getLong("miss:$key", 0L)
        if (negativeAt > 0 && System.currentTimeMillis() - negativeAt < NEGATIVE_TTL_MS) {
            return null
        }
        val deferred = inFlight.computeIfAbsent(key) {
            scope.async { resolveUncached(context.applicationContext, song, key) }
        }
        return try {
            deferred.await()
        } finally {
            inFlight.remove(key, deferred)
        }
    }

    private suspend fun resolveUncached(context: Context, song: SongItem, key: String): String? =
        semaphore.withPermit {
            val placeholderArtist = song.artist.trim() in
                setOf("未知歌手", "未知", "unknown", "Unknown Artist", "")
            val keyword = if (placeholderArtist) song.name else "${song.name} ${song.artist}"
            val candidates = try {
                coroutineScope {
                    val jobs = mutableListOf<Deferred<List<Candidate>>>()
                    jobs += async {
                        runCatching {
                            AppContainer.cloudMusicSearchApi.search(keyword, 1).mapNotNull { info ->
                                info.coverUrl?.takeIf { it.isNotBlank() }?.let {
                                    Candidate(info.songName, info.singer, 0L, it)
                                }
                            }
                        }.getOrElse { if (it is CancellationException) throw it else emptyList() }
                    }
                    listOf(
                        AppContainer.qqPlatformSearchApi,
                        AppContainer.kugouSearchApi,
                        AppContainer.kuwoSearchApi,
                        AppContainer.qishuiSearchApi
                    ).forEach { api ->
                        jobs += async {
                            runCatching {
                                api.search(keyword, PlatformSearchType.SONG, 1).mapNotNull { result ->
                                    result.coverUrl?.takeIf { it.isNotBlank() }?.let {
                                        Candidate(result.name, result.subtitle, result.durationMs, it)
                                    }
                                }
                            }.getOrElse { if (it is CancellationException) throw it else emptyList() }
                        }
                    }
                    jobs.map { withTimeoutOrNull(SOURCE_TIMEOUT_MS) { it.await() }.orEmpty() }
                        .flatten()
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                NPLogger.d("LocalCoverPerf", "online cover search failed: ${error.message}")
                emptyList()
            }
            val best = candidates
                .map { it to scoreCandidate(song.name, song.artist, song.durationMs, it.title, it.artist, it.durationMs) }
                .filter { it.second >= MIN_SCORE }
                .maxByOrNull { it.second }
                ?.first
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (best == null) {
                prefs.edit().putLong("miss:$key", System.currentTimeMillis()).apply()
                return@withPermit null
            }
            val persisted = CustomSongCoverStorage.persistOnlineCover(context, best.coverUrl)
                ?: best.coverUrl
            prefs.edit()
                .putString("hit:$key", persisted)
                .remove("miss:$key")
                .apply()
            NPLogger.d("LocalCoverPerf", "online cover matched for '${song.name}'")
            persisted
        }
}
