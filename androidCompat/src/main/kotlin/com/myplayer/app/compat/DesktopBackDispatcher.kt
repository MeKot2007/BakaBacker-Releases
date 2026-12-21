package com.myplayer.app.compat

import android.util.Log
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf

/**
 * Диспетчер системной кнопки «Назад» для Desktop (аналог androidx.activity.OnBackPressedDispatcher).
 *
 * androidx.activity.compose.BackHandler регистрирует колбэки здесь; последний добавленный включённый
 * колбэк имеет приоритет. Клавиша Esc приходит через [ComposeBackBridge] — обработчик в диспетчере
 * окна Compose, где подписаны и диалоги с меню (открытые позже, они стоят «выше»). Программно
 * «назад» доставляется напрямую:
 *
 * ```
 * DesktopBackDispatcher.dispatchBack()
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
                synchronized(DispatcherLock) {
                    field = value
                    refreshEnabled()
                }
            }
            get() = synchronized(DispatcherLock) { field }
    }

    private val DispatcherLock = Any()
    private val callbacks = ArrayList<Callback>()
    private var nextId = 0L

    /** Есть ли включённые колбэки — состояние Compose: мост включается и выключается вместе с ними. */
    private val enabledState: MutableState<Boolean> = mutableStateOf(false)

    /** Доступное для композиции «есть ли включённые колбэки». */
    val hasEnabledCallbacksState: State<Boolean> get() = enabledState

    // вызывается под DispatcherLock
    private fun refreshEnabled() {
        enabledState.value = callbacks.any { it.isEnabled }
    }

    /** Добавить колбэк в конец стека (наивысший приоритет у последнего добавленного). */
    fun addCallback(enabled: Boolean = true, onBack: () -> Unit): Callback = synchronized(DispatcherLock) {
        val callback = Callback(nextId++, enabled, onBack)
        callbacks.add(callback)
        refreshEnabled()
        callback
    }

    /** Убрать колбэк из стека. */
    fun removeCallback(callback: Callback) {
        synchronized(DispatcherLock) {
            callbacks.removeAll { it === callback }
            refreshEnabled()
        }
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
        synchronized(DispatcherLock) {
            callbacks.clear()
            refreshEnabled()
        }
    }
}
