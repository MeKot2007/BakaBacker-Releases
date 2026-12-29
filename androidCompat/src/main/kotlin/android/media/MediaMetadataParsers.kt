package android.media

import com.myplayer.app.compat.audio.WavParser

/**
 * Результат разбора аудиофайла: mime, длительность, параметры потока, теги и обложка.
 * Значения 0/-1 означают «неизвестно».
 *
 * [mime] — mime медиа (для METADATA_KEY_MIMETYPE), [codecMime] — mime в стиле
 * MediaExtractor (например, audio/raw, audio/vorbis, audio/mp4a-latm).
 */
internal class AudioFileMeta(
    val mime: String,
    val codecMime: String,
    val durationMs: Long,
    val sampleRate: Int,
    val channels: Int,
    val bitrateBps: Int,
    val bitsPerSample: Int,
    val tags: Map<Int, String>,
    val picture: ByteArray?
)

/**
 * Внутренние парсеры аудиоконтейнеров для MediaMetadataRetriever и MediaExtractor:
 * WAV (RIFF + INFO), MP3 (ID3v1/v2 + Xing), FLAC (STREAMINFO + VORBIS_COMMENT + PICTURE),
 * OGG (Vorbis/Opus + гранула последней страницы), MP4/M4A (mvhd/mdhd + ilst).
 * Видеоконтейнеры и «сырые» битстримы (AAC/ADTS и т.п.) не разбираются.
 */
internal object MediaInfoParser {

    fun parse(data: ByteArray, hint: String?): AudioFileMeta? {
        if (data.size < 12) return null
        return runCatching {
            when {
                matches(data, 0, "RIFF") && matches(data, 8, "WAVE") -> parseWav(data)
                matches(data, 0, "OggS") -> parseOgg(data)
                matches(data, 0, "fLaC") -> parseFlac(data)
                matches(data, 4, "ftyp") -> parseMp4(data)
                matches(data, 0, "ID3") -> parseMp3(data)
                isMpegFrameSync(data, 0) -> parseMp3(data)
                else -> {
                    // Последняя попытка: по расширению подсказки
                    when (hint?.substringAfterLast('.', "")?.lowercase()) {
                        "wav", "wave" -> parseWav(data)
                        else -> null
                    }
                }
            }
        }.getOrNull()
    }

    // ---------------------------------------------------------------- WAV

    private fun parseWav(data: ByteArray): AudioFileMeta {
        val info = WavParser.parse(data)
            ?: throw IllegalArgumentException("Повреждённый WAV")
        val tags = HashMap<Int, String>()
        var year: String? = null
        for ((chunkId, value) in info.tags) {
            when (WavParser.INFO_KEY_ALIASES[chunkId]) {
                "title" -> tags[MediaMetadataRetriever.METADATA_KEY_TITLE] = value
                "artist" -> tags[MediaMetadataRetriever.METADATA_KEY_ARTIST] = value
                "album" -> tags[MediaMetadataRetriever.METADATA_KEY_ALBUM] = value
                "date" -> {
                    tags[MediaMetadataRetriever.METADATA_KEY_DATE] = value
                    year = Regex("\\b(19|20)\\d{2}\\b").find(value)?.value
                }
                "genre" -> tags[MediaMetadataRetriever.METADATA_KEY_GENRE] = value
                "track" -> tags[MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER] = value.takeWhile { it.isDigit() }
            }
        }
        year?.let { tags[MediaMetadataRetriever.METADATA_KEY_YEAR] = it }
        val bitrate = if (info.durationMs > 0) (info.dataLength * 8L * 1000L / info.durationMs).toInt() else 0
        return AudioFileMeta(
            mime = "audio/x-wav",
            codecMime = "audio/raw",
            durationMs = info.durationMs,
            sampleRate = info.sampleRate,
            channels = info.channels,
            bitrateBps = bitrate,
            bitsPerSample = info.bitsPerSample,
            tags = tags,
            picture = null
        )
    }

    // ---------------------------------------------------------------- MP3

