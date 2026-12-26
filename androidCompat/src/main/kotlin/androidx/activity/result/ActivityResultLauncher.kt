package androidx.activity.result

import android.content.Context
import android.content.Intent
import com.myplayer.app.compat.AndroidCompatEnv

/** Desktop-реализация androidx.activity.result.ActivityResultLauncher: запуск контракта. */
abstract class ActivityResultLauncher<I> {

    /** Запустить с входным значением. */
    abstract fun launch(input: I)

    /** Запуск с опциями (на Desktop опции игнорируются). */
    open fun launch(input: I, options: Any?) {
        launch(input)
    }

    /** Снять регистрацию в реестре: колбэк больше не будет получать результаты. */
    open fun unregister() {}
}

/**
 * Управляемый лаунчер, который возвращает rememberLauncherForActivityResult:
 * живёт со своей композицией, умеет launch/unregister и знает свой контракт.
 */
class ManagedActivityResultLauncher<I, O> internal constructor(
    /** Контракт лаунчера. */
    @get:JvmName("contractProp") val contract: ActivityResultContract<I, O>,
    private val key: String,
    private val registry: ActivityResultRegistry,
    internal val onResultCallback: (O) -> Unit
) : ActivityResultLauncher<I>() {

    internal var delegate: ActivityResultLauncher<I>? = null

    /** Подключить колбэк к реестру (вызывается при входе в композицию). */
    internal fun mount() {
        if (delegate != null) return
        delegate = registry.register(key, contract, ActivityResultCallback { result -> onResultCallback(result) })
    }

    /** Отключить колбэк (вызывается при выходе из композиции). */
    internal fun unmount() {
        delegate?.unregister()
        delegate = null
    }

    /**
     * Запустить контракт:
     *  - если контракт даёт синхронный результат (разрешения на ПК) — колбэк вызывается сразу в UI-потоке;
     *  - иначе выполняется [ActivityResultRegistry.onLaunch] (диалог выбора файла/папки либо запуск Intent'а).
     */
    override fun launch(input: I) {
        val context = Context.getApplication()
        val synchronous = contract.getSynchronousResult(context, input)
        if (synchronous != null) {
            AndroidCompatEnv.runOnMain {
                runCatching { onResultCallback(synchronous.data) }
                    .onFailure { android.util.Log.w("ActivityResult", "onResult callback failed", it) }
            }
            return
        }
        registry.onLaunch(key, contract, input, null)
    }

    override fun unregister() {
        unmount()
    }
}
