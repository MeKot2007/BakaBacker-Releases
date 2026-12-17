package com.myplayer.app

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs

// ==================== Модели Яндекс Музыки ====================

@Immutable
data class YandexAccountInfo(
    val uid: Long,
    val login: String,
    val displayName: String,
    val hasPlus: Boolean
)

@Immutable
data class YandexPlaylistSummary(
    val kind: Int,
    val ownerUid: Long,
    val title: String,
    val trackCount: Int,
    val coverUri: Uri?
)

data class YandexRotorBatch(
    val batchId: String?,
    val tracks: List<AudioTrack>
)

@Immutable
data class YandexAccountState(
    val isInitialized: Boolean = false,
    val isLoggedIn: Boolean = false,
    val isLoadingAuth: Boolean = false,
    val authError: String? = null,
    val account: YandexAccountInfo? = null,
    val lastAccount: YandexAccountInfo? = null,
    val likedTracks: List<AudioTrack> = emptyList(),
    val likedTrackIds: Set<String> = emptySet(),
    val playlists: List<YandexPlaylistSummary> = emptyList(),
    val isLoadingLibrary: Boolean = false,
    val libraryError: String? = null,
    val openedPlaylist: YandexPlaylistSummary? = null,
    val openedPlaylistTracks: List<AudioTrack> = emptyList(),
    val isLoadingPlaylistTracks: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<AudioTrack> = emptyList(),
    val isSearching: Boolean = false,
    val searchError: String? = null,
    val isWaveLoading: Boolean = false
)

// ==================== Безопасное хранение OAuth-токена ====================

private object YandexAuthStore {
    private const val PREFS_NAME = "baka_yandex_music_auth"
    private const val KEY_TOKEN_ENC = "oauth_token_enc"
    private const val KEY_TOKEN_IV = "oauth_token_iv"
    private const val KEY_TOKEN_PLAIN = "oauth_token_fallback"
    private const val KEY_UID = "account_uid"
    private const val KEY_LOGIN = "account_login"
    private const val KEY_DISPLAY = "account_display"
    private const val KEY_PLUS = "account_plus"
    private const val KEY_ACTIVE_SIGNED_IN = "ym_active_signed_in"
    private const val KEYSTORE_ALIAS = "BakaBackerYandexAuthKey"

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

    fun saveSession(context: Context, token: String, info: YandexAccountInfo) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putLong(KEY_UID, info.uid)
            .putString(KEY_LOGIN, info.login)
            .putString(KEY_DISPLAY, info.displayName)
            .putBoolean(KEY_PLUS, info.hasPlus)
            .putBoolean(KEY_ACTIVE_SIGNED_IN, true)

