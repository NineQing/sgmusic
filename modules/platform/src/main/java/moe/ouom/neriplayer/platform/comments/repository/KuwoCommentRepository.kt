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
import moe.ouom.neriplayer.platform.comments.mapper.parseKuwoCommentPage
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

/**
 * 酷我评论仓库（匿名可读，只支持查看）。
 *
 * - 最新评论：`type=get_comment`，`comments` + `comments_counts`，按 `start` 翻页；
 * - 热门评论：`type=get_rec_comment`，取 `hot_comments` + `hot_comments_counts`，不支持翻页；
 * - 楼中楼：接口只内嵌 `child_comments` 预览，没有公开的回复分页接口，展开时展示缓存预览。
 */
class KuwoCommentRepository(
    private val cache: CommentMemoryCache,
    private val client: OkHttpClient
) : CommentRepository {

    override val platform: CommentPlatform = CommentPlatform.KUWO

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
        if (!forceRefresh) {
            cache.get(platform.name, source.resourceId, page, sort, pageSize, cursor)?.let { return it }
        }
        NPLogger.d(TAG, "load comments: platform=KUWO, resourceId=${source.resourceId}, page=$page")
        val isHot = sort == CommentSort.HOT
        val url = "https://ncomment.kuwo.cn/com.s".toHttpUrl().newBuilder()
            .addQueryParameter("f", "web")
            .addQueryParameter("type", if (isHot) "get_rec_comment" else "get_comment")
            .addQueryParameter("aapiver", "1")
            .addQueryParameter("prod", "kwplayer_ar_10.5.2.0")
            .addQueryParameter("digest", "15")
            .addQueryParameter("sid", source.resourceId.toString())
            .addQueryParameter("start", if (isHot) "0" else ((page - 1) * pageSize).toString())
            .addQueryParameter("msgflag", "1")
            .addQueryParameter("count", pageSize.toString())
            .addQueryParameter("newver", "3")
            .addQueryParameter("uid", "0")
            .build()
        val root = client.getCommentJson(url.toString(), mapOf("User-Agent" to DALVIK_UA))
        val result = parseKuwoCommentPage(root, page, pageSize, sort)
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
        CommentApiException(-1, CommentError.API, "Kuwo comments are read-only in this app")

    private companion object {
        const val TAG = "NERI-KuwoComment"
        const val MAX_PREVIEW_ROOTS = 128
        const val DALVIK_UA = "Dalvik/2.1.0 (Linux; U; Android 9;)"
    }
}
