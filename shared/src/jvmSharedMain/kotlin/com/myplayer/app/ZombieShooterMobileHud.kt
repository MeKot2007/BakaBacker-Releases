package com.myplayer.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

// ==================== Фирменная палитра мобильного тактического HUD Baka Backer ====================

private val MobileCrimson = Color(0xFFFF2442)
private val MobileCrimsonSoft = Color(0xFFDC2626)
private val MobileGlassDark = Color(0xBD080B12)
private val MobileGlassRim = Color(0x30FFFFFF)

/**
 * Полноэкранный горизонтальный HUD зомби-шутера для Android (стиль SAS 4 / Baka Backer):
 * - Сверху слева: круглый радар с внешними дугами HP и щита + таймер забега под ним (+ отряд в коопе)
 * - Сверху по центру: волна, остаток врагов и полоса босса (центр арены полностью свободен)
 * - Сверху справа: счёт, валюта и кнопка паузы ≥ 48 dp
 * - Снизу слева: крупный полупрозрачный красный стик движения + дуга кнопок рывка и классового навыка Q
 * - Снизу справа: крупный стик 360°-прицела/стрельбы + дуга кнопок гранаты (с прицельным броском), действия/авто и перезарядки
 * - Снизу по центру: силуэт оружия, патроны/перезарядка, стрелки смены `<` / `>` (≥ 48 dp) и 3 точки слотов
 *
 * Все элементы управления отслеживают собственный PointerId независимо — одновременные
 * движение + огонь + 3-я кнопка (и прицельный бросок гранаты) работают без перехвата и залипания.
 */
