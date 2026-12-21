package com.myplayer.app.audio

import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.LineUnavailableException
import javax.sound.sampled.SourceDataLine

/**
 * Резервный вывод через Java Sound: когда нативный мост не собран для этой платформы
 * или не загрузился. Звук идёт через системный микшер (на Linux — ALSA-плагин «default»,
 * то есть PipeWire или PulseAudio), поэтому прямого режима здесь нет.
 */
internal class JavaSoundOutputBridge : AudioOutputBridge {
    private class Stream(
        val line: SourceDataLine,
        val rate: Int,
        val channels: Int,
        val frameBytes: Int,
        val periodFrames: Int,
        val bufferFrames: Int
    ) {
        var written = 0L
        var running = false
    }

    companion object {
        private const val TAG = "JavaSound"
        private const val MIN_RATE = 8000
        private const val MAX_RATE = 384000
        private const val ALL_FORMATS = NativeAudioBridge.FLAG_S16 or NativeAudioBridge.FLAG_S24 or
            NativeAudioBridge.FLAG_S32 or NativeAudioBridge.FLAG_F32
    }

    private val handles = AtomicLong(1)
    private val streams = ConcurrentHashMap<Long, Stream>()

    @Volatile
    private var lastError: String? = null

    override fun listDevices(): List<NativeAudioDevice> {
        val devices = ArrayList<NativeAudioDevice>()
        for (info in mixerInfos()) {
            val mixer = runCatching { AudioSystem.getMixer(info) }.getOrNull() ?: continue
            val hasSource = mixer.sourceLineInfo.any { it is DataLine.Info && it.lineClass == SourceDataLine::class.java }
            if (!hasSource) continue
            val isDefault = info.name.contains("[default]")
            val isUsb = (info.description ?: info.name).contains("USB", ignoreCase = true)
            devices += NativeAudioDevice(
                id = info.name,
                name = if (isDefault) "По умолчанию (Java Sound)" else info.description.ifBlank { info.name },
                kind = if (isUsb) NativeAudioBridge.KIND_USB_DAC else NativeAudioBridge.KIND_INTERNAL,
                flags = (if (isDefault) ALL_FORMATS else NativeAudioBridge.FLAG_S16 or NativeAudioBridge.FLAG_F32) or
                    (if (isDefault) NativeAudioBridge.FLAG_DEFAULT else 0),
                minRate = MIN_RATE,
                maxRate = MAX_RATE,
                minChannels = 1,
                maxChannels = 2
            )
        }
        if (devices.none { it.isDefault }) {
            devices += NativeAudioDevice(
                "", "Звук по умолчанию (Java Sound)", NativeAudioBridge.KIND_INTERNAL,
                ALL_FORMATS or NativeAudioBridge.FLAG_DEFAULT, MIN_RATE, MAX_RATE, 1, 2
            )
        }
        return devices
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
        if (direct) {
            lastError = "Резервный вывод Java Sound не поддерживает прямой режим"
            return 0L
        }
        val bytesPerSample = PcmSampleFormat.bytesPerSample(format)
        val float = format == PcmSampleFormat.F32
        val audioFormat = AudioFormat(sampleRate.toFloat(), bytesPerSample * 8, channels, true, true)
        val frameBytes = bytesPerSample * channels
        val buffer = bufferFrames.coerceAtLeast(periodFrames * 2).coerceAtLeast(256)
        return try {
            val info = DataLine.Info(SourceDataLine::class.java, audioFormat, buffer * frameBytes * 2)
            val line = if (deviceId.isEmpty()) {
                AudioSystem.getLine(info)
            } else {
                val mixerInfo = mixerInfos().firstOrNull { it.name == deviceId }
                    ?: throw LineUnavailableException("Нет устройства вывода «$deviceId»")
                AudioSystem.getMixer(mixerInfo).getLine(info)
            } as SourceDataLine
            line.open(audioFormat, buffer * frameBytes)
            val handle = handles.getAndIncrement()
            streams[handle] = Stream(line, sampleRate, channels, frameBytes, periodFrames, buffer)
            lastError = null
            handle
        } catch (e: Exception) {
            lastError = "Java Sound: ${e.message ?: e.javaClass.simpleName}"
            Log.w(TAG, "Не удалось открыть линию вывода", e)
            0L
        }
    }

    override fun write(handle: Long, data: ByteArray, offset: Int, length: Int): Int {
        val stream = streams[handle] ?: return -1
        val line = stream.line
        return try {
            // до запуска буфер не опустошается: первая порция не превышает его, затем линия стартует
            val first = if (stream.running) length else minOf(length, stream.bufferFrames * stream.frameBytes)
            line.write(data, offset, first)
            if (!stream.running) {
                line.start()
                stream.running = true
            }
            if (first < length) line.write(data, offset + first, length - first)
            val frames = length / stream.frameBytes
            stream.written += frames
            frames
        } catch (e: Exception) {
            lastError = "Java Sound: ${e.message ?: e.javaClass.simpleName}"
            -1
        }
    }

    override fun writableFrames(handle: Long): Int {
        val stream = streams[handle] ?: return 0
        return (stream.bufferFrames - (stream.written - stream.line.longFramePosition)).toInt()
    }

    override fun delayFrames(handle: Long): Int {
        val stream = streams[handle] ?: return 0
        return (stream.written - stream.line.longFramePosition).toInt()
    }

    override fun periodFrames(handle: Long): Int = streams[handle]?.periodFrames ?: 0

    override fun bufferFrames(handle: Long): Int = streams[handle]?.bufferFrames ?: 0

    override fun pause(handle: Long, drain: Boolean) {
        val stream = streams[handle] ?: return
        runCatching {
            if (drain) stream.line.drain()
            stream.line.stop()
            stream.line.flush()
            // несыгранное отброшено: счётчик кадров выравнивается на действительно проигранном
            stream.written = stream.line.longFramePosition
            stream.running = false
        }
    }

    override fun flush(handle: Long) {
        val stream = streams[handle] ?: return
        runCatching {
            stream.line.flush()
            stream.written = stream.line.longFramePosition
            stream.running = false
        }
    }

    override fun close(handle: Long) {
        val stream = streams.remove(handle) ?: return
        runCatching { stream.line.close() }
    }

    private fun mixerInfos(): List<javax.sound.sampled.Mixer.Info> = runCatching { AudioSystem.getMixerInfo().toList() }
        .getOrElse { emptyList() }
}
