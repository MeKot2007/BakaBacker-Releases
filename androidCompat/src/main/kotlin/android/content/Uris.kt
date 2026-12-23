package android.content

import android.net.Uri
import android.provider.DocumentsContract
import java.io.File

/** Утилиты для превращения URI общего кода в настольные пути и ссылки. */
object Uris {
    private val windowsDrivePath = Regex("^[A-Za-z]:[/\\\\].*")

    /** Файл, на который указывает URI (file://, путь без схемы, documents-tree), либо null. */
    fun toFileOrNull(uri: Uri?): File? {
        if (uri == null) return null
        // путь Windows без схемы («D:\Music\a.mp3»): буква диска могла разбиться как схема «D»
        val raw = uri.toString()
        if (windowsDrivePath.matches(raw)) return File(raw)
        return when (uri.scheme) {
            "file" -> uri.path?.let { File(it) }
            null, "" -> uri.toString().takeIf { it.startsWith("/") || windowsDrivePath.matches(it) }?.let { File(it) }
            "content" -> com.myplayer.app.compat.media.DesktopMediaStore.fileFor(uri) ?: DocumentsContract.fileFor(uri)
            else -> null
        }
    }

    /** http(s)-ссылка из URI, либо null. */
    fun toHttpUrlOrNull(uri: Uri?): String? {
        val s = uri?.toString() ?: return null
        return s.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    }

    /** MIME-тип по расширению имени файла. */
    fun mimeTypeOf(name: String): String? {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "ogg", "oga" -> "audio/ogg"
            "opus" -> "audio/opus"
            "wav" -> "audio/x-wav"
            "m4a", "mp4", "m4b" -> "audio/mp4"
            "aac" -> "audio/aac"
            "wma" -> "audio/x-ms-wma"
            "mka" -> "audio/x-matroska"
            "weba" -> "audio/webm"
            "mid", "midi" -> "audio/midi"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "bmp" -> "image/bmp"
            "lrc", "txt" -> "text/plain"
            "m3u", "m3u8" -> "audio/x-mpegurl"
            "json" -> "application/json"
            "pdf" -> "application/pdf"
            "zip" -> "application/zip"
            "mp4", "mp4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            else -> null
        }
    }

    fun isAudioMime(mime: String?): Boolean =
        mime != null && (mime.startsWith("audio/") || mime == "application/ogg")

    fun isImageMime(mime: String?): Boolean = mime != null && mime.startsWith("image/")

    /** Стабильный числовой идентификатор файла (аналог MediaStore _ID): не меняется между запусками. */
    fun idForFile(file: File): Long {
        // FNV-1a 64 по каноническому пути; старший бит обнуляем, чтобы id был положительным
        var h = 0xcbf29ce484222325UL
        for (b in file.absolutePath.encodeToByteArray()) {
            h = h xor b.toULong()
            h *= 0x100000001b3UL
        }
        return (h and 0x7FFFFFFFFFFFFFFFUL).let { if (it == 0UL) 1UL else it }.toLong()
    }

    fun isPlaylistMime(mime: String?): Boolean = mime != null && (mime.contains("mpegurl") || mime == "audio/x-scpls")
}
