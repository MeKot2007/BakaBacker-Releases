package androidx.activity

import android.app.Activity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner

/**
 * Desktop-реализация androidx.activity.ComponentActivity: Activity общего кода — владелец
 * жизненного цикла и ViewModel. Её setContent-композицию показывает ComponentHost в окне,
 * там же находятся владельцы (LocalLifecycleOwner / LocalViewModelStoreOwner).
 *
 * Состояния жизненного цикла переводит ComponentHost (created → started → resumed → destroyed),
 * поэтому подклассы свободно переопределяют onCreate/onStart/… без вызова super.
 */
open class ComponentActivity : Activity(), LifecycleOwner, ViewModelStoreOwner {
    private val registry = LifecycleRegistry.createUnsafe(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle
        get() = registry

    override val viewModelStore: ViewModelStore
        get() = store
}
