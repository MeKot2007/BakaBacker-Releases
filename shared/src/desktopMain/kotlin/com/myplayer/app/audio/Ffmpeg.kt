package com.myplayer.app.audio

import org.bytedeco.javacpp.BytePointer
import org.bytedeco.javacpp.Loader
import org.bytedeco.ffmpeg.global.avutil
import org.bytedeco.ffmpeg.presets.avcodec as avcodecPreset
import org.bytedeco.ffmpeg.presets.avformat as avformatPreset
import org.bytedeco.ffmpeg.presets.avutil as avutilPreset
import org.bytedeco.ffmpeg.presets.swresample as swresamplePreset
import org.bytedeco.ffmpeg.presets.swscale as swscalePreset

/**
 * FFmpeg (сборка JavaCPP): загрузка нативных библиотек и небольшие помощники.
 * Библиотеки лежат в jar и распаковываются лоадером JavaCPP при первом обращении.
 */
internal object Ffmpeg {
    private const val TAG = "Ffmpeg"

    @Volatile
    private var loaded = false

    @Volatile
    private var scalerLoaded = false

    /** Загружает нативные библиотеки один раз за процесс. */
    @Synchronized
    fun ensureLoaded() {
        if (loaded) return
        // в лог идут только ошибки: предупреждения декодера о битых кадрах не нужны в консоли
        avutil.av_log_set_level(avutil.AV_LOG_ERROR)
        Loader.load(avutilPreset::class.java)
        Loader.load(avcodecPreset::class.java)
        Loader.load(avformatPreset::class.java)
        Loader.load(swresamplePreset::class.java)
        loaded = true
    }

    /** Загружает libswscale (масштабирование кадров видео) — отдельно: звуку она не нужна. */
    @Synchronized
    fun ensureScalerLoaded() {
        ensureLoaded()
        if (scalerLoaded) return
        Loader.load(swscalePreset::class.java)
        scalerLoaded = true
    }

    /** Текст ошибки FFmpeg по её коду. */
    fun errorText(code: Int): String {
        if (code == 0) return "нет ошибки"
        val buffer = ByteArray(128)
        return if (avutil.av_strerror(code, buffer, buffer.size.toLong()) >= 0) {
            String(buffer, 0, buffer.indexOf(0).takeIf { it >= 0 } ?: buffer.size).trim()
        } else {
            "ошибка $code"
        }
    }

    /** Имена форматов отсчётов FFmpeg, с которыми работает движок. */
    const val AV_SAMPLE_FMT_NONE = -1
    const val AV_SAMPLE_FMT_U8 = 0
    const val AV_SAMPLE_FMT_S16 = 1
    const val AV_SAMPLE_FMT_S32 = 2
    const val AV_SAMPLE_FMT_FLT = 3
    const val AV_SAMPLE_FMT_U8P = 4
    const val AV_SAMPLE_FMT_S16P = 6
    const val AV_SAMPLE_FMT_S32P = 7
    const val AV_SAMPLE_FMT_FLTP = 8

    /** Формат FFmpeg, соответствующий целевому формату движка (interleaved). */
    fun avSampleFormatOf(format: Int): Int = when (format) {
        PcmSampleFormat.S16 -> AV_SAMPLE_FMT_S16
        PcmSampleFormat.S32, PcmSampleFormat.S24 -> AV_SAMPLE_FMT_S32
        else -> AV_SAMPLE_FMT_FLT
    }

    /** Источник хранит целые отсчёты (PCM, FLAC, ALAC, WavPack, DSD), а не float. */
    fun isIntegerSampleFormat(avFormat: Int): Boolean = when (avFormat) {
        AV_SAMPLE_FMT_U8, AV_SAMPLE_FMT_S16, AV_SAMPLE_FMT_S32, AV_SAMPLE_FMT_U8P,
        AV_SAMPLE_FMT_S16P, AV_SAMPLE_FMT_S32P -> true
        else -> false
    }

    /** Байтовая строка C (имя кодека, контейнера) либо null. */
    fun stringOf(pointer: BytePointer?): String? =
        pointer?.let { if (it.isNull) null else it.string }
}
