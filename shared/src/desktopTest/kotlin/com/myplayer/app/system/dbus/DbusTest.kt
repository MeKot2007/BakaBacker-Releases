package com.myplayer.app.system.dbus

import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Клиент D-Bus: формат сообщений без шины и работа с настоящим демоном — частным, со своим
 * сокетом во временном каталоге (сессионная шина владельца в проверках не трогается).
 */
class DBusTest {
    private lateinit var directory: File
    private lateinit var address: String
    private var daemon: Process? = null
    private val connections = ArrayList<DBusConnection>()

    @BeforeTest
    fun setUp() {
        directory = Files.createTempDirectory("baka-dbus-test").toFile()
        address = "unix:path=${File(directory, "bus").absolutePath}"
    }

    @AfterTest
    fun tearDown() {
        connections.forEach { runCatching { it.close() } }
        daemon?.let { runCatching { it.destroyForcibly() } }
        directory.deleteRecursively()
    }

    /** Частный демон шины с отдельным сокетом. */
    private fun privateBus(): Boolean {
        org.junit.Assume.assumeTrue("шина D-Bus есть только на Linux", com.myplayer.app.compat.AndroidCompatEnv.isLinux)
        val started = try {
            ProcessBuilder("dbus-daemon", "--session", "--nofork", "--nopidfile", "--print-address=1", "--address=$address")
                .redirectErrorStream(true).start()
        } catch (e: java.io.IOException) {
            null
        } ?: return false
        daemon = started
        // демон печатает адрес, когда начинает принимать соединения
        val ready = java.util.concurrent.CompletableFuture.supplyAsync { started.inputStream.bufferedReader().readLine() }
        return try {
            ready.get(5, java.util.concurrent.TimeUnit.SECONDS) != null
        } catch (e: java.util.concurrent.TimeoutException) {
            false
        }
    }

    private fun connect(): DBusConnection {
        // сокет только что создан: первое соединение может не успеть
        val deadline = System.currentTimeMillis() + 3_000L
        while (true) {
            val connection = DBusConnection.open(address)
            if (connection != null) return connection.also { connections += it }
            if (System.currentTimeMillis() >= deadline) break
            Thread.sleep(50)
        }
        throw AssertionError("частная шина не открыта: ${DBusConnection.lastFailure}")
    }

    /**
     * Ответ внешнего клиента `gdbus` на частной шине: он регистрируется на шине (dbus-send
     * с `--address` в этой версии делает вызовы без Hello и получает AccessDenied).
     */
    private fun gdbusCall(destination: String, path: String, method: String, vararg arguments: String): String {
        val process = ProcessBuilder("/usr/sbin/gdbus", "call", "--address", address, "--dest", destination, "--object-path", path, "--method", method, *arguments)
            .redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        process.waitFor()
        return output
    }

    private fun encodeAndDecode(message: DBusMessage): DBusMessage {
        val frame = DBusMessages.encode(message)
        assertEquals(frame.size, DBusMessages.frameLength(frame, 0), "длина кадра совпадает с записанной")
        return DBusMessages.decode(frame)
    }

    @Test
    fun `simple values survive the wire format`() {
        val signature = "ybnqiuxdsog"
        val values = listOf<Any?>(7, true, -2, 65535, -5, 4_000_000_000L, Long.MIN_VALUE, 2.5, "привет", "/a/b", "(sa{sv})")
        val decoded = encodeAndDecode(DBusMessage.call("org.x", "/x", "org.x.I", "M", signature, values))
        assertEquals(DBusMessageType.METHOD_CALL, decoded.type)
        assertEquals("org.x", decoded.destination)
        assertEquals("/x", decoded.path)
        assertEquals("org.x.I", decoded.interfaceName)
        assertEquals("M", decoded.member)
        assertEquals(signature, decoded.signature)
        // беззнаковые типы читаются без потерь: byte и uint16 — Int, uint32 — Long
        val minusTwo: Short = -2
        val expected = listOf<Any?>(7, true, minusTwo, 65535, -5, 4_000_000_000L, Long.MIN_VALUE, 2.5, "привет", "/a/b", "(sa{sv})")
        assertEquals(expected.joinToString { "${it?.javaClass?.simpleName}:$it" }, decoded.body.joinToString { "${it?.javaClass?.simpleName}:$it" })
    }

    @Test
    fun `header fields keep serials flags and errors`() {
        // шина дописывает отправителя: ответы адресуются ему
        val call = DBusMessage.call("org.x", "/p", "org.x.I", "Do", "s", listOf("аргумент")).withSender(":1.5")
        val reply = encodeAndDecode(DBusMessage.returnOf(call.copy(serial = 77), "i", listOf(42)))
        assertEquals(DBusMessageType.METHOD_RETURN, reply.type)
        assertEquals(77, reply.replySerial)
        assertEquals(":1.5", reply.destination)
        assertEquals(listOf(42), reply.body)

        val error = encodeAndDecode(DBusMessage.error(call.copy(serial = 78), "org.x.Oops", "не вышло"))
        assertEquals(DBusMessageType.ERROR, error.type)
        assertEquals("org.x.Oops", error.errorName)
        assertEquals("не вышло", error.errorText())

        val signal = encodeAndDecode(DBusMessage.signal("/p", "org.x.I", "Gone"))
        assertEquals(0, signal.flags and DBUS_FLAG_NO_REPLY_EXPECTED.inv())
        assertEquals("", signal.signature)
        assertTrue(signal.body.isEmpty())
    }

