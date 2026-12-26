package android.media

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.util.Log
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.compat.audio.CompatAudioBackendRegistry
import com.myplayer.app.compat.audio.PcmSink
import com.myplayer.app.compat.audio.readAllFrames
import java.io.FileDescriptor

/**
 * Desktop-реализация android.media.MediaPlayer.
 *
 * Воспроизведение построено на аудио-SPI: prepare() декодирует источник целиком в
 * 16-битный PCM через [CompatAudioBackendRegistry] (звуки приложения короткие, для них
 * модель «в памяти» соответствует ресурсам), start()/pause()/seekTo() управляют потоком,
 * который пишет интерливнутый PCM в выходную линию с честной громкостью по каналам.
 * duration/currentPosition считаются из числа кадров PCM, seekTo — пересчётом позиции.
 *
 * Пока установлен бэкенд по умолчанию (javax.sound: WAV/PCM), сжатые форматы
 * (ogg/mp3/mp4) prepare() не проходят: вместо исключения вызывается [OnErrorListener]
 * с [MEDIA_ERROR_UNSUPPORTED] — осознанное поведение до подключения десктопного
 * аудиодвижка (FFmpeg), который зарегистрирует свой бэкенд в реестре.
 *
 * Отличия от Android, осознанно принятые на Desktop:
 * - setDataSource не бросает IOException для отсутствующего файла, а переводит плеер
 *   в состояние ошибки и вызывает [OnErrorListener] ([MEDIA_ERROR_UNKNOWN]);
 * - неверный порядок вызовов (например, start() до prepare()) не бросает
 *   IllegalStateException, а логируется и игнорируется.
 */
class MediaPlayer {

    fun interface OnPreparedListener {
        fun onPrepared(mp: MediaPlayer)
    }

    fun interface OnCompletionListener {
        fun onCompletion(mp: MediaPlayer)
    }

    /** Возвращаемое значение учитывается: true — ошибка обработана, false — будет системная обработка. */
    fun interface OnErrorListener {
        fun onError(mp: MediaPlayer, what: Int, extra: Int): Boolean
    }

    private enum class State { IDLE, INITIALIZED, PREPARING, PREPARED, STARTED, PAUSED, STOPPED, COMPLETED, ERROR, RELEASED }

    /** Декодированные данные источника. */
    private class Decoded(val sampleRate: Int, val channels: Int, val pcm: ShortArray) {
        val frameCount: Long = pcm.size.toLong() / channels
        val durationMs: Long = if (sampleRate > 0) pcm.size / channels * 1000L / sampleRate else 0L
    }

    @Volatile
    private var state: State = State.IDLE

    @Volatile
    private var source: MediaSource? = null

    @Volatile
    private var decoded: Decoded? = null

    // ---- Поток воспроизведения ----
    private val playbackLock = Any()
    private var playbackThread: Thread? = null

    @Volatile
    private var positionFrames: Long = 0

    @Volatile
    private var stopRequested = false

    @Volatile
    private var pauseRequested = false

    @Volatile
    private var released = false

    // ---- Параметры ----
    @Volatile
    private var volumeL = 1f

    @Volatile
    private var volumeR = 1f

    @Volatile
    private var looping = false

    @Volatile
    private var audioAttributes: AudioAttributes? = null

    @Volatile
    private var preparedListener: OnPreparedListener? = null

    @Volatile
    private var completionListener: OnCompletionListener? = null

    @Volatile
    private var errorListener: OnErrorListener? = null

    // ---- Источники данных ----

    /** Путь к локальному файлу (file:// тоже допускается). */
    fun setDataSource(path: String?) {
        val src = MediaSource.fromPath(path)
        if (src == null) {
            Log.w(TAG, "setDataSource: файл не найден: $path")
            notifyError(MEDIA_ERROR_UNKNOWN, 0)
        } else {
            source = src
            state = State.INITIALIZED
        }
    }

    fun setDataSource(fd: FileDescriptor) = setDataSource(fd, 0, Long.MAX_VALUE shr 2)

