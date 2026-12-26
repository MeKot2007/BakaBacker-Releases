package com.myplayer.app

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Media3 ExoPlayer AudioProcessor — обрабатывает декодированный поток аудио в реальном времени
 * с 64-битной точностью, минуя устаревшие эффекты AudioFlinger.
 */
@OptIn(UnstableApi::class)
class StudioEqualizerAudioProcessor : BaseAudioProcessor() {
    @Volatile
    private var pendingConfig: StudioDspConfig = StudioDspConfig()

    @Volatile
    var forceBitPerfectBypass: Boolean = false

    @Volatile
    private var configVersion: Long = 0L

    private var appliedVersion: Long = -1L
    private var dspCore: StudioDspCore? = null
    private var frameBuffer = DoubleArray(2)

    // Лёгкий генератор TPDF-дизеринга для 16-битного выхода
    private var rngState: Int = 0x5A17C39D

    fun updateConfig(config: StudioDspConfig) {
        pendingConfig = config
        configVersion++
    }

    override fun onConfigure(
        inputAudioFormat: AudioProcessor.AudioFormat
    ): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        val supportedEnc = enc == C.ENCODING_PCM_16BIT ||
            enc == C.ENCODING_PCM_24BIT ||
            enc == C.ENCODING_PCM_32BIT ||
            enc == C.ENCODING_PCM_FLOAT
        if (!supportedEnc || inputAudioFormat.channelCount !in 1..MAX_DSP_CHANNELS || inputAudioFormat.sampleRate <= 0) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        if (frameBuffer.size != inputAudioFormat.channelCount) {
            frameBuffer = DoubleArray(inputAudioFormat.channelCount)
        }
        dspCore = StudioDspCore(inputAudioFormat.sampleRate, inputAudioFormat.channelCount).apply {
            updateConfig(pendingConfig)
        }
        appliedVersion = configVersion
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        dspCore?.resetStates()
    }

    override fun onReset() {
        dspCore = null
        appliedVersion = -1L
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val core = dspCore
        val cfg = pendingConfig
        if (core != null && appliedVersion != configVersion) {
            core.updateConfig(cfg)
            appliedVersion = configVersion
        }

        val out = replaceOutputBuffer(remaining)
        out.order(ByteOrder.LITTLE_ENDIAN)

        // Битово-чистый обход без лишних преобразований (включая принудительный режим Bit-Perfect Direct USB-ЦАП)
        if (forceBitPerfectBypass || core == null || core.isFullyDry()) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        val channels = inputAudioFormat.channelCount
        val encoding = inputAudioFormat.encoding
        val bytesPerFrame = inputAudioFormat.bytesPerFrame.coerceAtLeast(channels * 2)
        val frameCount = remaining / bytesPerFrame

        // ВАЖНО: Android MediaCodec отдаёт little-endian PCM в ByteBuffer с порядком по умолчанию BIG_ENDIAN.
        // Всегда читаем и пишем сэмплы явным little-endian побайтово, игнорируя inputBuffer.order()!
        val work = frameBuffer
        when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                for (f in 0 until frameCount) {
                    for (ch in 0 until channels) {
                        val b0 = inputBuffer.get().toInt() and 0xFF
                        val b1 = inputBuffer.get().toInt()
                        val sample16 = (b1 shl 8) or b0
                        work[ch] = sample16.toDouble() / 32768.0
                    }
                    core.processFrame(work)
                    for (ch in 0 until channels) {
                        val dither = nextTpdfDither()
                        val s = (work[ch] * 32767.0 + dither).roundToInt().coerceIn(-32768, 32767)
                        out.put((s and 0xFF).toByte())
                        out.put(((s ushr 8) and 0xFF).toByte())
                    }
                }
            }
            C.ENCODING_PCM_24BIT -> {
                for (f in 0 until frameCount) {
                    for (ch in 0 until channels) {
                        val b0 = inputBuffer.get().toInt() and 0xFF
                        val b1 = inputBuffer.get().toInt() and 0xFF
                        val b2 = inputBuffer.get().toInt()
                        val v = (b2 shl 16) or (b1 shl 8) or b0
                        work[ch] = v.toDouble() / 8388608.0
                    }
                    core.processFrame(work)
                    for (ch in 0 until channels) {
                        val s = (work[ch] * 8388607.0).roundToInt().coerceIn(-8388608, 8388607)
                        out.put((s and 0xFF).toByte())
                        out.put(((s ushr 8) and 0xFF).toByte())
                        out.put(((s ushr 16) and 0xFF).toByte())
                    }
                }
            }
            C.ENCODING_PCM_32BIT -> {
                for (f in 0 until frameCount) {
                    for (ch in 0 until channels) {
                        val b0 = inputBuffer.get().toInt() and 0xFF
                        val b1 = inputBuffer.get().toInt() and 0xFF
                        val b2 = inputBuffer.get().toInt() and 0xFF
                        val b3 = inputBuffer.get().toInt()
                        val v = (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
                        work[ch] = v.toDouble() / 2147483648.0
                    }
                    core.processFrame(work)
                    for (ch in 0 until channels) {
                        val s = (work[ch] * 2147483647.0).roundToInt()
                        out.put((s and 0xFF).toByte())
                        out.put(((s ushr 8) and 0xFF).toByte())
                        out.put(((s ushr 16) and 0xFF).toByte())
                        out.put(((s ushr 24) and 0xFF).toByte())
                    }
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                for (f in 0 until frameCount) {
                    for (ch in 0 until channels) {
                        val b0 = inputBuffer.get().toInt() and 0xFF
                        val b1 = inputBuffer.get().toInt() and 0xFF
                        val b2 = inputBuffer.get().toInt() and 0xFF
                        val b3 = inputBuffer.get().toInt() and 0xFF
                        val bits = (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
                        val flt = Float.fromBits(bits)
                        work[ch] = if (flt.isFinite()) flt.toDouble() else 0.0
                    }
                    core.processFrame(work)
                    for (ch in 0 until channels) {
                        val bits = work[ch].toFloat().toBits()
                        out.put((bits and 0xFF).toByte())
                        out.put(((bits ushr 8) and 0xFF).toByte())
                        out.put(((bits ushr 16) and 0xFF).toByte())
                        out.put(((bits ushr 24) and 0xFF).toByte())
                    }
                }
            }
            else -> {
                out.put(inputBuffer)
            }
        }

        // На случай неполного хвоста (теоретически PCM всегда кратен bytesPerFrame)
        while (inputBuffer.hasRemaining()) {
            out.put(inputBuffer.get())
        }
        out.flip()
    }

    private fun nextTpdfDither(): Double {
        rngState = rngState xor (rngState shl 13)
        rngState = rngState xor (rngState ushr 17)
        rngState = rngState xor (rngState shl 5)
        val u1 = ((rngState ushr 16) and 0xFFFF) / 65535.0
        val u2 = (rngState and 0xFFFF) / 65535.0
        return (u1 - u2) * 0.85
    }
}
