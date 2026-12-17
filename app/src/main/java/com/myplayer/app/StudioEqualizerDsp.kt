package com.myplayer.app

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

val STUDIO_EQ_FREQUENCIES_HZ = intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

private const val MAX_DSP_CHANNELS = 8
private const val LIMITER_THRESHOLD = 0.92
private const val SOFT_CLIP_KNEE = 0.93
private const val SOFT_CLIP_HEADROOM = 0.065

/**
 * Конфигурация 64-битного студийного DSP-процессора.
 */
data class StudioDspConfig(
    val enabled: Boolean = false,
    val bandGainsDb: FloatArray = FloatArray(STUDIO_EQ_FREQUENCIES_HZ.size),
    val preampDb: Float = 0f,
    val autoHeadroom: Boolean = true,
    val bassBoostStrength: Int = 0,
    val stereoWidthStrength: Int = 0,
    val clarityStrength: Int = 0,
    val balance: Float = 0f
) {
    fun isIdentity(): Boolean {
        for (g in bandGainsDb) {
            if (abs(g) >= 0.05f) return false
        }
        return abs(preampDb) < 0.05f &&
            bassBoostStrength <= 0 &&
            stereoWidthStrength <= 0 &&
            clarityStrength <= 0 &&
            abs(balance) < 0.01f
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is StudioDspConfig) return false
        return enabled == other.enabled &&
            bandGainsDb.contentEquals(other.bandGainsDb) &&
            preampDb == other.preampDb &&
            autoHeadroom == other.autoHeadroom &&
            bassBoostStrength == other.bassBoostStrength &&
            stereoWidthStrength == other.stereoWidthStrength &&
            clarityStrength == other.clarityStrength &&
            balance == other.balance
    }

    override fun hashCode(): Int {
        var result = enabled.hashCode()
        result = 31 * result + bandGainsDb.contentHashCode()
        result = 31 * result + preampDb.hashCode()
        result = 31 * result + autoHeadroom.hashCode()
        result = 31 * result + bassBoostStrength
        result = 31 * result + stereoWidthStrength
        result = 31 * result + clarityStrength
        result = 31 * result + balance.hashCode()
        return result
    }
}

/**
 * 64-битный биквадратный IIR-фильтр (Direct Form II Transposed, формулы RBJ Audio EQ Cookbook).
 */
internal class StudioBiquad {
    @Volatile var b0: Double = 1.0; private set
    @Volatile var b1: Double = 0.0; private set
    @Volatile var b2: Double = 0.0; private set
    @Volatile var a1: Double = 0.0; private set
    @Volatile var a2: Double = 0.0; private set
    @Volatile var isBypass: Boolean = true; private set

    private var z1: Double = 0.0
    private var z2: Double = 0.0

    fun resetState() {
        z1 = 0.0
        z2 = 0.0
    }

    fun setBypass() {
        b0 = 1.0
        b1 = 0.0
        b2 = 0.0
        a1 = 0.0
        a2 = 0.0
        isBypass = true
    }

    fun setPeaking(freqHz: Double, sampleRate: Double, gainDb: Double, q: Double = 1.41421356) {
        if (abs(gainDb) < 0.04 || sampleRate <= 1000.0) {
            setBypass()
            return
        }
        val safeFreq = freqHz.coerceIn(18.0, sampleRate * 0.45)
        val safeQ = max(0.25, q)
        val aAmp = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * safeFreq / sampleRate
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * safeQ)

