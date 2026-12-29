package com.myplayer.app
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.Immutable
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale

@Immutable
data class LyricWord(
    val startTimeMs: Long,
    val endTimeMs: Long,
    val text: String
)

@Immutable
data class LyricLine(
    val timeMs: Long?,
    val endTimeMs: Long? = null,
    val text: String,
    val words: List<LyricWord> = emptyList()
)

@Immutable
data class LyricsData(
    val lines: List<LyricLine>,
    val isSynced: Boolean,
    val hasWordSync: Boolean,
    val rawText: String,
    val sourceLabel: String
)

object LrcParser {
    private val LINE_TIMESTAMP_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val WORD_TIMESTAMP_REGEX = Regex("""<(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?>""")
    private val OFFSET_REGEX = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val META_TAG_REGEX = Regex("""^\[[a-zA-Z]+:.*]$""")

    private data class MutableWord(
        val startTimeMs: Long,
        var endTimeMs: Long?,
        var text: String
    )

    private data class RawSyncedLine(
        val timeMs: Long,
        val text: String,
        val words: List<MutableWord>
    )

    fun parse(rawContent: String, sourceLabel: String): LyricsData {
        val cleanRaw = rawContent
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
        val rawLines = cleanRaw.split("\n")

        var offsetMs = 0L
        for (line in rawLines) {
            val offsetMatch = OFFSET_REGEX.find(line.trim())
            if (offsetMatch != null) {
                offsetMs = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
                break
            }
        }

        val parsedRawLines = mutableListOf<RawSyncedLine>()

        for (rawLine in rawLines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue

            val lineMatches = LINE_TIMESTAMP_REGEX.findAll(trimmed).toList()

            if (lineMatches.isNotEmpty()) {
                val body = trimmed.replace(LINE_TIMESTAMP_REGEX, "").trimStart()
                val baseTimes = lineMatches.map { parseMatchToMs(it, offsetMs) }
                val firstBaseTime = baseTimes.first()

                val baseWords = parseInlineWords(body, firstBaseTime, offsetMs)
                val cleanText = if (baseWords.isNotEmpty()) {
                    baseWords.joinToString(separator = "") { it.text }.trim()
                } else {
                    body.replace(WORD_TIMESTAMP_REGEX, "").trim()
                }

                for (lineTime in baseTimes) {
                    val shift = lineTime - firstBaseTime
                    val shiftedWords = if (baseWords.isNotEmpty()) {
                        baseWords.map { word ->
                            MutableWord(
                                startTimeMs = (word.startTimeMs + shift).coerceAtLeast(0L),
                                endTimeMs = word.endTimeMs?.let { (it + shift).coerceAtLeast(0L) },
                                text = word.text
                            )
                        }
                    } else {
                        emptyList()
                    }

                    parsedRawLines.add(
                        RawSyncedLine(
                            timeMs = lineTime,
                            text = cleanText.ifEmpty { "♪" },
                            words = shiftedWords
                        )
                    )
                }
            } else {
                // Поддержка строк, где есть только тайминги слов <mm:ss.xx> без [mm:ss.xx]
                val wordMatches = WORD_TIMESTAMP_REGEX.findAll(trimmed).toList()
                if (wordMatches.isNotEmpty()) {
                    val firstWordTime = parseMatchToMs(wordMatches.first(), offsetMs)
                    val words = parseInlineWords(trimmed, firstWordTime, offsetMs)
                    val cleanText = words.joinToString(separator = "") { it.text }.trim()
                    if (cleanText.isNotEmpty() || words.isNotEmpty()) {
                        parsedRawLines.add(
                            RawSyncedLine(
                                timeMs = firstWordTime,
                                text = cleanText.ifEmpty { "♪" },
                                words = words
                            )
                        )
                    }
                }
            }
        }

        if (parsedRawLines.isNotEmpty()) {
            val sorted = parsedRawLines.sortedBy { it.timeMs }
            val finalizedLines = sorted.mapIndexed { index, raw ->
                val nextLineTime = sorted.getOrNull(index + 1)?.timeMs
                val fallbackLineEnd = if (nextLineTime != null && nextLineTime > raw.timeMs) {
                    nextLineTime
                } else {
                    val lastWordTime = raw.words.lastOrNull()?.let { it.endTimeMs ?: it.startTimeMs }
                    maxOf(raw.timeMs + 4_000L, (lastWordTime ?: raw.timeMs) + 1_500L)
                }

                val finalizedWords = raw.words.mapIndexed { wIndex, w ->
                    val nextWordStart = raw.words.getOrNull(wIndex + 1)?.startTimeMs
                    val computedEnd = w.endTimeMs
                        ?: nextWordStart
                        ?: fallbackLineEnd
                    val safeEnd = computedEnd.coerceAtLeast(w.startTimeMs + 80L)
                    LyricWord(
                        startTimeMs = w.startTimeMs,
                        endTimeMs = safeEnd,
                        text = w.text
                    )
                }

                LyricLine(
                    timeMs = raw.timeMs,
                    endTimeMs = fallbackLineEnd,
                    text = raw.text,
                    words = finalizedWords
                )
            }

            return LyricsData(
                lines = finalizedLines,
                isSynced = true,
                hasWordSync = finalizedLines.any { it.words.isNotEmpty() },
                rawText = cleanRaw,
                sourceLabel = sourceLabel
            )
        }

        // Если таймкодов нет — показываем как обычный текст песни
        val plainLines = rawLines
            .map { it.trim() }
            .filter { it.isNotEmpty() && !META_TAG_REGEX.matches(it) }
            .map { LyricLine(timeMs = null, endTimeMs = null, text = it) }

        return LyricsData(
            lines = plainLines,
            isSynced = false,
            hasWordSync = false,
            rawText = cleanRaw,
            sourceLabel = sourceLabel
        )
    }

