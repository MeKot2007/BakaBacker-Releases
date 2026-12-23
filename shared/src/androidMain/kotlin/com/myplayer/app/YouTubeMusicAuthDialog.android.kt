package com.myplayer.app

import android.annotation.SuppressLint
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

// ==================== WebView-вход в YouTube Music ====================

@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun YouTubeMusicAuthDialog(
    isLoading: Boolean,
    errorText: String?,
    onCookiesCaptured: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val ytRed = Color(0xFFFF0033)
    var capturedOnce by remember { mutableStateOf(false) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var hasPopupWindow by remember { mutableStateOf(false) }
    var mainWebViewRef by remember { mutableStateOf<WebView?>(null) }
    var popupWebViewRef by remember { mutableStateOf<WebView?>(null) }
    var containerRef by remember { mutableStateOf<FrameLayout?>(null) }

    fun checkSessionCookies(currentUrl: String? = null): Boolean {
        if (capturedOnce) return true
        // Дожидаемся возврата на music.youtube.com, чтобы Google успел записать все SAPISID-cookie
        if (currentUrl != null && !currentUrl.contains("music.youtube.com", ignoreCase = true)) {
            return false
        }
        val cookieHeader = YouTubeMusicApi.readMusicCookieFromWebView() ?: return false
        capturedOnce = true
        onCookiesCaptured(cookieHeader)
        return true
    }

    fun closePopupWindow() {
        val popup = popupWebViewRef ?: return
        popupWebViewRef = null
        hasPopupWindow = false
        runCatching {
            containerRef?.removeView(popup)
            popup.stopLoading()
            popup.destroy()
        }
        runCatching { CookieManager.getInstance().flush() }
        checkSessionCookies(mainWebViewRef?.url)
    }

    fun configureWebViewSettings(webView: WebView) {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.setSupportMultipleWindows(true)
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        settings.userAgentString = settings.userAgentString
            .replace("; wv", "")
            .replace(Regex("Version/\\d+\\.\\d+\\s*"), "")
            .trim()
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, true)
    }

    LaunchedEffect(capturedOnce) {
        if (capturedOnce) return@LaunchedEffect
        while (!capturedOnce) {
            delay(950L)
            if (checkSessionCookies(mainWebViewRef?.url)) break
        }
    }

    AdaptiveFullScreenDialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                // На планшете диалог не растягивается на весь экран, а центрируется
                .widthIn(max = LocalAdaptiveLayout.current.sheetMaxWidth)
                .fillMaxWidth(0.95f)
                .heightIn(min = 520.dp, max = 680.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            val popup = popupWebViewRef
                            val main = mainWebViewRef
                            when {
                                popup != null && popup.canGoBack() -> popup.goBack()
                                popup != null -> closePopupWindow()
                                main != null && main.canGoBack() -> main.goBack()
                                else -> onDismiss()
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (hasPopupWindow) Icons.AutoMirrored.Rounded.ArrowBack else Icons.Rounded.Close,
                            contentDescription = if (hasPopupWindow) "Назад" else "Закрыть"
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Вход в YouTube Music",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Войдите в свой аккаунт Google",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            capturedOnce = false
                            (popupWebViewRef ?: mainWebViewRef)?.reload()
                        }
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Обновить")
                    }
                }

                if (loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp),
                        color = ytRed,
                        trackColor = ytRed.copy(alpha = 0.15f)
                    )
                }

                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            val container = FrameLayout(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            }
                            containerRef = container

                            fun createClient(): WebViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val urlStr = request?.url?.toString()
                                    val scheme = request?.url?.scheme?.lowercase()
                                    checkSessionCookies(urlStr)
                                    if (scheme != null && scheme != "http" && scheme != "https" && scheme != "about") {
                                        return true
                                    }
                                    return false
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    runCatching { CookieManager.getInstance().flush() }
                                    checkSessionCookies(url)
                                }

                                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                    super.doUpdateVisitedHistory(view, url, isReload)
                                    checkSessionCookies(url)
                                }
                            }

                            val mainWebView = WebView(ctx).apply {
                                layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                configureWebViewSettings(this)
                                webViewClient = createClient()
                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        loadProgress = newProgress
                                    }

                                    override fun onCreateWindow(
                                        view: WebView?,
                                        isDialog: Boolean,
                                        isUserGesture: Boolean,
                                        resultMsg: Message?
                                    ): Boolean {
                                        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                        closePopupWindow()
                                        val popup = WebView(ctx).apply {
                                            layoutParams = FrameLayout.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT
                                            )
                                            configureWebViewSettings(this)
                                            webViewClient = createClient()
                                            webChromeClient = object : WebChromeClient() {
                                                override fun onProgressChanged(v: WebView?, newProgress: Int) {
                                                    loadProgress = newProgress
                                                }

                                                override fun onCloseWindow(window: WebView?) {
                                                    closePopupWindow()
                                                }
                                            }
                                        }
                                        popupWebViewRef = popup
                                        hasPopupWindow = true
                                        container.addView(popup)
                                        popup.bringToFront()
                                        popup.requestFocus()
                                        transport.webView = popup
                                        resultMsg.sendToTarget()
                                        return true
                                    }

                                    override fun onCloseWindow(window: WebView?) {
                                        closePopupWindow()
                                    }
                                }
                                loadUrl(YOUTUBE_MUSIC_SIGNIN_URL)
                            }
                            mainWebViewRef = mainWebView
                            container.addView(mainWebView)
                            container
                        },
                        onRelease = {
                            closePopupWindow()
                            runCatching {
                                mainWebViewRef?.stopLoading()
                                mainWebViewRef?.destroy()
                            }
                            mainWebViewRef = null
                            containerRef = null
                        }
                    )

                    if (isLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = ytRed)
                        }
                    }
                }
            }
        }
    }
}
