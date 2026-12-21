package com.myplayer.app.audio

import android.util.Log
import com.myplayer.app.compat.audio.CompatAudioBackend
import com.myplayer.app.compat.audio.CompatAudioBackendRegistry
import com.myplayer.app.compat.audio.PcmSink
import com.myplayer.app.compat.audio.PcmSource
import java.io.InputStream

/** Декодированный 16-битный interleaved PCM целиком в памяти — источник для MediaPlayer/SoundPool. */
internal class DecodedPcmSource(
    override val sampleRate: Int,
    override val channels: Int,
    private val pcm: ShortArray
) : PcmSource {
    override val frameCount: Long get() = if (channels > 0) pcm.size / channels.toLong() else 0L

    /** Смещение следующего чтения в сэмплах. */
    private var position = 0

    @Volatile
    private var closed = false

    override fun readInterleaved(dst: ShortArray, offsetInShorts: Int, maxFrames: Int): Int {
        if (closed || channels <= 0 || maxFrames <= 0) return 0
        val count = minOf(maxFrames.toLong() * channels, pcm.size - position.toLong()).toInt()
        if (count <= 0) return 0
        System.arraycopy(pcm, position, dst, offsetInShorts, count)
        position += count
        return count / channels
    }

    override fun skipFrames(frames: Long): Long {
        if (closed || channels <= 0) return 0
        val count = minOf(frames * channels, pcm.size - position.toLong()).toInt()
        position += count
        return count / channels.toLong()
    }

    override fun close() {
        closed = true
    }
}

/**
 * Голос звука приложения (MediaPlayer, SoundPool): кольцевой буфер 16-битного PCM, в который
 * пишет владелец, а линия вывода читает. Буфер короткий, чтобы эффект в игре звучал сразу
 * после события. DSP плеера к таким звукам не применяется — эквалайзер, как и на Android,
 * обрабатывает только основной тракт.
 */
