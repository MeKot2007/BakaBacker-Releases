package android.view

import android.os.PreventSleep
import com.myplayer.app.compat.AndroidCompatEnv

/**
 * Desktop-реализация android.view.Window: реального окна за Activity нет, но флаги окна работают
 * как на Android:
 *  - FLAG_KEEP_SCREEN_ON регистрирует запрет засыпания системы (android.os.PreventSleep);
 *  - флаги «поверх экрана блокировки / разбудить экран» отдаются хосту через
 *    AndroidCompatEnv.windowFlagsSink (хост сам решает, что с ними делать).
 */
class Window internal constructor(private val activity: android.app.Activity) {

    private var flagsValue = 0

    /** Текущие флаги окна (то же значение, что и attributes.flags). */
    @get:JvmName("flagsProp") val flags: Int get() = flagsValue
    fun getFlags(): Int = flagsValue

    val attributes: WindowManager.LayoutParams
        get() = WindowManager.LayoutParams().also { it.flags = flagsValue }

    /** Добавить флаги: flags = flags or newFlags. */
    fun addFlags(flags: Int) {
        setFlags(flags, flags)
    }

    /** Убрать флаги: flags = flags and newFlags.inv(). */
    fun clearFlags(flags: Int) {
        setFlags(0, flags)
    }

    /** setFlags(flags, FLAG_KEEP_SCREEN_ON) — включить/выключить запрет засыпания. */
    fun setFlags(flags: Int, mask: Int) {
        val old = flagsValue
        flagsValue = (flagsValue and mask.inv()) or (flags and mask)
        if (flagsValue != old) apply()
    }

    /** Применение флагов к настольному окружению: реестр сна + «синк» флагов хоста. */
    private fun apply() {
        val keepScreenOn = flagsValue and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
        val showOverLock = flagsValue and WindowManager.LayoutParams.SHOW_OVER_LOCK_MASK != 0
        if (keepScreenOn) PreventSleep.register(windowSleepTag) else PreventSleep.unregister(windowSleepTag)
        AndroidCompatEnv.runOnMain {
            AndroidCompatEnv.windowFlagsSink?.invoke(keepScreenOn, showOverLock)
        }
    }

    private val windowSleepTag: String
        get() = "window-keepScreenOn:${Integer.toHexString(System.identityHashCode(activity))}"
}
