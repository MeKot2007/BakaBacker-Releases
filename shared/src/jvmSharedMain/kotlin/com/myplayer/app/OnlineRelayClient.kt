package com.myplayer.app

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.Executors

/**
 * Конфигурация подключения к онлайн-серверу BakaBacker Online Relay.
 * По умолчанию используется домашний сервер пользователя (176.112.165.142:8765),
 * при необходимости адрес можно поменять прямо из лобби любой игры.
 */
object OnlineServerConfig {
    const val DEFAULT_HOST = "176.112.165.142"
    const val DEFAULT_PORT = 8765
    const val DEFAULT_SERVER_ADDRESS = "$DEFAULT_HOST:$DEFAULT_PORT"

    private const val PREFS_NAME = "baka_online_relay_prefs"
    private const val KEY_SERVER_ADDR = "server_address"
    private const val KEY_PLAYER_NAME = "player_name"

    /**
     * Адрес сервера. Зафиксирован владельцем; подменяется только проверками, которые поднимают
     * заглушку на 127.0.0.1 и не должны трогать настоящий сервер.
     */
    @Volatile
    internal var serverAddress: String = DEFAULT_SERVER_ADDRESS

    fun getServerAddress(context: Context): String = serverAddress

    fun saveServerAddress(context: Context, raw: String): String = DEFAULT_SERVER_ADDRESS

    fun resetServerAddress(context: Context): String = DEFAULT_SERVER_ADDRESS

    private fun bridgeDefaultPlayerName(): String? = runCatching {
        val bridge = AppPlatform.bridge ?: return null
        bridge.javaClass.getMethod("defaultPlayerName").invoke(bridge) as? String
    }.getOrNull()

    fun getPlayerName(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_PLAYER_NAME, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: bridgeDefaultPlayerName()?.trim()?.takeIf { it.isNotEmpty() }
            ?: Build.MODEL.trim().take(16).ifEmpty { "Игрок" }
    }

    fun savePlayerName(context: Context, name: String) {
        val clean = name.trim().take(20)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_PLAYER_NAME, clean).apply()
    }

    fun normalizeAddress(raw: String): String {
        var s = raw.trim()
        s = s.removePrefix("ws://").removePrefix("wss://").removePrefix("http://").removePrefix("https://")
        val slashIdx = s.indexOf('/')
        if (slashIdx >= 0) s = s.substring(0, slashIdx)
        s = s.trim()
        if (s.isEmpty()) return DEFAULT_SERVER_ADDRESS
        return if (s.contains(':')) s else "$s:$DEFAULT_PORT"
    }

    fun parseHostPort(raw: String): Pair<String, Int> {
        val normalized = normalizeAddress(raw)
        val lastColon = normalized.lastIndexOf(':')
        if (lastColon <= 0 || lastColon == normalized.lastIndex) {
            return normalized.trim() to DEFAULT_PORT
        }
        val host = normalized.substring(0, lastColon).trim().ifEmpty { DEFAULT_HOST }
        val port = normalized.substring(lastColon + 1).trim().toIntOrNull()
            ?.takeIf { it in 1..65535 }
            ?: DEFAULT_PORT
        return host to port
    }

    fun localizedError(code: String, expectedGame: String = ""): String {
        return when (code) {
            "room_not_found" -> "Комната с таким кодом не найдена"
            "game_mismatch" -> {
                val gameTitle = when (expectedGame.uppercase()) {
                    "CHECKERS" -> "Шашки"
                    "CHESS" -> "Шахматы"
                    "BATTLESHIP" -> "Морской бой"
                    "DURAK" -> "Дурак"
                    "ZOMBIE" -> "Зомби-шутер"
                    else -> expectedGame.ifBlank { "другая игра" }
                }
                "Эта комната создана для игры «$gameTitle»"
            }
            "room_full" -> "Комната уже заполнена"
            "match_started" -> "Матч уже начался"
            "host_only" -> "Только хост может выполнить это действие"
            "server_full" -> "Сервер переполнен, попробуйте позже"
            "unknown_game" -> "Неизвестный тип игры"
            "not_in_room" -> "Вы не находитесь в комнате"
            "username_reserved" -> "Этот ник уже занят аккаунтом на сервере. Войдите в аккаунт в левом меню или выберите другой ник."
            "username_taken_in_room" -> "Игрок с таким ником уже есть в комнате — выберите другой ник."
            "invalid_username" -> "Некорректный ник (2–20 символов: буквы, цифры, _ - . пробел)"
            else -> "Ошибка сервера: $code"
        }
    }

    /**
     * Запрашивает с сервера количество живых игроков в каждой мультиплеерной игре (`GET /health`).
     * Возвращает `null`, если сервер недоступен. Вызывать строго вне главного потока.
     */
    fun fetchPlayersByGame(serverAddress: String = DEFAULT_SERVER_ADDRESS, timeoutMs: Int = 4_000): Map<String, Int>? {
        val (host, port) = parseHostPort(serverAddress)
        var sock: Socket? = null
        return try {
            sock = Socket()
            sock.connect(InetSocketAddress(host, port), timeoutMs)
            sock.soTimeout = timeoutMs
            val req = "GET /health HTTP/1.1\r\nHost: $host:$port\r\nConnection: close\r\n\r\n"
            val out = sock.getOutputStream()
            out.write(req.toByteArray(Charsets.US_ASCII))
            out.flush()
            val raw = sock.getInputStream().readBytes().toString(Charsets.UTF_8)
            val bodyStart = raw.indexOf("\r\n\r\n")
            if (bodyStart < 0) return null
            val json = JSONObject(raw.substring(bodyStart + 4))
            val obj = json.optJSONObject("playersByGame") ?: json.optJSONObject("roomsByGame") ?: return emptyMap()
            val map = HashMap<String, Int>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k.uppercase()] = obj.optInt(k, 0)
            }
            map
        } catch (_: Exception) {
            null
        } finally {
            runCatching { sock?.close() }
        }
    }
}