internal class PcmVoice(
    override val sampleRate: Int,
    override val channels: Int,
    capacityFrames: Int = ringFrames(sampleRate)
) : MixerSource {
    companion object {
        /** Запас звука приложения: столько может ждать в буфере, прежде чем прозвучит. */
        const val RING_MS = 40

        /** Длина плавного входа/выхода на краях порции — убирает щелчок (кадры). */
        const val EDGE_FADE_FRAMES = 64

        private const val MIN_RING_FRAMES = 1024

        /** Ёмкость кольца для частоты [sampleRate]. */
        fun ringFrames(sampleRate: Int): Int = maxOf(MIN_RING_FRAMES, sampleRate * RING_MS / 1000)
    }

    override val format = PcmSampleFormat.S16

    @Volatile
    override var wake: (() -> Unit)? = null

    private val lock = Object()
    private val ring = ShortArray(capacityFrames.coerceAtLeast(1) * channels)
    private var writeIndex = 0
    private var readIndex = 0

    /** Сэмплов в кольце (кадр = [channels] сэмплов). */
    private var stored = 0
    private var started = false
    private var finishing = false
    private var closed = false

    /** Кольцо опустело: следующая порция входит с плавным нарастанием. */
    private var afterSilence = true

    /** Кадров до конца звука, которые затухают (0 — звук не заканчивается). */
    private var fadeOutFrames = 0

    override fun wantsAudio(): Boolean = synchronized(lock) { stored > 0 && !closed && (started || finishing) }

    /** Разрешает вывод (аналог SourceDataLine.start()); повторный вызов ничего не меняет. */
    fun start() = synchronized(lock) {
        started = true
        if (stored > 0) wake?.invoke()
    }

    /** Приостанавливает вывод; записанное остаётся в буфере. */
    fun hold() = synchronized(lock) { started = false }

    /** Отбрасывает записанное, но ещё не проигранное. */
    fun reset() = synchronized(lock) {
        stored = 0
        writeIndex = 0
        readIndex = 0
        afterSilence = true
        lock.notifyAll()
    }

    /** Сэмплов, ещё не проигранных. */
    val pendingFrames: Int get() = synchronized(lock) { stored / channels }

    /**
     * Пишет [frameCount] кадров, ожидая, пока микшер освободит место. Возвращает число
     * записанных кадров; меньше — только если голос закрыли во время записи.
     */
    fun write(samples: ShortArray, offsetInShorts: Int, frameCount: Int): Int {
        var offset = offsetInShorts
        var remaining = frameCount
        // первая порция после тишины входит с нарастанием
        var fadeSamples = 0
        synchronized(lock) {
            if (closed) return 0
            if (afterSilence) fadeSamples = EDGE_FADE_FRAMES * channels
            afterSilence = false
        }
        var writtenSamples = 0
        while (remaining > 0) {
            var aborted = false
            synchronized(lock) {
                if (closed) {
                    aborted = true
                } else {
                    val freeFrames = (ring.size - stored) / channels
                    if (freeFrames == 0) {
                        // кольцо заполнено: ждём, пока микшер заберёт кадры
                        lock.wait(20)
                    } else {
                        val frames = minOf(remaining, freeFrames)
                        val count = frames * channels
                        var i = 0
                        while (i < count) {
                            var value = samples[offset + i]
                            val index = writtenSamples + i
                            if (index < fadeSamples) {
                                val gain = (index / channels + 1).toFloat() / EDGE_FADE_FRAMES
                                value = (value * gain).toInt().toShort()
                            }
                            ring[(writeIndex + i) % ring.size] = value
                            i++
                        }
                        writeIndex = (writeIndex + count) % ring.size
                        stored += count
                        remaining -= frames
                        offset += count
                        writtenSamples += count
                        wake?.invoke()
                    }
                }
            }
            if (aborted) break
        }
        return frameCount - remaining
    }

    /** Конец звука: последние кадры затухают, дальше голос только доигрывает записанное. */
    fun markEnd() = synchronized(lock) {
        finishing = true
        started = true
        fadeOutFrames = minOf(stored / channels, EDGE_FADE_FRAMES)
        wake?.invoke()
    }

    /**
     * Конец звука: ждёт не дольше [timeoutMs], пока устройство не примет записанное, и закрывает
     * голос. Недоигранное после ожидания отбрасывается.
     */
    fun finish(timeoutMs: Long) {
        markEnd()
        synchronized(lock) {
            val deadline = System.nanoTime() + timeoutMs * 1_000_000L
            while (stored > 0 && System.nanoTime() < deadline) {
                lock.wait(10)
                wake?.invoke()
            }
            closed = true
            lock.notifyAll()
        }
    }

    override fun renderInto(buffer: DoubleArray, offsetSamples: Int, frames: Int, add: Boolean): Int {
        val taken: Int
        synchronized(lock) {
            if (closed || stored == 0 || !(started || finishing) || frames <= 0) return 0
            taken = minOf(frames, stored / channels)
            val count = taken * channels
            var position = readIndex
            var out = offsetSamples
            var left = count
            var fade = fadeOutFrames
            // кольцо читается одним или двумя непрерывными отрезками
            while (left > 0) {
                val segment = minOf(left, ring.size - position)
                var i = 0
                while (i < segment) {
                    var value = ring[position + i] / 32768.0
                    // кадры конца звука затухают до нуля
                    if (fade in 1..EDGE_FADE_FRAMES) value *= fade.toDouble() / EDGE_FADE_FRAMES
                    if (add) buffer[out] += value else buffer[out] = value
                    out++
                    i++
                    if (i % channels == 0 && fade > 0) fade--
                }
                position = (position + segment) % ring.size
                left -= segment
            }
            readIndex = position
            stored -= count
            fadeOutFrames = (fadeOutFrames - taken).coerceAtLeast(0)
            if (stored == 0) {
                afterSilence = true
                fadeOutFrames = 0
            }
            lock.notifyAll()
        }
        return taken
    }
}

/** Выходная линия одного звука приложения: голос на линии вывода движка. */
internal class EnginePcmSink(
    private val voice: PcmVoice,
    private val line: AudioOutputLine
) : PcmSink {
    override val sampleRate: Int get() = voice.sampleRate
    override val channels: Int get() = voice.channels

    private val lock = Object()
    private var attached = false

    override fun start() {
        synchronized(lock) {
            if (!attached) {
                attached = true
                line.addSource(voice)
            }
        }
        voice.start()
    }

    override fun writeInterleaved(samples: ShortArray, offsetInShorts: Int, frameCount: Int): Int =
        voice.write(samples, offsetInShorts, frameCount)

    override fun stop() = voice.hold()

    override fun flush() {
        voice.reset()
        line.flushNow()
    }

    override fun close() {
        // записанное должно прозвучать: MediaPlayer закрывает линию сразу после последней порции
        voice.finish(DRAIN_TIMEOUT_MS)
        synchronized(lock) {
            if (attached) {
                attached = false
                line.removeSource(voice)
            }
        }
        line.closeAfterDrain()
    }

    companion object {
        /** Запас на доигрывание: буфер кольца и устройства с большим запасом. */
        private const val DRAIN_TIMEOUT_MS = 1_500L
    }
}

