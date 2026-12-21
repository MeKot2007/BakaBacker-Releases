package com.myplayer.app.audio

/**
 * Кольцевой буфер interleaved-PCM (double): поток деки пишет вперёд, микшер читает.
 *
 * Отсчёты хранятся в double — целые источники (PCM, FLAC) проходят через буфер побитно,
 * поэтому тракт остаётся bit-perfect, пока DSP и усиление не трогают сигнал.
 *
 * Координата кадра — абсолютная, с начала текущей загрузки деки: кадр 0 — первый
 * декодированный отсчёт. Позади самого медленного читателя держится back-buffer, чтобы
 * перемотка назад в его пределах не требовала декодирования.
 */
internal class PcmRing {
    private var samples = DoubleArray(0)

    @Volatile
    var channels: Int = 2
        private set

    @Volatile
    var capacityFrames: Int = 0
        private set

    /** Старейший сохранённый кадр. */
    @Volatile
    var startFrame: Long = 0L
        private set

    /** Следующий кадр для записи (конец данных). */
    @Volatile
    var endFrame: Long = 0L
        private set

    /** Выделяет память под [frames] кадров (только увеличивает) и задаёт число каналов. */
    @Synchronized
    fun configure(channels: Int, frames: Int) {
        this.channels = channels.coerceAtLeast(1)
        val wanted = this.channels * frames.coerceAtLeast(1)
        if (wanted > samples.size) samples = DoubleArray(wanted)
        capacityFrames = samples.size / this.channels
    }

    /** Очищает буфер; координата [startFrame] становится началом данных. */
    @Synchronized
    fun reset(startFrame: Long) {
        this.startFrame = startFrame
        endFrame = startFrame
    }

    /** Кадров данных в буфере. */
    fun available(): Long = endFrame - startFrame

    /** Кадров данных не позже [frame] (впереди читателя). */
    fun framesAhead(frame: Long): Long = (endFrame - frame).coerceAtLeast(0L)

    /** Сохранён ли кадр [frame] (доступен для чтения без декодирования). */
    fun contains(frame: Long): Boolean = frame >= startFrame && frame < endFrame

    /** Отбрасывает кадры перед [frame] (устаревшая часть back-buffer). */
    @Synchronized
    fun discardBefore(frame: Long) {
        if (frame <= startFrame) return
        startFrame = if (frame > endFrame) endFrame else frame
    }

    /** Пишет кадры из [src]; возвращает записанное число (меньше, если не хватило места). */
    @Synchronized
    fun write(src: DoubleArray, srcOffset: Int, frames: Int): Int {
        val count = minOf(frames, capacityFrames - (endFrame - startFrame).toInt())
        if (count <= 0) return 0
        var position = (endFrame % capacityFrames).toInt()
        val first = minOf(count, capacityFrames - position)
        System.arraycopy(src, srcOffset, samples, position * channels, first * channels)
        if (first < count) {
            System.arraycopy(src, srcOffset + first * channels, samples, 0, (count - first) * channels)
        }
        endFrame += count
        return count
    }

    /**
     * Читает кадры с позиции [frame]. Кадры, уже выброшенные из буфера, не читаются,
     * поэтому вернуться может меньше запрошенного. Возвращает прочитанное число кадров.
     */
    @Synchronized
    fun read(frame: Long, destination: DoubleArray, destinationOffset: Int, frames: Int): Int =
        readInternal(frame, destination, destinationOffset, frames, false)

    /** То же, что [read], но отсчёты прибавляются к уже имеющимся в [destination]. */
    @Synchronized
    fun readAdd(frame: Long, destination: DoubleArray, destinationOffset: Int, frames: Int): Int =
        readInternal(frame, destination, destinationOffset, frames, true)

    private fun readInternal(frame: Long, destination: DoubleArray, destinationOffset: Int, frames: Int, add: Boolean): Int {
        val from = if (frame < startFrame) startFrame else frame
        val count = (minOf(frames.toLong(), endFrame - from)).toInt()
        if (count <= 0) return 0
        var position = (from % capacityFrames).toInt()
        val first = minOf(count, capacityFrames - position)
        if (add) {
            var i = destinationOffset
            var j = position * channels
            val limit = j + first * channels
            while (j < limit) {
                destination[i] += samples[j]
                i++
                j++
            }
            if (first < count) {
                j = 0
                val tailLimit = (count - first) * channels
                while (j < tailLimit) {
                    destination[i] += samples[j]
                    i++
                    j++
                }
            }
        } else {
            System.arraycopy(samples, position * channels, destination, destinationOffset, first * channels)
            if (first < count) {
                System.arraycopy(samples, 0, destination, destinationOffset + first * channels, (count - first) * channels)
            }
        }
        return count
    }
}