@Composable
internal fun ZombieMobileLandscapeHud(
    engine: ZombieShooterEngine,
    hp: Int,
    maxHp: Int,
    shield: Int,
    maxShield: Int,
    wave: Int,
    remainingZombies: Int,
    elapsedSeconds: Int,
    score: Int,
    creditsEarned: Int,
    activeSlot: Int,
    reloadProgress: Float,
    dashReadyFrac: Float,
    skillQReadyFrac: Float,
    skillEReadyFrac: Float,
    skillQCdSec: Int,
    skillECdSec: Int,
    skillEActiveSec: Int = 0,
    autoAimEnabled: Boolean,
    minimapExpanded: Boolean = true,
    controlsActive: Boolean,
    bossHud: ZombieBossHudSnapshot?,
    squadMates: List<ZombieSquadMateHudState>,
    bannerText: String?,
    coopStatusBanner: String?,
    interactTarget: ZombieShooterEngine.InteractionTarget?,
    hudAlpha: Float,
    weaponHudNonce: Int,
    frameTickProvider: () -> Int,
    palette: ZombieArenaPalette,
    onMoveStick: (x: Float, y: Float, active: Boolean) -> Unit,
    onAimStick: (x: Float, y: Float, mag: Float, active: Boolean) -> Unit,
    onCycleWeapon: (delta: Int) -> Unit,
    onSelectSlot: (slot: Int) -> Unit,
    onTriggerReload: () -> Unit,
    onTriggerDash: () -> Unit,
    onTriggerSkillQ: () -> Unit,
    onTriggerSkillEQuick: () -> Unit,
    onTriggerSkillEAimed: (worldX: Float, worldY: Float) -> Unit,
    onThrowPreviewChange: (active: Boolean, worldX: Float, worldY: Float) -> Unit,
    onTriggerInteract: () -> Unit,
    onToggleAutoAim: () -> Unit,
    onToggleMinimap: () -> Unit = {},
    onTogglePauseOrMenu: () -> Unit
) {
    @Suppress("UNUSED_EXPRESSION")
    weaponHudNonce

    if (hudAlpha <= 0.02f) return
    val lp = engine.localPlayer
    val cls = lp.loadout.selectedClass
    val dashSeconds = ceil(lp.dashCooldownTimer).toInt().coerceAtLeast(0)
    val canReload = controlsActive && lp.canReload()
    val reloadFrac = if (lp.reloadTimer > 0f) reloadProgress else if (canReload) 1f else 0f
    val qActive = lp.skillQActiveTimer > 0f

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .displayCutoutPadding()
            .graphicsLayer { alpha = hudAlpha }
            .testTag("zombie-mobile-hud-root")
    ) {
        val compactH = maxHeight < 395.dp
        val widePhone = maxWidth >= 700.dp
        val stickSize = when {
            widePhone && !compactH -> 132.dp
            widePhone -> 124.dp
            else -> 118.dp
        }
        val arcBtnSize = if (compactH) 50.dp else 54.dp
        val clusterSize = stickSize + arcBtnSize + 22.dp
        val radarSize = if (compactH) 84.dp else 98.dp

        // ==================== 1. СВЕРХУ СЛЕВА: Единый круглый радар с дугами HP/щита + таймер ====================
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 10.dp, top = 6.dp)
                .testTag("zombie-mobile-top-left"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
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
                radarSize = radarSize,
                frameTickProvider = frameTickProvider,
                hpTag = "zombie-mobile-hp",
                shieldTag = "zombie-mobile-shield",
                radarTag = "zombie-mobile-radar",
                classTag = "zombie-mobile-class",
                timerTag = "zombie-mobile-timer",
                onTapToggleMinimap = if (controlsActive) onToggleMinimap else null
            )

            if (squadMates.isNotEmpty()) {
                Box(modifier = Modifier.widthIn(max = 200.dp).padding(top = 1.dp)) {
                    ZombieCoopSquadStrip(
                        mates = squadMates,
                        palette = palette,
                        compact = true
                    )
                }
            }
        }

        // ==================== 2. СВЕРХУ ПО ЦЕНТРУ: Волна, босс и уведомления ====================
        val topReserve = radarSize + 44.dp
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 6.dp, start = topReserve, end = topReserve)
                .testTag("zombie-mobile-top-center"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MobileGlassDark)
                    .border(1.dp, MobileCrimson.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = "ВОЛНА $wave",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.8.sp,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false
                )
                if (remainingZombies > 0) {
                    Text(
                        text = "×$remainingZombies",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFFFF8A8A),
                        maxLines = 1,
                        softWrap = false
                    )
                } else if (engine.waveBreakTimer > 0.1f) {
                    Text(
                        text = "ПЕРЕРЫВ ${ceil(engine.waveBreakTimer).toInt()}с",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFF38BDF8),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            if (bossHud != null && engine.status == ZombieGameStatus.RUNNING) {
                ZombieBossHealthBar(
                    boss = bossHud,
                    palette = palette,
                    modifier = Modifier.widthIn(min = 190.dp, max = 310.dp)
                )
            }

            bannerText?.let { banner ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color(0xD40A0D14))
                        .border(1.dp, palette.accent.copy(alpha = 0.75f), RoundedCornerShape(7.dp))
                        .padding(horizontal = 9.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = banner,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Black,
                        color = palette.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            coopStatusBanner?.let { cBanner ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color(0xCC1E293B))
                        .border(1.dp, Color(0xFF38BDF8), RoundedCornerShape(7.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(cBanner, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFF7DD3FC), maxLines = 1)
                }
            }

            if (engine.status == ZombieGameStatus.RUNNING && engine.isLowOrEmptyReserve()) {
                val hasTerm = engine.findNearestReadyAmmoTerminal(engine.playerX, engine.playerY) != null
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color(0xD8291700))
                        .border(1.dp, Color(0xFFFBBF24), RoundedCornerShape(7.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (hasTerm) "НЕТ ЗАПАСА · СМЕНИ СТВОЛ ИЛИ ТЕРМИНАЛ" else "НЕТ ЗАПАСА · СМЕНИ СТВОЛ",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFFFDE047),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // ==================== 3. СВЕРХУ СПРАВА: Счёт, валюта и кнопка паузы ≥ 48 dp ====================
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 10.dp, top = 6.dp)
                .testTag("zombie-mobile-top-right"),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MobileGlassDark)
                    .border(1.dp, MobileGlassRim, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EmojiEvents,
                        contentDescription = null,
                        tint = Color(0xFFFDE047),
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "$score",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Box(modifier = Modifier.width(1.dp).height(11.dp).background(Color.White.copy(alpha = 0.22f)))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(0xFF1D4ED8).copy(alpha = 0.45f))
                            .border(0.8.dp, Color(0xFF60A5FA), RoundedCornerShape(3.dp))
                            .padding(horizontal = 3.dp)
                    ) {
                        Text("$", fontSize = 9.5.sp, fontWeight = FontWeight.Black, color = Color(0xFF93C5FD))
                    }
                    Text(
                        text = "$creditsEarned",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFFFDE047),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Кнопка паузы / меню ≥ 48 dp (красно-белый фирменный стиль)
            MultitouchActionBox(
                enabled = true,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MobileGlassDark)
                    .border(1.3.dp, MobileCrimson.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
                    .testTag("zombie-mobile-pause"),
                onTrigger = onTogglePauseOrMenu
            ) {
                Canvas(modifier = Modifier.size(22.dp)) {
                    val w = size.width
                    val h = size.height
                    val barH = 3.dp.toPx()
                    val ys = listOf(h * 0.20f, h * 0.50f, h * 0.80f)
                    for (y in ys) {
                        drawLine(
                            color = MobileCrimson.copy(alpha = 0.45f),
                            start = Offset(1.dp.toPx(), y),
                            end = Offset(w - 1.dp.toPx(), y),
                            strokeWidth = barH + 2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = Color.White,
                            start = Offset(2.dp.toPx(), y),
                            end = Offset(w - 2.dp.toPx(), y),
                            strokeWidth = barH,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }

            if (engine.overdriveTimer > 0f) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color(0xD8291F00))
                        .border(1.dp, Color(0xFFFFEA00), RoundedCornerShape(7.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "2× ${ceil(engine.overdriveTimer).toInt()}с",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFFFFEA00)
                    )
                }
            }
        }

        // ==================== 4. СНИЗУ СЛЕВА: Стик движения + дуга (Действие/Авто, Навык Q) ====================
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 10.dp, bottom = 8.dp)
                .size(clusterSize)
                .testTag("zombie-mobile-left-cluster")
        ) {
            TacticalCrimsonJoystick(
                sizeDp = stickSize,
                isAimStick = false,
                enabled = controlsActive,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .testTag("zombie-mobile-move-stick")
            ) { x, y, _, active ->
                onMoveStick(x, y, active)
            }

            // Верх дуги: Контекстное действие (Поднять / Патроны / Турель) ИЛИ переключатель Автоогня ≥ 48 dp
            val actionSpec = interactTarget
            val actionRim = when (actionSpec) {
                is ZombieShooterEngine.InteractionTarget.Revive -> Color(0xFF2EE59D)
                is ZombieShooterEngine.InteractionTarget.AmmoTerminal -> Color(0xFF38BDF8)
                is ZombieShooterEngine.InteractionTarget.TurretPad ->
                    if (actionSpec.canAfford) Color(0xFF38BDF8) else Color(0xFFFBBF24)
                null -> if (autoAimEnabled) MobileCrimson else Color(0xFF64748B)
            }
            val actionBadge = when (actionSpec) {
                is ZombieShooterEngine.InteractionTarget.Revive -> "ПОДН"
                is ZombieShooterEngine.InteractionTarget.AmmoTerminal -> "АММО"
                is ZombieShooterEngine.InteractionTarget.TurretPad -> "$${actionSpec.pad.def.costCredits}"
                null -> if (autoAimEnabled) "АВТО" else "РУЧН"
            }
            val actionClickable = when (actionSpec) {
                is ZombieShooterEngine.InteractionTarget.TurretPad -> controlsActive && actionSpec.canAfford
                null -> controlsActive
                else -> controlsActive
            }
            TacticalArcButton(
                sizeDp = arcBtnSize,
                readyFrac = 1f,
                cdSec = 0,
                accent = actionRim,
                iconAccent = actionRim,
                activeGlow = actionSpec != null || autoAimEnabled,
                enabled = actionClickable,
                badgeText = actionBadge,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = stickSize * 0.56f, top = 12.dp)
                    .testTag("zombie-mobile-action"),
                onTrigger = {
                    if (actionSpec != null) onTriggerInteract() else onToggleAutoAim()
                }
            ) { tint ->
                when (actionSpec) {
                    is ZombieShooterEngine.InteractionTarget.Revive -> drawBakaReviveIcon(tint)
                    is ZombieShooterEngine.InteractionTarget.AmmoTerminal -> drawBakaAmmoIcon(tint)
                    is ZombieShooterEngine.InteractionTarget.TurretPad -> drawBakaTurretIcon(tint)
                    null -> drawBakaAutoAimIcon(tint, autoAimEnabled)
                }
            }

            // Правая сторона дуги: Классовый навык Q ≥ 48 dp
            TacticalArcButton(
                sizeDp = arcBtnSize,
                readyFrac = skillQReadyFrac,
                cdSec = skillQCdSec,
                accent = if (qActive) cls.accentColor else MobileCrimson,
                iconAccent = cls.accentColor,
                activeGlow = qActive,
                enabled = controlsActive && skillQReadyFrac >= 0.99f,
                badgeText = if (qActive) "${ceil(lp.skillQActiveTimer).toInt()}с" else null,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 10.dp, bottom = stickSize * 0.24f)
                    .testTag("zombie-mobile-skill-q"),
                onTrigger = onTriggerSkillQ
            ) { iconTint ->
                drawBakaClassQIcon(cls, iconTint)
            }
        }

        // ==================== 5. СНИЗУ СПРАВА: Стик 360°-огня + дуга (Граната E, Действие/Авто, Перезарядка) ====================
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 10.dp, bottom = 8.dp)
                .size(clusterSize)
                .testTag("zombie-mobile-right-cluster")
        ) {
            TacticalCrimsonJoystick(
                sizeDp = stickSize,
                isAimStick = true,
                enabled = controlsActive,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .testTag("zombie-mobile-aim-stick")
            ) { x, y, mag, active ->
                onAimStick(x, y, mag, active)
            }

            // Нижняя левая точка дуги: тактический навык E (Штурмовик — мгновенные ББ-пули 5с, Медик — прицельная крио-бомба, Танк — автотурель) ≥ 48 dp
            val isAimableSkillE = cls == ZombieClass.MEDIC
            if (cls == ZombieClass.ASSAULT) {
                val apActive = skillEActiveSec > 0
                val apFrac = if (apActive) {
                    (lp.apAmmoTimer / ZombieClass.ASSAULT.tacticalSkillDuration.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
                } else {
                    skillEReadyFrac
                }
                TacticalArcButton(
                    sizeDp = arcBtnSize,
                    readyFrac = apFrac,
                    cdSec = if (apActive) 0 else skillECdSec,
                    accent = if (apActive) Color(0xFFFFD84D) else MobileCrimson,
                    iconAccent = if (apActive) Color(0xFFFFF3B0) else Color(0xFFFFD84D),
                    activeGlow = apActive,
                    enabled = controlsActive && !apActive && skillEReadyFrac >= 0.99f,
                    badgeText = if (apActive) "ББ ${skillEActiveSec}с" else null,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 12.dp, bottom = stickSize * 0.22f)
                        .testTag("zombie-mobile-skill-e"),
                    onTrigger = onTriggerSkillEQuick
                ) { tint ->
                    drawBakaClassEIcon(cls, tint)
                }
            } else {
                val eAccent = when (cls) {
                    ZombieClass.MEDIC -> Color(0xFF38BDF8)
                    ZombieClass.HEAVY -> Color(0xFFFACC15)
                    ZombieClass.ASSAULT -> Color(0xFFFFD84D)
                }
                TacticalAimableGrenadeButton(
                    sizeDp = arcBtnSize,
                    readyFrac = skillEReadyFrac,
                    cdSec = skillECdSec,
                    rimColor = MobileCrimson,
                    iconAccent = eAccent,
                    aimable = isAimableSkillE,
                    enabled = controlsActive && skillEReadyFrac >= 0.99f,
                    playerPosProvider = { engine.playerX to engine.playerY },
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 12.dp, bottom = stickSize * 0.22f)
                        .testTag("zombie-mobile-skill-e"),
                    onPreviewChange = onThrowPreviewChange,
                    onQuickTrigger = onTriggerSkillEQuick,
                    onAimedTrigger = onTriggerSkillEAimed,
                    drawIcon = { tint -> drawBakaClassEIcon(cls, tint) }
                )
            }

            // Средняя точка дуги: Рывок (Dash) под правую руку ≥ 48 dp
            TacticalArcButton(
                sizeDp = arcBtnSize,
                readyFrac = dashReadyFrac,
                cdSec = dashSeconds,
                accent = MobileCrimson,
                activeGlow = lp.dashTimer > 0f,
                enabled = controlsActive && dashReadyFrac >= 0.99f,
                badgeText = null,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = stickSize * 0.32f, top = 16.dp)
                    .testTag("zombie-mobile-dash"),
                onTrigger = onTriggerDash
            ) { iconTint ->
                drawBakaDashIcon(iconTint)
            }

            // Верх дуги: Перезарядка ≥ 48 dp
            val isReloadingNow = lp.reloadTimer > 0f
            TacticalArcButton(
                sizeDp = arcBtnSize,
                readyFrac = reloadFrac,
                cdSec = 0,
                accent = if (isReloadingNow) Color(0xFFFACC15) else MobileCrimson,
                iconAccent = if (isReloadingNow) Color(0xFFFACC15) else Color.White,
                activeGlow = isReloadingNow,
                enabled = canReload,
                badgeText = if (isReloadingNow) "${(reloadProgress * 100f).toInt()}%" else null,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = stickSize * 0.16f, top = 8.dp)
                    .testTag("zombie-mobile-reload"),
                onTrigger = onTriggerReload
            ) { tint ->
                drawBakaReloadIcon(tint)
            }
        }

        // ==================== 6. СНИЗУ ПО ЦЕНТРУ: Оружие / Кулаки, патроны, стрелки `<` / `>` и 3 точки слотов ====================
        val curWeapon = lp.weaponAt(activeSlot)
        val curTier = curWeapon?.let { lp.loadout.weaponTiers[it] } ?: ZombieItemTier.STANDARD
        val curAccent = curWeapon?.tracerColor ?: cls.accentColor
        val curMag = lp.magAmmo.getOrElse(activeSlot) { 0 }
        val curRes = lp.reserveAmmo.getOrElse(activeSlot) { 0 }
        val isReloadingCur = curWeapon != null && lp.reloadTimer > 0f && lp.reloadingSlot == activeSlot
        val ammoText = when {
            curWeapon == null -> "КУЛАКИ"
            curRes < 0 -> "$curMag/∞"
            else -> "$curMag/$curRes"
        }
        val canSwitchWeapon = (0..2).count { slot ->
            val w = lp.weaponAt(slot)
            w != null && (lp.magAmmo.getOrElse(slot) { 0 } > 0 || lp.reserveAmmo.getOrElse(slot) { 0 } != 0)
        } > 1

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 6.dp)
                .width(if (widePhone) 232.dp else 212.dp)
                .testTag("zombie-mobile-weapon-bar"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // Плашка патронов / шкала перезарядки / режима кулаков над силуэтом
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(17.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xD80A0D14))
                    .border(
                        1.dp,
                        if (isReloadingCur) Color(0xFFFACC15) else curAccent.copy(alpha = 0.72f),
                        RoundedCornerShape(4.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isReloadingCur) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxWidth(reloadProgress.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(Color(0xFFFACC15).copy(alpha = 0.35f))
                    )
                    Text(
                        text = "ЗАРЯДКА",
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFFFDE047),
                        maxLines = 1,
                        softWrap = false
                    )
                } else {
                    Text(
                        text = ammoText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = when {
                            curWeapon == null -> cls.accentColor
                            curMag == 0 -> MobileCrimson
                            else -> Color.White
                        },
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Средний ряд: `<` (48 dp) | Силуэт оружия или кулаков | `>` (48 dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MultitouchActionBox(
                    enabled = controlsActive && canSwitchWeapon,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("zombie-mobile-weapon-prev"),
                    onTrigger = { onCycleWeapon(-1) }
                ) {
                    Canvas(modifier = Modifier.size(22.dp)) {
                        drawWeaponChevron(left = true, active = controlsActive && canSwitchWeapon)
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x9A070A10))
                        .border(1.dp, curAccent.copy(alpha = 0.38f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ZombieWeaponSideArt(
                        weapon = curWeapon,
                        tier = curTier,
                        showBackdropGlow = false,
                        modifier = Modifier.fillMaxWidth().height(26.dp)
                    )
                    Text(
                        text = curWeapon?.shortTitle ?: "Ближний бой",
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                MultitouchActionBox(
                    enabled = controlsActive && canSwitchWeapon,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("zombie-mobile-weapon-next"),
                    onTrigger = { onCycleWeapon(1) }
                ) {
                    Canvas(modifier = Modifier.size(22.dp)) {
                        drawWeaponChevron(left = false, active = controlsActive && canSwitchWeapon)
                    }
                }
            }

            // Нижний ряд: 3 точки слотов (активный слот светится)
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.testTag("zombie-mobile-slot-dots")
            ) {
                val hasAnyWeapon = lp.hasAnyEquippedWeapon()
                for (slot in 0..2) {
                    val w = lp.weaponAt(slot)
                    val configured = w != null
                    val available = configured && (lp.magAmmo.getOrElse(slot) { 0 } > 0 || lp.reserveAmmo.getOrElse(slot) { 0 } != 0)
                    val selected = if (hasAnyWeapon) activeSlot == slot else slot == 0
                    val dotAccent = w?.tracerColor ?: cls.accentColor
                    MultitouchActionBox(
                        enabled = controlsActive && available && !selected,
                        modifier = Modifier.size(width = 22.dp, height = 14.dp),
                        onTrigger = { onSelectSlot(slot) }
                    ) {
                        Canvas(modifier = Modifier.size(10.dp)) {
                            val r = size.minDimension * 0.44f
                            if (selected) {
                                drawCircle(dotAccent.copy(alpha = 0.40f), r * 1.35f, center)
                                drawCircle(Color.White, r, center)
                            } else if (available) {
                                drawCircle(Color(0x990A0D14), r, center)
                                drawCircle(Color.White.copy(alpha = 0.62f), r, center, style = Stroke(1.4.dp.toPx()))
                            } else {
                                drawCircle(Color.White.copy(alpha = 0.22f), r * 0.78f, center, style = Stroke(1.1.dp.toPx()))
                            }
                        }
                    }
                }
            }
        }
    }
}

// ==================== Независимые мультитач-примитивы (строгий трекинг PointerId) ====================

/**
 * Крупный полупрозрачный стик с красным тактическим свечением (в стиле референса).
 * Отслеживает строго свой PointerId — не крадёт палец у второго стика и третьей кнопки,
 * мгновенно сбрасывается при паузе, сворачивании или размонтировании.
 */
@Composable
internal fun TacticalCrimsonJoystick(
    sizeDp: Dp,
    isAimStick: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onMove: (x: Float, y: Float, mag: Float, active: Boolean) -> Unit
) {
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var isActive by remember { mutableStateOf(false) }
    val latestOnMove by rememberUpdatedState(onMove)

    LaunchedEffect(enabled) {
        if (!enabled) {
            knobOffset = Offset.Zero
            isActive = false
            latestOnMove(0f, 0f, 0f, false)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            knobOffset = Offset.Zero
            isActive = false
            latestOnMove(0f, 0f, 0f, false)
        }
    }

    Box(
        modifier = modifier
            .size(sizeDp)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitPointerEventScope {
                    var activeId: PointerId? = null
                    val centerX = size.width * 0.5f
                    val centerY = size.height * 0.5f
                    val maxRadius = (size.width * 0.34f).coerceAtLeast(12f)

                    fun emitFor(pos: Offset) {
                        val dx = pos.x - centerX
                        val dy = pos.y - centerY
                        val dist = hypot(dx, dy)
                        val clamped = min(dist, maxRadius)
                        val nx = if (dist > 0.001f) dx / dist else 0f
                        val ny = if (dist > 0.001f) dy / dist else 0f
                        val mag = (clamped / maxRadius).coerceIn(0f, 1f)
                        knobOffset = Offset(nx * clamped, ny * clamped)
                        latestOnMove(nx * mag, ny * mag, mag, true)
                    }

                    fun releaseStick() {
                        activeId = null
                        isActive = false
                        knobOffset = Offset.Zero
                        latestOnMove(0f, 0f, 0f, false)
                    }

                    while (true) {
                        val event = awaitPointerEvent()
                        val curId = activeId
                        if (curId == null) {
                            val down = event.changes.firstOrNull { it.changedToDownIgnoreConsumed() && !it.isConsumed }
                                ?: event.changes.firstOrNull { it.changedToDownIgnoreConsumed() }
                            if (down != null) {
                                activeId = down.id
                                isActive = true
                                down.consume()
                                emitFor(down.position)
                            }
                        } else {
                            val tracked = event.changes.firstOrNull { it.id == curId }
                            if (tracked == null) continue
                            if (tracked.changedToUpIgnoreConsumed() || !tracked.pressed) {
                                tracked.consume()
                                releaseStick()
                            } else {
                                tracked.consume()
                                emitFor(tracked.position)
                            }
                        }
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width * 0.5f, size.height * 0.5f)
            val r = size.minDimension * 0.47f

            // Полупрозрачная база с лёгким красным внутренним ореолом
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0x52080A10),
                        if (isActive) MobileCrimson.copy(alpha = 0.24f) else MobileCrimson.copy(alpha = 0.13f),
                        Color(0x7806080D)
                    ),
                    center = c,
                    radius = r
                ),
                radius = r,
                center = c
            )

            // Мягкое красное свечение внешнего контура
            drawCircle(
                color = MobileCrimson.copy(alpha = if (isActive) 0.42f else 0.24f),
                radius = r,
                center = c,
                style = Stroke(width = 5.5.dp.toPx())
            )
            // Чёткая красная окантовка + внутреннее тактическое кольцо
            drawCircle(
                color = if (isActive) Color(0xFFFF4D66) else MobileCrimson.copy(alpha = 0.85f),
                radius = r,
                center = c,
                style = Stroke(width = 1.7.dp.toPx())
            )
            drawCircle(
                color = MobileCrimson.copy(alpha = if (isActive) 0.52f else 0.30f),
                radius = r * 0.78f,
                center = c,
                style = Stroke(width = 1.dp.toPx())
            )

            // Короткие риски по сторонам света
            val tickCol = MobileCrimson.copy(alpha = if (isActive) 0.85f else 0.50f)
            val tLen = 5.dp.toPx()
            val sw = 1.3.dp.toPx()
            drawLine(tickCol, Offset(c.x, c.y - r + 2f), Offset(c.x, c.y - r + 2f + tLen), sw)
            drawLine(tickCol, Offset(c.x, c.y + r - 2f - tLen), Offset(c.x, c.y + r - 2f), sw)
            drawLine(tickCol, Offset(c.x - r + 2f, c.y), Offset(c.x - r + 2f + tLen, c.y), sw)
            drawLine(tickCol, Offset(c.x + r - 2f - tLen, c.y), Offset(c.x + r - 2f, c.y), sw)

            // Металлический тактический колпачок стика
            val knobC = c + knobOffset
            val knobR = size.minDimension * 0.20f
            drawCircle(
                color = MobileCrimson.copy(alpha = if (isActive) 0.45f else 0.20f),
                radius = knobR * 1.24f,
                center = knobC
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF475569), Color(0xFF1A202C), Color(0xFF0B0E14)),
                    center = knobC - Offset(knobR * 0.22f, knobR * 0.22f),
                    radius = knobR * 1.25f
                ),
                radius = knobR,
                center = knobC
            )
            drawCircle(
                color = if (isActive) Color(0xFFFF6B81) else Color.White.copy(alpha = 0.42f),
                radius = knobR,
                center = knobC,
                style = Stroke(width = 1.4.dp.toPx())
            )

            // Глиф внутри колпачка: крестовина движения (левый) или 360°-прицел (правый)
            val glyphCol = if (isActive) Color.White else Color.White.copy(alpha = 0.72f)
            if (isAimStick) {
                val cr = knobR * 0.56f
                drawCircle(glyphCol, cr * 0.62f, knobC, style = Stroke(1.3.dp.toPx()))
                drawLine(glyphCol, Offset(knobC.x - cr, knobC.y), Offset(knobC.x - cr * 0.28f, knobC.y), 1.4.dp.toPx(), StrokeCap.Round)
                drawLine(glyphCol, Offset(knobC.x + cr * 0.28f, knobC.y), Offset(knobC.x + cr, knobC.y), 1.4.dp.toPx(), StrokeCap.Round)
                drawLine(glyphCol, Offset(knobC.x, knobC.y - cr), Offset(knobC.x, knobC.y - cr * 0.28f), 1.4.dp.toPx(), StrokeCap.Round)
                drawLine(glyphCol, Offset(knobC.x, knobC.y + cr * 0.28f), Offset(knobC.x, knobC.y + cr), 1.4.dp.toPx(), StrokeCap.Round)
                drawCircle(MobileCrimson, 1.8.dp.toPx(), knobC)
            } else {
                val ar = knobR * 0.52f
                drawLine(glyphCol, Offset(knobC.x - ar, knobC.y), Offset(knobC.x + ar, knobC.y), 1.5.dp.toPx(), StrokeCap.Round)
                drawLine(glyphCol, Offset(knobC.x, knobC.y - ar), Offset(knobC.x, knobC.y + ar), 1.5.dp.toPx(), StrokeCap.Round)
                drawCircle(Color(0xFF0F141E), knobR * 0.16f, knobC)
            }
        }
    }
}

