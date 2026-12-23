package android.media

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.util.Log
import com.myplayer.app.compat.audio.CompatAudioBackendRegistry
import com.myplayer.app.compat.audio.PcmFrames
import com.myplayer.app.compat.audio.readAllFrames
import java.io.FileDescriptor
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Desktop-реализация android.media.MediaExtractor для аудиофайлов.
 *
 * setDataSource распознаёт контейнер (WAV/MP3/FLAC/OGG/MP4) и отдаёт [getTrackFormat]
 * с mime в стиле Android (audio/raw, audio/mpeg, audio/vorbis, audio/opus, audio/flac,
 * audio/mp4a-latm), sample-rate, channel-count, durationUs и bit-rate (см. [MediaFormat]).
 *
 * Постраничное чтение сэмплов (selectTrack/seekTo/readSampleData/advance/sampleTime)
 * работает для несжатых WAV: каждый кадр PCM является sync-точкой. Для сжатых форматов
 * readSampleData возвращает -1 (пакеты контейнера на Desktop не нарезаются до подключения
 * аудиодвижка; MediaCodec на Desktop не реализован).
 */
class MediaExtractor {

    private var meta: AudioFileMeta? = null
    private var pcm: PcmFrames? = null
    private var selectedTrack = -1
    private var cursorFrames: Long = 0
    private var chunkFrames = 0

    /** Однократное предупреждение о сжатых форматах на экземпляр. */
    private var warnedCompressed = false

    private fun reset() {
        meta = null
        pcm = null
        selectedTrack = -1
        cursorFrames = 0
        chunkFrames = 0
    }

    private fun setSource(src: MediaSource?) {
        reset()
        if (src == null) throw IOException("Источник медиаданных не задан")
        val bytes = src.readBytes() ?: throw IOException("Источник недоступен: ${src.hint ?: "?"}")
        val parsed = MediaInfoParser.parse(bytes, src.hint)
            ?: throw IOException("Неподдерживаемый контейнер: ${src.hint ?: "?"}")
        meta = parsed
        // Несжатые данные декодируются сразу; для сжатых бэкенд вернёт null (это штатно)
        val frames = runCatching {
            CompatAudioBackendRegistry.current.decodeToPcm(bytes, src.hint)?.readAllFrames()
        }.getOrNull()
        pcm = frames
        if (frames != null) {
            chunkFrames = (SAMPLE_CHUNK_BYTES / (frames.channels * 2)).coerceAtLeast(1)
        }
    }

    /** Путь к файлу (как Android: setDataSource(String path)). */
    fun setDataSource(path: String?) = setSource(MediaSource.fromPath(path))

    /** Сетевой источник с заголовками; строка трактуется как путь/URL. */
    fun setDataSource(uri: String?, headers: Map<String, String>?) = setDataSource(uri)

    fun setDataSource(context: Context?, uri: Uri?, headers: Map<String, String>?) =
        setSource(MediaSource.fromUri(context, uri))

    fun setDataSource(fd: FileDescriptor) = setDataSource(fd, 0, Long.MAX_VALUE shr 2)

    fun setDataSource(fd: FileDescriptor, offset: Long, length: Long) = setSource(MediaSource.fromFd(fd, offset, length))

    /** Desktop-удобство: источник из AssetFileDescriptor. */
    fun setDataSource(afd: AssetFileDescriptor) = setSource(MediaSource.fromAssetFd(afd))

    // ---- Треки и формат ----

    /** Число аудио-треков (0 или 1). */
    @get:JvmName("trackCountProp")
    val trackCount: Int
        get() = if (meta != null) 1 else 0

    fun getTrackCount(): Int = trackCount

