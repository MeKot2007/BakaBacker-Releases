package com.myplayer.app

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Rect
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack as PlatformAudioTrack
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import com.myplayer.app.shared.R as SharedR
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Системные возможности общего интерфейса на Android (см. SystemIntegration.kt в jvmSharedMain). */

/**
 * Удаление файлов треков: Android 11+ показывает системный запрос согласия сразу на все файлы,
 * Android 10 удаляет по файлу и при RecoverableSecurityException спрашивает систему на каждый.
 */
@Composable
actual fun rememberTrackDeleter(onDeleted: (Set<Long>) -> Unit, onFailed: (message: String) -> Unit): TrackDeleter {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnDeleted by rememberUpdatedState(onDeleted)
    val currentOnFailed by rememberUpdatedState(onFailed)
    // файлы, ждущие ответа системы, и остаток очереди после запроса на отдельный файл
    var pendingSystemDeleteTracks by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }
    var remainingLegacyQueue by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }
    lateinit var runLegacyDeleteQueue: (List<AudioTrack>) -> Unit

    val systemDeleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val tracksToFinish = pendingSystemDeleteTracks
        val restQueue = remainingLegacyQueue
        pendingSystemDeleteTracks = emptyList()
        remainingLegacyQueue = emptyList()

        if (result.resultCode == Activity.RESULT_OK && tracksToFinish.isNotEmpty()) {
            if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                scope.launch {
                    val deletedIds = withContext(Dispatchers.IO) { deleteFiles(context, tracksToFinish) }
                    if (deletedIds.isNotEmpty()) currentOnDeleted(deletedIds)
                    if (restQueue.isNotEmpty()) runLegacyDeleteQueue(restQueue)
                }
            } else {
                currentOnDeleted(tracksToFinish.mapTo(HashSet()) { it.id })
            }
        }
    }

    runLegacyDeleteQueue = { targets ->
        scope.launch {
            val deletedIds = mutableSetOf<Long>()
            var recoverableSender: IntentSender? = null
            var recoverableTrack: AudioTrack? = null
            var tailTracks: List<AudioTrack> = emptyList()

            withContext(Dispatchers.IO) {
                for (index in targets.indices) {
                    val track = targets[index]
                    try {
                        if (context.contentResolver.delete(track.uri, null, null) > 0) deletedIds.add(track.id)
                    } catch (e: SecurityException) {
                        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                            recoverableSender = e.userAction.actionIntent.intentSender
                            recoverableTrack = track
                            tailTracks = if (index + 1 < targets.size) targets.subList(index + 1, targets.size) else emptyList()
                            break
                        }
                    } catch (_: Exception) { }
                }
            }

            if (deletedIds.isNotEmpty()) currentOnDeleted(deletedIds)
            val sender = recoverableSender
            val recTrack = recoverableTrack
            if (sender != null && recTrack != null) {
                pendingSystemDeleteTracks = listOf(recTrack)
                remainingLegacyQueue = tailTracks
                systemDeleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
            }
        }
    }

    return remember(systemDeleteLauncher) {
        object : TrackDeleter {
            override val asksSystem: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

            override fun delete(targets: List<AudioTrack>) {
                if (targets.isEmpty()) return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    runCatching {
                        val pi = MediaStore.createDeleteRequest(context.contentResolver, targets.map { it.uri })
                        pendingSystemDeleteTracks = targets
                        systemDeleteLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                    }.onFailure {
                        pendingSystemDeleteTracks = emptyList()
                        currentOnFailed("Не удалось запросить удаление")
                    }
                } else {
                    runLegacyDeleteQueue(targets)
                }
            }
        }
    }
}

/** Удаляет файлы по URI и возвращает id успешно удалённых. */
private fun deleteFiles(context: Context, tracks: List<AudioTrack>): Set<Long> {
    val done = mutableSetOf<Long>()
    for (track in tracks) {
        runCatching { if (context.contentResolver.delete(track.uri, null, null) > 0) done.add(track.id) }
    }
    return done
}

