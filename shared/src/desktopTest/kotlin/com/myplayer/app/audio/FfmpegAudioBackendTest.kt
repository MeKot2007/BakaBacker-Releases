package com.myplayer.app.audio

import android.media.MediaPlayer
import com.myplayer.app.compat.audio.CompatAudioBackendRegistry
import com.myplayer.app.compat.audio.PcmSource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Бэкенд для MediaPlayer/SoundPool: декодирование FFmpeg, кольцо PCM и вывод через линию движка. */
class FfmpegAudioBackendTest {
    private val fakes = ArrayList<FakeAudioOutputBridge>()

    /** Источник, прочитанный целиком. */
    private class Decoded(val sampleRate: Int, val channels: Int, val pcm: ShortArray) {
        val frameCount: Long get() = pcm.size / channels.toLong()
    }

    private fun readAll(source: PcmSource): Decoded {
        val out = ByteArrayOutputStream()
        val buffer = ShortArray(4096 * source.channels)
        while (true) {
            val frames = source.readInterleaved(buffer, 0, 4096)
            if (frames <= 0) break
            for (i in 0 until frames * source.channels) {
                val value = buffer[i].toInt()
                out.write(value and 0xFF)
                out.write(value ushr 8)
            }
        }
        source.close()
        val raw = out.toByteArray()
        val pcm = ShortArray(raw.size / 2) { ((raw[2 * it].toInt() and 0xFF) or (raw[2 * it + 1].toInt() shl 8)).toShort() }
        return Decoded(source.sampleRate, source.channels, pcm)
    }

    @AfterTest
    fun tearDown() {
        CompatAudioBackendRegistry.install(null)
        fakes.forEach { it.shutdown() }
    }

    private fun backend(timeScale: Double = 20.0): Pair<FfmpegAudioBackend, FakeAudioOutputBridge> {
        val fake = FakeAudioOutputBridge(timeScale).also { fakes += it }
        return FfmpegAudioBackend(fake) { OutputProfile.DEFAULT } to fake
    }

    /** Эталон: тот же декодер движка порциями по 1024 кадра. */
    private fun direct(bytes: ByteArray): ShortArray {
        val out = ByteArrayOutputStream()
        FfmpegDecoder.open(MemoryMediaInput(bytes), targetFormat = PcmSampleFormat.S16).use { decoder ->
            val chunk = ByteArray(decoder.frameBytes * 1024)
            while (true) {
                val frames = decoder.decodeInto(chunk, 0, 1024)
                if (frames <= 0) break
                out.write(chunk, 0, frames * decoder.frameBytes)
            }
        }
        val raw = out.toByteArray()
        return ShortArray(raw.size / 2) { ((raw[2 * it].toInt() and 0xFF) or (raw[2 * it + 1].toInt() shl 8)).toShort() }
    }

    @Test
    fun `compressed audio decodes to the pcm of the player decoder`() {
        val (backend, _) = backend()
        for (name in listOf("tone.ogg", "tone.opus", "tone_cbr.mp3", "tone.m4a", "tone24.flac", "tone_mono_s16.wav")) {
            val bytes = TestMedia.fixture(name)
            val frames = readAll(backend.decodeToPcm(bytes, name)!!)
            assertContentEquals(direct(bytes), frames.pcm, name)
            assertEquals(frames.frameCount * frames.channels, frames.pcm.size.toLong(), name)
            val durationMs = frames.frameCount * 1000 / frames.sampleRate
            // у AAC к длительности добавляются задержка и дополнение кодека
            assertTrue(durationMs in 990L..1030L, "$name: $durationMs мс")
        }
    }

    @Test
    fun `undecodable data yields null`() {
        val (backend, _) = backend()
        assertNull(backend.decodeToPcm(byteArrayOf(1, 2, 3, 4, 5), "x.mp3"))
        assertNull(backend.decodeToPcm(ByteArray(0), null))
        assertNull(backend.decodeToPcm(ByteArrayInputStream(byteArrayOf(9, 9, 9, 9)), "a.wav"))
    }

    @Test
    fun `a stream decodes like the same bytes`() {
        val (backend, _) = backend()
        val bytes = TestMedia.fixture("tone.ogg")
        val frames = readAll(backend.decodeToPcm(ByteArrayInputStream(bytes), "tone.ogg")!!)
        assertContentEquals(direct(bytes), frames.pcm)
    }

    @Test
    fun `decoded source reads in order and skips`() {
        val (backend, _) = backend()
        val bytes = TestMedia.fixture("tone_mono_s16.wav")
        val source = backend.decodeToPcm(bytes, "tone_mono_s16.wav")!!
        assertEquals(1, source.channels)
        val expected = direct(bytes)
        assertEquals(expected.size.toLong(), source.frameCount)
        val buffer = ShortArray(1000)
        assertEquals(1000, source.readInterleaved(buffer, 0, 1000))
        assertContentEquals(expected.copyOf(1000), buffer)
        assertEquals(100L, source.skipFrames(100))
        var read = 0L
        while (true) {
            val got = source.readInterleaved(buffer, 0, 1000)
            if (got <= 0) break
            read += got
        }
        assertEquals(expected.size.toLong() - 1100L, read)
        source.close()
        assertEquals(0, source.readInterleaved(buffer, 0, 100))
    }

