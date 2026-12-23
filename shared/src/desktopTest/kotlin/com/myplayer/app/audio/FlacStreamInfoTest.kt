package com.myplayer.app.audio

import java.io.ByteArrayInputStream
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FlacStreamInfoTest {
    private fun fixture(name: String): ByteArray =
        File(javaClass.classLoader!!.getResource("audio/$name")!!.toURI()).readBytes()

    /** Собирает заголовок FLAC из полей STREAMINFO (32 бита big-endian на поле). */
    private fun header(rate: Int, channels: Int, bits: Int, totalSamples: Long, blockHeader: Int = 0x00, blockLength: Int = 34): ByteArray {
        val bytes = ByteArray(42)
        "fLaC".toByteArray().copyInto(bytes)
        bytes[4] = blockHeader.toByte()
        bytes[5] = (blockLength shr 16).toByte()
        bytes[6] = (blockLength shr 8).toByte()
        bytes[7] = blockLength.toByte()
        bytes[8] = 0x10
        bytes[9] = 0x00 // min block 4096
        bytes[10] = 0x10
        bytes[11] = 0x00 // max block 4096
        bytes[12] = 0x00
        bytes[13] = 0x00
        bytes[14] = 0x0E // min frame 14
        bytes[15] = 0x00
        bytes[16] = 0x18
        bytes[17] = 0x00 // max frame 6144
        var packed = (rate.toLong() shl 44) or ((channels - 1).toLong() shl 41) or ((bits - 1).toLong() shl 36) or totalSamples
        // rate(20) channels-1(3) bits-1(5) total(36) — 8 байт, начиная с 18-го
        for (i in 7 downTo 0) {
            bytes[18 + i] = packed.toByte()
            packed = packed ushr 8
        }
        return bytes
    }

    @Test
    fun `real flac files report their true bit depth, rate and length`() {
        val expectations = listOf(
            Triple("tone16.flac", 16, 44100),
            Triple("tone24.flac", 24, 44100),
            Triple("tone_96k24.flac", 24, 96000)
        )
        for ((name, bits, rate) in expectations) {
            val info = FlacStreamInfo.parse(fixture(name))
            assertNotNull(info, name)
            assertEquals(bits, info.bitsPerSample, "$name битность")
            assertEquals(rate, info.sampleRate, "$name частота")
            assertEquals(2, info.channels, "$name каналы")
            assertEquals(rate.toLong(), info.totalSamples, "$name кадры (1 секунда)")
            assertEquals(1_000_000L, info.durationUs, "$name длительность")
            assertTrue(info.maxBlockSize >= 16, "$name блок")
            val bitRate = info.averageBitRate(fixture(name).size.toLong())
            assert(bitRate in 100_000..2_000_000) { "$name битрейт $bitRate" }
        }
    }

    @Test
    fun `extreme values survive the 36 and 20 bit fields`() {
        val info = FlacStreamInfo.parse(header(384000, 8, 32, (1L shl 35) + 12345L))
        assertNotNull(info)
        assertEquals(384000, info.sampleRate)
        assertEquals(8, info.channels)
        assertEquals(32, info.bitsPerSample)
        assertEquals((1L shl 35) + 12345L, info.totalSamples)
        assertEquals(6144, info.maxFrameSize)
        assertEquals(14, info.minFrameSize)
    }

    @Test
    fun `an id3v2 tag before the stream marker is skipped`() {
        val id3 = ByteArray(10 + 27)
        "ID3".toByteArray().copyInto(id3)
        id3[3] = 4 // версия
        id3[6] = 0
        id3[7] = 0
        id3[8] = 0
        id3[9] = 27 // syncsafe-размер тега
        val info = FlacStreamInfo.parse(id3 + header(44100, 2, 24, 44100L))
        assertNotNull(info)
        assertEquals(24, info.bitsPerSample)
        assertEquals(44100L, info.totalSamples)
    }

    @Test
    fun `damaged or foreign headers are rejected`() {
        assertNull(FlacStreamInfo.parse(ByteArray(10)))
        assertNull(FlacStreamInfo.parse("RIFF....WAVEfmt ".toByteArray()))
        assertNull(FlacStreamInfo.parse("fLaC".toByteArray() + ByteArray(30)))
        // первый блок не STREAMINFO
        assertNull(FlacStreamInfo.parse(header(44100, 2, 16, 100L, blockHeader = 0x01)))
        // нулевая частота недопустима
        assertNull(FlacStreamInfo.parse(header(0, 2, 16, 100L)))
        // битность 1 бит недопустима (поле хранит значение на единицу меньше)
        assertNull(FlacStreamInfo.parse(header(44100, 2, 1, 100L)))
    }

    @Test
    fun `reading from a stream gives the same result as parsing bytes`() {
        val bytes = fixture("tone24.flac")
        val fromStream = FlacStreamInfo.read(ByteArrayInputStream(bytes))
        assertEquals(FlacStreamInfo.parse(bytes)?.bitsPerSample, fromStream?.bitsPerSample)
        assertEquals(44100L, fromStream?.totalSamples)
        assertNull(FlacStreamInfo.read(ByteArrayInputStream(ByteArray(20))))
        val tagged = (ByteArray(10 + 27).also { "ID3".toByteArray().copyInto(it); it[9] = 27 }) + header(96000, 2, 24, 96000L)
        assertEquals(96000, FlacStreamInfo.read(ByteArrayInputStream(tagged))?.sampleRate)
    }
}
