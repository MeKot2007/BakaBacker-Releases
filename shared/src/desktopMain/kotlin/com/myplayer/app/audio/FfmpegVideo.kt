package com.myplayer.app.audio

import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min
import kotlin.math.roundToInt
import org.bytedeco.ffmpeg.avcodec.AVCodecContext
import org.bytedeco.ffmpeg.avformat.AVFormatContext
import org.bytedeco.ffmpeg.avutil.AVChannelLayout
import org.bytedeco.ffmpeg.avutil.AVFrame
import org.bytedeco.ffmpeg.avutil.AVRational
import org.bytedeco.ffmpeg.global.avcodec
import org.bytedeco.ffmpeg.global.avformat
import org.bytedeco.ffmpeg.global.avutil
import org.bytedeco.ffmpeg.global.swresample
import org.bytedeco.ffmpeg.global.swscale
import org.bytedeco.ffmpeg.swscale.SwsContext
import org.bytedeco.javacpp.BytePointer
import org.bytedeco.javacpp.DoublePointer
import org.bytedeco.javacpp.IntPointer
import org.bytedeco.javacpp.PointerPointer
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

/** Сведения о видеофайле после открытия. */
class VideoInfo(
    /** Размер кадра источника. */
    val sourceWidth: Int,
    val sourceHeight: Int,
    /** Размер кадра на выходе: вписан в запрошенные границы с сохранением пропорций. */
    val width: Int,
    val height: Int,
    /** Номинальная частота кадров, кадров/с (30, если файл её не сообщает). */
    val frameRate: Double,
    /** Длительность видео в мкс от начала файла. */
    val durationUs: Long,
    /** Звуковая дорожка; null — дорожки нет. */
    val audio: VideoAudio?
) {
    /** Момент, после которого показывать нечего: длиннейшее из видео и звука. */
    val endUs: Long
        get() = maxOf(durationUs, audio?.durationUs ?: 0L)
}

/** Звуковая дорожка файла целиком: interleaved PCM 16 бит. */
class VideoAudio(val sampleRate: Int, val channels: Int, val pcm: ShortArray) {
    val durationUs: Long
        get() = if (sampleRate > 0 && channels > 0) pcm.size.toLong() * 1_000_000 / (sampleRate.toLong() * channels) else 0L
}

/** Кадр видео в масштабе окна: растр и его метка времени (мкс от начала файла). */
class VideoFrame(val image: ImageBitmap, val ptsUs: Long)

/**
 * Видеофайл FFmpeg: кадры декодируются и масштабируются по одному ([nextFrame]), звуковая дорожка
 * читается целиком при открытии ([VideoInfo.audio]). Не потокобезопасен: один поток читает кадры.
 */
