package com.myplayer.app

import android.content.Context
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.myplayer.app.audio.FfmpegVideoPlayer
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.shared.R as SharedR
import java.io.Closeable
import java.io.File

private const val TAG = "VideoDesktop"

/** Видео-скример лежит в ресурсах приложения и читается FFmpeg. */
actual fun screamerVideoResource(): Int = SharedR.raw.screamer

/**
 * Видео-ресурс на всё отведённое место: FFmpeg декодирует кадры под размер этого места,
 * звук идёт через выход движка. [onFinished] вызывается по окончании либо если видео не читается.
 */
@Composable
actual fun VideoResourcePlayer(rawResId: Int, onFinished: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val currentOnFinished by rememberUpdatedState(onFinished)
    // размер места известен после раскладки — под него масштабируются кадры
    BoxWithConstraints(modifier.background(Color.Black)) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        var playback by remember(rawResId) { mutableStateOf<VideoPlayback?>(null) }
        DisposableEffect(rawResId, width, height) {
            val started = VideoPlayback.open(context, rawResId, width, height) { currentOnFinished() }
            playback = started
            onDispose { started?.close() }
        }
        val frame = playback?.frame
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Видео" }) {
            val image = frame ?: return@Canvas
            drawImage(
                image = image,
                dstOffset = IntOffset(((size.width - image.width) / 2).toInt(), ((size.height - image.height) / 2).toInt()),
                dstSize = IntSize(image.width, image.height)
            )
        }
    }
}

/**
 * Воспроизведение видеофайла: поток декодирования выставляет кадры по меткам времени, звук —
 * через выход движка. По окончании вызывает [onFinished] в UI-потоке.
 */
internal class VideoPlayback private constructor(
    private val player: FfmpegVideoPlayer,
    private val clip: PcmClipOutput?,
    private val onFinished: () -> Unit
) : Closeable {
    /** Текущий кадр; null — пока не декодирован или воспроизведение остановлено. */
    var frame: ImageBitmap? by mutableStateOf(null)
        private set

    @Volatile
    private var closed = false
    private lateinit var thread: Thread

    override fun close() {
        if (closed) return
        closed = true
        frame = null
        clip?.release()
        if (::thread.isInitialized) {
            thread.interrupt()
            thread.join(2_000)
        }
        player.close()
    }

    private fun start() {
        val audio = player.info.audio
        clip?.let { output ->
            audio?.let {
                output.write(it.pcm)
                output.play()
            }
        }
        thread = Thread(::playLoop, "baka-video").apply {
            isDaemon = true
            start()
        }
    }

    private fun playLoop() {
        // кадр, опоздавший больше чем на длительность кадра, пропускается: картинка не должна отставать от звука
        val frameNanos = (1_000_000_000.0 / player.info.frameRate).toLong()
        val started = System.nanoTime()
        try {
            while (!closed) {
                val next = player.nextFrame() ?: break
                val dueNanos = next.ptsUs * 1_000L
                if (System.nanoTime() - started - dueNanos > frameNanos) continue
                val waitMillis = (dueNanos - (System.nanoTime() - started)) / 1_000_000
                if (waitMillis > 1) Thread.sleep(waitMillis - 1)
                if (closed) break
                frame = next.image
            }
            // звук может быть длиннее последнего кадра — доигрывается до конца дорожки
            val endNanos = player.info.endUs * 1_000L
            while (!closed && System.nanoTime() - started < endNanos) Thread.sleep(10)
        } catch (e: Throwable) {
            if (!closed) Log.w(TAG, "Воспроизведение видео прервано", e)
        } finally {
            if (!closed) AndroidCompatEnv.runOnMain { onFinished() }
        }
    }

    /** Открывает видео-ресурс и запускает воспроизведение; null — видео не читается ([onFinished] уже вызван). */
    companion object {
        fun open(context: Context, rawResId: Int, maxWidth: Int, maxHeight: Int, onFinished: () -> Unit): VideoPlayback? {
            if (rawResId == 0 || maxWidth <= 0 || maxHeight <= 0) {
                onFinished()
                return null
            }
            return runCatching {
                val player = FfmpegVideoPlayer.open(cachedVideo(context, rawResId), maxWidth, maxHeight)
                val clip = player.info.audio?.let { pcmClipOutput(it.sampleRate, it.channels, it.pcm.size) }
                VideoPlayback(player, clip, onFinished).also { it.start() }
            }.onFailure { Log.w(TAG, "Видео-ресурс не воспроизводится", it) }
                .getOrElse {
                    onFinished()
                    null
                }
        }

        /** Ресурс извлекается в кэш (и переиспользуется, пока размер совпадает): FFmpeg читает файл. */
        private fun cachedVideo(context: Context, rawResId: Int): File {
            // FFmpeg узнаёт формат по содержимому, поэтому расширение не важно
            val file = File(context.cacheDir, "video/video_$rawResId.bin")
            val bytes = context.resources.openRawResource(rawResId).use { it.readBytes() }
            if (!file.isFile || file.length() != bytes.size.toLong()) {
                file.parentFile?.mkdirs()
                file.writeBytes(bytes)
            }
            return file
        }
    }
}
