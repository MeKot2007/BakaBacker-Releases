package com.myplayer.app

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import java.security.KeyStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

/**
 * Платформенная часть стримингов для Android: шифрование секрета ключом из Android Keystore,
 * cookie встроенного браузера (WebView) и резолвер ссылки YouTube через скрытый WebView.
 * Общий код клиентов лежит в jvmSharedMain и вызывает только эти функции.
 */

/** Ключ Android Keystore для секрета сервиса; создаётся при первом обращении. */
private fun getOrCreateKey(alias: String): SecretKey? = runCatching {
    val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val existing = ks.getKey(alias, null) as? SecretKey
    if (existing != null) return@runCatching existing
    val gen = KeyGenerator.getInstance("AndroidKeyStore")
    gen.init(
        android.security.keystore.KeyGenParameterSpec.Builder(
            alias,
            android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
    )
    gen.generateKey()
}.getOrNull()

actual object ServiceSecretBox {

    actual fun seal(alias: String, plain: ByteArray): Pair<String, String>? {
        val key = getOrCreateKey(alias) ?: return null
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val ct = cipher.doFinal(plain)
            Base64.encodeToString(ct, Base64.NO_WRAP) to Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        }.getOrNull()
    }

    actual fun unseal(alias: String, cipherText: String, iv: String): ByteArray? = runCatching {
        val key = getOrCreateKey(alias) ?: return@runCatching null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val ivBytes = Base64.decode(iv, Base64.NO_WRAP)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, ivBytes))
        cipher.doFinal(Base64.decode(cipherText, Base64.NO_WRAP))
    }.getOrNull()
}

/** Очищает cookie WebView ТОЛЬКО для доменов сервиса, не задевая другие стриминги и общую авторизацию Google. */
actual fun clearDomainCookiesOnly(origins: List<String>) {
    runCatching {
        val cm = CookieManager.getInstance()
        for (origin in origins) {
            val existing = cm.getCookie(origin).orEmpty()
            if (existing.isBlank()) continue
            val host = runCatching { Uri.parse(origin).host }.getOrNull()
            for (part in existing.split(';')) {
                val eq = part.indexOf('=')
                if (eq <= 0) continue
                val name = part.substring(0, eq).trim()
                if (name.isEmpty()) continue
                cm.setCookie(origin, "$name=; Max-Age=0; Path=/")
                if (!host.isNullOrBlank()) {
                    cm.setCookie(origin, "$name=; Max-Age=0; Path=/; Domain=$host")
                    val dotRoot = host.split('.').takeLast(2).joinToString(".")
                    if (dotRoot.contains('.')) {
                        cm.setCookie(origin, "$name=; Max-Age=0; Path=/; Domain=.$dotRoot")
                    }
                }
            }
        }
        cm.flush()
    }
}

/** Cookie WebView для адреса в виде заголовка Cookie. */
actual fun readServiceCookies(url: String): String? =
    runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()?.takeIf { it.isNotBlank() }

actual fun parseLenientJsonObject(text: String): JSONObject = JSONObject(text)

private val webResolverLock = Any()
private val mainHandler = Handler(Looper.getMainLooper())

/**
 * Нативный V8-резолвер через скрытый WebView:
 * загружает мобильную страницу YouTube с реальной Google-сессией пользователя и
 * отключённым MSE (`window.MediaSource`), чтобы плеер YouTube не уходил в SABR (`sabr=1`),
 * а сам расшифровал и запросил прямой progressive/audio поток `googlevideo.com`.
 */
