package com.myplayer.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.widget.Toast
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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import kotlinx.coroutines.isActive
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
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

// ==================== Модели Spotify ====================

@Immutable
data class SpotifyAccountInfo(
    val id: String,
    val displayName: String,
    val isPremium: Boolean,
    val product: String
)

@Immutable
data class SpotifyTrackItem(
    val id: String,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val coverUri: Uri?
)

@Immutable
data class SpotifyPlaylistSummary(
    val id: String,
    val uri: String,
    val title: String,
    val trackCount: Int,
    val coverUri: Uri?
)

@Immutable
data class SpotifyConnectPlayback(
    val track: SpotifyTrackItem? = null,
    val isPlaying: Boolean = false,
    val progressMs: Long = 0L,
    val deviceName: String? = null,
    val deviceId: String? = null
)

@Immutable
data class SpotifyAccountState(
    val isInitialized: Boolean = false,
    val isLoggedIn: Boolean = false,
    val isLoadingAuth: Boolean = false,
    val authError: String? = null,
    val configuredClientId: String = SpotifyApi.DEFAULT_SPOTIFY_CLIENT_ID,
    val account: SpotifyAccountInfo? = null,
    val lastAccount: SpotifyAccountInfo? = null,
    val savedTracks: List<SpotifyTrackItem> = emptyList(),
    val savedTrackIds: Set<String> = emptySet(),
    val playlists: List<SpotifyPlaylistSummary> = emptyList(),
    val recentTracks: List<SpotifyTrackItem> = emptyList(),
    val isLoadingLibrary: Boolean = false,
    val libraryError: String? = null,
    val openedPlaylist: SpotifyPlaylistSummary? = null,
    val openedPlaylistTracks: List<SpotifyTrackItem> = emptyList(),
    val isLoadingPlaylistTracks: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<SpotifyTrackItem> = emptyList(),
    val isSearching: Boolean = false,
    val searchError: String? = null,
    val connectPlayback: SpotifyConnectPlayback = SpotifyConnectPlayback(),
    val statusNotice: String? = null
)

// ==================== Безопасное хранение OAuth PKCE сессии Spotify ====================

private object SpotifyAuthStore {
    private const val PREFS_NAME = "baka_spotify_auth"
    private const val KEY_CLIENT_ID = "spotify_client_id"
    private const val KEY_ACCESS_ENC = "sp_access_enc"
    private const val KEY_ACCESS_IV = "sp_access_iv"
    private const val KEY_ACCESS_PLAIN = "sp_access_plain"
    private const val KEY_REFRESH_ENC = "sp_refresh_enc"
    private const val KEY_REFRESH_IV = "sp_refresh_iv"
    private const val KEY_REFRESH_PLAIN = "sp_refresh_plain"
    private const val KEY_EXPIRES_AT = "sp_expires_at"
    private const val KEY_PKCE_VERIFIER = "sp_pkce_verifier"
    private const val KEY_PKCE_STATE = "sp_pkce_state"
    private const val KEY_ACC_ID = "sp_acc_id"
    private const val KEY_ACC_NAME = "sp_acc_name"
    private const val KEY_ACC_PREMIUM = "sp_acc_premium"
    private const val KEY_ACC_PRODUCT = "sp_acc_product"
    private const val KEY_ACTIVE_SIGNED_IN = "sp_active_signed_in"
    private const val KEYSTORE_ALIAS = "BakaBackerSpotifyAuthKey"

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

    private fun saveSecret(
        editor: android.content.SharedPreferences.Editor,
        value: String,
        encKey: String,
        ivKey: String,
        plainKey: String
    ) {
        val key = getOrCreateKey()
        val encrypted = if (key != null) {
            runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val ct = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
                Base64.encodeToString(ct, Base64.NO_WRAP) to Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            }.getOrNull()
        } else null

        if (encrypted != null) {
            editor.putString(encKey, encrypted.first).putString(ivKey, encrypted.second).remove(plainKey)
        } else {
            editor.putString(plainKey, Base64.encodeToString(value.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
                .remove(encKey).remove(ivKey)
        }
    }

    private fun loadSecret(
        prefs: android.content.SharedPreferences,
        encKey: String,
        ivKey: String,
        plainKey: String
    ): String? {
        val enc = prefs.getString(encKey, null)
        val ivStr = prefs.getString(ivKey, null)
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
        val fallback = prefs.getString(plainKey, null)
        return if (!fallback.isNullOrBlank()) {
            runCatching { String(Base64.decode(fallback, Base64.NO_WRAP), Charsets.UTF_8) }.getOrNull()
        } else null
    }

    fun saveClientId(context: Context, clientId: String) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CLIENT_ID, clientId.trim())
            .apply()
    }

    fun loadClientId(context: Context): String {
        val saved = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CLIENT_ID, null)?.trim().orEmpty()
        return saved.ifBlank { SpotifyApi.DEFAULT_SPOTIFY_CLIENT_ID }
    }

    fun savePendingPkce(context: Context, verifier: String, state: String) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PKCE_VERIFIER, verifier)
            .putString(KEY_PKCE_STATE, state)
            .apply()
    }

    fun loadPendingPkce(context: Context): Pair<String, String>? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val v = prefs.getString(KEY_PKCE_VERIFIER, null)
        val s = prefs.getString(KEY_PKCE_STATE, null)
        return if (!v.isNullOrBlank() && !s.isNullOrBlank()) v to s else null
    }

    fun clearPendingPkce(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PKCE_VERIFIER)
            .remove(KEY_PKCE_STATE)
            .apply()
    }

    fun saveTokens(context: Context, accessToken: String, refreshToken: String?, expiresAtMs: Long) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit().putLong(KEY_EXPIRES_AT, expiresAtMs)
        saveSecret(editor, accessToken, KEY_ACCESS_ENC, KEY_ACCESS_IV, KEY_ACCESS_PLAIN)
        if (!refreshToken.isNullOrBlank()) {
            saveSecret(editor, refreshToken, KEY_REFRESH_ENC, KEY_REFRESH_IV, KEY_REFRESH_PLAIN)
        }
        editor.apply()
    }

    fun loadTokens(context: Context): Triple<String?, String?, Long> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val access = loadSecret(prefs, KEY_ACCESS_ENC, KEY_ACCESS_IV, KEY_ACCESS_PLAIN)
        val refresh = loadSecret(prefs, KEY_REFRESH_ENC, KEY_REFRESH_IV, KEY_REFRESH_PLAIN)
        val expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L)
        return Triple(access, refresh, expiresAt)
    }

    fun saveAccount(context: Context, acc: SpotifyAccountInfo) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACC_ID, acc.id)
            .putString(KEY_ACC_NAME, acc.displayName)
            .putBoolean(KEY_ACC_PREMIUM, acc.isPremium)
            .putString(KEY_ACC_PRODUCT, acc.product)
            .putBoolean(KEY_ACTIVE_SIGNED_IN, true)
            .apply()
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

    fun loadAccount(context: Context): SpotifyAccountInfo? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val id = prefs.getString(KEY_ACC_ID, null) ?: return null
        return SpotifyAccountInfo(
            id = id,
            displayName = prefs.getString(KEY_ACC_NAME, "Spotify") ?: "Spotify",
            isPremium = prefs.getBoolean(KEY_ACC_PREMIUM, false),
            product = prefs.getString(KEY_ACC_PRODUCT, "free") ?: "free"
        )
    }

    fun clearSessionKeepingClientId(context: Context) {
        val clientId = loadClientId(context)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .putString(KEY_CLIENT_ID, clientId)
            .apply()
    }
}

