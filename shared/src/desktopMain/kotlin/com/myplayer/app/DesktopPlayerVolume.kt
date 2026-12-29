package com.myplayer.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.myplayer.app.system.DesktopVolume
import kotlin.math.roundToInt

@Composable
internal fun DesktopLibraryTitle(title: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        val width = (maxWidth * 0.36f).coerceIn(116.dp, 212.dp)
        val start = ((maxWidth - width) / 2 + 56.dp).coerceAtLeast(160.dp).coerceAtMost(maxWidth - width - 8.dp)
        if (maxWidth < 220.dp) {
            title()
        } else {
            Box(Modifier.widthIn(max = start - 6.dp)) { title() }
            Box(Modifier.padding(start = start).width(width)) {
                PlayerVolume(null, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f))
            }
        }
    }
}

@Composable
internal fun DesktopPlayerControls(layout: ControlsLayout, gradient: Boolean, controls: @Composable () -> Unit) {
    val tint = when {
        gradient || layout == ControlsLayout.SALT_PLAYER || layout == ControlsLayout.STELLIO -> Color.White
        layout == ControlsLayout.AIMP -> MaterialTheme.colorScheme.secondary
        layout == ControlsLayout.EXPRESSIVE -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        controls()
        Box(Modifier.widthIn(max = 248.dp).fillMaxWidth()) { PlayerVolume(layout, tint) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerVolume(layout: ControlsLayout?, tint: Color) {
    val context = LocalContext.current
    val level by DesktopVolume.appVolume.collectAsState()
    val percent = if (level.muted) 0 else level.percent
    val thin = layout == null || layout == ControlsLayout.SALT_PLAYER
    val square = layout == ControlsLayout.AIMP
    val interaction = remember { MutableInteractionSource() }
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val dragged by interaction.collectIsDraggedAsState()
    val active = hovered || dragged
    val accent = if (layout == null && active) MaterialTheme.colorScheme.primary else tint
    val height = when {
        thin -> 4.dp
        layout == ControlsLayout.EXPRESSIVE -> 8.dp
        else -> 5.dp
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val showNumber = maxWidth >= 158.dp
        Row(Modifier.fillMaxWidth().hoverable(hover), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(30.dp).pointerHoverIcon(PointerIcon.Hand)
                    .clickable(interactionSource = remember { MutableInteractionSource() },
                        indication = null, role = Role.Button) { DesktopVolume.toggleAppMute(context) },
                contentAlignment = Alignment.Center
            ) {
                Icon(volumeIcon(percent, level.muted),
                    if (percent == 0) "Включить звук" else "Выключить звук",
                    tint = if (percent == 0) tint.copy(alpha = 0.55f) else tint,
                    modifier = Modifier.size(if (layout == null) 18.dp else 21.dp))
            }
            Slider(
                value = percent.toFloat(),
                valueRange = 0f..100f,
                interactionSource = interaction,
                onValueChange = { DesktopVolume.preview(it.roundToInt()) },
                onValueChangeFinished = { DesktopVolume.savePreview(context) },
                modifier = Modifier.weight(1f).pointerHoverIcon(PointerIcon.Hand).semantics {
                    contentDescription = "Громкость плеера"
                    stateDescription = "$percent%"
                },
                thumb = { Spacer(Modifier.size(12.dp)) },
                track = {
                    // Draw rail and handle on the same axis, including fractional display scales.
                    Canvas(Modifier.fillMaxWidth().height(16.dp)) {
                        val x = size.width * percent / 100f
                        val y = center.y
                        val cap = if (square) StrokeCap.Butt else StrokeCap.Round
                        drawLine(tint.copy(alpha = 0.22f), Offset(0f, y), Offset(size.width, y), height.toPx(), cap)
                        if (percent > 0) drawLine(accent, Offset(0f, y), Offset(x, y), height.toPx(), cap)
                        if (square) {
                            drawRect(accent, Offset(x - 2.dp.toPx(), y - 7.dp.toPx()), Size(4.dp.toPx(), 14.dp.toPx()))
                        } else if (active || layout != null) {
                            drawCircle(accent, (if (active) 6.dp else 5.dp).toPx(), Offset(x, y))
                        }
                    }
                }
            )
            if (showNumber) {
                Text("$percent%", modifier = Modifier.width(40.dp), textAlign = TextAlign.End,
                    maxLines = 1, style = MaterialTheme.typography.labelSmall,
                    color = tint.copy(alpha = if (active) 1f else 0.72f))
            }
        }
    }
}
