package com.myplayer.app.audio

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Устройство вывода с ускоренным ходом времени: принимает кадры и «играет» их в [timeScale]
 * раз быстрее настоящего устройства. В захват пишется уровень первого канала каждого кадра,
 * чтобы проверять отсутствие провалов и щелчков на стыках.
 */
internal class FakeAudioOutputBridge(
    private val timeScale: Double = 8.0,
    /** Устройства, которые «видны» мосту; состав можно менять во время теста (подключение, извлечение). */
    var deviceList: List<NativeAudioDevice> = listOf(defaultDevice())
) : AudioOutputBridge {
    companion object {
        const val ALL_FORMATS = NativeAudioBridge.FLAG_S16 or NativeAudioBridge.FLAG_S24 or
            NativeAudioBridge.FLAG_S32 or NativeAudioBridge.FLAG_F32

        fun defaultDevice() = NativeAudioDevice(
            "default", "Тестовое устройство", 0, ALL_FORMATS or NativeAudioBridge.FLAG_DEFAULT, 8000, 384000, 1, 8
        )
    }

    private val lock = Object()
    private val alive = AtomicBoolean(true)
    private var open = false
    private var running = false
    private var sampleRate = 0
    private var channels = 0
    private var sampleFormat = 0
    private var periodFrames = 0
    private var bufferFrames = 0
    private var written = 0L
    private var played = 0L
    private var lastError: String? = null

    /** Устройство, которое не открывается (занято или извлечено). */
    var failFor: String? = null

    /** Параметры последнего открытого потока. */
    var lastDeviceId = ""
        private set
    var lastDirect = false
        private set
    var lastFormat = 0
        private set
    var lastPeriodFrames = 0
        private set
    var lastBufferFrames = 0
        private set

    var openCount = 0
        private set
    var closeCount = 0
        private set

    /** Кадров было принято потоком в момент его закрытия — здесь новый поток продолжает сигнал. */
    var closedFrames = 0L
        private set
    var pauseCount = 0
        private set
    var flushCount = 0
        private set

    /** Частота последнего открытого потока. */
    var openedRate = 0
        private set

    private val captureSize = 1 shl 16
    private val capture = DoubleArray(captureSize)

    private val clock = Thread({
        while (alive.get()) {
            val period = synchronized(lock) { if (running) periodFrames else 0 }
            val rate = synchronized(lock) { sampleRate }
            if (period <= 0 || rate <= 0 || timeScale <= 0) {
                Thread.sleep(1)
                continue
            }
            val periodMs = period * 1000.0 / rate / timeScale
            val started = System.nanoTime()
            Thread.sleep(periodMs.toLong().coerceAtLeast(1))
            // опоздание (таймер Windows спит не короче ~15 мс, нагруженная машина) не должно
            // замедлять устройство: пропущенные периоды догоняются одним шагом
            val periods = ((System.nanoTime() - started) / 1_000_000.0 / periodMs).toInt().coerceAtLeast(1)
            synchronized(lock) {
                if (running && written > played) {
                    played = minOf(written, played + period * periods)
                    (lock as Object).notifyAll()
                }
            }
        }
    }, "fake-device").apply {
        isDaemon = true
        start()
    }

    /** Кадров принято устройством к этому моменту. */
    fun writtenFrames(): Long = synchronized(lock) { written }

    /** Захваченный уровень кадра с абсолютным индексом [frame] (0 — кадр уже вне захвата). */
    fun captured(frame: Long): Double = synchronized(lock) {
        if (frame < 0 || frame < written - captureSize || frame >= written) 0.0 else capture[(frame % captureSize).toInt()]
    }

    /**
     * Как настоящее железное устройство (ALSA hw:): оно эксклюзивно — пока его держит открытый
     * поток (наш или [failFor] — «другой процесс»), проба перечисления сообщает BUSY.
     * Плагины (default, pulse) так себя не ведут.
     */
    override fun listDevices(): List<NativeAudioDevice> {
        val heldId = synchronized(lock) { if (open) lastDeviceId else null }
        return deviceList.map { device ->
            if (device.supportsDirect && (device.id == heldId || device.id == failFor)) {
                NativeAudioDevice(
                    device.id, device.name, device.kind, device.flags or NativeAudioBridge.FLAG_BUSY,
                    device.minRate, device.maxRate, device.minChannels, device.maxChannels, device.rates
                )
            } else {
                device
            }
        }
    }

    override fun lastError(): String? = lastError

    override fun open(
        deviceId: String,
        sampleRate: Int,
        channels: Int,
        format: Int,
        direct: Boolean,
        periodFrames: Int,
        bufferFrames: Int
    ): Long {
        if (deviceId == failFor) {
            lastError = "устройство вывода занято"
            return 0L
        }
        synchronized(lock) {
            openCount++
            lastDeviceId = deviceId
            lastDirect = direct
            lastFormat = format
            lastPeriodFrames = periodFrames
            lastBufferFrames = bufferFrames
            open = true
            running = false
            this.sampleRate = sampleRate
            this.channels = channels
            sampleFormat = format
            this.periodFrames = periodFrames
            this.bufferFrames = bufferFrames
            written = 0L
            played = 0L
            openedRate = sampleRate
        }
        lastError = null
        return 1L
    }

    override fun write(handle: Long, data: ByteArray, offset: Int, length: Int): Int {
        val frameBytes = PcmSampleFormat.bytesPerSample(sampleFormat) * channels
        synchronized(lock) {
            while (true) {
                if (!open) return -1
                val free = (bufferFrames - (written - played)).toInt()
                if (free > 0) {
                    val frames = minOf(length / frameBytes, free)
                    captureFrames(data, offset, frames, frameBytes)
                    written += frames
                    running = true
                    (lock as Object).notifyAll()
                    return frames
                }
                (lock as Object).wait(100)
            }
        }
    }

    override fun writableFrames(handle: Long): Int = synchronized(lock) { (bufferFrames - (written - played)).toInt() }

    override fun delayFrames(handle: Long): Int = synchronized(lock) { (written - played).toInt() }

    override fun periodFrames(handle: Long): Int = synchronized(lock) { periodFrames }

    override fun bufferFrames(handle: Long): Int = synchronized(lock) { bufferFrames }

    override fun pause(handle: Long, drain: Boolean) {
        synchronized(lock) {
            pauseCount++
            val deadline = System.currentTimeMillis() + 2_000
            while (drain && written > played && System.currentTimeMillis() < deadline) (lock as Object).wait(5)
            running = false
            written = played
            (lock as Object).notifyAll()
        }
    }

    override fun flush(handle: Long) {
        synchronized(lock) {
            flushCount++
            written = played
            (lock as Object).notifyAll()
        }
    }

    override fun close(handle: Long) {
        synchronized(lock) {
            closeCount++
            closedFrames = written
            open = false
            running = false
            (lock as Object).notifyAll()
        }
    }

    fun shutdown() {
        alive.set(false)
        synchronized(lock) {
            open = false
            running = false
            (lock as Object).notifyAll()
        }
    }

    private fun captureFrames(data: ByteArray, offset: Int, frames: Int, frameBytes: Int) {
        for (i in 0 until frames) {
            val at = offset + i * frameBytes
            val value = when (sampleFormat) {
                PcmSampleFormat.S16 -> com.myplayer.app.PcmChunks.readShortLE(data, at) / 32768.0
                PcmSampleFormat.F32 -> com.myplayer.app.PcmChunks.readFloatLE(data, at).toDouble()
                else -> PcmBytes.readInt32LE(data, at) / 2147483648.0
            }
            capture[((written + i) % captureSize).toInt()] = value
        }
    }
}
