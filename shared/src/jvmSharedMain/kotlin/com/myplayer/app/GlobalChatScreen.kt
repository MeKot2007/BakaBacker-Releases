package com.myplayer.app

import com.myplayer.app.shared.R
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.LruCache
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

data class GlobalChatMessage(
    val id: Int,
    val userId: Int,
    val username: String,
    val role: String, // "owner", "mod", ""
    val titleText: String,
    val titleColor: String,
    val body: String,
    val replyToId: Int,
    val replyUsername: String,
    val replyPreview: String,
    val trackTitle: String,
    val trackArtist: String,
    val trackArt: String = "",
    val createdAt: Long
)

private data class DecodedTrackArt(
    val imageBitmap: ImageBitmap,
    val palette: WidgetPalette?
)

private object ChatArtCache {
    private val decodedCache = object : LruCache<Int, DecodedTrackArt>(3 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: DecodedTrackArt): Int =
            (value.imageBitmap.width * value.imageBitmap.height * 4).coerceAtLeast(1)
    }
    private val encodedByUri = LruCache<String, String>(24)

    fun decodeArt(msgId: Int, base64: String): DecodedTrackArt? {
        if (base64.isBlank()) return null
        decodedCache.get(msgId)?.let { return it }
        return runCatching {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val palette = WidgetColorExtractor.extractFromBitmap(bmp)
            DecodedTrackArt(bmp.asImageBitmap(), palette).also { decodedCache.put(msgId, it) }
        }.getOrNull()
    }

    fun loadRawBitmapFromUri(context: Context, uri: Uri, maxDim: Int): Bitmap? = runCatching {
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme == "http" || scheme == "https") {
            val conn = (URL(uri.toString()).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                instanceFollowRedirects = true
            }
            try {
                if (conn.responseCode !in 200..299) return null
                conn.inputStream.use { stream ->
                    val bytes = stream.readBytes()
                    decodeSampledBytes(bytes, maxDim)
                }
            } finally {
                conn.disconnect()
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val longest = maxOf(w, h)
                if (longest > maxDim) {
                    val scale = maxDim.toFloat() / longest.toFloat()
                    decoder.setTargetSize(
                        (w * scale).roundToInt().coerceAtLeast(1),
                        (h * scale).roundToInt().coerceAtLeast(1)
                    )
                }
            }
        } else {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val bytes = stream.readBytes()
                decodeSampledBytes(bytes, maxDim)
            }
        }
    }.getOrNull()

    private fun decodeSampledBytes(bytes: ByteArray, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (longest / sample > maxDim * 2) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun centerCropSquare(src: Bitmap, sidePx: Int): Bitmap {
        val minSide = min(src.width, src.height).coerceAtLeast(1)
        val x0 = (src.width - minSide) / 2
        val y0 = (src.height - minSide) / 2
        val cropped = Bitmap.createBitmap(src, x0, y0, minSide, minSide)
        return if (minSide == sidePx) cropped else Bitmap.createScaledBitmap(cropped, sidePx, sidePx, true)
    }

    /**
     * Кодирует квадратную обложку 128×128 в компактный JPEG Base64 (~4–7 КБ) для отправки в чат.
     */
    fun encodeTrackArtBase64(context: Context, artUri: Uri?): String {
        if (artUri == null) return ""
        val key = artUri.toString()
        encodedByUri.get(key)?.let { return it }
        val bmp = loadRawBitmapFromUri(context, artUri, maxDim = 256) ?: return ""
        val square = centerCropSquare(bmp, 128)
        val baos = ByteArrayOutputStream()
        square.compress(Bitmap.CompressFormat.JPEG, 76, baos)
        var bytes = baos.toByteArray()
        if (bytes.size > 15_000) {
            baos.reset()
            square.compress(Bitmap.CompressFormat.JPEG, 55, baos)
            bytes = baos.toByteArray()
        }
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        encodedByUri.put(key, b64)
        return b64
    }
}

/**
 * Чёткая полноразмерная фоновая обложка текущего трека (без размытия и сжатия) с мягкой вуалью.
 * Используется и на главном экране плеера, и в общем чате при включённом тумблере «Фоновая обложка».
 */
@Composable
fun CrispTrackBackgroundCover(
    artUri: Uri?,
    veilBaseColor: Color,
    centerAlpha: Float = 0.66f,
    edgeAlpha: Float = 0.84f,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Box(modifier = modifier) {
        if (artUri != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(artUri)
                    .crossfade(280)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to veilBaseColor.copy(alpha = edgeAlpha),
                            0.20f to veilBaseColor.copy(alpha = centerAlpha),
                            0.80f to veilBaseColor.copy(alpha = centerAlpha),
                            1.0f to veilBaseColor.copy(alpha = (edgeAlpha + 0.06f).coerceAtMost(0.94f))
                        )
                    )
            )
        }
    }
}

/**
 * WebSocket-клиент реального времени для общего чата Baka Backer (ws://host:8765/).
 */
