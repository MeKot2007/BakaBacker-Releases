package android.app

import android.content.Context
import android.content.Intent
import android.os.IBinder
import com.myplayer.app.compat.ComponentHost

/**
 * Desktop-реализация android.app.Service: настоящих системных сервисов на ПК нет — «сервис»
 * исполняется в процессе приложения как обычный объект. Экземпляр создаёт ComponentHost по Intent'у
 * (startService/startForegroundService), onCreate и onStartCommand вызываются в UI-потоке,
 * stopSelf() вызывает onDestroy.
 */
open class Service : Context() {
    companion object {
        const val START_STICKY_COMPATIBILITY = 0
        const val START_STICKY = 1
        const val START_NOT_STICKY = 2
        const val START_REDELIVER_INTENT = 3

        const val STOP_FOREGROUND_REMOVE = 1
        const val STOP_FOREGROUND_DETACH = 2
    }

    /** Приложение (тот же экземпляр, что Context.getApplication()). */
    val application: Application
        get() = Context.getApplication() as? Application ?: Application()

    open fun onBind(intent: Intent?): IBinder? = null

    open fun onCreate() {}

    open fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    open fun onDestroy() {}

    /** Остановить сервис: onDestroy вызывается в UI-потоке. */
    fun stopSelf() {
        ComponentHost.stopSelf(this, -1)
    }

    /** Остановить сервис, если после запуска [startId] не было новых запусков; true, если остановлен. */
    fun stopSelfResult(startId: Int): Boolean = ComponentHost.stopSelf(this, startId)

    fun stopSelf(startId: Int) {
        ComponentHost.stopSelf(this, startId)
    }

    /** Сервис начинает работать «на виду»: уведомление показывается, пока сервис жив. */
    fun startForeground(id: Int, notification: Notification?) = startForeground(id, notification, 0)

    fun startForeground(id: Int, notification: Notification?, foregroundServiceType: Int) {
        if (notification == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            return
        }
        ComponentHost.startForeground(this, id, notification)
    }

    @Suppress("DEPRECATION")
    fun stopForeground(flags: Int) = ComponentHost.stopForeground(this, flags)

    /** Устаревший на Android вариант: убрать уведомление вместе со статусом foreground либо оставить его. */
    @Deprecated("Use stopForeground(int)", ReplaceWith("stopForeground(if (removeNotification) STOP_FOREGROUND_REMOVE else STOP_FOREGROUND_DETACH)"))
    fun stopForeground(removeNotification: Boolean) =
        ComponentHost.stopForeground(this, if (removeNotification) STOP_FOREGROUND_REMOVE else STOP_FOREGROUND_DETACH)

    open fun onTaskRemoved(rootIntent: Intent?) {}

    open fun onLowMemory() {}

    open fun onTrimMemory(level: Int) {}

    open fun onConfigurationChanged(newConfig: Any?) {}

    open fun onRebind(intent: Intent?) {}

    open fun onUnbind(intent: Intent?): Boolean = true
}
