package com.myplayer.app

import com.myplayer.app.shared.R
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

enum class LeaderboardGame(
    val id: String,
    val title: String,
    val shortTitle: String,
    val unit: String,
    val isCommunity: Boolean
) {
    SNAKE("SNAKE", "Змейка", "Змейка", "очк.", false),
    TETRIS("TETRIS", "Тетрис", "Тетрис", "очк.", false),
    DINO("DINO", "Динозаврик", "Дино", "очк.", false),
    ZOMBIE("ZOMBIE", "Зомби-шутер", "Зомби", "очк.", false),
    BAKA_SEKAI("BAKA_SEKAI", "Baka Sekai", "Sekai", "очк.", false),
    BEAT_FLIGHT("BEAT_FLIGHT", "На волне", "На волне", "очк.", true),
    SKY_RELAY("SKY_RELAY", "Ввысь", "Ввысь", "м", true),
    PINBALL("PINBALL", "Пинбол", "Пинбол", "очк.", true),
    SEAL_SUMO("SEAL_SUMO", "Тюлень-сумо", "Тюлень", "побед", true);

    companion object {
        fun fromId(id: String): LeaderboardGame? = entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
    }
}

data class LeaderboardEntry(
    val rank: Int,
    val userId: Int,
    val username: String,
    val score: Int,
    val meta: String,
    val updatedAt: Long,
    val isMe: Boolean
)

data class LeaderboardPage(
    val game: LeaderboardGame,
    val totalPlayers: Int,
    val entries: List<LeaderboardEntry>,
    val myEntry: LeaderboardEntry?
)

data class LeaderboardAuthState(
    val isLoggedIn: Boolean = false,
    val userId: Int = 0,
    val username: String = "",
    val token: String = "",
    val renameCooldownSec: Int = 0,
    val activeSessionsCount: Int = 1
)

data class AccountSessionInfo(
    val id: Int,
    val deviceName: String,
    val createdAt: Long,
    val lastUsedAt: Long,
    val isCurrent: Boolean
)

data class UsernameCheckResult(
    val available: Boolean,
    val reason: String,
    val retryAfterSec: Int = 0
)

data class RawHttpResponse(
    val statusCode: Int,
    val json: JSONObject?
)

/**
 * Минимальный HTTP/1.1 JSON-клиент поверх java.net.Socket.
 * Не зависит от политики cleartext HTTP Android 9+ и не требует сторонних библиотек.
 */
object RawSocketHttp {
    fun request(
        serverAddress: String,
        method: String,
        path: String,
        token: String = "",
        bodyJson: JSONObject? = null
    ): RawHttpResponse {
        val (host, port) = OnlineServerConfig.parseHostPort(serverAddress)
        val bodyBytes = bodyJson?.toString()?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
        val sock = Socket()
        try {
            sock.tcpNoDelay = true
            sock.connect(InetSocketAddress(host, port), 7000)
            sock.soTimeout = 10_000

            val req = buildString {
                append("$method $path HTTP/1.1\r\n")
                append("Host: $host:$port\r\n")
                append("User-Agent: BakaBackerAndroid/2.6\r\n")
                append("Accept: application/json\r\n")
                if (token.isNotBlank()) {
                    append("Authorization: Bearer $token\r\n")
                }
                if (bodyJson != null) {
                    append("Content-Type: application/json; charset=utf-8\r\n")
                    append("Content-Length: ${bodyBytes.size}\r\n")
                }
                append("Connection: close\r\n\r\n")
            }

            val out = sock.getOutputStream()
            out.write(req.toByteArray(Charsets.US_ASCII))
            if (bodyBytes.isNotEmpty()) {
                out.write(bodyBytes)
            }
            out.flush()

            val input = BufferedInputStream(sock.getInputStream(), 16384)
            val headerBuf = ByteArrayOutputStream()
            var state = 0
            while (headerBuf.size() < 16384) {
                val b = input.read()
                if (b == -1) throw EOFException("Сервер закрыл соединение")
                headerBuf.write(b)
                state = when (state) {
                    0 -> if (b == '\r'.code) 1 else 0
                    1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                    2 -> if (b == '\r'.code) 3 else 0
                    3 -> if (b == '\n'.code) 4 else if (b == '\r'.code) 1 else 0
                    else -> 0
                }
                if (state == 4) break
            }

            val headerText = headerBuf.toString("ISO-8859-1")
            val headerLines = headerText.split("\r\n")
            val statusLine = headerLines.firstOrNull().orEmpty()
            val statusCode = statusLine.split(" ").getOrNull(1)?.toIntOrNull() ?: 0

            var contentLength = -1
            for (line in headerLines.drop(1)) {
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val k = line.substring(0, colon).trim().lowercase()
                    val v = line.substring(colon + 1).trim()
                    if (k == "content-length") {
                        contentLength = v.toIntOrNull() ?: -1
                    }
                }
            }

            val respBody = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            if (contentLength >= 0) {
                var remaining = contentLength
                while (remaining > 0) {
                    val read = input.read(buf, 0, minOf(buf.size, remaining))
                    if (read < 0) break
                    respBody.write(buf, 0, read)
                    remaining -= read
                }
            } else {
                while (true) {
                    val read = input.read(buf)
                    if (read < 0) break
                    respBody.write(buf, 0, read)
                    if (respBody.size() > 512 * 1024) break
                }
            }

            val text = String(respBody.toByteArray(), Charsets.UTF_8).trim()
            val parsed = if (text.startsWith("{")) runCatching { JSONObject(text) }.getOrNull() else null
            return RawHttpResponse(statusCode, parsed)
        } finally {
            runCatching { sock.close() }
        }
    }
}

object GlobalLeaderboardManager {
    private const val PREFS_AUTH = "baka_leaderboard_auth_prefs"
    private const val KEY_USER_ID = "lb_user_id"
    private const val KEY_USERNAME = "lb_username"
    private const val KEY_TOKEN = "lb_token"
    private const val SCORE_HMAC_PEPPER = "BakaBacker#2026!ScoreGuard_v3"

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newCachedThreadPool()
    private val lastSubmittedByGame = ConcurrentHashMap<String, Int>()
    @Volatile private var loaded = false

    var authState by mutableStateOf(LeaderboardAuthState())
        private set

