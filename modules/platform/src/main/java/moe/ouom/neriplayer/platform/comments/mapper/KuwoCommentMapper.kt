package moe.ouom.neriplayer.platform.comments.mapper

import moe.ouom.neriplayer.common.json.mapObjectsNotNull
import moe.ouom.neriplayer.data.model.comments.CommentError
import moe.ouom.neriplayer.data.model.comments.CommentImage
import moe.ouom.neriplayer.data.model.comments.CommentPage
import moe.ouom.neriplayer.data.model.comments.CommentPlatform
import moe.ouom.neriplayer.data.model.comments.CommentQuote
import moe.ouom.neriplayer.data.model.comments.CommentSort
import moe.ouom.neriplayer.data.model.comments.SongComment
import moe.ouom.neriplayer.platform.comments.CommentApiException
import org.json.JSONArray
import org.json.JSONObject

/**
 * 酷我评论 JSON (`ncomment.kuwo.cn/com.s`) -> 统一评论模型。
 *
 * - `type=get_comment`：最新评论，`comments` + `comments_counts`，按 `start` 翻页；
 * - `type=get_rec_comment`：热门评论，`hot_comments` + `hot_comments_counts`（数量少，不翻页）；
 * - 每条评论的 `child_comments` 是楼中楼预览（带 `child_comment_count`），
 *   酷我没有公开的楼中楼分页接口，因此预览回复由仓库层按根评论缓存后展示。
 */
internal fun parseKuwoCommentPage(
    root: JSONObject,
    page: Int,
    pageSize: Int,
    sort: CommentSort
): CommentPage {
    val code = root.optString("code").trim()
    val result = root.optString("result").trim()
    if (code != "200" || (result.isNotEmpty() && !result.equals("ok", ignoreCase = true))) {
        val numeric = code.toIntOrNull() ?: -1
        throw CommentApiException(
            code = numeric,
            reason = kuwoCommentError(numeric, code, result),
            message = "Kuwo comment API failed: code=$code, result=$result"
        )
    }
    val isHot = sort == CommentSort.HOT
    val array = if (isHot) root.optJSONArray("hot_comments") else root.optJSONArray("comments")
    val comments = array?.mapObjectsNotNull { parseKuwoComment(it) }.orEmpty()
    val total = (if (isHot) root.optString("hot_comments_counts") else root.optString("comments_counts"))
        .trim().toLongOrNull()?.takeIf { it >= 0L }
    val hasMore = if (isHot) {
        // 热门列表只返回服务端挑选的少量评论，接口不支持 start 翻页
        false
    } else {
        val loadedThrough = (page.toLong() - 1L) * pageSize + comments.size
        total?.let { loadedThrough < it } ?: (comments.size >= pageSize)
    }
    return CommentPage(
        comments = comments,
        page = page,
        pageSize = pageSize,
        total = total,
        hasMore = hasMore
    )
}

private fun parseKuwoComment(item: JSONObject): SongComment? {
    val id = item.optString("id").trim()
    if (id.isEmpty()) return null
    val username = cleanCommentText(item.optString("u_name")).trim()
    val siblings = item.optJSONArray("child_comments")
    val previewReplies = siblings
        ?.mapObjectsNotNull { child -> parseKuwoReply(child, id, username, siblings) }
        .orEmpty()
    val childCount = item.optString("child_comment_count").trim().toLongOrNull()
    val replyCount = childCount ?: previewReplies.size.takeIf { it > 0 }?.toLong()
    val imageUrl = normalizeCommentMediaUrl(item.optString("mpic"))
    return SongComment(
        id = id,
        userId = item.optString("u_id").trim().takeIf { it.isNotEmpty() && it != "0" },
        username = username,
        avatarUrl = normalizeCommentMediaUrl(item.optString("u_pic")),
        content = cleanCommentText(item.optString("msg")),
        likeCount = item.optString("like_num").trim().toLongOrNull() ?: 0L,
        replyCount = replyCount,
        createTime = parseCommentSeconds(item.optString("time")),
        platform = CommentPlatform.KUWO,
        userLevel = null,
        isLiked = item.optString("is_like").trim().equals("true", ignoreCase = true),
        previewReplies = previewReplies,
        rootId = null,
        images = if (imageUrl != null) listOf(CommentImage(url = imageUrl)) else emptyList()
    )
}

private fun parseKuwoReply(
    item: JSONObject,
    rootId: String,
    rootUsername: String,
    siblings: JSONArray
): SongComment? {
    val id = item.optString("id").trim()
    if (id.isEmpty()) return null
    val repliedId = item.optString("be_replied_commentId").trim()
    val quotedName = if (repliedId.isNotEmpty()) {
        findKuwoUsername(siblings, repliedId).ifEmpty { if (repliedId == rootId) rootUsername else "" }
    } else {
        ""
    }
    val quotes = if (repliedId.isNotEmpty()) {
        listOf(CommentQuote(username = quotedName, content = ""))
    } else {
        emptyList()
    }
    val imageUrl = normalizeCommentMediaUrl(item.optString("mpic"))
    return SongComment(
        id = id,
        userId = item.optString("u_id").trim().takeIf { it.isNotEmpty() && it != "0" },
        username = cleanCommentText(item.optString("u_name")).trim(),
        avatarUrl = normalizeCommentMediaUrl(item.optString("u_pic")),
        content = cleanCommentText(item.optString("msg")),
        likeCount = item.optString("like_num").trim().toLongOrNull() ?: 0L,
        replyCount = null,
        createTime = parseCommentSeconds(item.optString("time")),
        platform = CommentPlatform.KUWO,
        userLevel = null,
        isLiked = item.optString("is_like").trim().equals("true", ignoreCase = true),
        quotedComments = quotes,
        rootId = rootId,
        images = if (imageUrl != null) listOf(CommentImage(url = imageUrl)) else emptyList()
    )
}

private fun findKuwoUsername(siblings: JSONArray, targetId: String): String {
    for (index in 0 until siblings.length()) {
        val sibling = siblings.optJSONObject(index) ?: continue
        if (sibling.optString("id").trim() == targetId) {
            return cleanCommentText(sibling.optString("u_name")).trim()
        }
    }
    return ""
}

internal fun kuwoCommentError(code: Int, raw: String = "", result: String = ""): CommentError = when {
    code == 403 || raw == "403" -> CommentError.PERMISSION
    code == 404 -> CommentError.NOT_FOUND
    code in 500..599 || result.equals("fail", ignoreCase = true) -> CommentError.SERVER
    else -> CommentError.API
}
