package com.myplayer.app.audio

import org.bytedeco.ffmpeg.avcodec.AVCodecContext
import org.bytedeco.ffmpeg.avformat.AVFormatContext
import org.bytedeco.ffmpeg.avformat.AVIOContext
import org.bytedeco.ffmpeg.avformat.Read_packet_Pointer_BytePointer_int
import org.bytedeco.ffmpeg.avformat.Seek_Pointer_long_int
import org.bytedeco.ffmpeg.avutil.AVDictionary
import org.bytedeco.ffmpeg.global.avcodec
import org.bytedeco.ffmpeg.global.avformat
import org.bytedeco.ffmpeg.global.avutil
import org.bytedeco.ffmpeg.global.swresample
import org.bytedeco.javacpp.BytePointer
import org.bytedeco.javacpp.Pointer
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
    val integerSource: Boolean
)

/**
 * Аудиодекодер FFmpeg: читает [MediaInput] через собственный AVIOContext и отдаёт
 * interleaved-PCM в целевом формате ([PcmSampleFormat]) с частотой дискретизации источника.
 * Владеет источником: закрывает его вместе с собой.
 *
 * Не потокобезопасен: один декодер обслуживает один поток (поток декодирования деки).
 */
internal class FfmpegDecoder private constructor(
    private val input: MediaInput,
    private val formatContext: AVFormatContext,
    private val streamIndex: Int,
    private val timeBase: org.bytedeco.ffmpeg.avutil.AVRational,
    private val avioContext: AVIOContext,
    private val ioBuffer: BytePointer,
    private val readCallback: Read_packet_Pointer_BytePointer_int,
    private val seekCallback: Seek_Pointer_long_int,
    private val codecContext: AVCodecContext,
    resolvedFormat: Int
) : Closeable {
    lateinit var info: AudioStreamInfo
        private set

    /** Формат отдаваемых отсчётов. */
    val format: Int = resolvedFormat

    val sampleRate: Int get() = info.sampleRate
    val channels: Int get() = info.channels
    val frameBytes: Int get() = PcmSampleFormat.bytesPerSample(format) * channels

    private val packet = avcodec.av_packet_alloc()
    private val frame = avutil.av_frame_alloc()

    // состояние конвейера «пакет → кадр → PCM»
    private var swrContext: org.bytedeco.ffmpeg.swresample.SwrContext? = null
    private var swrReady = false
    private var swrChannels = 0
    private var swrSampleFormat = -1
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
    private var inputEnded = false
    private var closed = false

    /** Данные источника исчерпаны и декодер отдан до конца. */
    var endOfInput: Boolean = false
        private set

    companion object {
        private const val IO_BUFFER_SIZE = 64 * 1024

        /** Флаг AVFormatContext: ввод-вывод полностью обслуживается приложением (AVFMT_FLAG_CUSTOM_IO). */
        private const val AVFMT_FLAG_CUSTOM_IO = 0x0080

        /**
         * Открывает источник и подбирает декодер. [targetFormat] — формат отсчётов на выходе
         * ([PcmSampleFormat]); null — по источнику: целые отсчёты остаются целыми (S16 до 16 бит,
         * иначе S32), float-кодеки идут в F32.
         */
        fun open(input: MediaInput, targetFormat: Int? = null): FfmpegDecoder {
            Ffmpeg.ensureLoaded()
            val scratch = ByteArray(IO_BUFFER_SIZE)
            val readCallback = object : Read_packet_Pointer_BytePointer_int() {
                override fun call(opaque: Pointer?, buffer: BytePointer?, bufferSize: Int): Int {
                    val count = input.read(scratch, 0, minOf(scratch.size, bufferSize))
                    if (count <= 0) return avutil.AVERROR_EOF
                    buffer!!.put(scratch, 0, count)
                    return count
                }
            }
            val seekCallback = object : Seek_Pointer_long_int() {
                override fun call(opaque: Pointer?, offset: Long, whence: Int): Long {
                    // FFmpeg спрашивает длину источника отдельным кодом SEEK_SIZE
                    if (whence == avformat.AVSEEK_SIZE) return input.size
                    val result = input.seek(offset, whence)
                    return if (result < 0) -1 else result
                }
            }
            val ioBuffer = BytePointer(avutil.av_malloc(IO_BUFFER_SIZE.toLong()))
            if (ioBuffer.isNull) {
                input.close()
                throw IOException("Не удалось выделить буфер ввода")
            }
            val avioContext = avformat.avio_alloc_context(ioBuffer, IO_BUFFER_SIZE, 0, null, readCallback, null, seekCallback)
            val formatContext = avformat.avformat_alloc_context()
            var codecContext: AVCodecContext? = null
            var openInputAttempted = false
            var openInputSucceeded = false
            try {
                if (avioContext == null || avioContext.isNull) throw IOException("Не удалось создать AVIOContext")
                formatContext.pb(avioContext)
                formatContext.flags(formatContext.flags() or AVFMT_FLAG_CUSTOM_IO)
                openInputAttempted = true
                val openResult = avformat.avformat_open_input(formatContext, null as String?, null, null as AVDictionary?)
                if (openResult < 0) throw IOException("Не удалось открыть источник: ${Ffmpeg.errorText(openResult)}")
                openInputSucceeded = true
                val streamInfoResult = avformat.avformat_find_stream_info(formatContext, null as AVDictionary?)
                if (streamInfoResult < 0) throw IOException("Не удалось прочитать сведения о потоке: ${Ffmpeg.errorText(streamInfoResult)}")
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
                    input, formatContext, streamIndex, timeBase, avioContext, ioBuffer,
                    readCallback, seekCallback, opened, resolvedFormat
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
                    integerSource = integerSource
                )
                return decoder
            } catch (e: Throwable) {
                codecContext?.let { avcodec.avcodec_free_context(it) }
                releaseCustomIo(
                    formatContext = formatContext,
                    avioContext = avioContext,
                    ioBuffer = ioBuffer,
                    readCallback = readCallback,
                    seekCallback = seekCallback,
                    closeInput = openInputSucceeded,
                    freeFormatContext = !openInputAttempted
                )
                input.close()
                throw e
            }
        }

        /** Разбирает контекст формата и созданный приложением AVIOContext с его буфером. */
        private fun releaseCustomIo(
            formatContext: AVFormatContext,
            avioContext: AVIOContext?,
            ioBuffer: BytePointer,
            readCallback: Read_packet_Pointer_BytePointer_int,
            seekCallback: Seek_Pointer_long_int,
            closeInput: Boolean = true,
            freeFormatContext: Boolean = false
        ) {
            // При ошибке avformat_open_input сам освобождает AVFormatContext; повторный вызов
            // avformat_close_input приводит к double-free (0xC0000374 на Windows).
            if (closeInput && !formatContext.isNull) {
                avformat.avformat_close_input(formatContext)
            } else if (freeFormatContext && !formatContext.isNull) {
                avformat.avformat_free_context(formatContext)
            }
            if (avioContext != null && !avioContext.isNull) {
                // После avio_alloc_context буфером владеет AVIOContext (FFmpeg мог заменить его через
                // av_free + новый аллок). Освобождаем только актуальный avioContext.buffer(), не трогая старый ioBuffer.
                val internalBuffer = avioContext.buffer()
                if (internalBuffer != null && !internalBuffer.isNull) {
                    avutil.av_free(internalBuffer)
                }
                avformat.avio_context_free(avioContext)
            } else if (!ioBuffer.isNull) {
                avutil.av_free(ioBuffer)
            }
            readCallback.deallocate()
            seekCallback.deallocate()
        }

        /** Переводит метку времени из единиц тайм-базы потока в микросекунды. */
        private fun rescaleToUs(timestamp: Long, timeBase: org.bytedeco.ffmpeg.avutil.AVRational): Long =
            timestamp * timeBase.num().toLong() * 1_000_000L / timeBase.den().toLong()
    }

    /** Метка времени первого кадра последнего результата [decodeInto], мкс от начала трека. */
    var chunkStartUs: Long = 0L
        private set

    /** Перемотка к позиции [positionUs] (от начала трека); первые кадры могут идти чуть раньше цели. */
    fun seekTo(positionUs: Long) {
        val targetUs = info.startUs + positionUs.coerceAtLeast(0L)
        // мкс → единицы тайм-базы потока
        val timestamp = targetUs * timeBase.den() / (timeBase.num().toLong() * 1_000_000L)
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
                endOfInput = true
                return false
            }
            // иначе (обычно EAGAIN) декодеру нужен следующий пакет
            if (!feedPacket()) {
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
        val bytes = produced * frameBytes
        if (pending.size < bytes) pending = ByteArray(bytes)
        outputScratch!!.get(pending, 0, bytes)
        pendingOffset = 0
        pendingLimit = bytes
        pendingStartUs = rescaleToUs(frame.best_effort_timestamp(), timeBase) - info.startUs
        return true
    }

    /** Создаёт или перенастраивает преобразователь отсчётов под фактический формат кадра. */
    private fun ensureSwr() {
        val channelsNow = frame.ch_layout().nb_channels()
        val formatNow = frame.format()
        val rateNow = frame.sample_rate().takeIf { it > 0 } ?: info.sampleRate
        if (channelsNow != info.channels || rateNow != info.sampleRate) {
            // в заголовке были неверные сведения: верные даёт только первый кадр
            info = AudioStreamInfo(
                rateNow, channelsNow, info.durationUs, info.startUs, info.codecName, info.containerName,
                info.bitRate, info.bitsPerSample, info.integerSource
            )
        }
        if (swrContext == null || channelsNow != swrChannels || formatNow != swrSampleFormat) {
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
                swr, layout, Ffmpeg.avSampleFormatOf(format), rateNow,
                frame.ch_layout(), formatNow, rateNow, 0, null
            )
            if (result < 0 || swr.isNull) {
                throw IOException("Не удалось создать преобразователь отсчётов: ${Ffmpeg.errorText(result)}")
            }
            swrContext = swr
            swrChannels = channelsNow
            swrSampleFormat = formatNow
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
        releaseCustomIo(formatContext, avioContext, ioBuffer, readCallback, seekCallback)
        input.close()
    }
}
