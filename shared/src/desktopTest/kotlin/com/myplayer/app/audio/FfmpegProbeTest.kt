package com.myplayer.app.audio

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import com.myplayer.app.audio.TestMedia.PNG
import com.myplayer.app.audio.TestMedia.be32
import com.myplayer.app.audio.TestMedia.fixture
import com.myplayer.app.audio.TestMedia.id3v23
import com.myplayer.app.audio.TestMedia.le32
import com.myplayer.app.audio.TestMedia.syncsafe
import com.myplayer.app.audio.TestMedia.utf16
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

/** Чтение тегов, длительности и встроенных обложек через libavformat. */
class FfmpegProbeTest {
    private companion object {
        /** FLAC с добавленными блоками VORBIS_COMMENT и PICTURE перед звуком. */
        fun flacWithComments(flac: ByteArray, comments: Map<String, String>, picture: ByteArray?): ByteArray {
            assertEquals("fLaC", flac.copyOfRange(0, 4).decodeToString())
            // все прежние блоки — без флага «последний»; новые блоки встают после них
            val blocks = ByteArrayOutputStream()
            var offset = 4
            while (true) {
                val header = flac[offset].toInt()
                val length = ((flac[offset + 1].toInt() and 0xFF) shl 16) or
                    ((flac[offset + 2].toInt() and 0xFF) shl 8) or (flac[offset + 3].toInt() and 0xFF)
                blocks.write(header and 0x7F)
                blocks.write(flac, offset + 1, 3 + length)
                offset += 4 + length
                if (header and 0x80 != 0) break
            }
            val commentBody = ByteArrayOutputStream().apply {
                write(le32(4)); write("baka".toByteArray())
                write(le32(comments.size))
                for ((key, value) in comments) {
                    val entry = "$key=$value".toByteArray(Charsets.UTF_8)
                    write(le32(entry.size)); write(entry)
                }
            }.toByteArray()
            val pictureLast = picture != null
            blocks.write(if (pictureLast) 4 else 4 or 0x80)
            blocks.write(be32(commentBody.size).copyOfRange(1, 4)); blocks.write(commentBody)
            if (picture != null) {
                val body = ByteArrayOutputStream().apply {
                    write(be32(3)); write(be32(9)); write("image/png".toByteArray()); write(be32(0))
                    write(be32(3)); write(be32(2)); write(be32(24)); write(be32(0))
                    write(be32(picture.size)); write(picture)
                }.toByteArray()
                blocks.write(0x80 or 6); blocks.write(be32(body.size).copyOfRange(1, 4)); blocks.write(body)
            }
            blocks.write(flac, offset, flac.size - offset)
            return "fLaC".toByteArray() + blocks.toByteArray()
        }

        fun media(bytes: ByteArray) = MemoryMediaInput(bytes)
    }

    @Test
    fun `id3 tags and the embedded picture are read from mp3`() {
        val bytes = id3v23(mapOf("TIT2" to "Ночной рейс", "TPE1" to "Тесто", "TALB" to "Выпечка"), PNG) + fixture("tone_cbr.mp3")
        val info = FfmpegProbe.read(media(bytes))
        assertEquals("Ночной рейс", info.tag("title"))
        assertEquals("Тесто", info.tag("artist"))
        assertEquals("Выпечка", info.tag("album"))
        assertTrue(info.hasPicture)
        assertTrue(info.durationUs in 900_000L..1_200_000L, "длительность ${info.durationUs}")
        assertEquals("mp3", info.containerName)
        assertTrue(info.bitRate > 0)
        assertTrue(PNG.contentEquals(FfmpegProbe.readPicture(media(bytes))))
    }