// ==================== Официальный Spotify Web API + OAuth 2.0 PKCE ====================

object SpotifyApi {
    /**
     * Сюда можно вшить свой Client ID из Spotify Developer Dashboard (https://developer.spotify.com/dashboard),
     * либо указать его прямо в приложении в окне входа в Spotify.
     */
    const val DEFAULT_SPOTIFY_CLIENT_ID = ""
    const val REDIRECT_URI = "bakabacker://spotify-callback"
    private const val ACCOUNTS_URL = "https://accounts.spotify.com"
    private const val API_BASE = "https://api.spotify.com/v1"

    private const val SCOPES =
        "user-read-private user-read-email user-library-read user-library-modify " +
            "playlist-read-private playlist-read-collaborative user-read-recently-played " +
            "user-read-playback-state user-modify-playback-state user-read-currently-playing"

    data class TokenResponse(
        val accessToken: String,
        val refreshToken: String?,
        val expiresInSec: Long
    )

    data class ConnectDevice(
        val id: String,
        val name: String,
        val isActive: Boolean
    )

    fun generatePkcePair(): Triple<String, String, String> {
        val rng = SecureRandom()
        val verifierBytes = ByteArray(48)
        rng.nextBytes(verifierBytes)
        val verifier = Base64.encodeToString(verifierBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

        val sha = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        val challenge = Base64.encodeToString(sha, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

        val stateBytes = ByteArray(16)
        rng.nextBytes(stateBytes)
        val state = Base64.encodeToString(stateBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        return Triple(verifier, challenge, state)
    }

    fun buildAuthorizeUrl(clientId: String, challenge: String, state: String): String {
        fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
        return "$ACCOUNTS_URL/authorize" +
            "?client_id=${enc(clientId.trim())}" +
            "&response_type=code" +
            "&redirect_uri=${enc(REDIRECT_URI)}" +
            "&code_challenge_method=S256" +
            "&code_challenge=${enc(challenge)}" +
            "&state=${enc(state)}" +
            "&scope=${enc(SCOPES)}"
    }

    private fun httpRequest(
        urlStr: String,
        method: String = "GET",
        bearerToken: String? = null,
        body: String? = null,
        contentType: String? = null
    ): Pair<Int, String> {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 14_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
            if (!bearerToken.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $bearerToken")
            }
            if (contentType != null) {
                setRequestProperty("Content-Type", contentType)
            }
            if (body != null || method == "POST" || method == "PUT") {
                doOutput = true
            }
        }
        try {
            if (body != null) {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                    it.write(body)
                    it.flush()
                }
            } else if (method == "POST" || method == "PUT") {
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

    suspend fun exchangeCodeForTokens(clientId: String, code: String, verifier: String): Result<TokenResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
                val form = "grant_type=authorization_code" +
                    "&code=${enc(code)}" +
                    "&redirect_uri=${enc(REDIRECT_URI)}" +
                    "&client_id=${enc(clientId.trim())}" +
                    "&code_verifier=${enc(verifier)}"
                val (httpCode, text) = httpRequest(
                    urlStr = "$ACCOUNTS_URL/api/token",
                    method = "POST",
                    body = form,
                    contentType = "application/x-www-form-urlencoded; charset=utf-8"
                )
                if (httpCode !in 200..299) {
                    val msg = runCatching { JSONObject(text).optString("error_description") }.getOrNull()
                    error(msg?.takeIf { it.isNotBlank() } ?: "Ошибка обмена токена Spotify ($httpCode)")
                }
                val json = JSONObject(text)
                TokenResponse(
                    accessToken = json.getString("access_token"),
                    refreshToken = json.optString("refresh_token").takeIf { it.isNotBlank() },
                    expiresInSec = json.optLong("expires_in", 3600L)
                )
            }
        }

    suspend fun refreshAccessToken(clientId: String, refreshToken: String): Result<TokenResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
                val form = "grant_type=refresh_token" +
                    "&refresh_token=${enc(refreshToken)}" +
                    "&client_id=${enc(clientId.trim())}"
                val (httpCode, text) = httpRequest(
                    urlStr = "$ACCOUNTS_URL/api/token",
                    method = "POST",
                    body = form,
                    contentType = "application/x-www-form-urlencoded; charset=utf-8"
                )
                if (httpCode !in 200..299) error("Сессия Spotify истекла ($httpCode)")
                val json = JSONObject(text)
                TokenResponse(
                    accessToken = json.getString("access_token"),
                    refreshToken = json.optString("refresh_token").takeIf { it.isNotBlank() } ?: refreshToken,
                    expiresInSec = json.optLong("expires_in", 3600L)
                )
            }
        }

