package com.myplayer.app.system.dbus

import java.io.Closeable
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/**
 * Частный демон D-Bus для проверок: свой сокет во временном каталоге, сессионная шина
 * пользователя не затрагивается. Системные инструменты (`gdbus`, `dbus-monitor`) вызываются
 * на этом же адресе.
 */
internal class PrivateBus : Closeable {
    val directory: File = Files.createTempDirectory("baka-dbus-test").toFile()
    val address: String = "unix:path=${File(directory, "bus").absolutePath}"
    private var daemon: Process? = null
    private val connections = ArrayList<DBusConnection>()

    /** Есть ли в системе нужный инструмент. */
    fun hasTool(name: String): Boolean = File("/usr/sbin/$name").isFile

    /** Запускает демон и ждёт, пока он начнёт принимать соединения; false — запустить не удалось. */
    fun start(): Boolean {
        org.junit.Assume.assumeTrue("шина D-Bus есть только на Linux", com.myplayer.app.compat.AndroidCompatEnv.isLinux)
        val started = try {
            ProcessBuilder("dbus-daemon", "--session", "--nofork", "--nopidfile", "--print-address=1", "--address=$address")
                .redirectErrorStream(true).start()
        } catch (e: java.io.IOException) {
            return false
        }
        daemon = started
        // демон печатает адрес, когда начинает принимать соединения
        val ready = java.util.concurrent.CompletableFuture.supplyAsync { started.inputStream.bufferedReader().readLine() }
        return try {
            ready.get(5, TimeUnit.SECONDS) != null
        } catch (e: java.util.concurrent.TimeoutException) {
            false
        }
    }

    /** Соединение с частной шиной (закрывается вместе с ней). */
    fun connect(): DBusConnection {
        // сокет только что создан: первое соединение может не успеть
        val deadline = System.currentTimeMillis() + 3_000L
        while (true) {
            val connection = DBusConnection.open(address)
            if (connection != null) return connection.also { connections += it }
            if (System.currentTimeMillis() >= deadline) break
            Thread.sleep(50)
        }
        throw AssertionError("частная шина не открылась: ${DBusConnection.lastFailure}")
    }

    /** Вызов `gdbus` на частной шине: код выхода и весь вывод. */
    fun gdbus(vararg arguments: String): Pair<Int, String> {
        assumeTool("gdbus")
        val process = ProcessBuilder("/usr/sbin/gdbus", *arguments).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        val code = process.waitFor()
        return code to output
    }

    /** Пропускает проверку, если инструмента нет. */
    fun assumeTool(name: String) {
        if (!hasTool(name)) org.junit.Assume.assumeTrue("в системе нет $name", false)
    }

    override fun close() {
        connections.forEach { runCatching { it.close() } }
        daemon?.let { runCatching { it.destroyForcibly() } }
        directory.deleteRecursively()
    }

    companion object {
        /** Открывает частную шину или пропускает проверку, если демона нет в системе. */
        fun started(): PrivateBus = PrivateBus().also { bus ->
            if (!bus.start()) {
                bus.close()
                org.junit.Assume.assumeTrue("в системе нет dbus-daemon", false)
            }
        }
    }
}
