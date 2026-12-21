package com.myplayer.app.audio

/**
 * Политика формата отсчётов, которым дека питает устройство вывода.
 *
 * Естественный формат источника: целые отсчёты остаются целыми (S16 до 16 бит, иначе S32),
 * lossy-кодеки идут в F32. Политика учитывает, какие форматы устройство действительно принимает.
 */
internal object OutputFormat {
    /** Естественный формат источника (с переходом на поддержанный устройством). */
    const val NATURAL = 0

    /** Единый float-тракт (Hi-Res float + DSP); без поддержки float — старший целочисленный. */
    const val FLOAT = 1

    /** Целочисленный тракт (bit-perfect, offload): целые источники идут без пересчёта. */
    const val INTEGER = 2

    /** Бит формата в маске возможностей устройства — те же значения, что у NativeAudioBridge.FLAG_*. */
    fun maskBit(format: Int): Int = when (format) {
        PcmSampleFormat.S16 -> NativeAudioBridge.FLAG_S16
        PcmSampleFormat.S24 -> NativeAudioBridge.FLAG_S24
        PcmSampleFormat.S32 -> NativeAudioBridge.FLAG_S32
        else -> NativeAudioBridge.FLAG_F32
    }

    /** Формат на выходе деки: [natural] — что декодер отдал бы сам, [deviceMask] — что принимает устройство. */
    fun resolve(natural: Int, policy: Int, deviceMask: Int): Int {
        fun supported(format: Int) = deviceMask and maskBit(format) != 0
        fun first(vararg candidates: Int) = candidates.firstOrNull { supported(it) }
        // 24 бита едут в 32-битном контейнере: для декодера это один формат
        val normalized = if (natural == PcmSampleFormat.S24) PcmSampleFormat.S32 else natural
        return when (policy) {
            FLOAT -> when {
                // возможности устройства неизвестны: источник идёт как есть
                deviceMask == 0 -> normalized
                supported(PcmSampleFormat.F32) -> PcmSampleFormat.F32
                // без float — старший целочисленный, который устройство принимает (lossy — тоже)
                else -> first(PcmSampleFormat.S32, PcmSampleFormat.S16) ?: normalized
            }
            INTEGER -> when (normalized) {
                PcmSampleFormat.F32 -> first(PcmSampleFormat.S32, PcmSampleFormat.S16) ?: normalized
                PcmSampleFormat.S32 -> first(PcmSampleFormat.S32, PcmSampleFormat.S16, PcmSampleFormat.F32) ?: normalized
                else -> if (supported(normalized)) normalized else first(PcmSampleFormat.S32, PcmSampleFormat.F32) ?: normalized
            }
            else -> if (supported(normalized) || deviceMask == 0) {
                normalized
            } else {
                resolve(normalized, INTEGER, deviceMask)
            }
        }
    }
}

/**
 * Как открыть устройство вывода и в каком формате отдавать ему звук.
 *
 * Профиль строит Hi-Fi движок по режиму драйвера и выбранному устройству; плеер применяет
 * его к каждой новой загрузке, а смена профиля переключает устройство и без остановки.
 */
internal class OutputProfile(
    val deviceId: String,
    /** Напрямую, без системного микшера и пересэмплирования (bit-perfect). */
    val direct: Boolean,
    /** Устройство отката, если основное занято или исчезло; пусто — отката нет. */
    val fallbackDeviceId: String,
    val periodMs: Int,
    val bufferMs: Int,
    val formatPolicy: Int,
    /** Поддерживаемые устройством форматы (биты NativeAudioBridge.FLAG_*); 0 — неизвестны. */
    val deviceMask: Int,
    /** Возможности устройства для выбора частоты; null — неизвестны. */
    val device: NativeAudioDevice?,
    /** Бесшовная перемотка двумя деками (при аппаратном offload выключена, как на Android). */
    val seamlessSeek: Boolean,
    /** Обойти DSP принудительно (bit-perfect). */
    val dspBypass: Boolean
) {
    companion object {
        /** Обычный профиль: системное устройство по умолчанию, float-тракт, все форматы. */
        val DEFAULT = OutputProfile(
            deviceId = "", direct = false, fallbackDeviceId = "",
            periodMs = AudioOutputLine.DEFAULT_PERIOD_MS, bufferMs = AudioOutputLine.DEFAULT_BUFFER_MS,
            formatPolicy = OutputFormat.FLOAT, deviceMask = 0, device = null,
            seamlessSeek = true, dspBypass = false
        )
    }
}
