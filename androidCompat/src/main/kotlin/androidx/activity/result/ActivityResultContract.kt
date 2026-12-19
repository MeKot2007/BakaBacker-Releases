package androidx.activity.result

import android.content.Context
import android.content.Intent

/**
 * Desktop-реализация androidx.activity.result.ActivityResultContract: контракт
 * «вход → Intent → выход» с теми же методами, что и в androidx.
 *
 * @param I тип входа (что передают в launch)
 * @param O тип результата (что получает колбэк)
 */
abstract class ActivityResultContract<I, O> {

    /** Построить интент «активити» для запуска (на Desktop — для диспетчеризации диалогов). */
    abstract fun createIntent(context: Context, input: I): Intent

    /** Разобрать результат: resultCode + Intent → значение для колбэка. */
    abstract fun parseResult(resultCode: Int, intent: Intent?): O

    /**
     * Синхронный результат без запуска «активити» (на Desktop так работают контракты разрешений:
     * разрешения всегда предоставлены). Если вернул значение — колбэк вызывается сразу.
     */
    open fun getSynchronousResult(context: Context, input: I): SynchronousResult<O>? = null

    /** Синхронный результат: значение для колбэка. */
    class SynchronousResult<T>(val data: T, val intent: Intent? = null)
}