        val a0 = 1.0 + alpha / aAmp
        val invA0 = 1.0 / a0
        b0 = (1.0 + alpha * aAmp) * invA0
        b1 = (-2.0 * cosW0) * invA0
        b2 = (1.0 - alpha * aAmp) * invA0
        a1 = (-2.0 * cosW0) * invA0
        a2 = (1.0 - alpha / aAmp) * invA0
        isBypass = false
    }

    fun setLowShelf(freqHz: Double, sampleRate: Double, gainDb: Double, slope: Double = 0.85) {
        if (abs(gainDb) < 0.04 || sampleRate <= 1000.0) {
            setBypass()
            return
        }
        val safeFreq = freqHz.coerceIn(18.0, sampleRate * 0.45)
        val safeSlope = slope.coerceIn(0.2, 1.5)
        val aAmp = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * safeFreq / sampleRate
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = (sinW0 / 2.0) * sqrt(max(0.01, (aAmp + 1.0 / aAmp) * (1.0 / safeSlope - 1.0) + 2.0))
        val twoSqrtAAlpha = 2.0 * sqrt(aAmp) * alpha

        val a0 = (aAmp + 1.0) + (aAmp - 1.0) * cosW0 + twoSqrtAAlpha
        val invA0 = 1.0 / a0
        b0 = (aAmp * ((aAmp + 1.0) - (aAmp - 1.0) * cosW0 + twoSqrtAAlpha)) * invA0
        b1 = (2.0 * aAmp * ((aAmp - 1.0) - (aAmp + 1.0) * cosW0)) * invA0
        b2 = (aAmp * ((aAmp + 1.0) - (aAmp - 1.0) * cosW0 - twoSqrtAAlpha)) * invA0
        a1 = (-2.0 * ((aAmp - 1.0) + (aAmp + 1.0) * cosW0)) * invA0
        a2 = ((aAmp + 1.0) + (aAmp - 1.0) * cosW0 - twoSqrtAAlpha) * invA0
        isBypass = false
    }

    fun setHighShelf(freqHz: Double, sampleRate: Double, gainDb: Double, slope: Double = 0.85) {
        if (abs(gainDb) < 0.04 || sampleRate <= 1000.0) {
            setBypass()
            return
        }
        val safeFreq = freqHz.coerceIn(18.0, sampleRate * 0.45)
        val safeSlope = slope.coerceIn(0.2, 1.5)
        val aAmp = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * safeFreq / sampleRate
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = (sinW0 / 2.0) * sqrt(max(0.01, (aAmp + 1.0 / aAmp) * (1.0 / safeSlope - 1.0) + 2.0))
        val twoSqrtAAlpha = 2.0 * sqrt(aAmp) * alpha

        val a0 = (aAmp + 1.0) - (aAmp - 1.0) * cosW0 + twoSqrtAAlpha
        val invA0 = 1.0 / a0
        b0 = (aAmp * ((aAmp + 1.0) + (aAmp - 1.0) * cosW0 + twoSqrtAAlpha)) * invA0
        b1 = (-2.0 * aAmp * ((aAmp - 1.0) + (aAmp + 1.0) * cosW0)) * invA0
        b2 = (aAmp * ((aAmp + 1.0) + (aAmp - 1.0) * cosW0 - twoSqrtAAlpha)) * invA0
        a1 = (2.0 * ((aAmp - 1.0) - (aAmp + 1.0) * cosW0)) * invA0
        a2 = ((aAmp + 1.0) - (aAmp - 1.0) * cosW0 - twoSqrtAAlpha) * invA0
        isBypass = false
    }

    fun processSample(x: Double): Double {
        if (isBypass) return x
        var out = b0 * x + z1
        var nextZ1 = b1 * x - a1 * out + z2
        var nextZ2 = b2 * x - a2 * out
        // Защита от денормализованных чисел и NaN
        if (!out.isFinite()) out = 0.0
        if (!nextZ1.isFinite() || abs(nextZ1) < 1e-24) nextZ1 = 0.0
        if (!nextZ2.isFinite() || abs(nextZ2) < 1e-24) nextZ2 = 0.0
        z1 = nextZ1
        z2 = nextZ2
        return out
    }

    fun magnitudeDb(freqHz: Double, sampleRate: Double): Double {
        if (isBypass || sampleRate <= 1000.0) return 0.0
        val w = 2.0 * PI * freqHz / sampleRate
        val cosW = cos(w)
        val sinW = sin(w)
        val cos2W = cos(2.0 * w)
        val sin2W = sin(2.0 * w)
        val numRe = b0 + b1 * cosW + b2 * cos2W
        val numIm = -(b1 * sinW + b2 * sin2W)
        val denRe = 1.0 + a1 * cosW + a2 * cos2W
        val denIm = -(a1 * sinW + a2 * sin2W)
        val numSq = numRe * numRe + numIm * numIm
        val denSq = max(1e-24, denRe * denRe + denIm * denIm)
        return 10.0 * log10(max(1e-24, numSq / denSq))
    }
}

