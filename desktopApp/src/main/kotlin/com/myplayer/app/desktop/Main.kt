package com.myplayer.app.desktop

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
        startDesktopMainActivity()
        BakaBackerTray()
        BakaBackerWidget()
    }
}
