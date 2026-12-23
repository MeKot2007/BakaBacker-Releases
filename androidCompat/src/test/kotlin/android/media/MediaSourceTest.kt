package android.media

import java.io.File
import java.io.FileInputStream
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Дескриптор источника читается сразу: как и на Android, вызывающий закрывает его сразу после
 * setDataSource — общий код так делает с ресурсами (openRawResourceFd … use { setDataSource }).
 */
class MediaSourceTest {
    private val dir: File = Files.createTempDirectory("media-source-test").toFile()

    private fun fileWith(bytes: ByteArray): File = File(dir, "sound.bin").apply { writeBytes(bytes) }

    @Test
    fun `descriptor content survives its closing right after setDataSource`() {
        val bytes = ByteArray(300_000) { (it % 251).toByte() }
        val file = fileWith(bytes)
        val source = FileInputStream(file).use { stream ->
            MediaSource.fromFd(stream.fd, 0, file.length()).also { assertNotNull(it.readBytes()) }
        }
        assertContentEquals(bytes, source.readBytes())
        assertContentEquals(bytes, source.readBytes(), "источник можно читать повторно")
    }

    @Test
    fun `descriptor offset and length select a fragment`() {
        val bytes = ByteArray(100_000) { (it % 7).toByte() }
        val file = fileWith(bytes)
        val source = FileInputStream(file).use { stream -> MediaSource.fromFd(stream.fd, 10_000, 5_000) }
        assertContentEquals(bytes.copyOfRange(10_000, 15_000), source.readBytes())
    }

    @Test
    fun `closed descriptor gives an unreadable source instead of a crash`() {
        val file = fileWith(ByteArray(1_000) { 1 })
        val descriptor = FileInputStream(file).use { it.fd }
        val source = MediaSource.fromFd(descriptor, 0, file.length())
        assertNull(source.readBytes())
    }

    @Test
    fun `path source reports a missing file`() {
        assertNull(MediaSource.fromPath(File(dir, "missing.bin").absolutePath)?.readBytes())
        assertNull(MediaSource.fromPath(""))
    }
}
