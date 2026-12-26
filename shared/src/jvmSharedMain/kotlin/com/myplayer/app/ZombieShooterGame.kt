package com.myplayer.app

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.isActive
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

// ==================== Сессия движка, звука и тестов ====================

internal object ZombieSession {
    @Volatile var combatKeysActive = false
        private set

    fun captureCombatKeys(active: Boolean) { combatKeysActive = active }

    private var engine: ZombieShooterEngine? = null
    internal var audioSinkOverride: ZombieAudioSink? = null
    internal var coopSessionOverride: ZombieCoopSession? = null
    @Volatile internal var lastHandledDefeatRunId: Long = -1L

    fun getOrCreate(context: Context): ZombieShooterEngine {
        return engine ?: ZombieShooterEngine().also { created ->
            val profile = ZombieProfileStore.load(context)
            created.applyProfileStats(profile)
            engine = created
        }
    }

    fun reset() {
        engine = null
        lastHandledDefeatRunId = -1L
    }
}

// ==================== Главный экран «Зомби-шутер» (сигнатура для MainActivity и PlayerRootScreen) ====================

@Composable
fun ZombieShooterScreen(
    currentTrack: AudioTrack?,
    isPlaying: Boolean,
    appTheme: AppTheme,
    amoledBlack: Boolean,
    gameTheme: GameTheme,
    gameSecondaryTheme: AppTheme,
    onSelectGameTheme: (GameTheme) -> Unit,
    onSelectGameSecondaryTheme: (AppTheme) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onClose: () -> Unit
) {
    GameAutoPause {
        ZombieShooterScreenContent(
            currentTrack = currentTrack,
            isPlaying = isPlaying,
            appTheme = appTheme,
            amoledBlack = amoledBlack,
            gameTheme = gameTheme,
            gameSecondaryTheme = gameSecondaryTheme,
            onSelectGameTheme = onSelectGameTheme,
            onSelectGameSecondaryTheme = onSelectGameSecondaryTheme,
            onTogglePlayPause = onTogglePlayPause,
            onSkipNext = onSkipNext,
            onClose = onClose
        )
    }
}

