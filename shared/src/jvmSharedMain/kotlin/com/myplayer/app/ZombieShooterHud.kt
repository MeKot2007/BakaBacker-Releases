package com.myplayer.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal enum class ZombieExitConfirmKind { TO_LOBBY, RESTART, CLOSE }

private data class InteractPromptSpec(
    val accent: Color,
    val icon: ImageVector,
    val label: String,
    val clickable: Boolean
)

// ==================== Короткие подписи без «простыней» текста ====================

private fun ZombieLocation.shortCardName(): String = when (this) {
    ZombieLocation.OUTPOST_7 -> "Аванпост-7"
    ZombieLocation.MELTDOWN_LAB -> "Реактор «Омега»"
    ZombieLocation.VACCINE_SUBWAY -> "Станция «Надежда»"
    ZombieLocation.ONSLAUGHT_HELIPAD -> "Вертолётная"
}

private fun ZombieLocation.shortTag(): String = when (this) {
    ZombieLocation.OUTPOST_7 -> "БОЧКИ · АММО"
    ZombieLocation.MELTDOWN_LAB -> "КИСЛОТА · КРИО"
    ZombieLocation.VACCINE_SUBWAY -> "МЕТРО · ПЕРРОН"
    ZombieLocation.ONSLAUGHT_HELIPAD -> "ТУРЕЛИ · СВЕТ"
}

private fun ZombieClass.shortSkillQ(): String = when (this) {
    ZombieClass.ASSAULT -> "Адреналин"
    ZombieClass.MEDIC -> "Био-поле"
    ZombieClass.HEAVY -> "Бастион"
}

private fun ZombieClass.shortSkillE(): String = when (this) {
    ZombieClass.ASSAULT -> "ББ-пули 5с"
    ZombieClass.MEDIC -> "Крио-бомба"
    ZombieClass.HEAVY -> "Автотурель"
}

private fun shortSkillStat(cls: ZombieClass, nodeIndex: Int): String = when (nodeIndex) {
    0 -> when (cls) {
        ZombieClass.ASSAULT -> "+3% урона за ранг · крит-серия"
        ZombieClass.MEDIC -> "+3% стойкость · +2 HP/с отряду"
        ZombieClass.HEAVY -> "+4% брони · +10 макс. HP за ранг"
    }
    1 -> when (cls) {
        ZombieClass.ASSAULT -> "Автолечение · +6% урон ББ-пуль"
        ZombieClass.MEDIC -> "+40% скорость поднятия · крио"
        ZombieClass.HEAVY -> "Оглушение 0.6с · +6 урон турели"
    }
    2 -> "+8 макс. HP · +2% брони и скорости"
    else -> "+4% перезарядка · +3% крит · -5% откат"
}

// ==================== Общая шапка игры ====================

@Composable
internal fun ZombieTopHeaderBar(
    palette: ZombieArenaPalette,
    currentTrack: AudioTrack?,
    isPlaying: Boolean,
    audioEnabled: Boolean,
    isCoopMatch: Boolean,
    isPaused: Boolean,
    gameTheme: GameTheme,
    gameSecondaryTheme: AppTheme,
    amoledBlack: Boolean,
    onSelectGameTheme: (GameTheme) -> Unit,
    onSelectGameSecondaryTheme: (AppTheme) -> Unit,
    onSkipPrevious: (() -> Unit)? = null,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleAudio: () -> Unit,
    fullscreen: Boolean,
    onToggleFullscreen: (() -> Unit)?,
    onMenuOpened: () -> Unit,
    onRestartSolo: (() -> Unit)?,
    onResumeSolo: (() -> Unit)?,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Rounded.Close, contentDescription = "Закрыть", tint = palette.textPrimary)
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "ЗОМБИ-ШУТЕР",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.2.sp,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.accent.copy(alpha = 0.2f))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text("SAS", fontSize = 8.5.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = palette.accent)
                }
            }
            if (currentTrack != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        modifier = Modifier.size(10.dp),
                        tint = palette.accent
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = currentTrack.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (currentTrack != null) {
            if (onSkipPrevious != null) {
                IconButton(onClick = onSkipPrevious, modifier = Modifier.size(26.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "Предыдущий трек",
                        tint = palette.textMuted,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
            IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(26.dp)) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Музыка",
                    tint = palette.accent,
                    modifier = Modifier.size(17.dp)
                )
            }
            IconButton(onClick = onSkipNext, modifier = Modifier.size(26.dp)) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Следующий трек",
                    tint = palette.textMuted,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
        if (onToggleFullscreen != null) {
            IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(30.dp).testTag("zombie-fullscreen")) {
                Icon(
                    imageVector = if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    contentDescription = if (fullscreen) "В окно (F11)" else "На весь экран (F11)",
                    tint = palette.textPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        IconButton(onClick = onToggleAudio, modifier = Modifier.size(28.dp)) {
            Icon(
                imageVector = if (audioEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                contentDescription = "Звук эффектов",
                tint = if (audioEnabled) palette.accent else palette.textMuted,
                modifier = Modifier.size(18.dp)
            )
        }
        GameMenuIconButton(
            currentTheme = gameTheme,
            currentSecondaryTheme = gameSecondaryTheme,
            amoledBlack = amoledBlack,
            onSelectTheme = onSelectGameTheme,
            onSelectSecondaryTheme = onSelectGameSecondaryTheme,
            tint = palette.accent,
            leaderboardGame = LeaderboardGame.ZOMBIE,
            onRestart = if (!isCoopMatch) onRestartSolo else null,
            restartLabel = "Заново",
            onMenuOpened = onMenuOpened,
            isPaused = !isCoopMatch && isPaused,
            onResume = if (!isCoopMatch) onResumeSolo else null
        )
    }
}

// ==================== Полноэкранный Hub ====================

@Composable
internal fun ZombieHubScreen(
    tab: ZombieScreenTab,
    profile: ZombiePlayerProfile,
    palette: ZombieArenaPalette,
    coopSession: ZombieCoopSession,
    lastRunWave: Int,
    lastRunScore: Int,
    lastRunKills: Int,
    lastRunCrits: Int,
    lastRunXp: Int,
    lastRunCredits: Int,
    lastRunStrongboxes: Int,
    lastRunCases: List<ZombieLootCase> = emptyList(),
    lastRunWasCoop: Boolean,
    onSelectTab: (ZombieScreenTab) -> Unit,
    onUpdateProfile: (ZombiePlayerProfile) -> Unit,
    onLaunchSolo: () -> Unit,
    onLaunchCoopHost: () -> Unit,
    onRefreshCoopLobbyProfile: (ready: Boolean) -> Unit,
    onReplayFromPostMatch: () -> Unit
) {
    val adaptive = LocalAdaptiveLayout.current
    val useTwoPane = adaptive.useTwoPane

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 4.dp)
    ) {
        if (tab != ZombieScreenTab.POST_MATCH) {
            ZombieHubTabBar(
                activeTab = tab,
                skillPoints = profile.skillPoints,
                caseCount = profile.cases.size,
                credits = profile.credits,
                materials = profile.materials,
                palette = palette,
                onSelectTab = onSelectTab
            )
            Spacer(Modifier.height(10.dp))
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                ZombieScreenTab.LOBBY -> ZombieLobbyHubTab(
                    profile = profile,
                    palette = palette,
                    useTwoPane = useTwoPane,
                    onUpdateProfile = onUpdateProfile,
                    onLaunchSolo = onLaunchSolo,
                    onOpenCoop = { onSelectTab(ZombieScreenTab.COOP_LOBBY) },
                    onOpenClasses = { onSelectTab(ZombieScreenTab.CLASS_SKILLS) },
                    onOpenArsenal = { onSelectTab(ZombieScreenTab.ARSENAL) }
                )
                ZombieScreenTab.CLASS_SKILLS -> ZombieClassSkillsTab(
                    profile = profile,
                    palette = palette,
                    useTwoPane = useTwoPane,
                    onUpdateProfile = onUpdateProfile
                )
                ZombieScreenTab.ARSENAL -> ZombieArsenalTab(
                    profile = profile,
                    palette = palette,
                    useTwoPane = useTwoPane,
                    onUpdateProfile = onUpdateProfile
                )
                ZombieScreenTab.COOP_LOBBY -> ZombieCoopLobbyTab(
                    profile = profile,
                    palette = palette,
                    useTwoPane = useTwoPane,
                    coopSession = coopSession,
                    onUpdateProfile = onUpdateProfile,
                    onRefreshCoopLobbyProfile = onRefreshCoopLobbyProfile,
                    onLaunchCoopHost = onLaunchCoopHost
                )
                ZombieScreenTab.POST_MATCH -> ZombiePostMatchTab(
                    profile = profile,
                    palette = palette,
                    useTwoPane = useTwoPane,
                    wave = lastRunWave,
                    score = lastRunScore,
                    kills = lastRunKills,
                    crits = lastRunCrits,
                    xpEarned = lastRunXp,
                    creditsEarned = lastRunCredits,
                    strongboxes = lastRunStrongboxes,
                    earnedCases = lastRunCases,
                    wasCoop = lastRunWasCoop,
                    matchEnd = coopSession.matchEndSummary,
                    onReplay = onReplayFromPostMatch,
                    onOpenCases = { onSelectTab(ZombieScreenTab.ARSENAL) },
                    onBackToHub = { onSelectTab(ZombieScreenTab.LOBBY) }
                )
                ZombieScreenTab.COMBAT -> Unit
            }
        }
    }
}

@Composable
private fun ZombieHubTabBar(
    activeTab: ZombieScreenTab,
    skillPoints: Int,
    caseCount: Int,
    credits: Int,
    materials: Int,
    palette: ZombieArenaPalette,
    onSelectTab: (ZombieScreenTab) -> Unit
) {
    val tabs = listOf(
        ZombieScreenTab.LOBBY to "Лобби",
        ZombieScreenTab.CLASS_SKILLS to if (skillPoints > 0) "Класс +$skillPoints" else "Класс",
        ZombieScreenTab.ARSENAL to if (caseCount > 0) "Арсенал ($caseCount)" else "Арсенал",
        ZombieScreenTab.COOP_LOBBY to "Кооп 2–4P"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.barBg.copy(alpha = 0.88f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tabs.forEach { (tabItem, label) ->
            val selected = activeTab == tabItem
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(
                        if (selected) Brush.horizontalGradient(listOf(palette.accent, palette.accent.copy(alpha = 0.82f)))
                        else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                    )
                    .clickable { onSelectTab(tabItem) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontSize = 11.5.sp,
                    fontWeight = if (selected) FontWeight.Black else FontWeight.SemiBold,
                    color = if (selected) palette.onAccent else palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = Color(0xFFFBBF24).copy(alpha = 0.15f),
            border = BorderStroke(1.dp, Color(0xFFFBBF24).copy(alpha = 0.45f))
        ) {
            Text(
                text = "$$credits",
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                color = Color(0xFFFBBF24),
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                maxLines = 1
            )
        }
        if (materials > 0) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xFF38BDF8).copy(alpha = 0.14f),
                border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.45f))
            ) {
                Text(
                    text = "⚙$materials",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    color = Color(0xFF7DD3FC),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                    maxLines = 1
                )
            }
        }
    }
}

// ==================== Вкладка ЛОББИ (визуальный шоукейс + 2×2 карты) ====================

