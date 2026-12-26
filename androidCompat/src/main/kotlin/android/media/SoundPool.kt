package android.media

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.util.Log
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.compat.audio.CompatAudioBackendRegistry
import com.myplayer.app.compat.audio.PcmSink
import com.myplayer.app.compat.audio.readAllFrames
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * Desktop-реализация android.media.SoundPool: микшер коротких звуков.
 *
 * Как и на Android, весь пул выводится через **одну** выходную линию (44100 Гц, 16 бит, стерео):
 * активные голоса суммируются в общий PCM-буфер с ограничением клиппинга; громкость,
 * панорама (левый/правый канал) и скорость воспроизведения (простой линейный ресемплинг)
 * применяются к каждому голосу честно, на этапе смешивания.
 *
 * Декодирование выполняется через аудио-SPI [CompatAudioBackendRegistry] в фоновом потоке;
 * о готовности звука уведомляет [OnLoadCompleteListener]. Пока установлен бэкенд по умолчанию
 * ([com.myplayer.app.compat.audio.JavaSoundAudioBackend]), сжатые форматы (ogg/mp3/mp4)
 * не декодируются: load логирует `Log.w` и возвращает корректный id, но play() для такого
 * звука вернёт 0 — звук просто не играет. Это осознанное поведение до подключения
 * десктопного аудиодвижка (FFmpeg), который зарегистрирует свой бэкенд в реестре.
 */
class SoundPool private constructor(private val maxStreams: Int, internal val audioAttributes: AudioAttributes?) {

    class Builder {
        private var maxStreams = 1
        private var attrs: AudioAttributes? = null

        /** Максимальное число одновременно играющих потоков (Android: 1..MAX_STREAMS). */
        fun setMaxStreams(maxStreams: Int): Builder = apply { this.maxStreams = maxStreams.coerceIn(1, MAX_STREAMS) }

        /** Атрибуты аудио (usage/contentType) — сохраняются для будущего десктопного движка. */
        fun setAudioAttributes(attributes: AudioAttributes): Builder = apply { attrs = attributes }

        fun build(): SoundPool = SoundPool(maxStreams, attrs)
    }

    /** Уведомление о завершении декодирования звука. status: 0 — успех, 1 — ошибка. */
    fun interface OnLoadCompleteListener {
        fun onLoadComplete(soundPool: SoundPool, sampleId: Int, status: Int)
    }

    // ---- Внутренние структуры ----

    /** Декодированный звук в памяти (interleaved 16-битный PCM). internal — для тестов микшера. */
    internal class SoundPcm(val sampleRate: Int, val channels: Int, val pcm: ShortArray)

    private class SoundEntry {
        @Volatile
        var pcm: SoundPcm? = null
    }

    /**
     * Голос — один запущенный экземпляр звука. Чистая математика смешивания вынесена в
     * [renderInto] и не зависит от аудиоустройств (тестируется напрямую).
     */
    internal class SoundVoice(
        val streamId: Int,
        val sound: SoundPcm,
        @Volatile var volumeL: Float,
        @Volatile var volumeR: Float,
        @Volatile var priority: Int,
        @Volatile var loop: Int,
        @Volatile var rate: Float,
        @Volatile var paused: Boolean,
        @Volatile var stopped: Boolean
    ) {
        /** Позиция воспроизведения в кадрах источника (дробная — из-за ресемплинга). */
        internal var pos: Double = 0.0
        internal var loopsLeft: Int = loop

        /** Один кадр интерполяции исходного PCM. */
        private fun sample(src: ShortArray, channels: Int, i0: Int, i1: Int, frac: Double, channel: Int): Float {
            val a = src[i0 * channels + channel]
            val b = src[i1 * channels + channel]
            return (a + (b - a) * frac).toFloat()
        }

        /**
         * Добавляет до [frames] кадров голоса в mix-буфер (стерео interleaved L/R).
         * Возвращает false, если голос закончился (его нужно удалить из микшера).
         */
        fun renderInto(mix: FloatArray, frames: Int, outRate: Int): Boolean {
            val pcm = sound.pcm
            val channels = sound.channels
            val srcFrames = pcm.size / channels
            if (srcFrames <= 0) return false
            // Кадров источника на один кадр выхода: скорость 1.0 при совпадении частот
            val step = rate * sound.sampleRate / outRate
            for (f in 0 until frames) {
                while (pos >= srcFrames) {
                    if (loopsLeft == 0) return false
                    if (loopsLeft > 0) loopsLeft--
                    pos -= srcFrames
                }
                val i0 = pos.toInt()
                val i1 = (i0 + 1).coerceAtMost(srcFrames - 1)
                val frac = pos - i0
                val left: Float
                val right: Float
                when {
                    channels == 1 -> {
                        val s = sample(pcm, channels, i0, i1, frac, 0)
                        left = s; right = s
                    }
                    channels == 2 -> {
                        left = sample(pcm, channels, i0, i1, frac, 0)
                        right = sample(pcm, channels, i0, i1, frac, 1)
                    }
                    else -> {
                        // Даунмикс >2 каналов в моно
                        var acc = 0f
                        for (ch in 0 until channels) acc += sample(pcm, channels, i0, i1, frac, ch)
                        val s = acc / channels
                        left = s; right = s
                    }
                }
                mix[f * 2] += left * volumeL
                mix[f * 2 + 1] += right * volumeR
                pos += step
            }
            return true
        }
    }