@Composable
private fun ZombieShooterScreenContent(
    currentTrack: AudioTrack?,
    isPlaying: Boolean,
    appTheme: AppTheme,
    amoledBlack: Boolean,
    gameTheme: GameTheme,
    gameSecondaryTheme: AppTheme,
    onSelectGameTheme: (GameTheme) -> Unit,
    onSelectGameSecondaryTheme: (AppTheme) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val vividTheme = LocalIsVividTheme.current
    val adaptive = LocalAdaptiveLayout.current
    val handlesGameKeys = AppPlatform.current.handlesGameKeys
    val compactPhone = !adaptive.isTabletLayout && adaptive.widthDp < 420.dp

    val palette = remember(gameTheme, appTheme, amoledBlack, gameSecondaryTheme, vividTheme) {
        buildZombiePalette(gameTheme, appTheme, amoledBlack, gameSecondaryTheme, vividTheme)
    }

    val engine = remember { ZombieSession.getOrCreate(context) }
    var profile by remember {
        mutableStateOf(
            ZombieProfileStore.load(context).let { loaded ->
                if (loaded.playerName.isBlank()) {
                    loaded.copy(playerName = OnlineServerConfig.getPlayerName(context))
                } else loaded
            }
        )
    }

    val ownedAudioEngine = remember(context) {
        if (ZombieSession.audioSinkOverride == null) {
            PlatformZombieSoundEngine(context, initialEnabled = profile.audioEnabled)
        } else null
    }
    val audioSink: ZombieAudioSink = ZombieSession.audioSinkOverride ?: ownedAudioEngine!!

    LaunchedEffect(profile.audioEnabled, audioSink) {
        audioSink.enabled = profile.audioEnabled
    }

    DisposableEffect(ownedAudioEngine) {
        onDispose {
            ownedAudioEngine?.release()
        }
    }

    val ownedCoopSession = remember {
        if (ZombieSession.coopSessionOverride == null) ZombieCoopSession() else null
    }
    val coopSession = ZombieSession.coopSessionOverride ?: ownedCoopSession!!

    DisposableEffect(ownedCoopSession) {
        onDispose {
            ownedCoopSession?.disconnect()
        }
    }

    var activeTab by remember {
        mutableStateOf(
            if (engine.status == ZombieGameStatus.RUNNING) ZombieScreenTab.COMBAT else ZombieScreenTab.LOBBY
        )
    }

    var statusState by remember { mutableStateOf(engine.status) }
    var scoreState by remember { mutableIntStateOf(engine.score) }
    var waveState by remember { mutableIntStateOf(engine.wave) }
    var remainingZombiesState by remember { mutableIntStateOf(engine.zombies.size) }
    var hpState by remember { mutableIntStateOf(engine.playerHp) }
    var maxHpState by remember { mutableIntStateOf(engine.playerMaxHp) }
    var shieldState by remember { mutableIntStateOf(engine.playerShield) }
    var creditsEarnedState by remember { mutableIntStateOf(engine.localPlayer.creditsEarned) }
    var xpGainState by remember { mutableIntStateOf(engine.earnedRunXp()) }
    var activeSlotState by remember { mutableIntStateOf(engine.currentSlot) }
    var autoAimState by remember { mutableStateOf(profile.autoAimEnabled) }
    var reloadProgressState by remember { mutableFloatStateOf(0f) }
    var dashReadyFrac by remember { mutableFloatStateOf(1f) }
    var skillQReadyFrac by remember { mutableFloatStateOf(1f) }
    var skillEReadyFrac by remember { mutableFloatStateOf(1f) }
    var skillQCdSec by remember { mutableIntStateOf(0) }
    var skillECdSec by remember { mutableIntStateOf(0) }
    var bannerTextState by remember { mutableStateOf(engine.waveBannerText) }
    var interactTargetState by remember { mutableStateOf<ZombieShooterEngine.InteractionTarget?>(null) }
    var weaponHudNonce by remember { mutableIntStateOf(0) }
    var focusNonce by remember { mutableIntStateOf(0) }
    var activeBossState by remember { mutableStateOf(engine.activeBoss) }
    var activeBossHpTick by remember { mutableIntStateOf(0) }
    val frameTickState = remember { mutableIntStateOf(0) }

    var minimapExpanded by remember { mutableStateOf(true) }
    var showCoopLocalMenu by remember { mutableStateOf(false) }
    var pendingExitKind by remember { mutableStateOf<ZombieExitConfirmKind?>(null) }
    var coopDisconnectReason by remember { mutableStateOf<String?>(null) }
    var rewardsGrantedForRun by remember { mutableStateOf(false) }
    var matchDefeatHandledForRun by remember { mutableStateOf(false) }

    // Локальное состояние и таймер сцены гибели (отдельно от боевого цикла и наград)
    var deathFinalePlayer by remember { mutableStateOf<ZombieDeathFinalePlayer?>(null) }
    var finaleHudAlphaState by remember { mutableFloatStateOf(1f) }
    var spaceHeldInCombat by remember { mutableStateOf(false) }
    var awaitSpaceReleaseForFinaleSkip by remember { mutableStateOf(false) }

    // Итоги последнего завершённого матча для POST_MATCH
    var lastRunWave by remember { mutableIntStateOf(1) }
    var lastRunScore by remember { mutableIntStateOf(0) }
    var lastRunKills by remember { mutableIntStateOf(0) }
    var lastRunCrits by remember { mutableIntStateOf(0) }
    var lastRunXp by remember { mutableIntStateOf(0) }
    var lastRunCredits by remember { mutableIntStateOf(0) }
    var lastRunStrongboxes by remember { mutableIntStateOf(0) }
    var lastRunWasCoop by remember { mutableStateOf(false) }

    val moveKeys = remember { MoveKeys() }
    val mouseAim = remember { MouseAim() }
    var fullscreen by remember { mutableStateOf(false) }
    var pointerInArena by remember { mutableStateOf(false) }
    ZombieWindowEffect(fullscreen)

    fun resetControls() {
        moveKeys.clear()
        pointerInArena = false
        mouseAim.position = null
        mouseAim.firing = false
        spaceHeldInCombat = false
        engine.clearStickInputs()
    }

    fun toggleFullscreen() {
        resetControls()
        fullscreen = !fullscreen
        focusNonce++
    }

    fun clearDeathFinaleState() {
        deathFinalePlayer?.clearLocalParticles()
        deathFinalePlayer = null
        finaleHudAlphaState = 1f
        awaitSpaceReleaseForFinaleSkip = false
    }

    fun finishDeathFinaleToPostMatch() {
        deathFinalePlayer?.skip()
        clearDeathFinaleState()
        if (activeTab == ZombieScreenTab.COMBAT) {
            activeTab = ZombieScreenTab.POST_MATCH
        }
    }

    fun updatePointer() {
        val point = mouseAim.normalized ?: return
        engine.updateMouseAim(point.x, point.y, mouseAim.firing)
    }

    fun saveProfile(next: ZombiePlayerProfile) {
        profile = next
        ZombieProfileStore.save(context, next)
        engine.applyProfileStats(next)
    }

    fun syncInteraction() {
        interactTargetState = engine.findInteractionTarget()
    }

    fun hasRunProgress(): Boolean {
        val lp = engine.localPlayer
        return engine.score > 0 || lp.kills > 0 || lp.xpEarned > 0 || lp.creditsEarned > 0 || engine.wave > 1
    }

    fun syncHudFromEngine() {
        val lp = engine.localPlayer
        val cls = lp.loadout.selectedClass
        statusState = engine.status
        scoreState = engine.score
        waveState = engine.wave
        remainingZombiesState = engine.zombies.size
        hpState = lp.hp
        maxHpState = lp.maxHp
        shieldState = lp.shield
        creditsEarnedState = lp.creditsEarned
        xpGainState = engine.earnedRunXp()
        activeSlotState = lp.currentSlot
        bannerTextState = engine.waveBannerText
        reloadProgressState = engine.reloadProgress
        activeBossState = engine.activeBoss
        if (activeBossState != null) activeBossHpTick++

        val dashTotal = lp.computeDashCooldown().coerceAtLeast(0.1f)
        dashReadyFrac = (1f - lp.dashCooldownTimer / dashTotal).coerceIn(0f, 1f)

        val qTotal = (cls.activeSkillCd * lp.computeSkillCdMul()).coerceAtLeast(0.1f)
        val eTotal = (cls.tacticalSkillCd * lp.computeSkillCdMul()).coerceAtLeast(0.1f)
        skillQReadyFrac = (1f - lp.skillQCooldown / qTotal).coerceIn(0f, 1f)
        skillEReadyFrac = (1f - lp.skillECooldown / eTotal).coerceIn(0f, 1f)
        skillQCdSec = if (lp.skillQCooldown > 0.1f) lp.skillQCooldown.toInt() + 1 else 0
        skillECdSec = if (lp.skillECooldown > 0.1f) lp.skillECooldown.toInt() + 1 else 0

        syncInteraction()
        weaponHudNonce++
    }

    fun finalizeRunRewardsAndSave(wasCoop: Boolean) {
        if (rewardsGrantedForRun) return
        rewardsGrantedForRun = true

        val lp = engine.localPlayer
        val xpGain = engine.earnedRunXp(wasCoop)
        val credGain = if (xpGain > 0) lp.creditsEarned + engine.wave * 15 else 0
        val (rewarded, _) = profile.grantRewards(xpGain, credGain)
        val clampedScore = engine.score.coerceIn(0, ZOMBIE_MAX_LEADERBOARD_SCORE)
        val nextBestScore = max(rewarded.bestScore, clampedScore).coerceIn(0, ZOMBIE_MAX_LEADERBOARD_SCORE)
        val nextBestWave = max(rewarded.bestWave, engine.wave)
        val nextKills = rewarded.totalKills + lp.kills

        val updated = rewarded.copy(
            bestScore = nextBestScore,
            bestWave = nextBestWave,
            totalKills = nextKills,
            autoAimEnabled = autoAimState
        )
        saveProfile(updated)

        lastRunWave = engine.wave
        lastRunScore = engine.score
        lastRunKills = lp.kills
        lastRunCrits = lp.crits
        lastRunXp = xpGain
        lastRunCredits = credGain
        lastRunStrongboxes = engine.strongboxesEarned
        lastRunWasCoop = wasCoop

        if (nextBestScore > 0) {
            GlobalLeaderboardManager.submitScore(
                context = context,
                game = LeaderboardGame.ZOMBIE,
                score = nextBestScore,
                meta = "Волна $nextBestWave"
            )
        }
    }

    /**
     * Единая идемпотентная обработка подтверждённого окончательного поражения на забег.
     * Сразу начисляет и сохраняет награды/рекорды (1 раз на runId) и откладывает только показ POST_MATCH,
     * если включена сцена гибели и есть валидный снимок поражения.
     */
    fun handleConfirmedMatchDefeat() {
        val runId = engine.currentRunId
        if (matchDefeatHandledForRun || ZombieSession.lastHandledDefeatRunId == runId) return
        matchDefeatHandledForRun = true
        ZombieSession.lastHandledDefeatRunId = runId

        val wasHoldingSpace = spaceHeldInCombat
        pendingExitKind = null
        showCoopLocalMenu = false
        resetControls()
        finalizeRunRewardsAndSave(engine.isCoopMatch)

        val snap = engine.lastDeathFinaleSnapshot
        val shouldPlayFinale = profile.deathAnimationEnabled &&
            snap != null &&
            snap.runId == runId &&
            coopDisconnectReason == null &&
            activeTab == ZombieScreenTab.COMBAT

        if (shouldPlayFinale) {
            val player = ZombieDeathFinalePlayer(checkNotNull(snap), engine.mapLayout.obstacles)
            deathFinalePlayer = player
            finaleHudAlphaState = player.hudFadeAlpha
            awaitSpaceReleaseForFinaleSkip = wasHoldingSpace
            frameTickState.intValue++
        } else {
            clearDeathFinaleState()
            activeTab = ZombieScreenTab.POST_MATCH
        }
    }

    fun launchSoloRun() {
        rewardsGrantedForRun = false
        matchDefeatHandledForRun = false
        clearDeathFinaleState()
        showCoopLocalMenu = false
        pendingExitKind = null
        coopDisconnectReason = null
        resetControls()
        val callsign = profile.playerName.ifBlank { OnlineServerConfig.getPlayerName(context) }
        engine.startNewRun(
            location = profile.selectedLocation,
            difficulty = profile.selectedDifficulty,
            loadout = profile.toLoadout(),
            playerName = callsign
        )
        engine.autoAimEnabled = autoAimState
        activeTab = ZombieScreenTab.COMBAT
        syncHudFromEngine()
        frameTickState.intValue++
    }

    fun launchCoopHostMatch() {
        rewardsGrantedForRun = false
        matchDefeatHandledForRun = false
        clearDeathFinaleState()
        showCoopLocalMenu = false
        pendingExitKind = null
        coopDisconnectReason = null
        resetControls()
        coopSession.startHostMatch(engine, profile)
        engine.autoAimEnabled = autoAimState
        activeTab = ZombieScreenTab.COMBAT
        syncHudFromEngine()
        frameTickState.intValue++
    }

    fun requestCombatExit(kind: ZombieExitConfirmKind) {
        if (deathFinalePlayer != null) {
            if (kind == ZombieExitConfirmKind.CLOSE) {
                clearDeathFinaleState()
                ZombieSession.captureCombatKeys(false)
                coopSession.disconnect()
                onClose()
            } else {
                finishDeathFinaleToPostMatch()
            }
            return
        }
        if (activeTab != ZombieScreenTab.COMBAT) {
            if (kind == ZombieExitConfirmKind.CLOSE) {
                coopSession.disconnect()
                onClose()
            }
            return
        }
        if (engine.isCoopMatch) {
            if (kind == ZombieExitConfirmKind.CLOSE) {
                showCoopLocalMenu = true
            }
            return
        }
        if (pendingExitKind != null) return
        val activeRun = statusState == ZombieGameStatus.RUNNING || statusState == ZombieGameStatus.PAUSED
        if (activeRun && (kind == ZombieExitConfirmKind.TO_LOBBY || hasRunProgress())) {
            if (engine.status == ZombieGameStatus.RUNNING) {
                engine.pause()
                syncHudFromEngine()
            }
            pendingExitKind = kind
        } else {
            pendingExitKind = null
            when (kind) {
                ZombieExitConfirmKind.TO_LOBBY -> {
                    engine.pause()
                    activeTab = ZombieScreenTab.LOBBY
                }
                ZombieExitConfirmKind.RESTART -> launchSoloRun()
                ZombieExitConfirmKind.CLOSE -> {
                    ZombieSession.captureCombatKeys(false)
                    engine.pause()
                    onClose()
                }
            }
        }
    }

    fun confirmPendingExit() {
        val kind = pendingExitKind ?: return
        pendingExitKind = null
        when (kind) {
            ZombieExitConfirmKind.TO_LOBBY -> {
                engine.pause()
                activeTab = ZombieScreenTab.LOBBY
            }
            ZombieExitConfirmKind.RESTART -> launchSoloRun()
            ZombieExitConfirmKind.CLOSE -> {
                ZombieSession.captureCombatKeys(false)
                engine.pause()
                onClose()
            }
        }
    }

    fun performSoundAndHaptics(events: List<ZombieSoundEvent>) {
        for (ev in events) {
            audioSink.play(ev)
            when (ev) {
                ZombieSoundEvent.PICKUP, ZombieSoundEvent.DASH ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                ZombieSoundEvent.PLAYER_HIT, ZombieSoundEvent.WAVE_CLEAR, ZombieSoundEvent.BOSS_ROAR, ZombieSoundEvent.LEVEL_UP ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                ZombieSoundEvent.GAME_OVER -> {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    handleConfirmedMatchDefeat()
                }
                else -> Unit
            }
        }
    }

    fun dispatchReload() {
        if (engine.isCoopMatch && !coopSession.isHost) {
            if (engine.localPlayer.canReload()) {
                coopSession.queueLocalDiscreteAction(reload = true)
                audioSink.play(ZombieSoundEvent.RELOAD)
            }
        } else if (engine.triggerReload()) {
            audioSink.play(ZombieSoundEvent.RELOAD)
            syncHudFromEngine()
        }
    }

    fun dispatchDash() {
        if (engine.isCoopMatch && !coopSession.isHost) {
            if (engine.localPlayer.dashCooldownTimer <= 0f) {
                coopSession.queueLocalDiscreteAction(dash = true)
                audioSink.play(ZombieSoundEvent.DASH)
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        } else if (engine.triggerDash()) {
            audioSink.play(ZombieSoundEvent.DASH)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            syncHudFromEngine()
        }
    }

    fun dispatchSkillQ() {
        if (engine.isCoopMatch && !coopSession.isHost) {
            if (engine.localPlayer.skillQCooldown <= 0f) {
                coopSession.queueLocalDiscreteAction(skillQ = true)
                audioSink.play(ZombieSoundEvent.SKILL)
            }
        } else if (engine.triggerSkillQ()) {
            audioSink.play(ZombieSoundEvent.SKILL)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            syncHudFromEngine()
        }
    }

    fun dispatchSkillE() {
        if (handlesGameKeys && mouseAim.position != null) updatePointer()
        if (engine.isCoopMatch && !coopSession.isHost) {
            if (engine.localPlayer.skillECooldown <= 0f) {
                coopSession.queueLocalDiscreteAction(skillE = true)
                audioSink.play(ZombieSoundEvent.SKILL)
            }
        } else if (engine.triggerSkillE()) {
            audioSink.play(ZombieSoundEvent.SKILL)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            syncHudFromEngine()
        }
    }

    fun dispatchInteract() {
        if (engine.isCoopMatch && !coopSession.isHost) {
            coopSession.queueLocalDiscreteAction(interact = true)
            syncHudFromEngine()
        } else if (engine.triggerInteract()) {
            audioSink.play(ZombieSoundEvent.PICKUP)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            syncHudFromEngine()
        } else {
            syncHudFromEngine()
        }
    }

    fun toggleAutoAim() {
        autoAimState = !autoAimState
        engine.autoAimEnabled = autoAimState
        updatePointer()
        saveProfile(profile.copy(autoAimEnabled = autoAimState))
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    // Реакция на переход кооперативного клиента в матч или потерю хоста
    LaunchedEffect(coopSession.phase) {
        when (coopSession.phase) {
            ZombieCoopPhase.IN_MATCH -> {
                if (activeTab != ZombieScreenTab.COMBAT) {
                    rewardsGrantedForRun = false
                    matchDefeatHandledForRun = false
                    clearDeathFinaleState()
                    showCoopLocalMenu = false
                    coopDisconnectReason = null
                    coopSession.bindEngine(engine)
                    engine.autoAimEnabled = autoAimState
                    activeTab = ZombieScreenTab.COMBAT
                    syncHudFromEngine()
                }
            }
            ZombieCoopPhase.HOST_LEFT -> {
                if (activeTab == ZombieScreenTab.COMBAT && coopDisconnectReason == null) {
                    clearDeathFinaleState()
                    finalizeRunRewardsAndSave(wasCoop = true)
                    coopDisconnectReason = coopSession.statusBanner ?: "Хост покинул комнату — матч завершён"
                }
            }
            ZombieCoopPhase.CONNECTION_LOST -> {
                if (activeTab == ZombieScreenTab.COMBAT && coopDisconnectReason == null) {
                    clearDeathFinaleState()
                    finalizeRunRewardsAndSave(wasCoop = true)
                    coopDisconnectReason = coopSession.statusBanner ?: "Потеряна связь с хостом"
                }
            }
            else -> Unit
        }
    }

    // Жизненный цикл: в Соло ставит на паузу, в Коопе — показывает локальное меню без остановки боя
    val lifecycleOwner: LifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, engine) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                if (deathFinalePlayer != null) {
                    // При сворачивании / долгой паузе безопасно завершаем показ в экран итогов
                    finishDeathFinaleToPostMatch()
                } else if (activeTab == ZombieScreenTab.COMBAT) {
                    if (engine.isCoopMatch) {
                        showCoopLocalMenu = true
                    } else {
                        engine.pause()
                        syncHudFromEngine()
                    }
                }
                ZombieProfileStore.save(context, profile)
                if (profile.bestScore > 0) {
                    GlobalLeaderboardManager.submitScore(context, LeaderboardGame.ZOMBIE, profile.bestScore, "Волна ${profile.bestWave}")
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            clearDeathFinaleState()
            if (!engine.isCoopMatch) engine.pause()
            ZombieProfileStore.save(context, profile)
            if (profile.bestScore > 0) {
                GlobalLeaderboardManager.submitScore(context, LeaderboardGame.ZOMBIE, profile.bestScore, "Волна ${profile.bestWave}")
            }
        }
    }

    // Главный 60 FPS игровой цикл (Соло и Кооп)
    LaunchedEffect(activeTab, statusState, coopSession.phase) {
        if (activeTab != ZombieScreenTab.COMBAT) return@LaunchedEffect
        if (!engine.isCoopMatch && statusState != ZombieGameStatus.RUNNING) return@LaunchedEffect
        if (coopDisconnectReason != null) return@LaunchedEffect

        var lastNanos = 0L
        var lastAmmoHash = Int.MIN_VALUE
        var lastBossHpInt = Int.MIN_VALUE
        while (isActive) {
            withFrameNanos { nanos ->
                if (lastNanos == 0L) lastNanos = nanos
                val dt = (nanos - lastNanos) / 1_000_000_000f
                lastNanos = nanos

                val canControlNow = statusState == ZombieGameStatus.RUNNING &&
                    !showCoopLocalMenu &&
                    coopDisconnectReason == null &&
                    pendingExitKind == null
                if (handlesGameKeys && canControlNow && mouseAim.position != null) updatePointer()

                val events = if (engine.isCoopMatch) {
                    coopSession.stepCoop(engine, dt)
                } else {
                    engine.step(dt)
                }
                performSoundAndHaptics(events)

                val lp = engine.localPlayer
                if (statusState != engine.status) statusState = engine.status
                if (scoreState != engine.score) scoreState = engine.score
                if (waveState != engine.wave) waveState = engine.wave
                if (remainingZombiesState != engine.zombies.size) remainingZombiesState = engine.zombies.size
                if (hpState != lp.hp) hpState = lp.hp
                if (maxHpState != lp.maxHp) maxHpState = lp.maxHp
                if (shieldState != lp.shield) shieldState = lp.shield
                if (creditsEarnedState != lp.creditsEarned) creditsEarnedState = lp.creditsEarned
                xpGainState = engine.earnedRunXp()
                if (activeSlotState != lp.currentSlot) {
                    activeSlotState = lp.currentSlot
                    weaponHudNonce++
                }
                if (bannerTextState != engine.waveBannerText) bannerTextState = engine.waveBannerText
                if (reloadProgressState > 0f && lp.reloadTimer <= 0f) weaponHudNonce++

                val dashTotal = lp.computeDashCooldown().coerceAtLeast(0.1f)
                val nextDashFrac = (((1f - lp.dashCooldownTimer / dashTotal).coerceIn(0f, 1f)) * 40f).toInt() / 40f
                if (dashReadyFrac != nextDashFrac) dashReadyFrac = nextDashFrac
                val qTotal = (lp.loadout.selectedClass.activeSkillCd * lp.computeSkillCdMul()).coerceAtLeast(0.1f)
                val eTotal = (lp.loadout.selectedClass.tacticalSkillCd * lp.computeSkillCdMul()).coerceAtLeast(0.1f)
                val nextQFrac = (((1f - lp.skillQCooldown / qTotal).coerceIn(0f, 1f)) * 40f).toInt() / 40f
                val nextEFrac = (((1f - lp.skillECooldown / eTotal).coerceIn(0f, 1f)) * 40f).toInt() / 40f
                if (skillQReadyFrac != nextQFrac) skillQReadyFrac = nextQFrac
                if (skillEReadyFrac != nextEFrac) skillEReadyFrac = nextEFrac
                val nextQCd = if (lp.skillQCooldown > 0.1f) lp.skillQCooldown.toInt() + 1 else 0
                val nextECd = if (lp.skillECooldown > 0.1f) lp.skillECooldown.toInt() + 1 else 0
                if (skillQCdSec != nextQCd) skillQCdSec = nextQCd
                if (skillECdSec != nextECd) skillECdSec = nextECd

                syncInteraction()
                val nextRelProg = ((engine.reloadProgress * 40f).toInt()) / 40f
                if (reloadProgressState != nextRelProg) reloadProgressState = nextRelProg
                val ammoHash = lp.currentSlot * 1_000_000 + lp.currentMag() * 10_000 + (lp.currentReserve() + 2)
                if (ammoHash != lastAmmoHash) {
                    lastAmmoHash = ammoHash
                    weaponHudNonce++
                }
                val curBoss = engine.activeBoss
                if (activeBossState !== curBoss) activeBossState = curBoss
                val curBossHpInt = curBoss?.hp?.toInt() ?: -1
                if (curBoss != null && curBossHpInt != lastBossHpInt) {
                    lastBossHpInt = curBossHpInt
                    activeBossHpTick++
                }
                if (engine.status == ZombieGameStatus.GAME_OVER) {
                    handleConfirmedMatchDefeat()
                }
                frameTickState.intValue++
            }
        }
    }

    // Собственный локальный таймер сцены гибели (не зависит от остановленного боевого цикла при GAME_OVER)
    LaunchedEffect(deathFinalePlayer, activeTab) {
        val player = deathFinalePlayer ?: return@LaunchedEffect
        if (activeTab != ZombieScreenTab.COMBAT) {
            clearDeathFinaleState()
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (isActive && deathFinalePlayer === player && !player.isFinished) {
            withFrameNanos { nanos ->
                if (lastNanos == 0L) {
                    lastNanos = nanos
                    return@withFrameNanos
                }
                val rawDt = (nanos - lastNanos) / 1_000_000_000f
                lastNanos = nanos
                if (rawDt > 2.5f) {
                    // Долгая пауза / пробуждение из фона: безопасно завершаем сцену без рывка
                    finishDeathFinaleToPostMatch()
                    return@withFrameNanos
                }
                val cues = player.advance(rawDt)
                for (i in cues.indices) {
                    audioSink.playFinaleCue(cues[i])
                }
                finaleHudAlphaState = player.hudFadeAlpha
                frameTickState.intValue++
                if (player.isFinished) {
                    finishDeathFinaleToPostMatch()
                }
            }
        }
    }

    val deathFinaleActive = deathFinalePlayer != null && activeTab == ZombieScreenTab.COMBAT
    val keysEnabled = activeTab != ZombieScreenTab.COOP_LOBBY
    val inCombat = handlesGameKeys && activeTab == ZombieScreenTab.COMBAT
    val controlsActive = activeTab == ZombieScreenTab.COMBAT &&
        statusState == ZombieGameStatus.RUNNING &&
        !deathFinaleActive &&
        !showCoopLocalMenu &&
        coopDisconnectReason == null &&
        pendingExitKind == null

    BackHandler(enabled = activeTab == ZombieScreenTab.COMBAT) {
        when {
            deathFinaleActive -> finishDeathFinaleToPostMatch()
            pendingExitKind != null -> pendingExitKind = null
            engine.isCoopMatch -> showCoopLocalMenu = !showCoopLocalMenu
            statusState == ZombieGameStatus.RUNNING -> {
                engine.pause()
                syncHudFromEngine()
            }
            statusState == ZombieGameStatus.PAUSED -> requestCombatExit(ZombieExitConfirmKind.TO_LOBBY)
            else -> activeTab = ZombieScreenTab.LOBBY
        }
    }

    DisposableEffect(inCombat) {
        if (inCombat) ZombieSession.captureCombatKeys(true)
        onDispose { if (inCombat) ZombieSession.captureCombatKeys(false) }
    }
    LaunchedEffect(activeTab, controlsActive) {
        if (!controlsActive && !deathFinaleActive) resetControls()
    }
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .gameKeys(
                enabled = keysEnabled,
                focusKey = if (handlesGameKeys && keysEnabled) {
                    listOf(activeTab, statusState, deathFinaleActive, showCoopLocalMenu, pendingExitKind != null, focusNonce)
                } else null,
                onReleaseAll = {
                    if (deathFinaleActive) {
                        awaitSpaceReleaseForFinaleSkip = false
                        spaceHeldInCombat = false
                    } else {
                        resetControls()
                    }
                }
            ) { ev ->
                if (ev.pressed(Key.F11)) {
                    toggleFullscreen()
                    return@gameKeys true
                }
                if (ev.released(Key.Spacebar)) {
                    spaceHeldInCombat = false
                    if (awaitSpaceReleaseForFinaleSkip) {
                        awaitSpaceReleaseForFinaleSkip = false
                    }
                    if (deathFinaleActive) return@gameKeys true
                }
                if (deathFinaleActive) {
                    when {
                        ev.pressed(Key.Escape) -> {
                            finishDeathFinaleToPostMatch()
                            return@gameKeys true
                        }
                        ev.pressed(Key.Spacebar) -> {
                            if (!awaitSpaceReleaseForFinaleSkip) {
                                finishDeathFinaleToPostMatch()
                            }
                            return@gameKeys true
                        }
                        // Блокируем Enter и любые другие боевые клавиши до экрана итогов
                        else -> return@gameKeys true
                    }
                }
                if (controlsActive && moveKeys.onKey(ev)) {
                    engine.moveInputX = moveKeys.x
                    engine.moveInputY = moveKeys.y
                    return@gameKeys true
                }
                when {
                    ev.pressed(Key.Escape) && activeTab == ZombieScreenTab.COMBAT -> {
                        when {
                            pendingExitKind != null -> pendingExitKind = null
                            engine.isCoopMatch -> showCoopLocalMenu = !showCoopLocalMenu
                            engine.status == ZombieGameStatus.RUNNING -> {
                                engine.pause()
                                syncHudFromEngine()
                            }
                            engine.status == ZombieGameStatus.PAUSED -> requestCombatExit(ZombieExitConfirmKind.TO_LOBBY)
                        }
                        true
                    }
                    ev.pressed(Key.Enter) -> {
                        when {
                            activeTab == ZombieScreenTab.LOBBY || activeTab == ZombieScreenTab.POST_MATCH -> launchSoloRun()
                            activeTab == ZombieScreenTab.COMBAT && !engine.isCoopMatch && pendingExitKind == null -> {
                                if (engine.status == ZombieGameStatus.READY || engine.status == ZombieGameStatus.GAME_OVER) {
                                    launchSoloRun()
                                } else if (engine.status == ZombieGameStatus.PAUSED) {
                                    engine.togglePause()
                                    syncHudFromEngine()
                                }
                            }
                        }
                        true
                    }
                    ev.pressed(Key.P) && activeTab == ZombieScreenTab.COMBAT -> {
                        if (pendingExitKind != null) {
                            pendingExitKind = null
                        } else if (engine.isCoopMatch) {
                            showCoopLocalMenu = !showCoopLocalMenu
                        } else {
                            engine.togglePause()
                            syncHudFromEngine()
                        }
                        true
                    }
                    activeTab == ZombieScreenTab.COMBAT && !controlsActive -> true
                    ev.pressed(Key.Tab) && activeTab == ZombieScreenTab.COMBAT -> {
                        toggleAutoAim()
                        true
                    }
                    ev.pressed(Key.Spacebar, Key.ShiftLeft, Key.ShiftRight) && activeTab == ZombieScreenTab.COMBAT -> {
                        if (ev.pressed(Key.Spacebar)) spaceHeldInCombat = true
                        dispatchDash()
                        true
                    }
                    ev.pressed(Key.R) && activeTab == ZombieScreenTab.COMBAT -> {
                        dispatchReload()
                        true
                    }
                    ev.pressed(Key.Q) && activeTab == ZombieScreenTab.COMBAT -> {
                        dispatchSkillQ()
                        true
                    }
                    ev.pressed(Key.E) && activeTab == ZombieScreenTab.COMBAT -> {
                        dispatchSkillE()
                        true
                    }
                    ev.pressed(Key.F) && activeTab == ZombieScreenTab.COMBAT -> {
                        dispatchInteract()
                        true
                    }
                    ev.pressed(Key.One) && activeTab == ZombieScreenTab.COMBAT -> {
                        if (engine.selectSlot(0)) syncHudFromEngine()
                        true
                    }
                    ev.pressed(Key.Two) && activeTab == ZombieScreenTab.COMBAT -> {
                        if (engine.selectSlot(1)) syncHudFromEngine()
                        true
                    }
                    ev.pressed(Key.Three) && activeTab == ZombieScreenTab.COMBAT -> {
                        if (engine.selectSlot(2)) syncHudFromEngine()
                        true
                    }
                    else -> false
                }
            },
        color = palette.screenBg
    ) {
        if (activeTab != ZombieScreenTab.COMBAT) {
            // Полноэкранный прокручиваемый Hub с тактическим фоном локации
            Box(modifier = Modifier.fillMaxSize()) {
                ZombieTacticalBackdrop(
                    location = profile.selectedLocation,
                    accent = profile.selectedClass.accentColor,
                    palette = palette
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = if (compactPhone) 10.dp else 16.dp, vertical = 6.dp)
                ) {
                    ZombieTopHeaderBar(
                        palette = palette,
                        currentTrack = currentTrack,
                        isPlaying = isPlaying,
                        audioEnabled = profile.audioEnabled,
                        isCoopMatch = false,
                        isPaused = false,
                        gameTheme = gameTheme,
                        gameSecondaryTheme = gameSecondaryTheme,
                        amoledBlack = amoledBlack,
                        onSelectGameTheme = onSelectGameTheme,
                        onSelectGameSecondaryTheme = onSelectGameSecondaryTheme,
                        onTogglePlayPause = onTogglePlayPause,
                        onSkipNext = onSkipNext,
                        onToggleAudio = { saveProfile(profile.copy(audioEnabled = !profile.audioEnabled)) },
                        fullscreen = fullscreen,
                        onToggleFullscreen = if (handlesGameKeys) ::toggleFullscreen else null,
                        onMenuOpened = {},
                        onRestartSolo = null,
                        onResumeSolo = null,
                        onClose = {
                            coopSession.disconnect()
                            onClose()
                        }
                    )
                    ZombieHubScreen(
                        tab = activeTab,
                        profile = profile,
                        palette = palette,
                        coopSession = coopSession,
                        lastRunWave = lastRunWave,
                        lastRunScore = lastRunScore,
                        lastRunKills = lastRunKills,
                        lastRunCrits = lastRunCrits,
                        lastRunXp = lastRunXp,
                        lastRunCredits = lastRunCredits,
                        lastRunStrongboxes = lastRunStrongboxes,
                        lastRunWasCoop = lastRunWasCoop,
                        onSelectTab = { nextTab -> activeTab = nextTab },
                        onUpdateProfile = { next ->
                            saveProfile(next)
                            if (coopSession.phase == ZombieCoopPhase.IN_LOBBY) {
                                coopSession.setLocalProfile(next, ready = coopSession.isHost)
                            }
                        },
                        onLaunchSolo = ::launchSoloRun,
                        onLaunchCoopHost = ::launchCoopHostMatch,
                        onRefreshCoopLobbyProfile = { ready ->
                            coopSession.setLocalProfile(profile, ready = ready)
                        },
                        onReplayFromPostMatch = {
                            if (lastRunWasCoop) {
                                activeTab = ZombieScreenTab.COOP_LOBBY
                            } else {
                                launchSoloRun()
                            }
                        }
                    )
                }
            }
        } else {
            // Боевой режим (COMBAT) внутри адаптивного каркаса
            AdaptiveGameScaffold(
                playfieldAspectRatio = ZombieShooterEngine.WORLD_W / ZombieShooterEngine.WORLD_H,
                contentPadding = PaddingValues(horizontal = if (compactPhone) 8.dp else 12.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                top = {
                    ZombieTopHeaderBar(
                        palette = palette,
                        currentTrack = currentTrack,
                        isPlaying = isPlaying,
                        audioEnabled = profile.audioEnabled,
                        isCoopMatch = engine.isCoopMatch,
                        isPaused = statusState == ZombieGameStatus.PAUSED,
                        fullscreen = fullscreen,
                        onToggleFullscreen = if (handlesGameKeys) ::toggleFullscreen else null,
                        gameTheme = gameTheme,
                        gameSecondaryTheme = gameSecondaryTheme,
                        amoledBlack = amoledBlack,
                        onSelectGameTheme = onSelectGameTheme,
                        onSelectGameSecondaryTheme = onSelectGameSecondaryTheme,
                        onTogglePlayPause = onTogglePlayPause,
                        onSkipNext = onSkipNext,
                        onToggleAudio = {
                            saveProfile(profile.copy(audioEnabled = !profile.audioEnabled))
                            focusNonce++
                        },
                        onMenuOpened = {
                            if (deathFinaleActive) return@ZombieTopHeaderBar
                            if (engine.isCoopMatch) {
                                showCoopLocalMenu = true
                            } else if (engine.status == ZombieGameStatus.RUNNING) {
                                engine.pause()
                                syncHudFromEngine()
                            }
                        },
                        onRestartSolo = if (deathFinaleActive) null else ({ requestCombatExit(ZombieExitConfirmKind.RESTART) }),
                        onResumeSolo = if (deathFinaleActive) null else ({
                            pendingExitKind = null
                            engine.togglePause()
                            syncHudFromEngine()
                        }),
                        onClose = { requestCombatExit(ZombieExitConfirmKind.CLOSE) }
                    )

                    Spacer(Modifier.height(3.dp))
                    Box(modifier = Modifier.graphicsLayer { alpha = if (deathFinaleActive) finaleHudAlphaState else 1f }) {
                        Column {
                            val previewXp = if (rewardsGrantedForRun) 0 else xpGainState
                            val preview = remember(profile, previewXp) {
                                if (previewXp == 0) profile else profile.grantRewards(previewXp, 0).first
                            }
                            ZombieCombatTopHud(
                                hp = hpState,
                                maxHp = maxHpState,
                                shield = shieldState,
                                wave = waveState,
                                remainingZombies = remainingZombiesState,
                                score = scoreState,
                                creditsEarned = creditsEarnedState,
                                level = preview.level,
                                xp = preview.xp,
                                xpNeeded = preview.xpNeededForNext(),
                                compact = compactPhone,
                                palette = palette
                            )

                            if (engine.players.size > 1) {
                                Spacer(Modifier.height(3.dp))
                                ZombieCoopSquadStrip(
                                    players = engine.players,
                                    localIndex = engine.localPlayerIndex,
                                    palette = palette
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                },
                controls = {
                    Spacer(Modifier.height(4.dp))
                    Box(modifier = Modifier.graphicsLayer { alpha = if (deathFinaleActive) finaleHudAlphaState else 1f }) {
                        ZombieCombatBottomControls(
                            engine = engine,
                            activeSlot = activeSlotState,
                            reloadProgress = reloadProgressState,
                            dashReadyFrac = dashReadyFrac,
                            skillQReadyFrac = skillQReadyFrac,
                            skillEReadyFrac = skillEReadyFrac,
                            skillQCdSec = skillQCdSec,
                            skillECdSec = skillECdSec,
                            autoAimEnabled = autoAimState,
                            controlsActive = controlsActive,
                            compactPhone = compactPhone,
                            handlesGameKeys = handlesGameKeys,
                            weaponHudNonce = weaponHudNonce,
                            palette = palette,
                            onSelectSlot = { slot ->
                                if (controlsActive && engine.selectSlot(slot)) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    syncHudFromEngine()
                                }
                                focusNonce++
                            },
                            onTriggerReload = {
                                if (controlsActive) dispatchReload()
                                focusNonce++
                            },
                            onTriggerDash = {
                                if (controlsActive) dispatchDash()
                                focusNonce++
                            },
                            onTriggerSkillQ = {
                                if (controlsActive) dispatchSkillQ()
                                focusNonce++
                            },
                            onTriggerSkillE = {
                                if (controlsActive) dispatchSkillE()
                                focusNonce++
                            },
                            onToggleAutoAim = {
                                if (controlsActive) toggleAutoAim()
                                focusNonce++
                            }
                        )
                    }
                }
            ) {
                BoxWithConstraints(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    val targetRatio = if (compactPhone) {
                        (maxWidth / maxHeight.coerceAtLeast(1.dp)).coerceIn(0.68f, 1.35f)
                    } else {
                        ZombieShooterEngine.WORLD_W / ZombieShooterEngine.WORLD_H
                    }
                    val wByH = maxHeight * targetRatio
                    val arenaW = minOf(maxWidth, wByH)
                    val arenaH = arenaW / targetRatio

                    Box(
                        modifier = Modifier
                            .size(width = arenaW, height = arenaH)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.6.dp, palette.borderColor, RoundedCornerShape(14.dp))
                            .onSizeChanged { sz ->
                                mouseAim.size = sz
                                engine.setViewportSize(
                                    widthPx = sz.width.toFloat(),
                                    heightPx = sz.height.toFloat(),
                                    compactPhone = compactPhone
                                )
                            }
                    ) {
                        ZombieArenaCanvas(
                            engine = engine,
                            frameTickProvider = { frameTickState.intValue },
                            palette = palette,
                            deathFinale = deathFinalePlayer,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("zombie-arena")
                                .zombieArenaCursor(controlsActive && pointerInArena && hpState > 0)
                                .mouseAim(
                                    enabled = controlsActive,
                                    onExit = {
                                        pointerInArena = false
                                        mouseAim.position = null
                                        engine.clearMouseAim()
                                    },
                                    onAim = { pos, sz ->
                                        pointerInArena = true
                                        mouseAim.position = pos
                                        mouseAim.size = sz
                                        updatePointer()
                                    },
                                    onFire = { firing ->
                                        mouseAim.firing = firing
                                        updatePointer()
                                    }
                                )
                                .mouseWheel(enabled = controlsActive) { delta ->
                                    if (delta != 0f && engine.cycleWeapon(if (delta > 0f) 1 else -1)) {
                                        syncHudFromEngine()
                                    }
                                }
                                .then(
                                    if (handlesGameKeys && controlsActive) {
                                        Modifier.pointerInput(Unit) {
                                            awaitPointerEventScope {
                                                while (true) {
                                                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                                                    if (ev.type == PointerEventType.Press &&
                                                        ev.gameButton() == GameMouseButton.SECONDARY
                                                    ) {
                                                        ev.changes.forEach { it.consume() }
                                                        ev.changes.firstOrNull()?.let {
                                                            pointerInArena = true
                                                            mouseAim.position = it.position
                                                            mouseAim.size = size
                                                            updatePointer()
                                                        }
                                                        dispatchDash()
                                                    }
                                                }
                                            }
                                        }
                                    } else Modifier
                                )
                        )

                        ZombieArenaOverlays(
                            engine = engine,
                            statusState = statusState,
                            activeBoss = activeBossState,
                            activeBossHpTick = activeBossHpTick,
                            bannerText = if (deathFinaleActive) null else bannerTextState,
                            coopStatusBanner = if (deathFinaleActive) null else coopSession.statusBanner,
                            interactTarget = if (controlsActive) interactTargetState else null,
                            handlesGameKeys = handlesGameKeys,
                            deathFinaleActive = deathFinaleActive,
                            onSkipDeathFinale = ::finishDeathFinaleToPostMatch,
                            onTriggerInteract = {
                                dispatchInteract()
                                focusNonce++
                            },
                            showCoopLocalMenu = showCoopLocalMenu,
                            pendingExitKind = pendingExitKind,
                            minimapExpanded = minimapExpanded,
                            onToggleMinimap = {
                                minimapExpanded = !minimapExpanded
                                focusNonce++
                            },
                            frameTickProvider = { frameTickState.intValue },
                            palette = palette,
                            onResumeOrStartSolo = {
                                pendingExitKind = null
                                if (engine.status == ZombieGameStatus.READY) launchSoloRun()
                                else {
                                    engine.togglePause()
                                    syncHudFromEngine()
                                }
                            },
                            onDismissCoopLocalMenu = {
                                showCoopLocalMenu = false
                                focusNonce++
                            },
                            onLeaveCoopMatch = {
                                showCoopLocalMenu = false
                                finalizeRunRewardsAndSave(wasCoop = true)
                                coopSession.leaveRoom()
                                activeTab = ZombieScreenTab.POST_MATCH
                            },
                            onRequestBackToHub = { requestCombatExit(ZombieExitConfirmKind.TO_LOBBY) },
                            onConfirmPendingExit = ::confirmPendingExit,
                            onCancelPendingExit = { pendingExitKind = null }
                        )

                        // Диалог потери связи или выхода хоста в кооперативе
                        coopDisconnectReason?.let { reason ->
                            Box(
                                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = palette.cardBg,
                                    border = BorderStroke(1.5.dp, Color(0xFFEF4444)),
                                    modifier = Modifier.padding(20.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(reason, fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color(0xFFFCA5A5))
                                        Text(
                                            text = "Волна: $lastRunWave · Счёт: $lastRunScore\nНаграда: +$lastRunXp XP, +$$lastRunCredits",
                                            fontSize = 12.sp,
                                            color = palette.textPrimary
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = {
                                                    coopDisconnectReason = null
                                                    activeTab = ZombieScreenTab.POST_MATCH
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Text("Итоги", fontWeight = FontWeight.Bold)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    coopDisconnectReason = null
                                                    coopSession.leaveRoom()
                                                    activeTab = ZombieScreenTab.LOBBY
                                                },
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Text("В лобби")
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
    }
}
