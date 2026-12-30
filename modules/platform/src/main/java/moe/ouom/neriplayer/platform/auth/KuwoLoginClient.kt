package moe.ouom.neriplayer.platform.auth

/*
 * NeriPlayer - A unified Android player for streaming music and videos from multiple online platforms.
 * Copyright (C) 2025-2025 NeriPlayer developers
 * https://github.com/cwuom/NeriPlayer
 *
 * This software is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 3 of the License, or
 * (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this software. If not, see <https://www.gnu.org/licenses/>.
 *
 * File: moe.ouom.neriplayer.platform.auth/KuwoLoginClient
 * Created: 2026/12/30
 *
 * 酷我账号密码登录协议（对照酷我官网登录脚本实现）：
 *   1) GET  https://wapi.kuwo.cn/api/common/captcha/getcode
 *      → { code:200, data:{ img:"data:image/png;base64,…", token } }
 *   2) POST https://wapi.kuwo.cn/api/www/login/loginByKw（JSON）
 *      { uname, password, verifyCode, verifyCodeToken }
 *      → code 200：data.data.cookies（登录 cookie 键值表）
 *      → code -10001：用户名或密码错误；-102：验证码错误
 *   请求体必须是 JSON（表单编码返回 415），不需要 csrf / kw_token 头。
 */

import java.io.IOException
import moe.ouom.neriplayer.common.logging.NPLogger
import moe.ouom.neriplayer.network.proxy.DynamicProxySelector
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

class KuwoLoginClient {
    private val http = OkHttpClient.Builder()
        .proxySelector(DynamicProxySelector)
        .build()

    /** 图形验证码：token 随登录请求回传，imageDataUri 是 data:image/png;base64,… */
    data class Captcha(val token: String, val imageDataUri: String)

    sealed class LoginResult {
        data class Success(val cookies: Map<String, String>) : LoginResult()

        /** captchaInvalid 为 true 时需要刷新验证码后重试。 */
        data class Failure(
            val code: Int,
            val message: String,
            val captchaInvalid: Boolean
        ) : LoginResult()
    }

    /** 拉取图形验证码；失败返回 null。应在 IO 线程调用。 */
    fun fetchCaptcha(): Captcha? = runCatching {
        val request = Request.Builder()
            .url(CAPTCHA_URL)
            .header("User-Agent", UA)
            .header("Referer", REFERER)
            .header("Accept", ACCEPT)
            .get()
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val json = JSONObject(response.body.string())
            val code = json.optInt("code", -1)
            if (code != 200) throw IOException("code=$code")
            val data = json.optJSONObject("data") ?: throw IOException("no data")
            val token = data.optString("token").trim()
            val img = data.optString("img").trim()
            if (token.isEmpty() || img.isEmpty()) throw IOException("missing token/img")
            Captcha(token = token, imageDataUri = img)
        }
    }.onFailure {
        NPLogger.w(TAG, "fetchCaptcha failed: ${it.message}")
    }.getOrNull()

    /** 账号密码登录；应在 IO 线程调用。 */
    fun login(
        uname: String,
        password: String,
        verifyCode: String,
        verifyCodeToken: String
    ): LoginResult {
        val body = JSONObject()
            .put("uname", uname)
            .put("password", password)
            .put("verifyCode", verifyCode)
            .put("verifyCodeToken", verifyCodeToken)
            .toString()
        val request = Request.Builder()
            .url(LOGIN_URL)
            .header("User-Agent", UA)
            .header("Referer", REFERER)
            .header("Origin", "https://www.kuwo.cn")
            .header("Accept", ACCEPT)
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return runCatching {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                parseLoginResponse(JSONObject(response.body.string()))
            }
        }.getOrElse { error ->
            NPLogger.w(TAG, "login failed: ${error.message}")
            LoginResult.Failure(
                code = Int.MIN_VALUE,
                message = "网络异常：${error.message ?: error.javaClass.simpleName}",
                captchaInvalid = false
            )
        }
    }

    private fun parseLoginResponse(json: JSONObject): LoginResult {
        val code = json.optInt("code", -1)
        if (code != 200) {
            val captchaInvalid = code == CODE_CAPTCHA_ERROR
            return LoginResult.Failure(
                code = code,
                message = messageFor(code, json.optString("msg")),
                captchaInvalid = captchaInvalid
            )
        }
        val cookiesObj = json.optJSONObject("data")?.optJSONObject("cookies")
            ?: return LoginResult.Failure(200, "登录成功但未返回登录凭证", false)
        val cookies = buildMap {
            for (key in cookiesObj.keys()) {
                val raw = cookiesObj.opt(key)
                val value = if (raw == null || raw === JSONObject.NULL) "" else raw.toString().trim()
                if (key.isNotBlank() && value.isNotEmpty() && value != "null") put(key, value)
            }
        }
        if (cookies.isEmpty()) {
            return LoginResult.Failure(200, "登录成功但未返回登录凭证", false)
        }
        return LoginResult.Success(cookies)
    }

    private fun messageFor(code: Int, msg: String): String = when (code) {
        CODE_WRONG_CREDENTIALS -> "用户名或密码错误，请重新输入"
        CODE_CAPTCHA_ERROR -> "验证码错误，请重新输入"
        else -> msg.ifBlank { "系统忙，请稍后再试" }
    }

    private companion object {
        const val TAG = "NERI-KuwoLogin"
        const val CAPTCHA_URL = "https://wapi.kuwo.cn/api/common/captcha/getcode"
        const val LOGIN_URL = "https://wapi.kuwo.cn/api/www/login/loginByKw"
        const val REFERER = "https://www.kuwo.cn/"
        const val ACCEPT = "application/json, text/plain, */*"
        const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        const val CODE_WRONG_CREDENTIALS = -10001
        const val CODE_CAPTCHA_ERROR = -102
        val JSON_MEDIA_TYPE = "application/json;charset=UTF-8".toMediaType()
    }
}