data class OnlineRoomInfo(
    val code: String,
    val game: String,
    val hostName: String,
    val players: Int,
    val maxPlayers: Int
)

data class OnlinePeerInfo(
    val peerId: String,
    val name: String,
    val verified: Boolean = false
)

/**
 * Лёгкий клиент RFC 6455 WebSocket без сторонних зависимостей поверх java.net.Socket.
 * Работает напрямую с сервером BakaBacker Online Relay (ws://host:port/).
 */
open class OnlineRelayClient(
    private val serverAddress: String
) {
    var onConnected: (() -> Unit)? = null
    var onRoomsList: ((List<OnlineRoomInfo>) -> Unit)? = null
    var onRoomCreated: ((code: String, peerId: String, maxPlayers: Int, isPublic: Boolean) -> Unit)? = null
    var onRoomJoined: ((code: String, peerId: String, hostName: String, players: Int, maxPlayers: Int) -> Unit)? = null
    var onRoomRoster: ((List<OnlinePeerInfo>) -> Unit)? = null
    var onPeerJoined: ((peerId: String, name: String, players: Int, maxPlayers: Int) -> Unit)? = null
    var onPeerLeft: ((peerId: String, name: String, players: Int) -> Unit)? = null
    var onRoomClosed: ((reason: String) -> Unit)? = null
    var onMessage: ((from: String, dataLine: String) -> Unit)? = null
    var onError: ((code: String, expectedGame: String) -> Unit)? = null
    var onDisconnected: ((reason: String) -> Unit)? = null

    private val random = SecureRandom()
    private val writeLock = Any()
    private val coalesceLock = Any()
    private val coalescedSlots = LinkedHashMap<Pair<String, String>, String>()
    private var coalesceDrainScheduled = false
    private val sendExecutor = Executors.newSingleThreadExecutor()

    @Volatile private var socket: Socket? = null
    @Volatile private var outputStream: OutputStream? = null
    @Volatile private var closed = false
    /** Сокет, который закрывает close(): читающий поток его не трогает, чтобы кадр «leave» ушёл. */
    @Volatile private var closingSocket: Socket? = null
    @Volatile private var connected = false
    private var readerThread: Thread? = null

    open fun isConnected(): Boolean = connected && !closed

    open fun connectAsync() {
        if (closed) return
        val t = Thread({
            runConnectionLoop()
        }, "BakaOnlineRelay-Reader")
        t.isDaemon = true
        readerThread = t
        t.start()
    }

    private fun runConnectionLoop() {
        val (host, port) = OnlineServerConfig.parseHostPort(serverAddress)
        var disconnectReason = "Соединение закрыто"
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

            performWebSocketHandshake(host, port, input, output)

            socket = sock
            outputStream = output
            connected = true
            onConnected?.invoke()

            readFramesLoop(input)
        } catch (e: Exception) {
            if (!closed) {
                disconnectReason = when (e) {
                    is java.net.SocketTimeoutException -> "Сервер не отвечает. Возможно, сервер лёг или нет интернета."
                    is java.net.ConnectException -> "Нет связи с сервером. Возможно, сервер лёг или нет интернета."
                    is java.net.UnknownHostException -> "Нет соединения с интернетом"
                    else -> e.message?.takeIf { it.isNotBlank() } ?: "Соединение с сервером разорвано"
                }
            }
        } finally {
            val wasIntentional = closed
            connected = false
            closed = true
            synchronized(coalesceLock) {
                coalescedSlots.clear()
                coalesceDrainScheduled = false
            }
            // сокет, разобранный close(), закрывает его поток: он ещё пишет кадр «leave»
            if (socket !== closingSocket) runCatching { socket?.close() }
            socket = null
            outputStream = null
            runCatching { sendExecutor.shutdownNow() }
            if (!wasIntentional) {
                onDisconnected?.invoke(disconnectReason)
            }
        }
    }

    private fun performWebSocketHandshake(
        host: String,
        port: Int,
        input: BufferedInputStream,
        output: OutputStream
    ) {
        val keyBytes = ByteArray(16)
        random.nextBytes(keyBytes)
        val wsKey = Base64.encodeToString(keyBytes, Base64.NO_WRAP)

        val request = buildString {
            append("GET / HTTP/1.1\r\n")
            append("Host: $host:$port\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Key: $wsKey\r\n")
            append("Sec-WebSocket-Version: 13\r\n")
            append("User-Agent: BakaBackerAndroid/2.6\r\n")
            append("\r\n")
        }
        output.write(request.toByteArray(Charsets.US_ASCII))
        output.flush()

        val headerBuf = ByteArrayOutputStream()
        var state = 0
        while (headerBuf.size() < 16384) {
            val b = input.read()
            if (b == -1) throw EOFException("Сервер закрыл соединение при рукопожатии")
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
        val firstLine = headerText.lineSequence().firstOrNull().orEmpty()
        if (!firstLine.contains(" 101 ")) {
            throw IOException("Неверный ответ сервера: ${firstLine.take(64)}")
        }
    }

    private fun readFramesLoop(input: InputStream) {
        val fragmentedText = ByteArrayOutputStream()
        var collectingText = false

        while (!closed) {
            val b0 = input.read()
            if (b0 == -1) break
            val b1 = input.read()
            if (b1 == -1) break

            val fin = (b0 and 0x80) != 0
            val opcode = b0 and 0x0F
            val masked = (b1 and 0x80) != 0
            var payloadLen = (b1 and 0x7F).toLong()

            if (payloadLen == 126L) {
                val ext = readExact(input, 2)
                payloadLen = (((ext[0].toInt() and 0xFF) shl 8) or (ext[1].toInt() and 0xFF)).toLong()
            } else if (payloadLen == 127L) {
                val ext = readExact(input, 8)
                payloadLen = 0L
                for (i in 0 until 8) {
                    payloadLen = (payloadLen shl 8) or (ext[i].toInt() and 0xFF).toLong()
                }
            }

            if (payloadLen < 0L || payloadLen > 2 * 1024 * 1024L) {
                throw IOException("Слишком большой кадр WebSocket ($payloadLen)")
            }

            val maskKey = if (masked) readExact(input, 4) else null
            val payload = if (payloadLen > 0L) readExact(input, payloadLen.toInt()) else ByteArray(0)
            if (maskKey != null) {
                for (i in payload.indices) {
                    payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                }
            }

            when (opcode) {
                0x8 -> { // Close
                    runCatching { sendRawFrame(0x8, ByteArray(0)) }
                    break
                }
                0x9 -> { // Ping -> Pong
                    sendControlFrameAsync(0xA, payload)
                }
                0xA -> { // Pong
                    // keepalive ok
                }
                0x1 -> { // Text frame
                    if (fin) {
                        handleIncomingText(String(payload, Charsets.UTF_8))
                    } else {
                        fragmentedText.reset()
                        fragmentedText.write(payload)
                        collectingText = true
                    }
                }
                0x0 -> { // Continuation
                    if (collectingText) {
                        fragmentedText.write(payload)
                        if (fin) {
                            collectingText = false
                            val text = String(fragmentedText.toByteArray(), Charsets.UTF_8)
                            fragmentedText.reset()
                            handleIncomingText(text)
                        }
                    }
                }
            }
        }
    }

    private fun readExact(input: InputStream, count: Int): ByteArray {
        val out = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(out, offset, count - offset)
            if (read < 0) throw EOFException("Неожиданный конец потока WebSocket")
            offset += read
        }
        return out
    }

    private fun handleIncomingText(text: String) {
        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return
        when (obj.optString("t")) {
            "rooms" -> {
                val arr = obj.optJSONArray("rooms")
                val list = buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val item = arr.optJSONObject(i) ?: continue
                            add(
                                OnlineRoomInfo(
                                    code = item.optString("code"),
                                    game = item.optString("game"),
                                    hostName = item.optString("host", "Игрок"),
                                    players = item.optInt("players", 1),
                                    maxPlayers = item.optInt("maxPlayers", 2)
                                )
                            )
                        }
                    }
                }
                onRoomsList?.invoke(list)
            }
            "created" -> {
                onRoomCreated?.invoke(
                    obj.optString("code"),
                    obj.optString("peerId", "host"),
                    obj.optInt("maxPlayers", 2),
                    obj.optBoolean("public", true)
                )
            }
            "joined" -> {
                onRoomJoined?.invoke(
                    obj.optString("code"),
                    obj.optString("peerId", "g1"),
                    obj.optString("hostName", "Хост"),
                    obj.optInt("players", 2),
                    obj.optInt("maxPlayers", 2)
                )
                val rosterArr = obj.optJSONArray("roster")
                if (rosterArr != null) {
                    val roster = buildList {
                        for (i in 0 until rosterArr.length()) {
                            val item = rosterArr.optJSONObject(i) ?: continue
                            val pid = item.optString("peerId")
                            if (pid.isNotEmpty()) {
                                add(
                                    OnlinePeerInfo(
                                        peerId = pid,
                                        name = item.optString("name", "Игрок"),
                                        verified = item.optBoolean("verified", false)
                                    )
                                )
                            }
                        }
                    }
                    onRoomRoster?.invoke(roster)
                }
            }
            "peer_joined" -> {
                onPeerJoined?.invoke(
                    obj.optString("peerId"),
                    obj.optString("name", "Игрок"),
                    obj.optInt("players", 2),
                    obj.optInt("maxPlayers", 2)
                )
            }
            "peer_left" -> {
                onPeerLeft?.invoke(
                    obj.optString("peerId"),
                    obj.optString("name", "Игрок"),
                    obj.optInt("players", 1)
                )
            }
            "room_closed" -> {
                onRoomClosed?.invoke(obj.optString("reason", "host_left"))
            }
            "msg" -> {
                onMessage?.invoke(
                    obj.optString("from"),
                    obj.optString("d")
                )
            }
            "error" -> {
                onError?.invoke(
                    obj.optString("msg", "unknown"),
                    obj.optString("expectedGame", "")
                )
            }
            "pong" -> Unit
        }
    }

    private fun sendControlFrameAsync(opcode: Int, payload: ByteArray) {
        if (closed || !connected) return
        runCatching {
            sendExecutor.execute {
                runCatching { sendRawFrame(opcode, payload) }
            }
        }
    }

    private fun sendRawFrame(opcode: Int, payload: ByteArray) {
        val out = outputStream ?: return
        writeFrame(out, opcode, payload)
    }

    /** Кадр WebSocket в заданный поток; клиентские кадры маскируются. */
    private fun writeFrame(out: OutputStream, opcode: Int, payload: ByteArray) {
        synchronized(writeLock) {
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
                    for (shift in 56 downTo 0 step 8) {
                        header.write(((longLen ushr shift) and 0xFFL).toInt())
                    }
                }
            }
            val mask = ByteArray(4)
            random.nextBytes(mask)
            header.write(mask)
            val maskedPayload = ByteArray(len)
            for (i in 0 until len) {
                maskedPayload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
            }
            out.write(header.toByteArray())
            if (len > 0) out.write(maskedPayload)
            out.flush()
        }
    }

    fun sendJson(obj: JSONObject) {
        if (closed || !connected) return
        val bytes = obj.toString().toByteArray(Charsets.UTF_8)
        runCatching {
            sendExecutor.execute {
                runCatching { sendRawFrame(0x1, bytes) }
            }
        }
    }

    open fun requestRoomList(game: String) {
        sendJson(JSONObject().put("t", "list").put("game", game))
    }

    open fun createRoom(
        game: String,
        playerName: String,
        maxPlayers: Int,
        isPublic: Boolean,
        authToken: String = ""
    ) {
        val obj = JSONObject()
            .put("t", "create")
            .put("game", game)
            .put("name", playerName.trim().take(20).ifEmpty { "Хост" })
            .put("maxPlayers", maxPlayers)
            .put("public", isPublic)
        if (authToken.isNotBlank()) obj.put("token", authToken)
        sendJson(obj)
    }

    open fun joinRoom(
        code: String,
        game: String,
        playerName: String,
        authToken: String = ""
    ) {
        val obj = JSONObject()
            .put("t", "join")
            .put("code", code.trim())
            .put("game", game)
            .put("name", playerName.trim().take(20).ifEmpty { "Игрок" })
        if (authToken.isNotBlank()) obj.put("token", authToken)
        sendJson(obj)
    }

    open fun sendPayload(to: String, dataLine: String) {
        sendJson(
            JSONObject()
                .put("t", "send")
                .put("to", to)
                .put("d", dataLine)
        )
    }

    /**
     * Отправляет высокочастотные пакеты (например, 20 Гц H_SNAP / C_IN) с объединением по ключу `(to, key)`:
     * при перегрузке сокета сохраняется только самое свежее сообщение для пары `(to, key)`,
     * не раздувая очередь отправки.
     */
    open fun sendCoalescedPayload(to: String, key: String, payload: String) {
        if (closed || !connected) return
        val shouldSchedule: Boolean
        synchronized(coalesceLock) {
            coalescedSlots[to to key] = payload
            if (!coalesceDrainScheduled) {
                coalesceDrainScheduled = true
                shouldSchedule = true
            } else {
                shouldSchedule = false
            }
        }
        if (shouldSchedule) {
            val submitted = runCatching {
                sendExecutor.execute { drainCoalescedPayloads() }
            }.isSuccess
            if (!submitted) {
                synchronized(coalesceLock) {
                    coalescedSlots.clear()
                    coalesceDrainScheduled = false
                }
            }
        }
    }

    private fun drainCoalescedPayloads() {
        while (true) {
            val item = synchronized(coalesceLock) {
                if (closed || !connected || coalescedSlots.isEmpty()) {
                    coalescedSlots.clear()
                    coalesceDrainScheduled = false
                    null
                } else {
                    val it = coalescedSlots.entries.iterator()
                    val first = it.next()
                    val pair = first.key.first to first.value
                    it.remove()
                    pair
                }
            } ?: return
            val target = item.first
            val dataLine = item.second
            val bytes = JSONObject()
                .put("t", "send")
                .put("to", target)
                .put("d", dataLine)
                .toString()
                .toByteArray(Charsets.UTF_8)
            runCatching { sendRawFrame(0x1, bytes) }
        }
    }

    open fun lockRoom() {
        sendJson(JSONObject().put("t", "lock"))
    }

    open fun leaveRoom() {
        sendJson(JSONObject().put("t", "leave"))
    }

    open fun close(sendLeave: Boolean = false) {
        if (closed) return
        val prevOut = outputStream
        val prevSock = socket
        closingSocket = prevSock
        closed = true
        connected = false
        synchronized(coalesceLock) {
            coalescedSlots.clear()
            coalesceDrainScheduled = false
        }
        val closer = Thread({
            if (sendLeave && prevOut != null) {
                runCatching {
                    val bytes = JSONObject().put("t", "leave").toString().toByteArray(Charsets.UTF_8)
                    // в захваченный поток: читающий поток соединение уже разбирает
                    writeFrame(prevOut, 0x1, bytes)
                    writeFrame(prevOut, 0x8, ByteArray(0))
                }
            }
            runCatching { prevSock?.close() }
            runCatching { sendExecutor.shutdownNow() }
        }, "BakaOnlineRelay-Closer")
        closer.isDaemon = true
        closer.start()
    }

    companion object {
        /**
         * Одноразовый запрос списка открытых комнат для указанной игры.
         * Коллбэки вызываются из фонового потока (вызывающая сторона переводит их на Main при необходимости).
         */
        fun fetchRoomsOnce(
            serverAddress: String,
            game: String,
            onResult: (List<OnlineRoomInfo>) -> Unit,
            onFailure: (String) -> Unit
        ): OnlineRelayClient {
            val client = OnlineRelayClient(serverAddress)
            var handled = false
            client.onConnected = {
                client.requestRoomList(game)
            }
            client.onRoomsList = { list ->
                if (!handled) {
                    handled = true
                    onResult(list)
                    client.close(sendLeave = false)
                }
            }
            client.onError = { code, expected ->
                if (!handled) {
                    handled = true
                    onFailure(OnlineServerConfig.localizedError(code, expected))
                    client.close(sendLeave = false)
                }
            }
            client.onDisconnected = { reason ->
                if (!handled) {
                    handled = true
                    onFailure(reason)
                }
            }
            client.connectAsync()
            return client
        }
    }
}

