package com.myplayer.app.compat.audio

/**
 * Внутренний парсер RIFF WAVE: читает заголовок fmt, границы блока data и текстовые
 * INFO-теги (LIST/INFO). Используется декодером [JavaSoundAudioBackend] и
 * MediaMetadataRetriever/MediaExtractor из android.media.
 */
internal class WavInfo(
    /** Код формата сэмплов: 1 — целочисленный PCM, 3 — IEEE float. */
    val audioFormat: Int,
    val channels: Int,
    val sampleRate: Int,
    val bitsPerSample: Int,
    /** Размер одного кадра в байтах (channels * bitsPerSample / 8). */
    val blockAlign: Int,
    /** Смещение первого байта данных PCM внутри буфера. */
    val dataOffset: Long,
    /** Длина блока данных PCM в байтах. */
    val dataLength: Long,
    /** INFO-теги (INAM → «title», IART → «artist» и т.д.) в верхнем регистре ключей. */
    val tags: Map<String, String>
) {
    val frameCount: Long
        get() = if (blockAlign > 0) dataLength / blockAlign else 0L

    val durationMs: Long
        get() = if (sampleRate > 0) frameCount * 1000L / sampleRate else 0L

    val isFloat: Boolean
        get() = audioFormat == WavParser.FORMAT_FLOAT
}

internal object WavParser {
    const val FORMAT_PCM = 1
    const val FORMAT_FLOAT = 3
    const val FORMAT_EXTENSIBLE = 0xFFFE

    /** Ключи INFO-тегов, полезные аудиоплееру: имя файла-тега → человекочитаемое назначение. */
    val INFO_KEY_ALIASES: Map<String, String> = mapOf(
        "INAM" to "title",
        "IART" to "artist",
        "IPRD" to "album",
        "ICRD" to "date",
        "IGNR" to "genre",
        "ICMT" to "comment",
        "ITRK" to "track",
        "TRCK" to "track"
    )

    /**
     * Разбирает RIFF WAVE из [data] (диапазон [offset]..<offset+[length]).
     * Возвращает null, если это не WAV или заголовок повреждён.
     */
    fun parse(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): WavInfo? {
        val end = offset + length
        if (offset < 0 || end > data.size || length < 12) return null
        if (!matches(data, offset, "RIFF") || !matches(data, offset + 8, "WAVE")) return null

        var audioFormat = 0
        var channels = 0
        var sampleRate = 0
        var bitsPerSample = 0
        var blockAlign = 0
        var dataOffset = -1L
        var dataLength = 0L
        val tags = HashMap<String, String>()

        var pos = offset + 12
        while (pos + 8 <= end) {
            val id = String(data, pos, 4, Charsets.US_ASCII)
            val size = u32le(data, pos + 4).toLong() and 0xFFFFFFFFL
            val bodyStart = pos + 8
            val bodyEnd = (bodyStart + size).coerceAtMost(end.toLong()).toInt()
            when (id) {
                "fmt " -> {
                    if (bodyEnd - bodyStart >= 16) {
                        audioFormat = u16le(data, bodyStart)
                        channels = u16le(data, bodyStart + 2)
                        sampleRate = u32le(data, bodyStart + 4)
                        blockAlign = u16le(data, bodyStart + 12)
                        bitsPerSample = u16le(data, bodyStart + 14)
                        if (audioFormat == FORMAT_EXTENSIBLE && bodyEnd - bodyStart >= 40) {
                            // Первые 2 байта GUID SubFormat повторяют код формата (1 = PCM, 3 = float)
                            audioFormat = u16le(data, bodyStart + 24)
                        }
                    }
                }
                "data" -> {
                    if (dataOffset < 0) {
                        dataOffset = bodyStart.toLong()
                        dataLength = maxOf(0L, minOf(size, (end - bodyStart).toLong()))
                    }
                }
                "LIST" -> {
                    if (bodyEnd - bodyStart >= 4 && matches(data, bodyStart, "INFO")) {
                        parseInfoChunks(data, bodyStart + 4, bodyEnd, tags)
                    }
                }
            }
            // Чанки выровнены по чётным границам
            val advance = 8L + (size + (size and 1L))
            if (advance <= 0L) break
            pos = (pos + advance).toInt()
            if (size >= 0x7FFFFFFFL) break
        }

        if (dataOffset < 0 || channels <= 0 || sampleRate <= 0 || blockAlign <= 0) return null
        if (audioFormat != FORMAT_PCM && audioFormat != FORMAT_FLOAT) return null
        return WavInfo(audioFormat, channels, sampleRate, bitsPerSample, blockAlign, dataOffset, dataLength, tags)
    }

