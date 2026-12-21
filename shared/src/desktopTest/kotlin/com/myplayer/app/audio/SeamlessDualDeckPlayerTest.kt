package com.myplayer.app.audio

import android.net.Uri
import com.myplayer.app.PlayerTransport
import com.myplayer.app.TransportItem
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Сценарии двухдечного плеера на поддельном устройстве с ускоренным временем. */
class SeamlessDualDeckPlayerTest {
    companion object {
        private const val RATE = 44_100
        private const val BUFFERING = PlayerTransport.STATE_BUFFERING
        private const val READY = PlayerTransport.STATE_READY
        private const val ENDED = PlayerTransport.STATE_ENDED
        private const val IDLE = PlayerTransport.STATE_IDLE
    }

    private fun await(timeoutMs: Long = 8_000, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(5)
        }
        return condition()
    }

    /** Среднеквадратичный уровень захваченного отрезка кадров. */
    private fun rms(bridge: FakeAudioOutputBridge, from: Long, frames: Int): Double {
        var sum = 0.0
        for (i in 0 until frames) {
            val value = bridge.captured(from + i)
            sum += value * value
        }
        return sqrt(sum / frames)
    }

    /** Проверяет, что вокруг стыка (около кадра [at]) нет провалов звука. */
    private fun assertNoGap(bridge: FakeAudioOutputBridge, at: Long, rate: Int) {
        val window = rate / 100 // 10 мс
        var start = at - rate / 5
        val end = at + rate / 5
        while (start + window <= end) {
            val level = rms(bridge, start, window)
            assertTrue(level > 0.15, "провал звука около кадра $start: уровень $level")
            start += window / 2
        }
    }

    @Test
    fun `prepare and play reach READY then ENDED with the real duration`() {
        val harness = PlayerTestHarness()
        try {
            val track = harness.add("a", 2)
            harness.player.setMediaItems(listOf(track), 0, 0L)
            assertEquals(IDLE, harness.player.playbackState)
            harness.player.prepare()
            harness.player.play()
            assertTrue(await { harness.player.isPlaying && harness.player.playbackState == READY }, "не начал играть")
            assertEquals(2000L, harness.player.duration)
            assertEquals(track, harness.player.currentMediaItem)
            assertTrue(await { harness.player.playbackState == ENDED }, "не дошёл до конца")
            assertTrue(harness.recorder.errors.isEmpty(), "ошибки: ${harness.recorder.errors}")
            assertTrue(abs(harness.player.currentPosition - 2000L) <= 10, "позиция в конце ${harness.player.currentPosition}")
            val states = harness.recorder.states
            assertTrue(states.containsAll(listOf(BUFFERING, READY, ENDED)), "состояния: $states")
            assertEquals(listOf(("a" to PlayerTransport.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)), harness.recorder.transitions)
        } finally {
            harness.release()
        }
    }

    @Test
    fun `pause freezes the position and play continues from it`() {
        val harness = PlayerTestHarness(timeScale = 4.0)
        try {
            harness.player.setMediaItems(listOf(harness.add("long", 20)), 0, 0L)
            harness.player.prepare()
            harness.player.play()
            assertTrue(await { harness.player.currentPosition >= 1000L }, "позиция ${harness.player.currentPosition}")
            harness.player.pause()
            val paused = harness.player.currentPosition
            Thread.sleep(250)
            assertEquals(paused, harness.player.currentPosition)
            assertTrue(!harness.player.isPlaying)
            assertEquals(READY, harness.player.playbackState)
            harness.player.play()
            assertTrue(await { harness.player.currentPosition > paused + 60L }, "не продолжил с $paused")
            assertTrue(harness.player.currentPosition < paused + 700L, "перепрыгнул: ${harness.player.currentPosition} после $paused")
        } finally {
            harness.release()
        }
    }

    @Test
    fun `seek inside the back buffer is instant and never buffers`() {
        val harness = PlayerTestHarness()
        try {
            harness.player.setMediaItems(listOf(harness.add("long", 20)), 0, 0L)
            harness.player.prepare()
            harness.player.play()
            assertTrue(await { harness.player.currentPosition >= 3000L }, "позиция ${harness.player.currentPosition}")
            val mark = harness.recorder.states.size
            harness.player.seekTo(1500L)
            // место ещё в буфере: новый голос на той же деке, позиция сразу новая
            assertEquals(1500L, harness.player.currentPosition)
            assertTrue(harness.player.isPlaying)
            Thread.sleep(120)
            assertTrue(harness.player.currentPosition > 1500L, "позиция ${harness.player.currentPosition}")
            assertTrue(harness.player.currentPosition < 4000L, "позиция ${harness.player.currentPosition}")
            assertTrue(harness.recorder.statesAfter(mark).none { it == BUFFERING }, "была загрузка: ${harness.recorder.statesAfter(mark)}")
            assertTrue(harness.recorder.discontinuities.any { it.second == 1500L && it.third == PlayerTransport.DISCONTINUITY_REASON_SEEK })
            assertEquals(1, harness.bridge.openCount)
        } finally {
            harness.release()
        }
    }

    @Test
    fun `seek outside the back buffer crossfades through the second deck without a gap`() {
        val harness = PlayerTestHarness()
        try {
            harness.player.setMediaItems(listOf(harness.add("long", 20)), 0, 0L)
            harness.player.prepare()
            harness.player.play()
            assertTrue(await { harness.player.currentPosition >= 12_000L }, "позиция ${harness.player.currentPosition}")
            harness.player.seekTo(1000L)
            // пока вторая дека готовится, продолжают звучать старое место, а позиция отвечает целью
            assertEquals(1000L, harness.player.currentPosition)
            assertTrue(await { harness.recorder.discontinuities.any { it.second == 1000L } }, "переход не состоялся")
            assertTrue(harness.player.isPlaying)
            val handedOver = harness.bridge.writtenFrames()
            assertTrue(await { harness.player.currentPosition > 1500L }, "не играет после перехода")
            assertNoGap(harness.bridge, handedOver, RATE)
            assertTrue(harness.recorder.errors.isEmpty())
        } finally {
            harness.release()
        }
    }

    @Test
    fun `the next track takes over seamlessly and the queue ends`() {
        val harness = PlayerTestHarness(timeScale = 4.0)
        try {
            harness.player.setMediaItems(listOf(harness.add("a", 2), harness.add("b", 2)), 0, 0L)
            harness.player.prepare()
            harness.player.play()
            assertTrue(await { harness.recorder.transitions.any { it.first == "b" } }, "перехода на b нет: ${harness.recorder.transitions}")
            assertTrue(harness.player.isPlaying, "после стыка не играет")
            val spliced = harness.bridge.writtenFrames()
            assertTrue(await { harness.bridge.writtenFrames() > spliced + RATE / 5 }, "звук не пошёл после стыка")
            assertNoGap(harness.bridge, spliced, RATE)
            assertTrue(await { harness.player.playbackState == ENDED }, "не дошёл до конца")
            assertEquals(
                listOf("a" to PlayerTransport.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED, "b" to PlayerTransport.MEDIA_ITEM_TRANSITION_REASON_AUTO),
                harness.recorder.transitions
            )
            assertEquals(1, harness.bridge.openCount, "поток перезапускался на стыке одной частоты")
            assertFalse(harness.player.hasNextMediaItem())
            assertTrue(harness.player.hasPreviousMediaItem())
        } finally {
            harness.release()
        }
    }

    @Test
    fun `play after the end restarts the queue`() {
        val harness = PlayerTestHarness(timeScale = 4.0)
        try {
            harness.player.setMediaItems(listOf(harness.add("a", 1)), 0, 0L)
            harness.player.prepare()
            harness.player.play()
            assertTrue(await { harness.player.playbackState == ENDED }, "не дошёл до конца")
            harness.player.play()
            assertTrue(await { harness.player.isPlaying && harness.player.playbackState == READY }, "не перезапустился")
            assertTrue(harness.player.currentPosition < 700L, "позиция ${harness.player.currentPosition}")
            assertTrue(await { harness.player.playbackState == ENDED }, "не дошёл до конца второй раз")
        } finally {
            harness.release()
        }
    }

    @Test
    fun `repeat one restarts the track with the REPEAT reason`() {
        val harness = PlayerTestHarness(timeScale = 4.0)
        try {
            harness.player.setMediaItems(listOf(harness.add("a", 1)), 0, 0L)
            harness.player.repeatMode = PlayerTransport.REPEAT_MODE_ONE
            harness.player.prepare()
            harness.player.play()
            assertTrue(await { harness.recorder.transitions.any { it.second == PlayerTransport.MEDIA_ITEM_TRANSITION_REASON_REPEAT } }, "повтора нет")
            assertTrue(harness.player.isPlaying)
            assertTrue(harness.player.hasNextMediaItem())
            assertEquals(0, harness.player.currentMediaItemIndex)
            assertEquals(1, harness.bridge.openCount)
        } finally {
            harness.release()
        }
    }

    @Test
    fun `repeat all wraps around and ends only when turned off`() {
        val harness = PlayerTestHarness(timeScale = 6.0)
        try {
            harness.player.setMediaItems(listOf(harness.add("a", 1), harness.add("b", 1)), 0, 0L)
            harness.player.repeatMode = PlayerTransport.REPEAT_MODE_ALL
            harness.player.prepare()
            harness.player.play()
            assertTrue(await { harness.recorder.transitions.count { it.first == "a" } >= 2 }, "не завершился круг: ${harness.recorder.transitions}")
            assertTrue(await { harness.recorder.transitions.any { it.first == "b" && harness.player.currentMediaItemIndex == 1 } })
            harness.player.repeatMode = PlayerTransport.REPEAT_MODE_OFF
            assertTrue(await { harness.player.playbackState == ENDED }, "не закончился после снятия повтора")
            assertTrue(harness.recorder.transitions.all { it.second != PlayerTransport.MEDIA_ITEM_TRANSITION_REASON_REPEAT })
        } finally {
            harness.release()
        }
    }

    @Test
    fun `next track switches at once through the primed deck`() {
        val harness = PlayerTestHarness(timeScale = 4.0)
        try {
            harness.player.setMediaItems(listOf(harness.add("a", 2), harness.add("b", 2)), 0, 0L)
            harness.player.prepare()
            harness.player.play()
            assertTrue(await { harness.player.currentPosition >= 400L }, "позиция ${harness.player.currentPosition}")
            val mark = harness.recorder.states.size
            harness.player.seekToNextMediaItem()
            assertEquals(1, harness.player.currentMediaItemIndex)
            assertEquals(READY, harness.player.playbackState)
            assertTrue(harness.player.isPlaying)
            Thread.sleep(60)
            assertTrue(harness.recorder.statesAfter(mark).none { it == BUFFERING }, "была загрузка: ${harness.recorder.statesAfter(mark)}")
            assertTrue(await { harness.player.currentPosition > 100L && harness.player.currentPosition < 1500L })
            harness.player.seekToPreviousMediaItem()
            assertEquals(0, harness.player.currentMediaItemIndex)
            assertTrue(await { harness.player.isPlaying }, "не заиграл после перехода назад")
        } finally {
            harness.release()
        }
    }

    @Test
    fun `shuffle keeps the current item first and next follows the order`() {
        val harness = PlayerTestHarness(timeScale = 4.0)
        try {
            harness.player.setMediaItems(listOf(harness.add("a", 2), harness.add("b", 2), harness.add("c", 2)), 1, 0L)
            harness.player.prepare()
            harness.player.play()
            assertTrue(await { harness.player.playbackState == READY }, "не готов")
            harness.player.shuffleModeEnabled = true
            val order = harness.player.getPlaybackOrder()
            assertEquals(listOf(0, 1, 2), order.sorted())
            assertEquals(1, order.first())
            harness.player.seekToNextMediaItem()
            assertEquals(order[1], harness.player.currentMediaItemIndex)
            assertTrue(await { harness.player.isPlaying }, "не заиграл после перехода по порядку")
        } finally {
            harness.release()
        }
    }

    @Test
    fun `base rates are resampled into one stream while hires reopens the device`() {
        val harness = PlayerTestHarness(timeScale = 4.0)
        try {
            harness.player.setMediaItems(listOf(harness.add("a", 1), harness.add("k48", 1, 48_000)), 0, 0L)
            harness.player.prepare()
            harness.player.play()
            assertTrue(await { harness.player.currentMediaItemIndex == 1 && harness.player.playbackState == READY }, "не перешёл на 48 кГц")
            assertEquals(1, harness.bridge.openCount, "44.1↔48 кГц должны идти в одном потоке")
            assertTrue(await { harness.player.playbackState == ENDED })
        } finally {
            harness.release()
        }
        val hires = PlayerTestHarness(timeScale = 4.0)
        try {
            hires.player.setMediaItems(listOf(hires.add("a", 1), hires.add("hi", 1, 96_000)), 0, 0L)
            hires.player.prepare()
            hires.player.play()
            assertTrue(await { hires.player.currentMediaItemIndex == 1 && hires.player.playbackState == READY }, "не перешёл на 96 кГц")
            assertTrue(await { hires.bridge.openedRate == 96_000 }, "поток не перешёл на 96 кГц")
            assertEquals(2, hires.bridge.openCount)
            assertTrue(await { hires.player.playbackState == ENDED })
        } finally {
            hires.release()
        }
    }

    @Test
    fun `a primed mp3 starts from position zero without the encoder delay`() {
        val harness = PlayerTestHarness(timeScale = 4.0)
        try {
            harness.player.setMediaItems(listOf(harness.addFile("cbr", "tone_cbr.mp3"), harness.addFile("vbr", "tone_vbr.mp3")), 0, 0L)
            harness.player.prepare()
            harness.player.play()
            assertTrue(await { harness.recorder.transitions.any { it.first == "vbr" } }, "перехода на vbr нет")
            assertTrue(harness.player.currentPosition >= 0L, "позиция ${harness.player.currentPosition}")
            assertTrue(harness.player.currentPosition < 60L, "позиция ${harness.player.currentPosition}")
            assertTrue(await { harness.player.playbackState == ENDED }, "не дошёл до конца")
            assertEquals(1, harness.bridge.openCount)
        } finally {
            harness.release()
        }
    }

    @Test
    fun `a broken source reports an error and stops`() {
        val harness = PlayerTestHarness()
        try {
            harness.player.setMediaItems(listOf(harness.add("a", 1), TransportItem(mediaId = "x", uri = Uri.parse("mem://missing"))), 0, 0L)
            harness.player.prepare()
            harness.player.play()
            assertTrue(await { harness.player.playbackState == READY }, "первый трек не заиграл")
            // следующий не открывается: очередь перескакивает его и заканчивается без ошибки
            assertTrue(await { harness.player.playbackState == ENDED }, "не дошёл до конца: ${harness.player.playbackState}")
            assertTrue(harness.recorder.errors.isEmpty(), "ошибки: ${harness.recorder.errors}")

            harness.player.setMediaItems(listOf(TransportItem(mediaId = "x", uri = Uri.parse("mem://missing"))), 0, 0L)
            harness.player.prepare()
            assertTrue(await { harness.recorder.errors.isNotEmpty() }, "ошибка не сообщена")
            assertEquals(IDLE, harness.player.playbackState)
            assertTrue(!harness.player.isPlaying)
        } finally {
            harness.release()
        }
    }

    @Test
    fun `removing the current item continues with its neighbour`() {
        val harness = PlayerTestHarness(timeScale = 4.0)
        try {
            harness.player.setMediaItems(listOf(harness.add("a", 2), harness.add("b", 2), harness.add("c", 2)), 0, 0L)
            harness.player.prepare()
            harness.player.play()
            assertTrue(await { harness.player.playbackState == READY }, "не готов")
            harness.player.removeMediaItem(0)
            assertEquals(2, harness.player.mediaItemCount)
            assertEquals("b", harness.player.currentMediaItem?.mediaId)
            assertTrue(await { harness.player.isPlaying && harness.player.currentMediaItem?.mediaId == "b" }, "b не заиграл")
            harness.player.removeMediaItem(0)
            harness.player.removeMediaItem(0)
            assertEquals(0, harness.player.mediaItemCount)
            assertEquals(IDLE, harness.player.playbackState)
            assertTrue(!harness.player.isPlaying)
        } finally {
            harness.release()
        }
    }

    @Test
    fun `slow source goes BUFFERING and resumes when rebuffered`() {
        // запас вперёд невелик: устройству не нужно съедать пять секунд, чтобы догнать декодер
        val harness = PlayerTestHarness(tuning = EngineTuning(forwardBufferMs = 500))
        try {
            // при открытии FFmpeg читает около пяти секунд звука, поэтому медленным источник
            // становится дальше; читает он медленнее реального времени и до конца файла — устройство
            // обгоняет декодер при любой своей скорости быстрее ~1,2×
            harness.slowWindow = 600_000..Int.MAX_VALUE
            harness.slowDelayMs = 150
            val wav = chirpWav(8, RATE)
            harness.library["mem://slow"] = wav
            harness.player.setMediaItems(listOf(TransportItem(mediaId = "slow", uri = Uri.parse("mem://slow"))), 0, 0L)
            harness.player.prepare()
            harness.player.play()
            assertTrue(await { harness.player.playbackState == READY }, "не готов")
            assertTrue(await(20_000) { harness.recorder.states.count { it == BUFFERING } >= 2 },
                "недогрузка не замечена: ${harness.recorder.states}; устройством отдано ${harness.bridge.writtenFrames()} кадров")
            assertTrue(await { harness.player.playbackState == READY && harness.player.isPlaying }, "не возобновился после недогрузки")
            assertTrue(await(20_000) { harness.player.playbackState == ENDED }, "не дошёл до конца")
            assertTrue(harness.recorder.errors.isEmpty())
        } finally {
            harness.release()
        }
    }
}
