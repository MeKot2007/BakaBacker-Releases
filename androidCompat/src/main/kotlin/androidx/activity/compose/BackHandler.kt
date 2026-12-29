package androidx.activity.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.myplayer.app.compat.DesktopBackDispatcher

/**
 * Desktop-реализация androidx.activity.compose.BackHandler: регистрирует колбэк в
 * com.myplayer.app.compat.DesktopBackDispatcher на время присутствия в композиции.
 *
 * Как и на Android: последний добавленный включённый BackHandler имеет приоритет; при
 * enabled = false колбэк пропускается, при выходе из композиции колбэк снимается.
 *
 * Нажатие Esc приходит из окна Compose через com.myplayer.app.compat.ComposeBackBridge: диалоги
 * и меню, открытые позже этого экрана, закрываются первыми. Программно «назад» доставляется
 * через DesktopBackDispatcher.dispatchBack().
 */
@Composable
fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    val currentOnBack by rememberUpdatedState(onBack)
    val callback = remember {
        DesktopBackDispatcher.addCallback(enabled = enabled) { currentOnBack() }
    }
    SideEffect { callback.isEnabled = enabled }
    DisposableEffect(callback) {
        onDispose { DesktopBackDispatcher.removeCallback(callback) }
    }
}