    fun setDataSource(fd: FileDescriptor, offset: Long, length: Long) {
        source = MediaSource.fromFd(fd, offset, length)
        state = State.INITIALIZED
    }

    /** Desktop-удобство: источник из AssetFileDescriptor (например, openRawResourceFd). */
    fun setDataSource(afd: AssetFileDescriptor) {
        val src = MediaSource.fromAssetFd(afd)
        if (src == null) {
            Log.w(TAG, "setDataSource: AssetFileDescriptor недоступен")
            notifyError(MEDIA_ERROR_UNKNOWN, 0)
        } else {
            source = src
            state = State.INITIALIZED
        }
    }

    fun setDataSource(context: Context?, uri: Uri?) = setDataSource(context, uri, null)

    fun setDataSource(context: Context?, uri: Uri?, headers: Map<String, String>?) {
        // headers на Desktop не используются (нет сетевого стриминга)
        val src = MediaSource.fromUri(context, uri)
        if (src == null) {
            Log.w(TAG, "setDataSource: Uri недоступен: $uri")
            notifyError(MEDIA_ERROR_UNKNOWN, 0)
        } else {
            source = src
            state = State.INITIALIZED
        }
    }

    fun setDataSource(uri: String?, headers: Map<String, String>?) {
        setDataSource(null, uri?.let { Uri.parse(it) }, headers)
    }

    // ---- Параметры ----

    fun setAudioAttributes(attributes: AudioAttributes) {
        audioAttributes = attributes
    }

    fun setVolume(leftVolume: Float, rightVolume: Float) {
        volumeL = leftVolume.coerceIn(0f, 1f)
        volumeR = rightVolume.coerceIn(0f, 1f)
    }

    fun setLooping(looping: Boolean) {
        this.looping = looping
    }

    @set:JvmName("isLoopingProp")
    @get:JvmName("isLoopingProp")
    var isLooping: Boolean
        get() = looping
        set(value) { looping = value }

    fun isLooping(): Boolean = isLooping

    fun setOnPreparedListener(listener: OnPreparedListener?) {
        preparedListener = listener
    }

    fun setOnCompletionListener(listener: OnCompletionListener?) {
        completionListener = listener
    }

    fun setOnErrorListener(listener: OnErrorListener?) {
        errorListener = listener
    }

    // ---- Подготовка ----

    /**
     * Синхронная подготовка: читает источник и декодирует его в PCM. При ошибке
     * декодирования уведомляет [OnErrorListener] и не бросает исключений.
     */
    fun prepare() {
        when (state) {
            State.ERROR -> return // ошибка уже доставлена слушателю
            State.PREPARED, State.STARTED, State.PAUSED, State.COMPLETED -> return
            State.INITIALIZED -> Unit
            else -> {
                Log.w(TAG, "prepare() в состоянии $state — вызов игнорируется")
                return
            }
        }
        prepareInternal() ?: return
    }

    /**
     * Асинхронная подготовка: [OnPreparedListener] уведомляется в UI-потоке при успехе,
     * [OnErrorListener] — при ошибке.
     */
    fun prepareAsync() {
        if (state != State.INITIALIZED) {
            Log.w(TAG, "prepareAsync() в состоянии $state — вызов игнорируется")
            return
        }
        state = State.PREPARING
        AndroidCompatEnv.ioExecutor.execute {
            val ok = prepareInternal() != null
            val l = preparedListener
            if (ok && l != null) AndroidCompatEnv.runOnMain { if (!released) l.onPrepared(this@MediaPlayer) }
        }
    }

