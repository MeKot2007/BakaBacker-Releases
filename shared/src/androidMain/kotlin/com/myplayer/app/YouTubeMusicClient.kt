package com.myplayer.app

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.math.abs

/** Одна попытка получить аудиопоток через конкретный клиент InnerTube — для логов и диагностики. */
data class PlayerAttempt(
    val client: String,
    val httpCode: Int = 0,
    val ms: Long = 0,
    val status: String = "",
    val reason: String = "",
    val audioFormats: Int = 0,
    val directUrls: Int = 0,
    val itag: Int = 0,
    /** HTTP-код короткого запроса `Range: bytes=0-63`; -1 — ошибка сети, 0 — не проверялась */
    val smallProbeCode: Int = 0,
    /** HTTP-код полного запроса `Range: bytes=0-` — именно так поток запрашивает ExoPlayer */
    val fullProbeCode: Int = 0,
    val error: String? = null,
    val audio: YouTubeResolvedAudio? = null
)

/** Итог последнего резолва потока: что пытались и что ответил YouTube. Показывает диагностика. */
data class ResolveTrace(
    val videoId: String,
    val wallTimeMs: Long,
    val via: String?,
    val attempts: List<PlayerAttempt>
)

// ==================== Безопасное хранение сессии YouTube Music ====================

private object YouTubeAuthStore {
    private const val PREFS_NAME = "baka_ytmusic_auth"
    private const val KEY_COOKIE_ENC = "yt_cookie_enc"
    private const val KEY_COOKIE_IV = "yt_cookie_iv"
    private const val KEY_COOKIE_PLAIN = "yt_cookie_plain"
    private const val KEY_NAME = "yt_acc_name"
    private const val KEY_HANDLE = "yt_acc_handle"
    private const val KEY_AVATAR = "yt_acc_avatar"
    private const val KEY_ACTIVE_SIGNED_IN = "yt_active_signed_in"
    private const val KEYSTORE_ALIAS = "BakaBackerYouTubeMusicAuthKey"

    private fun getOrCreateKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return@runCatching existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        gen.generateKey()
    }.getOrNull()

    fun saveSession(context: Context, cookieHeader: String, account: YouTubeAccountInfo) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putString(KEY_NAME, account.name)
            .putString(KEY_HANDLE, account.handle)
            .putString(KEY_AVATAR, account.avatarUri?.toString().orEmpty())
            .putBoolean(KEY_ACTIVE_SIGNED_IN, true)

        val key = getOrCreateKey()
        val encrypted = if (key != null) {
            runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val ct = cipher.doFinal(cookieHeader.toByteArray(Charsets.UTF_8))
                Base64.encodeToString(ct, Base64.NO_WRAP) to Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            }.getOrNull()
        } else null

        if (encrypted != null) {
            editor
                .putString(KEY_COOKIE_ENC, encrypted.first)
                .putString(KEY_COOKIE_IV, encrypted.second)
                .remove(KEY_COOKIE_PLAIN)
        } else {
            editor
                .putString(KEY_COOKIE_PLAIN, Base64.encodeToString(cookieHeader.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
                .remove(KEY_COOKIE_ENC)
                .remove(KEY_COOKIE_IV)
        }
        editor.apply()
    }

    fun loadCookie(context: Context): String? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enc = prefs.getString(KEY_COOKIE_ENC, null)
        val ivStr = prefs.getString(KEY_COOKIE_IV, null)
        if (!enc.isNullOrBlank() && !ivStr.isNullOrBlank()) {
            val decrypted = runCatching {
                val key = getOrCreateKey() ?: return@runCatching null
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                val iv = Base64.decode(ivStr, Base64.NO_WRAP)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                String(cipher.doFinal(Base64.decode(enc, Base64.NO_WRAP)), Charsets.UTF_8)
            }.getOrNull()
            if (!decrypted.isNullOrBlank()) return decrypted
        }
        val fallback = prefs.getString(KEY_COOKIE_PLAIN, null)
        return if (!fallback.isNullOrBlank()) {
            runCatching { String(Base64.decode(fallback, Base64.NO_WRAP), Charsets.UTF_8) }.getOrNull()
        } else null
    }

    fun loadAccount(context: Context): YouTubeAccountInfo? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val name = prefs.getString(KEY_NAME, null)?.takeIf { it.isNotBlank() } ?: return null
        val handle = prefs.getString(KEY_HANDLE, "") ?: ""
        val av = prefs.getString(KEY_AVATAR, null)?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
        return YouTubeAccountInfo(name = name, handle = handle, avatarUri = av)
    }

    fun isActiveSignedIn(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_ACTIVE_SIGNED_IN, true)
    }

    fun setActiveSignedIn(context: Context, active: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ACTIVE_SIGNED_IN, active)
            .apply()
    }

    fun clearSession(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }
}

// ==================== Клиент YouTube Music InnerTube API ====================

