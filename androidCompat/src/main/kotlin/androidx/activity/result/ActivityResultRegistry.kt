package androidx.activity.result

import android.content.Intent
import android.util.Log
import java.util.concurrent.atomic.AtomicInteger

/**
 * Desktop-реализация androidx.activity.result.ActivityResultRegistry: реестр
 * «ключ → (контракт, колбэк)» и доставка результатов через [dispatchResult].
 *
 * Как и на Android, результат доставляется в самый свежий колбэк, зарегистрированный под ключом;
 * повторный register под тем же ключом заменяет колбэк. Исполнение запуска (диалоги выбора файлов,
 * запуск Intent'ов) переопределяется в [onLaunch] — Desktop-версия реализована в
 * com.myplayer.app.compat.DesktopActivityResultRegistry.
 */
open class ActivityResultRegistry {

    private class CallbackEntry<O>(
        val callback: ActivityResultCallback<O>,
        val contract: ActivityResultContract<*, O>
    )

    private val callbacks = HashMap<String, CallbackEntry<*>>()
    private val counter = AtomicInteger(0)

    /** Уникальный ключ для лаунчера (как «request_1», «request_2»… у androidx). */
    fun generateKey(): String = synchronized(counter) { "request_${counter.incrementAndGet()}" }

    /** Зарегистрировать колбэк под ключом; возвращает лаунчер запуска. */
    fun <I, O> register(
        key: String,
        contract: ActivityResultContract<I, O>,
        callback: ActivityResultCallback<O>
    ): ActivityResultLauncher<I> {
        synchronized(callbacks) { callbacks[key] = CallbackEntry(callback, contract) }
        return object : ActivityResultLauncher<I>() {
            override fun launch(input: I) {
                onLaunch(key, contract, input, null)
            }

            override fun unregister() {
                unregister(key)
            }
        }
    }

    /**
     * Исполнение запуска (переопределяется Desktop-версией): по умолчанию запуск не исполняется.
     */
    open fun onLaunch(key: String, contract: ActivityResultContract<*, *>, input: Any?, options: Any?) {}

    /**
     * Доставить результат колбэку, зарегистрированному под [key]: результат парсится контрактом
     * (parseResult) и передаётся в ActivityResultCallback.onActivityResult.
     *
     * @return true, если колбэк найден и вызван.
     */
    fun dispatchResult(key: String, resultCode: Int, intent: Intent?): Boolean {
        val entry: CallbackEntry<*>? = synchronized(callbacks) { callbacks[key] }
        val callbackEntry = entry ?: return false
        invokeCallback(callbackEntry, resultCode, intent)
        return true
    }

    @Suppress("UNCHECKED_CAST")
    private fun invokeCallback(entry: CallbackEntry<*>, resultCode: Int, intent: Intent?) {
        val callback = entry.callback as ActivityResultCallback<Any?>
        val contract = entry.contract as ActivityResultContract<Any?, Any?>
        val parsed = try {
            contract.parseResult(resultCode, intent)
        } catch (t: Throwable) {
            Log.w("ActivityResult", "parseResult failed for $entry.contract", t)
            null
        }
        try {
            callback.onActivityResult(parsed)
        } catch (t: Throwable) {
            Log.w("ActivityResult", "ActivityResultCallback failed", t)
        }
    }

    /** Снять регистрацию колбэка. */
    fun unregister(key: String) {
        synchronized(callbacks) { callbacks.remove(key) }
    }
}
