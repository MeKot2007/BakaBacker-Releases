package coil.disk

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Дисковый LRU-кэш закодированных изображений (аналог coil.disk.DiskCache из Coil 2).
 *
 * Данные лежат отдельными файлами в [directory]; имя файла — SHA-256 ключа.
 * Запись атомарна (через временный файл), вытеснение — по времени последнего использования.
 * Метки времени записей строго растут: несколько записей за одну миллисекунду тоже получают
 * определённый порядок вытеснения. Кэш потокобезопасен: все операции выполняются под одной блокировкой.
 */
class DiskCache private constructor(private val directoryFile: File, private val maxSizeBytes: Long) {

    private val lock = Any()

    private companion object {
        /** Суффикс временного файла атомарной записи. */
        const val TEMP_SUFFIX = ".tmp"
    }

    /** Суммарный вес файлов; -1 означает «ещё не посчитан» (считается лениво при первом обращении). */
    private var totalBytes = -1L

    /** Метка последней записи в кэш: следующая запись получает метку строго позже (0 — пока неизвестна). */
    private var lastStamp = 0L

    /** Каталог кэша. */
    val directory: File
        get() = directoryFile

    /** Максимальный суммарный размер кэша в байтах. */
    val maxSize: Long
        get() = maxSizeBytes

    /** Текущий суммарный размер файлов кэша в байтах. */
    val size: Long
        get() = synchronized(lock) { recountLocked(); totalBytes }

    /** Возвращает данные по ключу и «освежает» время использования файла. */
    fun get(key: String): ByteArray? = synchronized(lock) {
        val file = fileFor(key)
        if (!file.isFile) return null
        val bytes = try {
            file.readBytes()
        } catch (t: IOException) {
            return null
        }
        try {
            touch(file)
        } catch (t: Exception) {
            // Не смогли обновить время — не критично, файл всё равно будет вытеснен по порядку.
        }
        recountLocked()
        bytes
    }

    /** Записывает данные по ключу (атомарно) и вытесняет старые файлы при превышении лимита. */
    fun put(key: String, data: ByteArray): Boolean {
        if (data.isEmpty()) return false
        synchronized(lock) {
            // Точный вес каталога до записи — дальше он поддерживается инкрементально.
            recountLocked()
            try {
                directoryFile.mkdirs()
                val target = fileFor(key)
                val temp = File(directoryFile, target.name + TEMP_SUFFIX)
                temp.writeBytes(data)
                if (target.isFile) totalBytes -= target.length()
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                touch(target)
                totalBytes += target.length()
                trimLocked()
                return true
            } catch (t: IOException) {
                File(directoryFile, fileFor(key).name + TEMP_SUFFIX).delete()
                return false
            }
        }
    }

    /** Удаляет запись; true, если она была. */
    fun remove(key: String): Boolean = synchronized(lock) {
        val file = fileFor(key)
        if (file.isFile && file.delete()) {
            recountLocked()
            true
        } else {
            false
        }
    }

    /** Полностью очищает кэш. */
    fun clear() = synchronized(lock) {
        directoryFile.listFiles()?.forEach { it.delete() }
        totalBytes = 0L
    }

    /** Убирает недописанные временные файлы и вытесняет лишние записи. */
    fun cleanUp() = synchronized(lock) {
        directoryFile.listFiles()?.filter { it.name.endsWith(TEMP_SUFFIX) }?.forEach { it.delete() }
        recountLocked()
        trimLocked()
    }

    /** Пересчитывает суммарный вес, если он ещё неизвестен. */
    private fun recountLocked() {
        if (totalBytes >= 0L) return
        val files = directoryFile.listFiles().orEmpty()
        totalBytes = files.sumOf { it.length() }
        // записи прошлых запусков остаются «старее» новых
        files.maxOfOrNull { it.lastModified() }?.let { if (it > lastStamp) lastStamp = it }
    }

    /**
     * Отмечает файл использованным сейчас. Метка не раньше системного времени и строго позже
     * предыдущей записи, поэтому при вытеснении (сортировка по времени с точностью до миллисекунды)
     * порядок записей за одну миллисекунду не теряется.
     */
    private fun touch(file: File) {
        val now = System.currentTimeMillis()
        lastStamp = if (now > lastStamp) now else lastStamp + 1
        file.setLastModified(lastStamp)
    }

    /** Вытесняет самые старые файлы (и мусорные .tmp), пока размер превышает лимит. */
    private fun trimLocked() {
        recountLocked()
        if (totalBytes <= maxSizeBytes) return
        val files = directoryFile.listFiles()?.toMutableList() ?: return
        files.removeAll { it.name.endsWith(TEMP_SUFFIX) }
        files.sortBy { it.lastModified() }
        for (file in files) {
            if (totalBytes <= maxSizeBytes) break
            val length = file.length()
            if (file.delete()) totalBytes -= length
        }
    }

    /** Имя файла для ключа: SHA-256 ключа в hex — безопасно для любых символов URL. */
    private fun fileFor(key: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val name = digest.joinToString("") { "%02x".format(it) }
        return File(directoryFile, name)
    }

    /**
     * Построитель кэша (аналог DiskCache.Builder): каталог и лимит размера обязательны.
     */
    class Builder {

        private var directoryFile: File? = null
        private var maxSizeBytes = DEFAULT_MAX_SIZE_BYTES

        /** Каталог, в котором хранятся файлы кэша. */
        fun directory(file: File): Builder {
            directoryFile = file
            return this
        }

        /** Лимит суммарного размера файлов кэша в байтах. */
        fun maxSizeBytes(bytes: Long): Builder {
            require(bytes > 0) { "maxSizeBytes должен быть положительным" }
            maxSizeBytes = bytes
            return this
        }

        fun build(): DiskCache {
            val dir = directoryFile ?: throw IllegalStateException("DiskCache: directory не задан")
            return DiskCache(dir, maxSizeBytes)
        }

        companion object {
            /** Лимит по умолчанию (64 МБ), если maxSizeBytes не вызывался. */
            private const val DEFAULT_MAX_SIZE_BYTES = 64L * 1024L * 1024L

            private const val TEMP_SUFFIX = ".tmp"
        }
    }
}