    /** Таблица жанров ID3v1 (0..79 стандарт + Winamp-расширения), как в STANDARD_GENRES Android. */
    private val ID3_GENRES = arrayOf(
        "Blues", "Classic Rock", "Country", "Dance", "Disco", "Funk", "Grunge", "Hip-Hop", "Jazz", "Metal",
        "New Age", "Oldies", "Other", "Pop", "R&B", "Rap", "Reggae", "Rock", "Techno", "Industrial",
        "Alternative", "Ska", "Death Metal", "Pranks", "Soundtrack", "Euro-Techno", "Ambient", "Trip-Hop", "Vocal", "Jazz+Funk",
        "Fusion", "Trance", "Classical", "Instrumental", "Acid", "House", "Game", "Sound Clip", "Gospel", "Noise",
        "Alt Rock", "Bass", "Soul", "Punk", "Space", "Meditative", "Instrumental Pop", "Instrumental Rock", "Ethnic", "Gothic",
        "Darkwave", "Techno-Industrial", "Electronic", "Pop-Folk", "Eurodance", "Dream", "Southern Rock", "Comedy", "Cult", "Gangsta",
        "Top 40", "Christian Rap", "Pop/Funk", "Jungle", "Native US", "Cabaret", "New Wave", "Psychedelic", "Rave", "Showtunes",
        "Trailer", "Lo-Fi", "Tribal", "Acid Punk", "Acid Jazz", "Polka", "Retro", "Musical", "Rock & Roll", "Hard Rock",
        "Folk", "Folk-Rock", "National Folk", "Swing", "Fast Fusion", "Bebob", "Latin", "Revival", "Celtic", "Bluegrass",
        "Avantgarde", "Gothic Rock", "Progressive Rock", "Psychedelic Rock", "Symphonic Rock", "Slow Rock", "Big Band", "Chorus", "Easy Listening", "Acoustic",
        "Humour", "Speech", "Chanson", "Opera", "Chamber Music", "Sonata", "Symphony", "Booty Bass", "Primus", "Porn Groove",
        "Satire", "Slow Jam", "Club", "Tango", "Samba", "Folklore", "Ballad", "Power Ballad", "Rhythmic Soul", "Freestyle",
        "Duet", "Punk Rock", "Drum Solo", "A Cappella", "Euro-House", "Dance Hall"
    )

    private fun genreName(index: Int): String? =
        ID3_GENRES.getOrNull(index)?.takeIf { index in 0..147 }

    private fun parseMp3(data: ByteArray): AudioFileMeta {
        val tags = HashMap<Int, String>()
        var picture: ByteArray? = null
        var audioStart = 0

        if (matches(data, 0, "ID3")) {
            val version = data[3].toInt() and 0xFF
            // v2.4 — synchsafe-размер тега; v2.3 и раньше — обычный big-endian
            val tagSize = (if (version >= 4) synchsafe32(data, 6) else u32be(data, 6)).toLong()
            val tagEnd = minOf((10 + tagSize), data.size.toLong()).toInt()
            parseId3v2Frames(data, 10, tagEnd, version, tags) { picture = it }
            audioStart = tagEnd
        } else if (data.size >= 128 && matches(data, data.size - 128, "TAG")) {
            parseId3v1(data, data.size - 128, tags)
            audioStart = 0
        }

        // Первый аудиокадр: ищем синхрогруппу после тега
        var frameOffset = -1
        val searchLimit = minOf(data.size - 4, audioStart + 8192)
        var p = audioStart
        while (p < searchLimit) {
            if (isMpegFrameSync(data, p)) {
                frameOffset = p
                break
            }
            p++
        }
        if (frameOffset < 0 && audioStart == 0 && tags.isEmpty() && picture == null) {
            throw IllegalArgumentException("Это не MP3: MPEG-кадр не найден")
        }

        var sampleRate = 0
        var channels = 0
        var bitrate = 0
        var durationMs = -1L
        if (frameOffset >= 0) {
            val header = readMpegHeader(data, frameOffset)
            if (header != null) {
                sampleRate = header.sampleRate
                channels = header.channels
                bitrate = header.bitrateBps
                // Xing/Info: кадры записаны точно, иначе — оценка по битрейту
                val frames = readXingFrames(data, frameOffset, header)
                if (frames != null && frames > 0) {
                    durationMs = frames * header.samplesPerFrame * 1000L / sampleRate
                } else if (bitrate > 0) {
                    val audioBytes = (data.size - frameOffset).toLong()
                    durationMs = audioBytes * 8000L / bitrate
                }
            }
        }
        if (durationMs < 0 && bitrate > 0) {
            durationMs = (data.size - audioStart).toLong() * 8000L / bitrate
        }
        if (durationMs > 0 && bitrate <= 0) {
            bitrate = ((data.size - audioStart) * 8L * 1000L / durationMs).toInt()
        }

        return AudioFileMeta(
            mime = "audio/mpeg",
            codecMime = "audio/mpeg",
            durationMs = durationMs,
            sampleRate = sampleRate,
            channels = channels,
            bitrateBps = bitrate,
            bitsPerSample = 0,
            tags = tags,
            picture = picture
        )
    }

    private class MpegHeader(
        val sampleRate: Int,
        val channels: Int,
        val bitrateBps: Int,
        val samplesPerFrame: Int,
        val sideInfoBytes: Int,
        val versionMpeg1: Boolean
    )

