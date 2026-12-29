@file:OptIn(InternalComposeUiApi::class)

package com.myplayer.app.system

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performClick
import com.myplayer.app.desktopScene
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Экран горячих клавиш в небольшой сцене: назначение, отмена, занятое сочетание, сброс.
 * Клавиши посылаются в сцену, как будто их нажал пользователь.
 */
@OptIn(ExperimentalTestApi::class)
class HotkeySettingsUiTest {
    private fun DesktopComposeUiTest.press(key: Key) {
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
        waitForIdle()
    }

    /** Кнопка с таким текстом (сочетанием) — в диалоге она последняя. */
    private fun DesktopComposeUiTest.label(text: String) = onAllNodesWithText(text).onLast()

    private fun DesktopComposeUiTest.hint() = onAllNodesWithText("Щёлкните по сочетанию", substring = true).onLast()

    private fun DesktopComposeUiTest.waiting() = onAllNodesWithText("Нажмите клавишу…").onLast()

    private fun DesktopComposeUiTest.show() {
        setContent {
            var open by remember { mutableStateOf(true) }
            MaterialTheme { if (open) HotkeySettingsDialog(onClose = { open = false }) }
        }
        waitForIdle()
        hint().assertExists()
    }

    private fun event(key: Key) = KeyEvent(key, KeyEventType.KeyDown)

    @Test
    fun `dialog lists every action with its key and closes`() { desktopScene("BakaHotkeysUi") {
        HotkeySettings.bindings.value = HotkeyBindings.DEFAULT
        show()
        // список действий прокручивается: каждую строку доводим до поля зрения
        val list = onAllNodes(hasScrollToIndexAction()).onLast()
        for ((index, action) in HotkeyAction.entries.withIndex()) {
            list.performScrollToIndex(index)
            onAllNodesWithText(action.title).onLast().assertExists()
            label(HotkeyBindings.DEFAULT.shortcuts.getValue(action).label).assertExists()
        }
        label("Q").assertExists()
        onAllNodesWithText("Готово").onLast().performClick()
        waitForIdle()
        assertTrue(onAllNodesWithText("Щёлкните по сочетанию", substring = true).fetchSemanticsNodes().isEmpty())
    } }

    @Test
    fun `a new key replaces the old one and works right away`() { desktopScene("BakaHotkeysUi") {
        HotkeySettings.bindings.value = HotkeyBindings.DEFAULT
        show()
        label("M").performClick()
        waiting().assertExists()
        // пока ждём клавишу, глобальные горячие клавиши молчат — событие поглощено здесь
        press(Key.K)
        assertEquals(KeyShortcut(Key.K), HotkeySettings.bindings.value.shortcuts[HotkeyAction.MUTE])
        assertTrue(onAllNodesWithText("Нажмите клавишу…").fetchSemanticsNodes().isEmpty())
        label("K").assertExists()
        // свободной клавиши больше нет у прежнего действия
        assertEquals(HotkeyAction.MUTE, HotkeySettings.bindings.value.actionFor(event(Key.K)))
        assertNull(HotkeySettings.bindings.value.actionFor(event(Key.M)))
        // занятое другим действием сочетание не назначается
        label("K").performClick()
        press(Key.L)
        onAllNodesWithText("Уже используется: «Текст песни»").onLast().assertExists()
        assertEquals(KeyShortcut(Key.K), HotkeySettings.bindings.value.shortcuts[HotkeyAction.MUTE])
        // Esc отменяет ожидание, ничего не меняя и не закрывая окно
        press(Key.Escape)
        assertTrue(onAllNodesWithText("Нажмите клавишу…").fetchSemanticsNodes().isEmpty())
        assertEquals(HotkeyBindings.DEFAULT.with(HotkeyAction.MUTE, KeyShortcut(Key.K)), HotkeySettings.bindings.value)
        hint().assertExists()
        // сброс возвращает всё по умолчанию
        onAllNodesWithText("По умолчанию").onLast().performClick()
        waitForIdle()
        assertEquals(HotkeyBindings.DEFAULT, HotkeySettings.bindings.value)
        label("M").assertExists()
        assertTrue(onAllNodesWithText("K").fetchSemanticsNodes().isEmpty())
    } }
}
