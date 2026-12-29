package com.myplayer.app

import android.annotation.SuppressLint
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

// ==================== WebView-вход в SoundCloud + ручной oauth_token ====================

@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun SoundCloudAuthDialog(
    isLoading: Boolean,
    errorText: String?,
    onTokenCaptured: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scOrange = Color(0xFFFF5500)
    var showManualToken by remember { mutableStateOf(false) }
    var manualTokenInput by remember { mutableStateOf("") }
    var capturedOnce by remember { mutableStateOf(false) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var hasPopupWindow by remember { mutableStateOf(false) }
    var mainWebViewRef by remember { mutableStateOf<WebView?>(null) }
    var popupWebViewRef by remember { mutableStateOf<WebView?>(null) }
    var containerRef by remember { mutableStateOf<FrameLayout?>(null) }

    fun checkCookiesForOAuthToken(): Boolean {
        if (capturedOnce) return true
        val cm = CookieManager.getInstance()
        val origins = listOf(
            "https://soundcloud.com",
            "https://m.soundcloud.com",
            "https://secure.soundcloud.com"
        )
        for (origin in origins) {
            val cookieStr = runCatching { cm.getCookie(origin) }.getOrNull().orEmpty()
            if (cookieStr.isBlank()) continue
            val parts = cookieStr.split(';')
            for (part in parts) {
                val trimmed = part.trim()
                if (trimmed.startsWith("oauth_token=")) {
                    val tok = trimmed.removePrefix("oauth_token=").trim().trim('"')
                    if (tok.length >= 12) {
                        capturedOnce = true
                        onTokenCaptured(tok)
                        return true
                    }
                }
            }
        }
        return false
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
        checkCookiesForOAuthToken()
    }

    fun configureWebViewSettings(webView: WebView) {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.setSupportMultipleWindows(true)
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        // Убираем признаки embedded WebView ("; wv" и "Version/4.0"), чтобы Google/Apple OAuth не блокировали вход
        settings.userAgentString = settings.userAgentString
            .replace("; wv", "")
            .replace(Regex("Version/\\d+\\.\\d+\\s*"), "")
            .trim()
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, true)
    }

    // Периодически проверяем cookie: после OAuth через Google/Apple SoundCloud часто ставит oauth_token через fetch() без полной перезагрузки страницы
    LaunchedEffect(showManualToken, capturedOnce) {
        if (showManualToken || capturedOnce) return@LaunchedEffect
        while (!capturedOnce) {
            delay(850L)
            if (checkCookiesForOAuthToken()) break
        }
    }

    if (showManualToken) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Key, null, tint = scOrange)
                    Spacer(Modifier.width(8.dp))
                    Text("Вход в SoundCloud по токену")
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Вставьте cookie oauth_token из вашего аккаунта SoundCloud. Токен хранится в зашифрованном виде только на этом устройстве.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = manualTokenInput,
                        onValueChange = { manualTokenInput = it },
                        label = { Text("oauth_token") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!errorText.isNullOrBlank()) {
                        Text(errorText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(
                        onClick = { showManualToken = false },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Вернуться к входу через браузер")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { onTokenCaptured(manualTokenInput) },
                    enabled = !isLoading && manualTokenInput.isNotBlank()
                ) {
                    if (isLoading) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text("Войти")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text("Отмена") }
            }
        )
        return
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
                            text = if (hasPopupWindow) "Подтверждение входа" else "Вход в SoundCloud",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (hasPopupWindow) "Завершите вход во всплывающем окне" else "Войдите в свой аккаунт SoundCloud",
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
                    TextButton(onClick = { showManualToken = true }) {
                        Text("По токену", fontSize = 12.sp)
                    }
                }

                if (loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp),
                        color = scOrange,
                        trackColor = scOrange.copy(alpha = 0.15f)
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

                            fun createAuthWebViewClient(): WebViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val url = request?.url
                                    val host = url?.host?.lowercase().orEmpty()
                                    if (host.endsWith("soundcloud.com") || host.endsWith("sndcdn.com")) {
                                        val cid = runCatching { url?.getQueryParameter("client_id") }.getOrNull()
                                        if (!cid.isNullOrBlank()) {
                                            SoundCloudApi.registerClientId(ctx, cid)
                                        }
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }

                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val scheme = request?.url?.scheme?.lowercase()
                                    val cid = runCatching { request?.url?.getQueryParameter("client_id") }.getOrNull()
                                    if (!cid.isNullOrBlank()) {
                                        SoundCloudApi.registerClientId(ctx, cid)
                                    }
                                    checkCookiesForOAuthToken()
                                    // Не даём SoundCloud перебросить нас во внешнее приложение по intent:// или soundcloud://
                                    if (scheme != null && scheme != "http" && scheme != "https" && scheme != "about") {
                                        return true
                                    }
                                    return false
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    runCatching { CookieManager.getInstance().flush() }
                                    checkCookiesForOAuthToken()
                                }

                                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                    super.doUpdateVisitedHistory(view, url, isReload)
                                    checkCookiesForOAuthToken()
                                }
                            }

                            val mainWebView = WebView(ctx).apply {
                                layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                configureWebViewSettings(this)
                                webViewClient = createAuthWebViewClient()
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
                                            webViewClient = createAuthWebViewClient()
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
                                loadUrl(SOUNDCLOUD_SIGNIN_URL)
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
                            CircularProgressIndicator(color = scOrange)
                        }
                    }
                }
            }
        }
    }
}
