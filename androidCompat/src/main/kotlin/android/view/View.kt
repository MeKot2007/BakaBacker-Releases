package android.view

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.myplayer.app.compat.AndroidCompatEnv

/**
 * Desktop-реализация android.view.View: на настольном UI нет иерархии View, поэтому класс хранит
 * состояние, которое читает общий код (visibility, keepScreenOn, isAttachedToWindow), и выполняет
 * пост-задачи в UI-потоке (AWT EDT).
 */
open class View(val context: Context) {
    companion object {
        const val VISIBLE = 0
        const val INVISIBLE = 4
        const val GONE = 8

        /** Результат findViewById на Desktop: виджетов нет. */
        const val NO_ID = -1

        private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    }

    private var attached = false
    private var keepScreenOnTag: String? = null

    @set:JvmName("visibilityProp") @get:JvmName("visibilityProp") var visibility: Int = VISIBLE
    fun getVisibility(): Int = visibility
    fun setVisibility(value: Int) { visibility = value }

    /** Виджетов на Desktop нет — поиск потомков всегда без результата. */
    val id: Int = NO_ID

    /** Редактор макетов Android Studio на Desktop не запускается — всегда false. */
    val isInEditMode: Boolean = false

    @get:JvmName("isAttachedToWindowProp") val isAttachedToWindow: Boolean get() = attached
    fun isAttachedToWindow(): Boolean = attached

    /** Подключение/отключение «иерархии»: хост вызывает при показе/скрытии окна. */
    internal fun dispatchAttachedToWindow() { attached = true }
    internal fun dispatchDetachedFromWindow() {
        attached = false
        keepScreenOnTag?.let { android.os.PreventSleep.unregister(it) }
    }

    /** Удержание экрана от засыпания, пока вид «активен» (аналог setKeepScreenOn на Android). */
    @set:JvmName("keepScreenOnProp") @get:JvmName("keepScreenOnProp") var keepScreenOn: Boolean
        get() = keepScreenOnTag != null
        set(value) {
            if (value == (keepScreenOnTag != null)) return
            if (value) {
                val tag = "view-keepScreenOn:${Integer.toHexString(System.identityHashCode(this))}"
                keepScreenOnTag = tag
                android.os.PreventSleep.register(tag)
            } else {
                keepScreenOnTag?.let { android.os.PreventSleep.unregister(it) }
                keepScreenOnTag = null
            }
        }

    fun setKeepScreenOn(value: Boolean) { keepScreenOn = value }
    fun getKeepScreenOn(): Boolean = keepScreenOn

    /** Выполнить [action] в UI-потоке (AWT EDT). */
    fun post(action: Runnable): Boolean {
        AndroidCompatEnv.runOnMain(action)
        return true
    }

    /** Отложенное выполнение в UI-потоке. */
    fun postDelayed(action: Runnable, delayMillis: Long): Boolean {
        mainHandler.postDelayed(Runnable { AndroidCompatEnv.runOnMain(action) }, delayMillis)
        return true
    }

    /** Отмена ранее запланированной задачи. */
    fun removeCallbacks(action: Runnable) {
        mainHandler.removeCallbacks(action)
    }
}
