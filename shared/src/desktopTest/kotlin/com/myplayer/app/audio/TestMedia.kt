package com.myplayer.app.audio

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.imageio.ImageIO


/** Медиа-фрагменты для тестов: Fixture-файлы, ID3v2.3, WAV с дополнительными кусками. */
internal object TestMedia {

    val PNG: ByteArray = ByteArrayOutputStream().also { out ->
        ImageIO.write(BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB).also { it.setRGB(1, 1, 0xFF4020) }, "png", out)
    }.toByteArray()

    fun fixture(name: String): ByteArray =
        File(javaClass.classLoader!!.getResource("audio/$name")!!.toURI()).readBytes()

    fun be32(value: Int): ByteArray = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(value).array()

    fun le32(value: Int): ByteArray = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()

    /** Синхробезопасное (7 бит на байт) число — так записаны размеры в ID3v2. */
    fun syncsafe(value: Int): ByteArray = byteArrayOf(
        (value shr 21 and 0x7F).toByte(), (value shr 14 and 0x7F).toByte(), (value shr 7 and 0x7F).toByte(), (value and 0x7F).toByte()
    )

    fun utf16(text: String): ByteArray = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)

    /** ID3v2.3: текстовые кадры в UTF-16 с BOM и кадр APIC (обложка спереди). */
    fun id3v23(text: Map<String, String>, picture: ByteArray?): ByteArray {
        val frames = ByteArrayOutputStream()
        fun frame(id: String, body: ByteArray) {
            frames.write(id.toByteArray()); frames.write(be32(body.size)); frames.write(byteArrayOf(0, 0)); frames.write(body)
        }
        for ((id, value) in text) frame(id, byteArrayOf(1) + utf16(value))
        picture?.let { pic ->
            val body = ByteArrayOutputStream().apply {
                write(1); write("image/png\u0000".toByteArray()); write(3)
                write(utf16("") + byteArrayOf(0, 0))
                write(pic)
            }
            frame("APIC", body.toByteArray())
        }
        val payload = frames.toByteArray()
        return "ID3".toByteArray() + byteArrayOf(3, 0, 0) + syncsafe(payload.size) + payload
    }
    /** WAV с дополнительными RIFF-кусками между fmt и data. */
    fun wavWithChunks(base: ByteArray, vararg chunks: Pair<String, ByteArray>): ByteArray {
        val fmtSize = ByteBuffer.wrap(base, 16, 4).order(ByteOrder.LITTLE_ENDIAN).int
        val dataOffset = 20 + fmtSize
        val out = ByteArrayOutputStream()
        out.write(base, 0, dataOffset)
        for ((id, body) in chunks) {
            out.write(id.toByteArray(Charsets.ISO_8859_1))
            out.write(le32(body.size))
            out.write(body)
            if (body.size % 2 == 1) out.write(0)
        }
        out.write(base, dataOffset, base.size - dataOffset)
        val bytes = out.toByteArray()
        ByteBuffer.wrap(bytes, 4, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(bytes.size - 8)
        return bytes
    }

    /** Кусок RIFF LIST/INFO с текстовыми тегами (INAM — название, IART — исполнитель, IPRD — альбом). */
    fun riffInfo(tags: Map<String, String>): Pair<String, ByteArray> {
        val body = ByteArrayOutputStream().apply { write("INFO".toByteArray()) }
        for ((id, value) in tags) {
            val text = value.toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0)
            body.write(id.toByteArray(Charsets.ISO_8859_1))
            body.write(le32(text.size))
            body.write(text)
            if (text.size % 2 == 1) body.write(0)
        }
        return "LIST" to body.toByteArray()
    }
}
