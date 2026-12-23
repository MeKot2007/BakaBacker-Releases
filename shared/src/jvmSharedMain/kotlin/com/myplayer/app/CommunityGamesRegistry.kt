package com.myplayer.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.SportsBaseball
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Единый набор параметров, который плеер передаёт в любую мини-игру от сообщества.
 * Полностью соответствует сигнатуре из инструкции Baka Backer SDK.
 */
data class CommunityGameLaunchParams(
    val currentTrack: AudioTrack?,
    val isPlaying: Boolean,
    val appTheme: AppTheme,
    val amoledBlack: Boolean,
    val gameTheme: GameTheme,
    val gameSecondaryTheme: AppTheme,
    val onSelectGameTheme: (GameTheme) -> Unit,
    val onSelectGameSecondaryTheme: (AppTheme) -> Unit,
    val onTogglePlayPause: () -> Unit,
    val onSkipNext: () -> Unit,
    val onClose: () -> Unit
)

/**
 * Описание одной мини-игры от сообщества в реестре Baka Backer.
 */
data class CommunityGameMod(
    val id: String,
    val title: String,
    val author: String,
    val description: String,
    val icon: ImageVector = Icons.Rounded.SportsEsports,
    val content: @Composable (CommunityGameLaunchParams) -> Unit
) {
    /** Готовая подпись для списка в окне «Игры Baka Backer». */
    val listSubtitle: String
        get() = if (author.isNotBlank()) "от $author • $description" else description
}

/**
 * Центральный реестр игр для вкладки «От сообщества».
 *
 * КАК ДОБАВИТЬ НОВУЮ ИГРУ ОТ ПОДПИСЧИКА:
 * 1. Положи присланный файл (например, CommunityArkanoidGame.kt) в папку com.myplayer.app.
 * 2. Добавь одну запись CommunityGameMod в список ALL ниже.
 * 3. Собери проект — игра автоматически появится во вкладке «От сообщества».
 */
object CommunityGamesRegistry {

