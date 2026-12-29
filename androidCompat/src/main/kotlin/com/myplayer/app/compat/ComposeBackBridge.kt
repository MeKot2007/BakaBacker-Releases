package com.myplayer.app.compat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler

/**
 * Мост между стеком compat-колбэков ([androidx.activity.compose.BackHandler] → [DesktopBackDispatcher])
 * и диспетчером «назад» окна Compose Desktop.
 *
 * В настоящем окне Esc превращается в «назад» самим Compose (ComposeSceneMediator передаёт
 * не поглощённое сценой нажатие в BackNavigationEventInput), и диалоги с всплывающими меню
 * подписаны на тот же диспетчер. Мост регистрирует там один обработчик для всего стека —
 * остальные его обработчики регистрируются позже и потому стоят «выше», как отдельные окна
 * диалогов на Android: Esc сначала закрывает диалог или меню и только затем доходит до экрана.
 *
 * Без моста (окно без сцены Compose) клавишу Esc в стек доставляет хост через
 * [DesktopBackDispatcher.dispatchBack].
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ComposeBackBridge() {
    val hasCallbacks by DesktopBackDispatcher.hasEnabledCallbacksState
    BackHandler(enabled = hasCallbacks) { DesktopBackDispatcher.dispatchBack() }
}
