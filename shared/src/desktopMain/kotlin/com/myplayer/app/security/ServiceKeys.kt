package com.myplayer.app.security

import android.util.Log
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermission
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Защита ключа шифрования средствами операционной системы.
 *
 * [wrap] закрывает ключ и возвращает форму, которую можно хранить на диске; [unwrap] восстанавливает
 * ключ из неё. null — средство защиты недоступно (тогда ключ не создаётся, секрет уйдёт
 * в резервную открытую запись — как на Android при недоступном Keystore).
 */
internal interface KeyProtector {
    /** Имя схемы в файле ключа. */
    val scheme: String

    fun wrap(key: ByteArray): ByteArray?

    fun unwrap(wrapped: ByteArray): ByteArray?
}

private const val TAG = "ServiceKeys"

/** Длина ключа сервисов: AES-256. */
internal const val KEY_BYTES = 32

/** Ключ хранится как есть, доступ к файлу — только владельцу (0600). Резерв, когда хранилища секретов нет. */
internal object FileKeyProtector : KeyProtector {
    override val scheme = "file"

    override fun wrap(key: ByteArray): ByteArray = key

    override fun unwrap(wrapped: ByteArray): ByteArray? = wrapped.takeIf { it.size == KEY_BYTES }
}

/** Запуск утилиты ОС: аргументы и данные стандартного входа → код возврата и стандартный выход. */
internal typealias ToolRunner = (args: List<String>, stdin: ByteArray?) -> Pair<Int, ByteArray?>

/** Запускает утилиту и дожидается окончания не дольше [TOOL_TIMEOUT_MS]. */
internal fun runSystemTool(args: List<String>, stdin: ByteArray?): Pair<Int, ByteArray?> {
    val process = try {
        ProcessBuilder(args).start()
    } catch (e: IOException) {
        return -1 to null
    }
    try {
        if (stdin != null) process.outputStream.use { it.write(stdin) }
        val out = process.inputStream.use { it.readBytes() }
        if (!process.waitFor(TOOL_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
            process.destroyForcibly()
            return -1 to null
        }
        return process.exitValue() to out
    } catch (e: IOException) {
        process.destroyForcibly()
        return -1 to null
    }
}

private const val TOOL_TIMEOUT_MS = 15_000L

/**
 * Secret Service (freedesktop.org, шина org.freedesktop.secrets): ключ лежит в связке ключей
 * пользователя — KWallet, GNOME Keyring или другой реализации. Интерфейс к ней — утилита
 * `secret-tool` из libsecret. Атрибуты записи: service=bakabacker, alias=<имя сервиса>.
 * На диске приложения остаётся только пометка, что ключ сервиса — в связке ключей.
 */
internal class SecretServiceProtector(
    private val alias: String,
    private val run: ToolRunner = ::runSystemTool
) : KeyProtector {
    override val scheme = "secret-service"

    override fun wrap(key: ByteArray): ByteArray? {
        val (code, _) = run(listOf("secret-tool", "store", "service", SERVICE, "alias", alias), key)
        if (code != 0) Log.w(TAG, "Secret Service не принял ключ «$alias» (код $code)")
        return if (code == 0) ByteArray(0) else null
    }

    override fun unwrap(wrapped: ByteArray): ByteArray? {
        val (code, out) = run(listOf("secret-tool", "lookup", "service", SERVICE, "alias", alias), null)
        val key = out?.takeIf { code == 0 && it.size == KEY_BYTES }
        if (key == null) Log.w(TAG, "Secret Service не отдал ключ «$alias» (код $code)")
        return key
    }

    private companion object {
        const val TAG = "ServiceKeys"
        const val SERVICE = "bakabacker"
    }
}

/** Первая строка файла ключа. */
private const val KEY_FILE_HEADER = "BAKA-KEY 1"

/**
 * Ключи шифрования сервисов: по ключу AES-256 на сервис, каждый закрыт средством ОС.
 * Файл ключа — три строки: заголовок, схема защиты, полезная нагрузка в Base64.
 *
 * [protectors] перечисляет подходящие средства от сильнейшего к резервному; при создании
 * берётся первое сработавшее, при чтении — то, которым ключ был закрыт.
 */
internal class DesktopServiceKeys(
    val directory: File,
    private val protectors: (alias: String) -> List<KeyProtector>
) {
    private val cache = ConcurrentHashMap<String, ByteArray>()

    /** Ключ сервиса: из хранилища или новый; null — ключ создать не удалось. */
    fun keyFor(alias: String): ByteArray? = cache[alias] ?: load(alias)?.also { cache[alias] = it } ?: create(alias)

    /** Удаляет ключ сервиса (выход из всех аккаунтов не требует этого; нужно для тестов и сброса). */
    fun remove(alias: String) {
        cache.remove(alias)
        fileFor(alias).delete()
    }

    private fun fileFor(alias: String): File {
        val name = MessageDigest.getInstance("SHA-256").digest(alias.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) } + ".key"
        return File(directory, name)
    }

    private fun load(alias: String): ByteArray? {
        val lines = try {
            fileFor(alias).readLines(Charsets.UTF_8)
        } catch (e: IOException) {
            return null
        }
        if (lines.size != 3 || lines[0] != KEY_FILE_HEADER) return null
        val payload = try {
            Base64.getDecoder().decode(lines[2])
        } catch (e: IllegalArgumentException) {
            return null
        }
        val protector = protectors(alias).firstOrNull { it.scheme == lines[1] } ?: return null
        return protector.unwrap(payload)?.takeIf { it.size == KEY_BYTES }
    }

    private fun create(alias: String): ByteArray? {
        val key = ByteArray(KEY_BYTES).also { SecureRandom().nextBytes(it) }
        for (protector in protectors(alias)) {
            val wrapped = protector.wrap(key) ?: continue
            if (write(fileFor(alias), protector.scheme, wrapped)) return key.also { cache[alias] = it }
        }
        return null
    }

    private fun write(file: File, scheme: String, payload: ByteArray): Boolean {
        try {
            file.parentFile?.mkdirs()
            val temp = Files.createTempFile(file.parentFile.toPath(), "key-", ".tmp").toFile()
            val posix = try {
                Files.getPosixFilePermissions(temp.toPath())
            } catch (e: UnsupportedOperationException) {
                null
            }
            if (posix != null) {
                Files.setPosixFilePermissions(temp.toPath(), setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE))
            }
            temp.writeBytes("$KEY_FILE_HEADER\n$scheme\n${Base64.getEncoder().encodeToString(payload)}\n".toByteArray(Charsets.UTF_8))
            try {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: IOException) {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            return true
        } catch (e: IOException) {
            Log.w(TAG, "Ключ сервиса не сохранён: ${file.name}", e)
            return false
        }
    }
}
