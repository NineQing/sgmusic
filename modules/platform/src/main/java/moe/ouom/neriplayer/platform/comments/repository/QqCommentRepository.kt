package moe.ouom.neriplayer.platform.comments.repository

import moe.ouom.neriplayer.common.logging.NPLogger
import moe.ouom.neriplayer.data.model.comments.CommentError
import moe.ouom.neriplayer.data.model.comments.CommentPage
import moe.ouom.neriplayer.data.model.comments.CommentPlatform
import moe.ouom.neriplayer.data.model.comments.CommentReplyTarget
import moe.ouom.neriplayer.data.model.comments.CommentSort
import moe.ouom.neriplayer.data.model.comments.CommentSource
import moe.ouom.neriplayer.data.model.comments.SongComment
import moe.ouom.neriplayer.platform.comments.CommentApiException
import moe.ouom.neriplayer.platform.comments.CommentMemoryCache
import moe.ouom.neriplayer.platform.comments.getCommentJson
import moe.ouom.neriplayer.platform.comments.mapper.parseQqCommentPage
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.json.JSONObject

/**
 * QQ 音乐评论仓库（匿名可读，只支持查看）。
 *
 * - 列表：`fcg_global_comment_h5.fcg`，`cmd=6` 热门、`cmd=8` 最新，`pagenum` 从 0 开始；
 *   接口的 `topid` 必须是数字 songId，而歌曲对象通常只有 songmid，因此先用
 *   `get_song_detail_yqq` 把 songmid 解析成数字 id 并按 songmid 缓存；
 * - 楼中楼：接口只把预览回复放在一级评论的 `middlecommentcontent` 里，没有独立的分页接口，
 *   仓库在一次列表解析后把预览回复按根评论 id 缓存，展开时直接展示这份预览。
 */
class QqCommentRepository(
    private val cache: CommentMemoryCache,
    private val client: OkHttpClient
) : CommentRepository {

    override val platform: CommentPlatform = CommentPlatform.QQ

    private val songIds = object : LinkedHashMap<String, Long>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
            size > MAX_SONG_IDS
    }
    private val previewReplies = object : LinkedHashMap<String, List<SongComment>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<SongComment>>?): Boolean =
            size > MAX_PREVIEW_ROOTS
    }

    override suspend fun cachedComments(
        source: CommentSource,
        pageSize: Int,
        sort: CommentSort
    ): CommentPage? {
        require(source.platform == platform)
        return cache.get(platform.name, source.resourceId, 1, sort, pageSize)
    }

    override suspend fun loadComments(
        source: CommentSource,
        page: Int,
        pageSize: Int,
        forceRefresh: Boolean,
        sort: CommentSort,
        cursor: String?
    ): CommentPage {
        require(source.platform == platform && page > 0)
        require(sort in CommentSort.supportedBy(platform))
        val songId = resolveSongId(source)
        if (!forceRefresh) {
            cache.get(platform.name, source.resourceId, page, sort, pageSize, cursor)?.let { return it }
        }
        NPLogger.d(TAG, "load comments: platform=QQ, resourceId=${source.resourceId}, page=$page")
        val url = "https://c.y.qq.com/base/fcgi-bin/fcg_global_comment_h5.fcg".toHttpUrl().newBuilder()
            .addQueryParameter("g_tk", "5381")
            .addQueryParameter("loginUin", "0")
            .addQueryParameter("hostUin", "0")
            .addQueryParameter("format", "json")
            .addQueryParameter("inCharset", "utf8")
            .addQueryParameter("outCharset", "utf-8")
            .addQueryParameter("notice", "0")
            .addQueryParameter("platform", "yqq.json")
            .addQueryParameter("needNewCode", "0")
            .addQueryParameter("cid", "205360772")
            .addQueryParameter("reqtype", "2")
            .addQueryParameter("biztype", "1")
            .addQueryParameter("topid", songId.toString())
            .addQueryParameter("cmd", if (sort == CommentSort.HOT) "6" else "8")
            .addQueryParameter("needmusiccrit", "0")
            .addQueryParameter("pagenum", (page - 1).toString())
            .addQueryParameter("pagesize", pageSize.toString())
            .build()
        val root = client.getCommentJson(
            url.toString(),
            mapOf("Referer" to "https://y.qq.com/", "User-Agent" to WEB_UA)
        )
        val result = parseQqCommentPage(root, page, pageSize)
        rememberPreviews(result.comments)
        if (forceRefresh && page == 1) cache.invalidate(platform.name, source.resourceId)
        cache.put(platform.name, source.resourceId, page, result, sort, pageSize, cursor)
        return result
    }

    override suspend fun loadReplies(
        source: CommentSource,
        rootId: String,
        page: Int,
        pageSize: Int,
        cursor: String?
    ): CommentPage {
        require(source.platform == platform && page > 0)
        val previews = synchronized(previewReplies) { previewReplies[rootId] }.orEmpty()
        return CommentPage(
            comments = if (page == 1) previews else emptyList(),
            page = page,
            pageSize = pageSize,
            total = null,
            hasMore = false
        )
    }

    override suspend fun setLiked(source: CommentSource, commentId: String, liked: Boolean) {
        throw readOnly()
    }

    override suspend fun sendComment(
        source: CommentSource,
        content: String,
        target: CommentReplyTarget?
    ) {
        throw readOnly()
    }

    private suspend fun resolveSongId(source: CommentSource): Long {
        val raw = source.secondaryId?.trim().orEmpty()
        // 来源解析时若已知数字 songId 会直接作为 resourceId（secondaryId 为空）
        if (raw.isEmpty()) return source.resourceId
        raw.toLongOrNull()?.takeIf { it > 0L }?.let { return it }
        synchronized(songIds) { songIds[raw]?.let { return it } }
        val payload = JSONObject()
            .put("comm", JSONObject().put("ct", 24).put("cv", 0).put("uin", "0"))
            .put(
                "req_1",
                JSONObject()
                    .put("module", "music.pf_song_detail_svr")
                    .put("method", "get_song_detail_yqq")
                    .put("param", JSONObject().put("song_mid", raw).put("song_type", 0))
            )
            .toString()
        val url = "https://u.y.qq.com/cgi-bin/musicu.fcg".toHttpUrl().newBuilder()
            .addQueryParameter("format", "json")
            .addQueryParameter("data", payload)
            .build()
        val root = client.getCommentJson(
            url.toString(),
            mapOf("Referer" to "https://y.qq.com/", "User-Agent" to WEB_UA)
        )
        val node = root.optJSONObject("req_1")
        val songId = node?.optJSONObject("data")?.optJSONObject("track_info")?.optLong("id", 0L) ?: 0L
        if (songId <= 0L) {
            throw CommentApiException(
                code = node?.optInt("code", -1) ?: -1,
                reason = CommentError.NOT_FOUND,
                message = "QQ song detail did not return numeric id"
            )
        }
        synchronized(songIds) { songIds[raw] = songId }
        return songId
    }

    private fun rememberPreviews(comments: List<SongComment>) {
        val withPreviews = comments.filter { it.previewReplies.isNotEmpty() }
        if (withPreviews.isEmpty()) return
        synchronized(previewReplies) {
            for (comment in withPreviews) {
                previewReplies[comment.id] = comment.previewReplies
            }
        }
    }

    private fun readOnly(): CommentApiException =
        CommentApiException(-1, CommentError.API, "QQ comments are read-only in this app")

    private companion object {
        const val TAG = "NERI-QqComment"
        const val MAX_SONG_IDS = 64
        const val MAX_PREVIEW_ROOTS = 128
        const val WEB_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    }
}
