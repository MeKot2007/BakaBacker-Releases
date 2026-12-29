package android.app

import android.content.ComponentName
import android.content.Context
import android.content.Intents
import android.content.pm.PackageManager
import android.content.Intent
import android.os.Bundle
import android.view.Window
import com.myplayer.app.compat.AndroidCompatEnv

/**
 * Desktop-реализация android.app.Activity: на Desktop «активити» — корневая Compose-композиция,
 * поэтому настоящие экраны не создаются, но состояние (window-флаги, isFinishing, результаты)
 * и контракт requestCode-методов работают так же, как на Android.
 */
open class Activity : Context() {
    companion object {
        const val RESULT_OK = -1
        const val RESULT_CANCELED = 0
        const val RESULT_FIRST_USER = 1
    }

    private val windowHandle = Window(this)

    @get:JvmName("windowProp") val window: Window
        get() = windowHandle
    fun getWindow(): Window = windowHandle

    private var finishing = false

    @get:JvmName("isFinishingProp") val isFinishing: Boolean
        get() = finishing
    fun isFinishing(): Boolean = finishing

    private var resultCode: Int = RESULT_CANCELED
    private var resultData: Intent? = null

    /** Интент, с которым «открыли» активити; хост задаёт его при создании. */
    @get:JvmName("intentProp")
    @set:JvmName("intentProp")
    var intent: Intent? = null
    fun getIntent(): Intent? = intent

    /** Содержимое setContent {} — Composition активити; показывается ComponentHost в отдельном окне. */
    internal var content: (@androidx.compose.runtime.Composable () -> Unit)? = null

    /** Новый Intent для уже открытой активити (singleTop). */
    open fun onNewIntent(intent: Intent) {}

    /** Заменяет Intent активити (после onNewIntent новый Intent становится текущим). */
    fun setIntent(intent: Intent) {
        this.intent = intent
    }

    /** Желаемая ширина окна активити в точках; 0 — стандартный экран хоста. Применяется при показе окна. */
    var desktopWindowWidth: Int = 0

    /** Желаемая высота окна активити в точках; 0 — стандартный экран хоста. Применяется при показе окна. */
    var desktopWindowHeight: Int = 0

    /** Ресурс значка окна активити (mipmap либо drawable); 0 — без особого значка. */
    var desktopWindowIconResource: Int = 0

    /** Окно активити раскрывается на весь экран без рамки (экран звонящего будильника). Применяется при показе окна. */
    var desktopWindowFullScreen: Boolean = false

    /** Окно активити держится поверх остальных окон. Применяется при показе окна. */
    var desktopWindowAlwaysOnTop: Boolean = false

    /** Показ окна активити: setContent передаёт Compose-содержимое. */
    internal fun show(content: @androidx.compose.runtime.Composable () -> Unit) {
        this.content = content
        com.myplayer.app.compat.ComponentHost.showWindow(this, content)
    }

    /** Завершить активити: onPause → onStop → onDestroy и закрытие окна (ComponentHost). */
    fun finish() {
        if (finishing) return
        finishing = true
        AndroidCompatEnv.runOnMain {
            com.myplayer.app.compat.ComponentHost.finishActivity(this@Activity, windowDisposed = false)
        }
    }

    /** Показывать поверх экрана блокировки и разбудить экран: на ПК отдаётся хосту окна. */
    fun setShowWhenLocked(showWhenLocked: Boolean) {
        if (showWhenLocked) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
    }

    fun setTurnScreenOn(turnScreenOn: Boolean) {
        if (turnScreenOn) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
    }

    /** Кнопка «назад»: на ПК активити — отдельное окно, обработчики не регистрируются. */
    fun onBackPressed() {}

    /** На Desktop «удалить из задач» нечего — то же, что finish(). */
    fun finishAndRemoveTask() = finish()

    /** Пересоздать активити: на Desktop состояние целиком в Compose — пересоздавать нечего. */
    fun recreate() {}

    fun runOnUiThread(action: Runnable) {
        AndroidCompatEnv.runOnMain(action)
    }

    /** Результат, который активити отдаёт вызвавшему (setResult). */
    fun setResult(resultCode: Int) {
        this.resultCode = resultCode
        this.resultData = null
    }

    fun setResult(resultCode: Int, data: Intent?) {
        this.resultCode = resultCode
        this.resultData = data
    }

    /** Запуск активити за результатом: на Desktop результат всегда «успешный» сразу после запуска. */
    fun startActivityForResult(intent: Intent, requestCode: Int) {
        Intents.startActivity(this, intent, null)
        dispatchActivityResult(requestCode, Activity.RESULT_OK, intent)
    }

    fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        startActivityForResult(intent, requestCode)
    }

    /** Доставка результата активити (на Desktop — сразу после startActivityForResult). */
    internal fun dispatchActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        AndroidCompatEnv.runOnMain {
            runCatching { onActivityResult(requestCode, resultCode, data) }
                .onFailure { android.util.Log.w("Activity", "onActivityResult failed", it) }
        }
    }

    open fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {}

    /**
     * Запрос разрешений: на ПК все разрешения выданы — обратный вызов приходит сразу с GRANTED.
     */
    fun requestPermissions(permissions: Array<out String>, requestCode: Int) {
        AndroidCompatEnv.runOnMain {
            runCatching {
                onRequestPermissionsResult(requestCode, permissions, IntArray(permissions.size) { PackageManager.PERMISSION_GRANTED })
            }.onFailure { android.util.Log.w("Activity", "onRequestPermissionsResult failed", it) }
        }
    }

    open fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {}

    open fun shouldShowRequestPermissionRationale(permission: String): Boolean = false

    // ---- жизненный цикл ----

    open fun onCreate(savedInstanceState: Bundle?) {}
    open fun onStart() {}
    open fun onResume() {}
    open fun onPause() {}
    open fun onStop() {}
    open fun onDestroy() {}
}
