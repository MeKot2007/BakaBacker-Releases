package com.myplayer.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Uris
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.myplayer.app.shared.R as SharedR
import com.myplayer.app.compat.audio.CompatAudioBackendRegistry
import com.myplayer.app.compat.audio.PcmSink
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.system.exitProcess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Системные возможности общего интерфейса на Desktop (см. SystemIntegration.kt в jvmSharedMain). */

private const val TAG = "SystemDesktop"
private const val UI_PREFS = "baka_backer_ui_prefs"
private const val KEY_LAUNCHER_ICON = "launcher_icon"

/** Файлы пользователя на Desktop доступны сразу: удаление идёт без системного запроса согласия. */
@Composable
actual fun rememberTrackDeleter(onDeleted: (Set<Long>) -> Unit, onFailed: (message: String) -> Unit): TrackDeleter {
    val scope = rememberCoroutineScope()
    val currentOnDeleted by rememberUpdatedState(onDeleted)
    return remember {
        object : TrackDeleter {
            override val asksSystem: Boolean = false

            override fun delete(targets: List<AudioTrack>) {
                scope.launch {
                    val deletedIds = withContext(Dispatchers.IO) {
                        val done = mutableSetOf<Long>()
                        for (track in targets) {
                            // файл мог уже исчезнуть из папки
                            val file = Uris.toFileOrNull(track.uri) ?: continue
                            runCatching { if (file.delete()) done.add(track.id) }
                        }
                        done
                    }
                    if (deletedIds.isNotEmpty()) currentOnDeleted(deletedIds)
                }
            }
        }
    }
}

/** Короткий фрагмент звучит через выход движка — как MediaPlayer и SoundPool общего кода. */
actual fun pcmClipOutput(sampleRate: Int, channels: Int, samples: Int): PcmClipOutput? =
    CompatAudioBackendRegistry.current.openOutput(sampleRate, channels)?.let { sink -> EnginePcmClip(sink, channels) }

private class EnginePcmClip(private val sink: PcmSink, private val channels: Int) : PcmClipOutput {
    private val buffer = ByteArrayOutputStream()

    @Volatile
    private var stopped = false

    private var thread: Thread? = null

    override fun write(pcm: ShortArray) {
        val bytes = ByteArray(pcm.size * 2)
        for (i in pcm.indices) {
            bytes[2 * i] = pcm[i].toByte()
            bytes[2 * i + 1] = (pcm[i].toInt() ushr 8).toByte()
        }
        synchronized(buffer) { buffer.write(bytes) }
    }

    override fun play() {
        stopped = false
        sink.start()
        thread = Thread(::playLoop, "baka-sound-clip").apply {
            isDaemon = true
            start()
        }
    }

