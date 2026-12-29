package com.myplayer.app.system

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.ApplicationScope
import java.awt.SystemTray
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.rememberTrayState
import com.myplayer.app.AppCommand
import com.myplayer.app.AppCommands
import com.myplayer.app.currentLauncherIcon
import com.myplayer.app.launcherIconResource


/**
 * Значок в системном трее: меню плеера (воспроизведение, соседние треки, виджет, будильники,
 * открытие окна, выход) и подсказка с текущим треком. Пока значок есть, крестик главного окна
 * сворачивает приложение в трей, не останавливая планировщик будильника.
 */
@Composable
fun ApplicationScope.BakaBackerTray() {
    if (!SystemTray.isSupported()) {
        DesktopShell.trayAvailable = false
        return
    }
    val state = rememberTrayState()
    DisposableEffect(state) {
        DesktopShell.trayState = state
        DesktopShell.trayAvailable = true
        onDispose {
            DesktopShell.trayState = null
            DesktopShell.trayAvailable = false
        }
    }
    val nowPlaying by DesktopShell.nowPlaying.collectAsState()
    // смена значка приложения: композиция трея пересоздаётся и читает новый ресурс
    key(DesktopShell.iconTick.collectAsState().value) {
        Tray(
            icon = painterResource(launcherIconResource(currentLauncherIcon(androidx.compose.ui.platform.LocalContext.current))),
            state = state,
            tooltip = trayTooltip(nowPlaying),
            onAction = { DesktopShell.showMainWindow() },
            menu = {
                for (item in trayMenu(nowPlaying)) {
                    if (item.separatorBefore) Separator()
                    Item(item.label, enabled = item.enabled) { perform(item.id, nowPlaying) }
                }
            }
        )
        // В Windows onAction у AWT вызывается при двойном щелчке. Значок принадлежит
        // этому процессу и пересоздаётся вместе с Tray при смене оформления.
        DisposableEffect(Unit) {
            val icon = SystemTray.getSystemTray().trayIcons.singleOrNull()
            val listener = object : MouseAdapter() {
                override fun mouseClicked(event: MouseEvent) {
                    if (event.button == MouseEvent.BUTTON1 && event.clickCount == 1 && !event.isPopupTrigger) {
                        DesktopShell.showMainWindow()
                    }
                }
            }
            icon?.addMouseListener(listener)
            onDispose { icon?.removeMouseListener(listener) }
        }
    }
}

/** Выполняет действие меню трея. */
private fun perform(id: TrayActionId, nowPlaying: NowPlaying) {
    when (id) {
        TrayActionId.PlayPause -> DesktopShell.transport()?.let { if (it.isPlaying) it.pause() else it.play() }
        TrayActionId.Next -> DesktopShell.transport()?.seekToNextMediaItem()
        TrayActionId.Previous -> DesktopShell.transport()?.seekToPreviousMediaItem()
        TrayActionId.Widget -> DesktopShell.toggleWidget()
        TrayActionId.Alarms -> {
            // диалог будильника открыт в главном окне: сначала окно показывается
            DesktopShell.showMainWindow()
            AppCommands.send(AppCommand.OpenAlarmSettings)
        }
        TrayActionId.Open -> DesktopShell.showMainWindow()
        TrayActionId.Exit -> DesktopShell.exit()
    }
}