    /**
     * Преобразует один сэмпл PCM в 16-битный. Поддерживаются 8/16/24/32-бит целые
     * и 32/64-бит float. Выход за пределы буфера даёт 0.
     */
    fun sampleToShort(bytes: ByteArray, pos: Int, audioFormat: Int, bitsPerSample: Int): Short {
        return when (audioFormat) {
            FORMAT_FLOAT -> when (bitsPerSample) {
                32 -> {
                    if (pos + 4 > bytes.size) return 0
                    val v = java.lang.Float.intBitsToFloat(u32le(bytes, pos))
                    (v * 32767f).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                64 -> {
                    if (pos + 8 > bytes.size) return 0
                    val v = java.lang.Double.longBitsToDouble(
                        u32le(bytes, pos).toLong() and 0xFFFFFFFFL or (u32le(bytes, pos + 4).toLong() shl 32)
                    )
                    (v * 32767.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                else -> 0
            }
            else -> when (bitsPerSample) {
                8 -> {
                    if (pos >= bytes.size) return 0
                    // 8-бит PCM беззнаковый: 128 → центр
                    (((bytes[pos].toInt() and 0xFF) - 128) * 256).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                16 -> {
                    if (pos + 2 > bytes.size) return 0
                    ((bytes[pos].toInt() and 0xFF) or (bytes[pos + 1].toInt() shl 8)).toShort()
                }
                24 -> {
                    if (pos + 3 > bytes.size) return 0
                    val v = (bytes[pos].toInt() and 0xFF) or
                            (bytes[pos + 1].toInt() and 0xFF shl 8) or
                            (bytes[pos + 2].toInt() and 0xFF shl 16)
                    (v shl 8 shr 8 shr 8).toShort() // знаковое расширение 24→32 бита, затем старшие 16
                }
                32 -> {
                    if (pos + 4 > bytes.size) return 0
                    val v = u32le(bytes, pos)
                    (v shr 16).toShort()
                }
                else -> 0
            }
        }
    }

    private fun parseInfoChunks(data: ByteArray, start: Int, end: Int, tags: HashMap<String, String>) {
        var pos = start
        while (pos + 8 <= end) {
            val id = String(data, pos, 4, Charsets.US_ASCII)
            val size = u32le(data, pos + 4)
            val bodyStart = pos + 8
            val bodyEnd = minOf(end, bodyStart + size)
            val value = String(data, bodyStart, maxOf(0, bodyEnd - bodyStart), Charsets.UTF_8).trimEnd('\u0000')
            if (value.isNotEmpty()) tags[id] = value
            val advance = 8 + size + (size and 1)
            if (advance <= 0 || size >= 0x7FFFFFFF) break
            pos += advance
        }
    }

    private fun matches(data: ByteArray, pos: Int, marker: String): Boolean {
        if (pos + marker.length > data.size) return false
        for (i in marker.indices) {
            if (data[pos + i] != marker[i].code.toByte()) return false
        }
        return true
    }

    private fun u16le(data: ByteArray, pos: Int): Int =
        (data[pos].toInt() and 0xFF) or ((data[pos + 1].toInt() and 0xFF) shl 8)

    private fun u32le(data: ByteArray, pos: Int): Int =
        u16le(data, pos) or (u16le(data, pos + 2) shl 16)
}