private enum class ServerPingState {
    CHECKING,
    ONLINE,
    OFFLINE
}

object OnlineServerHealthChecker {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newCachedThreadPool()

    fun check(context: Context, onResult: (ok: Boolean, latencyMs: Int) -> Unit) {
        val addr = OnlineServerConfig.getServerAddress(context)
        val (host, port) = OnlineServerConfig.parseHostPort(addr)
        executor.execute {
            val startNs = System.nanoTime()
            var ok = false
            val sock = Socket()
            try {
                sock.tcpNoDelay = true
                sock.connect(InetSocketAddress(host, port), 4500)
                sock.soTimeout = 4500
                val out = sock.getOutputStream()
                val req = "GET /health HTTP/1.1\r\nHost: $host:$port\r\nConnection: close\r\n\r\n"
                out.write(req.toByteArray(Charsets.US_ASCII))
                out.flush()
                val raw = sock.getInputStream().bufferedReader(Charsets.UTF_8).readText()
                ok = raw.contains("200 OK") && raw.contains("\"ok\"")
            } catch (_: Exception) {
                ok = false
            } finally {
                runCatching { sock.close() }
            }
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
            mainHandler.post { onResult(ok, elapsedMs) }
        }
    }
}

/**
 * Интерактивная плашка состояния сервера Baka Backer (без отображения и смены IP).
 * При нажатии проверяет соединение: зелёный = в сети (пинг), красный = возможно сервер лёг или нет интернета.
 */