    @Test
    fun `ring delivers frames in order and softens the edges`() {
        val voice = PcmVoice(1_000, 1, capacityFrames = 100)
        val samples = ShortArray(100) { (it * 100).toShort() }
        assertEquals(100, voice.write(samples, 0, 100))
        val out = DoubleArray(100)
        // до start() голос молчит
        assertEquals(0, voice.renderInto(out, 0, 10, false))
        voice.start()
        assertTrue(voice.wantsAudio())
        assertEquals(40, voice.renderInto(out, 0, 40, false))
        // первые 64 кадра входят с нарастанием
        fun faded(value: Short, gain: Float): Double = (value * gain).toInt().toShort() / 32768.0
        assertEquals(0.0, out[0], 0.0)
        assertEquals(faded(samples[10], 11f / 64), out[10], 0.0)
        assertEquals(faded(samples[39], 40f / 64), out[39], 0.0)

        // конец звука: последние кадры затухают до нуля
        voice.markEnd()
        assertEquals(60, voice.pendingFrames)
        assertEquals(60, voice.renderInto(out, 0, 100, false))
        assertEquals(faded(samples[40], 41f / 64) * (60.0 / 64), out[0], 1e-12)
        assertEquals(samples[70] / 32768.0 * (30.0 / 64), out[30], 1e-12)
        assertEquals(samples[99] / 32768.0 * (1.0 / 64), out[59], 1e-12)
        assertFalse(voice.wantsAudio())
        assertEquals(0, voice.renderInto(out, 0, 100, false))
        // закрытый голос больше не принимает данные
        voice.finish(timeoutMs = 0)
        assertEquals(0, voice.write(samples, 0, 1))
    }

    @Test
    fun `write waits while the ring is full`() {
        val voice = PcmVoice(1_000, 2, capacityFrames = 100)
        val samples = ShortArray(600) { it.toShort() }
        voice.start()
        assertEquals(100, voice.write(samples, 0, 100))
        val result = AtomicInteger(-1)
        val writer = Thread({ result.set(voice.write(samples, 200, 200)) }, "pcm-writer").apply {
            isDaemon = true
            start()
        }
        Thread.sleep(80)
        assertEquals(-1, result.get())
        // микшер забирает кадры, пока писатель не закончит
        val mixed = DoubleArray(2 * 10)
        var delivered = 0
        val deadline = System.currentTimeMillis() + 5_000
        while (result.get() == -1 && System.currentTimeMillis() < deadline) {
            delivered += voice.renderInto(mixed, 0, 10, false)
            Thread.sleep(1)
        }
        writer.join(2_000)
        assertEquals(200, result.get())
        assertEquals(300, delivered + voice.pendingFrames)
    }

    @Test
    fun `sink plays through the output line and drains on close`() {
        val (backend, fake) = backend(timeScale = 40.0)
        assertNull(backend.openOutput(0, 2))
        val sink = backend.openOutput(8_000, 1)!!
        assertEquals(8_000, sink.sampleRate)
        assertEquals(1, sink.channels)
        sink.start()
        val samples = ShortArray(8_000) { 1_000 }
        assertEquals(8_000, sink.writeInterleaved(samples, 0, 8_000))
        sink.close()
        // всё записанное принято устройством, хвост доигран, линия закрыта
        assertEquals(8_000L, fake.writtenFrames())
        assertEquals(8_000, fake.openedRate)
        assertEquals(PcmSampleFormat.S16, fake.lastFormat)
        assertFalse(fake.lastDirect)
        assertEquals(1_000 / 32768.0, fake.captured(4_000), 0.0)
        assertEquals(1, fake.pauseCount)
        assertEquals(1, fake.closeCount)
    }

    @Test
    fun `compat MediaPlayer plays compressed audio through the backend`() {
        val (backend, fake) = backend(timeScale = 50.0)
        CompatAudioBackendRegistry.install(backend)
        val dir = Files.createTempDirectory("baka-backend-test").toFile()
        val file = File(dir, "tone.ogg").apply { writeBytes(TestMedia.fixture("tone.ogg")) }
        val player = MediaPlayer()
        try {
            val completed = CountDownLatch(1)
            player.setOnCompletionListener { completed.countDown() }
            player.setOnErrorListener { _, what, extra -> true }
            player.setDataSource(file.absolutePath)
            player.prepare()
            assertTrue(player.duration in 990..1010, "длительность ${player.duration}")
            player.start()
            assertTrue(completed.await(15, TimeUnit.SECONDS), "воспроизведение не завершилось")
            assertTrue(awaitPlayer { fake.writtenFrames() >= 40_000L }, "звук не дошёл до устройства")
        } finally {
            player.release()
            file.delete()
            dir.delete()
        }
    }
}