    private fun parseInlineWords(
        body: String,
        lineStartTimeMs: Long,
        offsetMs: Long
    ): List<MutableWord> {
        val matches = WORD_TIMESTAMP_REGEX.findAll(body).toList()
        if (matches.isEmpty()) return emptyList()

        val result = mutableListOf<MutableWord>()

        // Если до первого <...> уже есть текст — привязываем его к таймингу начала строки
        val prefix = body.substring(0, matches.first().range.first)
        if (prefix.isNotBlank()) {
            val firstTagTime = parseMatchToMs(matches.first(), offsetMs)
            result.add(
                MutableWord(
                    startTimeMs = lineStartTimeMs,
                    endTimeMs = firstTagTime.takeIf { it > lineStartTimeMs },
                    text = prefix
                )
            )
        }

        for (i in matches.indices) {
            val match = matches[i]
            val tagTime = parseMatchToMs(match, offsetMs)
            val segStart = match.range.last + 1
            val segEnd = if (i + 1 < matches.size) matches[i + 1].range.first else body.length
            val segment = if (segStart < segEnd) body.substring(segStart, segEnd) else ""

            if (segment.isNotBlank()) {
                val prev = result.lastOrNull()
                if (prev != null && prev.endTimeMs == null && tagTime > prev.startTimeMs) {
                    prev.endTimeMs = tagTime
                }
                result.add(
                    MutableWord(
                        startTimeMs = tagTime,
                        endTimeMs = null,
                        text = segment
                    )
                )
            } else {
                // Пустой сегмент или пробел после <...> означает закрывающую метку времени для предыдущего слова
                val prev = result.lastOrNull()
                if (prev != null) {
                    if (prev.endTimeMs == null && tagTime >= prev.startTimeMs) {
                        prev.endTimeMs = tagTime
                    }
                    if (segment.isNotEmpty()) {
                        prev.text += segment
                    }
                }
            }
        }

        // Убираем случайные лишние пробелы в самом конце строки
        if (result.isNotEmpty()) {
            val last = result.last()
            last.text = last.text.trimEnd()
        }

        return result.filter { it.text.isNotEmpty() }
    }

    private fun parseMatchToMs(match: MatchResult, offsetMs: Long): Long {
        val minutes = match.groupValues[1].toLongOrNull() ?: 0L
        val seconds = match.groupValues[2].toLongOrNull() ?: 0L
        val fractionRaw = match.groupValues[3]
        val fractionMs = when (fractionRaw.length) {
            0 -> 0L
            1 -> (fractionRaw.toLongOrNull() ?: 0L) * 100L
            2 -> (fractionRaw.toLongOrNull() ?: 0L) * 10L
            else -> fractionRaw.take(3).toLongOrNull() ?: 0L
        }
        return (minutes * 60_000L + seconds * 1_000L + fractionMs + offsetMs)
            .coerceAtLeast(0L)
    }

    fun findActiveLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        var activeIndex = -1
        for (i in lines.indices) {
            val lineTime = lines[i].timeMs ?: continue
            if (positionMs >= lineTime) {
                activeIndex = i
            } else {
                break
            }
        }
        return activeIndex
    }
}

object EmbeddedLyricsReader {

    private val LYRIC_TAG_KEYS = setOf(
        "LYRICS",
        "LYRIC",
        "SYNCEDLYRICS",
        "SYNCED LYRICS",
        "SYNCED_LYRICS",
        "UNSYNCEDLYRICS",
        "UNSYNCED LYRICS",
        "UNSYNCED_LYRICS",
        "USLT",
        "SYLT"
    )

