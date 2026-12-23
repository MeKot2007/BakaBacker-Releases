package com.myplayer.app

import androidx.compose.ui.input.pointer.PointerEvent

// В Android-сборке Compose 1.10 тип кнопки события (PointerButton) недоступен из публичного API:
// осталась только битовая маска PointerButtons без помощников. Мышиные жесты игр там не включаются —
// модификаторы из GameKeys на Android ничего не делают, до этой функции дело не доходит.
internal actual fun PointerEvent.gameButton(): GameMouseButton? = null
