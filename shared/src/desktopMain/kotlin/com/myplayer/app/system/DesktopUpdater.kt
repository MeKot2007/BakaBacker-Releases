package com.myplayer.app.system

import com.myplayer.app.UpdateLaunch
import com.myplayer.app.UpdatePackage
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Запуск скачанного пакета обновления: сверка SHA-256, подготовка файла и установщик системы.
 * Действия системы (запуск процесса, завершение приложения) приходят параметрами, чтобы
 * проверяться без установки чего-либо на машину.
 */
internal object DesktopUpdater {

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Команда установщика; null — формат не запускается сам. */
    fun command(file: File): List<String>? = when (file.name.substringAfterLast('.', "").lowercase()) {
        "msi" -> listOf("msiexec", "/i", file.absolutePath)
        "exe" -> listOf(file.absolutePath)
        "appimage" -> listOf(file.absolutePath)
        // пакет дистрибутива открывает системный установщик
        "deb" -> listOf("xdg-open", file.absolutePath)
        else -> null
    }

    /**
     * AppImage: если приложение само запущено как AppImage ([runningAppImage] — переменная APPIMAGE),
     * скачанный файл заменяет его — иначе обновление осталось бы в кэше, а запускался бы старый образ.
     */
    fun installAppImage(downloaded: File, runningAppImage: String?): File {
        downloaded.setExecutable(true, false)
        val target = runningAppImage?.let(::File) ?: return downloaded
        if (!target.isFile || !target.parentFile.canWrite()) return downloaded
        val backup = File(target.parentFile, target.name + ".old")
        val replaced = runCatching {
            // работающий образ держится на открытом файле: удаление и запись нового на его месте допустимы
            target.copyTo(backup, overwrite = true)
            target.delete()
            downloaded.copyTo(target, overwrite = true)
            target.setExecutable(true, false)
        }.isSuccess
        if (!replaced) runCatching { backup.renameTo(target) }
        return if (replaced) target else downloaded
    }

    /**
     * Сверяет сумму пакета и запускает установщик; [fetchChecksums] читает файл релиза с суммами,
     * когда сама сумма не опубликована в данных релиза. После запуска вызывает [exit]: установщику
     * нужен освободившийся каталог программы.
     */
    fun launch(
        file: File,
        pkg: UpdatePackage,
        runningAppImage: String?,
        fetchChecksums: (String) -> String?,
        start: (List<String>) -> Boolean,
        exit: () -> Unit
    ): UpdateLaunch {
        if (!file.isFile) return UpdateLaunch.FAILED
        val expected = pkg.sha256
            ?: pkg.checksumsUrl?.let(fetchChecksums)?.let { UpdatePackages.checksumFor(it, pkg.fileName) }
            // не проверенный релизом пакет не запускается
            ?: return UpdateLaunch.NO_CHECKSUM
        if (!sha256(file).equals(expected, true)) return UpdateLaunch.CHECKSUM_MISMATCH
        val image = file.name.substringAfterLast('.', "").equals("AppImage", true)
        val target = if (image) installAppImage(file, runningAppImage) else file
        val command = command(target) ?: return UpdateLaunch.FAILED
        if (!start(command)) return UpdateLaunch.FAILED
        exit()
        return UpdateLaunch.LAUNCHED
    }

    /** Текст небольшого файла по адресу (суммы), с ограничением времени и размера. */
    fun downloadText(url: String): String? = runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "BakaBacker")
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val text = StringBuilder()
                val buffer = CharArray(4096)
                while (text.length < 65_536) {
                    val read = reader.read(buffer)
                    if (read < 0) break
                    text.append(buffer, 0, read)
                }
                text.toString()
            }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()
}
