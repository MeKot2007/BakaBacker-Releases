package com.myplayer.app.audio

import java.io.IOException
import java.io.InputStream

/**
 * STREAMINFO — обязательный первый метаблок FLAC: частота, каналы, настоящая битность
 * и длина потока.
 *
 * Разбирается прямо из заголовка файла, без декодера: так индикатор качества показывает
 * реальную битность источника (например, 24 bit у FLAC), а не формат выхода устройства.
 *
 * Раскладка блока (все числа big-endian):
 * `minBlock(16) maxBlock(16) minFrame(24) maxFrame(24) rate(20) channels-1(3) bits-1(5) total(36) md5(128)`.
 */
class FlacStreamInfo(
    val minBlockSize: Int,
    val maxBlockSize: Int,
    val minFrameSize: Int,
    val maxFrameSize: Int,
    val sampleRate: Int,
    val channels: Int,
    val bitsPerSample: Int,
    val totalSamples: Long
) {
    /** Длительность в мкс либо 0, если число кадров неизвестно. */
    val durationUs: Long
        get() = if (totalSamples > 0 && sampleRate > 0) totalSamples * 1_000_000L / sampleRate else 0L

    /** Средний битрейт по размеру файла, бит/с; 0, если длина потока неизвестна. */
    fun averageBitRate(fileBytes: Long): Int =
        if (durationUs <= 0 || fileBytes <= 0) 0 else (fileBytes * 8L * 1_000_000L / durationUs).toInt()

    companion object {
        /** «fLaC» + заголовок метаблока + тело STREAMINFO. */
        const val HEADER_BYTES = 42

        private const val STREAMINFO_BODY = 34

        /**
         * Разбирает заголовок FLAC в [bytes] начиная с [offset] (перед «fLaC» может стоять
         * тег ID3v2). Возвращает null, если это не FLAC или заголовок повреждён.
         */
        fun parse(bytes: ByteArray, offset: Int = 0): FlacStreamInfo? {
            var start = offset
            if (bytes.size - start < 10) return null
            if (isId3v2(bytes, start)) {
                start += 10 + syncsafe(bytes, start + 6)
                if (start < offset || start > bytes.size) return null
            }
            if (bytes.size - start < HEADER_BYTES) return null
            if (bytes[start] != 'f'.code.toByte() || bytes[start + 1] != 'L'.code.toByte() ||
                bytes[start + 2] != 'a'.code.toByte() || bytes[start + 3] != 'C'.code.toByte()
            ) {
                return null
            }
            // первый метаблок обязан быть STREAMINFO (тип 0)
            if (bytes[start + 4].toInt() and 0x7F != 0) return null
            val blockLength = u24(bytes, start + 5)
            if (blockLength < STREAMINFO_BODY) return null
            val body = start + 8
            var packed = 0L
            for (i in 0 until 8) packed = (packed shl 8) or (bytes[body + 10 + i].toLong() and 0xFFL)
            val info = FlacStreamInfo(
                minBlockSize = u16(bytes, body),
                maxBlockSize = u16(bytes, body + 2),
                minFrameSize = u24(bytes, body + 4),
                maxFrameSize = u24(bytes, body + 7),
                sampleRate = ((packed ushr 44) and 0xFFFFFL).toInt(),
                channels = ((packed ushr 41) and 7L).toInt() + 1,
                bitsPerSample = ((packed ushr 36) and 0x1FL).toInt() + 1,
                totalSamples = packed and 0xFFFFFFFFFL
            )
            if (info.sampleRate <= 0 || info.channels !in 1..8 || info.bitsPerSample !in 4..32) return null
            return info
        }

        /** Читает заголовок FLAC из потока; null — поток короче заголовка или это не FLAC. */
        fun read(input: InputStream): FlacStreamInfo? {
            return try {
                val head = ByteArray(10)
                if (!readFully(input, head, head.size)) return null
                if (isId3v2(head, 0)) {
                    // тело тега лежит перед «fLaC»: пропустить, затем читать сам заголовок
                    var remaining = syncsafe(head, 6).toLong()
                    while (remaining > 0) {
                        val skipped = input.skip(remaining)
                        if (skipped <= 0) {
                            if (input.read() < 0) return null
                            remaining--
                        } else {
                            remaining -= skipped
                        }
                    }
                    if (!readFully(input, head, head.size)) return null
                }
                val rest = ByteArray(HEADER_BYTES - 10)
                if (!readFully(input, rest, rest.size)) return null
                parse(head + rest)
            } catch (e: IOException) {
                null
            }
        }

        private fun isId3v2(bytes: ByteArray, at: Int): Boolean =
            bytes[at] == 'I'.code.toByte() && bytes[at + 1] == 'D'.code.toByte() && bytes[at + 2] == '3'.code.toByte()

        /** Syncsafe-число ID3v2: 4 байта по 7 значащих битов. */
        private fun syncsafe(bytes: ByteArray, at: Int): Int =
            ((bytes[at].toInt() and 0x7F) shl 21) or
                ((bytes[at + 1].toInt() and 0x7F) shl 14) or
                ((bytes[at + 2].toInt() and 0x7F) shl 7) or
                (bytes[at + 3].toInt() and 0x7F)

        private fun u16(bytes: ByteArray, at: Int): Int =
            ((bytes[at].toInt() and 0xFF) shl 8) or (bytes[at + 1].toInt() and 0xFF)

        private fun u24(bytes: ByteArray, at: Int): Int =
            ((bytes[at].toInt() and 0xFF) shl 16) or u16(bytes, at + 1)

        private fun readFully(input: InputStream, buffer: ByteArray, count: Int): Boolean {
            var read = 0
            while (read < count) {
                val got = input.read(buffer, read, count - read)
                if (got <= 0) return false
                read += got
            }
            return true
        }
    }
}
