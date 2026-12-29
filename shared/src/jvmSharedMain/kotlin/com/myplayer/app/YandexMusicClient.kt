package com.myplayer.app

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Base64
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
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs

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

    fun saveSession(context: Context, token: String, info: YandexAccountInfo) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putLong(KEY_UID, info.uid)
            .putString(KEY_LOGIN, info.login)
            .putString(KEY_DISPLAY, info.displayName)
            .putBoolean(KEY_PLUS, info.hasPlus)
            .putBoolean(KEY_ACTIVE_SIGNED_IN, true)

        val encrypted = ServiceSecretBox.seal(KEYSTORE_ALIAS, token.toByteArray(Charsets.UTF_8))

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
            val decrypted = ServiceSecretBox.unseal(KEYSTORE_ALIAS, enc, ivStr)?.toString(Charsets.UTF_8)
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

    private val directUrlCache = boundedPlayerCache<String, CachedDirectUrl>(96)
    private val qualityLabelCache = boundedPlayerCache<String, String>(256)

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
            val result = parseLenientJsonObject(text).optJSONObject("result") ?: error("Пустой ответ профиля")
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
            val lib = parseLenientJsonObject(text).optJSONObject("result")?.optJSONObject("library")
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
                val arr = parseLenientJsonObject(text).optJSONArray("result") ?: continue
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
            val arr = parseLenientJsonObject(text).optJSONArray("result") ?: JSONArray()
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
            val res = parseLenientJsonObject(text).optJSONObject("result") ?: return@runCatching emptyList()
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
                "$BASE_URL/search?text=$encoded&type=track&page=0&nocorrect=false",
                token = token
            )
            if (code !in 200..299) error("Ошибка поиска ($code)")
            val results = parseLenientJsonObject(text)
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
            val result = parseLenientJsonObject(text).optJSONObject("result") ?: error("Пустой ответ Волны")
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
            val res = parseLenientJsonObject(text).optJSONObject("result") ?: return@runCatching null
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
            val arr = parseLenientJsonObject(infoText).optJSONArray("result") ?: return@runCatching null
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
            val loc = parseLenientJsonObject(locText)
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
    private var currentRotorStationId: String = "user:onyourwave"

    val activeRotorStationId: String
        get() = currentRotorStationId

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
        queueTrackId: String?,
        isFirstStart: Boolean,
        stationId: String
    ): List<AudioTrack> {
        val token = currentToken ?: return emptyList()
        val effectiveStation = stationId.ifBlank { "user:onyourwave" }
        currentRotorStationId = effectiveStation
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
        sendWaveFeedback("dislike", remoteId, null)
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
