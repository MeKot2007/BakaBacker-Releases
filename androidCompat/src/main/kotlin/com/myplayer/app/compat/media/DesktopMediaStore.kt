package com.myplayer.app.compat.media

import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.compat.MediaAudioRow
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Properties

/**
 * «Медиастор» Desktop: общедоступные папки пользователя (Music, Pictures, …).
 *
 * Общий код сохраняет картинки и аудио в медиастор так же, как на Android Q+: insert() с
 * DISPLAY_NAME / MIME_TYPE / RELATIVE_PATH / IS_PENDING, запись через openOutputStream(),
 * затем update(IS_PENDING = 0). Здесь insert создаёт файл в нужной папке и регистрирует его
 * в files/media_store.properties, а content://media/… URI отображается в этот файл.
 */
internal object DesktopMediaStore {
    private const val TAG = "MediaStore"
    private const val AUTHORITY = "media"
    private const val EXTERNAL = "external"
    private const val INTERNAL = "internal"

    class Item(val id: Long, val kind: String, val path: String, var mimeType: String?, var pending: Boolean) {
        val file: File get() = File(path)
        val name: String get() = file.name
    }

    private val lock = Any()
    private val items = LinkedHashMap<Long, Item>()
    private var nextId = 1L

    /** Реестр читается при первом обращении. */
    private val registryFile: File
        get() = File(AndroidCompatEnv.filesDir, "media_store.properties")

    private fun ensureLoaded() {
        if (items.isNotEmpty() || nextId > 1L) return
        synchronized(lock) {
            if (nextId > 1L) return
            val props = Properties()
            val file = registryFile
            if (file.isFile) runCatching { file.inputStream().use { props.load(it) } }
            for (key in props.stringPropertyNames()) {
                if (!key.startsWith("item.")) continue
                val id = key.removePrefix("item.").toLongOrNull() ?: continue
                val parts = props.getProperty(key).split('\u0001')
                if (parts.size < 5) continue
                val item = Item(id, parts[0], parts[1], parts[2].takeIf { it.isNotEmpty() }, parts[3] == "1")
                // файл мог быть удалён пользователем вне приложения
                if (item.file.exists()) items[id] = item
                if (id >= nextId) nextId = id + 1
            }
        }
    }

