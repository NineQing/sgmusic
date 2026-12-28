package moe.ouom.neriplayer.platform.comments

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.ouom.neriplayer.data.model.comments.CommentError
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * 评论接口的公共 GET 请求：把网络/HTTP/JSON 异常统一转换成 [CommentApiException]，
 * 让各平台仓库只需要关心业务字段。
 */
internal suspend fun OkHttpClient.getCommentJson(
    url: String,
    headers: Map<String, String> = emptyMap()
): JSONObject = withContext(Dispatchers.IO) {
    val builder = Request.Builder().url(url).get()
    for ((name, value) in headers) {
        builder.header(name, value)
    }
    try {
        newCall(builder.build()).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) {
                val reason = when (response.code) {
                    401, 403 -> CommentError.PERMISSION
                    404 -> CommentError.NOT_FOUND
                    in 500..599 -> CommentError.SERVER
                    else -> CommentError.API
                }
                throw CommentApiException(response.code, reason, "Comment HTTP failed: ${response.code}")
            }
            if (body.isBlank()) {
                throw CommentApiException(-1, CommentError.API, "Empty comment response")
            }
            try {
                JSONObject(body)
            } catch (_: Exception) {
                throw CommentApiException(-1, CommentError.API, "Invalid comment JSON")
            }
        }
    } catch (error: CommentApiException) {
        throw error
    } catch (error: IOException) {
        throw CommentApiException(
            code = -1,
            reason = CommentError.NETWORK,
            message = "Comment network failed: ${error.javaClass.simpleName}"
        )
    }
}
