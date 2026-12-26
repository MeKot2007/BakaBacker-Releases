package com.myplayer.app.desktop

import androidx.compose.material.Text
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.myplayer.app.platform.currentPlatformName

fun main() = application {
    val state = rememberWindowState(size = DpSize(1100.dp, 720.dp))
    Window(onCloseRequest = ::exitApplication, title = "Baka Backer", state = state) {
        Text("Baka Backer • ${currentPlatformName()}")
    }
}
