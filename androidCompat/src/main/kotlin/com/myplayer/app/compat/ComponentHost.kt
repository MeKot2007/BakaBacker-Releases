package com.myplayer.app.compat

import android.app.Activity
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.ui.awt.ComposeWindow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import java.awt.Dimension
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.util.IdentityHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.WindowConstants

/**
 * Хост компонентов общего кода на Desktop.
 *
 * На Android Service, BroadcastReceiver и Activity объявлены в манифесте, и система сама
 * создаёт их экземпляры по Intent'у. На ПК манифеста нет: хост делает то же самое внутри процесса —
 * находит класс по `intent.component.className`, создаёт экземпляр и вызывает методы жизненного цикла
 * в UI-потоке (AWT Event Dispatch Thread). Activity получает собственное Compose-окно.
 */
internal object ComponentHost {
    private const val TAG = "ComponentHost"

    /** Размер окна Activity по умолчанию: «телефонный» экран в масштабе рабочего стола. */
    private val ACTIVITY_WINDOW_SIZE = Dimension(480, 860)

    /** Класс, названный в intent.component (explicit intent). */
    fun resolveClass(intent: Intent?): Class<*>? {
        val name = intent?.component?.className ?: return null
        val loader = Thread.currentThread().contextClassLoader ?: ComponentHost::class.java.classLoader
        return runCatching { Class.forName(name, true, loader) }.getOrElse {
            Log.w(TAG, "Класс компонента не найден: $name")
            null
        }
    }

    private fun <T : Any> instantiate(cls: Class<T>): T? = runCatching {
        val constructor = cls.getDeclaredConstructor()
        constructor.isAccessible = true
        constructor.newInstance()
    }.getOrElse {
        Log.w(TAG, "Не удалось создать экземпляр ${cls.name}", it)
        null
    }

    /** Вызывает метод жизненного цикла компонента, не давая исключению уронить хост. */
    private fun <T> lifecycleStep(what: String, block: () -> T): Result<T> =
        runCatching(block).onFailure { Log.w(TAG, "Ошибка в $what", it) }

    // ---- Service: один экземпляр на класс, onStartCommand в UI-потоке --------------------------------

    private class RunningService(val service: Service) {
        val startId = AtomicInteger()
    }

    private val services = HashMap<String, RunningService>()
    private val foregroundNotificationIds = IdentityHashMap<Service, Int>()

    fun startService(context: Context, intent: Intent): ComponentName? {
        val cls = resolveClass(intent)?.takeIf { Service::class.java.isAssignableFrom(it) } ?: return null
        AndroidCompatEnv.runOnMain {
            @Suppress("UNCHECKED_CAST")
            val serviceClass = cls as Class<out Service>
            val running = synchronized(services) {
                services[cls.name] ?: instantiate(serviceClass)?.let { service ->
                    RunningService(service).also {
                        services[cls.name] = it
                        lifecycleStep("onCreate ${cls.name}") { service.onCreate() }
                    }
                }
            } ?: return@runOnMain
            val startId = running.startId.incrementAndGet()
            lifecycleStep("onStartCommand ${cls.name}") { running.service.onStartCommand(Intent(intent), 0, startId) }
        }
        return ComponentName(context.packageName, cls.name)
    }

    fun stopService(intent: Intent?): Boolean {
        val running = resolveClass(intent)?.let { cls -> synchronized(services) { services.remove(cls.name) } } ?: return false
        AndroidCompatEnv.runOnMain { destroyService(running) }
        return true
    }

    /**
     * stopSelf() (startId = -1) либо stopSelf(startId): во втором случае сервис останавливается,
     * только если после запуска с этим id не было новых.
     */
    fun stopSelf(service: Service, startId: Int): Boolean {
        val running = synchronized(services) {
            val current = services[service.javaClass.name] ?: return false
            if (current.service !== service) return false
            if (startId >= 0 && current.startId.get() != startId) return false
            services.remove(service.javaClass.name) ?: return false
        }
        AndroidCompatEnv.runOnMain { destroyService(running) }
        return true
    }

    /** startForeground(): уведомление показывается и остаётся, пока сервис работает. */
    fun startForeground(service: Service, id: Int, notification: Notification) {
        foregroundNotificationIds[service] = id
        NotificationManager.instance.notify(id, notification)
    }

    /** stopForeground(): уведомление снимается либо остаётся в шторке (DETACH). */
    fun stopForeground(service: Service, flags: Int) {
        if (flags and Service.STOP_FOREGROUND_REMOVE == 0) return
        foregroundNotificationIds.remove(service)?.let { NotificationManager.instance.cancel(it) }
    }

    private fun destroyService(running: RunningService) {
        foregroundNotificationIds.remove(running.service)?.let { NotificationManager.instance.cancel(it) }
        lifecycleStep("onDestroy ${running.service.javaClass.name}") { running.service.onDestroy() }
    }

    // ---- BroadcastReceiver: явный приёмник по component + зарегистрированные -------------------------

    fun sendBroadcast(intent: Intent) {
        val context = Context.getApplication()
        val cls = resolveClass(intent)?.takeIf { BroadcastReceiver::class.java.isAssignableFrom(it) }
        if (cls != null) {
            @Suppress("UNCHECKED_CAST")
            val receiver = instantiate(cls as Class<out BroadcastReceiver>) ?: return
            deliver(receiver, context, intent)
        }
        context.sendBroadcast(Intent(intent))
    }

    private fun deliver(receiver: BroadcastReceiver, context: Context, intent: Intent) {
        fun call() {
            runCatching { receiver.onReceive(context, Intent(intent)) }
                .onFailure { Log.w(TAG, "Ошибка в onReceive ${receiver.javaClass.name}", it) }
        }
        if (AndroidCompatEnv.isMainThread) call() else AndroidCompatEnv.runOnMain { call() }
    }