    /** Общая часть prepare/prepareAsync; null — ошибка уже доставлена слушателю. */
    private fun prepareInternal(): Decoded? {
        val src = source
        if (released || src == null) {
            notifyError(MEDIA_ERROR_IO, 0)
            return null
        }
        state = State.PREPARING
        val bytes = src.readBytes()
        if (bytes == null) {
            notifyError(MEDIA_ERROR_IO, 0)
            return null
        }
        val pcmSource = CompatAudioBackendRegistry.current.decodeToPcm(bytes, src.hint)
        if (pcmSource == null) {
            Log.w(TAG, "Формат «${src.hint ?: "?"}» не декодируется текущим аудио-бэкендом")
            notifyError(MEDIA_ERROR_UNSUPPORTED, 0)
            return null
        }
        val frames = pcmSource.readAllFrames()
        val data = Decoded(frames.sampleRate, frames.channels, frames.pcm)
        if (data.frameCount <= 0L) {
            notifyError(MEDIA_ERROR_MALFORMED, 0)
            return null
        }
        decoded = data
        positionFrames = 0
        state = State.PREPARED
        return data
    }

    // ---- Управление воспроизведением ----

    fun start() {
        val data = decoded ?: run {
            Log.w(TAG, "start() до prepare() — вызов игнорируется")
            return
        }
        when (state) {
            State.STARTED -> return
            State.PAUSED, State.COMPLETED -> Unit
            State.PREPARED, State.STOPPED -> Unit
            else -> {
                Log.w(TAG, "start() в состоянии $state — вызов игнорируется")
                return
            }
        }
        if (state == State.COMPLETED || state == State.STOPPED) positionFrames = 0
        stopRequested = false
        pauseRequested = false
        state = State.STARTED
        val thread = Thread({ playbackLoop(data) }, "MediaPlayerPlayback")
        playbackThread = thread
        thread.start()
    }

    private fun playbackLoop(data: Decoded) {
        val sink = CompatAudioBackendRegistry.current.openOutput(data.sampleRate, data.channels)
        if (sink == null) {
            Log.w(TAG, "Аудиовыход недоступен — воспроизведение MediaPlayer остановлено")
            notifyError(MEDIA_ERROR_IO, 0)
            return
        }
        val channels = data.channels
        val buffer = ShortArray(PLAYBACK_CHUNK_FRAMES * channels)
        sink.start()
        try {
            while (!stopRequested && !pauseRequested && !released) {
                val frameCount = data.frameCount
                if (positionFrames >= frameCount) {
                    if (looping) {
                        positionFrames = 0
                        continue
                    }
                    break
                }
                val chunk = minOf(PLAYBACK_CHUNK_FRAMES.toLong(), frameCount - positionFrames).toInt()
                var idx = 0
                val base = positionFrames
                for (f in 0 until chunk) {
                    for (c in 0 until channels) {
                        val s = data.pcm[((base + f) * channels + c).toInt()]
                        val vol = when (channels) {
                            1 -> (volumeL + volumeR) / 2f
                            else -> when (c) {
                                0 -> volumeL
                                1 -> volumeR
                                else -> (volumeL + volumeR) / 2f
                            }
                        }
                        val v = (s * vol).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        buffer[idx++] = v.toShort()
                    }
                }
                val written = sink.writeInterleaved(buffer, 0, chunk)
                if (written <= 0) break
                positionFrames += written
            }
        } catch (t: Throwable) {
            if (!released) Log.w(TAG, "Поток воспроизведения остановлен: $t")
        } finally {
            sink.stop()
            sink.close()
            synchronized(playbackLock) {
                if (playbackThread === Thread.currentThread()) playbackThread = null
            }
            if (!stopRequested && !pauseRequested && !released && positionFrames >= data.frameCount) {
                state = State.COMPLETED
                val l = completionListener
                if (l != null) AndroidCompatEnv.runOnMain { if (!released) l.onCompletion(this@MediaPlayer) }
            }
        }
    }

