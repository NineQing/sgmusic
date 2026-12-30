package moe.ouom.neriplayer.activity.auth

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
 * File: moe.ouom.neriplayer.activity.auth/KuwoNativeLoginActivity
 * Created: 2026/12/30
 */

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.ouom.neriplayer.common.logging.NPLogger
import moe.ouom.neriplayer.core.di.AppContainer
import moe.ouom.neriplayer.platform.auth.KuwoLoginClient
import moe.ouom.neriplayer.ui.theme.NeriTheme
import moe.ouom.neriplayer.util.platform.lockPortraitIfPhone

/**
 * 酷我账号密码登录页（原生表单，不依赖 WebView）。
 *
 * 走酷我官网自己的登录接口：先取图形验证码，再提交 loginByKw，成功后把返回的
 * cookie 写进酷我 cookie 仓库。接口不可用时用页底的「改用网页登录」回到 WebView 流程。
 */
class KuwoNativeLoginActivity : ComponentActivity() {

    companion object {
        const val RESULT_SUCCESS = "result_success"
        private const val LOG_TAG = "NERI-KuwoNativeLogin"

        /** 注册 launcher 用的契约：返回是否登录成功。 */
        val contract = object : ActivityResultContract<Unit, Boolean>() {
            override fun createIntent(context: Context, input: Unit): Intent =
                Intent(context, KuwoNativeLoginActivity::class.java)

            override fun parseResult(resultCode: Int, intent: Intent?): Boolean =
                resultCode == RESULT_OK && intent?.getBooleanExtra(RESULT_SUCCESS, false) == true
        }
    }

    private val client = KuwoLoginClient()
    private var returned = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lockPortraitIfPhone()
        setResult(RESULT_OK, Intent().putExtra(RESULT_SUCCESS, false))
        setContent {
            NeriTheme(
                followSystemDark = true,
                forceDark = false,
                dynamicColor = false,
                seedColorHex = "6750A4"
            ) {
                KuwoLoginScreen(
                    onFetchCaptcha = { withContext(Dispatchers.IO) { client.fetchCaptcha() } },
                    onLogin = { uname, password, code, token ->
                        withContext(Dispatchers.IO) { client.login(uname, password, code, token) }
                    },
                    onSave = ::saveCookies,
                    onSuccess = ::finishSuccess,
                    onCancel = { finish() }
                )
            }
        }
    }

    /** 写入酷我 cookie 仓库；缺少关键登录凭证时返回 false。 */
    private fun saveCookies(cookies: Map<String, String>): Boolean {
        val repo = AppContainer.kuwoCookieRepo
        if (!repo.hasRequiredCookies(cookies)) {
            NPLogger.w(LOG_TAG, "login ok but credential cookie missing, keys=${cookies.keys}")
            return false
        }
        repo.saveCookies(cookies)
        NPLogger.d(LOG_TAG, "saved cookies: keys=${cookies.keys}")
        return true
    }

    private fun finishSuccess() {
        if (returned) return
        returned = true
        setResult(RESULT_OK, Intent().putExtra(RESULT_SUCCESS, true))
        finish()
    }
}

@Composable
private fun KuwoLoginScreen(
    onFetchCaptcha: suspend () -> KuwoLoginClient.Captcha?,
    onLogin: suspend (String, String, String, String) -> KuwoLoginClient.LoginResult,
    onSave: (Map<String, String>) -> Boolean,
    onSuccess: () -> Unit,
    onCancel: () -> Unit
) {
    var uname by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var verifyCode by remember { mutableStateOf("") }
    var captcha by remember { mutableStateOf<KuwoLoginClient.Captcha?>(null) }
    var captchaBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var captchaLoading by remember { mutableStateOf(true) }
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var captchaTrigger by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val webLoginLauncher = rememberLauncherForActivityResult(GenericWebLoginActivity.contract) { success ->
        if (success) onSuccess()
    }

    LaunchedEffect(captchaTrigger) {
        captchaLoading = true
        val result = onFetchCaptcha()
        captcha = result
        captchaBitmap = result?.let { decodeCaptcha(it.imageDataUri) }
        if (result == null) error = "验证码加载失败，请检查网络后点击验证码图片重试"
        captchaLoading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)
    ) {
        Text("酷我音乐登录", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(
            value = uname,
            onValueChange = { uname = it },
            label = { Text("用户名 / 邮箱 / 手机号") },
            singleLine = true,
            enabled = !submitting,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("密码") },
            singleLine = true,
            enabled = !submitting,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = verifyCode,
                onValueChange = { verifyCode = it },
                label = { Text("验证码") },
                singleLine = true,
                enabled = !submitting,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .width(132.dp)
                    .height(52.dp)
                    .clickable(enabled = !submitting) { captchaTrigger++ },
                contentAlignment = Alignment.Center
            ) {
                val bitmap = captchaBitmap
                when {
                    bitmap != null -> Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "图形验证码，点击刷新",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                    captchaLoading -> CircularProgressIndicator(
                        modifier = Modifier
                            .width(24.dp)
                            .height(24.dp)
                    )
                    else -> Text("点击刷新", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        val message = error
        if (message != null) {
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Button(
            onClick = {
                val token = captcha?.token ?: return@Button
                scope.launch {
                    submitting = true
                    error = null
                    when (val result = onLogin(uname.trim(), password, verifyCode.trim(), token)) {
                        is KuwoLoginClient.LoginResult.Success -> {
                            if (onSave(result.cookies)) {
                                onSuccess()
                            } else {
                                error = "登录成功，但未取得登录凭证" +
                                    "（返回字段：${result.cookies.keys.joinToString()}），请改用网页登录"
                                captchaTrigger++
                            }
                        }
                        is KuwoLoginClient.LoginResult.Failure -> {
                            error = result.message
                            // 官网每次失败都会换一张验证码，这里保持一致
                            captchaTrigger++
                        }
                    }
                    submitting = false
                }
            },
            enabled = !submitting && captcha != null && uname.isNotBlank() &&
                password.isNotBlank() && verifyCode.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (submitting) "登录中…" else "登录")
        }
        TextButton(
            onClick = { webLoginLauncher.launch(GenericWebLoginActivity.Platform.KUWO) },
            enabled = !submitting
        ) {
            Text("改用网页登录")
        }
        TextButton(onClick = onCancel, enabled = !submitting) { Text("取消") }
        Text(
            text = "账号密码直接提交给酷我官方登录接口，不会经过第三方服务器",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun decodeCaptcha(dataUri: String): Bitmap? = runCatching {
    val base64 = dataUri.substringAfter("base64,", dataUri)
    val bytes = Base64.decode(base64, Base64.DEFAULT)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}.getOrNull()