    fun currentDeviceName(): String {
        val brand = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        val combined = if (model.startsWith(brand, ignoreCase = true)) model else "$brand $model"
        return combined.trim().take(34).ifEmpty { "Android" }
    }

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val prefs = context.applicationContext.getSharedPreferences(PREFS_AUTH, Context.MODE_PRIVATE)
        val token = prefs.getString(KEY_TOKEN, "").orEmpty().trim()
        val username = prefs.getString(KEY_USERNAME, "").orEmpty().trim()
        val userId = prefs.getInt(KEY_USER_ID, 0)
        if (token.isNotEmpty() && username.isNotEmpty()) {
            authState = LeaderboardAuthState(
                isLoggedIn = true,
                userId = userId,
                username = username,
                token = token
            )
        }
    }

    private fun persistAuth(
        context: Context,
        userId: Int,
        username: String,
        token: String,
        renameCooldownSec: Int = 0,
        activeSessionsCount: Int = 1
    ) {
        val appCtx = context.applicationContext
        appCtx.getSharedPreferences(PREFS_AUTH, Context.MODE_PRIVATE).edit()
            .putInt(KEY_USER_ID, userId)
            .putString(KEY_USERNAME, username)
            .putString(KEY_TOKEN, token)
            .apply()
        OnlineServerConfig.savePlayerName(appCtx, username)
        lastSubmittedByGame.clear()
        authState = LeaderboardAuthState(
            isLoggedIn = token.isNotBlank() && username.isNotBlank(),
            userId = userId,
            username = username,
            token = token,
            renameCooldownSec = renameCooldownSec,
            activeSessionsCount = activeSessionsCount
        )
    }

    private fun clearLocalAuth(context: Context) {
        val appCtx = context.applicationContext
        appCtx.getSharedPreferences(PREFS_AUTH, Context.MODE_PRIVATE).edit().clear().apply()
        lastSubmittedByGame.clear()
        authState = LeaderboardAuthState()
        AccountCloudSyncManager.onAccountLoggedOut(appCtx)
    }

    /**
     * Проверяет актуальность сессии на сервере (подтягивает актуальный ник, кулдаун смены ника и
     * разлогинивает, если сессия была завершена с другого устройства).
     */
    fun verifySession(context: Context, onDone: ((Boolean) -> Unit)? = null) {
        ensureLoaded(context)
        val cur = authState
        if (!cur.isLoggedIn) {
            onDone?.invoke(false)
            return
        }
        val appCtx = context.applicationContext
        val addr = OnlineServerConfig.getServerAddress(appCtx)
        executor.execute {
            try {
                val resp = RawSocketHttp.request(
                    serverAddress = addr,
                    method = "GET",
                    path = "/api/auth/me",
                    token = cur.token
                )
                val obj = resp.json
                if (resp.statusCode == 200 && obj != null && obj.optBoolean("ok")) {
                    val uid = obj.optInt("userId", cur.userId)
                    val uname = obj.optString("username", cur.username)
                    val cooldown = obj.optInt("renameCooldownSec", 0)
                    val sessCount = obj.optInt("activeSessions", 1)
                    mainHandler.post {
                        persistAuth(appCtx, uid, uname, cur.token, cooldown, sessCount)
                        AccountCloudSyncManager.syncNow(appCtx, forcePullFirst = true)
                        onDone?.invoke(true)
                    }
                } else if (resp.statusCode == 401) {
                    mainHandler.post {
                        clearLocalAuth(appCtx)
                        onDone?.invoke(false)
                    }
                } else {
                    mainHandler.post { onDone?.invoke(true) }
                }
            } catch (_: Exception) {
                mainHandler.post { onDone?.invoke(true) }
            }
        }
    }

    fun logout(context: Context, onDone: (() -> Unit)? = null) {
        ensureLoaded(context)
        val prevToken = authState.token
        val appCtx = context.applicationContext
        val addr = OnlineServerConfig.getServerAddress(appCtx)
        clearLocalAuth(appCtx)
        if (prevToken.isNotBlank()) {
            executor.execute {
                runCatching {
                    RawSocketHttp.request(
                        serverAddress = addr,
                        method = "POST",
                        path = "/api/auth/logout",
                        token = prevToken,
                        bodyJson = JSONObject()
                    )
                }
                mainHandler.post { onDone?.invoke() }
            }
        } else {
            onDone?.invoke()
        }
    }

    fun logoutAllDevices(
        context: Context,
        keepCurrent: Boolean = true,
        onResult: (ok: Boolean, revokedCount: Int, errorMsg: String?) -> Unit
    ) {
        ensureLoaded(context)
        val cur = authState
        if (!cur.isLoggedIn) {
            onResult(false, 0, "Вы не авторизованы")
            return
        }
        val appCtx = context.applicationContext
        val addr = OnlineServerConfig.getServerAddress(appCtx)
        executor.execute {
            try {
                val resp = RawSocketHttp.request(
                    serverAddress = addr,
                    method = "POST",
                    path = "/api/auth/logout_all",
                    token = cur.token,
                    bodyJson = JSONObject().put("keepCurrent", keepCurrent)
                )
                val obj = resp.json
                if (resp.statusCode == 200 && obj != null && obj.optBoolean("ok")) {
                    val revoked = obj.optInt("revoked", 0)
                    mainHandler.post {
                        if (!keepCurrent) clearLocalAuth(appCtx)
                        else authState = authState.copy(activeSessionsCount = 1)
                        onResult(true, revoked, null)
                    }
                } else {
                    val err = localizedError(obj?.optString("error"), obj?.optInt("retryAfterSec", 0) ?: 0)
                    mainHandler.post { onResult(false, 0, err) }
                }
            } catch (e: Exception) {
                mainHandler.post { onResult(false, 0, friendlyException(e)) }
            }
        }
    }

    fun fetchSessions(
        context: Context,
        onResult: (List<AccountSessionInfo>?, String?) -> Unit
    ) {
        ensureLoaded(context)
        val cur = authState
        if (!cur.isLoggedIn) {
            onResult(null, "Войдите в аккаунт")
            return
        }
        val appCtx = context.applicationContext
        val addr = OnlineServerConfig.getServerAddress(appCtx)
        executor.execute {
            try {
                val resp = RawSocketHttp.request(
                    serverAddress = addr,
                    method = "GET",
                    path = "/api/auth/sessions",
                    token = cur.token
                )
                val obj = resp.json
                if (resp.statusCode == 200 && obj != null && obj.optBoolean("ok")) {
                    val arr = obj.optJSONArray("sessions")
                    val list = buildList {
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val item = arr.optJSONObject(i) ?: continue
                                add(
                                    AccountSessionInfo(
                                        id = item.optInt("id"),
                                        deviceName = item.optString("deviceName", "Android"),
                                        createdAt = item.optLong("createdAt"),
                                        lastUsedAt = item.optLong("lastUsedAt"),
                                        isCurrent = item.optBoolean("isCurrent", false)
                                    )
                                )
                            }
                        }
                    }
                    mainHandler.post {
                        authState = authState.copy(activeSessionsCount = list.size.coerceAtLeast(1))
                        onResult(list, null)
                    }
                } else if (resp.statusCode == 401) {
                    mainHandler.post {
                        clearLocalAuth(appCtx)
                        onResult(null, localizedError("invalid_token"))
                    }
                } else {
                    val err = localizedError(obj?.optString("error") ?: if (resp.statusCode == 404) "not_found" else null)
                    mainHandler.post { onResult(null, err) }
                }
            } catch (e: Exception) {
                mainHandler.post { onResult(null, friendlyException(e)) }
            }
        }
    }

    fun revokeSession(
        context: Context,
        sessionId: Int,
        onResult: (Boolean, String?) -> Unit
    ) {
        ensureLoaded(context)
        val cur = authState
        if (!cur.isLoggedIn) {
            onResult(false, "Вы не авторизованы")
            return
        }
        val appCtx = context.applicationContext
        val addr = OnlineServerConfig.getServerAddress(appCtx)
        executor.execute {
            try {
                val resp = RawSocketHttp.request(
                    serverAddress = addr,
                    method = "POST",
                    path = "/api/auth/revoke_session",
                    token = cur.token,
                    bodyJson = JSONObject().put("sessionId", sessionId)
                )
                val obj = resp.json
                val ok = resp.statusCode == 200 && obj != null && obj.optBoolean("ok")
                mainHandler.post {
                    onResult(ok, if (ok) null else localizedError(obj?.optString("error")))
                }
            } catch (e: Exception) {
                mainHandler.post { onResult(false, friendlyException(e)) }
            }
        }
    }

    fun checkUsernameAvailability(
        context: Context,
        username: String,
        onResult: (UsernameCheckResult?) -> Unit
    ) {
        ensureLoaded(context)
        val appCtx = context.applicationContext
        val addr = OnlineServerConfig.getServerAddress(appCtx)
        val token = authState.token
        executor.execute {
            try {
                val enc = URLEncoder.encode(username.trim(), "UTF-8")
                val resp = RawSocketHttp.request(
                    serverAddress = addr,
                    method = "GET",
                    path = "/api/auth/check_username?username=$enc",
                    token = token
                )
                val obj = resp.json
                if (resp.statusCode == 200 && obj != null && obj.optBoolean("ok")) {
                    val res = UsernameCheckResult(
                        available = obj.optBoolean("available", false),
                        reason = obj.optString("reason", "ok"),
                        retryAfterSec = obj.optInt("retryAfterSec", 0)
                    )
                    mainHandler.post { onResult(res) }
                } else {
                    mainHandler.post { onResult(null) }
                }
            } catch (_: Exception) {
                mainHandler.post { onResult(null) }
            }
        }
    }

    fun localizedError(code: String?, retryAfterSec: Int = 0): String {
        return when (code) {
            "invalid_username" -> "Ник должен содержать от 2 до 20 видимых символов"
            "weak_password" -> "Пароль должен содержать минимум 6 символов"
            "invalid_password" -> "Некорректный пароль (от 6 символов)"
            "username_taken" -> "Этот ник (или очень похожий) уже занят на сервере"
            "username_reserved" -> "Этот ник занят зарегистрированным аккаунтом"
            "invalid_credentials" -> "Неверный ник или пароль"
            "invalid_recovery_code" -> "Неверный ник или резервный код восстановления"
            "invalid_token" -> "Сессия завершена — войдите заново"
            "account_locked" -> {
                val mins = ((retryAfterSec + 59) / 60).coerceAtLeast(1)
                "Слишком много неудачных попыток. Повторите через ~$mins мин."
            }
            "rename_cooldown" -> {
                val hrs = ((retryAfterSec + 3599) / 3600).coerceAtLeast(1)
                "Менять ник можно раз в 24 часа (осталось ~$hrs ч.)"
            }
            "rate_limited" -> "Слишком много запросов, подождите минуту"
            "unknown_game" -> "Неизвестная игра"
            "invalid_score" -> "Некорректный счёт"
            "invalid_signature" -> "Ошибка проверки целостности рекорда"
            "not_found" -> "Обновите сервер BakaBacker до v3"
            else -> code?.takeIf { it.isNotBlank() } ?: "Ошибка сети"
        }
    }

    private fun friendlyException(e: Exception): String {
        return when (e) {
            is java.net.SocketTimeoutException -> "Сервер не отвечает"
            is java.net.ConnectException -> "Не удалось подключиться к серверу"
            is java.net.UnknownHostException -> "Неверный адрес сервера"
            is IOException -> e.message?.takeIf { it.isNotBlank() } ?: "Ошибка соединения"
            else -> "Не удалось связаться с сервером"
        }
    }

    private fun computeScoreSignature(userId: Int, gameId: String, score: Int, tsSec: Long): String {
        return runCatching {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(SCORE_HMAC_PEPPER.toByteArray(Charsets.UTF_8), "HmacSHA256"))
            val raw = mac.doFinal("$userId:$gameId:$score:$tsSec".toByteArray(Charsets.UTF_8))
            raw.joinToString("") { "%02x".format(it) }
        }.getOrDefault("")
    }

    /**
     * Собирает локальные рекорды из всех 9 рейтинговых игр для синхронизации при входе/регистрации.
     */
    fun collectLocalBestScores(context: Context): Map<String, Int> {
        val appCtx = context.applicationContext
        val result = LinkedHashMap<String, Int>()

        runCatching {
            val p = appCtx.getSharedPreferences("baka_backer_snake_prefs", Context.MODE_PRIVATE)
            val best = maxOf(
                p.getInt("snake_best_classic", 0),
                p.getInt("snake_best_wrap", 0),
                p.getInt("snake_best_turbo", 0)
            )
            if (best > 0) result[LeaderboardGame.SNAKE.id] = best
        }
        runCatching {
            val p = appCtx.getSharedPreferences("baka_backer_tetris_prefs", Context.MODE_PRIVATE)
            val best = p.getInt("tetris_high_score", 0)
            if (best > 0) result[LeaderboardGame.TETRIS.id] = best
        }
        runCatching {
            val p = appCtx.getSharedPreferences("baka_backer_dino_prefs", Context.MODE_PRIVATE)
            val best = maxOf(
                p.getInt("dino_high_score", 0),
                p.getInt("dino_high_score_turbo", 0)
            )
            if (best > 0) result[LeaderboardGame.DINO.id] = best
        }
        runCatching {
            val p = appCtx.getSharedPreferences("baka_backer_zombie_shooter_prefs", Context.MODE_PRIVATE)
            val best = p.getInt("zombie_best_score", 0)
            if (best > 0) result[LeaderboardGame.ZOMBIE.id] = best
        }
        runCatching {
            val p = appCtx.getSharedPreferences("baka_backer_sekai_prefs", Context.MODE_PRIVATE)
            var best = 0
            for ((k, v) in p.all) {
                if (k.startsWith("rec_") && k.endsWith("_score") && v is Int && v > best) {
                    best = v
                }
            }
            if (best > 0) result[LeaderboardGame.BAKA_SEKAI.id] = best
        }
        runCatching {
            val p = appCtx.getSharedPreferences("baka_comm_beatflight_prefs", Context.MODE_PRIVATE)
            val best = p.getInt("best", 0)
            if (best > 0) result[LeaderboardGame.BEAT_FLIGHT.id] = best
        }
        runCatching {
            val p = appCtx.getSharedPreferences("baka_comm_skyrelay_prefs", Context.MODE_PRIVATE)
            val best = p.getInt("best", 0)
            if (best > 0) result[LeaderboardGame.SKY_RELAY.id] = best
        }
        runCatching {
            val p = appCtx.getSharedPreferences("baka_comm_pinball_prefs", Context.MODE_PRIVATE)
            val best = p.getInt("best", 0)
            if (best > 0) result[LeaderboardGame.PINBALL.id] = best
        }
        runCatching {
            val p = appCtx.getSharedPreferences("baka_comm_seal_sumo_prefs", Context.MODE_PRIVATE)
            val best = p.getInt("best", 0)
            if (best > 0) result[LeaderboardGame.SEAL_SUMO.id] = best
        }
        return result
    }

    fun register(
        context: Context,
        username: String,
        password: String,
        onResult: (ok: Boolean, recoveryCode: String?, errorMsg: String?) -> Unit
    ) {
        val appCtx = context.applicationContext
        val addr = OnlineServerConfig.getServerAddress(appCtx)
        executor.execute {
            try {
                val resp = RawSocketHttp.request(
                    serverAddress = addr,
                    method = "POST",
                    path = "/api/auth/register",
                    bodyJson = JSONObject()
                        .put("username", username.trim())
                        .put("password", password.trim())
                        .put("deviceName", currentDeviceName())
                )
                val obj = resp.json
                if (resp.statusCode == 200 && obj != null && obj.optBoolean("ok")) {
                    val uid = obj.optInt("userId")
                    val uname = obj.optString("username", username.trim())
                    val tok = obj.optString("token")
                    val recCode = obj.optString("recoveryCode").takeIf { it.isNotBlank() }
                    mainHandler.post {
                        persistAuth(appCtx, uid, uname, tok)
                        syncLocalScores(appCtx)
                        AccountCloudSyncManager.syncNow(appCtx, forcePullFirst = true)
                        onResult(true, recCode, null)
                    }
                } else {
                    val err = localizedError(
                        obj?.optString("error") ?: if (resp.statusCode == 404) "not_found" else null,
                        obj?.optInt("retryAfterSec", 0) ?: 0
                    )
                    mainHandler.post { onResult(false, null, err) }
                }
            } catch (e: Exception) {
                mainHandler.post { onResult(false, null, friendlyException(e)) }
            }
        }
    }

    fun login(
        context: Context,
        username: String,
        password: String,
        onResult: (ok: Boolean, errorMsg: String?) -> Unit
    ) {
        val appCtx = context.applicationContext
        val addr = OnlineServerConfig.getServerAddress(appCtx)
        executor.execute {
            try {
                val resp = RawSocketHttp.request(
                    serverAddress = addr,
                    method = "POST",
                    path = "/api/auth/login",
                    bodyJson = JSONObject()
                        .put("username", username.trim())
                        .put("password", password.trim())
                        .put("deviceName", currentDeviceName())
                )
                val obj = resp.json
                if (resp.statusCode == 200 && obj != null && obj.optBoolean("ok")) {
                    val uid = obj.optInt("userId")
                    val uname = obj.optString("username", username.trim())
                    val tok = obj.optString("token")
                    mainHandler.post {
                        persistAuth(appCtx, uid, uname, tok)
                        syncLocalScores(appCtx)
                        AccountCloudSyncManager.syncNow(appCtx, forcePullFirst = true)
                        onResult(true, null)
                    }
                } else {
                    val err = localizedError(
                        obj?.optString("error") ?: if (resp.statusCode == 404) "not_found" else null,
                        obj?.optInt("retryAfterSec", 0) ?: 0
                    )
                    mainHandler.post { onResult(false, err) }
                }
            } catch (e: Exception) {
                mainHandler.post { onResult(false, friendlyException(e)) }
            }
        }
    }

    fun recoverPassword(
        context: Context,
        username: String,
        recoveryCode: String,
        newPassword: String,
        onResult: (ok: Boolean, nextRecoveryCode: String?, errorMsg: String?) -> Unit
    ) {
        val appCtx = context.applicationContext
        val addr = OnlineServerConfig.getServerAddress(appCtx)
        executor.execute {
            try {
                val resp = RawSocketHttp.request(
                    serverAddress = addr,
                    method = "POST",
                    path = "/api/auth/recover",
                    bodyJson = JSONObject()
                        .put("username", username.trim())
                        .put("recoveryCode", recoveryCode.trim())
                        .put("newPassword", newPassword.trim())
                        .put("deviceName", currentDeviceName())
                )
                val obj = resp.json
                if (resp.statusCode == 200 && obj != null && obj.optBoolean("ok")) {
                    val uid = obj.optInt("userId")
                    val uname = obj.optString("username", username.trim())
                    val tok = obj.optString("token")
                    val nextCode = obj.optString("recoveryCode").takeIf { it.isNotBlank() }
                    mainHandler.post {
                        persistAuth(appCtx, uid, uname, tok)
                        syncLocalScores(appCtx)
                        AccountCloudSyncManager.syncNow(appCtx, forcePullFirst = true)
                        onResult(true, nextCode, null)
                    }
                } else {
                    val err = localizedError(
                        obj?.optString("error") ?: if (resp.statusCode == 404) "not_found" else null,
                        obj?.optInt("retryAfterSec", 0) ?: 0
                    )
                    mainHandler.post { onResult(false, null, err) }
                }
            } catch (e: Exception) {
                mainHandler.post { onResult(false, null, friendlyException(e)) }
            }
        }
    }

    fun regenerateRecoveryCode(
        context: Context,
        currentPassword: String,
        onResult: (ok: Boolean, newCode: String?, errorMsg: String?) -> Unit
    ) {
        ensureLoaded(context)
        val cur = authState
        if (!cur.isLoggedIn) {
            onResult(false, null, "Сначала войдите в аккаунт")
            return
        }
        val appCtx = context.applicationContext
        val addr = OnlineServerConfig.getServerAddress(appCtx)
        executor.execute {
            try {
                val resp = RawSocketHttp.request(
                    serverAddress = addr,
                    method = "POST",
                    path = "/api/auth/regenerate_recovery",
                    token = cur.token,
                    bodyJson = JSONObject().put("currentPassword", currentPassword.trim())
                )
                val obj = resp.json
                if (resp.statusCode == 200 && obj != null && obj.optBoolean("ok")) {
                    val code = obj.optString("recoveryCode").takeIf { it.isNotBlank() }
                    mainHandler.post { onResult(true, code, null) }
                } else {
                    val err = localizedError(obj?.optString("error"))
                    mainHandler.post { onResult(false, null, err) }
                }
            } catch (e: Exception) {
                mainHandler.post { onResult(false, null, friendlyException(e)) }
            }
        }
    }

    fun rename(
        context: Context,
        newUsername: String,
        onResult: (ok: Boolean, errorMsg: String?) -> Unit
    ) {
        ensureLoaded(context)
        val cur = authState
        if (!cur.isLoggedIn) {
            onResult(false, "Сначала войдите в аккаунт")
            return
        }
        val appCtx = context.applicationContext
        val addr = OnlineServerConfig.getServerAddress(appCtx)
        executor.execute {
            try {
                val resp = RawSocketHttp.request(
                    serverAddress = addr,
                    method = "POST",
                    path = "/api/auth/rename",
                    token = cur.token,
                    bodyJson = JSONObject().put("newUsername", newUsername.trim())
                )
                val obj = resp.json
                if (resp.statusCode == 200 && obj != null && obj.optBoolean("ok")) {
                    val updatedName = obj.optString("username", newUsername.trim())
                    mainHandler.post {
                        persistAuth(appCtx, cur.userId, updatedName, cur.token, 24 * 3600, cur.activeSessionsCount)
                        onResult(true, null)
                    }
                } else {
                    val err = localizedError(obj?.optString("error"), obj?.optInt("retryAfterSec", 0) ?: 0)
                    mainHandler.post { onResult(false, err) }
                }
            } catch (e: Exception) {
                mainHandler.post { onResult(false, friendlyException(e)) }
            }
        }
    }

    fun changePassword(
        context: Context,
        currentPassword: String,
        newPassword: String,
        onResult: (ok: Boolean, errorMsg: String?) -> Unit
    ) {
        ensureLoaded(context)
        val cur = authState
        if (!cur.isLoggedIn) {
            onResult(false, "Сначала войдите в аккаунт")
            return
        }
        val appCtx = context.applicationContext
        val addr = OnlineServerConfig.getServerAddress(appCtx)
        executor.execute {
            try {
                val resp = RawSocketHttp.request(
                    serverAddress = addr,
                    method = "POST",
                    path = "/api/auth/password",
                    token = cur.token,
                    bodyJson = JSONObject()
                        .put("currentPassword", currentPassword.trim())
                        .put("newPassword", newPassword.trim())
                )
                val obj = resp.json
                if (resp.statusCode == 200 && obj != null && obj.optBoolean("ok")) {
                    mainHandler.post {
                        authState = authState.copy(activeSessionsCount = 1)
                        onResult(true, null)
                    }
                } else {
                    val err = localizedError(obj?.optString("error"))
                    mainHandler.post { onResult(false, err) }
                }
            } catch (e: Exception) {
                mainHandler.post { onResult(false, friendlyException(e)) }
            }
        }
    }

    fun syncLocalScores(context: Context, onDone: ((Boolean, String?) -> Unit)? = null) {
        ensureLoaded(context)
        val cur = authState
        if (!cur.isLoggedIn) {
            onDone?.invoke(false, "Войдите в аккаунт")
            return
        }
        val appCtx = context.applicationContext
        val localScores = collectLocalBestScores(appCtx)
        if (localScores.isEmpty()) {
            onDone?.invoke(true, null)
            return
        }
        val addr = OnlineServerConfig.getServerAddress(appCtx)
        executor.execute {
            try {
                val scoresObj = JSONObject()
                localScores.forEach { (g, s) -> scoresObj.put(g, s) }
                val resp = RawSocketHttp.request(
                    serverAddress = addr,
                    method = "POST",
                    path = "/api/scores/sync",
                    token = cur.token,
                    bodyJson = JSONObject().put("scores", scoresObj)
                )
                val obj = resp.json
                val ok = resp.statusCode == 200 && obj != null && obj.optBoolean("ok")
                if (ok) {
                    localScores.forEach { (g, s) ->
                        val prev = lastSubmittedByGame[g] ?: 0
                        if (s > prev) lastSubmittedByGame[g] = s
                    }
                }
                mainHandler.post {
                    onDone?.invoke(ok, if (ok) null else localizedError(obj?.optString("error")))
                }
            } catch (e: Exception) {
                mainHandler.post { onDone?.invoke(false, friendlyException(e)) }
            }
        }
    }

    /**
     * Тихая фоновая отправка рекорда из любой игры с HMAC-подписью целостности.
     */
    fun submitScore(
        context: Context,
        game: LeaderboardGame,
        score: Int,
        meta: String = ""
    ) {
        if (score <= 0) return
        ensureLoaded(context)
        val cur = authState
        if (!cur.isLoggedIn) return
        val prevSent = lastSubmittedByGame[game.id] ?: 0
        if (score <= prevSent) return
        lastSubmittedByGame[game.id] = score

        val appCtx = context.applicationContext
        val addr = OnlineServerConfig.getServerAddress(appCtx)
        val tsSec = System.currentTimeMillis() / 1000L
        val sig = computeScoreSignature(cur.userId, game.id, score, tsSec)

        executor.execute {
            try {
                val payload = JSONObject()
                    .put("game", game.id)
                    .put("score", score)
                    .put("meta", meta.take(40))
                    .put("ts", tsSec)
                    .put("sig", sig)
                val resp = RawSocketHttp.request(
                    serverAddress = addr,
                    method = "POST",
                    path = "/api/score",
                    token = cur.token,
                    bodyJson = payload
                )
                if (resp.statusCode == 401) {
                    mainHandler.post { clearLocalAuth(appCtx) }
                } else if (resp.statusCode != 200) {
                    lastSubmittedByGame.remove(game.id, score)
                }
            } catch (_: Exception) {
                lastSubmittedByGame.remove(game.id, score)
            }
        }
    }

    fun fetchLeaderboard(
        context: Context,
        game: LeaderboardGame,
        limit: Int = 50,
        onResult: (LeaderboardPage?, String?) -> Unit
    ) {
        ensureLoaded(context)
        val appCtx = context.applicationContext
        val token = authState.token
        val addr = OnlineServerConfig.getServerAddress(appCtx)
        executor.execute {
            try {
                val encodedGame = URLEncoder.encode(game.id, "UTF-8")
                val path = "/api/leaderboard?game=$encodedGame&limit=$limit"
                val resp = RawSocketHttp.request(
                    serverAddress = addr,
                    method = "GET",
                    path = path,
                    token = token
                )
                val obj = resp.json
                if (resp.statusCode == 200 && obj != null && obj.optBoolean("ok")) {
                    val arr = obj.optJSONArray("entries")
                    val entries = buildList {
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val item = arr.optJSONObject(i) ?: continue
                                add(parseEntry(item))
                            }
                        }
                    }
                    val myObj = obj.optJSONObject("myEntry")
                    val myEntry = if (myObj != null) parseEntry(myObj) else null
                    val page = LeaderboardPage(
                        game = game,
                        totalPlayers = obj.optInt("totalPlayers", entries.size),
                        entries = entries,
                        myEntry = myEntry
                    )
                    mainHandler.post { onResult(page, null) }
                } else {
                    val err = localizedError(obj?.optString("error") ?: if (resp.statusCode == 404) "not_found" else null)
                    mainHandler.post { onResult(null, err) }
                }
            } catch (e: Exception) {
                mainHandler.post { onResult(null, friendlyException(e)) }
            }
        }
    }

    private fun parseEntry(obj: JSONObject): LeaderboardEntry {
        return LeaderboardEntry(
            rank = obj.optInt("rank", 0),
            userId = obj.optInt("userId", 0),
            username = obj.optString("username", "Игрок"),
            score = obj.optInt("score", 0),
            meta = obj.optString("meta", ""),
            updatedAt = obj.optLong("updatedAt", 0L),
            isMe = obj.optBoolean("isMe", false)
        )
    }
}

