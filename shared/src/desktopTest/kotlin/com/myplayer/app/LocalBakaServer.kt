package com.myplayer.app

import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities
import kotlin.concurrent.thread

/** Запрос, пришедший на заглушку: строка запроса, заголовки (имена в нижнем регистре) и тело. */
internal class RecordedRequest(
    val method: String,
    val path: String,
    val headers: Map<String, String>,
    /** Тело как есть (загрузка медиа — бинарное). */
    val rawBody: ByteArray
) {
    /** Тело текстом. */
    val text: String get() = String(rawBody, Charsets.UTF_8)

    /** Тело как JSON либо null. */
    val json: JSONObject? get() = text.takeIf { it.startsWith("{") }?.let { runCatching { JSONObject(it) }.getOrNull() }

    fun header(name: String): String? = headers[name.lowercase()]

    override fun toString(): String = "$method $path"
}

internal class StubResponse(
    val status: Int,
    val body: String,
    val contentType: String = "application/json",
    /** Без Content-Length: тело читается до закрытия соединения. */
    val untilClose: Boolean = false
) {
    companion object {
        fun json(status: Int, body: JSONObject) = StubResponse(status, body.toString())
    }
}

/** Кадр, полученный от клиента по WebSocket: флаг FIN, маска и код операции. */
internal class RecordedFrame(val fin: Boolean, val masked: Boolean, val opcode: Int)

/**
 * Локальная копия сервера Baka Backer для проверок сети: HTTP (аккаунт, рейтинг, мессенджер, облако,
 * /health) и WebSocket-реле на одном порту. Слушает только 127.0.0.1 — настоящий сервер проверки
 * не трогают. Ответы задаёт проверка через [respond], пакеты реле пишет в [relayPackets].
 */
internal class LocalBakaServer : Closeable {
    private val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    private val sockets = CopyOnWriteArrayList<Socket>()

    @Volatile
    private var closed = false

    /** Адрес вида 127.0.0.1:PORT — его подставляют в [OnlineServerConfig.serverAddress]. */
    val address: String

    /** HTTP-запросы в порядке поступления. */
    val requests = LinkedBlockingQueue<RecordedRequest>()

    /** Пакеты клиента реле в порядке поступления. */
    val relayPackets = LinkedBlockingQueue<JSONObject>()

    /** Кадры клиента реле в порядке поступления (для проверки маскирования и FIN). */
    val relayFrames = LinkedBlockingQueue<RecordedFrame>()

    /** Служебные кадры клиента (pong, close): код операции и тело строкой. */
    val controlFrames = LinkedBlockingQueue<Pair<Int, String>>()

    /** Рукопожатие WebSocket, пришедшее последним. */
    @Volatile
    var handshake: RecordedRequest? = null
        private set

    /** Ответ на рукопожатие не «101»: так ведёт себя сервер, которому не до реле. */
    @Volatile
    var rejectHandshake = false

    /** Ответ HTTP-запросу. */
    @Volatile
    var respond: (RecordedRequest) -> StubResponse = { request ->
        when {
            request.path.startsWith("/health") ->
                StubResponse.json(200, JSONObject().put("ok", true).put("playersByGame", JSONObject().put("DURAK", 3)))
            else -> StubResponse.json(404, JSONObject().put("ok", false).put("error", "not_found"))
        }
    }

    /** Вызывается из потока чтения на каждый пакет клиента — до того, как пакет попадёт в очередь. */
    @Volatile
    var onRelayPacket: (JSONObject, RelaySession) -> Unit = { _, _ -> }

    /** Действующее соединение реле (последнее установленное). */
    @Volatile
    var relay: RelaySession? = null
        private set

    private val acceptor: Thread

    init {
        address = "127.0.0.1:${server.localPort}"
        acceptor = thread(isDaemon = true, name = "baka-stub-acceptor") {
            while (!closed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                sockets += socket
                thread(isDaemon = true, name = "baka-stub-connection") { serve(socket) }
            }
        }
    }

    /** Соединение реле: проверка пишет сюда кадры от имени сервера. */
    inner class RelaySession internal constructor(private val out: OutputStream) {
        fun send(packet: JSONObject) = sendText(packet.toString())

        fun sendText(text: String) = write(0x1, text.toByteArray(Charsets.UTF_8), fin = true)

        /** Текст несколькими кадрами: начало, продолжения и завершение (RFC 6455 §5.4). */
        fun sendFragmented(text: String, parts: Int) {
            val chunks = text.chunked((text.length + parts - 1) / parts.coerceAtLeast(1))
            chunks.forEachIndexed { index, chunk ->
                val opcode = if (index == 0) 0x1 else 0x0
                write(opcode, chunk.toByteArray(Charsets.UTF_8), fin = index == chunks.lastIndex)
            }
        }

        fun ping(payload: ByteArray) = write(0x9, payload, fin = true)

        fun pong(payload: ByteArray) = write(0xA, payload, fin = true)

        /** Закрытие от имени сервера; если клиент уже ушёл, писать некуда — это не ошибка проверки. */
        fun close() {
            runCatching { write(0x8, ByteArray(0), fin = true) }
        }

        @Synchronized
        private fun write(opcode: Int, payload: ByteArray, fin: Boolean) {
            val header = ByteArrayOutputStream(14)
            header.write((if (fin) 0x80 else 0) or opcode)
            when {
                payload.size < 126 -> header.write(payload.size)
                payload.size <= 0xFFFF -> {
                    header.write(126)
                    header.write((payload.size shr 8) and 0xFF)
                    header.write(payload.size and 0xFF)
                }
                else -> {
                    header.write(127)
                    for (shift in 56 downTo 0 step 8) header.write(((payload.size.toLong() ushr shift) and 0xFFL).toInt())
                }
            }
            out.write(header.toByteArray())
            out.write(payload)
            out.flush()
        }
    }

