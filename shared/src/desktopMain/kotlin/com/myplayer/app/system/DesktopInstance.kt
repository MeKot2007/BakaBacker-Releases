package com.myplayer.app.system

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Единственный экземпляр приложения. Повторный запуск (автозапуск, таймер systemd, вторая
 * иконка) не открывает вторую копию плеера: он оставляет работающей копии команду в файле
 * и завершается. Работающая копия читает файл командами [readCommand] по таймеру.
 */
internal class DesktopInstance(val directory: File) : Closeable {
    private val lockFile = File(directory, "instance.lock")
    private var channel: FileChannel? = null
    private var lock: FileLock? = null

    /** Захватывает право быть единственным экземпляром; false — приложение уже запущено. */
    fun acquire(): Boolean = try {
        directory.mkdirs()
        val opened = FileChannel.open(lockFile.toPath(), java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE)
        channel = opened
        // блокировка на весь срок жизни процесса: ОС снимет её и при аварийном выходе
        val taken = opened.tryLock()
        lock = taken
        taken != null
    } catch (e: OverlappingFileLockException) {
        false
    } catch (e: IOException) {
        // файл блокировки недоступен (каталог только для чтения): приложение всё равно запускается
        false
    }

    override fun close() {
        runCatching { lock?.release() }
        runCatching { channel?.close() }
        lock = null
        channel = null
    }

    companion object {
        const val COMMAND_ALARM = "alarm"
        const val COMMAND_SHOW = "show"

        private const val COMMAND_FILE = "instance.command"

        fun commandFile(directory: File): File = File(directory, COMMAND_FILE)

        /** Записывает команду для работающего экземпляра (подмена файла — атомарная). */
        fun writeCommand(directory: File, command: String) {
            directory.mkdirs()
            val target = commandFile(directory)
            val temporary = File(directory, "$COMMAND_FILE.tmp")
            temporary.writeText(command)
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }

        /** Читает и удаляет ожидающую команду; null — команд нет. */
        fun readCommand(directory: File): String? {
            val file = commandFile(directory)
            if (!file.isFile) return null
            return try {
                file.readText().trim().takeIf { it.isNotEmpty() }
            } finally {
                file.delete()
            }
        }
    }
}