    private fun readMpegHeader(data: ByteArray, pos: Int): MpegHeader? {
        if (pos + 4 > data.size) return null
        val b0 = data[pos].toInt() and 0xFF
        val b1 = data[pos + 1].toInt() and 0xFF
        val b2 = data[pos + 2].toInt() and 0xFF
        val b3 = data[pos + 3].toInt() and 0xFF
        if (b0 != 0xFF || (b1 and 0xE0) != 0xE0) return null
        val versionBits = (b1 shr 3) and 3   // 0=2.5, 1=reserved, 2=2, 3=1
        val layerBits = (b1 shr 1) and 3     // 0=reserved, 1=L3, 2=L2, 3=L1
        if (versionBits == 1 || layerBits == 0) return null
        val isMpeg1 = versionBits == 3
        val isLayer3 = layerBits == 1

        val bitrateIndex = (b2 shr 4) and 0xF
        val sampleRateIndex = (b2 shr 2) and 3
        val padded = (b2 shr 1) and 1
        val channelMode = (b3 shr 6) and 3   // 3 = mono
        if (bitrateIndex == 0 || bitrateIndex == 0xF || sampleRateIndex == 3) return null

        val kbpsTable: IntArray = when {
            isLayer3 && isMpeg1 -> intArrayOf(32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448)
            isLayer3 -> intArrayOf(8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
            layerBits == 3 -> intArrayOf(32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448) // L1
            else -> intArrayOf(16, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320) // L2/L3 прочее
        }
        val sampleRateTable: IntArray = when (versionBits) {
            3 -> intArrayOf(44100, 48000, 32000)
            2 -> intArrayOf(22050, 24000, 16000)
            else -> intArrayOf(11025, 12000, 8000)
        }
        val bitrate = kbpsTable[bitrateIndex - 1] * 1000
        val sampleRate = sampleRateTable[sampleRateIndex]
        val samplesPerFrame = when {
            layerBits == 3 -> 384 // Layer I
            isMpeg1 -> 1152
            else -> 576
        }
        val sideInfo = when {
            !isLayer3 -> 0
            isMpeg1 -> if (channelMode == 3) 17 else 32
            else -> if (channelMode == 3) 9 else 17
        }
        // Длина кадра — нужна только для валидации Xing-смещения; padding учитывается при оценке
        val frameLength = when {
            layerBits == 3 -> (12 * bitrate / sampleRate + padded) * 4
            isMpeg1 -> 144 * bitrate / sampleRate + padded
            else -> 72 * bitrate / sampleRate + padded
        }
        if (frameLength <= 0) return null
        return MpegHeader(sampleRate, if (channelMode == 3) 1 else 2, bitrate, samplesPerFrame, sideInfo, isMpeg1)
    }

    /** Число кадров из Xing/Info-заголовка первого кадра VBR (null — заголовка нет). */
    private fun readXingFrames(data: ByteArray, frameOffset: Int, header: MpegHeader): Int? {
        val off = frameOffset + 4 + header.sideInfoBytes
        if (off + 8 > data.size) return null
        if (!matches(data, off, "Xing") && !matches(data, off, "Info")) return null
        val flags = u32be(data, off + 4)
        if (flags and 1 == 0) return null
        val frames = u32be(data, off + 8)
        return if (frames > 0) frames else null
    }

    private fun parseId3v1(data: ByteArray, pos: Int, tags: HashMap<Int, String>) {
        fun text(from: Int, count: Int): String? {
            val end = pos + from + count
            val bytes = data.copyOfRange(pos + from, end)
            val len = bytes.indexOfFirst { it == 0.toByte() }.let { if (it < 0) bytes.size else it }
            if (len == 0) return null
            val s = String(bytes, 0, len, Charsets.ISO_8859_1).trim()
            return s.takeIf { it.isNotEmpty() }
        }
        text(3, 30)?.let { tags[MediaMetadataRetriever.METADATA_KEY_TITLE] = it }
        text(33, 30)?.let { tags[MediaMetadataRetriever.METADATA_KEY_ARTIST] = it }
        text(63, 30)?.let { tags[MediaMetadataRetriever.METADATA_KEY_ALBUM] = it }
        text(93, 4)?.let { tags[MediaMetadataRetriever.METADATA_KEY_YEAR] = it }
        val genreByte = data[pos + 127].toInt() and 0xFF
        genreName(genreByte)?.let { tags[MediaMetadataRetriever.METADATA_KEY_GENRE] = it }
    }

    private fun parseId3v2Frames(data: ByteArray, start: Int, end: Int, version: Int, tags: HashMap<Int, String>, onPicture: (ByteArray?) -> Unit) {
        // ID3v2.2 (6-байтовые заголовки кадров) не разбираем: только v2.3/v2.4
        if (version < 3) return
        var pos = start
        val frameIdLength = 4
        while (pos + frameIdLength + 4 <= end) {
            val id = String(data, pos, frameIdLength, Charsets.ISO_8859_1)
            if (id[0] == '\u0000') break
            val size: Int = if (version >= 4) synchsafe32(data, pos + 4) else u32be(data, pos + 4)
            val bodyStart = pos + frameIdLength + 6
            val bodyEnd = minOf(end, bodyStart + size)
            if (size <= 0 || bodyEnd <= bodyStart) break
            when {
                id == "APIC" || id == "PIC" -> {
                    onPicture(parseApic(data, bodyStart, bodyEnd, id == "PIC"))
                }
                id.startsWith("T") -> {
                    val key = when (id) {
                        "TIT2", "TT2" -> MediaMetadataRetriever.METADATA_KEY_TITLE
                        "TPE1", "TP1" -> MediaMetadataRetriever.METADATA_KEY_ARTIST
                        "TALB", "TAL" -> MediaMetadataRetriever.METADATA_KEY_ALBUM
                        "TPE2", "TP2" -> MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST
                        "TCOM", "TCM" -> MediaMetadataRetriever.METADATA_KEY_COMPOSER
                        "TCON", "TCO" -> MediaMetadataRetriever.METADATA_KEY_GENRE
                        "TYER", "TYE" -> MediaMetadataRetriever.METADATA_KEY_YEAR
                        "TDRC" -> MediaMetadataRetriever.METADATA_KEY_DATE
                        "TDAT" -> MediaMetadataRetriever.METADATA_KEY_DATE
                        "TRCK", "TRK" -> MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER
                        "TPOS", "TPA" -> MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER
                        "TIT1" -> MediaMetadataRetriever.METADATA_KEY_GENRE
                        else -> null
                    }
                    if (key != null) {
                        val value = decodeId3Text(data, bodyStart, bodyEnd)
                        if (value.isNotEmpty()) {
                            val resolved = if (key == MediaMetadataRetriever.METADATA_KEY_GENRE) normalizeGenreTag(value) else value
                            tags[key] = resolved
                            if (key == MediaMetadataRetriever.METADATA_KEY_DATE) {
                                Regex("\\b(19|20)\\d{2}\\b").find(value)?.value?.let { y -> tags[MediaMetadataRetriever.METADATA_KEY_YEAR] = y }
                            }
                        }
                    }
                }
            }
            pos = bodyEnd
        }
    }

    /** «(17)Rock» / «17» / «Rock» → имя жанра по таблице ID3v1 для числовых форм. */
    private fun normalizeGenreTag(raw: String): String {
        val numeric = raw.trim().removeSurrounding("(", ")").trim().takeWhile { it.isDigit() }
        if (numeric.isEmpty()) return raw
        val index = numeric.toIntOrNull() ?: return raw
        return genreName(index) ?: raw
    }

    private fun decodeId3Text(data: ByteArray, start: Int, end: Int): String {
        if (start >= end) return ""
        val encoding = data[start].toInt() and 0xFF
        val body = data.copyOfRange(start + 1, end)
        val str = when (encoding) {
            0 -> String(body, Charsets.ISO_8859_1)
            1 -> decodeUtf16(body, withBom = true)
            2 -> decodeUtf16(body, withBom = false)
            3 -> String(body, Charsets.UTF_8)
            else -> String(body, Charsets.ISO_8859_1)
        }
        return str.substringBefore('\u0000').trim()
    }

    private fun decodeUtf16(bytes: ByteArray, withBom: Boolean): String {
        var from = 0
        var bigEndian = true
        if (withBom && bytes.size >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0xFE && b1 == 0xFF) bigEndian = true
            else if (b0 == 0xFF && b1 == 0xFE) bigEndian = false
            from = 2
        }
        val chars = CharArray((bytes.size - from) / 2)
        var i = from
        var c = 0
        while (i + 1 < bytes.size && c < chars.size) {
            val hi = bytes[i].toInt() and 0xFF
            val lo = bytes[i + 1].toInt() and 0xFF
            chars[c++] = if (bigEndian) ((hi shl 8) or lo).toChar() else ((lo shl 8) or hi).toChar()
            i += 2
        }
        return String(chars)
    }

