package android.os

/**
 * Desktop-реализация android.os.PowerManager: на ПК приложение всегда «видит» интерактивный экран,
 * а WakeLock'и превращаются в запрет засыпания системы (аналог FLAG_KEEP_SCREEN_ON).
 */
class PowerManager {
    class WakeLock internal constructor(private val tag: String) {
        var isHeld: Boolean = false
            private set

        fun acquire() {
            isHeld = true
            PreventSleep.register(tag)
        }

        fun acquire(timeout: Long) = acquire()

        fun release() {
            isHeld = false
            PreventSleep.unregister(tag)
        }

        fun setReferenceCounted(value: Boolean) {}
    }

    fun isInteractive(): Boolean = true

    fun isScreenOn(): Boolean = true

    fun isPowerSaveMode(): Boolean = false

    fun isDeviceIdleMode(): Boolean = false

    fun isIgnoringBatteryOptimizations(packageName: String?): Boolean = true

    fun newWakeLock(levelAndFlags: Int, tag: String): WakeLock = WakeLock(tag)

    fun wakeUp(time: Long) {}

    fun goToSleep(time: Long) {}

    companion object {
        const val SCREEN_BRIGHT_WAKE_LOCK = 10
        const val SCREEN_DIM_WAKE_LOCK = 6
        const val PARTIAL_WAKE_LOCK = 1
        const val FULL_WAKE_LOCK = 26
        const val ACQUIRE_CAUSES_WAKEUP = 268435456
        const val ON_AFTER_RELEASE = 268435456
        const val PROXIMITY_SCREEN_OFF_WAKE_LOCK = 32
        const val RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY = 1
    }
}

/** Реестр активных WakeLock'ов: десктопное приложение читает его, чтобы удерживать систему от сна. */
object PreventSleep {
    private val tags = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    @Volatile
    var listener: (() -> Unit)? = null

    fun register(tag: String) {
        tags.add(tag)
        listener?.invoke()
    }

    fun unregister(tag: String) {
        tags.remove(tag)
        listener?.invoke()
    }

    /** Держит ли кто-нибудь WakeLock сейчас — десктопное приложение решает, запрещать ли системе спать. */
    fun isActive(): Boolean = tags.isNotEmpty()

    val shouldKeepAwake: Boolean
        get() = tags.isNotEmpty()
}