actual object YouTubeMusicApi {
    const val MUSIC_URL = "https://music.youtube.com"
    const val SIGNIN_URL =
        "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&continue=https%3A%2F%2Fmusic.youtube.com%2F"

    private const val API_BASE = "https://music.youtube.com/youtubei/v1"
    private const val WEB_REMIX_VERSION = "1.20260301.01.00"
    private const val WEB_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
    private const val MOBILE_CHROME_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"
    private const val ANDROID_VR_VERSION = "1.65.10"
    private const val ANDROID_VR_UA =
        "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
    private const val IOS_VERSION = "20.10.4"
    private const val IOS_UA =
        "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
    private const val VISIONOS_VERSION = "1.02"
    private const val VISIONOS_UA =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"
    private const val MWEB_VERSION = "2.20260708.05.00"
    private const val MWEB_UA =
        "Mozilla/5.0 (iPad; CPU OS 16_7_10 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/16.6 Mobile/15E148 Safari/604.1,gzip(gfe)"

    private const val STREAM_CACHE_TTL_MS = 240_000L
    private const val CLIENT_VIDEO_BLOCK_MS = 10 * 60_000L

    private data class CachedAudio(
        val audio: YouTubeResolvedAudio,
        val expiresAtRealtimeMs: Long
    )

    private val audioCache = boundedPlayerCache<String, CachedAudio>(96)
    private val qualityLabelCache = boundedPlayerCache<String, String>(256)
    private val webResolverLock = Any()
    private val visitorDataLock = Any()
    /**
     * Кому YouTube отказал полным запросом потока (403): «клиент|видео» → до какого момента
     * (elapsedRealtime). MWEB с куками блокируется на всю сессию: отказ зависит от аккаунта
     * (Premium), а не от видео.
     */
    private val blockedUntil = ConcurrentHashMap<String, Long>()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var activeCookie: String? = null

    @Volatile
    private var activeVisitorData: String? = null

    /** true, когда [activeVisitorData] — полный, из ytcfg страницы (см. ensureVisitorDataBlocking). */
    @Volatile
    private var visitorDataIsFull = false

    /** Откуда взят [activeVisitorData]: адрес страницы ytcfg либо «InnerTube API» (для диагностики). */
    @Volatile
    private var visitorDataSource: String = ""

    /** Последний резолв потока (любого трека) — его показывает встроенная диагностика. */
    @Volatile
    var lastResolveTrace: ResolveTrace? = null
        private set

    @Volatile
    var onSessionExpired: (() -> Unit)? = null

    fun configure(context: Context, cookieHeader: String?) {
        appContextRef = context.applicationContext
        activeCookie = cookieHeader?.trim()?.takeIf { it.isNotBlank() }
        if (activeCookie == null) {
            audioCache.clear()
        }
        blockedUntil.clear()
    }

    actual fun getCachedQualityLabel(videoId: String?): String? =
        videoId?.let { qualityLabelCache[it] }

    fun invalidateStreamCache(videoId: String) {
        audioCache.remove(videoId)
    }

    fun extractSapisid(cookieHeader: String?): String? {
        if (cookieHeader.isNullOrBlank()) return null
        var sapisid: String? = null
        var secure3p: String? = null
        for (part in cookieHeader.split(';')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            val k = part.substring(0, eq).trim()
            val v = part.substring(eq + 1).trim()
            if (v.isBlank()) continue
            when (k) {
                "SAPISID" -> sapisid = v
                "__Secure-3PAPISID" -> secure3p = v
            }
        }
        return sapisid ?: secure3p
    }

    fun readMusicCookieFromWebView(): String? {
        val cm = runCatching { CookieManager.getInstance() }.getOrNull() ?: return null
        val music = runCatching { cm.getCookie("https://music.youtube.com") }.getOrNull().orEmpty()
        val yt = runCatching { cm.getCookie("https://www.youtube.com") }.getOrNull().orEmpty()
        val merged = LinkedHashMap<String, String>()
        for (raw in listOf(yt, music)) {
            for (part in raw.split(';')) {
                val eq = part.indexOf('=')
                if (eq <= 0) continue
                val k = part.substring(0, eq).trim()
                val v = part.substring(eq + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) merged[k] = v
            }
        }
        if (merged.isEmpty()) return null
        val header = merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
        return if (extractSapisid(header) != null) header else null
    }

    private fun buildSapisidHash(sapisid: String, origin: String = MUSIC_URL): String {
        val ts = System.currentTimeMillis() / 1000L
        val raw = "$ts $sapisid $origin"
        val digest = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray(Charsets.UTF_8))
        val hex = buildString(digest.size * 2) {
            for (b in digest) append(String.format("%02x", b.toInt() and 0xFF))
        }
        return "SAPISIDHASH ${ts}_$hex"
    }

    private fun webRemixContextJson(): JSONObject = JSONObject().apply {
        put("client", JSONObject().apply {
            put("clientName", "WEB_REMIX")
            put("clientVersion", WEB_REMIX_VERSION)
            put("hl", "ru")
            put("gl", "US")
            put("platform", "DESKTOP")
        })
    }

    private fun postInnerTube(
        endpoint: String,
        body: JSONObject,
        cookie: String? = activeCookie,
        userAgent: String = WEB_UA,
        clientNameHeader: String = "67",
        clientVersionHeader: String = WEB_REMIX_VERSION,
        baseUrl: String = API_BASE
    ): Pair<Int, String> {
        val origin = when {
            baseUrl.contains("www.youtube.com") -> "https://www.youtube.com"
            baseUrl.contains("m.youtube.com") -> "https://m.youtube.com"
            else -> MUSIC_URL
        }
        val conn = (URL("$baseUrl/$endpoint?prettyPrint=false").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 12_000
            readTimeout = 18_000
            doOutput = true
            instanceFollowRedirects = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("X-Youtube-Client-Name", clientNameHeader)
            setRequestProperty("X-Youtube-Client-Version", clientVersionHeader)
            activeVisitorData?.takeIf { it.isNotBlank() }?.let {
                setRequestProperty("X-Goog-Visitor-Id", it)
            }
            if (!cookie.isNullOrBlank()) {
                setRequestProperty("Origin", origin)
                setRequestProperty("Referer", "$origin/")
                setRequestProperty("X-Origin", origin)
                setRequestProperty("Cookie", cookie)
                extractSapisid(cookie)?.let { sapisid ->
                    setRequestProperty("Authorization", buildSapisidHash(sapisid, origin))
                    setRequestProperty("X-Goog-AuthUser", "0")
                }
            }
        }
        try {
            val payload = body.toString().toByteArray(Charsets.UTF_8)
            conn.outputStream.use { it.write(payload) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else ""
            if (code in 200..299 && activeVisitorData.isNullOrBlank() && text.contains("visitorData")) {
                runCatching {
                    // Только заглушка до ensureVisitorDataBlocking(): короткий visitorData из ответа API
                    // даёт ссылки, которые полным запросом получают 403 (см. ensureVisitorDataBlocking).
                    val vd = JSONObject(text).optJSONObject("responseContext")?.optString("visitorData")
                    if (!vd.isNullOrBlank()) {
                        activeVisitorData = vd
                        visitorDataIsFull = false
                    }
                }
            }
            if (code == 401 && !cookie.isNullOrBlank()) {
                onSessionExpired?.invoke()
            }
            return code to text
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Гарантированно добывает ПОЛНЫЙ X-Goog-Visitor-Id (ytcfg страницы YouTube) до запросов к API.
     *
     * Это ключ к воспроизведению. Проверено в декабре 2026 (реальное приложение в эмуляторе + curl):
     * - без visitor-id анонимные player-запросы VISIONOS и ANDROID_VR получают bot-check
     *   «Войдите в аккаунт, чтобы подтвердить, что вы не бот» (LOGIN_REQUIRED);
     * - с коротким visitorData из ответа API (responseContext.visitorData, ~48 символов) клиент
     *   отвечает OK и отдаёт ссылки, но полный запрос потока (`Range: bytes=0-`) получает 403 —
     *   так приложение «молча» не играло ни один трек, хотя проверка коротким запросом проходила;
     * - с полным visitorData из ytcfg (~450 символов) VISIONOS отдаёт ссылки, которые реально играют.
     * Поэтому «попутный» visitorData из ответов API — лишь заглушка, заменяемая полным.
     * 1) ytcfg главной страницы music.youtube.com (visitorData лежит в первых ~30 КБ HTML);
     * 2) ytcfg главной страницы www.youtube.com;
     * 3) последний резерв — visitorData из ответа InnerTube (короткий, лучше, чем ничего).
     */
    private fun ensureVisitorDataBlocking() {
        if (visitorDataIsFull && !activeVisitorData.isNullOrBlank()) return
        synchronized(visitorDataLock) {
            if (visitorDataIsFull && !activeVisitorData.isNullOrBlank()) return
            for (pageUrl in listOf("$MUSIC_URL/", "https://www.youtube.com/")) {
                val vd = fetchYtcfgVisitorData(pageUrl)
                if (!vd.isNullOrBlank()) {
                    activeVisitorData = vd
                    visitorDataIsFull = true
                    visitorDataSource = pageUrl
                    Log.i("YouTubeMusic", "visitorData: full ytcfg from $pageUrl (${vd.length} chars)")
                    return
                }
            }
            if (!activeVisitorData.isNullOrBlank()) return
            // Резерв: даже если HTML недоступен, InnerTube search вернёт короткий visitorData
            runCatching {
                val body = JSONObject().apply {
                    put("context", webRemixContextJson())
                    put("query", "music")
                }
                val (code, text) = postInnerTube("search", body, cookie = null)
                if (code in 200..299 && text.isNotBlank()) {
                    val vd = JSONObject(text).optJSONObject("responseContext")?.optString("visitorData")
                    if (!vd.isNullOrBlank()) {
                        activeVisitorData = vd
                        visitorDataIsFull = false
                        visitorDataSource = "InnerTube API"
                        Log.w("YouTubeMusic", "visitorData: only short API value (${vd.length} chars) — stream links may get 403")
                    }
                }
            }.onFailure {
                Log.w("YouTubeMusic", "search visitorData bootstrap failed: ${it.message}")
            }
        }
    }

    /** Полный visitorData из ytcfg HTML-страницы или null (сеть, consent-заглушка). */
    private fun fetchYtcfgVisitorData(pageUrl: String): String? {
        return runCatching {
            val conn = (URL(pageUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 10_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", WEB_UA)
                setRequestProperty("Accept", "text/html,application/xhtml+xml")
                setRequestProperty("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                // Читаем ограниченный кусок HTML: ytcfg с visitorData лежит в начале страницы (~23 КБ)
                val chunk = CharArray(262_144)
                var read = 0
                conn.inputStream.use { stream ->
                    val reader = InputStreamReader(stream, Charsets.UTF_8)
                    while (read < chunk.size) {
                        val n = reader.read(chunk, read, chunk.size - read)
                        if (n < 0) break
                        read += n
                    }
                }
                Regex("\"visitorData\":\"([^\"]+)\"")
                    .find(String(chunk, 0, read))
                    ?.groupValues?.get(1)
                    ?.takeIf { it.isNotBlank() }
            } finally {
                conn.disconnect()
            }
        }.onFailure {
            Log.w("YouTubeMusic", "ytcfg visitorData bootstrap failed for $pageUrl: ${it.message}")
        }.getOrNull()
    }

    /** Сбрасывает visitorData (после серии отказов) — следующий резолв доберет новый. */
    private fun resetVisitorData() {
        synchronized(visitorDataLock) {
            activeVisitorData = null
            visitorDataIsFull = false
            visitorDataSource = ""
        }
    }

    /** Прогоняет всю цепочку клиентов по одному видео, не останававливаясь на первом успехе (диагностика). */
    fun tryAllClients(videoId: String): List<PlayerAttempt> {
        ensureVisitorDataBlocking()
        val cookie = activeCookie
        return buildPlayerClients(hasCookie = !cookie.isNullOrBlank())
            .map { tryPlayerClient(videoId, it, cookie, smallProbe = true) }
    }

    /** Добирает свежий visitorData и возвращает [полный (из ytcfg), длина, источник] — для диагностики. */
    fun refreshVisitorData(): Triple<Boolean, Int, String> {
        resetVisitorData()
        ensureVisitorDataBlocking()
        return Triple(visitorDataIsFull, activeVisitorData?.length ?: 0, visitorDataSource)
    }

    fun makeLocalTrackId(videoId: String): Long {
        var h = 1125899906842597L
        for (ch in videoId) {
            h = 31L * h + ch.code.toLong()
        }
        val positive = abs(h % 200_000_000_000L)
        // Диапазон -900_000_000_000L..-1_100_000_000_000L не пересекается с MediaStore, Яндекс Музыкой и SoundCloud
        return -(900_000_000_000L + positive)
    }

    private fun joinRuns(obj: JSONObject?): String {
        if (obj == null) return ""
        val simple = obj.optString("simpleText")
        if (simple.isNotBlank()) return simple.trim()
        val runs = obj.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString().trim()
    }

    private fun parseDurationTextMs(raw: String): Long {
        val clean = raw.trim()
        if (clean.isEmpty() || !clean.contains(':')) return 0L
        val parts = clean.split(':').mapNotNull { it.trim().toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60L + parts[1]) * 1000L
            3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
            else -> 0L
        }
    }

    private fun pickBestThumbnail(thumbContainer: JSONObject?): Uri {
        val arr = thumbContainer?.optJSONArray("thumbnails")
            ?: thumbContainer?.optJSONObject("musicThumbnailRenderer")
                ?.optJSONObject("thumbnail")
                ?.optJSONArray("thumbnails")
            ?: return Uri.EMPTY
        var bestUrl = ""
        var bestW = -1
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val u = item.optString("url")
            val w = item.optInt("width", 0)
            if (u.isNotBlank() && w >= bestW) {
                bestW = w
                bestUrl = u
            }
        }
        if (bestUrl.isBlank()) return Uri.EMPTY
        // Апскейлим миниатюры lh3.googleusercontent.com до чётких 544x544
        val hiRes = bestUrl.replace(Regex("=w\\d+-h\\d+"), "=w544-h544")
        return Uri.parse(hiRes)
    }

    private fun parseResponsiveListTrack(renderer: JSONObject): AudioTrack? {
        val videoId = renderer.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: renderer.optJSONObject("overlay")
                ?.optJSONObject("musicItemThumbnailOverlayRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("musicPlayButtonRenderer")
                ?.optJSONObject("playNavigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optString("videoId")
                ?.takeIf { it.isNotBlank() }
            ?: run {
                val flex0 = renderer.optJSONArray("flexColumns")?.optJSONObject(0)
                    ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                    ?.optJSONObject("text")
                    ?.optJSONArray("runs")
                var found: String? = null
                if (flex0 != null) {
                    for (i in 0 until flex0.length()) {
                        val vid = flex0.optJSONObject(i)
                            ?.optJSONObject("navigationEndpoint")
                            ?.optJSONObject("watchEndpoint")
                            ?.optString("videoId")
                        if (!vid.isNullOrBlank()) {
                            found = vid
                            break
                        }
                    }
                }
                found
            }
            ?: return null

        val flexCols = renderer.optJSONArray("flexColumns") ?: return null
        val title = joinRuns(
            flexCols.optJSONObject(0)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
        )
        if (title.isBlank()) return null

        val subText = joinRuns(
            flexCols.optJSONObject(1)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
        )
        val subParts = subText.split("•").map { it.trim() }.filter { it.isNotEmpty() }

        var durationMs = 0L
        val fixedCols = renderer.optJSONArray("fixedColumns")
        if (fixedCols != null) {
            for (i in 0 until fixedCols.length()) {
                val t = joinRuns(
                    fixedCols.optJSONObject(i)
                        ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
                        ?.optJSONObject("text")
                )
                val d = parseDurationTextMs(t)
                if (d > 0L) {
                    durationMs = d
                    break
                }
            }
        }
        if (durationMs == 0L) {
            for (p in subParts.asReversed()) {
                val d = parseDurationTextMs(p)
                if (d > 0L) {
                    durationMs = d
                    break
                }
            }
        }

        val nonTimeParts = subParts.filter { parseDurationTextMs(it) == 0L && !it.equals("Песня", true) && !it.equals("Song", true) && !it.equals("Видео", true) && !it.equals("Video", true) }
        val artist = nonTimeParts.firstOrNull().orEmpty().ifBlank { "YouTube Music" }
        val album = nonTimeParts.getOrNull(1).orEmpty().ifBlank { "YouTube Music" }
        val artUri = pickBestThumbnail(renderer.optJSONObject("thumbnail"))

        return AudioTrack(
            id = makeLocalTrackId(videoId),
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            dateAdded = System.currentTimeMillis() / 1000L,
            uri = Uri.parse("yt://track/$videoId"),
            albumArtUri = artUri,
            fileName = "$videoId.m4a",
            filePath = null,
            folderName = "YouTube Music",
            folderPath = "youtube_music",
            source = TrackSource.YOUTUBE_MUSIC,
            remoteTrackId = videoId
        )
    }

    private fun parsePlaylistPanelTrack(renderer: JSONObject): AudioTrack? {
        val videoId = renderer.optString("videoId").takeIf { it.isNotBlank() } ?: return null
        val title = joinRuns(renderer.optJSONObject("title"))
        if (title.isBlank()) return null
        val byline = joinRuns(renderer.optJSONObject("shortBylineText"))
            .ifBlank { joinRuns(renderer.optJSONObject("longBylineText")) }
        val artist = byline.split("•").firstOrNull()?.trim().orEmpty().ifBlank { "YouTube Music" }
        val durationMs = parseDurationTextMs(joinRuns(renderer.optJSONObject("lengthText")))
        val artUri = pickBestThumbnail(renderer.optJSONObject("thumbnail"))

        return AudioTrack(
            id = makeLocalTrackId(videoId),
            title = title,
            artist = artist,
            album = "YouTube Music",
            durationMs = durationMs,
            dateAdded = System.currentTimeMillis() / 1000L,
            uri = Uri.parse("yt://track/$videoId"),
            albumArtUri = artUri,
            fileName = "$videoId.m4a",
            filePath = null,
            folderName = "YouTube Music",
            folderPath = "youtube_music",
            source = TrackSource.YOUTUBE_MUSIC,
            remoteTrackId = videoId
        )
    }

    private fun collectTracksRecursively(node: Any?, out: MutableList<AudioTrack>, seen: MutableSet<String>) {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("musicResponsiveListItemRenderer")?.let { r ->
                    parseResponsiveListTrack(r)?.let { t ->
                        val vid = t.remoteTrackId
                        if (vid != null && seen.add(vid)) out.add(t)
                    }
                }
                node.optJSONObject("playlistPanelVideoRenderer")?.let { r ->
                    parsePlaylistPanelTrack(r)?.let { t ->
                        val vid = t.remoteTrackId
                        if (vid != null && seen.add(vid)) out.add(t)
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k == "musicResponsiveListItemRenderer" || k == "playlistPanelVideoRenderer") continue
                    collectTracksRecursively(node.opt(k), out, seen)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectTracksRecursively(node.opt(i), out, seen)
                }
            }
        }
    }

    private fun collectPlaylistsRecursively(node: Any?, out: MutableList<YouTubePlaylistSummary>, seen: MutableSet<String>) {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("musicTwoRowItemRenderer")?.let { r ->
                    val browseId = r.optJSONObject("navigationEndpoint")
                        ?.optJSONObject("browseEndpoint")
                        ?.optString("browseId")
                        ?.takeIf { it.isNotBlank() }
                    val title = joinRuns(r.optJSONObject("title"))
                    if (browseId != null && title.isNotBlank() &&
                        (browseId.startsWith("VL") || browseId.startsWith("MPRE") || browseId == "FEmusic_liked_videos") &&
                        seen.add(browseId)
                    ) {
                        val subtitle = joinRuns(r.optJSONObject("subtitle"))
                        val cover = pickBestThumbnail(r.optJSONObject("thumbnailRenderer"))
                        out.add(
                            YouTubePlaylistSummary(
                                browseId = browseId,
                                title = title,
                                subtitle = subtitle.ifBlank { "Плейлист YouTube Music" },
                                coverUri = cover.takeIf { it != Uri.EMPTY }
                            )
                        )
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k == "musicTwoRowItemRenderer") continue
                    collectPlaylistsRecursively(node.opt(k), out, seen)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectPlaylistsRecursively(node.opt(i), out, seen)
                }
            }
        }
    }

    private fun findAccountHeaderRecursively(node: Any?): JSONObject? {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("activeAccountHeaderRenderer")?.let { return it }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val found = findAccountHeaderRecursively(node.opt(keys.next()))
                    if (found != null) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = findAccountHeaderRecursively(node.opt(i))
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun findLyricsBrowseIdRecursively(node: Any?): String? {
        when (node) {
            is JSONObject -> {
                val bid = node.optJSONObject("browseEndpoint")?.optString("browseId")
                if (!bid.isNullOrBlank() && bid.startsWith("MPLYt")) return bid
                val keys = node.keys()
                while (keys.hasNext()) {
                    val found = findLyricsBrowseIdRecursively(node.opt(keys.next()))
                    if (found != null) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = findLyricsBrowseIdRecursively(node.opt(i))
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun findLyricsBodyRecursively(node: Any?): String? {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("musicDescriptionShelfRenderer")?.let { shelf ->
                    val desc = joinRuns(shelf.optJSONObject("description"))
                    if (desc.isNotBlank()) return desc
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val found = findLyricsBodyRecursively(node.opt(keys.next()))
                    if (found != null) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = findLyricsBodyRecursively(node.opt(i))
                    if (found != null) return found
                }
            }
        }
        return null
    }

    suspend fun fetchAccountInfo(cookie: String): Result<YouTubeAccountInfo> = withContext(Dispatchers.IO) {
        runCatching {
            if (extractSapisid(cookie).isNullOrBlank()) {
                error("Войдите в аккаунт Google на YouTube Music")
            }
            val body = JSONObject().apply {
                put("context", webRemixContextJson())
            }
            val (code, text) = postInnerTube("account/account_menu", body, cookie = cookie)
            if (code !in 200..299 || text.isBlank()) {
                error("Ошибка входа в YouTube Music ($code)")
            }
            val root = JSONObject(text)
            val header = findAccountHeaderRecursively(root)
                ?: error("Аккаунт YouTube Music не авторизован — завершите вход в Google")
            val name = joinRuns(header.optJSONObject("accountName")).ifBlank { "YouTube Music" }
            val handle = joinRuns(header.optJSONObject("channelHandle"))
                .ifBlank { joinRuns(header.optJSONObject("email")) }
            val avatar = pickBestThumbnail(header.optJSONObject("accountPhoto")).takeIf { it != Uri.EMPTY }
            YouTubeAccountInfo(name = name, handle = handle, avatarUri = avatar)
        }
    }

    suspend fun fetchLikedTracks(cookie: String): Result<List<AudioTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                put("context", webRemixContextJson())
                put("browseId", "FEmusic_liked_videos")
            }
            val (code, text) = postInnerTube("browse", body, cookie = cookie)
            if (code !in 200..299 || text.isBlank()) error("Не удалось загрузить понравившиеся ($code)")
            val out = ArrayList<AudioTrack>()
            collectTracksRecursively(JSONObject(text), out, HashSet())
            out
        }
    }

    suspend fun fetchPlaylists(cookie: String): Result<List<YouTubePlaylistSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                put("context", webRemixContextJson())
                put("browseId", "FEmusic_liked_playlists")
            }
            val (code, text) = postInnerTube("browse", body, cookie = cookie)
            if (code !in 200..299 || text.isBlank()) error("Не удалось загрузить плейлисты ($code)")
            val out = ArrayList<YouTubePlaylistSummary>()
            collectPlaylistsRecursively(JSONObject(text), out, HashSet())
            out
        }
    }

    suspend fun fetchPlaylistTracks(cookie: String?, browseId: String): Result<List<AudioTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                put("context", webRemixContextJson())
                put("browseId", browseId)
            }
            val (code, text) = postInnerTube("browse", body, cookie = cookie)
            if (code !in 200..299 || text.isBlank()) error("Не удалось открыть плейлист ($code)")
            val out = ArrayList<AudioTrack>()
            collectTracksRecursively(JSONObject(text), out, HashSet())
            out
        }
    }

    suspend fun fetchHomeTracks(cookie: String?): Result<List<AudioTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                put("context", webRemixContextJson())
                put("browseId", "FEmusic_home")
            }
            val (code, text) = postInnerTube("browse", body, cookie = cookie)
            if (code !in 200..299 || text.isBlank()) error("Не удалось загрузить рекомендации ($code)")
            val out = ArrayList<AudioTrack>()
            collectTracksRecursively(JSONObject(text), out, HashSet())
            out.take(40)
        }
    }

    suspend fun searchSongs(cookie: String?, query: String): Result<List<AudioTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = query.trim()
            if (clean.isEmpty()) return@runCatching emptyList()
            // Без visitor-id холодный первый поиск уходит «совсем анонимно» и на подозрительных
            // у YouTube сетях получает bot-check — добираем заранее, как и перед player-запросом.
            if (cookie.isNullOrBlank()) ensureVisitorDataBlocking()
            val body = JSONObject().apply {
                put("context", webRemixContextJson())
                put("query", clean)
                // Фильтр «Песни» в YouTube Music
                put("params", "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D")
            }
            val (code, text) = postInnerTube("search", body, cookie = cookie)
            if (code !in 200..299 || text.isBlank()) error("Ошибка поиска YouTube Music ($code)")
            val out = ArrayList<AudioTrack>()
            val seen = HashSet<String>()
            collectTracksRecursively(JSONObject(text), out, seen)

            // Если по фильтру «Песни» пусто — делаем общий поиск без фильтра
            if (out.isEmpty()) {
                val fallbackBody = JSONObject().apply {
                    put("context", webRemixContextJson())
                    put("query", clean)
                }
                val (fCode, fText) = postInnerTube("search", fallbackBody, cookie = cookie)
                if (fCode in 200..299 && fText.isNotBlank()) {
                    collectTracksRecursively(JSONObject(fText), out, seen)
                }
            }
            out
        }
    }

    suspend fun fetchRadioTracks(cookie: String?, videoId: String): Result<List<AudioTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                put("context", webRemixContextJson())
                put("videoId", videoId)
                put("playlistId", "RDAMVM$videoId")
                put("isAudioOnly", true)
            }
            val (code, text) = postInnerTube("next", body, cookie = cookie)
            if (code !in 200..299 || text.isBlank()) error("Не удалось запустить радио YouTube Music ($code)")
            val out = ArrayList<AudioTrack>()
            collectTracksRecursively(JSONObject(text), out, HashSet())
            out
        }
    }

    suspend fun setLikeStatus(cookie: String, videoId: String, status: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val endpoint = when (status) {
                "LIKE" -> "like/like"
                "DISLIKE" -> "like/dislike"
                else -> "like/removelike"
            }
            val body = JSONObject().apply {
                put("context", webRemixContextJson())
                put("target", JSONObject().apply { put("videoId", videoId) })
            }
            val (code, _) = postInnerTube(endpoint, body, cookie = cookie)
            code in 200..299
        }.getOrDefault(false)
    }

    suspend fun fetchTrackLyrics(cookie: String?, videoId: String): LyricsData? = withContext(Dispatchers.IO) {
        runCatching {
            val nextBody = JSONObject().apply {
                put("context", webRemixContextJson())
                put("videoId", videoId)
                put("isAudioOnly", true)
            }
            val (nCode, nText) = postInnerTube("next", nextBody, cookie = cookie)
            if (nCode !in 200..299 || nText.isBlank()) return@runCatching null
            val lyricsBrowseId = findLyricsBrowseIdRecursively(JSONObject(nText)) ?: return@runCatching null

            val browseBody = JSONObject().apply {
                put("context", webRemixContextJson())
                put("browseId", lyricsBrowseId)
            }
            val (bCode, bText) = postInnerTube("browse", browseBody, cookie = cookie)
            if (bCode !in 200..299 || bText.isBlank()) return@runCatching null
            val lyricsText = findLyricsBodyRecursively(JSONObject(bText))?.takeIf { it.isNotBlank() }
                ?: return@runCatching null

            val lines = lyricsText.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { LyricLine(timeMs = null, text = it) }
            if (lines.isEmpty()) return@runCatching null
            LyricsData(
                lines = lines,
                isSynced = false,
                rawText = lyricsText,
                sourceLabel = "YouTube Music",
                hasWordSync = false
            )
        }.getOrNull()
    }

    /** Выбранный аудиопоток из ответа player: прямая ссылка + itag. */
    private class PickedAudio(val audio: YouTubeResolvedAudio, val itag: Int)

    private fun extractBestAudioFromPlayerResponse(
        json: JSONObject,
        userAgent: String,
        extraHeaders: Map<String, String> = emptyMap()
    ): PickedAudio? {
        val streaming = json.optJSONObject("streamingData") ?: return null
        val adaptive = streaming.optJSONArray("adaptiveFormats")
        val regular = streaming.optJSONArray("formats")

        var best: PickedAudio? = null
        var bestScore = -1

        fun scan(arr: JSONArray?, allowMuxedVideoFallback: Boolean) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                val url = f.optString("url")
                if (url.isBlank() || url.contains("sabr=1")) continue
                val mime = f.optString("mimeType").lowercase()
                val isAudioOnly = mime.startsWith("audio/")
                val isMuxedFallback = allowMuxedVideoFallback && mime.startsWith("video/mp4")
                if (!isAudioOnly && !isMuxedFallback) continue
                val bitrate = f.optInt("bitrate", f.optInt("averageBitrate", 0))
                val itag = f.optInt("itag", 0)

                val isMp4 = mime.contains("mp4") || mime.contains("mp4a")
                val isOpus = mime.contains("opus") || mime.contains("webm")
                var score = if (isAudioOnly) (bitrate / 1000) + 500 else (bitrate / 2000)
                if (isAudioOnly && isMp4) score += 80
                if (isAudioOnly && isOpus) score += 65
                if (itag == 141) score += 120 // 256 kbps AAC Premium
                if (itag == 251) score += 90  // 160 kbps Opus
                if (itag == 140) score += 75  // 128 kbps AAC
                if (itag == 18) score += 40   // 360p MP4 progressive (AAC audio track)

                if (score > bestScore) {
                    bestScore = score
                    val kbps = (bitrate / 1000).coerceAtLeast(64)
                    val label = when {
                        itag == 141 -> "HQ 256 kbps • YT Music"
                        !isAudioOnly -> "AAC 96 kbps • YT Music"
                        isOpus -> "OPUS ${kbps} kbps • YT Music"
                        else -> "AAC ${kbps} kbps • YT Music"
                    }
                    best = PickedAudio(
                        YouTubeResolvedAudio(
                            url = url,
                            userAgent = userAgent,
                            qualityLabel = label,
                            extraHeaders = extraHeaders
                        ),
                        itag
                    )
                }
            }
        }

        scan(adaptive, allowMuxedVideoFallback = false)
        if (best == null) scan(regular, allowMuxedVideoFallback = true)
        return best
    }

    /**
     * HTTP-код googlevideo на запрос потока (-1 — ошибка сети: таймаут, DNS и т.п.).
     *
     * Диапазон имеет значение. Проверено в декабре 2026: у ссылок некоторых клиентов
     * (например ANDROID_VR) короткий запрос `Range: bytes=0-63` проходит с 206, а полный
     * запрос `Range: bytes=0-`, каким его делает ExoPlayer, получает 403 — YouTube требует
     * PO-токен, которого у приложения нет. Поэтому короткая проверка ничего не доказывает:
     * перед отдачей ссылки плееру проверяем именно полный запрос.
     */
    private fun probeStreamUrl(audio: YouTubeResolvedAudio, range: String, timeoutMs: Int): Int {
        return runCatching {
            val conn = (URL(audio.url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", audio.userAgent)
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("Range", range)
                for ((k, v) in audio.extraHeaders) setRequestProperty(k, v)
            }
            try {
                val code = conn.responseCode
                // Убеждаемся, что сервер не только ответил, но и реально начал отдавать данные
                if (code in 200..299) conn.inputStream.use { it.read(ByteArray(4096)) }
                code
            } finally {
                conn.disconnect()
            }
        }.getOrElse { -1 }
    }

    private fun cleanGooglevideoAudioUrl(rawUri: Uri): String {
        val removable = setOf("range", "rn", "rbuf", "alr", "ump", "srfvp")
        val builder = rawUri.buildUpon().clearQuery()
        for (name in rawUri.queryParameterNames) {
            if (name.lowercase() in removable) continue
            for (v in rawUri.getQueryParameters(name)) {
                builder.appendQueryParameter(name, v)
            }
        }
        return builder.build().toString()
    }

    /**
     * Нативный V8-резолвер через скрытый WebView:
     * загружает мобильную страницу YouTube с реальной Google-сессией пользователя и
     * отключённым MSE (`window.MediaSource`), чтобы плеер YouTube не уходил в SABR (`sabr=1`),
     * а сам расшифровал и запросил прямой progressive/audio поток `googlevideo.com`.
     */
    @SuppressLint("SetJavaScriptEnabled")
    private fun resolveViaHiddenWebViewBlocking(
        videoId: String,
        targetUrl: String,
        disableMse: Boolean,
        timeoutSec: Long = 10L
    ): YouTubeResolvedAudio? {
        val ctx = appContextRef ?: return null
        synchronized(webResolverLock) {
            val resultRef = AtomicReference<YouTubeResolvedAudio?>(null)
            val latch = CountDownLatch(1)
            val webViewHolder = AtomicReference<WebView?>(null)
            val originHeader = if (targetUrl.contains("m.youtube.com")) "https://m.youtube.com" else MUSIC_URL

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
                            MOBILE_CHROME_UA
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
                                        val cleanUrl = cleanGooglevideoAudioUrl(uri)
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
                                                val cleanUrl = cleanGooglevideoAudioUrl(Uri.parse(clean))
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

    /** Один клиент InnerTube для player-запроса. */
    private class PlayerClientSpec(
        val name: String,
        val clientName: String,
        val clientVersion: String,
        val clientIdHeader: String,
        val userAgent: String,
        val baseUrl: String,
        val useCookie: Boolean,
        val sendWebOriginHeaders: Boolean,
        val extraClientFields: Map<String, Any>
    ) {
        val logName: String get() = if (useCookie) "$name+cookie" else name
    }

    /**
     * Цепочка клиентов для player-запроса — по актуальному yt-dlp (декабрь 2026):
     * - куки поддерживают только веб-клиенты (MWEB/TV/WEB), поэтому IOS и ANDROID_VR
     *   с куками больше не запрашиваются — для этих клиентов yt-dlp куки запрещает;
     * - MWEB с куками идёт первым: для Premium он даёт прямые ссылки (256 kbps) без PO-токена;
     * - анонимно ссылки, проходящие полный запрос, отдаёт VISIONOS (JS-less дефолт yt-dlp);
     *    IOS и ANDROID_VR для обычных музыкальных треков отвечают 403 (нужен PO-токен),
     *    поэтому идут следом как резерв на случай иной сети/региона.
     */
    private fun buildPlayerClients(hasCookie: Boolean): List<PlayerClientSpec> {
        val yt = "https://www.youtube.com/youtubei/v1"
        val vrFields = mapOf<String, Any>(
            "deviceMake" to "Oculus",
            "deviceModel" to "Quest 3",
            "osName" to "Android",
            "osVersion" to "12L",
            "androidSdkVersion" to 32,
            "hl" to "ru",
            "gl" to "US"
        )
        val iosFields = mapOf<String, Any>(
            "deviceMake" to "Apple",
            "deviceModel" to "iPhone16,2",
            "osName" to "iPhone",
            "osVersion" to "18.3.2.22D82",
            "hl" to "ru",
            "gl" to "US"
        )
        val visionFields = mapOf<String, Any>(
            "userAgent" to VISIONOS_UA,
            "deviceMake" to "Apple",
            "deviceModel" to "RealityDevice17,1",
            "osName" to "visionOS",
            "osVersion" to "26.5.23O471"
        )
        val mwebFields = mapOf<String, Any>(
            "hl" to "ru",
            "gl" to "US",
            "platform" to "MOBILE"
        )
        return buildList {
            if (hasCookie) {
                add(
                    PlayerClientSpec(
                        "MWEB", "MWEB", MWEB_VERSION, "2", MWEB_UA,
                        "https://m.youtube.com/youtubei/v1", useCookie = true,
                        sendWebOriginHeaders = true, extraClientFields = mwebFields
                    )
                )
            }
            add(
                PlayerClientSpec(
                    "VISIONOS", "VISIONOS", VISIONOS_VERSION, "101", VISIONOS_UA, yt,
                    useCookie = false, sendWebOriginHeaders = false, extraClientFields = visionFields
                )
            )
            add(
                PlayerClientSpec(
                    "IOS", "IOS", IOS_VERSION, "5", IOS_UA, yt,
                    useCookie = false, sendWebOriginHeaders = false, extraClientFields = iosFields
                )
            )
            // Ссылки ANDROID_VR коротким запросом проходят, но полный запрос часто получает 403
            // (нужен PO-токен), поэтому клиент — последний в цепочке.
            add(
                PlayerClientSpec(
                    "ANDROID_VR", "ANDROID_VR", ANDROID_VR_VERSION, "28", ANDROID_VR_UA, yt,
                    useCookie = false, sendWebOriginHeaders = false, extraClientFields = vrFields
                )
            )
        }
    }

    /**
     * Один player-запрос через [spec] + проверка полученной ссылки полным запросом
     * (а при [smallProbe] — ещё и коротким `0-63`, чтобы диагностика показала разницу).
     * Любой исход (включая исключение сети) описан в результате — ничего не глотается молча.
     */
    private fun tryPlayerClient(
        videoId: String,
        spec: PlayerClientSpec,
        cookie: String?,
        smallProbe: Boolean = false
    ): PlayerAttempt {
        val startedAt = SystemClock.elapsedRealtime()
        var httpCode = 0
        try {
            val clientJson = JSONObject().apply {
                put("clientName", spec.clientName)
                put("clientVersion", spec.clientVersion)
                for ((k, v) in spec.extraClientFields) put(k, v)
            }
            val body = JSONObject().apply {
                put("context", JSONObject().apply { put("client", clientJson) })
                put("videoId", videoId)
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            }
            val (code, text) = postInnerTube(
                endpoint = "player",
                body = body,
                cookie = if (spec.useCookie) cookie else null,
                userAgent = spec.userAgent,
                clientNameHeader = spec.clientIdHeader,
                clientVersionHeader = spec.clientVersion,
                baseUrl = spec.baseUrl
            )
            httpCode = code
            val ms = SystemClock.elapsedRealtime() - startedAt
            if (code !in 200..299 || text.isBlank()) {
                return PlayerAttempt(client = spec.logName, httpCode = code, ms = ms)
            }
            val json = JSONObject(text)
            val playability = json.optJSONObject("playabilityStatus")
            val formats = ArrayList<JSONObject>()
            json.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats")?.let { arr ->
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { formats += it }
            }
            var attempt = PlayerAttempt(
                client = spec.logName,
                httpCode = code,
                ms = ms,
                status = playability?.optString("status").orEmpty(),
                reason = playability?.optString("reason").orEmpty(),
                audioFormats = formats.count { it.optString("mimeType").startsWith("audio/") },
                directUrls = formats.count {
                    it.optString("mimeType").startsWith("audio/") && it.optString("url").isNotBlank()
                }
            )
            val hdrs = if (spec.sendWebOriginHeaders) {
                mapOf("Origin" to "https://m.youtube.com", "Referer" to "https://m.youtube.com/")
            } else emptyMap()
            val picked = extractBestAudioFromPlayerResponse(json, spec.userAgent, hdrs) ?: return attempt
            attempt = attempt.copy(itag = picked.itag, audio = picked.audio)
            val small = if (smallProbe) probeStreamUrl(picked.audio, "bytes=0-63", 6_000) else 0
            val full = probeStreamUrl(picked.audio, "bytes=0-", 8_000)
            return attempt.copy(smallProbeCode = small, fullProbeCode = full)
        } catch (e: Exception) {
            return PlayerAttempt(
                client = spec.logName,
                httpCode = httpCode,
                ms = SystemClock.elapsedRealtime() - startedAt,
                error = "${e::class.java.simpleName}: ${e.message}"
            )
        }
    }

    /**
     * Синхронно получает прямую HTTPS-ссылку на аудиопоток YouTube Music.
     *
     * 1) добирает полный X-Goog-Visitor-Id из ytcfg (ensureVisitorDataBlocking) — без него
     *    ссылки на поток полным запросом получают 403;
     * 2) идёт по цепочке клиентов из [buildPlayerClients] и для каждой ссылки проверяет
     *    ПОЛНЫЙ запрос (`Range: bytes=0-`): 2xx — отдаём плееру, 403 — клиенту нужен PO-токен,
     *    запоминаем и больше не просим; ошибка сети — отдаём эту ссылку как неподтверждённую;
     * 3) если ни одна ссылка не подтвердилась — скрытый WebView с отключённым MSE на
     *    `m.youtube.com` и `music.youtube.com` (настоящий веб-плеер сам решает подпись и PO-токен).
     *
     * Каждая попытка пишется в лог (тег YouTubeMusic) и в [lastResolveTrace] для диагностики.
     */
    fun resolveAudioStreamBlocking(videoId: String): YouTubeResolvedAudio? {
        val now = SystemClock.elapsedRealtime()
        audioCache[videoId]?.let { cached ->
            if (now < cached.expiresAtRealtimeMs) return cached.audio
        }

        ensureVisitorDataBlocking()

        val cookie = activeCookie
        val attempts = ArrayList<PlayerAttempt>()
        var confirmed: YouTubeResolvedAudio? = null
        var unconfirmed: YouTubeResolvedAudio? = null

        if (blockedUntil.size > 256) blockedUntil.clear()
        for (spec in buildPlayerClients(hasCookie = !cookie.isNullOrBlank())) {
            val blockKey = if (spec.useCookie) spec.logName else "${spec.logName}|$videoId"
            if ((blockedUntil[blockKey] ?: 0L) > now) continue
            val attempt = tryPlayerClient(videoId, spec, cookie)
            attempts += attempt
            Log.i(
                "YouTubeMusic",
                "player[${attempt.client}] HTTP ${attempt.httpCode} ${attempt.ms}ms status=${attempt.status} " +
                    "reason=${attempt.reason} audio=${attempt.audioFormats} direct=${attempt.directUrls} " +
                    "itag=${attempt.itag} probe=${attempt.smallProbeCode}/${attempt.fullProbeCode}" +
                    (attempt.error?.let { " err=$it" } ?: "")
            )
            val audio = attempt.audio ?: continue
            when (attempt.fullProbeCode) {
                in 200..299 -> {
                    confirmed = audio
                    break
                }
                401, 403, 410 -> blockedUntil[blockKey] = now + CLIENT_VIDEO_BLOCK_MS
                // Ошибка сети/таймаут: остальные клиенты упрутся в то же самое — не тратим время,
                // отдаём эту ссылку плееру как неподтверждённую
                else -> {
                    unconfirmed = audio
                    break
                }
            }
        }

        var via: String? = null
        var result: YouTubeResolvedAudio? = confirmed ?: unconfirmed
        if (result == null) {
            val viaMobileWeb = resolveViaHiddenWebViewBlocking(
                videoId = videoId,
                targetUrl = "https://m.youtube.com/watch?v=$videoId",
                disableMse = true,
                timeoutSec = 9L
            )
            if (viaMobileWeb != null) {
                result = viaMobileWeb
                via = "WebView m.youtube.com"
            }
        }
        if (result == null) {
            val viaMusicWeb = resolveViaHiddenWebViewBlocking(
                videoId = videoId,
                targetUrl = "https://music.youtube.com/watch?v=$videoId",
                disableMse = true,
                timeoutSec = 9L
            )
            if (viaMusicWeb != null) {
                result = viaMusicWeb
                via = "WebView music.youtube.com"
            }
        }

        val audio = result
        if (audio == null) {
            lastResolveTrace = ResolveTrace(videoId, System.currentTimeMillis(), null, attempts.toList())
            // Свежий visitorData при следующей попытке: старый мог получить «плохую» репутацию
            resetVisitorData()
            Log.w(
                "YouTubeMusic",
                "resolveAudioStreamBlocking failed for videoId=$videoId: " +
                    attempts.joinToString { "[${it.client}] HTTP ${it.httpCode} ${it.status} probe=${it.fullProbeCode}" }
            )
            return null
        }
        qualityLabelCache[videoId] = audio.qualityLabel
        audioCache[videoId] = CachedAudio(audio = audio, expiresAtRealtimeMs = now + STREAM_CACHE_TTL_MS)
        lastResolveTrace = ResolveTrace(
            videoId = videoId,
            wallTimeMs = System.currentTimeMillis(),
            via = via ?: attempts.firstOrNull { it.audio === audio }?.client,
            attempts = attempts.map { it.copy(audio = null) }
        )
        return audio
    }
}
// ==================== Менеджер YouTube Music ====================

actual object YouTubeMusicManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(YouTubeAccountState())
    val state: StateFlow<YouTubeAccountState> = _state.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var currentCookie: String? = null

    /** Куки активного аккаунта для диагностики (в отчёт попадает только факт их наличия). */
    fun activeCookieForDiagnostics(): String? = currentCookie

    private var searchJob: Job? = null

    private val ytMusicCookieOrigins = listOf(
        "https://music.youtube.com",
        "https://www.youtube.com",
        "https://youtube.com",
        "https://m.youtube.com"
    )

    private fun attachHooks() {
        YouTubeMusicApi.onSessionExpired = {
            _state.update { st ->
                if (st.isLoggedIn && !st.isSessionExpired) st.copy(isSessionExpired = true) else st
            }
        }
    }

    fun ensureInitialized(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        attachHooks()
        if (_state.value.isInitialized) return

        val savedCookie = YouTubeAuthStore.loadCookie(ctx)
        val cachedAcc = YouTubeAuthStore.loadAccount(ctx)
        val activeSignedIn = YouTubeAuthStore.isActiveSignedIn(ctx)

        if (!savedCookie.isNullOrBlank() && activeSignedIn) {
            currentCookie = savedCookie
            YouTubeMusicApi.configure(ctx, savedCookie)
            _state.update {
                it.copy(
                    isInitialized = true,
                    isLoggedIn = true,
                    isSessionExpired = false,
                    account = cachedAcc,
                    lastAccount = cachedAcc
                )
            }
            scope.launch {
                YouTubeMusicApi.fetchAccountInfo(savedCookie).onSuccess { fresh ->
                    YouTubeAuthStore.saveSession(ctx, savedCookie, fresh)
                    _state.update {
                        it.copy(
                            account = fresh,
                            lastAccount = fresh,
                            isLoggedIn = true,
                            isSessionExpired = false,
                            authError = null
                        )
                    }
                    refreshLibrary()
                }.onFailure { err ->
                    val is401 = err.message?.contains("(401)") == true
                    if (cachedAcc != null) {
                        _state.update { it.copy(isSessionExpired = is401) }
                        if (!is401) refreshLibrary()
                    } else {
                        _state.update { it.copy(authError = err.message, isSessionExpired = is401) }
                    }
                }
            }
        } else {
            YouTubeMusicApi.configure(ctx, null)
            _state.update {
                it.copy(
                    isInitialized = true,
                    isLoggedIn = false,
                    account = null,
                    lastAccount = cachedAcc
                )
            }
        }
    }

    fun loginWithCookies(context: Context, cookieHeader: String, onSuccess: () -> Unit = {}) {
        val ctx = context.applicationContext
        appContext = ctx
        attachHooks()
        val clean = cookieHeader.trim()
        if (YouTubeMusicApi.extractSapisid(clean).isNullOrBlank()) {
            _state.update { it.copy(authError = "Завершите вход в Google на YouTube Music") }
            return
        }
        _state.update { it.copy(isLoadingAuth = true, authError = null) }
        YouTubeMusicApi.configure(ctx, clean)
        scope.launch {
            YouTubeMusicApi.fetchAccountInfo(clean).onSuccess { acc ->
                currentCookie = clean
                YouTubeAuthStore.saveSession(ctx, clean, acc)
                _state.update {
                    it.copy(
                        isInitialized = true,
                        isLoggedIn = true,
                        isLoadingAuth = false,
                        isSessionExpired = false,
                        authError = null,
                        account = acc,
                        lastAccount = acc
                    )
                }
                refreshLibrary()
                onSuccess()
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isLoadingAuth = false,
                        authError = err.message ?: "Не удалось войти в YouTube Music"
                    )
                }
            }
        }
    }

    /**
     * Мягкий выход: скрывает вкладку YouTube Music, но ЗАПОМИНАЕТ последний аккаунт и сессию
     * для возврата в 1 нажатие.
     */
    fun logout(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val remembered = _state.value.account ?: _state.value.lastAccount ?: YouTubeAuthStore.loadAccount(ctx)
        YouTubeAuthStore.setActiveSignedIn(ctx, false)
        currentCookie = null
        YouTubeMusicApi.configure(ctx, null)
        _state.value = YouTubeAccountState(
            isInitialized = true,
            isLoggedIn = false,
            lastAccount = remembered
        )
    }

    fun reconnectLastAccount(
        context: Context,
        onSuccess: () -> Unit = {},
        onNeedInteractiveAuth: () -> Unit = {}
    ) {
        val ctx = context.applicationContext
        appContext = ctx
        attachHooks()
        val saved = YouTubeAuthStore.loadCookie(ctx) ?: YouTubeMusicApi.readMusicCookieFromWebView()
        if (saved.isNullOrBlank()) {
            onNeedInteractiveAuth()
            return
        }
        _state.update { it.copy(isLoadingAuth = true, authError = null) }
        YouTubeMusicApi.configure(ctx, saved)
        scope.launch {
            YouTubeMusicApi.fetchAccountInfo(saved).onSuccess { acc ->
                currentCookie = saved
                YouTubeAuthStore.saveSession(ctx, saved, acc)
                _state.update {
                    it.copy(
                        isInitialized = true,
                        isLoggedIn = true,
                        isLoadingAuth = false,
                        isSessionExpired = false,
                        authError = null,
                        account = acc,
                        lastAccount = acc
                    )
                }
                refreshLibrary()
                onSuccess()
            }.onFailure {
                _state.update { it.copy(isLoadingAuth = false, authError = null) }
                onNeedInteractiveAuth()
            }
        }
    }

    /**
     * Полная смена аккаунта: чистит cookie ТОЛЬКО доменов YouTube Music, не трогая Google и другие стриминги.
     */
    fun switchAccount(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        YouTubeAuthStore.clearSession(ctx)
        currentCookie = null
        YouTubeMusicApi.configure(ctx, null)
        clearDomainCookiesOnly(ytMusicCookieOrigins)
        _state.value = YouTubeAccountState(isInitialized = true, isLoggedIn = false, lastAccount = null)
    }

    fun refreshLibrary() {
        val cookie = currentCookie ?: return
        if (_state.value.isLoadingLibrary) return
        _state.update { it.copy(isLoadingLibrary = true, libraryError = null) }
        scope.launch {
            val likesRes = YouTubeMusicApi.fetchLikedTracks(cookie)
            val playlistsRes = YouTubeMusicApi.fetchPlaylists(cookie)
            val homeRes = YouTubeMusicApi.fetchHomeTracks(cookie)

            val liked = likesRes.getOrNull() ?: _state.value.likedTracks
            val playlists = playlistsRes.getOrNull() ?: _state.value.playlists
            val home = homeRes.getOrNull() ?: _state.value.homeTracks
            val err = likesRes.exceptionOrNull()?.message ?: playlistsRes.exceptionOrNull()?.message

            _state.update {
                it.copy(
                    likedTracks = liked,
                    likedVideoIds = liked.mapNotNullTo(HashSet()) { t -> t.remoteTrackId },
                    playlists = playlists,
                    homeTracks = home,
                    isLoadingLibrary = false,
                    libraryError = if (liked.isEmpty() && playlists.isEmpty() && home.isEmpty()) err else null
                )
            }
        }
    }

    fun openPlaylist(playlist: YouTubePlaylistSummary) {
        val cookie = currentCookie
        _state.update {
            it.copy(openedPlaylist = playlist, openedPlaylistTracks = emptyList(), isLoadingPlaylistTracks = true)
        }
        scope.launch {
            val tracks = YouTubeMusicApi.fetchPlaylistTracks(cookie, playlist.browseId).getOrDefault(emptyList())
            _state.update {
                if (it.openedPlaylist?.browseId == playlist.browseId) {
                    it.copy(openedPlaylistTracks = tracks, isLoadingPlaylistTracks = false)
                } else it
            }
        }
    }

    fun closePlaylist() {
        _state.update { it.copy(openedPlaylist = null, openedPlaylistTracks = emptyList(), isLoadingPlaylistTracks = false) }
    }

    fun onSearchQueryChange(query: String) {
        _state.update { it.copy(searchQuery = query, searchError = null) }
        searchJob?.cancel()
        val clean = query.trim()
        if (clean.isEmpty()) {
            _state.update { it.copy(searchResults = emptyList(), isSearching = false, searchError = null) }
            return
        }
        searchJob = scope.launch {
            delay(360L)
            _state.update { it.copy(isSearching = true, searchError = null) }
            YouTubeMusicApi.searchSongs(currentCookie, clean).onSuccess { list ->
                _state.update { it.copy(searchResults = list, isSearching = false) }
            }.onFailure { err ->
                _state.update { it.copy(isSearching = false, searchError = err.message ?: "Ошибка поиска YouTube Music") }
            }
        }
    }

    fun submitSearchNow() {
        val clean = _state.value.searchQuery.trim()
        if (clean.isEmpty()) return
        searchJob?.cancel()
        searchJob = scope.launch {
            _state.update { it.copy(isSearching = true, searchError = null) }
            YouTubeMusicApi.searchSongs(currentCookie, clean).onSuccess { list ->
                _state.update { it.copy(searchResults = list, isSearching = false) }
            }.onFailure { err ->
                _state.update { it.copy(isSearching = false, searchError = err.message ?: "Ошибка поиска YouTube Music") }
            }
        }
    }

    fun toggleLike(track: AudioTrack): Boolean {
        val vid = track.remoteTrackId ?: return false
        val cookie = currentCookie ?: return false
        val willLike = vid !in _state.value.likedVideoIds

        _state.update { st ->
            val nextIds = if (willLike) st.likedVideoIds + vid else st.likedVideoIds - vid
            val nextList = if (willLike) {
                if (st.likedTracks.any { it.remoteTrackId == vid }) st.likedTracks else listOf(track) + st.likedTracks
            } else {
                st.likedTracks.filterNot { it.remoteTrackId == vid }
            }
            st.copy(likedVideoIds = nextIds, likedTracks = nextList)
        }
        scope.launch {
            YouTubeMusicApi.setLikeStatus(cookie, vid, if (willLike) "LIKE" else "INDIFFERENT")
        }
        return willLike
    }

    fun dislikeTrack(track: AudioTrack) {
        val vid = track.remoteTrackId ?: return
        val cookie = currentCookie ?: return
        if (vid in _state.value.likedVideoIds) {
            _state.update { st ->
                st.copy(
                    likedVideoIds = st.likedVideoIds - vid,
                    likedTracks = st.likedTracks.filterNot { it.remoteTrackId == vid }
                )
            }
        }
        scope.launch {
            YouTubeMusicApi.setLikeStatus(cookie, vid, "DISLIKE")
        }
    }

    actual suspend fun fetchRadioTracks(videoId: String): List<AudioTrack> =
        YouTubeMusicApi.fetchRadioTracks(currentCookie, videoId).getOrDefault(emptyList())

    actual suspend fun fetchLyrics(videoId: String): LyricsData? =
        YouTubeMusicApi.fetchTrackLyrics(currentCookie, videoId)
}