    private fun parseTrack(obj: JSONObject?): SpotifyTrackItem? {
        if (obj == null) return null
        val id = obj.optString("id")
        val uri = obj.optString("uri")
        if (id.isBlank() || uri.isBlank()) return null
        val title = obj.optString("name").ifBlank { "Без названия" }
        val artistsArr = obj.optJSONArray("artists")
        val artists = buildList {
            if (artistsArr != null) {
                for (i in 0 until artistsArr.length()) {
                    val n = artistsArr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                    if (n.isNotBlank()) add(n)
                }
            }
        }
        val albumObj = obj.optJSONObject("album")
        val albumTitle = albumObj?.optString("name")?.takeIf { it.isNotBlank() } ?: "Spotify"
        val images = albumObj?.optJSONArray("images")
        val coverUrl = images?.optJSONObject(0)?.optString("url")
            ?: images?.optJSONObject(1)?.optString("url")
        return SpotifyTrackItem(
            id = id,
            uri = uri,
            title = title,
            artist = if (artists.isNotEmpty()) artists.joinToString(", ") else "Неизвестный исполнитель",
            album = albumTitle,
            durationMs = obj.optLong("duration_ms", 0L).coerceAtLeast(0L),
            coverUri = coverUrl?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
        )
    }

    suspend fun fetchMe(token: String): Result<SpotifyAccountInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, text) = httpRequest("$API_BASE/me", bearerToken = token)
            if (code !in 200..299) error("Не удалось загрузить профиль Spotify ($code)")
            val obj = JSONObject(text)
            val id = obj.optString("id").ifBlank { error("Пустой профиль Spotify") }
            val display = obj.optString("display_name").ifBlank { id }
            val product = obj.optString("product").ifBlank { "free" }
            SpotifyAccountInfo(
                id = id,
                displayName = display,
                isPremium = product.equals("premium", ignoreCase = true),
                product = product
            )
        }
    }

    suspend fun fetchSavedTracks(token: String): Result<List<SpotifyTrackItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val out = ArrayList<SpotifyTrackItem>(100)
            for (offset in intArrayOf(0, 50)) {
                val (code, text) = httpRequest("$API_BASE/me/tracks?limit=50&offset=$offset", bearerToken = token)
                if (code !in 200..299) {
                    if (offset == 0) error("Не удалось загрузить любимые треки ($code)") else break
                }
                val items = JSONObject(text).optJSONArray("items") ?: break
                for (i in 0 until items.length()) {
                    parseTrack(items.optJSONObject(i)?.optJSONObject("track"))?.let { out.add(it) }
                }
                if (items.length() < 50) break
            }
            out
        }
    }

    suspend fun fetchPlaylists(token: String): Result<List<SpotifyPlaylistSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, text) = httpRequest("$API_BASE/me/playlists?limit=50", bearerToken = token)
            if (code !in 200..299) error("Не удалось загрузить плейлисты Spotify ($code)")
            val items = JSONObject(text).optJSONArray("items") ?: JSONArray()
            buildList(items.length()) {
                for (i in 0 until items.length()) {
                    val p = items.optJSONObject(i) ?: continue
                    val id = p.optString("id")
                    val uri = p.optString("uri")
                    if (id.isBlank() || uri.isBlank()) continue
                    val title = p.optString("name").ifBlank { "Плейлист" }
                    val count = p.optJSONObject("tracks")?.optInt("total", 0) ?: 0
                    val cover = p.optJSONArray("images")?.optJSONObject(0)?.optString("url")
                    add(
                        SpotifyPlaylistSummary(
                            id = id,
                            uri = uri,
                            title = title,
                            trackCount = count,
                            coverUri = cover?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                        )
                    )
                }
            }
        }
    }

    suspend fun fetchPlaylistTracks(token: String, playlistId: String): Result<List<SpotifyTrackItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (code, text) = httpRequest("$API_BASE/playlists/$playlistId/tracks?limit=100", bearerToken = token)
                if (code !in 200..299) error("Не удалось загрузить треки плейлиста ($code)")
                val items = JSONObject(text).optJSONArray("items") ?: JSONArray()
                buildList(items.length()) {
                    for (i in 0 until items.length()) {
                        parseTrack(items.optJSONObject(i)?.optJSONObject("track"))?.let { add(it) }
                    }
                }
            }
        }

    suspend fun fetchRecentlyPlayed(token: String): Result<List<SpotifyTrackItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, text) = httpRequest("$API_BASE/me/player/recently-played?limit=30", bearerToken = token)
            if (code !in 200..299) error("Не удалось загрузить недавние треки ($code)")
            val items = JSONObject(text).optJSONArray("items") ?: JSONArray()
            val seen = HashSet<String>()
            buildList(items.length()) {
                for (i in 0 until items.length()) {
                    val t = parseTrack(items.optJSONObject(i)?.optJSONObject("track")) ?: continue
                    if (seen.add(t.id)) add(t)
                }
            }
        }
    }

    suspend fun searchTracks(token: String, query: String): Result<List<SpotifyTrackItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = query.trim()
            if (clean.isEmpty()) return@runCatching emptyList()
            val enc = URLEncoder.encode(clean, "UTF-8")
            val (code, text) = httpRequest("$API_BASE/search?q=$enc&type=track&limit=30", bearerToken = token)
            if (code !in 200..299) error("Ошибка поиска Spotify ($code)")
            val items = JSONObject(text).optJSONObject("tracks")?.optJSONArray("items") ?: JSONArray()
            buildList(items.length()) {
                for (i in 0 until items.length()) {
                    parseTrack(items.optJSONObject(i))?.let { add(it) }
                }
            }
        }
    }

    suspend fun setTrackSaved(token: String, trackId: String, save: Boolean): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("ids", JSONArray().put(trackId)).toString()
            val (code, _) = httpRequest(
                urlStr = "$API_BASE/me/tracks",
                method = if (save) "PUT" else "DELETE",
                bearerToken = token,
                body = body,
                contentType = "application/json; charset=utf-8"
            )
            code in 200..299
        }.getOrDefault(false)
    }

    suspend fun fetchDevices(token: String): List<ConnectDevice> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, text) = httpRequest("$API_BASE/me/player/devices", bearerToken = token)
            if (code !in 200..299) return@runCatching emptyList()
            val arr = JSONObject(text).optJSONArray("devices") ?: return@runCatching emptyList()
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val d = arr.optJSONObject(i) ?: continue
                    val id = d.optString("id")
                    if (id.isBlank()) continue
                    add(ConnectDevice(id = id, name = d.optString("name").ifBlank { "Устройство" }, isActive = d.optBoolean("is_active", false)))
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchPlaybackState(token: String): SpotifyConnectPlayback? = withContext(Dispatchers.IO) {
        runCatching {
            val (code, text) = httpRequest("$API_BASE/me/player", bearerToken = token)
            if (code == 204 || code !in 200..299 || text.isBlank()) return@runCatching SpotifyConnectPlayback()
            val obj = JSONObject(text)
            val dev = obj.optJSONObject("device")
            SpotifyConnectPlayback(
                track = parseTrack(obj.optJSONObject("item")),
                isPlaying = obj.optBoolean("is_playing", false),
                progressMs = obj.optLong("progress_ms", 0L).coerceAtLeast(0L),
                deviceName = dev?.optString("name")?.takeIf { it.isNotBlank() },
                deviceId = dev?.optString("id")?.takeIf { it.isNotBlank() }
            )
        }.getOrNull()
    }

    /**
     * Запускает воспроизведение через Spotify Connect. Возвращает HTTP-код (204 = успех, 404 = нет активного устройства, 403 = нужен Premium).
     */
    suspend fun startPlayback(
        token: String,
        uris: List<String>,
        offsetIndex: Int = 0,
        deviceId: String? = null
    ): Int = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                val arr = JSONArray()
                uris.take(60).forEach { arr.put(it) }
                put("uris", arr)
                if (offsetIndex in uris.indices) {
                    put("offset", JSONObject().put("position", offsetIndex.coerceAtMost(59)))
                }
            }
            val query = if (!deviceId.isNullOrBlank()) "?device_id=${URLEncoder.encode(deviceId, "UTF-8")}" else ""
            val (code, _) = httpRequest(
                urlStr = "$API_BASE/me/player/play$query",
                method = "PUT",
                bearerToken = token,
                body = payload.toString(),
                contentType = "application/json; charset=utf-8"
            )
            code
        }.getOrDefault(-1)
    }

    suspend fun simplePlayerCommand(token: String, endpoint: String, method: String): Int = withContext(Dispatchers.IO) {
        runCatching {
            val (code, _) = httpRequest("$API_BASE/me/player/$endpoint", method = method, bearerToken = token)
            code
        }.getOrDefault(-1)
    }
}

