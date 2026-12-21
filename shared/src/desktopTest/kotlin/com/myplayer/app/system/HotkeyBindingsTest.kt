@file:OptIn(InternalComposeUiApi::class)

package com.myplayer.app.system

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.InternalComposeUiApi
import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Назначенные горячие клавиши: подбор по событию, названия, запись в настройках и чтение обратно.
 * Хранилище настроек — временный каталог, не настройки владельца.
 */
class HotkeyBindingsTest {
    private lateinit var dir: File

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("baka-hotkeys-test").toFile()
        AndroidCompatEnv.init(dataDir = dir)
    }

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun event(key: Key, ctrl: Boolean = false, shift: Boolean = false) =
        KeyEvent(key, KeyEventType.KeyDown, isCtrlPressed = ctrl, isShiftPressed = shift)

    @Test
    fun `defaults follow the specification`() {
        val d = HotkeyBindings.DEFAULT
        assertEquals(HotkeyAction.PLAY_PAUSE, d.actionFor(event(Key.Spacebar)))
        assertEquals(HotkeyAction.NEXT, d.actionFor(event(Key.DirectionRight, ctrl = true)))
        assertEquals(HotkeyAction.PREVIOUS, d.actionFor(event(Key.DirectionLeft, ctrl = true)))
        assertEquals(HotkeyAction.SEEK_FORWARD, d.actionFor(event(Key.DirectionRight)))
        assertEquals(HotkeyAction.SEEK_BACK, d.actionFor(event(Key.DirectionLeft)))
        assertEquals(HotkeyAction.VOLUME_UP, d.actionFor(event(Key.DirectionUp)))
        assertEquals(HotkeyAction.VOLUME_DOWN, d.actionFor(event(Key.DirectionDown)))
        assertEquals(HotkeyAction.MUTE, d.actionFor(event(Key.M)))
        assertEquals(HotkeyAction.SEARCH, d.actionFor(event(Key.F, ctrl = true)))
        assertEquals(HotkeyAction.LYRICS, d.actionFor(event(Key.L)))
        assertEquals(HotkeyAction.QUEUE, d.actionFor(event(Key.Q)))
        // у каждого действия ровно одна клавиша, и все они разные
        assertEquals(HotkeyAction.entries.size, d.shortcuts.size)
        assertEquals(HotkeyAction.entries.size, d.shortcuts.values.toSet().size)
        // посторонние комбинации ничего не делают
        assertNull(d.actionFor(event(Key.F)))
        assertNull(d.actionFor(event(Key.Spacebar, ctrl = true)))
        assertNull(d.actionFor(event(Key.M, shift = true)))
    }

    @Test
    fun `labels and codes`() {
        assertEquals("Пробел", KeyShortcut(Key.Spacebar).label)
        assertEquals("Ctrl + →", KeyShortcut(Key.DirectionRight, ctrl = true).label)
        assertEquals("Shift + M", KeyShortcut(Key.M, shift = true).label)
        assertEquals("Ctrl + Shift + F5", KeyShortcut(Key.F5, ctrl = true, shift = true).label)
        assertEquals("Space", KeyShortcut(Key.Spacebar).code)
        assertEquals("ctrl+Right", KeyShortcut(Key.DirectionRight, ctrl = true).code)
        assertEquals("ctrl+shift+F5", KeyShortcut(Key.F5, ctrl = true, shift = true).code)
    }

    @Test
    fun `every record reads back unchanged`() {
        val keys = listOf(
            Key.A, Key.M, Key.Z, Key.Zero, Key.Nine, Key.Spacebar, Key.Enter, Key.Tab,
            Key.DirectionUp, Key.MoveHome, Key.MoveEnd, Key.PageDown, Key.Insert, Key.Delete, Key.Backspace,
            Key.Minus, Key.Equals, Key.LeftBracket, Key.Apostrophe, Key.Grave, Key.Slash, Key.NumPad0, Key.NumPad9,
            Key.F1, Key.F12, Key.MediaPlayPause, Key.MediaStop
        ).filterNotNull()
        for (key in keys) {
            for (ctrl in listOf(false, true)) for (shift in listOf(false, true)) {
                val shortcut = KeyShortcut(key, ctrl, shift)
                assertEquals(shortcut, KeyShortcut.decode(shortcut.code), "код ${shortcut.code}")
            }
        }
        // Esc назначить нельзя — он всегда «назад»
        assertFalse(KeyShortcut.isAssignable(Key.Escape))
        assertTrue(KeyShortcut.isAssignable(Key.Spacebar))
        assertTrue(KeyShortcut.isAssignable(Key.F12))
        assertTrue(KeyShortcut.isAssignable(Key.Zero))
        // Alt в записи не бывает: такие сочетания система перехватывает
        assertNull(KeyShortcut.decode("alt+M"))
        assertNull(KeyShortcut.decode("ctrl+Nope"))
        assertNull(KeyShortcut.decode("Я"))
        // модификаторы сами по себе — не клавиша действия
        assertTrue(KeyShortcut.isModifier(Key.ShiftLeft))
        assertTrue(KeyShortcut.isModifier(Key.CtrlRight))
        assertFalse(KeyShortcut.isModifier(Key.Spacebar))
    }

    @Test
    fun `bindings round trip and fallback for broken entries`() {
        val custom = HotkeyBindings.DEFAULT
            .with(HotkeyAction.MUTE, KeyShortcut(Key.K))
            .with(HotkeyAction.QUEUE, KeyShortcut(Key.Zero, ctrl = true))
        assertEquals(custom, HotkeyBindings.decode(custom.encode()))
        assertEquals(HotkeyAction.MUTE, HotkeyBindings.decode(custom.encode()).actionFor(event(Key.K)))
        // неизвестное действие или клавиша не ломают остальные назначения
        val broken = HotkeyBindings.decode("MUTE=K;NOPE=K;QUEUE=Nowhere")
        assertEquals(KeyShortcut(Key.K), broken.shortcuts[HotkeyAction.MUTE])
        assertEquals(HotkeyBindings.DEFAULT.shortcuts[HotkeyAction.QUEUE], broken.shortcuts[HotkeyAction.QUEUE])
        assertEquals(HotkeyBindings.DEFAULT, HotkeyBindings.decode(null))
        assertEquals(HotkeyBindings.DEFAULT, HotkeyBindings.decode(""))
    }

    @Test
    fun `a shortcut already used by another action is reported`() {
        val d = HotkeyBindings.DEFAULT
        assertEquals(HotkeyAction.LYRICS, d.usedBy(KeyShortcut(Key.L)))
        assertEquals(HotkeyAction.NEXT, d.usedBy(KeyShortcut(Key.DirectionRight, ctrl = true)))
        assertNull(d.usedBy(KeyShortcut(Key.K)))
    }

    @Test
    fun `global hotkeys stay silent while a key is being assigned`() {
        val context = Context()
        val realContext = AndroidCompatEnv.appContext
        AndroidCompatEnv.appContext = context
        try {
            val before = DesktopVolume.muted(context)
            // ждём клавишу: событие уходит тому, кто ждёт, глобальное действие не выполняется
            val seen = ArrayList<Key>()
            DesktopHotkeys.capture = { pressed -> seen += pressed.key; true }
            assertTrue(DesktopHotkeys.onKeyEvent(event(Key.M)))
            assertEquals(listOf(Key.M), seen)
            assertEquals(before, DesktopVolume.muted(context), "без звука не переключился")
            // ждущего нет — клавиша снова действует
            DesktopHotkeys.capture = null
            assertTrue(DesktopHotkeys.onKeyEvent(event(Key.M)))
            assertEquals(!before, DesktopVolume.muted(context))
            // назначенная клавиша действует, прежняя — нет
            HotkeySettings.bindings.value = HotkeyBindings.DEFAULT.with(HotkeyAction.MUTE, KeyShortcut(Key.K))
            assertFalse(DesktopHotkeys.onKeyEvent(event(Key.M)))
            assertTrue(DesktopHotkeys.onKeyEvent(event(Key.K)))
            assertEquals(before, DesktopVolume.muted(context), "K переключил без звука обратно")
            // отпускание клавиши — не действие
            assertFalse(DesktopHotkeys.onKeyEvent(KeyEvent(Key.K, KeyEventType.KeyUp)))
        } finally {
            DesktopHotkeys.capture = null
            AndroidCompatEnv.appContext = realContext
            HotkeySettings.bindings.value = HotkeyBindings.DEFAULT
        }
    }

    @Test
    fun `saved bindings are loaded on the next start`() {
        val context = Context()
        HotkeySettings.save(context, HotkeyBindings.DEFAULT.with(HotkeyAction.MUTE, KeyShortcut(Key.K)))
        assertEquals(KeyShortcut(Key.K), HotkeySettings.bindings.value.shortcuts[HotkeyAction.MUTE])
        // как при запуске: читается то, что записано
        HotkeySettings.bindings.value = HotkeyBindings.DEFAULT
        HotkeySettings.load(context)
        assertEquals(KeyShortcut(Key.K), HotkeySettings.bindings.value.shortcuts[HotkeyAction.MUTE])
        assertEquals(HotkeyBindings.DEFAULT.shortcuts[HotkeyAction.QUEUE], HotkeySettings.bindings.value.shortcuts[HotkeyAction.QUEUE])
        // сброс
        HotkeySettings.save(context, HotkeyBindings.DEFAULT)
        HotkeySettings.load(context)
        assertEquals(HotkeyBindings.DEFAULT, HotkeySettings.bindings.value)
    }
}
