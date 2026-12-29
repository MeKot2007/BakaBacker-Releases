package com.myplayer.app.system.dbus

import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.Channels
import java.nio.channels.SocketChannel
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Соединение с шиной D-Bus по Unix-сокету: аутентификация EXTERNAL, вызовы методов с ожиданием
 * ответа, отправка сигналов и обработка входящих вызовов по пути объекта.
 */
internal class DBusConnection private constructor(
    private val channel: SocketChannel,
    private val input: InputStream,
    private val output: OutputStream
) : Closeable {

    /** Уникальное имя, выданное шиной (`:1.42`). */
    @Volatile
    var uniqueName: String? = null
        private set

    /** Идентификатор шины из ответа `OK`. */
    var guid: String = ""
        private set

    /** Соединение закрыто (нами или шиной). */
    @Volatile
    var isClosed: Boolean = false
        private set

    private val writeLock = Any()
    private val serials = AtomicInteger(1)
    private val pending = ConcurrentHashMap<Int, CompletableFuture<DBusMessage>>()

    /**
     * Обработчики входящих вызовов по пути объекта: возвращают ответ (результат или ошибку),
     * null — метод неизвестен (шина получит UnknownMethod).
     */
    private val objects = ConcurrentHashMap<String, (DBusMessage) -> DBusMessage?>()

    /** Приёмники входящих сигналов (наблюдение из проверок). */
    private val signalListeners = CopyOnWriteArrayList<(DBusMessage) -> Unit>()

    private val reader = Thread(::readLoop, "baka-dbus-reader").apply { isDaemon = true }

    fun addObject(path: String, handler: (DBusMessage) -> DBusMessage?) {
        objects[path] = handler
    }

    fun removeObject(path: String) {
        objects.remove(path)
    }

    fun addSignalListener(listener: (DBusMessage) -> Unit) {
        signalListeners += listener
    }

    /**
     * Вызывает метод и ждёт ответа. Ошибка шины или объекта — [DBusException], отсутствие ответа
     * за [timeoutMs] — тоже (имя `org.freedesktop.DBus.Error.Timeout`).
     */
    fun call(
        destination: String,
        path: String,
        interfaceName: String,
        member: String,
        signature: String = "",
        body: List<Any?> = emptyList(),
        timeoutMs: Long = 5_000L
    ): DBusMessage {
        val reply = sendAndAwait(DBusMessage.call(destination, path, interfaceName, member, signature, body), timeoutMs)
        if (reply.type == DBusMessageType.ERROR) {
            throw DBusException(reply.errorName ?: "org.freedesktop.DBus.Error.Failed", reply.errorText() ?: "")
        }
        return reply
    }

    /** Отправляет сигнал всем подписчикам. */
    fun emit(path: String, interfaceName: String, member: String, signature: String = "", body: List<Any?> = emptyList()) {
        send(DBusMessage.signal(path, interfaceName, member, signature, body))
    }

    /** Завоёвывает имя на шине (без очереди). true — имя наше. */
    fun requestName(name: String): Boolean {
        // DBUS_NAME_FLAG_DO_NOT_QUEUE = 4; ответ 1 — владелец, 4 — уже владеем
        val result = call(
            "org.freedesktop.DBus", "/org/freedesktop/DBus", "org.freedesktop.DBus", "RequestName", "su",
            listOf(name, 4L)
        ).argument<Long>(0)
        return result == 1L || result == 4L
    }

    /** Подписывает соединение на сигналы по правилу соответствия (без правила шина сигналы не присылает). */
    fun addMatch(rule: String) {
        call("org.freedesktop.DBus", "/org/freedesktop/DBus", "org.freedesktop.DBus", "AddMatch", "s", listOf(rule))
    }

    fun releaseName(name: String) {
        runCatching {
            call("org.freedesktop.DBus", "/org/freedesktop/DBus", "org.freedesktop.DBus", "ReleaseName", "s", listOf(name))
        }
    }

    override fun close() {
        if (isClosed) return
        isClosed = true
        runCatching { channel.close() }
        failPending()
    }

    private fun start() {
        reader.start()
    }

    private fun send(message: DBusMessage) {
        val serial = serials.getAndIncrement()
        val frame = DBusMessages.encode(withSerial(message, serial))
        synchronized(writeLock) {
            if (isClosed) throw IOException("Соединение D-Bus закрыто")
            output.write(frame)
            output.flush()
        }
    }

    private fun sendAndAwait(request: DBusMessage, timeoutMs: Long): DBusMessage {
        check(!isClosed) { "Соединение D-Bus закрыто" }
        val serial = serials.getAndIncrement()
        val future = CompletableFuture<DBusMessage>()
        pending[serial] = future
        try {
            val frame = DBusMessages.encode(withSerial(request, serial))
            synchronized(writeLock) {
                output.write(frame)
                output.flush()
            }
            return try {
                future.get(timeoutMs, TimeUnit.MILLISECONDS)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw DBusException("org.freedesktop.DBus.Error.Interrupted", "Ожидание ответа прервано")
            } catch (e: java.util.concurrent.TimeoutException) {
                throw DBusException("org.freedesktop.DBus.Error.Timeout", "Шина не ответила на $${request.member} за $timeoutMs мс")
            }
        } finally {
            pending.remove(serial)
        }
    }

    private fun withSerial(message: DBusMessage, serial: Int) = DBusMessage(
        message.type, message.flags, serial, message.replySerial, message.sender, message.destination,
        message.path, message.interfaceName, message.member, message.errorName, message.signature, message.body
    )

    private fun readLoop() {
        try {
            while (!isClosed) {
                val header = ByteArray(16)
                if (!readFully(input, header, 0, header.size)) throw EOFException("Шина закрыла соединение")
                val frame = ByteArray(DBusMessages.frameLength(header, 0))
                System.arraycopy(header, 0, frame, 0, header.size)
                if (!readFully(input, frame, header.size, frame.size - header.size)) throw EOFException("Шина закрыла соединение")
                val message = DBusMessages.decode(frame)
                when (message.type) {
                    DBusMessageType.METHOD_RETURN, DBusMessageType.ERROR ->
                        pending.remove(message.replySerial)?.complete(message)
                    DBusMessageType.METHOD_CALL -> respond(message)
                    DBusMessageType.SIGNAL -> signalListeners.forEach { runCatching { it(message) } }
                }
            }
        } catch (t: Throwable) {
            if (!isClosed) {
                isClosed = true
                runCatching { channel.close() }
                failPending()
            }
        }
    }

    /** Отвечает на входящий вызов: результат обработчика, либо ошибка unknown object/method/failed. */
    private fun respond(call: DBusMessage) {
        if (call.flags and DBUS_FLAG_NO_REPLY_EXPECTED != 0) return
        val handler = objects[call.path]
        val reply = when {
            handler == null -> DBusMessage.error(call, "org.freedesktop.DBus.Error.UnknownObject", "Нет объекта ${call.path}")
            else -> try {
                handler(call) ?: DBusMessage.error(call, "org.freedesktop.DBus.Error.UnknownMethod", "Нет метода ${call.member}")
            } catch (e: DBusException) {
                DBusMessage.error(call, e.errorName, e.message ?: "")
            } catch (t: Throwable) {
                DBusMessage.error(call, "org.freedesktop.DBus.Error.Failed", t.message ?: t.toString())
            }
        }
        runCatching { send(reply) }
    }

    private fun failPending() {
        val error = DBusMessage(type = DBusMessageType.ERROR, errorName = "org.freedesktop.DBus.Error.Disconnected", signature = "s", body = listOf("Соединение с шиной закрыто"))
        pending.keys.toList().forEach { key -> pending.remove(key)?.complete(error) }
    }

    companion object {
        private const val TIMEOUT_MS = 5_000L

        /** Почему не открылось последнее соединение (для журнала и проверок). */
        @Volatile
        internal var lastFailure: String? = null
            private set

        /**
         * Открывает соединение с первой подходящей шиной из адреса (несколько адресов через `;`).
         * null — адреса нет, транспорт не Unix либо соединение/аутентификация не удались.
         */
        fun open(address: String = System.getenv("DBUS_SESSION_BUS_ADDRESS").orEmpty()): DBusConnection? {
            lastFailure = null
            for (candidate in address.split(';')) {
                if (candidate.isBlank()) continue
                val path = socketPath(candidate)
                if (path == null) {
                    lastFailure = "неподдерживаемый адрес: $candidate"
                    continue
                }
                connect(path)?.let { return it }
            }
            return null
        }

        /** Путь Unix-сокета адреса (`unix:path=…`, `unix:runtimedir=…`); null — иначе. */
        fun socketPath(address: String): String? {
            if (address.substringBefore(':', "") != "unix") return null
            val params = address.substringAfter(':', "").split(',').mapNotNull { part ->
                part.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] }
            }.toMap()
            // абстрактные сокеты (без файла) средствами Java не открываются
            if (params.containsKey("abstract")) return null
            params["path"]?.let { return decode(it) }
            val runtime = params["runtimedir"] ?: return null
            val directory = System.getenv("XDG_RUNTIME_DIR") ?: return null
            return Path.of(directory, decode(runtime)).toString()
        }

        private fun connect(path: String): DBusConnection? {
            val channel = try {
                SocketChannel.open(StandardProtocolFamily.UNIX).also { it.connect(UnixDomainSocketAddress.of(path)) }
            } catch (e: IOException) {
                lastFailure = "сокет $path недоступен: $e"
                return null
            } catch (e: UnsupportedOperationException) {
                lastFailure = "Unix-сокеты недоступны: $e"
                return null
            }
            try {
                val input = Channels.newInputStream(channel)
                val output = Channels.newOutputStream(channel)
                // нулевой байт, затем аутентификация от имени пользователя процесса: uid — десятичная
                // строка в hex-кодировании (так отправляют libdbus и GDBus; hex самого числа шина отвергает)
                output.write(0)
                output.write("AUTH EXTERNAL ${hexAscii(processUid()?.toString() ?: "0")}\r\n".toByteArray(StandardCharsets.US_ASCII))
                output.flush()
                var line = readLine(input)
                while (line.startsWith("DATA ")) line = readLine(input)
                if (!line.startsWith("OK ")) throw IOException("Шина не приняла аутентификацию: $line")
                output.write("BEGIN\r\n".toByteArray(StandardCharsets.US_ASCII))
                output.flush()
                val connection = DBusConnection(channel, input, output)
                connection.guid = line.removePrefix("OK").trim()
                connection.start()
                connection.uniqueName = connection.call(
                    "org.freedesktop.DBus", "/org/freedesktop/DBus", "org.freedesktop.DBus", "Hello", timeoutMs = TIMEOUT_MS
                ).argument<String>(0)
                return connection
            } catch (t: Throwable) {
                lastFailure = "${t.javaClass.simpleName}: ${t.message}"
                runCatching { channel.close() }
                return null
            }
        }

        /** Идентификатор пользователя процесса (Linux: `/proc/self/status`). */
        internal fun processUid(): Long? = runCatching {
            Files.newBufferedReader(Path.of("/proc/self/status")).use { reader ->
                reader.lineSequence().firstOrNull { it.startsWith("Uid:") }?.split(Regex("\\s+"))?.getOrNull(1)?.toLong()
            }
        }.getOrNull()

        private fun decode(value: String): String =
            java.net.URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8)
    }
}

/** ASCII-текст в hex-кодировании. */
internal fun hexAscii(text: String): String = text.toByteArray(StandardCharsets.US_ASCII).joinToString("") { "%02x".format(it) }

/** Строка ответа шины при аутентификации (читается по байту: дальше сразу идут кадры). */
private fun readLine(input: InputStream): String {
    val line = StringBuilder()
    while (true) {
        val byte = input.read()
        if (byte < 0) throw EOFException("Шина закрыла соединение при аутентификации")
        if (byte == '\n'.code) break
        if (byte != '\r'.code) line.append(byte.toChar())
        if (line.length > 4096) throw IOException("Слишком длинный ответ шины")
    }
    return line.toString()
}

/** Читает ровно [length] байт; false — соединение закрыто или оборвалось. */
private fun readFully(input: InputStream, buffer: ByteArray, offset: Int, length: Int): Boolean {
    var done = 0
    while (done < length) {
        val read = try {
            input.read(buffer, offset + done, length - done)
        } catch (e: IOException) {
            return false
        }
        if (read < 0) return false
        done += read
    }
    return true
}
