package android.os

/**
 * Desktop-реализация android.os.Vibrator / VibrationEffect / VibratorManager.
 *
 * На ПК вибромотора у клавиатуры и мыши нет, поэтому vibration — осознанная no-op операция:
 * общий код игр и гачи не нужно ветвить по платформе.
 */
open class Vibrator {
    /** [VibrationEffect.DEFAULT_AMPLITUDE] или амплитуда последнего эффекта — для диагностики. */
    @Volatile
    var lastVibrateMillis: Long = 0L
        private set

    open fun vibrate(milliseconds: Long) {
        lastVibrateMillis = milliseconds
    }

    open fun vibrate(effect: VibrationEffect?) {
        lastVibrateMillis = effect?.duration ?: 0L
    }

    open fun hasVibrator(): Boolean = false

    open fun hasAmplitudeControl(): Boolean = false

    open fun cancel() {}
}

class VibrationEffect private constructor(
    private val timings: LongArray,
    private val amplitudes: IntArray,
    private val repeatIndex: Int
) {
    /** Суммарная длительность эффекта в мс. */
    val duration: Long
        get() = timings.sum()

    fun getTimings(): LongArray = timings.copyOf()
    fun getAmplitudes(): IntArray = amplitudes.copyOf()
    fun getRepeat(): Int = repeatIndex

    companion object {
        const val DEFAULT_AMPLITUDE = -1
        const val EFFECT_CLICK = 0
        const val EFFECT_DOUBLE_CLICK = 1
        const val EFFECT_TICK = 2
        const val EFFECT_THUD = 3
        const val EFFECT_POP = 4
        const val EFFECT_HEAVY_CLICK = 5

        fun createOneShot(milliseconds: Long, amplitude: Int): VibrationEffect {
            require(milliseconds >= 0) { "duration must be >= 0" }
            return VibrationEffect(longArrayOf(milliseconds), intArrayOf(amplitude), -1)
        }

        fun createWaveform(timings: LongArray, amplitudes: IntArray, repeat: Int): VibrationEffect {
            require(timings.size == amplitudes.size) { "timings and amplitudes must be equal-length" }
            require(timings.all { it >= 0 }) { "timings must all be >= 0" }
            return VibrationEffect(timings.copyOf(), amplitudes.copyOf(), repeat)
        }

        fun createWaveform(timings: LongArray, repeat: Int): VibrationEffect =
            createWaveform(timings, IntArray(timings.size) { DEFAULT_AMPLITUDE }, repeat)

        fun createPredefined(effectId: Int): VibrationEffect =
            VibrationEffect(longArrayOf(20), intArrayOf(DEFAULT_AMPLITUDE), -1)

        fun get(definingUid: Int, definingPackage: String?): VibrationEffect? = null
    }
}

class VibratorManager {
    private val default = Vibrator()

    val defaultVibrator: Vibrator
        get() = default

    fun getVibratorId(): Int = 0

    fun getVibrators(): List<Vibrator> = listOf(default)
}
