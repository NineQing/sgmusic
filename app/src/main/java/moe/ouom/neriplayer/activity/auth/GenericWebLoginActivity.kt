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
 * File: moe.ouom.neriplayer.activity.auth/GenericWebLoginActivity
 * Created: 2026/12/14
 */

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContract
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.launch
import moe.ouom.neriplayer.R
import moe.ouom.neriplayer.common.R as CoreCommonR
import moe.ouom.neriplayer.common.logging.NPLogger
import moe.ouom.neriplayer.core.di.AppContainer
import moe.ouom.neriplayer.platform.auth.GenericCookieAuthRepository
import moe.ouom.neriplayer.util.platform.lockPortraitIfPhone

/**
 * 通用网页登录：加载平台站点，用户在 WebView 内完成登录后点「完成登录」，
 * 收集目标域的全部 cookie 写库并返回成功。QQ 音乐 / 酷狗 / 酷我共用。
 *
 * 各平台的自动检测不可靠（酷狗未登录也会种设备 cookie、QQ 网页登录入口在页内），
 * 所以以手动「完成登录」为准，cookie 导入（Sheet 的粘贴 tab）兜底。
 */
class GenericWebLoginActivity : ComponentActivity() {

    enum class Platform(
        val labelRes: Int,
        val loginUrl: String,
        val cookieDomains: List<String>,
        val hintRes: Int,
        val cookieHintRes: Int
    ) {
        QQ(
            CoreCommonR.string.settings_qq_music,
            "https://y.qq.com/",
            listOf("https://y.qq.com", "https://graph.qq.com", "https://ptlogin2.qq.com", "https://i.y.qq.com"),
            CoreCommonR.string.login_generic_qq_hint,
            CoreCommonR.string.login_generic_qq_cookie_hint
        ),
        KUGOU(
            CoreCommonR.string.platform_kugou,
            "https://www.kugou.com/",
            listOf("https://m.kugou.com", "https://www.kugou.com", "https://passports.kugou.com", "https://login.kugou.com"),
            CoreCommonR.string.login_generic_kugou_hint,
            CoreCommonR.string.login_generic_kugou_cookie_hint
        ),
        KUWO(
            CoreCommonR.string.platform_kuwo,
            "https://m.kuwo.cn/newh5app/",
            listOf("https://m.kuwo.cn", "https://www.kuwo.cn", "https://passport.kuwo.cn"),
            CoreCommonR.string.login_generic_kuwo_hint,
            CoreCommonR.string.login_generic_kuwo_cookie_hint
        )
    }

    companion object {
        const val EXTRA_PLATFORM = "extra_platform"
        const val RESULT_SUCCESS = "result_success"

        /** 桌面 Chrome UA：登录入口只在桌面版页面完整存在 */
        const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

        /**
         * 弹窗白名单：只放行登录相关域名，站点首页的活动推广弹窗一律丢弃。
         * QQ / 微信 / 微博的第三方登录弹窗都落在这些域名下。
         */
        private val POPUP_ALLOWED_HOST_SUFFIXES = listOf(
            "qq.com", "gtimg.cn", "qlogo.cn",
            "weibo.com", "weibo.cn", "sinaimg.cn",
            "kuwo.cn", "kugou.com"
        )

        /** 酷我站内只放行第三方登录回调与回跳页，避免站内活动页借弹窗弹出。 */
        private val POPUP_ALLOWED_KUWO_PATHS = listOf("/US/platform/", "/callback")

        /** 注册 launcher 用的契约：传平台，返回是否登录成功。 */
        val contract = object : ActivityResultContract<Platform, Boolean>() {
            override fun createIntent(context: Context, input: Platform): Intent =
                Intent(context, GenericWebLoginActivity::class.java).putExtra(EXTRA_PLATFORM, input.name)

            override fun parseResult(resultCode: Int, intent: Intent?): Boolean =
                resultCode == RESULT_OK && intent?.getBooleanExtra(RESULT_SUCCESS, false) == true
        }
    }

    private var platform = Platform.QQ
    private var submitted = false

