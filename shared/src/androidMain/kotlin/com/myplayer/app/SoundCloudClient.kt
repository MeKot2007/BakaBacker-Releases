package com.myplayer.app

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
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
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.math.abs

/**
 * Точечная очистка WebView-cookie ТОЛЬКО для доменов конкретного сервиса,
 * не затрагивая другие стриминги и общую авторизацию Google.
 */
fun clearDomainCookiesOnly(origins: List<String>) {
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

// ==================== Безопасное хранение сессии SoundCloud ====================

private object SoundCloudAuthStore {
    private const val PREFS_NAME = "baka_soundcloud_auth"
    private const val KEY_TOKEN_ENC = "sc_token_enc"
    private const val KEY_TOKEN_IV = "sc_token_iv"
    private const val KEY_TOKEN_PLAIN = "sc_token_plain"
    private const val KEY_CLIENT_ID = "sc_client_id"
    private const val KEY_CLIENT_ID_TS = "sc_client_id_ts"
    private const val KEY_UID = "sc_uid"
    private const val KEY_USERNAME = "sc_username"
    private const val KEY_PERMALINK = "sc_permalink"
    private const val KEY_AVATAR = "sc_avatar"
    private const val KEY_ACTIVE_SIGNED_IN = "sc_active_signed_in"
    private const val KEYSTORE_ALIAS = "BakaBackerSoundCloudAuthKey"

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

    fun saveSession(context: Context, oauthToken: String, account: SoundCloudAccountInfo) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putLong(KEY_UID, account.id)
            .putString(KEY_USERNAME, account.username)
            .putString(KEY_PERMALINK, account.permalink)
            .putString(KEY_AVATAR, account.avatarUri?.toString().orEmpty())
            .putBoolean(KEY_ACTIVE_SIGNED_IN, true)

        val key = getOrCreateKey()
        val encrypted = if (key != null) {
            runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val ct = cipher.doFinal(oauthToken.toByteArray(Charsets.UTF_8))
                Base64.encodeToString(ct, Base64.NO_WRAP) to Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            }.getOrNull()
        } else null

        if (encrypted != null) {
            editor.putString(KEY_TOKEN_ENC, encrypted.first).putString(KEY_TOKEN_IV, encrypted.second).remove(KEY_TOKEN_PLAIN)
        } else {
            editor.putString(KEY_TOKEN_PLAIN, Base64.encodeToString(oauthToken.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
                .remove(KEY_TOKEN_ENC).remove(KEY_TOKEN_IV)
        }
        editor.apply()
    }

    fun loadToken(context: Context): String? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enc = prefs.getString(KEY_TOKEN_ENC, null)
        val ivStr = prefs.getString(KEY_TOKEN_IV, null)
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
        val fallback = prefs.getString(KEY_TOKEN_PLAIN, null)
        return if (!fallback.isNullOrBlank()) {
            runCatching { String(Base64.decode(fallback, Base64.NO_WRAP), Charsets.UTF_8) }.getOrNull()
        } else null
    }

    fun loadAccount(context: Context): SoundCloudAccountInfo? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uid = prefs.getLong(KEY_UID, 0L)
        if (uid <= 0L) return null
        val av = prefs.getString(KEY_AVATAR, null)?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
        return SoundCloudAccountInfo(
            id = uid,
            username = prefs.getString(KEY_USERNAME, "SoundCloud") ?: "SoundCloud",
            permalink = prefs.getString(KEY_PERMALINK, "") ?: "",
            avatarUri = av
        )
    }

    fun saveCachedClientId(context: Context, clientId: String) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CLIENT_ID, clientId)
            .putLong(KEY_CLIENT_ID_TS, System.currentTimeMillis())
            .apply()
    }

    fun loadCachedClientId(context: Context): Pair<String?, Long> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_CLIENT_ID, null) to prefs.getLong(KEY_CLIENT_ID_TS, 0L)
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
        val (cid, ts) = loadCachedClientId(context)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply {
                if (!cid.isNullOrBlank()) {
                    putString(KEY_CLIENT_ID, cid)
                    putLong(KEY_CLIENT_ID_TS, ts)
                }
            }
            .apply()
    }
}

// ==================== Клиент SoundCloud API v2 ====================

