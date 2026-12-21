package com.myplayer.app.library

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.myplayer.app.AudioTrack
import com.myplayer.app.audio.FileMediaInput
import com.myplayer.app.audio.FfmpegProbe
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.compat.MediaAudioRow
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.io.File
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** Устойчивые числовые идентификаторы для общего кода (плейлисты, альбомы): хеш строки без знака. */
internal object StableIds {
    fun of(text: String): Long {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        var value = 0L
        for (i in 0 until 8) value = (value shl 8) or (digest[i].toLong() and 0xFF)
        return value and Long.MAX_VALUE
    }
}

/**
 * Локальная библиотека Desktop: выбранные папки с музыкой вместо MediaStore.
 *
 * Каждый файл читается один раз: теги, длительность и наличие обложки запоминаются в кэше и
 * переводятся заново лишь при изменении размера или даты файла. Идентификаторы треков и альбомов —
 * хеш пути и названия, поэтому плейлисты переживают перезапуск. Обложки извлекаются из файлов
 * по первому требованию и лежат в кэше; отдаются по тому же адресу, что на Android:
 * content://media/external/audio/albumart/<id>.
 */
internal class MusicLibrary(
    private val context: Context,
    prefsName: String = PREFS
) : Closeable {
    companion object {
        private const val TAG = "MusicLibrary"
        const val PREFS = "baka_backer_library_prefs"
        private const val KEY_FOLDERS = "music_folders"
        private const val CACHE_NAME = "music_library_cache.json"
        private const val MAX_DEPTH = 64

        /** Медиатека Android не показывает звук короче 5 с (условие запроса DURATION > 5000). */
        const val MIN_DURATION_MS = 5_000L
        const val UNKNOWN_ARTIST = "Неизвестный исполнитель"
        const val NO_ALBUM = "Без альбома"

        private val AUDIO_EXTENSIONS = setOf(
            "mp3", "flac", "wav", "ogg", "oga", "opus", "m4a", "m4b", "aac", "mka", "wv", "ape",
            "aiff", "aif", "dsf", "dff", "tta", "mpga", "wma", "ac3", "mka"
        )

        fun isAudioFile(name: String): Boolean {
            val dot = name.lastIndexOf('.')
            if (dot < 0 || dot == name.length - 1) return false
            return name.substring(dot + 1).lowercase() in AUDIO_EXTENSIONS
        }

        private val ALBUM_ART_BASE: Uri = Uri.parse("content://media/external/audio/albumart")
    }

    /** Сведения одного файла, снятые при последнем чтении; [broken] — файл не открывается. */
    private class Entry(
        val path: String,
        val size: Long,
        val modified: Long,
        val title: String?,
        val artist: String?,
        val album: String?,
        val albumArtist: String?,
        val durationMs: Long,
        val bitRate: Long,
        val picture: Boolean,
        val broken: Boolean
    )

    private class TrackInfo(val track: AudioTrack, val albumId: Long, val picture: Boolean)

    private val lock = Object()
    private val artLock = Object()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    private val cacheFile = File(context.filesDir, CACHE_NAME)

    private var entries = HashMap<String, Entry>()
    private var index = emptyList<TrackInfo>()
    private var rows = emptyList<MediaAudioRow>()
    private var artSource = emptyMap<Long, String>()
    private var cacheLoaded = false
    private var watcher: FolderWatcher? = null
    private var watchingRequested = false

    /** Альбомы, у которых обложку не удалось извлечь, чтобы не перечитывать файл на каждый запрос. */
    private val artMisses = ConcurrentHashMap.newKeySet<Long>()

    // ==================== Папки ====================

    /** Папки с музыкой; пока ничего не выбрано — системная папка «Музыка». */
    fun folders(): List<File> {
        val stored = prefs.getString(KEY_FOLDERS, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        if (stored.isNotEmpty()) return stored.map { File(it) }
        return listOf(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC))
    }

    fun setFolders(paths: List<String>) {
        val normalized = paths.map { File(it).absoluteFile.normalize().absolutePath }.distinct()
        prefs.edit().putString(KEY_FOLDERS, normalized.joinToString("\n")).apply()
        if (watchingRequested) restartWatcher()
        notifyChanged()
    }

    // ==================== Библиотека ====================

    /** Треки всех папок, начиная с недавних (как запрос MediaStore на Android). */
    fun tracks(): List<AudioTrack> = snapshot().map { it.track }

    /** Строки для «медиастора»: общий код (выбор трека будильника) видит те же файлы. */
    fun mediaRows(): List<MediaAudioRow> {
        snapshot()
        return synchronized(lock) { rows }
    }

    /**
     * Снимок библиотеки. При каждом обращении папки обходятся заново — это дешёвые обращения
     * к файловой системе, поэтому и обновление вручную, и первый запуск видят все изменения;
     * сами файлы читаются только при изменении размера или даты.
     */
    private fun snapshot(): List<TrackInfo> = synchronized(lock) {
        rescanLocked()
        index
    }

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    /** Файл обложки альбома (извлекается при первом обращении); null — обложки нет. */
    fun albumArt(albumId: Long): File? {
        val source = synchronized(lock) { artSource[albumId] } ?: return null
        if (albumId in artMisses) return null
        val directory = File(context.cacheDir, "albumart")
        val target = File(directory, "$albumId.img")
        if (target.isFile) return target
        synchronized(artLock) {
            if (target.isFile) return target
            val bytes = runCatching { FfmpegProbe.readPicture(FileMediaInput(File(source))) }
                .onFailure { Log.w(TAG, "Обложка альбома $albumId не читается: $source", it) }
                .getOrNull()
            if (bytes == null || bytes.isEmpty()) {
                artMisses += albumId
                return null
            }
            if (!directory.isDirectory && !directory.mkdirs()) return null
            val temporary = File(directory, "$albumId.${System.nanoTime()}.tmp")
            try {
                temporary.writeBytes(bytes)
                if (!temporary.renameTo(target)) {
                    temporary.copyTo(target, overwrite = true)
                    temporary.delete()
                }
            } catch (e: java.io.IOException) {
                Log.w(TAG, "Обложка альбома $albumId не сохранена", e)
                temporary.delete()
                return null
            }
            return target
        }
    }

    fun startWatching() {
        watchingRequested = true
        restartWatcher()
    }

    fun stopWatching() {
        watchingRequested = false
        watcher?.close()
        watcher = null
    }

    override fun close() = stopWatching()

    // ==================== Сканрование ====================

    private fun restartWatcher() {
        watcher?.close()
        watcher = null
        val roots = folders().filter { it.isDirectory }
        watcher = FolderWatcher(roots, onChange = {
            val changed = synchronized(lock) { rescanLocked() }
            if (changed) {
                publishRowsLocked()
                for (listener in listeners) runCatching { listener() }.onFailure { Log.w(TAG, "Слушатель библиотеки", it) }
            }
        })
    }

    /** true — состав или сведения треков изменились. */
    private fun rescanLocked(): Boolean {
        val wanted = HashMap<String, LongArray>()
        for (root in folders()) if (root.isDirectory) collectFiles(root, wanted)
        loadCache()
        val kept = HashMap<String, Entry>()
        var changed = false
        for ((path, stamp) in wanted) {
            val known = entries[path]
            val entry = if (known != null && known.size == stamp[0] && known.modified == stamp[1]) {
                known
            } else {
                changed = true
                probe(path, stamp[0], stamp[1])
            }
            kept[path] = entry
        }
        if (kept.size != entries.size) changed = true
        entries = kept
        val info = kept.values
            .filter { !it.broken && (it.durationMs <= 0L || it.durationMs > MIN_DURATION_MS) }
            .map { trackInfo(it) }
            // недавние первыми; при равенстве — по имени файла, чтобы порядок не дрожал между запусками
            .sortedWith(compareByDescending<TrackInfo> { it.track.dateAdded }.thenBy { it.track.filePath })
        index = info
        rows = info.map { MediaAudioRow(it.track.id, it.track.title, it.track.artist, it.albumId, it.track.filePath ?: "", it.track.durationMs, it.track.album, it.track.dateAdded) }
        val sources = HashMap<Long, String>()
        for (item in info) {
            if (item.picture && item.albumId !in sources) sources[item.albumId] = item.track.filePath ?: continue
        }
        artSource = sources
        if (changed) {
            saveCache()
            cleanArt(sources.keys)
        }
        return changed
    }

    private fun publishRowsLocked() {
        context.contentResolver.notifyChange(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, null)
    }

    private fun notifyChanged() {
        context.contentResolver.notifyChange(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, null)
        for (listener in listeners) runCatching { listener() }.onFailure { Log.w(TAG, "Слушатель библиотеки", it) }
    }

    private fun collectFiles(root: File, into: MutableMap<String, LongArray>) {
        runCatching {
            Files.walkFileTree(root.toPath(), emptySet(), MAX_DEPTH, object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(directory: Path, attrs: BasicFileAttributes): FileVisitResult {
                    val name = directory.fileName?.toString() ?: return FileVisitResult.CONTINUE
                    // как MediaStore: скрытые папки и папки с файлом .nomedia в библиотеку не попадают
                    if (name.startsWith(".") || Files.exists(directory.resolve(".nomedia"))) {
                        return FileVisitResult.SKIP_SUBTREE
                    }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    val name = file.fileName?.toString() ?: return FileVisitResult.CONTINUE
                    if (isAudioFile(name) && !name.startsWith(".")) {
                        runCatching {
                            // атрибуты самого файла, а не символической ссылки на него
                            val real = Files.readAttributes(file, BasicFileAttributes::class.java)
                            into[file.toAbsolutePath().normalize().toString()] =
                                longArrayOf(real.size(), real.lastModifiedTime().toMillis())
                        }
                    }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, exc: java.io.IOException): FileVisitResult = FileVisitResult.CONTINUE
            })
        }.onFailure { Log.w(TAG, "Папка не читается: $root", it) }
    }

    private fun probe(path: String, size: Long, modified: Long): Entry {
        if (size <= 0L) return Entry(path, size, modified, null, null, null, null, 0L, 0L, false, broken = true)
        try {
            val info = FfmpegProbe.read(FileMediaInput(File(path)))
            return Entry(
                path, size, modified,
                info.tag("title"), info.tag("artist"), info.tag("album"), info.tag("album_artist", "albumartist"),
                info.durationUs / 1000L, info.bitRate, info.hasPicture, broken = false
            )
        } catch (e: Throwable) {
            // повреждённый или неподдерживаемый файл: запоминается, чтобы не перечитывать на каждом скане
            Log.w(TAG, "Файл не читается: $path")
            return Entry(path, size, modified, null, null, null, null, 0L, 0L, false, broken = true)
        }
    }

    private fun trackInfo(entry: Entry): TrackInfo {
        val file = File(entry.path)
        val parent = file.parentFile
        val artist = entry.artist?.takeIf { it.isNotBlank() }?.trim() ?: UNKNOWN_ARTIST
        val album = entry.album?.takeIf { it.isNotBlank() }?.trim() ?: NO_ALBUM
        val albumArtist = entry.albumArtist?.takeIf { it.isNotBlank() }?.trim() ?: artist
        // альбом — исполнитель альбома и название: та же связка, по которой MediaStore объединяет треки
        val albumId = StableIds.of(albumArtist.lowercase().trim() + "\u0001" + album.lowercase().trim())
        val track = AudioTrack(
            id = StableIds.of(entry.path),
            title = entry.title?.takeIf { it.isNotBlank() }?.trim() ?: file.nameWithoutExtension,
            artist = artist,
            album = album,
            durationMs = entry.durationMs,
            // как MediaStore.DATE_ADDED: секунды
            dateAdded = entry.modified / 1000L,
            uri = Uri.fromFile(file),
            albumArtUri = ContentUris.withAppendedId(ALBUM_ART_BASE, albumId),
            fileName = file.name,
            filePath = file.absolutePath,
            folderName = parent?.name?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension,
            folderPath = parent?.absolutePath ?: file.absolutePath
        )
        return TrackInfo(track, albumId, entry.picture)
    }

    // ==================== Кэш ====================

    private fun loadCache() {
        if (cacheLoaded) return
        cacheLoaded = true
        val restored = HashMap<String, Entry>()
        runCatching {
            if (!cacheFile.isFile) return
            val files = JSONObject(cacheFile.readText(Charsets.UTF_8)).optJSONArray("files") ?: return
            for (i in 0 until files.length()) {
                val item = files.getJSONObject(i)
                val path = item.getString("p")
                restored[path] = Entry(
                    path, item.getLong("s"), item.getLong("m"),
                    item.optString("t").takeIf { it.isNotEmpty() },
                    item.optString("a").takeIf { it.isNotEmpty() },
                    item.optString("b").takeIf { it.isNotEmpty() },
                    item.optString("g").takeIf { it.isNotEmpty() },
                    item.optLong("d"), item.optLong("r"), item.optBoolean("i"), item.optBoolean("x")
                )
            }
        }.onFailure { Log.w(TAG, "Кэш библиотеки не читается: файлы будут прочитаны заново", it) }
        entries = restored
    }

    private fun saveCache() {
        runCatching {
            val files = JSONArray()
            for (entry in entries.values) {
                files.put(
                    JSONObject()
                        .put("p", entry.path).put("s", entry.size).put("m", entry.modified)
                        .putOpt("t", entry.title).putOpt("a", entry.artist).putOpt("b", entry.album).putOpt("g", entry.albumArtist)
                        .put("d", entry.durationMs).put("r", entry.bitRate).put("i", entry.picture).put("x", entry.broken)
                )
            }
            val root = JSONObject().put("version", 1).put("files", files)
            cacheFile.parentFile?.mkdirs()
            val temporary = File(cacheFile.parentFile, cacheFile.name + ".tmp")
            temporary.writeText(root.toString(), Charsets.UTF_8)
            if (!temporary.renameTo(cacheFile)) {
                temporary.copyTo(cacheFile, overwrite = true)
                temporary.delete()
            }
        }.onFailure { Log.w(TAG, "Кэш библиотеки не сохранён", it) }
    }

    /** Удаляет кэши обложек альбомов, которых больше нет в библиотеке. */
    private fun cleanArt(current: Set<Long>) {
        artMisses.retainAll(current)
        val files = File(context.cacheDir, "albumart").listFiles() ?: return
        for (file in files) {
            val id = file.name.removeSuffix(".img").toLongOrNull()
            if (id == null || id !in current) file.delete()
        }
    }
}