internal class FfmpegVideoPlayer private constructor(
    private val formatContext: AVFormatContext,
    private val codecContext: AVCodecContext,
    private val streamIndex: Int,
    private val timeBase: AVRational,
    private val startUs: Long,
    private val scaler: SwsContext,
    private val sourceHeight: Int,
    val info: VideoInfo
) : Closeable {
    private val packet = avcodec.av_packet_alloc()
    private val frame = avutil.av_frame_alloc()
    private var inputEnded = false
    private var lastPtsUs = -1L
    private var closed = false

    // масштабированные пиксели кадра (BGRA — так их читает Skia) перед выдачей копируются в снимок
    private val scaledInfo = ImageInfo(info.width, info.height, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
    private val scratch = ByteBuffer.allocateDirect(info.width * info.height * 4).order(ByteOrder.nativeOrder())
    private val scratchPointer = BytePointer(scratch)
    private val destination = PointerPointer<BytePointer>(1L).put(scratchPointer)
    private val destinationStride = IntPointer(1L).put(info.width * 4)
    private val scratchBytes = ByteArray(info.width * info.height * 4)

    // нативная память кадров не видна сборщику мусора: старые снимки закрываются явно,
    // с запасом в несколько кадров на рисование предыдущего
    private val recent = ArrayDeque<org.jetbrains.skia.Image>()

    /** Следующий кадр; null — видео закончилось (и дальше отдаётся только null). */
    fun nextFrame(): VideoFrame? {
        while (true) {
            val received = avcodec.avcodec_receive_frame(codecContext, frame)
            if (received == 0) {
                return scaleFrame() ?: continue
            }
            if (received == avutil.AVERROR_EOF || inputEnded) return null
            // иначе (обычно EAGAIN) декодеру нужен следующий пакет
            if (!feedPacket()) {
                inputEnded = true
                // пустой пакет сообщает декодеру о конце данных: он отдаёт удержанные кадры
                avcodec.avcodec_send_packet(codecContext, null as org.bytedeco.ffmpeg.avcodec.AVPacket?)
            }
        }
    }

    /** Читает следующий пакет видеопотока и передаёт его декодеру; false — пакетов больше нет. */
    private fun feedPacket(): Boolean {
        while (true) {
            if (avformat.av_read_frame(formatContext, packet) < 0) return false
            val video = packet.stream_index() == streamIndex
            if (video) avcodec.avcodec_send_packet(codecContext, packet)
            avcodec.av_packet_unref(packet)
            if (video) return true
        }
    }

    /** Масштабирует декодированный кадр в очередной буфер; null — кадр без данных. */
    private fun scaleFrame(): VideoFrame? {
        if (frame.width() <= 0 || frame.height() <= 0 || frame.data().isNull) return null
        swscale.sws_scale(scaler, frame.data(), frame.linesize(), 0, sourceHeight, destination, destinationStride)
        val timestamp = frame.best_effort_timestamp()
        val ptsUs = if (timestamp == Long.MIN_VALUE || timestamp < 0) lastPtsUs
            else avutil.av_rescale_q(timestamp, timeBase, TIME_BASE_US) - startUs
        if (ptsUs >= 0 && ptsUs <= info.durationUs) lastPtsUs = ptsUs
        scratch.duplicate().get(scratchBytes)
        val image = Image.makeRaster(scaledInfo, scratchBytes, info.width * 4) ?: return null
        recent.addLast(image)
        if (recent.size > 4) recent.removeFirst().close()
        return VideoFrame(image.toComposeImageBitmap(), ptsUs.coerceAtLeast(0))
    }

    override fun close() {
        if (closed) return
        closed = true
        avutil.av_frame_free(frame)
        avcodec.av_packet_free(packet)
        avcodec.avcodec_free_context(codecContext)
        avformat.avformat_close_input(formatContext)
        swscale.sws_freeContext(scaler)
        destination.deallocate()
        scratchPointer.deallocate()
        while (recent.isNotEmpty()) recent.removeFirst().close()
        destinationStride.deallocate()
    }

    /** Поток файла и его декодер. */
    private class Decoder(val context: AVCodecContext, val streamIndex: Int)

    companion object {
        private val TIME_BASE_US = avutil.av_make_q(1, 1_000_000)

        /** Кадров в секунду, когда файл не сообщает частоту. */
        private const val DEFAULT_FRAME_RATE = 30.0

        /** Кадров звука за одно обращение к ресемплеру сверх входных. */
        private const val RESAMPLER_HEADROOM = 8192

        /**
         * Открывает файл: звук читается целиком, кадры будут вписаны в [maxWidth]×[maxHeight].
         * [IOException] — файл не открывается или в нём нет видеопотока.
         */
        fun open(file: File, maxWidth: Int, maxHeight: Int): FfmpegVideoPlayer {
            Ffmpeg.ensureScalerLoaded()
            val audio = runCatching { readAudio(file) }
                .onFailure { Log.w(TAG, "Звуковая дорожка видео не прочитана", it) }
                .getOrNull()
            val formatContext = openInput(file)
            var codecContext: AVCodecContext? = null
            var scaler: SwsContext? = null
            try {
                val decoder = openDecoder(formatContext, avutil.AVMEDIA_TYPE_VIDEO)
                    ?: throw IOException("В файле нет видеопотока")
                codecContext = decoder.context
                val stream = formatContext.streams(decoder.streamIndex)
                val timeBase = stream.time_base()
                val startUs = if (stream.start_time() >= 0) avutil.av_rescale_q(stream.start_time(), timeBase, TIME_BASE_US) else 0L
                val sourceWidth = decoder.context.width()
                val sourceHeight = decoder.context.height()
                if (sourceWidth <= 0 || sourceHeight <= 0) throw IOException("Неизвестный размер кадра видео")
                val rate = stream.avg_frame_rate()
                val frameRate = if (rate.num() > 0 && rate.den() > 0) rate.num().toDouble() / rate.den() else DEFAULT_FRAME_RATE
                val durationUs = if (stream.duration() > 0) avutil.av_rescale_q(stream.duration(), timeBase, TIME_BASE_US)
                    else formatContext.duration().takeIf { it > 0 } ?: audio?.durationUs ?: 0L
                val scale = min(1.0, min(maxWidth.toDouble() / sourceWidth, maxHeight.toDouble() / sourceHeight))
                val width = (sourceWidth * scale).roundToInt().coerceAtLeast(2)
                val height = (sourceHeight * scale).roundToInt().coerceAtLeast(2)
                val created = swscale.sws_getContext(
                    sourceWidth, sourceHeight, decoder.context.pix_fmt(),
                    width, height, avutil.AV_PIX_FMT_BGRA, swscale.SWS_BILINEAR,
                    null, null, null as DoublePointer?
                )
                scaler = created
                if (created == null || created.isNull) throw IOException("Не удалось создать масштабирование кадров")
                return FfmpegVideoPlayer(
                    formatContext = formatContext,
                    codecContext = decoder.context,
                    streamIndex = decoder.streamIndex,
                    timeBase = timeBase,
                    startUs = startUs,
                    scaler = created,
                    sourceHeight = sourceHeight,
                    info = VideoInfo(
                        sourceWidth = sourceWidth,
                        sourceHeight = sourceHeight,
                        width = width,
                        height = height,
                        frameRate = frameRate,
                        durationUs = durationUs,
                        audio = audio
                    )
                )
            } catch (e: Throwable) {
                scaler?.let { swscale.sws_freeContext(it) }
                codecContext?.let { avcodec.avcodec_free_context(it) }
                avformat.avformat_close_input(formatContext)
                throw e
            }
        }

        private const val TAG = "FfmpegVideo"

        private fun openInput(file: File): AVFormatContext {
            val context = AVFormatContext(null)
            val opened = avformat.avformat_open_input(context, file.absolutePath, null, null as org.bytedeco.ffmpeg.avutil.AVDictionary?)
            if (opened < 0) throw IOException("Не удалось открыть видео ${file.name}: ${Ffmpeg.errorText(opened)}")
            try {
                val found = avformat.avformat_find_stream_info(context, null as org.bytedeco.ffmpeg.avutil.AVDictionary?)
                if (found < 0) throw IOException("Не удалось прочитать сведения о потоках: ${Ffmpeg.errorText(found)}")
            } catch (e: Throwable) {
                avformat.avformat_close_input(context)
                throw e
            }
            return context
        }

        /** null — потока такого типа в файле нет. */
        private fun openDecoder(formatContext: AVFormatContext, mediaType: Int): Decoder? {
            val index = avformat.av_find_best_stream(
                formatContext, mediaType, -1, -1, null as org.bytedeco.ffmpeg.avcodec.AVCodec?, 0
            )
            if (index < 0) return null
            val parameters = formatContext.streams(index).codecpar()
            val codecName = avcodec.avcodec_get_name(parameters.codec_id())?.string ?: parameters.codec_id().toString()
            val codec = avcodec.avcodec_find_decoder(parameters.codec_id())
                ?: throw IOException("Для кодека $codecName нет декодера")
            val opened = avcodec.avcodec_alloc_context3(codec)
            val copied = avcodec.avcodec_parameters_to_context(opened, parameters)
            val started = avcodec.avcodec_open2(opened, codec, null as org.bytedeco.ffmpeg.avutil.AVDictionary?)
            if (copied < 0 || started < 0) {
                avcodec.avcodec_free_context(opened)
                throw IOException("Не удалось запустить декодер $codecName: ${Ffmpeg.errorText(minOf(copied, started))}")
            }
            return Decoder(opened, index)
        }

        /** Звуковая дорожка файла целиком (стерео, если каналов больше двух); null — дорожки нет. */
        private fun readAudio(file: File): VideoAudio? {
            val formatContext = openInput(file)
            val packet = avcodec.av_packet_alloc()
            val frame = avutil.av_frame_alloc()
            try {
                val decoder = openDecoder(formatContext, avutil.AVMEDIA_TYPE_AUDIO) ?: return null
                try {
                    val sampleRate = decoder.context.sample_rate().takeIf { it > 0 }
                        ?: throw IOException("Неизвестна частота дискретизации звуковой дорожки")
                    val sourceChannels = decoder.context.ch_layout().nb_channels().takeIf { it > 0 } ?: 2
                    val channels = if (sourceChannels <= 2) sourceChannels else 2
                    val resampler = PcmResampler(sampleRate, channels)
                    try {
                        val collected = ArrayList<ShortArray>()
                        var ended = false
                        while (true) {
                            val received = avcodec.avcodec_receive_frame(decoder.context, frame)
                            if (received == 0) {
                                resampler.convert(frame)?.let { collected.add(it) }
                                continue
                            }
                            if (received == avutil.AVERROR_EOF || ended) break
                            var fed = false
                            while (avformat.av_read_frame(formatContext, packet) >= 0) {
                                val audio = packet.stream_index() == decoder.streamIndex
                                if (audio) avcodec.avcodec_send_packet(decoder.context, packet)
                                avcodec.av_packet_unref(packet)
                                if (audio) {
                                    fed = true
                                    break
                                }
                            }
                            if (!fed) {
                                ended = true
                                avcodec.avcodec_send_packet(decoder.context, null as org.bytedeco.ffmpeg.avcodec.AVPacket?)
                            }
                        }
                        while (true) {
                            val tail = resampler.flush() ?: break
                            collected.add(tail)
                        }
                        val total = collected.sumOf { it.size }
                        val pcm = ShortArray(total)
                        var offset = 0
                        for (part in collected) {
                            part.copyInto(pcm, offset)
                            offset += part.size
                        }
                        return VideoAudio(sampleRate, channels, pcm)
                    } finally {
                        resampler.close()
                    }
                } finally {
                    avcodec.avcodec_free_context(decoder.context)
                }
            } finally {
                avutil.av_frame_free(frame)
                avcodec.av_packet_free(packet)
                avformat.avformat_close_input(formatContext)
            }
        }

        /** Кадры звука → interleaved PCM 16 бит с заданной частотой и числом каналов. */
        private class PcmResampler(private val sampleRate: Int, private val channels: Int) : Closeable {
            private var context: org.bytedeco.ffmpeg.swresample.SwrContext? = null
            private var outputLayout: AVChannelLayout? = null
            private val outputHolder = PointerPointer<BytePointer>(1L)
            private var scratch: BytePointer? = null
            private var scratchSamples = 0

            /** Превращает кадр; null — на выходе пока нет отсчётов. */
            fun convert(frame: AVFrame): ShortArray? {
                val samples = frame.nb_samples()
                if (samples <= 0) return null
                return convertTo(frame, samples)
            }

            /** Отдаёт удержанные ресемплером отсчёты; null — ничего не осталось. */
            fun flush(): ShortArray? = convertTo(null, 0)

            private fun convertTo(frame: AVFrame?, inputSamples: Int): ShortArray? {
                val swr = frame?.let { ensureContext(it) } ?: context ?: return null
                val capacity = inputSamples + RESAMPLER_HEADROOM
                val current = scratch
                if (current == null || scratchSamples < capacity) {
                    current?.deallocate()
                    val created = BytePointer((capacity * channels * 2).toLong())
                    scratch = created
                    scratchSamples = capacity
                    // ресемплер пишет туда, куда показывает первый элемент массива указателей
                    outputHolder.put(0, created)
                }
                val pointer = scratch!!
                val produced = swresample.swr_convert(
                    swr, outputHolder, capacity, frame?.extended_data(), inputSamples
                )
                if (produced <= 0) return null
                // 16-битные отсчёты в порядке байтов хоста (little-endian на x86 и ARM)
                val samples = produced * channels
                val bytes = ByteArray(samples * 2)
                pointer.get(bytes, 0, bytes.size)
                val pcm = ShortArray(samples)
                for (i in 0 until samples) {
                    pcm[i] = ((bytes[2 * i].toInt() and 0xFF) or (bytes[2 * i + 1].toInt() shl 8)).toShort()
                }
                return pcm
            }

            private fun ensureContext(frame: AVFrame): org.bytedeco.ffmpeg.swresample.SwrContext {
                context?.let { return it }
                val layout = AVChannelLayout()
                // у выхода движка два канала: дорожки с большим числом каналов сводятся в стерео
                avutil.av_channel_layout_default(layout, channels)
                outputLayout = layout
                val created = org.bytedeco.ffmpeg.swresample.SwrContext(null)
                val result = swresample.swr_alloc_set_opts2(
                    created, layout, Ffmpeg.AV_SAMPLE_FMT_S16, sampleRate,
                    frame.ch_layout(), frame.format(), frame.sample_rate(), 0, null
                )
                if (result < 0 || created.isNull) {
                    created.deallocate()
                    throw IOException("Не удалось создать преобразователь отсчётов: ${Ffmpeg.errorText(result)}")
                }
                swresample.swr_init(created)
                context = created
                return created
            }

            override fun close() {
                context?.let { swresample.swr_free(it) }
                context = null
                outputLayout?.deallocate()
                outputLayout = null
                scratch?.deallocate()
                scratch = null
                outputHolder.deallocate()
            }
        }
    }
}
