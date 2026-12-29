package com.myplayer.app.audio

import org.bytedeco.ffmpeg.avutil.AVDictionary
import org.bytedeco.ffmpeg.avutil.AVDictionaryEntry
import org.bytedeco.ffmpeg.global.avcodec
import org.bytedeco.ffmpeg.global.avformat
import org.bytedeco.ffmpeg.global.avutil
import java.io.IOException

/** Сведения об аудиофайле, прочитанные без запуска декодера. */
class MediaFileInfo(
    /** Длительность в мкс либо 0, если она неизвестна. */
    val durationUs: Long,
    /** Битрейт, бит/с; 0, если неизвестен. */
    val bitRate: Long,
    val sampleRate: Int,
    val channels: Int,
    /** Имя кодека FFmpeg: «flac», «mp3float», «aac», «opus», … */
    val codecName: String,
    /** Имя контейнера: «mp3», «flac», «ogg», «wav», «mov,mp4,m4a,3gp,3g2,mj2», … */
    val containerName: String,
    /** Битность отсчётов (PCM и lossless-кодеков); 0 для lossy-кодеков. */
    val bitsPerSample: Int,
    /** В файле есть встроенная обложка ([FfmpegProbe.readPicture]). */
    val hasPicture: Boolean,
    /** Теги контейнера (title, artist, album, album_artist, genre, date, track, …) в нижнем регистре. */
    val tags: Map<String, String>
) {
    /** Тег с ключевыми буквами, как он записан в файле (FFmpeg отдаёт ключи в нижнем регистре). */
    fun tag(vararg keys: String): String? {
        for (key in keys) tags[key]?.takeIf { it.isNotBlank() }?.let { return it.trim() }
        return null
    }
}

/**
 * Чтение сведений об аудиофайле через libavformat: длительность, битрейт, теги и встроенная
 * обложка — без декодера, с частичным чтением файла. Так библиотека Desktop сканирует папки.
 */
internal object FfmpegProbe {
    /** Предел пакетов при поиске обложки: она идёт первой в своём потоке. */
    private const val PICTURE_PACKET_LIMIT = 4096

    /** Читает сведения об источнике; IOException, если файл не открывается или в нём нет звука. */
    fun read(input: MediaInput): MediaFileInfo {
        val handle = FfmpegDecoder.openFormat(input)
        try {
            val context = handle.formatContext
            val streamIndex = avformat.av_find_best_stream(
                context, avutil.AVMEDIA_TYPE_AUDIO, -1, -1, null as org.bytedeco.ffmpeg.avcodec.AVCodec?, 0
            )
            if (streamIndex < 0) throw IOException("В источнике нет звуковой дорожки")
            val stream = context.streams(streamIndex)
            val parameters = stream.codecpar()
            return MediaFileInfo(
                durationUs = if (stream.duration() > 0) {
                    stream.duration() * stream.time_base().num().toLong() * 1_000_000L / stream.time_base().den().toLong()
                } else {
                    context.duration().takeIf { it > 0 } ?: 0L
                },
                bitRate = parameters.bit_rate().takeIf { it > 0 } ?: context.bit_rate().takeIf { it > 0 } ?: 0L,
                sampleRate = parameters.sample_rate().takeIf { it > 0 } ?: 0,
                channels = parameters.ch_layout().nb_channels().takeIf { it > 0 } ?: 0,
                codecName = avcodec.avcodec_get_name(parameters.codec_id())?.string ?: parameters.codec_id().toString(),
                containerName = context.iformat()?.let { Ffmpeg.stringOf(it.name()) } ?: "",
                bitsPerSample = parameters.bits_per_raw_sample().takeIf { it > 0 }
                    ?: parameters.bits_per_coded_sample().takeIf { it > 0 } ?: 0,
                hasPicture = pictureStream(context) >= 0,
                tags = readTags(context.metadata(), stream.metadata())
            )
        } finally {
            handle.close()
        }
    }

    /** Байты встроенной обложки (JPEG, PNG…); null, если обложки нет или файл не открывается. */
    fun readPicture(input: MediaInput): ByteArray? {
        val handle = try {
            FfmpegDecoder.openFormat(input)
        } catch (e: IOException) {
            return null
        }
        val packet = avcodec.av_packet_alloc()
        try {
            val picture = pictureStream(handle.formatContext)
            if (picture < 0 || packet == null || packet.isNull) return null
            var polls = 0
            while (polls++ < PICTURE_PACKET_LIMIT) {
                avcodec.av_packet_unref(packet)
                if (avformat.av_read_frame(handle.formatContext, packet) < 0) return null
                if (packet.stream_index() != picture) continue
                val size = packet.size()
                val data = packet.data()
                if (size <= 0 || data == null || data.isNull) return null
                return ByteArray(size).also { data.get(it) }
            }
            return null
        } finally {
            packet?.let { if (!it.isNull) { avcodec.av_packet_unref(it); avcodec.av_packet_free(it) } }
            handle.close()
        }
    }

    /** Номер потока с встроенной обложкой (ATTACHED_PIC) либо -1. */
    private fun pictureStream(context: org.bytedeco.ffmpeg.avformat.AVFormatContext): Int {
        for (i in 0 until context.nb_streams()) {
            val stream = context.streams(i)
            if (stream != null && stream.disposition() and avformat.AV_DISPOSITION_ATTACHED_PIC != 0) return i
        }
        return -1
    }

    /** Теги контейнера, дополненные тегами потока; ключи — в нижнем регистре. */
    private fun readTags(container: AVDictionary?, stream: AVDictionary?): Map<String, String> {
        val tags = LinkedHashMap<String, String>()
        collectTags(container, tags)
        collectTags(stream, tags)
        return tags
    }

    private fun collectTags(dictionary: AVDictionary?, into: MutableMap<String, String>) {
        if (dictionary == null || dictionary.isNull) return
        var previous: AVDictionaryEntry? = null
        while (true) {
            val entry = avutil.av_dict_get(dictionary, "", previous, avutil.AV_DICT_IGNORE_SUFFIX)
            if (entry == null || entry.isNull) break
            val key = Ffmpeg.stringOf(entry.key())?.lowercase()
            val value = Ffmpeg.stringOf(entry.value())
            if (!key.isNullOrBlank() && !value.isNullOrBlank() && key !in into) into[key] = value
            previous = entry
        }
    }
}