    /** window.open 弹出的登录窗口；同一时刻只允许一个。 */
    private var popupDialog: android.app.Dialog? = null
    private var popupWebView: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lockPortraitIfPhone()
        platform = intent.getStringExtra(EXTRA_PLATFORM)
            ?.let { runCatching { Platform.valueOf(it) }.getOrNull() }
            ?: Platform.QQ
        setResult(RESULT_OK, Intent().putExtra(RESULT_SUCCESS, false))

        val root = CoordinatorLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(
                MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurface, Color.WHITE)
            )
        }
        val appBar = AppBarLayout(this).apply {
            layoutParams = CoordinatorLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setBackgroundColor(
                MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurface, Color.WHITE)
            )
        }
        val toolbar = MaterialToolbar(this).apply {
            title = getString(platform.labelRes)
            setNavigationIcon(R.drawable.ic_arrow_back_24)
            setNavigationOnClickListener { finish() }
            menu.add(getString(CoreCommonR.string.login_generic_finish))
                .setShowAsActionFlags(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS)
                .setOnMenuItemClickListener {
                    submitCookies()
                    true
                }
        }
        appBar.addView(toolbar)

        val webView = WebView(this).apply {
            layoutParams = CoordinatorLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ).apply {
                behavior = AppBarLayout.ScrollingViewBehavior()
            }
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                allowFileAccess = false
                allowContentAccess = false
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                // 桌面 UA：避免站点自动跳转到没有登录入口的移动版页面
                userAgentString = DESKTOP_USER_AGENT
                setSupportMultipleWindows(true)
                javaScriptCanOpenWindowsAutomatically = true
            }
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webChromeClient = object : android.webkit.WebChromeClient() {
                // 站点登录按钮用 window.open 开独立弹窗（酷我登录就是这种），
                // 新窗口必须交给一颗新的 WebView：把父 WebView 自己塞回去时，
                // Android 16 的 Chromium 会直接抛
                // IllegalArgumentException("Parent WebView cannot host its own popup window")
                // 并在主线程未捕获，应用闪退。
                // 弹窗内容再按白名单过滤：非登录域名直接丢弃。
                override fun onCreateWindow(
                    view: WebView,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: android.os.Message
                ): Boolean {
                    val transport = resultMsg.obj as? android.webkit.WebView.WebViewTransport ?: return false
                    val popup = openPopupWebView() ?: return false
                    transport.webView = popup
                    resultMsg.sendToTarget()
                    return true
                }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    // 登录过程可能唤起外部应用协议，拦在 WebView 内
                    return request.url.scheme !in setOf("http", "https")
                }
            }
        }

        root.addView(webView)
        root.addView(appBar)
        appBar.bringToFront()
        setContentView(root)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val status = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            appBar.updatePadding(top = status.top)
            webView.updatePadding(bottom = nav.bottom)
            insets
        }

        webView.loadUrl(platform.loginUrl)
    }

    /** 收集目标域的全部 cookie 写库并返回成功；没有任何 cookie 时仅记录不关闭。 */
    private fun submitCookies() {
        if (submitted) return
        val manager = CookieManager.getInstance()
        val collected = mutableMapOf<String, String>()
        for (domain in platform.cookieDomains) {
            val raw = runCatching { manager.getCookie(domain) }.getOrNull() ?: continue
            for (pair in raw.split(";")) {
                val idx = pair.indexOf('=')
                if (idx <= 0) continue
                val key = pair.substring(0, idx).trim()
                val value = pair.substring(idx + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) collected.putIfAbsent(key, value)
            }
        }
        if (collected.isEmpty()) {
            NPLogger.d("NERI-WebLogin", "${platform.name} submit with no cookies")
            return
        }
        val repository = repo()
        // 未登录浏览也会种设备 cookie，必须校验关键登录凭证，避免「提示成功但仍是未登录」
        if (repository == null || !repository.hasRequiredCookies(collected)) {
            NPLogger.d(
                "NERI-WebLogin",
                "${platform.name} submit without login credential, keys=${collected.keys}"
            )
            android.widget.Toast.makeText(
                this,
                "未检测到登录凭证，请先完成登录后再点「完成登录」",
                android.widget.Toast.LENGTH_SHORT
            ).show()
            return
        }
        submitted = true
        lifecycleScope.launch {
            repository.mergeCookies(collected)
            NPLogger.d("NERI-WebLogin", "${platform.name} saved cookieKeys=${collected.keys}")
            setResult(RESULT_OK, Intent().putExtra(RESULT_SUCCESS, true))
            finish()
        }
    }

    private fun repo(): GenericCookieAuthRepository? = when (platform) {
        Platform.QQ -> AppContainer.qqCookieRepo
        Platform.KUGOU -> AppContainer.kugouCookieRepo
        Platform.KUWO -> AppContainer.kuwoCookieRepo
    }

    /**
     * 为 window.open 开一颗新的 WebView，并用全屏对话框承载。
     *
     * 弹窗和主窗口共用进程级 CookieManager：弹窗里完成的登录会直接种到目标域，
     * 关掉弹窗后点「完成登录」即可收集。
     */
    private fun openPopupWebView(): WebView? {
        if (isFinishing || isDestroyed) return null
        dismissPopupWebView()
        val popup = WebView(this).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                allowFileAccess = false
                allowContentAccess = false
                useWideViewPort = true
                loadWithOverviewMode = true
                userAgentString = DESKTOP_USER_AGENT
                // 弹窗里不再开新窗口：嵌套的 window.open 直接在弹窗内跳转
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = false
            }
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onCloseWindow(window: WebView) {
                    dismissPopupWebView()
                }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (request.url.scheme !in setOf("http", "https")) return true
                    if (!isAllowedPopupUrl(request.url.toString())) {
                        NPLogger.d(
                            "NERI-WebLogin",
                            "${platform.name} popup blocked: ${request.url.host}${request.url.path}"
                        )
                        dismissPopupWebView()
                        return true
                    }
                    showPopupDialogIfNeeded()
                    return false
                }

                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                    if (!isAllowedPopupUrl(url)) {
                        NPLogger.d(
                            "NERI-WebLogin",
                            "${platform.name} popup blocked on start: ${android.net.Uri.parse(url).host}"
                        )
                        dismissPopupWebView()
                        return
                    }
                    showPopupDialogIfNeeded()
                    super.onPageStarted(view, url, favicon)
                }
            }
        }
        val dialog = android.app.Dialog(
            this,
            android.R.style.Theme_DeviceDefault_Light_NoActionBar_Fullscreen
        )
        dialog.setContentView(
            popup,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        dialog.setCanceledOnTouchOutside(false)
        dialog.setOnDismissListener { destroyPopupWebView() }
        popupDialog = dialog
        popupWebView = popup
        return popup
    }

    /**
     * 弹窗白名单：只放行登录相关域名（酷我站内只放行第三方登录回调路径）。
     * 命中白名单后才真正显示对话框，被拦截的推广弹窗不会闪一下。
     */
    private fun isAllowedPopupUrl(url: String): Boolean {
        val uri = runCatching { android.net.Uri.parse(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase()
        // window.open() 后用 document.write 写内容的弹窗没有主机名，先放行
        if (scheme == "about") return true
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host?.lowercase() ?: return false
        if (POPUP_ALLOWED_HOST_SUFFIXES.none { host == it || host.endsWith(".$it") }) return false
        if (host == "kuwo.cn" || host.endsWith(".kuwo.cn")) {
            val path = uri.path.orEmpty()
            return POPUP_ALLOWED_KUWO_PATHS.any { path.startsWith(it, ignoreCase = true) }
        }
        return true
    }

    private fun showPopupDialogIfNeeded() {
        val dialog = popupDialog ?: return
        if (!dialog.isShowing && !isFinishing && !isDestroyed) {
            runCatching { dialog.show() }
        }
    }

    private fun dismissPopupWebView() {
        val dialog = popupDialog
        popupDialog = null
        if (dialog != null && dialog.isShowing) {
            dialog.dismiss()
        } else {
            destroyPopupWebView()
        }
    }

    private fun destroyPopupWebView() {
        popupWebView?.let { popup ->
            runCatching {
                popup.stopLoading()
                popup.webChromeClient = null
                popup.destroy()
            }
        }
        popupWebView = null
        popupDialog = null
    }

    override fun onDestroy() {
        dismissPopupWebView()
        super.onDestroy()
    }

}
