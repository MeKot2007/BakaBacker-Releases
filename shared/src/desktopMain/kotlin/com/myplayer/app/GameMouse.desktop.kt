@file:OptIn(ExperimentalComposeUiApi::class)

package com.myplayer.app

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEvent

internal actual fun PointerEvent.gameButton(): GameMouseButton? = when (button) {
    PointerButton.Primary -> GameMouseButton.PRIMARY
    PointerButton.Secondary -> GameMouseButton.SECONDARY
    PointerButton.Tertiary -> GameMouseButton.TERTIARY
    else -> null
}
