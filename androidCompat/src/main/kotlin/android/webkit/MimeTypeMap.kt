package android.webkit

import java.net.URLConnection

/**
 * Desktop-реализация android.webkit.MimeTypeMap: соответствие «расширение ↔ MIME-тип».
 *
 * Собственная таблица покрывает музыкальные, графические и видеоформаты приложения;
 * для остальных расширений тип подсказывает таблица JDK (java.net.URLConnection).
 */
class MimeTypeMap private constructor() {
    private val mimeByExtension = HashMap<String, String>()

    init {
        for ((extension, mime) in MIME_BY_EXTENSION) addMimeTypeMapping(extension, mime)
    }

    fun getMimeTypeFromExtension(extension: String?): String? {
        if (extension.isNullOrEmpty()) return null
        val ext = extension.lowercase()
        mimeByExtension[ext]?.let { return it }
        val guessed = runCatching { URLConnection.getFileNameMap().getContentTypeFor("file.$ext") }.getOrNull()
        return guessed?.takeIf { it.isNotBlank() && it != "content/unknown" }
    }

    fun hasMimeType(mimeType: String?): Boolean = getExtensionFromMimeType(mimeType) != null

    /** Расширение по MIME-типу: по таблице (с учётом распространённых синонимов), иначе null. */
    fun getExtensionFromMimeType(mimeType: String?): String? {
        if (mimeType.isNullOrEmpty()) return null
        val base = mimeType.lowercase().substringBefore(';').trim()
        EXTENSION_BY_MIME[base]?.let { return it }
        // «audio/x-…» и «application/…» — тот же тип, что «audio/…»
        val slash = base.indexOf('/')
        if (slash > 0) {
            val subType = base.substring(slash + 1)
            if (subType.startsWith("x-")) {
                EXTENSION_BY_MIME["${base.substring(0, slash)}/${subType.removePrefix("x-")}"]?.let { return it }
            }
        }
        return null
    }

    fun hasExtension(extension: String?): Boolean = getMimeTypeFromExtension(extension) != null

    fun addMimeTypeMapping(extension: String, mimeType: String) {
        mimeByExtension[extension.lowercase()] = mimeType.lowercase()
    }

    companion object {
        private val instance = MimeTypeMap()

        fun getSingleton(): MimeTypeMap = instance

        private val MIME_BY_EXTENSION: Map<String, String> = mapOf(
            // аудио
            "mp3" to "audio/mpeg", "mp2" to "audio/mpeg", "mpga" to "audio/mpeg",
            "m4a" to "audio/mp4", "m4b" to "audio/mp4", "m4p" to "audio/mp4", "m4r" to "audio/mp4",
            "aac" to "audio/aac", "flac" to "audio/flac", "wav" to "audio/x-wav", "wave" to "audio/x-wav",
            "ogg" to "audio/ogg", "oga" to "audio/ogg", "opus" to "audio/opus", "wv" to "audio/x-wavpack",
            "ape" to "audio/x-ape", "aiff" to "audio/aiff", "aif" to "audio/aiff", "aifc" to "audio/aiff",
            "mid" to "audio/midi", "midi" to "audio/midi", "amr" to "audio/amr", "ac3" to "audio/ac3",
            "wma" to "audio/x-ms-wma", "ra" to "audio/x-pn-realaudio",
            // изображения
            "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png", "gif" to "image/gif",
            "webp" to "image/webp", "bmp" to "image/bmp", "heic" to "image/heic", "heif" to "image/heif",
            "avif" to "image/avif", "svg" to "image/svg+xml", "ico" to "image/x-icon",
            "tif" to "image/tiff", "tiff" to "image/tiff",
            // видео
            "mp4" to "video/mp4", "m4v" to "video/mp4", "mkv" to "video/x-matroska", "webm" to "video/webm",
            "mov" to "video/quicktime", "avi" to "video/x-msvideo", "3gp" to "video/3gpp", "ts" to "video/mp2t",
            // плейлисты, тексты, данные
            "m3u" to "audio/x-mpegurl", "m3u8" to "application/x-mpegurl", "pls" to "audio/x-scpls",
            "xspf" to "application/xspf+xml", "lrc" to "text/plain", "txt" to "text/plain",
            "json" to "application/json", "xml" to "application/xml", "pdf" to "application/pdf",
            "zip" to "application/zip", "gz" to "application/gzip", "csv" to "text/csv", "html" to "text/html"
        )

        /** Обратное соответствие: MIME-тип (включая распространённые синонимы) → предпочтительное расширение. */
        private val EXTENSION_BY_MIME: Map<String, String> = buildMap {
            // из синонимичных расширений (jpg/jpeg, aif/aiff, mid/midi) выбирается самое короткое
            for ((extension, mime) in MIME_BY_EXTENSION) {
                val current = this[mime]
                if (current == null || extension.length < current.length) put(mime, extension)
            }
            put("audio/wav", "wav")
            put("audio/wave", "wav")
            put("audio/vnd.wave", "wav")
            put("audio/x-m4a", "m4a")
            put("audio/m4a", "m4a")
            put("audio/mp3", "mp3")
            put("audio/x-mp3", "mp3")
            put("audio/mpeg3", "mp3")
            put("audio/x-flac", "flac")
            put("audio/x-ogg", "ogg")
            put("application/ogg", "ogg")
            put("audio/ogg; codecs=opus", "opus")
            put("audio/x-aac", "aac")
            put("audio/aacp", "aac")
            put("image/jpg", "jpg")
            put("image/pjpeg", "jpg")
            put("image/x-png", "png")
            put("image/vnd.microsoft.icon", "ico")
            put("video/x-m4v", "m4v")
        }
    }
}