    private fun DBusMessage.copy(serial: Int) = DBusMessage(
        type, flags, serial, replySerial, sender, destination, path, interfaceName, member, errorName, signature, body
    )

    private fun DBusMessage.withSender(name: String) = DBusMessage(
        type, flags, serial, replySerial, name, destination, path, interfaceName, member, errorName, signature, body
    )

    @Test
    fun `nested containers survive the wire format`() {
        val metadata = mapOf(
            "mpris:length" to DBusVariant("x", 60_000_000L),
            "xesam:artist" to DBusVariant("as", DBusArray.ofStrings(listOf("Группа", "Приглашённый"))),
            "mpris:trackid" to DBusVariant("o", "/track/1")
        )
        val changed = mapOf(
            "PlaybackStatus" to DBusVariant("s", "Playing"),
            "Volume" to DBusVariant("d", 0.35),
            "Metadata" to DBusVariant("a{sv}", metadata)
        )
        val decoded = encodeAndDecode(
            DBusMessage.signal("/p", "org.freedesktop.DBus.Properties", "PropertiesChanged", "sa{sv}as", listOf("org.x.I", changed, listOf("Position")))
        )
        assertEquals("org.x.I", decoded.body[0])
        val entries = (decoded.body[1] as DBusArray).items.map { it as DBusDictEntry }.associate { it.key to it.value as DBusVariant }
        assertEquals("Playing", entries["PlaybackStatus"]?.value)
        assertEquals(0.35, entries["Volume"]?.value)
        val inner = (entries["Metadata"]?.value as DBusArray).items.map { it as DBusDictEntry }.associate { it.key to it.value as DBusVariant }
        assertEquals(60_000_000L, inner["mpris:length"]?.value)
        assertEquals(listOf("Группа", "Приглашённый"), (inner["xesam:artist"]?.value as DBusArray).items)
        assertEquals(listOf("Position"), (decoded.body[2] as DBusArray).items)

        // структуры, словарь со знаковым ключом, массив структур и вариант внутри массива
        val signature = "(ixa{su})a(si)v"
        val body = listOf<Any?>(
            DBusStruct(listOf(5, 123_456_789L, mapOf("a" to 1L, "b" to 2L))),
            listOf(DBusStruct(listOf("x", 1)), DBusStruct(listOf("y", 2))),
            DBusVariant("ai", listOf(1, 2, 3))
        )
        val complex = encodeAndDecode(DBusMessage.call("org.x", "/x", "org.x.I", "M", signature, body)).body
        val struct = (complex[0] as DBusStruct).items
        assertEquals("class java.lang.Integer:5, class java.lang.Long:123456789", struct.take(2).joinToString { "${it?.javaClass}:$it" })
        assertEquals(listOf(DBusDictEntry("a", 1L), DBusDictEntry("b", 2L)), (struct[2] as DBusArray).items)
        assertEquals(listOf("x", 1), (complex[1] as DBusArray).items.map { (it as DBusStruct).items }[0])
        assertEquals(DBusVariant("ai", DBusArray("i", listOf(1, 2, 3))), complex[2])
    }

    @Test
    fun `only unix socket addresses are supported`() {
        assertEquals("/run/user/1000/bus", DBusConnection.socketPath("unix:path=/run/user/1000/bus"))
        assertEquals("/tmp/x y/bus", DBusConnection.socketPath("unix:path=/tmp/x%20y/bus,guid=abc"))
        // runtimedir отсчитывается от каталога среды выполнения текущего пользователя (на другой машине другой uid)
        val runtime = System.getenv("XDG_RUNTIME_DIR")
        org.junit.Assume.assumeTrue("адрес с runtimedir требует XDG_RUNTIME_DIR", runtime != null)
        assertEquals(Path.of(runtime, "pulse/native").toString(), DBusConnection.socketPath("unix:runtimedir=pulse/native"))
        assertNull(DBusConnection.socketPath("unix:abstract=/tmp/dbus-abc,guid=1"), "абстрактный сокет Java не открывает")
        assertNull(DBusConnection.socketPath("tcp:host=localhost,port=0"))
        assertNull(DBusConnection.open("tcp:host=localhost,port=0"))
        assertNull(DBusConnection.open(""))
    }

    @Test
    fun `connection greets the bus and owns its name`() {
        assertTrue(privateBus(), "dbus-daemon не запустился")
        val connection = connect()
        assertTrue(connection.uniqueName.orEmpty().startsWith(":"), "шина выдала уникальное имя: ${connection.uniqueName}")
        assertTrue(connection.requestName("org.myplayer.Test"))
        org.junit.Assume.assumeTrue("нужен системный инструмент", File("/usr/sbin/gdbus").isFile)
        val owner = gdbusCall("org.freedesktop.DBus", "/org/freedesktop/DBus", "org.freedesktop.DBus.NameHasOwner", "org.myplayer.Test")
        assertTrue(owner.contains("true,") && !owner.contains("false,"), "имя закреплено за соединением: $owner")
    }