@Composable
private fun ZombieLobbyHubTab(
    profile: ZombiePlayerProfile,
    palette: ZombieArenaPalette,
    useTwoPane: Boolean,
    onUpdateProfile: (ZombiePlayerProfile) -> Unit,
    onLaunchSolo: () -> Unit,
    onOpenCoop: () -> Unit,
    onOpenClasses: () -> Unit,
    onOpenArsenal: () -> Unit
) {
    val cls = profile.selectedClass
    val slots = ZombiePlayerProfile.normalizeEquippedSlots(profile.equippedWeapons, profile.unlockedWeapons, cls, autoFillCompatible = false)
    val primaryWeapon = profile.primaryEquippedWeapon(cls)
    val xpNeed = profile.xpNeededForNext().coerceAtLeast(1)
    val xpFrac = (profile.xp.toFloat() / xpNeed).coerceIn(0f, 1f)
    val stats = profile.computeStatBreakdown(cls)
    var showOperativeDetails by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    if (confirmReset) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Сбросить прогресс шутера?") },
            text = { Text("Уровень, навыки, валюта, оружие, броня, кейсы и местные рекорды всех классов будут удалены без возможности отмены. Имя, настройки и другие игры сохранятся.") },
            dismissButton = {
                OutlinedButton(onClick = { confirmReset = false }) { Text("Отмена") }
            },
            confirmButton = {
                Button(
                    modifier = Modifier.testTag("zombie-reset-confirm"),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB32C42)),
                    onClick = {
                        confirmReset = false
                        onUpdateProfile(profile.resetProgress())
                    }
                ) { Text("Сбросить", color = Color.White) }
            }
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val compactLandscape = useTwoPane && maxHeight < 460.dp
    val operativeAndLaunch: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(if (compactLandscape) 6.dp else 10.dp)) {
            // Витрина бойца: крупный рендер оперативника + минимум текста
            TacticalCard(
                accent = cls.accentColor,
                palette = palette,
                highlighted = true,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(if (compactLandscape) 9.dp else 14.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compactLandscape) 7.dp else 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (compactLandscape) 8.dp else 12.dp)
                    ) {
                        // Голографический стенд оперативника (кликабельно -> Класс)
                        Box(
                            modifier = Modifier
                                .size(when { compactLandscape -> 84.dp; useTwoPane -> 168.dp; else -> 112.dp })
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black.copy(alpha = 0.34f))
                                .border(1.dp, cls.accentColor.copy(alpha = 0.32f), RoundedCornerShape(12.dp))
                                .clickable(onClick = onOpenClasses)
                        ) {
                            ZombieOperativeShowcase(
                                cls = cls,
                                weapon = primaryWeapon,
                                weaponTier = primaryWeapon?.let { profile.weaponTier(it) } ?: ZombieItemTier.STANDARD,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 5.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color.Black.copy(alpha = 0.65f))
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = "LV.${profile.level}",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    color = cls.accentColor
                                )
                            }
                        }

                        // Справа: имя класса, XP-шкала, рекорды и 2 чипа навыков
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (compactLandscape) 5.dp else 8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = cls.title,
                                    fontSize = when { compactLandscape -> 15.sp; useTwoPane -> 19.sp; else -> 16.sp },
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 0.6.sp,
                                    color = cls.accentColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (profile.skillPoints > 0) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color(0xFFFDE047),
                                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onOpenClasses)
                                    ) {
                                        Text(
                                            text = if (compactLandscape) "+${profile.skillPoints} SP" else "+${profile.skillPoints} очк. навыка",
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Black,
                                            color = Color.Black,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }

                            // Компактные рекорды и кнопка деталей статов (по касанию)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconStatPill(Icons.Rounded.EmojiEvents, "${profile.bestScore}", Color(0xFFFDE047))
                                IconStatPill(Icons.Rounded.Bolt, "В${profile.bestWave}", palette.accent)
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = if (showOperativeDetails) cls.accentColor.copy(alpha = 0.24f) else Color.Black.copy(alpha = 0.34f),
                                    border = BorderStroke(1.dp, cls.accentColor.copy(alpha = if (showOperativeDetails) 0.85f else 0.35f)),
                                    modifier = Modifier.clip(RoundedCornerShape(7.dp)).clickable { showOperativeDetails = !showOperativeDetails }
                                ) {
                                    Text(
                                        text = if (showOperativeDetails) "Скрыть" else "HP ${stats.totalHp}",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (showOperativeDetails) cls.accentColor else palette.textPrimary,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                                if (profile.cases.isNotEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(7.dp),
                                        color = Color(0xFF2EE59D).copy(alpha = 0.18f),
                                        border = BorderStroke(1.dp, Color(0xFF2EE59D).copy(alpha = 0.72f)),
                                        modifier = Modifier.clip(RoundedCornerShape(7.dp)).clickable(onClick = onOpenArsenal)
                                    ) {
                                        Text(
                                            text = "Кейсы: ${profile.cases.size}",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Black,
                                            fontFamily = FontFamily.Monospace,
                                            color = Color(0xFF2EE59D),
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }

                            // XP-бар без длинных подписей
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("XP", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = palette.textMuted)
                                    Text("${profile.xp}/$xpNeed", fontSize = 9.5.sp, fontFamily = FontFamily.Monospace, color = palette.textPrimary)
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Color.Black.copy(alpha = 0.48f))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(xpFrac)
                                            .fillMaxHeight()
                                            .background(Brush.horizontalGradient(listOf(cls.accentColor, Color.White.copy(alpha = 0.85f))))
                                    )
                                }
                            }

                            // Компактные иконки навыков [Q] / [E]
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MiniKeyTag("Q", cls.shortSkillQ(), cls.accentColor, Modifier.weight(1f).clickable(onClick = onOpenClasses))
                                MiniKeyTag("E", cls.shortSkillE(), Color(0xFF38BDF8), Modifier.weight(1f).clickable(onClick = onOpenClasses))
                            }
                        }
                    }

                    if (showOperativeDetails) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(Color.Black.copy(alpha = 0.34f))
                                .border(1.dp, cls.accentColor.copy(alpha = 0.28f), RoundedCornerShape(9.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "Здоровье: ${stats.baseHp} (класс) + ${stats.armorHp} (броня)${if (stats.skillHp > 0) " + ${stats.skillHp} (навык)" else ""} = ${stats.totalHp} HP · Эфф. HP: ${stats.effectiveHp}",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFF2EE59D)
                            )
                            Text(
                                text = "Броня: ${stats.baseArmorPct}% → ${stats.totalArmorPct}% (+${stats.totalArmorPct - stats.baseArmorPct}%) · Скорость: ${stats.baseSpeed} → ${stats.totalSpeed}",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = palette.textPrimary
                            )
                            Text(
                                text = "Оружие ${cls.title}: ${cls.specializationSummary} · Броня общая, стволы остаются в инвентаре.",
                                fontSize = 9.5.sp,
                                color = palette.textMuted
                            )
                        }
                    }

                    // Визуальная полоса 3 экипированных стволов или кулаков (тап -> Арсенал)
                    val allSlotsEmpty = slots.all { it == null }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        slots.forEachIndexed { idx, w ->
                            val tier = w?.let { profile.weaponTier(it) } ?: ZombieItemTier.STANDARD
                            val lvl = w?.let { profile.weaponLevel(it) } ?: 1
                            val showFists = idx == 0 && allSlotsEmpty
                            val borderTint = when {
                                w != null -> tier.color.copy(alpha = 0.48f)
                                showFists -> cls.accentColor.copy(alpha = 0.45f)
                                else -> Color.White.copy(alpha = 0.14f)
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(when { compactLandscape -> 46.dp; useTwoPane -> 66.dp; else -> 54.dp })
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color.Black.copy(alpha = 0.34f))
                                    .border(1.dp, borderTint, RoundedCornerShape(9.dp))
                                    .clickable(onClick = onOpenArsenal)
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            ) {
                                if (w == null && !showFists) {
                                    Text(
                                        text = "${idx + 1} · Пусто",
                                        color = palette.textMuted,
                                        fontSize = 11.sp,
                                        modifier = Modifier.align(Alignment.Center)
                                    )
                                } else {
                                    ZombieWeaponSideArt(
                                        weapon = w,
                                        tier = tier,
                                        showBackdropGlow = false,
                                        modifier = Modifier.fillMaxSize().padding(top = 6.dp, bottom = 6.dp)
                                    )
                                    Text(
                                        text = "${idx + 1}",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Black,
                                        fontFamily = FontFamily.Monospace,
                                        color = palette.textMuted,
                                        modifier = Modifier.align(Alignment.TopStart)
                                    )
                                    if (w != null) {
                                        Text(
                                            text = "Lv.$lvl",
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Black,
                                            fontFamily = FontFamily.Monospace,
                                            color = tier.color,
                                            modifier = Modifier.align(Alignment.TopEnd)
                                        )
                                    }
                                    Text(
                                        text = w?.shortTitle ?: "Кулаки",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (w != null) palette.textPrimary else cls.accentColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.align(Alignment.BottomStart)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Компактный выбор сложности (одна строка без заголовков)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                ZombieDifficulty.entries.forEach { diff ->
                    val selected = profile.selectedDifficulty == diff
                    val col = when (diff) {
                        ZombieDifficulty.NORMAL -> Color(0xFF2EE59D)
                        ZombieDifficulty.HARD -> Color(0xFFF59E0B)
                        ZombieDifficulty.NIGHTMARE -> Color(0xFFEF4444)
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) col.copy(alpha = 0.22f) else palette.barBg.copy(alpha = 0.9f),
                        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) col else Color.White.copy(alpha = 0.10f)),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onUpdateProfile(profile.copy(selectedDifficulty = diff)) }
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = if (compactLandscape) 5.dp else 9.dp, horizontal = 6.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = diff.title,
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.Black else FontWeight.Bold,
                                color = if (selected) col else palette.textPrimary,
                                maxLines = 1
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "×${diff.rewardMul}",
                                fontSize = 9.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) col.copy(alpha = 0.9f) else palette.textMuted
                            )
                        }
                    }
                }
            }
            // Компактные настройки (на узких по высоте телефонах уходят под прокрутку, чтобы «В бой!» всегда был виден)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (profile.selectedDifficulty != ZombieDifficulty.NORMAL) "Без автовоскрешения · Награды ×${profile.selectedDifficulty.rewardMul}" else "Множитель ×${profile.selectedDifficulty.rewardMul}: очки, опыт, кредиты · HP ×${profile.selectedDifficulty.hpMul}",
                    fontSize = 9.5.sp,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = if (profile.deathAnimationEnabled) palette.accent.copy(alpha = 0.16f) else palette.barBg,
                    border = BorderStroke(1.dp, if (profile.deathAnimationEnabled) palette.accent.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier
                        .testTag("zombie-death-anim-toggle")
                        .clip(RoundedCornerShape(7.dp))
                        .clickable { onUpdateProfile(profile.copy(deathAnimationEnabled = !profile.deathAnimationEnabled)) }
                ) {
                    Text(
                        text = if (profile.deathAnimationEnabled) "Сцена гибели: ВКЛ" else "Сцена гибели: ВЫКЛ",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (profile.deathAnimationEnabled) palette.accent else palette.textMuted,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Приближение камеры",
                    fontSize = 9.5.sp,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                ZombieCameraZoomControl(
                    zoom = profile.cameraZoom,
                    palette = palette,
                    compact = false,
                    onZoomOut = {
                        val next = (profile.cameraZoom - ZOMBIE_CAMERA_ZOOM_STEP).coerceIn(ZOMBIE_CAMERA_ZOOM_MIN, ZOMBIE_CAMERA_ZOOM_MAX)
                        onUpdateProfile(profile.copy(cameraZoom = next))
                    },
                    onZoomIn = {
                        val next = (profile.cameraZoom + ZOMBIE_CAMERA_ZOOM_STEP).coerceIn(ZOMBIE_CAMERA_ZOOM_MIN, ZOMBIE_CAMERA_ZOOM_MAX)
                        onUpdateProfile(profile.copy(cameraZoom = next))
                    },
                    onResetBase = {
                        onUpdateProfile(profile.copy(cameraZoom = ZOMBIE_CAMERA_ZOOM_BASE))
                    }
                )
            }
        }
    }

    val resetButton: @Composable () -> Unit = {
        androidx.compose.material3.TextButton(
            onClick = { confirmReset = true },
            modifier = Modifier.testTag("zombie-reset-progress")
        ) { Text("Сбросить прогресс шутера", color = Color(0xFFFF8896), fontSize = 12.sp) }
    }

    val launchButtons: @Composable () -> Unit = {
        val launchBtnHeight = if (compactLandscape) 48.dp else 52.dp
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onLaunchSolo,
                modifier = Modifier.weight(1.35f).height(launchBtnHeight),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("В бой!", fontSize = if (compactLandscape) 14.sp else 16.sp, fontWeight = FontWeight.Black, letterSpacing = 0.5.sp)
            }
            OutlinedButton(
                onClick = onOpenCoop,
                modifier = Modifier.weight(1f).height(launchBtnHeight),
                border = BorderStroke(1.5.dp, Color(0xFF38BDF8)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.Groups, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(5.dp))
                Text("Кооп 2–4P", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF38BDF8), maxLines = 1)
            }
        }
    }

    // 2×2 сетка иллюстрированных карт (без «простыней» текста)
    val locationsGrid: @Composable () -> Unit = {
        val locs = ZombieLocation.entries
        val cardHeight = when {
            compactLandscape -> 114.dp
            useTwoPane -> 192.dp
            else -> 112.dp
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ЛОКАЦИИ",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.4.sp,
                    color = palette.textMuted
                )
                Text(
                    text = profile.selectedLocation.shortCardName(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = profile.selectedLocation.accentColor
                )
            }
            for (rowIdx in 0 until 2) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (colIdx in 0 until 2) {
                        val loc = locs[rowIdx * 2 + colIdx]
                        val selected = profile.selectedLocation == loc
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(cardHeight)
                                .clip(RoundedCornerShape(12.dp))
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) loc.accentColor else Color.White.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { onUpdateProfile(profile.copy(selectedLocation = loc)) }
                        ) {
                            ZombieLocationArt(location = loc, modifier = Modifier.fillMaxSize())

                            // Верхний тег особенности (2 слова)
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(7.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color.Black.copy(alpha = 0.62f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = loc.shortTag(),
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = loc.accentColor
                                )
                            }

                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = loc.accentColor,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(7.dp)
                                        .size(20.dp)
                                )
                            }

                            // Только название локации поверх тёмного градиента
                            Text(
                                text = loc.shortCardName(),
                                fontSize = if (useTwoPane) 14.sp else 12.5.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (useTwoPane) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(0.95f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(if (compactLandscape) 5.dp else 10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .verticalScroll(rememberScrollState())
                ) {
                    operativeAndLaunch()
                }
                launchButtons()
            }
            Column(modifier = Modifier.weight(1.05f).verticalScroll(rememberScrollState())) {
                locationsGrid()
                resetButton()
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            operativeAndLaunch()
            launchButtons()
            locationsGrid()
            resetButton()
            Spacer(Modifier.height(8.dp))
        }
    }
    }
}

@Composable
private fun IconStatPill(icon: ImageVector, value: String, color: Color) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(7.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(12.dp))
        Text(value, fontSize = 11.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = color)
    }
}