    /** APIC/PIC: encoding, mime, тип, описание, данные картинки. */
    private fun parseApic(data: ByteArray, start: Int, end: Int, v22: Boolean): ByteArray? {
        var pos = start
        if (pos >= end) return null
        val encoding = data[pos].toInt() and 0xFF
        pos++
        if (v22) {
            // PIC: 3-символьный формат вместо строки mime
            if (pos + 3 > end) return null
            pos += 3
        } else {
            while (pos < end && data[pos] != 0.toByte()) pos++
            pos++ // нулевой байт mime
        }
        if (pos >= end) return null
        pos++ // тип картинки
        // описание в кодировке текста; UTF-16 завершается двойным нулём
        if (encoding == 1 || encoding == 2) {
            while (pos + 1 < end && !(data[pos] == 0.toByte() && data[pos + 1] == 0.toByte())) pos += 2
            pos += 2
        } else {
            while (pos < end && data[pos] != 0.toByte()) pos++
            pos++
        }
        if (pos >= end) return null
        val size = end - pos
        if (size < 32) return null // слишком маленькая, чтобы быть картинкой
        return data.copyOfRange(pos, end)
    }

    // ---------------------------------------------------------------- FLAC

    private fun parseFlac(data: ByteArray): AudioFileMeta {
        val tags = HashMap<Int, String>()
        var picture: ByteArray? = null
        var sampleRate = 0
        var channels = 0
        var bitsPerSample = 0
        var totalSamples = -1L
        var bitrate = 0

        var pos = 4
        while (pos + 4 <= data.size) {
            val header = data[pos].toInt() and 0xFF
            val isLast = header and 0x80 != 0
            val type = header and 0x7F
            val size = (data[pos + 1].toInt() and 0xFF shl 16) or (data[pos + 2].toInt() and 0xFF shl 8) or (data[pos + 3].toInt() and 0xFF)
            val body = pos + 4
            val bodyEnd = minOf(data.size, body + size)
            when (type) {
                0 -> if (bodyEnd - body >= 18) {
                    // STREAMINFO: 8 байт с offset 10: sr(20) ch(3) bps(5) total(36)
                    val v0 = u32be(data, body + 10).toLong() and 0xFFFFFFFFL
                    val v1 = u32be(data, body + 14).toLong() and 0xFFFFFFFFL
                    val combined = (v0 shl 32) or v1
                    sampleRate = ((combined shr 44) and 0xFFFFFL).toInt()
                    channels = (((combined shr 41) and 7L).toInt()) + 1
                    bitsPerSample = (((combined shr 36) and 31L).toInt()) + 1
                    totalSamples = combined and 0xFFFFFFFFFL
                }
                4 -> parseVorbisComments(data, body, bodyEnd, true, tags)
                6 -> picture = parseFlacPicture(data, body, bodyEnd)
            }
            if (isLast) break
            pos = bodyEnd
        }
        if (sampleRate <= 0) throw IllegalArgumentException("Повреждённый FLAC: нет STREAMINFO")
        val durationMs = if (totalSamples > 0) totalSamples * 1000L / sampleRate else -1L
        if (durationMs > 0) bitrate = (data.size * 8L * 1000L / durationMs).toInt()
        return AudioFileMeta("audio/flac", "audio/flac", durationMs, sampleRate, channels, bitrate, bitsPerSample, tags, picture)
    }

