package com.myplayer.app.audio

import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.sqrt
import com.myplayer.app.PcmChunks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Декодер FFmpeg на настоящих файлах:Fixture'ы в resources/audio (1 секунда, тон 440 Гц). */
class FfmpegDecoderTest {

    private fun fixture(name: String): File {
        val url = javaClass.classLoader?.getResource("audio/$name") ?: error("Нет Fixture-файла audio/$name")
        return File(url.toURI())
    }

    /** Среднеквадратичный уровень нормированных отсчётов (±1.0). */
    private fun rmsOf(decoder: FfmpegDecoder, bytes: ByteArray, length: Int): Double {
        val frameBytes = decoder.frameBytes
        var sum = 0.0
        var count = 0
        var index = 0
        while (index + frameBytes <= length) {
            when (decoder.format) {
                PcmSampleFormat.S16 -> {
                    for (ch in 0 until decoder.channels) {
                        val sample = PcmChunks.readShortLE(bytes, index + ch * 2) / 32768.0
                        sum += sample * sample
                    }
                }
                PcmSampleFormat.F32 -> {
                    for (ch in 0 until decoder.channels) {
                        val sample = PcmChunks.readFloatLE(bytes, index + ch * 4).toDouble()
                        sum += sample * sample
                    }
                }
                else -> {
                    for (ch in 0 until decoder.channels) {
                        val sample = PcmBytes.readInt32LE(bytes, index + ch * 4) / 2147483648.0
                        sum += sample * sample
                    }
                }
            }
            index += frameBytes
            count += decoder.channels
        }
        return sqrt(sum / count.coerceAtLeast(1))
    }

    private fun decodeAll(decoder: FfmpegDecoder, chunkFrames: Int = 4096): Pair<Int, ByteArray> {
        val buffer = ByteArray(2 * 1_000_000 * decoder.frameBytes)
        var total = 0
        while (true) {
            val frames = decoder.decodeInto(buffer, total * decoder.frameBytes, chunkFrames)
            if (frames <= 0) break
            total += frames
        }
        return total to buffer
    }

    @Test
    fun `lossless files decode to exact frame counts and bit depths`() {
        val expectations = listOf(
            Triple("tone_s16.wav", PcmSampleFormat.S16, 44100),
            Triple("tone_s24.wav", PcmSampleFormat.S32, 44100),
            Triple("tone_s32.wav", PcmSampleFormat.S32, 44100),
            Triple("tone_f32.wav", PcmSampleFormat.F32, 44100),
            Triple("tone16.flac", PcmSampleFormat.S16, 44100),
            Triple("tone24.flac", PcmSampleFormat.S32, 44100),
            Triple("tone_96k24.flac", PcmSampleFormat.S32, 96000),
            Triple("tone_alac.m4a", PcmSampleFormat.S32, 44100),
            Triple("tone_mono_s16.wav", PcmSampleFormat.S16, 44100)
        )
        for ((name, format, frames) in expectations) {
            FfmpegDecoder.open(FileMediaInput(fixture(name))).use { decoder ->
                assertEquals(format, decoder.format, "формат $name")
                val (decoded, buffer) = decodeAll(decoder)
                assertEquals(frames, decoded, "кадры $name")
                val rms = rmsOf(decoder, buffer, decoded * decoder.frameBytes)
                assertTrue(rms in 0.005..0.7, "уровень $name: $rms")
            }
        }
    }

    @Test
    fun `lossy files decode as float with about one second of audio`() {
        for (name in listOf("tone_cbr.mp3", "tone_vbr.mp3", "tone.ogg", "tone.opus", "tone.m4a")) {
            FfmpegDecoder.open(FileMediaInput(fixture(name))).use { decoder ->
                assertEquals(PcmSampleFormat.F32, decoder.format, "формат $name")
                assertFalse(decoder.info.integerSource, "integerSource $name")
                val (decoded, buffer) = decodeAll(decoder)
                assertTrue(abs(decoded - 44100) < 4000, "кадры $name: $decoded")
                val rms = rmsOf(decoder, buffer, decoded * decoder.frameBytes)
                assertTrue(rms in 0.005..0.7, "уровень $name: $rms")
            }
        }
    }

