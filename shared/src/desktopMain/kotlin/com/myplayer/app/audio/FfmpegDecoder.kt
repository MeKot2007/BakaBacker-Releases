package com.myplayer.app.audio

import android.util.Log
import org.bytedeco.ffmpeg.avcodec.AVCodecContext
import org.bytedeco.ffmpeg.avformat.AVFormatContext
import org.bytedeco.ffmpeg.avformat.AVIOContext
import org.bytedeco.ffmpeg.avformat.AVInputFormat
import org.bytedeco.ffmpeg.avformat.Read_packet_Pointer_BytePointer_int
import org.bytedeco.ffmpeg.avformat.Seek_Pointer_long_int
import org.bytedeco.ffmpeg.avutil.AVDictionary
import org.bytedeco.ffmpeg.global.avcodec
import org.bytedeco.ffmpeg.global.avformat
import org.bytedeco.ffmpeg.global.avutil
import org.bytedeco.ffmpeg.global.swresample
import org.bytedeco.javacpp.BytePointer
import org.bytedeco.javacpp.Pointer
import org.bytedeco.javacpp.PointerPointer
import java.io.Closeable
import java.io.IOException

/** Что известно о звуковом потоке после открытия источника. */
class AudioStreamInfo(
    val sampleRate: Int,
    val channels: Int,
    /** Длительность в мкс либо 0, если она неизвестна. */
    val durationUs: Long,
    /** Метка времени первого отсчёта потока в мкс (позиция 0 трека). */
    val startUs: Long,
    /** Имя декодера FFmpeg: «flac», «mp3float», «aac», «opus», «pcm_s24le», … */
    val codecName: String,
    /** Имя контейнера: «mp3», «flac», «ogg», «wav», «mov,mp4,m4a,3gp,3g2,mj2», … */
    val containerName: String,
    /** Битрейт, бит/с; 0, если неизвестен. */
    val bitRate: Long,
    /** Битность отсчётов источника (разрядность PCM и lossless-кодеков); 0 для lossy-кодеков. */
    val bitsPerSample: Int,
    /** Исходные отсчёты целые (PCM, FLAC, ALAC), а не float (MP3, AAC, Opus). */
    val integerSource: Boolean,
    /** Частота источника; отличается от [sampleRate], когда декодер пересэмплирует на выходе. */
    val sourceSampleRate: Int = sampleRate
)

/**
 * Аудиодекодер FFmpeg: читает [MediaInput] через собственный AVIOContext и отдаёт
 * interleaved-PCM в целевом формате ([PcmSampleFormat]) с частотой дискретизации источника
 * либо с заданной ([setOutputSampleRate]). Владеет источником: закрывает его вместе с собой.
 *
 * Не потокобезопасен: один декодер обслуживает один поток (поток декодирования деки).
 */