@Composable
fun ServerStatusBar(
    accent: Color,
    textPrimary: Color,
    textMuted: Color,
    containerBg: Color = Color.Transparent,
    onChecked: ((online: Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var state by remember { mutableStateOf(ServerPingState.CHECKING) }
    var latencyMs by remember { mutableIntStateOf(0) }
    var checkNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(checkNonce) {
        state = ServerPingState.CHECKING
        OnlineServerHealthChecker.check(context) { ok, ms ->
            latencyMs = ms
            state = if (ok) ServerPingState.ONLINE else ServerPingState.OFFLINE
            onChecked?.invoke(ok)
        }
    }

    val green = Color(0xFF22C55E)
    val red = Color(0xFFEF4444)
    val dotColor = when (state) {
        ServerPingState.ONLINE -> green
        ServerPingState.OFFLINE -> red
        ServerPingState.CHECKING -> accent
    }
    val borderColor = when (state) {
        ServerPingState.ONLINE -> green.copy(alpha = 0.35f)
        ServerPingState.OFFLINE -> red.copy(alpha = 0.55f)
        ServerPingState.CHECKING -> accent.copy(alpha = 0.25f)
    }
    val bgColor = when {
        state == ServerPingState.OFFLINE -> red.copy(alpha = 0.12f)
        containerBg != Color.Transparent -> containerBg
        else -> dotColor.copy(alpha = 0.08f)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = state != ServerPingState.CHECKING) { checkNonce++ }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (state == ServerPingState.CHECKING) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = accent
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
            Spacer(Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when (state) {
                        ServerPingState.CHECKING -> "Проверка соединения с сервером..."
                        ServerPingState.ONLINE -> "Сервер Baka Backer • в сети ($latencyMs мс)"
                        ServerPingState.OFFLINE -> "Нет соединения с сервером"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (state == ServerPingState.OFFLINE) red else textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (state == ServerPingState.OFFLINE) {
                    Text(
                        text = "Возможно, сервер лёг, либо у вас нет соединения с интернетом",
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        color = textMuted
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = "Проверить соединение",
                tint = if (state == ServerPingState.OFFLINE) red else textMuted,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}
