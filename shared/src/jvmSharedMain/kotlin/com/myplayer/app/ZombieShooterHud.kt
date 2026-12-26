package com.myplayer.app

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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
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
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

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
    ZombieClass.ASSAULT -> "Граната"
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
        ZombieClass.ASSAULT -> "Автолечение · +28 урон гранаты"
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
            IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Музыка",
                    tint = palette.accent,
                    modifier = Modifier.size(19.dp)
                )
            }
            IconButton(onClick = onSkipNext, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Следующий трек",
                    tint = palette.textMuted,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        if (onToggleFullscreen != null) {
            IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(34.dp).testTag("zombie-fullscreen")) {
                Icon(
                    imageVector = if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    contentDescription = if (fullscreen) "В окно (F11)" else "На весь экран (F11)",
                    tint = palette.textPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        IconButton(onClick = onToggleAudio, modifier = Modifier.size(32.dp)) {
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
                credits = profile.credits,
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
                    wave = lastRunWave,
                    score = lastRunScore,
                    kills = lastRunKills,
                    crits = lastRunCrits,
                    xpEarned = lastRunXp,
                    creditsEarned = lastRunCredits,
                    strongboxes = lastRunStrongboxes,
                    wasCoop = lastRunWasCoop,
                    matchEnd = coopSession.matchEndSummary,
                    onReplay = onReplayFromPostMatch,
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
    credits: Int,
    palette: ZombieArenaPalette,
    onSelectTab: (ZombieScreenTab) -> Unit
) {
    val tabs = listOf(
        ZombieScreenTab.LOBBY to "Лобби",
        ZombieScreenTab.CLASS_SKILLS to if (skillPoints > 0) "Класс +$skillPoints" else "Класс",
        ZombieScreenTab.ARSENAL to "Арсенал",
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
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                color = Color(0xFFFBBF24),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                maxLines = 1
            )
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
    val slots = ZombiePlayerProfile.normalizeEquippedSlots(profile.equippedWeapons, profile.unlockedWeapons)
    val primaryWeapon = slots.lastOrNull { it != ZombieWeaponDef.HVM_001_PISTOL } ?: slots.first()
    val xpNeed = profile.xpNeededForNext().coerceAtLeast(1)
    val xpFrac = (profile.xp.toFloat() / xpNeed).coerceIn(0f, 1f)
    val stats = profile.computeStatBreakdown(cls)
    var showOperativeDetails by remember { mutableStateOf(false) }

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
                                weaponTier = profile.weaponTier(primaryWeapon),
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
                                    text = cls.title.uppercase(),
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
                                text = "Здоровье: ${stats.baseHp} (класс) + ${stats.armorHp} (жилет)${if (stats.skillHp > 0) " + ${stats.skillHp} (навык)" else ""} = ${stats.totalHp} HP",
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
                                text = "Броня и оружие сохраняются при смене класса; навыки привязаны к классу.",
                                fontSize = 9.5.sp,
                                color = palette.textMuted
                            )
                        }
                    }

                    // Визуальная полоса 3 экипированных стволов с силуэтами (тап -> Арсенал)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        slots.forEachIndexed { idx, w ->
                            val tier = profile.weaponTier(w)
                            val lvl = profile.weaponLevel(w)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(when { compactLandscape -> 46.dp; useTwoPane -> 66.dp; else -> 54.dp })
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color.Black.copy(alpha = 0.34f))
                                    .border(1.dp, tier.color.copy(alpha = 0.45f), RoundedCornerShape(9.dp))
                                    .clickable(onClick = onOpenArsenal)
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            ) {
                                if (idx > 0 && w == ZombieWeaponDef.HVM_001_PISTOL) {
                                    Text("${idx + 1} · Пусто", color = palette.textMuted, fontSize = 11.sp,
                                        modifier = Modifier.align(Alignment.Center))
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
                                    Text(
                                        text = "Lv.$lvl",
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Black,
                                        fontFamily = FontFamily.Monospace,
                                        color = tier.color,
                                        modifier = Modifier.align(Alignment.TopEnd)
                                    )
                                    Text(
                                        text = w.shortTitle,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.textPrimary,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Множитель ×${profile.selectedDifficulty.rewardMul}: очки, опыт, кредиты · HP ×${profile.selectedDifficulty.hpMul}",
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

            // Главные кнопки запуска
            val launchBtnHeight = if (compactLandscape) 38.dp else 52.dp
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
            Column(modifier = Modifier.weight(0.95f).verticalScroll(rememberScrollState())) {
                operativeAndLaunch()
            }
            Column(modifier = Modifier.weight(1.05f).verticalScroll(rememberScrollState())) {
                locationsGrid()
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            operativeAndLaunch()
            locationsGrid()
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
    val slots = ZombiePlayerProfile.normalizeEquippedSlots(profile.equippedWeapons, profile.unlockedWeapons)
    val showcaseWeapon = slots.lastOrNull { it != ZombieWeaponDef.HVM_001_PISTOL } ?: slots.first()

    val classCards: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ZombieClass.entries.forEach { cls ->
                val selected = cls == selectedCls
                TacticalCard(
                    accent = cls.accentColor,
                    palette = palette,
                    highlighted = selected,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onUpdateProfile(profile.copy(selectedClass = cls)) }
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
                            ZombieOperativeAvatar(cls = cls, weapon = showcaseWeapon, modifier = Modifier.fillMaxSize())
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text(cls.title.uppercase(), fontSize = 14.5.sp, fontWeight = FontWeight.Black, color = cls.accentColor)
                                if (selected) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = cls.accentColor, modifier = Modifier.size(18.dp))
                                }
                            }
                            val clsStats = profile.computeStatBreakdown(cls)
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                IconStatPill(Icons.Rounded.Favorite, "${cls.maxHp}→${clsStats.totalHp}", Color(0xFF2EE59D))
                                IconStatPill(Icons.Rounded.Bolt, "${clsStats.totalSpeed}", Color(0xFFFACC15))
                                IconStatPill(Icons.Rounded.Shield, "${clsStats.totalArmorPct}%", Color(0xFF38BDF8))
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
                    Text("НАВЫКИ · ${selectedCls.title.uppercase()}", fontSize = 11.5.sp, fontWeight = FontWeight.Black, letterSpacing = 0.8.sp, color = palette.textPrimary)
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
                text = "Итог ${selectedCls.title}: ${selStats.baseHp} + ${selStats.armorHp} (броня)${if (selStats.skillHp > 0) " + ${selStats.skillHp} (навык)" else ""} = ${selStats.totalHp} HP · Ветка только для этого класса",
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

// ==================== Вкладка АРСЕНАЛ (рендеры стволов + иконки брони) ====================

@Composable
private fun ZombieArsenalTab(
    profile: ZombiePlayerProfile,
    palette: ZombieArenaPalette,
    useTwoPane: Boolean,
    onUpdateProfile: (ZombiePlayerProfile) -> Unit
) {
    var showWeapons by remember { mutableStateOf(true) }
    val slots = ZombiePlayerProfile.normalizeEquippedSlots(profile.equippedWeapons, profile.unlockedWeapons)

    val loadoutPanel: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TacticalCard(accent = palette.accent, palette = palette, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("БОЕКОМПЛЕКТ", fontSize = 10.5.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp, color = palette.textMuted)
                    // 3 слота с силуэтами стволов
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        slots.forEachIndexed { idx, w ->
                            val tier = profile.weaponTier(w)
                            val lvl = profile.weaponLevel(w)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(60.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color.Black.copy(alpha = 0.36f))
                                    .border(1.dp, tier.color.copy(alpha = 0.6f), RoundedCornerShape(9.dp))
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            ) {
                                if (idx > 0 && w == ZombieWeaponDef.HVM_001_PISTOL) {
                                    Text("${idx + 1} · Пусто", color = palette.textMuted, fontSize = 11.sp,
                                        modifier = Modifier.align(Alignment.Center))
                                } else {
                                    ZombieWeaponSideArt(
                                        weapon = w,
                                        tier = tier,
                                        showBackdropGlow = false,
                                        modifier = Modifier.fillMaxSize().padding(top = 8.dp, bottom = 10.dp)
                                    )
                                    Text("${idx + 1}", fontSize = 9.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, color = palette.textMuted, modifier = Modifier.align(Alignment.TopStart))
                                    Text("${tier.badge}·$lvl", fontSize = 8.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, color = tier.color, modifier = Modifier.align(Alignment.TopEnd))
                                    Text(w.shortTitle, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = w.tracerColor, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomStart))
                                }
                            }
                        }
                    }

                    // 4 слота брони с иконками
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        ZombieArmorSlot.entries.forEach { slot ->
                            val piece = profile.equippedArmor[slot] ?: ZombieArmorDef.starterFor(slot)
                            val lvl = profile.armorLevel(piece)
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.32f))
                                    .border(1.dp, piece.tier.color.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                    .clickable { showWeapons = false }
                                    .padding(horizontal = 5.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ZombieArmorArt(slot = slot, tier = piece.tier, modifier = Modifier.size(26.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    val shortSlot = if (slot == ZombieArmorSlot.VEST) "Жилет" else slot.title
                                    Text(shortSlot, fontSize = 8.5.sp, color = palette.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("Lv.$lvl", fontSize = 9.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, color = piece.tier.color)
                                }
                            }
                        }
                    }
                }
            }

            // Переключатель Оружие / Броня
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(true to "Оружие (${ZombieWeaponDef.entries.size})", false to "Броня (${ZombieArmorDef.entries.size})").forEach { (isWpn, title) ->
                    val active = showWeapons == isWpn
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) palette.accent else palette.barBg.copy(alpha = 0.9f),
                        border = BorderStroke(1.dp, if (active) palette.accent else Color.White.copy(alpha = 0.10f)),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showWeapons = isWpn }
                    ) {
                        Box(modifier = Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            Text(title, fontSize = 12.sp, fontWeight = FontWeight.Black, color = if (active) palette.onAccent else palette.textPrimary)
                        }
                    }
                }
            }
        }
    }

    val catalogPanel: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showWeapons) {
                val weapons = ZombieWeaponDef.entries
                if (useTwoPane) {
                    weapons.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { weapon ->
                                WeaponVisualCard(weapon, profile, slots, palette, onUpdateProfile, Modifier.weight(1f))
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                } else {
                    weapons.forEach { weapon ->
                        WeaponVisualCard(weapon, profile, slots, palette, onUpdateProfile, Modifier.fillMaxWidth())
                    }
                }
            } else {
                val armors = ZombieArmorDef.entries
                if (useTwoPane) {
                    armors.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { armor ->
                                ArmorVisualCard(armor, profile, palette, onUpdateProfile, Modifier.weight(1f))
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                } else {
                    armors.forEach { armor ->
                        ArmorVisualCard(armor, profile, palette, onUpdateProfile, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }

    if (useTwoPane) {
        Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.weight(0.72f).verticalScroll(rememberScrollState())) { loadoutPanel() }
            Column(modifier = Modifier.weight(1.28f).verticalScroll(rememberScrollState())) { catalogPanel() }
        }
    } else {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            loadoutPanel()
            catalogPanel()
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun WeaponVisualCard(
    weapon: ZombieWeaponDef,
    profile: ZombiePlayerProfile,
    equippedSlots: List<ZombieWeaponDef>,
    palette: ZombieArenaPalette,
    onUpdateProfile: (ZombiePlayerProfile) -> Unit,
    modifier: Modifier = Modifier
) {
    val unlocked = weapon in profile.unlockedWeapons
    val tier = profile.weaponTier(weapon)
    val lvl = profile.weaponLevel(weapon)
    val dmg = weapon.effectiveDamage(tier, lvl).roundToInt()
    val rpm = (60f / weapon.effectiveFireInterval(tier, lvl)).roundToInt()
    val mag = weapon.effectiveMagSize(tier, lvl)
    val upgCost = weapon.upgradeCost(lvl)
    val nextTier = tier.nextTier()
    val inSlot2 = equippedSlots[1] == weapon
    val inSlot3 = equippedSlots[2] == weapon
    var expanded by remember { mutableStateOf(false) }
    val nextLvlDmg = if (lvl < ZOMBIE_MAX_ITEM_LEVEL) weapon.effectiveDamage(tier, lvl + 1).roundToInt() else dmg
    val dmgDelta = nextLvlDmg - dmg

    TacticalCard(
        accent = if (unlocked) tier.color else palette.borderColor,
        palette = palette,
        highlighted = inSlot2 || inSlot3 || weapon == ZombieWeaponDef.HVM_001_PISTOL,
        modifier = modifier.clickable { expanded = !expanded }
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            // Визуальный чертёж ствола
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color.Black.copy(alpha = 0.42f))
                    .border(1.dp, (if (unlocked) tier.color else Color.White).copy(alpha = 0.16f), RoundedCornerShape(9.dp))
            ) {
                ZombieWeaponSideArt(
                    weapon = weapon,
                    tier = tier,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp)
                )
                Text(
                    text = weapon.title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    color = weapon.tracerColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.TopStart).padding(horizontal = 8.dp, vertical = 4.dp)
                )
                Surface(
                    shape = RoundedCornerShape(5.dp),
                    color = (if (unlocked) tier.color else Color(0xFFFBBF24)).copy(alpha = 0.22f),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                ) {
                    Text(
                        text = if (unlocked) "${tier.badge} Lv.$lvl" else "$${weapon.unlockCost}",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = if (unlocked) tier.color else Color(0xFFFBBF24),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                if (!unlocked) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).size(14.dp)
                    )
                }
            }

            // 3 ультракомпактные полосы статов в одну строку (ясные русские подписи)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                CompactStatBar("Урон", "$dmg${if (weapon.pellets > 1) "×${weapon.pellets}" else ""}", (dmg * weapon.pellets / 220f).coerceIn(0.1f, 1f), weapon.tracerColor, Modifier.weight(1f))
                CompactStatBar("Темп", "$rpm", (rpm / 800f).coerceIn(0.1f, 1f), Color(0xFF38BDF8), Modifier.weight(1f))
                CompactStatBar("Маг.", "$mag", (mag / 60f).coerceIn(0.12f, 1f), Color(0xFFFACC15), Modifier.weight(0.75f))
            }

            if (expanded) {
                val reserveTxt = if (weapon.reserveMax < 0) "∞" else "${weapon.reserveMax}"
                val slotTxt = when {
                    weapon == ZombieWeaponDef.HVM_001_PISTOL -> "Слот 1 (базовый)"
                    inSlot2 -> "Слот 2"
                    inSlot3 -> "Слот 3"
                    else -> "В запасе"
                }
                val upgradeHint = if (!unlocked) {
                    val missing = (weapon.unlockCost - profile.credits).coerceAtLeast(0)
                    if (missing > 0) "Не хватает $$missing · Покупка откроет и поставит в свободный слот" else "Покупка откроет оружие ($reserveTxt патронов)"
                } else if (lvl < ZOMBIE_MAX_ITEM_LEVEL) {
                    "Улучшение Lv.${lvl + 1}: урон $dmg → $nextLvlDmg (+$dmgDelta)"
                } else {
                    "Максимальный уровень ($ZOMBIE_MAX_ITEM_LEVEL)"
                }
                Text(
                    text = "$slotTxt · Запас: $reserveTxt · $upgradeHint",
                    fontSize = 9.5.sp,
                    color = palette.textMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Одна компактная строка действий с нормальной читаемостью
            if (!unlocked) {
                val canBuy = profile.credits >= weapon.unlockCost
                val missing = (weapon.unlockCost - profile.credits).coerceAtLeast(0)
                Button(
                    onClick = { profile.unlockWeapon(weapon)?.let(onUpdateProfile) },
                    enabled = canBuy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent,
                        disabledContainerColor = Color.White.copy(alpha = 0.08f),
                        disabledContentColor = palette.textMuted
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.fillMaxWidth().height(34.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = if (canBuy) "Купить $${weapon.unlockCost}" else "Нужно $${weapon.unlockCost} (-$$missing)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val canUpg = lvl < ZOMBIE_MAX_ITEM_LEVEL && profile.credits >= upgCost
                    CompactActionChip(
                        text = if (lvl >= ZOMBIE_MAX_ITEM_LEVEL) "МАКС" else "Lv.${lvl + 1} $$upgCost",
                        accent = palette.accent,
                        enabled = canUpg,
                        modifier = Modifier.weight(1f),
                        onClick = { profile.upgradeWeapon(weapon)?.let(onUpdateProfile) }
                    )
                    if (nextTier != null) {
                        val canTier = profile.credits >= nextTier.upgradeCostCredits
                        CompactActionChip(
                            text = "${nextTier.badge} $${nextTier.upgradeCostCredits}",
                            accent = nextTier.color,
                            enabled = canTier,
                            modifier = Modifier.weight(1f),
                            onClick = { profile.upgradeWeaponTier(weapon)?.let(onUpdateProfile) }
                        )
                    }
                    if (weapon != ZombieWeaponDef.HVM_001_PISTOL) {
                        SlotToggleChip("2", active = inSlot2, accent = weapon.tracerColor) {
                            onUpdateProfile(profile.equipWeaponSlot(1, weapon))
                        }
                        SlotToggleChip("3", active = inSlot3, accent = weapon.tracerColor) {
                            onUpdateProfile(profile.equipWeaponSlot(2, weapon))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArmorVisualCard(
    armor: ZombieArmorDef,
    profile: ZombiePlayerProfile,
    palette: ZombieArenaPalette,
    onUpdateProfile: (ZombiePlayerProfile) -> Unit,
    modifier: Modifier = Modifier
) {
    val unlocked = armor in profile.unlockedArmors
    val equipped = profile.equippedArmor[armor.slot] == armor
    val lvl = profile.armorLevel(armor)
    val upgCost = armor.upgradeCost(lvl)

    TacticalCard(accent = armor.tier.color, palette = palette, highlighted = equipped, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.4f))
                    .border(1.dp, armor.tier.color.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            ) {
                ZombieArmorArt(slot = armor.slot, tier = armor.tier, modifier = Modifier.fillMaxSize().padding(4.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(armor.title, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(
                        text = if (unlocked) "${armor.tier.badge}·$lvl" else "$${armor.unlockCost}",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Black,
                        color = if (unlocked) armor.tier.color else Color(0xFFFBBF24)
                    )
                }
                Text(describeArmorBonuses(armor, lvl), fontSize = 10.sp, color = palette.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!unlocked) {
                    val canBuy = profile.credits >= armor.unlockCost
                    val missing = (armor.unlockCost - profile.credits).coerceAtLeast(0)
                    CompactActionChip(
                        text = if (canBuy) "Купить $${armor.unlockCost}" else "Нужно $${armor.unlockCost} (-$$missing)",
                        accent = palette.accent,
                        enabled = canBuy,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { profile.unlockArmor(armor)?.let(onUpdateProfile) }
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        CompactActionChip(
                            text = if (lvl >= ZOMBIE_MAX_ITEM_LEVEL) "МАКС" else "Lv.${lvl + 1} $$upgCost",
                            accent = palette.accent,
                            enabled = lvl < ZOMBIE_MAX_ITEM_LEVEL && profile.credits >= upgCost,
                            modifier = Modifier.weight(1f),
                            onClick = { profile.upgradeArmor(armor)?.let(onUpdateProfile) }
                        )
                        CompactActionChip(
                            text = if (equipped) "Надето" else "Надеть",
                            accent = armor.tier.color,
                            enabled = !equipped,
                            filled = equipped,
                            modifier = Modifier.weight(0.85f),
                            onClick = { onUpdateProfile(profile.equipArmor(armor)) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactStatBar(label: String, value: String, fraction: Float, color: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f))
            Text(value, fontSize = 9.5.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = Color.White.copy(alpha = 0.92f))
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.Black.copy(alpha = 0.45f))
        ) {
            Box(modifier = Modifier.fillMaxWidth(fraction).fillMaxHeight().background(color))
        }
    }
}

@Composable
private fun CompactActionChip(
    text: String,
    accent: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    onClick: () -> Unit
) {
    val bg = when {
        filled -> accent.copy(alpha = 0.28f)
        enabled -> accent.copy(alpha = 0.16f)
        else -> Color.White.copy(alpha = 0.06f)
    }
    val border = when {
        filled -> accent
        enabled -> accent.copy(alpha = 0.72f)
        else -> Color.White.copy(alpha = 0.14f)
    }
    val txtCol = when {
        filled -> accent
        enabled -> Color.White
        else -> Color.White.copy(alpha = 0.42f)
    }
    Box(
        modifier = modifier
            .height(30.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(7.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = txtCol, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SlotToggleChip(label: String, active: Boolean, accent: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (active) accent else Color.White.copy(alpha = 0.08f))
            .border(1.dp, if (active) accent else Color.White.copy(alpha = 0.22f), RoundedCornerShape(7.dp))
            .clickable(enabled = !active, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace,
            color = if (active) Color.Black else Color.White.copy(alpha = 0.85f)
        )
    }
}

private fun describeArmorBonuses(armor: ZombieArmorDef, level: Int): String = buildList {
    if (armor.critBonus > 0f) add("+${(armor.effectiveCrit(level) * 100).roundToInt()}% крит")
    if (armor.radarRangeBonus > 0f) add("+${armor.effectiveRadarBonus(level).roundToInt()} радар")
    if (armor.armorResistBonus > 0f) add("+${(armor.effectiveArmor(level) * 100).roundToInt()}% броня")
    if (armor.maxHpBonus > 0) add("+${armor.effectiveHpBonus(level)} HP")
    if (armor.reloadBonus > 0f) add("+${(armor.effectiveReloadBonus(level) * 100).roundToInt()}% перезарядка")
    if (armor.fireRateBonus > 0f) add("+${(armor.effectiveFireRateBonus(level) * 100).roundToInt()}% темп")
    if (armor.speedBonus > 0f) add("+${(armor.effectiveSpeedBonus(level) * 100).roundToInt()}% скорость")
    if (armor.dashCdReduction > 0f) add("-${(armor.effectiveDashReduction(level) * 100).roundToInt()}% откат рывка")
}.joinToString(" · ")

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

    val authState = GlobalLeaderboardManager.authState
    val authToken = if (authState.isLoggedIn) authState.token else ""

    LaunchedEffect(coopSession.phase) {
        if (coopSession.phase == ZombieCoopPhase.DISCONNECTED) {
            coopSession.connect(nameInput.trim().ifEmpty { "Боец" }, authToken)
        }
    }

    val leftOrTop: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ServerStatusBar(
                accent = palette.accent,
                textPrimary = palette.textPrimary,
                textMuted = palette.textMuted,
                containerBg = palette.cardBg
            )

            coopSession.errorText?.let { err ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFEF4444).copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.6f))
                ) {
                    Text(err, fontSize = 11.5.sp, color = Color(0xFFFCA5A5), modifier = Modifier.fillMaxWidth().padding(10.dp))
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
                                onClick = { if (joinCodeInput.isNotBlank()) coopSession.joinRoom(joinCodeInput) },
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
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("#${coopSession.roomCode}", fontSize = 20.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = Color(0xFF38BDF8))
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
                        Text(
                            text = if (coopSession.phase == ZombieCoopPhase.CONNECTING) "Подключение..." else "Нет открытых комнат",
                            fontSize = 12.sp,
                            color = palette.textMuted,
                            modifier = Modifier.fillMaxWidth().padding(14.dp)
                        )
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
                                    onClick = { coopSession.joinRoom(room.code) },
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
                Text("ОТРЯД (${coopSession.lobbyPeers.size}/4)", fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp, color = palette.textMuted)
                repeat(4) { slotIdx ->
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
                                    Text("${peer.cls.title} · Lv.${peer.level} · ${peer.weapon.shortTitle}", fontSize = 10.5.sp, color = peer.cls.accentColor)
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
                if (coopSession.isHost) {
                    Button(
                        onClick = onLaunchCoopHost,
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
    wave: Int,
    score: Int,
    kills: Int,
    crits: Int,
    xpEarned: Int,
    creditsEarned: Int,
    strongboxes: Int,
    wasCoop: Boolean,
    matchEnd: ZombieMatchEnd?,
    onReplay: () -> Unit,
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

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(4.dp))
        TacticalCard(accent = rankColor, palette = palette, highlighted = true, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(rankColor.copy(alpha = 0.18f))
                        .border(2.5.dp, rankColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(rank, fontSize = 34.sp, fontWeight = FontWeight.Black, color = rankColor)
                }
                Text("$score", fontSize = 26.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = palette.textPrimary)
                Text("Волна $wave · Рекорд ${profile.bestScore}", fontSize = 12.sp, color = Color(0xFFFDE047))
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            PostMatchStatTile("Убийств", "$kills", Color(0xFF2EE59D), palette, Modifier.weight(1f))
            PostMatchStatTile("Критов", "$crits", Color(0xFFFACC15), palette, Modifier.weight(1f))
            PostMatchStatTile("Сейфов", "$strongboxes", Color(0xFFA855F7), palette, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            PostMatchStatTile("Опыт", "+$xpEarned XP", Color(0xFF38BDF8), palette, Modifier.weight(1f))
            PostMatchStatTile("Кредиты", "+$$creditsEarned", Color(0xFFFBBF24), palette, Modifier.weight(1f))
        }

        if (wasCoop && matchEnd != null && matchEnd.stats.isNotEmpty()) {
            TacticalCard(accent = Color(0xFF38BDF8), palette = palette, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("ОТРЯД", fontSize = 10.5.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp, color = Color(0xFF38BDF8))
                    matchEnd.stats.forEach { p ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${p.name} (${p.cls.title})", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                            Text("${p.kills} уб · $${p.creditsEarned}", fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = palette.textMuted)
                        }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onReplay,
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                modifier = Modifier.weight(1.2f).height(46.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (wasCoop) "В кооп" else "Ещё раз", fontSize = 14.sp, fontWeight = FontWeight.Black)
            }
            OutlinedButton(
                onClick = onBackToHub,
                modifier = Modifier.weight(1f).height(46.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("В лобби", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(10.dp))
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

// ==================== Боевой верхний HUD ====================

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
    palette: ZombieArenaPalette
) {
    val hpFrac = (hp.toFloat() / maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
    val xpFrac = (xp.toFloat() / xpNeeded.coerceAtLeast(1)).coerceIn(0f, 1f)

    TacticalCard(accent = palette.accent, palette = palette, modifier = Modifier.fillMaxWidth(), cornerRadius = 10.dp) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = if (compact) 8.dp else 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = if (hpFrac < 0.30f) Color(0xFFFF3B5C) else Color(0xFF2EE59D),
                        modifier = Modifier.size(13.dp)
                    )
                    Box(
                        modifier = Modifier
                            .width(if (compact) 56.dp else 82.dp)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(hpFrac)
                                .fillMaxHeight()
                                .background(
                                    Brush.horizontalGradient(
                                        if (hpFrac < 0.30f) listOf(Color(0xFFDC2626), Color(0xFFFF6B6B))
                                        else listOf(Color(0xFF10B981), Color(0xFF34D399))
                                    )
                                )
                        )
                    }
                    Text(
                        text = "$hp",
                        maxLines = 1,
                        softWrap = false,
                        fontSize = if (compact) 10.5.sp else 11.5.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = palette.textPrimary
                    )
                    if (shield > 0) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(12.dp))
                        Text(
                            text = "$shield",
                            maxLines = 1,
                            softWrap = false,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFF38BDF8)
                        )
                    }
                }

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
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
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

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("LV.$level", fontSize = 8.5.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = palette.accent)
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

@Composable
internal fun ZombieCoopSquadStrip(
    players: List<ZombieShooterEngine.PlayerActor>,
    localIndex: Int,
    palette: ZombieArenaPalette
) {
    if (players.size <= 1) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 28.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        players.forEach { p ->
            val clsCol = p.loadout.selectedClass.accentColor
            val hpFrac = (p.hp.toFloat() / p.maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (p.downed) Color(0xFFEF4444).copy(alpha = 0.22f) else palette.barBg,
                border = BorderStroke(
                    1.dp,
                    when {
                        p.downed -> Color(0xFFFF3B5C)
                        p.index == localIndex -> clsCol
                        else -> palette.borderColor.copy(alpha = 0.25f)
                    }
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(clsCol))
                    Text(p.name.take(8), fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = if (p.downed) Color(0xFFFF8A8A) else palette.textPrimary, maxLines = 1)
                    if (p.downed) {
                        Text("SOS ${p.bleedoutTimer.toInt()}с", fontSize = 9.sp, fontWeight = FontWeight.Black, color = Color(0xFFFF3B5C))
                    } else if (!p.alive) {
                        Text("ПАЛ", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = palette.textMuted)
                    } else {
                        Box(modifier = Modifier.width(28.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.Black.copy(alpha = 0.5f))) {
                            Box(modifier = Modifier.fillMaxWidth(hpFrac).fillMaxHeight().background(clsCol))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ZombieBossHealthBar(
    boss: ZombieShooterEngine.ZombieEntity,
    palette: ZombieArenaPalette,
    modifier: Modifier = Modifier
) {
    val type = boss.bossType ?: return
    val frac = (boss.hp / boss.maxHp.coerceAtLeast(1f)).coerceIn(0f, 1f)
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = Color(0xDD0B0F17),
        border = BorderStroke(1.3.dp, type.accentColor.copy(alpha = 0.9f)),
        modifier = modifier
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
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (boss.bossPhase2) "ЯРОСТЬ · ${boss.hp.roundToInt()}" else "${boss.hp.roundToInt()}/${boss.maxHp.roundToInt()}",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    color = if (boss.bossPhase2) Color(0xFFFF3B5C) else Color.White.copy(alpha = 0.8f)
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
        lp.reloadTimer > 0f -> "R · Перезарядка"
        lp.currentMag() >= lp.maxMagFor(lp.currentSlot) -> "R · Магазин полон"
        lp.currentReserve() == 0 -> "R · Нет патронов"
        else -> "R · Зарядить"
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        // 3 слота оружия с силуэтами стволов
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for (slot in 0..2) {
                val w = lp.weaponAt(slot)
                val tier = lp.loadout.weaponTiers[w] ?: ZombieItemTier.STANDARD
                val mag = lp.magAmmo.getOrElse(slot) { 0 }
                val res = lp.reserveAmmo.getOrElse(slot) { -1 }
                val configured = slot == 0 || w != ZombieWeaponDef.HVM_001_PISTOL
                val available = configured && (slot == 0 || mag > 0 || res != 0)
                val selected = activeSlot == slot
                val isReloadingSlot = lp.reloadTimer > 0f && lp.reloadingSlot == slot
                val bg = when {
                    selected -> w.tracerColor.copy(alpha = 0.22f)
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
                            color = if (selected) w.tracerColor else Color.White.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(9.dp)
                        )
                        .clickable(enabled = available && controlsActive) { onSelectSlot(slot) }
                        .padding(vertical = 4.dp, horizontal = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (handlesGameKeys && configured) {
                        ZombieWeaponSideArt(
                            weapon = w,
                            tier = tier,
                            showBackdropGlow = false,
                            modifier = Modifier.fillMaxWidth().height(26.dp)
                        )
                    }
                    Text(
                        text = if (configured) "${slot + 1}·${w.shortTitle}" else "${slot + 1}·Пусто",
                        fontSize = 9.5.sp,
                        fontWeight = if (selected) FontWeight.Black else FontWeight.SemiBold,
                        color = if (available) palette.textPrimary else palette.textMuted.copy(alpha = 0.45f),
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
                        val ammoLabel = if (!configured) "—" else if (res < 0) "$mag/∞" else "$mag/$res"
                        Text(
                            text = ammoLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = if (available) w.tracerColor else palette.textMuted.copy(alpha = 0.35f)
                        )
                    }
                }
            }
        }

        if (handlesGameKeys) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DesktopActionPill("Q · ${cls.shortSkillQ()}", skillQReadyFrac, skillQCdSec, cls.accentColor, controlsActive, palette, Modifier.weight(1f), onTriggerSkillQ)
                    DesktopActionPill("E · ${cls.shortSkillE()}", skillEReadyFrac, skillECdSec, Color(0xFF38BDF8), controlsActive, palette, Modifier.weight(1f), onTriggerSkillE)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DesktopActionPill("Рывок", dashReadyFrac, dashSeconds, palette.accent, controlsActive, palette, Modifier.weight(0.75f), onTriggerDash)
                    DesktopActionPill(reloadLabel, reloadFrac, 0, Color(0xFFFACC15), canReload, palette, Modifier.weight(1f), onTriggerReload)
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (autoAimEnabled) palette.accent.copy(alpha = 0.22f) else palette.barBg,
                        border = BorderStroke(1.dp, if (autoAimEnabled) palette.accent else Color.White.copy(alpha = 0.14f)),
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = controlsActive) { onToggleAutoAim() }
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
                    text = "WASD · ЛКМ огонь · Пробел / ПКМ рывок\n1–3 оружие · F действие · P пауза",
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
                    ringColor = lp.currentWeapon.tracerColor.copy(alpha = 0.55f),
                    knobColor = lp.currentWeapon.tracerColor,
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
    onClick: () -> Unit
) {
    val ready = readyFrac >= 0.99f && enabled
    Box(
        modifier = modifier
            .height(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (ready) accent.copy(alpha = 0.16f) else palette.barBg.copy(alpha = 0.88f))
            .border(1.dp, if (ready) accent.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
            .clickable(enabled = ready, onClick = onClick),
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

// ==================== Оверлеи арены ====================

@Composable
internal fun ZombieArenaOverlays(
    engine: ZombieShooterEngine,
    statusState: ZombieGameStatus,
    activeBoss: ZombieShooterEngine.ZombieEntity?,
    activeBossHpTick: Int,
    bannerText: String?,
    coopStatusBanner: String?,
    interactTarget: ZombieShooterEngine.InteractionTarget?,
    handlesGameKeys: Boolean,
    deathFinaleActive: Boolean = false,
    onSkipDeathFinale: () -> Unit = {},
    onTriggerInteract: () -> Unit,
    showCoopLocalMenu: Boolean,
    pendingExitKind: ZombieExitConfirmKind?,
    minimapExpanded: Boolean,
    onToggleMinimap: () -> Unit,
    frameTickProvider: () -> Int,
    palette: ZombieArenaPalette,
    onResumeOrStartSolo: () -> Unit,
    onDismissCoopLocalMenu: () -> Unit,
    onLeaveCoopMatch: () -> Unit,
    onRequestBackToHub: () -> Unit,
    onConfirmPendingExit: () -> Unit,
    onCancelPendingExit: () -> Unit
) {
    @Suppress("UNUSED_EXPRESSION")
    activeBossHpTick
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
        val autoHideMinimap = maxHeight < 280.dp
        val showMinimap = minimapExpanded && !autoHideMinimap
        val boss = activeBoss ?: engine.activeBoss
        val topEndReserve = if (showMinimap) {
            if (arenaMaxWidth < 460.dp) 92.dp else 132.dp
        } else {
            60.dp
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp, start = 10.dp, end = topEndReserve),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (boss != null && statusState == ZombieGameStatus.RUNNING) {
                ZombieBossHealthBar(boss = boss, palette = palette, modifier = Modifier.fillMaxWidth())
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
                val hint = if (hasTerminal) "НЕТ ЗАПАСА · [1] HVM-001 или ТЕРМИНАЛ" else "НЕТ ЗАПАСА · [1] HVM-001"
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

        if (statusState == ZombieGameStatus.RUNNING) {
            Column(
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (showMinimap) {
                    val mapW = if (arenaMaxWidth < 460.dp) 76.dp else 116.dp
                    val mapH = if (arenaMaxWidth < 460.dp) 52.dp else 78.dp
                    Box(
                        modifier = Modifier
                            .size(width = mapW, height = mapH)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, palette.accent.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                            .clickable { onToggleMinimap() }
                    ) {
                        ZombieMinimapCanvas(
                            engine = engine,
                            frameTickProvider = frameTickProvider,
                            palette = palette,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = palette.screenBg.copy(alpha = 0.78f),
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f)),
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onToggleMinimap() }
                    ) {
                        Text(
                            text = if (autoHideMinimap) "РАДАР" else "КАРТА",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.accent,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                        )
                    }
                }

                if (engine.overdriveTimer > 0f) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(Color(0xCC291F00))
                            .border(1.dp, Color(0xFFFFEA00), RoundedCornerShape(7.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text("2× ${engine.overdriveTimer.toInt() + 1}с", fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFFFEA00))
                    }
                }
            }
        }

        // Контекстная кнопка взаимодействия поверх нижнего края арены (не сдвигает HUD и стики!)
        if (interactTarget != null && statusState == ZombieGameStatus.RUNNING && !showCoopLocalMenu && pendingExitKind == null) {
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
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xE00A0F18),
                border = BorderStroke(1.5.dp, spec.accent),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp, start = 12.dp, end = 12.dp)
                    .testTag("zombie-interact-prompt")
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(enabled = spec.clickable, onClick = onTriggerInteract)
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
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("КООПЕРАТИВ", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color(0xFF38BDF8))
                        Button(
                            onClick = onDismissCoopLocalMenu,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Продолжить", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(onClick = onLeaveCoopMatch, shape = RoundedCornerShape(10.dp)) {
                            Text("Выйти")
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
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(22.dp)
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
                                OutlinedButton(onClick = onConfirmPendingExit, shape = RoundedCornerShape(10.dp)) {
                                    Text("Выйти", fontWeight = FontWeight.Bold)
                                }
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
                                OutlinedButton(onClick = onRequestBackToHub, shape = RoundedCornerShape(10.dp)) {
                                    Text("В лобби", fontWeight = FontWeight.Bold)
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
