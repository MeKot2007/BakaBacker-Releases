package com.myplayer.app.compat

import android.app.Activity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Параметры окна, которое хост открывает для Activity общего кода: размер, полный экран
 * и «поверх всех окон» — без настоящего окна (в проверках окна не открываются).
 */
class WindowSpecTest {
    @Test
    fun `ordinary screen gets the host default size`() {
        val spec = ComponentHost.windowSpec(Activity())
        assertEquals(480, spec.width)
        assertEquals(860, spec.height)
        assertFalse(spec.fullScreen)
        assertFalse(spec.alwaysOnTop)
    }

    @Test
    fun `activity sets its own window size`() {
        val activity = Activity().apply {
            desktopWindowWidth = 1180
            desktopWindowHeight = 760
        }
        val spec = ComponentHost.windowSpec(activity)
        assertEquals(1180, spec.width)
        assertEquals(760, spec.height)
    }

    @Test
    fun `ringing alarm screen is full screen and above other windows`() {
        val activity = Activity().apply { desktopWindowFullScreen = true }
        val spec = ComponentHost.windowSpec(activity)
        assertTrue(spec.fullScreen)
        assertTrue(spec.alwaysOnTop, "полный экран будильника всегда поверх остальных окон")
    }

    @Test
    fun `always on top without full screen`() {
        val activity = Activity().apply { desktopWindowAlwaysOnTop = true }
        val spec = ComponentHost.windowSpec(activity)
        assertFalse(spec.fullScreen)
        assertTrue(spec.alwaysOnTop)
    }
}