    private fun parseFlacPicture(data: ByteArray, start: Int, end: Int): ByteArray? {
        var pos = start
        if (pos + 32 > end) return null
        val mimeLen = u32be(data, pos + 4)
        pos += 8 + mimeLen
        if (pos + 4 > end) return null
        val descLen = u32be(data, pos)
        pos += 4 + descLen
        // w(4) h(4) depth(4) colors(4) dataLen(4)
        pos += 16
        if (pos + 4 > end) return null
        val dataLen = u32be(data, pos)
        pos += 4
        if (pos + dataLen > end || dataLen < 32) return null
        return data.copyOfRange(pos, pos + dataLen)
    }

    // ---------------------------------------------------------------- OGG

    private fun parseOgg(data: ByteArray): AudioFileMeta {
        val tags = HashMap<Int, String>()
        var sampleRate = 0
        var channels = 0
        var nominalBitrate = 0
        var preskipSamples = 0L
        var isOpus = false
        var picture: ByteArray? = null

        // Первые страницы: идентификационный заголовок и комментарии
        var pagePos = 0
        var pagesRead = 0
        while (pagePos + 27 <= data.size && pagesRead < 4) {
            if (!matches(data, pagePos, "OggS")) break
            val segCount = data[pagePos + 26].toInt() and 0xFF
            val tableStart = pagePos + 27
            if (tableStart + segCount > data.size) break
            var packetSize = 0
            for (i in 0 until segCount) packetSize += (data[tableStart + i].toInt() and 0xFF)
            val payloadStart = tableStart + segCount
            val payloadEnd = minOf(data.size, payloadStart + packetSize)
            val packet = data.copyOfRange(payloadStart, payloadEnd)
            when {
                pagesRead == 0 && startsWith(packet, "OpusHead") -> {
                    isOpus = true
                    if (packet.size >= 11) {
                        channels = packet[9].toInt() and 0xFF
                        preskipSamples = ((packet[10].toInt() and 0xFF) or ((packet[11].toInt() and 0xFF) shl 8)).toLong()
                        sampleRate = 48000 // выходная частота Opus всегда 48 кГц
                    }
                }
                pagesRead == 0 && startsWith(packet, "\u0001vorbis") -> {
                    if (packet.size >= 16) {
                        channels = packet[11].toInt() and 0xFF
                        sampleRate = u32le(packet, 12)
                        nominalBitrate = u32le(packet, 20)
                    }
                }
                (isOpus && startsWith(packet, "OpusTags")) || (!isOpus && startsWith(packet, "\u0003vorbis")) -> {
                    val commentStart = if (isOpus) 8 else 7
                    parseVorbisComments(packet, commentStart, packet.size, false, tags)
                }
            }
            pagesRead++
            if (payloadEnd <= pagePos + 27) break
            pagePos = payloadEnd
        }
        if (sampleRate <= 0) throw IllegalArgumentException("Повреждённый OGG: нет идентификационного заголовка")

        // Длительность: гранула последней страницы (ищем с конца)
        var durationMs = -1L
        val scanStart = maxOf(0, data.size - 65536)
        var lastGranule = -1L
        var pos = scanStart
        while (pos <= data.size - 4) {
            if (matches(data, pos, "OggS")) {
                lastGranule = u64le(data, pos + 6)
            }
            pos++
        }
        if (lastGranule >= 0) {
            val samples = if (isOpus) (lastGranule - preskipSamples).coerceAtLeast(0) else lastGranule
            if (samples > 0) durationMs = samples * 1000L / sampleRate
        }
        val bitrate = if (durationMs > 0) (data.size * 8L * 1000L / durationMs).toInt() else nominalBitrate

        // METADATA_BLOCK_PICTURE (base64 в теге PICTURE) — обложка
        tags[PICTURE_TAG_KEY]?.let { base64 ->
            picture = runCatching {
                android.util.Base64.decode(base64, android.util.Base64.DEFAULT)
            }.getOrNull()?.let { block ->
                parseFlacPicture(block, 0, block.size)
            }
        }

        return AudioFileMeta(
            mime = "audio/ogg",
            codecMime = if (isOpus) "audio/opus" else "audio/vorbis",
            durationMs = durationMs,
            sampleRate = sampleRate,
            channels = channels,
            bitrateBps = bitrate,
            bitsPerSample = 16,
            tags = tags,
            picture = picture
        )
    }

