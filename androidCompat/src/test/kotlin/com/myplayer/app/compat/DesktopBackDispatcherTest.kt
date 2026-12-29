package com.myplayer.app.compat

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Стек колбэков BackHandler: порядок, включение и состояние Compose, по которому мост в окне
 * (ComposeBackBridge) решает, отдавать ли ему Esc.
 */
class DesktopBackDispatcherTest {
    @AfterTest
    fun tearDown() {
        DesktopBackDispatcher.clear()
    }

    @Test
    fun `the last enabled callback handles back and removal passes it to the next`() {
        val calls = ArrayList<String>()
        DesktopBackDispatcher.addCallback { calls += "drawer" }
        DesktopBackDispatcher.addCallback(enabled = false) { calls += "disabled" }
        val screen = DesktopBackDispatcher.addCallback { calls += "screen" }

        assertTrue(DesktopBackDispatcher.dispatchBack())
        assertEquals(listOf("screen"), calls, "последний добавленный включённый колбэк имеет приоритет")

        // верхний экран закрылся и снял свой колбэк — «назад» достаётся следующему включённому
        DesktopBackDispatcher.removeCallback(screen)
        assertTrue(DesktopBackDispatcher.dispatchBack())
        assertEquals(listOf("screen", "drawer"), calls)
    }

    @Test
    fun `a callback switched off releases the top of the stack`() {
        val calls = ArrayList<String>()
        DesktopBackDispatcher.addCallback { calls += "underlying" }
        val screen = DesktopBackDispatcher.addCallback { calls += "screen" }

        assertTrue(DesktopBackDispatcher.dispatchBack())
        assertEquals(listOf("screen"), calls)

        screen.isEnabled = false
        assertTrue(DesktopBackDispatcher.dispatchBack())
        assertEquals(listOf("screen", "underlying"), calls)
    }

    @Test
    fun `an empty or fully disabled stack reports no handler`() {
        assertFalse(DesktopBackDispatcher.dispatchBack(), "стек пуст")
        assertFalse(DesktopBackDispatcher.hasEnabledCallbacks())

        DesktopBackDispatcher.addCallback(enabled = false) { }
        assertFalse(DesktopBackDispatcher.dispatchBack(), "включённых колбэков нет")
    }

    @Test
    fun `state follows the enabled callbacks`() {
        val state = DesktopBackDispatcher.hasEnabledCallbacksState
        assertFalse(state.value, "пустой стек")

        val first = DesktopBackDispatcher.addCallback(enabled = false) { }
        assertFalse(state.value, "выключенный колбэк не включает мост")

        first.isEnabled = true
        assertTrue(state.value)

        val second = DesktopBackDispatcher.addCallback { }
        first.isEnabled = false
        assertTrue(state.value, "второй колбэк ещё включён")

        DesktopBackDispatcher.removeCallback(second)
        assertFalse(state.value, "включённых не осталось")

        DesktopBackDispatcher.addCallback { }
        DesktopBackDispatcher.clear()
        assertFalse(state.value, "очистка стека выключает мост")
    }

    @Test
    fun `a failing callback does not break the dispatch`() {
        DesktopBackDispatcher.addCallback { error("колбэк сломался") }
        assertFalse(DesktopBackDispatcher.dispatchBack(), "ошибка колбэка — нажатие не обработано")
    }
}