actual fun pcmClipOutput(sampleRate: Int, channels: Int, samples: Int): PcmClipOutput? = runCatching {
    val track = PlatformAudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .setAudioFormat(
            AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(if (channels >= 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO)
                .build()
        )
        .setBufferSizeInBytes(samples * 2)
        .setTransferMode(PlatformAudioTrack.MODE_STATIC)
        .build()
    object : PcmClipOutput {
        override fun write(pcm: ShortArray) {
            track.write(pcm, 0, pcm.size)
        }

        override fun play() {
            track.play()
        }

        override fun stop() {
            track.stop()
        }

        override fun release() {
            track.release()
        }
    }
}.getOrNull()

actual fun screamerVideoResource(): Int = SharedR.raw.screamer

/** Как на телефоне: чёрный экран «Выключение...», после которого приложение закрывается. */
actual fun fakeShutdownStyle(): FakeShutdownStyle =
    FakeShutdownStyle(closesApplication = true, background = Color.Black, caption = "Выключение...")

@Suppress("DEPRECATION")
@Composable
actual fun VideoResourcePlayer(rawResId: Int, onFinished: () -> Unit, modifier: Modifier) {
    val currentOnFinished by rememberUpdatedState(onFinished)
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val container = FrameLayout(ctx).apply {
                setBackgroundColor(android.graphics.Color.BLACK)
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            val videoView = VideoView(ctx).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER
                )
                setVideoURI(Uri.parse("android.resource://${ctx.packageName}/$rawResId"))
                setOnPreparedListener { mp ->
                    mp.setVolume(1f, 1f)
                    mp.isLooping = false
                    mp.start()
                }
                setOnCompletionListener {
                    currentOnFinished()
                }
                setOnErrorListener { _, _, _ ->
                    currentOnFinished()
                    true
                }
            }
            container.addView(videoView)
            container
        }
    )
}

actual fun systemMediaVolume(context: Context): SystemMediaVolume? {
    val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
    return object : SystemMediaVolume {
        override fun current(): Int =
            runCatching { manager.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(-1)

        override fun max(): Int = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

        override fun set(volume: Int) {
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0)
        }
    }
}

actual suspend fun closeApplication(context: Context) {
    (context as? Activity)?.finishAndRemoveTask()
}