class GlobalChatSocketClient(
    private val serverAddress: String
) {
    var onConnected: (() -> Unit)? = null
    var onHistory: ((messages: List<GlobalChatMessage>, online: Int, myRole: String) -> Unit)? = null
    var onNewMessage: ((GlobalChatMessage) -> Unit)? = null
    var onDeleted: ((messageId: Int) -> Unit)? = null
    var onOnlineChanged: ((online: Int) -> Unit)? = null
    var onRoleUpdated: ((userId: Int, newRole: String) -> Unit)? = null
    var onMutedOk: ((targetUserId: Int) -> Unit)? = null
    var onChatError: ((code: String, retryAfterSec: Int) -> Unit)? = null
    var onDisconnected: ((reason: String) -> Unit)? = null

    private val random = SecureRandom()
    private val writeLock = Any()
    private val sendExecutor = Executors.newSingleThreadExecutor()

    @Volatile private var socket: Socket? = null
    @Volatile private var outputStream: OutputStream? = null
    @Volatile private var closed = false
    @Volatile private var connected = false

    fun connectAsync() {
        if (closed) return
        val t = Thread({ runLoop() }, "BakaGlobalChat-Reader")
        t.isDaemon = true
        t.start()
    }

    private fun runLoop() {
        val (host, port) = OnlineServerConfig.parseHostPort(serverAddress)
        var reason = "Соединение закрыто"
        try {
            val sock = Socket()
            sock.tcpNoDelay = true
            sock.connect(InetSocketAddress(host, port), 8000)
            sock.soTimeout = 75_000
            if (closed) {
                runCatching { sock.close() }
                return
            }
            val input = BufferedInputStream(sock.getInputStream(), 16384)
            val output = sock.getOutputStream()
            performHandshake(host, port, input, output)

            socket = sock
            outputStream = output
            connected = true
            onConnected?.invoke()

            readFramesLoop(input)
        } catch (e: Exception) {
            if (!closed) {
                reason = when (e) {
                    is java.net.SocketTimeoutException -> "Сервер не отвечает. Возможно, сервер лёг или нет интернета"
                    is java.net.ConnectException -> "Нет связи с сервером. Возможно, сервер лёг или нет интернета"
                    else -> e.message?.takeIf { it.isNotBlank() } ?: "Соединение прервано"
                }
            }
        } finally {
            val intentional = closed
            connected = false
            closed = true
            runCatching { socket?.close() }
            socket = null
            outputStream = null
            runCatching { sendExecutor.shutdownNow() }
            if (!intentional) onDisconnected?.invoke(reason)
        }
    }

    private fun performHandshake(host: String, port: Int, input: BufferedInputStream, output: OutputStream) {
        val keyBytes = ByteArray(16)
        random.nextBytes(keyBytes)
        val wsKey = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
        val req = buildString {
            append("GET / HTTP/1.1\r\n")
            append("Host: $host:$port\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Key: $wsKey\r\n")
            append("Sec-WebSocket-Version: 13\r\n")
            append("User-Agent: BakaBackerAndroid/2.6\r\n\r\n")
        }
        output.write(req.toByteArray(Charsets.US_ASCII))
        output.flush()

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
        val firstLine = headerBuf.toString("ISO-8859-1").lineSequence().firstOrNull().orEmpty()
        if (!firstLine.contains(" 101 ")) throw IOException("Ошибка WebSocket: ${firstLine.take(48)}")
    }

    private fun readFramesLoop(input: InputStream) {
        val fragmented = ByteArrayOutputStream()
        var collecting = false

        while (!closed) {
            val b0 = input.read()
            if (b0 == -1) break
            val b1 = input.read()
            if (b1 == -1) break

            val fin = (b0 and 0x80) != 0
            val opcode = b0 and 0x0F
            val masked = (b1 and 0x80) != 0
            var len = (b1 and 0x7F).toLong()

            if (len == 126L) {
                val ext = readExact(input, 2)
                len = (((ext[0].toInt() and 0xFF) shl 8) or (ext[1].toInt() and 0xFF)).toLong()
            } else if (len == 127L) {
                val ext = readExact(input, 8)
                len = 0L
                for (i in 0 until 8) len = (len shl 8) or (ext[i].toInt() and 0xFF).toLong()
            }
            if (len < 0L || len > 4 * 1024 * 1024L) throw IOException("Слишком большой кадр")

            val maskKey = if (masked) readExact(input, 4) else null
            val payload = if (len > 0L) readExact(input, len.toInt()) else ByteArray(0)
            if (maskKey != null) {
                for (i in payload.indices) {
                    payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                }
            }

            when (opcode) {
                0x8 -> {
                    runCatching { sendRawFrame(0x8, ByteArray(0)) }
                    break
                }
                0x9 -> sendControlAsync(0xA, payload)
                0xA -> Unit
                0x1 -> {
                    if (fin) handleJson(String(payload, Charsets.UTF_8))
                    else {
                        fragmented.reset()
                        fragmented.write(payload)
                        collecting = true
                    }
                }
                0x0 -> if (collecting) {
                    fragmented.write(payload)
                    if (fin) {
                        collecting = false
                        val txt = String(fragmented.toByteArray(), Charsets.UTF_8)
                        fragmented.reset()
                        handleJson(txt)
                    }
                }
            }
        }
    }

    private fun readExact(input: InputStream, count: Int): ByteArray {
        val out = ByteArray(count)
        var off = 0
        while (off < count) {
            val r = input.read(out, off, count - off)
            if (r < 0) throw EOFException("Конец потока")
            off += r
        }
        return out
    }

    private fun parseMsg(obj: JSONObject): GlobalChatMessage {
        return GlobalChatMessage(
            id = obj.optInt("id"),
            userId = obj.optInt("userId"),
            username = obj.optString("username", "Игрок"),
            role = obj.optString("role", ""),
            titleText = obj.optString("titleText", ""),
            titleColor = obj.optString("titleColor", ""),
            body = obj.optString("body", ""),
            replyToId = obj.optInt("replyToId", 0),
            replyUsername = obj.optString("replyUsername", ""),
            replyPreview = obj.optString("replyPreview", ""),
            trackTitle = obj.optString("trackTitle", ""),
            trackArtist = obj.optString("trackArtist", ""),
            trackArt = obj.optString("trackArt", ""),
            createdAt = obj.optLong("createdAt", 0L)
        )
    }

    private fun handleJson(text: String) {
        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return
        when (obj.optString("t")) {
            "chat_history" -> {
                val arr = obj.optJSONArray("messages")
                val list = buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { add(parseMsg(it)) }
                        }
                    }
                }
                onHistory?.invoke(list, obj.optInt("online", 1), obj.optString("myRole", ""))
            }
            "chat_msg" -> obj.optJSONObject("message")?.let { onNewMessage?.invoke(parseMsg(it)) }
            "chat_deleted" -> onDeleted?.invoke(obj.optInt("messageId"))
            "chat_online" -> onOnlineChanged?.invoke(obj.optInt("online", 1))
            "chat_role_updated" -> onRoleUpdated?.invoke(obj.optInt("userId"), obj.optString("role", ""))
            "chat_muted_ok" -> onMutedOk?.invoke(obj.optInt("targetUserId"))
            "chat_error" -> onChatError?.invoke(obj.optString("msg", "error"), obj.optInt("retryAfterSec", 0))
        }
    }

    private fun sendControlAsync(opcode: Int, payload: ByteArray) {
        if (closed || !connected) return
        runCatching { sendExecutor.execute { runCatching { sendRawFrame(opcode, payload) } } }
    }

    private fun sendRawFrame(opcode: Int, payload: ByteArray) {
        synchronized(writeLock) {
            val out = outputStream ?: return
            val len = payload.size
            val header = ByteArrayOutputStream(14)
            header.write(0x80 or (opcode and 0x0F))
            when {
                len < 126 -> header.write(0x80 or len)
                len <= 65535 -> {
                    header.write(0x80 or 126)
                    header.write((len shr 8) and 0xFF)
                    header.write(len and 0xFF)
                }
                else -> {
                    header.write(0x80 or 127)
                    val longLen = len.toLong()
                    for (shift in 56 downTo 0 step 8) header.write(((longLen ushr shift) and 0xFFL).toInt())
                }
            }
            val mask = ByteArray(4)
            random.nextBytes(mask)
            header.write(mask)
            val masked = ByteArray(len)
            for (i in 0 until len) masked[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
            out.write(header.toByteArray())
            if (len > 0) out.write(masked)
            out.flush()
        }
    }

    private fun sendJson(obj: JSONObject) {
        if (closed || !connected) return
        val bytes = obj.toString().toByteArray(Charsets.UTF_8)
        runCatching { sendExecutor.execute { runCatching { sendRawFrame(0x1, bytes) } } }
    }

    fun joinChat(token: String) {
        val obj = JSONObject().put("t", "chat_join").put("limit", 80)
        if (token.isNotBlank()) obj.put("token", token)
        sendJson(obj)
    }

    fun sendMessage(
        token: String,
        body: String,
        titleText: String,
        titleColorHex: String,
        replyToId: Int,
        trackTitle: String,
        trackArtist: String,
        trackArtBase64: String
    ) {
        sendJson(
            JSONObject()
                .put("t", "chat_send")
                .put("token", token)
                .put("body", body)
                .put("titleText", titleText)
                .put("titleColor", titleColorHex)
                .put("replyToId", replyToId)
                .put("trackTitle", trackTitle)
                .put("trackArtist", trackArtist)
                .put("trackArt", trackArtBase64)
        )
    }

    fun deleteMessage(token: String, messageId: Int) {
        sendJson(JSONObject().put("t", "chat_delete").put("token", token).put("messageId", messageId))
    }

    fun muteUser(token: String, targetUserId: Int, minutes: Int = 30) {
        sendJson(
            JSONObject()
                .put("t", "chat_mute")
                .put("token", token)
                .put("targetUserId", targetUserId)
                .put("minutes", minutes)
        )
    }

    fun setModerator(token: String, targetUserId: Int, isModerator: Boolean) {
        sendJson(
            JSONObject()
                .put("t", "chat_set_mod")
                .put("token", token)
                .put("targetUserId", targetUserId)
                .put("isModerator", isModerator)
        )
    }

    fun close() {
        if (closed) return
        val prevOut = outputStream
        val prevSock = socket
        closed = true
        connected = false
        val closer = Thread({
            if (prevOut != null) {
                runCatching {
                    val bytes = JSONObject().put("t", "chat_leave").toString().toByteArray(Charsets.UTF_8)
                    sendRawFrame(0x1, bytes)
                    sendRawFrame(0x8, ByteArray(0))
                }
            }
            runCatching { prevSock?.close() }
            runCatching { sendExecutor.shutdownNow() }
        }, "BakaGlobalChat-Closer")
        closer.isDaemon = true
        closer.start()
    }
}