internal class FfmpegDecoder private constructor(
    private val input: MediaInput,
    private val inputGuard: InputGuard,
    private val formatContext: AVFormatContext,
    private val streamIndex: Int,
    private val timeBase: org.bytedeco.ffmpeg.avutil.AVRational,
    /** Ввод-вывод приложения; null — поток открыт FFmpeg по адресу. */
    private val customIo: CustomIo?,
    private val codecContext: AVCodecContext,
    resolvedFormat: Int
) : Closeable {
    lateinit var info: AudioStreamInfo
        private set

    private var outputFormat: Int = resolvedFormat

    /** Формат отсчётов на выходе ([PcmSampleFormat]). */
    val format: Int get() = outputFormat

    /** Частота на выходе (источника либо заданная целевая). */
    val sampleRate: Int get() = info.sampleRate
    val channels: Int get() = info.channels
    val frameBytes: Int get() = PcmSampleFormat.bytesPerSample(format) * channels

    /** Целевая частота на выходе; 0 — частота источника. */
    private var outputSampleRate = 0

    private val packet = avcodec.av_packet_alloc()
    private val frame = avutil.av_frame_alloc()

    // состояние конвейера «пакет → кадр → PCM»
    private var swrContext: org.bytedeco.ffmpeg.swresample.SwrContext? = null
    private var swrReady = false
    private var swrChannels = 0
    private var swrSampleFormat = -1
    private var swrInputRate = 0
    private var swrOutputRate = 0
    private var swrOutputFormat = -1
    private var outputLayout: org.bytedeco.ffmpeg.avutil.AVChannelLayout? = null
    private var outputScratch: BytePointer? = null
    private var outputCapacityFrames = 0
    /** Указатель на выходной буфер для swresample (функция принимает массив указателей). */
    private val outputHolder = org.bytedeco.javacpp.PointerPointer<BytePointer>(1L)
    private var pending = ByteArray(0)
    private var pendingOffset = 0
    private var pendingLimit = 0
    /** Метка времени (мкс от начала трека) первого кадра в [pending]. */
    private var pendingStartUs = 0L

    /** Кадры с меткой раньше этой (мкс от начала трека) отбрасываются после перемотки; MIN_VALUE — отбрасывать нечего. */
    private var discardUntilUs = Long.MIN_VALUE
    private var lastBatchStartUs = 0L
    private var lastBatchFrames = 0
    private var inputEnded = false
    private var closed = false

    /** Данные источника исчерпаны и декодер отдан до конца. */
    var endOfInput: Boolean = false
        private set

    companion object {
        private const val IO_BUFFER_SIZE = 64 * 1024

        /**
         * Одновременно открытые декодеры со своим вводом-выводом (файлы, память, сеть). Колбэки
         * чтения и перемотки — объекты JavaCPP, а у него на каждый класс колбэка всего десять
         * «мест» (запас @Allocator по умолчанию): одиннадцатый живой колбэк получает пустой
         * указатель, и FFmpeg молча не открывает источник. Плееру нужно не больше трёх-четырёх
         * декодеров; массовые загрузки (21 звук игры сразу) выстраиваются в очередь вместо сбоя.
         */
        private const val CUSTOM_IO_DECODERS = 6

        /** Сколько ждать освобождения разрешения, прежде чем отказать в открытии. */
        private const val CUSTOM_IO_WAIT_SECONDS = 10L

        /** Сколько раз подряд можно пересоздать колбэки, пока FFmpeg их не получит. */
        private const val AVIO_ATTEMPTS = 8

        private val customIoGate = java.util.concurrent.Semaphore(CUSTOM_IO_DECODERS)

        /**
         * Создание и освобождение колбэков идут по одному: JavaCPP занимает место колбэка без
         * синхронизации, и два потока могут попасть в одно место — тогда один из колбэков уже
         * никогда не вызывается, а FFmpeg не открывает источник. Места освобождаются так же.
         */
        private val callbackCreation = Any()

        /** Предупреждение о потерянных колбэках выводится один раз за сеанс. */
        private val lostCallbacks = java.util.concurrent.atomic.AtomicBoolean(false)

        /**
         * Проверочный крючок: следующий созданный колбэк чтения нерабочий — FFmpeg получает конец
         * данных, а до источника запросы не доходят. Так проверка подменяет потерянное место
         * колбэка и убеждается, что источник открывается заново с новыми колбэками.
         */
        @Volatile
        internal var stillbornReadCallback = false

        /** Флаг AVFormatContext: ввод-вывод полностью обслуживается приложением (AVFMT_FLAG_CUSTOM_IO). */
        private const val AVFMT_FLAG_CUSTOM_IO = 0x0080

        /** Код ошибки EIO для колбэков AVIO. */
        private const val EIO = -5

        /** Кадров за один слив ресемплера. */
        private const val DRAIN_FRAMES = 8192

        /**
         * На сколько раньше цели запрашивается перемотка в потоке, открытом FFmpeg по адресу:
         * больше длительности кадра любого аудиокодека, чтобы первый отданный кадр лежал до цели.
         */
        private const val EXACT_SEEK_PREROLL_US = 100_000L

        /**
         * Доступ к источнику из колбэков AVIO. Исключение нельзя бросать через нативный кадр
         * вызова, поэтому оно запоминается, а FFmpeg получает ошибку ввода-вывода.
         */
        internal class InputGuard(private val input: MediaInput) {
            @Volatile
            var error: Throwable? = null
                private set

            /** Сколько раз колбэк чтения обращался к источнику (считается в потоке декодера). */
            var readCalls = 0

            fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                try {
                    input.read(buffer, offset, length)
                } catch (e: Throwable) {
                    error = e
                    EIO
                }

            fun seek(offset: Long, whence: Int): Long =
                try {
                    val result = input.seek(offset, whence)
                    if (result < 0) -1 else result
                } catch (e: Throwable) {
                    error = e
                    -1
                }

            fun size(): Long =
                try {
                    input.size
                } catch (e: Throwable) {
                    error = e
                    -1
                }
        }

        /**
         * Ввод-вывод, обслуживаемый приложением: буфер AVIO и колбэки. Контекст формата его
         * не освобождает — он разбирается закрытием.
         */
        internal class CustomIo(
            val avioContext: AVIOContext,
            val ioBuffer: BytePointer,
            val readCallback: Read_packet_Pointer_BytePointer_int,
            val seekCallback: Seek_Pointer_long_int
        )

        /** Открытый контейнер: владеет источником; декодер забирает его себе. */
        internal class OpenFormat(
            val input: MediaInput,
            val inputGuard: InputGuard,
            val formatContext: AVFormatContext,
            val customIo: CustomIo?
        ) : Closeable {
            // источник закрывается здесь же: после чтения сведений он больше никому не нужен, и его
            // дескриптор не должен ждать сборки мусора (на Windows открытый файл нельзя удалить)
            override fun close() {
                release(formatContext, customIo)
                input.close()
            }
        }

        /**
         * Открывает источник и разбирает контейнер, не запуская декодер. При ошибке освобождает
         * всё, что успело создаться, и закрывает источник.
         */
        fun openFormat(input: MediaInput): OpenFormat {
            Ffmpeg.ensureLoaded()
            // демуксеры читают числа libc-функциями: дробный разделитель обязан быть точкой
            NumericLocale.ensureDecimalPoint()
            return if (input is UrlMediaInput) openByUrl(input) else openCustom(input)
        }

        /**
         * Открывает адрес силами самого FFmpeg: протокол http(s), а демуксер HLS читает и плейлист,
         * и сегменты. Заголовки запроса и таймаут обмена уходят параметрами открытия.
         */
        private fun openByUrl(input: UrlMediaInput): OpenFormat {
            val inputGuard = InputGuard(input)
            // контекст и параметры передаются «через указатель»: FFmpeg создаёт их сам.
            // Выделенная под указатели память не очищена, и конструктор от объекта без адреса её
            // тоже не обнуляет (первый же вызов FFmpeg падает) — NULL записывается явно.
            val contextPointer = PointerPointer<AVFormatContext>(1L).apply { put(0, null) }
            val options = PointerPointer<AVDictionary>(1L).apply { put(0, null) }
            val url = BytePointer(input.url)
            var opened = false
            try {
                fun option(name: String, value: String) {
                    avutil.av_dict_set(options, BytePointer(name), BytePointer(value), 0)
                }
                option("rw_timeout", (input.timeoutMs * 1_000L).toString())
                val userAgent = input.userAgent ?: input.headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
                userAgent?.let { option("user_agent", it) }
                // FFmpeg принимает заголовки одной строкой: строки «Имя: значение» через CRLF
                val extraHeaders = input.headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
                if (extraHeaders.isNotEmpty()) {
                    option("headers", extraHeaders.entries.joinToString("") { "${it.key}: ${it.value}\r\n" })
                }
                val openResult = avformat.avformat_open_input(contextPointer, url, null as AVInputFormat?, options)
                if (openResult < 0) throw IOException("Не удалось открыть поток: ${Ffmpeg.errorText(openResult)}")
                opened = true
                val context = AVFormatContext(contextPointer.get(0))
                if (context.isNull) throw IOException("FFmpeg не создал контекст формата")
                val streamInfoResult = avformat.avformat_find_stream_info(context, null as AVDictionary?)
                if (streamInfoResult < 0) throw IOException("Не удалось прочитать сведения о потоке: ${Ffmpeg.errorText(streamInfoResult)}")
                return OpenFormat(input, inputGuard, context, null)
            } catch (e: Throwable) {
                // при неудачном открытии FFmpeg освобождает контекст сам — закрывать нечего
                if (opened) avformat.avformat_close_input(contextPointer)
                input.close()
                throw e
            } finally {
                // FFmpeg забирает распознанные параметры; остаток освобождается здесь
                avutil.av_dict_free(AVDictionary(options.get(0)))
                url.deallocate()
                contextPointer.deallocate()
                options.deallocate()
            }
        }

        /** Колбэки ввода-вывода одного источника. */
        private class IoCallbacks(
            val read: Read_packet_Pointer_BytePointer_int,
            val seek: Seek_Pointer_long_int
        )

        /**
         * Колбэки чтения и перемотки для одного источника. Создаются под [callbackCreation]:
         * JavaCPP занимает место колбэка без синхронизации, и два потока могут попасть в одно
         * место — тогда один из колбэков уже никогда не вызывается.
         */
        private fun createCallbacks(inputGuard: InputGuard, scratch: ByteArray): IoCallbacks = synchronized(callbackCreation) {
            val stillborn = stillbornReadCallback
            stillbornReadCallback = false
            IoCallbacks(
                object : Read_packet_Pointer_BytePointer_int() {
                    override fun call(opaque: Pointer?, buffer: BytePointer?, bufferSize: Int): Int {
                        if (stillborn) return avutil.AVERROR_EOF
                        inputGuard.readCalls++
                        val count = inputGuard.read(scratch, 0, minOf(scratch.size, bufferSize))
                        if (count <= 0) return avutil.AVERROR_EOF
                        buffer!!.put(scratch, 0, count)
                        return count
                    }
                },
                object : Seek_Pointer_long_int() {
                    override fun call(opaque: Pointer?, offset: Long, whence: Int): Long {
                        // FFmpeg спрашивает длину источника отдельным кодом SEEK_SIZE
                        if (whence == avformat.AVSEEK_SIZE) return inputGuard.size()
                        return inputGuard.seek(offset, whence)
                    }
                }
            )
        }

        private fun releaseCallbacks(read: Read_packet_Pointer_BytePointer_int?, seek: Seek_Pointer_long_int?) =
            synchronized(callbackCreation) {
                read?.deallocate()
                seek?.deallocate()
            }

        /** Открывает источник, который читается приложением через [MediaInput]. */
        private fun openCustom(input: MediaInput): OpenFormat {
            val inputGuard = InputGuard(input)
            // разрешение возвращается при любой неудаче ниже; при успехе — закрытием декодера
            if (!customIoGate.tryAcquire(CUSTOM_IO_WAIT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)) {
                input.close()
                throw IOException("Слишком много источников звука открывается одновременно")
            }
            var ioBuffer: BytePointer? = null
            var avioContext: AVIOContext? = null
            var formatContext: AVFormatContext? = null
            var readCallback: Read_packet_Pointer_BytePointer_int? = null
            var seekCallback: Seek_Pointer_long_int? = null
            var opened = false
            try {
                val scratch = ByteArray(IO_BUFFER_SIZE)
                var attempts = 0
                while (true) {
                    attempts++
                    val callbacks = createCallbacks(inputGuard, scratch)
                    val read = callbacks.read
                    val seek = callbacks.seek
                    readCallback = read
                    seekCallback = seek
                    // буфер обязан быть выделен av_malloc: уточняя формат, FFmpeg может увеличить его
                    // realloc'ом, и старый адрес перестанет быть действительным. Поэтому освобождается
                    // только тот буфер, что записан в AVIOContext к моменту закрытия.
                    val buffer = BytePointer(avutil.av_malloc(IO_BUFFER_SIZE.toLong()))
                    ioBuffer = buffer
                    if (buffer.isNull) throw IOException("Не удалось выделить буфер ввода")
                    val candidate = avformat.avio_alloc_context(buffer, IO_BUFFER_SIZE, 0, null, read, null, seek)
                    if (candidate == null || candidate.isNull) throw IOException("Не удалось создать AVIOContext")
                    avioContext = candidate
                    // признак перемотки FFmpeg ставит только при живом колбэке поиска: так виден пустой указатель
                    val lostSeek = candidate.seekable() == 0
                    val readsBefore = inputGuard.readCalls
                    var openResult = -1
                    val context = if (lostSeek) null else avformat.avformat_alloc_context()
                    if (context != null) {
                        if (context.isNull) throw IOException("Не удалось создать AVFormatContext")
                        formatContext = context
                        context.pb(candidate)
                        context.flags(context.flags() or AVFMT_FLAG_CUSTOM_IO)
                        openResult = avformat.avformat_open_input(context, null as String?, null, null as AVDictionary?)
                        opened = openResult >= 0
                        if (opened) {
                            openResult = avformat.avformat_find_stream_info(context, null as AVDictionary?)
                        }
                    }
                    val openedContext = context
                    if (openResult >= 0 && openedContext != null) {
                        if (attempts > 1 && lostCallbacks.compareAndSet(false, true)) {
                            Log.w("FfmpegDecoder", "JavaCPP отдал колбэку занятое место; колбэки пересозданы ($attempts-я попытка)")
                        }
                        return OpenFormat(input, inputGuard, openedContext, CustomIo(candidate, buffer, read, seek))
                    }
                    // Источник не открылся, а колбэк чтения так ни разу и не вызвался: FFmpeg досталось
                    // потерянное место колбэка (см. callbackCreation) — он считает, что данные кончились,
                    // хотя источник не прочитан. Колбэки пересоздаются вместе с контекстом ввода-вывода,
                    // а прочитанное отматывается. Испорченный файл FFmpeg честно читает — его колбэки не трогаются.
                    val consumed = inputGuard.readCalls != readsBefore
                    val lost = lostSeek || !consumed
                    if (!lost || attempts >= AVIO_ATTEMPTS) {
                        throw IOException(
                            if (lost) "FFmpeg не получил колбэки чтения источника (попыток: $attempts)"
                            else "Не удалось открыть источник: ${Ffmpeg.errorText(openResult)}"
                        )
                    }
                    // неперематываемый поток заново не открыть
                    if (consumed && inputGuard.seek(0, MediaInput.SEEK_SET) < 0) {
                        throw IOException("Не удалось открыть источник: ${Ffmpeg.errorText(openResult)}")
                    }
                    // при неудачном открытии FFmpeg освобождает контекст формата сам — остаётся наш ввод-вывод
                    if (opened && context != null) avformat.avformat_close_input(context)
                    opened = false
                    formatContext = null
                    // буфер FFmpeg мог заменить на больший: освобождается записанный в контексте
                    val currentBuffer = candidate.buffer()
                    avformat.avio_context_free(candidate)
                    currentBuffer?.takeIf { !it.isNull }?.let { avutil.av_free(it) }
                    avioContext = null
                    ioBuffer = null
                    releaseCallbacks(read, seek)
                    readCallback = null
                    seekCallback = null
                }
            } catch (e: Throwable) {
                customIoGate.release()
                val context = formatContext
                val io = avioContext
                val read = readCallback
                val seek = seekCallback
                when {
                    // при неудачном открытии FFmpeg освобождает контекст сам — остаётся только наш ввод-вывод
                    opened && context != null && io != null && read != null && seek != null && ioBuffer != null ->
                        release(context, CustomIo(io, ioBuffer, read, seek))
                    io != null && !io.isNull -> {
                        // буфер FFmpeg мог заменить на больший: освобождается записанный в контексте
                        val currentBuffer = io.buffer()
                        avformat.avio_context_free(io)
                        currentBuffer?.takeIf { !it.isNull }?.let { avutil.av_free(it) }
                        releaseCallbacks(read, seek)
                    }
                    else -> {
                        ioBuffer?.takeIf { !it.isNull }?.let { avutil.av_free(it) }
                        releaseCallbacks(read, seek)
                    }
                }
                input.close()
                inputGuard.error?.let { cause -> if (cause !== e) e.addSuppressed(cause) }
                throw e
            }
        }

        /** Открывает источник и подбирает декодер. [targetFormat] — формат отсчётов на выходе
         * ([PcmSampleFormat]); null — по источнику: целые отсчёты остаются целыми (S16 до 16 бит,
         * иначе S32), float-кодеки идут в F32.
         */
        fun open(input: MediaInput, targetFormat: Int? = null): FfmpegDecoder {
            val handle = openFormat(input)
            val formatContext = handle.formatContext
            var codecContext: AVCodecContext? = null
            try {
                val streamIndex = avformat.av_find_best_stream(
                    formatContext, avutil.AVMEDIA_TYPE_AUDIO, -1, -1, null as org.bytedeco.ffmpeg.avcodec.AVCodec?, 0
                )
                if (streamIndex < 0) throw IOException("В источнике нет звуковой дорожки")
                val stream = formatContext.streams(streamIndex)
                val parameters = stream.codecpar()
                val codecName = avcodec.avcodec_get_name(parameters.codec_id())?.string ?: parameters.codec_id().toString()
                val codec = avcodec.avcodec_find_decoder(parameters.codec_id())
                    ?: throw IOException("Для кодека $codecName нет декодера")
                val opened = avcodec.avcodec_alloc_context3(codec)
                val copyResult = avcodec.avcodec_parameters_to_context(opened, parameters)
                val codecOpenResult = avcodec.avcodec_open2(opened, codec, null as AVDictionary?)
                if (copyResult < 0 || codecOpenResult < 0) {
                    avcodec.avcodec_free_context(opened)
                    throw IOException("Не удалось запустить декодер $codecName: ${Ffmpeg.errorText(minOf(copyResult, codecOpenResult))}")
                }
                codecContext = opened

                val timeBase = stream.time_base()
                val sampleRate = parameters.sample_rate().takeIf { it > 0 } ?: opened.sample_rate()
                val channelCount = parameters.ch_layout().nb_channels().takeIf { it > 0 }
                    ?: opened.ch_layout().nb_channels().takeIf { it > 0 } ?: 2
                val startUs = if (stream.start_time() >= 0) rescaleToUs(stream.start_time(), timeBase) else 0L
                val durationUs = if (stream.duration() > 0) rescaleToUs(stream.duration(), timeBase)
                else formatContext.duration().takeIf { it > 0 } ?: 0L
                val storedFormat = if (parameters.format() != Ffmpeg.AV_SAMPLE_FMT_NONE) parameters.format() else opened.sample_fmt()
                val integerSource = Ffmpeg.isIntegerSampleFormat(storedFormat)
                val bitsPerSample = parameters.bits_per_raw_sample().takeIf { it > 0 }
                    ?: parameters.bits_per_coded_sample().takeIf { it > 0 }
                    ?: if (storedFormat == Ffmpeg.AV_SAMPLE_FMT_S16 || storedFormat == Ffmpeg.AV_SAMPLE_FMT_S16P) 16
                    else if (storedFormat == Ffmpeg.AV_SAMPLE_FMT_U8 || storedFormat == Ffmpeg.AV_SAMPLE_FMT_U8P) 8 else 0
                val bitRate = parameters.bit_rate().takeIf { it > 0 } ?: opened.bit_rate().takeIf { it > 0 }
                    ?: formatContext.bit_rate().takeIf { it > 0 } ?: 0L
                val resolvedFormat = targetFormat ?: when {
                    !integerSource -> PcmSampleFormat.F32
                    bitsPerSample in 1..16 -> PcmSampleFormat.S16
                    else -> PcmSampleFormat.S32
                }
                val decoder = FfmpegDecoder(
                    input, handle.inputGuard, formatContext, streamIndex, timeBase, handle.customIo, opened, resolvedFormat
                )
                decoder.info = AudioStreamInfo(
                    sampleRate = sampleRate,
                    channels = channelCount,
                    durationUs = durationUs,
                    startUs = startUs,
                    codecName = codecName,
                    containerName = formatContext.iformat()?.let { Ffmpeg.stringOf(it.name()) } ?: "",
                    bitRate = bitRate,
                    bitsPerSample = bitsPerSample,
                    integerSource = integerSource,
                    sourceSampleRate = sampleRate
                )
                return decoder
            } catch (e: Throwable) {
                codecContext?.let { avcodec.avcodec_free_context(it) }
                handle.close()
                handle.inputGuard.error?.let { cause -> if (cause !== e) e.addSuppressed(cause) }
                throw e
            }
        }

        /** Закрывает контекст формата, а с ним — и ввод-вывод приложения, если контейнер им читался. */
        private fun release(formatContext: AVFormatContext, customIo: CustomIo?) {
            // контекст формата освобождает всё, кроме собственного AVIO: он остаётся за приложением
            avformat.avformat_close_input(formatContext)
            customIo?.let {
                releaseCustomIo(it)
                customIoGate.release()
            }
        }

        private fun releaseCustomIo(customIo: CustomIo) {
            val avioContext = customIo.avioContext
            if (!avioContext.isNull) {
                // FFmpeg мог заменить буфер на больший: освобождается тот, что записан в контексте
                val currentBuffer = avioContext.buffer()
                if (!currentBuffer.isNull) avutil.av_free(currentBuffer)
                avformat.avio_context_free(avioContext)
            } else if (!customIo.ioBuffer.isNull) {
                avutil.av_free(customIo.ioBuffer)
            }
            releaseCallbacks(customIo.readCallback, customIo.seekCallback)
        }

        /** Переводит метку времени из единиц тайм-базы потока в микросекунды. */
        private fun rescaleToUs(timestamp: Long, timeBase: org.bytedeco.ffmpeg.avutil.AVRational): Long =
            timestamp * timeBase.num().toLong() * 1_000_000L / timeBase.den().toLong()
    }

    /** Метка времени первого кадра последнего результата [decodeInto], мкс от начала трека. */
    var chunkStartUs: Long = 0L
        private set

    /**
     * Задаёт формат отсчётов на выходе; вызывается до первого кадра либо после [seekTo].
     * S24 — те же данные, что S32 (24 бита в 32-битном контейнере).
     */
    fun setOutputFormat(format: Int) {
        val target = if (format == PcmSampleFormat.S24) PcmSampleFormat.S24 else format
        if (target == outputFormat) return
        outputFormat = target
        swrContext?.let {
            swresample.swr_close(it)
            swrReady = false
        }
        pendingOffset = 0
        pendingLimit = 0
        // размер кадра меняется: прежний выходной буфер не годится
        outputScratch?.deallocate()
        outputScratch = null
        outputCapacityFrames = 0
    }

    /** true, когда выход идёт с другой частотой, чем у источника (ресемплер держит часть отсчётов). */
    val resampling: Boolean get() = outputSampleRate > 0 && outputSampleRate != info.sourceSampleRate

    /**
     * Задаёт частоту отсчётов на выходе (ресемплирование через swresample); 0 — частота
     * источника. Вызывается до первого кадра либо после [seekTo].
     */
    fun setOutputSampleRate(rate: Int) {
        outputSampleRate = if (rate <= 0) 0 else rate
        info = AudioStreamInfo(
            if (outputSampleRate > 0) outputSampleRate else info.sourceSampleRate, info.channels,
            info.durationUs, info.startUs, info.codecName, info.containerName, info.bitRate,
            info.bitsPerSample, info.integerSource, info.sourceSampleRate
        )
    }

    /**
     * Перемотка к позиции [positionUs] (от начала трека); первые кадры могут идти чуть раньше цели.
     * Поток, открытый FFmpeg по адресу (HLS), перематывается неточно: демуксер отбрасывает
     * пакеты до точки запроса, но первый кадр может оказаться и заметно раньше неё, и позже.
     * Поэтому запрашивается чуть раньше цели, а кадры до цели декодируются и отбрасываются —
     * позиция на выходе получается точной.
     */
    fun seekTo(positionUs: Long) {
        val targetUs = info.startUs + positionUs.coerceAtLeast(0L)
        val exact = customIo == null
        // HLS отдаёт первый кадр не раньше точки запроса и на границе кадра: просим на упреждение раньше
        val requestUs = if (exact) maxOf(info.startUs, targetUs - EXACT_SEEK_PREROLL_US) else targetUs
        // мкс → единицы тайм-базы потока
        val timestamp = requestUs * timeBase.den() / (timeBase.num().toLong() * 1_000_000L)
        avcodec.avcodec_flush_buffers(codecContext)
        swrContext?.let {
            swresample.swr_close(it)
            swrReady = false
        }
        pendingOffset = 0
        pendingLimit = 0
        inputEnded = false
        endOfInput = false
        val result = avformat.av_seek_frame(formatContext, streamIndex, timestamp, avformat.AVSEEK_FLAG_BACKWARD)
        if (result < 0) throw IOException("Не удалось перемотать: ${Ffmpeg.errorText(result)}")
        // отбрасываются кадры до цели; метки кадров считаются от начала трека, как и цель
        discardUntilUs = if (exact) positionUs.coerceAtLeast(0L) else Long.MIN_VALUE
    }

    /**
     * Декодирует до [maxFrames] кадров в [destination]. Возвращает число записанных кадров;
     * 0 — данные закончились ([endOfInput]).
     */
    fun decodeInto(destination: ByteArray, destinationOffset: Int, maxFrames: Int): Int {
        if (maxFrames <= 0 || endOfInput || closed) return 0
        var written = 0
        while (written < maxFrames) {
            if (pendingOffset >= pendingLimit && !refillPending()) break
            if (written == 0) {
                chunkStartUs = pendingStartUs + (pendingOffset / frameBytes) * 1_000_000L / sampleRate
            }
            val frames = minOf((pendingLimit - pendingOffset) / frameBytes, maxFrames - written)
            System.arraycopy(pending, pendingOffset, destination, destinationOffset + written * frameBytes, frames * frameBytes)
            pendingOffset += frames * frameBytes
            written += frames
        }
        return written
    }

    /** Декодирует следующий кадр в [pending]; false — данные закончились. */
    private fun refillPending(): Boolean {
        while (true) {
            val received = avcodec.avcodec_receive_frame(codecContext, frame)
            if (received == 0) {
                if (convertFrame()) return true
                continue
            }
            if (received == avutil.AVERROR_EOF || inputEnded) {
                if (drainResampler()) return true
                endOfInput = true
                return false
            }
            // иначе (обычно EAGAIN) декодеру нужен следующий пакет
            if (!feedPacket()) {
                inputGuard.error?.let { throw IOException("Ошибка чтения источника", it) }
                inputEnded = true
                // пустой пакет сообщает декодеру о конце данных: он отдаёт удержанные кадры
                avcodec.avcodec_send_packet(codecContext, null as org.bytedeco.ffmpeg.avcodec.AVPacket?)
            }
        }
    }

    /** Читает следующий пакет звуковой дорожки и передаёт его декодеру; false — пакетов больше нет. */
    private fun feedPacket(): Boolean {
        while (true) {
            if (avformat.av_read_frame(formatContext, packet) < 0) return false
            val audio = packet.stream_index() == streamIndex
            if (audio) avcodec.avcodec_send_packet(codecContext, packet)
            avcodec.av_packet_unref(packet)
            if (audio) return true
        }
    }

    /** Преобразует декодированный кадр в целевой формат и кладёт в [pending]; false — кадр пуст. */
    private fun convertFrame(): Boolean {
        ensureSwr()
        val swr = swrContext ?: return false
        val inputSamples = frame.nb_samples()
        if (inputSamples <= 0) return false
        val capacity = inputSamples + 4096
        ensureOutputScratch(capacity)
        var produced = swresample.swr_convert(swr, outputHolder, capacity, frame.extended_data(), inputSamples)
        if (produced < 0) produced = 0
        if (produced <= 0) return false
        var startUs = frameStartUs() ?: return false
        var skipBytes = 0
        if (startUs < discardUntilUs) {
            // кадр целиком до цели перемотки не выводится; часть кадра до цели отбрасывается
            val skipFrames = ((discardUntilUs - startUs) * sampleRate / 1_000_000L).toInt()
            if (skipFrames >= produced) return false
            skipBytes = skipFrames * frameBytes
            startUs += skipFrames * 1_000_000L / sampleRate
        }
        discardUntilUs = Long.MIN_VALUE
        val bytes = produced * frameBytes - skipBytes
        if (pending.size < bytes) pending = ByteArray(bytes)
        // байты читаются со сдвигом: начало кадра уже отброшено
        val scratch = outputScratch!!
        scratch.position(skipBytes.toLong())
        scratch.get(pending, 0, bytes)
        scratch.position(0L)
        pendingOffset = 0
        pendingLimit = bytes
        pendingStartUs = startUs
        lastBatchStartUs = pendingStartUs
        lastBatchFrames = produced - (skipBytes / frameBytes)
        return true
    }

    /**
     * Метка времени кадра в мкс от начала трека. Кадр без метки после точной перемотки лежит
     * до цели (демуксер HLS отдаёт первые кадры сегмента без меток) — он не выводится (null);
     * иначе кадр без метки следует за предыдущим.
     */
    private fun frameStartUs(): Long? {
        val stamp = frame.best_effort_timestamp()
        if (stamp != avutil.AV_NOPTS_VALUE) return rescaleToUs(stamp, timeBase) - info.startUs
        if (discardUntilUs != Long.MIN_VALUE) return null
        return lastBatchStartUs + lastBatchFrames * 1_000_000L / sampleRate
    }

    /**
     * Отдаёт отсчёты, которые ресемплер удержал после конца входа; false — удержанного нет.
     * Без ресемплирования swresample ничего не буферизует.
     */
    private fun drainResampler(): Boolean {
        if (!resampling) return false
        val swr = swrContext ?: return false
        ensureOutputScratch(DRAIN_FRAMES)
        var produced = swresample.swr_convert(swr, outputHolder, DRAIN_FRAMES, null, 0)
        if (produced < 0) produced = 0
        if (produced <= 0) return false
        val bytes = produced * frameBytes
        if (pending.size < bytes) pending = ByteArray(bytes)
        outputScratch!!.get(pending, 0, bytes)
        pendingOffset = 0
        pendingLimit = bytes
        pendingStartUs = lastBatchStartUs + lastBatchFrames * 1_000_000L / sampleRate
        lastBatchStartUs = pendingStartUs
        lastBatchFrames = produced
        return true
    }

    /** Создаёт или перенастраивает преобразователь отсчётов под фактический формат кадра. */
    private fun ensureSwr() {
        val channelsNow = frame.ch_layout().nb_channels()
        val formatNow = frame.format()
        val rateNow = frame.sample_rate().takeIf { it > 0 } ?: info.sourceSampleRate
        if (channelsNow != info.channels || rateNow != info.sourceSampleRate) {
            // в заголовке были неверные сведения: верные даёт только первый кадр
            info = AudioStreamInfo(
                if (outputSampleRate > 0) outputSampleRate else rateNow, channelsNow, info.durationUs, info.startUs,
                info.codecName, info.containerName, info.bitRate, info.bitsPerSample, info.integerSource, rateNow
            )
        }
        val outRate = if (outputSampleRate > 0) outputSampleRate else rateNow
        if (swrContext == null || channelsNow != swrChannels || formatNow != swrSampleFormat ||
            rateNow != swrInputRate || outRate != swrOutputRate || format != swrOutputFormat
        ) {
            swrContext?.let { swresample.swr_free(it) }
            swrContext = null
            if (outputLayout == null || swrChannels != channelsNow) {
                // раскладка каналов совпадает с входной: преобразуется только упаковка отсчётов
                outputLayout?.deallocate()
                val layout = org.bytedeco.ffmpeg.avutil.AVChannelLayout()
                avutil.av_channel_layout_copy(layout, frame.ch_layout())
                outputLayout = layout
            }
        }
        val layout = outputLayout ?: return
        if (swrContext == null) {
            val swr = org.bytedeco.ffmpeg.swresample.SwrContext(null)
            val result = swresample.swr_alloc_set_opts2(
                swr, layout, Ffmpeg.avSampleFormatOf(format), outRate,
                frame.ch_layout(), formatNow, rateNow, 0, null
            )
            if (result < 0 || swr.isNull) {
                throw IOException("Не удалось создать преобразователь отсчётов: ${Ffmpeg.errorText(result)}")
            }
            swrContext = swr
            swrChannels = channelsNow
            swrSampleFormat = formatNow
            swrInputRate = rateNow
            swrOutputRate = outRate
            swrOutputFormat = format
            swrReady = false
        }
        val swr = swrContext ?: return
        if (!swrReady) {
            swresample.swr_init(swr)
            swrReady = true
        }
    }

    private fun ensureOutputScratch(frames: Int) {
        val current = outputScratch
        if (current != null && outputCapacityFrames >= frames) return
        current?.deallocate()
        val pointer = BytePointer(frames.toLong() * frameBytes)
        outputScratch = pointer
        outputCapacityFrames = frames
        outputHolder.put(0, pointer)
    }

    override fun close() {
        if (closed) return
        closed = true
        swrContext?.let { swresample.swr_free(it) }
        swrContext = null
        outputScratch?.deallocate()
        outputScratch = null
        outputHolder.deallocate()
        outputLayout?.deallocate()
        outputLayout = null
        avutil.av_frame_free(frame)
        avcodec.av_packet_free(packet)
        avcodec.avcodec_free_context(codecContext)
        release(formatContext, customIo)
        input.close()
    }
}
