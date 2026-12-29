package com.myplayer.app.audio

import android.net.Uri
import android.util.Log
import com.myplayer.app.PcmChunks
import java.io.Closeable
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** Запрос деке: открыть (или перемотать уже открытый) источник и наполнять буфер. */
internal class DeckRequest(
    val itemIndex: Int,
    val uri: Uri,
    /** Позиция в мкс от начала трека, с которой начинать. */
    val startUs: Long,
    /** Политика формата отсчётов ([OutputFormat.FLOAT], [OutputFormat.INTEGER] или [OutputFormat.NATURAL]). */
    val formatPolicy: Int,
    /** Форматы, которые принимает устройство вывода (биты NativeAudioBridge.FLAG_*); 0 — неизвестны. */
    val deviceMask: Int,
    /** Частота на выходе по частоте источника (0 — оставить частоту источника). */
    val outputRateFor: (Int) -> Int,
    /** Запас вперёд, back-buffer и порог старта, мс. */
    val forwardMs: Int,
    val backBufferMs: Int,
    val startBufferMs: Int,
    /** Профиль тракта, под который построен запрос: его частота и формат верны, пока он не сменился. */
    val profile: OutputProfile = OutputProfile.DEFAULT
) {
    /** Номер поколения: присваивается декой, устаревшие запросы она бросает. */
    var generation: Int = 0
}

/**
 * Дека: поток декодирования и кольцевой буфер PCM.
 *
 * Дека владеет декодером только внутри своего потока: остальные потоки меняют работу
 * через [load] и [cancel] и читают летучие поля состояния. Смена поколения мгновенно
 * обрывает текущую загрузку, поэтому перемотки не ждут окончания чтения старого места.
 * Открытый декодер сохраняется до следующего запроса: повторное обращение к тому же
 * источнику обходится одной перемоткой.
 */
