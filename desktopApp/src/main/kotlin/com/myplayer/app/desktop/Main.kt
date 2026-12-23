package com.myplayer.app.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.window.application
import com.myplayer.app.startDesktopMainActivity
import com.myplayer.app.startDesktopPlatform
import com.myplayer.app.system.BakaBackerTray
import com.myplayer.app.system.BakaBackerWidget

fun main(args: Array<String>) {
    // окружение приложения: каталог данных, движок, библиотека папок, звуки приложения,
    // единственный экземпляр, трей и обработчики будильника
    startDesktopPlatform(args = args.toList())
    application {
        // Перекомпозиция оболочки не должна заново открывать скрытое в трей окно.
        LaunchedEffect(Unit) { startDesktopMainActivity() }
        BakaBackerTray()
        BakaBackerWidget()
    }
}
