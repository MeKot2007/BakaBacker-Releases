package androidx.activity.compose

import androidx.activity.result.ActivityResultContract
import androidx.activity.result.ManagedActivityResultLauncher
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.myplayer.app.compat.DesktopActivityResultRegistry

/**
 * Desktop-реализация androidx.activity.compose.rememberLauncherForActivityResult:
 * лаунчер живёт, пока вызывающий код находится в композиции, и снимает регистрацию при уходе.
 *
 * Контракты разрешений завершаются синхронно; выбор файла/папки и запуск Intent'а
 * исполняет [DesktopActivityResultRegistry].
 */
@Composable
fun <I, O> rememberLauncherForActivityResult(
    contract: ActivityResultContract<I, O>,
    onResult: (O) -> Unit
): ManagedActivityResultLauncher<I, O> {
    val currentOnResult by rememberUpdatedState(onResult)
    val key = remember { DesktopActivityResultRegistry.generateKey() }
    val launcher = remember(contract, key) {
        ManagedActivityResultLauncher(contract, key, DesktopActivityResultRegistry) { currentOnResult(it) }
    }
    DisposableEffect(launcher) {
        launcher.mount()
        onDispose { launcher.unregister() }
    }
    return launcher
}
