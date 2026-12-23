package com.myplayer.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * Единственный экран приложения: окно Activity и входящие Intent'ы (глубокие ссылки,
 * уведомления мессенджера). На Android это Activity системы, на Desktop — окно хоста
 * совместимого слоя; интерфейс плеера общий — [PlayerRootScreen].
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // на Desktop это широкое окно со значком приложения; на Android параметры не нужны
        setDesktopWindow(width = 1180, height = 760, iconResource = launcherIconResource(currentLauncherIcon(this)))
        handleIncomingOAuthIntent(intent)
        setContent {
            val playerViewModel: PlayerViewModel = viewModel()
            val uiState by playerViewModel.uiState.collectAsStateWithLifecycle()
            val appearance by remember(playerViewModel) {
                derivedStateOf(structuralEqualityPolicy()) {
                    Triple(uiState.appTheme, uiState.amoledBlack, uiState.vividTheme)
                }
            }
            MinimalPlayerTheme(
                appTheme = appearance.first,
                amoledBlack = appearance.second,
                vividTheme = appearance.third
            ) {
                // Брейкпоинты считаются от фактического размера корневого контейнера
                ProvideAdaptiveLayout {
                    PlayerRootScreen(viewModel = playerViewModel, uiState = uiState)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppPlatform.current.onPlayerVisible(true)
    }

    override fun onStop() {
        AppPlatform.current.onPlayerVisible(false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingOAuthIntent(intent)
    }

    private fun handleIncomingOAuthIntent(incoming: Intent?) {
        val notifChatId = incoming?.getIntExtra(MessengerNotificationManager.EXTRA_OPEN_MESSENGER_CHAT_ID, 0) ?: 0
        if (notifChatId > 0) {
            incoming?.removeExtra(MessengerNotificationManager.EXTRA_OPEN_MESSENGER_CHAT_ID)
            MessengerNotificationManager.requestOpenChatFromNotification(notifChatId)
        }
        val data = incoming?.data ?: return
        if (data.scheme == "bakabacker" && data.host == "spotify-callback") {
            SpotifyManager.ensureInitialized(this)
            SpotifyManager.handleAuthCallback(this, data)
        }
    }
}