    @Test
    fun `method calls travel between connections in both directions`() {
        assertTrue(privateBus(), "dbus-daemon не запустился")
        val server = connect()
        assertTrue(server.requestName("org.myplayer.Server"))
        val client = connect()
        server.addObject("/org/myplayer/Calc") { call ->
            when (call.member) {
                "Sum" -> DBusMessage.returnOf(call, "i", listOf((call.argument<Int>(0) ?: 0) + (call.argument<Int>(1) ?: 0)))
                "Fail" -> DBusMessage.error(call, "org.myplayer.Refused", "нельзя")
                else -> null
            }
        }
        val target = Triple("org.myplayer.Server", "/org/myplayer/Calc", "org.myplayer.Calc")
        assertEquals(5, client.call(target.first, target.second, target.third, "Sum", "ii", listOf(2, 3)).argument<Int>(0))
        val refused = assertFailsWith<DBusException> { client.call(target.first, target.second, target.third, "Fail") }
        assertEquals("org.myplayer.Refused", refused.errorName)
        assertEquals("org.myplayer.Refused: нельзя", refused.message)
        assertEquals(
            "org.freedesktop.DBus.Error.UnknownMethod",
            assertFailsWith<DBusException> { client.call(target.first, target.second, target.third, "NoSuch") }.errorName
        )
        assertEquals(
            "org.freedesktop.DBus.Error.UnknownObject",
            assertFailsWith<DBusException> { client.call(target.first, "/nowhere", "org.myplayer.Calc", "Sum", "ii", listOf(1, 1)) }.errorName
        )
        // внешний клиент той же шины вызывает наш объект
        org.junit.Assume.assumeTrue("нужен системный инструмент", File("/usr/sbin/gdbus").isFile)
        val output = gdbusCall("org.myplayer.Server", "/org/myplayer/Calc", "org.myplayer.Calc.Sum", "20", "22")
        assertTrue(output.contains("(42,)"), output)
    }

    @Test
    fun `signals reach subscribed connections and external monitors`() {
        assertTrue(privateBus(), "dbus-daemon не запустился")
        val server = connect()
        assertTrue(server.requestName("org.myplayer.Events"))
        val client = connect()
        val seen = CopyOnWriteArrayList<List<Any?>>()
        client.addSignalListener { if (it.interfaceName == "org.myplayer.Events") seen += it.body }
        client.addMatch("type='signal',interface='org.myplayer.Events'")
        org.junit.Assume.assumeTrue("нужен системный инструмент", File("/usr/sbin/dbus-monitor").isFile)
        val monitor = ProcessBuilder("/usr/sbin/dbus-monitor", "--address", address, "type='signal',interface='org.myplayer.Events'")
            .redirectErrorStream(true).start()
        // вывод монитора читается в фоне: он работает, пока его не остановят
        val monitored = StringBuilder()
        val reader = Thread {
            runCatching { monitor.inputStream.bufferedReader().forEachLine { synchronized(monitored) { monitored.append(it).append('\n') } } }
        }.apply { isDaemon = true }.also { it.start() }
        try {
            // демон должен успеть передать правило подписки
            Thread.sleep(400)
            server.emit("/org/myplayer/Events", "org.myplayer.Events", "Happened", "sx", listOf("метка", 42L))
            val deadline = System.currentTimeMillis() + 5_000L
            while (seen.isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(10)
            assertEquals(listOf("метка", 42L), seen.firstOrNull(), "сигнал дошёл до подписанного соединения")
            while (!synchronized(monitored) { monitored.contains("Happened") } && System.currentTimeMillis() < deadline) Thread.sleep(20)
            val output = synchronized(monitored) { monitored.toString() }
            assertTrue(output.contains("Happened") && output.contains("метка"), "dbus-monitor видел сигнал:\n$output")
        } finally {
            monitor.destroyForcibly()
        }
    }

    @Test
    fun `a call nobody answers in time fails instead of hanging`() {
        assertTrue(privateBus(), "dbus-daemon не запустился")
        val server = connect()
        assertTrue(server.requestName("org.myplayer.Slow"))
        server.addObject("/org/myplayer/Slow") { call ->
            Thread.sleep(800)
            DBusMessage.returnOf(call)
        }
        val client = connect()
        val started = System.currentTimeMillis()
        val slow = assertFailsWith<DBusException> {
            client.call("org.myplayer.Slow", "/org/myplayer/Slow", "org.myplayer.Slow", "Wait", timeoutMs = 200)
        }
        assertEquals("org.freedesktop.DBus.Error.Timeout", slow.errorName)
        assertTrue(System.currentTimeMillis() - started < 700, "ожидание ограничено таймаутом")
        val missing = assertFailsWith<DBusException> { client.call("org.myplayer.Nobody", "/x", "org.myplayer.I", "M") }
        assertEquals("org.freedesktop.DBus.Error.ServiceUnknown", missing.errorName)
    }
}
