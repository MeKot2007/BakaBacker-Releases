package com.myplayer.app.compat.audio

import java.io.InputStream

/**
 * Источник 16-битного interleaved PCM (левый/правый/… сэмплы подряд), полученный декодированием
 * медиафайла. Один «кадр» — это [channels] подряд идущих сэмплов.
 *
 * Реализация обязана быть потокобезопасной в пределах одного экземпляра только последовательно
 * (чтение из одного потока); SoundPool/MediaPlayer сами выстраивают доступ.
 */
interface PcmSource : AutoCloseable {
    /** Частота дискретизации декодированного PCM, Гц (например, 44100). */
    val sampleRate: Int

    /** Число каналов (1 — моно, 2 — стерео и т.д.). */
    val channels: Int

    /**
     * Общее число кадров, если известно заранее (WAV и т.п.); -1, когда длина неизвестна
     * (декодирование потоком). Кадр = [channels] сэмплов.
     */
    val frameCount: Long

    /**
     * Читает не более [maxFrames] кадров во [dst], начиная со смещения [offsetInShorts] (в сэмплах).
     * Возвращает число прочитанных кадров; 0 — данные закончились.
     */
    fun readInterleaved(dst: ShortArray, offsetInShorts: Int, maxFrames: Int): Int

    /** Пропускает [frames] кадров вперёд; возвращает реально пропущенное число кадров. */
    fun skipFrames(frames: Long): Long

    /** Освобождает ресурсы источника (после вызова чтение недопустимо). */
    override fun close()
}

/**
 * Приёмник 16-битного interleaved PCM — выходная линия (на Desktop по умолчанию это
 * javax.sound.sampled.SourceDataLine, в тестах может быть mock). Один «кадр» — [channels] сэмплов.
 */
interface PcmSink : AutoCloseable {
    /** Частота дискретизации открытой линии, Гц. */
    val sampleRate: Int

    /** Число каналов открытой линии. */
    val channels: Int

    /** Разрешает воспроизведение (аналог SourceDataLine.start()). */
    fun start()

    /**
     * Пишет [frameCount] кадров из [samples] со смещения [offsetInShorts] (в сэмплах).
     * Блокирует, пока линия не примет данные; возвращает число записанных кадров.
     */
    fun writeInterleaved(samples: ShortArray, offsetInShorts: Int, frameCount: Int): Int

    /** Приостанавливает воспроизведение (аналог SourceDataLine.stop()). */
    fun stop()

    /** Сбрасывает буферизованные, но ещё не сыгранные данные. */
    fun flush()

    /** Закрывает линию. */
    override fun close()
}

/**
 * Аудио-SPI для Desktop-совместимости: декодер медиаданных в 16-битный PCM и открыватель
 * выходной линии.
 *
 * Реализация по умолчанию — [JavaSoundAudioBackend] (только несжатые WAV/PCM). Десктопный
 * движок (FFmpeg и т.п.) регистрирует свой бэкенд через [CompatAudioBackendRegistry.install]:
 * после этого SoundPool, MediaPlayer и MediaExtractor декодируют и сжатые форматы
 * (ogg/mp3/mp4). Пока движок не подключён, decodeToPcm для сжатых данных возвращает null —
 * это осознанное поведение (см. KDoc [JavaSoundAudioBackend]).
 */
interface CompatAudioBackend {
    /**
     * Декодирует [data] в 16-битный PCM. [hint] — имя файла/расширение для подсказки формату.
     * Возвращает null, если формат не поддерживается бэкендом.
     */
    fun decodeToPcm(data: ByteArray, hint: String? = null): PcmSource?

    /**
     * Декодирует данные из [stream] (полностью читает поток). [hint] — имя файла/расширение.
     * Возвращает null, если формат не поддерживается бэкендом.
     */
    fun decodeToPcm(stream: InputStream, hint: String? = null): PcmSource?

    /**
     * Открывает выходную линию с заданной частотой и числом каналов.
     * Возвращает null, если аудиоустройство недоступно.
     */
    fun openOutput(sampleRate: Int, channels: Int): PcmSink?
}