    private fun persist() {
        synchronized(lock) {
            val props = Properties()
            for ((id, item) in items) {
                props.setProperty("item.$id", listOf(item.kind, item.path, item.mimeType ?: "", if (item.pending) "1" else "0").joinToString("\u0001"))
            }
            runCatching {
                val file = registryFile
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, file.name + ".tmp")
                FileOutputStream(tmp).use { props.store(it, null) }
                if (!tmp.renameTo(file)) {
                    tmp.copyTo(file, overwrite = true)
                    tmp.delete()
                }
            }.onFailure { Log.w(TAG, "Не удалось сохранить реестр медиастора", it) }
        }
    }

    /** content://media/external/<kind>/media — коллекция; с числовым сегментом — один элемент. */
    fun isMediaUri(uri: Uri?): Boolean = uri?.authority == AUTHORITY

    private fun segments(uri: Uri): List<String> = uri.pathSegments ?: emptyList()

    /** Тип коллекции (audio / images / video / file) либо null, если URI — не коллекция медиастора. */
    fun collectionKind(uri: Uri): String? {
        if (!isMediaUri(uri)) return null
        val segments = segments(uri)
        if (segments.size < 3 || segments[2] != "media") return null
        return if (segments[0] == EXTERNAL || segments[0] == INTERNAL) segments[1] else null
    }

    /** true, если URI адресует один элемент (…/<kind>/media/<id>). */
    fun isItemUri(uri: Uri): Boolean = isMediaUri(uri) && collectionKind(uri) != null && itemId(uri) >= 0

    private fun itemFor(uri: Uri): Item? {
        if (!isItemUri(uri)) return null
        ensureLoaded()
        val id = itemId(uri)
        return synchronized(lock) { items[id] }
    }

    /** Числовой id в конце URI либо -1: у коллекции (…/audio/media) id нет, и parseId там бросает исключение. */
    private fun itemId(uri: Uri): Long = segments(uri).lastOrNull()?.toLongOrNull() ?: -1L

    /** Файл элемента по URI (для openInputStream/openOutputStream/openFileDescriptor). */
    fun fileFor(uri: Uri): File? {
        if (isAlbumArtUri(uri)) return albumArt(itemId(uri))
        val id = itemId(uri)
        return itemFor(uri)?.file ?: libraryRow(id)?.path?.let { File(it) }
    }

    /** content://media/external/audio/albumart/<albumId> — обложка альбома (тот же адрес, что на Android). */
    private fun isAlbumArtUri(uri: Uri): Boolean {
        val path = segments(uri)
        return path.size == 4 && (path[0] == EXTERNAL || path[0] == INTERNAL) && path[1] == "audio" && path[2] == "albumart"
    }

    private fun albumArt(albumId: Long): File? {
        val provider = AndroidCompatEnv.mediaAlbumArt ?: return null
        return runCatching { provider(albumId) }
            .getOrElse {
                Log.w(TAG, "Обложка альбома $albumId недоступна", it)
                null
            }
            ?.takeIf { it.isFile }
    }

    fun insert(uri: Uri, values: ContentValues?): Uri? {
        val kind = collectionKind(uri) ?: return null
        ensureLoaded()
        val displayName = values?.getAsString(MediaStore.DISPLAY_NAME)?.trim()?.takeIf { it.isNotEmpty() }
        val mime = values?.getAsString(MediaStore.MIME_TYPE)?.takeIf { it.isNotEmpty() }
        val relative = values?.getAsString(MediaStore.RELATIVE_PATH)?.takeIf { it.isNotEmpty() }
        val directory = if (relative != null) {
            Environment.resolveRelativePath(relative)
        } else {
            Environment.getExternalStoragePublicDirectory(defaultDirectory(kind))
        }
        val baseName = displayName ?: "BakaBacker_${System.currentTimeMillis()}"
        val withExtension = if (baseName.contains('.') || mime == null) {
            baseName
        } else {
            android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.let { "$baseName.$it" } ?: baseName
        }
        val target = uniqueFile(File(directory, sanitize(withExtension)))
        val pending = values?.getAsBoolean(MediaStore.IS_PENDING) == true
        val item = synchronized(lock) {
            val parent = target.parentFile
            if (parent != null && !parent.isDirectory && !runCatching { parent.mkdirs() }.getOrDefault(false)) return null
            Item(nextId++, kind, target.absolutePath, mime, pending).also { items[it.id] = it }
        }
        persist()
        return ContentUris.withAppendedId(collectionUri(kind), item.id)
    }

    fun openOutputStream(uri: Uri, mode: String): OutputStream? {
        val file = fileFor(uri) ?: return null
        // первая запись в новый элемент коллекции начинается с пустого файла
        return FileOutputStream(file, mode.contains('a'))
    }

    fun openInputStream(uri: Uri): InputStream? {
        val file = fileFor(uri) ?: return null
        return if (file.isFile) FileInputStream(file) else null
    }

    fun update(uri: Uri, values: ContentValues?): Int {
        val item = itemFor(uri) ?: return 0
        synchronized(lock) {
            values?.getAsBoolean(MediaStore.IS_PENDING)?.let { item.pending = it }
            values?.getAsString(MediaStore.MIME_TYPE)?.let { item.mimeType = it }
            values?.getAsString(MediaStore.DISPLAY_NAME)?.takeIf { it.isNotEmpty() && it != item.name }?.let { newName ->
                val renamed = uniqueFile(File(item.file.parentFile, sanitize(newName)))
                if (!item.file.exists() || item.file.renameTo(renamed)) {
                    val moved = Item(item.id, item.kind, renamed.absolutePath, item.mimeType, item.pending)
                    items[item.id] = moved
                }
            }
        }
        persist()
        return 1
    }

    fun delete(uri: Uri): Int {
        if (!isMediaUri(uri)) return 0
        ensureLoaded()
        if (isItemUri(uri)) {
            val removed = synchronized(lock) {
                val id = itemId(uri)
                items.remove(id)
            } ?: return 0
            runCatching { if (removed.file.exists()) removed.file.delete() }
                .onFailure { Log.w(TAG, "Не удалось удалить ${removed.path}", it) }
            persist()
            return 1
        }
        // удаление всей коллекции не поддерживается: файлы пользователя не трогаем
        return 0
    }

    /**
     * Запрос: один элемент по id либо содержимое коллекции — файлы, сохранённые приложением,
     * и (для аудио) библиотека через hook приложения.
     */
    fun query(uri: Uri, projection: Array<out String>?): Cursor? {
        if (!isMediaUri(uri)) return null
        ensureLoaded()
        val kind = collectionKind(uri)
        if (isItemUri(uri)) {
            val item = itemFor(uri) ?: return null
            val columns = columnNames(projection, item)
            val cursor = MatrixCursor(columns)
            cursor.addRow(columns.map { valueFor(it, item) }.toTypedArray())
            return cursor
        }
        if (kind == null) return null
        val columns = columnNames(projection, null)
        val cursor = MatrixCursor(columns)
        for (item in synchronized(lock) { items.values.filter { it.kind == kind && !it.pending }.toList() }) {
            cursor.addRow(columns.map { valueFor(it, item) }.toTypedArray())
        }
        if (kind == "audio") {
            for (row in libraryTracks()) cursor.addRow(columns.map { valueFor(it, row) }.toTypedArray())
        }
        return cursor
    }

    /** Строка библиотеки аудио по id (для content://media/external/audio/media/<id>). */
    private fun libraryRow(id: Long): MediaAudioRow? = libraryTracks().firstOrNull { it.id == id }

    private fun libraryTracks(): List<MediaAudioRow> {
        val provider = AndroidCompatEnv.mediaAudioLibrary ?: return emptyList()
        return runCatching { provider() }.getOrElse {
            Log.w(TAG, "Библиотека аудио недоступна", it)
            emptyList()
        }
    }

    private fun valueFor(column: String, row: MediaAudioRow): Any? = when (column) {
        MediaStore._ID -> row.id
        MediaStore.TITLE -> row.title
        MediaStore.ARTIST -> row.artist
        MediaStore.ALBUM_ID -> row.albumId
        MediaStore.DATA -> row.path
        MediaStore.DISPLAY_NAME -> File(row.path).name
        MediaStore.SIZE -> File(row.path).length()
        MediaStore.DURATION -> row.durationMs
        MediaStore.IS_MUSIC -> 1
        MediaStore.ALBUM -> row.album
        MediaStore.DATE_ADDED, MediaStore.DATE_MODIFIED -> row.dateAdded.takeIf { it > 0L }
        else -> null
    }

    private fun defaultDirectory(kind: String): String = when (kind) {
        "audio" -> Environment.DIRECTORY_MUSIC
        "images" -> Environment.DIRECTORY_PICTURES
        "video" -> Environment.DIRECTORY_MOVIES
        else -> Environment.DIRECTORY_DOWNLOADS
    }

    private fun collectionUri(kind: String): Uri = Uri.parse("content://$AUTHORITY/$EXTERNAL/$kind/media")

    private fun columnNames(projection: Array<out String>?, item: Item?): Array<String> =
        projection?.toList()?.takeIf { it.isNotEmpty() }?.toTypedArray()
            ?: arrayOf(
                MediaStore._ID, MediaStore.DISPLAY_NAME, MediaStore.MIME_TYPE, MediaStore.SIZE, MediaStore.DATA,
                MediaStore.TITLE, MediaStore.DATE_ADDED
            )

    private fun valueFor(column: String, item: Item): Any? {
        val file = item.file
        return when (column) {
            MediaStore._ID -> item.id
            MediaStore.DISPLAY_NAME -> item.name
            MediaStore.MIME_TYPE -> item.mimeType ?: Uris2.mimeOf(file.name)
            MediaStore.SIZE -> file.length()
            MediaStore.DATA -> item.path
            MediaStore.TITLE -> file.nameWithoutExtension
            MediaStore.DATE_ADDED -> file.lastModified() / 1000
            MediaStore.DATE_MODIFIED -> file.lastModified() / 1000
            MediaStore.RELATIVE_PATH -> runCatching { file.parentFile?.relativeToOrNull(Environment.getExternalStorageDirectory())?.path }.getOrNull()
            MediaStore.IS_PENDING -> if (item.pending) 1 else 0
            MediaStore.IS_MUSIC -> 1
            MediaStore.DURATION -> 0L
            MediaStore.ALBUM_ID -> 0L
            else -> null
        }
    }

    private fun sanitize(name: String): String = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")

    /** Имя, не занятое другим файлом: при совпадении добавляется « (1)», « (2)», … как в загрузчиках ОС. */
    private fun uniqueFile(file: File): File {
        if (!file.exists()) return file
        val base = file.nameWithoutExtension
        val ext = file.extension.let { if (it.isEmpty()) "" else ".$it" }
        var index = 1
        while (true) {
            val candidate = File(file.parentFile, "$base ($index)$ext")
            if (!candidate.exists()) return candidate
            index++
        }
    }

    private object Uris2 {
        fun mimeOf(name: String): String? =
            android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', ""))
    }

}