// ==================== WebView-вход в YouTube Music ====================

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeMusicAuthDialog(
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
                                loadUrl(YouTubeMusicApi.SIGNIN_URL)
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

// ==================== Вкладка «YouTube Music» (слева от «Моей волны») ====================

@Composable
fun YouTubeMusicTabContent(
    state: YouTubeAccountState,
    currentTrackId: Long?,
    isPlaying: Boolean,
    onPlayTracks: (List<AudioTrack>, Int) -> Unit,
    onToggleLike: (AudioTrack) -> Unit,
    onRefreshLibrary: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onOpenPlaylist: (YouTubePlaylistSummary) -> Unit,
    onClosePlaylist: () -> Unit,
    onRelogin: () -> Unit = {},
    onRunDiagnostics: () -> Unit = {}
) {
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val ytRed = Color(0xFFFF0033)

    var selectedSection by remember { mutableIntStateOf(0) } // 0 = Понравившиеся, 1 = Плейлисты, 2 = Главная

    val openedPlaylist = state.openedPlaylist
    if (openedPlaylist != null) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClosePlaylist) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = openedPlaylist.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = openedPlaylist.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (state.openedPlaylistTracks.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = { onPlayTracks(state.openedPlaylistTracks, 0) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Играть", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (state.isLoadingPlaylistTracks) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ytRed)
                }
            } else if (state.openedPlaylistTracks.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("В плейлисте нет доступных треков", color = muted)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 20.dp)
                ) {
                    itemsIndexed(state.openedPlaylistTracks, key = { idx, t -> "${t.id}_$idx" }) { idx, track ->
                        YouTubeTrackRow(
                            track = track,
                            isCurrent = track.id == currentTrackId,
                            isPlaying = isPlaying && track.id == currentTrackId,
                            isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedVideoIds,
                            accent = ytRed,
                            onClick = { onPlayTracks(state.openedPlaylistTracks, idx) },
                            onToggleLike = { onToggleLike(track) }
                        )
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (state.isSessionExpired) {
            item(key = "yt_session_expired") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ytRed.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, ytRed.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Сессия YouTube Music истекла",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = onSurface
                            )
                            Text(
                                text = "Обновите вход для доступа к лайкам и плейлистам",
                                style = MaterialTheme.typography.labelSmall,
                                color = muted
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = onRelogin,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Обновить", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Поиск по YouTube Music
        item(key = "yt_search") {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Поиск треков в YouTube Music…") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Rounded.Close, "Очистить")
                        }
                    } else {
                        IconButton(onClick = onRefreshLibrary) {
                            Icon(Icons.Rounded.Refresh, "Обновить")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmitSearch() }),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Самопроверка интеграции: сеть → visitor-id → поиск → ссылка на поток → воспроизведение
        item(key = "yt_diag") {
            Text(
                text = "Не играет? Диагностика YouTube Music",
                style = MaterialTheme.typography.labelMedium,
                color = muted,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onRunDiagnostics)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }

        if (state.searchQuery.isNotBlank()) {
            if (state.isSearching) {
                item(key = "yt_searching") {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = ytRed)
                    }
                }
            } else if (!state.searchError.isNullOrBlank()) {
                item(key = "yt_search_err") {
                    Text(state.searchError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            } else if (state.searchResults.isEmpty()) {
                item(key = "yt_search_empty") {
                    Text("Ничего не найдено в YouTube Music", color = muted, style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                itemsIndexed(state.searchResults, key = { idx, t -> "yt_sr_${t.id}_$idx" }) { idx, track ->
                    YouTubeTrackRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        isPlaying = isPlaying && track.id == currentTrackId,
                        isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedVideoIds,
                        accent = ytRed,
                        onClick = { onPlayTracks(state.searchResults, idx) },
                        onToggleLike = { onToggleLike(track) }
                    )
                }
            }
            return@LazyColumn
        }

        // Переключатель разделов: Понравившиеся / Плейлисты / Главная
        item(key = "yt_sections") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "Лайки (${state.likedTracks.size})",
                    "Плейлисты (${state.playlists.size})",
                    "Главная"
                ).forEachIndexed { idx, label ->
                    val active = selectedSection == idx
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (active) ytRed else surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .clickable { selectedSection = idx }
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) Color.White else onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (state.isLoadingLibrary && state.likedTracks.isEmpty() && state.playlists.isEmpty() && state.homeTracks.isEmpty()) {
            item(key = "yt_loading_lib") {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ytRed)
                }
            }
        } else {
            when (selectedSection) {
                0 -> {
                    if (state.likedTracks.isEmpty()) {
                        item(key = "yt_likes_empty") {
                            Text(
                                text = state.libraryError ?: "Понравившиеся треки пока не загружены. Потяните или нажмите обновить.",
                                color = muted,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(vertical = 18.dp)
                            )
                        }
                    } else {
                        itemsIndexed(state.likedTracks, key = { idx, t -> "yt_lk_${t.id}_$idx" }) { idx, track ->
                            YouTubeTrackRow(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                isPlaying = isPlaying && track.id == currentTrackId,
                                isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedVideoIds,
                                accent = ytRed,
                                onClick = { onPlayTracks(state.likedTracks, idx) },
                                onToggleLike = { onToggleLike(track) }
                            )
                        }
                    }
                }

                1 -> {
                    if (state.playlists.isEmpty()) {
                        item(key = "yt_pl_empty") {
                            Text("Плейлисты YouTube Music не найдены", color = muted, modifier = Modifier.padding(vertical = 18.dp))
                        }
                    } else {
                        itemsIndexed(state.playlists, key = { idx, pl -> "yt_pl_${pl.browseId}_$idx" }) { _, pl ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onOpenPlaylist(pl) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(ytRed.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (pl.coverUri != null) {
                                            val ctx = LocalContext.current
                                            val req = remember(pl.coverUri) {
                                                ImageRequest.Builder(ctx)
                                                    .data(pl.coverUri)
                                                    .size(160)
                                                    .allowHardware(true)
                                                    .build()
                                            }
                                            AsyncImage(req, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                        } else {
                                            Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = ytRed)
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = pl.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = pl.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = muted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(Icons.Rounded.PlayArrow, null, tint = ytRed)
                                }
                            }
                        }
                    }
                }

                else -> {
                    if (state.homeTracks.isEmpty()) {
                        item(key = "yt_home_empty") {
                            Text("Подборка рекомендаций пока пуста", color = muted, modifier = Modifier.padding(vertical = 18.dp))
                        }
                    } else {
                        itemsIndexed(state.homeTracks, key = { idx, t -> "yt_hm_${t.id}_$idx" }) { idx, track ->
                            YouTubeTrackRow(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                isPlaying = isPlaying && track.id == currentTrackId,
                                isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedVideoIds,
                                accent = ytRed,
                                onClick = { onPlayTracks(state.homeTracks, idx) },
                                onToggleLike = { onToggleLike(track) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YouTubeTrackRow(
    track: AudioTrack,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isLiked: Boolean,
    accent: Color,
    onClick: () -> Unit,
    onToggleLike: () -> Unit
) {
    val ctx = LocalContext.current
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isCurrent) accent.copy(alpha = 0.14f) else surfaceVariant.copy(alpha = 0.42f),
        border = if (isCurrent) BorderStroke(1.dp, accent.copy(alpha = 0.55f)) else null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                if (track.albumArtUri != Uri.EMPTY) {
                    val req = remember(track.albumArtUri) {
                        ImageRequest.Builder(ctx)
                            .data(track.albumArtUri)
                            .size(160)
                            .memoryCacheKey("art_${track.albumArtUri}_160")
                            .allowHardware(true)
                            .build()
                    }
                    AsyncImage(req, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(Icons.Rounded.MusicNote, null, tint = accent)
                }
                if (isPlaying) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.42f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.GraphicEq, null, tint = accent, modifier = Modifier.size(22.dp))
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isCurrent) accent else onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.labelSmall,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onToggleLike, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Нравится",
                    tint = if (isLiked) accent else muted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
