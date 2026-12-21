@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)

package com.myplayer.app

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.dragData
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.myplayer.app.system.DesktopShell
import java.io.File

/**
 * Поверх общего экрана на Desktop — индикатор громкости: он появляется на клавиши ↑/↓ и M
 * (система не показывает свой) и гаснет сам.
 */
@Composable
actual fun PlatformOverlays() {
    val hud by DesktopShell.volumeHudState.collectAsState()
    val current = hud ?: return
    val foreground = MaterialTheme.colorScheme.inverseOnSurface
    // коробка без фона и без обработки касаний: индикатор не перекрывает элементы под собой
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Surface(
            modifier = Modifier.padding(top = 18.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.94f),
            shadowElevation = 8.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(volumeIcon(current.percent, current.muted), contentDescription = "Громкость", tint = foreground, modifier = Modifier.size(22.dp))
                LevelBar(
                    modifier = Modifier.width(110.dp).height(6.dp),
                    fraction = current.percent / 100f,
                    color = foreground,
                    track = foreground.copy(alpha = 0.22f)
                )
                Text("${current.percent}%", color = foreground, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Значок по уровню: без звука, тихо или громко. */
internal fun volumeIcon(percent: Int, muted: Boolean): ImageVector = when {
    muted || percent <= 0 -> Icons.Rounded.VolumeOff
    percent < 50 -> Icons.Rounded.VolumeDown
    else -> Icons.Rounded.VolumeUp
}

/** Статичная полоса уровня: без анимации, чтобы индикатор не держал перерисовку. */
@Composable
private fun LevelBar(modifier: Modifier, fraction: Float, color: Color, track: Color) {
    Box(modifier.clip(RoundedCornerShape(3.dp)).background(track)) {
        if (fraction > 0f) Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(color))
    }
}

/** Приёмник перетаскивания на весь экран. */
@OptIn(ExperimentalComposeUiApi::class)
actual fun Modifier.desktopDropTarget(onDrop: (List<Uri>) -> Unit): Modifier =
    this.dragAndDropTarget(shouldStartDragAndDrop = { true }, target = FileDropTarget(onDrop))

private class FileDropTarget(private val onDrop: (List<Uri>) -> Unit) : DragAndDropTarget {
    override fun onDrop(event: DragAndDropEvent): Boolean {
        val uris = droppedUris(event.dragData())
        onDrop(uris)
        return uris.isNotEmpty()
    }
}

/** Адреса из перетащённых данных: список файлов, список URI или один адрес текстом. */
internal fun droppedUris(data: DragData?): List<Uri> = when (data) {
    is DragData.FilesList -> runCatching { data.readFiles() }.getOrDefault(emptyList())
        .filter { it.isNotBlank() }
        .map { Uri.fromFile(File(it)) }
    is DragData.Text -> textUris(data.bestMimeType, runCatching { data.readText() }.getOrDefault(""))
    else -> emptyList()
}

/** `text/uri-list` — все строки кроме комментариев; другой текст — первый адрес в нём, без слов вокруг. */
internal fun textUris(mimeType: String?, text: String): List<Uri> {
    val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
    return if (mimeType?.contains("uri-list") == true) lines.map { Uri.parse(it) }.toList()
    else lines.firstOrNull { ADDRESS.containsMatchIn(it) }?.let { listOf(Uri.parse(ADDRESS.find(it)!!.value)) } ?: emptyList()
}

/** Сетевой адрес в произвольном тексте. */
private val ADDRESS = Regex("https?://[^\\s]+")