    private fun serve(socket: Socket) {
        try {
            socket.soTimeout = 15_000
            socket.tcpNoDelay = true
            val input = BufferedInputStream(socket.getInputStream())
            val out = socket.getOutputStream()
            val head = readHead(input)
            val lines = String(head, Charsets.ISO_8859_1).split("\r\n")
            val first = lines.first().split(" ")
            val headers = lines.drop(1).mapNotNull { line ->
                val colon = line.indexOf(':')
                if (colon <= 0) null else line.substring(0, colon).trim().lowercase() to line.substring(colon + 1).trim()
            }.toMap()
            val request = RecordedRequest(first[0], first[1], headers, ByteArray(0))
            val isUpgrade = headers["connection"]?.contains("Upgrade", ignoreCase = true) == true &&
                headers["upgrade"].equals("websocket", ignoreCase = true)
            if (isUpgrade) {
                handshake = request
                if (rejectHandshake) {
                    out.write("HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                    out.flush()
                    return
                }
                val accept = Base64.getEncoder().encodeToString(
                    MessageDigest.getInstance("SHA-1").digest(
                        (request.header("sec-websocket-key").orEmpty() + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray(Charsets.US_ASCII)
                    )
                )
                out.write(
                    ("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                        "Sec-WebSocket-Accept: $accept\r\n\r\n").toByteArray(Charsets.US_ASCII)
                )
                out.flush()
                relayLoop(input, RelaySession(out), socket)
            } else {
                val length = request.header("content-length")?.toIntOrNull() ?: 0
                val body = if (length > 0) readExact(input, length) else ByteArray(0)
                val full = RecordedRequest(request.method, request.path, headers, body)
                requests.put(full)
                val response = respond(full)
                val bodyBytes = response.body.toByteArray(Charsets.UTF_8)
                val headText = buildString {
                    append("HTTP/1.1 ${response.status} ${reasonPhrase(response.status)}\r\n")
                    append("Content-Type: ${response.contentType}\r\n")
                    if (!response.untilClose) append("Content-Length: ${bodyBytes.size}\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headText.toByteArray(Charsets.US_ASCII))
                out.write(bodyBytes)
                out.flush()
            }
        } catch (_: Exception) {
            // соединение оборвано — проверка сама решает, ожидаемо ли это
        } finally {
            runCatching { socket.close() }
            sockets -= socket
        }
    }

    private fun relayLoop(input: InputStream, session: RelaySession, socket: Socket) {
        relay = session
        try {
            val fragments = ByteArrayOutputStream()
            var collecting = false
            while (!closed) {
                val (fin, opcode, payload) = readFrame(input) ?: break
                when (opcode) {
                    0x8 -> {
                        session.close()
                        return
                    }
                    0x9 -> session.pong(payload)
                    0xA -> Unit
                    0x1 ->
                        if (fin) {
                            onText(String(payload, Charsets.UTF_8), session)
                        } else {
                            fragments.reset()
                            fragments.write(payload)
                            collecting = true
                        }
                    (0x0) ->
                        if (collecting) {
                            fragments.write(payload)
                            if (fin) {
                                collecting = false
                                onText(String(fragments.toByteArray(), Charsets.UTF_8), session)
                                fragments.reset()
                            }
                        }
                }
            }
        } catch (_: Exception) {
            // клиент отключился
        } finally {
            if (relay === session) relay = null
            runCatching { socket.close() }
        }
    }

    private fun onText(text: String, session: RelaySession) {
        val packet = runCatching { JSONObject(text) }.getOrNull() ?: return
        relayPackets.put(packet)
        onRelayPacket(packet, session)
    }

    /** null — соединение закрылось до полного кадра. */
    private fun readFrame(input: InputStream): Triple<Boolean, Int, ByteArray>? {
        val b0 = input.read()
        val b1 = input.read()
        if (b0 < 0 || b1 < 0) return null
        val fin = (b0 and 0x80) != 0
        val opcode = b0 and 0x0F
        val masked = (b1 and 0x80) != 0
        var length = (b1 and 0x7F).toLong()
        if (length == 126L) {
            val ext = readExact(input, 2)
            length = ((ext[0].toInt() and 0xFF) shl 8 or (ext[1].toInt() and 0xFF)).toLong()
        } else if (length == 127L) {
            val ext = readExact(input, 8)
            length = 0L
            for (b in ext) length = (length shl 8) or (b.toLong() and 0xFFL)
        }
        val mask = if (masked) readExact(input, 4) else null
        val payload = if (length > 0) readExact(input, length.toInt()) else ByteArray(0)
        if (mask != null) {
            for (i in payload.indices) payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
        }
        relayFrames.put(RecordedFrame(fin, masked, opcode))
        if (opcode != 0x1 && opcode != 0x0) controlFrames.put(opcode to String(payload, Charsets.UTF_8))
        return Triple(fin, opcode, payload)
    }

    private fun readHead(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        var state = 0
        while (out.size() < 64 * 1024) {
            val b = input.read()
            if (b < 0) throw EOFException("соединение закрыто до конца заголовка")
            out.write(b)
            state = when (state) {
                0 -> if (b == '\r'.code) 1 else 0
                1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                2 -> if (b == '\r'.code) 3 else 0
                3 -> if (b == '\n'.code) 4 else if (b == '\r'.code) 1 else 0
                else -> 0
            }
            if (state == 4) break
        }
        return out.toByteArray()
    }

    private fun readExact(input: InputStream, count: Int): ByteArray {
        val out = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(out, offset, count - offset)
            if (read < 0) throw EOFException("соединение закрыто посреди данных")
            offset += read
        }
        return out
    }

    /** Ждёт следующий HTTP-запрос. */
    fun nextRequest(timeoutMs: Long = 5_000): RecordedRequest =
        requests.poll(timeoutMs, TimeUnit.MILLISECONDS) ?: error("HTTP-запрос не пришёл за $timeoutMs мс")

    /**
     * Ждёт запрос с началом пути [prefix] среди ещё не разобранных; остальные остаются в очереди.
     * После входа аккаунт сам договаривается с сервером о рекордах и облаке, поэтому проверки
     * ищут нужный запрос, а не ждут его первым.
     */
    fun awaitRequest(prefix: String, timeoutMs: Long = 5_000): RecordedRequest {
        val deadline = System.currentTimeMillis() + timeoutMs
        val skipped = ArrayList<RecordedRequest>()
        try {
            while (true) {
                val left = deadline - System.currentTimeMillis()
                if (left <= 0) break
                val request = requests.poll(left, TimeUnit.MILLISECONDS) ?: break
                if (request.path.startsWith(prefix)) return request
                skipped += request
            }
            error("запрос $prefix не пришёл за $timeoutMs мс")
        } finally {
            skipped.forEach { requests.put(it) }
        }
    }

    /** Ждёт следующий пакет клиента реле. */
    fun nextPacket(timeoutMs: Long = 5_000): JSONObject =
        relayPackets.poll(timeoutMs, TimeUnit.MILLISECONDS) ?: error("пакет реле не пришёл за $timeoutMs мс")

    /** Ждёт соединение реле (после рукопожатия). */
    fun awaitRelay(timeoutMs: Long = 5_000): RelaySession {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            relay?.let { return it }
            Thread.sleep(10)
        }
        error("соединение реле не установилось за $timeoutMs мс")
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { server.close() }
        sockets.forEach { runCatching { it.close() } }
        runCatching { acceptor.join(2_000) }
    }
}

/** Строка состояния как у настоящего сервера: проверки ищут в ответе «200 OK». */
internal fun reasonPhrase(status: Int): String = when (status) {
    200 -> "OK"
    201 -> "Created"
    204 -> "No Content"
    400 -> "Bad Request"
    401 -> "Unauthorized"
    403 -> "Forbidden"
    404 -> "Not Found"
    409 -> "Conflict"
    413 -> "Payload Too Large"
    429 -> "Too Many Requests"
    500 -> "Internal Server Error"
    503 -> "Service Unavailable"
    else -> "Status"
}

/**
 * Поднимает [LocalBakaServer] и направляет туда всех клиентов общего кода ([OnlineServerConfig.serverAddress]);
 * после блока адрес прежний, а заглушка закрыта.
 */
internal inline fun <T> localServer(block: (LocalBakaServer) -> T): T {
    val server = LocalBakaServer()
    val previous = OnlineServerConfig.serverAddress
    OnlineServerConfig.serverAddress = server.address
    try {
        return block(server)
    } finally {
        OnlineServerConfig.serverAddress = previous
        server.close()
    }
}

/**
 * Менеджеры сети отвечают в главный поток (на Desktop это AWT EDT). Прокручивает его, пока
 * [condition] не станет true. Вызывать из потока проверки, не из потока интерфейса.
 */
internal fun awaitMain(timeoutMs: Long = 5_000, condition: () -> Boolean) {
    check(!SwingUtilities.isEventDispatchThread()) { "awaitMain вызван из потока интерфейса" }
    val deadline = System.currentTimeMillis() + timeoutMs
    while (!condition()) {
        check(System.currentTimeMillis() < deadline) { "главный поток не обработал ответ за $timeoutMs мс" }
        SwingUtilities.invokeAndWait { }
        if (!condition()) Thread.sleep(10)
    }
}