        val key = getOrCreateKey()
        val encrypted = if (key != null) {
            runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val ct = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
                val iv = cipher.iv
                Base64.encodeToString(ct, Base64.NO_WRAP) to Base64.encodeToString(iv, Base64.NO_WRAP)
            }.getOrNull()
        } else null

        if (encrypted != null) {
            editor
                .putString(KEY_TOKEN_ENC, encrypted.first)
                .putString(KEY_TOKEN_IV, encrypted.second)
                .remove(KEY_TOKEN_PLAIN)
        } else {
            editor
                .putString(KEY_TOKEN_PLAIN, Base64.encodeToString(token.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
                .remove(KEY_TOKEN_ENC)
                .remove(KEY_TOKEN_IV)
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
        if (!fallback.isNullOrBlank()) {
            return runCatching { String(Base64.decode(fallback, Base64.NO_WRAP), Charsets.UTF_8) }.getOrNull()
        }
        return null
    }

    fun loadCachedAccount(context: Context): YandexAccountInfo? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uid = prefs.getLong(KEY_UID, 0L)
        if (uid <= 0L) return null
        return YandexAccountInfo(
            uid = uid,
            login = prefs.getString(KEY_LOGIN, "") ?: "",
            displayName = prefs.getString(KEY_DISPLAY, "Яндекс Музыка") ?: "Яндекс Музыка",
            hasPlus = prefs.getBoolean(KEY_PLUS, false)
        )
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

    fun clear(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }
}

// ==================== Клиент REST API Яндекс Музыки ====================

object YandexMusicApi {
    const val OAUTH_AUTHORIZE_URL =
        "https://oauth.yandex.ru/authorize?response_type=token&client_id=23cabbbdc6cd418abb4b39c32c41195d"

    private const val BASE_URL = "https://api.music.yandex.net"
    private const val CLIENT_HEADER = "YandexMusicAndroid/24023621"
    private const val DOWNLOAD_SIGN_SALT = "XGRlBW9FXlekgbPrRHuSiA"
    private const val LYRICS_SIGN_KEY = "p93jhgh689SBReK6ghtw62"
    private const val URL_CACHE_TTL_MS = 120_000L

    private data class CachedDirectUrl(
        val url: String,
        val qualityLabel: String,
        val expiresAtRealtimeMs: Long
    )

    private val directUrlCache = ConcurrentHashMap<String, CachedDirectUrl>()
    private val qualityLabelCache = ConcurrentHashMap<String, String>()

    @Volatile
    private var activeToken: String? = null

    fun setActiveToken(token: String?) {
        activeToken = token?.trim()?.takeIf { it.isNotBlank() }
        if (activeToken == null) {
            directUrlCache.clear()
        }
    }

    fun getCachedQualityLabel(remoteTrackId: String?): String? =
        remoteTrackId?.let { qualityLabelCache[it] }

    private fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format(Locale.US, "%02x", b.toInt() and 0xFF))
        }
        return sb.toString()
    }

    private fun hmacSha256Base64(data: String, secret: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val raw = mac.doFinal(data.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(raw, Base64.NO_WRAP)
    }

    private fun requestRaw(
        urlStr: String,
        method: String = "GET",
        token: String? = activeToken,
        body: String? = null,
        contentType: String? = null,
        connectTimeoutMs: Int = 10_000,
        readTimeoutMs: Int = 14_000
    ): Pair<Int, String> {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Language", "ru")
            setRequestProperty("X-Yandex-Music-Client", CLIENT_HEADER)
            setRequestProperty("User-Agent", "Yandex-Music-API")
            if (!token.isNullOrBlank()) {
                setRequestProperty("Authorization", "OAuth $token")
            }
            if (contentType != null) {
                setRequestProperty("Content-Type", contentType)
            }
            if (body != null) {
                doOutput = true
            }
        }
        try {
            if (body != null) {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(body)
                    writer.flush()
                }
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

    private fun buildCoverUri(rawCover: String?, size: String = "600x600"): Uri {
        val clean = rawCover?.trim().orEmpty()
        if (clean.isEmpty()) return Uri.EMPTY
        val normalized = if (clean.startsWith("http://") || clean.startsWith("https://")) {
            clean
        } else {
            "https://$clean"
        }
        return Uri.parse(normalized.replace("%%", size))
    }

    fun makeLocalTrackId(ymTrackId: String): Long {
        val numeric = ymTrackId.substringBefore(':').toLongOrNull()
        val base = if (numeric != null && numeric > 0L) numeric else abs(ymTrackId.hashCode().toLong())
        return -(base + 1_000_000L)
    }

    private fun parseTrackJson(obj: JSONObject): AudioTrack? {
        val rawId = obj.optString("id").ifBlank { obj.optLong("id", 0L).takeIf { it > 0L }?.toString().orEmpty() }
        if (rawId.isBlank()) return null
        if (obj.has("available") && !obj.optBoolean("available", true)) return null

        val title = obj.optString("title").ifBlank { "Без названия" }
        val version = obj.optString("version").trim()
        val fullTitle = if (version.isNotBlank() && !title.contains(version, ignoreCase = true)) {
            "$title ($version)"
        } else title

        val artistsArr = obj.optJSONArray("artists")
        val artistNames = buildList {
            if (artistsArr != null) {
                for (i in 0 until artistsArr.length()) {
                    val name = artistsArr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                    if (name.isNotBlank()) add(name)
                }
            }
        }
        val artist = if (artistNames.isNotEmpty()) artistNames.joinToString(", ") else "Неизвестный исполнитель"

        val albumsArr = obj.optJSONArray("albums")
        val firstAlbum = albumsArr?.optJSONObject(0)
        val albumTitle = firstAlbum?.optString("title")?.takeIf { it.isNotBlank() } ?: "Яндекс Музыка"
        val coverStr = obj.optString("coverUri").ifBlank {
            firstAlbum?.optString("coverUri").orEmpty()
        }
        val durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L)

        return AudioTrack(
            id = makeLocalTrackId(rawId),
            title = fullTitle,
            artist = artist,
            album = albumTitle,
            durationMs = durationMs,
            dateAdded = System.currentTimeMillis() / 1000L,
            uri = Uri.parse("ym://track/$rawId"),
            albumArtUri = buildCoverUri(coverStr, "600x600"),
            fileName = "$rawId.mp3",
            filePath = null,
            folderName = "Яндекс Музыка",
            folderPath = "yandex_music",
            source = TrackSource.YANDEX_MUSIC,
            remoteTrackId = rawId
        )
    }

    suspend fun fetchAccountStatus(token: String): Result<YandexAccountInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, text) = requestRaw("$BASE_URL/account/status", token = token)
            if (code !in 200..299) error("Ошибка авторизации ($code)")
            val result = JSONObject(text).optJSONObject("result") ?: error("Пустой ответ профиля")
            val acc = result.optJSONObject("account") ?: error("Нет данных аккаунта")
            val uid = acc.optLong("uid", 0L)
            if (uid <= 0L) error("Неверный OAuth-токен")
            val login = acc.optString("login").ifBlank { "yandex_$uid" }
            val display = acc.optString("displayName")
                .ifBlank { acc.optString("fullName") }
                .ifBlank { login }
            val plusObj = result.optJSONObject("plus")
            val subObj = result.optJSONObject("subscription")
            val hasPlus = (plusObj?.optBoolean("hasPlus", false) == true) ||
                ((subObj?.optJSONArray("autoRenewable")?.length() ?: 0) > 0) ||
                ((subObj?.optJSONArray("nonAutoRenewableRemainder")?.length() ?: 0) > 0)
            YandexAccountInfo(
                uid = uid,
                login = login,
                displayName = display,
                hasPlus = hasPlus
            )
        }
    }

    suspend fun fetchLikedTrackIds(token: String, uid: Long): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, text) = requestRaw("$BASE_URL/users/$uid/likes/tracks", token = token)
            if (code !in 200..299) error("Не удалось загрузить лайки ($code)")
            val lib = JSONObject(text).optJSONObject("result")?.optJSONObject("library")
            val arr = lib?.optJSONArray("tracks") ?: JSONArray()
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val t = arr.optJSONObject(i) ?: continue
                    val id = t.optString("id").ifBlank { t.optLong("id", 0L).takeIf { it > 0L }?.toString().orEmpty() }
                    if (id.isNotBlank()) add(id)
                }
            }
        }
    }

    suspend fun fetchTracksByIds(token: String, trackIds: List<String>): Result<List<AudioTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            if (trackIds.isEmpty()) return@runCatching emptyList()
            val all = ArrayList<AudioTrack>(trackIds.size)
            for (chunk in trackIds.chunked(100)) {
                val form = "track-ids=" + URLEncoder.encode(chunk.joinToString(","), "UTF-8")
                val (code, text) = requestRaw(
                    urlStr = "$BASE_URL/tracks",
                    method = "POST",
                    token = token,
                    body = form,
                    contentType = "application/x-www-form-urlencoded; charset=utf-8"
                )
                if (code !in 200..299) continue
                val arr = JSONObject(text).optJSONArray("result") ?: continue
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    parseTrackJson(obj)?.let { all.add(it) }
                }
            }
            all
        }
    }

    suspend fun fetchUserPlaylists(token: String, uid: Long): Result<List<YandexPlaylistSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, text) = requestRaw("$BASE_URL/users/$uid/playlists/list", token = token)
            if (code !in 200..299) error("Не удалось загрузить плейлисты ($code)")
            val arr = JSONObject(text).optJSONArray("result") ?: JSONArray()
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val p = arr.optJSONObject(i) ?: continue
                    val kind = p.optInt("kind", -1)
                    if (kind < 0) continue
                    val title = p.optString("title").ifBlank { "Плейлист #$kind" }
                    val count = p.optInt("trackCount", 0)
                    val coverObj = p.optJSONObject("cover")
                    val coverStr = p.optString("ogImage").ifBlank {
                        coverObj?.optString("uri").orEmpty().ifBlank {
                            coverObj?.optJSONArray("itemsUri")?.optString(0).orEmpty()
                        }
                    }
                    add(
                        YandexPlaylistSummary(
                            kind = kind,
                            ownerUid = p.optLong("uid", uid),
                            title = title,
                            trackCount = count,
                            coverUri = buildCoverUri(coverStr, "400x400").takeIf { it != Uri.EMPTY }
                        )
                    )
                }
            }
        }
    }

    suspend fun fetchPlaylistTracks(token: String, uid: Long, kind: Int): Result<List<AudioTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, text) = requestRaw("$BASE_URL/users/$uid/playlists/$kind", token = token)
            if (code !in 200..299) error("Не удалось загрузить треки плейлиста ($code)")
            val res = JSONObject(text).optJSONObject("result") ?: return@runCatching emptyList()
            val arr = res.optJSONArray("tracks") ?: JSONArray()
            val parsed = ArrayList<AudioTrack>(arr.length())
            val missingIds = ArrayList<String>()
            for (i in 0 until arr.length()) {
                val entry = arr.optJSONObject(i) ?: continue
                val trackObj = entry.optJSONObject("track")
                if (trackObj != null) {
                    parseTrackJson(trackObj)?.let { parsed.add(it) }
                } else {
                    val id = entry.optString("id")
                    if (id.isNotBlank()) missingIds.add(id)
                }
            }
            if (parsed.isEmpty() && missingIds.isNotEmpty()) {
                return@runCatching fetchTracksByIds(token, missingIds).getOrDefault(emptyList())
            }
            parsed
        }
    }

    suspend fun searchTracks(token: String, query: String): Result<List<AudioTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = query.trim()
            if (clean.isEmpty()) return@runCatching emptyList()
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val (code, text) = requestRaw(
                "$BASE_URL/search?text=$encoded&type=track&page=0&nococrrect=false",
                token = token
            )
            if (code !in 200..299) error("Ошибка поиска ($code)")
            val results = JSONObject(text)
                .optJSONObject("result")
                ?.optJSONObject("tracks")
                ?.optJSONArray("results")
                ?: JSONArray()
            buildList(results.length()) {
                for (i in 0 until results.length()) {
                    val obj = results.optJSONObject(i) ?: continue
                    parseTrackJson(obj)?.let { add(it) }
                }
            }
        }
    }

    suspend fun setTrackLiked(token: String, uid: Long, trackId: String, liked: Boolean): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val action = if (liked) "add-multiple" else "remove"
            val form = "track-ids=" + URLEncoder.encode(trackId, "UTF-8")
            val (code, _) = requestRaw(
                urlStr = "$BASE_URL/users/$uid/likes/tracks/$action",
                method = "POST",
                token = token,
                body = form,
                contentType = "application/x-www-form-urlencoded; charset=utf-8"
            )
            code in 200..299
        }
    }

    suspend fun fetchRotorWaveTracks(
        token: String,
        queueTrackId: String? = null,
        stationId: String = "user:onyourwave"
    ): Result<YandexRotorBatch> = withContext(Dispatchers.IO) {
        runCatching {
            val qPart = if (!queueTrackId.isNullOrBlank()) "&queue=${URLEncoder.encode(queueTrackId, "UTF-8")}" else ""
            val (code, text) = requestRaw(
                "$BASE_URL/rotor/station/$stationId/tracks?settings2=true$qPart",
                token = token
            )
            if (code !in 200..299) error("Не удалось загрузить Мою волну ЯМ ($code)")
            val result = JSONObject(text).optJSONObject("result") ?: error("Пустой ответ Волны")
            val batchId = result.optString("batchId").takeIf { it.isNotBlank() }
            val seq = result.optJSONArray("sequence") ?: JSONArray()
            val tracks = buildList(seq.length()) {
                for (i in 0 until seq.length()) {
                    val item = seq.optJSONObject(i)?.optJSONObject("track") ?: continue
                    parseTrackJson(item)?.let { add(it) }
                }
            }
            YandexRotorBatch(batchId = batchId, tracks = tracks)
        }
    }

    suspend fun sendRotorFeedback(
        token: String,
        type: String,
        batchId: String?,
        trackId: String?,
        totalPlayedSec: Float? = null,
        stationId: String = "user:onyourwave"
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val payload = JSONObject().apply {
                put("type", type)
                put("timestamp", fmt.format(Date()))
                if (!trackId.isNullOrBlank()) put("trackId", trackId)
                if (totalPlayedSec != null) put("totalPlayedSeconds", totalPlayedSec.toDouble())
                if (type == "radioStarted") put("from", "mobile-home-rup_main-radio-default")
            }
            val query = if (!batchId.isNullOrBlank()) "?batch-id=${URLEncoder.encode(batchId, "UTF-8")}" else ""
            requestRaw(
                urlStr = "$BASE_URL/rotor/station/$stationId/feedback$query",
                method = "POST",
                token = token,
                body = payload.toString(),
                contentType = "application/json; charset=utf-8"
            )
        }
    }

    suspend fun fetchTrackLyricsLrc(token: String, trackId: String): LyricsData? = withContext(Dispatchers.IO) {
        runCatching {
            val ts = System.currentTimeMillis() / 1000L
            val sign = URLEncoder.encode(hmacSha256Base64("$trackId$ts", LYRICS_SIGN_KEY), "UTF-8")
            val (code, text) = requestRaw(
                "$BASE_URL/tracks/$trackId/lyrics?format=LRC&timeStamp=$ts&sign=$sign",
                token = token
            )
            if (code !in 200..299) return@runCatching null
            val res = JSONObject(text).optJSONObject("result") ?: return@runCatching null
            val downloadUrl = res.optString("downloadUrl")
            if (downloadUrl.isBlank()) return@runCatching null
            val (lrcCode, lrcBody) = requestRaw(downloadUrl, token = null)
            if (lrcCode !in 200..299 || lrcBody.isBlank()) return@runCatching null
            LrcParser.parse(lrcBody, "Яндекс Музыка")
        }.getOrNull()
    }

    /**
     * Синхронно получает свежую подписанную прямую HTTPS-ссылку на аудиопоток (вызывается из ExoPlayer ResolvingDataSource).
     * Кэширует ссылку на 2 минуты, чтобы перемотка и Dual-Deck не делали повторных запросов к API.
     */
    fun resolveDirectAudioUrlBlocking(trackId: String): String? {
        val now = SystemClock.elapsedRealtime()
        directUrlCache[trackId]?.let { cached ->
            if (now < cached.expiresAtRealtimeMs) return cached.url
        }

        val token = activeToken ?: return null
        return runCatching {
            val (infoCode, infoText) = requestRaw("$BASE_URL/tracks/$trackId/download-info", token = token)
            if (infoCode !in 200..299) return@runCatching null
            val arr = JSONObject(infoText).optJSONArray("result") ?: return@runCatching null
            if (arr.length() == 0) return@runCatching null

            var bestUrl: String? = null
            var bestBitrate = -1
            var bestCodec = "MP3"
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val codec = item.optString("codec").lowercase(Locale.US)
                val direct = item.optBoolean("direct", false)
                val url = item.optString("downloadInfoUrl")
                if (url.isBlank()) continue
                val bitrate = item.optInt("bitrateInKbps", 0)
                // Предпочитаем незашифрованный mp3 / aac максимального битрейта (320 kbps)
                val isSupported = codec == "mp3" || codec == "aac" || codec == "he-aac"
                if (!isSupported) continue
                val score = bitrate + (if (codec == "mp3") 20 else 0) + (if (direct) 5 else 0)
                if (score > bestBitrate) {
                    bestBitrate = score
                    bestUrl = url
                    bestCodec = codec.uppercase(Locale.US)
                }
            }
            val chosenInfoUrl = bestUrl ?: return@runCatching null
            val sep = if (chosenInfoUrl.contains("?")) "&" else "?"
            val (locCode, locText) = requestRaw("${chosenInfoUrl}${sep}format=json", token = token)
            if (locCode !in 200..299) return@runCatching null
            val loc = JSONObject(locText)
            val host = loc.optString("host")
            val path = loc.optString("path")
            val ts = loc.optString("ts")
            val s = loc.optString("s")
            if (host.isBlank() || path.isBlank() || ts.isBlank() || s.isBlank()) return@runCatching null

            val sign = md5Hex(DOWNLOAD_SIGN_SALT + path.removePrefix("/") + s)
            val directUrl = "https://$host/get-mp3/$sign/$ts$path"
            val kbps = (bestBitrate - 25).coerceAtLeast(128)
            val displayBitrate = when {
                bestBitrate >= 300 -> 320
                bestBitrate >= 180 -> 192
                else -> kbps
            }
            val qualityLabel = "$bestCodec • $displayBitrate kbps • ЯМ"
            qualityLabelCache[trackId] = qualityLabel
            directUrlCache[trackId] = CachedDirectUrl(
                url = directUrl,
                qualityLabel = qualityLabel,
                expiresAtRealtimeMs = now + URL_CACHE_TTL_MS
            )
            directUrl
        }.getOrNull()
    }
}