private val TELEGRAM_NAME_PALETTE = listOf(
    Color(0xFF64B5F6),
    Color(0xFFE57373),
    Color(0xFF81C784),
    Color(0xFFBA68C8),
    Color(0xFFFFB74D),
    Color(0xFF4DD0E1),
    Color(0xFFF06292)
)

private fun telegramAuthorColor(userId: Int, role: String): Color {
    if (role == "owner") return Color(0xFFFFD54F)
    return TELEGRAM_NAME_PALETTE[abs(userId) % TELEGRAM_NAME_PALETTE.size]
}

private fun parseHexColorOrNull(hex: String): Color? {
    if (hex.isBlank()) return null
    return runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()
}

private fun colorToHexRgb(color: Color): String {
    val rgb = color.toArgb() and 0xFFFFFF
    return String.format(Locale.US, "#%06X", rgb)
}

private fun formatChatTime(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    return runCatching {
        SimpleDateFormat("H:mm", Locale.getDefault()).format(Date(epochMs))
    }.getOrDefault("")
}

private fun localizedChatError(code: String, retryAfterSec: Int): String = when (code) {
    "auth_required" -> "Чтобы писать в чат, войдите в аккаунт Baka Backer"
    "chat_slowmode" -> "Не так быстро! Подождите $retryAfterSec сек."
    "user_muted" -> {
        val mins = ((retryAfterSec + 59) / 60).coerceAtLeast(1)
        "Вы в муте ещё ~$mins мин."
    }
    "empty_message" -> "Введите сообщение или прикрепите трек"
    "forbidden", "owner_only" -> "Недостаточно прав для этого действия"
    else -> "Ошибка чата: $code"
}