// ==================== Менеджер Spotify (сессия, авто-refresh, библиотека, Connect) ====================

object SpotifyManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(SpotifyAccountState())
    val state: StateFlow<SpotifyAccountState> = _state.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var accessToken: String? = null

    @Volatile
    private var refreshToken: String? = null

    @Volatile
    private var tokenExpiresAtMs: Long = 0L

    private var searchJob: Job? = null

    fun ensureInitialized(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (_state.value.isInitialized) return

        val clientId = SpotifyAuthStore.loadClientId(ctx)
        val (savedAccess, savedRefresh, expiresAt) = SpotifyAuthStore.loadTokens(ctx)
        val cachedAcc = SpotifyAuthStore.loadAccount(ctx)
        val activeSignedIn = SpotifyAuthStore.isActiveSignedIn(ctx)

        if ((!savedAccess.isNullOrBlank() || !savedRefresh.isNullOrBlank()) && activeSignedIn) {
            accessToken = savedAccess
            refreshToken = savedRefresh
            tokenExpiresAtMs = expiresAt
            _state.update {
                it.copy(
                    isInitialized = true,
                    isLoggedIn = true,
                    configuredClientId = clientId,
                    account = cachedAcc,
                    lastAccount = cachedAcc
                )
            }
            scope.launch {
                val freshToken = getValidToken(ctx)
                if (freshToken != null) {
                    SpotifyApi.fetchMe(freshToken).onSuccess { acc ->
                        SpotifyAuthStore.saveAccount(ctx, acc)
                        _state.update { it.copy(account = acc, lastAccount = acc, isLoggedIn = true, authError = null) }
                    }
                    refreshLibrary()
                    refreshPlaybackState()
                }
            }
        } else {
            _state.update {
                it.copy(
                    isInitialized = true,
                    isLoggedIn = false,
                    configuredClientId = clientId,
                    account = null,
                    lastAccount = cachedAcc
                )
            }
        }
    }

    fun startOAuthLogin(context: Context, clientIdInput: String): Boolean {
        val ctx = context.applicationContext
        appContext = ctx
        val clientId = clientIdInput.trim().ifBlank { SpotifyAuthStore.loadClientId(ctx) }
        if (clientId.length < 16) {
            _state.update { it.copy(authError = "Укажите корректный Client ID из Spotify Developer Dashboard") }
            return false
        }
        SpotifyAuthStore.saveClientId(ctx, clientId)
        val (verifier, challenge, stateToken) = SpotifyApi.generatePkcePair()
        SpotifyAuthStore.savePendingPkce(ctx, verifier, stateToken)
        _state.update {
            it.copy(
                configuredClientId = clientId,
                isLoadingAuth = true,
                authError = null
            )
        }
        val authUrl = SpotifyApi.buildAuthorizeUrl(clientId, challenge, stateToken)
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
            true
        }.getOrElse {
            _state.update { it.copy(isLoadingAuth = false, authError = "Не удалось открыть браузер для входа в Spotify") }
            false
        }
    }

    fun handleAuthCallback(context: Context, callbackUri: Uri) {
        val ctx = context.applicationContext
        appContext = ctx
        val error = callbackUri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            SpotifyAuthStore.clearPendingPkce(ctx)
            _state.update { it.copy(isLoadingAuth = false, authError = "Вход отменён: $error") }
            return
        }
        val code = callbackUri.getQueryParameter("code")
        val returnedState = callbackUri.getQueryParameter("state")
        val pending = SpotifyAuthStore.loadPendingPkce(ctx)
        if (code.isNullOrBlank() || pending == null || returnedState != pending.second) {
            SpotifyAuthStore.clearPendingPkce(ctx)
            _state.update { it.copy(isLoadingAuth = false, authError = "Ошибка проверки OAuth PKCE — попробуйте войти снова") }
            return
        }
        val clientId = SpotifyAuthStore.loadClientId(ctx)
        val verifier = pending.first
        SpotifyAuthStore.clearPendingPkce(ctx)

        _state.update { it.copy(isLoadingAuth = true, authError = null) }
        scope.launch {
            val tokenRes = SpotifyApi.exchangeCodeForTokens(clientId, code, verifier)
            tokenRes.onSuccess { tok ->
                val expiresAt = System.currentTimeMillis() + (tok.expiresInSec - 60L).coerceAtLeast(60L) * 1000L
                accessToken = tok.accessToken
                refreshToken = tok.refreshToken ?: refreshToken
                tokenExpiresAtMs = expiresAt
                SpotifyAuthStore.saveTokens(ctx, tok.accessToken, refreshToken, expiresAt)

                val meRes = SpotifyApi.fetchMe(tok.accessToken)
                meRes.onSuccess { acc ->
                    SpotifyAuthStore.saveAccount(ctx, acc)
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
                    refreshPlaybackState()
                    Toast.makeText(ctx, "Spotify подключён! Вкладка добавлена слева от «Моей волны»", Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    _state.update { it.copy(isLoadingAuth = false, authError = err.message ?: "Ошибка профиля Spotify") }
                }
            }.onFailure { err ->
                _state.update { it.copy(isLoadingAuth = false, authError = err.message ?: "Не удалось войти в Spotify") }
            }
        }
    }

    /**
     * Мягкий выход: скрывает вкладку Spotify, но ЗАПОМИНАЕТ последний аккаунт, токены и Client ID
     * для возврата в 1 нажатие.
     */
    fun logout(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val remembered = _state.value.account ?: _state.value.lastAccount ?: SpotifyAuthStore.loadAccount(ctx)
        SpotifyAuthStore.setActiveSignedIn(ctx, false)
        accessToken = null
        refreshToken = null
        tokenExpiresAtMs = 0L
        _state.value = SpotifyAccountState(
            isInitialized = true,
            isLoggedIn = false,
            configuredClientId = SpotifyAuthStore.loadClientId(ctx),
            lastAccount = remembered
        )
    }

    /**
     * Быстрый возврат в последний аккаунт Spotify в 1 нажатие (с автообновлением PKCE refresh_token).
     */
    fun reconnectLastAccount(
        context: Context,
        onSuccess: () -> Unit = {},
        onNeedInteractiveAuth: () -> Unit = {}
    ) {
        val ctx = context.applicationContext
        appContext = ctx
        val (savedAccess, savedRefresh, expiresAt) = SpotifyAuthStore.loadTokens(ctx)
        if (savedAccess.isNullOrBlank() && savedRefresh.isNullOrBlank()) {
            onNeedInteractiveAuth()
            return
        }
        accessToken = savedAccess
        refreshToken = savedRefresh
        tokenExpiresAtMs = expiresAt
        _state.update { it.copy(isLoadingAuth = true, authError = null) }
        scope.launch {
            val validToken = getValidToken(ctx)
            if (validToken.isNullOrBlank()) {
                _state.update { it.copy(isLoadingAuth = false) }
                onNeedInteractiveAuth()
                return@launch
            }
            SpotifyApi.fetchMe(validToken).onSuccess { acc ->
                SpotifyAuthStore.saveAccount(ctx, acc)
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
                refreshPlaybackState()
                onSuccess()
            }.onFailure {
                _state.update { it.copy(isLoadingAuth = false, authError = null) }
                onNeedInteractiveAuth()
            }
        }
    }

    /**
     * Полная смена аккаунта Spotify (сохраняет Client ID, забывает токены и профиль).
     */
    fun switchAccount(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        SpotifyAuthStore.clearSessionKeepingClientId(ctx)
        accessToken = null
        refreshToken = null
        tokenExpiresAtMs = 0L
        _state.value = SpotifyAccountState(
            isInitialized = true,
            isLoggedIn = false,
            configuredClientId = SpotifyAuthStore.loadClientId(ctx),
            lastAccount = null
        )
    }

    private suspend fun getValidToken(ctx: Context): String? {
        val cur = accessToken
        val now = System.currentTimeMillis()
        if (!cur.isNullOrBlank() && now < tokenExpiresAtMs) return cur

        val ref = refreshToken ?: return cur
        val clientId = SpotifyAuthStore.loadClientId(ctx)
        if (clientId.isBlank()) return cur
        val refreshed = SpotifyApi.refreshAccessToken(clientId, ref).getOrNull() ?: return cur
        val expiresAt = System.currentTimeMillis() + (refreshed.expiresInSec - 60L).coerceAtLeast(60L) * 1000L
        accessToken = refreshed.accessToken
        refreshToken = refreshed.refreshToken ?: ref
        tokenExpiresAtMs = expiresAt
        SpotifyAuthStore.saveTokens(ctx, refreshed.accessToken, refreshToken, expiresAt)
        return refreshed.accessToken
    }

    fun refreshLibrary() {
        val ctx = appContext ?: return
        if (_state.value.isLoadingLibrary) return
        _state.update { it.copy(isLoadingLibrary = true, libraryError = null) }
        scope.launch {
            val token = getValidToken(ctx) ?: run {
                _state.update { it.copy(isLoadingLibrary = false, libraryError = "Сессия Spotify истекла") }
                return@launch
            }
            val savedRes = SpotifyApi.fetchSavedTracks(token)
            val playlistsRes = SpotifyApi.fetchPlaylists(token)
            val recentRes = SpotifyApi.fetchRecentlyPlayed(token)

            val saved = savedRes.getOrNull() ?: _state.value.savedTracks
            val playlists = playlistsRes.getOrNull() ?: _state.value.playlists
            val recent = recentRes.getOrNull() ?: _state.value.recentTracks
            val err = savedRes.exceptionOrNull()?.message ?: playlistsRes.exceptionOrNull()?.message

            _state.update {
                it.copy(
                    savedTracks = saved,
                    savedTrackIds = saved.mapTo(HashSet()) { t -> t.id },
                    playlists = playlists,
                    recentTracks = recent,
                    isLoadingLibrary = false,
                    libraryError = if (saved.isEmpty() && playlists.isEmpty()) err else null
                )
            }
        }
    }

    fun refreshPlaybackState() {
        val ctx = appContext ?: return
        scope.launch {
            val token = getValidToken(ctx) ?: return@launch
            val pb = SpotifyApi.fetchPlaybackState(token) ?: return@launch
            _state.update { it.copy(connectPlayback = pb) }
        }
    }

    fun openPlaylist(playlist: SpotifyPlaylistSummary) {
        val ctx = appContext ?: return
        _state.update {
            it.copy(openedPlaylist = playlist, openedPlaylistTracks = emptyList(), isLoadingPlaylistTracks = true)
        }
        scope.launch {
            val token = getValidToken(ctx) ?: run {
                _state.update { it.copy(isLoadingPlaylistTracks = false) }
                return@launch
            }
            val tracks = SpotifyApi.fetchPlaylistTracks(token, playlist.id).getOrDefault(emptyList())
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
        val ctx = appContext ?: return
        searchJob = scope.launch {
            delay(360L)
            val token = getValidToken(ctx) ?: return@launch
            _state.update { it.copy(isSearching = true, searchError = null) }
            val res = SpotifyApi.searchTracks(token, clean)
            res.onSuccess { list ->
                _state.update { it.copy(searchResults = list, isSearching = false) }
            }.onFailure { err ->
                _state.update { it.copy(isSearching = false, searchError = err.message ?: "Ошибка поиска Spotify") }
            }
        }
    }

    fun submitSearchNow() {
        val clean = _state.value.searchQuery.trim()
        val ctx = appContext ?: return
        if (clean.isEmpty()) return
        searchJob?.cancel()
        searchJob = scope.launch {
            val token = getValidToken(ctx) ?: return@launch
            _state.update { it.copy(isSearching = true, searchError = null) }
            val res = SpotifyApi.searchTracks(token, clean)
            res.onSuccess { list ->
                _state.update { it.copy(searchResults = list, isSearching = false) }
            }.onFailure { err ->
                _state.update { it.copy(isSearching = false, searchError = err.message ?: "Ошибка поиска Spotify") }
            }
        }
    }

    fun toggleSaveTrack(track: SpotifyTrackItem): Boolean {
        val ctx = appContext ?: return false
        val willSave = track.id !in _state.value.savedTrackIds
        _state.update { st ->
            val nextIds = if (willSave) st.savedTrackIds + track.id else st.savedTrackIds - track.id
            val nextList = if (willSave) {
                if (st.savedTracks.any { it.id == track.id }) st.savedTracks else listOf(track) + st.savedTracks
            } else {
                st.savedTracks.filterNot { it.id == track.id }
            }
            st.copy(savedTrackIds = nextIds, savedTracks = nextList)
        }
        scope.launch {
            val token = getValidToken(ctx) ?: return@launch
            SpotifyApi.setTrackSaved(token, track.id, willSave)
        }
        return willSave
    }

    fun playTracksViaConnect(context: Context, tracks: List<SpotifyTrackItem>, startIndex: Int, onPauseLocal: () -> Unit) {
        val ctx = context.applicationContext
        val target = tracks.getOrNull(startIndex) ?: return
        onPauseLocal()

        scope.launch {
            val token = getValidToken(ctx) ?: return@launch
            val sliceStart = startIndex.coerceAtLeast(0)
            val sliceUris = tracks.subList(sliceStart, minOf(tracks.size, sliceStart + 50)).map { it.uri }

            var code = SpotifyApi.startPlayback(token, sliceUris, offsetIndex = 0, deviceId = _state.value.connectPlayback.deviceId)
            if (code == 404) {
                val devices = SpotifyApi.fetchDevices(token)
                val targetDev = devices.firstOrNull { it.isActive } ?: devices.firstOrNull()
                if (targetDev != null) {
                    code = SpotifyApi.startPlayback(token, sliceUris, offsetIndex = 0, deviceId = targetDev.id)
                }
            }

            when (code) {
                in 200..299 -> {
                    _state.update {
                        it.copy(
                            statusNotice = null,
                            connectPlayback = it.connectPlayback.copy(track = target, isPlaying = true, progressMs = 0L)
                        )
                    }
                    delay(450L)
                    refreshPlaybackState()
                }
                403 -> {
                    _state.update { it.copy(statusNotice = "Для управления Spotify Connect нужен Spotify Premium — открываем трек в приложении") }
                    openTrackInSpotifyApp(ctx, target)
                }
                else -> {
                    _state.update { it.copy(statusNotice = "Нет активного устройства Spotify Connect — открываем трек в Spotify") }
                    openTrackInSpotifyApp(ctx, target)
                }
            }
        }
    }

    private fun openTrackInSpotifyApp(ctx: Context, track: SpotifyTrackItem) {
        val opened = runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(track.uri)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!opened) {
            runCatching {
                val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com/track/${track.id}")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(webIntent)
            }
        }
    }

    fun toggleConnectPlayPause(onPauseLocal: () -> Unit) {
        val ctx = appContext ?: return
        val wasPlaying = _state.value.connectPlayback.isPlaying
        if (!wasPlaying) onPauseLocal()
        scope.launch {
            val token = getValidToken(ctx) ?: return@launch
            val endpoint = if (wasPlaying) "pause" else "play"
            val code = SpotifyApi.simplePlayerCommand(token, endpoint, "PUT")
            if (code in 200..299) {
                _state.update { it.copy(connectPlayback = it.connectPlayback.copy(isPlaying = !wasPlaying)) }
                delay(350L)
                refreshPlaybackState()
            }
        }
    }

    fun connectSkipNext() {
        val ctx = appContext ?: return
        scope.launch {
            val token = getValidToken(ctx) ?: return@launch
            if (SpotifyApi.simplePlayerCommand(token, "next", "POST") in 200..299) {
                delay(450L)
                refreshPlaybackState()
            }
        }
    }

    fun connectSkipPrevious() {
        val ctx = appContext ?: return
        scope.launch {
            val token = getValidToken(ctx) ?: return@launch
            if (SpotifyApi.simplePlayerCommand(token, "previous", "POST") in 200..299) {
                delay(450L)
                refreshPlaybackState()
            }
        }
    }
}

