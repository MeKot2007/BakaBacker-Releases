package com.myplayer.app

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class StudioEqualizerDspTest {

    private fun rms(data: DoubleArray, start: Int, end: Int): Double {
        var sum = 0.0
        for (i in start until end) {
            sum += data[i] * data[i]
        }
        return sqrt(sum / (end - start).coerceAtLeast(1))
    }

    @Test
    fun `identity bypass outputs bit-exact samples when disabled or flat`() {
        val sr = 48000
        val frames = 1024
        val origL = DoubleArray(frames) { i -> 0.5 * sin(2.0 * PI * 440.0 * i / sr) }
        val origR = DoubleArray(frames) { i -> 0.4 * sin(2.0 * PI * 880.0 * i / sr) }

        // 1. Выключен
        val coreDisabled = StudioDspCore(sr, 2).apply {
            updateConfig(
                StudioDspConfig(
                    enabled = false,
                    bandGainsDb = FloatArray(10) { 6f },
                    bassBoostStrength = 500
                )
            )
        }
        val l1 = origL.copyOf()
        val r1 = origR.copyOf()
        coreDisabled.processStereoBlock(l1, r1, frames)
        var maxErr1 = 0.0
        for (i in 0 until frames) {
            maxErr1 = maxOf(maxErr1, abs(l1[i] - origL[i]), abs(r1[i] - origR[i]))
        }
        assertEquals(0.0, maxErr1, 0.0)

        // 2. Включён, но плоский (0 дБ и все эффекты 0%)
        val coreFlat = StudioDspCore(sr, 2).apply {
            updateConfig(StudioDspConfig(enabled = true))
        }
        val l2 = origL.copyOf()
        val r2 = origR.copyOf()
        coreFlat.processStereoBlock(l2, r2, frames)
        var maxErr2 = 0.0
        for (i in 0 until frames) {
            maxErr2 = maxOf(maxErr2, abs(l2[i] - origL[i]), abs(r2[i] - origR[i]))
        }
        assertEquals(0.0, maxErr2, 0.0)
    }

    @Test
    fun `peaking eq boosts target frequency accurately without affecting distant bands`() {
        val sr = 48000
        val frames = 8192
        val gains = FloatArray(10)
        // Полоса с индексом 5 — ровно 1000 Гц (+6 dB)
        gains[5] = 6.0f
        val config = StudioDspConfig(
            enabled = true,
            bandGainsDb = gains,
            autoHeadroom = false
        )

        val core1k = StudioDspCore(sr, 2).apply { updateConfig(config) }
        val in1kL = DoubleArray(frames) { i -> 0.20 * sin(2.0 * PI * 1000.0 * i / sr) }
        val in1kR = in1kL.copyOf()
        val baseline1k = rms(in1kL, 4096, frames)
        core1k.processStereoBlock(in1kL, in1kR, frames)
        val out1k = rms(in1kL, 4096, frames)
        val gain1kDb = 20.0 * log10(out1k / baseline1k)
        assertTrue("Expected ~+6 dB at 1000 Hz, got $gain1kDb dB", gain1kDb in 5.4..6.6)

        val core62 = StudioDspCore(sr, 2).apply { updateConfig(config) }
        val in62L = DoubleArray(frames) { i -> 0.20 * sin(2.0 * PI * 62.0 * i / sr) }
        val in62R = in62L.copyOf()
        val baseline62 = rms(in62L, 4096, frames)
        core62.processStereoBlock(in62L, in62R, frames)
        val out62 = rms(in62L, 4096, frames)
        val gain62Db = 20.0 * log10(out62 / baseline62)
        assertTrue("Expected ~0 dB at distant 62 Hz, got $gain62Db dB", abs(gain62Db) < 0.5)
    }

    @Test
    fun `auto headroom and soft limiter prevent hard clipping under extreme boosts`() {
        val sr = 48000
        val frames = 8192
        val extreme = StudioDspConfig(
            enabled = true,
            bandGainsDb = FloatArray(10) { 12f },
            preampDb = 6f,
            autoHeadroom = true,
            bassBoostStrength = 1000,
            clarityStrength = 1000
        )

        val autoHr = StudioDspCore.computeAutoHeadroomDb(extreme, sr.toDouble())
        assertTrue("Expected strong negative auto-headroom, got $autoHr dB", autoHr < -8f)

        val core = StudioDspCore(sr, 2).apply { updateConfig(extreme) }
        val left = DoubleArray(frames) { i ->
            0.50 * sin(2.0 * PI * 62.0 * i / sr) +
                0.35 * sin(2.0 * PI * 1000.0 * i / sr) +
                0.15 * sin(2.0 * PI * 8000.0 * i / sr)
        }
        val right = DoubleArray(frames) { i -> left[i] }

        core.processStereoBlock(left, right, frames)

        var maxPeak = 0.0
        for (i in 0 until frames) {
            assertTrue("Left sample must be finite", left[i].isFinite())
            assertTrue("Right sample must be finite", right[i].isFinite())
            maxPeak = maxOf(maxPeak, abs(left[i]), abs(right[i]))
        }
        assertTrue("Soft limiter must keep peak strictly below 0.999, got $maxPeak", maxPeak < 0.999)
    }

    @Test
    fun `mid-side stereo widener widens high frequencies while preserving mono sub-bass`() {
        val sr = 48000
        val frames = 16384
        val wideCfg = StudioDspConfig(
            enabled = true,
            autoHeadroom = false,
            stereoWidthStrength = 1000
        )

        // Высокие частоты 3000 Гц должны заметно расширяться
        val coreHigh = StudioDspCore(sr, 2).apply { updateConfig(wideCfg) }
        val highL = DoubleArray(frames) { i -> 0.40 * sin(2.0 * PI * 3000.0 * i / sr) }
        val highR = DoubleArray(frames) { i -> 0.10 * sin(2.0 * PI * 3000.0 * i / sr) }
        coreHigh.processStereoBlock(highL, highR, frames)
        val highMid = DoubleArray(frames) { i -> 0.5 * (highL[i] + highR[i]) }
        val highSide = DoubleArray(frames) { i -> 0.5 * (highL[i] - highR[i]) }
        val highRatio = rms(highSide, 8192, frames) / rms(highMid, 8192, frames)
        // Исходный ratio = 0.15 / 0.25 = 0.60; при width=1.65 ожидаем ~0.99
        assertTrue("Expected high-freq Side/Mid ratio > 0.90, got $highRatio", highRatio > 0.90)

        // Низкий бас 50 Гц ниже 180 Гц кроссовера остаётся собранным по центру
        val coreLow = StudioDspCore(sr, 2).apply { updateConfig(wideCfg) }
        val lowL = DoubleArray(frames) { i -> 0.40 * sin(2.0 * PI * 50.0 * i / sr) }
        val lowR = DoubleArray(frames) { i -> 0.10 * sin(2.0 * PI * 50.0 * i / sr) }
        coreLow.processStereoBlock(lowL, lowR, frames)
        val lowMid = DoubleArray(frames) { i -> 0.5 * (lowL[i] + lowR[i]) }
        val lowSide = DoubleArray(frames) { i -> 0.5 * (lowL[i] - lowR[i]) }
        val lowRatio = rms(lowSide, 8192, frames) / rms(lowMid, 8192, frames)
        assertTrue("Expected 50 Hz sub-bass Side/Mid ratio < 0.72, got $lowRatio", lowRatio < 0.72)
    }

    @Test
    fun `balance attenuates opposite channel cleanly without boosting above unity`() {
        val sr = 48000
        val frames = 4096

        val coreLeft = StudioDspCore(sr, 2).apply {
            updateConfig(StudioDspConfig(enabled = true, autoHeadroom = false, balance = -1f))
        }
        val l1 = DoubleArray(frames) { i -> 0.35 * sin(2.0 * PI * 500.0 * i / sr) }
        val r1 = l1.copyOf()
        val origRms = rms(l1, 2048, frames)
        coreLeft.processStereoBlock(l1, r1, frames)
        assertTrue(rms(l1, 2048, frames) in (origRms * 0.98)..(origRms * 1.02))
        assertTrue(rms(r1, 2048, frames) < 0.001)

        val coreRight = StudioDspCore(sr, 2).apply {
            updateConfig(StudioDspConfig(enabled = true, autoHeadroom = false, balance = 1f))
        }
        val l2 = DoubleArray(frames) { i -> 0.35 * sin(2.0 * PI * 500.0 * i / sr) }
        val r2 = l2.copyOf()
        coreRight.processStereoBlock(l2, r2, frames)
        assertTrue(rms(l2, 2048, frames) < 0.001)
        assertTrue(rms(r2, 2048, frames) in (origRms * 0.98)..(origRms * 1.02))
    }

    @Test
    fun `filter stability holds across low and hi-res sample rates`() {
        val rates = intArrayOf(22050, 44100, 48000, 96000, 192000)
        val edgeGains = FloatArray(10)
        edgeGains[0] = 12f
        edgeGains[9] = 12f
        val cfg = StudioDspConfig(enabled = true, bandGainsDb = edgeGains, autoHeadroom = true)

        for (sr in rates) {
            val core = StudioDspCore(sr, 2).apply { updateConfig(cfg) }
            val frames = 4096
            val l = DoubleArray(frames) { i -> if (i < 16) 0.5 else 0.25 * sin(2.0 * PI * 1000.0 * i / sr) }
            val r = l.copyOf()
            core.processStereoBlock(l, r, frames)
            for (i in 0 until frames) {
                assertFalse("NaN at sr=$sr frame=$i", l[i].isNaN() || r[i].isNaN())
                assertTrue("Unbounded at sr=$sr", abs(l[i]) <= 1.0 && abs(r[i]) <= 1.0)
            }
        }
    }

    @Test
    fun `media3 audio processor processes 16-bit pcm stream cleanly`() {
        val processor = StudioEqualizerAudioProcessor()
        val format = AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_16BIT)
        val outFormat = processor.configure(format)
        assertEquals(format, outFormat)
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertTrue(processor.isActive)

        processor.updateConfig(
            StudioDspConfig(
                enabled = true,
                bandGainsDb = FloatArray(10) { if (it == 5) 4f else 0f },
                autoHeadroom = true
            )
        )

        val frames = 1024
        val inBuf = ByteBuffer.allocate(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            val sample = (sin(2.0 * PI * 1000.0 * i / 48000.0) * 16000.0).toInt().toShort()
            inBuf.putShort(sample)
            inBuf.putShort(sample)
        }
        inBuf.flip()

        processor.queueInput(inBuf)
        val outBuf = processor.output
        assertEquals(frames * 4, outBuf.remaining())
    }

    @Test
    fun `audio processor reads little-endian pcm correctly even when input ByteBuffer order is BIG_ENDIAN`() {
        val processor = StudioEqualizerAudioProcessor()
        val sr = 48000
        val format = AudioProcessor.AudioFormat(sr, 2, C.ENCODING_PCM_16BIT)
        processor.configure(format)
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

        processor.updateConfig(
            StudioDspConfig(
                enabled = true,
                bandGainsDb = FloatArray(10) { if (it == 5) 3f else 0f },
                autoHeadroom = false
            )
        )

        // Записываем корректный little-endian 16-bit PCM синус, но в ByteBuffer с .order(BIG_ENDIAN),
        // точно так же как это делает Android MediaCodec.getOutputBuffer()!
        val frames = 2048
        val inBuf = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.BIG_ENDIAN)
        val expectedSine = DoubleArray(frames)
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * 1000.0 * i / sr) * 16000.0).toInt().toShort()
            expectedSine[i] = s.toDouble()
            val v = s.toInt()
            // 2 канала в little-endian порядке байтов внутри BIG_ENDIAN буфера
            inBuf.put((v and 0xFF).toByte())
            inBuf.put(((v ushr 8) and 0xFF).toByte())
            inBuf.put((v and 0xFF).toByte())
            inBuf.put(((v ushr 8) and 0xFF).toByte())
        }
        inBuf.flip()

        processor.queueInput(inBuf)
        val outBuf = processor.output
        assertEquals(ByteOrder.LITTLE_ENDIAN, outBuf.order())
        assertEquals(frames * 4, outBuf.remaining())

        // Проверяем, что выходной поток представляет чистую усиленную синусоиду (+3 dB), без байтового шума
        var dotProduct = 0.0
        var normIn = 0.0
        var normOut = 0.0
        val start = 512
        for (i in 0 until frames) {
            val outL = outBuf.short.toDouble()
            outBuf.short // skip R
            if (i >= start) {
                val x = expectedSine[i]
                dotProduct += x * outL
                normIn += x * x
                normOut += outL * outL
            }
        }
        val cosineSimilarity = dotProduct / (sqrt(normIn) * sqrt(normOut))
        val gainRatio = sqrt(normOut / normIn)
        assertTrue("Expected clean 1kHz sine correlation > 0.95 (no byte-swap noise), got $cosineSimilarity", cosineSimilarity > 0.95)
        assertTrue("Expected ~+3 dB (~1.41x) linear gain, got $gainRatio", gainRatio in 1.28..1.55)
    }
}
