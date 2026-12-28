package moe.ouom.neriplayer.platform.comments.mapper

import moe.ouom.neriplayer.common.json.mapObjectsNotNull
import moe.ouom.neriplayer.data.model.comments.CommentError
import moe.ouom.neriplayer.data.model.comments.CommentImage
import moe.ouom.neriplayer.data.model.comments.CommentPage
import moe.ouom.neriplayer.data.model.comments.CommentPlatform
import moe.ouom.neriplayer.data.model.comments.CommentQuote
import moe.ouom.neriplayer.data.model.comments.SongComment
import moe.ouom.neriplayer.platform.comments.CommentApiException
import org.json.JSONObject

/**
 * 酷狗评论 JSON (`m.comment.service.kugou.com/r/v1/rank/{newest|topliked}` 与
 * `comment.service.kugou.com?r=commentsv2/getReplyWithLike`) -> 统一评论模型。
 *
 * 字段：`err_code` 为 0 表示成功；`list` 为评论数组；`count` 为主列表总数；
 * 回复接口总数在 `comments_num`。单条评论字段在列表与回复接口中一致：
 * `id` / `content` / `user_name` / `user_pic` / `like.likenum` / `score` (Unix 秒) /
 * `reply_num` / `images` / `puser` + `pcontent` (回复对象) / `replys` (热门评论预览回复)。
 */
internal fun parseKugouCommentPage(root: JSONObject, page: Int, pageSize: Int): CommentPage {
    ensureKugouSuccess(root)
    val comments = root.optJSONArray("list")
        ?.mapObjectsNotNull { parseKugouComment(it, parentId = null) }
        .orEmpty()
    val total = root.optString("count").trim().toLongOrNull()?.takeIf { it >= 0L }
    val loadedThrough = (page.toLong() - 1L) * pageSize + comments.size
    val hasMore = total?.let { loadedThrough < it } ?: (comments.size >= pageSize)
    return CommentPage(
        comments = comments,
        page = page,
        pageSize = pageSize,
        total = total,
        hasMore = hasMore
    )
}

internal fun parseKugouReplyPage(
    root: JSONObject,
    rootId: String,
    page: Int,
    pageSize: Int
): CommentPage {
    ensureKugouSuccess(root)
    val comments = root.optJSONArray("list")
        ?.mapObjectsNotNull { parseKugouComment(it, parentId = rootId) }
        .orEmpty()
    val total = root.optString("comments_num").trim().toLongOrNull()?.takeIf { it >= 0L }
    val loadedThrough = (page.toLong() - 1L) * pageSize + comments.size
    val hasMore = total?.let { loadedThrough < it } ?: (comments.size >= pageSize)
    return CommentPage(
        comments = comments,
        page = page,
        pageSize = pageSize,
        total = total,
        hasMore = hasMore
    )
}

private fun ensureKugouSuccess(root: JSONObject) {
    val errCode = root.optInt("err_code", -1)
    if (errCode != 0) {
        throw CommentApiException(
            code = errCode,
            reason = kugouCommentError(errCode),
            message = "Kugou comment API failed: err_code=$errCode"
        )
    }
}

private fun parseKugouComment(item: JSONObject, parentId: String?): SongComment? {
    val id = item.optString("id").trim()
    if (id.isEmpty()) return null
    val content = cleanCommentText(item.optString("content"))
    val isReply = item.optInt("is_reply", if (parentId != null) 1 else 0) == 1
    val rootId = parentId ?: item.optString("tid").trim().takeIf { isReply && it.isNotEmpty() }
    val likeObject = item.optJSONObject("like")
    val likeCount = likeObject?.optString("likenum")?.trim()?.toLongOrNull()
        ?: likeObject?.optLong("count", 0L)
        ?: item.optString("like").trim().toLongOrNull()
        ?: 0L
    val previewReplies = if (isReply) {
        emptyList()
    } else {
        item.optJSONArray("replys")
            ?.mapObjectsNotNull { parseKugouComment(it, parentId = id) }
            .orEmpty()
    }
    val replyNum = item.optString("reply_num").trim().toLongOrNull()
    val commentsNum = item.optString("comments_num").trim().toLongOrNull()
    val replyCount = if (isReply) {
        null
    } else {
        replyNum?.takeIf { it >= 0L }
            ?: commentsNum?.takeIf { it > 0L }
            ?: previewReplies.size.takeIf { it > 0 }?.toLong()
    }
    val pcontent = cleanCommentText(item.optString("pcontent"))
    val quotedComments = if (pcontent.isNotBlank()) {
        listOf(
            CommentQuote(
                username = cleanCommentText(item.optString("puser")).trim(),
                content = pcontent
            )
        )
    } else {
        emptyList()
    }
    val userId = item.optString("user_id").trim().takeIf { it.isNotEmpty() && it != "0" }
    return SongComment(
        id = id,
        userId = userId,
        username = cleanCommentText(item.optString("user_name")).trim(),
        avatarUrl = normalizeCommentMediaUrl(item.optString("user_pic")),
        content = content,
        likeCount = likeCount,
        replyCount = replyCount,
        createTime = parseCommentTimestamp(item.optLong("score", 0L), item.optString("addtime")),
        platform = CommentPlatform.KUGOU,
        userLevel = parseKugouUserLevel(item),
        isLiked = likeObject?.optBoolean("haslike", false) ?: false,
        quotedComments = quotedComments,
        previewReplies = previewReplies,
        rootId = rootId,
        images = parseKugouImages(item)
    )
}

private fun parseKugouImages(item: JSONObject): List<CommentImage> =
    item.optJSONArray("images")
        ?.mapObjectsNotNull { image ->
            val url = normalizeCommentMediaUrl(image.optString("url"))
                ?: return@mapObjectsNotNull null
            CommentImage(
                url = url,
                width = image.optInt("width", 0),
                height = image.optInt("height", 0)
            )
        }
        .orEmpty()

/** 酷狗评论的 `uinfo[].v` 形如 `LV.7`，只取能解析成数字的等级。 */
private fun parseKugouUserLevel(item: JSONObject): Int? {
    val uinfo = item.optJSONArray("uinfo") ?: return null
    for (index in 0 until uinfo.length()) {
        val raw = uinfo.optJSONObject(index)?.optString("v").orEmpty().trim()
        if (raw.startsWith("LV.", ignoreCase = true)) {
            return raw.substring(3).toIntOrNull()
        }
    }
    return null
}

internal fun kugouCommentError(code: Int): CommentError = when (code) {
    0 -> CommentError.API
    60102 -> CommentError.NOT_FOUND
    in 500..599 -> CommentError.SERVER
    else -> CommentError.API
}