    /** Внутренний ключ для передачи тега METADATA_BLOCK_PICTURE внутри карты тегов. */
    private const val PICTURE_TAG_KEY = -1000

    // ---------------------------------------------------------------- MP4

    /** Накопитель состояния разбора MP4 (один файл — один поток). */
    private class Mp4State {
        var durationMs = -1L
        var sampleRate = 0
        var channels = 0
        var bitrate = 0
    }

    private fun parseMp4(data: ByteArray): AudioFileMeta {
        val tags = HashMap<Int, String>()
        var picture: ByteArray? = null
        val state = Mp4State()

        walkBoxes(data, 0, data.size) { type, bodyStart, bodyEnd ->
            if (type == "moov") parseMoov(data, bodyStart, bodyEnd, state, tags) { picture = it }
            true
        }
        if (state.durationMs <= 0) throw IllegalArgumentException("Повреждённый MP4: mvhd не найден")
        if (state.bitrate <= 0) state.bitrate = (data.size * 8L * 1000L / state.durationMs).toInt()

        return AudioFileMeta(
            mime = "audio/mp4",
            codecMime = "audio/mp4a-latm",
            durationMs = state.durationMs,
            sampleRate = state.sampleRate,
            channels = state.channels,
            bitrateBps = state.bitrate,
            bitsPerSample = 0,
            tags = tags,
            picture = picture
        )
    }

    private fun parseMoov(data: ByteArray, start: Int, end: Int, state: Mp4State, tags: HashMap<Int, String>, onPicture: (ByteArray?) -> Unit) {
        walkBoxes(data, start, end) { type, bs, be ->
            when (type) {
                "mvhd" -> {
                    if (be - bs >= 20) {
                        val version = data[bs].toInt() and 0xFF
                        if (version == 1 && be - bs >= 32) {
                            val timescale = u32be(data, bs + 20)
                            val duration = (u32be(data, bs + 24).toLong() shl 32) or (u32be(data, bs + 28).toLong() and 0xFFFFFFFFL)
                            if (timescale > 0) state.durationMs = duration * 1000L / timescale
                        } else {
                            val timescale = u32be(data, bs + 12)
                            val duration = u32be(data, bs + 16).toLong() and 0xFFFFFFFFL
                            if (timescale > 0) state.durationMs = duration * 1000L / timescale
                        }
                    }
                }
                "trak" -> parseTrak(data, bs, be, state, tags, onPicture)
            }
            true
        }
    }

    private fun parseTrak(data: ByteArray, start: Int, end: Int, state: Mp4State, tags: HashMap<Int, String>, onPicture: (ByteArray?) -> Unit) {
        walkBoxes(data, start, end) { type, bs, be ->
            when (type) {
                "mdia" -> parseMdia(data, bs, be, state)
                "udta" -> walkBoxes(data, bs, be) { t2, b2, e2 ->
                    if (t2 == "meta") {
                        // meta содержит 4 байта версии/флагов перед детьми
                        parseIlst(data, b2 + 4, e2, tags, onPicture)
                    }
                    true
                }
            }
            true
        }
    }

    private fun parseMdia(data: ByteArray, start: Int, end: Int, state: Mp4State) {
        walkBoxes(data, start, end) { type, bs, be ->
            if (type == "minf") {
                walkBoxes(data, bs, be) { t2, b2, e2 ->
                    if (t2 == "stbl") {
                        walkBoxes(data, b2, e2) { t3, b3, e3 ->
                            if (t3 == "stsd" && e3 - b3 >= 16) {
                                parseStsdEntry(data, b3 + 8, e3, state)
                            }
                            true
                        }
                    }
                    true
                }
            }
            true
        }
    }