    fun extract(context: Context, uri: Uri): LyricsData? {
        val candidates = mutableListOf<String>()

        runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { fis ->
                    val channel = fis.channel
                    extractFromChannel(channel, candidates)
                }
            }
        }

        val parsed = candidates
            .map { it.trim('\u0000', ' ', '\n', '\r') }
            .filter { it.isNotBlank() }
            .map { LrcParser.parse(it, "Вшито в файл") }
            .filter { it.lines.isNotEmpty() }

        // Приоритет: дословная синхронизация -> построчная синхронизация -> обычный текст
        return parsed.filter { it.hasWordSync }.maxByOrNull { it.lines.size }
            ?: parsed.filter { it.isSynced }.maxByOrNull { it.lines.size }
            ?: parsed.firstOrNull()
    }

    private fun extractFromChannel(channel: FileChannel, out: MutableList<String>) {
        val fileSize = runCatching { channel.size() }.getOrDefault(0L)
        if (fileSize < 12L) return

        val head = readBytesAt(channel, 0L, 12) ?: return

        // 1. ID3v2 (MP3, а иногда и FLAC с приклеенным в начале ID3)
        if (head[0] == 'I'.code.toByte() &&
            head[1] == 'D'.code.toByte() &&
            head[2] == '3'.code.toByte()
        ) {
            val id3End = parseId3v2At(channel, 0L, fileSize, out)
            if (id3End in 10L until (fileSize - 4L)) {
                val nextMagic = readBytesAt(channel, id3End, 4)
                if (nextMagic != null && isAscii(nextMagic, 0, "fLaC")) {
                    parseFlac(channel, id3End, fileSize, out)
                }
            }
            return
        }

        // 2. FLAC
        if (isAscii(head, 0, "fLaC")) {
            parseFlac(channel, 0L, fileSize, out)
            return
        }

        // 3. M4A / MP4 / ALAC
        if (isAscii(head, 4, "ftyp")) {
            walkMp4Boxes(channel, 0L, fileSize, out, depth = 0)
            return
        }

        // 4. OGG (Vorbis / Opus)
        if (isAscii(head, 0, "OggS")) {
            parseOgg(channel, fileSize, out)
            return
        }

        // 5. WAV (RIFF ... WAVE с чанком ID3)
        if (isAscii(head, 0, "RIFF") && isAscii(head, 8, "WAVE")) {
            parseWav(channel, fileSize, out)
        }
    }

    // ==================== ID3v2 (MP3 / WAV) ====================

    private fun parseId3v2At(
        channel: FileChannel,
        baseOffset: Long,
        fileSize: Long,
        out: MutableList<String>
    ): Long {
        val header = readBytesAt(channel, baseOffset, 10) ?: return baseOffset
        if (header.size < 10 || !isAscii(header, 0, "ID3")) return baseOffset

        val majorVersion = header[3].toInt() and 0xFF
        val flags = header[5].toInt() and 0xFF
        val tagSize = readSyncSafeInt(header, 6)
        val tagEnd = minOf(baseOffset + 10L + tagSize.toLong(), fileSize)

        val globalUnsync = (flags and 0x80) != 0
        val hasExtendedHeader = (flags and 0x40) != 0

        if (globalUnsync && tagSize in 1..8_000_000) {
            val rawTag = readBytesAt(channel, baseOffset + 10L, tagSize) ?: return tagEnd
            val decoded = deunsync(rawTag)
            parseId3FramesFromArray(decoded, majorVersion, hasExtendedHeader, out)
            return tagEnd
        }

        var pos = baseOffset + 10L
        if (hasExtendedHeader && pos + 4L <= tagEnd) {
            val extBytes = readBytesAt(channel, pos, 4) ?: return tagEnd
            pos += if (majorVersion == 4) {
                readSyncSafeInt(extBytes, 0).toLong().coerceAtLeast(4L)
            } else {
                4L + readIntBE(extBytes, 0).toLong().coerceAtLeast(0L)
            }
        }

        while (pos < tagEnd) {
            if (majorVersion == 2) {
                if (pos + 6L > tagEnd) break
                val fh = readBytesAt(channel, pos, 6) ?: break
                if (fh[0] == 0.toByte()) break
                val frameId = String(fh, 0, 3, Charsets.ISO_8859_1)
                if (!isValidFrameId(frameId)) break
                val frameSize = readInt24BE(fh, 3)
                pos += 6L
                if (frameSize <= 0 || pos + frameSize > tagEnd) break

                if (frameId in setOf("ULT", "SLT", "TXX") && frameSize <= 2_000_000) {
                    val data = readBytesAt(channel, pos, frameSize)
                    if (data != null) handleId3Frame(frameId, data, out)
                }
                pos += frameSize
            } else {
                if (pos + 10L > tagEnd) break
                val fh = readBytesAt(channel, pos, 10) ?: break
                if (fh[0] == 0.toByte()) break
                val frameId = String(fh, 0, 4, Charsets.ISO_8859_1)
                if (!isValidFrameId(frameId)) break

                val frameSize = resolveV3V4FrameSize(channel, pos, fh, majorVersion, tagEnd)
                val flags2 = fh[9].toInt() and 0xFF
                pos += 10L
                if (frameSize <= 0 || pos + frameSize > tagEnd) break

                if (frameId in setOf("USLT", "SYLT", "TXXX") && frameSize <= 2_000_000) {
                    var data = readBytesAt(channel, pos, frameSize)
                    if (data != null) {
                        if (majorVersion == 4) {
                            if ((flags2 and 0x02) != 0) {
                                data = deunsync(data)
                            }
                            if ((flags2 and 0x01) != 0 && data.size > 4) {
                                data = data.copyOfRange(4, data.size)
                            }
                        }
                        handleId3Frame(frameId, data, out)
                    }
                }
                pos += frameSize
            }
        }

        return tagEnd
    }

    private fun resolveV3V4FrameSize(
        channel: FileChannel,
        frameHeaderPos: Long,
        fh: ByteArray,
        majorVersion: Int,
        tagEnd: Long
    ): Int {
        val beSize = readIntBE(fh, 4)
        if (majorVersion != 4) return beSize

        val hasHighBit = (fh[4].toInt() and 0x80) != 0 ||
                (fh[5].toInt() and 0x80) != 0 ||
                (fh[6].toInt() and 0x80) != 0 ||
                (fh[7].toInt() and 0x80) != 0
        if (hasHighBit) return beSize

        val syncSize = readSyncSafeInt(fh, 4)
        if (syncSize == beSize) return syncSize

        val nextAfterSync = frameHeaderPos + 10L + syncSize
        if (looksLikeNextFrameOrEnd(channel, nextAfterSync, tagEnd)) {
            return syncSize
        }
        val nextAfterBe = frameHeaderPos + 10L + beSize
        if (looksLikeNextFrameOrEnd(channel, nextAfterBe, tagEnd)) {
            return beSize
        }
        return syncSize
    }

    private fun looksLikeNextFrameOrEnd(channel: FileChannel, nextPos: Long, tagEnd: Long): Boolean {
        if (nextPos == tagEnd) return true
        if (nextPos < 0L || nextPos > tagEnd) return false
        val probe = readBytesAt(channel, nextPos, 4) ?: return false
        if (probe.isEmpty()) return false
        if (probe[0] == 0.toByte()) return true
        if (probe.size < 4) return false
        val nextId = String(probe, 0, 4, Charsets.ISO_8859_1)
        return isValidFrameId(nextId)
    }

    private fun parseId3FramesFromArray(
        data: ByteArray,
        majorVersion: Int,
        hasExtendedHeader: Boolean,
        out: MutableList<String>
    ) {
        var pos = 0
        if (hasExtendedHeader && pos + 4 <= data.size) {
            pos += if (majorVersion == 4) {
                readSyncSafeInt(data, pos).coerceAtLeast(4)
            } else {
                4 + readIntBE(data, pos).coerceAtLeast(0)
            }
        }

        while (pos < data.size) {
            if (majorVersion == 2) {
                if (pos + 6 > data.size || data[pos] == 0.toByte()) break
                val frameId = String(data, pos, 3, Charsets.ISO_8859_1)
                if (!isValidFrameId(frameId)) break
                val size = readInt24BE(data, pos + 3)
                pos += 6
                if (size <= 0 || pos + size > data.size) break
                if (frameId in setOf("ULT", "SLT", "TXX")) {
                    handleId3Frame(frameId, data.copyOfRange(pos, pos + size), out)
                }
                pos += size
            } else {
                if (pos + 10 > data.size || data[pos] == 0.toByte()) break
                val frameId = String(data, pos, 4, Charsets.ISO_8859_1)
                if (!isValidFrameId(frameId)) break
                val size = if (majorVersion == 4) readSyncSafeInt(data, pos + 4) else readIntBE(data, pos + 4)
                val flags2 = data[pos + 9].toInt() and 0xFF
                pos += 10
                if (size <= 0 || pos + size > data.size) break
                if (frameId in setOf("USLT", "SYLT", "TXXX")) {
                    var payload = data.copyOfRange(pos, pos + size)
                    if (majorVersion == 4 && (flags2 and 0x01) != 0 && payload.size > 4) {
                        payload = payload.copyOfRange(4, payload.size)
                    }
                    handleId3Frame(frameId, payload, out)
                }
                pos += size
            }
        }
    }

    private fun handleId3Frame(frameId: String, payload: ByteArray, out: MutableList<String>) {
        when (frameId) {
            "USLT", "ULT" -> parseUslt(payload)?.let { out.add(it) }
            "SYLT", "SLT" -> parseSylt(payload)?.let { out.add(it) }
            "TXXX", "TXX" -> parseTxxx(payload)?.let { out.add(it) }
        }
    }

    private fun parseUslt(data: ByteArray): String? {
        if (data.size < 5) return null
        val encoding = data[0].toInt() and 0xFF
        val (_, textStart) = findNullTerminator(data, 4, encoding)
        if (textStart >= data.size) return null
        return decodeId3Text(data, textStart, data.size - textStart, encoding)
    }

    private fun parseTxxx(data: ByteArray): String? {
        if (data.size < 2) return null
        val encoding = data[0].toInt() and 0xFF
        val (nullPos, valueStart) = findNullTerminator(data, 1, encoding)
        if (valueStart >= data.size) return null
        val description = decodeId3Text(data, 1, nullPos - 1, encoding)
            .trim('\u0000', ' ')
            .uppercase(Locale.US)
        if (description !in LYRIC_TAG_KEYS) return null
        return decodeId3Text(data, valueStart, data.size - valueStart, encoding)
    }

    private fun parseSylt(data: ByteArray): String? {
        if (data.size < 7) return null
        val encoding = data[0].toInt() and 0xFF
        val timeFormat = data[4].toInt() and 0xFF
        if (timeFormat != 2) return null

        var cursor = findNullTerminator(data, 6, encoding).second
        val sb = StringBuilder()

        while (cursor < data.size) {
            val (nullPos, afterNull) = findNullTerminator(data, cursor, encoding)
            if (afterNull + 4 > data.size) break

            val rawLine = decodeId3Text(data, cursor, nullPos - cursor, encoding)
                .replace("\r", "")
                .replace("\n", " ")
                .trim('\u0000', ' ')
            val timeMs = readUnsignedIntBE(data, afterNull)
            cursor = afterNull + 4

            sb.append(formatLrcTimestamp(timeMs))
                .append(' ')
                .append(rawLine.ifEmpty { "♪" })
                .append('\n')
        }

        return sb.toString().takeIf { it.isNotBlank() }
    }

    private fun findNullTerminator(data: ByteArray, start: Int, encoding: Int): Pair<Int, Int> {
        val isUtf16 = encoding == 1 || encoding == 2
        if (isUtf16) {
            var i = start
            while (i + 1 < data.size) {
                if (data[i] == 0.toByte() && data[i + 1] == 0.toByte()) {
                    return i to (i + 2)
                }
                i += 2
            }
            return data.size to data.size
        } else {
            var i = start
            while (i < data.size) {
                if (data[i] == 0.toByte()) {
                    return i to (i + 1)
                }
                i++
            }
            return data.size to data.size
        }
    }

    private fun decodeId3Text(data: ByteArray, offset: Int, length: Int, encoding: Int): String {
        if (length <= 0 || offset >= data.size) return ""
        val safeLen = minOf(length, data.size - offset)
        return when (encoding) {
            0 -> decodeSmartLatinOrUtf8(data, offset, safeLen)
            1 -> decodeUtf16WithBom(data, offset, safeLen)
            2 -> String(data, offset, safeLen, Charsets.UTF_16BE)
            3 -> String(data, offset, safeLen, Charsets.UTF_8)
            else -> String(data, offset, safeLen, Charsets.UTF_8)
        }.removePrefix("\uFEFF")
    }

    private fun decodeUtf16WithBom(data: ByteArray, offset: Int, length: Int): String {
        if (length >= 2) {
            val b0 = data[offset].toInt() and 0xFF
            val b1 = data[offset + 1].toInt() and 0xFF
            if (b0 == 0xFF && b1 == 0xFE) {
                return String(data, offset + 2, length - 2, Charsets.UTF_16LE)
            }
            if (b0 == 0xFE && b1 == 0xFF) {
                return String(data, offset + 2, length - 2, Charsets.UTF_16BE)
            }
        }
        return String(data, offset, length, Charsets.UTF_16LE)
    }

    private fun decodeSmartLatinOrUtf8(data: ByteArray, offset: Int, length: Int): String {
        val utf8Attempt = runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(data, offset, length))
                .toString()
        }.getOrNull()

        if (utf8Attempt != null) return utf8Attempt

        return runCatching {
            String(data, offset, length, Charset.forName("windows-1251"))
        }.getOrElse {
            String(data, offset, length, Charsets.ISO_8859_1)
        }
    }

    private fun deunsync(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(input.size)
        var i = 0
        while (i < input.size) {
            out.write(input[i].toInt())
            if ((input[i].toInt() and 0xFF) == 0xFF &&
                i + 1 < input.size &&
                input[i + 1] == 0.toByte()
            ) {
                i += 2
            } else {
                i++
            }
        }
        return out.toByteArray()
    }

    // ==================== FLAC ====================

    private fun parseFlac(
        channel: FileChannel,
        baseOffset: Long,
        fileSize: Long,
        out: MutableList<String>
    ) {
        var pos = baseOffset + 4L
        while (pos + 4L <= fileSize) {
            val bh = readBytesAt(channel, pos, 4) ?: break
            val b0 = bh[0].toInt() and 0xFF
            val isLast = (b0 and 0x80) != 0
            val blockType = b0 and 0x7F
            val blockLen = readInt24BE(bh, 1)
            pos += 4L

            if (pos + blockLen > fileSize) break
            if (blockType == 4 && blockLen in 8..4_000_000) {
                val commentBytes = readBytesAt(channel, pos, blockLen)
                if (commentBytes != null) {
                    parseVorbisComments(commentBytes, 0, out)
                }
            }
            pos += blockLen
            if (isLast) break
        }
    }

    // ==================== OGG (Vorbis / Opus) ====================

    private fun parseOgg(channel: FileChannel, fileSize: Long, out: MutableList<String>) {
        var pos = 0L
        var packetIndex = 0
        val currentPacket = ByteArrayOutputStream()
        val scanLimit = minOf(fileSize, 4_000_000L)

        while (pos + 27L <= scanLimit) {
            val header = readBytesAt(channel, pos, 27) ?: break
            if (!isAscii(header, 0, "OggS")) break
            val pageSegments = header[26].toInt() and 0xFF
            if (pos + 27L + pageSegments > scanLimit) break

            val segmentTable = readBytesAt(channel, pos + 27L, pageSegments) ?: break
            val bodySize = segmentTable.sumOf { it.toInt() and 0xFF }
            val bodyStart = pos + 27L + pageSegments
            if (bodyStart + bodySize > fileSize) break

            val body = readBytesAt(channel, bodyStart, bodySize) ?: break
            var bodyOffset = 0

            for (seg in segmentTable) {
                val segLen = seg.toInt() and 0xFF
                if (packetIndex == 1 && currentPacket.size() + segLen <= 4_000_000) {
                    currentPacket.write(body, bodyOffset, segLen)
                }
                bodyOffset += segLen

                if (segLen < 255) {
                    if (packetIndex == 1) {
                        val packetBytes = currentPacket.toByteArray()
                        when {
                            packetBytes.size > 8 && isAscii(packetBytes, 0, "OpusTags") -> {
                                parseVorbisComments(packetBytes, 8, out)
                            }
                            packetBytes.size > 7 &&
                                    packetBytes[0] == 3.toByte() &&
                                    isAscii(packetBytes, 1, "vorbis") -> {
                                parseVorbisComments(packetBytes, 7, out)
                            }
                        }
                        return
                    }
                    packetIndex++
                    currentPacket.reset()
                }
            }

            pos = bodyStart + bodySize
        }
    }

    private fun parseVorbisComments(data: ByteArray, startOffset: Int, out: MutableList<String>) {
        var pos = startOffset
        if (pos + 4 > data.size) return
        val vendorLen = readIntLE(data, pos)
        pos += 4
        if (vendorLen < 0 || pos + vendorLen + 4 > data.size) return
        pos += vendorLen

        val commentCount = readIntLE(data, pos)
        pos += 4
        if (commentCount <= 0 || commentCount > 10_000) return

        repeat(commentCount) {
            if (pos + 4 > data.size) return
            val len = readIntLE(data, pos)
            pos += 4
            if (len < 0 || pos + len > data.size) return
            if (len <= 2_000_000) {
                val entry = String(data, pos, len, Charsets.UTF_8)
                val eqIndex = entry.indexOf('=')
                if (eqIndex > 0) {
                    val key = entry.substring(0, eqIndex).trim().uppercase(Locale.US)
                    if (key in LYRIC_TAG_KEYS) {
                        out.add(entry.substring(eqIndex + 1))
                    }
                }
            }
            pos += len
        }
    }

    // ==================== M4A / MP4 / ALAC ====================

    private fun walkMp4Boxes(
        channel: FileChannel,
        start: Long,
        end: Long,
        out: MutableList<String>,
        depth: Int
    ) {
        if (depth > 8) return
        var pos = start

        while (pos + 8L <= end) {
            val header = readBytesAt(channel, pos, 8) ?: break
            val size32 = readUnsignedIntBE(header, 0)
            val boxType = String(header, 4, 4, Charsets.ISO_8859_1)

            val headerSize: Long
            val boxSize: Long
            when (size32) {
                0L -> {
                    headerSize = 8L
                    boxSize = end - pos
                }
                1L -> {
                    if (pos + 16L > end) break
                    val ext = readBytesAt(channel, pos + 8L, 8) ?: break
                    headerSize = 16L
                    boxSize = readLongBE(ext, 0)
                }
                else -> {
                    headerSize = 8L
                    boxSize = size32
                }
            }

            if (boxSize < headerSize || pos + boxSize > end) break
            val contentStart = pos + headerSize
            val contentEnd = pos + boxSize

            val isCopyrightLyr = (header[4].toInt() and 0xFF) == 0xA9 &&
                    header[5] == 'l'.code.toByte() &&
                    header[6] == 'y'.code.toByte() &&
                    header[7] == 'r'.code.toByte()

            when {
                boxType == "moov" || boxType == "udta" || boxType == "ilst" -> {
                    walkMp4Boxes(channel, contentStart, contentEnd, out, depth + 1)
                }
                boxType == "meta" -> {
                    if (contentStart + 4L < contentEnd) {
                        walkMp4Boxes(channel, contentStart + 4L, contentEnd, out, depth + 1)
                    }
                }
                isCopyrightLyr -> {
                    readMp4DataAtomText(channel, contentStart, contentEnd)?.let { out.add(it) }
                }
                boxType == "----" -> {
                    readMp4FreeformLyrics(channel, contentStart, contentEnd)?.let { out.add(it) }
                }
            }

            pos += boxSize
        }
    }

    private fun readMp4DataAtomText(channel: FileChannel, start: Long, end: Long): String? {
        var pos = start
        while (pos + 8L <= end) {
            val h = readBytesAt(channel, pos, 8) ?: break
            val size = readUnsignedIntBE(h, 0)
            val type = String(h, 4, 4, Charsets.ISO_8859_1)
            if (size < 8L || pos + size > end) break

            if (type == "data" && size > 16L && size <= 2_000_000L) {
                val textLen = (size - 16L).toInt()
                val textBytes = readBytesAt(channel, pos + 16L, textLen) ?: return null
                return String(textBytes, Charsets.UTF_8)
            }
            pos += size
        }
        return null
    }

    private fun readMp4FreeformLyrics(channel: FileChannel, start: Long, end: Long): String? {
        var pos = start
        var atomName: String? = null
        var atomValue: String? = null

        while (pos + 8L <= end) {
            val h = readBytesAt(channel, pos, 8) ?: break
            val size = readUnsignedIntBE(h, 0)
            val type = String(h, 4, 4, Charsets.ISO_8859_1)
            if (size < 8L || pos + size > end) break

            if (type == "name" && size > 12L && size <= 4096L) {
                val nameBytes = readBytesAt(channel, pos + 12L, (size - 12L).toInt())
                atomName = nameBytes?.toString(Charsets.UTF_8)?.trim()?.uppercase(Locale.US)
            } else if (type == "data" && size > 16L && size <= 2_000_000L) {
                val valBytes = readBytesAt(channel, pos + 16L, (size - 16L).toInt())
                atomValue = valBytes?.toString(Charsets.UTF_8)
            }
            pos += size
        }

        return if (atomName != null && atomName in LYRIC_TAG_KEYS) atomValue else null
    }

    // ==================== WAV (ID3 chunk) ====================

    private fun parseWav(channel: FileChannel, fileSize: Long, out: MutableList<String>) {
        var pos = 12L
        while (pos + 8L <= fileSize) {
            val ch = readBytesAt(channel, pos, 8) ?: break
            val chunkId = String(ch, 0, 4, Charsets.ISO_8859_1)
            val chunkSize = readIntLE(ch, 4).toLong() and 0xFFFFFFFFL
            pos += 8L
            if (pos + chunkSize > fileSize) break

            if (chunkId.equals("id3 ", ignoreCase = true)) {
                parseId3v2At(channel, pos, pos + chunkSize, out)
            }
            pos += chunkSize + (chunkSize and 1L)
        }
    }

    // ==================== Вспомогательные функции чтения ====================

    private fun readBytesAt(channel: FileChannel, position: Long, length: Int): ByteArray? {
        if (position < 0L || length <= 0) return null
        val size = channel.size()
        if (position >= size) return null
        val toRead = minOf(length.toLong(), size - position).toInt()
        if (toRead <= 0) return null

        val buffer = ByteBuffer.allocate(toRead)
        channel.position(position)
        var total = 0
        while (total < toRead) {
            val read = channel.read(buffer)
            if (read <= 0) break
            total += read
        }
        return if (total == toRead) buffer.array() else buffer.array().copyOf(total)
    }

    private fun isAscii(bytes: ByteArray, offset: Int, expected: String): Boolean {
        if (offset + expected.length > bytes.size) return false
        for (i in expected.indices) {
            if (bytes[offset + i] != expected[i].code.toByte()) return false
        }
        return true
    }

    private fun isValidFrameId(id: String): Boolean {
        return id.all { (it in 'A'..'Z') || (it in '0'..'9') }
    }

    private fun readSyncSafeInt(b: ByteArray, o: Int): Int {
        return ((b[o].toInt() and 0x7F) shl 21) or
                ((b[o + 1].toInt() and 0x7F) shl 14) or
                ((b[o + 2].toInt() and 0x7F) shl 7) or
                (b[o + 3].toInt() and 0x7F)
    }

    private fun readInt24BE(b: ByteArray, o: Int): Int {
        return ((b[o].toInt() and 0xFF) shl 16) or
                ((b[o + 1].toInt() and 0xFF) shl 8) or
                (b[o + 2].toInt() and 0xFF)
    }

    private fun readIntBE(b: ByteArray, o: Int): Int {
        return ((b[o].toInt() and 0xFF) shl 24) or
                ((b[o + 1].toInt() and 0xFF) shl 16) or
                ((b[o + 2].toInt() and 0xFF) shl 8) or
                (b[o + 3].toInt() and 0xFF)
    }

    private fun readUnsignedIntBE(b: ByteArray, o: Int): Long {
        return ((b[o].toLong() and 0xFF) shl 24) or
                ((b[o + 1].toLong() and 0xFF) shl 16) or
                ((b[o + 2].toLong() and 0xFF) shl 8) or
                (b[o + 3].toLong() and 0xFF)
    }

    private fun readLongBE(b: ByteArray, o: Int): Long {
        var result = 0L
        for (i in 0 until 8) {
            result = (result shl 8) or (b[o + i].toLong() and 0xFF)
        }
        return result
    }

    private fun readIntLE(b: ByteArray, o: Int): Int {
        return (b[o].toInt() and 0xFF) or
                ((b[o + 1].toInt() and 0xFF) shl 8) or
                ((b[o + 2].toInt() and 0xFF) shl 16) or
                ((b[o + 3].toInt() and 0xFF) shl 24)
    }

    private fun formatLrcTimestamp(timeMs: Long): String {
        val safe = timeMs.coerceAtLeast(0L)
        val minutes = safe / 60_000L
        val seconds = (safe % 60_000L) / 1_000L
        val centis = (safe % 1_000L) / 10L
        return String.format(Locale.US, "[%02d:%02d.%02d]", minutes, seconds, centis)
    }
}

