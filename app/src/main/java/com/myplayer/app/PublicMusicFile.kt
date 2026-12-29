package com.myplayer.app

import android.content.Context
import android.net.Uri
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class PublicTags(
    val title: String?, val artist: String?, val album: String?, val year: String?,
    val genre: String?, val number: String?, val cover: Uri
)

internal fun publicArtwork(context: Context, track: AudioTrack, picture: ByteArray?): Uri {
    if (picture == null || picture.size !in 1..8_388_608) return Uri.EMPTY
    val folder = File(context.cacheDir, "public-covers").apply { mkdirs() }
    val file = File(folder, requireNotNull(track.remoteTrackId).also { require(it.matches(Regex("m_[0-9a-f]{24}"))) })
    if (!file.exists()) {
        val temp = File.createTempFile("art", ".tmp", folder)
        try {
            temp.writeBytes(picture)
            check(temp.renameTo(file) || file.exists())
        } finally { temp.delete() }
        var size = 0L
        folder.listFiles()?.filter { it.name.startsWith("m_") }?.sortedByDescending { it.lastModified() }?.forEach {
            size += it.length()
            if (size > 64L * 1024 * 1024 && it != file) it.delete()
        }
    } else file.setLastModified(System.currentTimeMillis())
    return Uri.fromFile(file)
}

internal fun AudioTrack.withPublicTags(tags: PublicTags?): AudioTrack {
    if (tags == null) return this
    return copy(title = tags.title?.takeIf { it.isNotBlank() } ?: title,
        artist = tags.artist?.takeIf { it.isNotBlank() } ?: artist,
        album = tags.album?.takeIf { it.isNotBlank() } ?: album, albumArtUri = tags.cover)
}

private fun audioRequest(track: AudioTrack, method: String): HttpURLConnection {
    require(track.source == TrackSource.SERVER)
    val url = URL(track.uri.toString())
    require(url.path.matches(Regex("/api/media/m_[0-9a-f]{24}")))
    return (url.openConnection() as HttpURLConnection).apply {
        requestMethod = method
        instanceFollowRedirects = false
        connectTimeout = 10000
        readTimeout = 30000
        setRequestProperty("Accept-Encoding", "identity")
    }
}

private fun extensionFor(response: HttpURLConnection): String {
    check(response.responseCode == 200)
    return when (response.contentType?.substringBefore(';')?.lowercase()) {
        "audio/mpeg" -> "mp3"
        "audio/mp4" -> "m4a"
        "audio/flac" -> "flac"
        "audio/aac" -> "aac"
        "audio/wav" -> "wav"
        "audio/ogg" -> "ogg"
        "audio/opus" -> "opus"
        else -> error("Unknown format")
    }
}

internal fun downloadName(track: AudioTrack): String {
    val request = audioRequest(track, "HEAD")
    val ext = try { extensionFor(request) } finally { request.disconnect() }
    val name = (track.artist + " - " + track.title).map {
        if (it.isISOControl() || it in "\\/:*?\"<>|") '_' else it
    }.joinToString("").take(76).trim(' ','.').ifEmpty { "track" }
    return "$name.$ext"
}

internal suspend fun saveOriginal(context: Context, track: AudioTrack, name: String, uri: Uri, progress: (Float) -> Unit) {
    val request = audioRequest(track, "GET")
    val local = if (uri.scheme == "file") File(requireNotNull(uri.path)) else null
    val ext = name.substringAfterLast('.')
    val output = local?.let { if (it.extension.equals(ext,true)) it else File(it.path + "." + ext) }
    val tmp = File.createTempFile("baka-", ".part", output?.parentFile ?: context.cacheDir)
    try {
        check(extensionFor(request) == ext)
        val length = request.contentLengthLong
        check(length in 1..157286400L)
        val job = currentCoroutineContext()
        request.inputStream.use { input ->
            tmp.outputStream().use { out ->
                val buffer = ByteArray(65536)
                var total = 0L
                var last = -1
                while (true) {
                    job.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    check(total <= length)
                    out.write(buffer,0,count)
                    val percent = (100 * total / length).toInt()
                    if (percent != last) { last = percent; progress(percent / 100f) }
                }
                check(total == length)
            }
        }
        job.ensureActive()
        if (output != null) {
            java.nio.file.Files.move(tmp.toPath(), output.toPath())
        } else {
            requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { out ->
                tmp.inputStream().use { check(it.copyTo(out, 65536) == length) }
            }
        }
    } finally {
        request.disconnect()
        tmp.delete()
    }
}

internal fun readPublicTags(context: Context, track: AudioTrack): PublicTags {
    val reader = android.media.MediaMetadataRetriever()
    try {
        reader.setDataSource(track.uri.toString(), emptyMap<String,String>())
        fun tag(key: Int) = reader.extractMetadata(key)
        return PublicTags(tag(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE), tag(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: tag(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST), tag(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUM), tag(android.media.MediaMetadataRetriever.METADATA_KEY_YEAR) ?: tag(android.media.MediaMetadataRetriever.METADATA_KEY_DATE)?.take(4), tag(android.media.MediaMetadataRetriever.METADATA_KEY_GENRE), tag(android.media.MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER),
            runCatching { publicArtwork(context, track, reader.embeddedPicture) }.getOrDefault(Uri.EMPTY))
    } finally { reader.release() }
}