    private fun playLoop() {
        try {
            val bytes = synchronized(buffer) { buffer.toByteArray() }
            val pcm = ShortArray(bytes.size / 2) {
                ((bytes[2 * it].toInt() and 0xFF) or (bytes[2 * it + 1].toInt() shl 8)).toShort()
            }
            var offset = 0
            while (!stopped && offset + channels <= pcm.size) {
                val frames = minOf(1024, (pcm.size - offset) / channels)
                val written = sink.writeInterleaved(pcm, offset, frames)
                if (written <= 0) break
                offset += written * channels
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Короткий звук не воспроизведён", e)
        } finally {
            // закрытие доигрывает записанное, если звук не остановили
            sink.close()
        }
    }

    override fun stop() {
        stopped = true
        runCatching { sink.flush() }
    }

    override fun release() {
        stopped = true
        thread?.let { runCatching { it.join(500) } }
        runCatching { sink.close() }
    }
}

/** Громкостью тракта на Desktop управляет движок приложения, системную медиагромкость плеер не трогает. */
actual fun systemMediaVolume(context: Context): SystemMediaVolume? = null

actual suspend fun closeApplication(context: Context): Unit = com.myplayer.app.system.DesktopShell.exit()

/** Системного переключателя вывода нет: устройство выбирается в диалоге Hi-Fi драйвера. */
actual fun openSystemAudioOutputSwitcher(context: Context, openDriverDialog: () -> Unit) = openDriverDialog()

/** Диалога «Поделиться» на ПК нет: текст и пути файлов копируются в буфер обмена. */
actual fun shareContent(context: Context, title: String, text: String, files: List<Uri>) {
    val paths = files.mapNotNull { Uris.toFileOrNull(it)?.absolutePath }
    val content = (listOf(text) + paths).filter { it.isNotBlank() }.joinToString("\n")
    val copied = runCatching {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: throw IllegalStateException("буфер обмена недоступен")
        manager.setPrimaryClip(ClipData.newPlainText(title, content))
    }.isSuccess
    Toast.makeText(
        context,
        if (copied) "Скопировано в буфер обмена" else "Не удалось поделиться треком",
        Toast.LENGTH_SHORT
    ).show()
}

actual suspend fun extractAmbientColor(context: Context, albumArtUri: Uri): Int? = runCatching {
    val request = ImageRequest.Builder(context)
        .data(albumArtUri)
        .size(48, 48)
        .allowHardware(false)
        .build()
    val bitmap = (context.imageLoader.execute(request) as? SuccessResult)?.imageBitmap ?: return null
    val pixels = bitmap.toPixelMap()
    var rSum = 0L; var gSum = 0L; var bSum = 0L; var weightSum = 0L
    for (y in 0 until pixels.height step 2) {
        for (x in 0 until pixels.width step 2) {
            val color = pixels[x, y]
            if (color.alpha < 160f / 255f) continue
            val value = max(color.red, max(color.green, color.blue))
            val saturation = if (value <= 0f) 0f else (value - min(color.red, min(color.green, color.blue))) / value
            if (value < 0.08f) continue
            val weight = if (saturation > 0.22f && value in 0.16f..0.94f) (1 + (saturation * 8f).toInt()) else 1
            rSum += (color.red * 255f).roundToInt().toLong() * weight
            gSum += (color.green * 255f).roundToInt().toLong() * weight
            bSum += (color.blue * 255f).roundToInt().toLong() * weight
            weightSum += weight
        }
    }
    if (weightSum <= 0L) null else android.graphics.Color.rgb(
        (rSum / weightSum).toInt().coerceIn(0, 255),
        (gSum / weightSum).toInt().coerceIn(0, 255),
        (bSum / weightSum).toInt().coerceIn(0, 255)
    )
}.getOrNull()

actual fun currentLauncherIcon(context: Context): String =
    context.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE).getString(KEY_LAUNCHER_ICON, null) ?: "DEFAULT"

/** Выбор запоминается; за ним следуют значки окна, трея и ярлыка. */
actual fun applyLauncherIcon(context: Context, iconKey: String): Boolean {
    if (iconKey !in setOf("DEFAULT", "DJ_TETO", "CHIBI_TETO") || currentLauncherIcon(context) == iconKey) return false
    context.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LAUNCHER_ICON, iconKey).apply()
    com.myplayer.app.compat.AndroidCompatEnv.updateWindowIcon(MainActivity::class.java, launcherIconResource(iconKey))
    com.myplayer.app.system.DesktopShell.iconTick.value++
    com.myplayer.app.system.DesktopShortcuts.applyLauncherIcon(context, iconKey)
    return true
}

actual fun launcherIconResource(iconKey: String): Int = when (iconKey) {
    "DJ_TETO" -> SharedR.mipmap.ic_launcher_dj_teto
    "CHIBI_TETO" -> SharedR.mipmap.ic_launcher_chibi_teto
    else -> SharedR.mipmap.ic_launcher
}

actual fun ComponentActivity.setDesktopWindow(width: Int, height: Int, iconResource: Int) {
    // ComponentHost читает параметры при показе окна — после setContent в onCreate
    (this as? Activity)?.apply {
        desktopWindowWidth = width
        desktopWindowHeight = height
        desktopWindowIconResource = iconResource
    }
}

actual fun ComponentActivity.setDesktopAlarmWindow() {
    // полный экран открывается без рамки и всегда поверх остальных окон (см. ComponentHost.windowSpec)
    (this as? Activity)?.desktopWindowFullScreen = true
}

@Composable
actual fun AlarmSystemSettings(context: Context): Boolean {
    com.myplayer.app.system.DesktopAlarmSettings(context)
    return true
}

@Composable
actual fun rememberLauncherIconPainter(mipmapRes: Int): Painter? = painterResource(mipmapRes)

/**
 * Экран «завершения работы» пасхалки в стиле системы: Windows показывает синий экран
 * с завитком, Linux — чёрный; после него плеер возвращается (по таймеру или Esc).
 */
actual fun fakeShutdownStyle(): FakeShutdownStyle {
    val windows = System.getProperty("os.name")?.contains("Windows", ignoreCase = true) == true
    return if (windows) {
        FakeShutdownStyle(closesApplication = false, background = Color(0xFF0067C0), caption = "Завершение работы")
    } else {
        FakeShutdownStyle(closesApplication = false, background = Color.Black, caption = "Выключение...")
    }
}