    private fun parseStsdEntry(data: ByteArray, start: Int, end: Int, state: Mp4State) {
        walkBoxes(data, start, end) { type, bs, be ->
            if (type == "mp4a" && be - bs >= 24) {
                // AudioSampleEntry: 8 байт reserved, ver/rev(4), vendor(4), channels(2) …
                val channelsAt = bs + 8 + 8 + 4
                if (be >= channelsAt + 8) {
                    val channels = u16be(data, channelsAt)
                    val sampleRate = u32be(data, channelsAt + 8) shr 16
                    var bitrate = 0
                    walkBoxes(data, bs + 36, be) { t2, b2, e2 ->
                        if (t2 == "esds" && e2 - b2 >= 12) {
                            bitrate = parseEsdsAvgBitrate(data, b2 + 8, e2)
                        }
                        true
                    }
                    state.channels = channels
                    state.sampleRate = sampleRate
                    state.bitrate = bitrate
                }
            }
            true
        }
    }

    /** esds → DecoderConfigDescriptor (tag 0x04) → maxBitrate/avgBitrate. */
    private fun parseEsdsAvgBitrate(data: ByteArray, start: Int, end: Int): Int {
        var pos = start
        // ES_Descriptor (0x03)
        var tag = readDescriptorTag(data, pos, end) ?: return 0
        if (tag.first != 0x03) return 0
        pos = tag.second
        tag = readDescriptorTag(data, pos, end) ?: return 0
        if (tag.first != 0x04) return 0
        val cfgStart = tag.second
        // objectType(1) streamType(1) bufferSize(3) maxBitrate(4) avgBitrate(4)
        if (cfgStart + 13 > end) return 0
        val avg = u32be(data, cfgStart + 9)
        return if (avg in 1..Int.MAX_VALUE) avg else 0
    }

    private fun readDescriptorTag(data: ByteArray, pos: Int, end: Int): Pair<Int, Int>? {
        var p = pos
        if (p >= end) return null
        val tag = data[p].toInt() and 0xFF
        p++
        var length = 0
        var count = 0
        while (p < end && count < 4) {
            val b = data[p].toInt() and 0xFF
            length = (length shl 7) or (b and 0x7F)
            p++
            count++
            if (b and 0x80 == 0) break
        }
        return tag to p
    }

    private fun parseIlst(data: ByteArray, start: Int, end: Int, tags: HashMap<Int, String>, onPicture: (ByteArray?) -> Unit) {
        walkBoxes(data, start, end) { type, bs, be ->
            val key = when (type) {
                "\u00A9nam" -> MediaMetadataRetriever.METADATA_KEY_TITLE
                "\u00A9ART" -> MediaMetadataRetriever.METADATA_KEY_ARTIST
                "aART" -> MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST
                "\u00A9alb" -> MediaMetadataRetriever.METADATA_KEY_ALBUM
                "\u00A9gen", "gen" -> MediaMetadataRetriever.METADATA_KEY_GENRE
                "\u00A9day" -> MediaMetadataRetriever.METADATA_KEY_DATE
                "\u00A9wrt" -> MediaMetadataRetriever.METADATA_KEY_WRITER
                "trkn" -> MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER
                "disk" -> MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER
                "covr" -> -2
                else -> null
            }
            if (key != null) {
                // внутри — атом data: [size]["data"][ver/flags: тип payload][locale 4][payload]
                walkBoxes(data, bs, be) { innerType, ibs, ibe ->
                    if (innerType == "data" && ibe - ibs >= 8) {
                        val payloadType = u32be(data, ibs) and 0xFFFFFF
                        val payload = data.copyOfRange(ibs + 8, ibe)
                        when (key) {
                            -2 -> if (payloadType == 13 || payloadType == 14) onPicture(payload)
                            MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER,
                            MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER -> {
                                if (payload.size >= 4) {
                                    val num = u16be(payload, 2)
                                    val total = if (payload.size >= 6) u16be(payload, 4) else 0
                                    tags[key] = if (total > 0) "$num/$total" else num.toString()
                                }
                            }
                            else -> {
                                val text = String(payload, Charsets.UTF_8).trim()
                                if (text.isNotEmpty()) {
                                    tags[key] = text
                                    if (key == MediaMetadataRetriever.METADATA_KEY_DATE) {
                                        Regex("\\b(19|20)\\d{2}\\b").find(text)?.value?.let { y -> tags[MediaMetadataRetriever.METADATA_KEY_YEAR] = y }
                                    }
                                }
                            }
                        }
                    }
                    true
                }
            }
            true
        }
    }

    // ---------------------------------------------------------------- Утилиты

    /** Обход боксов ISO-BMFF: вызывает [visitor] для каждого ребёнка диапазона. */
    private inline fun walkBoxes(data: ByteArray, start: Int, end: Int, visitor: (type: String, bodyStart: Int, bodyEnd: Int) -> Boolean) {
        var pos = start
        while (pos + 8 <= end) {
            var size = u32be(data, pos).toLong() and 0xFFFFFFFFL
            val type = String(data, pos + 4, 4, Charsets.ISO_8859_1)
            var headerSize = 8
            if (size == 1L) {
                if (pos + 16 > end) return
                size = ((u32be(data, pos + 8).toLong() shl 32) or (u32be(data, pos + 12).toLong() and 0xFFFFFFFFL))
                headerSize = 16
            } else if (size == 0L) {
                size = (end - pos).toLong()
            }
            if (size < headerSize) return
            val bodyStart = pos + headerSize
            val bodyEnd = minOf(end.toLong(), pos + size).toInt()
            if (bodyStart > bodyEnd) return
            if (!visitor(type, bodyStart, bodyEnd)) return
            pos += size.toInt().coerceAtLeast(headerSize)
        }
    }