object LyricsStorage {
    private const val PREFS_NAME = "baka_backer_lyrics_prefs"
    private const val KEY_FOLDER_URI = "lyrics_folder_uri"
    private const val LYRICS_DIR_NAME = "saved_lyrics"

    fun getLyricsFolderUri(context: Context): Uri? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_FOLDER_URI, null) ?: return null
        return runCatching { Uri.parse(raw) }.getOrNull()
    }

    fun saveLyricsFolderUri(context: Context, uri: Uri) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_FOLDER_URI, uri.toString()).apply()
    }

    fun saveCustomLyrics(context: Context, trackId: Long, content: String) {
        val dir = File(context.filesDir, LYRICS_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, "$trackId.lrc")
        file.writeText(content, Charsets.UTF_8)
    }

    fun deleteCustomLyrics(context: Context, trackId: Long) {
        val file = File(File(context.filesDir, LYRICS_DIR_NAME), "$trackId.lrc")
        if (file.exists()) file.delete()
    }

    fun readTextFromUri(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            }
        }.getOrNull()
    }

    fun loadLyricsForTrack(context: Context, track: AudioTrack): LyricsData? {
        // 1. Ручная правка пользователя для этого трека
        val customFile = File(File(context.filesDir, LYRICS_DIR_NAME), "${track.id}.lrc")
        if (customFile.exists()) {
            val content = runCatching { customFile.readText(Charsets.UTF_8) }.getOrNull()
            if (!content.isNullOrBlank()) {
                return LrcParser.parse(content, "Сохранённый текст")
            }
        }

        // 2. Вшитый текст прямо из самого аудиофайла (MP3/FLAC/M4A/OGG/WAV)
        val embedded = EmbeddedLyricsReader.extract(context, track.uri)
        if (embedded != null) {
            return embedded
        }

        // 3. Запасной вариант: внешний .lrc в привязанной папке
        val candidateNames = buildCandidateBaseNames(track)
        val folderUri = getLyricsFolderUri(context)
        if (folderUri != null) {
            val matchedUri = findMatchingLrcInTree(context, folderUri, candidateNames)
            if (matchedUri != null) {
                val content = readTextFromUri(context, matchedUri)
                if (!content.isNullOrBlank()) {
                    return LrcParser.parse(content, "Из папки .lrc")
                }
            }
        }

        // 4. Запасной вариант: .lrc рядом с аудиофайлом
        val audioPath = track.filePath
        if (!audioPath.isNullOrBlank()) {
            val siblingText = runCatching {
                val parent = File(audioPath).parentFile ?: return@runCatching null
                val lrcFile = parent.listFiles()?.firstOrNull { file ->
                    file.isFile &&
                            file.extension.equals("lrc", ignoreCase = true) &&
                            file.nameWithoutExtension.trim().lowercase() in candidateNames
                }
                lrcFile?.readText(Charsets.UTF_8)
            }.getOrNull()

            if (!siblingText.isNullOrBlank()) {
                return LrcParser.parse(siblingText, "Файл рядом с треком")
            }
        }

        return null
    }

    private fun buildCandidateBaseNames(track: AudioTrack): Set<String> {
        val result = mutableSetOf<String>()
        val fileBase = track.fileName.substringBeforeLast('.').trim().lowercase()
        if (fileBase.isNotEmpty()) result.add(fileBase)

        val titleClean = track.title.trim().lowercase()
        if (titleClean.isNotEmpty()) result.add(titleClean)

        val artistClean = track.artist.trim().lowercase()
        if (artistClean.isNotEmpty() && titleClean.isNotEmpty()) {
            result.add("$artistClean - $titleClean")
            result.add("$titleClean - $artistClean")
        }
        return result
    }

    private fun findMatchingLrcInTree(
        context: Context,
        treeUri: Uri,
        candidateNames: Set<String>
    ): Uri? {
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }
            .getOrNull() ?: return null
        return searchDirectory(context, treeUri, rootDocId, candidateNames, depth = 0)
    }

    private fun searchDirectory(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        candidateNames: Set<String>,
        depth: Int
    ): Uri? {
        if (depth > 3) return null

        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )

        val subDirs = mutableListOf<String>()

        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

                while (cursor.moveToNext()) {
                    if (idCol < 0 || nameCol < 0 || mimeCol < 0) continue
                    val docId = cursor.getString(idCol) ?: continue
                    val name = cursor.getString(nameCol) ?: continue
                    val mime = cursor.getString(mimeCol) ?: ""

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        subDirs.add(docId)
                    } else if (name.endsWith(".lrc", ignoreCase = true) ||
                        name.endsWith(".txt", ignoreCase = true)
                    ) {
                        val baseName = name.substringBeforeLast('.').trim().lowercase()
                        if (baseName in candidateNames) {
                            return DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        }
                    }
                }
            }
        }

        for (subDirId in subDirs) {
            val found = searchDirectory(context, treeUri, subDirId, candidateNames, depth + 1)
            if (found != null) return found
        }
        return null
    }
}
