package com.myplayer.app

import androidx.compose.ui.input.pointer.PointerEvent

/** Кнопки мыши, которые различают игры. */
internal enum class GameMouseButton { PRIMARY, SECONDARY, TERTIARY }

/**
 * Кнопка мыши у события указателя. На Desktop у события есть готовый `button`; в Android-сборке
 * Compose того же поколения тип кнопки скрыт из публичного API — мышиные жесты игр включаются
 * только там, где `AppPlatform.handlesGameKeys`, то есть на Desktop.
 */
internal expect fun PointerEvent.gameButton(): GameMouseButton?
