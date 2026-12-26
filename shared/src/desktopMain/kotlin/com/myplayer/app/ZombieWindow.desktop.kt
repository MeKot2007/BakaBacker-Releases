package com.myplayer.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.window.WindowPlacement
import java.awt.GraphicsEnvironment
import java.awt.KeyboardFocusManager
import java.awt.Point
import java.awt.Toolkit
import java.awt.image.BufferedImage

// В минимальной Desktop-оболочке Releases нет Win32/JNA.
@Composable
internal actual fun ZombieWindowEffect(fullscreen: Boolean) {
    if (!fullscreen || GraphicsEnvironment.isHeadless()) return
    DisposableEffect(Unit) {
        val window = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow as? ComposeWindow
        val initial = window?.placement
        val bounds = window?.bounds
        if (window != null && initial != WindowPlacement.Fullscreen) {
            window.placement = WindowPlacement.Fullscreen
        }
        onDispose {
            if (window != null && window.isDisplayable && initial != WindowPlacement.Fullscreen) {
                window.placement = WindowPlacement.Floating
                if (initial == WindowPlacement.Maximized) window.placement = WindowPlacement.Maximized
                else if (bounds != null) window.bounds = bounds
            }
        }
    }
}

private val blankArenaPointer by lazy {
    if (GraphicsEnvironment.isHeadless()) null else runCatching {
        val image = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
        PointerIcon(Toolkit.getDefaultToolkit().createCustomCursor(image, Point(), "Arena"))
    }.getOrNull()
}

internal actual fun Modifier.zombieArenaCursor(hidden: Boolean): Modifier {
    if (!hidden) return this
    return pointerHoverIcon(blankArenaPointer ?: return this)
}
