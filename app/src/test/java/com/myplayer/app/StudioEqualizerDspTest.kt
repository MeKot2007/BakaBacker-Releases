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
    // Первые шесть проверок ядра DSP переехали в shared/src/jvmSharedTest: ядро общее для обеих платформ,
    // а media3-процессор есть только на Android.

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