/**
 * Аудио-бэкенд Desktop для MediaPlayer/SoundPool/MediaExtractor: декодирование любых
 * форматов через FFmpeg и вывод через линию движка на системное устройство (прямой тракт
 * ЦАП остаётся за плеером, как и на Android).
 */
internal class FfmpegAudioBackend(
    private val bridge: AudioOutputBridge,
    private val profile: () -> OutputProfile
) : CompatAudioBackend {
    override fun decodeToPcm(data: ByteArray, hint: String?): PcmSource? = decode(MemoryMediaInput(data))

    override fun decodeToPcm(stream: InputStream, hint: String?): PcmSource? = try {
        decode(MemoryMediaInput(stream.use { it.readBytes() }))
    } catch (e: Throwable) {
        null
    }

    private fun decode(input: MediaInput): PcmSource? = try {
        decodeAll(input)
    } catch (e: Throwable) {
        null
    }

    override fun openOutput(sampleRate: Int, channels: Int): PcmSink? {
        if (sampleRate <= 0 || channels <= 0) return null
        val current = profile()
        val voice = PcmVoice(sampleRate, channels)
        val line = AudioOutputLine(
            bridge,
            object : AudioOutputLine.Listener {
                override fun onSourceExhausted(source: DeckVoice, successor: DeckVoice?) {}

                override fun onOutputFailed(message: String) {
                    Log.w(TAG, "Звук приложения не воспроизведён: $message")
                    // устройство отказало: голос закрывается, и писатель не остаётся ждать кольцо
                    voice.finish(0)
                }
            }
        )
        line.setDevice(current.deviceId, false, current.fallbackDeviceId)
        line.setVolume(1.0)
        return EnginePcmSink(voice, line)
    }

    companion object {
        private const val TAG = "FfmpegAudioBackend"

        /** Предел декодирования в память — тот же, что у readAllFrames (2^24 сэмплов). */
        private const val MAX_BYTES = (1 shl 24) * 2

        private const val DECODE_FRAMES = 8192

        /** Декодирует источник целиком в 16-битный PCM; null — формат не распознан. */
        private fun decodeAll(input: MediaInput): PcmSource? =
            FfmpegDecoder.open(input, targetFormat = PcmSampleFormat.S16).use { decoder ->
                val channels = decoder.channels
                if (channels <= 0) return null
                val chunk = ByteArray(decoder.frameBytes * DECODE_FRAMES)
                var out = ByteArray(64 * 1024)
                var size = 0
                while (true) {
                    val frames = decoder.decodeInto(chunk, 0, DECODE_FRAMES)
                    if (frames <= 0) break
                    val bytes = frames * decoder.frameBytes
                    if (size + bytes > MAX_BYTES) break
                    while (size + bytes > out.size) out = out.copyOf(minOf(out.size * 2, MAX_BYTES))
                    System.arraycopy(chunk, 0, out, size, bytes)
                    size += bytes
                }
                if (size < 2) return null
                val shorts = ShortArray(size / 2)
                var i = 0
                var j = 0
                while (i + 1 < size) {
                    shorts[j++] = ((out[i].toInt() and 0xFF) or (out[i + 1].toInt() shl 8)).toShort()
                    i += 2
                }
                DecodedPcmSource(decoder.sampleRate, channels, shorts)
            }
    }
}

/**
 * Подключает звуки приложения (игры, предпрослушивание, будильник) к движку: MediaPlayer и
 * SoundPool общего кода декодируют любые форматы и выводят звук через линию движка
 * на системное устройство.
 */
fun installDesktopAudio() {
    CompatAudioBackendRegistry.install(
        FfmpegAudioBackend(DesktopAudioEngine.bridge) { DesktopAudioEngine.profileFor(primary = false) }
    )
}
