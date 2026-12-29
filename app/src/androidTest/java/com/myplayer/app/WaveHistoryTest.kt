package com.myplayer.app

import android.net.Uri
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@UnstableApi
@RunWith(AndroidJUnit4::class)
class WaveHistoryTest {
    private val songs = List(180) { i -> TransportItem("t$i", Uri.parse("file:///song$i.mp3")) }

    private fun withPlayer(block: (ExoPlayer, Media3PlayerTransport) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var failure: Throwable? = null
        instrumentation.runOnMainSync {
            failure = runCatching {
                val player = ExoPlayer.Builder(instrumentation.targetContext).build()
                try {
                    val transport = Media3PlayerTransport(player)
                    transport.addListener(object : PlayerTransport.Listener {})
                    transport.setMediaItems(songs.take(120), 110, 1500L)
                    block(player, transport)
                } finally {
                    player.release()
                }
            }.exceptionOrNull()
        }
        failure?.let { throw it }
    }

    @Test fun archivedQueueRemainsAddressableAndPreservesCurrentPosition() = withPlayer { player, queue ->
        queue.trimWaveHistory(songs::get)
        assertEquals(58, player.mediaItemCount)
        assertEquals(120, queue.mediaItemCount)
        assertEquals(110, queue.currentMediaItemIndex)
        assertEquals(1500L, queue.currentPosition)
        assertEquals("t110", queue.currentMediaItem?.mediaId)
        queue.addMediaItems(songs.drop(120))
        queue.seekTo(168, 500L)
        queue.trimWaveHistory(songs::get)
        assertEquals(60, player.mediaItemCount)
        assertEquals(songs.indices.toList(), queue.getPlaybackOrder())
        assertEquals(songs.map { it.mediaId }, songs.indices.map { queue.getMediaItemAt(it).mediaId })
        queue.seekTo(2, 300L)
        assertEquals(180, player.mediaItemCount)
        assertEquals("t2", queue.currentMediaItem?.mediaId)
        assertEquals(300L, queue.currentPosition)
    }

    @Test fun controllerAndPlaybackServiceKeepTheSameSong() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val ctx = instrumentation.targetContext
        val connected = java.util.concurrent.CountDownLatch(1)
        lateinit var connection: PlaybackConnection
        lateinit var transport: PlayerTransport
        instrumentation.runOnMainSync {
            connection = AppPlatform.current.connectPlaybackTransport(ctx) { controller ->
                if (controller != null) transport = controller
                connected.countDown()
            }
        }
        fun onMain(block: () -> Unit) {
            var failure: Throwable? = null
            instrumentation.runOnMainSync { failure = runCatching(block).exceptionOrNull() }
            failure?.let { throw it }
        }
        try {
            assertTrue(connected.await(20, java.util.concurrent.TimeUnit.SECONDS))
            onMain {
                transport.addListener(object : PlayerTransport.Listener {})
                transport.setMediaItems(songs, 165, 0)
                assertEquals(180, transport.mediaItemCount)
                transport.trimWaveHistory(songs::get)
                assertEquals(165, transport.currentMediaItemIndex)
                assertEquals("t165", transport.currentMediaItem?.mediaId)
            }
            // Проверяем состояние сеанса через независимый контроллер после обработки команд сервисом.
            val token = androidx.media3.session.SessionToken(ctx, android.content.ComponentName(ctx, PlaybackService::class.java))
            val observer = androidx.media3.session.MediaController.Builder(ctx, token)
                .setApplicationLooper(android.os.Looper.getMainLooper()).buildAsync()
            try {
                val player = observer.get(20, java.util.concurrent.TimeUnit.SECONDS)
                fun awaitSong(count: Int, id: String) {
                    repeat(100) {
                        var ready = false
                        onMain { ready = player.mediaItemCount == count && player.currentMediaItem?.mediaId == id }
                        if (ready) return
                        Thread.sleep(50)
                    }
                    onMain {
                        assertEquals(count, player.mediaItemCount)
                        assertEquals(id, player.currentMediaItem?.mediaId)
                    }
                }
                awaitSong(63, "t165")
                onMain {
                    assertEquals(180, transport.mediaItemCount)
                    transport.seekTo(12, 0L)
                    assertEquals("t12", transport.currentMediaItem?.mediaId)
                }
                awaitSong(180, "t12")
            } finally {
                onMain { androidx.media3.session.MediaController.releaseFuture(observer) }
            }
        } finally {
            onMain { connection.close() }
        }
    }

    @Test fun shuffleAndRepeatRestoreHistoryAndResetClearsIt() = withPlayer { player, queue ->
        queue.trimWaveHistory(songs::get)
        queue.shuffleModeEnabled = true
        assertEquals(120, player.mediaItemCount)
        assertEquals((0 until 120).toSet(), queue.getPlaybackOrder().toSet())
        queue.trimWaveHistory(songs::get)
        assertEquals(120, player.mediaItemCount)
        queue.shuffleModeEnabled = false
        queue.trimWaveHistory(songs::get)
        queue.repeatMode = Player.REPEAT_MODE_ALL
        assertEquals(120, player.mediaItemCount)
        queue.repeatMode = Player.REPEAT_MODE_OFF
        queue.trimWaveHistory(songs::get)
        queue.removeMediaItem(0)
        assertEquals(119, queue.mediaItemCount)
        assertEquals(109, queue.currentMediaItemIndex)
        assertEquals("t1", queue.getMediaItemAt(0).mediaId)
        queue.setMediaItems(songs.take(2), 0, 0)
        assertEquals(2, queue.mediaItemCount)
        assertEquals("t0", queue.currentMediaItem?.mediaId)
    }
}