internal class Deck(
    private val name: String,
    private val inputFactory: (Uri) -> MediaInput
) : Closeable {
    companion object {
        const val STATUS_IDLE = 0
        const val STATUS_LOADING = 1
        const val STATUS_BUFFERING = 2
        const val STATUS_READY = 3
        const val STATUS_FAILED = 4

        private const val TAG = "Deck"
        private const val CHUNK_FRAMES = 4096
        private const val IDLE_DECODER_MS = 10_000L

        /** Потолок памяти под буфер одной деки. */
        private const val MAX_RING_BYTES = 96L * 1024L * 1024L

        private val generations = AtomicInteger()

        /** Ёмкость буфера: запас вперёд плюс back-buffer, но не больше потолка памяти. */
        fun capacityFramesFor(sampleRate: Int, channels: Int, request: DeckRequest): Int {
            val wanted = (request.forwardMs.toLong() + request.backBufferMs) * sampleRate / 1000L
            val limit = MAX_RING_BYTES / (channels.coerceAtLeast(1) * 8L)
            // До первого голоса дека должна суметь записать стартовый порог и целый блок.
            val start = request.startBufferMs.toLong() * sampleRate / 1000L
            return minOf(maxOf(wanted, start + CHUNK_FRAMES), limit).toInt().coerceAtLeast(1)
        }

        /** При срабатывании потолка (многоканальный Hi-Res) оставляем место для новых кадров.
         * Иначе полный back-buffer не даст продолжить чтение даже после старта микшера. */
        fun historyFrames(rate: Int, capacity: Int, request: DeckRequest): Long {
            val forward = maxOf(request.startBufferMs, request.forwardMs).toLong() * rate / 1000L
            val wanted = request.backBufferMs.toLong() * rate / 1000L
            return minOf(wanted, (capacity - maxOf(forward, CHUNK_FRAMES.toLong())).coerceAtLeast(0L))
        }
    }

    private val lock = Object()
    private var pending: DeckRequest? = null
    private var releaseRequested = false

    @Volatile
    private var closed = false

    /** Открытый источник и его uri; пара читывается другими потоками как одно целое. */
    private class Opened(val input: MediaInput, val uri: String)

    /** Источник открытого декодера (поток деки открывает и закрывает его, другие — только читают ссылку). */
    @Volatile
    private var active: Opened? = null

    val ring = PcmRing()

    @Volatile
    var generation = 0
        private set

    @Volatile
    var status = STATUS_IDLE
        private set

    /** Обслуживаемый запрос; остаётся и после окончания загрузки, пока дека не получит новую работу. */
    @Volatile
    var request: DeckRequest? = null
        private set

    @Volatile
    var info: AudioStreamInfo? = null
        private set

    /** Формат отсчётов декодера ([PcmSampleFormat]). */
    @Volatile
    var format = 0
        private set

    /** Естественный формат источника без политики тракта: S16, S32 (24 бита и глубже) или F32 у lossy. */
    @Volatile
    var naturalFormat = 0
        private set

    /** Медиапозиция (мкс) кадра 0 буфера. */
    @Volatile
    var originUs = 0L
        private set

    /** Источник дочитан до конца: буфер больше не вырастет. */
    @Volatile
    var endOfInput = false
        private set

    @Volatile
    var error: Throwable? = null
        private set

    private val voices = CopyOnWriteArrayList<DeckVoice>()

    @Volatile
    private var lastReaderFrame = 0L

    // доступны только потоку деки
    private var currentDecoder: FfmpegDecoder? = null
    private var decoderKey = ""
    private var bytes = ByteArray(0)
    private var doubles = DoubleArray(0)

    // Поток сразу читает voices и ring. Запускаем только после инициализации полей.
    private val thread = Thread(this::loop, name).apply {
        isDaemon = true
        start()
    }

    val sampleRate: Int get() = info?.sampleRate ?: 0
    val channels: Int get() = info?.channels ?: 0

    /** Частота источника до пересэмплирования движком. */
    val sourceSampleRate: Int get() = info?.sourceSampleRate ?: 0

    /**
     * Отдаёт деке новую работу; текущая (если была) отменяется. Возвращает номер поколения.
     *
     * Тот же источник не закрывается: поток деки перемотает уже открытый декодер, и новая работа
     * сразу читает из него. Закрывать источник здесь нельзя и «на всякий случай» — между публикацией
     * запроса и закрытием дека успевает начать новую работу с этим же источником.
     */
    fun load(request: DeckRequest): Int {
        val number = generations.incrementAndGet()
        request.generation = number
        val uri = request.uri.toString()
        val staleInput = synchronized(lock) {
            val open = active
            this.request = request
            generation = number
            status = STATUS_LOADING
            error = null
            endOfInput = false
            info = null
            pending = request
            lock.notifyAll()
            // прежний источник новой работе уже не нужен: закрыть, чтобы прервать зависшее чтение
            open?.takeIf { it.uri != uri }?.input
        }
        staleInput?.close()
        return number
    }

    /** Отменяет работу. Декодер остаётся для быстрой перемотки, страницы PCM возвращаются при простое. */
    fun cancel() {
        synchronized(lock) {
            pending = null
            request = null
            generation = generations.incrementAndGet()
            status = STATUS_IDLE
            lock.notifyAll()
        }
    }

    /** Закрывает открытый декодер (в потоке деки), освобождая файл источника. */
    fun releaseDecoder() {
        synchronized(lock) {
            releaseRequested = true
            lock.notifyAll()
        }
    }

    /** Кадр буфера, соответствующий позиции [positionUs] (может лежать за пределами буфера). */
    fun frameFor(positionUs: Long): Long {
        val rate = sampleRate
        if (rate <= 0) return 0L
        return Math.round((positionUs - originUs).toDouble() * rate / 1_000_000.0)
    }

    /** Медиапозиция (мкс) кадра буфера. */
    fun positionUsOf(frame: Long): Long {
        val rate = sampleRate
        if (rate <= 0) return originUs
        return originUs + frame * 1_000_000L / rate
    }

    fun registerVoice(voice: DeckVoice) {
        voices += voice
    }

    fun unregisterVoice(voice: DeckVoice) {
        voices -= voice
        lastReaderFrame = voice.readFrame
    }

    fun cancelIfUnused() {
        if (voices.isEmpty()) cancel()
    }

    /** Самый отстающий читатель: перед ним держится back-buffer. */
    private fun readerFrame(): Long {
        var result = Long.MAX_VALUE
        for (voice in voices) result = minOf(result, voice.readFrame)
        return if (result == Long.MAX_VALUE) lastReaderFrame else result
    }

    override fun close() {
        if (closed) return
        closed = true
        synchronized(lock) {
            pending = null
            lock.notifyAll()
        }
        active?.input?.close()
        try {
            thread.join(3_000)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private fun loop() {
        try {
            while (true) {
                var work: DeckRequest? = null
                synchronized(lock) {
                    while (pending == null && !closed && !releaseRequested) {
                        if (request == null && voices.isEmpty()) {
                            if (ring.capacityFrames != 0) ring.release()
                            if (currentDecoder != null) {
                                // Быстрая перемотка повторно использует декодер. После простоя
                                // отпускаем файловый дескриптор, сетевой ответ и ресурсы FFmpeg.
                                lock.wait(IDLE_DECODER_MS)
                                if (pending == null && request == null) releaseRequested = true
                                continue
                            }
                        }
                        lock.wait()
                    }
                    if (closed) return
                    if (releaseRequested) {
                        releaseRequested = false
                    } else {
                        work = pending
                        pending = null
                    }
                }
                val request = work
                if (request == null) {
                    closeDecoder()
                    continue
                }
                try {
                    serve(request)
                } catch (e: Throwable) {
                    synchronized(lock) {
                        if (isCurrent(request)) {
                            error = e
                            status = STATUS_FAILED
                            Log.w(TAG, "$name: не удалось воспроизвести источник", e)
                        }
                    }
                }
            }
        } finally {
            ring.release()
            closeDecoder()
        }
    }

    private fun closeDecoder() {
        currentDecoder?.close()
        currentDecoder = null
        decoderKey = ""
        naturalFormat = 0
        active = null
    }

    private fun isCurrent(request: DeckRequest): Boolean =
        request.generation == generation && !closed

    private fun waitForReader(request: DeckRequest, ms: Long) = synchronized(lock) {
        if (isCurrent(request)) lock.wait(ms)
    }

    private fun publishReady(request: DeckRequest, atEnd: Boolean = false) = synchronized(lock) {
        if (isCurrent(request)) {
            if (atEnd) endOfInput = true
            status = STATUS_READY
        }
    }

    /** Открывает источник либо перемотает уже открытый декодер этого же источника. */
    private fun prepareDecoder(request: DeckRequest): FfmpegDecoder {
        val key = request.uri.toString()
        val existing = currentDecoder
        if (existing != null && decoderKey == key) {
            try {
                existing.setOutputSampleRate(request.outputRateFor(existing.info.sourceSampleRate))
                existing.seekTo(request.startUs)
                existing.setOutputFormat(OutputFormat.resolve(naturalFormat, request.formatPolicy, request.deviceMask))
                return existing
            } catch (e: Throwable) {
                // файл могли заменить или удалить: открываем заново
                Log.w(TAG, "$name: открытый декодер непригоден, источник открывается заново", e)
                closeDecoder()
            }
        } else {
            closeDecoder()
        }
        val input = inputFactory(request.uri)
        active = Opened(input, key)
        val decoder = try {
            FfmpegDecoder.open(input)
        } catch (e: Throwable) {
            input.close()
            active = null
            throw e
        }
        currentDecoder = decoder
        decoderKey = key
        naturalFormat = decoder.format
        decoder.setOutputSampleRate(request.outputRateFor(decoder.info.sourceSampleRate))
        // формат тракта: float, целочисленный или естественный — с учётом того, что принимает устройство
        decoder.setOutputFormat(OutputFormat.resolve(naturalFormat, request.formatPolicy, request.deviceMask))
        if (request.startUs > 0) decoder.seekTo(request.startUs)
        return decoder
    }

    private fun serve(request: DeckRequest) {
        val decoder = prepareDecoder(request)
        if (!isCurrent(request)) return
        val frameBytes = decoder.frameBytes
        if (bytes.size < frameBytes * CHUNK_FRAMES) bytes = ByteArray(frameBytes * CHUNK_FRAMES)
        val first = decoder.decodeInto(bytes, 0, CHUNK_FRAMES)
        if (!isCurrent(request)) return

        synchronized(lock) {
            if (!isCurrent(request)) return
            info = decoder.info
            format = decoder.format
            ring.configure(decoder.channels, capacityFramesFor(decoder.sampleRate, decoder.channels, request))
            originUs = if (first > 0) decoder.chunkStartUs else request.startUs
            lastReaderFrame = 0L
            status = STATUS_BUFFERING
        }
        if (first > 0) writeDecoded(decoder, first, request)
        decodeLoop(decoder, request)
    }

    /** Кадров данных впереди позиции [frame]. */
    fun framesAhead(frame: Long): Long = ring.framesAhead(frame)

    /** Наполняет буфер, пока запрос актуален: пока впереди не хватит запаса или источник не кончится. */
    private fun decodeLoop(decoder: FfmpegDecoder, request: DeckRequest) {
        val rate = decoder.sampleRate.toLong()
        val forwardFrames = (maxOf(request.startBufferMs, request.forwardMs).toLong() * rate / 1000L)
            .coerceIn(1L, ring.capacityFrames.toLong())
        val backFrames = historyFrames(decoder.sampleRate, ring.capacityFrames, request)
        val waitMs = (request.forwardMs / 20L).coerceIn(2L, 40L)
        val startFrames = request.startBufferMs.toLong() * rate / 1000L
        while (true) {
            if (!isCurrent(request)) return
            val reader = readerFrame()
            if (decoder.endOfInput) {
                // источник дочитан: дальше буфер только расходуется
                publishReady(request, atEnd = true)
                return // следующие load/cancel разбудят поток через lock
            }
            if (ring.endFrame - reader >= forwardFrames) {
                if (status != STATUS_READY) publishReady(request)
                waitForReader(request, waitMs)
                continue
            }
            ring.discardBefore(reader - backFrames)
            val frames = decoder.decodeInto(bytes, 0, CHUNK_FRAMES)
            if (frames > 0) writeDecoded(decoder, frames, request)
            if (!isCurrent(request)) return
            if (status == STATUS_BUFFERING &&
                (ring.endFrame - reader >= startFrames || decoder.endOfInput)
            ) {
                publishReady(request)
            }
        }
    }

    /** Переводит декодированные кадры в double и пишет их в буфер, дожидаясь места. */
    private fun writeDecoded(decoder: FfmpegDecoder, frames: Int, request: DeckRequest) {
        val channels = decoder.channels
        convertToDoubles(decoder.format, channels, frames)
        val backFrames = historyFrames(decoder.sampleRate, ring.capacityFrames, request)
        var written = 0
        while (written < frames) {
            if (!isCurrent(request)) return
            ring.discardBefore(readerFrame() - backFrames)
            val count = ring.write(doubles, written * channels, frames - written)
            written += count
            if (count == 0) waitForReader(request, 5) // буфер полон: читатель стоит на паузе
        }
    }

    private fun convertToDoubles(format: Int, channels: Int, frames: Int) {
        val needed = frames * channels
        if (doubles.size < needed) doubles = DoubleArray(needed)
        var i = 0
        var j = 0
        when (format) {
            PcmSampleFormat.S16 -> while (i < needed) {
                doubles[i] = PcmChunks.readShortLE(bytes, j) / 32768.0
                i++
                j += 2
            }
            PcmSampleFormat.F32 -> while (i < needed) {
                doubles[i] = PcmChunks.readFloatLE(bytes, j).toDouble()
                i++
                j += 4
            }
            else -> while (i < needed) {
                doubles[i] = PcmBytes.readInt32LE(bytes, j) / 2147483648.0
                i++
                j += 4
            }
        }
    }
}