actual object SoundCloudApi {
    const val SIGNIN_URL = "https://soundcloud.com/signin"
    private const val API_V2 = "https://api-v2.soundcloud.com"
    const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private const val CLIENT_ID_TTL_MS = 24L * 60L * 60L * 1000L
    private const val URL_CACHE_TTL_MS = 180_000L

    private val SCRIPT_SRC_REGEX = Regex("""src=["'](https://[a-zA-Z0-9.-]*sndcdn\.com/[^"']+\.js(?:\?[^"']*)?)["']""")
    private val CLIENT_ID_REGEX = Regex("""client_id\s*[:=]\s*["']?([a-zA-Z0-9]{24,40})["']?""")
    private val VALID_CLIENT_ID_REGEX = Regex("""^[a-zA-Z0-9]{20,48}$""")

    private data class CachedStreamInfo(
        val info: SoundCloudStreamInfo,
        val expiresAtRealtimeMs: Long
    )

    private val streamInfoCache = boundedPlayerCache<String, CachedStreamInfo>(96)
    private val qualityLabelCache = boundedPlayerCache<String, String>(256)

    @Volatile
    private var activeOAuthToken: String? = null

    @Volatile
    private var cachedClientId: String? = null

    @Volatile
    private var cachedClientIdAtMs: Long = 0L

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    var onSessionExpired: (() -> Unit)? = null

    @Volatile
    var onTokenAutoRefreshed: ((String) -> Unit)? = null

    private val clientIdLock = Any()

    fun readCookieOAuthToken(): String? {
        val cm = runCatching { CookieManager.getInstance() }.getOrNull() ?: return null
        val origins = listOf(
            "https://soundcloud.com",
            "https://m.soundcloud.com",
            "https://secure.soundcloud.com"
        )
        for (origin in origins) {
            val cookieStr = runCatching { cm.getCookie(origin) }.getOrNull().orEmpty()
            if (cookieStr.isBlank()) continue
            for (part in cookieStr.split(';')) {
                val trimmed = part.trim()
                if (trimmed.startsWith("oauth_token=")) {
                    val tok = trimmed.removePrefix("oauth_token=").trim().trim('"')
                    if (tok.length >= 12) return tok
                }
            }
        }
        return null
    }

    fun configure(context: Context, oauthToken: String?) {
        appContextRef = context.applicationContext
        activeOAuthToken = oauthToken?.trim()?.takeIf { it.isNotBlank() }
        if (cachedClientId.isNullOrBlank()) {
            val (saved, ts) = SoundCloudAuthStore.loadCachedClientId(context)
            if (!saved.isNullOrBlank() && System.currentTimeMillis() - ts < CLIENT_ID_TTL_MS) {
                cachedClientId = saved
                cachedClientIdAtMs = ts
            }
        }
        if (activeOAuthToken == null) {
            streamInfoCache.clear()
        }
    }

    actual fun getCachedQualityLabel(remoteTrackId: String?): String? =
        remoteTrackId?.let { qualityLabelCache[it] }

    fun invalidateStreamCache(trackId: String) {
        streamInfoCache.remove("hls:$trackId")
        streamInfoCache.remove("prog:$trackId")
    }

    /**
     * Сохраняет client_id, пассивно полученный из сетевых запросов WebView SoundCloud.
     */
    fun registerClientId(context: Context?, candidate: String?) {
        val clean = candidate?.trim().orEmpty()
        if (!VALID_CLIENT_ID_REGEX.matches(clean)) return
        synchronized(clientIdLock) {
            cachedClientId = clean
            cachedClientIdAtMs = System.currentTimeMillis()
            val ctx = context?.applicationContext ?: appContextRef
            if (ctx != null) {
                appContextRef = ctx
                SoundCloudAuthStore.saveCachedClientId(ctx, clean)
            }
        }
    }

    private fun httpRequest(
        urlStr: String,
        method: String = "GET",
        oauthToken: String? = activeOAuthToken,
        acceptJson: Boolean = true
    ): Pair<Int, String> {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = 18_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", DESKTOP_UA)
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            if (acceptJson) {
                setRequestProperty("Accept", "application/json, text/javascript, */*; q=0.01")
                setRequestProperty("Origin", "https://soundcloud.com")
                setRequestProperty("Referer", "https://soundcloud.com/")
            } else {
                setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            }
            if (!oauthToken.isNullOrBlank()) {
                setRequestProperty("Authorization", "OAuth $oauthToken")
            }
            if (method == "PUT" || method == "POST") {
                doOutput = true
            }
        }
        try {
            if (method == "PUT" || method == "POST") {
                conn.outputStream.use { /* empty body */ }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else ""
            return code to text
        } finally {
            conn.disconnect()
        }
    }

    private fun extractClientIdFromPage(pageUrl: String): String? {
        val (homeCode, html) = runCatching {
            httpRequest(pageUrl, oauthToken = null, acceptJson = false)
        }.getOrNull() ?: return null
        if (homeCode !in 200..299 || html.isBlank()) return null

        // Сначала проверяем inline-скрипты на самой странице
        CLIENT_ID_REGEX.find(html)?.groupValues?.getOrNull(1)?.let { found ->
            if (VALID_CLIENT_ID_REGEX.matches(found)) return found
        }

        // Сканируем JS-бандлы sndcdn.com с конца списка (client_id обычно в последних файлах)
        val scriptUrls = SCRIPT_SRC_REGEX.findAll(html).map { it.groupValues[1] }.distinct().toList()
        for (jsUrl in scriptUrls.asReversed().take(16)) {
            val (jsCode, jsText) = runCatching {
                httpRequest(jsUrl, oauthToken = null, acceptJson = false)
            }.getOrNull() ?: continue
            if (jsCode in 200..299 && jsText.isNotBlank()) {
                val found = CLIENT_ID_REGEX.find(jsText)?.groupValues?.getOrNull(1)
                if (!found.isNullOrBlank() && VALID_CLIENT_ID_REGEX.matches(found)) return found
            }
        }
        return null
    }

    /**
     * Динамически извлекает актуальный публичный web client_id с soundcloud.com
     * (используя Desktop User-Agent, чтобы не уходить на мобильную заглушку),
     * чтобы интеграция продолжала работать даже при плановой ротации ключей SoundCloud.
     */
    fun getOrFetchClientIdBlocking(forceRefresh: Boolean = false): String? {
        val now = System.currentTimeMillis()
        if (!forceRefresh && !cachedClientId.isNullOrBlank() && (now - cachedClientIdAtMs) < CLIENT_ID_TTL_MS) {
            return cachedClientId
        }
        synchronized(clientIdLock) {
            if (!forceRefresh && !cachedClientId.isNullOrBlank() && (System.currentTimeMillis() - cachedClientIdAtMs) < CLIENT_ID_TTL_MS) {
                return cachedClientId
            }
            val candidatePages = listOf(
                "https://soundcloud.com/discover",
                "https://soundcloud.com",
                "https://m.soundcloud.com"
            )
            var discovered: String? = null
            for (page in candidatePages) {
                discovered = extractClientIdFromPage(page)
                if (!discovered.isNullOrBlank()) break
            }

            if (!discovered.isNullOrBlank()) {
                cachedClientId = discovered
                cachedClientIdAtMs = System.currentTimeMillis()
                appContextRef?.let { SoundCloudAuthStore.saveCachedClientId(it, discovered) }
            }
            return cachedClientId
        }
    }

    private fun apiGetWithAutoClientId(
        pathAndQuery: String,
        token: String? = activeOAuthToken,
        allowAnonymousFallback: Boolean = false
    ): Pair<Int, String> {
        var cid = getOrFetchClientIdBlocking(forceRefresh = false)
        if (cid.isNullOrBlank()) {
            if (!token.isNullOrBlank()) {
                val direct = runCatching { httpRequest("$API_V2$pathAndQuery", oauthToken = token) }.getOrNull()
                if (direct != null && direct.first in 200..299) return direct
            }
            return 0 to "Не удалось получить client_id SoundCloud (проверьте сеть/VPN)"
        }
        val sep = if (pathAndQuery.contains('?')) "&" else "?"
        var (code, text) = httpRequest("$API_V2$pathAndQuery${sep}client_id=$cid", oauthToken = token)
        if (code == 401 || code == 403) {
            val freshCid = getOrFetchClientIdBlocking(forceRefresh = true)
            if (!freshCid.isNullOrBlank() && freshCid != cid) {
                cid = freshCid
                val retry = httpRequest("$API_V2$pathAndQuery${sep}client_id=$cid", oauthToken = token)
                code = retry.first
                text = retry.second
            }
        }
        if (code == 401 && !token.isNullOrBlank()) {
            val cookieTok = readCookieOAuthToken()
            if (!cookieTok.isNullOrBlank() && cookieTok != token) {
                val retryCookie = httpRequest("$API_V2$pathAndQuery${sep}client_id=$cid", oauthToken = cookieTok)
                if (retryCookie.first in 200..299) {
                    activeOAuthToken = cookieTok
                    onTokenAutoRefreshed?.invoke(cookieTok)
                    return retryCookie
                }
            }
            onSessionExpired?.invoke()
            if (allowAnonymousFallback) {
                return httpRequest("$API_V2$pathAndQuery${sep}client_id=$cid", oauthToken = null)
            }
        }
        return code to text
    }

    private fun upscaleArtwork(rawUrl: String?): Uri {
        val clean = rawUrl?.trim().orEmpty()
        if (clean.isBlank()) return Uri.EMPTY
        val hiRes = clean
            .replace("-large.jpg", "-t500x500.jpg")
            .replace("-large.png", "-t500x500.png")
            .replace("-t50x50", "-t500x500")
            .replace("-badge", "-t500x500")
        return Uri.parse(hiRes)
    }

    fun makeLocalTrackId(scTrackId: String): Long {
        val numeric = scTrackId.toLongOrNull() ?: abs(scTrackId.hashCode().toLong())
        // Сдвиг -500_000_000_000L гарантированно не пересекается ни с MediaStore (>0), ни с Яндекс Музыкой (-1M..-10B)
        return -(numeric + 500_000_000_000L)
    }

    private fun parseTrackJson(obj: JSONObject?): AudioTrack? {
        if (obj == null) return null
        val idNum = obj.optLong("id", 0L)
        if (idNum <= 0L) return null
        val title = obj.optString("title").trim()
        if (title.isBlank()) return null
        val userObj = obj.optJSONObject("user")
        val artist = userObj?.optString("username")?.takeIf { it.isNotBlank() } ?: "SoundCloud"
        val durationMs = obj.optLong("full_duration", obj.optLong("duration", 0L)).coerceAtLeast(0L)
        val rawArt = obj.optString("artwork_url").ifBlank { userObj?.optString("avatar_url").orEmpty() }
        val scIdStr = idNum.toString()

        // Проверяем доступные форматы: для HLS используем нативный Media3 HlsMediaSource (sc://hls/{id}),
        // для чисто progressive-треков без HLS — sc://prog/{id}.
        val transcodings = obj.optJSONObject("media")?.optJSONArray("transcodings")
        var hasSupportedHls = false
        var hasProgressive = false
        if (transcodings != null) {
            for (i in 0 until transcodings.length()) {
                val tr = transcodings.optJSONObject(i) ?: continue
                val fmt = tr.optJSONObject("format")
                val proto = fmt?.optString("protocol").orEmpty().lowercase()
                val mime = fmt?.optString("mime_type").orEmpty().lowercase()
                if (proto.contains("encrypted")) continue
                if (proto == "hls" && (mime.contains("mpeg") || mime.contains("mp4") || mime.contains("aac"))) {
                    hasSupportedHls = true
                } else if (proto == "progressive") {
                    hasProgressive = true
                }
            }
        }
        val trackUri = if (hasProgressive && !hasSupportedHls) {
            Uri.parse("sc://prog/$scIdStr")
        } else {
            Uri.parse("sc://hls/$scIdStr")
        }

        return AudioTrack(
            id = makeLocalTrackId(scIdStr),
            title = title,
            artist = artist,
            album = obj.optString("genre").takeIf { it.isNotBlank() } ?: "SoundCloud",
            durationMs = durationMs,
            dateAdded = System.currentTimeMillis() / 1000L,
            uri = trackUri,
            albumArtUri = upscaleArtwork(rawArt),
            fileName = "$scIdStr.mp3",
            filePath = null,
            folderName = "SoundCloud",
            folderPath = "soundcloud",
            source = TrackSource.SOUNDCLOUD,
            remoteTrackId = scIdStr
        )
    }

    suspend fun fetchMe(oauthToken: String): Result<SoundCloudAccountInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, text) = apiGetWithAutoClientId("/me", token = oauthToken)
            if (code !in 200..299) {
                if (code == 0 && text.isNotBlank()) error(text)
                error("Ошибка входа в SoundCloud ($code)")
            }
            val obj = JSONObject(text)
            val id = obj.optLong("id", 0L)
            if (id <= 0L) error("Неверный OAuth-токен SoundCloud")
            val username = obj.optString("username").ifBlank { obj.optString("full_name").ifBlank { "SoundCloud" } }
            val permalink = obj.optString("permalink").ifBlank { username }
            val avatar = obj.optString("avatar_url").takeIf { it.isNotBlank() }?.let { upscaleArtwork(it) }
            SoundCloudAccountInfo(id = id, username = username, permalink = permalink, avatarUri = avatar)
        }
    }

    private fun normalizeNextHref(rawNextHref: String?): String? {
        val raw = rawNextHref?.trim().orEmpty()
        if (raw.isBlank() || raw.equals("null", ignoreCase = true)) return null
        val relative = when {
            raw.startsWith(API_V2, ignoreCase = true) -> raw.substring(API_V2.length)
            raw.startsWith("/") -> raw
            else -> return null
        }
        // Убираем client_id из next_href, чтобы apiGetWithAutoClientId всегда подставлял свежий без дублей
        val cleaned = relative
            .replace(Regex("([?&])client_id=[^&]*&?"), "$1")
            .trimEnd('&', '?')
        return cleaned.takeIf { it.startsWith("/") }
    }

    suspend fun fetchLikedTracks(
        oauthToken: String,
        userId: Long,
        onPageLoaded: ((List<AudioTrack>) -> Unit)? = null
    ): Result<List<AudioTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val result = ArrayList<AudioTrack>(256)
            val seenIds = HashSet<Long>()
            val visitedHrefs = HashSet<String>()
            var nextPath: String? = "/users/$userId/track_likes?limit=200&linked_partitioning=1"
            var page = 0
            val maxPages = 40

            while (nextPath != null && page < maxPages) {
                val path = nextPath
                if (!visitedHrefs.add(path)) break
                val (code, text) = apiGetWithAutoClientId(path, token = oauthToken)
                if (code !in 200..299) {
                    if (page == 0) error("Не удалось загрузить лайки SoundCloud ($code)")
                    break
                }
                val root = JSONObject(text)
                val col = root.optJSONArray("collection") ?: JSONArray()
                var addedThisPage = 0
                for (i in 0 until col.length()) {
                    val track = parseTrackJson(col.optJSONObject(i)?.optJSONObject("track")) ?: continue
                    if (seenIds.add(track.id)) {
                        result.add(track)
                        addedThisPage++
                    }
                }
                if (addedThisPage > 0) {
                    onPageLoaded?.invoke(result.toList())
                }
                nextPath = if (col.length() == 0) null else normalizeNextHref(root.optString("next_href", ""))
                page++
            }
            result
        }
    }

    suspend fun fetchPlaylists(oauthToken: String, userId: Long): Result<List<SoundCloudPlaylistSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val result = ArrayList<SoundCloudPlaylistSummary>()
            val seenIds = HashSet<Long>()
            val visitedHrefs = HashSet<String>()
            var nextPath: String? = "/users/$userId/playlists/liked_and_owned?limit=100&linked_partitioning=1"
            var page = 0
            val maxPages = 20

            while (nextPath != null && page < maxPages) {
                val path = nextPath
                if (!visitedHrefs.add(path)) break
                val (code, text) = apiGetWithAutoClientId(path, token = oauthToken)
                if (code !in 200..299) {
                    if (page == 0) error("Не удалось загрузить плейлисты SoundCloud ($code)")
                    break
                }
                val root = JSONObject(text)
                val col = root.optJSONArray("collection") ?: JSONArray()
                for (i in 0 until col.length()) {
                    val item = col.optJSONObject(i) ?: continue
                    val pl = item.optJSONObject("playlist") ?: item
                    val id = pl.optLong("id", 0L)
                    if (id <= 0L || !seenIds.add(id)) continue
                    val title = pl.optString("title").ifBlank { "Плейлист #$id" }
                    val count = pl.optInt("track_count", pl.optJSONArray("tracks")?.length() ?: 0)
                    val coverRaw = pl.optString("artwork_url").ifBlank {
                        pl.optJSONArray("tracks")?.optJSONObject(0)?.optString("artwork_url").orEmpty()
                    }
                    result.add(
                        SoundCloudPlaylistSummary(
                            id = id,
                            title = title,
                            trackCount = count,
                            coverUri = upscaleArtwork(coverRaw).takeIf { it != Uri.EMPTY }
                        )
                    )
                }
                nextPath = if (col.length() == 0) null else normalizeNextHref(root.optString("next_href", ""))
                page++
            }
            result
        }
    }

    suspend fun fetchPlaylistTracks(oauthToken: String?, playlistId: Long): Result<List<AudioTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, text) = apiGetWithAutoClientId("/playlists/$playlistId", token = oauthToken, allowAnonymousFallback = true)
            if (code !in 200..299) error("Не удалось загрузить треки плейлиста ($code)")
            val arr = JSONObject(text).optJSONArray("tracks") ?: return@runCatching emptyList()
            val fullById = LinkedHashMap<Long, AudioTrack>()
            val orderedIds = ArrayList<Long>(arr.length())
            val stubIds = ArrayList<Long>()

            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optLong("id", 0L)
                if (id <= 0L) continue
                orderedIds.add(id)
                val parsed = parseTrackJson(obj)
                if (parsed != null) {
                    fullById[id] = parsed
                } else {
                    stubIds.add(id)
                }
            }

            // Догружаем треки-заглушки батчами по 50 шт (SoundCloud отдаёт полные объекты только для первых ~5 треков)
            for (chunk in stubIds.chunked(50)) {
                val idsParam = chunk.joinToString(",")
                val (tCode, tText) = apiGetWithAutoClientId("/tracks?ids=$idsParam", token = oauthToken, allowAnonymousFallback = true)
                if (tCode in 200..299) {
                    val tArr = JSONArray(tText)
                    for (j in 0 until tArr.length()) {
                        val obj = tArr.optJSONObject(j) ?: continue
                        val parsed = parseTrackJson(obj) ?: continue
                        fullById[obj.optLong("id", 0L)] = parsed
                    }
                }
            }

            orderedIds.mapNotNull { fullById[it] }
        }
    }

    suspend fun fetchStreamFeed(oauthToken: String): Result<List<AudioTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, text) = apiGetWithAutoClientId("/stream?limit=35", token = oauthToken)
            if (code !in 200..299) error("Не удалось загрузить ленту SoundCloud ($code)")
            val col = JSONObject(text).optJSONArray("collection") ?: JSONArray()
            val seen = HashSet<Long>()
            buildList(col.length()) {
                for (i in 0 until col.length()) {
                    val item = col.optJSONObject(i) ?: continue
                    val track = parseTrackJson(item.optJSONObject("track")) ?: continue
                    if (seen.add(track.id)) add(track)
                }
            }
        }
    }

    suspend fun searchTracks(oauthToken: String?, query: String): Result<List<AudioTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = query.trim()
            if (clean.isEmpty()) return@runCatching emptyList()
            val enc = URLEncoder.encode(clean, "UTF-8")
            val (code, text) = apiGetWithAutoClientId("/search/tracks?q=$enc&limit=30", token = oauthToken, allowAnonymousFallback = true)
            if (code !in 200..299) error("Ошибка поиска SoundCloud ($code)")
            val col = JSONObject(text).optJSONArray("collection") ?: JSONArray()
            buildList(col.length()) {
                for (i in 0 until col.length()) {
                    parseTrackJson(col.optJSONObject(i))?.let { add(it) }
                }
            }
        }
    }

    suspend fun fetchRelatedTracks(oauthToken: String?, trackId: String): Result<List<AudioTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, text) = apiGetWithAutoClientId("/tracks/$trackId/related?limit=30", token = oauthToken, allowAnonymousFallback = true)
            if (code !in 200..299) error("Не удалось загрузить похожие треки SoundCloud ($code)")
            val col = JSONObject(text).optJSONArray("collection") ?: JSONArray()
            buildList(col.length()) {
                for (i in 0 until col.length()) {
                    parseTrackJson(col.optJSONObject(i))?.let { add(it) }
                }
            }
        }
    }

    suspend fun setTrackLiked(oauthToken: String, userId: Long, trackId: String, like: Boolean): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val cid = getOrFetchClientIdBlocking(false) ?: return@runCatching false
            val (code, _) = httpRequest(
                urlStr = "$API_V2/users/$userId/track_likes/$trackId?client_id=$cid",
                method = if (like) "PUT" else "DELETE",
                oauthToken = oauthToken
            )
            code in 200..299
        }.getOrDefault(false)
    }

    /**
     * Синхронно получает лучший доступный поток SoundCloud.
     * @param hlsOnly true — выбрать нативный HLS (.m3u8 MP3/fMP4/AAC) для Media3 HlsMediaSource;
     *                false — выбрать progressive MP3/OGG.
     */
    fun resolveStreamInfoBlocking(trackId: String, hlsOnly: Boolean = true): SoundCloudStreamInfo? {
        val cacheKey = if (hlsOnly) "hls:$trackId" else "prog:$trackId"
        val now = SystemClock.elapsedRealtime()
        streamInfoCache[cacheKey]?.let { cached ->
            if (now < cached.expiresAtRealtimeMs) return cached.info
        }

        val token = activeOAuthToken
        return runCatching {
            val (code, text) = apiGetWithAutoClientId("/tracks/$trackId", token = token, allowAnonymousFallback = true)
            if (code !in 200..299 || text.isBlank()) {
                Log.w("SoundCloud", "resolveStreamInfo /tracks/$trackId failed: HTTP $code")
                return@runCatching null
            }

            val trackObj = JSONObject(text)
            val trackAuth = trackObj.optString("track_authorization").takeIf { it.isNotBlank() }
            val transcodings = trackObj.optJSONObject("media")?.optJSONArray("transcodings")
            if (transcodings == null || transcodings.length() == 0) {
                Log.w("SoundCloud", "resolveStreamInfo: no transcodings for track $trackId")
                return@runCatching null
            }

            data class Candidate(
                val endpointUrl: String,
                val isHls: Boolean,
                val label: String,
                val score: Int
            )

            val candidates = ArrayList<Candidate>(transcodings.length())
            for (i in 0 until transcodings.length()) {
                val tr = transcodings.optJSONObject(i) ?: continue
                val url = tr.optString("url")
                if (url.isBlank()) continue
                val fmt = tr.optJSONObject("format")
                val protocol = fmt?.optString("protocol").orEmpty().lowercase()
                val mime = fmt?.optString("mime_type").orEmpty().lowercase()
                val quality = tr.optString("quality").lowercase()
                val isSnipped = tr.optBoolean("snipped", false)

                // Пропускаем DRM-шифрованные потоки (ctr-encrypted-hls / cbc-encrypted-hls)
                if (protocol.contains("encrypted")) continue
                val isProgressive = protocol == "progressive"
                val isHls = protocol == "hls"
                if (hlsOnly && !isHls) continue
                if (!hlsOnly && !isProgressive) continue
                // DefaultHlsExtractorFactory в Media3 нативно декодирует MP3, fMP4/AAC и ADTS (но не raw OGG в HLS)
                if (isHls && (mime.contains("ogg") || mime.contains("opus")) && !mime.contains("mp4")) continue

                var score = when {
                    isHls && mime.contains("mpeg") -> 250
                    isHls && (mime.contains("mp4") || mime.contains("aac")) -> 240
                    isProgressive && mime.contains("mpeg") -> 250
                    isProgressive && (mime.contains("ogg") || mime.contains("opus")) -> 230
                    else -> 150
                }
                if (quality == "hq") score += 35
                if (isSnipped) score -= 80

                val label = when {
                    quality == "hq" -> "HQ • SoundCloud"
                    mime.contains("mp4") || mime.contains("aac") -> "AAC • SoundCloud"
                    mime.contains("ogg") || mime.contains("opus") -> "OPUS • SoundCloud"
                    else -> "MP3 • SoundCloud"
                }
                candidates.add(Candidate(url, isHls, label, score))
            }

            if (candidates.isEmpty()) {
                Log.w("SoundCloud", "resolveStreamInfo(hlsOnly=$hlsOnly): no supported candidates for track $trackId")
                return@runCatching null
            }

            candidates.sortByDescending { it.score }
            val authPart = if (!trackAuth.isNullOrBlank()) {
                "&track_authorization=${URLEncoder.encode(trackAuth, "UTF-8")}"
            } else ""

            for (cand in candidates) {
                var cid = getOrFetchClientIdBlocking(false) ?: continue
                val sep = if (cand.endpointUrl.contains('?')) "&" else "?"
                var (resCode, resText) = httpRequest("${cand.endpointUrl}${sep}client_id=$cid$authPart", oauthToken = token)
                if (resCode == 401 || resCode == 403) {
                    val freshCid = getOrFetchClientIdBlocking(forceRefresh = true)
                    if (!freshCid.isNullOrBlank() && freshCid != cid) {
                        cid = freshCid
                        val retry = httpRequest("${cand.endpointUrl}${sep}client_id=$cid$authPart", oauthToken = token)
                        resCode = retry.first
                        resText = retry.second
                    }
                    if (resCode == 401 && !token.isNullOrBlank()) {
                        onSessionExpired?.invoke()
                        val anonRetry = httpRequest("${cand.endpointUrl}${sep}client_id=$cid$authPart", oauthToken = null)
                        resCode = anonRetry.first
                        resText = anonRetry.second
                    }
                }
                if (resCode !in 200..299 || resText.isBlank()) continue

                val directUrl = JSONObject(resText).optString("url")
                if (directUrl.isBlank()) continue

                val info = SoundCloudStreamInfo(
                    url = directUrl,
                    isHls = cand.isHls,
                    qualityLabel = cand.label
                )
                qualityLabelCache[trackId] = info.qualityLabel
                streamInfoCache[cacheKey] = CachedStreamInfo(
                    info = info,
                    expiresAtRealtimeMs = now + URL_CACHE_TTL_MS
                )
                return@runCatching info
            }

            Log.w("SoundCloud", "resolveStreamInfo: all ${candidates.size} candidates failed for track $trackId")
            null
        }.getOrNull()
    }

    fun resolveHlsPlaylistUrlBlocking(trackId: String): String? =
        resolveStreamInfoBlocking(trackId, hlsOnly = true)?.url

    fun resolveDirectAudioUrlBlocking(trackId: String): String? =
        resolveStreamInfoBlocking(trackId, hlsOnly = false)?.url
}