@SuppressLint("SetJavaScriptEnabled")
actual fun resolveViaPageScriptBlocking(
    videoId: String,
    targetUrl: String,
    disableMse: Boolean,
    timeoutSec: Long
): YouTubeResolvedAudio? {
    val ctx = YouTubeMusicApi.appContextRef ?: return null
    synchronized(webResolverLock) {
        val resultRef = AtomicReference<YouTubeResolvedAudio?>(null)
        val latch = CountDownLatch(1)
        val webViewHolder = AtomicReference<WebView?>(null)
        val originHeader = if (targetUrl.contains("m.youtube.com")) "https://m.youtube.com" else YouTubeMusicApi.MUSIC_URL

        fun finishWith(audio: YouTubeResolvedAudio?) {
            if (audio != null && resultRef.compareAndSet(null, audio)) {
                latch.countDown()
                mainHandler.post {
                    runCatching {
                        webViewHolder.get()?.apply {
                            stopLoading()
                            loadUrl("about:blank")
                        }
                    }
                }
            }
        }

        mainHandler.post {
            runCatching {
                val wv = WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.blockNetworkImage = true
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    settings.userAgentString = if (targetUrl.contains("m.youtube.com")) {
                        YouTubeMusicApi.MOBILE_CHROME_UA
                    } else {
                        settings.userAgentString
                            .replace("; wv", "")
                            .replace(Regex("Version/\\d+\\.\\d+\\s*"), "")
                            .trim()
                    }
                    val effectiveUa = settings.userAgentString
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            super.onPageStarted(view, url, favicon)
                            if (disableMse) {
                                // Отключаем MediaSource до старта плеера YouTube, чтобы он выбрал прямой HTTP-поток вместо SABR
                                view?.evaluateJavascript(
                                    """
                                    (function(){
                                      try {
                                        Object.defineProperty(window, 'MediaSource', { value: undefined, configurable: true });
                                        Object.defineProperty(window, 'ManagedMediaSource', { value: undefined, configurable: true });
                                      } catch(e){}
                                    })();
                                    """.trimIndent(),
                                    null
                                )
                            }
                        }

                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val uri = request?.url ?: return null
                            val host = uri.host?.lowercase().orEmpty()
                            val path = uri.path?.lowercase().orEmpty()

                            if (host.endsWith("googlevideo.com") && path.contains("videoplayback")) {
                                val fullStr = uri.toString()
                                val mime = runCatching { uri.getQueryParameter("mime") }.getOrNull().orEmpty().lowercase()
                                val itag = runCatching { uri.getQueryParameter("itag") }.getOrNull().orEmpty()
                                val isAudioItag = itag in setOf("140", "141", "249", "250", "251", "233", "234", "256", "258")
                                val isProgressiveMp4 = itag == "18" || mime.startsWith("video/mp4")
                                val isSabr = fullStr.contains("sabr=1") || fullStr.contains("ump=1")
                                Log.w("YouTubeMusic", "wv-intercept mime=$mime itag=$itag sabr=$isSabr")

                                if (!isSabr && (mime.startsWith("audio/") || isAudioItag || isProgressiveMp4)) {
                                    val cleanUrl = YouTubeMusicApi.cleanGooglevideoAudioUrl(uri)
                                    val label = when {
                                        itag == "141" -> "HQ 256 kbps • YT Music"
                                        mime.contains("opus") || mime.contains("webm") || itag == "251" -> "OPUS • YT Music"
                                        isProgressiveMp4 && !isAudioItag -> "AAC • YT Music"
                                        else -> "AAC • YT Music"
                                    }
                                    val ua = request.requestHeaders?.get("User-Agent")?.takeIf { it.isNotBlank() } ?: effectiveUa
                                    finishWith(
                                        YouTubeResolvedAudio(
                                            url = cleanUrl,
                                            userAgent = ua,
                                            qualityLabel = label,
                                            extraHeaders = mapOf(
                                                "Origin" to originHeader,
                                                "Referer" to "$originHeader/"
                                            )
                                        )
                                    )
                                }
                                return WebResourceResponse("application/octet-stream", null, ByteArrayInputStream(ByteArray(0)))
                            }

                            if (path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png") ||
                                path.endsWith(".webp") || path.endsWith(".woff2") || path.endsWith(".svg")
                            ) {
                                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                            }
                            return super.shouldInterceptRequest(view, request)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            view?.evaluateJavascript(
                                """
                                (function(){
                                  try {
                                    var v = document.querySelector('video') || document.querySelector('audio');
                                    if (v) { v.muted = true; v.volume = 0; v.play().catch(function(){}); }
                                    var btn = document.querySelector('button[aria-label*="Play"], button[aria-label*="Воспроизвести"], .play-pause-button, .ytp-large-play-button');
                                    if (btn && (!v || v.paused)) { btn.click(); }
                                  } catch(e){}
                                })();
                                """.trimIndent(),
                                null
                            )
                            // Проверяем, не выложил ли плеер прямую ссылку в video.currentSrc / video.src
                            mainHandler.postDelayed({
                                if (resultRef.get() != null) return@postDelayed
                                runCatching {
                                    view?.evaluateJavascript(
                                        """(function(){var v=document.querySelector('video')||document.querySelector('audio');return v?(v.currentSrc||v.src||''):'';})()"""
                                    ) { raw ->
                                        val clean = raw?.trim()?.removeSurrounding("\"")?.replace("\\u0026", "&").orEmpty()
                                        if (clean.startsWith("https://") && clean.contains("googlevideo.com") && !clean.contains("sabr=1")) {
                                            val cleanUrl = YouTubeMusicApi.cleanGooglevideoAudioUrl(Uri.parse(clean))
                                            finishWith(
                                                YouTubeResolvedAudio(
                                                    url = cleanUrl,
                                                    userAgent = effectiveUa,
                                                    qualityLabel = "AAC • YT Music",
                                                    extraHeaders = mapOf(
                                                        "Origin" to originHeader,
                                                        "Referer" to "$originHeader/"
                                                    )
                                                )
                                            )
                                        }
                                    }
                                }
                            }, 2_200L)
                        }
                    }
                }
                webViewHolder.set(wv)
                wv.loadUrl(targetUrl)
            }.onFailure { err ->
                Log.w("YouTubeMusic", "Hidden WebView init error: ${err.message}")
                latch.countDown()
            }
        }

        try {
            latch.await(timeoutSec, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            mainHandler.post {
                runCatching {
                    webViewHolder.getAndSet(null)?.apply {
                        stopLoading()
                        loadUrl("about:blank")
                        destroy()
                    }
                }
            }
        }
        return resultRef.get()
    }
}
