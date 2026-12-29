package com.myplayer.app

import android.content.Context
import com.myplayer.app.audio.DesktopAudioEngine
import kotlinx.coroutines.flow.StateFlow

/**
 * Hi-Fi тракт на Desktop. Методы те же, что у движка в :app на Android, поэтому общий UI
 * (диалог драйвера, карточка состояния) работает на обеих платформах без изменений.
 * Устройства, режимы и профили вывода обрабатывает [DesktopAudioEngine].
 */
object HiFiAudioEngine : HiFiEngineControl {
    override val state: StateFlow<HiFiEngineState> = HiFiEngineStateStore.state

    @Synchronized
    override fun ensureInitialized(context: Context) {
        DesktopAudioEngine.ensureInitialized(context.applicationContext)
    }

    override fun selectDriverMode(context: Context, mode: HiFiDriverMode) = DesktopAudioEngine.selectDriverMode(context, mode)

    override fun selectPinnedDevice(context: Context, deviceId: Int?) = DesktopAudioEngine.selectPinnedDevice(context, deviceId)
}