private fun formatLeaderboardScore(score: Int): String {
    val s = score.toString()
    val sb = StringBuilder(s.length + s.length / 3)
    var count = 0
    for (i in s.length - 1 downTo 0) {
        if (count > 0 && count % 3 == 0) sb.append(' ')
        sb.append(s[i])
        count++
    }
    return sb.reverse().toString()
}

private fun formatSessionDate(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    return runCatching {
        SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(epochMs))
    }.getOrDefault("")
}

private fun evaluatePasswordStrength(pw: String): Triple<String, Color, Float> {
    val len = pw.length
    if (len < 6) return Triple("Минимум 6 символов", Color(0xFFFF5252), (len / 6f).coerceIn(0f, 0.35f))
    val hasDigit = pw.any { it.isDigit() }
    val hasLetter = pw.any { it.isLetter() }
    val hasUpper = pw.any { it.isUpperCase() }
    val hasSymbol = pw.any { !it.isLetterOrDigit() }
    val score = (if (len >= 8) 1 else 0) + (if (len >= 12) 1 else 0) +
        (if (hasDigit && hasLetter) 1 else 0) + (if (hasUpper || hasSymbol) 1 else 0)
    return when {
        score >= 3 -> Triple("Надёжный пароль", Color(0xFF4CAF50), 1f)
        score >= 1 -> Triple("Нормальный пароль", Color(0xFFFFB74D), 0.68f)
        else -> Triple("Простой пароль — добавь цифры/буквы", Color(0xFFFF8A65), 0.45f)
    }
}

