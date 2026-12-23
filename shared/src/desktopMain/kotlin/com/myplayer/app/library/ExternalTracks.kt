package com.myplayer.app.library

import android.net.Uri
import com.myplayer.app.AudioTrack
import android.content.Uris
import com.myplayer.app.audio.FfmpegProbe
import com.myplayer.app.audio.FileMediaInput
import java.io.File

/**
 * Треки по адресам, пришедшим извне (перетаскивание на окно, команда системы «открыть адрес»):
 * аудиофайл — с тегами и длительностью, папка — все её аудиофайлы по имени, сетевой адрес —
 * один трек без метаданных.
 */
internal fun externalTracks(uris: List<Uri>): List<AudioTrack> {
    val tracks = ArrayList<AudioTrack>()
    for (uri in uris) {
        val file = Uris.toFileOrNull(uri)
        if (file != null) {
            if (file.isDirectory) {
                val inside = file.listFiles()?.filter { it.isFile && MusicLibrary.isAudioFile(it.name) && !it.name.startsWith(".") }
                    ?: continue
                inside.sortedBy { it.name }.mapNotNull(::localTrack).forEach(tracks::add)
            } else if (file.isFile) {
                localTrack(file)?.let(tracks::add)
            }
        } else if (uri.scheme == "http" || uri.scheme == "https") {
            tracks += remoteTrack(uri)
        }
    }
    return tracks
}

/** Трек локального файла с его тегами; null — файл не аудио или не читается. */
private fun localTrack(file: File): AudioTrack? {
    if (!MusicLibrary.isAudioFile(file.name)) return null
    val info = runCatching { FfmpegProbe.read(FileMediaInput(file)) }.getOrNull() ?: return null
    val parent = file.parentFile
    val artist = info.tag("artist")?.takeIf { it.isNotBlank() }?.trim() ?: MusicLibrary.UNKNOWN_ARTIST
    return AudioTrack(
        id = StableIds.of(file.absolutePath),
        title = info.tag("title")?.takeIf { it.isNotBlank() }?.trim() ?: file.nameWithoutExtension,
        artist = artist,
        album = info.tag("album")?.takeIf { it.isNotBlank() }?.trim() ?: MusicLibrary.NO_ALBUM,
        durationMs = info.durationUs / 1000L,
        // как MediaStore.DATE_ADDED: секунды
        dateAdded = file.lastModified() / 1000L,
        uri = Uri.fromFile(file),
        // обложка внешнего файла не попадает в кэш медиатеки — пока без неё
        albumArtUri = Uri.EMPTY,
        fileName = file.name,
        filePath = file.absolutePath,
        folderName = parent?.name?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension,
        folderPath = parent?.absolutePath ?: file.absolutePath
    )
}

/** Сетевой адрес как трек: название — последняя часть пути, длительность неизвестна. */
private fun remoteTrack(uri: Uri): AudioTrack {
    val text = uri.toString()
    val name = text.substringAfterLast('/').substringBefore('?').substringBefore('#').ifBlank { text }
    return AudioTrack(
        id = StableIds.of(text),
        title = name,
        artist = "Из интернета",
        album = "По ссылке",
        durationMs = 0L,
        dateAdded = System.currentTimeMillis() / 1000L,
        uri = uri,
        albumArtUri = Uri.EMPTY,
        fileName = name,
        filePath = null,
        folderName = "По ссылке",
        folderPath = text
    )
}
