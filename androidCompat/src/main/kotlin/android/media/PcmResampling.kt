package android.media

import kotlin.math.roundToInt

/**
 * Внутренние чистые функции PCM-математики SoundPool (без обращения к аудиоустройствам) —
 * вынесены отдельно, чтобы их можно было тестировать напрямую.
 */
internal object PcmResampler {
    /**
     * Ресемплирует interleaved PCM линейной интерполяцией.
     *
     * [ratio] — отношение «целевые кадры / исходные кадры»: ratio 2.0 удваивает число сэмплов
     * (замедление/понижение скорости воспроизведения), 0.5 — уполовинивает (ускорение).
     * Возвращает новый массив исходных сэмплов.
     */
    fun resampleInterleaved(src: ShortArray, channels: Int, ratio: Double): ShortArray {
        if (channels <= 0 || src.isEmpty() || ratio <= 0.0) return ShortArray(0)
        val srcFrames = src.size / channels
        if (srcFrames == 0) return ShortArray(0)
        if (ratio == 1.0) return src.copyOf()
        val outFrames = (srcFrames * ratio).roundToInt().coerceAtLeast(1)
        val out = ShortArray(outFrames * channels)
        for (frame in 0 until outFrames) {
            val pos = frame / ratio
            val i0 = pos.toInt().coerceIn(0, srcFrames - 1)
            val i1 = (i0 + 1).coerceIn(0, srcFrames - 1)
            val frac = pos - pos.toInt()
            for (ch in 0 until channels) {
                val a = src[i0 * channels + ch]
                val b = src[i1 * channels + ch]
                val v = a + (b - a) * frac
                out[frame * channels + ch] = v.roundToInt().coerceIn(-32768, 32767).toShort()
            }
        }
        return out
    }

    /**
     * Суммирует mix-буфер (float, стерео interleaved L/R, [frames] кадров) в 16-битный PCM
     * с ограничением клиппинга до диапазона Short.
     */
    fun clipToShorts(mix: FloatArray, frames: Int, dst: ShortArray, dstOffsetInShorts: Int) {
        for (i in 0 until frames * 2) {
            dst[dstOffsetInShorts + i] = mix[i].roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }
}