/**
 * Полноэкранный общий чат в стиле Telegram:
 * - Размытая обложка текущего трека на фоне с мягкой вуалью
 * - Группировка подряд идущих сообщений от одного автора (без повторного ника, плотные отступы,
 *   динамические углы, время и двойные галочки ✓✓ в одну строку)
 * - Ник + цветная пилюля Гача-титула + ADMIN/MOD в одну строку
 * - Квадратная обложка трека в карточке виджет-стиля (с автоцветом WidgetColorExtractor!)
 */
@Composable
fun GlobalChatScreen(
    currentTrack: AudioTrack?,
    isPlaying: Boolean,
    backgroundCoverEnabled: Boolean,
    gachaState: GachaState,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val isGlitch = LocalIsGlitchTheme.current

    LaunchedEffect(Unit) { GlobalLeaderboardManager.ensureLoaded(context) }
    val auth = GlobalLeaderboardManager.authState
    val equippedTitle = remember(gachaState.equippedTitleId) { GachaCatalog.find(gachaState.equippedTitleId) }

    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val bg = MaterialTheme.colorScheme.background
    val surface = MaterialTheme.colorScheme.surface
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onBg = MaterialTheme.colorScheme.onBackground
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    // Превью квадратной обложки при прикреплении текущего трека
    var attachedArtBase64 by remember { mutableStateOf("") }
    var attachedPreviewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }

    var messages by remember { mutableStateOf<List<GlobalChatMessage>>(emptyList()) }
    var onlineCount by remember { mutableIntStateOf(0) }
    var myRole by remember { mutableStateOf("") }
    var isConnected by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>("Подключение к чату...") }
    var reconnectNonce by remember { mutableIntStateOf(0) }

    var inputText by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<GlobalChatMessage?>(null) }
    var attachCurrentTrack by remember { mutableStateOf(false) }
    var selectedMsgForMenu by remember { mutableStateOf<GlobalChatMessage?>(null) }
    var showLoginDialog by remember { mutableStateOf(false) }

    var clientRef by remember { mutableStateOf<GlobalChatSocketClient?>(null) }

    LaunchedEffect(attachCurrentTrack, currentTrack?.albumArtUri) {
        if (attachCurrentTrack && currentTrack != null) {
            val encoded = withContext(Dispatchers.IO) {
                ChatArtCache.encodeTrackArtBase64(context, currentTrack.albumArtUri)
            }
            attachedArtBase64 = encoded
            attachedPreviewBitmap = if (encoded.isNotBlank()) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val b = Base64.decode(encoded, Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap()
                    }.getOrNull()
                }
            } else null
        } else {
            attachedArtBase64 = ""
            attachedPreviewBitmap = null
        }
    }

    DisposableEffect(reconnectNonce, auth.token) {
        val addr = OnlineServerConfig.getServerAddress(context)
        val client = GlobalChatSocketClient(addr)
        clientRef = client
        var active = true

        client.onConnected = {
            client.joinChat(auth.token)
            mainHandler.post {
                if (!active) return@post
                isConnected = true
                statusBanner = null
            }
        }
        client.onHistory = { hist, online, role ->
            mainHandler.post {
                if (!active) return@post
                messages = hist
                onlineCount = online
                myRole = role
                statusBanner = null
                if (hist.isNotEmpty()) {
                    scope.launch { listState.scrollToItem(hist.lastIndex) }
                }
            }
        }
        client.onNewMessage = { msg ->
            mainHandler.post {
                if (!active) return@post
                val nearBottom = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
                    ?.let { it >= (messages.size - 3).coerceAtLeast(0) } ?: true
                messages = (messages + msg).takeLast(150)
                if (nearBottom || msg.userId == auth.userId) {
                    scope.launch {
                        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
                    }
                }
            }
        }
        client.onDeleted = { mid ->
            mainHandler.post {
                if (!active) return@post
                messages = messages.filterNot { it.id == mid }
                if (replyTarget?.id == mid) replyTarget = null
            }
        }
        client.onOnlineChanged = { cnt ->
            mainHandler.post { if (active) onlineCount = cnt }
        }
        client.onRoleUpdated = { uid, newRole ->
            mainHandler.post {
                if (!active) return@post
                messages = messages.map { m -> if (m.userId == uid) m.copy(role = newRole) else m }
                if (uid == auth.userId) myRole = newRole
                Toast.makeText(
                    context,
                    if (newRole == "mod") "Выданы права модератора!" else "Права модератора сняты",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        client.onMutedOk = { _ ->
            mainHandler.post { if (active) Toast.makeText(context, "Пользователь замучен на 30 мин.", Toast.LENGTH_SHORT).show() }
        }
        client.onChatError = { code, retrySec ->
            mainHandler.post { if (active) Toast.makeText(context, localizedChatError(code, retrySec), Toast.LENGTH_SHORT).show() }
        }
        client.onDisconnected = { reason ->
            mainHandler.post {
                if (!active) return@post
                isConnected = false
                statusBanner = "$reason • переподключение..."
                scope.launch {
                    delay(3000L)
                    if (active) reconnectNonce++
                }
            }
        }

        client.connectAsync()

        onDispose {
            active = false
            client.close()
            if (clientRef === client) clientRef = null
        }
    }

    if (showLoginDialog && !auth.isLoggedIn) {
        BakaAccountDialog(
            allowFullManagement = false,
            onDismiss = { showLoginDialog = false },
            onAuthChanged = { reconnectNonce++ }
        )
    }

    selectedMsgForMenu?.let { msg ->
        val isMine = auth.isLoggedIn && msg.userId == auth.userId
        val isOwner = myRole == "owner" || (auth.isLoggedIn && auth.userId == 1)
        val isMod = myRole == "mod"
        val canDelete = isMine || isOwner || (isMod && msg.role != "owner")
        val canMute = !isMine && msg.userId != 1 && (isOwner || (isMod && msg.role.isEmpty()))
        val canToggleMod = isOwner && msg.userId > 1

        AlertDialog(
            onDismissRequest = { selectedMsgForMenu = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(msg.username, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (msg.role == "owner") {
                        ChatRoleBadge("ADMIN", Color(0xFFFFD54F), Color(0xFF1A1400))
                    } else if (msg.role == "mod") {
                        ChatRoleBadge("MOD", primary, onPrimary)
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (auth.isLoggedIn) {
                        ChatActionRow(Icons.AutoMirrored.Rounded.Reply, "Ответить", primary) {
                            replyTarget = msg
                            selectedMsgForMenu = null
                        }
                    }
                    if (msg.body.isNotBlank() || msg.trackTitle.isNotBlank()) {
                        ChatActionRow(Icons.Rounded.ContentCopy, "Копировать текст", onBg) {
                            val toCopy = msg.body.ifBlank { "${msg.trackArtist} — ${msg.trackTitle}" }
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("chat_msg", toCopy))
                            Toast.makeText(context, "Скопировано", Toast.LENGTH_SHORT).show()
                            selectedMsgForMenu = null
                        }
                    }
                    if (canDelete) {
                        ChatActionRow(Icons.Rounded.DeleteOutline, "Удалить сообщение", MaterialTheme.colorScheme.error) {
                            clientRef?.deleteMessage(auth.token, msg.id)
                            selectedMsgForMenu = null
                        }
                    }
                    if (canMute) {
                        ChatActionRow(Icons.Rounded.Block, "Замутить на 30 минут", MaterialTheme.colorScheme.error) {
                            clientRef?.muteUser(auth.token, msg.userId, 30)
                            selectedMsgForMenu = null
                        }
                    }
                    if (canToggleMod) {
                        HorizontalDivider(color = surfaceVariant.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 4.dp))
                        val alreadyMod = msg.role == "mod"
                        ChatActionRow(
                            icon = Icons.Rounded.Shield,
                            label = if (alreadyMod) "Снять права модератора" else "Выдать права модератора",
                            tint = if (alreadyMod) MaterialTheme.colorScheme.error else Color(0xFFFFD54F)
                        ) {
                            clientRef?.setModerator(auth.token, msg.userId, !alreadyMod)
                            selectedMsgForMenu = null
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedMsgForMenu = null }) { Text("Закрыть") }
            }
        )
    }

    fun sendCurrentInput() {
        if (!auth.isLoggedIn) {
            showLoginDialog = true
            return
        }
        val text = inputText.trim()
        val track = if (attachCurrentTrack) currentTrack else null
        if (text.isEmpty() && track == null) return
        val titleText = equippedTitle?.name.orEmpty()
        val titleHex = equippedTitle?.primaryColor?.let(::colorToHexRgb).orEmpty()
        val replyId = replyTarget?.id ?: 0
        val preEncodedArt = attachedArtBase64

        inputText = ""
        replyTarget = null
        attachCurrentTrack = false

        scope.launch {
            val artB64 = if (track != null && preEncodedArt.isBlank()) {
                withContext(Dispatchers.IO) { ChatArtCache.encodeTrackArtBase64(context, track.albumArtUri) }
            } else {
                if (track != null) preEncodedArt else ""
            }
            clientRef?.sendMessage(
                token = auth.token,
                body = text,
                titleText = titleText,
                titleColorHex = titleHex,
                replyToId = replyId,
                trackTitle = track?.title.orEmpty(),
                trackArtist = track?.artist.orEmpty(),
                trackArtBase64 = artB64
            )
        }
    }

    // Фон Telegram: размытая обложка текущего трека + мягкая тёмная вуаль (или градиент темы)
    val darkVeil = Color(0xFF0E0D11)
    val tgHeaderBg = Color(0xFF17151A).copy(alpha = 0.92f)
    val tgInputBarBg = Color(0xFF17151A).copy(alpha = 0.94f)
    val tgIncomingBg = Color(0xFF211E23).copy(alpha = 0.93f)
    val tgOutgoingBg = lerp(Color(0xFF2B2329), primary, 0.34f).copy(alpha = 0.95f)
    val tgTextPrimary = Color(0xFFF3F2F5)
    val tgTextMuted = Color(0xFFA7A2AE)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(darkVeil)
    ) {
        // Чёткая полноразмерная фоновая обложка (без размытия и сжатия) или градиент темы
        if (backgroundCoverEnabled && currentTrack != null) {
            CrispTrackBackgroundCover(
                artUri = currentTrack.albumArtUri,
                veilBaseColor = Color(0xFF0C0A0E),
                centerAlpha = 0.58f,
                edgeAlpha = 0.74f,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                lerp(Color(0xFF101016), primary, 0.12f),
                                Color(0xFF0B0B10),
                                lerp(Color(0xFF110F15), primary, 0.18f)
                            )
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Шапка в стиле Telegram + мини-контрол плеера
            Surface(color = tgHeaderBg, contentColor = tgTextPrimary, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.Close, "Закрыть чат", tint = tgTextPrimary)
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(primary.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Forum, null, tint = primary, modifier = Modifier.size(19.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        ChromaticGlitchText(
                            text = "Общий чат",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = tgTextPrimary,
                            enabled = isGlitch
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (isConnected) "$onlineCount в сети" else "подключение...",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isConnected) primary else tgTextMuted
                            )
                            if (currentTrack != null) {
                                Text(
                                    text = " • ${currentTrack.title}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tgTextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (currentTrack != null) {
                        IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(36.dp)) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Музыка",
                                tint = primary
                            )
                        }
                        IconButton(onClick = onSkipNext, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.SkipNext, "Следующий трек", tint = tgTextMuted)
                        }
                    }
                }
            }

            if (statusBanner != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF141218).copy(alpha = 0.85f))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 1.8.dp, color = primary)
                    Text(statusBanner!!, style = MaterialTheme.typography.labelSmall, color = tgTextPrimary)
                }
            }

            // Лента сообщений Telegram с группировкой подряд идущих сообщений
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (messages.isEmpty() && isConnected) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = tgIncomingBg,
                            contentColor = tgTextPrimary
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 22.dp, vertical = 18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Rounded.Forum, null, tint = primary, modifier = Modifier.size(36.dp))
                                Spacer(Modifier.height(8.dp))
                                Text("В чате пока тихо", color = tgTextPrimary, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Напиши первое сообщение или поделись треком!",
                                    color = tgTextMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        itemsIndexed(messages, key = { _, m -> m.id }) { idx, msg ->
                            val prev = messages.getOrNull(idx - 1)
                            val next = messages.getOrNull(idx + 1)
                            val samePrev = prev != null && prev.userId == msg.userId && (msg.createdAt - prev.createdAt) < 300_000L
                            val sameNext = next != null && next.userId == msg.userId && (next.createdAt - msg.createdAt) < 300_000L
                            val isMine = auth.isLoggedIn && msg.userId == auth.userId

                            if (idx > 0) {
                                Spacer(Modifier.height(if (samePrev) 2.5.dp else 9.dp))
                            }

                            TelegramMessageRow(
                                msg = msg,
                                isMine = isMine,
                                isFirstInGroup = !samePrev,
                                isLastInGroup = !sameNext,
                                primary = primary,
                                onPrimary = onPrimary,
                                incomingBg = tgIncomingBg,
                                outgoingBg = tgOutgoingBg,
                                textPrimary = tgTextPrimary,
                                textMuted = tgTextMuted,
                                onClick = { selectedMsgForMenu = msg }
                            )
                        }
                    }
                }
            }

            // Нижняя панель ввода в стиле Telegram
            Surface(color = tgInputBarBg, contentColor = tgTextPrimary, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (replyTarget != null) {
                        val rt = replyTarget!!
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(primary.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(2.5.dp)
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(primary)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rt.username, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = primary)
                                Text(
                                    text = rt.body.ifBlank { "🎵 ${rt.trackTitle}" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tgTextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { replyTarget = null }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Rounded.Close, "Отменить ответ", tint = tgTextMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    // Превью прикреплённого трека с квадратной обложкой
                    if (attachCurrentTrack && currentTrack != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF252129))
                                .border(1.dp, primary.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(primary.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (attachedPreviewBitmap != null) {
                                    Image(
                                        bitmap = attachedPreviewBitmap!!,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(Icons.Rounded.MusicNote, null, tint = primary, modifier = Modifier.size(18.dp))
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentTrack.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = tgTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = currentTrack.artist,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tgTextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { attachCurrentTrack = false }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Rounded.Close, "Убрать трек", tint = tgTextMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    if (auth.isLoggedIn) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (currentTrack != null) {
                                IconButton(
                                    onClick = { attachCurrentTrack = !attachCurrentTrack },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(if (attachCurrentTrack) primary else Color(0xFF26232B))
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MusicNote,
                                        contentDescription = "Поделиться текущим треком",
                                        tint = if (attachCurrentTrack) onPrimary else primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = inputText,
                                onValueChange = { inputText = it.take(400) },
                                placeholder = { Text("Сообщение", color = tgTextMuted, fontSize = 14.sp) },
                                maxLines = 4,
                                shape = RoundedCornerShape(22.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = tgTextPrimary,
                                    unfocusedTextColor = tgTextPrimary,
                                    focusedContainerColor = Color(0xFF232028),
                                    unfocusedContainerColor = Color(0xFF232028),
                                    focusedBorderColor = primary.copy(alpha = 0.6f),
                                    unfocusedBorderColor = Color.Transparent,
                                    cursorColor = primary
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            val canSend = isConnected && (inputText.isNotBlank() || (attachCurrentTrack && currentTrack != null))
                            IconButton(
                                onClick = ::sendCurrentInput,
                                enabled = canSend,
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(if (canSend) primary else Color(0xFF26232B))
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = "Отправить",
                                    tint = if (canSend) onPrimary else tgTextMuted,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF232028))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Войдите в аккаунт Baka Backer, чтобы писать в чат",
                                style = MaterialTheme.typography.bodySmall,
                                color = tgTextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            FilledTonalButton(onClick = { showLoginDialog = true }) {
                                Text("Войти", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelegramMessageRow(
    msg: GlobalChatMessage,
    isMine: Boolean,
    isFirstInGroup: Boolean,
    isLastInGroup: Boolean,
    primary: Color,
    onPrimary: Color,
    incomingBg: Color,
    outgoingBg: Color,
    textPrimary: Color,
    textMuted: Color,
    onClick: () -> Unit
) {
    val authorColor = telegramAuthorColor(msg.userId, msg.role)
    val bubbleShape = if (isMine) {
        RoundedCornerShape(
            topStart = 18.dp,
            bottomStart = 18.dp,
            topEnd = if (isFirstInGroup) 18.dp else 6.dp,
            bottomEnd = if (isLastInGroup) 4.dp else 6.dp
        )
    } else {
        RoundedCornerShape(
            topEnd = 18.dp,
            bottomEnd = 18.dp,
            topStart = if (isFirstInGroup) 18.dp else 6.dp,
            bottomStart = if (isLastInGroup) 4.dp else 6.dp
        )
    }
    val bubbleBg = if (isMine) outgoingBg else incomingBg
    val timeText = formatChatTime(msg.createdAt)
    val timeTint = if (isMine) Color(0xFFD6C7CE) else textMuted

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        if (!isMine) {
            if (isLastInGroup) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(authorColor.copy(alpha = 0.24f))
                        .border(1.dp, authorColor.copy(alpha = 0.55f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = msg.username.firstOrNull()?.uppercase() ?: "?",
                        color = authorColor,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp
                    )
                }
            } else {
                Spacer(Modifier.width(32.dp))
            }
            Spacer(Modifier.width(6.dp))
        }

        Surface(
            shape = bubbleShape,
            color = bubbleBg,
            contentColor = textPrimary,
            modifier = Modifier
                .widthIn(min = 78.dp, max = 292.dp)
                .clip(bubbleShape)
                .clickable(onClick = onClick)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Заголовок только у первого чужого сообщения в группе — в ОДНУ строку как в Telegram!
                if (!isMine && isFirstInGroup) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = msg.username,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = authorColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (msg.role == "owner") {
                            ChatRoleBadge("ADMIN", Color(0xFFFFD54F), Color(0xFF1A1400))
                        } else if (msg.role == "mod") {
                            ChatRoleBadge("MOD", primary, onPrimary)
                        }
                        if (msg.titleText.isNotBlank()) {
                            val tColor = parseHexColorOrNull(msg.titleColor) ?: Color(0xFF66BB6A)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(tColor.copy(alpha = 0.22f))
                                    .padding(horizontal = 7.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = msg.titleText,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = tColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Цитата ответа (Reply) в стиле Telegram
                if (msg.replyToId > 0 && msg.replyUsername.isNotBlank()) {
                    val replyAccent = if (isMine) Color(0xFFFFB4B4) else Color(0xFFE57373)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(replyAccent.copy(alpha = 0.14f))
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(36.dp)
                                .background(replyAccent)
                        )
                        Spacer(Modifier.width(7.dp))
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            Text(
                                text = msg.replyUsername,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = replyAccent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = msg.replyPreview,
                                fontSize = 12.sp,
                                color = textPrimary.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Виджет-карточка трека с квадратной обложкой и адаптивным цветом!
                if (msg.trackTitle.isNotBlank()) {
                    ChatWidgetTrackCard(
                        msgId = msg.id,
                        trackTitle = msg.trackTitle,
                        trackArtist = msg.trackArtist,
                        trackArtBase64 = msg.trackArt,
                        fallbackAccent = primary,
                        fallbackOnAccent = onPrimary
                    )
                }

                // Текст + встроенное время (и ✓✓ для своих) в одну строку для коротких фраз как в Telegram
                val shortSingleLine = msg.body.isNotBlank() && msg.body.length <= 24 && !msg.body.contains('\n')
                if (shortSingleLine) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = msg.body,
                            fontSize = 14.5.sp,
                            lineHeight = 19.sp,
                            color = textPrimary,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        TelegramTimeStamp(timeText = timeText, isMine = isMine, tint = timeTint, checkTint = primary)
                    }
                } else {
                    if (msg.body.isNotBlank()) {
                        Text(
                            text = msg.body,
                            fontSize = 14.5.sp,
                            lineHeight = 19.sp,
                            color = textPrimary
                        )
                    }
                    Row(
                        modifier = Modifier.align(Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TelegramTimeStamp(timeText = timeText, isMine = isMine, tint = timeTint, checkTint = primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun TelegramTimeStamp(
    timeText: String,
    isMine: Boolean,
    tint: Color,
    checkTint: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = timeText,
            fontSize = 11.sp,
            color = tint
        )
        if (isMine) {
            Icon(
                imageVector = Icons.Rounded.DoneAll,
                contentDescription = null,
                tint = lerp(checkTint, Color.White, 0.25f),
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

/**
 * Карточка трека в стиле виджета Baka Backer:
 * квадратная скруглённая обложка 56×56 + адаптивный цвет карточки от обложки через WidgetColorExtractor!
 */
@Composable
private fun ChatWidgetTrackCard(
    msgId: Int,
    trackTitle: String,
    trackArtist: String,
    trackArtBase64: String,
    fallbackAccent: Color,
    fallbackOnAccent: Color
) {
    val decoded = remember(msgId, trackArtBase64) {
        ChatArtCache.decodeArt(msgId, trackArtBase64)
    }
    val pal = decoded?.palette
    val cardBg = pal?.let { Color(it.cardBg) } ?: Color(0xFF1A1820)
    val fgPrimary = pal?.let { Color(it.fgPrimary) } ?: Color.White
    val fgSecondary = pal?.let { Color(it.fgSecondary) } ?: Color(0xFFB8B4C2)
    val placeholderBg = pal?.let { Color(it.coverPlaceholderBg) } ?: fallbackAccent.copy(alpha = 0.25f)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cardBg,
        contentColor = fgPrimary,
        border = BorderStroke(1.dp, fgPrimary.copy(alpha = 0.16f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Квадратная скруглённая обложка как в виджете плеера!
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(placeholderBg),
                contentAlignment = Alignment.Center
            ) {
                if (decoded != null) {
                    Image(
                        bitmap = decoded.imageBitmap,
                        contentDescription = trackTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = if (placeholderBg.luminance() > 0.5f) Color.Black else fallbackOnAccent,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.MusicNote, null, tint = fgSecondary, modifier = Modifier.size(11.dp))
                    Text(
                        text = "СЕЙЧАС СЛУШАЮ",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        color = fgSecondary
                    )
                }
                Text(
                    text = trackTitle,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = fgPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (trackArtist.isNotBlank()) {
                    Text(
                        text = trackArtist,
                        fontSize = 11.5.sp,
                        color = fgSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatRoleBadge(label: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(bg)
            .padding(horizontal = 5.dp, vertical = 1.dp)
    ) {
        Text(text = label, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, color = fg)
    }
}

@Composable
private fun ChatActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, color = tint, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

/**
 * Анимированная FAB-кнопка Касане Тето справа снизу:
 * Все 3 кнопки строго отцентрированы по единой вертикальной оси (52dp слот),
 * а косички-дрели пружинно уезжают вверх и идеально симметрично обрамляют кнопку «Чат» с обеих сторон!
 */
@Composable
fun TetoSpeedDialFab(
    expanded: Boolean,
    isGlitchTheme: Boolean,
    onToggleExpanded: () -> Unit,
    onOpenGames: () -> Unit,
    onOpenChat: () -> Unit,
    unreadChatCount: Int = 0,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val density = LocalDensity.current

    val progress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.64f, stiffness = 360f),
        label = "teto_fab_expand"
    )

    val gamesOffsetPx = with(density) { -60.dp.toPx() }
    val chatOffsetPx = with(density) { -114.dp.toPx() }
    val drillLiftPx = with(density) { -114.dp.toPx() }
    val drillSpreadPx = with(density) { 15.dp.toPx() }

    val drillTint = lerp(onPrimary, primary, (progress * 1.4f).coerceIn(0f, 1f))
    val fabShape = RoundedCornerShape(16.dp)
    val miniShape = RoundedCornerShape(14.dp)

    // Дополнительный правый отступ (14.dp), чтобы правая косичка не обрезалась у края экрана!
    Box(
        modifier = modifier.padding(end = 10.dp),
        contentAlignment = Alignment.BottomEnd
    ) {
        // 1. Нижний слой: Главная кнопка с головой Тето (строго 52x52) + красный бейдж непрочитанных
        Box(modifier = Modifier.size(52.dp)) {
            Surface(
                shape = fabShape,
                color = primary,
                contentColor = onPrimary,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .size(52.dp)
                    .chromaticSplitShape(isGlitchTheme, fabShape, offsetDp = 2.2.dp)
                    .clip(fabShape)
                    .clickable(onClick = onToggleExpanded)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Image(
                        painter = painterResource(R.drawable.ic_teto_fab_head),
                        contentDescription = if (expanded) "Свернуть меню" else "Открыть меню игр и чата",
                        colorFilter = ColorFilter.tint(onPrimary),
                        modifier = Modifier
                            .size(44.dp)
                            .graphicsLayer {
                                val headScale = 1f + 0.05f * progress
                                scaleX = headScale
                                scaleY = headScale
                            }
                    )
                }
            }
            if (unreadChatCount > 0 && progress < 0.25f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .graphicsLayer {
                            translationX = 4.dp.toPx()
                            translationY = -4.dp.toPx()
                            alpha = (1f - progress * 4f).coerceIn(0f, 1f)
                        }
                        .clip(CircleShape)
                        .background(Color(0xFFEF4444))
                        .border(1.5.dp, surface, CircleShape)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (unreadChatCount > 99) "99+" else "$unreadChatCount",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                        maxLines = 1
                    )
                }
            }
        }

        // 2. Средний слой: Косички-дрели Тето (над головой Тето в покое, и РОВНО симметрично за боками кнопки «Чат» в раскрытом виде!)
        Box(
            modifier = Modifier.size(52.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.ic_teto_fab_drill_left),
                contentDescription = null,
                colorFilter = ColorFilter.tint(drillTint),
                modifier = Modifier
                    .size(44.dp)
                    .graphicsLayer {
                        translationY = drillLiftPx * progress
                        translationX = -drillSpreadPx * progress
                        rotationZ = -8f * progress
                        val sc = 1f - 0.04f * progress
                        scaleX = sc
                        scaleY = sc
                    }
            )
            Image(
                painter = painterResource(R.drawable.ic_teto_fab_drill_right),
                contentDescription = null,
                colorFilter = ColorFilter.tint(drillTint),
                modifier = Modifier
                    .size(44.dp)
                    .graphicsLayer {
                        translationY = drillLiftPx * progress
                        translationX = drillSpreadPx * progress
                        rotationZ = 8f * progress
                        val sc = 1f - 0.04f * progress
                        scaleX = sc
                        scaleY = sc
                    }
            )
        }

        // 3. Верхний слой: Кнопка «Игры» (центрирована в 52dp слоте!)
        if (progress > 0.02f) {
            val gamesAlpha = ((progress - 0.02f) / 0.98f).coerceIn(0f, 1f)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(52.dp)
                    .graphicsLayer {
                        translationY = gamesOffsetPx * progress
                        alpha = gamesAlpha
                        val sc = 0.62f + 0.38f * progress
                        scaleX = sc
                        scaleY = sc
                    }
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = surface,
                    tonalElevation = 4.dp,
                    shadowElevation = 4.dp,
                    border = BorderStroke(1.dp, primary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = expanded, onClick = onOpenGames)
                ) {
                    Text(
                        text = "Игры",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Box(modifier = Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                    Surface(
                        shape = miniShape,
                        color = primary,
                        contentColor = onPrimary,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .size(46.dp)
                            .chromaticSplitShape(isGlitchTheme, miniShape, offsetDp = 1.8.dp)
                            .clip(miniShape)
                            .clickable(enabled = expanded, onClick = onOpenGames)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SportsEsports,
                                contentDescription = "Игры",
                                tint = onPrimary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
            }
        }

        // 4. Верхний слой: Кнопка «Чат» (центрирована в 52dp слоте, подпись отодвинута левее левой косички!)
        if (progress > 0.02f) {
            val chatAlpha = ((progress - 0.08f) / 0.92f).coerceIn(0f, 1f)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(52.dp)
                    .graphicsLayer {
                        translationY = chatOffsetPx * progress
                        alpha = chatAlpha
                        val sc = 0.58f + 0.42f * progress
                        scaleX = sc
                        scaleY = sc
                    }
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = surface,
                    tonalElevation = 4.dp,
                    shadowElevation = 4.dp,
                    border = BorderStroke(1.dp, primary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = expanded, onClick = onOpenChat)
                ) {
                    Text(
                        text = "Чат",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                // Запас 22.dp слева от 52dp слота, чтобы левая косичка красиво выглядывала между кнопкой «Чат» и подписью!
                Spacer(Modifier.width(22.dp))
                Box(modifier = Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                    Surface(
                        shape = miniShape,
                        color = primary,
                        contentColor = onPrimary,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .size(46.dp)
                            .chromaticSplitShape(isGlitchTheme, miniShape, offsetDp = 1.8.dp)
                            .clip(miniShape)
                            .clickable(enabled = expanded, onClick = onOpenChat)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Forum,
                                contentDescription = "Чат",
                                tint = onPrimary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                    if (unreadChatCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444))
                                .border(1.5.dp, surface, CircleShape)
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (unreadChatCount > 99) "99+" else "$unreadChatCount",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}
