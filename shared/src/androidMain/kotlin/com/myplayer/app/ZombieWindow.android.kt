package com.myplayer.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import java.util.WeakHashMap

internal data class SavedAndroidWindowState(
    val requestedOrientation: Int,
    val cutoutMode: Int,
    val systemBarsBehavior: Int
)

internal interface ZombieAndroidWindowAdapter {
    fun getRequestedOrientation(): Int
    fun setRequestedOrientation(orientation: Int)
    fun getCutoutMode(): Int
    fun setCutoutMode(mode: Int)
    fun hideSystemBarsForShooter(): Int
    fun reapplySystemBarsHidden()
    fun restoreSystemBars(previousBehavior: Int)
}

/**
 * Идемпотентный контроллер окна шутера на Android:
 * запоминает исходную ориентацию и системные панели плеера ровно один раз при входе,
 * удерживает SENSOR_LANDSCAPE (обе горизонтальные стороны) + immersive на всё время
 * пребывания в шутере и гарантированно возвращает исходное состояние при любом выходе.
 */
internal object ZombieAndroidWindowHost {
    private val savedByKey = WeakHashMap<Any, SavedAndroidWindowState>()

    fun enter(hostKey: Any, adapter: ZombieAndroidWindowAdapter) {
        if (!savedByKey.containsKey(hostKey)) {
            val prevOrientation = adapter.getRequestedOrientation()
            val prevCutout = adapter.getCutoutMode()
            val prevBehavior = adapter.hideSystemBarsForShooter()
            savedByKey[hostKey] = SavedAndroidWindowState(
                requestedOrientation = prevOrientation,
                cutoutMode = prevCutout,
                systemBarsBehavior = prevBehavior
            )
        } else {
            adapter.reapplySystemBarsHidden()
        }
        adapter.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
        adapter.setCutoutMode(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES)
    }

    fun onResume(hostKey: Any, adapter: ZombieAndroidWindowAdapter) {
        if (!savedByKey.containsKey(hostKey)) return
        adapter.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
        adapter.reapplySystemBarsHidden()
    }

    fun exit(hostKey: Any, adapter: ZombieAndroidWindowAdapter) {
        val saved = savedByKey.remove(hostKey) ?: return
        adapter.restoreSystemBars(saved.systemBarsBehavior)
        adapter.setCutoutMode(saved.cutoutMode)
        adapter.setRequestedOrientation(saved.requestedOrientation)
    }

    fun isActive(hostKey: Any): Boolean = savedByKey.containsKey(hostKey)
}

private class ActivityZombieWindowAdapter(private val activity: Activity) : ZombieAndroidWindowAdapter {
    override fun getRequestedOrientation(): Int = activity.requestedOrientation

    override fun setRequestedOrientation(orientation: Int) {
        if (activity.requestedOrientation != orientation) {
            runCatching { activity.requestedOrientation = orientation }
        }
    }

    override fun getCutoutMode(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            activity.window?.attributes?.layoutInDisplayCutoutMode
                ?: WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
        } else {
            0
        }
    }

    override fun setCutoutMode(mode: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val win = activity.window ?: return
            runCatching {
                val lp = win.attributes
                if (lp.layoutInDisplayCutoutMode != mode) {
                    lp.layoutInDisplayCutoutMode = mode
                    win.attributes = lp
                }
            }
        }
    }

    override fun hideSystemBarsForShooter(): Int {
        val win = activity.window ?: return WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        val controller = WindowCompat.getInsetsController(win, win.decorView)
        val prev = controller.systemBarsBehavior
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        return prev
    }

    override fun reapplySystemBarsHidden() {
        val win = activity.window ?: return
        val controller = WindowCompat.getInsetsController(win, win.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun restoreSystemBars(previousBehavior: Int) {
        val win = activity.window ?: return
        val controller = WindowCompat.getInsetsController(win, win.decorView)
        controller.systemBarsBehavior = previousBehavior
        controller.show(WindowInsetsCompat.Type.systemBars())
    }
}

private fun Context.findHostActivity(): Activity? {
    var cur: Context? = this
    while (cur is ContextWrapper) {
        if (cur is Activity) return cur
        cur = cur.baseContext
    }
    return null
}

@Composable
internal actual fun ZombieWindowEffect(
    fullscreen: Boolean,
    active: Boolean,
    onBackgrounded: () -> Unit
) {
    @Suppress("UNUSED_EXPRESSION")
    fullscreen
    val context = LocalContext.current
    val latestBackgrounded by rememberUpdatedState(onBackgrounded)

    DisposableEffect(context, active) {
        val activity = context.findHostActivity()
        if (activity == null) {
            return@DisposableEffect onDispose { }
        }
        val adapter = ActivityZombieWindowAdapter(activity)
        if (active) {
            ZombieAndroidWindowHost.enter(activity, adapter)
        } else {
            ZombieAndroidWindowHost.exit(activity, adapter)
        }

        val lifecycle = (activity as? LifecycleOwner)?.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (active) ZombieAndroidWindowHost.onResume(activity, adapter)
                }
                Lifecycle.Event.ON_PAUSE -> {
                    if (active) latestBackgrounded()
                }
                else -> Unit
            }
        }
        if (active) {
            lifecycle?.addObserver(observer)
        }

        onDispose {
            lifecycle?.removeObserver(observer)
        }
    }

    // Страховочное восстановление при любом размонтировании экрана шутера (кнопка Назад, закрытие родителя и т.п.)
    DisposableEffect(context) {
        val activity = context.findHostActivity()
        onDispose {
            if (activity != null) {
                ZombieAndroidWindowHost.exit(activity, ActivityZombieWindowAdapter(activity))
            }
        }
    }
}

internal actual fun Modifier.zombieArenaCursor(hidden: Boolean): Modifier = this
