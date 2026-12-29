package com.myplayer.app

import com.myplayer.app.audio.DesktopAudioEngine
import com.myplayer.app.audio.awaitPlayer
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.shared.R as SharedR
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Воспроизведение видео-ресурса без интерфейса: кадры декодируются, звук пишется в беззвучный
 * выход, по окончании сообщается [onFinished]. Настоящие колонки не задействованы.
 */
class VideoPlaybackTest {
    private companion object {
        const val APP = "BakaBackerVideoTest"
        val dataDir: File = Files.createTempDirectory("baka-video-playback-test").toFile()
        var platformStarted = false
    }

    private lateinit var dir: File

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("baka-video-playback").toFile()
        AndroidCompatEnv.init(appName = APP, dataDir = dataDir)
        val outputChanged = SilentAudio.install()
        if (!platformStarted || outputChanged) {
            startDesktopPlatform(appName = APP, dataDir = dataDir)
            platformStarted = true
        }
    }

    @AfterTest
    fun tearDown() {
        DesktopAudioEngine.useTestBridge(null)
        platformStarted = false
        dir.deleteRecursively()
    }

    @Test
    fun `screamer shows frames sounds into the silent output and reports the end`() {
        val context = AndroidCompatEnv.appContext!!
        assertSame(SilentAudio.bridge, DesktopAudioEngine.bridge, "проверки не должны звучать")
        val streamsBefore = SilentAudio.streams
        val finished = CountDownLatch(1)
        val playback = assertNotNull(
            VideoPlayback.open(context, SharedR.raw.screamer, 1180, 760) { finished.countDown() },
            "скример должен открыться"
        )
        val started = System.nanoTime()
        try {
            assertTrue(awaitPlayer(timeoutMs = 10_000) { playback.frame != null }, "кадры не показываются")
            val first = playback.frame!!
            assertEquals(1180, first.width)
            assertEquals(664, first.height)
            // звук ролика ушёл в подставное устройство, а не на колонки
            assertTrue(awaitPlayer(timeoutMs = 10_000) { finished.await(5, TimeUnit.MILLISECONDS) }, "окончание не сообщено")
            assertTrue(SilentAudio.streams > streamsBefore, "звук ролика должен уйти в беззвучный выход")
            val elapsedMs = (System.nanoTime() - started) / 1_000_000
            assertTrue(elapsedMs in 2_600..8_000, "ролик длится 2,8 с, получилось $elapsedMs мс")
        } finally {
            playback.close()
        }
        assertNull(playback.frame, "после закрытия кадр сбрасывается")
    }

    @Test
    fun `missing resource reports the end at once`() {
        var reported = 0
        assertNull(VideoPlayback.open(AndroidCompatEnv.appContext!!, 0, 100, 100) { reported++ })
        assertEquals(1, reported)
        assertNull(VideoPlayback.open(AndroidCompatEnv.appContext!!, SharedR.raw.screamer, 0, 100) { reported++ })
        assertEquals(2, reported)
    }
}
