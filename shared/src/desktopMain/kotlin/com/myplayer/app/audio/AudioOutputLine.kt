package com.myplayer.app.audio

import android.util.Log
import java.io.Closeable
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.LockSupport

/**
 * Линия вывода: поток микшера и одно устройство.
 *
 * Каждый период микшер собирает кадры всех звучащих источников, кодирует их в формат
 * потока и блокирующе пишет в устройство. Подготовленный голос принимает очередь в том же
 * куске, где закончился предыдущий, поэтому стык треков одной частоты бесшовный.
 * Кроме голосов плеера к линии подключаются звуки приложения ([PcmVoice]): для них очередь
 * не передаётся, они просто смешиваются с текущим звуком.
 * Когда звук не нужен дольше [idleTimeoutMs], устройство ставится на паузу.
 */
internal class AudioOutputLine(
    private val bridge: AudioOutputBridge,
    private val listener: Listener,
    private val idleTimeoutMs: Long = 3_000L
) : Closeable {
    /** Открытый поток вывода — для индикатора тракта. */
    class StreamInfo(
        val sampleRate: Int,
        val channels: Int,
        val format: Int,
        val periodFrames: Int,
        val bufferFrames: Int,
        val direct: Boolean,
        val deviceId: String,
        /** Номер по счёту с создания линии: растёт при каждом открытии потока. */
        val sequence: Long = 0L
    ) {
        /** Буфер в миллисекундах. */
        val bufferMs: Int get() = if (sampleRate > 0) bufferFrames * 1000 / sampleRate else 0
    }

    interface Listener {
        /** Звучавший источник закончился; [successor] принял очередь (null — дальше тишина). */
        fun onSourceExhausted(source: DeckVoice, successor: DeckVoice?)

        /** Устройство вывода отказало, и открыть его заново не удалось. */
        fun onOutputFailed(message: String)

        /** Поток открыт (или перенастроен под другой формат). */
        fun onStreamOpened(stream: StreamInfo) {}

        /** Основное устройство недоступно, звук временно идёт через запасное. */
        fun onOutputDegraded(message: String) {}
    }

    companion object {
        private const val TAG = "AudioLine"
        const val DEFAULT_PERIOD_MS = 10
        const val DEFAULT_BUFFER_MS = 40

        /** Сколько раз подряд можно пытаться открыть устройство, прежде чем сообщить об отказе. */
        private const val MAX_OPEN_FAILURES = 5

        /** Пауза перед повторной попыткой открыть устройство, мс. */
        private const val RETRY_DELAY_MS = 200L
    }

    /** Операции с устройством (запись куска, пауза, сброс) выполняются строго по очереди. */
    private val ioLock = Object()
    private val wake = java.util.concurrent.atomic.AtomicBoolean(false)

    @Volatile
    private var closed = false

    @Volatile
    private var deviceId = ""

    @Volatile
    private var direct = false

    @Volatile
    private var fallbackDeviceId = ""

    @Volatile
    private var periodMs = DEFAULT_PERIOD_MS

    @Volatile
    private var bufferMs = DEFAULT_BUFFER_MS

    /** Период и буфер, с которыми открыт текущий поток (0 — поток закрыт); меняются только в потоке микшера. */
    private var streamPeriodMs = 0
    private var streamBufferMs = 0

    @Volatile
    private var masterVolume = 1.0

    @Volatile
    private var sources: List<MixerSource> = emptyList()

    /** Подписчики на сведения об открытом потоке (Hi-Fi движок). */
    private val streamListeners = CopyOnWriteArrayList<Listener>()

    /** Задержка вывода в кадрах: ещё в устройстве плюс недописанный кусок. */
    @Volatile
    var latencyFrames = 0
        private set

    @Volatile
    private var latencyNanos = System.nanoTime()

    /** Частота открытого потока; 0 — поток закрыт. */
    @Volatile
    var sampleRate = 0
        private set

    @Volatile
    var channels = 0
        private set

    /** Формат отсчётов открытого потока ([PcmSampleFormat]). */
    @Volatile
    var format = 0
        private set

    private var handle = 0L
    private var streamPeriod = 0
    private var paused = false
    private var openDeviceId = ""
    private var openDirect = false

    /** Основное устройство не открылось, поток идёт через запасное (до смены устройства). */
    private var primaryFailed = false
    private var lastOpenError: String? = null
    private var mix = DoubleArray(0)
    private var bytes = ByteArray(0)

    private val thread = Thread(this::loop, "baka-mixer").apply {
        isDaemon = true
        start()
    }

    @Synchronized
    fun addSource(source: MixerSource) {
        sources = sources + source
        source.wake = { wakeup() }
        wakeup()
    }

    @Synchronized
    fun removeSource(source: MixerSource) {
        sources = sources - source
        source.wake = null
    }

    /** Подписывает на события открытия потока и отката на запасное устройство. */
    fun addStreamListener(listener: Listener) {
        streamListeners += listener
    }

    fun removeStreamListener(listener: Listener) {
        streamListeners -= listener
    }

    fun setDevice(deviceId: String, direct: Boolean, fallbackDeviceId: String = "") {
        this.deviceId = deviceId
        this.direct = direct
        this.fallbackDeviceId = fallbackDeviceId
        // устройство задано заново (подключили ЦАП, сменили режим): основное пробуется снова
        reconfigureRequested = true
        wakeup()
    }

    @Volatile
    private var reconfigureRequested = false

    fun setBuffer(periodMs: Int, bufferMs: Int) {
        if (periodMs > 0) this.periodMs = periodMs
        if (bufferMs > 0) this.bufferMs = bufferMs
        wakeup()
    }

    /** Общая громкость (0..1): единственный регулятор уровня в прямых режимах без системного микшера. */
    fun setVolume(volume: Double) {
        masterVolume = volume.coerceIn(0.0, 1.0)
    }

    /**
     * Ставит устройство на паузу и отбрасывает несыгранное. Возвращает задержку в кадрах
     * на момент остановки — на неё голоса отматывают позицию чтения.
     */
    fun pauseNow(): Long = synchronized(ioLock) {
        val latency = currentLatency()
        if (handle != 0L && !paused) {
            bridge.pause(handle, false)
            paused = true
        }
        latency.toLong()
    }

    /** Сбрасывает очередь устройства (несыгранное отбрасывается): жёсткая перемотка и остановка. */
    fun flushNow() {
        synchronized(ioLock) {
            if (handle != 0L) {
                bridge.flush(handle)
                paused = false
            }
            latencyFrames = 0
        }
    }

    /** Задержка вывода на момент [nowNanos]: из последнего замера вычитается время, прошедшее после него. */
    fun latencyAt(nowNanos: Long, rate: Int): Long {
        val measured = latencyFrames
        if (measured <= 0 || rate <= 0) return 0L
        val elapsed = (nowNanos - latencyNanos).coerceAtLeast(0L)
        return (measured - elapsed * rate / 1_000_000_000L).coerceAtLeast(0L)
    }

    fun wakeup() {
        wake.set(true)
        LockSupport.unpark(thread)
    }

    /** Число источников, подключённых к линии (диагностика и тесты). */
    val sourceCount: Int get() = sources.size

    /** Поток, открытый в данный момент; null — поток закрыт. */
    @Volatile
    var openStream: StreamInfo? = null
        private set

    private val openSequence = AtomicLong()

    override fun close() = shutdown(drain = false)

    /** Доигрывает отданное устройству и закрывает линию: хвост короткого звука не обрезается. */
    fun closeAfterDrain() = shutdown(drain = true)

    private fun shutdown(drain: Boolean) {
        if (closed) return
        closed = true
        wakeup()
        synchronized(ioLock) {
            if (drain && handle != 0L && !paused) bridge.pause(handle, true)
            closeStream()
        }
        try {
            thread.join(2_000)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private fun loop() {
        var idleSince = 0L
        var openFailures = 0
        while (!closed) {
            try {
                val list = sources
                val primary = pickPrimary(list)
                if (primary == null) {
                    val now = System.nanoTime()
                    if (idleSince == 0L) idleSince = now
                    if (now - idleSince >= idleTimeoutMs * 1_000_000L) {
                        synchronized(ioLock) {
                            if (handle != 0L && !paused) {
                                bridge.pause(handle, false)
                                paused = true
                            }
                        }
                        idleSince = now
                    }
                    awaitWork(50)
                    continue
                }
                idleSince = 0
                var failure: String?
                synchronized(ioLock) {
                    failure = if (closed) null else renderChunk(primary, list)
                }
                if (failure != null) {
                    openFailures++
                    if (openFailures >= MAX_OPEN_FAILURES) {
                        openFailures = 0
                        Log.e(TAG, "Устройство вывода недоступно: $failure")
                        listener.onOutputFailed(failure)
                        pause(RETRY_DELAY_MS * 5)
                    } else {
                        pause(RETRY_DELAY_MS)
                    }
                } else {
                    openFailures = 0
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Ошибка микшера вывода", e)
                pause(50)
            }
        }
    }

    /** Текущий голос плеера, иначе любой звучащий (затухающий голос, звук приложения). */
    private fun pickPrimary(list: List<MixerSource>): MixerSource? =
        list.firstOrNull { it is DeckVoice && it.active && it.wantsAudio() }
            ?: list.firstOrNull { it.wantsAudio() }

    private fun awaitWork(timeoutMs: Long) {
        if (wake.getAndSet(false)) return
        LockSupport.parkNanos(timeoutMs * 1_000_000L)
        wake.getAndSet(false)
    }
    /** Рендерит и записывает один период; возвращает текст ошибки устройства либо null. */
    private fun renderChunk(primary: MixerSource, list: List<MixerSource>): String? {
        if (!ensureStream(primary)) return lastOpenError
        if (paused) resumeStream()
        val frames = streamPeriod
        val ch = channels
        val frameBytes = PcmSampleFormat.bytesPerSample(format) * ch
        val samples = frames * ch
        if (mix.size < samples) mix = DoubleArray(samples)
        var rendered = primary.renderInto(mix, 0, frames, false)
        var successor: DeckVoice? = null
        var spliced = false
        val voice = primary as? DeckVoice
        if (voice != null && voice.finished) {
            val next = list.firstOrNull { it !== primary && it is DeckVoice && it.canTakeOver() } as DeckVoice?
            if (next != null) {
                successor = next
                spliced = next.sampleRate == sampleRate && next.channels == ch && next.format == format
                if (spliced) {
                    // та же частота и формат: очередь переходит в этом же куске, без зазора
                    next.takeOver()
                    rendered += next.renderInto(mix, rendered * ch, frames - rendered, false)
                }
            }
        }
        if (rendered < frames) mix.fill(0.0, rendered * ch, samples)
        for (source in list) {
            if (source !== primary && source !== successor && source.wantsAudio()) {
                source.renderInto(mix, 0, rendered, true)
            }
        }
        if (masterVolume != 1.0) {
            var i = 0
            while (i < samples) {
                mix[i] *= masterVolume
                i++
            }
        }
        val length = frames * frameBytes
        if (bytes.size < length) bytes = ByteArray(length)
        encode(samples)
        val failure = writeFully(length, frameBytes)
        if (failure != null) {
            closeStream()
            return failure
        }
        if (successor != null && !spliced) {
            // другая частота или формат: доиграть буфер до конца и перезапустить поток
            bridge.pause(handle, true)
            closeStream()
            successor.takeOver()
        }
        // голос доигран: очередь забрал [successor] (в этом же куске либо после перезапуска потока);
        // плеер узнаёт об этом один раз — по этому событию подготовленный голос становится текущим
        if (voice != null && voice.finished && !voice.exhaustionReported) {
            voice.exhaustionReported = true
            listener.onSourceExhausted(voice, successor)
        }
        return null
    }

    /** Открывает устройство под формат источника, если поток закрыт, сменился формат или устройство. */
    private fun ensureStream(source: MixerSource): Boolean {
        if (reconfigureRequested) {
            reconfigureRequested = false
            primaryFailed = false
        }
        val sameFormat = handle != 0L && source.sampleRate == sampleRate && source.channels == channels && source.format == format
        val sameDevice = (openDeviceId == deviceId && openDirect == direct) ||
            (primaryFailed && openDeviceId == fallbackDeviceId)
        // сменились период или буфер (другой режим драйвера): поток открывается заново уже с ними
        val sameBuffer = streamPeriodMs == periodMs && streamBufferMs == bufferMs
        if (sameFormat && sameDevice && sameBuffer) return true
        closeStream()
        primaryFailed = false
        val rate = source.sampleRate
        if (rate <= 0 || source.channels <= 0) {
            lastOpenError = "у источника неизвестен формат PCM"
            return false
        }
        val period = (periodMs.toLong() * rate / 1000).coerceAtLeast(16L)
        val buffer = maxOf(bufferMs.toLong() * rate / 1000, period * 2)
        var openedStream = bridge.open(deviceId, rate, source.channels, source.format, direct, period.toInt(), buffer.toInt())
        var usedDevice = deviceId
        var usedDirect = direct
        if (openedStream == 0L) {
            // основное устройство занято или исчезло (вынули ЦАП): звук идёт через запасное
            val message = bridge.lastError() ?: "не удалось открыть устройство вывода"
            if (fallbackDeviceId.isEmpty() || fallbackDeviceId == deviceId) {
                lastOpenError = message
                return false
            }
            openedStream = bridge.open(fallbackDeviceId, rate, source.channels, source.format, false, period.toInt(), buffer.toInt())
            if (openedStream == 0L) {
                lastOpenError = message
                return false
            }
            primaryFailed = true
            usedDevice = fallbackDeviceId
            usedDirect = false
            val degraded = "Устройство «$deviceId» недоступно ($message), звук идёт через «$fallbackDeviceId»"
            listener.onOutputDegraded(degraded)
            for (subscriber in streamListeners) subscriber.onOutputDegraded(degraded)
        }
        handle = openedStream
        openDeviceId = usedDevice
        openDirect = usedDirect
        sampleRate = rate
        channels = source.channels
        format = source.format
        streamPeriod = bridge.periodFrames(handle).takeIf { it > 0 } ?: period.toInt()
        paused = false
        lastOpenError = null
        val stream = StreamInfo(
            rate, channels, format, streamPeriod, bridge.bufferFrames(handle).takeIf { it > 0 } ?: buffer.toInt(),
            usedDirect, usedDevice, openSequence.incrementAndGet()
        )
        streamPeriodMs = periodMs
        streamBufferMs = bufferMs
        openStream = stream
        listener.onStreamOpened(stream)
        for (subscriber in streamListeners) subscriber.onStreamOpened(stream)
        return true
    }

    private fun closeStream() {
        if (handle != 0L) {
            bridge.close(handle)
            handle = 0L
        }
        sampleRate = 0
        channels = 0
        format = 0
        latencyFrames = 0
        openDeviceId = ""
        openDirect = false
        streamPeriodMs = 0
        streamBufferMs = 0
        openStream = null
    }

    private fun resumeStream() {
        bridge.flush(handle)
        paused = false
    }

    /** Задержка вывода прямо сейчас (в кадрах): вызывается под [ioLock], когда недописанного нет. */
    private fun currentLatency(): Int =
        if (handle == 0L) 0 else bridge.delayFrames(handle).coerceAtLeast(0)

    /** Пишет кусок целиком (устройство может принимать частями); возвращает текст ошибки либо null. */
    private fun writeFully(length: Int, frameBytes: Int): String? {
        var position = 0
        while (position < length) {
            val accepted = bridge.write(handle, bytes, position, length - position)
            if (accepted < 0) return bridge.lastError() ?: "ошибка записи в устройство вывода"
            position += accepted * frameBytes
            latencyFrames = (bridge.delayFrames(handle) + (length - position) / frameBytes).coerceAtLeast(0)
            latencyNanos = System.nanoTime()
            if (accepted == 0) pause(1)
        }
        return null
    }

    /** Кодирует собранные кадры в формат потока (little-endian). */
    private fun encode(samples: Int) {
        var i = 0
        var j = 0
        when (format) {
            PcmSampleFormat.S16 -> while (i < samples) {
                val value = Math.round(mix[i] * 32768.0).coerceIn(-32768L, 32767L).toInt()
                bytes[j] = value.toByte()
                bytes[j + 1] = (value ushr 8).toByte()
                i++
                j += 2
            }
            PcmSampleFormat.F32 -> while (i < samples) {
                PcmBytes.writeFloatLE(bytes, j, mix[i].toFloat())
                i++
                j += 4
            }
            else -> while (i < samples) {
                // 24 бита едут в 32-битном контейнере: масштаб тот же, что у S32
                val value = Math.round(mix[i] * 2147483648.0)
                    .coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
                PcmBytes.writeInt32LE(bytes, j, value)
                i++
                j += 4
            }
        }
    }

    private fun pause(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }
}
