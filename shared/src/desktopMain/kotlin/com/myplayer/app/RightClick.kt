@file:OptIn(ExperimentalComposeUiApi::class)

package com.myplayer.app

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed

/**
 * Правая кнопка мыши действует как долгое нажатие. Нажатие поглощается в первой фазе — раньше
 * обработчика кликов, — поэтому тот не начинает распознавать ни клик, ни долгое нажатие.
 * Действие вызывается, когда кнопку отпускают на элементе.
 */
internal fun Modifier.rightClickAsLongClick(onLongClick: (() -> Unit)?): Modifier {
    if (onLongClick == null) return this
    return clickWithButton(onLongClick) { event ->
        if (event.button == PointerButton.Secondary) onLongClick else null
    }
}

internal fun Modifier.selectWithModifiers(toggle: () -> Unit, extend: () -> Unit): Modifier =
    clickWithButton(toggle, extend) { event ->
        when {
            event.button != PointerButton.Primary -> null
            event.keyboardModifiers.isShiftPressed -> extend
            event.keyboardModifiers.isCtrlPressed -> toggle
            else -> null
        }
    }

private fun Modifier.clickWithButton(
    key: Any,
    secondKey: Any? = null,
    action: (androidx.compose.ui.input.pointer.PointerEvent) -> (() -> Unit)?
): Modifier {
    return pointerInput(key, secondKey) {
        // не awaitEachGesture: тот ждёт нажатия в основной фазе и пропускает первую
        awaitPointerEventScope {
            while (true) {
                val press = awaitPointerEvent(PointerEventPass.Initial)
                val down = press.changes.firstOrNull { it.changedToDownIgnoreConsumed() } ?: continue
                val click = action(press) ?: continue
                down.consume()
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    // кнопку отвели за пределы элемента — отмена
                    val bounds = size
                    if (change.position.x < 0f || change.position.y < 0f || change.position.x >= bounds.width || change.position.y >= bounds.height) break
                    if (change.changedToUpIgnoreConsumed()) {
                        change.consume()
                        click()
                        break
                    }
                }
            }
        }
    }
}
