package com.myplayer.app

import android.content.Context
import kotlinx.coroutines.flow.StateFlow

/**
 * Поверхность Hi-Fi движка для интерфейса: состояние тракта, выбор режима драйвера и ЦАП.
 * Реализацию подключает платформа при запуске: Android — движок на Media3, Desktop — движок
 * приложения. Всё остальное (вывод, DSP) остаётся внутри платформы.
 */
interface HiFiEngineControl {
    val state: StateFlow<HiFiEngineState>

    fun ensureInitialized(context: Context)

    fun selectDriverMode(context: Context, mode: HiFiDriverMode)

    fun selectPinnedDevice(context: Context, deviceId: Int?)
}

/** Движок приложения для общего интерфейса; без подключённого движка тракт Hi-Fi не показывается. */
object AppHiFiEngine {
    @Volatile
    var current: HiFiEngineControl? = null

    /** Состояние тракта; пока движок не подключён — хранилище по умолчанию. */
    val state: StateFlow<HiFiEngineState>
        get() = current?.state ?: HiFiEngineStateStore.state

    fun ensureInitialized(context: Context) {
        current?.ensureInitialized(context)
    }

    fun selectDriverMode(context: Context, mode: HiFiDriverMode) {
        current?.selectDriverMode(context, mode)
    }

    fun selectPinnedDevice(context: Context, deviceId: Int?) {
        current?.selectPinnedDevice(context, deviceId)
    }
}
