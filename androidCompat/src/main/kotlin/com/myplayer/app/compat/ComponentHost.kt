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
import android.content.res.DesktopResources
import android.util.Log
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import java.awt.Dimension
import java.awt.Frame
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.util.IdentityHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.SwingUtilities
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

    /** Минимальный размер окна активити: интерфейс рассчитан на экран не уже телефона. */
    private const val MINIMUM_WINDOW_WIDTH = 480
    private const val MINIMUM_WINDOW_HEIGHT = 480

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
        var resumed = false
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
                window.extendedState = window.extendedState and Frame.ICONIFIED.inv()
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
                updateVisibility(running)
            }
            .onFailure {
                synchronized(activities) { activities.remove(cls.name) }
            }
    }

    fun updateWindowIcon(activity: Class<out Activity>, resourceId: Int) {
        val running = synchronized(activities) { activities[activity.name] } ?: return
        val window = running.window ?: return
        val image = DesktopResources.windowIcon(resourceId) ?: return
        running.activity.desktopWindowIconResource = resourceId
        window.iconImage = image
    }

    private fun updateVisibility(running: RunningActivity) {
        val window = running.window
        val shown = window == null || (window.isVisible && window.extendedState and Frame.ICONIFIED == 0)
        if (shown == running.resumed) return
        val activity = running.activity
        if (synchronized(activities) { activities[activity.javaClass.name] } !== running) return
        running.resumed = shown
        if (shown) {
            running.lifecycle?.currentState = Lifecycle.State.STARTED
            lifecycleStep("onStart ${activity.javaClass.name}") { activity.onStart() }
            applicationCallbacks { it.dispatchActivityStarted(activity) }
            running.lifecycle?.currentState = Lifecycle.State.RESUMED
            lifecycleStep("onResume ${activity.javaClass.name}") { activity.onResume() }
            applicationCallbacks { it.dispatchActivityResumed(activity) }
        } else {
            pauseActivity(running)
        }
    }

    private fun pauseActivity(running: RunningActivity) {
        val activity = running.activity
        running.lifecycle?.currentState = Lifecycle.State.STARTED
        lifecycleStep("onPause ${activity.javaClass.name}") { activity.onPause() }
        applicationCallbacks { it.dispatchActivityPaused(activity) }
        running.lifecycle?.currentState = Lifecycle.State.CREATED
        lifecycleStep("onStop ${activity.javaClass.name}") { activity.onStop() }
        applicationCallbacks { it.dispatchActivityStopped(activity) }
    }

    /** Параметры окна Activity; отдельно от показа, чтобы проверить их без настоящего окна. */
    internal class WindowSpec(val width: Int, val height: Int, val fullScreen: Boolean, val alwaysOnTop: Boolean)

    /** Размер и поведение окна, которые Activity запросила своими desktopWindow*-свойствами. */
    internal fun windowSpec(activity: Activity): WindowSpec {
        val fullScreen = activity.desktopWindowFullScreen
        return WindowSpec(
            width = activity.desktopWindowWidth.takeIf { it > 0 } ?: ACTIVITY_WINDOW_SIZE.width,
            height = activity.desktopWindowHeight.takeIf { it > 0 } ?: ACTIVITY_WINDOW_SIZE.height,
            fullScreen = fullScreen,
            alwaysOnTop = fullScreen || activity.desktopWindowAlwaysOnTop
        )
    }

    /**
     * Показывает окно Activity (вызывается из setContent в onCreate); должна выполняться в UI-потоке.
     * Если приложение подключило AndroidCompatEnv.activityHost, окно показывает оно, иначе — ComposeWindow.
     * Полноэкранное окно (звонящий будильник) открывается без рамки поверх остальных окон и просит фокус.
     */
    @OptIn(ExperimentalComposeUiApi::class)
    fun showWindow(activity: Activity, content: @Composable () -> Unit) {
        val running = synchronized(activities) { activities.values.firstOrNull { it.activity === activity } }
        val custom = AndroidCompatEnv.activityHost
        if (custom != null) {
            // окно показывает не хост: о фокусе поля ввода горячим клавишам сообщает окружение
            custom(activity) {
                provideOwners(
                    activity, content,
                    textInputFocused = { AndroidCompatEnv.focusedTextInput?.invoke() == true },
                    sceneHasFocus = { AndroidCompatEnv.sceneHasFocus?.invoke() }
                )
            }
            return
        }
        val spec = windowSpec(activity)
        val window = running?.window ?: ComposeWindow().also { newWindow -> running?.window = newWindow }
        window.title = AndroidCompatEnv.appName
        // закрытие обрабатывается здесь: по крестику окно либо скрывается в трей, либо Activity завершается
        window.defaultCloseOperation = WindowConstants.DO_NOTHING_ON_CLOSE
        // активити может задать свой размер окна (главный экран — широкое окно, остальные — «экран»)
        window.size = Dimension(spec.width, spec.height)
        window.minimumSize = Dimension(minOf(MINIMUM_WINDOW_WIDTH, spec.width), minOf(MINIMUM_WINDOW_HEIGHT, spec.height))
        activity.desktopWindowIconResource.takeIf { it > 0 }?.let { resourceId ->
            DesktopResources.windowIcon(resourceId)?.let { window.iconImage = it }
        }
        val screen = if (spec.fullScreen) {
            window.graphicsConfiguration.device.defaultConfiguration.bounds
        } else {
            null
        }
        if (spec.fullScreen) window.isUndecorated = true
        if (spec.alwaysOnTop) runCatching { window.isAlwaysOnTop = true }
        // Esc работает как системная кнопка «Назад»: окно Compose само превращает его в событие «назад»,
        // а ComposeBackBridge в корневой композиции передаёт это событие стеку BackHandler
        // Сворачивание и скрытие в трей останавливают подписки UI, сохраняя ViewModel.
        if (running != null) {
            window.addWindowStateListener { updateVisibility(running) }
            window.addComponentListener(object : java.awt.event.ComponentAdapter() {
                override fun componentShown(e: java.awt.event.ComponentEvent) = updateVisibility(running)
                override fun componentHidden(e: java.awt.event.ComponentEvent) = updateVisibility(running)
            })
        }
        window.addWindowListener(object : WindowAdapter() {
            override fun windowClosing(e: WindowEvent) {
                if (AndroidCompatEnv.windowCloseHandler?.invoke(activity) == true) {
                    // окно только скрыто: приложение продолжает работать (трей), Activity не завершается
                    e.window.isVisible = false
                    return
                }
                // пользователь закрыл окно — это finish() активити
                finishActivity(activity, windowDisposed = false)
            }

            override fun windowClosed(e: WindowEvent) {
                // окно могли закрыть программно (dispose), минуя windowClosing — активити завершается так же
                finishActivity(activity, windowDisposed = true)
            }
        })
        // горячие клавиши не действуют, пока в фокусе поле ввода: это видно из семантики окна
        // (семантика окна включает попапы и другие корни этой сцены)
        window.setContent {
            val owners = { window.semanticsOwners }
            provideOwners(
                activity, content,
                textInputFocused = { owners().any { hasFocusedTextInput(it.rootSemanticsNode) } },
                sceneHasFocus = { owners().any { hasFocusedElement(it.rootSemanticsNode) } }
            )
        }
        // после собственного обработчика Compose (он забирает фокус первой кнопке): корню горячего окна
        window.addWindowFocusListener(object : WindowAdapter() {
            override fun windowGainedFocus(e: WindowEvent) {
                SwingUtilities.invokeLater { Hotkeys.windowFocusGained() }
            }
        })
        val hidden = AndroidCompatEnv.startHidden
        AndroidCompatEnv.startHidden = false
        if (screen != null) {
            window.setLocation(screen.x, screen.y)
            window.size = screen.size
        } else {
            window.setLocationRelativeTo(null)
        }
        window.isVisible = !hidden
        if (!hidden && (spec.fullScreen || spec.alwaysOnTop)) {
            // поверх всех окон и с фокусом, что бы ни делал перед этим пользователь
            if (spec.fullScreen) window.extendedState = Frame.MAXIMIZED_BOTH
            window.toFront()
            window.requestFocus()
            if (spec.alwaysOnTop && !window.isAlwaysOnTop) runCatching { window.isAlwaysOnTop = true }
        }
    }

    /** finish(): жизненный цикл до DESTROYED и закрытие окна. */
    fun finishActivity(activity: Activity, windowDisposed: Boolean) {
        val running = synchronized(activities) { activities.remove(activity.javaClass.name) } ?: return
        if (running.resumed) pauseActivity(running)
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

    /**
     * Владельцы жизненного цикла и ViewModel активити — внутри её композиции; туда же встаёт мост
     * «назад» для стека BackHandler (см. [ComposeBackBridge]).
     */
    @Composable
    private fun provideOwners(
        activity: Activity,
        content: @Composable () -> Unit,
        textInputFocused: () -> Boolean,
        sceneHasFocus: () -> Boolean?
    ) {
        val locals = ArrayList<ProvidedValue<*>>(2)
        (activity as? LifecycleOwner)?.let { locals.add(LocalLifecycleOwner provides it) }
        (activity as? ViewModelStoreOwner)?.let { locals.add(LocalViewModelStoreOwner provides it) }
        val hotkeyFocus = remember { FocusRequester() }
        CompositionLocalProvider(*locals.toTypedArray()) {
            ComposeBackBridge()
            // клавиша доходит сюда, только если её не поглотил сфокусированный элемент интерфейса:
            // так поля ввода и кнопки сохраняют свои клавиши, а остальное получают горячие клавиши приложения
            // при показе окна фокус у корня: так клавиши работают сразу, а не после первого клика
            LaunchedEffect(Unit) { runCatching { hotkeyFocus.requestFocus() } }
            Box(Modifier.hotkeyRoot(hotkeyFocus, textInputFocused, sceneHasFocus)) {
                content()
            }
        }
    }
}
