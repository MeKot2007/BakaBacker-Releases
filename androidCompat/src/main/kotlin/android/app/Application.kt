package android.app

import android.content.Context
import android.os.Bundle

/**
 * Desktop-реализация android.app.Application: один объект приложения, наблюдение за
 * «активити» (на Desktop — за окном/композицией) через ActivityLifecycleCallbacks.
 *
 * Экземпляр приложения устанавливается хостом через android.content.Context.installAppContext
 * — тогда Context.getApplication() возвращает его.
 */
open class Application : Context() {
    /** Наблюдатель за жизненным циклом активити; все методы как у Android. */
    interface ActivityLifecycleCallbacks {
        fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?)

        fun onActivityStarted(activity: Activity)

        fun onActivityResumed(activity: Activity)

        fun onActivityPaused(activity: Activity)

        fun onActivityStopped(activity: Activity)

        fun onActivitySaveInstanceState(activity: Activity, outState: Bundle)

        fun onActivityDestroyed(activity: Activity)
    }

    private val callbacks = ArrayList<ActivityLifecycleCallbacks>()

    fun registerActivityLifecycleCallbacks(callback: ActivityLifecycleCallbacks) {
        synchronized(callbacks) {
            if (callbacks.none { it === callback }) callbacks.add(callback)
        }
    }

    fun unregisterActivityLifecycleCallbacks(callback: ActivityLifecycleCallbacks) {
        synchronized(callbacks) { callbacks.removeAll { it === callback } }
    }

    internal fun dispatchActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        each { it.onActivityCreated(activity, savedInstanceState) }
    }

    internal fun dispatchActivityStarted(activity: Activity) = each { it.onActivityStarted(activity) }

    internal fun dispatchActivityResumed(activity: Activity) = each { it.onActivityResumed(activity) }

    internal fun dispatchActivityPaused(activity: Activity) = each { it.onActivityPaused(activity) }

    internal fun dispatchActivityStopped(activity: Activity) = each { it.onActivityStopped(activity) }

    internal fun dispatchActivitySaveInstanceState(activity: Activity, outState: Bundle) =
        each { it.onActivitySaveInstanceState(activity, outState) }

    internal fun dispatchActivityDestroyed(activity: Activity) = each { it.onActivityDestroyed(activity) }

    private inline fun each(block: (ActivityLifecycleCallbacks) -> Unit) {
        val snapshot = synchronized(callbacks) { callbacks.toList() }
        for (callback in snapshot) {
            runCatching { block(callback) }
                .onFailure { android.util.Log.w("Application", "ActivityLifecycleCallbacks failed", it) }
        }
    }

    open fun onCreate() {}

    open fun onTerminate() {}

    open fun onLowMemory() {}
}