/**
 * Компактная кнопка кубка (оставлена для обратной совместимости).
 */
@Composable
fun LeaderboardIconButton(
    game: LeaderboardGame,
    tint: Color,
    modifier: Modifier = Modifier
) {
    var open by remember { mutableStateOf(false) }
    IconButton(
        onClick = { open = true },
        modifier = modifier.size(38.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.EmojiEvents,
            contentDescription = "Глобальный рейтинг",
            tint = tint
        )
    }
    if (open) {
        GlobalLeaderboardDialog(
            initialGame = game,
            onDismiss = { open = false }
        )
    }
}

/**
 * Глобальная таблица лидеров Baka Backer.
 * Показывает статус аккаунта (полное управление профилем — сугубо в левой панели плеера).
 */
@Composable
fun GlobalLeaderboardDialog(
    initialGame: LeaderboardGame? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { GlobalLeaderboardManager.ensureLoaded(context) }

    val auth = GlobalLeaderboardManager.authState
    var selectedGame by remember(initialGame) { mutableStateOf(initialGame ?: LeaderboardGame.SNAKE) }
    var page by remember { mutableStateOf<LeaderboardPage?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var showQuickLoginDialog by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }

    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val surfaceBg = MaterialTheme.colorScheme.surface
    val cardBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val textPrimary = MaterialTheme.colorScheme.onSurface
    val textMuted = MaterialTheme.colorScheme.onSurfaceVariant

    LaunchedEffect(selectedGame, reloadNonce, auth.token) {
        isLoading = true
        errorMsg = null
        GlobalLeaderboardManager.fetchLeaderboard(context, selectedGame, limit = 50) { result, err ->
            page = result
            errorMsg = err
            isLoading = false
        }
    }

    if (showQuickLoginDialog && !auth.isLoggedIn) {
        BakaAccountDialog(
            allowFullManagement = false,
            onDismiss = { showQuickLoginDialog = false },
            onAuthChanged = { reloadNonce++ }
        )
    }

    AdaptiveFullScreenDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = surfaceBg,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
            modifier = Modifier
                // На планшете таблица не растягивается на весь экран, а центрируется
                .widthIn(max = 760.dp)
                .fillMaxWidth(0.94f)
                .heightIn(max = 640.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EmojiEvents,
                        contentDescription = null,
                        tint = Color(0xFFFFD54F),
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Глобальный рейтинг",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = textPrimary
                        )
                        Text(
                            text = "${selectedGame.title} • ${page?.totalPlayers ?: 0} игроков",
                            style = MaterialTheme.typography.labelSmall,
                            color = textMuted
                        )
                    }
                    IconButton(
                        onClick = { reloadNonce++ },
                        enabled = !isLoading,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, "Обновить", tint = accent, modifier = Modifier.size(20.dp))
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.Close, "Закрыть", tint = textMuted, modifier = Modifier.size(20.dp))
                    }
                }

                // Статус аккаунта (если вошёл — только статус + синк; управление сугубо в левой панели!)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = accent.copy(alpha = 0.11f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (auth.isLoggedIn) {
                                Text(
                                    text = auth.username.firstOrNull()?.uppercase() ?: "?",
                                    color = accent,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp
                                )
                            } else {
                                Icon(Icons.Rounded.AccountCircle, null, tint = accent, modifier = Modifier.size(21.dp))
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (auth.isLoggedIn) auth.username else "Вы не в аккаунте",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (auth.isLoggedIn) {
                                    Spacer(Modifier.width(4.dp))
                                    Icon(Icons.Rounded.Verified, null, tint = accent, modifier = Modifier.size(15.dp))
                                }
                            }
                            Text(
                                text = if (auth.isLoggedIn) {
                                    "Настройки аккаунта — в левой панели"
                                } else {
                                    "Войдите, чтобы рекорды попадали в топ"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (auth.isLoggedIn) {
                            IconButton(
                                onClick = {
                                    if (!isSyncing) {
                                        isSyncing = true
                                        GlobalLeaderboardManager.syncLocalScores(context) { ok, err ->
                                            isSyncing = false
                                            Toast.makeText(
                                                context,
                                                if (ok) "Рекорды синхронизированы!" else (err ?: "Ошибка синхронизации"),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            if (ok) reloadNonce++
                                        }
                                    }
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                if (isSyncing) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                                } else {
                                    Icon(Icons.Rounded.Sync, "Синхронизировать", tint = accent, modifier = Modifier.size(18.dp))
                                }
                            }
                        } else {
                            FilledTonalButton(
                                onClick = { showQuickLoginDialog = true },
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text("Войти", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Выбор игры (9 игр)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LeaderboardGame.entries.forEach { g ->
                        val sel = g == selectedGame
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (sel) accent else cardBg,
                            border = if (sel) null else BorderStroke(1.dp, textMuted.copy(alpha = 0.2f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { selectedGame = g }
                        ) {
                            Text(
                                text = g.shortTitle,
                                color = if (sel) onAccent else textPrimary,
                                fontSize = 12.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 210.dp, max = 360.dp)
                ) {
                    when {
                        isLoading -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(color = accent, modifier = Modifier.size(30.dp), strokeWidth = 2.8.dp)
                                Text("Загружаем рейтинг...", style = MaterialTheme.typography.bodySmall, color = textMuted)
                            }
                        }
                        errorMsg != null -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 20.dp, horizontal = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.art_teto_server_offline),
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(118.dp)
                                )
                                Text(
                                    text = errorMsg ?: "Ошибка загрузки",
                                    color = textPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center
                                )
                                OutlinedButton(onClick = { reloadNonce++ }) {
                                    Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Повторить")
                                }
                            }
                        }
                        page == null || page!!.entries.isEmpty() -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 38.dp, horizontal = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.EmojiEvents,
                                    null,
                                    tint = textMuted.copy(alpha = 0.5f),
                                    modifier = Modifier.size(40.dp)
                                )
                                Text(
                                    text = "В «${selectedGame.title}» пока нет рекордов",
                                    color = textPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "Сыграй партию — и стань первым чемпионом!",
                                    color = textMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        else -> {
                            val entries = page!!.entries
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (entries.size >= 2) {
                                    item(key = "podium") {
                                        LeaderboardPodiumCard(
                                            topEntries = entries.take(3),
                                            unit = selectedGame.unit,
                                            cardBg = cardBg,
                                            accent = accent,
                                            textPrimary = textPrimary
                                        )
                                    }
                                }
                                items(entries, key = { "${it.userId}_${it.rank}" }) { entry ->
                                    LeaderboardRowItem(
                                        entry = entry,
                                        unit = selectedGame.unit,
                                        accent = accent,
                                        cardBg = cardBg,
                                        textPrimary = textPrimary,
                                        textMuted = textMuted
                                    )
                                }
                            }
                        }
                    }
                }

                val myEntry = page?.myEntry
                if (myEntry != null) {
                    HorizontalDivider(color = textMuted.copy(alpha = 0.2f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent.copy(alpha = 0.16f))
                            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "#${myEntry.rank}",
                            color = accent,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            modifier = Modifier.width(42.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${myEntry.username} (Вы)",
                                color = textPrimary,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (myEntry.meta.isNotBlank()) {
                                Text(myEntry.meta, color = textMuted, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Text(
                            text = "${formatLeaderboardScore(myEntry.score)} ${selectedGame.unit}",
                            color = accent,
                            fontWeight = FontWeight.ExtraBold,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LeaderboardPodiumCard(
    topEntries: List<LeaderboardEntry>,
    unit: String,
    cardBg: Color,
    accent: Color,
    textPrimary: Color
) {
    val gold = Color(0xFFFFD54F)
    val silver = Color(0xFFCFD8DC)
    val bronze = Color(0xFFE09F67)

    val ordered = buildList {
        topEntries.getOrNull(1)?.let { add(Triple(it, silver, 2)) }
        topEntries.getOrNull(0)?.let { add(Triple(it, gold, 1)) }
        topEntries.getOrNull(2)?.let { add(Triple(it, bronze, 3)) }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        ordered.forEach { (entry, medalColor, place) ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (entry.isMe) accent.copy(alpha = 0.22f) else cardBg,
                border = BorderStroke(if (place == 1) 1.5.dp else 1.dp, medalColor.copy(alpha = 0.7f)),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = if (place == 1) 12.dp else 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (place == 1) 30.dp else 24.dp)
                            .clip(CircleShape)
                            .background(medalColor.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "#$place",
                            color = medalColor,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = if (place == 1) 13.sp else 11.sp
                        )
                    }
                    Text(
                        text = entry.username,
                        color = textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "${formatLeaderboardScore(entry.score)} $unit",
                        color = medalColor,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = if (place == 1) 12.sp else 11.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun LeaderboardRowItem(
    entry: LeaderboardEntry,
    unit: String,
    accent: Color,
    cardBg: Color,
    textPrimary: Color,
    textMuted: Color
) {
    val rankColor = when (entry.rank) {
        1 -> Color(0xFFFFD54F)
        2 -> Color(0xFFCFD8DC)
        3 -> Color(0xFFE09F67)
        else -> textMuted
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (entry.isMe) accent.copy(alpha = 0.16f) else cardBg)
            .then(
                if (entry.isMe) Modifier.border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                else Modifier
            )
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "#${entry.rank}",
            color = rankColor,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 13.sp,
            modifier = Modifier.width(38.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (entry.isMe) "${entry.username} (Вы)" else entry.username,
                color = textPrimary,
                fontWeight = if (entry.isMe || entry.rank <= 3) FontWeight.Bold else FontWeight.Medium,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (entry.meta.isNotBlank()) {
                Text(
                    text = entry.meta,
                    color = textMuted,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = "${formatLeaderboardScore(entry.score)} $unit",
            color = if (entry.rank <= 3) rankColor else textPrimary,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
        )
    }
}

/**
 * Единое окно аккаунта Baka Backer (v3):
 * - Когда allowFullManagement = true (из левой боковой панели): полное управление
 *   (регистрация, вход, восстановление по коду, смена ника с live-проверкой и кулдауном 24ч,
 *   смена пароля, перевыпуск резервного кода, список устройств/сессий, «Выйти везде», синк, сервер).
 * - Когда allowFullManagement = false (быстрый вход из рейтинга): только вход/регистрация/восстановление.
 */
@Composable
fun BakaAccountDialog(
    allowFullManagement: Boolean = true,
    onDismiss: () -> Unit,
    onAuthChanged: () -> Unit = {}
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { GlobalLeaderboardManager.ensureLoaded(context) }

    val auth = GlobalLeaderboardManager.authState
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val textPrimary = MaterialTheme.colorScheme.onSurface
    val textMuted = MaterialTheme.colorScheme.onSurfaceVariant

    // 0 = Регистрация, 1 = Вход, 2 = Восстановить
    var authTab by remember { mutableIntStateOf(0) }
    var usernameInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var recoveryCodeInput by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    // Показ только что выданного одноразового кода восстановления
    var issuedRecoveryCode by remember { mutableStateOf<String?>(null) }

    // Live-проверка доступности ника на сервере (при регистрации и при смене ника)
    var usernameCheck by remember { mutableStateOf<UsernameCheckResult?>(null) }
    var isCheckingUsername by remember { mutableStateOf(false) }

    // Поля управления аккаунтом (только при allowFullManagement && auth.isLoggedIn)
    var newUsernameInput by remember(auth.username) { mutableStateOf(auth.username) }
    var renameCheck by remember { mutableStateOf<UsernameCheckResult?>(null) }
    var isCheckingRename by remember { mutableStateOf(false) }

    var showChangePassword by remember { mutableStateOf(false) }
    var currentPwInput by remember { mutableStateOf("") }
    var newPwInput by remember { mutableStateOf("") }

    var showRegenerateRecovery by remember { mutableStateOf(false) }
    var regenPwInput by remember { mutableStateOf("") }

    var showSessionsSection by remember { mutableStateOf(false) }
    var sessions by remember { mutableStateOf<List<AccountSessionInfo>>(emptyList()) }
    var loadingSessions by remember { mutableStateOf(false) }

    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var isErrorFeedback by remember { mutableStateOf(false) }

    // При открытии полного управления подгружаем актуальный статус сессии
    LaunchedEffect(auth.isLoggedIn, allowFullManagement) {
        if (auth.isLoggedIn && allowFullManagement) {
            GlobalLeaderboardManager.verifySession(context)
        }
    }

    // Live debounce-проверка ника при регистрации
    LaunchedEffect(usernameInput, authTab, auth.isLoggedIn) {
        if (auth.isLoggedIn || authTab != 0) {
            usernameCheck = null
            isCheckingUsername = false
            return@LaunchedEffect
        }
        val clean = usernameInput.trim()
        if (clean.length < 2) {
            usernameCheck = null
            isCheckingUsername = false
            return@LaunchedEffect
        }
        isCheckingUsername = true
        delay(420L)
        GlobalLeaderboardManager.checkUsernameAvailability(context, clean) { res ->
            if (usernameInput.trim() == clean) {
                usernameCheck = res
                isCheckingUsername = false
            }
        }
    }

    // Live debounce-проверка нового ника при смене ника
    LaunchedEffect(newUsernameInput, auth.isLoggedIn, auth.username) {
        if (!auth.isLoggedIn || !allowFullManagement) {
            renameCheck = null
            isCheckingRename = false
            return@LaunchedEffect
        }
        val clean = newUsernameInput.trim()
        if (clean.length < 2 || clean == auth.username) {
            renameCheck = null
            isCheckingRename = false
            return@LaunchedEffect
        }
        isCheckingRename = true
        delay(420L)
        GlobalLeaderboardManager.checkUsernameAvailability(context, clean) { res ->
            if (newUsernameInput.trim() == clean) {
                renameCheck = res
                isCheckingRename = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy && issuedRecoveryCode == null) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (issuedRecoveryCode != null) Icons.Rounded.Key else Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = accent
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when {
                        issuedRecoveryCode != null -> "Резервный код"
                        auth.isLoggedIn -> "Аккаунт Baka Backer"
                        else -> "Вход в аккаунт"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Экран выдачи одноразового кода восстановления (показывается 1 раз!)
                if (issuedRecoveryCode != null) {
                    val code = issuedRecoveryCode!!
                    Text(
                        text = "Обязательно сохрани этот одноразовый код восстановления! Если забудешь пароль, он позволит восстановить доступ к аккаунту без почты. Больше сервер этот код не покажет.",
                        style = MaterialTheme.typography.bodySmall,
                        color = textPrimary
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = accent.copy(alpha = 0.16f),
                        border = BorderStroke(1.5.dp, accent.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = code,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.5.sp,
                                color = textPrimary
                            )
                            FilledTonalButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("baka_recovery_code", code))
                                    Toast.makeText(context, "Код скопирован в буфер обмена", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Скопировать код")
                            }
                        }
                    }
                    Button(
                        onClick = {
                            issuedRecoveryCode = null
                            if (!allowFullManagement) onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Я сохранил код", fontWeight = FontWeight.Bold)
                    }
                    return@Column
                }

                if (!auth.isLoggedIn) {
                    // 3 вкладки: Регистрация / Вход / Сброс
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        listOf(0 to "Регистрация", 1 to "Вход", 2 to "Забыл?").forEach { (idx, title) ->
                            val sel = authTab == idx
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (sel) accent else Color.Transparent)
                                    .clickable {
                                        authTab = idx
                                        feedback = null
                                    }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = title,
                                    color = if (sel) onAccent else textMuted,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Text(
                        text = when (authTab) {
                            0 -> "Уникальный ник закрепляется за тобой в рейтинге и онлайн-играх. Пароль от 6 символов + выдадим код восстановления."
                            1 -> "Введи ник и пароль, чтобы войти в свой аккаунт на этом устройстве."
                            else -> "Введи ник, сохранённый резервный код (BAKA-XXXX-XXXX) и придумай новый пароль."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = textMuted
                    )

                    OutlinedTextField(
                        value = usernameInput,
                        onValueChange = { usernameInput = it.take(20) },
                        label = { Text("Ник (2–20 символов)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Индикатор доступности ника при регистрации
                    if (authTab == 0 && usernameInput.trim().length >= 2) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            when {
                                isCheckingUsername -> {
                                    CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 1.8.dp, color = accent)
                                    Text("Проверяем ник на сервере...", style = MaterialTheme.typography.labelSmall, color = textMuted)
                                }
                                usernameCheck?.available == true -> {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF4CAF50), modifier = Modifier.size(15.dp))
                                    Text("Ник свободен!", style = MaterialTheme.typography.labelSmall, color = Color(0xFF4CAF50), fontWeight = FontWeight.SemiBold)
                                }
                                usernameCheck != null -> {
                                    Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(15.dp))
                                    val reasonText = when (usernameCheck!!.reason) {
                                        "taken" -> "Этот ник (или похожий) уже занят на сервере"
                                        "invalid" -> "Ник: от 2 до 20 видимых символов"
                                        else -> "Ник недоступен"
                                    }
                                    Text(reasonText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }

                    if (authTab == 2) {
                        OutlinedTextField(
                            value = recoveryCodeInput,
                            onValueChange = { recoveryCodeInput = it.uppercase().take(16) },
                            label = { Text("Резервный код (BAKA-XXXX-XXXX)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it.take(64) },
                        label = { Text(if (authTab == 2) "Новый пароль (от 6 симв.)" else "Пароль (от 6 симв.)") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Показать пароль"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if ((authTab == 0 || authTab == 2) && passwordInput.isNotEmpty()) {
                        val (strengthLabel, strengthColor, strengthFrac) = evaluatePasswordStrength(passwordInput)
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(textMuted.copy(alpha = 0.2f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(strengthFrac)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(strengthColor)
                                )
                            }
                            Text(strengthLabel, style = MaterialTheme.typography.labelSmall, color = strengthColor)
                        }
                    }

                    if (feedback != null) {
                        Text(
                            text = feedback!!,
                            color = if (isErrorFeedback) MaterialTheme.colorScheme.error else accent,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    val canSubmit = when (authTab) {
                        0 -> !busy && usernameInput.trim().length >= 2 && passwordInput.trim().length >= 6 &&
                            (usernameCheck == null || usernameCheck!!.available)
                        1 -> !busy && usernameInput.trim().length >= 2 && passwordInput.trim().length >= 4
                        else -> !busy && usernameInput.trim().length >= 2 && recoveryCodeInput.trim().length >= 8 && passwordInput.trim().length >= 6
                    }

                    Button(
                        onClick = {
                            busy = true
                            feedback = null
                            when (authTab) {
                                0 -> GlobalLeaderboardManager.register(context, usernameInput, passwordInput) { ok, recCode, err ->
                                    busy = false
                                    if (ok) {
                                        onAuthChanged()
                                        if (recCode != null) {
                                            issuedRecoveryCode = recCode
                                        } else {
                                            onDismiss()
                                        }
                                    } else {
                                        isErrorFeedback = true
                                        feedback = err ?: "Ошибка регистрации"
                                    }
                                }
                                1 -> GlobalLeaderboardManager.login(context, usernameInput, passwordInput) { ok, err ->
                                    busy = false
                                    if (ok) {
                                        onAuthChanged()
                                        onDismiss()
                                    } else {
                                        isErrorFeedback = true
                                        feedback = err ?: "Ошибка входа"
                                    }
                                }
                                else -> GlobalLeaderboardManager.recoverPassword(
                                    context, usernameInput, recoveryCodeInput, passwordInput
                                ) { ok, nextCode, err ->
                                    busy = false
                                    if (ok) {
                                        onAuthChanged()
                                        if (nextCode != null) {
                                            issuedRecoveryCode = nextCode
                                        } else {
                                            onDismiss()
                                        }
                                    } else {
                                        isErrorFeedback = true
                                        feedback = err ?: "Ошибка восстановления"
                                    }
                                }
                            }
                        },
                        enabled = canSubmit,
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (busy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = onAccent)
                            Spacer(Modifier.width(8.dp))
                        } else {
                            Icon(
                                imageVector = if (authTab == 2) Icons.Rounded.LockReset else Icons.AutoMirrored.Rounded.Login,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = when (authTab) {
                                0 -> "Создать аккаунт"
                                1 -> "Войти"
                                else -> "Сбросить пароль и войти"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else if (allowFullManagement) {
                    // Полное управление аккаунтом (открывается сугубо из левой панели!)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = accent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.25f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = auth.username.firstOrNull()?.uppercase() ?: "?",
                                    color = accent,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 18.sp
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(auth.username, fontWeight = FontWeight.ExtraBold, color = textPrimary, fontSize = 16.sp)
                                    Spacer(Modifier.width(5.dp))
                                    Icon(Icons.Rounded.Verified, null, tint = accent, modifier = Modifier.size(16.dp))
                                }
                                Text(
                                    text = "ID #${auth.userId} • Ник защищён на сервере",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = textMuted
                                )
                            }
                        }
                    }

                    // Смена ника с live-проверкой и 24ч кулдауном
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newUsernameInput,
                            onValueChange = { newUsernameInput = it.take(20) },
                            label = { Text("Сменить ник (раз в 24 ч.)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = {
                                busy = true
                                feedback = null
                                GlobalLeaderboardManager.rename(context, newUsernameInput) { ok, err ->
                                    busy = false
                                    isErrorFeedback = !ok
                                    feedback = if (ok) "Ник обновлён!" else err
                                    if (ok) {
                                        renameCheck = null
                                        onAuthChanged()
                                    }
                                }
                            },
                            enabled = !busy && newUsernameInput.trim().length >= 2 &&
                                newUsernameInput.trim() != auth.username &&
                                (renameCheck == null || renameCheck!!.available)
                        ) {
                            Text("Ок")
                        }
                    }

                    if (newUsernameInput.trim() != auth.username && newUsernameInput.trim().length >= 2) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            when {
                                isCheckingRename -> {
                                    CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 1.8.dp, color = accent)
                                    Text("Проверяем...", style = MaterialTheme.typography.labelSmall, color = textMuted)
                                }
                                renameCheck?.available == true -> {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF4CAF50), modifier = Modifier.size(15.dp))
                                    Text("Ник свободен!", style = MaterialTheme.typography.labelSmall, color = Color(0xFF4CAF50))
                                }
                                renameCheck != null -> {
                                    Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(15.dp))
                                    val msg = when (renameCheck!!.reason) {
                                        "taken" -> "Этот ник (или похожий) уже занят"
                                        "cooldown" -> {
                                            val hrs = ((renameCheck!!.retryAfterSec + 3599) / 3600).coerceAtLeast(1)
                                            "Подождите ~$hrs ч. до следующей смены ника"
                                        }
                                        else -> "Недопустимые символы в нике"
                                    }
                                    Text(msg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }

                    // Смена пароля
                    if (!showChangePassword) {
                        OutlinedButton(
                            onClick = { showChangePassword = true; showRegenerateRecovery = false },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.LockReset, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Изменить пароль")
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Смена пароля (сбросит вход на других устройствах)", style = MaterialTheme.typography.labelSmall, color = textMuted)
                                OutlinedTextField(
                                    value = currentPwInput,
                                    onValueChange = { currentPwInput = it.take(64) },
                                    label = { Text("Текущий пароль") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = newPwInput,
                                    onValueChange = { newPwInput = it.take(64) },
                                    label = { Text("Новый пароль (от 6 симв.)") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = { showChangePassword = false }, modifier = Modifier.weight(1f)) {
                                        Text("Отмена")
                                    }
                                    Button(
                                        onClick = {
                                            busy = true
                                            feedback = null
                                            GlobalLeaderboardManager.changePassword(context, currentPwInput, newPwInput) { ok, err ->
                                                busy = false
                                                isErrorFeedback = !ok
                                                feedback = if (ok) "Пароль обновлён! Остальные устройства вышли." else err
                                                if (ok) {
                                                    currentPwInput = ""
                                                    newPwInput = ""
                                                    showChangePassword = false
                                                }
                                            }
                                        },
                                        enabled = !busy && currentPwInput.trim().length >= 4 && newPwInput.trim().length >= 6,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Сохранить")
                                    }
                                }
                            }
                        }
                    }

                    // Перевыпуск резервного кода восстановления
                    if (!showRegenerateRecovery) {
                        OutlinedButton(
                            onClick = { showRegenerateRecovery = true; showChangePassword = false },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Key, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Новый код восстановления")
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Подтверди пароль, чтобы выпустить новый резервный код (старый станет недействителен)", style = MaterialTheme.typography.labelSmall, color = textMuted)
                                OutlinedTextField(
                                    value = regenPwInput,
                                    onValueChange = { regenPwInput = it.take(64) },
                                    label = { Text("Текущий пароль") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = { showRegenerateRecovery = false }, modifier = Modifier.weight(1f)) {
                                        Text("Отмена")
                                    }
                                    Button(
                                        onClick = {
                                            busy = true
                                            feedback = null
                                            GlobalLeaderboardManager.regenerateRecoveryCode(context, regenPwInput) { ok, code, err ->
                                                busy = false
                                                if (ok && code != null) {
                                                    regenPwInput = ""
                                                    showRegenerateRecovery = false
                                                    issuedRecoveryCode = code
                                                } else {
                                                    isErrorFeedback = true
                                                    feedback = err ?: "Не удалось выпустить код"
                                                }
                                            }
                                        },
                                        enabled = !busy && regenPwInput.trim().length >= 4,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Выпустить")
                                    }
                                }
                            }
                        }
                    }

                    // Активные устройства / сессии
                    OutlinedButton(
                        onClick = {
                            showSessionsSection = !showSessionsSection
                            if (showSessionsSection) {
                                loadingSessions = true
                                GlobalLeaderboardManager.fetchSessions(context) { list, err ->
                                    loadingSessions = false
                                    if (list != null) sessions = list
                                    else if (err != null) {
                                        isErrorFeedback = true
                                        feedback = err
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Devices, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Активные устройства (${auth.activeSessionsCount})")
                    }

                    if (showSessionsSection) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (loadingSessions) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                                        Text("Загружаем устройства...", style = MaterialTheme.typography.labelSmall, color = textMuted)
                                    }
                                } else if (sessions.isEmpty()) {
                                    Text("Нет данных о сессиях", style = MaterialTheme.typography.labelSmall, color = textMuted)
                                } else {
                                    sessions.forEach { sess ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Rounded.PhoneAndroid, null, tint = if (sess.isCurrent) accent else textMuted, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (sess.isCurrent) "${sess.deviceName} (это устройство)" else sess.deviceName,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = if (sess.isCurrent) FontWeight.Bold else FontWeight.Normal,
                                                    color = textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "Активность: ${formatSessionDate(sess.lastUsedAt)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = textMuted
                                                )
                                            }
                                            if (!sess.isCurrent) {
                                                IconButton(
                                                    onClick = {
                                                        GlobalLeaderboardManager.revokeSession(context, sess.id) { ok, err ->
                                                            if (ok) {
                                                                sessions = sessions.filterNot { it.id == sess.id }
                                                            } else if (err != null) {
                                                                isErrorFeedback = true
                                                                feedback = err
                                                            }
                                                        }
                                                    },
                                                    modifier = Modifier.size(30.dp)
                                                ) {
                                                    Icon(Icons.Rounded.DeleteOutline, "Завершить", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }
                                    }
                                    if (sessions.count { !it.isCurrent } > 0) {
                                        TextButton(
                                            onClick = {
                                                busy = true
                                                GlobalLeaderboardManager.logoutAllDevices(context, keepCurrent = true) { ok, revoked, err ->
                                                    busy = false
                                                    isErrorFeedback = !ok
                                                    feedback = if (ok) "Завершено чужих сессий: $revoked" else err
                                                    if (ok) sessions = sessions.filter { it.isCurrent }
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Выйти на всех других устройствах", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (feedback != null) {
                        Text(
                            text = feedback!!,
                            color = if (isErrorFeedback) MaterialTheme.colorScheme.error else accent,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    // Блок облачной синхронизации (карты гачи, валюта, плейлисты, рекорды, босс)
                    val cloudState by AccountCloudSyncManager.syncState.collectAsState()
                    val gachaLive by GachaManager.state.collectAsState()
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = accent.copy(alpha = 0.09f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Sync, null, tint = accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Облачная синхронизация",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                if (cloudState.isSyncing) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = accent)
                                }
                            }
                            Text(
                                text = "Карты: ${gachaLive.ownedItemIds.size} • Монеты: ${gachaLive.crystals} • Осколки: ${gachaLive.shards} • Плейлисты: ${cloudState.syncedPlaylistsCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = textMuted
                            )
                            val statusLine = when {
                                cloudState.isSyncing -> "Синхронизируем с сервером..."
                                cloudState.hasPendingChanges -> "Есть локальные изменения (ждут сеть)"
                                cloudState.lastSyncedAtMs > 0L -> "Сохранено в облаке: ${formatSessionDate(cloudState.lastSyncedAtMs)}"
                                else -> "Карты, валюта, плейлисты и рекорды привязаны к аккаунту"
                            }
                            Text(
                                text = statusLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (cloudState.hasPendingChanges) Color(0xFFFFB74D) else accent
                            )
                            FilledTonalButton(
                                onClick = {
                                    busy = true
                                    feedback = null
                                    AccountCloudSyncManager.syncNow(context, forcePullFirst = false) { cloudOk, cloudErr ->
                                        GlobalLeaderboardManager.syncLocalScores(context) { scoreOk, scoreErr ->
                                            busy = false
                                            val allOk = cloudOk && scoreOk
                                            isErrorFeedback = !allOk
                                            feedback = if (allOk) {
                                                "Карты, валюта, плейлисты и рекорды синхронизированы!"
                                            } else {
                                                cloudErr ?: scoreErr ?: "Ошибка синхронизации"
                                            }
                                            if (allOk) onAuthChanged()
                                        }
                                    }
                                },
                                enabled = !busy && !cloudState.isSyncing,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Sync, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Синхронизировать всё сейчас")
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            busy = true
                            GlobalLeaderboardManager.logout(context) {
                                busy = false
                                onAuthChanged()
                                onDismiss()
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Выйти из аккаунта")
                    }
                }

                if (allowFullManagement) {
                    HorizontalDivider(color = textMuted.copy(alpha = 0.2f))
                    ServerStatusBar(
                        accent = accent,
                        textPrimary = textPrimary,
                        textMuted = textMuted
                    )
                }
            }
        },
        confirmButton = {
            if (issuedRecoveryCode == null) {
                TextButton(onClick = onDismiss, enabled = !busy) {
                    Text("Закрыть")
                }
            }
        }
    )
}
