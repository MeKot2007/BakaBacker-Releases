package com.myplayer.app.compat.audio

import android.util.Log
import java.io.InputStream
import javax.sound.sampled.AudioFormat as JsAudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine

/**
 * Аудио-SPI по умолчанию на javax.sound.sampled.
 *
 * Декодирует **несжатые** форматы: WAV/RIFF с целочисленным PCM 8/16/24/32 бит
 * и IEEE float 32/64 бит (включая WAVE_FORMAT_EXTENSIBLE). Всё декодируется в
 * 16-битный interleaved PCM.
 *
 * **Сжатые форматы (ogg, mp3, mp4/aac, flac, …) этот бэкенд не декодирует** и возвращает
 * null — полноценные кодеки появятся вместе с десктопным движком, который зарегистрирует
 * свой бэкенд через [CompatAudioBackendRegistry.install]. До тех пор:
 * - [android.media.SoundPool.load] логирует `Log.w` и возвращает корректный id звука,
 *   но такой звук ничего не воспроизводит (play() вернёт 0);
 * - [android.media.MediaPlayer] завершает prepare() ошибкой MEDIA_ERROR_UNSUPPORTED,
 *   которую получает OnErrorListener.
 */
class JavaSoundAudioBackend : CompatAudioBackend {
    override fun decodeToPcm(data: ByteArray, hint: String?): PcmSource? {
        val wav = WavParser.parse(data)
        if (wav == null) {
            Log.w(TAG, "Формат «${hint ?: "неизвестно"}» не поддерживается JavaSoundAudioBackend (нужен WAV/PCM); " +
                "для ogg/mp3/mp4 подключите десктопный аудиодвижок через CompatAudioBackendRegistry")
            return null
        }
        return WavPcmSource(data, wav)
    }

    override fun decodeToPcm(stream: InputStream, hint: String?): PcmSource? {
        val data = try {
            stream.use { it.readBytes() }
        } catch (t: Throwable) {
            Log.w(TAG, "Не удалось прочитать поток «${hint ?: "?"}»: $t")
            return null
        }
        return decodeToPcm(data, hint)
    }

    override fun openOutput(sampleRate: Int, channels: Int): PcmSink? {
        if (sampleRate <= 0 || channels <= 0) return null
        return try {
            val format = JsAudioFormat(sampleRate.toFloat(), 16, channels, true, false)
            val line = AudioSystem.getSourceDataLine(format)
            line.open(format, bufferSizeBytes(sampleRate, channels))
            JavaSoundPcmSink(line, sampleRate, channels)
        } catch (t: Throwable) {
            Log.w(TAG, "Не удалось открыть аудиовыход (${sampleRate} Гц, $channels кан.): $t")
            null
        }
    }

    /** Буфер линии ~100 мс, округлённый до целого числа кадров. */
    private fun bufferSizeBytes(sampleRate: Int, channels: Int): Int =
        (sampleRate * channels * 2 / 10 + 1) * 2

    companion object {
        private const val TAG = "JavaSoundAudioBackend"
    }
}

/** PcmSource поверх WAV в памяти: конвертирует сэмплы исходного формата в 16 бит на лету. */
internal class WavPcmSource(private val bytes: ByteArray, private val wav: WavInfo) : PcmSource {
    private var framePos: Long = 0L
    private var closed = false

    override val sampleRate: Int get() = wav.sampleRate
    override val channels: Int get() = wav.channels
    override val frameCount: Long get() = wav.frameCount

    @Synchronized
    override fun readInterleaved(dst: ShortArray, offsetInShorts: Int, maxFrames: Int): Int {
        check(!closed) { "PcmSource закрыт" }
        if (maxFrames <= 0 || offsetInShorts < 0 || offsetInShorts + maxFrames * wav.channels > dst.size) {
            throw IndexOutOfBoundsException("readInterleaved: offset=$offsetInShorts frames=$maxFrames dst=${dst.size}")
        }
        val remaining = wav.frameCount - framePos
        val toRead = minOf(maxFrames.toLong(), remaining).toInt()
        if (toRead <= 0) return 0
        var srcByte = wav.dataOffset + framePos * wav.blockAlign
        var dstPos = offsetInShorts
        for (frame in 0 until toRead) {
            for (ch in 0 until wav.channels) {
                val bytePos = (srcByte + ch.toLong() * (wav.bitsPerSample / 8)).toInt()
                dst[dstPos++] = WavParser.sampleToShort(bytes, bytePos, wav.audioFormat, wav.bitsPerSample)
            }
            srcByte += wav.blockAlign
        }
        framePos += toRead
        return toRead
    }

    @Synchronized
    override fun skipFrames(frames: Long): Long {
        check(!closed) { "PcmSource закрыт" }
        val target = (framePos + frames).coerceIn(0L, wav.frameCount)
        val skipped = target - framePos
        framePos = target
        return skipped
    }

    override fun close() {
        closed = true
    }
}

/** PcmSink поверх javax.sound.sampled.SourceDataLine: short[] → little-endian байты. */
internal class JavaSoundPcmSink(
    private val line: SourceDataLine,
    override val sampleRate: Int,
    override val channels: Int
) : PcmSink {
    private var closed = false

    override fun start() {
        if (!closed) line.start()
    }

    override fun writeInterleaved(samples: ShortArray, offsetInShorts: Int, frameCount: Int): Int {
        if (closed) return 0
        if (frameCount <= 0) return 0
        if (offsetInShorts < 0 || offsetInShorts + frameCount * channels > samples.size) {
            throw IndexOutOfBoundsException("writeInterleaved: offset=$offsetInShorts frames=$frameCount")
        }
        val byteCount = frameCount * channels * 2
        val buffer = ByteArray(byteCount)
        var i = offsetInShorts
        var b = 0
        repeat(frameCount * channels) {
            val s = samples[i++]
            buffer[b++] = (s.toInt() and 0xFF).toByte()
            buffer[b++] = ((s.toInt() shr 8) and 0xFF).toByte()
        }
        line.write(buffer, 0, byteCount)
        return frameCount
    }

    override fun stop() {
        if (!closed) line.stop()
    }

    override fun flush() {
        if (!closed) runCatching { line.flush() }
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { line.drain() }
        runCatching { line.stop() }
        runCatching { line.close() }
    }
}