// ==================== Менеджер сессии и библиотеки Яндекс Музыки ====================

object YandexMusicManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(YandexAccountState())
    val state: StateFlow<YandexAccountState> = _state.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var currentToken: String? = null

    @Volatile
    var lastRotorBatchId: String? = null
        private set

    @Volatile
    var activeRotorStationId: String = "user:onyourwave"
        private set

    private var searchJob: Job? = null

    private val yandexCookieOrigins = listOf(
        "https://yandex.ru",
        "https://passport.yandex.ru",
        "https://oauth.yandex.ru",
        "https://music.yandex.ru"
    )

    fun ensureInitialized(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (_state.value.isInitialized) return

        val savedToken = YandexAuthStore.loadToken(ctx)
        val cachedAcc = YandexAuthStore.loadCachedAccount(ctx)
        val activeSignedIn = YandexAuthStore.isActiveSignedIn(ctx)

        if (!savedToken.isNullOrBlank() && activeSignedIn) {
            currentToken = savedToken
            YandexMusicApi.setActiveToken(savedToken)
            _state.update {
                it.copy(
                    isInitialized = true,
                    isLoggedIn = true,
                    account = cachedAcc,
                    lastAccount = cachedAcc
                )
            }
            scope.launch {
                val verified = YandexMusicApi.fetchAccountStatus(savedToken)
                verified.onSuccess { freshAcc ->
                    YandexAuthStore.saveSession(ctx, savedToken, freshAcc)
                    _state.update {
                        it.copy(account = freshAcc, lastAccount = freshAcc, isLoggedIn = true, authError = null)
                    }
                    refreshLibrary()
                }.onFailure { err ->
                    if (cachedAcc != null) {
                        refreshLibrary()
                    } else {
                        _state.update { it.copy(authError = err.message) }
                    }
                }
            }
        } else {
            YandexMusicApi.setActiveToken(null)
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
        val cleanToken = rawToken.trim().removePrefix("OAuth ").trim()
        if (cleanToken.isBlank()) {
            _state.update { it.copy(authError = "Введите корректный OAuth-токен") }
            return
        }
        _state.update { it.copy(isLoadingAuth = true, authError = null) }
        scope.launch {
            val res = YandexMusicApi.fetchAccountStatus(cleanToken)
            res.onSuccess { acc ->
                currentToken = cleanToken
                YandexMusicApi.setActiveToken(cleanToken)
                YandexAuthStore.saveSession(ctx, cleanToken, acc)
                _state.update {
                    it.copy(
                        isInitialized = true,
                        isLoggedIn = true,
                        isLoadingAuth = false,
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
                        authError = err.message ?: "Не удалось войти в Яндекс Музыку"
                    )
                }
            }
        }
    }

    /**
     * Мягкий выход: скрывает вкладку ЯМ, но ЗАПОМИНАЕТ последний аккаунт, токен и WebView-сессию
     * для возврата в 1 нажатие.
     */
    fun logout(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val remembered = _state.value.account ?: _state.value.lastAccount ?: YandexAuthStore.loadCachedAccount(ctx)
        YandexAuthStore.setActiveSignedIn(ctx, false)
        currentToken = null
        lastRotorBatchId = null
        YandexMusicApi.setActiveToken(null)
        _state.value = YandexAccountState(
            isInitialized = true,
            isLoggedIn = false,
            lastAccount = remembered
        )
    }

    /**
     * Быстрый возврат в последний аккаунт Яндекс Музыки в 1 нажатие.
     * Если токен истёк — вызывает onNeedInteractiveAuth (открывает WebView с сохранённой сессией).
     */
    fun reconnectLastAccount(
        context: Context,
        onSuccess: () -> Unit = {},
        onNeedInteractiveAuth: () -> Unit = {}
    ) {
        val ctx = context.applicationContext
        appContext = ctx
        val savedTok = YandexAuthStore.loadToken(ctx)
        if (savedTok.isNullOrBlank()) {
            onNeedInteractiveAuth()
            return
        }
        _state.update { it.copy(isLoadingAuth = true, authError = null) }
        scope.launch {
            YandexMusicApi.fetchAccountStatus(savedTok).onSuccess { acc ->
                currentToken = savedTok
                YandexMusicApi.setActiveToken(savedTok)
                YandexAuthStore.saveSession(ctx, savedTok, acc)
                _state.update {
                    it.copy(
                        isInitialized = true,
                        isLoggedIn = true,
                        isLoadingAuth = false,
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
     * Полная смена аккаунта: забывает токен и очищает WebView-cookie ТОЛЬКО доменов Яндекса.
     */
    fun switchAccount(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        YandexAuthStore.clear(ctx)
        currentToken = null
        lastRotorBatchId = null
        YandexMusicApi.setActiveToken(null)
        clearDomainCookiesOnly(yandexCookieOrigins)
        _state.value = YandexAccountState(isInitialized = true, isLoggedIn = false, lastAccount = null)
    }

    fun refreshLibrary() {
        val token = currentToken ?: return
        val uid = _state.value.account?.uid ?: return
        if (_state.value.isLoadingLibrary) return
        _state.update { it.copy(isLoadingLibrary = true, libraryError = null) }
        scope.launch {
            val likesRes = YandexMusicApi.fetchLikedTrackIds(token, uid)
            val playlistsRes = YandexMusicApi.fetchUserPlaylists(token, uid)

            val likedIds = likesRes.getOrNull() ?: emptyList()
            val likedTracks = if (likedIds.isNotEmpty()) {
                // Первые 250 лайкнутых треков загружаем сразу для быстрого отклика
                YandexMusicApi.fetchTracksByIds(token, likedIds.take(250)).getOrDefault(emptyList())
            } else emptyList()

            val playlists = playlistsRes.getOrNull() ?: _state.value.playlists
            val errorMsg = likesRes.exceptionOrNull()?.message ?: playlistsRes.exceptionOrNull()?.message

            _state.update {
                it.copy(
                    likedTracks = likedTracks,
                    likedTrackIds = likedIds.toHashSet(),
                    playlists = playlists,
                    isLoadingLibrary = false,
                    libraryError = if (likedTracks.isEmpty() && playlists.isEmpty()) errorMsg else null
                )
            }
        }
    }

    fun openPlaylist(playlist: YandexPlaylistSummary) {
        val token = currentToken ?: return
        _state.update {
            it.copy(
                openedPlaylist = playlist,
                openedPlaylistTracks = emptyList(),
                isLoadingPlaylistTracks = true
            )
        }
        scope.launch {
            val tracks = YandexMusicApi.fetchPlaylistTracks(token, playlist.ownerUid, playlist.kind)
                .getOrDefault(emptyList())
            _state.update {
                if (it.openedPlaylist?.kind == playlist.kind) {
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
        val token = currentToken ?: return
        searchJob = scope.launch {
            delay(360L)
            _state.update { it.copy(isSearching = true, searchError = null) }
            val res = YandexMusicApi.searchTracks(token, clean)
            res.onSuccess { tracks ->
                _state.update { it.copy(searchResults = tracks, isSearching = false) }
            }.onFailure { err ->
                _state.update { it.copy(isSearching = false, searchError = err.message ?: "Ошибка поиска") }
            }
        }
    }

    fun submitSearchNow() {
        val clean = _state.value.searchQuery.trim()
        val token = currentToken ?: return
        if (clean.isEmpty()) return
        searchJob?.cancel()
        searchJob = scope.launch {
            _state.update { it.copy(isSearching = true, searchError = null) }
            val res = YandexMusicApi.searchTracks(token, clean)
            res.onSuccess { tracks ->
                _state.update { it.copy(searchResults = tracks, isSearching = false) }
            }.onFailure { err ->
                _state.update { it.copy(isSearching = false, searchError = err.message ?: "Ошибка поиска") }
            }
        }
    }

    fun isTrackLiked(remoteTrackId: String?): Boolean =
        remoteTrackId != null && remoteTrackId in _state.value.likedTrackIds

    fun toggleLike(track: AudioTrack): Boolean {
        val remoteId = track.remoteTrackId ?: return false
        val token = currentToken ?: return false
        val uid = _state.value.account?.uid ?: return false
        val willLike = remoteId !in _state.value.likedTrackIds

        // Оптимистично обновляем UI сразу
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
            val ok = YandexMusicApi.setTrackLiked(token, uid, remoteId, willLike).getOrDefault(false)
            if (ok && lastRotorBatchId != null) {
                YandexMusicApi.sendRotorFeedback(
                    token = token,
                    type = if (willLike) "like" else "unlike",
                    batchId = lastRotorBatchId,
                    trackId = remoteId
                )
            }
        }
        return willLike
    }

    suspend fun fetchWaveBatch(
        queueTrackId: String? = null,
        isFirstStart: Boolean = false,
        stationId: String = activeRotorStationId
    ): List<AudioTrack> {
        val token = currentToken ?: return emptyList()
        val effectiveStation = stationId.ifBlank { "user:onyourwave" }
        activeRotorStationId = effectiveStation
        _state.update { it.copy(isWaveLoading = true) }
        val res = YandexMusicApi.fetchRotorWaveTracks(token, queueTrackId, effectiveStation)
        _state.update { it.copy(isWaveLoading = false) }
        val batch = res.getOrNull() ?: return emptyList()
        lastRotorBatchId = batch.batchId
        if (isFirstStart) {
            scope.launch {
                YandexMusicApi.sendRotorFeedback(token, "radioStarted", batch.batchId, null, stationId = effectiveStation)
            }
        }
        return batch.tracks
    }

    suspend fun fetchWaveByTrack(remoteTrackId: String): List<AudioTrack> {
        val clean = remoteTrackId.trim()
        if (clean.isBlank()) return emptyList()
        return fetchWaveBatch(queueTrackId = null, isFirstStart = true, stationId = "track:$clean")
    }

    fun dislikeTrack(track: AudioTrack) {
        val remoteId = track.remoteTrackId ?: return
        if (remoteId in _state.value.likedTrackIds) {
            toggleLike(track)
        }
        sendWaveFeedback("dislike", remoteId)
    }

    fun sendWaveFeedback(type: String, trackId: String?, totalPlayedSec: Float? = null) {
        val token = currentToken ?: return
        val batchId = lastRotorBatchId
        val station = activeRotorStationId
        scope.launch {
            YandexMusicApi.sendRotorFeedback(token, type, batchId, trackId, totalPlayedSec, stationId = station)
        }
    }

    suspend fun fetchLyricsLrc(remoteTrackId: String): LyricsData? {
        val token = currentToken ?: return null
        return YandexMusicApi.fetchTrackLyricsLrc(token, remoteTrackId)
    }
}

// ==================== WebView OAuth-авторизация + ручной токен ====================

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YandexAuthDialog(
    isLoading: Boolean,
    errorText: String?,
    onTokenCaptured: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var showManualToken by remember { mutableStateOf(false) }
    var manualTokenInput by remember { mutableStateOf("") }
    var capturedOnce by remember { mutableStateOf(false) }

    fun tryExtractToken(url: String?): Boolean {
        if (url.isNullOrBlank() || capturedOnce) return false
        val marker = "access_token="
        val idx = url.indexOf(marker)
        if (idx < 0) return false
        val rest = url.substring(idx + marker.length)
        val token = rest.substringBefore('&').substringBefore('#').trim()
        if (token.length >= 16) {
            capturedOnce = true
            onTokenCaptured(token)
            return true
        }
        return false
    }

    if (showManualToken) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Key, null, tint = Color(0xFFFFCC00))
                    Spacer(Modifier.width(8.dp))
                    Text("Вход по OAuth-токену")
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Вставьте персональный OAuth-токен вашего аккаунта Яндекс Музыки (начинается с y0_...). Токен хранится зашифрованным только на вашем устройстве.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = manualTokenInput,
                        onValueChange = { manualTokenInput = it },
                        label = { Text("OAuth-токен") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!errorText.isNullOrBlank()) {
                        Text(
                            text = errorText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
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
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Войти")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text("Отмена") }
            }
        )
        return
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(min = 520.dp, max = 680.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Вход в Яндекс Музыку",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Войдите в свой аккаунт Яндекса",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { showManualToken = true }) {
                        Text("По токену", fontSize = 12.sp)
                    }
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
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.userAgentString = settings.userAgentString.replace("; wv", "")
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                        val url = request?.url?.toString()
                                        return tryExtractToken(url)
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                        super.onPageStarted(view, url, favicon)
                                        tryExtractToken(url)
                                    }

                                    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                        super.doUpdateVisitedHistory(view, url, isReload)
                                        tryExtractToken(url)
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        tryExtractToken(url)
                                    }
                                }
                                loadUrl(YandexMusicApi.OAUTH_AUTHORIZE_URL)
                            }
                        }
                    )

                    if (isLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = Color(0xFFFFCC00))
                        }
                    }
                }
            }
        }
    }
}

