package com.myplayer.app.compat

import android.util.Log

/**
 * Диспетчер системной кнопки «Назад» для Desktop (аналог androidx.activity.OnBackPressedDispatcher).
 *
 * androidx.activity.compose.BackHandler регистрирует колбэки здесь; последний добавленный включённый
 * колбэк имеет приоритет. Хост вызывает [dispatchBack] по клавише Esc:
 *
 * ```
 * Window(
 *     onKeyEvent = { event ->
 *         if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
 *             DesktopBackDispatcher.dispatchBack()
 *         } else false
 *     },
 *     ...
 * )
 * ```
 *
 * Если ни один включённый колбэк не обработал нажатие, [dispatchBack] возвращает false —
 * тогда хост может, например, закрыть окно/приложение.
 */
object DesktopBackDispatcher {

    /** Колбэк «назад» с включаемым состоянием (аналог OnBackPressedCallback). */
    class Callback internal constructor(internal val id: Long, enabled: Boolean, internal var onBack: () -> Unit) {
        @Volatile
        var isEnabled: Boolean = enabled
            set(value) {
                synchronized(DispatcherLock) { field = value }
            }
            get() = synchronized(DispatcherLock) { field }
    }

    private val DispatcherLock = Any()
    private val callbacks = ArrayList<Callback>()
    private var nextId = 0L

    /** Добавить колбэк в конец стека (наивысший приоритет у последнего добавленного). */
    fun addCallback(enabled: Boolean = true, onBack: () -> Unit): Callback = synchronized(DispatcherLock) {
        val callback = Callback(nextId++, enabled, onBack)
        callbacks.add(callback)
        callback
    }

    /** Убрать колбэк из стека. */
    fun removeCallback(callback: Callback) {
        synchronized(DispatcherLock) { callbacks.removeAll { it === callback } }
    }

    /**
     * Доставить «назад» самому верхнему включённому колбэку.
     * @return true, если колбэк был найден и вызван; false, если включённых колбэков нет.
     */
    fun dispatchBack(): Boolean {
        val target = synchronized(DispatcherLock) { callbacks.lastOrNull { it.isEnabled } } ?: return false
        return try {
            target.onBack()
            true
        } catch (t: Throwable) {
            Log.w("BackHandler", "Back callback failed", t)
            false
        }
    }

    /** Есть ли сейчас включённые колбэки (хост может решить, закрывать ли окно). */
    fun hasEnabledCallbacks(): Boolean = synchronized(DispatcherLock) { callbacks.any { it.isEnabled } }

    /** Для тестов: очистить весь стек. */
    fun clear() {
        synchronized(DispatcherLock) { callbacks.clear() }
    }
}
