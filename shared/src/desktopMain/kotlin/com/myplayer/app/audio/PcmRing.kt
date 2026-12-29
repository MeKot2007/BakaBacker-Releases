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
    // Страницы по 256 КиБ появляются только при записи. Микшер память не выделяет.
    private companion object {
        const val PAGE_SAMPLES = 32 * 1024
    }

    private var pages = emptyArray<DoubleArray?>()
    private var sampleCount = 0

    @Synchronized
    fun allocatedBytes(): Long = pages.sumOf { (it?.size ?: 0) * 8L }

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

    /** Новая загрузка деки. Уменьшаем большой резерв после Hi-Res, оставляем запас
     * при небольшом изменении частоты (44,1 ↔ 48 кГц). */
    @Synchronized
    fun configure(channels: Int, frames: Int) {
        val count = channels.coerceAtLeast(1)
        val wanted = Math.multiplyExact(count, frames.coerceAtLeast(1))
        if (wanted > sampleCount || (sampleCount >= PAGE_SAMPLES && wanted <= sampleCount / 4 * 3)) {
            sampleCount = wanted
            pages = arrayOfNulls((wanted - 1) / PAGE_SAMPLES + 1)
        }
        this.channels = count
        capacityFrames = sampleCount / count
        reset(0)
    }

    /** Вызывается после остановки декодирования, когда с деки сняты все голоса. */
    @Synchronized
    fun release() {
        pages = emptyArray()
        sampleCount = 0
        capacityFrames = 0
        reset(0)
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
        var position = (endFrame % capacityFrames).toInt() * channels
        val limit = capacityFrames * channels
        var offset = srcOffset
        var remaining = count * channels
        while (remaining > 0) {
            val index = position / PAGE_SAMPLES
            val start = position % PAGE_SAMPLES
            val page = pages[index] ?: DoubleArray(minOf(PAGE_SAMPLES, sampleCount - index * PAGE_SAMPLES))
                .also { pages[index] = it }
            val length = minOf(remaining, page.size - start, limit - position)
            System.arraycopy(src, offset, page, start, length)
            remaining -= length
            offset += length
            position += length
            if (position == limit) position = 0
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
        var position = (from % capacityFrames).toInt() * channels
        val limit = capacityFrames * channels
        var offset = destinationOffset
        var remaining = count * channels
        while (remaining > 0) {
            val page = checkNotNull(pages[position / PAGE_SAMPLES])
            val start = position % PAGE_SAMPLES
            val length = minOf(remaining, page.size - start, limit - position)
            if (add) {
                for (i in 0 until length) destination[offset + i] += page[start + i]
            } else {
                System.arraycopy(page, start, destination, offset, length)
            }
            remaining -= length
            offset += length
            position += length
            if (position == limit) position = 0
        }
        return count
    }
}