/**
 * Контейнер мгновенного нажатия с изолированным PointerId — срабатывает
 * одновременно с двумя удерживаемыми стиками без конфликта жестов.
 */
@Composable
internal fun MultitouchActionBox(
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onTrigger: () -> Unit,
    content: @Composable () -> Unit
) {
    val latestTrigger by rememberUpdatedState(onTrigger)
    var pressed by remember { mutableStateOf(false) }

    LaunchedEffect(enabled) {
        if (!enabled) pressed = false
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                val sc = if (pressed) 0.92f else 1f
                scaleX = sc
                scaleY = sc
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitPointerEventScope {
                    var activeId: PointerId? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        val curId = activeId
                        if (curId == null) {
                            val down = event.changes.firstOrNull { it.changedToDownIgnoreConsumed() }
                            if (down != null) {
                                activeId = down.id
                                pressed = true
                                down.consume()
                                latestTrigger()
                            }
                        } else {
                            val tracked = event.changes.firstOrNull { it.id == curId }
                            if (tracked == null) continue
                            if (tracked.changedToUpIgnoreConsumed() || !tracked.pressed) {
                                tracked.consume()
                                activeId = null
                                pressed = false
                            } else {
                                tracked.consume()
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/** Круглая тактическая кнопка дуги (≥ 48 dp) с красной окантовкой, дугой отката и бейджем. */
@Composable
private fun TacticalArcButton(
    sizeDp: Dp,
    readyFrac: Float,
    cdSec: Int,
    accent: Color,
    iconAccent: Color = Color.White,
    activeGlow: Boolean,
    enabled: Boolean,
    badgeText: String?,
    modifier: Modifier = Modifier,
    onTrigger: () -> Unit,
    drawIcon: DrawScope.(Color) -> Unit
) {
    val ready = readyFrac >= 0.99f && enabled
    MultitouchActionBox(
        enabled = ready,
        modifier = modifier.size(sizeDp),
        onTrigger = onTrigger
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val c = Offset(size.width * 0.5f, size.height * 0.5f)
                val r = size.minDimension * 0.46f
                drawCircle(
                    color = if (activeGlow) accent.copy(alpha = 0.24f) else Color(0xBC080B12),
                    radius = r,
                    center = c
                )
                drawCircle(
                    color = accent.copy(alpha = if (ready || activeGlow) 0.30f else 0.12f),
                    radius = r,
                    center = c,
                    style = Stroke(width = 4.dp.toPx())
                )
                // Фоновая дорожка отката
                val strokePx = 2.dp.toPx()
                val arcSize = Size(r * 2f, r * 2f)
                val arcTopLeft = Offset(c.x - r, c.y - r)
                drawArc(
                    color = accent.copy(alpha = 0.24f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(strokePx)
                )
                drawArc(
                    color = if (ready || activeGlow) accent else accent.copy(alpha = 0.72f),
                    startAngle = -90f,
                    sweepAngle = 360f * readyFrac.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(strokePx, cap = StrokeCap.Round)
                )
                val iconTint = if (ready || activeGlow) iconAccent else Color.White.copy(alpha = 0.35f)
                drawIcon(iconTint)
            }

            if (cdSec > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xD806080E))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "${cdSec}с",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            } else if (!badgeText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xE0070A10))
                        .border(0.8.dp, accent.copy(alpha = 0.75f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 4.dp)
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = accent,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * Кнопка гранаты / крио-бомбы (E) с двойным режимом и независимым PointerId:
 * - Быстрый тап: мгновенный бросок по направлению взгляда/прицела.
 * - Удержание + свайп: прицельный бросок по физике с живой траекторией и зоной взрыва на арене;
 *   возврат пальца в центр кнопки отменяет бросок.
 */
@Composable
private fun TacticalAimableGrenadeButton(
    sizeDp: Dp,
    readyFrac: Float,
    cdSec: Int,
    rimColor: Color,
    iconAccent: Color,
    aimable: Boolean,
    enabled: Boolean,
    playerPosProvider: () -> Pair<Float, Float>,
    modifier: Modifier = Modifier,
    onPreviewChange: (active: Boolean, worldX: Float, worldY: Float) -> Unit,
    onQuickTrigger: () -> Unit,
    onAimedTrigger: (worldX: Float, worldY: Float) -> Unit,
    drawIcon: DrawScope.(Color) -> Unit
) {
    val latestPlayerPos by rememberUpdatedState(playerPosProvider)
    val latestPreview by rememberUpdatedState(onPreviewChange)
    val latestQuick by rememberUpdatedState(onQuickTrigger)
    val latestAimed by rememberUpdatedState(onAimedTrigger)

    var aiming by remember { mutableStateOf(false) }
    var cancelZone by remember { mutableStateOf(false) }

    LaunchedEffect(enabled) {
        if (!enabled) {
            aiming = false
            cancelZone = false
            latestPreview(false, 0f, 0f)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            aiming = false
            cancelZone = false
            latestPreview(false, 0f, 0f)
        }
    }

    val ready = readyFrac >= 0.99f && enabled
    Box(
        modifier = modifier
            .size(sizeDp)
            .pointerInput(ready, aimable) {
                if (!ready) return@pointerInput
                awaitPointerEventScope {
                    var activeId: PointerId? = null
                    var downPos = Offset.Zero
                    var startedAimDrag = false
                    var lastWorldX = 0f
                    var lastWorldY = 0f
                    val dragStartPx = 12.dp.toPx()
                    val dragMaxPx = 76.dp.toPx()

                    fun computeWorldTarget(drag: Offset): Pair<Float, Float> {
                        val (px, py) = latestPlayerPos()
                        val dPx = hypot(drag.x, drag.y)
                        val frac = ((dPx - dragStartPx) / (dragMaxPx - dragStartPx)).coerceIn(0f, 1f)
                        val worldDist = 70f + frac * 210f // 70..280 игровых единиц
                        val ang = atan2(drag.y, drag.x)
                        return (px + cos(ang) * worldDist) to (py + sin(ang) * worldDist)
                    }

                    fun resetAim() {
                        activeId = null
                        startedAimDrag = false
                        aiming = false
                        cancelZone = false
                        latestPreview(false, 0f, 0f)
                    }

                    while (true) {
                        val event = awaitPointerEvent()
                        val curId = activeId
                        if (curId == null) {
                            val down = event.changes.firstOrNull { it.changedToDownIgnoreConsumed() }
                            if (down != null) {
                                activeId = down.id
                                downPos = down.position
                                startedAimDrag = false
                                aiming = false
                                cancelZone = false
                                down.consume()
                                if (!aimable) {
                                    latestQuick()
                                }
                            }
                        } else {
                            val tracked = event.changes.firstOrNull { it.id == curId }
                            if (tracked == null) continue
                            if (tracked.changedToUpIgnoreConsumed() || !tracked.pressed) {
                                tracked.consume()
                                val wasAim = startedAimDrag
                                val wasCancel = cancelZone
                                val tx = lastWorldX
                                val ty = lastWorldY
                                resetAim()
                                if (aimable) {
                                    if (!wasAim) {
                                        latestQuick()
                                    } else if (!wasCancel) {
                                        latestAimed(tx, ty)
                                    }
                                }
                            } else {
                                tracked.consume()
                                if (aimable) {
                                    val drag = tracked.position - downPos
                                    val dPx = hypot(drag.x, drag.y)
                                    if (!startedAimDrag && dPx > dragStartPx) {
                                        startedAimDrag = true
                                        aiming = true
                                    }
                                    if (startedAimDrag) {
                                        if (dPx < dragStartPx * 0.75f) {
                                            cancelZone = true
                                            latestPreview(false, 0f, 0f)
                                        } else {
                                            cancelZone = false
                                            val (tx, ty) = computeWorldTarget(drag)
                                            lastWorldX = tx
                                            lastWorldY = ty
                                            latestPreview(true, tx, ty)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width * 0.5f, size.height * 0.5f)
            val r = size.minDimension * 0.46f
            val activeRim = when {
                cancelZone -> Color(0xFF94A3B8)
                aiming -> Color(0xFFFF8A3D)
                else -> rimColor
            }
            drawCircle(
                color = if (aiming) activeRim.copy(alpha = 0.28f) else Color(0xBC080B12),
                radius = r,
                center = c
            )
            drawCircle(
                color = activeRim.copy(alpha = if (ready) 0.34f else 0.12f),
                radius = r,
                center = c,
                style = Stroke(width = 4.dp.toPx())
            )
            val strokePx = 2.dp.toPx()
            val arcSize = Size(r * 2f, r * 2f)
            val arcTopLeft = Offset(c.x - r, c.y - r)
            drawArc(
                color = activeRim.copy(alpha = 0.24f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(strokePx)
            )
            drawArc(
                color = if (ready) activeRim else activeRim.copy(alpha = 0.72f),
                startAngle = -90f,
                sweepAngle = 360f * readyFrac.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(strokePx, cap = StrokeCap.Round)
            )
            val tint = if (ready) iconAccent else Color.White.copy(alpha = 0.35f)
            drawIcon(tint)
        }

        if (cdSec > 0) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xD806080E))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "${cdSec}с",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false
                )
            }
        } else if (aiming) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xE6080B12))
                    .border(0.8.dp, if (cancelZone) Color(0xFF94A3B8) else Color(0xFFFF8A3D), RoundedCornerShape(5.dp))
                    .padding(horizontal = 4.dp)
            ) {
                Text(
                    text = if (cancelZone) "ОТМ" else "БРОСОК",
                    fontSize = 7.sp,
                    fontWeight = FontWeight.Black,
                    color = if (cancelZone) Color(0xFFCBD5E1) else Color(0xFFFFA966),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

// ==================== Фирменные векторные иконки Baka Backer (Canvas) ====================

private fun DrawScope.drawWeaponChevron(left: Boolean, active: Boolean) {
    val w = size.width
    val h = size.height
    val path = Path().apply {
        if (left) {
            moveTo(w * 0.68f, h * 0.14f)
            lineTo(w * 0.26f, h * 0.50f)
            lineTo(w * 0.68f, h * 0.86f)
        } else {
            moveTo(w * 0.32f, h * 0.14f)
            lineTo(w * 0.74f, h * 0.50f)
            lineTo(w * 0.32f, h * 0.86f)
        }
    }
    if (active) {
        drawPath(
            path = path,
            color = MobileCrimson.copy(alpha = 0.45f),
            style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
    drawPath(
        path = path,
        color = if (active) Color.White else Color.White.copy(alpha = 0.25f),
        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

/** Иконка рывка: двойной стремительный шеврон со следом скорости. */
private fun DrawScope.drawBakaDashIcon(tint: Color) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val u = size.minDimension * 0.22f
    val p1 = Path().apply {
        moveTo(cx - u * 0.25f, cy - u * 0.85f)
        lineTo(cx + u * 0.65f, cy)
        lineTo(cx - u * 0.25f, cy + u * 0.85f)
    }
    val p2 = Path().apply {
        moveTo(cx - u * 0.92f, cy - u * 0.62f)
        lineTo(cx - u * 0.18f, cy)
        lineTo(cx - u * 0.92f, cy + u * 0.62f)
    }
    drawPath(p2, tint.copy(alpha = 0.55f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(p1, tint, style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawLine(tint.copy(alpha = 0.65f), Offset(cx - u * 1.15f, cy), Offset(cx - u * 0.52f, cy), 1.8.dp.toPx(), StrokeCap.Round)
}

/** Иконки классового навыка Q в стиле Baka Backer (ЭКГ адреналина / Био-крест / Бастион). */
private fun DrawScope.drawBakaClassQIcon(cls: ZombieClass, tint: Color) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val u = size.minDimension * 0.24f
    when (cls) {
        ZombieClass.ASSAULT -> {
            val ecg = Path().apply {
                moveTo(cx - u * 1.15f, cy + u * 0.08f)
                lineTo(cx - u * 0.58f, cy + u * 0.08f)
                lineTo(cx - u * 0.34f, cy - u * 0.88f)
                lineTo(cx + u * 0.02f, cy + u * 0.82f)
                lineTo(cx + u * 0.36f, cy - u * 0.36f)
                lineTo(cx + u * 0.58f, cy + u * 0.08f)
                lineTo(cx + u * 1.15f, cy + u * 0.08f)
            }
            drawPath(ecg, tint.copy(alpha = 0.35f), style = Stroke(4.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(ecg, Color.White, style = Stroke(2.1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        ZombieClass.MEDIC -> {
            val arm = u * 0.82f
            val thick = u * 0.44f
            drawRoundRect(tint, Offset(cx - arm, cy - thick * 0.5f), Size(arm * 2f, thick), CornerRadius(2.dp.toPx(), 2.dp.toPx()))
            drawRoundRect(tint, Offset(cx - thick * 0.5f, cy - arm), Size(thick, arm * 2f), CornerRadius(2.dp.toPx(), 2.dp.toPx()))
            drawCircle(tint.copy(alpha = 0.55f), u * 1.05f, Offset(cx, cy), style = Stroke(1.3.dp.toPx()))
        }
        ZombieClass.HEAVY -> {
            val shield = Path().apply {
                moveTo(cx, cy - u * 0.96f)
                lineTo(cx + u * 0.82f, cy - u * 0.55f)
                lineTo(cx + u * 0.68f, cy + u * 0.35f)
                lineTo(cx, cy + u * 0.98f)
                lineTo(cx - u * 0.68f, cy + u * 0.35f)
                lineTo(cx - u * 0.82f, cy - u * 0.55f)
                close()
            }
            drawPath(shield, tint.copy(alpha = 0.28f))
            drawPath(shield, tint, style = Stroke(2.2.dp.toPx(), join = StrokeJoin.Round))
            drawLine(Color.White.copy(alpha = 0.85f), Offset(cx, cy - u * 0.55f), Offset(cx, cy + u * 0.55f), 1.6.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** Иконки тактического навыка E (ББ-пули 5с / Крио-канистра / Автотурель). */
private fun DrawScope.drawBakaClassEIcon(cls: ZombieClass, tint: Color) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val u = size.minDimension * 0.22f
    when (cls) {
        ZombieClass.ASSAULT -> {
            // Пробиваемый бронещит + острая бронебойная пуля с прошивкой насквозь
            val shield = Path().apply {
                moveTo(cx + u * 0.08f, cy - u * 0.88f)
                lineTo(cx + u * 0.72f, cy - u * 0.52f)
                lineTo(cx + u * 0.58f, cy + u * 0.42f)
                lineTo(cx + u * 0.08f, cy + u * 0.90f)
                lineTo(cx - u * 0.34f, cy + u * 0.44f)
                lineTo(cx - u * 0.42f, cy - u * 0.52f)
                close()
            }
            drawPath(shield, Color.White.copy(alpha = 0.14f))
            drawPath(shield, Color.White.copy(alpha = 0.58f), style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
            // Острый бронебойный снаряд сквозь щит
            val bullet = Path().apply {
                moveTo(cx - u * 1.15f, cy - u * 0.24f)
                lineTo(cx + u * 0.42f, cy - u * 0.24f)
                lineTo(cx + u * 1.18f, cy)
                lineTo(cx + u * 0.42f, cy + u * 0.24f)
                lineTo(cx - u * 1.15f, cy + u * 0.24f)
                close()
            }
            drawPath(bullet, tint)
            drawLine(Color.White, Offset(cx - u * 0.88f, cy), Offset(cx + u * 0.92f, cy), 1.4.dp.toPx(), StrokeCap.Round)
            // Искры пробития на выходе щита
            drawLine(Color(0xFF67E8F9), Offset(cx + u * 0.45f, cy - u * 0.25f), Offset(cx + u * 0.85f, cy - u * 0.65f), 1.4.dp.toPx(), StrokeCap.Round)
            drawLine(Color(0xFF67E8F9), Offset(cx + u * 0.45f, cy + u * 0.25f), Offset(cx + u * 0.85f, cy + u * 0.65f), 1.4.dp.toPx(), StrokeCap.Round)
        }
        ZombieClass.MEDIC -> {
            // Крио-канистра со снежинкой
            drawRoundRect(
                color = tint.copy(alpha = 0.28f),
                topLeft = Offset(cx - u * 0.55f, cy - u * 0.78f),
                size = Size(u * 1.10f, u * 1.56f),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            )
            drawRoundRect(
                color = tint,
                topLeft = Offset(cx - u * 0.55f, cy - u * 0.78f),
                size = Size(u * 1.10f, u * 1.56f),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                style = Stroke(1.9.dp.toPx())
            )
            for (k in 0..2) {
                val a = k * (PI.toFloat() / 3f)
                val dx = cos(a) * u * 0.42f
                val dy = sin(a) * u * 0.42f
                drawLine(Color.White, Offset(cx - dx, cy - dy), Offset(cx + dx, cy + dy), 1.5.dp.toPx(), StrokeCap.Round)
            }
        }
        ZombieClass.HEAVY -> drawBakaTurretIcon(tint)
    }
}

/** Иконка перезарядки: двойная круговая стрелка (стиль референса). */
private fun DrawScope.drawBakaReloadIcon(tint: Color) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val r = size.minDimension * 0.22f
    val sw = 2.4.dp.toPx()
    val tl = Offset(cx - r, cy - r)
    val sz = Size(r * 2f, r * 2f)
    drawArc(tint, -145f, 125f, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
    drawArc(tint, 35f, 125f, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
    // Верхний наконечник
    val tip1 = Offset(cx + r * 0.94f, cy - r * 0.34f)
    drawLine(tint, tip1, tip1 + Offset(-5.dp.toPx(), -1.5.dp.toPx()), sw, StrokeCap.Round)
    drawLine(tint, tip1, tip1 + Offset(-1.dp.toPx(), -5.5.dp.toPx()), sw, StrokeCap.Round)
    // Нижний наконечник
    val tip2 = Offset(cx - r * 0.94f, cy + r * 0.34f)
    drawLine(tint, tip2, tip2 + Offset(5.dp.toPx(), 1.5.dp.toPx()), sw, StrokeCap.Round)
    drawLine(tint, tip2, tip2 + Offset(1.dp.toPx(), 5.5.dp.toPx()), sw, StrokeCap.Round)
}

/** Иконка турели (для Heavy E и площадки турели). */
private fun DrawScope.drawBakaTurretIcon(tint: Color) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val u = size.minDimension * 0.20f
    // Тренога
    drawLine(tint, Offset(cx, cy + u * 0.2f), Offset(cx - u * 0.72f, cy + u * 0.85f), 2.dp.toPx(), StrokeCap.Round)
    drawLine(tint, Offset(cx, cy + u * 0.2f), Offset(cx + u * 0.72f, cy + u * 0.85f), 2.dp.toPx(), StrokeCap.Round)
    // Башня + спаренный ствол
    drawRoundRect(tint, Offset(cx - u * 0.65f, cy - u * 0.45f), Size(u * 1.15f, u * 0.72f), CornerRadius(2.dp.toPx(), 2.dp.toPx()))
    drawLine(Color.White, Offset(cx + u * 0.40f, cy - u * 0.20f), Offset(cx + u * 1.18f, cy - u * 0.20f), 2.2.dp.toPx(), StrokeCap.Round)
    drawLine(Color.White, Offset(cx + u * 0.40f, cy + u * 0.06f), Offset(cx + u * 1.05f, cy + u * 0.06f), 1.8.dp.toPx(), StrokeCap.Round)
}

/** Иконка пополнения патронов (тройной магазин пуль). */
private fun DrawScope.drawBakaAmmoIcon(tint: Color) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val u = size.minDimension * 0.19f
    for (idx in -1..1) {
        val bx = cx + idx * u * 0.62f
        drawRoundRect(
            color = tint,
            topLeft = Offset(bx - u * 0.18f, cy - u * 0.35f),
            size = Size(u * 0.36f, u * 1.05f),
            cornerRadius = CornerRadius(1.2.dp.toPx(), 1.2.dp.toPx())
        )
        drawCircle(Color.White, u * 0.18f, Offset(bx, cy - u * 0.48f))
    }
}

/** Иконка поднятия союзника (медицинский крест с ореолом). */
private fun DrawScope.drawBakaReviveIcon(tint: Color) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val u = size.minDimension * 0.22f
    drawRoundRect(tint, Offset(cx - u * 0.82f, cy - u * 0.24f), Size(u * 1.64f, u * 0.48f), CornerRadius(2.dp.toPx(), 2.dp.toPx()))
    drawRoundRect(tint, Offset(cx - u * 0.24f, cy - u * 0.82f), Size(u * 0.48f, u * 1.64f), CornerRadius(2.dp.toPx(), 2.dp.toPx()))
}

/** Иконка автоогня (прицельная марка с центральной точкой захвата). */
private fun DrawScope.drawBakaAutoAimIcon(tint: Color, active: Boolean) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f - 2.dp.toPx()
    val r = size.minDimension * 0.17f
    val col = if (active) Color.White else tint
    drawCircle(col, r, Offset(cx, cy), style = Stroke(1.8.dp.toPx()))
    drawLine(col, Offset(cx - r * 1.45f, cy), Offset(cx - r * 0.55f, cy), 1.6.dp.toPx(), StrokeCap.Round)
    drawLine(col, Offset(cx + r * 0.55f, cy), Offset(cx + r * 1.45f, cy), 1.6.dp.toPx(), StrokeCap.Round)
    drawLine(col, Offset(cx, cy - r * 1.45f), Offset(cx, cy - r * 0.55f), 1.6.dp.toPx(), StrokeCap.Round)
    drawLine(col, Offset(cx, cy + r * 0.55f), Offset(cx, cy + r * 1.45f), 1.6.dp.toPx(), StrokeCap.Round)
    if (active) {
        drawCircle(MobileCrimson, 2.4.dp.toPx(), Offset(cx, cy))
    }
}