    private fun joinPlaybackThread() {
        val thread = synchronized(playbackLock) { playbackThread }
        if (thread != null && thread !== Thread.currentThread()) {
            try {
                thread.join(800)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        synchronized(playbackLock) { playbackThread = null }
    }

    /** Приостанавливает воспроизведение (позиция сохраняется; start() продолжит с неё). */
    fun pause() {
        if (state != State.STARTED) {
            Log.w(TAG, "pause() в состоянии $state — вызов игнорируется")
            return
        }
        pauseRequested = true
        joinPlaybackThread()
        pauseRequested = false
        state = State.PAUSED
    }

    /** Останавливает воспроизведение; для повторного старта нужен prepare()/start(). */
    fun stop() {
        if (state == State.IDLE || state == State.STOPPED || state == State.RELEASED) return
        stopRequested = true
        joinPlaybackThread()
        stopRequested = false
        positionFrames = 0
        state = State.STOPPED
    }

    /** Позиция перемотки в мс (работает в PREPARED/STARTED/PAUSED/COMPLETED). */
    fun seekTo(msec: Int) {
        val data = decoded
        if (data == null || state == State.IDLE || state == State.ERROR || state == State.RELEASED) {
            Log.w(TAG, "seekTo($msec) в состоянии $state — вызов игнорируется")
            return
        }
        val target = if (data.sampleRate > 0) msec.toLong() * data.sampleRate / 1000L else 0L
        positionFrames = target.coerceIn(0L, data.frameCount)
    }

    fun reset() {
        stopRequested = true
        joinPlaybackThread()
        stopRequested = false
        decoded = null
        source = null
        positionFrames = 0
        volumeL = 1f
        volumeR = 1f
        looping = false
        state = State.IDLE
    }

    /** Останавливает и освобождает плеер; объект непригоден для дальнейшего использования. */
    fun release() {
        if (released) return
        released = true
        stopRequested = true
        pauseRequested = false
        joinPlaybackThread()
        decoded = null
        source = null
        preparedListener = null
        completionListener = null
        errorListener = null
        state = State.RELEASED
    }

    // ---- Состояние ----

    /** Длительность в мс; -1, пока источник не подготовлен. */
    @get:JvmName("durationProp")
    val duration: Int
        get() = decoded?.durationMs?.toInt() ?: -1

    fun getDuration(): Int = duration

    /** Текущая позиция в мс. */
    @get:JvmName("currentPositionProp")
    val currentPosition: Int
        get() {
            val data = decoded ?: return 0
            if (data.sampleRate <= 0) return 0
            return (positionFrames * 1000L / data.sampleRate).toInt()
        }

    fun getCurrentPosition(): Int = currentPosition

    @get:JvmName("isPlayingProp")
    val isPlaying: Boolean
        get() = state == State.STARTED

    fun isPlaying(): Boolean = isPlaying

    /** Доставка ошибки слушателю (синхронно, из вызвавшего потока) и перевод в состояние ошибки. */
    private fun notifyError(what: Int, extra: Int) {
        if (released) return
        state = State.ERROR
        val l = errorListener
        if (l != null) {
            runCatching { l.onError(this@MediaPlayer, what, extra) }
        } else {
            Log.w(TAG, "MediaPlayer error: what=$what extra=$extra (слушатель не установлен)")
        }
    }

    companion object {
        private const val TAG = "MediaPlayer"
        private const val PLAYBACK_CHUNK_FRAMES = 4096

        const val MEDIA_ERROR_UNKNOWN = 1
        const val MEDIA_ERROR_SERVER_DIED = 100
        const val MEDIA_ERROR_IO = -1004
        const val MEDIA_ERROR_MALFORMED = -1007
        const val MEDIA_ERROR_UNSUPPORTED = -1010
        const val MEDIA_ERROR_TIMED_OUT = -110
        const val MEDIA_ERROR_NOT_VALID_FOR_PROGRESSIVE_PLAYBACK = 200

        /**
         * Создаёт и сразу подготавливает плеер для raw-ресурса (как на Android).
         * Возвращает null, если ресурс не найден или формат не декодируется.
         */
        @JvmStatic
        fun create(context: Context, resId: Int): MediaPlayer? {
            val mp = MediaPlayer()
            val uri = Uri.parse("android.resource://${context.packageName}/$resId")
            mp.setDataSource(context, uri)
            val ok = runCatching { mp.prepareInternal() != null }.getOrDefault(false)
            return if (ok) mp else {
                mp.release()
                null
            }
        }
    }
}
