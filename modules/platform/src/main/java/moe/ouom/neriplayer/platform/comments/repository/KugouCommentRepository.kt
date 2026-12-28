package moe.ouom.neriplayer.platform.comments.repository

import java.security.MessageDigest
import java.util.Locale
import moe.ouom.neriplayer.common.logging.NPLogger
import moe.ouom.neriplayer.data.model.comments.CommentError
import moe.ouom.neriplayer.data.model.comments.CommentPage
import moe.ouom.neriplayer.data.model.comments.CommentPlatform
import moe.ouom.neriplayer.data.model.comments.CommentReplyTarget
import moe.ouom.neriplayer.data.model.comments.CommentSort
import moe.ouom.neriplayer.data.model.comments.CommentSource
import moe.ouom.neriplayer.platform.comments.CommentApiException
import moe.ouom.neriplayer.platform.comments.CommentMemoryCache
import moe.ouom.neriplayer.platform.comments.getCommentJson
import moe.ouom.neriplayer.platform.comments.mapper.parseKugouCommentPage
import moe.ouom.neriplayer.platform.comments.mapper.parseKugouReplyPage
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

/**
 * 酷狗评论仓库（匿名可读，只支持查看）。
 *
 * - 列表：`m.comment.service.kugou.com/r/v1/rank/{topliked|newest}`，需要 android 签名
 *   `md5(SALT + 按键排序拼接 + SALT)`；参数 `childrenid` 是数字 audio_id，`extdata`/`schash` 是 32 位 hash；
 * - 账号歌单里的歌曲只有 hash 时，先用 `m.kugou.com/app/i/getSongInfo.php?cmd=playInfo`
 *   按 hash 反查 audio_id 并缓存；
 * - 回复：`comment.service.kugou.com?r=commentsv2/getReplyWithLike`（无需签名），
 *   `childrenid` 同样是数字 audio_id，`tid` 为根评论 id，总数在 `comments_num`。
 */
class KugouCommentRepository(
    private val cache: CommentMemoryCache,
    private val client: OkHttpClient
) : CommentRepository {

    override val platform: CommentPlatform = CommentPlatform.KUGOU

    private val audioIds = object : LinkedHashMap<String, Long>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
            size > MAX_AUDIO_IDS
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
        val target = resolveTarget(source)
        if (!forceRefresh) {
            cache.get(platform.name, source.resourceId, page, sort, pageSize, cursor)?.let { return it }
        }
        NPLogger.d(TAG, "load comments: platform=KUGOU, resourceId=${source.resourceId}, page=$page")
        val params = LinkedHashMap<String, String>()
        params["dfid"] = "0"
        params["mid"] = "0"
        params["clienttime"] = System.currentTimeMillis().toString()
        params["uuid"] = "0"
        params["extdata"] = target.hash
        params["appid"] = "1005"
        params["code"] = KUGOU_COMMENT_CODE
        params["schash"] = target.hash
        params["clientver"] = "11409"
        params["p"] = page.toString()
        params["clienttoken"] = ""
        params["pagesize"] = pageSize.toString()
        params["ver"] = "10"
        params["kugouid"] = "0"
        val signature = kugouSignature(params)
        val rank = if (sort == CommentSort.HOT) "topliked" else "newest"
        val url = "http://m.comment.service.kugou.com/r/v1/rank/$rank".toHttpUrl().newBuilder().apply {
            for ((key, value) in params) addQueryParameter(key, value)
            addQueryParameter("signature", signature)
        }.build()
        val root = client.getCommentJson(url.toString(), mapOf("User-Agent" to MOBILE_UA))
        val result = parseKugouCommentPage(root, page, pageSize)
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
        val target = resolveTarget(source)
        val url = "http://comment.service.kugou.com/index.php".toHttpUrl().newBuilder()
            .addQueryParameter("r", "commentsv2/getReplyWithLike")
            .addQueryParameter("code", KUGOU_COMMENT_CODE)
            .addQueryParameter("p", page.toString())
            .addQueryParameter("pagesize", pageSize.toString())
            .addQueryParameter("ver", "1.01")
            .addQueryParameter("clientver", "8373")
            .addQueryParameter("kugouid", "0")
            .addQueryParameter("need_show_image", "1")
            .addQueryParameter("appid", "1001")
            .addQueryParameter("childrenid", target.audioId.toString())
            .addQueryParameter("tid", rootId)
            .build()
        val root = client.getCommentJson(url.toString(), mapOf("User-Agent" to COMMENT_UA))
        val result = parseKugouReplyPage(root, rootId, page, pageSize)
        if (result.hasMore && result.comments.isEmpty()) {
            throw CommentApiException(0, CommentError.API, "Kugou replies did not advance")
        }
        return result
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

    private suspend fun resolveTarget(source: CommentSource): KugouCommentTarget {
        val hash = source.secondaryId?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
            ?: throw CommentApiException(-1, CommentError.NOT_FOUND, "Kugou comment source has no hash")
        source.subResourceId?.takeIf { it > 0L }?.let { return KugouCommentTarget(hash, it) }
        synchronized(audioIds) { audioIds[hash]?.let { return KugouCommentTarget(hash, it) } }
        val url = "http://m.kugou.com/app/i/getSongInfo.php".toHttpUrl().newBuilder()
            .addQueryParameter("cmd", "playInfo")
            .addQueryParameter("hash", hash)
            .build()
        val root = client.getCommentJson(url.toString(), mapOf("User-Agent" to MOBILE_UA))
        val audioId = root.optString("audio_id").trim().toLongOrNull()?.takeIf { it > 0L }
            ?: throw CommentApiException(
                code = -1,
                reason = CommentError.NOT_FOUND,
                message = "Kugou song info did not return audio_id"
            )
        synchronized(audioIds) { audioIds[hash] = audioId }
        return KugouCommentTarget(hash, audioId)
    }

    private fun readOnly(): CommentApiException =
        CommentApiException(-1, CommentError.API, "Kugou comments are read-only in this app")

    private data class KugouCommentTarget(val hash: String, val audioId: Long)

    private companion object {
        const val TAG = "NERI-KugouComment"
        const val MAX_AUDIO_IDS = 64
        const val KUGOU_COMMENT_CODE = "fc4be23b4e972707f36b8a828a93ba8a"
        const val KUGOU_ANDROID_SALT = "OIlwieks28dk2k092lksi2UIkp"
        const val MOBILE_UA = "Android15-1070-11083-46-0-DiscoveryDRADProtocol-wifi"
        const val COMMENT_UA = "Android712-AndroidPhone-8983-18-0-COMMENT-wifi"

        fun kugouSignature(params: Map<String, String>): String {
            var joined = ""
            for (key in params.keys.sorted()) {
                joined += "$key=${params[key]}"
            }
            val raw = KUGOU_ANDROID_SALT + joined + KUGOU_ANDROID_SALT
            val digest = MessageDigest.getInstance("MD5").digest(raw.toByteArray(Charsets.UTF_8))
            return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
        }
    }
}
