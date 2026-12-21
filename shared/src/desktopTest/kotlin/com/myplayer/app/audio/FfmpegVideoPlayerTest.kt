package com.myplayer.app.audio

import android.content.Context
import androidx.compose.ui.graphics.toPixelMap
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.shared.R as SharedR
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Видео-скример (res/raw/screamer.mp4: H.264 1920×1080, 30 кадров/с, AAC 44,1 кГц стерео, 2,8 с)
 * читается FFmpeg: кадры масштабируются под окно, звук превращается в PCM. Звук никуда не выводится.
 */
class FfmpegVideoPlayerTest {
    private lateinit var dir: File

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("baka-video-test").toFile()
        AndroidCompatEnv.init(dataDir = dir)
    }

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    /** Ресурс приложения на диске — так его читает плеер. */
    private fun resourceFile(name: String, resId: Int): File =
        File(dir, name).apply { writeBytes(Context().resources.openRawResource(resId).readBytes()) }

    @Test
    fun `screamer is opened and fitted into the window`() {
        FfmpegVideoPlayer.open(resourceFile("screamer.mp4", SharedR.raw.screamer), 1180, 760).use { player ->
            assertEquals(1920, player.info.sourceWidth)
            assertEquals(1080, player.info.sourceHeight)
            // вписан в 1180×760 с сохранением пропорций 16:9
            assertEquals(1180, player.info.width)
            assertEquals(664, player.info.height)
            assertEquals(30.0, player.info.frameRate, 0.01)
            assertTrue(player.info.durationUs in 2_700_000..2_800_000, "длительность ${player.info.durationUs} мкс")
            val audio = player.info.audio ?: throw AssertionError("в скримере должна быть звуковая дорожка")
            assertEquals(44_100, audio.sampleRate)
            assertEquals(2, audio.channels)
            // 2,79 с × 44100 × 2 канала ≈ 245 700 отсчётов
            assertTrue(audio.pcm.size in 235_000..255_000, "отсчётов звука ${audio.pcm.size}")
            assertTrue(audio.pcm.any { it != 0.toShort() }, "дорожка не должна быть тишиной")
            assertTrue(player.info.endUs >= audio.durationUs)
        }
    }

    @Test
    fun `frame is not enlarged beyond the source and keeps proportions`() {
        FfmpegVideoPlayer.open(resourceFile("screamer.mp4", SharedR.raw.screamer), 4096, 4096).use { player ->
            assertEquals(1920, player.info.width)
            assertEquals(1080, player.info.height)
        }
        FfmpegVideoPlayer.open(resourceFile("screamer.mp4", SharedR.raw.screamer), 640, 360).use { player ->
            assertEquals(640, player.info.width)
            assertEquals(360, player.info.height)
        }
    }

    @Test
    fun `every frame is decoded with rising timestamps and a visible picture`() {
        FfmpegVideoPlayer.open(resourceFile("screamer.mp4", SharedR.raw.screamer), 640, 360).use { player ->
            var count = 0
            var lastPts = -1L
            var visible = false
            while (true) {
                val frame = player.nextFrame() ?: break
                assertTrue(frame.ptsUs > lastPts, "метки времени должны расти: ${frame.ptsUs} после $lastPts")
                lastPts = frame.ptsUs
                assertTrue(frame.ptsUs <= player.info.durationUs, "кадр за пределами длительности: ${frame.ptsUs}")
                if (count == 20) {
                    // кадр №20 (≈0,67 с): на экране уже есть картинка, а не сплошной чёрный
                    val pixels = frame.image.toPixelMap()
                    visible = (0 until pixels.height step 8).any { y -> (0 until pixels.width step 8).any { x -> pixels[x, y].red > 0.15f } }
                }
                count++
            }
            assertEquals(83, count, "2,77 с × 30 кадров/с")
            assertTrue(visible, "кадр должен содержать изображение")
            // после конца файла кадров больше нет
            assertEquals(null, player.nextFrame())
            assertEquals(null, player.nextFrame())
        }
    }

    @Test
    fun `file without a video stream is refused`() {
        assertFailsWith<IOException>("аудиофайл не является видео") {
            FfmpegVideoPlayer.open(resourceFile("meme.mp3", SharedR.raw.meme_sound), 640, 360)
        }
        assertFailsWith<IOException>("нет такого файла") {
            FfmpegVideoPlayer.open(File(dir, "missing.mp4"), 640, 360)
        }
    }

    @Test
    fun `closing twice is safe`() {
        val player = FfmpegVideoPlayer.open(resourceFile("screamer.mp4", SharedR.raw.screamer), 320, 180)
        player.nextFrame()
        player.close()
        player.close()
    }
}