    // ---- Activity: экземпляр на класс (singleTop), своё Compose-окно ----------------------------------

    private class RunningActivity(val activity: Activity, val lifecycle: LifecycleRegistry?) {
        var window: ComposeWindow? = null
        var viewModelStore: ViewModelStore? = null
    }

    private val activities = HashMap<String, RunningActivity>()

    /** true, если Intent ведёт на Activity общего кода: тогда хост сам открывает её окно. */
    fun tryLaunchActivity(intent: Intent): Boolean {
        val cls = resolveClass(intent)?.takeIf { Activity::class.java.isAssignableFrom(it) } ?: return false
        AndroidCompatEnv.runOnMain {
            @Suppress("UNCHECKED_CAST")
            launch(cls as Class<out Activity>, intent)
        }
        return true
    }

    private fun launch(cls: Class<out Activity>, intent: Intent) {
        synchronized(activities) { activities[cls.name] }?.let { running ->
            // уже открыто (singleTop): обновляем Intent и поднимаем окно наверх
            running.activity.intent = intent
            lifecycleStep("onNewIntent ${cls.name}") { running.activity.onNewIntent(intent) }
            running.window?.let { window ->
                window.isVisible = true
                window.toFront()
            }
            return
        }
        val activity = instantiate(cls) ?: return
        activity.intent = intent
        val running = RunningActivity(activity, (activity as? LifecycleOwner)?.lifecycle as? LifecycleRegistry)
        synchronized(activities) { activities[cls.name] = running }
        running.lifecycle?.currentState = Lifecycle.State.CREATED
        lifecycleStep("onCreate ${cls.name}") { activity.onCreate(null) }
            .onSuccess {
                (activity as? ViewModelStoreOwner)?.let { running.viewModelStore = it.viewModelStore }
                applicationCallbacks { it.dispatchActivityCreated(activity, null) }
                running.lifecycle?.currentState = Lifecycle.State.STARTED
                lifecycleStep("onStart ${cls.name}") { activity.onStart() }
                applicationCallbacks { it.dispatchActivityStarted(activity) }
                running.lifecycle?.currentState = Lifecycle.State.RESUMED
                lifecycleStep("onResume ${cls.name}") { activity.onResume() }
                applicationCallbacks { it.dispatchActivityResumed(activity) }
            }
            .onFailure {
                synchronized(activities) { activities.remove(cls.name) }
            }
    }

    /**
     * Показывает окно Activity (вызывается из setContent в onCreate); должна выполняться в UI-потоке.
     * Если приложение подключило AndroidCompatEnv.activityHost, окно показывает оно, иначе — ComposeWindow.
     */
    fun showWindow(activity: Activity, content: @Composable () -> Unit) {
        val running = synchronized(activities) { activities.values.firstOrNull { it.activity === activity } }
        val provided: @Composable () -> Unit = { provideOwners(activity, content) }
        val custom = AndroidCompatEnv.activityHost
        if (custom != null) {
            custom(activity, provided)
            return
        }
        val window = running?.window ?: ComposeWindow().also { newWindow -> running?.window = newWindow }
        window.title = AndroidCompatEnv.appName
        window.defaultCloseOperation = WindowConstants.DISPOSE_ON_CLOSE
        window.size = ACTIVITY_WINDOW_SIZE
        window.addWindowListener(object : WindowAdapter() {
            override fun windowClosing(e: WindowEvent) {
                // пользователь закрыл окно — это finish() активити
                finishActivity(activity, windowDisposed = true)
            }
        })
        window.setContent { provided() }
        window.setLocationRelativeTo(null)
        window.isVisible = true
    }

    /** finish(): жизненный цикл до DESTROYED и закрытие окна. */
    fun finishActivity(activity: Activity, windowDisposed: Boolean) {
        val running = synchronized(activities) { activities.remove(activity.javaClass.name) } ?: return
        running.lifecycle?.currentState = Lifecycle.State.STARTED
        lifecycleStep("onPause ${activity.javaClass.name}") { activity.onPause() }
        applicationCallbacks { it.dispatchActivityPaused(activity) }
        running.lifecycle?.currentState = Lifecycle.State.CREATED
        lifecycleStep("onStop ${activity.javaClass.name}") { activity.onStop() }
        applicationCallbacks { it.dispatchActivityStopped(activity) }
        lifecycleStep("onDestroy ${activity.javaClass.name}") { activity.onDestroy() }
        applicationCallbacks { it.dispatchActivityDestroyed(activity) }
        running.lifecycle?.currentState = Lifecycle.State.DESTROYED
        running.viewModelStore?.clear()
        if (!windowDisposed) {
            lifecycleStep("dispose window ${activity.javaClass.name}") { running.window?.dispose() }
        }
        AndroidCompatEnv.activityFinishHandler?.let { handler -> lifecycleStep("activityFinishHandler") { handler(activity) } }
    }

    /** Application.ActivityLifecycleCallbacks приложения (если приложение создано). */
    private fun applicationCallbacks(dispatch: (Application) -> Unit) {
        (Context.getApplication() as? Application)?.let(dispatch)
    }

    /** Владельцы жизненного цикла и ViewModel активити — внутри её композиции. */
    @Composable
    private fun provideOwners(activity: Activity, content: @Composable () -> Unit) {
        val locals = ArrayList<ProvidedValue<*>>(2)
        (activity as? LifecycleOwner)?.let { locals.add(LocalLifecycleOwner provides it) }
        (activity as? ViewModelStoreOwner)?.let { locals.add(LocalViewModelStoreOwner provides it) }
        CompositionLocalProvider(*locals.toTypedArray(), content = content)
    }
}