@Composable
private fun MiniKeyTag(key: String, label: String, accent: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(Color.Black.copy(alpha = 0.36f))
            .border(1.dp, accent.copy(alpha = 0.38f), RoundedCornerShape(7.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(key, fontSize = 9.5.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = accent)
        Text(label, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.9f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ==================== Вкладка КЛАСС И НАВЫКИ ====================

@Composable
private fun ZombieClassSkillsTab(
    profile: ZombiePlayerProfile,
    palette: ZombieArenaPalette,
    useTwoPane: Boolean,
    onUpdateProfile: (ZombiePlayerProfile) -> Unit
) {
    val selectedCls = profile.selectedClass
    val ranks = profile.skillRanksFor(selectedCls)
    val nodes = remember(selectedCls) { zombieClassSkillNodes(selectedCls) }

    val classCards: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ZombieClass.entries.forEach { cls ->
                val selected = cls == selectedCls
                val clsPreviewWeapon = profile.primaryEquippedWeapon(cls)
                TacticalCard(
                    accent = cls.accentColor,
                    palette = palette,
                    highlighted = selected,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onUpdateProfile(profile.selectClass(cls)) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black.copy(alpha = 0.38f))
                                .border(1.dp, cls.accentColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                        ) {
                            ZombieOperativeAvatar(cls = cls, weapon = clsPreviewWeapon, modifier = Modifier.fillMaxSize())
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text(cls.title, fontSize = 14.5.sp, fontWeight = FontWeight.Black, color = cls.accentColor)
                                if (selected) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = cls.accentColor, modifier = Modifier.size(18.dp))
                                }
                            }
                            Text(
                                text = cls.specializationSummary,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val clsStats = profile.computeStatBreakdown(cls)
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                IconStatPill(Icons.Rounded.Favorite, "${clsStats.totalHp} (${clsStats.effectiveHp})", Color(0xFF2EE59D))
                                IconStatPill(Icons.Rounded.Shield, "${clsStats.totalArmorPct}%", Color(0xFF38BDF8))
                                IconStatPill(Icons.Rounded.Bolt, "${clsStats.totalSpeed}", Color(0xFFFACC15))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MiniKeyTag("Q", cls.shortSkillQ(), cls.accentColor, Modifier.weight(1f))
                                MiniKeyTag("E", cls.shortSkillE(), Color(0xFF38BDF8), Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }

    val skillTree: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TacticalCard(accent = selectedCls.accentColor, palette = palette, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("НАВЫКИ · ${selectedCls.title}", fontSize = 11.5.sp, fontWeight = FontWeight.Black, letterSpacing = 0.8.sp, color = palette.textPrimary)
                    Text(
                        text = "Очки навыков: ${profile.skillPoints}",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = if (profile.skillPoints > 0) Color(0xFFFDE047) else palette.textMuted
                    )
                }
            }
            val selStats = profile.computeStatBreakdown(selectedCls)
            Text(
                text = "Итог ${selectedCls.title}: ${selStats.baseHp} + ${selStats.armorHp} (броня)${if (selStats.skillHp > 0) " + ${selStats.skillHp} (навык)" else ""} = ${selStats.totalHp} HP · Эфф. HP: ${selStats.effectiveHp}",
                fontSize = 10.sp,
                color = palette.textMuted
            )

            nodes.forEach { node ->
                val curRank = ranks[node.index]
                val canUpgrade = profile.skillPoints > 0 && curRank < ZOMBIE_MAX_SKILL_RANK
                TacticalCard(accent = selectedCls.accentColor, palette = palette, highlighted = curRank > 0, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(selectedCls.accentColor.copy(alpha = 0.14f))
                                .border(1.dp, selectedCls.accentColor.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                        ) {
                            ZombieSkillGlyph(cls = selectedCls, nodeIndex = node.index, accent = selectedCls.accentColor, modifier = Modifier.fillMaxSize())
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text(node.title, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = palette.textPrimary)
                                Text("$curRank/$ZOMBIE_MAX_SKILL_RANK", fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = selectedCls.accentColor)
                            }
                            Text(shortSkillStat(selectedCls, node.index), fontSize = 10.5.sp, color = palette.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                repeat(ZOMBIE_MAX_SKILL_RANK) { step ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(5.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(if (step < curRank) selectedCls.accentColor else Color.Black.copy(alpha = 0.45f))
                                    )
                                }
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (canUpgrade) selectedCls.accentColor else Color.White.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, if (canUpgrade) selectedCls.accentColor else Color.White.copy(alpha = 0.16f)),
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable(enabled = canUpgrade) {
                                    profile.allocateSkillPoint(selectedCls, node.index)?.let(onUpdateProfile)
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Улучшить навык",
                                    tint = if (canUpgrade) Color.Black else palette.textMuted.copy(alpha = 0.55f),
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (useTwoPane) {
        Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) { classCards() }
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) { skillTree() }
        }
    } else {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            classCards()
            skillTree()
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun StatChip(text: String, accent: Color, palette: ZombieArenaPalette) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = accent.copy(alpha = 0.14f)
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = palette.textPrimary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            maxLines = 1
        )
    }
}

// ==================== Вкладка АРСЕНАЛ (Кейсы с боссов + личный инвентарь) ====================

private enum class ArsenalSubTab { CASES, WEAPONS, ARMOR }

@Composable
internal fun ZombieArsenalTab(
    profile: ZombiePlayerProfile,
    palette: ZombieArenaPalette,
    useTwoPane: Boolean,
    onUpdateProfile: (ZombiePlayerProfile) -> Unit,
    initialSubTab: Int? = null,
    initialRevealResult: ZombieCaseOpenResult? = null
) {
    var subTab by remember {
        mutableStateOf(
            when (initialSubTab) {
                0 -> ArsenalSubTab.CASES
                1 -> ArsenalSubTab.WEAPONS
                2 -> ArsenalSubTab.ARMOR
                else -> if (profile.cases.isNotEmpty()) ArsenalSubTab.CASES else ArsenalSubTab.WEAPONS
            }
        )
    }
    var revealedResult by remember { mutableStateOf(initialRevealResult) }
    var revealedDismantled by remember { mutableStateOf(false) }
    var revealedEquipped by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // 3 суб-вкладки: Кейсы / Оружие / Броня (без магазина!)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                val subTabs = listOf(
                    ArsenalSubTab.CASES to "Кейсы (${profile.cases.size})",
                    ArsenalSubTab.WEAPONS to "Оружие (${profile.unlockedWeapons.size})",
                    ArsenalSubTab.ARMOR to "Броня (${profile.unlockedArmors.size})"
                )
                subTabs.forEach { (tabItem, title) ->
                    val active = subTab == tabItem
                    val highlightCases = tabItem == ArsenalSubTab.CASES && profile.cases.isNotEmpty() && !active
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = when {
                            active -> Color(0xFF992339)
                            highlightCases -> Color(0xFF0C312A)
                            else -> palette.barBg.copy(alpha = 0.9f)
                        },
                        border = BorderStroke(
                            1.dp,
                            when {
                                active -> Color(0xFF992339)
                                highlightCases -> Color(0xFF2EE59D).copy(alpha = 0.72f)
                                else -> Color.White.copy(alpha = 0.10f)
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .testTag("zombie-arsenal-tab-${tabItem.name.lowercase()}")
                            .clickable { subTab = tabItem }
                    ) {
                        Box(modifier = Modifier.padding(vertical = 11.dp, horizontal = 4.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = title,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                color = when {
                                    active -> Color.White
                                    highlightCases -> Color(0xFF8CFFDA)
                                    else -> palette.textPrimary
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            if (subTab == ArsenalSubTab.CASES) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (profile.cases.isEmpty()) {
                        TacticalCard(accent = palette.borderColor, palette = palette, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ZombieCaseArt(tier = ZombieCaseTier.FIELD, modifier = Modifier.size(64.dp))
                                Text("Хранилище кейсов пусто", fontSize = 14.sp, fontWeight = FontWeight.Black, color = palette.textPrimary)
                                Text(
                                    text = if (profile.needsStarterCase())
                                        "Пройдите первую волну. В первом кейсе гарантировано оружие для выбранного класса."
                                    else "Кейсы выдаются за победу над боссами на каждой пятой волне.",
                                    fontSize = 11.sp,
                                    color = palette.textMuted,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        val casesList = profile.cases.reversed()
                        casesList.forEach { lootCase ->
                            LootCaseCard(
                                lootCase = lootCase,
                                palette = palette,
                                onOpen = {
                                    val opened = profile.openCase(lootCase.id)
                                    if (opened != null) {
                                        val (nextProfile, result) = opened
                                        onUpdateProfile(nextProfile)
                                        revealedResult = result
                                        revealedDismantled = false
                                        revealedEquipped = false
                                    }
                                }
                            )
                        }
                    }
                }
            } else {
                ArsenalEquipment(profile, subTab == ArsenalSubTab.WEAPONS, onUpdateProfile)
            }
        }

        revealedResult?.let { result ->
            CaseRevealOverlay(
                result = result,
                profile = profile,
                palette = palette,
                dismantled = revealedDismantled,
                equipped = revealedEquipped,
                onEquip = {
                    val next = when (val item = result.item) {
                        is ZombieCaseDropItem.Weapon -> profile.equipWeaponFirstAvailable(item.weapon)
                        is ZombieCaseDropItem.Armor -> profile.equipArmor(item.armor)
                    }
                    onUpdateProfile(next)
                    revealedEquipped = true
                },
                onDismantle = {
                    if (!revealedDismantled) {
                        profile.dismantleCaseDuplicate(result)?.let { next ->
                            onUpdateProfile(next)
                            revealedDismantled = true
                        }
                    }
                },
                onClose = { revealedResult = null }
            )
        }
    }
}

@Composable
private fun LootCaseCard(
    lootCase: ZombieLootCase,
    palette: ZombieArenaPalette,
    onOpen: () -> Unit
) {
    val tier = lootCase.tier
    TacticalCard(accent = tier.accentColor, palette = palette, highlighted = true, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.44f))
                    .border(1.2.dp, tier.accentColor.copy(alpha = 0.72f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                ZombieCaseArt(tier = tier, modifier = Modifier.fillMaxSize().padding(3.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tier.title, fontSize = 13.sp, fontWeight = FontWeight.Black, color = tier.accentColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Surface(shape = RoundedCornerShape(4.dp), color = tier.accentColor.copy(alpha = 0.2f)) {
                        Text(
                            text = tier.minItemTier.badge + "+",
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = tier.accentColor,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
                Text(tier.qualityHint, fontSize = 10.sp, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${lootCase.sourceBoss?.title ?: "Первая зачистка"} · Волна ${lootCase.wave}", fontSize = 9.5.sp, fontFamily = FontFamily.Monospace, color = palette.textMuted)
            }
            Button(
                onClick = onOpen,
                colors = ButtonDefaults.buttonColors(containerColor = tier.accentColor, contentColor = Color.Black),
                shape = RoundedCornerShape(9.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.height(38.dp).testTag("zombie-open-case-${lootCase.id}")
            ) {
                Text("Открыть", fontSize = 11.5.sp, fontWeight = FontWeight.Black)
            }
        }
    }
}

@Composable
private fun CaseRevealOverlay(
    result: ZombieCaseOpenResult,
    profile: ZombiePlayerProfile,
    palette: ZombieArenaPalette,
    dismantled: Boolean,
    equipped: Boolean,
    onEquip: () -> Unit,
    onDismantle: () -> Unit,
    onClose: () -> Unit
) {
    val cls = profile.selectedClass
    val itemTier = when (val it = result.item) {
        is ZombieCaseDropItem.Weapon -> it.tier
        is ZombieCaseDropItem.Armor -> it.armor.tier
    }
    val itemTitle = when (val it = result.item) {
        is ZombieCaseDropItem.Weapon -> it.weapon.title
        is ZombieCaseDropItem.Armor -> it.armor.title
    }
    val alreadyEquipped = when (val it = result.item) {
        is ZombieCaseDropItem.Weapon -> it.weapon in profile.equippedWeapons
        is ZombieCaseDropItem.Armor -> profile.equippedArmor[it.armor.slot] == it.armor
    }
    val canEquip = result.isCompatibleWithSelectedClass && !alreadyEquipped && !equipped

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .clickable(enabled = false) {}
            .padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        TacticalCard(
            accent = itemTier.color,
            palette = palette,
            highlighted = true,
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth().testTag("zombie-case-reveal-modal")
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Заголовок + статусные бейджи
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(result.caseTier.title.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp, color = result.caseTier.accentColor)
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (result.starterGuaranteed) {
                            StatChip("ГАРАНТ: ${cls.title}", Color(0xFF2EE59D), palette)
                        }
                        when {
                            result.isTierUpgrade -> StatChip("${result.previousTier?.badge}→${itemTier.badge}", Color(0xFFFACC15), palette)
                            result.isNewUnlock -> StatChip("НОВОЕ", Color(0xFF38BDF8), palette)
                            result.isDuplicate -> StatChip("ДУБЛИКАТ", Color(0xFFF59E0B), palette)
                        }
                    }
                }

                // Крупный рендер выпавшего предмета
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(Color.Black.copy(alpha = 0.50f))
                        .border(1.4.dp, itemTier.color.copy(alpha = 0.75f), RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    when (val it = result.item) {
                        is ZombieCaseDropItem.Weapon -> ZombieWeaponSideArt(
                            weapon = it.weapon,
                            tier = it.tier,
                            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 10.dp)
                        )
                        is ZombieCaseDropItem.Armor -> ZombieArmorArt(
                            armor = it.armor,
                            modifier = Modifier.size(72.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = itemTier.color.copy(alpha = 0.24f),
                        modifier = Modifier.align(Alignment.TopEnd).padding(7.dp)
                    ) {
                        Text(
                            text = itemTier.title.uppercase(),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = itemTier.color,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Text(itemTitle, fontSize = 16.sp, fontWeight = FontWeight.Black, color = palette.textPrimary, textAlign = TextAlign.Center)

                // Блок сравнения с текущим снаряжением
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = Color.Black.copy(alpha = 0.36f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        when (val it = result.item) {
                            is ZombieCaseDropItem.Weapon -> {
                                val w = it.weapon
                                val cur = profile.primaryEquippedWeapon(cls)
                                val curName = cur?.shortTitle ?: "Кулаки"
                                Text("Сравнение с текущим ($curName):", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = palette.textMuted)
                                val newDmg = (w.effectiveDamage(it.tier, 1) * w.pellets).roundToInt()
                                val curDmg = if (cur != null) (cur.effectiveDamage(profile.weaponTier(cur), profile.weaponLevel(cur)) * cur.pellets).roundToInt() else 34
                                val newDps = w.effectiveDps(it.tier, 1).roundToInt()
                                val curDps = if (cur != null) cur.effectiveDps(profile.weaponTier(cur), profile.weaponLevel(cur)).roundToInt() else 100
                                val newMag = w.effectiveMagSize(it.tier, 1)
                                val curMag = if (cur != null) cur.effectiveMagSize(profile.weaponTier(cur), profile.weaponLevel(cur)) else 0
                                ComparisonStatRow("Урон за залп", curDmg, newDmg, "", palette)
                                ComparisonStatRow("Урон / сек (DPS)", curDps, newDps, "", palette)
                                ComparisonStatRow("Магазин", curMag, newMag, "", palette)
                                if (w.blastRadius > 0f || w.basePierce > 0) {
                                    Text(
                                        text = buildList {
                                            if (w.basePierce > 0) add("Пробитие: ${w.basePierce}")
                                            if (w.blastRadius > 0f) add("Взрыв: ${w.blastRadius.roundToInt()}px")
                                            if (w.isPlasmaBurn) add("Плазменный ожог")
                                        }.joinToString(" · "),
                                        fontSize = 9.5.sp,
                                        color = Color(0xFF7DD3FC)
                                    )
                                }
                                if (!result.isCompatibleWithSelectedClass) {
                                    val allowed = w.category.allowedClasses.joinToString { c -> c.title }
                                    Text(
                                        text = "Сохранено в инвентаре · Подходит для класса: $allowed",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFFBBF24)
                                    )
                                }
                            }
                            is ZombieCaseDropItem.Armor -> {
                                val a = it.armor
                                val cur = profile.equippedArmor[a.slot]?.takeIf { piece -> piece in profile.unlockedArmors }
                                val curLvl = cur?.let { piece -> profile.armorLevel(piece) } ?: 1
                                Text("Слот ${a.slot.title} · Текущее: ${cur?.title ?: "Пусто"}", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = palette.textMuted)
                                if (a.maxHpBonus > 0 || (cur?.maxHpBonus ?: 0) > 0) {
                                    ComparisonStatRow("Макс. HP", cur?.effectiveHpBonus(curLvl) ?: 0, a.effectiveHpBonus(1), "", palette)
                                }
                                if (a.armorResistBonus > 0f || (cur?.armorResistBonus ?: 0f) > 0f) {
                                    ComparisonStatRow("Броня", ((cur?.effectiveArmor(curLvl) ?: 0f) * 100f).roundToInt(), (a.effectiveArmor(1) * 100f).roundToInt(), "%", palette)
                                }
                                if (a.critBonus > 0f || (cur?.critBonus ?: 0f) > 0f) {
                                    ComparisonStatRow("Шанс крита", ((cur?.effectiveCrit(curLvl) ?: 0f) * 100f).roundToInt(), (a.effectiveCrit(1) * 100f).roundToInt(), "%", palette)
                                }
                                if (a.reloadBonus > 0f || (cur?.reloadBonus ?: 0f) > 0f) {
                                    ComparisonStatRow("Перезарядка", ((cur?.effectiveReloadBonus(curLvl) ?: 0f) * 100f).roundToInt(), (a.effectiveReloadBonus(1) * 100f).roundToInt(), "%", palette)
                                }
                                if (a.speedBonus > 0f || (cur?.speedBonus ?: 0f) > 0f) {
                                    ComparisonStatRow("Скорость", ((cur?.effectiveSpeedBonus(curLvl) ?: 0f) * 100f).roundToInt(), (a.effectiveSpeedBonus(1) * 100f).roundToInt(), "%", palette)
                                }
                            }
                        }
                    }
                }

                // Кнопки действия: Надеть / Разобрать на материалы / Закрыть
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (canEquip) {
                        Button(
                            onClick = onEquip,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2EE59D), contentColor = Color.Black),
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier.weight(1f).height(40.dp).testTag("zombie-case-equip")
                        ) {
                            Text("Надеть", fontSize = 12.sp, fontWeight = FontWeight.Black)
                        }
                    }
                    if (result.dismantleMaterials > 0) {
                        Button(
                            onClick = onDismantle,
                            enabled = !dismantled,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF38BDF8),
                                contentColor = Color.Black,
                                disabledContainerColor = Color.White.copy(alpha = 0.08f),
                                disabledContentColor = Color(0xFF2EE59D)
                            ),
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier.weight(1.25f).height(40.dp).testTag("zombie-case-dismantle")
                        ) {
                            Text(
                                text = if (dismantled) "Разобрано +${result.dismantleMaterials}" else "Разобрать +${result.dismantleMaterials}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onClose,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        shape = RoundedCornerShape(9.dp),
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.65f)),
                        modifier = Modifier.weight(0.85f).height(40.dp).testTag("zombie-case-close")
                    ) {
                        Text(if (equipped || dismantled) "Готово" else "Закрыть", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun ComparisonStatRow(
    label: String,
    currentVal: Int,
    newVal: Int,
    suffix: String,
    palette: ZombieArenaPalette
) {
    val delta = newVal - currentVal
    val deltaColor = when {
        delta > 0 -> Color(0xFF2EE59D)
        delta < 0 -> Color(0xFFFF6B6B)
        else -> palette.textMuted
    }
    val deltaText = when {
        delta > 0 -> "(+$delta$suffix)"
        delta < 0 -> "($delta$suffix)"
        else -> "(=)"
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 10.sp, color = palette.textMuted)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("$currentVal$suffix → $newVal$suffix", fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = palette.textPrimary)
            Text(deltaText, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, color = deltaColor)
        }
    }
}

// ==================== Вкладка КООП 2–4P ====================

@Composable
private fun ZombieCoopLobbyTab(
    profile: ZombiePlayerProfile,
    palette: ZombieArenaPalette,
    useTwoPane: Boolean,
    coopSession: ZombieCoopSession,
    onUpdateProfile: (ZombiePlayerProfile) -> Unit,
    onRefreshCoopLobbyProfile: (ready: Boolean) -> Unit,
    onLaunchCoopHost: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var nameInput by remember(profile.playerName) {
        mutableStateOf(profile.playerName.ifBlank { OnlineServerConfig.getPlayerName(context) })
    }
    var joinCodeInput by remember { mutableStateOf("") }
    var maxPlayers by remember { mutableIntStateOf(4) }
    var isPublicRoom by remember { mutableStateOf(true) }
    var localReady by remember { mutableStateOf(false) }

    if (zombieTransportPicker(coopSession, profile.copy(playerName = nameInput.trim()))) return

    val authState = GlobalLeaderboardManager.authState
    val authToken = if (authState.isLoggedIn) authState.token else ""

    LaunchedEffect(coopSession) {
        coopSession.syncLocalProfile(profile)
        if (coopSession.phase == ZombieCoopPhase.DISCONNECTED ||
            coopSession.phase == ZombieCoopPhase.HOST_LEFT ||
            coopSession.phase == ZombieCoopPhase.CONNECTION_LOST
        ) {
            coopSession.connect(nameInput.trim().ifEmpty { "Боец" }, authToken)
        } else if (coopSession.phase == ZombieCoopPhase.BROWSING) {
            coopSession.refreshRooms()
        }
    }

    LaunchedEffect(coopSession, coopSession.phase) {
        if (coopSession.phase != ZombieCoopPhase.IN_LOBBY) {
            localReady = false
        }
        while (coopSession.phase == ZombieCoopPhase.BROWSING) {
            delay(4_000L)
            coopSession.refreshRooms()
        }
    }

    val isOfflinePhase = coopSession.phase == ZombieCoopPhase.DISCONNECTED ||
        coopSession.phase == ZombieCoopPhase.CONNECTION_LOST ||
        coopSession.phase == ZombieCoopPhase.HOST_LEFT

    val leftOrTop: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (coopSession.browseOnline && coopSession.phase != ZombieCoopPhase.IN_LOBBY) {
                OutlinedButton(onClick = { coopSession.disconnect(); coopSession.browseOnline = false }) {
                    Text("Перейти к Bluetooth")
                }
            }
            val localLink = coopSession.relay as? ZombieLocalLink
            if (localLink != null) {
                Text(
                    text = "Bluetooth · 2 игрока" + localLink.roundTripMs.let { if (it >= 0) " · $it мс" else "" },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.accent
                )
            } else {
                ServerStatusBar(
                    accent = palette.accent,
                    textPrimary = palette.textPrimary,
                    textMuted = palette.textMuted,
                    containerBg = palette.cardBg
                )
            }

            coopSession.errorText?.let { err ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFEF4444).copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(err, fontSize = 11.5.sp, color = Color(0xFFFCA5A5))
                        if (isOfflinePhase) {
                            OutlinedButton(
                                onClick = {
                                    coopSession.syncLocalProfile(profile.copy(playerName = nameInput.trim()))
                                    coopSession.connect(nameInput.trim().ifEmpty { "Боец" }, authToken)
                                },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Переподключиться", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            if (coopSession.phase != ZombieCoopPhase.IN_LOBBY) {
                TacticalCard(accent = Color(0xFF38BDF8), palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = nameInput,
                                onValueChange = { next ->
                                    val clean = next.take(20)
                                    nameInput = clean
                                    onUpdateProfile(profile.copy(playerName = clean))
                                    OnlineServerConfig.savePlayerName(context, clean)
                                },
                                singleLine = true,
                                label = { Text("Позывной") },
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = { coopSession.refreshRooms() },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Обновить")
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf(2, 3, 4).forEach { cap ->
                                val sel = maxPlayers == cap
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (sel) palette.accent else Color.Black.copy(alpha = 0.32f),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { maxPlayers = cap }
                                ) {
                                    Box(modifier = Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                        Text("${cap}P", fontSize = 12.sp, fontWeight = FontWeight.Black, color = if (sel) palette.onAccent else palette.textPrimary)
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isPublicRoom) Color(0xFF2EE59D).copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.32f),
                                border = BorderStroke(1.dp, if (isPublicRoom) Color(0xFF2EE59D) else Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier
                                    .weight(1.6f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { isPublicRoom = !isPublicRoom }
                            ) {
                                Box(modifier = Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = if (isPublicRoom) "Публичная" else "По коду",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isPublicRoom) Color(0xFF2EE59D) else palette.textMuted
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = {
                                val updated = profile.copy(playerName = nameInput.trim())
                                coopSession.syncLocalProfile(updated)
                                coopSession.createRoom(
                                    location = profile.selectedLocation,
                                    difficulty = profile.selectedDifficulty,
                                    maxPlayers = maxPlayers,
                                    isPublic = isPublicRoom
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                            modifier = Modifier.fillMaxWidth().height(42.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Создать · ${profile.selectedLocation.shortCardName()}", fontSize = 12.5.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = joinCodeInput,
                                onValueChange = { joinCodeInput = it.uppercase().take(8) },
                                singleLine = true,
                                label = { Text("Код") },
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    if (joinCodeInput.isNotBlank()) {
                                        coopSession.syncLocalProfile(profile.copy(playerName = nameInput.trim()))
                                        coopSession.joinRoom(joinCodeInput)
                                    }
                                },
                                enabled = joinCodeInput.isNotBlank(),
                                modifier = Modifier.height(48.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Войти", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                TacticalCard(accent = Color(0xFF38BDF8), palette = palette, highlighted = true, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("#${coopSession.roomCode}", fontSize = 20.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = Color(0xFF38BDF8))
                                if (coopSession.relay !is ZombieLocalLink) {
                                    IconButton(
                                        onClick = {
                                            runCatching {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("zombie_room_code", coopSession.roomCode))
                                                Toast.makeText(context, "Код #${coopSession.roomCode} скопирован", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = "Копировать код",
                                            tint = Color(0xFF38BDF8),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                StatChip(coopSession.selectedDifficulty.title, palette.accent, palette)
                            }
                            OutlinedButton(onClick = {
                                localReady = false
                                coopSession.leaveRoom()
                            }) {
                                Text("Выйти", fontSize = 11.5.sp)
                            }
                        }

                        // Превью карты в комнате
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(86.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, coopSession.selectedLocation.accentColor.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                        ) {
                            ZombieLocationArt(location = coopSession.selectedLocation, modifier = Modifier.fillMaxSize())
                            Text(
                                text = coopSession.selectedLocation.shortCardName(),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
                            )
                        }

                        if (coopSession.isHost) {
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                                ZombieLocation.entries.forEach { loc ->
                                    val sel = coopSession.selectedLocation == loc
                                    Surface(
                                        shape = RoundedCornerShape(7.dp),
                                        color = if (sel) loc.accentColor.copy(alpha = 0.26f) else Color.Black.copy(alpha = 0.32f),
                                        border = BorderStroke(1.dp, if (sel) loc.accentColor else Color.White.copy(alpha = 0.14f)),
                                        modifier = Modifier.clip(RoundedCornerShape(7.dp)).clickable {
                                            onUpdateProfile(profile.copy(selectedLocation = loc))
                                            coopSession.setHostSettings(loc, coopSession.selectedDifficulty)
                                        }
                                    ) {
                                        Text(loc.shortCardName(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                ZombieDifficulty.entries.forEach { diff ->
                                    val sel = coopSession.selectedDifficulty == diff
                                    Surface(
                                        shape = RoundedCornerShape(7.dp),
                                        color = if (sel) palette.accent.copy(alpha = 0.26f) else Color.Black.copy(alpha = 0.32f),
                                        border = BorderStroke(1.dp, if (sel) palette.accent else Color.White.copy(alpha = 0.14f)),
                                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(7.dp)).clickable {
                                            onUpdateProfile(profile.copy(selectedDifficulty = diff))
                                            coopSession.setHostSettings(coopSession.selectedLocation, diff)
                                        }
                                    ) {
                                        Box(modifier = Modifier.padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                                            Text(diff.title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val rightOrBottom: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (coopSession.phase != ZombieCoopPhase.IN_LOBBY) {
                Text("КОМНАТЫ (${coopSession.rooms.size})", fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp, color = palette.textMuted)
                if (coopSession.rooms.isEmpty()) {
                    TacticalCard(accent = palette.borderColor, palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = when {
                                    coopSession.phase == ZombieCoopPhase.CONNECTING -> "Подключение..."
                                    isOfflinePhase -> "Нет подключения к серверу"
                                    else -> "Нет открытых комнат"
                                },
                                fontSize = 12.sp,
                                color = palette.textMuted,
                                modifier = Modifier.weight(1f)
                            )
                            if (isOfflinePhase && coopSession.errorText == null) {
                                OutlinedButton(
                                    onClick = {
                                        coopSession.syncLocalProfile(profile.copy(playerName = nameInput.trim()))
                                        coopSession.connect(nameInput.trim().ifEmpty { "Боец" }, authToken)
                                    },
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text("Подключить", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                } else {
                    coopSession.rooms.forEach { room ->
                        TacticalCard(accent = Color(0xFF38BDF8), palette = palette, modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${room.hostName} · #${room.code}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                                    Text("${room.players}/${room.maxPlayers}P", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Color(0xFF38BDF8))
                                }
                                Button(
                                    onClick = {
                                        coopSession.syncLocalProfile(profile.copy(playerName = nameInput.trim()))
                                        coopSession.joinRoom(room.code)
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                                    shape = RoundedCornerShape(9.dp)
                                ) {
                                    Text("Войти", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            } else {
                val slotCap = if (coopSession.relay is ZombieLocalLink) 2 else 4
                val partnerReady = coopSession.lobbyPeers.any { !it.isHost && it.ready }
                Text("ОТРЯД (${coopSession.lobbyPeers.size}/$slotCap)", fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp, color = palette.textMuted)
                repeat(slotCap) { slotIdx ->
                    val peer = coopSession.lobbyPeers.getOrNull(slotIdx)
                    TacticalCard(
                        accent = peer?.cls?.accentColor ?: palette.borderColor,
                        palette = palette,
                        highlighted = peer != null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (peer != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(Color.Black.copy(alpha = 0.35f))
                                ) {
                                    ZombieOperativeAvatar(cls = peer.cls, weapon = peer.weapon, modifier = Modifier.fillMaxSize())
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(peer.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                                        if (peer.isHost) {
                                            StatChip("ХОСТ", Color(0xFFFBBF24), palette)
                                        }
                                    }
                                    Text("${peer.cls.title} · Lv.${peer.level} · ${peer.weapon?.shortTitle ?: "Кулаки"}", fontSize = 10.5.sp, color = peer.cls.accentColor)
                                }
                                Icon(
                                    imageVector = if (peer.ready) Icons.Rounded.CheckCircle else Icons.Rounded.Security,
                                    contentDescription = null,
                                    tint = if (peer.ready) Color(0xFF2EE59D) else palette.textMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else {
                            Box(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                                Text("Слот ${slotIdx + 1} — свободно", fontSize = 11.sp, color = palette.textMuted.copy(alpha = 0.5f))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (coopSession.isHost) {
                        if (slotCap == 2) {
                            if (partnerReady) "Bluetooth · напарник готов" else "Bluetooth · ждём готовности напарника"
                        }
                        else "Код #${coopSession.roomCode} · можно запускать в 1–4P"
                    } else if (localReady) {
                        "Готов · ожидание старта от хоста"
                    } else {
                        "Подтверди готовность · ждём старт хоста"
                    },
                    fontSize = 11.sp,
                    color = palette.textMuted
                )
                if (coopSession.isHost) {
                    Button(
                        onClick = onLaunchCoopHost,
                        enabled = slotCap != 2 || partnerReady,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("СТАРТ (${coopSession.lobbyPeers.size}P)", fontSize = 14.sp, fontWeight = FontWeight.Black)
                    }
                } else {
                    Button(
                        onClick = {
                            localReady = !localReady
                            onRefreshCoopLobbyProfile(localReady)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (localReady) Color(0xFF2EE59D) else palette.accent,
                            contentColor = Color.Black
                        ),
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (localReady) "ГОТОВ" else "ГОТОВ К БОЮ", fontSize = 13.5.sp, fontWeight = FontWeight.Black)
                    }
                }
            }
        }
    }

    if (useTwoPane) {
        Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(modifier = Modifier.weight(0.95f).verticalScroll(rememberScrollState())) { leftOrTop() }
            Column(modifier = Modifier.weight(1.05f).verticalScroll(rememberScrollState())) { rightOrBottom() }
        }
    } else {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            leftOrTop()
            rightOrBottom()
            Spacer(Modifier.height(8.dp))
        }
    }
}

// ==================== Итоги матча ====================

@Composable
private fun ZombiePostMatchTab(
    profile: ZombiePlayerProfile,
    palette: ZombieArenaPalette,
    useTwoPane: Boolean,
    wave: Int,
    score: Int,
    kills: Int,
    crits: Int,
    xpEarned: Int,
    creditsEarned: Int,
    strongboxes: Int,
    earnedCases: List<ZombieLootCase> = emptyList(),
    wasCoop: Boolean,
    matchEnd: ZombieMatchEnd?,
    onReplay: () -> Unit,
    onOpenCases: () -> Unit = {},
    onBackToHub: () -> Unit
) {
    val rank = when {
        wave >= 12 || score >= 12_000 -> "S"
        wave >= 7 || score >= 5_000 -> "A"
        wave >= 4 || score >= 1_800 -> "B"
        else -> "C"
    }
    val rankColor = when (rank) {
        "S" -> Color(0xFFFACC15)
        "A" -> Color(0xFF38BDF8)
        "B" -> Color(0xFF2EE59D)
        else -> Color(0xFF94A3B8)
    }

    val rankCard: @Composable (Modifier) -> Unit = { mod ->
        TacticalCard(accent = rankColor, palette = palette, highlighted = true, modifier = mod) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(if (useTwoPane) 14.dp else 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(if (useTwoPane) 62.dp else 72.dp)
                        .clip(CircleShape)
                        .background(rankColor.copy(alpha = 0.18f))
                        .border(2.5.dp, rankColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(rank, fontSize = if (useTwoPane) 30.sp else 34.sp, fontWeight = FontWeight.Black, color = rankColor)
                }
                Text("$score", fontSize = if (useTwoPane) 22.sp else 26.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = palette.textPrimary)
                Text("${profile.selectedClass.title} · Волна $wave · Рекорд ${profile.bestScore}", fontSize = 11.5.sp, color = Color(0xFFFDE047))
            }
        }
    }

    val detailsAndActions: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                PostMatchStatTile("Убийств", "$kills", Color(0xFF2EE59D), palette, Modifier.weight(1f))
                PostMatchStatTile("Критов", "$crits", Color(0xFFFACC15), palette, Modifier.weight(1f))
                PostMatchStatTile("Сейфов", "$strongboxes", Color(0xFFA855F7), palette, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                PostMatchStatTile("Опыт", "+$xpEarned XP", Color(0xFF38BDF8), palette, Modifier.weight(1f))
                PostMatchStatTile("Кредиты", "+$$creditsEarned", Color(0xFFFBBF24), palette, Modifier.weight(1f))
            }

            if (earnedCases.isNotEmpty()) {
                TacticalCard(accent = Color(0xFF2EE59D), palette = palette, highlighted = true, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ZombieCaseArt(tier = earnedCases.maxBy { it.tier.ordinal }.tier, modifier = Modifier.size(44.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("ПОЛУЧЕНЫ КЕЙСЫ: +${earnedCases.size}", fontSize = 11.5.sp, fontWeight = FontWeight.Black, color = Color(0xFF2EE59D))
                            Text(
                                text = earnedCases.joinToString(" · ") { it.tier.title },
                                fontSize = 9.5.sp,
                                color = palette.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = onOpenCases,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2EE59D), contentColor = Color.Black),
                            shape = RoundedCornerShape(9.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Text("Открыть", fontSize = 11.sp, fontWeight = FontWeight.Black)
                        }
                    }
                }
            }

            if (wasCoop && matchEnd != null && matchEnd.stats.isNotEmpty()) {
                TacticalCard(accent = Color(0xFF38BDF8), palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("ОТРЯД", fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp, color = Color(0xFF38BDF8))
                        matchEnd.stats.forEach { p ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${p.name} (${p.cls.title})", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                                Text("${p.kills} уб · $${p.creditsEarned}", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = palette.textMuted)
                            }
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onReplay,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                    modifier = Modifier.weight(1.2f).height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (wasCoop) "В кооп" else "Ещё раз", fontSize = 14.sp, fontWeight = FontWeight.Black)
                }
                OutlinedButton(
                    onClick = onBackToHub,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f))
                ) {
                    Text("В лобби", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (useTwoPane) {
        Row(
            modifier = Modifier.fillMaxSize().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(0.75f).verticalScroll(rememberScrollState())) {
                rankCard(Modifier.fillMaxWidth())
            }
            Box(modifier = Modifier.weight(1.25f).verticalScroll(rememberScrollState())) {
                detailsAndActions()
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spacer(Modifier.height(4.dp))
            rankCard(Modifier.fillMaxWidth())
            detailsAndActions()
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun PostMatchStatTile(title: String, value: String, color: Color, palette: ZombieArenaPalette, modifier: Modifier) {
    TacticalCard(accent = color, palette = palette, modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontSize = 16.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = color)
            Text(title, fontSize = 10.sp, color = palette.textMuted)
        }
    }
}

// ==================== Единый виджет HP / Щита и круглой миникарты (Mobile + Desktop) ====================

/**
 * Единое отображение HP, щита, круглой тактической миникарты, класса и таймера для Android и ПК.
 * - Когда [minimapVisible] = true: круглый радар с внешними сегментированными дугами щита и HP.
 * - Когда [minimapVisible] = false: компактная капсула с теми же счётчиками и сегментированными полосами HP/щита.
 * - На ПК [onTapToggleMinimap] = null -> ноль перехватчиков клика (100% click-through).
 * - На мобильном [onTapToggleMinimap] работает через изолированный [MultitouchActionBox], не мешая стикам.
 */
@Composable
internal fun ZombieCircularRadarHpWidget(
    engine: ZombieShooterEngine,
    hp: Int,
    maxHp: Int,
    shield: Int,
    maxShield: Int,
    elapsedSeconds: Int,
    cls: ZombieClass,
    minimapVisible: Boolean,
    radarSize: Dp,
    frameTickProvider: () -> Int,
    modifier: Modifier = Modifier,
    hpTag: String = "zombie-hud-hp",
    shieldTag: String = "zombie-hud-shield",
    radarTag: String = "zombie-hud-radar",
    classTag: String = "zombie-hud-class",
    timerTag: String = "zombie-hud-timer",
    onTapToggleMinimap: (() -> Unit)? = null
) {
    val hpFrac = (hp.toFloat() / maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
    val shieldFrac = if (maxShield > 0) (shield.toFloat() / maxShield).coerceIn(0f, 1f) else 0f
    val hpTint = when {
        hpFrac < 0.30f -> Color(0xFFFF2442)
        hpFrac < 0.58f -> Color(0xFFFACC15)
        else -> Color(0xFF22E58B)
    }
    val widgetWidth = radarSize + 24.dp
    val mins = (elapsedSeconds / 60).coerceAtLeast(0)
    val secs = (elapsedSeconds % 60).coerceAtLeast(0)
    val timerStr = "${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"

    val radarBlock: @Composable () -> Unit = {
        if (minimapVisible) {
            Box(
                modifier = Modifier
                    .size(width = widgetWidth, height = radarSize + 4.dp)
                    .testTag(radarTag)
            ) {
                ZombieCircularRadarCanvas(
                    engine = engine,
                    hp = hp,
                    maxHp = maxHp,
                    shield = shield,
                    maxShield = maxShield,
                    frameTickProvider = frameTickProvider,
                    modifier = Modifier
                        .size(radarSize)
                        .align(Alignment.BottomCenter)
                )

                // Верхний левый счётчик щита (⚡)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xB8070B12))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = if (shield > 0) Color(0xFF38BDF8) else Color(0xFF64748B),
                        modifier = Modifier.size(10.dp)
                    )
                    Text(
                        text = "$shield",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = if (shield > 0) Color(0xFF7DD3FC) else Color(0xFF94A3B8),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.testTag(shieldTag)
                    )
                }

                // Верхний правый счётчик HP (+)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xB8070B12))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "+$hp",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = hpTint,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.testTag(hpTag)
                    )
                }
            }
        } else {
            // Скрытая миникарта: единая компактная тактическая капсула HP + щита без круга карты
            Column(
                modifier = Modifier
                    .width(widgetWidth)
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color(0xC6070B12))
                    .border(1.dp, Color(0xFFFF2442).copy(alpha = 0.42f), RoundedCornerShape(9.dp))
                    .padding(horizontal = 7.dp, vertical = 5.dp)
                    .testTag("zombie-minimap-hidden"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = if (shield > 0) Color(0xFF38BDF8) else Color(0xFF64748B),
                            modifier = Modifier.size(10.dp)
                        )
                        Text(
                            text = "$shield",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = if (shield > 0) Color(0xFF7DD3FC) else Color(0xFF94A3B8),
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.testTag(shieldTag)
                        )
                    }
                    // Мини-иконка перечёркнутого радара (индикатор скрытой миникарты)
                    Canvas(modifier = Modifier.size(12.dp)) {
                        val c = Offset(size.width * 0.5f, size.height * 0.5f)
                        val r = size.minDimension * 0.40f
                        drawCircle(Color(0xFF94A3B8).copy(alpha = 0.55f), r, c, style = Stroke(1.1.dp.toPx()))
                        drawLine(
                            Color(0xFFFF4D6D).copy(alpha = 0.85f),
                            Offset(c.x - r * 1.1f, c.y + r * 1.1f),
                            Offset(c.x + r * 1.1f, c.y - r * 1.1f),
                            1.3.dp.toPx(),
                            StrokeCap.Round
                        )
                    }
                    Text(
                        text = "+$hp",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = hpTint,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.testTag(hpTag)
                    )
                }

                // Сегментированная шкала Щит (слева) + HP (справа) в том же стиле, что и дуги радара
                Canvas(modifier = Modifier.fillMaxWidth().height(5.dp)) {
                    val gapPx = 2.dp.toPx()
                    val shieldCount = 6
                    val hpCount = 10
                    val totalGap = gapPx * (shieldCount + hpCount - 1) + 4.dp.toPx()
                    val segW = ((size.width - totalGap) / (shieldCount + hpCount)).coerceAtLeast(2f)
                    val segH = size.height
                    var x = 0f
                    for (i in 0 until shieldCount) {
                        val segMid = (i + 0.5f) / shieldCount
                        val lit = shield > 0 && segMid <= shieldFrac + 0.02f
                        drawRoundRect(
                            color = if (lit) Color(0xFF38BDF8) else Color(0xFF1E293B).copy(alpha = 0.62f),
                            topLeft = Offset(x, 0f),
                            size = Size(segW, segH),
                            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                        )
                        x += segW + gapPx
                    }
                    x += 4.dp.toPx()
                    for (i in 0 until hpCount) {
                        val segMid = (i + 0.5f) / hpCount
                        val lit = hp > 0 && segMid <= hpFrac + 0.02f
                        drawRoundRect(
                            color = if (lit) hpTint else Color(0xFF1E293B).copy(alpha = 0.62f),
                            topLeft = Offset(x, 0f),
                            size = Size(segW, segH),
                            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                        )
                        x += segW + gapPx
                    }
                }
            }
        }
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (onTapToggleMinimap != null) {
            MultitouchActionBox(
                enabled = true,
                onTrigger = onTapToggleMinimap
            ) {
                radarBlock()
            }
        } else {
            radarBlock()
        }

        // Класс и таймер под виджетом (MM:SS) — идентично на ПК и Android
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xC0070A10))
                    .border(0.8.dp, cls.accentColor.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 1.dp)
                    .testTag(classTag)
            ) {
                Text(
                    text = cls.title,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = cls.accentColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xB4070A10))
                    .padding(horizontal = 7.dp, vertical = 1.dp)
                    .testTag(timerTag)
            ) {
                Text(
                    text = timerStr,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.8.sp,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

// ==================== Боевой верхний HUD (оконный режим ПК: волна, счёт, XP) ====================

@Composable
internal fun ZombieCombatTopHud(
    hp: Int,
    maxHp: Int,
    shield: Int,
    wave: Int,
    remainingZombies: Int,
    score: Int,
    creditsEarned: Int,
    level: Int,
    xp: Int,
    xpNeeded: Int,
    compact: Boolean,
    palette: ZombieArenaPalette,
    cls: ZombieClass = ZombieClass.ASSAULT
) {
    @Suppress("UNUSED_EXPRESSION")
    hp
    @Suppress("UNUSED_EXPRESSION")
    maxHp
    @Suppress("UNUSED_EXPRESSION")
    shield
    val xpFrac = (xp.toFloat() / xpNeeded.coerceAtLeast(1)).coerceIn(0f, 1f)

    TacticalCard(accent = palette.accent, palette = palette, modifier = Modifier.fillMaxWidth(), cornerRadius = 10.dp) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = if (compact) 8.dp else 10.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (compact) "W$wave" else "ВОЛНА $wave",
                        maxLines = 1,
                        softWrap = false,
                        fontSize = if (compact) 11.sp else 11.5.sp,
                        fontWeight = FontWeight.Black,
                        color = palette.accent
                    )
                    if (remainingZombies > 0) {
                        Text(
                            text = "Врагов $remainingZombies",
                            maxLines = 1,
                            softWrap = false,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFFFFAA84)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = Color(0xFFFDE047), modifier = Modifier.size(12.dp))
                        Text(
                            text = "$score",
                            maxLines = 1,
                            softWrap = false,
                            fontSize = if (compact) 11.5.sp else 12.5.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = palette.textPrimary
                        )
                    }
                    Text(
                        text = "$$creditsEarned",
                        maxLines = 1,
                        softWrap = false,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFFFBBF24)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = "${cls.title} · LV.$level",
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    color = cls.accentColor,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.testTag("zombie-top-class")
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.Black.copy(alpha = 0.5f))
                ) {
                    Box(modifier = Modifier.fillMaxWidth(xpFrac).fillMaxHeight().background(Color(0xFF38BDF8)))
                }
                Text("$xp/$xpNeeded XP", fontSize = 9.sp, fontFamily = FontFamily.Monospace,
                    color = Color(0xFF7DD3FC), maxLines = 1, softWrap = false)
            }
        }
    }
}

private val SquadSlotBadgeColors = listOf(
    Color(0xFF38BDF8),
    Color(0xFFFBBF24),
    Color(0xFFC084FC),
    Color(0xFFFB7185)
)

@Composable
internal fun ZombieCoopSquadStrip(
    mates: List<ZombieSquadMateHudState>,
    palette: ZombieArenaPalette,
    compact: Boolean = false,
    scrollable: Boolean = true
) {
    if (mates.isEmpty()) return
    Row(
        modifier = Modifier
            .then(if (scrollable) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
            .testTag("zombie-squad-strip"),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 9.dp),
        verticalAlignment = Alignment.Top
    ) {
        mates.forEach { mate ->
            ZombieSquadMateBadge(mate = mate, palette = palette, compact = compact)
        }
    }
}

@Composable
private fun ZombieSquadMateBadge(
    mate: ZombieSquadMateHudState,
    palette: ZombieArenaPalette,
    compact: Boolean
) {
    val circleSize = if (compact) 36.dp else 44.dp
    val boxW = circleSize + (if (compact) 10.dp else 12.dp)
    val boxH = circleSize + 4.dp
    val hpFrac = (mate.hp.toFloat() / mate.maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
    val shieldFrac = (mate.shield.toFloat() / mate.maxShield.coerceAtLeast(1)).coerceIn(0f, 1f)
    val hpTint = when {
        !mate.alive -> Color(0xFF64748B)
        mate.downed && mate.reviveProgress > 0.01f -> Color(0xFF2EE59D)
        mate.downed || hpFrac < 0.30f -> Color(0xFFFF2442)
        hpFrac < 0.58f -> Color(0xFFFACC15)
        else -> Color(0xFF22E58B)
    }
    val slotTint = SquadSlotBadgeColors[(mate.slotNumber - 1).coerceAtLeast(0) % SquadSlotBadgeColors.size]
    val statusPillText = when {
        !mate.alive -> "ПАЛ"
        mate.downed && mate.reviveProgress > 0.01f -> "РЕАН ${(mate.reviveProgress * 100f).roundToInt()}%"
        mate.downed -> "SOS ${mate.bleedoutSec}с"
        else -> "${mate.hp}"
    }

    Column(
        modifier = Modifier
            .widthIn(min = boxW, max = boxW + 6.dp)
            .testTag("zombie-squad-mate-${mate.peerId}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Box(modifier = Modifier.size(width = boxW, height = boxH)) {
            Canvas(
                modifier = Modifier
                    .size(circleSize)
                    .align(Alignment.TopCenter)
            ) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val outerR = size.minDimension * 0.5f
                val arcThickness = (outerR * 0.19f).coerceIn(2.6.dp.toPx(), 4.2.dp.toPx())
                val arcRadius = outerR - arcThickness * 0.5f - 0.6.dp.toPx()
                val innerR = (arcRadius - arcThickness * 0.5f - 1.6.dp.toPx()).coerceAtLeast(8f)
                val segWidth = (1.7.dp.toPx()).coerceAtLeast(1.4f)
                val rIn = arcRadius - arcThickness * 0.44f
                val rOut = arcRadius + arcThickness * 0.44f

                // 1. Внешняя сегментированная дуга БРОНИ / ЩИТА (левая сторона, 126°..234° — стиль миникарты)
                val shieldSegments = 8
                val shieldStartDeg = 126f
                val shieldStep = 108f / shieldSegments
                for (i in 0 until shieldSegments) {
                    val segMid = (i + 0.5f) / shieldSegments
                    val lit = mate.alive && mate.shield > 0 && segMid <= shieldFrac + 0.02f
                    val deg = shieldStartDeg + i * shieldStep + shieldStep * 0.5f
                    val rad = deg * (PI.toFloat() / 180f)
                    val ca = cos(rad)
                    val sa = sin(rad)
                    drawLine(
                        color = if (lit) Color(0xFF38BDF8) else Color(0xFF1E293B).copy(alpha = 0.62f),
                        start = Offset(cx + ca * rIn, cy + sa * rIn),
                        end = Offset(cx + ca * rOut, cy + sa * rOut),
                        strokeWidth = segWidth,
                        cap = StrokeCap.Round
                    )
                }

                // 2. Внешняя сегментированная дуга HP (правая и нижняя сторона, 114°..-54° — стиль миникарты)
                val hpSegments = 12
                val hpStartDeg = 114f
                val hpStep = -168f / hpSegments
                val activeSweepFrac = when {
                    !mate.alive -> 0f
                    mate.downed && mate.reviveProgress > 0.01f -> mate.reviveProgress.coerceIn(0f, 1f)
                    mate.downed -> 1f
                    else -> hpFrac
                }
                for (i in 0 until hpSegments) {
                    val segMid = (i + 0.5f) / hpSegments
                    val lit = mate.alive && (if (mate.downed && mate.reviveProgress <= 0.01f) (i % 2 == 0) else (activeSweepFrac > 0f && segMid <= activeSweepFrac + 0.02f))
                    val deg = hpStartDeg + i * hpStep + hpStep * 0.5f
                    val rad = deg * (PI.toFloat() / 180f)
                    val ca = cos(rad)
                    val sa = sin(rad)
                    drawLine(
                        color = if (lit) hpTint else Color(0xFF1E293B).copy(alpha = 0.62f),
                        start = Offset(cx + ca * rIn, cy + sa * rIn),
                        end = Offset(cx + ca * rOut, cy + sa * rOut),
                        strokeWidth = segWidth,
                        cap = StrokeCap.Round
                    )
                }

                // 3. Внутренний круг портрета класса
                val clsCol = mate.playerClass.accentColor
                drawCircle(color = Color(0xE6090B12), radius = innerR, center = Offset(cx, cy))
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            (if (mate.downed) Color(0xFFFF2442) else clsCol).copy(alpha = if (mate.alive) 0.30f else 0.10f),
                            Color.Transparent
                        ),
                        center = Offset(cx, cy),
                        radius = innerR
                    ),
                    radius = innerR,
                    center = Offset(cx, cy)
                )

                // Портрет шлема и наплечников класса (чёрная броня + фирменный акцент класса)
                drawSquadClassPortrait(
                    cls = mate.playerClass,
                    cx = cx,
                    cy = cy,
                    r = innerR,
                    alpha = if (mate.alive) 1f else 0.34f
                )

                if (!mate.alive) {
                    val xr = innerR * 0.45f
                    drawLine(Color(0xFF94A3B8), Offset(cx - xr, cy - xr), Offset(cx + xr, cy + xr), 1.8.dp.toPx(), StrokeCap.Round)
                    drawLine(Color(0xFF94A3B8), Offset(cx + xr, cy - xr), Offset(cx - xr, cy + xr), 1.8.dp.toPx(), StrokeCap.Round)
                }

                // Ободок портрета
                drawCircle(
                    color = when {
                        !mate.alive -> Color(0xFF475569).copy(alpha = 0.7f)
                        mate.downed && mate.reviveProgress > 0.01f -> Color(0xFF2EE59D)
                        mate.downed -> Color(0xFFFF2442)
                        else -> clsCol.copy(alpha = 0.78f)
                    },
                    radius = innerR,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.2.dp.toPx())
                )
            }

            // Левый верхний угол: счётчик брони/щита (если > 0)
            if (mate.alive && !mate.downed && mate.shield > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xD6070B12))
                        .border(0.7.dp, Color(0xFF38BDF8).copy(alpha = 0.75f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 3.dp, vertical = 0.5.dp)
                ) {
                    Text(
                        text = "${mate.shield}",
                        fontSize = if (compact) 7.sp else 7.5.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFF7DD3FC),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.testTag("zombie-squad-shield-${mate.peerId}")
                    )
                }
            }

            // Правый верхний угол: маркер номера слота (#1..#4) для различимости одинаковых классов
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xDE070A10))
                    .border(0.8.dp, slotTint.copy(alpha = 0.85f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 3.dp, vertical = 0.5.dp)
            ) {
                Text(
                    text = "#${mate.slotNumber}",
                    fontSize = if (compact) 6.5.sp else 7.5.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    color = slotTint,
                    maxLines = 1,
                    softWrap = false
                )
            }

            // Нижний край портрета: HP / SOS таймер / статус оживления / ПАЛ
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (mate.downed) Color(0xE828070E) else Color(0xDE070A10))
                    .border(0.8.dp, hpTint.copy(alpha = 0.85f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 0.5.dp)
            ) {
                Text(
                    text = statusPillText,
                    fontSize = if (compact) 7.sp else 8.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    color = hpTint,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.testTag("zombie-squad-status-${mate.peerId}")
                )
            }
        }

        // Позывной напарника
        Text(
            text = mate.name.take(8),
            fontSize = if (compact) 7.5.sp else 8.5.sp,
            fontWeight = FontWeight.Bold,
            color = when {
                !mate.alive -> palette.textMuted.copy(alpha = 0.65f)
                mate.downed -> Color(0xFFFF8A8A)
                else -> Color.White.copy(alpha = 0.92f)
            },
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun DrawScope.drawSquadClassPortrait(
    cls: ZombieClass,
    cx: Float,
    cy: Float,
    r: Float,
    alpha: Float
) {
    val armorDark = Color(0xFF11151E).copy(alpha = alpha)
    val armorEdge = Color(0xFF334155).copy(alpha = alpha)
    val accent = cls.accentColor.copy(alpha = alpha)
    val brightAccent = Color.White.copy(alpha = 0.88f * alpha)

    // Наплечники чёрной тактической брони
    drawRoundRect(
        color = armorDark,
        topLeft = Offset(cx - r * 0.68f, cy + r * 0.18f),
        size = Size(r * 1.36f, r * 0.62f),
        cornerRadius = CornerRadius(r * 0.28f, r * 0.28f)
    )
    drawRoundRect(
        color = accent.copy(alpha = 0.72f * alpha),
        topLeft = Offset(cx - r * 0.66f, cy + r * 0.22f),
        size = Size(r * 0.26f, r * 0.18f),
        cornerRadius = CornerRadius(r * 0.08f, r * 0.08f)
    )
    drawRoundRect(
        color = accent.copy(alpha = 0.72f * alpha),
        topLeft = Offset(cx + r * 0.40f, cy + r * 0.22f),
        size = Size(r * 0.26f, r * 0.18f),
        cornerRadius = CornerRadius(r * 0.08f, r * 0.08f)
    )

    when (cls) {
        ZombieClass.ASSAULT -> {
            // Угловатый штурмовой чёрный шлем + алый T-визор
            val helm = Path().apply {
                moveTo(cx, cy - r * 0.66f)
                lineTo(cx + r * 0.44f, cy - r * 0.36f)
                lineTo(cx + r * 0.36f, cy + r * 0.24f)
                lineTo(cx, cy + r * 0.36f)
                lineTo(cx - r * 0.36f, cy + r * 0.24f)
                lineTo(cx - r * 0.44f, cy - r * 0.36f)
                close()
            }
            drawPath(helm, armorDark)
            drawPath(helm, armorEdge, style = Stroke(1.1.dp.toPx(), join = StrokeJoin.Round))
            // Алый визор-полоса + центральная оптика
            drawRoundRect(
                color = accent,
                topLeft = Offset(cx - r * 0.32f, cy - r * 0.22f),
                size = Size(r * 0.64f, r * 0.19f),
                cornerRadius = CornerRadius(r * 0.06f, r * 0.06f)
            )
            drawLine(brightAccent, Offset(cx - r * 0.20f, cy - r * 0.13f), Offset(cx + r * 0.20f, cy - r * 0.13f), 1.1.dp.toPx(), StrokeCap.Round)
            drawLine(accent, Offset(cx, cy - r * 0.04f), Offset(cx, cy + r * 0.20f), 1.8.dp.toPx(), StrokeCap.Round)
        }
        ZombieClass.HEAVY -> {
            // Массивный купольный шлем джаггернаута + ярко-жёлтый броневизор
            drawRoundRect(
                color = armorDark,
                topLeft = Offset(cx - r * 0.52f, cy - r * 0.56f),
                size = Size(r * 1.04f, r * 0.88f),
                cornerRadius = CornerRadius(r * 0.32f, r * 0.32f)
            )
            drawRoundRect(
                color = armorEdge,
                topLeft = Offset(cx - r * 0.52f, cy - r * 0.56f),
                size = Size(r * 1.04f, r * 0.88f),
                cornerRadius = CornerRadius(r * 0.32f, r * 0.32f),
                style = Stroke(1.2.dp.toPx())
            )
            // Гребень и ярко-жёлтая смотровая щель
            drawRect(accent, Offset(cx - r * 0.10f, cy - r * 0.58f), Size(r * 0.20f, r * 0.24f))
            drawRoundRect(
                color = accent,
                topLeft = Offset(cx - r * 0.36f, cy - r * 0.16f),
                size = Size(r * 0.72f, r * 0.18f),
                cornerRadius = CornerRadius(r * 0.05f, r * 0.05f)
            )
            drawLine(brightAccent, Offset(cx - r * 0.24f, cy - r * 0.07f), Offset(cx + r * 0.24f, cy - r * 0.07f), 1.dp.toPx(), StrokeCap.Round)
        }
        ZombieClass.MEDIC -> {
            // Обтекаемый чёрный био-шлем + изумрудный визор и медкрест на лбу
            drawCircle(armorDark, r * 0.46f, Offset(cx, cy - r * 0.14f))
            drawCircle(armorEdge, r * 0.46f, Offset(cx, cy - r * 0.14f), style = Stroke(1.1.dp.toPx()))
            // Изумрудный визор
            drawRoundRect(
                color = accent.copy(alpha = 0.90f * alpha),
                topLeft = Offset(cx - r * 0.28f, cy - r * 0.06f),
                size = Size(r * 0.56f, r * 0.18f),
                cornerRadius = CornerRadius(r * 0.08f, r * 0.08f)
            )
            // Светящийся медицинский крест на лобной пластине
            val crArm = r * 0.16f
            val crThick = r * 0.09f
            val crY = cy - r * 0.35f
            drawRect(brightAccent, Offset(cx - crArm, crY - crThick * 0.5f), Size(crArm * 2f, crThick))
            drawRect(brightAccent, Offset(cx - crThick * 0.5f, crY - crArm), Size(crThick, crArm * 2f))
        }
    }
}

@Composable
internal fun ZombieBossHealthBar(
    boss: ZombieBossHudSnapshot,
    palette: ZombieArenaPalette,
    modifier: Modifier = Modifier
) {
    val type = boss.bossType
    val frac = boss.hpFraction.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(Color(0xDD0B0F17))
            .border(1.3.dp, type.accentColor.copy(alpha = 0.9f), RoundedCornerShape(9.dp))
            .testTag("zombie-boss-bar")
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = type.title.uppercase(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                    color = type.accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (boss.phase2) "ЯРОСТЬ · ${boss.hp}/${boss.maxHp}" else "${boss.hp}/${boss.maxHp}",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    color = if (boss.phase2) Color(0xFFFF3B5C) else Color.White.copy(alpha = 0.88f),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.testTag("zombie-boss-hp-text")
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(3.5.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(frac)
                        .fillMaxHeight()
                        .background(Brush.horizontalGradient(listOf(type.accentColor, Color.White.copy(alpha = 0.45f))))
                )
                Box(
                    modifier = Modifier.fillMaxWidth(type.phase2Threshold).fillMaxHeight(),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Box(modifier = Modifier.width(2.dp).fillMaxHeight().background(Color.White.copy(alpha = 0.9f)))
                }
            }
        }
    }
}

// ==================== Нижняя панель боевого управления (Mobile + Desktop) ====================

@Composable
internal fun ZombieCombatBottomControls(
    engine: ZombieShooterEngine,
    activeSlot: Int,
    reloadProgress: Float,
    dashReadyFrac: Float,
    skillQReadyFrac: Float,
    skillEReadyFrac: Float,
    skillQCdSec: Int,
    skillECdSec: Int,
    skillEActiveSec: Int = 0,
    autoAimEnabled: Boolean,
    controlsActive: Boolean,
    compactPhone: Boolean,
    handlesGameKeys: Boolean,
    weaponHudNonce: Int,
    palette: ZombieArenaPalette,
    onSelectSlot: (Int) -> Unit,
    onTriggerReload: () -> Unit,
    onTriggerDash: () -> Unit,
    onTriggerSkillQ: () -> Unit,
    onTriggerSkillE: () -> Unit,
    onToggleAutoAim: () -> Unit
) {
    @Suppress("UNUSED_EXPRESSION")
    weaponHudNonce

    val lp = engine.localPlayer
    val cls = lp.loadout.selectedClass
    val dashSeconds = kotlin.math.ceil(lp.dashCooldownTimer).toInt()
    val canReload = controlsActive && lp.canReload()
    val reloadFrac = if (lp.reloadTimer > 0f) reloadProgress else if (canReload) 1f else 0f
    val reloadLabel = when {
        lp.currentWeapon == null -> "R · Кулаки"
        lp.reloadTimer > 0f -> "R · Перезарядка"
        lp.currentMag() >= lp.maxMagFor(lp.currentSlot) -> "R · Магазин полон"
        lp.currentReserve() == 0 -> "R · Нет патронов"
        else -> "R · Зарядить"
    }
    val hasAnyWeapon = lp.hasAnyEquippedWeapon()
    val apActive = cls == ZombieClass.ASSAULT && skillEActiveSec > 0
    val skillELabel = if (apActive) "E · ББ ${skillEActiveSec}с" else "E · ${cls.shortSkillE()}"
    val skillEAccent = if (apActive) Color(0xFFFFD84D) else Color(0xFF38BDF8)
    val skillEFracDisplay = if (apActive) (lp.apAmmoTimer / ZombieClass.ASSAULT.tacticalSkillDuration.coerceAtLeast(0.1f)).coerceIn(0f, 1f) else skillEReadyFrac
    val skillECdDisplay = if (apActive) 0 else skillECdSec

    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        // 3 слота оружия (или кулаки в 1-м слоте)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for (slot in 0..2) {
                val w = lp.weaponAt(slot)
                val tier = w?.let { lp.loadout.weaponTiers[it] } ?: ZombieItemTier.STANDARD
                val mag = lp.magAmmo.getOrElse(slot) { 0 }
                val res = lp.reserveAmmo.getOrElse(slot) { 0 }
                val configured = w != null
                val showFists = slot == 0 && !hasAnyWeapon
                val available = configured && (mag > 0 || res != 0)
                val selected = if (hasAnyWeapon) activeSlot == slot else showFists
                val isReloadingSlot = configured && lp.reloadTimer > 0f && lp.reloadingSlot == slot
                val accentColor = w?.tracerColor ?: cls.accentColor
                val bg = when {
                    selected -> accentColor.copy(alpha = 0.22f)
                    available -> palette.barBg.copy(alpha = 0.92f)
                    else -> palette.barBg.copy(alpha = 0.38f)
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(bg)
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) accentColor else Color.White.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(9.dp)
                        )
                        .then(if (!handlesGameKeys) Modifier.clickable(enabled = available && controlsActive) { onSelectSlot(slot) } else Modifier)
                        .padding(vertical = 4.dp, horizontal = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (handlesGameKeys && (configured || showFists)) {
                        ZombieWeaponSideArt(
                            weapon = w,
                            tier = tier,
                            showBackdropGlow = false,
                            modifier = Modifier.fillMaxWidth().height(26.dp)
                        )
                    }
                    Text(
                        text = when {
                            configured -> "${slot + 1}·${w!!.shortTitle}"
                            showFists -> "1·Кулаки"
                            else -> "${slot + 1}·Пусто"
                        },
                        fontSize = 9.5.sp,
                        fontWeight = if (selected) FontWeight.Black else FontWeight.SemiBold,
                        color = if (available || showFists) palette.textPrimary else palette.textMuted.copy(alpha = 0.45f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isReloadingSlot) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(top = 3.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.Black.copy(alpha = 0.45f))
                        ) {
                            Box(modifier = Modifier.fillMaxWidth(reloadProgress).fillMaxHeight().background(Color(0xFFFACC15)))
                        }
                    } else {
                        val ammoLabel = when {
                            showFists -> "Ближний"
                            !configured -> "—"
                            res < 0 -> "$mag/∞"
                            else -> "$mag/$res"
                        }
                        Text(
                            text = ammoLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = if (available || showFists) accentColor else palette.textMuted.copy(alpha = 0.35f)
                        )
                    }
                }
            }
        }

        if (handlesGameKeys) {
            // На ПК боевой HUD не нажимается мышью — все действия строго с клавиатуры/мыши на арене
            Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DesktopActionPill("Q · ${cls.shortSkillQ()}", skillQReadyFrac, skillQCdSec, cls.accentColor, controlsActive, palette, Modifier.weight(1f), onClick = null)
                    DesktopActionPill(skillELabel, skillEFracDisplay, skillECdDisplay, skillEAccent, controlsActive && !apActive, palette, Modifier.weight(1f), onClick = null)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DesktopActionPill("Рывок", dashReadyFrac, dashSeconds, palette.accent, controlsActive, palette, Modifier.weight(0.75f), onClick = null)
                    DesktopActionPill(reloadLabel, reloadFrac, 0, Color(0xFFFACC15), canReload, palette, Modifier.weight(1f), onClick = null)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (autoAimEnabled) palette.accent.copy(alpha = 0.22f) else palette.barBg)
                            .border(1.dp, if (autoAimEnabled) palette.accent else Color.White.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                    ) {
                        Text(
                            text = if (autoAimEnabled) "Tab Авто: ВКЛ" else "Tab Авто: ВЫКЛ",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (autoAimEnabled) palette.accent else palette.textMuted,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                            maxLines = 1
                        )
                    }
                }
                Text(
                    text = "WASD · ЛКМ огонь · Пробел / ПКМ рывок\n1–3 оружие · F действие · M карта · P пауза",
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = palette.textPrimary.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(top = 1.dp)
                )
            }
        } else {
            val stickSize = if (compactPhone) 94.dp else 110.dp
            val btnSize = if (compactPhone) 38.dp else 44.dp
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                VirtualJoystick(
                    sizeDp = stickSize,
                    baseColor = palette.barBg.copy(alpha = 0.85f),
                    ringColor = palette.borderColor.copy(alpha = 0.55f),
                    knobColor = palette.accent,
                    centerIcon = Icons.Rounded.MyLocation,
                    iconTint = palette.textMuted,
                    enabled = controlsActive
                ) { x, y, _ ->
                    engine.moveInputX = x
                    engine.moveInputY = y
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CircularSkillPill("Q", skillQReadyFrac, skillQCdSec, cls.accentColor, btnSize, controlsActive, palette, onTriggerSkillQ)
                        CircularSkillPill("E", skillEReadyFrac, skillECdSec, Color(0xFF38BDF8), btnSize, controlsActive, palette, onTriggerSkillE)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CircularSkillPill("R", reloadFrac, 0, Color(0xFFFACC15), btnSize, canReload, palette, onTriggerReload)
                        CircularSkillPill("⚡", dashReadyFrac, dashSeconds, palette.accent, btnSize, controlsActive, palette, onTriggerDash)
                    }
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = if (autoAimEnabled) palette.accent.copy(alpha = 0.22f) else palette.barBg,
                        border = BorderStroke(1.dp, if (autoAimEnabled) palette.accent else Color.White.copy(alpha = 0.16f)),
                        modifier = Modifier.clip(RoundedCornerShape(7.dp)).clickable(enabled = controlsActive) { onToggleAutoAim() }
                    ) {
                        Text(
                            text = if (autoAimEnabled) "АВТО" else "РУЧН",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black,
                            color = if (autoAimEnabled) palette.accent else palette.textMuted,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                VirtualJoystick(
                    sizeDp = stickSize,
                    baseColor = palette.barBg.copy(alpha = 0.85f),
                    ringColor = (lp.currentWeapon?.tracerColor ?: cls.accentColor).copy(alpha = 0.55f),
                    knobColor = lp.currentWeapon?.tracerColor ?: cls.accentColor,
                    centerIcon = Icons.Rounded.GpsFixed,
                    iconTint = palette.textMuted,
                    enabled = controlsActive
                ) { x, y, active ->
                    engine.pointerAiming = false
                    engine.aimInputX = x
                    engine.aimInputY = y
                    engine.manualFiring = active
                }
            }
        }
    }
}

@Composable
private fun CircularSkillPill(
    label: String,
    readyFrac: Float,
    cdSec: Int,
    accent: Color,
    size: Dp,
    enabled: Boolean,
    palette: ZombieArenaPalette,
    onClick: () -> Unit
) {
    val ready = readyFrac >= 0.99f && enabled
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (ready) accent.copy(alpha = 0.22f) else palette.barBg.copy(alpha = 0.9f))
            .clickable(enabled = ready, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(2.dp)) {
            val strokePx = 2.4.dp.toPx()
            val inset = strokePx * 0.5f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            drawArc(
                color = accent.copy(alpha = 0.18f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx)
            )
            drawArc(
                color = accent,
                startAngle = -90f,
                sweepAngle = 360f * readyFrac.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
        Text(
            text = if (cdSec > 0) "${cdSec}с" else label,
            fontSize = if (cdSec > 0) 9.5.sp else 12.sp,
            fontWeight = FontWeight.Black,
            color = if (ready) accent else palette.textMuted
        )
    }
}

@Composable
private fun DesktopActionPill(
    label: String,
    readyFrac: Float,
    cdSec: Int,
    accent: Color,
    enabled: Boolean,
    palette: ZombieArenaPalette,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val ready = readyFrac >= 0.99f && enabled
    Box(
        modifier = modifier
            .height(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (ready) accent.copy(alpha = 0.16f) else palette.barBg.copy(alpha = 0.88f))
            .border(1.dp, if (ready) accent.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
            .then(if (onClick != null) Modifier.clickable(enabled = ready, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        // Полоска перезарядки снизу
        if (!ready && readyFrac > 0.01f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(readyFrac.coerceIn(0f, 1f))
                    .height(2.5.dp)
                    .background(accent.copy(alpha = 0.85f))
            )
        }
        Text(
            text = if (cdSec > 0) "$label (${cdSec}с)" else label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (ready) accent else palette.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
    }
}

// ==================== Регулировка приближения камеры и компактный Fullscreen HUD ====================

private fun Modifier.blockArenaPointer(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val ev = awaitPointerEvent(PointerEventPass.Final)
            if (ev.type == PointerEventType.Press || ev.type == PointerEventType.Scroll) {
                ev.changes.forEach { it.consume() }
            }
        }
    }
}

@Composable
internal fun ZombieCameraZoomControl(
    zoom: Float,
    palette: ZombieArenaPalette,
    compact: Boolean,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onResetBase: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pct = (zoom * 100f).roundToInt()
    val canZoomOut = zoom > ZOMBIE_CAMERA_ZOOM_MIN + 0.005f
    val canZoomIn = zoom < ZOMBIE_CAMERA_ZOOM_MAX - 0.005f
    val isBase = kotlin.math.abs(zoom - ZOMBIE_CAMERA_ZOOM_BASE) < 0.01f

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xC8090E17))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
            .padding(horizontal = 3.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 22.dp else 24.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(if (canZoomOut) Color.White.copy(alpha = 0.08f) else Color.Transparent)
                .testTag("zombie-zoom-minus")
                .clickable(enabled = canZoomOut, onClick = onZoomOut),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "−",
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                color = if (canZoomOut) palette.textPrimary else palette.textMuted.copy(alpha = 0.35f)
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(5.dp))
                .background(if (isBase) Color.Transparent else palette.accent.copy(alpha = 0.14f))
                .testTag("zombie-zoom-value")
                .clickable(enabled = !isBase, onClick = onResetBase)
                .padding(horizontal = if (compact) 5.dp else 6.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "$pct%",
                fontSize = if (compact) 9.5.sp else 10.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                color = if (isBase) palette.textMuted else palette.accent,
                maxLines = 1,
                softWrap = false
            )
        }
        Box(
            modifier = Modifier
                .size(if (compact) 22.dp else 24.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(if (canZoomIn) Color.White.copy(alpha = 0.08f) else Color.Transparent)
                .testTag("zombie-zoom-plus")
                .clickable(enabled = canZoomIn, onClick = onZoomIn),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "+",
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                color = if (canZoomIn) palette.textPrimary else palette.textMuted.copy(alpha = 0.35f)
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(5.dp))
                .background(if (isBase) Color.White.copy(alpha = 0.04f) else palette.accent.copy(alpha = 0.22f))
                .border(
                    1.dp,
                    if (isBase) Color.White.copy(alpha = 0.10f) else palette.accent.copy(alpha = 0.7f),
                    RoundedCornerShape(5.dp)
                )
                .testTag("zombie-zoom-reset")
                .clickable(enabled = !isBase, onClick = onResetBase)
                .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "100%",
                fontSize = if (compact) 8.5.sp else 9.5.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                color = if (isBase) palette.textMuted.copy(alpha = 0.55f) else palette.accent,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
internal fun ZombieFullscreenCombatHud(
    engine: ZombieShooterEngine,
    hp: Int,
    maxHp: Int,
    shield: Int,
    maxShield: Int,
    elapsedSeconds: Int,
    wave: Int,
    remainingZombies: Int,
    score: Int,
    creditsEarned: Int,
    level: Int,
    xp: Int,
    xpNeeded: Int,
    activeSlot: Int,
    reloadProgress: Float,
    dashReadyFrac: Float,
    skillQReadyFrac: Float,
    skillEReadyFrac: Float,
    skillQCdSec: Int,
    skillECdSec: Int,
    skillEActiveSec: Int = 0,
    autoAimEnabled: Boolean,
    audioEnabled: Boolean,
    cameraZoom: Float,
    minimapExpanded: Boolean,
    controlsActive: Boolean,
    isPaused: Boolean,
    squadMates: List<ZombieSquadMateHudState>,
    hudAlpha: Float,
    weaponHudNonce: Int,
    frameTickProvider: () -> Int,
    palette: ZombieArenaPalette,
    onToggleAudio: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onResetZoom: () -> Unit,
    onTogglePauseOrMenu: () -> Unit,
    onExitFullscreen: () -> Unit,
    onClose: () -> Unit
) {
    @Suppress("UNUSED_EXPRESSION")
    weaponHudNonce

    if (hudAlpha <= 0.02f) return
    val lp = engine.localPlayer
    val cls = lp.loadout.selectedClass
    val xpFrac = (xp.toFloat() / xpNeeded.coerceAtLeast(1)).coerceIn(0f, 1f)
    val dashSeconds = kotlin.math.ceil(lp.dashCooldownTimer).toInt()
    val canReload = controlsActive && lp.canReload()
    val reloadFrac = if (lp.reloadTimer > 0f) reloadProgress else if (canReload) 1f else 0f
    val glassBg = Color(0xB4080D15)
    val glassBorder = Color.White.copy(alpha = 0.16f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = hudAlpha }
    ) {
        // 1. Сверху слева (100% click-through): единый круглый радар с HP/щитом + компактная сводка волны/счёта/XP + отряд
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 12.dp, top = 10.dp)
                .testTag("zombie-fs-top-left"),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ZombieCircularRadarHpWidget(
                    engine = engine,
                    hp = hp,
                    maxHp = maxHp,
                    shield = shield,
                    maxShield = maxShield,
                    elapsedSeconds = elapsedSeconds,
                    cls = cls,
                    minimapVisible = minimapExpanded,
                    radarSize = 96.dp,
                    frameTickProvider = frameTickProvider,
                    hpTag = "zombie-fs-hp",
                    shieldTag = "zombie-fs-shield",
                    radarTag = "zombie-fs-minimap",
                    classTag = "zombie-fs-class",
                    timerTag = "zombie-fs-timer",
                    onTapToggleMinimap = null
                )

                Column(
                    modifier = Modifier
                        .widthIn(min = 124.dp, max = 160.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(glassBg)
                        .border(1.dp, palette.accent.copy(alpha = 0.42f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "ВОЛНА $wave",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Black,
                            color = palette.accent,
                            maxLines = 1,
                            softWrap = false
                        )
                        if (remainingZombies > 0) {
                            Text(
                                text = "×$remainingZombies",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFFFFAA84),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = Color(0xFFFDE047), modifier = Modifier.size(11.dp))
                            Text(
                                text = "$score",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = palette.textPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Text(
                            text = "$$creditsEarned",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFFFBBF24),
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "LV.$level",
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = cls.accentColor,
                            maxLines = 1,
                            softWrap = false
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(3.5.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color.Black.copy(alpha = 0.6f))
                        ) {
                            Box(modifier = Modifier.fillMaxWidth(xpFrac).fillMaxHeight().background(Color(0xFF38BDF8)))
                        }
                        Text(
                            text = "$xp/$xpNeeded",
                            fontSize = 8.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFF7DD3FC),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            if (squadMates.isNotEmpty()) {
                ZombieCoopSquadStrip(
                    mates = squadMates,
                    palette = palette,
                    compact = false,
                    scrollable = false
                )
            }
        }

        // 2. Справа сверху: только компактная системная панель (звук, пауза, F11, выход, масштаб камеры)
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 12.dp, top = 10.dp)
                .blockArenaPointer()
                .testTag("zombie-fs-top-right"),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xC6080D15))
                    .border(1.dp, glassBorder, RoundedCornerShape(8.dp))
                    .padding(horizontal = 3.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(onClick = onToggleAudio, modifier = Modifier.size(26.dp)) {
                    Icon(
                        imageVector = if (audioEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                        contentDescription = "Звук эффектов",
                        tint = if (audioEnabled) palette.accent else palette.textMuted,
                        modifier = Modifier.size(15.dp)
                    )
                }
                IconButton(onClick = onTogglePauseOrMenu, modifier = Modifier.size(26.dp).testTag("zombie-fs-pause")) {
                    Icon(
                        imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = if (isPaused) "Продолжить (P)" else "Пауза (P)",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(onClick = onExitFullscreen, modifier = Modifier.size(26.dp).testTag("zombie-fullscreen")) {
                    Icon(
                        imageVector = Icons.Rounded.FullscreenExit,
                        contentDescription = "В окно (F11)",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(17.dp)
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(26.dp).testTag("zombie-fs-close")) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Выйти из шутера",
                        tint = Color(0xFFFCA5A5),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            ZombieCameraZoomControl(
                zoom = cameraZoom,
                palette = palette,
                compact = true,
                onZoomOut = onZoomOut,
                onZoomIn = onZoomIn,
                onResetBase = onResetZoom
            )

            if (engine.overdriveTimer > 0f) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color(0xD8291F00))
                        .border(1.dp, Color(0xFFFFEA00), RoundedCornerShape(7.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "2× ${engine.overdriveTimer.toInt() + 1}с",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFFFFEA00)
                    )
                }
            }
        }

        // 3. Снизу по центру (100% click-through, НЕ нажимается мышью): компактный док оружия, патронов и способностей
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp, start = 14.dp, end = 14.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xAE080D15))
                .border(1.dp, glassBorder, RoundedCornerShape(12.dp))
                .testTag("zombie-fs-bottom-dock")
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // 3 компактных слота оружия (или кулаки в 1-м слоте)
            val hasAnyWeapon = lp.hasAnyEquippedWeapon()
            for (slot in 0..2) {
                val w = lp.weaponAt(slot)
                val tier = w?.let { lp.loadout.weaponTiers[it] } ?: ZombieItemTier.STANDARD
                val mag = lp.magAmmo.getOrElse(slot) { 0 }
                val res = lp.reserveAmmo.getOrElse(slot) { 0 }
                val configured = w != null
                val showFists = slot == 0 && !hasAnyWeapon
                val available = configured && (mag > 0 || res != 0)
                val selected = if (hasAnyWeapon) activeSlot == slot else showFists
                val isReloadingSlot = configured && lp.reloadTimer > 0f && lp.reloadingSlot == slot
                val accentColor = w?.tracerColor ?: cls.accentColor
                val bg = when {
                    selected -> accentColor.copy(alpha = 0.24f)
                    available -> Color.White.copy(alpha = 0.05f)
                    else -> Color.White.copy(alpha = 0.02f)
                }
                Column(
                    modifier = Modifier
                        .width(86.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(bg)
                        .border(
                            width = if (selected) 1.4.dp else 1.dp,
                            color = if (selected) accentColor else Color.White.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 5.dp, vertical = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (configured || showFists) {
                        ZombieWeaponSideArt(
                            weapon = w,
                            tier = tier,
                            showBackdropGlow = false,
                            modifier = Modifier.fillMaxWidth().height(18.dp)
                        )
                    } else {
                        Spacer(Modifier.height(18.dp))
                    }
                    Text(
                        text = when {
                            configured -> "${slot + 1}·${w!!.shortTitle}"
                            showFists -> "1·Кулаки"
                            else -> "${slot + 1}·Пусто"
                        },
                        fontSize = 8.5.sp,
                        fontWeight = if (selected) FontWeight.Black else FontWeight.SemiBold,
                        color = if (available || showFists) palette.textPrimary else palette.textMuted.copy(alpha = 0.45f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isReloadingSlot) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.Black.copy(alpha = 0.55f))
                        ) {
                            Box(modifier = Modifier.fillMaxWidth(reloadProgress).fillMaxHeight().background(Color(0xFFFACC15)))
                        }
                    } else {
                        val ammoLabel = when {
                            showFists -> "Ближний"
                            !configured -> "—"
                            res < 0 -> "$mag/∞"
                            else -> "$mag/$res"
                        }
                        Text(
                            text = ammoLabel,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = if (available || showFists) accentColor else palette.textMuted.copy(alpha = 0.35f),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // Разделитель
            Box(modifier = Modifier.width(1.dp).height(42.dp).background(Color.White.copy(alpha = 0.14f)))

            // Способности с откатами + перезарядка + автоогонь (только индикация, без клика мышью)
            val fsApActive = cls == ZombieClass.ASSAULT && skillEActiveSec > 0
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    DesktopActionPill(
                        label = "Q · ${cls.shortSkillQ()}",
                        readyFrac = skillQReadyFrac,
                        cdSec = skillQCdSec,
                        accent = cls.accentColor,
                        enabled = controlsActive,
                        palette = palette,
                        modifier = Modifier.width(114.dp),
                        onClick = null
                    )
                    DesktopActionPill(
                        label = if (fsApActive) "E · ББ ${skillEActiveSec}с" else "E · ${cls.shortSkillE()}",
                        readyFrac = if (fsApActive) (lp.apAmmoTimer / ZombieClass.ASSAULT.tacticalSkillDuration.coerceAtLeast(0.1f)).coerceIn(0f, 1f) else skillEReadyFrac,
                        cdSec = if (fsApActive) 0 else skillECdSec,
                        accent = if (fsApActive) Color(0xFFFFD84D) else Color(0xFF38BDF8),
                        enabled = controlsActive && !fsApActive,
                        palette = palette,
                        modifier = Modifier.width(114.dp),
                        onClick = null
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    DesktopActionPill(
                        label = "Рывок",
                        readyFrac = dashReadyFrac,
                        cdSec = dashSeconds,
                        accent = palette.accent,
                        enabled = controlsActive,
                        palette = palette,
                        modifier = Modifier.width(74.dp),
                        onClick = null
                    )
                    DesktopActionPill(
                        label = if (lp.reloadTimer > 0f) "R..." else "R",
                        readyFrac = reloadFrac,
                        cdSec = 0,
                        accent = Color(0xFFFACC15),
                        enabled = canReload,
                        palette = palette,
                        modifier = Modifier.width(52.dp),
                        onClick = null
                    )
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (autoAimEnabled) palette.accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f))
                            .border(1.dp, if (autoAimEnabled) palette.accent else Color.White.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (autoAimEnabled) "Tab Авто: ВКЛ" else "Tab Авто: ВЫКЛ",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (autoAimEnabled) palette.accent else palette.textMuted,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

// ==================== Панель переключения треков в меню паузы ====================

@Composable
private fun ZombiePauseMusicControls(
    currentTrack: AudioTrack?,
    isPlaying: Boolean,
    palette: ZombieArenaPalette,
    compact: Boolean,
    onSkipPrevious: (() -> Unit)?,
    onTogglePlayPause: (() -> Unit)?,
    onSkipNext: (() -> Unit)?
) {
    if (onSkipPrevious == null && onTogglePlayPause == null && onSkipNext == null) return
    val trackTitle = currentTrack?.title?.takeIf { it.isNotBlank() } ?: "Музыка не выбрана"
    val trackArtist = currentTrack?.artist?.takeIf { it.isNotBlank() }
    val btnSize = if (compact) 34.dp else 38.dp

    Row(
        modifier = Modifier
            .widthIn(min = if (compact) 232.dp else 276.dp, max = 380.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xC2090E18))
            .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = if (compact) 4.dp else 6.dp)
            .testTag("zombie-pause-music"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(if (compact) 16.dp else 18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = trackTitle,
                fontSize = if (compact) 11.sp else 12.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("zombie-pause-track-title")
            )
            if (!compact && trackArtist != null) {
                Text(
                    text = trackArtist,
                    fontSize = 10.sp,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (onSkipPrevious != null) {
                IconButton(
                    onClick = onSkipPrevious,
                    modifier = Modifier.size(btnSize).testTag("zombie-pause-track-prev")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "Предыдущий трек",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            if (onTogglePlayPause != null) {
                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier.size(btnSize).testTag("zombie-pause-track-toggle")
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Пауза музыки" else "Воспроизвести музыку",
                        tint = palette.accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            if (onSkipNext != null) {
                IconButton(
                    onClick = onSkipNext,
                    modifier = Modifier.size(btnSize).testTag("zombie-pause-track-next")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Следующий трек",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

// ==================== Оверлеи арены ====================

@Composable
internal fun ZombieArenaOverlays(
    engine: ZombieShooterEngine,
    statusState: ZombieGameStatus,
    bossHud: ZombieBossHudSnapshot?,
    bannerText: String?,
    coopStatusBanner: String?,
    interactTarget: ZombieShooterEngine.InteractionTarget?,
    handlesGameKeys: Boolean,
    hp: Int = engine.localPlayer.hp,
    maxHp: Int = engine.localPlayer.maxHp,
    shield: Int = engine.localPlayer.shield,
    maxShield: Int = engine.localPlayer.maxShield,
    elapsedSeconds: Int = 0,
    hudAlpha: Float = 1f,
    currentTrack: AudioTrack? = null,
    isPlaying: Boolean = false,
    onSkipPrevious: (() -> Unit)? = null,
    onTogglePlayPause: (() -> Unit)? = null,
    onSkipNext: (() -> Unit)? = null,
    deathFinaleActive: Boolean = false,
    onSkipDeathFinale: () -> Unit = {},
    onTriggerInteract: () -> Unit,
    showCoopLocalMenu: Boolean,
    pendingExitKind: ZombieExitConfirmKind?,
    minimapExpanded: Boolean,
    onToggleMinimap: () -> Unit,
    frameTickProvider: () -> Int,
    palette: ZombieArenaPalette,
    borderlessFullscreen: Boolean = false,
    mobileTouchHud: Boolean = false,
    audioEnabled: Boolean = true,
    autoAimEnabled: Boolean = true,
    onToggleAudio: (() -> Unit)? = null,
    onToggleAutoAim: (() -> Unit)? = null,
    cameraZoom: Float = ZOMBIE_CAMERA_ZOOM_DEFAULT,
    onZoomOut: (() -> Unit)? = null,
    onZoomIn: (() -> Unit)? = null,
    onResetZoom: (() -> Unit)? = null,
    onExitFullscreen: (() -> Unit)? = null,
    onResumeOrStartSolo: () -> Unit,
    onDismissCoopLocalMenu: () -> Unit,
    onLeaveCoopMatch: () -> Unit,
    onRequestBackToHub: () -> Unit,
    onRequestCloseShooter: (() -> Unit)? = null,
    onConfirmPendingExit: () -> Unit,
    onCancelPendingExit: () -> Unit
) {
    if (deathFinaleActive) {
        // В сцене гибели скрываем боевые оверлеи, блокируем сквозные клики по арене и показываем видимую «Пропустить»
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        down.consume()
                        while (true) {
                            val ev = awaitPointerEvent()
                            ev.changes.forEach { it.consume() }
                            if (ev.changes.all { it.changedToUpIgnoreConsumed() || !it.pressed }) break
                        }
                    }
                }
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xD90A0F18),
                border = BorderStroke(1.3.dp, Color(0xFFFCA5A5).copy(alpha = 0.85f)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("zombie-finale-skip")
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onSkipDeathFinale)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (handlesGameKeys) "Пропустить · Esc / Пробел" else "Пропустить",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFFFFE4E6),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
        return
    }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val arenaMaxWidth = maxWidth
        val autoHideMinimap = maxHeight < 240.dp
        val showMinimap = minimapExpanded && !autoHideMinimap
        val compactModal = maxHeight < 430.dp
        val windowedRadarSize = if (arenaMaxWidth < 520.dp) 74.dp else 88.dp
        val topStartReserve = when {
            borderlessFullscreen -> 306.dp
            else -> windowedRadarSize + 38.dp
        }
        val topEndReserve = when {
            borderlessFullscreen -> 168.dp
            else -> 64.dp
        }

        if (!mobileTouchHud) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = if (borderlessFullscreen) 12.dp else 8.dp, start = topStartReserve, end = topEndReserve),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (bossHud != null && statusState == ZombieGameStatus.RUNNING) {
                ZombieBossHealthBar(boss = bossHud, palette = palette, modifier = Modifier.fillMaxWidth())
            }
            bannerText?.let { banner ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color(0xD80A0F18))
                        .border(1.2.dp, palette.accent, RoundedCornerShape(9.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = banner,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.8.sp,
                        color = palette.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            coopStatusBanner?.let { cBanner ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xCC1E293B))
                        .border(1.dp, Color(0xFF38BDF8), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(cBanner, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF38BDF8))
                }
            }
            if (statusState == ZombieGameStatus.RUNNING && engine.isLowOrEmptyReserve()) {
                val hasTerminal = engine.findNearestReadyAmmoTerminal(engine.playerX, engine.playerY) != null
                val hint = if (hasTerminal) "НЕТ ЗАПАСА · СМЕНИ СТВОЛ ИЛИ ТЕРМИНАЛ" else "НЕТ ЗАПАСА · КУЛАКИ / СМЕНИ СТВОЛ"
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xD8291700))
                        .border(1.dp, Color(0xFFFBBF24), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(hint, fontSize = 10.sp, fontWeight = FontWeight.Black, color = Color(0xFFFDE047), maxLines = 1, softWrap = false)
                }
            }
        }
        }

        // Оконный режим ПК: единый круглый виджет HP/щита и миникарты сверху слева (100% click-through)
        if (!borderlessFullscreen && !mobileTouchHud && hudAlpha > 0.02f) {
            ZombieCircularRadarHpWidget(
                engine = engine,
                hp = hp,
                maxHp = maxHp,
                shield = shield,
                maxShield = maxShield,
                elapsedSeconds = elapsedSeconds,
                cls = engine.localPlayer.loadout.selectedClass,
                minimapVisible = showMinimap,
                radarSize = windowedRadarSize,
                frameTickProvider = frameTickProvider,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 8.dp, top = 8.dp)
                    .graphicsLayer { alpha = hudAlpha }
                    .testTag("zombie-windowed-top-left"),
                hpTag = "zombie-top-hp",
                shieldTag = "zombie-top-shield",
                radarTag = "zombie-windowed-radar",
                classTag = "zombie-windowed-class",
                timerTag = "zombie-windowed-timer",
                onTapToggleMinimap = null
            )

            if (statusState == ZombieGameStatus.RUNNING && engine.overdriveTimer > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color(0xCC291F00))
                        .border(1.dp, Color(0xFFFFEA00), RoundedCornerShape(7.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text("2× ${engine.overdriveTimer.toInt() + 1}с", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFFFEA00))
                }
            }
        }

        // Контекстная кнопка взаимодействия поверх нижнего края арены (на мобильном встроена в правую дугу; на ПК не кликается)
        if (!mobileTouchHud && interactTarget != null && statusState == ZombieGameStatus.RUNNING && !showCoopLocalMenu && pendingExitKind == null) {
            val spec = when (interactTarget) {
                is ZombieShooterEngine.InteractionTarget.Revive -> InteractPromptSpec(
                    Color(0xFF2EE59D),
                    Icons.Rounded.Favorite,
                    if (handlesGameKeys) "[F] ПОДНЯТЬ ${interactTarget.ally.name.uppercase()}" else "ПОДНЯТЬ ${interactTarget.ally.name.uppercase()}",
                    true
                )
                is ZombieShooterEngine.InteractionTarget.AmmoTerminal -> InteractPromptSpec(
                    Color(0xFF4CC9F0),
                    Icons.Rounded.Refresh,
                    if (handlesGameKeys) "[F] ПОПОЛНИТЬ ПАТРОНЫ" else "ПАТРОНЫ",
                    true
                )
                is ZombieShooterEngine.InteractionTarget.TurretPad -> {
                    val cost = interactTarget.pad.def.costCredits
                    if (interactTarget.canAfford) {
                        InteractPromptSpec(
                            Color(0xFF38BDF8),
                            Icons.Rounded.Bolt,
                            if (handlesGameKeys) "[F] ТУРЕЛЬ ($$cost)" else "ТУРЕЛЬ $$cost",
                            true
                        )
                    } else {
                        InteractPromptSpec(
                            Color(0xFFFBBF24),
                            Icons.Rounded.Lock,
                            "ТУРЕЛЬ: НУЖНО $$cost",
                            false
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (borderlessFullscreen) 92.dp else 10.dp, start = 12.dp, end = 12.dp)
                    .testTag("zombie-interact-prompt")
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xE00A0F18))
                    .border(1.5.dp, spec.accent, RoundedCornerShape(20.dp))
                    .then(if (!handlesGameKeys) Modifier.clickable(enabled = spec.clickable, onClick = onTriggerInteract) else Modifier)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(spec.icon, contentDescription = null, tint = spec.accent, modifier = Modifier.size(16.dp))
                    Text(
                        text = spec.label,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Black,
                        color = spec.accent,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        if (engine.isCoopMatch && showCoopLocalMenu) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable(enabled = false) {},
                contentAlignment = Alignment.Center
            ) {
                TacticalCard(accent = Color(0xFF38BDF8), palette = palette, highlighted = true) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(if (compactModal) 12.dp else 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (compactModal) 7.dp else 10.dp)
                    ) {
                        Text("КООПЕРАТИВ", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color(0xFF38BDF8))
                        ZombiePauseMusicControls(
                            currentTrack = currentTrack,
                            isPlaying = isPlaying,
                            palette = palette,
                            compact = compactModal,
                            onSkipPrevious = onSkipPrevious,
                            onTogglePlayPause = onTogglePlayPause,
                            onSkipNext = onSkipNext
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = onToggleMinimap,
                                shape = RoundedCornerShape(9.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                                border = BorderStroke(1.dp, if (minimapExpanded) palette.accent else Color.White.copy(alpha = 0.25f)),
                                modifier = Modifier.testTag("zombie-toggle-minimap")
                            ) {
                                Text(
                                    text = if (minimapExpanded) "Миникарта: ВКЛ" else "Миникарта: ВЫКЛ",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (mobileTouchHud && onToggleAudio != null) {
                                OutlinedButton(
                                    onClick = onToggleAudio,
                                    shape = RoundedCornerShape(9.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                                    border = BorderStroke(1.dp, if (audioEnabled) palette.accent else Color.White.copy(alpha = 0.25f))
                                ) {
                                    Text(if (audioEnabled) "Звук: ВКЛ" else "Звук: ВЫКЛ", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (mobileTouchHud && onToggleAutoAim != null) {
                                OutlinedButton(
                                    onClick = onToggleAutoAim,
                                    shape = RoundedCornerShape(9.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                                    border = BorderStroke(1.dp, if (autoAimEnabled) palette.accent else Color.White.copy(alpha = 0.25f))
                                ) {
                                    Text(if (autoAimEnabled) "Авто: ВКЛ" else "Авто: ВЫКЛ", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        if (onZoomOut != null && onZoomIn != null && onResetZoom != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Камера", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.textMuted)
                                ZombieCameraZoomControl(
                                    zoom = cameraZoom,
                                    palette = palette,
                                    compact = false,
                                    onZoomOut = onZoomOut,
                                    onZoomIn = onZoomIn,
                                    onResetBase = onResetZoom
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onDismissCoopLocalMenu,
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Продолжить", fontWeight = FontWeight.Bold)
                            }
                            if (borderlessFullscreen && onExitFullscreen != null) {
                                OutlinedButton(
                                    onClick = onExitFullscreen,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f))
                                ) {
                                    Text("В окно (F11)", fontWeight = FontWeight.Bold)
                                }
                            }
                            OutlinedButton(
                                onClick = onLeaveCoopMatch,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f))
                            ) {
                                Text("Выйти", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        if (!engine.isCoopMatch && (statusState == ZombieGameStatus.PAUSED || statusState == ZombieGameStatus.READY)) {
            val isReady = statusState == ZombieGameStatus.READY
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.78f))
                    .clickable(enabled = false) {},
                contentAlignment = Alignment.Center
            ) {
                TacticalCard(accent = palette.accent, palette = palette, highlighted = true) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (compactModal) 7.dp else 11.dp),
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(if (compactModal) 12.dp else 20.dp)
                    ) {
                        if (pendingExitKind != null) {
                            val title = when (pendingExitKind) {
                                ZombieExitConfirmKind.RESTART -> "НАЧАТЬ ЗАНОВО?"
                                ZombieExitConfirmKind.CLOSE -> "ЗАКРЫТЬ ИГРУ?"
                                ZombieExitConfirmKind.TO_LOBBY -> "ВЫЙТИ В ЛОББИ?"
                            }
                            Text(
                                text = title,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Black,
                                fontSize = 17.sp,
                                color = Color(0xFFFBBF24)
                            )
                            Text(
                                text = "Незавершённый забег не принесёт опыта и кредитов.",
                                color = palette.textPrimary,
                                fontSize = 12.5.sp,
                                textAlign = TextAlign.Center
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = onCancelPendingExit,
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Отмена", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = onConfirmPendingExit,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFCA5A5)),
                                    border = BorderStroke(1.dp, Color(0xFFFCA5A5).copy(alpha = 0.6f))
                                ) {
                                    Text("Выйти", fontWeight = FontWeight.Bold)
                                }
                            }
                        } else {
                            if (compactModal) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = if (isReady) "ВЫСАДКА" else "ПАУЗА",
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Black,
                                        fontSize = 17.sp,
                                        letterSpacing = 1.2.sp,
                                        color = palette.accent
                                    )
                                    Text(
                                        text = "Волна ${engine.wave} · Счёт ${engine.score}",
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = palette.textPrimary
                                    )
                                }
                            } else {
                                Text(
                                    text = if (isReady) "ВЫСАДКА" else "ПАУЗА",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 20.sp,
                                    letterSpacing = 1.5.sp,
                                    color = palette.accent
                                )
                                Text(
                                    text = "Волна ${engine.wave} · Счёт ${engine.score}",
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = palette.textPrimary
                                )
                            }
                            ZombiePauseMusicControls(
                                currentTrack = currentTrack,
                                isPlaying = isPlaying,
                                palette = palette,
                                compact = compactModal,
                                onSkipPrevious = onSkipPrevious,
                                onTogglePlayPause = onTogglePlayPause,
                                onSkipNext = onSkipNext
                            )
                            if (onZoomOut != null && onZoomIn != null && onResetZoom != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Камера", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.textMuted)
                                    ZombieCameraZoomControl(
                                        zoom = cameraZoom,
                                        palette = palette,
                                        compact = compactModal,
                                        onZoomOut = onZoomOut,
                                        onZoomIn = onZoomIn,
                                        onResetBase = onResetZoom
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = onToggleMinimap,
                                    shape = RoundedCornerShape(9.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                                    border = BorderStroke(1.dp, if (minimapExpanded) palette.accent else Color.White.copy(alpha = 0.25f)),
                                    modifier = Modifier.testTag("zombie-toggle-minimap")
                                ) {
                                    Text(
                                        text = if (minimapExpanded) "Миникарта: ВКЛ" else "Миникарта: ВЫКЛ",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (mobileTouchHud && onToggleAudio != null) {
                                    OutlinedButton(
                                        onClick = onToggleAudio,
                                        shape = RoundedCornerShape(9.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                                        border = BorderStroke(1.dp, if (audioEnabled) palette.accent else Color.White.copy(alpha = 0.25f))
                                    ) {
                                        Text(if (audioEnabled) "Звук: ВКЛ" else "Звук: ВЫКЛ", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (mobileTouchHud && onToggleAutoAim != null) {
                                    OutlinedButton(
                                        onClick = onToggleAutoAim,
                                        shape = RoundedCornerShape(9.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                                        border = BorderStroke(1.dp, if (autoAimEnabled) palette.accent else Color.White.copy(alpha = 0.25f))
                                    ) {
                                        Text(if (autoAimEnabled) "Авто: ВКЛ" else "Авто: ВЫКЛ", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = onResumeOrStartSolo,
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (isReady) "В бой!" else "Продолжить", fontWeight = FontWeight.Bold)
                                }
                                if (borderlessFullscreen && onExitFullscreen != null) {
                                    OutlinedButton(
                                        onClick = onExitFullscreen,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f))
                                    ) {
                                        Text("В окно (F11)", fontWeight = FontWeight.Bold)
                                    }
                                }
                                OutlinedButton(
                                    onClick = onRequestBackToHub,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f))
                                ) {
                                    Text("В лобби", fontWeight = FontWeight.Bold)
                                }
                                if (mobileTouchHud && onRequestCloseShooter != null) {
                                    OutlinedButton(
                                        onClick = onRequestCloseShooter,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFCA5A5)),
                                        border = BorderStroke(1.dp, Color(0xFFFCA5A5).copy(alpha = 0.55f))
                                    ) {
                                        Text("Выйти", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ==================== Виртуальный джойстик (тактический двойной прицел) ====================

@Composable
internal fun VirtualJoystick(
    sizeDp: Dp,
    baseColor: Color,
    ringColor: Color,
    knobColor: Color,
    centerIcon: ImageVector,
    iconTint: Color,
    enabled: Boolean,
    onMove: (x: Float, y: Float, active: Boolean) -> Unit
) {
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var isActive by remember { mutableStateOf(false) }

    LaunchedEffect(enabled) {
        if (!enabled) {
            knobOffset = Offset.Zero
            isActive = false
            onMove(0f, 0f, false)
        }
    }

    Box(
        modifier = Modifier
            .size(sizeDp)
            .clip(CircleShape)
            .background(baseColor)
            .border(
                width = if (isActive) 2.dp else 1.4.dp,
                color = if (isActive) knobColor else ringColor,
                shape = CircleShape
            )
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val centerX = size.width * 0.5f
                    val centerY = size.height * 0.5f
                    val maxRadius = (size.width * 0.34f).coerceAtLeast(10f)

                    fun update(pos: Offset) {
                        val dx = pos.x - centerX
                        val dy = pos.y - centerY
                        val dist = hypot(dx, dy)
                        val clamped = min(dist, maxRadius)
                        val nx = if (dist > 0.001f) dx / dist else 0f
                        val ny = if (dist > 0.001f) dy / dist else 0f
                        knobOffset = Offset(nx * clamped, ny * clamped)
                        val mag = clamped / maxRadius
                        onMove(nx * mag, ny * mag, true)
                    }

                    isActive = true
                    down.consume()
                    update(down.position)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.firstOrNull()
                        if (change == null || change.changedToUpIgnoreConsumed() || !change.pressed) {
                            break
                        }
                        change.consume()
                        update(change.position)
                    }

                    isActive = false
                    knobOffset = Offset.Zero
                    onMove(0f, 0f, false)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width * 0.5f, size.height * 0.5f)
            val outerR = size.minDimension * 0.44f
            // Тактические риски по сторонам света
            val tickCol = (if (isActive) knobColor else ringColor).copy(alpha = 0.55f)
            val tLen = 5.dp.toPx()
            drawLine(tickCol, Offset(c.x, c.y - outerR), Offset(c.x, c.y - outerR + tLen), 1.5.dp.toPx())
            drawLine(tickCol, Offset(c.x, c.y + outerR - tLen), Offset(c.x, c.y + outerR), 1.5.dp.toPx())
            drawLine(tickCol, Offset(c.x - outerR, c.y), Offset(c.x - outerR + tLen, c.y), 1.5.dp.toPx())
            drawLine(tickCol, Offset(c.x + outerR - tLen, c.y), Offset(c.x + outerR, c.y), 1.5.dp.toPx())

            drawCircle(
                color = ringColor.copy(alpha = 0.30f),
                radius = size.minDimension * 0.30f,
                center = c,
                style = Stroke(width = 1.dp.toPx())
            )
            val knobCenter = c + knobOffset
            val knobR = size.minDimension * 0.21f
            drawCircle(
                color = (if (isActive) knobColor else iconTint).copy(alpha = if (isActive) 0.34f else 0.16f),
                radius = knobR * 1.32f,
                center = knobCenter
            )
            drawCircle(
                color = if (isActive) knobColor else iconTint.copy(alpha = 0.65f),
                radius = knobR,
                center = knobCenter
            )
        }
        Icon(
            imageVector = centerIcon,
            contentDescription = null,
            tint = if (isActive) Color.Black.copy(alpha = 0.72f) else iconTint.copy(alpha = 0.7f),
            modifier = Modifier.size(16.dp)
        )
    }
}
