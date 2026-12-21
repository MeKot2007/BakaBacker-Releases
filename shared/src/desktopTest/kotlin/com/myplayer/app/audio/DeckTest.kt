package com.myplayer.app.audio

import android.net.Uri
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Жизненный цикл источника деки: тот же файл перематывается, другой — закрывается. */
class DeckTest {
    private val decks = ArrayList<Deck>()

    private fun request(uri: String, startUs: Long = 0L, policy: Int = OutputFormat.FLOAT) = DeckRequest(
        itemIndex = 0, uri = Uri.parse(uri), startUs = startUs, formatPolicy = policy, deviceMask = 0,
        outputRateFor = { 0 }, forwardMs = 5000, backBufferMs = 10000, startBufferMs = 60
    )

    private fun deck(vararg sources: Pair<String, ByteArray>): Triple<Deck, AtomicInteger, List<FileLikeMemoryInput>> {
        val opens = AtomicInteger()
        val inputs = sources.associate { it.first to FileLikeMemoryInput(it.second) }
        val created = CopyOnWriteArrayList<FileLikeMemoryInput>()
        val deck = Deck("test-deck") { uri ->
            opens.incrementAndGet()
            inputs[uri.toString()]!!.also { created += it }
        }
        decks += deck
        return Triple(deck, opens, created)
    }

    private fun awaitDeck(timeoutMs: Long = 8_000, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(5)
        }
        return condition()
    }

    private fun release() {
        for (deck in decks) deck.close()
        decks.clear()
    }

    @Test
    fun `reloading the same source rewinds the open decoder`() {
        val wav = chirpWav(10, 44_100)
        val (deck, opens, inputs) = deck("mem://a" to wav)
        try {
            deck.load(request("mem://a"))
            assertTrue(awaitDeck { deck.status == Deck.STATUS_READY }, "не готов: ${deck.status}")
            // та же работа с другого места: декодер перематывается, файл не открывается заново
            deck.load(request("mem://a", startUs = 3_000_000L))
            assertTrue(awaitDeck { deck.status == Deck.STATUS_READY && deck.originUs >= 3_000_000L }, "не перемотался: ${deck.originUs}")
            assertNull(deck.error)
            assertEquals(1, opens.get())
            assertEquals(1, inputs.size)
            assertTrue(!inputs[0].closed, "источник закрыт, хотя декодер его читает")
            assertEquals(3_000_000L, deck.positionUsOf(deck.frameFor(3_000_000L)))
        } finally {
            release()
        }
    }

    @Test
    fun `cancel keeps the decoder for the next request to the same source`() {
        val wav = chirpWav(10, 44_100)
        val (deck, opens, inputs) = deck("mem://a" to wav)
        try {
            deck.load(request("mem://a"))
            assertTrue(awaitDeck { deck.status == Deck.STATUS_READY }, "не готов")
            deck.cancel()
            assertEquals(Deck.STATUS_IDLE, deck.status)
            deck.load(request("mem://a", startUs = 5_000_000L))
            assertTrue(awaitDeck { deck.status == Deck.STATUS_READY && deck.originUs >= 5_000_000L }, "не перемотался: ${deck.originUs}")
            assertNull(deck.error)
            assertEquals(1, opens.get())
            assertTrue(inputs.none { it.closed })
        } finally {
            release()
        }
    }

    @Test
    fun `switching the source closes the previous one and the abandoned load is not an error`() {
        val wav = chirpWav(10, 44_100)
        val other = chirpWav(4, 48_000)
        val (deck, opens, inputs) = deck("mem://a" to wav, "mem://b" to other)
        try {
            deck.load(request("mem://a"))
            assertTrue(awaitDeck { deck.status == Deck.STATUS_READY }, "не готов")
            deck.load(request("mem://b"))
            assertTrue(awaitDeck { deck.status == Deck.STATUS_READY && deck.info?.sourceSampleRate == 48_000 }, "второй не готов: ${deck.status}")
            // прежний источник закрыт сразу же — зависшее чтение прерывается
            assertTrue(inputs[0].closed, "прежний источник не закрыт")
            assertTrue(!inputs[1].closed)
            assertEquals(2, opens.get())
            assertNull(deck.error)
        } finally {
            release()
        }
    }

    @Test
    fun `a new request that arrives during a slow load supersedes it without an error`() {
        val wav = chirpWav(10, 44_100)
        val bytes = wav
        val slow = object : MediaInput {
            var position = 0
            var closed = false
            override val size: Long get() = bytes.size.toLong()
            override val seekable: Boolean get() = true
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (closed) throw IOException("Stream Closed")
                val count = minOf(length, bytes.size - position)
                System.arraycopy(bytes, position, buffer, offset, count)
                position += count
                Thread.sleep(5)
                return count
            }
            override fun seek(offset: Long, whence: Int): Long { position = offset.toInt(); return offset }
            override fun close() { closed = true }
        }
        var calls = 0
        val deck = Deck("test-deck") { uri -> if (calls++ == 0) slow else FileLikeMemoryInput(bytes) }
        decks += deck
        try {
            deck.load(request("mem://a"))
            // едва декодер открылся и начал медленно читать, ту же работу заменяет новая
            assertTrue(awaitDeck { calls == 1 && slow.position > 0 }, "источник не открылся")
            deck.load(request("mem://a", startUs = 2_000_000L))
            assertTrue(awaitDeck { deck.status == Deck.STATUS_READY && deck.originUs >= 2_000_000L }, "не готов: ${deck.status} ${deck.originUs}")
            assertNull(deck.error, "отменённая загрузка выдана за ошибку источника")
            // тот же источник: он не закрывался, новая работа читает из него же
            assertEquals(1, calls)
            assertTrue(!slow.closed)
        } finally {
            release()
        }
    }
}