    // ---- Состояние пула ----

    private val soundIdGen = AtomicInteger(0)
    private val streamIdGen = AtomicInteger(0)
    private val sounds = ConcurrentHashMap<Int, SoundEntry>()
    private val voices = CopyOnWriteArrayList<SoundVoice>()
    private val mixerWake = Object()
    private var mixer: Thread? = null

    @Volatile
    private var released = false

    /** true, когда аудиовыход недоступен (устройство не открылось) — play() вернёт 0. */
    @Volatile
    private var outputUnavailable = false

    @Volatile
    private var listener: OnLoadCompleteListener? = null

    private fun activeVoices(): List<SoundVoice> = voices.filter { !it.stopped }

    /** Запускает поток микшера при первом проигрывании. */
    private fun startMixer() {
        if (released || mixer != null) return
        synchronized(this) {
            if (mixer != null) return
            val t = Thread({ mixerLoop() }, "SoundPoolMixer")
            t.isDaemon = true
            mixer = t
            t.start()
        }
    }

    /** Основной цикл микшера: смешивает активные голоса в одну выходную линию. */
    private fun mixerLoop() {
        var sink: PcmSink? = null
        val mix = FloatArray(MIXER_FRAMES * 2)
        val out = ShortArray(MIXER_FRAMES * 2)
        try {
            while (!released) {
                val active = activeVoices()
                if (active.isEmpty()) {
                    synchronized(mixerWake) {
                        if (!released && activeVoices().isEmpty()) mixerWake.wait(200)
                    }
                    continue
                }
                if (sink == null) {
                    val opened = CompatAudioBackendRegistry.current.openOutput(MIXER_SAMPLE_RATE, 2)
                    if (opened == null) {
                        Log.w(TAG, "Аудиовыход недоступен — звуки SoundPool не воспроизводятся")
                        outputUnavailable = true
                        voices.clear()
                        return
                    }
                    sink = opened
                    sink.start()
                }
                java.util.Arrays.fill(mix, 0f)
                for (voice in active) {
                    if (!voice.renderInto(mix, MIXER_FRAMES, MIXER_SAMPLE_RATE)) {
                        voices.remove(voice)
                    }
                }
                PcmResampler.clipToShorts(mix, MIXER_FRAMES, out, 0)
                val written = sink.writeInterleaved(out, 0, MIXER_FRAMES)
                if (written <= 0) break
            }
        } catch (t: Throwable) {
            if (!released) Log.w(TAG, "Микшер SoundPool остановлен: $t")
        } finally {
            sink?.close()
        }
    }

    // ---- Загрузка ----

    /** Загружает звук из raw-ресурса; возвращает id звука (или 0, если ресурс недоступен). */
    fun load(context: Context, resId: Int, priority: Int): Int {
        if (released) return 0
        return submitLoad(priority) {
            val bytes = context.resources.openRawResource(resId).use { it.readBytes() }
            bytes to resName(resId)
        }
    }

    /** Загружает звук из AssetFileDescriptor; возвращает id звука. */
    fun load(afd: AssetFileDescriptor, priority: Int): Int {
        if (released) return 0
        return submitLoad(priority) {
            val bytes = afd.createInputStream()?.use { it.readBytes() }
                ?: throw IOException("AssetFileDescriptor недоступен")
            bytes to null
        }
    }

    /** Загружает звук из файла по пути; возвращает id звука (или 0, если файла нет). */
    fun load(path: String, priority: Int): Int {
        if (released) return 0
        return submitLoad(priority) {
            val file = File(path)
            if (!file.isFile) throw IOException("Файл не найден: $path")
            file.readBytes() to file.name
        }
    }