    val ALL: List<CommunityGameMod> = listOf(
        // Аркады
        CommunityGameMod(
            id = "seal_sumo",
            title = "Тюлень-сумо",
            author = "SPR",
            description = "Вытолкни бота-тюленя за край льдины",
            icon = Icons.Rounded.AcUnit
        ) { params ->
            CommunitySealSumoScreen(
                currentTrack = params.currentTrack,
                isPlaying = params.isPlaying,
                appTheme = params.appTheme,
                amoledBlack = params.amoledBlack,
                gameTheme = params.gameTheme,
                gameSecondaryTheme = params.gameSecondaryTheme,
                onSelectGameTheme = params.onSelectGameTheme,
                onSelectGameSecondaryTheme = params.onSelectGameSecondaryTheme,
                onTogglePlayPause = params.onTogglePlayPause,
                onSkipNext = params.onSkipNext,
                onClose = params.onClose
            )
        },
        CommunityGameMod(
            id = "beat_flight",
            title = "На волне",
            author = "SPR",
            description = "Лети сквозь препятствия в ритме",
            icon = Icons.Rounded.Air
        ) { params ->
            CommunityBeatFlightScreen(
                currentTrack = params.currentTrack,
                isPlaying = params.isPlaying,
                appTheme = params.appTheme,
                amoledBlack = params.amoledBlack,
                gameTheme = params.gameTheme,
                gameSecondaryTheme = params.gameSecondaryTheme,
                onSelectGameTheme = params.onSelectGameTheme,
                onSelectGameSecondaryTheme = params.onSelectGameSecondaryTheme,
                onTogglePlayPause = params.onTogglePlayPause,
                onSkipNext = params.onSkipNext,
                onClose = params.onClose
            )
        },
        CommunityGameMod(
            id = "sky_relay",
            title = "Ввысь",
            author = "SPR",
            description = "Прыгай всё выше по небесным платформам",
            icon = Icons.Rounded.RocketLaunch
        ) { params ->
            CommunitySkyRelayScreen(
                currentTrack = params.currentTrack,
                isPlaying = params.isPlaying,
                appTheme = params.appTheme,
                amoledBlack = params.amoledBlack,
                gameTheme = params.gameTheme,
                gameSecondaryTheme = params.gameSecondaryTheme,
                onSelectGameTheme = params.onSelectGameTheme,
                onSelectGameSecondaryTheme = params.onSelectGameSecondaryTheme,
                onTogglePlayPause = params.onTogglePlayPause,
                onSkipNext = params.onSkipNext,
                onClose = params.onClose
            )
        },
        CommunityGameMod(
            id = "pinball",
            title = "Пинбол",
            author = "SPR",
            description = "Отбивай шар флипперами и копи множители",
            icon = Icons.Rounded.SportsBaseball
        ) { params ->
            CommunityPinballScreen(
                currentTrack = params.currentTrack,
                isPlaying = params.isPlaying,
                appTheme = params.appTheme,
                amoledBlack = params.amoledBlack,
                gameTheme = params.gameTheme,
                gameSecondaryTheme = params.gameSecondaryTheme,
                onSelectGameTheme = params.onSelectGameTheme,
                onSelectGameSecondaryTheme = params.onSelectGameSecondaryTheme,
                onTogglePlayPause = params.onTogglePlayPause,
                onSkipNext = params.onSkipNext,
                onClose = params.onClose
            )
        },
        CommunityGameMod(
            id = "asgore_boss",
            title = "Asgore Boss Fight",
            author = "Luk_Kuk1337",
            description = "Уворачивайся от огненных атак и собирай золотые искры",
            icon = Icons.Rounded.LocalFireDepartment
        ) { params ->
            CommunityAsgoreScreen(
                currentTrack = params.currentTrack,
                isPlaying = params.isPlaying,
                appTheme = params.appTheme,
                amoledBlack = params.amoledBlack,
                gameTheme = params.gameTheme,
                gameSecondaryTheme = params.gameSecondaryTheme,
                onSelectGameTheme = params.onSelectGameTheme,
                onSelectGameSecondaryTheme = params.onSelectGameSecondaryTheme,
                onTogglePlayPause = params.onTogglePlayPause,
                onSkipNext = params.onSkipNext,
                onClose = params.onClose
            )
        },
        // Карточные и настольные
        CommunityGameMod(
            id = "klondike",
            title = "Косынка",
            author = "SPR",
            description = "Классический карточный пасьянс",
            icon = Icons.Rounded.Style
        ) { params ->
            CommunityKlondikeScreen(
                currentTrack = params.currentTrack,
                isPlaying = params.isPlaying,
                appTheme = params.appTheme,
                amoledBlack = params.amoledBlack,
                gameTheme = params.gameTheme,
                gameSecondaryTheme = params.gameSecondaryTheme,
                onSelectGameTheme = params.onSelectGameTheme,
                onSelectGameSecondaryTheme = params.onSelectGameSecondaryTheme,
                onTogglePlayPause = params.onTogglePlayPause,
                onSkipNext = params.onSkipNext,
                onClose = params.onClose
            )
        },
        CommunityGameMod(
            id = "spider",
            title = "Паук",
            author = "SPR",
            description = "Собери все 8 карточных рядов",
            icon = Icons.Rounded.ViewModule
        ) { params ->
            CommunitySpiderScreen(
                currentTrack = params.currentTrack,
                isPlaying = params.isPlaying,
                appTheme = params.appTheme,
                amoledBlack = params.amoledBlack,
                gameTheme = params.gameTheme,
                gameSecondaryTheme = params.gameSecondaryTheme,
                onSelectGameTheme = params.onSelectGameTheme,
                onSelectGameSecondaryTheme = params.onSelectGameSecondaryTheme,
                onTogglePlayPause = params.onTogglePlayPause,
                onSkipNext = params.onSkipNext,
                onClose = params.onClose
            )
        },
        CommunityGameMod(
            id = "backgammon",
            title = "Нарды",
            author = "SPR",
            description = "Классические нарды против бота",
            icon = Icons.Rounded.Casino
        ) { params ->
            CommunityBackgammonScreen(
                currentTrack = params.currentTrack,
                isPlaying = params.isPlaying,
                appTheme = params.appTheme,
                amoledBlack = params.amoledBlack,
                gameTheme = params.gameTheme,
                gameSecondaryTheme = params.gameSecondaryTheme,
                onSelectGameTheme = params.onSelectGameTheme,
                onSelectGameSecondaryTheme = params.onSelectGameSecondaryTheme,
                onTogglePlayPause = params.onTogglePlayPause,
                onSkipNext = params.onSkipNext,
                onClose = params.onClose
            )
        },
        CommunityGameMod(
            id = "go_9x9",
            title = "Го · 9×9",
            author = "SPR",
            description = "Древняя стратегия на доске 9×9 против бота",
            icon = Icons.Rounded.GridOn
        ) { params ->
            CommunityGoScreen(
                currentTrack = params.currentTrack,
                isPlaying = params.isPlaying,
                appTheme = params.appTheme,
                amoledBlack = params.amoledBlack,
                gameTheme = params.gameTheme,
                gameSecondaryTheme = params.gameSecondaryTheme,
                onSelectGameTheme = params.onSelectGameTheme,
                onSelectGameSecondaryTheme = params.onSelectGameSecondaryTheme,
                onTogglePlayPause = params.onTogglePlayPause,
                onSkipNext = params.onSkipNext,
                onClose = params.onClose
            )
        }
    )

    fun findById(id: String?): CommunityGameMod? {
        if (id.isNullOrBlank()) return null
        return ALL.firstOrNull { it.id == id }
    }
}

/**
 * Аккуратная заглушка во вкладке «От сообщества», пока в реестре ALL ещё нет ни одного мода.
 */
@Composable
fun CommunityGamesEmptyCard(
    onOpenTelegram: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = surface,
        border = BorderStroke(1.dp, primary.copy(alpha = 0.30f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Groups,
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = "Здесь будут игры от сообщества",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Хочешь, чтобы твоя мини-игра попала в Baka Backer? Собери .kt файл по инструкции и пришли его в Telegram-канал!",
                style = MaterialTheme.typography.bodySmall,
                color = muted,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(2.dp))
            FilledTonalButton(
                onClick = onOpenTelegram,
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.SportsEsports, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("Предложить игру в Telegram")
            }
        }
    }
}

