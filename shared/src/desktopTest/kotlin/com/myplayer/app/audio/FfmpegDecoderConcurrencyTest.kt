package com.myplayer.app.audio

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Много декодеров сразу: 21 звук игры грузится пулом потоков, пока играют деки плеера.
 * Колбэки ввода-вывода — объекты JavaCPP, а у него на каждый класс колбэка всего десять «мест»,
 * и занимаются они без синхронизации: одиннадцатый живой колбэк получает пустой указатель,
 * а два потока могут попасть в одно место. Поэтому в FfmpegDecoder число одновременно открытых
 * декодеров со своим вводом-выводом ограничено, колбэки создаются по одному, а колбэк, которого
 * FFmpeg так и не получил, пересоздаётся.
 */
class FfmpegDecoderConcurrencyTest {
    @Test
    fun `a callback FFmpeg never got is replaced and the source still opens`() {
        // так выглядит колбэк, которому JavaCPP не дал места: FFmpeg читает, а до источника не доходит
        val bytes = TestMedia.wavWithChunks(chirpWav(1, 8_000), "id3 " to TestMedia.id3v23(mapOf("TIT2" to "Потерянный"), null))
        val expected = decodeAll(bytes)
        FfmpegDecoder.stillbornReadCallback = true
        try {
            assertEquals(expected, decodeAll(bytes))
        } finally {
            FfmpegDecoder.stillbornReadCallback = false
        }
    }

    @Test
    fun `twenty three sounds decode at once without a single failure`() {
        val sounds = (1..SOUNDS).map { TestMedia.wavWithChunks(chirpWav(1, 8_000), "id3 " to TestMedia.id3v23(mapOf("TIT2" to "Звук $it"), null)) }
        val expected = sounds.map(::decodeAll)
        assertTrue(expected.all { it > 0 }, "каждый звук читается по одному")

        val pool = Executors.newCachedThreadPool()
        try {
            repeat(ROUNDS) { round ->
                val start = CountDownLatch(1)
                val failures = java.util.Collections.synchronizedList(ArrayList<String>())
                val futures = sounds.mapIndexed { index, bytes ->
                    pool.submit {
                        start.await()
                        try {
                            assertEquals(expected[index], decodeAll(bytes), "звук ${index + 1}")
                        } catch (t: Throwable) {
                            failures += "звук ${index + 1}: $t"
                        }
                    }
                }
                start.countDown()
                futures.forEach { it.get(60, TimeUnit.SECONDS) }
                assertEquals(emptyList<String>(), failures.toList(), "раунд ${round + 1}")
            }
        } finally {
            pool.shutdownNow()
        }
    }

    private fun decodeAll(bytes: ByteArray): Int =
        FfmpegDecoder.open(MemoryMediaInput(bytes), PcmSampleFormat.S16).use { decoder ->
            val chunk = ByteArray(decoder.frameBytes * 2_048)
            var frames = 0
            while (true) {
                val count = decoder.decodeInto(chunk, 0, 2_048)
                if (count <= 0) break
                frames += count
            }
            frames
        }

    private companion object {
        const val SOUNDS = 23
        const val ROUNDS = 12
    }
}
