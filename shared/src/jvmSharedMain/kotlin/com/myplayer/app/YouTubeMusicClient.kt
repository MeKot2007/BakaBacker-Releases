package com.myplayer.app

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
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
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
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

    fun saveSession(context: Context, cookieHeader: String, account: YouTubeAccountInfo) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putString(KEY_NAME, account.name)
            .putString(KEY_HANDLE, account.handle)
            .putString(KEY_AVATAR, account.avatarUri?.toString().orEmpty())
            .putBoolean(KEY_ACTIVE_SIGNED_IN, true)

        val encrypted = ServiceSecretBox.seal(KEYSTORE_ALIAS, cookieHeader.toByteArray(Charsets.UTF_8))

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
            val decrypted = ServiceSecretBox.unseal(KEYSTORE_ALIAS, enc, ivStr)?.toString(Charsets.UTF_8)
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

object YouTubeMusicApi {
    const val MUSIC_URL = "https://music.youtube.com"

    private const val API_BASE = "https://music.youtube.com/youtubei/v1"
    private const val WEB_REMIX_VERSION = "1.20260301.01.00"
    private const val WEB_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
    internal const val MOBILE_CHROME_UA =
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
    private val visitorDataLock = Any()
    /**
     * Кому YouTube отказал полным запросом потока (403): «клиент|видео» → до какого момента
     * (elapsedRealtime). MWEB с куками блокируется на всю сессию: отказ зависит от аккаунта
     * (Premium), а не от видео.
     */
    private val blockedUntil = ConcurrentHashMap<String, Long>()
    @Volatile
    internal var appContextRef: Context? = null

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

    /** Cookie аккаунта Google для страницы сервиса (резолвер через страницу работает с той же сессией). */
    internal fun pageCookiesHeader(): String? = activeCookie

    fun getCachedQualityLabel(videoId: String?): String? =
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
        val music = readServiceCookies("https://music.youtube.com").orEmpty()
        val yt = readServiceCookies("https://www.youtube.com").orEmpty()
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
                    val vd = parseLenientJsonObject(text).optJSONObject("responseContext")?.optString("visitorData")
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
                    val vd = parseLenientJsonObject(text).optJSONObject("responseContext")?.optString("visitorData")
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
            val root = parseLenientJsonObject(text)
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
            collectTracksRecursively(parseLenientJsonObject(text), out, HashSet())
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
            collectPlaylistsRecursively(parseLenientJsonObject(text), out, HashSet())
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
            collectTracksRecursively(parseLenientJsonObject(text), out, HashSet())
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
            collectTracksRecursively(parseLenientJsonObject(text), out, HashSet())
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
            collectTracksRecursively(parseLenientJsonObject(text), out, seen)

            // Если по фильтру «Песни» пусто — делаем общий поиск без фильтра
            if (out.isEmpty()) {
                val fallbackBody = JSONObject().apply {
                    put("context", webRemixContextJson())
                    put("query", clean)
                }
                val (fCode, fText) = postInnerTube("search", fallbackBody, cookie = cookie)
                if (fCode in 200..299 && fText.isNotBlank()) {
                    collectTracksRecursively(parseLenientJsonObject(fText), out, seen)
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
            collectTracksRecursively(parseLenientJsonObject(text), out, HashSet())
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
            val lyricsBrowseId = findLyricsBrowseIdRecursively(parseLenientJsonObject(nText)) ?: return@runCatching null

            val browseBody = JSONObject().apply {
                put("context", webRemixContextJson())
                put("browseId", lyricsBrowseId)
            }
            val (bCode, bText) = postInnerTube("browse", browseBody, cookie = cookie)
            if (bCode !in 200..299 || bText.isBlank()) return@runCatching null
            val lyricsText = findLyricsBodyRecursively(parseLenientJsonObject(bText))?.takeIf { it.isNotBlank() }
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

    internal fun cleanGooglevideoAudioUrl(rawUri: Uri): String {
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
            val json = parseLenientJsonObject(text)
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
            val viaMobileWeb = resolveViaPageScriptBlocking(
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
            val viaMusicWeb = resolveViaPageScriptBlocking(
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

object YouTubeMusicManager {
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

    suspend fun fetchRadioTracks(videoId: String): List<AudioTrack> =
        YouTubeMusicApi.fetchRadioTracks(currentCookie, videoId).getOrDefault(emptyList())

    suspend fun fetchLyrics(videoId: String): LyricsData? =
        YouTubeMusicApi.fetchTrackLyrics(currentCookie, videoId)
}