// ==================== Вкладка «Яндекс Музыка» (слева от «Моей волны») ====================

@Composable
fun YandexMusicTabContent(
    state: YandexAccountState,
    currentTrackId: Long?,
    isPlaying: Boolean,
    isYandexWaveActive: Boolean,
    onStartYandexWave: () -> Unit,
    onPlayTracks: (List<AudioTrack>, Int) -> Unit,
    onToggleLike: (AudioTrack) -> Unit,
    onRefreshLibrary: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onOpenPlaylist: (YandexPlaylistSummary) -> Unit,
    onClosePlaylist: () -> Unit
) {
    val context = LocalContext.current
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val surface = MaterialTheme.colorScheme.surface
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val ymGold = Color(0xFFFFCC00)

    var selectedSection by remember { mutableIntStateOf(0) } // 0 = Мне нравится, 1 = Плейлисты

    // Если открыт конкретный плейлист Яндекс Музыки — показываем его треки прямо внутри вкладки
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
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Назад")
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
                        text = "${openedPlaylist.trackCount} треков • Яндекс Музыка",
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
                    CircularProgressIndicator(color = primary)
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
                        YandexTrackRow(
                            track = track,
                            isCurrent = track.id == currentTrackId,
                            isPlaying = isPlaying && track.id == currentTrackId,
                            isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedTrackIds,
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
        // Строка поиска по Яндекс Музыке
        item(key = "ym_search") {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Поиск треков в Яндекс Музыке...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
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

        // Если введён поисковый запрос — показываем результаты поиска
        if (state.searchQuery.isNotBlank()) {
            if (state.isSearching) {
                item(key = "ym_search_loading") {
                    Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = primary)
                    }
                }
            } else if (!state.searchError.isNullOrBlank()) {
                item(key = "ym_search_err") {
                    Text(
                        text = state.searchError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else if (state.searchResults.isEmpty()) {
                item(key = "ym_search_empty") {
                    Text(
                        text = "Ничего не найдено по запросу «${state.searchQuery}»",
                        color = muted,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                itemsIndexed(state.searchResults, key = { idx, t -> "s_${t.id}_$idx" }) { idx, track ->
                    YandexTrackRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        isPlaying = isPlaying && track.id == currentTrackId,
                        isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedTrackIds,
                        onClick = { onPlayTracks(state.searchResults, idx) },
                        onToggleLike = { onToggleLike(track) }
                    )
                }
            }
            return@LazyColumn
        }

        // Карточка запуска «Моей волны ЯМ»
        item(key = "ym_wave_card") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = surface,
                border = BorderStroke(1.dp, ymGold.copy(alpha = 0.42f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onStartYandexWave)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    ymGold.copy(alpha = 0.22f),
                                    primary.copy(alpha = 0.16f),
                                    surfaceVariant.copy(alpha = 0.35f)
                                )
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(ymGold),
                            contentAlignment = Alignment.Center
                        ) {
                            if (state.isWaveLoading) {
                                CircularProgressIndicator(
                                    color = Color(0xFF14120A),
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(22.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = if (isYandexWaveActive && isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = "Моя волна ЯМ",
                                    tint = Color(0xFF14120A),
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Моя волна ЯМ",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = onSurface
                                )
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = ymGold,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = when {
                                    state.isWaveLoading -> "Подбираем поток..."
                                    isYandexWaveActive -> "Поток активен • играет через 64-bit DSP"
                                    state.account?.hasPlus == false -> "Аккаунт без Плюса — возможны ограничения"
                                    else -> "Бесконечный поток Яндекса прямо в плеере"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Переключатели «Мне нравится» / «Плейлисты» + кнопка обновления
        item(key = "ym_section_chips") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val likesCount = state.likedTrackIds.size
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (selectedSection == 0) primary else surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { selectedSection = 0 }
                ) {
                    Text(
                        text = if (likesCount > 0) "Мне нравится ($likesCount)" else "Мне нравится",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selectedSection == 0) onPrimary else onSurface,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (selectedSection == 1) primary else surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { selectedSection = 1 }
                ) {
                    Text(
                        text = if (state.playlists.isNotEmpty()) "Плейлисты (${state.playlists.size})" else "Плейлисты",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selectedSection == 1) onPrimary else onSurface,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                    )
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
            item(key = "ym_lib_err") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = state.libraryError,
                        style = MaterialTheme.typography.bodySmall,
                        color = onSurface,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        if (selectedSection == 0) {
            if (state.isLoadingLibrary && state.likedTracks.isEmpty()) {
                item(key = "ym_likes_loading") {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = primary)
                    }
                }
            } else if (state.likedTracks.isEmpty()) {
                item(key = "ym_likes_empty") {
                    Text(
                        text = "В «Мне нравится» пока нет треков или они ещё не загрузились.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                        modifier = Modifier.padding(vertical = 18.dp)
                    )
                }
            } else {
                itemsIndexed(state.likedTracks, key = { idx, t -> "l_${t.id}_$idx" }) { idx, track ->
                    YandexTrackRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        isPlaying = isPlaying && track.id == currentTrackId,
                        isLiked = track.remoteTrackId != null && track.remoteTrackId in state.likedTrackIds,
                        onClick = { onPlayTracks(state.likedTracks, idx) },
                        onToggleLike = { onToggleLike(track) }
                    )
                }
            }
        } else {
            if (state.isLoadingLibrary && state.playlists.isEmpty()) {
                item(key = "ym_pl_loading") {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = primary)
                    }
                }
            } else if (state.playlists.isEmpty()) {
                item(key = "ym_pl_empty") {
                    Text(
                        text = "Плейлисты не найдены.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                        modifier = Modifier.padding(vertical = 18.dp)
                    )
                }
            } else {
                itemsIndexed(state.playlists, key = { _, p -> "pl_${p.ownerUid}_${p.kind}" }) { _, pl ->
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
                                Icon(Icons.Rounded.QueueMusic, null, tint = muted, modifier = Modifier.size(24.dp))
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
    }
}

@Composable
private fun YandexTrackRow(
    track: AudioTrack,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isLiked: Boolean,
    onClick: () -> Unit,
    onToggleLike: () -> Unit
) {
    val context = LocalContext.current
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isCurrent) primary.copy(alpha = 0.12f) else Color.Transparent)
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
                        .background(Color.Black.copy(alpha = 0.42f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = primary,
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
                color = if (isCurrent) primary else onSurface,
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
                tint = if (isLiked) Color(0xFFFF3B5C) else muted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