    /** Vorbis comments (FLAC — big-endian длины, OGG — little-endian). */
    private fun parseVorbisComments(data: ByteArray, start: Int, end: Int, bigEndian: Boolean, tags: HashMap<Int, String>) {
        var pos = start
        fun len32(): Int =
            if (bigEndian) u32be(data, pos) else u32le(data, pos)

        if (pos + 4 > end) return
        val vendorLen = len32()
        pos += 4 + vendorLen
        if (pos + 4 > end) return
        val count = len32()
        pos += 4
        var i = 0
        while (i < count && pos + 4 <= end) {
            val entryLen = len32()
            pos += 4
            if (entryLen < 0 || pos + entryLen > end) break
            val entry = String(data, pos, entryLen, Charsets.UTF_8)
            pos += entryLen
            i++
            val eq = entry.indexOf('=')
            if (eq <= 0) continue
            val key = entry.substring(0, eq).uppercase()
            val value = entry.substring(eq + 1).trim()
            if (value.isEmpty()) continue
            when (key) {
                "TITLE" -> tags[MediaMetadataRetriever.METADATA_KEY_TITLE] = value
                "ARTIST" -> tags[MediaMetadataRetriever.METADATA_KEY_ARTIST] = value
                "ALBUM" -> tags[MediaMetadataRetriever.METADATA_KEY_ALBUM] = value
                "ALBUMARTIST", "ALBUM ARTIST" -> tags[MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST] = value
                "COMPOSER" -> tags[MediaMetadataRetriever.METADATA_KEY_COMPOSER] = value
                "GENRE" -> tags[MediaMetadataRetriever.METADATA_KEY_GENRE] = value
                "DATE" -> {
                    tags[MediaMetadataRetriever.METADATA_KEY_DATE] = value
                    Regex("\\b(19|20)\\d{2}\\b").find(value)?.value?.let { tags[MediaMetadataRetriever.METADATA_KEY_YEAR] = it }
                }
                "YEAR" -> tags[MediaMetadataRetriever.METADATA_KEY_YEAR] = value.takeWhile { it.isDigit() }
                "TRACKNUMBER" -> tags[MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER] = value.takeWhile { it.isDigit() }
                "DISCNUMBER" -> tags[MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER] = value.takeWhile { it.isDigit() }
                "METADATA_BLOCK_PICTURE" -> tags[PICTURE_TAG_KEY] = value
            }
        }
    }

    private fun isMpegFrameSync(data: ByteArray, pos: Int): Boolean {
        if (pos + 1 >= data.size) return false
        val b0 = data[pos].toInt() and 0xFF
        val b1 = data[pos + 1].toInt() and 0xFF
        return b0 == 0xFF && (b1 and 0xE0) == 0xE0 &&
                ((b1 shr 3) and 3) != 1 && ((b1 shr 1) and 3) != 0
    }

    private fun startsWith(data: ByteArray, marker: String): Boolean = matches(data, 0, marker)

    private fun matches(data: ByteArray, pos: Int, marker: String): Boolean {
        if (pos < 0 || pos + marker.length > data.size) return false
        for (i in marker.indices) {
            if (data[pos + i] != marker[i].code.toByte()) return false
        }
        return true
    }

    private fun u16be(data: ByteArray, pos: Int): Int =
        ((data[pos].toInt() and 0xFF) shl 8) or (data[pos + 1].toInt() and 0xFF)

    private fun u32be(data: ByteArray, pos: Int): Int =
        (u16be(data, pos) shl 16) or u16be(data, pos + 2)

    private fun u16le(data: ByteArray, pos: Int): Int =
        (data[pos].toInt() and 0xFF) or ((data[pos + 1].toInt() and 0xFF) shl 8)

    private fun u32le(data: ByteArray, pos: Int): Int =
        u16le(data, pos) or (u16le(data, pos + 2) shl 16)

    private fun u64le(data: ByteArray, pos: Int): Long {
        var v = 0L
        for (i in 7 downTo 0) {
            v = (v shl 8) or (data[pos + i].toInt() and 0xFF).toLong()
        }
        return v
    }

    private fun synchsafe32(data: ByteArray, pos: Int): Int =
        ((data[pos].toInt() and 0x7F) shl 21) or
                ((data[pos + 1].toInt() and 0x7F) shl 14) or
                ((data[pos + 2].toInt() and 0x7F) shl 7) or
                (data[pos + 3].toInt() and 0x7F)
}