    @Test
    fun `vorbis comments and the picture are read from flac`() {
        val bytes = flacWithComments(
            fixture("tone_96k24.flac"),
            mapOf("TITLE" to "Хрустальный колокол", "ARTIST" to "Кристалл", "ALBUM" to "Осколки", "ALBUMARTIST" to "Разные"),
            PNG
        )
        val info = FfmpegProbe.read(media(bytes))
        assertEquals("Хрустальный колокол", info.tag("title"))
        assertEquals("Кристалл", info.tag("artist"))
        assertEquals("Разные", info.tag("album_artist", "albumartist"))
        assertEquals("Осколки", info.tag("album"))
        assertTrue(info.hasPicture)
        assertEquals(96_000, info.sampleRate)
        assertEquals(24, info.bitsPerSample)
        assertEquals("flac", info.containerName)
        assertTrue(info.durationUs in 950_000L..1_050_000L, "длительность ${info.durationUs}")
        assertTrue(PNG.contentEquals(FfmpegProbe.readPicture(media(bytes))))
        // звук не пострадал: файл по-прежнему декодируется до конца
        FfmpegDecoder.open(media(bytes)).use { decoder ->
            val buffer = ByteArray(decoder.frameBytes * 4096)
            var frames = 0L
            while (true) {
                val got = decoder.decodeInto(buffer, 0, 4096)
                if (got <= 0) break
                frames += got
            }
            assertTrue(frames in 95_000L..96_100L, "кадров $frames")
        }
    }

    @Test
    fun `files without tags report no picture`() {
        val flac = FfmpegProbe.read(media(fixture("tone_96k24.flac")))
        assertFalse(flac.hasPicture)
        assertNull(flac.tag("title"))
        assertEquals(96_000, flac.sampleRate)
        assertEquals("flac", flac.containerName)
        assertNull(FfmpegProbe.readPicture(media(fixture("tone_96k24.flac"))))
        val wav = FfmpegProbe.read(media(chirpWav(2, 44_100)))
        assertFalse(wav.hasPicture)
        assertEquals(44_100, wav.sampleRate)
        assertEquals(16, wav.bitsPerSample)
        assertEquals(1, wav.channels)
        assertTrue(wav.durationUs in 1_990_000L..2_010_000L, "длительность ${wav.durationUs}")
        assertNull(FfmpegProbe.readPicture(media(chirpWav(2, 44_100))))
    }

    @Test
    fun `a damaged file fails with IOException`() {
        val garbage = ByteArray(64 * 1024) { (it * 31).toByte() }
        assertFailsWith<IOException> { FfmpegProbe.read(media(garbage)) }
        assertNull(FfmpegProbe.readPicture(media(garbage)))
    }

    @Test
    fun `probing releases the source`() {
        // на Windows открытый файл нельзя удалить или переименовать: дескриптор обязан закрываться
        // сразу после чтения сведений, а не когда сборщик мусора доберётся до объекта
        val withPicture = TestMedia.wavWithChunks(chirpWav(1, 8_000), "id3 " to id3v23(mapOf("TIT2" to "С обложкой"), PNG))
        val probed = CloseRecordingInput(withPicture)
        assertEquals("С обложкой", FfmpegProbe.read(probed).tag("title"))
        assertTrue(probed.closed, "после чтения сведений")

        val pictured = CloseRecordingInput(withPicture)
        assertTrue(PNG.contentEquals(FfmpegProbe.readPicture(pictured)))
        assertTrue(pictured.closed, "после чтения обложки")

        val bare = CloseRecordingInput(chirpWav(1, 8_000))
        assertNull(FfmpegProbe.readPicture(bare))
        assertTrue(bare.closed, "без обложки")

        // декодер не создался — источник всё равно закрыт
        val damaged = CloseRecordingInput(ByteArray(64 * 1024) { (it * 31).toByte() })
        assertFailsWith<IOException> { FfmpegDecoder.open(damaged) }
        assertTrue(damaged.closed, "после неудачного открытия")
    }
}

/** Источник в памяти, который помнит, закрыт ли он. */
private class CloseRecordingInput(bytes: ByteArray) : MediaInput by MemoryMediaInput(bytes) {
    @Volatile
    var closed = false
        private set

    override fun close() {
        closed = true
    }
}
