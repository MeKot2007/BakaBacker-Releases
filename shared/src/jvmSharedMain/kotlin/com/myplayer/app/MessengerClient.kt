package com.myplayer.app

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class MessengerHttpResult(
    val statusCode: Int,
    val json: JSONObject?
) {
    val isOk: Boolean get() = statusCode in 200..299 && json?.optBoolean("ok", false) == true
    val errorCode: String get() = json?.optString("error", "")?.ifBlank { "network_error" } ?: "network_error"
}

data class MediaUploadResult(
    val ok: Boolean,
    val mediaId: String = "",
    val url: String = "",
    val sizeBytes: Long = 0L,
    val error: String = ""
)

/**
 * Лёгкий сетевой слой мессенджера без сторонних зависимостей:
 * - HTTP/1.1 JSON API поверх java.net.Socket
 * - Потоковая загрузка медиа (чанки по 64 КБ, до 115 МБ FLAC без нагрузки на ОЗУ)
 * - Реалтайм-канал RFC 6455 WebSocket на том же порту 8765 с автопереподключением
 */
class MessengerClient(
    private val serverAddress: String = OnlineServerConfig.DEFAULT_SERVER_ADDRESS
) {
    var onConnectionState: ((MessengerConnectionState) -> Unit)? = null
    var onWsEvent: ((JSONObject) -> Unit)? = null

    private val wsExecutor = Executors.newSingleThreadExecutor()
    private val wsWriteExecutor = Executors.newSingleThreadExecutor()
    private val rng = SecureRandom()
    private val running = AtomicBoolean(false)

    @Volatile
    private var currentToken: String = ""

    @Volatile
    private var wsSocket: Socket? = null

    @Volatile
    private var wsOut: OutputStream? = null

    // ==================== HTTP JSON API ====================

    suspend fun getJson(path: String, token: String = ""): MessengerHttpResult = withContext(Dispatchers.IO) {
        httpRequest("GET", path, token, null)
    }

    suspend fun postJson(path: String, body: JSONObject, token: String = ""): MessengerHttpResult =
        withContext(Dispatchers.IO) {
            httpRequest("POST", path, token, body.toString())
        }

    private fun httpRequest(
        method: String,
        path: String,
        token: String,
        bodyJson: String?,
        timeoutMs: Int = 9_000
    ): MessengerHttpResult {
        val (host, port) = OnlineServerConfig.parseHostPort(serverAddress)
        var sock: Socket? = null
        return try {
            sock = Socket()
            sock.connect(InetSocketAddress(host, port), timeoutMs)
            sock.soTimeout = timeoutMs
            val bodyBytes = bodyJson?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
            val sb = StringBuilder()
            sb.append("$method $path HTTP/1.1\r\n")
            sb.append("Host: $host:$port\r\n")
            sb.append("Accept: application/json\r\n")
            if (token.isNotBlank()) {
                sb.append("Authorization: Bearer $token\r\n")
            }
            if (bodyJson != null) {
                sb.append("Content-Type: application/json; charset=utf-8\r\n")
                sb.append("Content-Length: ${bodyBytes.size}\r\n")
            }
            sb.append("Connection: close\r\n\r\n")

            val out = sock.getOutputStream()
            out.write(sb.toString().toByteArray(Charsets.US_ASCII))
            if (bodyBytes.isNotEmpty()) out.write(bodyBytes)
            out.flush()

            readHttpJsonResponse(BufferedInputStream(sock.getInputStream()))
        } catch (_: Exception) {
            MessengerHttpResult(0, null)
        } finally {
            runCatching { sock?.close() }
        }
    }

    /**
     * Потоковая бинарная загрузка файла (фото, аватар или FLAC до 115 МБ) напрямую из InputStream
     * чанками по 64 КБ без загрузки файла целиком в память.
     */
    suspend fun uploadMediaStream(
        token: String,
        kind: String,
        filename: String,
        mime: String,
        contentLength: Long,
        streamProvider: () -> InputStream?,
        chatId: Int = 0,
        onProgress: (Float) -> Unit = {}
    ): MediaUploadResult = withContext(Dispatchers.IO) {
        if (contentLength <= 0L) return@withContext MediaUploadResult(false, error = "empty_file")
        val (host, port) = OnlineServerConfig.parseHostPort(serverAddress)
        val encName = URLEncoder.encode(filename.ifBlank { "$kind.bin" }, "UTF-8")
        val path = "/api/media/upload?kind=$kind&filename=$encName&chatId=$chatId"
        var sock: Socket? = null
        try {
            val stream = streamProvider() ?: return@withContext MediaUploadResult(false, error = "cannot_open_file")
            stream.use { input ->
                sock = Socket()
                sock!!.connect(InetSocketAddress(host, port), 15_000)
                sock!!.soTimeout = 90_000
                val out = sock!!.getOutputStream()
                val header = buildString {
                    append("POST $path HTTP/1.1\r\n")
                    append("Host: $host:$port\r\n")
                    append("Authorization: Bearer $token\r\n")
                    append("Content-Type: $mime\r\n")
                    append("Content-Length: $contentLength\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(header.toByteArray(Charsets.US_ASCII))
                val buf = ByteArray(65_536)
                var sent = 0L
                var lastReported = -1f
                while (sent < contentLength) {
                    val toRead = minOf(buf.size.toLong(), contentLength - sent).toInt()
                    val n = input.read(buf, 0, toRead)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    sent += n
                    val frac = (sent.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f)
                    if (frac - lastReported >= 0.02f || frac >= 1f) {
                        lastReported = frac
                        onProgress(frac)
                    }
                }
                out.flush()

                val resp = readHttpJsonResponse(BufferedInputStream(sock!!.getInputStream()))
                if (resp.isOk && resp.json != null) {
                    MediaUploadResult(
                        ok = true,
                        mediaId = resp.json.optString("mediaId", ""),
                        url = resp.json.optString("url", ""),
                        sizeBytes = resp.json.optLong("sizeBytes", sent)
                    )
                } else {
                    MediaUploadResult(false, error = resp.errorCode)
                }
            }
        } catch (e: Exception) {
            MediaUploadResult(false, error = e.message ?: "upload_failed")
        } finally {
            runCatching { sock?.close() }
        }
    }

    /**
     * Потоковое скачивание оригинального файла (аудио FLAC или фото) с сервера прямо в OutputStream
     * чанками по 64 КБ без загрузки файла в ОЗУ. Возвращает (успех, Content-Type).
     */
    suspend fun downloadMediaToStream(
        relativeOrFullUrl: String,
        output: OutputStream
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val (host, port) = OnlineServerConfig.parseHostPort(serverAddress)
        val path = if (relativeOrFullUrl.startsWith("http://") || relativeOrFullUrl.startsWith("https://")) {
            val idx = relativeOrFullUrl.indexOf("/api/")
            if (idx >= 0) relativeOrFullUrl.substring(idx) else "/api/media/$relativeOrFullUrl"
        } else if (relativeOrFullUrl.startsWith("/")) {
            relativeOrFullUrl
        } else {
            "/api/media/$relativeOrFullUrl"
        }
        var sock: Socket? = null
        try {
            sock = Socket()
            sock.connect(InetSocketAddress(host, port), 15_000)
            sock.soTimeout = 90_000
            val req = "GET $path HTTP/1.1\r\nHost: $host:$port\r\nConnection: close\r\n\r\n"
            val out = sock.getOutputStream()
            out.write(req.toByteArray(Charsets.US_ASCII))
            out.flush()

            val input = BufferedInputStream(sock.getInputStream())
            val headerBuf = ByteArrayOutputStream()
            var state = 0
            while (true) {
                val b = input.read()
                if (b < 0) break
                headerBuf.write(b)
                state = when {
                    state == 0 && b == '\r'.code -> 1
                    state == 1 && b == '\n'.code -> 2
                    state == 2 && b == '\r'.code -> 3
                    state == 3 && b == '\n'.code -> 4
                    b == '\r'.code -> 1
                    else -> 0
                }
                if (state == 4 || headerBuf.size() > 16_384) break
            }
            val headerStr = headerBuf.toString(Charsets.ISO_8859_1.name())
            val lines = headerStr.split("\r\n")
            val statusCode = lines.firstOrNull()?.split(" ")?.getOrNull(1)?.toIntOrNull() ?: 0
            if (statusCode !in 200..299) return@withContext false to ""
            var contentType = "application/octet-stream"
            var contentLen = -1L
            for (i in 1 until lines.size) {
                val line = lines[i]
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val k = line.substring(0, colon).trim()
                    val v = line.substring(colon + 1).trim()
                    if (k.equals("Content-Type", ignoreCase = true)) contentType = v.substringBefore(';').trim()
                    if (k.equals("Content-Length", ignoreCase = true)) contentLen = v.toLongOrNull() ?: -1L
                }
            }
            val buf = ByteArray(65_536)
            var remaining = contentLen
            while (true) {
                val toRead = if (remaining >= 0L) minOf(buf.size.toLong(), remaining).toInt() else buf.size
                if (toRead <= 0) break
                val n = input.read(buf, 0, toRead)
                if (n <= 0) break
                output.write(buf, 0, n)
                if (remaining >= 0L) remaining -= n
            }
            output.flush()
            true to contentType
        } catch (_: Exception) {
            false to ""
        } finally {
            runCatching { sock?.close() }
        }
    }

    private fun readHttpJsonResponse(input: BufferedInputStream): MessengerHttpResult {
        val headerBuf = ByteArrayOutputStream()
        var state = 0
        while (true) {
            val b = input.read()
            if (b < 0) break
            headerBuf.write(b)
            state = when {
                state == 0 && b == '\r'.code -> 1
                state == 1 && b == '\n'.code -> 2
                state == 2 && b == '\r'.code -> 3
                state == 3 && b == '\n'.code -> 4
                b == '\r'.code -> 1
                else -> 0
            }
            if (state == 4) break
            if (headerBuf.size() > 16_384) break
        }
        val headerStr = headerBuf.toString(Charsets.ISO_8859_1.name())
        val lines = headerStr.split("\r\n")
        val statusCode = lines.firstOrNull()?.split(" ")?.getOrNull(1)?.toIntOrNull() ?: 0
        var contentLen = -1
        for (i in 1 until lines.size) {
            val line = lines[i]
            val idx = line.indexOf(':')
            if (idx > 0 && line.substring(0, idx).trim().equals("Content-Length", ignoreCase = true)) {
                contentLen = line.substring(idx + 1).trim().toIntOrNull() ?: -1
            }
        }
        val bodyBytes = if (contentLen >= 0) {
            val arr = ByteArray(contentLen)
            var off = 0
            while (off < contentLen) {
                val n = input.read(arr, off, contentLen - off)
                if (n <= 0) break
                off += n
            }
            arr.copyOf(off)
        } else {
            val baos = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                baos.write(buf, 0, n)
                if (baos.size() > 2_000_000) break
            }
            baos.toByteArray()
        }
        val json = runCatching { JSONObject(String(bodyBytes, Charsets.UTF_8)) }.getOrNull()
        return MessengerHttpResult(statusCode, json)
    }

    // ==================== High-level Messenger Endpoints ====================

    suspend fun fetchChats(token: String): MessengerHttpResult =
        getJson("/api/messenger/chats", token)

    suspend fun fetchMessages(token: String, chatId: Int, beforeId: Int = 0, limit: Int = 50): MessengerHttpResult =
        getJson("/api/messenger/messages?chatId=$chatId&beforeId=$beforeId&limit=$limit", token)

    suspend fun searchUsers(token: String, query: String): MessengerHttpResult {
        val enc = withContext(Dispatchers.IO) { URLEncoder.encode(query.trim(), "UTF-8") }
        return getJson("/api/messenger/users/search?q=$enc", token)
    }

    suspend fun fetchProfile(token: String, userId: Int = 0): MessengerHttpResult =
        getJson("/api/messenger/profile?userId=$userId", token)

    suspend fun updateProfile(token: String, bio: String?, avatarHash: String?): MessengerHttpResult =
        postJson(
            "/api/messenger/profile",
            JSONObject().apply {
                if (bio != null) put("bio", bio)
                if (avatarHash != null) put("avatarHash", avatarHash)
            },
            token
        )

    suspend fun openDirectChat(token: String, targetUserId: Int): MessengerHttpResult =
        postJson("/api/messenger/chats/direct", JSONObject().put("targetUserId", targetUserId), token)

    suspend fun createGroupChat(token: String, title: String, memberIds: List<Int>): MessengerHttpResult =
        postJson(
            "/api/messenger/chats/group",
            JSONObject().apply {
                put("title", title)
                put("memberIds", JSONArray(memberIds))
            },
            token
        )

    suspend fun updateGroupChat(
        token: String,
        chatId: Int,
        action: String,
        title: String? = null,
        targetUserId: Int? = null
    ): MessengerHttpResult = postJson(
        "/api/messenger/chats/group/update",
        JSONObject().apply {
            put("chatId", chatId)
            put("action", action)
            if (title != null) put("title", title)
            if (targetUserId != null) put("targetUserId", targetUserId)
        },
        token
    )

    suspend fun fetchChatMembers(token: String, chatId: Int): MessengerHttpResult =
        getJson("/api/messenger/chats/members?chatId=$chatId", token)

    suspend fun updateChatPrefs(
        token: String,
        chatId: Int,
        pinned: Boolean? = null,
        muted: Boolean? = null,
        leaveOrClear: Boolean = false
    ): MessengerHttpResult = postJson(
        "/api/messenger/chats/prefs",
        JSONObject().apply {
            put("chatId", chatId)
            if (pinned != null) put("pinned", pinned)
            if (muted != null) put("muted", muted)
            if (leaveOrClear) put("leaveOrClear", true)
        },
        token
    )

    suspend fun sendMessage(token: String, message: MessengerMessage): MessengerHttpResult =
        postJson(
            "/api/messenger/messages/send",
            JSONObject().apply {
                put("chatId", message.chatId)
                put("clientMsgId", message.clientMsgId)
                put("kind", message.kind.wire)
                put("text", message.text)
                put("payload", MessengerCodec.buildPayloadJson(message))
                if (message.replyToId > 0) put("replyToId", message.replyToId)
                if (message.forwardedFromUsername.isNotBlank()) put("forwardedFromUsername", message.forwardedFromUsername)
                if (message.titleText.isNotBlank()) put("titleText", message.titleText)
                if (message.titleColor.isNotBlank()) put("titleColor", message.titleColor)
            },
            token
        )

    suspend fun editMessage(token: String, messageId: Int, newText: String): MessengerHttpResult =
        postJson(
            "/api/messenger/messages/edit",
            JSONObject().apply {
                put("messageId", messageId)
                put("text", newText)
            },
            token
        )

    suspend fun deleteMessage(token: String, messageId: Int, forEveryone: Boolean): MessengerHttpResult =
        postJson(
            "/api/messenger/messages/delete",
            JSONObject().apply {
                put("messageId", messageId)
                put("forEveryone", forEveryone)
            },
            token
        )

    suspend fun toggleReaction(token: String, messageId: Int, emoji: String): MessengerHttpResult =
        postJson(
            "/api/messenger/messages/react",
            JSONObject().apply {
                put("messageId", messageId)
                put("emoji", emoji)
            },
            token
        )

    suspend fun markRead(token: String, chatId: Int, upToMessageId: Int): MessengerHttpResult =
        postJson(
            "/api/messenger/messages/read",
            JSONObject().apply {
                put("chatId", chatId)
                put("upToMessageId", upToMessageId)
            },
            token
        )

    suspend fun muteGlobalChatUser(token: String, targetUserId: Int, minutes: Int = 30): MessengerHttpResult =
        postJson(
            "/api/messenger/chat/mute",
            JSONObject().apply {
                put("targetUserId", targetUserId)
                put("minutes", minutes)
            },
            token
        )

    // ==================== WebSocket Push Channel (auto-reconnect) ====================

    fun startRealtime(token: String) {
        val tokenChanged = currentToken != token
        currentToken = token
        if (running.compareAndSet(false, true)) {
            wsExecutor.execute { realtimeLoop() }
        } else if (tokenChanged) {
            sendWsJson(JSONObject().put("t", "msg_auth").put("token", token))
        }
    }

    fun stopRealtime() {
        running.set(false)
        runCatching { wsSocket?.close() }
        wsSocket = null
        wsOut = null
    }

    fun sendTyping(chatId: Int, isTyping: Boolean) {
        sendWsJson(
            JSONObject()
                .put("t", "msg_typing")
                .put("chatId", chatId)
                .put("isTyping", isTyping)
        )
    }

    private fun sendWsJson(obj: JSONObject) {
        val raw = obj.toString().toByteArray(Charsets.UTF_8)
        wsWriteExecutor.execute {
            val out = wsOut ?: return@execute
            try {
                writeMaskedWsFrame(out, 0x1, raw)
            } catch (_: Exception) {
                runCatching { wsSocket?.close() }
            }
        }
    }

    private fun realtimeLoop() {
        var backoffMs = 1500L
        while (running.get()) {
            onConnectionState?.invoke(MessengerConnectionState.CONNECTING)
            var sock: Socket? = null
            try {
                val (host, port) = OnlineServerConfig.parseHostPort(serverAddress)
                sock = Socket()
                sock.connect(InetSocketAddress(host, port), 8_000)
                sock.soTimeout = 75_000
                wsSocket = sock
                val out = sock.getOutputStream()
                val inp = BufferedInputStream(sock.getInputStream())

                val keyBytes = ByteArray(16).also { rng.nextBytes(it) }
                val wsKey = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
                val req = "GET / HTTP/1.1\r\n" +
                    "Host: $host:$port\r\n" +
                    "Upgrade: websocket\r\n" +
                    "Connection: Upgrade\r\n" +
                    "Sec-WebSocket-Key: $wsKey\r\n" +
                    "Sec-WebSocket-Version: 13\r\n\r\n"
                out.write(req.toByteArray(Charsets.US_ASCII))
                out.flush()

                val statusLine = readHeaderUntilEnd(inp)
                if (!statusLine.contains("101")) {
                    throw IOException("WS handshake failed: $statusLine")
                }

                wsOut = out
                backoffMs = 1500L
                writeMaskedWsFrame(
                    out,
                    0x1,
                    JSONObject().put("t", "msg_auth").put("token", currentToken).toString().toByteArray(Charsets.UTF_8)
                )
                onConnectionState?.invoke(MessengerConnectionState.CONNECTED)

                while (running.get() && !sock.isClosed) {
                    val (op, payload) = readServerWsFrame(inp)
                    when (op) {
                        0x8 -> break
                        0x9 -> writeMaskedWsFrame(out, 0xA, payload)
                        0x1 -> {
                            val obj = runCatching { JSONObject(String(payload, Charsets.UTF_8)) }.getOrNull()
                            if (obj != null) onWsEvent?.invoke(obj)
                        }
                    }
                }
            } catch (_: Exception) {
                // Will reconnect with backoff
            } finally {
                wsOut = null
                wsSocket = null
                runCatching { sock?.close() }
            }
            if (!running.get()) break
            onConnectionState?.invoke(MessengerConnectionState.OFFLINE)
            try {
                Thread.sleep(backoffMs)
            } catch (_: InterruptedException) {
                break
            }
            backoffMs = (backoffMs * 2L).coerceAtMost(10_000L)
        }
    }

    private fun readHeaderUntilEnd(inp: BufferedInputStream): String {
        val baos = ByteArrayOutputStream()
        var state = 0
        while (true) {
            val b = inp.read()
            if (b < 0) throw EOFException("EOF during WS handshake")
            baos.write(b)
            state = when {
                state == 0 && b == '\r'.code -> 1
                state == 1 && b == '\n'.code -> 2
                state == 2 && b == '\r'.code -> 3
                state == 3 && b == '\n'.code -> 4
                b == '\r'.code -> 1
                else -> 0
            }
            if (state == 4) break
            if (baos.size() > 8192) throw IOException("WS header too large")
        }
        return baos.toString(Charsets.ISO_8859_1.name()).lineSequence().firstOrNull().orEmpty()
    }

    private fun writeMaskedWsFrame(out: OutputStream, opcode: Int, payload: ByteArray) {
        val header = ByteArrayOutputStream()
        header.write(0x80 or (opcode and 0x0F))
        val n = payload.size
        when {
            n < 126 -> header.write(0x80 or n)
            n < 65_536 -> {
                header.write(0x80 or 126)
                header.write((n ushr 8) and 0xFF)
                header.write(n and 0xFF)
            }
            else -> {
                header.write(0x80 or 127)
                for (shift in 56 downTo 0 step 8) {
                    header.write(((n.toLong() ushr shift) and 0xFFL).toInt())
                }
            }
        }
        val mask = ByteArray(4).also { rng.nextBytes(it) }
        header.write(mask)
        val masked = ByteArray(n)
        for (i in 0 until n) {
            masked[i] = (payload[i].toInt() xor mask[i and 3].toInt()).toByte()
        }
        synchronized(out) {
            out.write(header.toByteArray())
            if (masked.isNotEmpty()) out.write(masked)
            out.flush()
        }
    }

    private fun readFully(inp: InputStream, buf: ByteArray) {
        var off = 0
        while (off < buf.size) {
            val n = inp.read(buf, off, buf.size - off)
            if (n <= 0) throw EOFException("Unexpected WS EOF")
            off += n
        }
    }

    private fun readServerWsFrame(inp: InputStream): Pair<Int, ByteArray> {
        val head = ByteArray(2)
        readFully(inp, head)
        val opcode = head[0].toInt() and 0x0F
        val masked = (head[1].toInt() and 0x80) != 0
        var len = (head[1].toInt() and 0x7F).toLong()
        if (len == 126L) {
            val ext = ByteArray(2)
            readFully(inp, ext)
            len = (((ext[0].toInt() and 0xFF) shl 8) or (ext[1].toInt() and 0xFF)).toLong()
        } else if (len == 127L) {
            val ext = ByteArray(8)
            readFully(inp, ext)
            len = 0L
            for (b in ext) len = (len shl 8) or (b.toInt() and 0xFF).toLong()
        }
        if (len > 256_000L) throw IOException("WS frame too large")
        val mask = if (masked) ByteArray(4).also { readFully(inp, it) } else null
        val data = ByteArray(len.toInt())
        if (data.isNotEmpty()) readFully(inp, data)
        if (mask != null) {
            for (i in data.indices) {
                data[i] = (data[i].toInt() xor mask[i and 3].toInt()).toByte()
            }
        }
        return opcode to data
    }
}