// ==================== Менеджер SoundCloud ====================

actual object SoundCloudManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(SoundCloudAccountState())
    val state: StateFlow<SoundCloudAccountState> = _state.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var currentToken: String? = null

    private var searchJob: Job? = null

    private val soundCloudCookieOrigins = listOf(
        "https://soundcloud.com",
        "https://m.soundcloud.com",
        "https://secure.soundcloud.com",
        "https://api-v2.soundcloud.com"
    )

    private fun attachApiHooks() {
        SoundCloudApi.onSessionExpired = {
            _state.update { st ->
                if (st.isLoggedIn && !st.isSessionExpired) st.copy(isSessionExpired = true) else st
            }
        }
        SoundCloudApi.onTokenAutoRefreshed = { freshTok ->
            currentToken = freshTok
            val ctx = appContext
            val acc = _state.value.account ?: _state.value.lastAccount
            if (ctx != null && acc != null) {
                SoundCloudAuthStore.saveSession(ctx, freshTok, acc)
            }
            _state.update { it.copy(isSessionExpired = false, authError = null) }
        }
    }

    fun ensureInitialized(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        attachApiHooks()
        if (_state.value.isInitialized) return

        val savedToken = SoundCloudAuthStore.loadToken(ctx)
        val cachedAcc = SoundCloudAuthStore.loadAccount(ctx)
        val activeSignedIn = SoundCloudAuthStore.isActiveSignedIn(ctx)

        if (!savedToken.isNullOrBlank() && activeSignedIn) {
            SoundCloudApi.configure(ctx, savedToken)
            currentToken = savedToken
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
                SoundCloudApi.fetchMe(savedToken).onSuccess { fresh ->
                    val effectiveToken = currentToken ?: savedToken
                    SoundCloudAuthStore.saveSession(ctx, effectiveToken, fresh)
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
            SoundCloudApi.configure(ctx, null)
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

    fun loginWithToken(context: Context, rawToken: String, onSuccess: () -> Unit = {}) {
        val ctx = context.applicationContext
        appContext = ctx
        attachApiHooks()
        val clean = rawToken.trim().removePrefix("OAuth ").trim()
        if (clean.isBlank()) {
            _state.update { it.copy(authError = "Введите корректный oauth_token SoundCloud") }
            return
        }
        _state.update { it.copy(isLoadingAuth = true, authError = null) }
        val previousToken = currentToken
        SoundCloudApi.configure(ctx, clean)
        scope.launch {
            val res = SoundCloudApi.fetchMe(clean)
            res.onSuccess { acc ->
                val effectiveToken = currentToken?.takeIf { it != previousToken } ?: clean
                currentToken = effectiveToken
                SoundCloudApi.configure(ctx, effectiveToken)
                SoundCloudAuthStore.saveSession(ctx, effectiveToken, acc)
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
                        authError = err.message ?: "Не удалось войти в SoundCloud"
                    )
                }
            }
        }
    }

    /**
     * Мягкий выход: отключает вкладку SoundCloud, но ЗАПОМИНАЕТ последний аккаунт,
     * шифрованный токен и WebView-cookie для возврата в 1 нажатие.
     */
    fun logout(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val remembered = _state.value.account ?: _state.value.lastAccount ?: SoundCloudAuthStore.loadAccount(ctx)
        SoundCloudAuthStore.setActiveSignedIn(ctx, false)
        currentToken = null
        SoundCloudApi.configure(ctx, null)
        _state.value = SoundCloudAccountState(
            isInitialized = true,
            isLoggedIn = false,
            lastAccount = remembered
        )
    }

    /**
     * Быстрый возврат в последний запомненный аккаунт SoundCloud в 1 нажатие.
     * Если токен истёк на сервере — автоматически вызывает onNeedInteractiveAuth (открывает WebView без потери Google-сессии).
     */
    fun reconnectLastAccount(
        context: Context,
        onSuccess: () -> Unit = {},
        onNeedInteractiveAuth: () -> Unit = {}
    ) {
        val ctx = context.applicationContext
        appContext = ctx
        attachApiHooks()
        val savedTok = SoundCloudAuthStore.loadToken(ctx) ?: SoundCloudApi.readCookieOAuthToken()
        if (savedTok.isNullOrBlank()) {
            onNeedInteractiveAuth()
            return
        }
        _state.update { it.copy(isLoadingAuth = true, authError = null) }
        val previousToken = currentToken
        SoundCloudApi.configure(ctx, savedTok)
        scope.launch {
            SoundCloudApi.fetchMe(savedTok).onSuccess { acc ->
                val effectiveTok = currentToken?.takeIf { it != previousToken } ?: savedTok
                currentToken = effectiveTok
                SoundCloudApi.configure(ctx, effectiveTok)
                SoundCloudAuthStore.saveSession(ctx, effectiveTok, acc)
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
     * Полная смена аккаунта: забывает сохранённый токен и очищает WebView-cookie ТОЛЬКО доменов SoundCloud
     * (не затрагивая Яндекс и авторизацию Google).
     */
    fun switchAccount(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        SoundCloudAuthStore.clearSession(ctx)
        currentToken = null
        SoundCloudApi.configure(ctx, null)
        clearDomainCookiesOnly(soundCloudCookieOrigins)
        _state.value = SoundCloudAccountState(isInitialized = true, isLoggedIn = false, lastAccount = null)
    }

    fun refreshLibrary() {
        val token = currentToken ?: return
        val uid = _state.value.account?.id ?: return
        if (_state.value.isLoadingLibrary) return
        _state.update { it.copy(isLoadingLibrary = true, libraryError = null) }
        scope.launch {
            val likesRes = SoundCloudApi.fetchLikedTracks(token, uid) { partialLikes ->
                if (currentToken != token || _state.value.account?.id != uid) return@fetchLikedTracks
                _state.update {
                    it.copy(
                        likedTracks = partialLikes,
                        likedTrackIds = partialLikes.mapNotNullTo(HashSet()) { t -> t.remoteTrackId }
                    )
                }
            }
            val playlistsRes = SoundCloudApi.fetchPlaylists(token, uid)
            val feedRes = SoundCloudApi.fetchStreamFeed(token)

            if (currentToken != token || _state.value.account?.id != uid) return@launch
            val liked = likesRes.getOrNull() ?: _state.value.likedTracks
            val playlists = playlistsRes.getOrNull() ?: _state.value.playlists
            val feed = feedRes.getOrNull() ?: _state.value.feedTracks
            val err = likesRes.exceptionOrNull()?.message ?: playlistsRes.exceptionOrNull()?.message

            _state.update {
                it.copy(
                    likedTracks = liked,
                    likedTrackIds = liked.mapNotNullTo(HashSet()) { t -> t.remoteTrackId },
                    playlists = playlists,
                    feedTracks = feed,
                    isLoadingLibrary = false,
                    libraryError = if (liked.isEmpty() && playlists.isEmpty() && feed.isEmpty()) err else null
                )
            }
        }
    }

    fun openPlaylist(playlist: SoundCloudPlaylistSummary) {
        val token = currentToken ?: return
        _state.update {
            it.copy(openedPlaylist = playlist, openedPlaylistTracks = emptyList(), isLoadingPlaylistTracks = true)
        }
        scope.launch {
            val tracks = SoundCloudApi.fetchPlaylistTracks(token, playlist.id).getOrDefault(emptyList())
            _state.update {
                if (it.openedPlaylist?.id == playlist.id) {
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
        val token = currentToken
        searchJob = scope.launch {
            delay(360L)
            _state.update { it.copy(isSearching = true, searchError = null) }
            val res = SoundCloudApi.searchTracks(token, clean)
            res.onSuccess { list ->
                _state.update { it.copy(searchResults = list, isSearching = false) }
            }.onFailure { err ->
                _state.update { it.copy(isSearching = false, searchError = err.message ?: "Ошибка поиска SoundCloud") }
            }
        }
    }

    fun submitSearchNow() {
        val clean = _state.value.searchQuery.trim()
        val token = currentToken
        if (clean.isEmpty()) return
        searchJob?.cancel()
        searchJob = scope.launch {
            _state.update { it.copy(isSearching = true, searchError = null) }
            val res = SoundCloudApi.searchTracks(token, clean)
            res.onSuccess { list ->
                _state.update { it.copy(searchResults = list, isSearching = false) }
            }.onFailure { err ->
                _state.update { it.copy(isSearching = false, searchError = err.message ?: "Ошибка поиска SoundCloud") }
            }
        }
    }

    fun toggleLike(track: AudioTrack): Boolean {
        val remoteId = track.remoteTrackId ?: return false
        val token = currentToken ?: return false
        val uid = _state.value.account?.id ?: return false
        val willLike = remoteId !in _state.value.likedTrackIds

        _state.update { st ->
            val nextIds = if (willLike) st.likedTrackIds + remoteId else st.likedTrackIds - remoteId
            val nextList = if (willLike) {
                if (st.likedTracks.any { it.remoteTrackId == remoteId }) st.likedTracks else listOf(track) + st.likedTracks
            } else {
                st.likedTracks.filterNot { it.remoteTrackId == remoteId }
            }
            st.copy(likedTrackIds = nextIds, likedTracks = nextList)
        }

        scope.launch {
            SoundCloudApi.setTrackLiked(token, uid, remoteId, willLike)
        }
        return willLike
    }

    fun unlikeIfLiked(track: AudioTrack) {
        val remoteId = track.remoteTrackId ?: return
        if (remoteId in _state.value.likedTrackIds) {
            toggleLike(track)
        }
    }

    actual suspend fun fetchRelatedTracks(remoteTrackId: String): List<AudioTrack> {
        val token = currentToken
        return SoundCloudApi.fetchRelatedTracks(token, remoteTrackId).getOrDefault(emptyList())
    }
}

// ==================== WebView-вход в SoundCloud + ручной oauth_token ====================

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SoundCloudAuthDialog(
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
                                loadUrl(SoundCloudApi.SIGNIN_URL)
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

// ==================== Вкладка «SoundCloud» (слева от «Моей волны») ====================

@Composable
fun SoundCloudTabContent(
    state: SoundCloudAccountState,
    currentTrackId: Long?,
    isPlaying: Boolean,
    onPlayTracks: (List<AudioTrack>, Int) -> Unit,
    onToggleLike: (AudioTrack) -> Unit,
    onRefreshLibrary: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onOpenPlaylist: (SoundCloudPlaylistSummary) -> Unit,
    onClosePlaylist: () -> Unit,
    onRelogin: () -> Unit = {}
) {
    val context = LocalContext.current
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val scOrange = Color(0xFFFF5500)

    var selectedSection by remember { mutableIntStateOf(0) } // 0 = Мне нравится, 1 = Плейлисты, 2 = Лента

    // Отдельный поисковый запрос вкладки «Лайки»: локальная фильтрация уже загруженных лайков
    // по названию/исполнителю. Полностью независим от глобального поиска по SoundCloud
    // (state.searchQuery), поэтому переключение вкладок не переносит запрос между ними.
    var likeQuery by remember { mutableStateOf("") }
    val filteredLikedTracks = remember(state.likedTracks, likeQuery) {
        val q = likeQuery.trim()
        if (q.isEmpty()) {
            state.likedTracks
        } else {
            state.likedTracks.filter { track ->
                track.title.contains(q, ignoreCase = true) || track.artist.contains(q, ignoreCase = true)
            }
        }
    }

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
                        text = "${openedPlaylist.trackCount} треков • SoundCloud",
                        style = MaterialTheme.typography.labelSmall,
                        color = muted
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
                    CircularProgressIndicator(color = scOrange)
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
                        SoundCloudTrackRow(
                            track = track,
                            isCurrent = track.id == currentTrackId,
                            isPlaying = isPlaying && track.id == currentTrackId,
                            isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedTrackIds,
                            accent = scOrange,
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
            item(key = "sc_session_expired") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = scOrange.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, scOrange.copy(alpha = 0.45f)),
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
                                text = "Сессия SoundCloud истекла",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = onSurface
                            )
                            Text(
                                text = "Поиск и музыка работают; обновите вход для лайков и плейлистов",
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

        // Глобальный поиск по всему каталогу SoundCloud (API /search/tracks?q=…),
        // не зависит от поиска по лайкам и показывает результаты только здесь
        item(key = "sc_search") {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Поиск по SoundCloud...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = muted) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Очистить")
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

        if (state.searchQuery.isNotBlank()) {
            if (state.isSearching) {
                item(key = "sc_search_loading") {
                    Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = scOrange)
                    }
                }
            } else if (!state.searchError.isNullOrBlank()) {
                item(key = "sc_search_err") {
                    Text(state.searchError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            } else if (state.searchResults.isEmpty()) {
                item(key = "sc_search_empty") {
                    Text("Ничего не найдено по запросу «${state.searchQuery}»", color = muted, style = MaterialTheme.typography.bodySmall)
                }
            } else {
                itemsIndexed(state.searchResults, key = { idx, t -> "scs_${t.id}_$idx" }) { idx, track ->
                    SoundCloudTrackRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        isPlaying = isPlaying && track.id == currentTrackId,
                        isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedTrackIds,
                        accent = scOrange,
                        onClick = { onPlayTracks(state.searchResults, idx) },
                        onToggleLike = { onToggleLike(track) }
                    )
                }
            }
            return@LazyColumn
        }

        // Чипы разделов: Мне нравится / Плейлисты / Лента
        item(key = "sc_chips") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val labels = listOf(
                    if (state.likedTracks.isNotEmpty()) "Лайки (${state.likedTracks.size})" else "Лайки",
                    if (state.playlists.isNotEmpty()) "Плейлисты (${state.playlists.size})" else "Плейлисты",
                    "Лента"
                )
                labels.forEachIndexed { idx, label ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selectedSection == idx) primary else surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { selectedSection = idx }
                    ) {
                        Text(
                            text = label,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selectedSection == idx) onPrimary else onSurface,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onRefreshLibrary, modifier = Modifier.size(34.dp)) {
                    if (state.isLoadingLibrary) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Обновить", tint = muted, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        if (!state.libraryError.isNullOrBlank()) {
            item(key = "sc_lib_err") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(state.libraryError, style = MaterialTheme.typography.bodySmall, color = onSurface, modifier = Modifier.padding(12.dp))
                }
            }
        }

        when (selectedSection) {
            0 -> {
                // Поиск ТОЛЬКО внутри лайков: фильтруется уже загруженная часть likedTracks.
                // Лайки грузятся постранично (до 40 страниц по 200 треков) с промежуточным
                // обновлением через onPageLoaded, поэтому поиск покрывает всё, что успело загрузиться.
                item(key = "sc_likes_search") {
                    OutlinedTextField(
                        value = likeQuery,
                        onValueChange = { likeQuery = it },
                        placeholder = { Text("Поиск в лайках...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = muted) },
                        trailingIcon = {
                            if (likeQuery.isNotEmpty()) {
                                IconButton(onClick = { likeQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Очистить")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (state.isLoadingLibrary && state.likedTracks.isEmpty()) {
                    item(key = "sc_likes_loading") {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = scOrange)
                        }
                    }
                } else if (state.likedTracks.isEmpty()) {
                    item(key = "sc_likes_empty") {
                        Text("В лайках SoundCloud пока пусто.", style = MaterialTheme.typography.bodySmall, color = muted)
                    }
                } else if (filteredLikedTracks.isEmpty()) {
                    item(key = "sc_likes_filter_empty") {
                        Text(
                            "В лайках ничего не найдено по запросу «$likeQuery»",
                            style = MaterialTheme.typography.bodySmall,
                            color = muted
                        )
                    }
                } else {
                    // Подпись явно показывает, что результаты отфильтрованы внутри лайков
                    if (likeQuery.isNotBlank()) {
                        item(key = "sc_likes_found") {
                            Text(
                                "Найдено в лайках: ${filteredLikedTracks.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = muted
                            )
                        }
                    }
                    itemsIndexed(filteredLikedTracks, key = { idx, t -> "scl_${t.id}_$idx" }) { idx, track ->
                        SoundCloudTrackRow(
                            track = track,
                            isCurrent = track.id == currentTrackId,
                            isPlaying = isPlaying && track.id == currentTrackId,
                            isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedTrackIds,
                            accent = scOrange,
                            onClick = { onPlayTracks(filteredLikedTracks, idx) },
                            onToggleLike = { onToggleLike(track) }
                        )
                    }
                }
            }
            1 -> {
                if (state.isLoadingLibrary && state.playlists.isEmpty()) {
                    item(key = "sc_pl_loading") {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = scOrange)
                        }
                    }
                } else if (state.playlists.isEmpty()) {
                    item(key = "sc_pl_empty") {
                        Text("Плейлисты SoundCloud не найдены.", style = MaterialTheme.typography.bodySmall, color = muted)
                    }
                } else {
                    itemsIndexed(state.playlists, key = { _, p -> "scpl_${p.id}" }) { _, pl ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = surfaceVariant.copy(alpha = 0.42f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenPlaylist(pl) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = muted, modifier = Modifier.size(24.dp))
                                    if (pl.coverUri != null) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(context)
                                                .data(pl.coverUri)
                                                .size(160)
                                                .allowHardware(true)
                                                .crossfade(false)
                                                .build(),
                                            contentDescription = pl.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pl.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${pl.trackCount} треков",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = muted
                                    )
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                if (state.feedTracks.isEmpty()) {
                    item(key = "sc_feed_empty") {
                        Text("В ленте подписок SoundCloud пока нет треков.", style = MaterialTheme.typography.bodySmall, color = muted)
                    }
                } else {
                    itemsIndexed(state.feedTracks, key = { idx, t -> "scf_${t.id}_$idx" }) { idx, track ->
                        SoundCloudTrackRow(
                            track = track,
                            isCurrent = track.id == currentTrackId,
                            isPlaying = isPlaying && track.id == currentTrackId,
                            isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedTrackIds,
                            accent = scOrange,
                            onClick = { onPlayTracks(state.feedTracks, idx) },
                            onToggleLike = { onToggleLike(track) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SoundCloudTrackRow(
    track: AudioTrack,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isLiked: Boolean,
    accent: Color,
    onClick: () -> Unit,
    onToggleLike: () -> Unit
) {
    val context = LocalContext.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isCurrent) accent.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.MusicNote, null, tint = muted, modifier = Modifier.size(22.dp))
            if (track.albumArtUri != Uri.EMPTY) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(track.albumArtUri)
                        .size(160)
                        .memoryCacheKey("art_${track.albumArtUri}_160")
                        .allowHardware(true)
                        .crossfade(false)
                        .build(),
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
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
                contentDescription = "Лайк",
                tint = if (isLiked) accent else muted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