    @Test
    fun `stream info reports codec, bit depth, rate and duration`() {
        FfmpegDecoder.open(FileMediaInput(fixture("tone24.flac"))).use { decoder ->
            val info = decoder.info
            assertEquals("flac", info.codecName)
            assertEquals(24, info.bitsPerSample)
            assertEquals(44100, info.sampleRate)
            assertEquals(2, info.channels)
            assertTrue(info.integerSource)
            assertTrue(abs(info.durationUs - 1_000_000L) < 5_000L, "длительность ${info.durationUs}")
        }
        FfmpegDecoder.open(FileMediaInput(fixture("tone_96k24.flac"))).use { decoder ->
            assertEquals(96000, decoder.info.sampleRate)
        }
        FfmpegDecoder.open(FileMediaInput(fixture("tone_cbr.mp3"))).use { decoder ->
            assertEquals("mp3", decoder.info.codecName)
            assertEquals(0, decoder.info.bitsPerSample)
            assertTrue(decoder.info.bitRate in 150_000L..220_000L, "битрейт ${decoder.info.bitRate}")
        }
    }

    @Test
    fun `seek lands near the target and decoding continues to the end`() {
        for (name in listOf("tone24.flac", "tone_cbr.mp3", "tone_s24.wav")) {
            FfmpegDecoder.open(FileMediaInput(fixture(name))).use { decoder ->
                decoder.seekTo(500_000L)
                val buffer = ByteArray(1_000_000 * decoder.frameBytes)
                val first = decoder.decodeInto(buffer, 0, 4096)
                val startUs = decoder.chunkStartUs
                var decoded = first
                while (true) {
                    val frames = decoder.decodeInto(buffer, 0, 4096)
                    if (frames <= 0) break
                    decoded += frames
                }
                // декодер встаёт на ближайший кадр перед целью (у FLAC это до 93 мс)
                assertTrue(startUs in 400_000L..501_000L, "старт $name: $startUs")
                val expectedFrames = (1_000_000L - startUs) * decoder.sampleRate / 1_000_000L
                assertTrue(abs(decoded - expectedFrames) < 200, "$name: $decoded против $expectedFrames от $startUs")
            }
        }
    }

    @Test
    fun `small chunks give the same bytes as one big read`() {
        val big = FfmpegDecoder.open(FileMediaInput(fixture("tone_vbr.mp3"))).use { decodeAll(it) }
        val small = FfmpegDecoder.open(FileMediaInput(fixture("tone_vbr.mp3"))).use { decodeAll(it, chunkFrames = 100) }
        assertEquals(big.first, small.first)
        assertTrue(big.second.copyOfRange(0, big.first * 8).contentEquals(small.second.copyOfRange(0, small.first * 8)))
    }

    @Test
    fun `resampling changes the output rate and keeps about one second`() {
        FfmpegDecoder.open(FileMediaInput(fixture("tone_s32.wav"))).use { decoder ->
            decoder.setOutputSampleRate(48_000)
            assertEquals(48_000, decoder.sampleRate)
            assertTrue(decoder.resampling)
            val (decoded, buffer) = decodeAll(decoder)
            assertTrue(abs(decoded - 48_000) < 60, "кадры: $decoded")
            val rms = rmsOf(decoder, buffer, decoded * decoder.frameBytes)
            assertTrue(rms in 0.005..0.7, "уровень $rms")
        }
        // та же частота: ресемплирования нет, кадры те же
        FfmpegDecoder.open(FileMediaInput(fixture("tone_s32.wav"))).use { decoder ->
            decoder.setOutputSampleRate(44_100)
            assertFalse(decoder.resampling)
            val (decoded, _) = decodeAll(decoder)
            assertEquals(44_100, decoded)
        }
    }

    @Test
    fun `garbage input fails with IOException`() {
        val garbage = MemoryMediaInput(ByteArray(4096) { (it * 31).toByte() })
        assertFailsWith<IOException> { FfmpegDecoder.open(garbage) }
    }
}