// ==================== Диалог входа в Spotify (OAuth 2.0 PKCE + Client ID) ====================

@Composable
fun SpotifyAuthDialog(
    state: SpotifyAccountState,
    onStartOAuth: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val spGreen = Color(0xFF1DB954)
    var clientIdInput by remember(state.configuredClientId) { mutableStateOf(state.configuredClientId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Key, null, tint = spGreen)
                Spacer(Modifier.width(8.dp))
                Text("Вход в Spotify")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Официальный вход через OAuth 2.0 PKCE. Укажите Client ID вашего приложения из Spotify Developer Dashboard (и добавьте Redirect URI ниже в настройках приложения).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Redirect URI",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = SpotifyApi.REDIRECT_URI,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = spGreen
                            )
                        }
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Spotify Redirect URI", SpotifyApi.REDIRECT_URI))
                                Toast.makeText(context, "Redirect URI скопирован", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Скопировать", modifier = Modifier.size(18.dp))
                        }
                    }
                }

                OutlinedTextField(
                    value = clientIdInput,
                    onValueChange = { clientIdInput = it },
                    label = { Text("Spotify Client ID") },
                    placeholder = { Text("32 символа из Developer Dashboard") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (!state.authError.isNullOrBlank()) {
                    Text(
                        text = state.authError,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onStartOAuth(clientIdInput) },
                enabled = !state.isLoadingAuth && clientIdInput.trim().length >= 16,
                colors = ButtonDefaults.buttonColors(containerColor = spGreen, contentColor = Color(0xFF07160C))
            ) {
                if (state.isLoadingAuth) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF07160C))
                } else {
                    Text("Войти через браузер", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}

// ==================== Вкладка «Spotify» (слева от «Моей волны») ====================

@Composable
fun SpotifyTabContent(
    state: SpotifyAccountState,
    onPauseLocalPlayback: () -> Unit,
    onPlayTracks: (List<SpotifyTrackItem>, Int) -> Unit,
    onToggleSaveTrack: (SpotifyTrackItem) -> Unit,
    onRefreshLibrary: () -> Unit,
    onRefreshPlayback: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onOpenPlaylist: (SpotifyPlaylistSummary) -> Unit,
    onClosePlaylist: () -> Unit,
    onConnectTogglePlayPause: () -> Unit,
    onConnectNext: () -> Unit,
    onConnectPrev: () -> Unit
) {
    val context = LocalContext.current
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val surface = MaterialTheme.colorScheme.surface
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val spGreen = Color(0xFF1DB954)

    var selectedSection by remember { mutableIntStateOf(0) } // 0 = Любимые, 1 = Плейлисты, 2 = Недавние

    // Лёгкая синхронизация состояния Spotify Connect пока открыта вкладка Spotify
    LaunchedEffect(state.isLoggedIn) {
        if (!state.isLoggedIn) return@LaunchedEffect
        while (isActive) {
            onRefreshPlayback()
            delay(5_000L)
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
                        text = "${openedPlaylist.trackCount} треков • Spotify",
                        style = MaterialTheme.typography.labelSmall,
                        color = muted
                    )
                }
                if (state.openedPlaylistTracks.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = {
                            onPauseLocalPlayback()
                            onPlayTracks(state.openedPlaylistTracks, 0)
                        },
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
                    CircularProgressIndicator(color = spGreen)
                }
            } else if (state.openedPlaylistTracks.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("В плейлисте нет треков", color = muted)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 20.dp)
                ) {
                    itemsIndexed(state.openedPlaylistTracks, key = { idx, t -> "${t.id}_$idx" }) { idx, track ->
                        SpotifyTrackRow(
                            track = track,
                            isCurrent = state.connectPlayback.track?.id == track.id,
                            isPlaying = state.connectPlayback.isPlaying && state.connectPlayback.track?.id == track.id,
                            isSaved = track.id in state.savedTrackIds,
                            accent = spGreen,
                            onClick = { onPlayTracks(state.openedPlaylistTracks, idx) },
                            onToggleSave = { onToggleSaveTrack(track) }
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
        // Строка поиска по Spotify
        item(key = "sp_search") {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Поиск треков в Spotify...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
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

        // Карточка активного воспроизведения Spotify Connect (если запущен трек)
        val pb = state.connectPlayback
        if (pb.track != null) {
            item(key = "sp_connect_bar") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = surface,
                    border = BorderStroke(1.dp, spGreen.copy(alpha = 0.48f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    listOf(spGreen.copy(alpha = 0.20f), surfaceVariant.copy(alpha = 0.35f))
                                )
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Speaker, null, tint = spGreen, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "Spotify Connect • ${pb.deviceName ?: "Активное устройство"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = spGreen,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.MusicNote, null, tint = muted, modifier = Modifier.size(20.dp))
                                if (pb.track.coverUri != null) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(pb.track.coverUri)
                                            .size(160)
                                            .allowHardware(true)
                                            .crossfade(false)
                                            .build(),
                                        contentDescription = pb.track.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pb.track.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = pb.track.artist,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = onConnectPrev, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Назад")
                            }
                            IconButton(
                                onClick = onConnectTogglePlayPause,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(spGreen)
                            ) {
                                Icon(
                                    imageVector = if (pb.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = "Пауза / Старт",
                                    tint = Color(0xFF07160C)
                                )
                            }
                            IconButton(onClick = onConnectNext, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.SkipNext, contentDescription = "Вперёд")
                            }
                        }
                    }
                }
            }
        }

        if (!state.statusNotice.isNullOrBlank()) {
            item(key = "sp_notice") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = state.statusNotice,
                        style = MaterialTheme.typography.labelSmall,
                        color = onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // Результаты поиска
        if (state.searchQuery.isNotBlank()) {
            if (state.isSearching) {
                item(key = "sp_search_loading") {
                    Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = spGreen)
                    }
                }
            } else if (!state.searchError.isNullOrBlank()) {
                item(key = "sp_search_err") {
                    Text(state.searchError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            } else if (state.searchResults.isEmpty()) {
                item(key = "sp_search_empty") {
                    Text("Ничего не найдено по запросу «${state.searchQuery}»", color = muted, style = MaterialTheme.typography.bodySmall)
                }
            } else {
                itemsIndexed(state.searchResults, key = { idx, t -> "sps_${t.id}_$idx" }) { idx, track ->
                    SpotifyTrackRow(
                        track = track,
                        isCurrent = pb.track?.id == track.id,
                        isPlaying = pb.isPlaying && pb.track?.id == track.id,
                        isSaved = track.id in state.savedTrackIds,
                        accent = spGreen,
                        onClick = { onPlayTracks(state.searchResults, idx) },
                        onToggleSave = { onToggleSaveTrack(track) }
                    )
                }
            }
            return@LazyColumn
        }

        // Чипы разделов: Любимые / Плейлисты / Недавние
        item(key = "sp_chips") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val labels = listOf(
                    if (state.savedTracks.isNotEmpty()) "Любимые (${state.savedTracks.size})" else "Любимые",
                    if (state.playlists.isNotEmpty()) "Плейлисты (${state.playlists.size})" else "Плейлисты",
                    "Недавние"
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
            item(key = "sp_lib_err") {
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
                if (state.isLoadingLibrary && state.savedTracks.isEmpty()) {
                    item(key = "sp_saved_loading") {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = spGreen)
                        }
                    }
                } else if (state.savedTracks.isEmpty()) {
                    item(key = "sp_saved_empty") {
                        Text("В «Любимых треках» Spotify пока пусто.", style = MaterialTheme.typography.bodySmall, color = muted)
                    }
                } else {
                    itemsIndexed(state.savedTracks, key = { idx, t -> "spl_${t.id}_$idx" }) { idx, track ->
                        SpotifyTrackRow(
                            track = track,
                            isCurrent = pb.track?.id == track.id,
                            isPlaying = pb.isPlaying && pb.track?.id == track.id,
                            isSaved = track.id in state.savedTrackIds,
                            accent = spGreen,
                            onClick = { onPlayTracks(state.savedTracks, idx) },
                            onToggleSave = { onToggleSaveTrack(track) }
                        )
                    }
                }
            }
            1 -> {
                if (state.isLoadingLibrary && state.playlists.isEmpty()) {
                    item(key = "sp_pl_loading") {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = spGreen)
                        }
                    }
                } else if (state.playlists.isEmpty()) {
                    item(key = "sp_pl_empty") {
                        Text("Плейлисты Spotify не найдены.", style = MaterialTheme.typography.bodySmall, color = muted)
                    }
                } else {
                    itemsIndexed(state.playlists, key = { _, p -> "sppl_${p.id}" }) { _, pl ->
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
                if (state.recentTracks.isEmpty()) {
                    item(key = "sp_rec_empty") {
                        Text("Недавно прослушанных треков пока нет.", style = MaterialTheme.typography.bodySmall, color = muted)
                    }
                } else {
                    itemsIndexed(state.recentTracks, key = { idx, t -> "spr_${t.id}_$idx" }) { idx, track ->
                        SpotifyTrackRow(
                            track = track,
                            isCurrent = pb.track?.id == track.id,
                            isPlaying = pb.isPlaying && pb.track?.id == track.id,
                            isSaved = track.id in state.savedTrackIds,
                            accent = spGreen,
                            onClick = { onPlayTracks(state.recentTracks, idx) },
                            onToggleSave = { onToggleSaveTrack(track) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpotifyTrackRow(
    track: SpotifyTrackItem,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isSaved: Boolean,
    accent: Color,
    onClick: () -> Unit,
    onToggleSave: () -> Unit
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
            if (track.coverUri != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(track.coverUri)
                        .size(160)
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
        IconButton(onClick = onToggleSave, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = if (isSaved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = "Любимое",
                tint = if (isSaved) accent else muted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