    /**
     * Планирует чтение и декодирование в фоновом потоке; о результате уведомляет
     * [OnLoadCompleteListener] (status 0 — успех, 1 — ошибка). Параметр [priority] на
     * Desktop не влияет на порядок декодирования (очередь кодеков отсутствует) и
     * используется только в диагностике.
     */
    private fun submitLoad(priority: Int, read: () -> Pair<ByteArray, String?>): Int {
        val id = soundIdGen.incrementAndGet()
        val entry = SoundEntry()
        sounds[id] = entry
        AndroidCompatEnv.ioExecutor.execute {
            val status: Int = try {
                val (bytes, hint) = read()
                val frames = CompatAudioBackendRegistry.current.decodeToPcm(bytes, hint)?.readAllFrames()
                if (frames != null) {
                    entry.pcm = SoundPcm(frames.sampleRate, frames.channels, frames.pcm)
                    0
                } else {
                    // Бэкенд (по умолчанию JavaSound) не декодирует сжатые форматы — см. KDoc класса
                    1
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Загрузка звука id=$id (priority=$priority) не удалась: $t")
                1
            }
            if (entry.pcm == null) {
                Log.w(TAG, "Звук id=$id не будет воспроизводиться (формат не декодируется до подключения движка)")
            }
            val l = listener
            if (l != null) AndroidCompatEnv.runOnMain { if (!released) l.onLoadComplete(this@SoundPool, id, status) }
        }
        return id
    }

    /** Имя raw-ресурса — hint для логов декодера. */
    private fun resName(resId: Int): String? = android.content.res.DesktopResources.entry(resId)?.name

    // ---- Воспроизведение ----

    /**
     * Запускает воспроизведение загруженного звука; возвращает id потока (0 — запуск не
     * состоялся: звук не загружен/не декодирован, аудиовыход недоступен).
     * loop: 0 — проиграть один раз, -1 — бесконечно, >0 — число повторов.
     * rate — скорость воспроизведения (1.0 — норма; реализована линейным ресемплингом).
     */
    fun play(soundID: Int, leftVolume: Float, rightVolume: Float, priority: Int, loop: Int, rate: Float): Int {
        if (released || outputUnavailable) return 0
        val sound = sounds[soundID]?.pcm ?: return 0
        if (sound.pcm.isEmpty()) return 0

        // Android: при превышении maxStreams вытесняется поток с наименьшим приоритетом
        // (самый старый из равных приоритетов)
        while (activeVoices().size >= maxStreams) {
            val victim = activeVoices().minByOrNull { it.priority * 1_000_000L - it.streamId } ?: break
            victim.stopped = true
        }

        val voice = SoundVoice(
            streamId = streamIdGen.incrementAndGet(),
            sound = sound,
            volumeL = leftVolume.coerceIn(0f, 1f),
            volumeR = rightVolume.coerceIn(0f, 1f),
            priority = priority,
            loop = loop,
            rate = rate.coerceIn(MIN_RATE, MAX_RATE),
            paused = false,
            stopped = false
        )
        voices.add(voice)
        startMixer()
        synchronized(mixerWake) { mixerWake.notifyAll() }
        return voice.streamId
    }

    /** Останавливает поток воспроизведения. */
    fun stop(streamID: Int) {
        voices.find { it.streamId == streamID && !it.stopped }?.stopped = true
    }

    /** Приостанавливает поток (позиция сохраняется, [resume] продолжает с неё). */
    fun pause(streamID: Int) {
        voices.find { it.streamId == streamID }?.paused = true
    }

    /** Возобновляет приостановленный поток. */
    fun resume(streamID: Int) {
        val voice = voices.find { it.streamId == streamID } ?: return
        if (voice.paused) {
            voice.paused = false
            synchronized(mixerWake) { mixerWake.notifyAll() }
        }
    }

    /** Меняет громкость (0..1 по каждому каналу) уже играющего потока. */
    fun setVolume(streamID: Int, leftVolume: Float, rightVolume: Float) {
        val voice = voices.find { it.streamId == streamID } ?: return
        voice.volumeL = leftVolume.coerceIn(0f, 1f)
        voice.volumeR = rightVolume.coerceIn(0f, 1f)
    }

    /** Меняет скорость воспроизведения уже играющего потока. */
    fun setRate(streamID: Int, rate: Float) {
        voices.find { it.streamId == streamID }?.rate = rate.coerceIn(MIN_RATE, MAX_RATE)
    }

    /** Меняет число повторов уже играющего потока. */
    fun setLoop(streamID: Int, loop: Int) {
        val voice = voices.find { it.streamId == streamID } ?: return
        voice.loop = loop
        voice.loopsLeft = loop
    }

    /** Меняет приоритет уже играющего потока (участвует в вытеснении по maxStreams). */
    fun setPriority(streamID: Int, priority: Int) {
        voices.find { it.streamId == streamID }?.priority = priority
    }

    /** Убирает звук из пула; уже играющие экземпляры доигрывают. */
    fun unload(soundID: Int) {
        sounds.remove(soundID)
    }

    fun setOnLoadCompleteListener(listener: OnLoadCompleteListener?) {
        this.listener = listener
    }

    /** Останавливает всё воспроизведение и закрывает выходную линию; пул непригоден. */
    fun release() {
        if (released) return
        released = true
        voices.clear()
        sounds.clear()
        synchronized(mixerWake) { mixerWake.notifyAll() }
        mixer?.let { t ->
            try {
                t.join(300)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        mixer = null
        listener = null
    }

    companion object {
        private const val TAG = "SoundPool"

        /** Выходная линия микшера: 44100 Гц, 16 бит, стерео — по одной на пул. */
        const val MIXER_SAMPLE_RATE = 44100
        private const val MIXER_FRAMES = 1024
        private const val MIN_RATE = 0.0625f
        private const val MAX_RATE = 16f
        const val MAX_STREAMS = 32
    }
}