/**
 * Полноценное 64-битное ядро студийной обработки сигнала:
 * - 10-полосный ISO-эквалайзер (Low-Shelf 31 Hz + Constant-Q Peaking 62..8k + High-Shelf 16 kHz)
 * - Фазово-чистый саб-бас (Low-Shelf 82 Hz + анти-бубнёж вырез на 240 Hz)
 * - «Воздух и детальность» (Presence 3.2 kHz + High-Shelf Air 10.5 kHz)
 * - Mid-Side стерео-сцена с моно-кроссовером 180 Hz (не размывает бас!)
 * - Предусиление + авто-запас громкости (Auto-Headroom) + прозрачный связанный пиковый лимитер + софт-клиппер
 * - Плавный 12 мс байпас без щелчков
 */
class StudioDspCore(
    val sampleRate: Int,
    val channelCount: Int
) {
    private val channels = channelCount.coerceIn(1, MAX_DSP_CHANNELS)
    private val srDouble = sampleRate.coerceIn(8000, 384000).toDouble()

    // 10 полос EQ + 2 фильтра баса + 2 фильтра воздуха = 14 фильтров на канал
    private val eqFilters = Array(channels) { Array(10) { StudioBiquad() } }
    private val bassShelfFilters = Array(channels) { StudioBiquad() }
    private val bassMudCutFilters = Array(channels) { StudioBiquad() }
    private val clarityPresenceFilters = Array(channels) { StudioBiquad() }
    private val airShelfFilters = Array(channels) { StudioBiquad() }

    // 2-каскадный 180 Гц фильтр нижних частот на Side-канале для чистого моно-баса при расширении стерео
    private val sideLpCoeff = 1.0 - exp(-2.0 * PI * 180.0 / srDouble)
    private var sideLp1 = 0.0
    private var sideLp2 = 0.0

    // Коэффициенты сглаживания параметров (~12 мс)
    private val rampCoeff = 1.0 - exp(-1.0 / (0.012 * srDouble))
    private val limiterAttackCoeff = 1.0 - exp(-1.0 / (0.0003 * srDouble))
    private val limiterReleaseCoeff = 1.0 - exp(-1.0 / (0.090 * srDouble))

    private var currentConfig = StudioDspConfig()
    private var currentWetMix = 0.0
    private var targetWetMix = 0.0
    private var currentInputGain = 1.0
    private var targetInputGain = 1.0
    private var currentLeftBal = 1.0
    private var targetLeftBal = 1.0
    private var currentRightBal = 1.0
    private var targetRightBal = 1.0
    private var currentStereoWidth = 1.0
    private var targetStereoWidth = 1.0
    private var limiterGain = 1.0
    private var hasProcessedAnyFrame = false

    var lastComputedAutoHeadroomDb: Float = 0f
        private set

    fun isFullyDry(): Boolean = targetWetMix == 0.0 && currentWetMix < 1e-5

    fun resetStates() {
        for (ch in 0 until channels) {
            for (b in eqFilters[ch]) b.resetState()
            bassShelfFilters[ch].resetState()
            bassMudCutFilters[ch].resetState()
            clarityPresenceFilters[ch].resetState()
            airShelfFilters[ch].resetState()
        }
        sideLp1 = 0.0
        sideLp2 = 0.0
        limiterGain = 1.0
        hasProcessedAnyFrame = false
    }

    fun updateConfig(config: StudioDspConfig) {
        currentConfig = config
        val active = config.enabled && !config.isIdentity()
        targetWetMix = if (active) 1.0 else 0.0

        val bassDb = (config.bassBoostStrength.coerceIn(0, 1000) / 1000.0) * 7.5
        val mudCutDb = -0.18 * bassDb
        val clarityFraction = config.clarityStrength.coerceIn(0, 1000) / 1000.0
        val airDb = clarityFraction * 6.0
        val presenceDb = clarityFraction * 2.2

        for (ch in 0 until channels) {
            for (i in 0 until 10) {
                val gain = (config.bandGainsDb.getOrNull(i) ?: 0f).toDouble().coerceIn(-12.0, 12.0)
                val freq = STUDIO_EQ_FREQUENCIES_HZ[i].toDouble()
                when (i) {
                    0 -> eqFilters[ch][i].setLowShelf(freq, srDouble, gain, slope = 0.85)
                    9 -> eqFilters[ch][i].setHighShelf(freq, srDouble, gain, slope = 0.85)
                    else -> eqFilters[ch][i].setPeaking(freq, srDouble, gain, q = 1.41421356)
                }
            }
            bassShelfFilters[ch].setLowShelf(82.0, srDouble, bassDb, slope = 0.78)
            bassMudCutFilters[ch].setPeaking(240.0, srDouble, mudCutDb, q = 1.2)
            clarityPresenceFilters[ch].setPeaking(3200.0, srDouble, presenceDb, q = 1.1)
            airShelfFilters[ch].setHighShelf(10500.0, srDouble, airDb, slope = 0.75)
        }

        val headroomDb = if (active) computeAutoHeadroomDb(config, srDouble) else 0f
        lastComputedAutoHeadroomDb = headroomDb
        val totalGainDb = (config.preampDb.coerceIn(-12f, 6f) + headroomDb).toDouble()
        targetInputGain = 10.0.pow(totalGainDb / 20.0)

        val bal = config.balance.coerceIn(-1f, 1f).toDouble()
        targetLeftBal = if (bal > 0.0) (1.0 - bal).coerceIn(0.0, 1.0) else 1.0
        targetRightBal = if (bal < 0.0) (1.0 + bal).coerceIn(0.0, 1.0) else 1.0

        val wFrac = config.stereoWidthStrength.coerceIn(0, 1000) / 1000.0
        targetStereoWidth = 1.0 + 0.65 * wFrac

        // До первого сэмпла сразу выставляем целевые значения без ненужного фейда в начале трека;
        // во время воспроизведения все переключения сглаживаются рампой (~12 мс)
        if (!hasProcessedAnyFrame) {
            currentWetMix = targetWetMix
            currentInputGain = targetInputGain
            currentLeftBal = targetLeftBal
            currentRightBal = targetRightBal
            currentStereoWidth = targetStereoWidth
        }
    }

    fun processFrame(samples: DoubleArray) {
        hasProcessedAnyFrame = true
        currentWetMix += (targetWetMix - currentWetMix) * rampCoeff
        if (targetWetMix == 0.0 && currentWetMix < 1e-6) {
            currentWetMix = 0.0
            return
        }
        if (targetWetMix == 1.0 && currentWetMix > 0.999999) {
            currentWetMix = 1.0
        }

        currentInputGain += (targetInputGain - currentInputGain) * rampCoeff
        currentLeftBal += (targetLeftBal - currentLeftBal) * rampCoeff
        currentRightBal += (targetRightBal - currentRightBal) * rampCoeff
        currentStereoWidth += (targetStereoWidth - currentStereoWidth) * rampCoeff

        // Сохраняем сухой сигнал для бесшовного 12 мс байпаса
        var dry0 = samples[0]
        var dry1 = if (channels > 1) samples[1] else 0.0

        // 1. Предусиление + авто-запас + 14 каскадов 64-битных фильтров на канал
        for (ch in 0 until channels) {
            var s = samples[ch] * currentInputGain
            val chEq = eqFilters[ch]
            for (i in 0 until 10) {
                s = chEq[i].processSample(s)
            }
            s = bassShelfFilters[ch].processSample(s)
            s = bassMudCutFilters[ch].processSample(s)
            s = clarityPresenceFilters[ch].processSample(s)
            s = airShelfFilters[ch].processSample(s)
            samples[ch] = s
        }

        // 2. Mid-Side стерео-сцена выше 180 Гц + баланс L/R (для стерео и более)
        if (channels >= 2) {
            if (currentStereoWidth > 1.001) {
                val mid = 0.5 * (samples[0] + samples[1])
                val side = 0.5 * (samples[0] - samples[1])
                sideLp1 += sideLpCoeff * (side - sideLp1)
                sideLp2 += sideLpCoeff * (sideLp1 - sideLp2)
                if (abs(sideLp1) < 1e-24) sideLp1 = 0.0
                if (abs(sideLp2) < 1e-24) sideLp2 = 0.0
                val sideHigh = side - sideLp2
                val sideOut = sideLp2 + sideHigh * currentStereoWidth
                val widthNorm = 1.0 / sqrt(1.0 + 0.18 * (currentStereoWidth - 1.0))
                samples[0] = (mid + sideOut) * widthNorm
                samples[1] = (mid - sideOut) * widthNorm
            }
            samples[0] *= currentLeftBal
            samples[1] *= currentRightBal
        }

        // 3. Связанный true-peak лимитер + мягкий софт-клиппер (гарантия отсутствия треска)
        var peak = 0.0
        for (ch in 0 until channels) {
            val a = abs(samples[ch])
            if (a > peak) peak = a
        }
        val desiredLim = if (peak > LIMITER_THRESHOLD) LIMITER_THRESHOLD / peak else 1.0
        val limCoeff = if (desiredLim < limiterGain) limiterAttackCoeff else limiterReleaseCoeff
        limiterGain += (desiredLim - limiterGain) * limCoeff

        for (ch in 0 until channels) {
            var wet = samples[ch] * limiterGain
            val absW = abs(wet)
            if (absW > SOFT_CLIP_KNEE) {
                val sign = if (wet >= 0.0) 1.0 else -1.0
                wet = sign * (SOFT_CLIP_KNEE + SOFT_CLIP_HEADROOM * tanh((absW - SOFT_CLIP_KNEE) / SOFT_CLIP_HEADROOM))
            }
            val dry = if (ch == 0) dry0 else if (ch == 1) dry1 else samples[ch]
            val blended = dry + (wet - dry) * currentWetMix
            samples[ch] = if (blended.isFinite()) blended.coerceIn(-0.998, 0.998) else 0.0
        }
    }

    fun processStereoBlock(left: DoubleArray, right: DoubleArray, frames: Int) {
        val frame = DoubleArray(2)
        for (i in 0 until frames) {
            frame[0] = left[i]
            frame[1] = right[i]
            processFrame(frame)
            left[i] = frame[0]
            right[i] = frame[1]
        }
    }

    companion object {
        private val headroomProbeFreqs: DoubleArray = DoubleArray(40) { i ->
            25.0 * (18000.0 / 25.0).pow(i.toDouble() / 39.0)
        }

        fun computeResponseCurveDb(
            config: StudioDspConfig,
            freqsHz: DoubleArray,
            sampleRate: Double = 48000.0
        ): FloatArray {
            val sr = sampleRate.coerceIn(8000.0, 384000.0)
            val eqList = Array(10) { i ->
                StudioBiquad().apply {
                    val gain = (config.bandGainsDb.getOrNull(i) ?: 0f).toDouble().coerceIn(-12.0, 12.0)
                    val freq = STUDIO_EQ_FREQUENCIES_HZ[i].toDouble()
                    when (i) {
                        0 -> setLowShelf(freq, sr, gain, slope = 0.85)
                        9 -> setHighShelf(freq, sr, gain, slope = 0.85)
                        else -> setPeaking(freq, sr, gain, q = 1.41421356)
                    }
                }
            }
            val bassDb = (config.bassBoostStrength.coerceIn(0, 1000) / 1000.0) * 7.5
            val bassShelf = StudioBiquad().apply { setLowShelf(82.0, sr, bassDb, slope = 0.78) }
            val mudCut = StudioBiquad().apply { setPeaking(240.0, sr, -0.18 * bassDb, q = 1.2) }
            val clarityFrac = config.clarityStrength.coerceIn(0, 1000) / 1000.0
            val presence = StudioBiquad().apply { setPeaking(3200.0, sr, clarityFrac * 2.2, q = 1.1) }
            val air = StudioBiquad().apply { setHighShelf(10500.0, sr, clarityFrac * 6.0, slope = 0.75) }

            return FloatArray(freqsHz.size) { idx ->
                val f = freqsHz[idx]
                var sum = 0.0
                for (b in eqList) sum += b.magnitudeDb(f, sr)
                sum += bassShelf.magnitudeDb(f, sr)
                sum += mudCut.magnitudeDb(f, sr)
                sum += presence.magnitudeDb(f, sr)
                sum += air.magnitudeDb(f, sr)
                sum.toFloat()
            }
        }

        fun computeAutoHeadroomDb(config: StudioDspConfig, sampleRate: Double = 48000.0): Float {
            if (!config.autoHeadroom) return 0f
            val curve = computeResponseCurveDb(config, headroomProbeFreqs, sampleRate)
            var peakPosDb = 0f
            for (db in curve) {
                if (db > peakPosDb) peakPosDb = db
            }
            if (peakPosDb <= 0.1f) return 0f
            return -(peakPosDb * 0.85f).coerceIn(0f, 14f)
        }
    }
}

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
