package moe.ouom.neriplayer.platform.comments.mapper

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** 评论图片/头像地址归一化：补齐协议、统一升级为 https，空值与 "null" 返回 null。 */
internal fun normalizeCommentMediaUrl(raw: String?): String? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty() || text == "null") return null
    val withScheme = when {
        text.startsWith("//") -> "https:$text"
        text.startsWith("http://") -> "https://${text.removePrefix("http://")}"
        else -> text
    }
    return withScheme.takeIf { it.startsWith("https://") || it.startsWith("http://") }
}

/** 评论正文基础实体还原（各平台接口都会零星返回 HTML 实体）。 */
internal fun cleanCommentText(raw: String): String = raw
    .replace("&amp;", "&")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace("&#x27;", "'")
    .replace("&nbsp;", " ")

/** Unix 秒字符串/数字 -> 毫秒时间戳。 */
internal fun parseCommentSeconds(raw: String?): Long? =
    raw?.trim()?.toLongOrNull()?.takeIf { it > 0L }?.times(1000L)

/**
 * 优先使用接口给出的 Unix 秒时间戳；缺失时再用 "yyyy-MM-dd HH:mm:ss"（北京时间）兜底。
 */
internal fun parseCommentTimestamp(seconds: Long, fallbackText: String = ""): Long? {
    if (seconds > 0L) return seconds * 1000L
    val text = fallbackText.trim()
    if (text.isEmpty()) return null
    return try {
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        format.timeZone = TimeZone.getTimeZone("GMT+8")
        format.parse(text)?.time?.takeIf { it > 0L }
    } catch (_: Exception) {
        null
    }
}