    /**
     * MediaFormat трека: mime, sample-rate, channel-count, durationUs, bit-rate
     * (и pcm-encoding/max-input-size для WAV).
     */
    fun getTrackFormat(index: Int): MediaFormat {
        val m = meta ?: throw IllegalStateException("setDataSource не вызван")
        require(index == 0) { "Индекс трека вне диапазона: $index" }
        val format = MediaFormat()
        format.setString(MediaFormat.KEY_MIME, m.codecMime)
        if (m.sampleRate > 0) format.setInteger(MediaFormat.KEY_SAMPLE_RATE, m.sampleRate)
        if (m.channels > 0) format.setInteger(MediaFormat.KEY_CHANNEL_COUNT, m.channels)
        if (m.durationMs >= 0) format.setLong(MediaFormat.KEY_DURATION, m.durationMs * 1000L)
        if (m.bitrateBps > 0) format.setInteger(MediaFormat.KEY_BIT_RATE, m.bitrateBps)
        if (pcm != null) {
            format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, chunkFrames * m.channels * 2)
        }
        return format
    }

    fun selectTrack(index: Int) {
        check(meta != null) { "setDataSource не вызван" }
        require(index == 0) { "Индекс трека вне диапазона: $index" }
        selectedTrack = 0
        cursorFrames = 0
    }

    // ---- Чтение сэмплов ----

    /** Перемотка в микросекундах; для PCM любая позиция является sync-точкой. */
    fun seekTo(timeUs: Long, mode: Int) {
        val data = pcm
        if (data != null && data.sampleRate > 0) {
            cursorFrames = (timeUs * data.sampleRate / 1_000_000L).coerceIn(0L, data.frameCount)
        }
    }

    /** Время текущего сэмпла в микросекундах (-1, когда сэмплов больше нет). */
    @get:JvmName("sampleTimeProp")
    val sampleTime: Long
        get() {
            val data = pcm ?: return -1L
            if (selectedTrack != 0 || cursorFrames >= data.frameCount) return -1L
            if (data.sampleRate <= 0) return -1L
            return cursorFrames * 1_000_000L / data.sampleRate
        }

    fun getSampleTime(): Long = sampleTime

    /**
     * Кладёт данные текущего сэмпла в [byteBuffer] со смещения [offset]; возвращает число
     * байт или -1 в конце потока / для сжатых форматов (см. KDoc класса).
     */
    fun readSampleData(byteBuffer: ByteBuffer, offset: Int): Int {
        val data = pcm
        if (data == null) {
            if (meta != null && !warnedCompressed) {
                warnedCompressed = true
                Log.w(TAG, "readSampleData поддержан только для WAV/PCM; для сжатых форматов нужен аудиодвижок")
            }
            return -1
        }
        if (selectedTrack != 0 || cursorFrames >= data.frameCount) return -1
        val frames = minOf(chunkFrames.toLong(), data.frameCount - cursorFrames).toInt()
        val shortCount = frames * data.channels
        val byteCount = shortCount * 2
        val bytes = ByteArray(byteCount)
        var b = 0
        for (f in 0 until frames) {
            for (c in 0 until data.channels) {
                val s = data.pcm[((cursorFrames + f) * data.channels + c).toInt()]
                bytes[b++] = (s.toInt() and 0xFF).toByte()
                bytes[b++] = ((s.toInt() shr 8) and 0xFF).toByte()
            }
        }
        byteBuffer.position(offset)
        byteBuffer.put(bytes)
        byteBuffer.limit(byteBuffer.position())
        byteBuffer.position(offset)
        return byteCount
    }

    /** Переход к следующему сэмплу; false, когда сэмплов больше нет. */
    fun advance(): Boolean {
        val data = pcm ?: return false
        if (cursorFrames >= data.frameCount) return false
        cursorFrames += chunkFrames
        return cursorFrames < data.frameCount
    }

    /** Освобождает данные источника. */
    fun release() {
        reset()
    }

    companion object {
        private const val TAG = "MediaExtractor"
        private const val SAMPLE_CHUNK_BYTES = 65536

        const val SEEK_TO_PREVIOUS_SYNC = 0
        const val SEEK_TO_NEXT_SYNC = 1
        const val SEEK_TO_CLOSEST_SYNC = 2
        const val SAMPLE_FLAG_SYNC = 1
        const val SAMPLE_FLAG_PARTIAL_FRAME = 4
        const val SAMPLE_FLAG_ENCRYPTED = 2
    }
}
