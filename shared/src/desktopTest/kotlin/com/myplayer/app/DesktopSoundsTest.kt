package com.myplayer.app

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import com.myplayer.app.audio.DesktopAudioEngine
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.shared.R as SharedR
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Короткие звуки приложения на Desktop (как их запускает общий код): мемный звук из ресурсов
 * через MediaPlayer и синтезированный клип через выход движка. Звук уходит в беззвучный выход.
 */
class DesktopSoundsTest {
    private companion object {
        const val APP = "BakaBackerSoundsTest"
        val dataDir: File = Files.createTempDirectory("baka-sounds-test").toFile()
        var platformStarted = false
    }

    @BeforeTest
    fun setUp() {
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
    }

    @Test
    fun `meme sound from resources plays through MediaPlayer`() {
        assertSame(SilentAudio.bridge, DesktopAudioEngine.bridge, "проверки не должны звучать")
        val streamsBefore = SilentAudio.streams
        val player = MediaPlayer()
        player.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        // как делает MemeSoundPlayer: дескриптор ресурса закрывается сразу после setDataSource
        (AndroidCompatEnv.appContext as Context).resources.openRawResourceFd(SharedR.raw.meme_sound).use { afd ->
            player.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
        }
        player.prepare()
        player.start()
        val played = SilentAudio.awaitNewStream(streamsBefore, frames = 1_024)
        player.release()
        assertTrue(played, "звук ресурса должен дойти до выхода")
    }

    @Test
    fun `synth clip plays through the engine output`() {
        val streamsBefore = SilentAudio.streams
        val clip = pcmClipOutput(44_100, 1, 4_410) ?: throw AssertionError("выход для короткого звука не открылся")
        clip.write(ShortArray(4_410) { 1_000 })
        clip.play()
        val played = SilentAudio.awaitNewStream(streamsBefore, frames = 1_024)
        clip.release()
        assertTrue(played, "короткий звук должен дойти до выхода")
    }
}