actual fun openSystemAudioOutputSwitcher(context: Context, openDriverDialog: () -> Unit) {
    // 1) Нативный системный переключатель вывода звука Android (Bluetooth / динамик / наушники / ЦАП)
    val mediaOutputIntent = Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG").apply {
        setPackage("com.android.systemui")
        putExtra("package_name", context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val openedMediaDialog = runCatching {
        context.startActivity(mediaOutputIntent)
        true
    }.getOrDefault(false)
    if (openedMediaDialog) return

    // 2) Запасной вариант — системная панель громкости/вывода Android 10+
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val openedPanel = runCatching {
            val panel = Intent(Settings.Panel.ACTION_VOLUME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(panel)
            true
        }.getOrDefault(false)
        if (openedPanel) return
    }

    // 3) Настройки Bluetooth; если и они не открылись — выбор устройства в самом приложении
    runCatching {
        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        openDriverDialog()
    }
}

actual fun shareContent(context: Context, title: String, text: String, files: List<Uri>) {
    runCatching {
        val intent = when {
            files.size == 1 -> {
                val uri = files.first()
                Intent(Intent.ACTION_SEND).apply {
                    type = context.contentResolver.getType(uri) ?: "audio/*"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    if (text.isNotBlank()) putExtra(Intent.EXTRA_TEXT, text)
                    clipData = ClipData.newUri(context.contentResolver, title, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            files.size > 1 -> {
                val clip = ClipData.newUri(context.contentResolver, title, files.first()).apply {
                    for (i in 1 until files.size) addItem(ClipData.Item(files[i]))
                }
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "audio/*"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(files))
                    if (text.isNotBlank()) putExtra(Intent.EXTRA_TEXT, text)
                    clipData = clip
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            else -> Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
        }
        context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }.onFailure {
        Toast.makeText(context, "Не удалось поделиться треком", Toast.LENGTH_SHORT).show()
    }
}

actual suspend fun extractAmbientColor(context: Context, albumArtUri: Uri): Int? = runCatching {
    val request = ImageRequest.Builder(context)
        .data(albumArtUri)
        .size(48, 48)
        .allowHardware(false)
        .build()
    val result = context.imageLoader.execute(request)
    val bitmap = result.drawable?.toBitmap(width = 48, height = 48) ?: return null
    var rSum = 0L; var gSum = 0L; var bSum = 0L; var weightSum = 0L
    val hsv = FloatArray(3)
    for (y in 0 until bitmap.height step 2) {
        for (x in 0 until bitmap.width step 2) {
            val px = bitmap.getPixel(x, y)
            if (android.graphics.Color.alpha(px) < 160) continue
            android.graphics.Color.colorToHSV(px, hsv)
            val sat = hsv[1]
            val v = hsv[2]
            if (v < 0.08f) continue
            val w = if (sat > 0.22f && v in 0.16f..0.94f) (1 + (sat * 8f).toInt()) else 1
            rSum += android.graphics.Color.red(px).toLong() * w
            gSum += android.graphics.Color.green(px).toLong() * w
            bSum += android.graphics.Color.blue(px).toLong() * w
            weightSum += w
        }
    }
    if (weightSum <= 0L) null else android.graphics.Color.rgb(
        (rSum / weightSum).toInt().coerceIn(0, 255),
        (gSum / weightSum).toInt().coerceIn(0, 255),
        (bSum / weightSum).toInt().coerceIn(0, 255)
    )
}.getOrNull()

/** Значки приложения переключаются activity-alias'ами лаунчера: включён только один. */
private val launcherIconAliases = mapOf(
    "DEFAULT" to "com.myplayer.app.LauncherDefault",
    "DJ_TETO" to "com.myplayer.app.LauncherDjTeto",
    "CHIBI_TETO" to "com.myplayer.app.LauncherChibiTeto"
)

actual fun currentLauncherIcon(context: Context): String {
    val pm = context.applicationContext.packageManager
    val pkg = context.packageName
    for ((key, alias) in launcherIconAliases) {
        val state = runCatching {
            pm.getComponentEnabledSetting(ComponentName(pkg, alias))
        }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return key
    }
    return "DEFAULT"
}

actual fun applyLauncherIcon(context: Context, iconKey: String): Boolean {
    val target = launcherIconAliases[iconKey] ?: return false
    if (currentLauncherIcon(context) == iconKey) return false
    return runCatching {
        val pm = context.applicationContext.packageManager
        val pkg = context.packageName
        // Сначала включаем новый alias, чтобы лаунчер не терял ярлык даже на мгновение
        pm.setComponentEnabledSetting(ComponentName(pkg, target), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        for (alias in launcherIconAliases.values) {
            if (alias != target) {
                pm.setComponentEnabledSetting(ComponentName(pkg, alias), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }
        }
        true
    }.getOrDefault(false)
}

actual fun launcherIconResource(iconKey: String): Int = when (iconKey) {
    "DJ_TETO" -> SharedR.mipmap.ic_launcher_dj_teto
    "CHIBI_TETO" -> SharedR.mipmap.ic_launcher_chibi_teto
    else -> SharedR.mipmap.ic_launcher
}

actual fun ComponentActivity.setDesktopWindow(width: Int, height: Int, iconResource: Int) = Unit

/** На Android окно будильника показывается поверх экрана блокировки системными флагами. */
actual fun ComponentActivity.setDesktopAlarmWindow() = Unit

/** Настройки платформы в диалоге будильника — только для Desktop; на Android остаётся карточка разрешений. */
@Composable
actual fun AlarmSystemSettings(context: Context): Boolean = false

/** Адаптивный значок рисуется слоями (108/72 с врезкой), как его видит лаунчер. */
@Composable
actual fun rememberLauncherIconPainter(mipmapRes: Int): Painter? {
    val context = LocalContext.current
    return remember(context, mipmapRes) {
        runCatching {
            val drawable = ContextCompat.getDrawable(context, mipmapRes)?.mutate() ?: return@runCatching null
            val bitmap = if (drawable is android.graphics.drawable.AdaptiveIconDrawable) {
                val size = 192
                val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                val full = (size * 108f / 72f).roundToInt()
                val inset = (full - size) / 2
                val layerBounds = Rect(-inset, -inset, size + inset, size + inset)
                drawable.background?.let { bg ->
                    bg.bounds = layerBounds
                    bg.draw(canvas)
                }
                drawable.foreground?.let { fg ->
                    fg.bounds = layerBounds
                    fg.draw(canvas)
                }
                bmp
            } else {
                drawable.toBitmap(width = 192, height = 192)
            }
            BitmapPainter(bitmap.asImageBitmap())
        }.getOrNull()
    }
}

@Composable
actual fun PlatformOverlays() = Unit

actual fun Modifier.desktopDropTarget(onDrop: (List<Uri>) -> Unit): Modifier = this
