package com.myplayer.app

import android.content.pm.ActivityInfo
import android.view.WindowManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ZombieWindowAndroidHostTest {

    private class FakeAndroidWindowAdapter(
        var orientation: Int = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
        var currentCutoutMode: Int = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT,
        var barsBehavior: Int = 1,
        var barsHidden: Boolean = false
    ) : ZombieAndroidWindowAdapter {
        var hideCalls = 0
        var reapplyCalls = 0
        var restoreCalls = 0

        override fun getRequestedOrientation(): Int = orientation

        override fun setRequestedOrientation(orientation: Int) {
            this.orientation = orientation
        }

        override fun getCutoutMode(): Int = currentCutoutMode

        override fun setCutoutMode(mode: Int) {
            this.currentCutoutMode = mode
        }

        override fun hideSystemBarsForShooter(): Int {
            hideCalls++
            val prev = barsBehavior
            barsBehavior = 2 // BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            barsHidden = true
            return prev
        }

        override fun reapplySystemBarsHidden() {
            reapplyCalls++
            barsBehavior = 2
            barsHidden = true
        }

        override fun restoreSystemBars(previousBehavior: Int) {
            restoreCalls++
            barsBehavior = previousBehavior
            barsHidden = false
        }
    }

    @Test
    fun enterLocksSensorLandscapeCutoutAndImmersiveAndExitRestoresPlayerState() {
        val hostKey = Any()
        val adapter = FakeAndroidWindowAdapter(
            orientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            currentCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT,
            barsBehavior = 1,
            barsHidden = false
        )

        ZombieAndroidWindowHost.enter(hostKey, adapter)
        assertTrue(ZombieAndroidWindowHost.isActive(hostKey))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, adapter.orientation)
        assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES, adapter.currentCutoutMode)
        assertTrue(adapter.barsHidden)
        assertEquals(1, adapter.hideCalls)

        // Повторный вход (переключение Лобби -> Бой -> Пауза -> Итоги) не затирает исходную ориентацию плеера
        ZombieAndroidWindowHost.enter(hostKey, adapter)
        assertEquals(1, adapter.hideCalls)
        assertEquals(1, adapter.reapplyCalls)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, adapter.orientation)

        // Возврат из сворачивания (ON_RESUME) повторно фиксирует горизонталь и скрывает системные панели
        adapter.barsHidden = false
        ZombieAndroidWindowHost.onResume(hostKey, adapter)
        assertTrue(adapter.barsHidden)
        assertEquals(2, adapter.reapplyCalls)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, adapter.orientation)

        // Выход из шутера восстанавливает исходную ориентацию, режим выреза и системные панели плеера
        ZombieAndroidWindowHost.exit(hostKey, adapter)
        assertFalse(ZombieAndroidWindowHost.isActive(hostKey))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, adapter.orientation)
        assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT, adapter.currentCutoutMode)
        assertEquals(1, adapter.barsBehavior)
        assertFalse(adapter.barsHidden)
        assertEquals(1, adapter.restoreCalls)

        // Повторный exit и onResume после выхода — идемпотентные no-op
        adapter.orientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        ZombieAndroidWindowHost.exit(hostKey, adapter)
        ZombieAndroidWindowHost.onResume(hostKey, adapter)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, adapter.orientation)
        assertFalse(adapter.barsHidden)
        assertEquals(1, adapter.restoreCalls)
    }

    @Test
    fun enterAndExitPreserveCustomPriorOrientationAndCutoutMode() {
        val hostKey = Any()
        val adapter = FakeAndroidWindowAdapter(
            orientation = ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT,
            currentCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER,
            barsBehavior = 0,
            barsHidden = false
        )

        ZombieAndroidWindowHost.enter(hostKey, adapter)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, adapter.orientation)
        assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES, adapter.currentCutoutMode)

        ZombieAndroidWindowHost.exit(hostKey, adapter)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT, adapter.orientation)
        assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER, adapter.currentCutoutMode)
        assertEquals(0, adapter.barsBehavior)
        assertFalse(adapter.barsHidden)
    }
}
