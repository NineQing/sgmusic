package moe.ouom.neriplayer.platform.comments.mapper

import moe.ouom.neriplayer.common.json.mapObjectsNotNull
import moe.ouom.neriplayer.data.model.comments.CommentEmote
import moe.ouom.neriplayer.data.model.comments.CommentError
import moe.ouom.neriplayer.data.model.comments.CommentPage
import moe.ouom.neriplayer.data.model.comments.CommentPlatform
import moe.ouom.neriplayer.data.model.comments.CommentQuote
import moe.ouom.neriplayer.data.model.comments.SongComment
import moe.ouom.neriplayer.platform.comments.CommentApiException
import org.json.JSONObject

/**
 * QQ 音乐评论 JSON (`fcg_global_comment_h5.fcg`) -> 统一评论模型。
 *
 * - `code == 0` 且 `allow_comment == 0` 判定为评论区已关闭；
 * - 一级评论正文在 `rootcommentcontent`，昵称在 `nick`，点赞在 `praisenum`；
 * - 楼中楼只随一级评论返回在 `middlecommentcontent`（每条包含 `subcommentid` /
 *   `subcommentcontent` / `replynick` / `replyednick`），没有独立的时间与点赞字段，
 *   也没有独立的回复分页接口，因此作为预览回复展示。
 */
internal fun parseQqCommentPage(root: JSONObject, page: Int, pageSize: Int): CommentPage {
    val code = root.optInt("code", -1)
    val subcode = root.optInt("subcode", 0)
    if (code != 0 || subcode != 0) {
        throw CommentApiException(code, qqCommentError(code), "QQ comment API failed: code=$code, subcode=$subcode")
    }
    if (root.has("allow_comment") && root.optInt("allow_comment", 1) == 0) {
        throw CommentApiException(0, CommentError.CLOSED, "QQ comments are disabled")
    }
    val comment = root.optJSONObject("comment")
    val list = comment?.optJSONArray("commentlist")
    val comments = list?.mapObjectsNotNull { parseQqComment(it) }.orEmpty()
    val total = comment?.optString("commenttotal")?.trim()?.toLongOrNull()?.takeIf { it >= 0L }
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

private fun parseQqComment(item: JSONObject): SongComment? {
    val id = item.optString("commentid").ifBlank { item.optString("rootcommentid") }.trim()
    if (id.isEmpty()) return null
    val content = cleanCommentText(
        item.optString("rootcommentcontent").ifBlank { item.optString("content") }
    )
    val middle = item.optJSONArray("middlecommentcontent")
    val previewReplies = middle?.mapObjectsNotNull { parseQqReply(it, id) }.orEmpty()
    val seconds = item.optLong("time", 0L)
    val userId = item.optString("uin").trim().takeIf { it.isNotEmpty() }
        ?: item.optString("encrypt_uin").trim().takeIf { it.isNotEmpty() }
    return SongComment(
        id = id,
        userId = userId,
        username = item.optString("nick").trim()
            .ifBlank { item.optString("rootcommentnick").trim().trimStart('@') },
        avatarUrl = normalizeCommentMediaUrl(item.optString("avatarurl")),
        content = content,
        likeCount = item.optString("praisenum").trim().toLongOrNull() ?: item.optLong("praisenum", 0L),
        replyCount = previewReplies.size.toLong(),
        createTime = parseCommentTimestamp(seconds),
        platform = CommentPlatform.QQ,
        userLevel = null,
        isLiked = item.optInt("ispraise", 0) == 1,
        previewReplies = previewReplies,
        rootId = null,
        emotes = parseQqEmotes(content)
    )
}

private fun parseQqReply(item: JSONObject, rootId: String): SongComment? {
    val id = item.optString("subcommentid").trim()
    if (id.isEmpty()) return null
    val content = cleanCommentText(item.optString("subcommentcontent"))
    val repliedNick = item.optString("replyednick").trim().trimStart('@')
    val quotes = if (repliedNick.isNotEmpty()) {
        listOf(CommentQuote(username = repliedNick, content = ""))
    } else {
        emptyList()
    }
    val userId = item.optString("replyuin").trim().takeIf { it.isNotEmpty() }
        ?: item.optString("encrypt_replyuin").trim().takeIf { it.isNotEmpty() }
    return SongComment(
        id = id,
        userId = userId,
        username = item.optString("replynick").trim().trimStart('@'),
        avatarUrl = null,
        content = content,
        likeCount = 0L,
        replyCount = null,
        createTime = null,
        platform = CommentPlatform.QQ,
        userLevel = null,
        isLiked = false,
        quotedComments = quotes,
        rootId = rootId,
        emotes = parseQqEmotes(content)
    )
}

/**
 * QQ 音乐表情标记 `[em]e400136[/em]` -> 官方 Qzone 表情图
 * (`https://qzonestyle.gtimg.cn/qzone/em/e400136.png`)。
 * 只识别 `[em]e<数字>[/em]` 形式，其余标记保持纯文本。
 */
internal fun parseQqEmotes(content: String): List<CommentEmote> {
    if (content.indexOf("[em]") < 0) return emptyList()
    var result: List<CommentEmote> = emptyList()
    var cursor = 0
    while (cursor < content.length) {
        val start = content.indexOf("[em]", cursor)
        if (start < 0) break
        val bodyStart = start + 4
        val close = content.indexOf("[/em]", bodyStart)
        if (close < 0) break
        val emoteId = content.substring(bodyStart, close).trim()
        val valid = emoteId.length >= 2 && emoteId[0] == 'e' &&
            emoteId.substring(1).all { it in '0'..'9' }
        if (valid) {
            val token = content.substring(start, close + 5)
            if (result.none { it.placeholder == token }) {
                result = result + CommentEmote(
                    placeholder = token,
                    url = "https://qzonestyle.gtimg.cn/qzone/em/$emoteId.png"
                )
            }
        }
        cursor = close + 5
    }
    return result
}

internal fun qqCommentError(code: Int): CommentError = when (code) {
    -1, 1000, 1001, 1002, 1003 -> CommentError.PERMISSION
    in 500..599 -> CommentError.SERVER
    else -> CommentError.API
}
