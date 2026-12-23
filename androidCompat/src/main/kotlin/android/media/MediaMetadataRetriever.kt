package android.media

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.util.Log
import java.io.FileDescriptor

/**
 * Desktop-реализация android.media.MediaMetadataRetriever для аудиофайлов.
 *
 * Поддерживаются контейнеры WAV (RIFF+INFO), MP3 (ID3v1/v2.3/v2.4 + Xing), FLAC
 * (STREAMINFO + VORBIS_COMMENT + PICTURE), OGG (Vorbis/Opus + гранула последней страницы)
 * и MP4/M4A (mvhd + ilst). extractMetadata отдаёт длительность, название, исполнителя,
 * альбом, жанр, дату/год, mime, частоту дискретизации, битрейт и т.д.; [getEmbeddedPicture]
 * — встроенную обложку (ID3 APIC, FLAC PICTURE, METADATA_BLOCK_PICTURE, mp4 covr).
 * Некорректные и неопознанные файлы не бросают исключений после setDataSource — просто
 * возвращают null (KDoc-замечание: на Android бросается IllegalArgumentException при
 * setDataSource; здесь она логируется, чтобы общий код с runCatching не падал).
 *
 * Видеоданные (getFrameAtTime и т.п.) на Desktop не реализованы — приложение их не
 * использует, а видеодекодирование — задача будущего движка.
 */
class MediaMetadataRetriever {

    @Volatile
    private var source: MediaSource? = null

    @Volatile
    private var meta: AudioFileMeta? = null

    // ---- Источники данных ----

    fun setDataSource(path: String?) {
        source = MediaSource.fromPath(path)
        resetMeta()
    }

    fun setDataSource(uri: String?, headers: Map<String, String>?) {
        // headers на Desktop не используются (сетевые источники не читаются)
        source = uri?.let { MediaSource.fromUri(null, Uri.parse(it)) }
        resetMeta()
    }

    fun setDataSource(fd: FileDescriptor, offset: Long, length: Long) {
        source = MediaSource.fromFd(fd, offset, length)
        resetMeta()
    }

    fun setDataSource(fd: FileDescriptor) = setDataSource(fd, 0, Long.MAX_VALUE shr 2)

    fun setDataSource(context: Context?, uri: Uri?) {
        source = MediaSource.fromUri(context, uri)
        resetMeta()
    }

    /** Desktop-удобство: источник из AssetFileDescriptor. */
    fun setDataSource(afd: AssetFileDescriptor) {
        source = MediaSource.fromAssetFd(afd)
        resetMeta()
    }

    private fun resetMeta() {
        meta = null
    }

    /** Разбирает источник при первом обращении; null, если формат не распознан. */
    private fun ensureMeta(): AudioFileMeta? {
        meta?.let { return it }
        val src = source ?: return null
        val bytes = src.readBytes() ?: return null
        val parsed = MediaInfoParser.parse(bytes, src.hint)
        if (parsed == null) {
            Log.w(TAG, "Формат «${src.hint ?: "?"}» не поддерживается MediaMetadataRetriever")
            return null
        }
        meta = parsed
        return parsed
    }

    /**
     * Метаданные по одному из [METADATA_KEY_*]; null, если ключа/значения нет.
     * Длительность — строка с миллисекундами, как на Android.
     */
    fun extractMetadata(keyCode: Int): String? {
        val m = ensureMeta() ?: return null
        return when (keyCode) {
            MediaMetadataRetriever.METADATA_KEY_DURATION ->
                if (m.durationMs >= 0) m.durationMs.toString() else null
            MediaMetadataRetriever.METADATA_KEY_MIMETYPE -> m.mime
            MediaMetadataRetriever.METADATA_KEY_SAMPLERATE ->
                if (m.sampleRate > 0) m.sampleRate.toString() else null
            MediaMetadataRetriever.METADATA_KEY_BITRATE ->
                if (m.bitrateBps > 0) m.bitrateBps.toString() else null
            MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE ->
                if (m.bitsPerSample > 0) m.bitsPerSample.toString() else null
            MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO -> "yes"
            MediaMetadataRetriever.METADATA_KEY_NUM_TRACKS -> "1"
            else -> m.tags[keyCode]?.takeIf { it.isNotEmpty() }
        }
    }

    /** Встроенная обложка (байты изображения: png/jpeg), либо null. */
    @get:JvmName("embeddedPictureProp")
    val embeddedPicture: ByteArray?
        get() = ensureMeta()?.picture

    fun getEmbeddedPicture(): ByteArray? = embeddedPicture

    /** Освобождает данные источника. */
    fun release() {
        source = null
        meta = null
    }

    companion object {
        private const val TAG = "MediaMetadataRetriever"

        const val METADATA_KEY_CD_TRACK_NUMBER = 0
        const val METADATA_KEY_ALBUM = 1
        const val METADATA_KEY_ARTIST = 2
        const val METADATA_KEY_AUTHOR = 3
        const val METADATA_KEY_COMPOSER = 4
        const val METADATA_KEY_DATE = 5
        const val METADATA_KEY_GENRE = 6
        const val METADATA_KEY_TITLE = 7
        const val METADATA_KEY_YEAR = 8
        const val METADATA_KEY_DURATION = 9
        const val METADATA_KEY_NUM_TRACKS = 10
        const val METADATA_KEY_WRITER = 11
        const val METADATA_KEY_MIMETYPE = 12
        const val METADATA_KEY_ALBUMARTIST = 13
        const val METADATA_KEY_DISC_NUMBER = 14
        const val METADATA_KEY_COMPILATION = 15
        const val METADATA_KEY_HAS_AUDIO = 16
        const val METADATA_KEY_HAS_VIDEO = 17
        const val METADATA_KEY_VIDEO_WIDTH = 18
        const val METADATA_KEY_VIDEO_HEIGHT = 19
        const val METADATA_KEY_BITRATE = 20
        const val METADATA_KEY_LOCATION = 23
        const val METADATA_KEY_VIDEO_ROTATION = 24
        const val METADATA_KEY_CAPTURE_FRAMERATE = 25
        const val METADATA_KEY_HAS_IMAGE = 26
        const val METADATA_KEY_VIDEO_FRAME_COUNT = 32
        const val METADATA_KEY_SAMPLERATE = 38
        const val METADATA_KEY_BITS_PER_SAMPLE = 39
    }
}
