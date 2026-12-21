package com.myplayer.app

import com.myplayer.app.shared.R
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale as drawScale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private class NamelessDeityAudioManager(context: Context) {
    private val appContext = context.applicationContext
    private val soundPool: SoundPool
    private val sfxIds = mutableMapOf<EngineEvent, Int>()
    private val lastPlayMs = mutableMapOf<EngineEvent, Long>()
    private var bgmPlayer: MediaPlayer? = null
    private var currentBgmResId: Int = 0
    private var hitPlayer: MediaPlayer? = null
    private val playerHitResId: Int = resolveRawId("nd_sfx_player_hit")

    @Volatile
    var soundEnabled: Boolean = true
        set(value) {
            field = value
            if (!value) {
                runCatching {
                    if (bgmPlayer?.isPlaying == true) bgmPlayer?.pause()
                }
                stopHitSfx()
            } else if (bgmWantedPlaying) {
                runCatching { bgmPlayer?.start() }
            }
        }

    @Volatile
    var hapticsEnabled: Boolean = true

    private var bgmWantedPlaying: Boolean = false

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(attrs)
            .build()

        val mapping = mapOf(
            EngineEvent.INTRO to "nd_sfx_intro",
            EngineEvent.SNAP to "nd_sfx_snap",
            EngineEvent.LASER to "nd_sfx_laser",
            EngineEvent.BIG_BEAM to "nd_sfx_big_beam",
            EngineEvent.CLOCK to "nd_sfx_clock",
            EngineEvent.BLACK_HOLE to "nd_sfx_black_hole",
            EngineEvent.SLASH to "nd_sfx_slash",
            EngineEvent.FAKE_CRASH to "nd_sfx_fake_crash",
            EngineEvent.ORB_COLLECT to "nd_sfx_orb_collect",
            EngineEvent.PHASE_SHIFT to "nd_sfx_phase_shift",
            EngineEvent.VICTORY to "nd_sfx_victory",
            EngineEvent.WING_FLAP to "nd_sfx_wing_flap",
            EngineEvent.MUMBLE to "nd_sfx_mumble",
            EngineEvent.HEARTBEAT to "nd_sfx_heartbeat",
            EngineEvent.GLITCH to "nd_sfx_glitch",
            EngineEvent.TELEPORT_IN to "nd_sfx_teleport_in",
            EngineEvent.TELEPORT_OUT to "nd_sfx_teleport_out",
            EngineEvent.SCREAM to "nd_sfx_scream",
            EngineEvent.SUPERNOVA to "nd_sfx_supernova",
            EngineEvent.PUNCH to "nd_sfx_punch",
            EngineEvent.SLICE_WARN to "nd_sfx_slice_warn"
        )
        mapping.forEach { (ev, resName) ->
            val resId = resolveRawId(resName)
            if (resId != 0) {
                runCatching { soundPool.load(appContext, resId, 1) }.getOrNull()?.let { loadedId ->
                    sfxIds[ev] = loadedId
                }
            }
        }
    }

    private fun resolveRawId(name: String): Int =
        appContext.resources.getIdentifier(name, "raw", appContext.packageName)

    fun startOrSwitchBgm(bossPhase: Int) {
        bgmWantedPlaying = true
        val targetRes = when {
            bossPhase >= 3 && resolveRawId("nd_bgm_phase3") != 0 -> resolveRawId("nd_bgm_phase3")
            resolveRawId("nd_bgm_phase1") != 0 -> resolveRawId("nd_bgm_phase1")
            else -> resolveRawId("nd_bgm")
        }
        if (targetRes == 0) return

        if (targetRes == currentBgmResId && bgmPlayer != null) {
            if (soundEnabled) runCatching { if (bgmPlayer?.isPlaying == false) bgmPlayer?.start() }
            return
        }

        stopBgm(keepWanted = true)
        currentBgmResId = targetRes
        runCatching {
            MediaPlayer.create(appContext, targetRes)?.apply {
                isLooping = true
                setVolume(0.48f, 0.48f)
                if (soundEnabled) start()
            }
        }.getOrNull()?.also { bgmPlayer = it }
    }

    fun pauseBgm() {
        bgmWantedPlaying = false
        runCatching { if (bgmPlayer?.isPlaying == true) bgmPlayer?.pause() }
    }

    fun resumeBgm(bossPhase: Int) {
        startOrSwitchBgm(bossPhase)
    }

    fun stopBgm(keepWanted: Boolean = false) {
        if (!keepWanted) bgmWantedPlaying = false
        runCatching {
            bgmPlayer?.stop()
            bgmPlayer?.release()
        }
        bgmPlayer = null
        currentBgmResId = 0
    }

    private fun stopHitSfx() {
        runCatching {
            hitPlayer?.stop()
            hitPlayer?.release()
        }
        hitPlayer = null
    }

    private fun playPlayerHitSfx() {
        if (playerHitResId == 0) return
        stopHitSfx()
        runCatching {
            MediaPlayer.create(appContext, playerHitResId)?.apply {
                setVolume(0.88f, 0.88f)
                setOnCompletionListener { mp ->
                    runCatching { mp.release() }
                    if (hitPlayer === mp) hitPlayer = null
                }
                hitPlayer = this
                start()
            }
        }
    }

    fun handleEvent(event: EngineEvent) {
        if (soundEnabled) {
            val nowMs = SystemClock.elapsedRealtime()
            val prevMs = lastPlayMs[event] ?: 0L
            val minGapMs = when (event) {
                EngineEvent.ORB_COLLECT -> 90L
                EngineEvent.SLICE_WARN -> 110L
                EngineEvent.HEARTBEAT -> 520L
                EngineEvent.WING_FLAP -> 650L
                else -> 180L
            }
            if (nowMs - prevMs >= minGapMs) {
                lastPlayMs[event] = nowMs
                if (event == EngineEvent.PLAYER_HIT) {
                    playPlayerHitSfx()
                } else {
                    sfxIds[event]?.let { soundId ->
                        val vol = when (event) {
                            EngineEvent.ORB_COLLECT -> 0.85f
                            EngineEvent.PLAYER_HIT -> 0.88f
                            EngineEvent.SNAP -> 0.82f
                            EngineEvent.BIG_BEAM, EngineEvent.FAKE_CRASH, EngineEvent.CLOCK, EngineEvent.BLACK_HOLE, EngineEvent.VICTORY, EngineEvent.INTRO -> 0.72f
                            EngineEvent.SUPERNOVA, EngineEvent.PUNCH, EngineEvent.SCREAM, EngineEvent.GLITCH -> 0.72f
                            EngineEvent.MUMBLE -> 0.68f
                            EngineEvent.HEARTBEAT -> 0.62f
                            EngineEvent.LASER, EngineEvent.SLASH, EngineEvent.PHASE_SHIFT -> 0.54f
                            EngineEvent.TELEPORT_IN, EngineEvent.TELEPORT_OUT -> 0.48f
                            EngineEvent.SLICE_WARN -> 0.42f
                            EngineEvent.WING_FLAP -> 0.26f
                        }
                        runCatching { soundPool.play(soundId, vol, vol, 1, 0, 1f) }
                    }
                }
            }
        }
        if (hapticsEnabled) {
            val (ms, amp) = when (event) {
                EngineEvent.PLAYER_HIT -> 95L to 220
                EngineEvent.BIG_BEAM, EngineEvent.FAKE_CRASH, EngineEvent.SUPERNOVA, EngineEvent.PUNCH -> 85L to 200
                EngineEvent.PHASE_SHIFT, EngineEvent.VICTORY -> 70L to 170
                EngineEvent.CLOCK, EngineEvent.SLASH, EngineEvent.SNAP, EngineEvent.SCREAM -> 35L to 120
                EngineEvent.ORB_COLLECT, EngineEvent.HEARTBEAT -> 22L to 95
                else -> 0L to 0
            }
            if (ms > 0L) vibrate(ms, amp)
        }
    }

    private fun vibrate(durationMs: Long, amplitude: Int) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            v.vibrate(VibrationEffect.createOneShot(durationMs, amplitude.coerceIn(1, 255)))
        }
    }

    fun release() {
        stopBgm()
        stopHitSfx()
        runCatching { soundPool.release() }
    }
}

private data class StarBackdropDot(
    val xFrac: Float,
    val yFrac: Float,
    val speed: Float,
    val radius: Float,
    val alpha: Float
)

private data class DeityHudSnapshot(
    val status: BattlePhaseStatus,
    val difficulty: NamelessDeityDifficulty,
    val bossHp: Float,
    val bossPhase: Int,
    val bossHitFlashing: Boolean,
    val playerHp: Int,
    val elapsedDisplaySec: Int,
    val elapsedExactSec: Float,
    val fakeCrashDialogVisible: Boolean,
    val deathCongratulatoryAlpha: Float,
    val introStage: Int,
    val introTimer: Float,
    val introLetterboxProgress: Float,
    val introTitleCardAlpha: Float,
    val introTitleCardSlide: Float,
    val activeQuote: String,
    val quoteVisible: Boolean,
    val hitsTaken: Int
)

private fun NamelessDeityEngine.toHudSnapshot(): DeityHudSnapshot =
    DeityHudSnapshot(
        status = status,
        difficulty = difficulty,
        bossHp = bossHp,
        bossPhase = bossPhase,
        bossHitFlashing = bossHitFlash > 0.18f,
        playerHp = playerHp,
        elapsedDisplaySec = elapsedSec.toInt(),
        elapsedExactSec = if (status == BattlePhaseStatus.VICTORY || status == BattlePhaseStatus.DEFEAT) elapsedSec else 0f,
        fakeCrashDialogVisible = status == BattlePhaseStatus.PLAYING && fakeCrashTimer > 0.25f,
        deathCongratulatoryAlpha = if (status == BattlePhaseStatus.DEATH_ANIMATION) {
            deathAnimationState?.congratulatoryAlpha ?: 0f
        } else 0f,
        introStage = if (status == BattlePhaseStatus.INTRO_ANIMATION) (introAnimationState?.stage ?: 0) else 0,
        introTimer = if (status == BattlePhaseStatus.INTRO_ANIMATION) (introAnimationState?.timer ?: 0f) else 0f,
        introLetterboxProgress = if (status == BattlePhaseStatus.INTRO_ANIMATION) (introAnimationState?.letterboxProgress ?: 0f) else 0f,
        introTitleCardAlpha = if (status == BattlePhaseStatus.INTRO_ANIMATION) (introAnimationState?.titleCardAlpha ?: 0f) else 0f,
        introTitleCardSlide = if (status == BattlePhaseStatus.INTRO_ANIMATION) (introAnimationState?.titleCardSlide ?: 0f) else 0f,
        activeQuote = activeQuote,
        quoteVisible = quoteTimer > 0f && activeQuote.isNotBlank(),
        hitsTaken = hitsTaken
    )

private val activeKickoutPlayers = java.util.concurrent.CopyOnWriteArraySet<MediaPlayer>()

private fun playPoshelNaherKickoutAudio(context: Context) {
    val mp = MediaPlayer()
    activeKickoutPlayers.add(mp)
    val started = runCatching {
        val appCtx = context.applicationContext
        mp.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        appCtx.resources.openRawResourceFd(R.raw.nd_sfx_poshel_naher)?.use { afd ->
            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
        }
        mp.setVolume(1.0f, 1.0f)
        mp.setOnCompletionListener { player ->
            activeKickoutPlayers.remove(player)
            runCatching { player.release() }
        }
        mp.setOnErrorListener { player, _, _ ->
            activeKickoutPlayers.remove(player)
            runCatching { player.release() }
            true
        }
        mp.prepare()
        mp.start()
        true
    }.getOrDefault(false)
    if (!started) {
        activeKickoutPlayers.remove(mp)
        runCatching { mp.release() }
    }
}

/** Движок открытого экрана: божество создаёт движок на каждый вход, а проверке нужен к нему доступ. */
internal object NamelessDeitySession {
    @Volatile
    var engine: NamelessDeityEngine? = null
}

@Composable
fun NamelessDeityScreen(
    appTheme: AppTheme,
    amoledBlack: Boolean,
    onPauseMainMusic: () -> Unit,
    onUnlockGlitchTheme: () -> Unit = {},
    onActivateGlitchTheme: () -> Unit = {},
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val playerColor = remember(appTheme, amoledBlack) {
        appThemeColorScheme(appTheme, amoledBlack).primary
    }

    val audioManager = remember(context) { NamelessDeityAudioManager(context) }
    val engine = remember { NamelessDeityEngine() }
    val stars = remember {
        val rng = Random(777)
        List(95) {
            StarBackdropDot(
                xFrac = rng.nextFloat(),
                yFrac = rng.nextFloat(),
                speed = 0.025f + rng.nextFloat() * 0.08f,
                radius = 1.1f + rng.nextFloat() * 2.2f,
                alpha = 0.25f + rng.nextFloat() * 0.65f
            )
        }
    }

    var stats by remember { mutableStateOf(NamelessDeityStatsStore.load(context)) }
    val rig = remember(context) {
        fun loadRes(id: Int): ImageBitmap? = runCatching {
            BitmapFactory.decodeResource(context.resources, id)?.asImageBitmap()
        }.getOrNull()
        NamelessDeityRig(
            wing = loadRes(R.drawable.nd_part_wing),
            wheel = loadRes(R.drawable.nd_part_wheel),
            blossom = loadRes(R.drawable.nd_part_blossom),
            vines = loadRes(R.drawable.nd_part_vines),
            flower = loadRes(R.drawable.nd_part_flower),
            body = loadRes(R.drawable.nd_part_body),
            arm = loadRes(R.drawable.nd_part_arm),
            forearm = loadRes(R.drawable.nd_part_forearm),
            hand = loadRes(R.drawable.nd_part_hand)
        )
    }
    val vfx = remember(context) {
        fun loadRes(id: Int): ImageBitmap? = runCatching {
            BitmapFactory.decodeResource(context.resources, id)?.asImageBitmap()
        }.getOrNull()
        NamelessDeityVfxAssets(
            bloomFlare = loadRes(R.drawable.nd_vfx_bloom_flare),
            starFlare = loadRes(R.drawable.nd_vfx_star_flare),
            glowRing = loadRes(R.drawable.nd_vfx_glow_ring),
            arcingStarburst = loadRes(R.drawable.nd_vfx_arcing_starburst),
            starburst = loadRes(R.drawable.nd_vfx_starburst),
            lightDagger = loadRes(R.drawable.nd_vfx_light_dagger),
            lightDaggerBloom = loadRes(R.drawable.nd_vfx_light_dagger_bloom),
            magicCircle = loadRes(R.drawable.nd_vfx_magic_circle),
            magicCircleCenter = loadRes(R.drawable.nd_vfx_magic_circle_center),
            fist = loadRes(R.drawable.nd_vfx_fist),
            slashTelegraph = loadRes(R.drawable.nd_vfx_slash_telegraph),
            streakBloom = loadRes(R.drawable.nd_vfx_streak_bloom),
            divineRose = loadRes(R.drawable.nd_vfx_divine_rose),
            galaxy1 = loadRes(R.drawable.nd_vfx_galaxy1),
            galaxy2 = loadRes(R.drawable.nd_vfx_galaxy2),
            palm = loadRes(R.drawable.nd_vfx_palm)
        )
    }
    var selectedDifficulty by remember { mutableStateOf(NamelessDeityDifficulty.TRIAL) }
    var soundEnabled by remember { mutableStateOf(true) }
    var hapticsEnabled by remember { mutableStateOf(true) }
    var showIntroOverlay by remember { mutableStateOf(!stats.introSeen) }
    var introStep by remember { mutableIntStateOf(0) } // 0: авторы, 1: появление Божества
    var frameTick by remember { mutableIntStateOf(0) }
    var hud by remember { mutableStateOf(engine.toHudSnapshot()) }
    var victoryRank by remember { mutableStateOf("A") }
    var victoryRecordedRun by remember { mutableStateOf(false) }
    var isPoshelNaherKickoutActive by remember { mutableStateOf(false) }
    var kickoutAnimTick by remember { mutableIntStateOf(0) }

    // Desktop: клавиатура и мышь вместо относительного перетаскивания
    val keyboardControl = AppPlatform.current.handlesGameKeys
    val keys = remember { MoveKeys() }
    val aim = remember { MouseAim() }

    /** Передаёт движку зажатое и курсор каждый кадр: после паузы и потери фокуса всё на месте. */
    fun feedInput() {
        if (!keyboardControl) return
        engine.setMoveInput(keys.x, keys.y)
        val cursor = aim.normalized ?: return
        engine.setAimAngle(atan2(cursor.y - engine.playerY, cursor.x - engine.playerX))
    }

    fun togglePause() {
        if (engine.status == BattlePhaseStatus.PLAYING) {
            engine.pause()
            audioManager.pauseBgm()
        } else {
            engine.resume()
            audioManager.resumeBgm(engine.bossPhase)
        }
        hud = engine.toHudSnapshot()
    }

    val hitTextPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textAlign = AndroidPaint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(6f, 0f, 2f, android.graphics.Color.BLACK)
        }
    }

    LaunchedEffect(Unit) {
        onPauseMainMusic()
    }

    DisposableEffect(Unit) {
        onDispose {
            audioManager.release()
        }
    }

    LaunchedEffect(soundEnabled) {
        audioManager.soundEnabled = soundEnabled
    }

    LaunchedEffect(hapticsEnabled) {
        audioManager.hapticsEnabled = hapticsEnabled
    }

    LaunchedEffect(showIntroOverlay) {
        if (!showIntroOverlay) return@LaunchedEffect
        introStep = 0
        delay(2_900)
        introStep = 1
        audioManager.handleEvent(EngineEvent.INTRO)
        delay(3_900)
        stats = NamelessDeityStatsStore.markIntroSeen(context)
        showIntroOverlay = false
    }

    fun beginBattle(diff: NamelessDeityDifficulty) {
        selectedDifficulty = diff
        victoryRecordedRun = false
        stats = NamelessDeityStatsStore.recordAttempt(context)
        audioManager.stopBgm()
        val events = engine.startRun(diff, playIntro = true)
        events.forEach { audioManager.handleEvent(it) }
        hud = engine.toHudSnapshot()
    }

    fun quitToPlayer() {
        audioManager.stopBgm()
        onClose()
    }

    fun triggerPoshelNaherKickout() {
        if (isPoshelNaherKickoutActive) return
        audioManager.stopBgm()
        audioManager.handleEvent(EngineEvent.SUPERNOVA)
        if (soundEnabled) {
            playPoshelNaherKickoutAudio(context)
        }
        isPoshelNaherKickoutActive = true
    }

    LaunchedEffect(isPoshelNaherKickoutActive) {
        if (!isPoshelNaherKickoutActive) return@LaunchedEffect
        val totalFrames = 56 // ~1.8s жёсткого глитч-импакта под обновлённый войслайн, затем выброс в плеер
        repeat(totalFrames) {
            kickoutAnimTick++
            delay(32L)
        }
        Toast.makeText(context, "ПОШЁЛ НАХЕР!", Toast.LENGTH_SHORT).show()
        onClose()
    }

    DisposableEffect(engine) {
        // открытый движок виден снаружи: проверкам нужно заглянуть в него
        NamelessDeitySession.engine = engine
        onDispose { if (NamelessDeitySession.engine === engine) NamelessDeitySession.engine = null }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF04050B))
            .gameKeys(
                onReleaseAll = {
                    keys.clear()
                    engine.setFiring(false)
                }
            ) { event ->
                when {
                    // Space и Shift — рывок; Space на «Принять испытание» и после боя начинает новый
                    event.pressed(Key.Spacebar, Key.ShiftLeft, Key.ShiftRight) -> {
                        if (engine.status == BattlePhaseStatus.PLAYING) {
                            engine.triggerDash()
                        } else if (event.key == Key.Spacebar && !showIntroOverlay) {
                            when (hud.status) {
                                BattlePhaseStatus.MENU, BattlePhaseStatus.VICTORY, BattlePhaseStatus.DEFEAT -> beginBattle(selectedDifficulty)
                                else -> Unit
                            }
                        }
                        true
                    }
                    // Enter — то же, что главная кнопка экрана
                    event.pressed(Key.Enter) -> {
                        if (!showIntroOverlay) {
                            when (hud.status) {
                                BattlePhaseStatus.MENU, BattlePhaseStatus.VICTORY, BattlePhaseStatus.DEFEAT -> beginBattle(selectedDifficulty)
                                BattlePhaseStatus.PAUSED -> togglePause()
                                else -> Unit
                            }
                        }
                        true
                    }
                    event.pressed(Key.P) -> {
                        if (hud.status == BattlePhaseStatus.PLAYING || hud.status == BattlePhaseStatus.PAUSED) togglePause()
                        true
                    }
                    keys.onKey(event) -> {
                        engine.setMoveInput(keys.x, keys.y)
                        true
                    }
                    else -> false
                }
            }
    ) {
        val widthPx = constraints.maxWidth.coerceAtLeast(1).toFloat()
        val heightPx = constraints.maxHeight.coerceAtLeast(1).toFloat()
        val aspectRatio = heightPx / widthPx

        LaunchedEffect(widthPx, heightPx) {
            var lastNanos = 0L
            while (true) {
                withFrameNanos { nanos ->
                    if (lastNanos == 0L) lastNanos = nanos
                    val dt = (nanos - lastNanos) / 1_000_000_000f
                    lastNanos = nanos

                    feedInput()
                    val events = engine.step(dt, aspectRatio)
                    for (ev in events) {
                        audioManager.handleEvent(ev)
                        if (ev == EngineEvent.FAKE_CRASH) {
                            audioManager.pauseBgm()
                        }
                        if (ev == EngineEvent.PHASE_SHIFT && engine.fakeCrashTimer <= 0f && engine.status == BattlePhaseStatus.PLAYING) {
                            audioManager.startOrSwitchBgm(engine.bossPhase)
                        }
                        if (ev == EngineEvent.GLITCH && engine.bossPhase >= 3 && engine.status == BattlePhaseStatus.PLAYING) {
                            audioManager.startOrSwitchBgm(engine.bossPhase)
                        }
                        if (ev == EngineEvent.VICTORY && !victoryRecordedRun) {
                            victoryRecordedRun = true
                            audioManager.stopBgm()
                            val (updatedStats, rank) = NamelessDeityStatsStore.recordVictory(
                                context = context,
                                difficulty = engine.difficulty,
                                elapsedSec = engine.elapsedSec,
                                hitsTaken = engine.hitsTaken
                            )
                            stats = updatedStats
                            victoryRank = rank
                            onUnlockGlitchTheme()
                        }
                    }
                    if (engine.status == BattlePhaseStatus.INTRO_ANIMATION && engine.introAnimationState?.bgmStarted == true) {
                        audioManager.startOrSwitchBgm(bossPhase = 1)
                    }
                    if (engine.status == BattlePhaseStatus.DEFEAT ||
                        (engine.status == BattlePhaseStatus.DEATH_ANIMATION && engine.deathAnimationState?.screenShattered == true)
                    ) {
                        audioManager.stopBgm()
                    }
                    val nextHud = engine.toHudSnapshot()
                    if (nextHud != hud) {
                        hud = nextHud
                    }
                    frameTick++
                }
            }
        }

        // Игровая арена: на Android — относительное управление пальцем, на Desktop — прицел мышью и огонь
        val arenaInput = if (keyboardControl) {
            Modifier.mouseAim(
                enabled = engine.status == BattlePhaseStatus.PLAYING,
                onAim = { pos, arenaSize ->
                    aim.position = pos
                    aim.size = arenaSize
                },
                onFire = { engine.setFiring(it) }
            )
        } else {
            Modifier.pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    engine.moveBy(
                        dxNorm = dragAmount.x / size.width.coerceAtLeast(1).toFloat(),
                        dyNorm = dragAmount.y / size.height.coerceAtLeast(1).toFloat()
                    )
                }
            }
        }
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .testTag("deity-arena")
                .then(arenaInput)
        ) {
            @Suppress("UNUSED_EXPRESSION")
            frameTick

            if (size.width <= 1f || size.height <= 1f) return@Canvas

            val animClock = engine.elapsedSec + (engine.deathAnimationState?.timer ?: 0f) + (engine.introAnimationState?.timer ?: 0f)
            val shakePx = engine.screenShake * 18f
            val shakeOffsetX = if (shakePx > 0.2f) sin(animClock * 97f) * shakePx else 0f
            val shakeOffsetY = if (shakePx > 0.2f) cos(animClock * 113f) * shakePx else 0f

            drawCosmicBackdrop(
                stars = stars,
                elapsed = animClock,
                bossPhase = engine.bossPhase,
                relativeDarkening = engine.relativeDarkening,
                kaleidoscopeIntensity = engine.kaleidoscopeIntensity,
                blackHole = engine.blackHoleState
            )

            // Задний план интро (багрово-фиолетовая туманность, горизонтальный луч света и вспышки крика)
            engine.introAnimationState?.let { ia ->
                if (ia.nebulaAlpha > 0.01f) {
                    drawIntroCrimsonNebula(
                        stars = stars,
                        elapsed = animClock,
                        alpha = ia.nebulaAlpha,
                        vfx = vfx
                    )
                }
                if (ia.lensFlareAlpha > 0.01f) {
                    drawIntroHorizontalLensFlare(
                        cx = engine.bossX * size.width + shakeOffsetX,
                        cy = engine.bossY * size.height + shakeOffsetY,
                        alpha = ia.lensFlareAlpha,
                        elapsed = animClock,
                        vfx = vfx
                    )
                }
                if (ia.bursts.isNotEmpty()) {
                    drawDeathChromaticBursts(
                        bursts = ia.bursts,
                        shakeOffsetX = shakeOffsetX,
                        shakeOffsetY = shakeOffsetY,
                        vfx = vfx
                    )
                }
            }

            // Божественная роза (Moment of Creation, Фаза 3)
            engine.divineRoseState?.let { rose ->
                drawDivineRose(
                    cx = rose.x * size.width + shakeOffsetX,
                    cy = rose.y * size.height + shakeOffsetY,
                    elapsed = engine.elapsedSec,
                    timer = rose.timer,
                    scale = rose.scale,
                    exploded = rose.exploded,
                    vfx = vfx
                )
            }

            // 3D-звёзды, вылетающие из глубокого заднего плана
            for (bs in engine.backgroundStars) {
                val depthFrac = (1f - (bs.z / 5.5f)).coerceIn(0f, 1f)
                val curX = (bs.startX + (bs.targetX - bs.startX) * depthFrac) * size.width + shakeOffsetX
                val curY = (bs.startY + (bs.targetY - bs.startY) * depthFrac) * size.height + shakeOffsetY
                val starR = (size.width * (0.014f + 0.052f * depthFrac * depthFrac)).coerceAtLeast(3f)
                vfx.glowRing?.let { ring ->
                    drawAdditiveSpriteCentered(
                        image = ring,
                        centerX = curX,
                        centerY = curY,
                        widthPx = starR * 3.4f,
                        alpha = (0.28f + 0.65f * depthFrac).coerceIn(0f, 1f),
                        tint = Color(0xFF39C5BB)
                    )
                } ?: drawCircle(
                    color = Color(0xFF39C5BB).copy(alpha = 0.25f + 0.65f * depthFrac),
                    radius = (starR * 1.45f).coerceAtLeast(3f),
                    center = Offset(curX, curY),
                    style = Stroke(width = 2.5f)
                )
                vfx.starFlare?.let { sf ->
                    rotate(degrees = engine.elapsedSec * 90f, pivot = Offset(curX, curY)) {
                        drawAdditiveSpriteCentered(
                            image = sf,
                            centerX = curX,
                            centerY = curY,
                            widthPx = starR * 3.2f,
                            alpha = 0.5f + 0.5f * depthFrac,
                            tint = Color(0xFFA5F3FC)
                        )
                    }
                }
                drawDeityProjectile(
                    p = null,
                    cx = curX,
                    cy = curY,
                    radiusPx = starR,
                    kind = 1,
                    elapsed = engine.elapsedSec * 2.8f,
                    shakeOffsetX = shakeOffsetX,
                    shakeOffsetY = shakeOffsetY,
                    vfx = vfx
                )
            }

            // Чёрная дыра (Релятивистская Гаргантюа из CrushStarIntoQuasar)
            engine.blackHoleState?.let { bh ->
                drawGargantuaBlackHole(
                    cx = bh.x * size.width + shakeOffsetX,
                    cy = bh.y * size.height + shakeOffsetY,
                    elapsed = engine.elapsedSec,
                    progress = (bh.timer / bh.duration).coerceIn(0f, 1f),
                    tiltDeg = bh.tiltDeg,
                    vfx = vfx
                )
            }

            // Небесный циферблат 3-й фазы (с безопасной зоной и перемоткой времени вспять)
            engine.clockState?.let { clk ->
                drawCelestialClock(
                    cx = clk.cx * size.width + shakeOffsetX,
                    cy = clk.cy * size.height + shakeOffsetY,
                    deathRadiusPx = (clk.deathZoneRadius * size.width).coerceAtLeast(10f),
                    handAngle = clk.handAngle,
                    minuteAngle = clk.minuteAngle,
                    reversed = clk.reversed,
                    elapsed = engine.elapsedSec,
                    alpha = 0.85f,
                    vfx = vfx
                )
            }

            // Мягкий золотистый шлейф стремительного полёта Б▓ж░ства
            for (bg in engine.bossGhosts) {
                val frac = (bg.life / 0.28f).coerceIn(0f, 1f)
                val ga = frac * 0.42f
                val gx = bg.x * size.width + shakeOffsetX
                val gy = bg.y * size.height + shakeOffsetY
                val ghostR = (size.width * 0.065f * bg.scale * frac).coerceAtLeast(2f)
                vfx.bloomFlare?.let { bf ->
                    drawAdditiveSpriteCentered(
                        image = bf,
                        centerX = gx,
                        centerY = gy,
                        widthPx = ghostR * 2.8f,
                        alpha = ga,
                        tint = Color(0xFFFFE59E)
                    )
                } ?: drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFFFE59E).copy(alpha = ga), Color.Transparent),
                        center = Offset(gx, gy),
                        radius = ghostR
                    ),
                    radius = ghostR,
                    center = Offset(gx, gy),
                    blendMode = BlendMode.Plus
                )
            }

            // Эффекты смерти босса (перед затемнением и боссом: хроматические кольца + полная чёрная завеса + золотая спираль рук)
            engine.deathAnimationState?.let { da ->
                drawDeathChromaticBursts(
                    bursts = da.bursts,
                    shakeOffsetX = shakeOffsetX,
                    shakeOffsetY = shakeOffsetY,
                    vfx = vfx
                )
                if (da.blackOverlayAlpha > 0.01f) {
                    drawRect(Color.Black.copy(alpha = da.blackOverlayAlpha.coerceIn(0f, 1f)))
                }
                if (da.spiralHands.isNotEmpty()) {
                    drawDeathSpiralHands(
                        hands = da.spiralHands,
                        bossX = engine.bossX * size.width + shakeOffsetX,
                        bossY = engine.bossY * size.height + shakeOffsetY,
                        elapsed = animClock,
                        shakeOffsetX = shakeOffsetX,
                        shakeOffsetY = shakeOffsetY,
                        rig = rig,
                        vfx = vfx
                    )
                }
            }

            // Босс — Безымянное Б▓ж░ство
            val deityVisibleInIntro = !showIntroOverlay || introStep >= 1
            if (deityVisibleInIntro) {
                drawNamelessDeity(
                    cx = engine.bossX * size.width + shakeOffsetX,
                    cy = (if (showIntroOverlay) 0.36f else engine.bossY) * size.height + shakeOffsetY,
                    elapsed = animClock,
                    wingAngleDeg = engine.wingAngleDeg,
                    wingSquish = engine.wingSquish,
                    tiltDeg = if (showIntroOverlay) 0f else engine.bossTiltDeg,
                    teleportScaleX = if (showIntroOverlay) 1f else engine.teleportScaleX,
                    teleportScaleY = if (showIntroOverlay) 1f else engine.teleportScaleY,
                    bossOpacity = if (showIntroOverlay) 1f else engine.bossOpacity,
                    zPosition = if (showIntroOverlay) 0f else engine.bossZPosition,
                    censorCxNorm = if (showIntroOverlay) engine.bossX else engine.censorX,
                    censorCyNorm = if (showIntroOverlay) (0.36f - 0.022f) else engine.censorY,
                    handSpreadFactor = if (showIntroOverlay) 1f else engine.handSpreadFactor,
                    handRaiseLeft = if (showIntroOverlay) 0f else engine.handRaiseLeft,
                    handRaiseRight = if (showIntroOverlay) 0f else engine.handRaiseRight,
                    extraHandsVisible = !showIntroOverlay && engine.extraHandsVisible,
                    multiArmFanIntensity = if (showIntroOverlay) 0f else engine.multiArmFanIntensity,
                    bossPhase = engine.bossPhase,
                    hitFlash = engine.bossHitFlash,
                    attackPulse = engine.attackPulse,
                    depthScale = if (showIntroOverlay) 1f else engine.bossDepthScale,
                    inBackground = !showIntroOverlay && engine.bossInBackground,
                    alive = engine.status != BattlePhaseStatus.VICTORY,
                    isShowcase = hud.status == BattlePhaseStatus.MENU,
                    rig = rig,
                    vfx = vfx
                )
            }

            // Сотни чисто визуальных декоративных клинков от многорукого босса на заднем плане (БЕЗ УРОНА!)
            if (engine.decorativeDaggers.isNotEmpty()) {
                drawDecorativeDaggers(
                    daggers = engine.decorativeDaggers,
                    shakeOffsetX = shakeOffsetX,
                    shakeOffsetY = shakeOffsetY
                )
            }

            // Волны 3 -> 4 -> 5 крутящихся солнечных иголок и лучей (перед боссом, за солнечной сферой)
            engine.solarNeedleWaveState?.let { snw ->
                val sunScale = engine.controlledStarState?.scale ?: 1f
                drawSolarNeedleWave(
                    snw = snw,
                    sunRadiusPx = (size.width * 0.088f * sunScale).coerceAtLeast(10f),
                    shakeOffsetX = shakeOffsetX,
                    shakeOffsetY = shakeOffsetY,
                    elapsed = engine.elapsedSec,
                    vfx = vfx
                )
            }

            // Контролируемая звезда (Солнце в центре карты над головой / под боссом при сжатии)
            engine.controlledStarState?.let { st ->
                drawControlledStar(
                    sx = st.x * size.width + shakeOffsetX,
                    sy = st.y * size.height + shakeOffsetY,
                    scale = st.scale,
                    pressure = st.pressure,
                    elapsed = engine.elapsedSec,
                    vfx = vfx
                )
            }

            // Меч-созвездие в руке (SwordConstellation — звёздные узлы, пауза-блик и длинный клинок света)
            engine.swordState?.let { sw ->
                if (sw.active) {
                    drawSwordConstellation(
                        hx = sw.handX * size.width + shakeOffsetX,
                        hy = sw.handY * size.height + shakeOffsetY,
                        angleRad = sw.angle,
                        slashProgress = sw.slashProgress,
                        slashDir = sw.slashDir,
                        lungePhase = sw.lungePhase,
                        lockAimAngle = sw.lockAimAngle,
                        elapsed = engine.elapsedSec,
                        vfx = vfx
                    )
                }
            }

            // Вращающиеся гигантские удары кулаков (Reality Tear Punches с оригинальным кулаком и ударной волной)
            for (sf in engine.smashFists) {
                drawSmashFistPair(
                    sf = sf,
                    shakeOffsetX = shakeOffsetX,
                    shakeOffsetY = shakeOffsetY,
                    elapsed = engine.elapsedSec,
                    rig = rig,
                    vfx = vfx
                )
            }

            // Темнота и телеграф-вспышка световых слешей (DarknessWithLightSlashes)
            if (engine.darknessOverlay > 0.01f) {
                drawRect(Color.Black.copy(alpha = engine.darknessOverlay.coerceIn(0f, 0.90f)))
            }
            engine.lightSlashBurst?.let { lsb ->
                val fx = lsb.flareX * size.width + shakeOffsetX
                val fy = lsb.flareY * size.height + shakeOffsetY
                val flareW = (size.width * (0.28f + 0.08f * sin(engine.elapsedSec * 24f))).coerceAtLeast(16f)
                vfx.bloomFlare?.let { bf ->
                    rotate(degrees = engine.elapsedSec * 120f, pivot = Offset(fx, fy)) {
                        drawAdditiveSpriteCentered(bf, fx, fy, flareW * 1.45f, alpha = 0.78f, tint = Color(0xFF39C5BB))
                    }
                }
                vfx.starFlare?.let { sf ->
                    rotate(degrees = -engine.elapsedSec * 70f, pivot = Offset(fx, fy)) {
                        drawAdditiveSpriteCentered(sf, fx, fy, flareW * 1.15f, alpha = 0.95f, tint = Color.White)
                    }
                } ?: run {
                    val flareR = (size.width * 0.14f).coerceAtLeast(4f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = 0.85f), Color(0xFF39C5BB).copy(alpha = 0.45f), Color.Transparent),
                            center = Offset(fx, fy),
                            radius = flareR
                        ),
                        radius = flareR,
                        center = Offset(fx, fy),
                        blendMode = BlendMode.Plus
                    )
                }
            }

            // Падающие галактики и телеграфы полос (MomentOfCreation — реальные спрайты Galaxy1/Galaxy2 в 3D-вращении)
            for ((idx, fg) in engine.fallingGalaxies.withIndex()) {
                val gx = fg.x * size.width + shakeOffsetX
                if (!fg.active) {
                    val p = (fg.telegraphTimer / fg.telegraphSec).coerceIn(0f, 1f)
                    drawRect(
                        color = Color(0xFF9D4EDD).copy(alpha = 0.12f + 0.22f * p),
                        topLeft = Offset(gx - size.width * 0.048f, 0f),
                        size = Size(size.width * 0.096f, size.height),
                        blendMode = BlendMode.Plus
                    )
                    drawLine(
                        color = Color(0xFFFFE59E).copy(alpha = 0.45f + 0.50f * p),
                        start = Offset(gx, 0f),
                        end = Offset(gx, size.height),
                        strokeWidth = 2.5f + 3f * p,
                        blendMode = BlendMode.Plus
                    )
                    vfx.starFlare?.let { sf ->
                        drawAdditiveSpriteCentered(sf, gx, size.height * 0.08f, size.width * (0.12f + 0.10f * p), alpha = 0.5f + 0.5f * p, tint = Color(0xFFFFD875))
                    }
                } else {
                    val gy = fg.y * size.height + shakeOffsetY
                    val galW = (size.width * 0.24f).coerceAtLeast(24f)
                    val galaxyTex = if (idx % 2 == 0) vfx.galaxy1 else vfx.galaxy2
                    val tintA = if (idx % 2 == 0) Color(0xFFFF75C3) else Color(0xFF70E4FF)
                    val tintB = if (idx % 2 == 0) Color(0xFFFFE29A) else Color(0xFFC084FC)
                    // Хвост звёздной пыли позади падающей галактики
                    drawLine(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Transparent, tintA.copy(alpha = 0.45f), Color.White.copy(alpha = 0.75f)),
                            startY = (gy - galW * 1.15f),
                            endY = gy
                        ),
                        start = Offset(gx, gy - galW * 1.15f),
                        end = Offset(gx, gy),
                        strokeWidth = galW * 0.22f,
                        cap = StrokeCap.Round,
                        blendMode = BlendMode.Plus
                    )
                    if (galaxyTex != null) {
                        val tiltA = if (idx % 2 == 0) 24f else -24f
                        rotate(degrees = tiltA, pivot = Offset(gx, gy)) {
                            drawScale(scaleX = 1.35f, scaleY = 0.62f, pivot = Offset(gx, gy)) {
                                rotate(degrees = engine.elapsedSec * (if (idx % 2 == 0) 230f else -210f), pivot = Offset(gx, gy)) {
                                    drawAdditiveSpriteCentered(galaxyTex, gx, gy, galW, alpha = 0.96f, tint = tintA)
                                    drawAdditiveSpriteCentered(galaxyTex, gx, gy, galW * 0.72f, alpha = 0.85f, tint = tintB)
                                }
                            }
                        }
                        vfx.starFlare?.let { sf ->
                            drawAdditiveSpriteCentered(sf, gx, gy, galW * 0.78f, alpha = 0.85f, tint = Color.White)
                        }
                    } else {
                        val galR = (size.width * 0.068f).coerceAtLeast(4f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.White, Color(0xFFC084FC), Color(0x443B82F6), Color.Transparent),
                                center = Offset(gx, gy),
                                radius = (galR * 1.8f).coerceAtLeast(4f)
                            ),
                            radius = (galR * 1.8f).coerceAtLeast(4f),
                            center = Offset(gx, gy),
                            blendMode = BlendMode.Plus
                        )
                    }
                }
            }

            // Супер-космический луч (SuperCosmicLaserbeam с магическим кругом CosmicLightCircle)
            engine.superCosmicBeamState?.let { scb ->
                drawSuperCosmicBeam(
                    scb = scb,
                    shakeOffsetX = shakeOffsetX,
                    shakeOffsetY = shakeOffsetY,
                    elapsed = engine.elapsedSec,
                    vfx = vfx
                )
            }

            // Световые сферы игрока
            for (orb in engine.orbs) {
                drawLightOrb(
                    x = orb.x * size.width + shakeOffsetX,
                    y = orb.y * size.height + shakeOffsetY,
                    elapsed = engine.elapsedSec,
                    accent = playerColor,
                    vfx = vfx
                )
            }

            // Ответные лучи от сфер к Божеству
            for (cb in engine.counterBeams) {
                val p = (cb.timer / cb.duration).coerceIn(0f, 1f)
                val alpha = (1f - p).coerceIn(0f, 1f)
                val startPt = Offset(cb.startX * size.width, cb.startY * size.height)
                val endPt = Offset(engine.bossX * size.width, engine.bossY * size.height)
                drawLine(
                    color = playerColor.copy(alpha = alpha * 0.75f),
                    start = startPt,
                    end = endPt,
                    strokeWidth = (20f * (1f - p * 0.55f)).coerceAtLeast(4f),
                    cap = StrokeCap.Round,
                    blendMode = BlendMode.Plus
                )
                drawLine(
                    color = Color.White.copy(alpha = alpha),
                    start = startPt,
                    end = endPt,
                    strokeWidth = (6f * (1f - p * 0.5f)).coerceAtLeast(1.5f),
                    cap = StrokeCap.Round,
                    blendMode = BlendMode.Plus
                )
                vfx.starFlare?.let { sf ->
                    drawAdditiveSpriteCentered(sf, endPt.x, endPt.y, (size.width * 0.16f * alpha).coerceAtLeast(4f), alpha = alpha, tint = playerColor)
                }
            }

            // Боевые бирюзовые полосы-телеграфы клинков под произвольными углами (RealityTearDaggers)
            if (engine.daggerTelegraphLines.isNotEmpty()) {
                drawDaggerTelegraphLines(
                    lines = engine.daggerTelegraphLines,
                    shakeOffsetX = shakeOffsetX,
                    shakeOffsetY = shakeOffsetY,
                    vfx = vfx
                )
            }

            // Остаточные пространственные трещины (ScreenSplitCracks после разрезов реальности)
            if (engine.screenCracks.isNotEmpty()) {
                drawScreenCracks(
                    cracks = engine.screenCracks,
                    shakeOffsetX = shakeOffsetX,
                    shakeOffsetY = shakeOffsetY
                )
            }

            // Лучи-копья, разрезы пространства и световые слеши (HDR BlendMode.Plus + изогнутые катана-разрезы с RGB-расколом)
            for (b in engine.beams) {
                if (b.timer < 0f) continue
                drawBeamHazard(
                    b = b,
                    shakeOffsetX = shakeOffsetX,
                    shakeOffsetY = shakeOffsetY,
                    elapsed = engine.elapsedSec,
                    vfx = vfx
                )
            }

            // Снаряды Божества (с многоцветными конусообразными шлейфами и анимированными спрайтами WotG)
            for (p in engine.projectiles) {
                drawDeityProjectile(
                    p = p,
                    cx = p.x * size.width + shakeOffsetX,
                    cy = p.y * size.height + shakeOffsetY,
                    radiusPx = p.radius * size.width,
                    kind = p.kind,
                    elapsed = engine.elapsedSec + p.age * 2f,
                    shakeOffsetX = shakeOffsetX,
                    shakeOffsetY = shakeOffsetY,
                    vfx = vfx
                )
            }

            // Взрыв сверхновой + ударная волна (от сжатия звезды или детонации Божественной розы)
            engine.supernovaBlastState?.let { sn ->
                drawSupernovaBlast(
                    cx = sn.x * size.width + shakeOffsetX,
                    cy = sn.y * size.height + shakeOffsetY,
                    progress = (sn.timer / sn.duration).coerceIn(0f, 1f),
                    elapsed = engine.elapsedSec,
                    isRoseExplosion = sn.isRoseExplosion,
                    vfx = vfx
                )
            }

            // Частицы (HDR аддитивные искры)
            for (pt in engine.particles) {
                val a = (pt.life / pt.maxLife).coerceIn(0f, 1f)
                val col = when (pt.colorKind) {
                    0 -> Color(0xFFFFE082)
                    1 -> playerColor
                    else -> Color(0xFFFF5277)
                }
                val r = (pt.size * size.width * (0.45f + 0.75f * a)).coerceAtLeast(1.5f)
                drawCircle(
                    color = col.copy(alpha = a * 0.9f),
                    radius = r * 1.7f,
                    center = Offset(pt.x * size.width + shakeOffsetX, pt.y * size.height + shakeOffsetY),
                    blendMode = BlendMode.Plus
                )
                drawCircle(
                    color = Color.White.copy(alpha = a),
                    radius = r * 0.65f,
                    center = Offset(pt.x * size.width + shakeOffsetX, pt.y * size.height + shakeOffsetY),
                    blendMode = BlendMode.Plus
                )
            }

            // Кольца удара по Божеству
            for (ring in engine.hitRings) {
                val p = (ring.timer / ring.duration).coerceIn(0f, 1f)
                val alpha = (1f - p).coerceIn(0f, 1f)
                val radiusPx = (34f + p * 98f)
                val rx = ring.x * size.width + shakeOffsetX
                val ry = ring.y * size.height + shakeOffsetY
                vfx.glowRing?.let { gr ->
                    drawAdditiveSpriteCentered(gr, rx, ry, radiusPx * 2.1f, alpha = alpha * 0.85f, tint = playerColor)
                }
                drawCircle(
                    color = playerColor.copy(alpha = alpha * 0.85f),
                    radius = radiusPx,
                    center = Offset(rx, ry),
                    style = Stroke(width = 4.5f * (1f - p * 0.6f)),
                    blendMode = BlendMode.Plus
                )
            }

            // Всплывающие цифры урона по Божеству
            if (engine.floatingTexts.isNotEmpty()) {
                hitTextPaint.textSize = 18.sp.toPx()
                for (ft in engine.floatingTexts) {
                    val alpha = (ft.life / ft.maxLife).coerceIn(0f, 1f)
                    hitTextPaint.color = android.graphics.Color.argb(
                        (alpha * 255).toInt().coerceIn(0, 255),
                        255,
                        232,
                        140
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        ft.text,
                        ft.x * size.width + shakeOffsetX,
                        ft.y * size.height + shakeOffsetY,
                        hitTextPaint
                    )
                }
            }

            // Выстрелы взгляда и линия прицела (клавиатура и мышь)
            if (engine.status == BattlePhaseStatus.PLAYING) {
                for (shot in engine.gazeShots) {
                    val shotPx = shot.x * size.width
                    val shotPy = shot.y * size.height
                    drawLine(
                        color = playerColor.copy(alpha = 0.88f),
                        start = Offset(shotPx - shot.vx * size.width * 0.035f, shotPy - shot.vy * size.height * 0.035f),
                        end = Offset(shotPx, shotPy),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
                if (keyboardControl) {
                    val aimPx = engine.playerX * size.width
                    val aimPy = engine.playerY * size.height
                    drawLine(
                        color = playerColor.copy(alpha = 0.30f),
                        start = Offset(aimPx, aimPy),
                        end = Offset(
                            aimPx + cos(engine.aimAngle) * size.width * 0.11f,
                            aimPy + sin(engine.aimAngle) * size.height * 0.11f
                        ),
                        strokeWidth = 1.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            // Игрок (светящаяся душа + высококонтрастный обсидиановый контур хитбокса поверх ярких VFX!)
            if (engine.status == BattlePhaseStatus.PLAYING || engine.status == BattlePhaseStatus.PAUSED) {
                val blinkHide = engine.invulnTimer > 0f && ((engine.invulnTimer * 18f).toInt() % 2 == 0)
                if (!blinkHide) {
                    val px = engine.playerX * size.width
                    val py = engine.playerY * size.height
                    val hitR = (engine.playerHitRadius * size.width).coerceAtLeast(3f)
                    val playerGlowR = (hitR * 4.5f).coerceAtLeast(4f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(playerColor.copy(alpha = 0.62f), Color.Transparent),
                            center = Offset(px, py),
                            radius = playerGlowR
                        ),
                        radius = playerGlowR,
                        center = Offset(px, py),
                        blendMode = BlendMode.Plus
                    )
                    // Высококонтрастная тёмная окантовка гарантирует 100% читаемость хитбокса на фоне сверхновых и лучей
                    drawCircle(
                        color = Color(0xEB04060D),
                        radius = hitR * 2.15f,
                        center = Offset(px, py)
                    )
                    drawCircle(
                        color = playerColor,
                        radius = hitR * 1.78f,
                        center = Offset(px, py)
                    )
                    drawCircle(
                        color = Color(0xCC060912),
                        radius = hitR * 1.24f,
                        center = Offset(px, py),
                        style = Stroke(width = 2.2f)
                    )
                    drawCircle(
                        color = Color.White,
                        radius = hitR,
                        center = Offset(px, py)
                    )
                }
            }

            // Вспышка перехода фаз
            if (engine.phaseTransitionFlash > 0f) {
                drawRect(
                    color = Color.White.copy(alpha = (engine.phaseTransitionFlash * 0.55f).coerceIn(0f, 0.7f))
                )
            }

            // Красная вспышка при потере здоровья игроком
            if (engine.playerHitFlash > 0f) {
                drawRect(
                    color = Color(0xFFFF2A5F).copy(alpha = (engine.playerHitFlash * 0.30f).coerceIn(0f, 0.35f))
                )
            }

            // Глитч-полосы ложного вылета
            if (engine.fakeCrashTimer > 0f) {
                drawRect(Color(0xEE020205))
                val sliceCount = 12
                for (s in 0 until sliceCount) {
                    val sy = ((sin(engine.elapsedSec * 41f + s * 7.3f) * 0.5f + 0.5f) * size.height)
                    val sh = 6f + (s % 4) * 9f
                    val barCol = if (s % 2 == 0) Color(0xAAFF2A5F) else Color(0xAA39C5BB)
                    drawRect(
                        color = barCol,
                        topLeft = Offset(0f, sy),
                        size = Size(size.width, sh)
                    )
                }
            }

            // Раскол экрана на осколки и финальная вспышка (Этап 4 анимации смерти)
            engine.deathAnimationState?.let { da ->
                if (da.screenShattered) {
                    drawDeathShatterOverlay(
                        da = da,
                        shakeOffsetX = shakeOffsetX,
                        shakeOffsetY = shakeOffsetY
                    )
                }
            }

            // Передний план интро (сигил над лесом -> звезда -> трещина реальности с руками -> кино-полосы)
            engine.introAnimationState?.let { ia ->
                if (ia.stage == 1 || ia.stormSkyAlpha > 0.01f || ia.seamAlpha > 0.01f || ia.seamHands.isNotEmpty() || ia.starFlareScale > 0.01f || ia.portalGlowAlpha > 0.01f || ia.slashArcAlpha > 0.01f) {
                    drawIntroForegroundStage(
                        ia = ia,
                        elapsed = animClock,
                        shakeOffsetX = shakeOffsetX,
                        shakeOffsetY = shakeOffsetY,
                        rig = rig,
                        vfx = vfx
                    )
                }
                if (ia.letterboxProgress > 0.01f) {
                    drawIntroDiagonalCinemaBars(progress = ia.letterboxProgress)
                }
                if (ia.whiteFlash > 0.005f) {
                    drawRect(Color.White.copy(alpha = ia.whiteFlash.coerceIn(0f, 1f)))
                }
            }
        }

        // Кинематографичные наклонные титры интро и кнопка «Пропустить»
        if (hud.status == BattlePhaseStatus.INTRO_ANIMATION) {
            if (hud.introTitleCardAlpha > 0.01f) {
                val slideIn = hud.introTitleCardSlide.coerceIn(0f, 1f)
                val slideOut = (hud.introTitleCardSlide - 1f).coerceIn(0f, 1f)
                val leftShift = if (hud.introTitleCardSlide <= 1f) {
                    -(1f - slideIn) * 320f
                } else {
                    -slideOut * 360f
                }
                val rightShift = if (hud.introTitleCardSlide <= 1f) {
                    (1f - slideIn) * 320f
                } else {
                    slideOut * 360f
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    // Верхне-левая наклонная титульная плашка босса (поверх верхней кино-полосы)
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 12.dp, top = 34.dp)
                            .graphicsLayer {
                                rotationZ = -11.5f
                                alpha = hud.introTitleCardAlpha
                                translationX = leftShift
                            }
                    ) {
                        CrimsonGlowOutlinedText(
                            text = "Безымянное Б▓ж░ство",
                            fontSize = 22.sp,
                            strokeWidthPx = 9.5f,
                            letterSpacing = 0.6.sp
                        )
                    }

                    // Нижне-правая наклонная музыкальная плашка (поверх нижней кино-полосы)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 14.dp, bottom = 38.dp)
                            .graphicsLayer {
                                rotationZ = -11.5f
                                alpha = hud.introTitleCardAlpha
                                translationX = rightShift
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = Color(0xFFFF2424),
                                modifier = Modifier.size(40.dp)
                            )
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        Column(horizontalAlignment = Alignment.Start) {
                            CrimsonGlowOutlinedText(
                                text = "TWISTED GARDEN",
                                fontSize = 19.sp,
                                strokeWidthPx = 8.5f,
                                letterSpacing = 0.9.sp
                            )
                            CrimsonGlowOutlinedText(
                                text = "- ENNWAY x Heart Plus Up",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                strokeWidthPx = 6.5f,
                                letterSpacing = 0.4.sp
                            )
                        }
                    }
                }
            }

            if (hud.introTimer >= 0.35f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0x78101420),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.26f)),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                val events = engine.skipIntroAnimation()
                                events.forEach { audioManager.handleEvent(it) }
                                audioManager.startOrSwitchBgm(bossPhase = 1)
                                hud = engine.toHudSnapshot()
                            }
                    ) {
                        Text(
                            text = "Пропустить",
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        // Оверлей поздравления и кнопка пропуска анимации смерти (при повторных прохождениях)
        if (hud.status == BattlePhaseStatus.DEATH_ANIMATION) {
            if (hud.deathCongratulatoryAlpha > 0.01f) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .padding(horizontal = 28.dp)
                            .graphicsLayer { alpha = hud.deathCongratulatoryAlpha }
                    ) {
                        Text(
                            text = "ТЫ ПРОШЁЛ ИСПЫТАНИЕ.",
                            color = Color(0xFFFFE8A3),
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 2.0.sp,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Можешь гордиться собой.",
                            color = Color(0xFFD8E0F2),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            if (stats.victories > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0x66121622),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                val events = engine.skipDeathAnimation()
                                for (ev in events) {
                                    audioManager.handleEvent(ev)
                                    if (ev == EngineEvent.VICTORY && !victoryRecordedRun) {
                                        victoryRecordedRun = true
                                        audioManager.stopBgm()
                                        val (updatedStats, rank) = NamelessDeityStatsStore.recordVictory(
                                            context = context,
                                            difficulty = engine.difficulty,
                                            elapsedSec = engine.elapsedSec,
                                            hitsTaken = engine.hitsTaken
                                        )
                                        stats = updatedStats
                                        victoryRank = rank
                                        onUnlockGlitchTheme()
                                    }
                                }
                                hud = engine.toHudSnapshot()
                            }
                    ) {
                        Text(
                            text = "Пропустить",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        // Ложное окно системного вылета (3-я фаза)
        if (hud.fakeCrashDialogVisible) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF14151B),
                    border = BorderStroke(1.dp, Color(0xFFFF4D6D)),
                    modifier = Modifier.padding(28.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = Color(0xFFFF4D6D),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "BakaBacker — SYSTEM FAULT",
                                color = Color(0xFFFF6B86),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                        Text(
                            text = "FATAL ERROR: NAMELESS_RENDERER_OVERRUN\n" +
                                "0xDE17Y::CENSOR_CORE rejected mortal frame.\n" +
                                "Recovering divine thread...",
                            color = Color(0xFFD8DCE6),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp
                        )
                    }
                }
            }
        }

        // Боевой HUD (при активном бое / паузе)
        if (hud.status == BattlePhaseStatus.PLAYING || hud.status == BattlePhaseStatus.PAUSED) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "БЕЗЫМЯННОЕ Б▓Ж░СТВО",
                                color = Color(0xFFFFE59E),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.1.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "ФАЗА ${hud.bossPhase} • ${hud.bossHp.roundToInt()}%",
                                color = when (hud.bossPhase) {
                                    1 -> Color(0xFFFFE082)
                                    2 -> Color(0xFFD6BCFA)
                                    else -> Color(0xFFFF85A1)
                                },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        // Полоса HP Божества с метками фаз 65% и 25% и вспышкой попадания
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(12.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xAA171A26))
                        ) {
                            val hpFrac = (hud.bossHp / 100f).coerceIn(0f, 1f)
                            val hpBrush = when {
                                hud.bossHitFlashing -> Brush.horizontalGradient(listOf(Color.White, Color(0xFFFFF7D6)))
                                hud.bossPhase == 1 -> Brush.horizontalGradient(listOf(Color(0xFFFFC857), Color(0xFFFFF1B8)))
                                hud.bossPhase == 2 -> Brush.horizontalGradient(listOf(Color(0xFF9F7AEA), Color(0xFFFFD875)))
                                else -> Brush.horizontalGradient(listOf(Color(0xFFFF3864), Color(0xFFFFFFFF)))
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(hpFrac)
                                    .fillMaxHeight()
                                    .background(hpBrush)
                            )
                            Box(
                                modifier = Modifier.fillMaxWidth(0.30f).fillMaxHeight(),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Box(Modifier.width(1.5.dp).fillMaxHeight().background(Color.Black.copy(alpha = 0.55f)))
                            }
                            Box(
                                modifier = Modifier.fillMaxWidth(0.65f).fillMaxHeight(),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Box(Modifier.width(1.5.dp).fillMaxHeight().background(Color.Black.copy(alpha = 0.55f)))
                            }
                        }
                    }

                    Spacer(Modifier.width(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(
                            onClick = { soundEnabled = !soundEnabled },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = if (soundEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                                contentDescription = "Звук",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = { hapticsEnabled = !hapticsEnabled },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Vibration,
                                contentDescription = "Вибрация",
                                tint = if (hapticsEnabled) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.35f),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                if (hud.status == BattlePhaseStatus.VICTORY) {
                                    triggerPoshelNaherKickout()
                                } else {
                                    beginBattle(selectedDifficulty)
                                }
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Начать заново",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                if (engine.status == BattlePhaseStatus.PLAYING) {
                                    engine.pause()
                                    audioManager.pauseBgm()
                                } else {
                                    engine.resume()
                                    audioManager.resumeBgm(engine.bossPhase)
                                }
                                hud = engine.toHudSnapshot()
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = if (hud.status == BattlePhaseStatus.PAUSED) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = "Пауза",
                                tint = Color.White,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Здоровье игрока (сердечки + числовое значение)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        repeat(hud.difficulty.maxHp) { idx ->
                            val alive = idx < hud.playerHp
                            Icon(
                                imageVector = if (alive) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = null,
                                tint = if (alive) Color(0xFFFF4D6D) else Color.White.copy(alpha = 0.28f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "${hud.playerHp}/${hud.difficulty.maxHp}",
                            color = Color.White.copy(alpha = 0.85f),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = formatBattleTime(hud.elapsedDisplaySec.toFloat()),
                        color = Color.White.copy(alpha = 0.8f),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                }

                if (keyboardControl) {
                    GameKeyHints(
                        hints = listOf("WASD" to "движение", "ЛКМ" to "огонь", "Пробел" to "рывок", "P" to "пауза"),
                        capColor = Color(0xFF121622),
                        borderColor = Color(0x33FFFFFF),
                        textColor = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }

                AnimatedVisibility(
                    visible = hud.quoteVisible,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Text(
                        text = "«${hud.activeQuote}»",
                        color = Color(0xFFFFECC2),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                    )
                }
            }
        }

        // Стартовое меню перед боем
        if (hud.status == BattlePhaseStatus.MENU && !showIntroOverlay) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = ::quitToPlayer) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Выйти",
                            tint = Color.White
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0x33FFD875),
                        border = BorderStroke(1.dp, Color(0x66FFD875))
                    ) {
                        Text(
                            text = "СЕКРЕТНОЕ ИСПЫТАНИЕ",
                            color = Color(0xFFFFE4A1),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { showIntroOverlay = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = "Интро и авторы",
                            tint = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                Text(
                    text = "БЕЗЫМЯННОЕ Б▓Ж░СТВО",
                    color = Color(0xFFFFF1C7),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.4.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Води пальцем, уклоняйся от атак и подбирай сияющие сферы света — каждая сфера бьёт в Б▓ж░ство.",
                    color = Color(0xFFB8C0D6),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(16.dp))

                NamelessDeityDifficulty.entries.forEach { diff ->
                    val chosen = selectedDifficulty == diff
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (chosen) playerColor.copy(alpha = 0.18f) else Color(0xAA10131F),
                        border = BorderStroke(
                            width = if (chosen) 1.5.dp else 1.dp,
                            color = if (chosen) playerColor else Color(0x33FFFFFF)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { selectedDifficulty = diff }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (diff == NamelessDeityDifficulty.TRIAL) Icons.Rounded.Shield else Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = if (chosen) playerColor else Color(0xFFFFD875),
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(diff.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(diff.subtitle, color = Color(0xFFA7B0C6), fontSize = 12.sp)
                            }
                            if (chosen) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = playerColor, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }

                if (stats.attempts > 0) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0x88111522),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Попыток: ${stats.attempts} • Побед: ${stats.victories}",
                                color = Color(0xFFBCC4D9),
                                fontSize = 12.sp
                            )
                            val badgeText = buildString {
                                if (stats.bestRank.isNotBlank()) append("Ранг ${stats.bestRank}")
                                if (stats.bestTimeSec > 0f) {
                                    if (isNotEmpty()) append(" • ")
                                    append(formatBattleTime(stats.bestTimeSec))
                                }
                                if (stats.noHitCleared) append(" ★ NO-HIT")
                            }
                            if (badgeText.isNotBlank()) {
                                Text(
                                    text = badgeText,
                                    color = Color(0xFFFFD875),
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                Button(
                    onClick = { beginBattle(selectedDifficulty) },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = playerColor,
                        contentColor = Color(0xFF0A0D12)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Text("Принять испытание", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }
        }

        // Кинематографичное интро при первой встрече (авторы + явление Божества)
        if (showIntroOverlay && hud.status == BattlePhaseStatus.MENU) {
            NamelessDeityIntroOverlay(
                step = introStep,
                accentColor = playerColor,
                onSkip = {
                    stats = NamelessDeityStatsStore.markIntroSeen(context)
                    showIntroOverlay = false
                }
            )
        }

        // Оверлей Паузы
        if (hud.status == BattlePhaseStatus.PAUSED) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xBB05060C)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color(0xFF121622),
                    border = BorderStroke(1.dp, Color(0x33FFFFFF)),
                    modifier = Modifier.padding(28.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("ПАУЗА", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Button(
                            onClick = {
                                engine.resume()
                                audioManager.resumeBgm(engine.bossPhase)
                                hud = engine.toHudSnapshot()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Продолжить") }
                        OutlinedButton(
                            onClick = ::quitToPlayer,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Выйти в плеер") }
                    }
                }
            }
        }

        // Оверлей Поражения / Победы
        if (hud.status == BattlePhaseStatus.DEFEAT || hud.status == BattlePhaseStatus.VICTORY) {
            val isVictory = hud.status == BattlePhaseStatus.VICTORY
            val noHitThisRun = isVictory && (hud.hitsTaken == 0 || hud.difficulty == NamelessDeityDifficulty.ABSOLUTE)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC04050B)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF10131F),
                    border = BorderStroke(
                        width = 1.5.dp,
                        color = if (isVictory) Color(0xAAFFD875) else Color(0xAAFF4D6D)
                    ),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (isVictory) "ИСПЫТАНИЕ ПРОЙДЕНО" else "СВЕТ ПОГАС",
                            color = if (isVictory) Color(0xFFFFE59E) else Color(0xFFFF6B86),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 19.sp,
                            letterSpacing = 1.1.sp
                        )
                        Text(
                            text = "«${hud.activeQuote}»",
                            color = Color(0xFFDCE2F2),
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )

                        if (isVictory) {
                            Text(
                                text = victoryRank,
                                color = Color(0xFFFFD875),
                                fontSize = 52.sp,
                                fontWeight = FontWeight.Black
                            )
                            if (noHitThisRun) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color(0x33FFD875),
                                    border = BorderStroke(1.dp, Color(0xAAFFD875))
                                ) {
                                    Text(
                                        text = "★ АБСОЛЮТ • NO-HIT ★",
                                        color = Color(0xFFFFE8A3),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Время: ${formatBattleTime(hud.elapsedExactSec)} • Лучшее: ${formatBattleTime(stats.bestTimeSec)}\nПопыток всего: ${stats.attempts}",
                                color = Color(0xFFAAB4CE),
                                fontSize = 12.5.sp,
                                textAlign = TextAlign.Center
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0x2600F5FF),
                                border = BorderStroke(1.dp, Color(0x9900F5FF)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onActivateGlitchTheme() }
                            ) {
                                Text(
                                    text = if (appTheme == AppTheme.GLITCH) {
                                        "★ ТЕМА G L I T C H АКТИВНА ★"
                                    } else {
                                        "★ НАГРАДА: ВКЛЮЧИТЬ ТЕМУ G L I T C H ★"
                                    },
                                    color = Color(0xFF70F8FF),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 11.5.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        } else {
                            Text(
                                text = "Осталось HP босса: ${hud.bossHp.roundToInt()}% • Попытка #${stats.attempts}",
                                color = Color(0xFFAAB4CE),
                                fontSize = 13.sp
                            )
                        }

                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = {
                                if (isVictory) {
                                    triggerPoshelNaherKickout()
                                } else {
                                    beginBattle(selectedDifficulty)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = playerColor,
                                contentColor = Color(0xFF0A0D12)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Реванш", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = ::quitToPlayer,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Выйти в плеер") }
                    }
                }
            }
        }

        // Полноэкранный глитч-импакт «ПОШЁЛ НАХЕР!» при нажатии на рестарт после победы
        if (isPoshelNaherKickoutActive) {
            val jitterX = remember(kickoutAnimTick) { ((kickoutAnimTick * 37) % 19 - 9).toFloat() }
            val flashAlpha = ((1f - kickoutAnimTick / 12f).coerceIn(0f, 1f)) * 0.75f
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xF206030A)),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    for (b in 0 until 10) {
                        val seed = (kickoutAnimTick * 97 + b * 131) and 0x7FFF
                        val y = ((seed % 1000) / 1000f) * h
                        val barH = 4f + (seed % 26)
                        val col = if (b % 2 == 0) Color(0xFFFF1E56) else Color(0xFF00F5FF)
                        drawRect(
                            color = col.copy(alpha = 0.34f),
                            topLeft = Offset(0f, y),
                            size = Size(w, barH),
                            blendMode = BlendMode.Plus
                        )
                    }
                    if (flashAlpha > 0.01f) {
                        drawRect(Color.White.copy(alpha = flashAlpha))
                    }
                }
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "ПОШЁЛ НАХЕР!",
                        color = Color(0xFF00F5FF).copy(alpha = 0.85f),
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Black,
                        textAlign = TextAlign.Center,
                        letterSpacing = 2.sp,
                        modifier = Modifier.padding(start = (10f + jitterX.coerceAtLeast(0f)).dp, top = 4.dp)
                    )
                    Text(
                        text = "ПОШЁЛ НАХЕР!",
                        color = Color(0xFFFF1E56).copy(alpha = 0.88f),
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Black,
                        textAlign = TextAlign.Center,
                        letterSpacing = 2.sp,
                        modifier = Modifier.padding(end = (10f + (-jitterX).coerceAtLeast(0f)).dp, bottom = 4.dp)
                    )
                    CrimsonGlowOutlinedText(
                        text = "ПОШЁЛ НАХЕР!",
                        fontSize = 38.sp,
                        strokeWidthPx = 14f,
                        letterSpacing = 2.sp
                    )
                }
            }
        }
    }
}

private fun formatBattleTime(sec: Float): String {
    val totalSec = sec.coerceAtLeast(0f).toInt()
    val m = totalSec / 60
    val s = totalSec % 60
    return String.format(Locale.US, "%02d:%02d", m, s)
}

private fun DrawScope.drawCosmicBackdrop(
    stars: List<StarBackdropDot>,
    elapsed: Float,
    bossPhase: Int,
    relativeDarkening: Float = 0f,
    kaleidoscopeIntensity: Float = 0f,
    blackHole: NamelessDeityEngine.BlackHoleState? = null
) {
    val topCol = when (bossPhase) {
        1 -> Color(0xFF141122)
        2 -> Color(0xFF0C081F)
        else -> Color(0xFF1B070E)
    }
    val bottomCol = when (bossPhase) {
        1 -> Color(0xFF050711)
        2 -> Color(0xFF03040D)
        else -> Color(0xFF040307)
    }
    drawRect(Brush.verticalGradient(listOf(topCol, bottomCol)))

    val nebulaColor = when (bossPhase) {
        1 -> Color(0x28FFD57E)
        2 -> Color(0x308D5BFF)
        else -> Color(0x30FF2A5F)
    }
    val nebulaRadius = (size.width * 0.72f).coerceAtLeast(2f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(nebulaColor, Color.Transparent),
            center = Offset(size.width * 0.5f, size.height * 0.24f),
            radius = nebulaRadius
        ),
        radius = nebulaRadius,
        center = Offset(size.width * 0.5f, size.height * 0.24f)
    )

    if (kaleidoscopeIntensity > 0.02f) {
        val kCx = size.width * 0.5f
        val kCy = size.height * 0.34f
        val petalCount = 8
        for (k in 0 until petalCount) {
            val a = elapsed * 0.55f + k * (2f * PI.toFloat() / petalCount)
            val rx = kCx + cos(a) * size.width * 0.28f
            val ry = kCy + sin(a) * size.width * 0.28f
            drawCircle(
                color = Color(0xFF9F7AEA).copy(alpha = 0.09f * kaleidoscopeIntensity),
                radius = (size.width * 0.24f).coerceAtLeast(2f),
                center = Offset(rx, ry),
                style = Stroke(width = 2f)
            )
        }
    }

    // Гравитационное линзирование звёзд и искривление пространства вокруг Чёрной дыры
    val bhX = (blackHole?.x ?: 0.5f) * size.width
    val bhY = (blackHole?.y ?: 0.5f) * size.height
    val bhStrength = if (blackHole != null) {
        val prog = (blackHole.timer / blackHole.duration.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
        when {
            prog < 0.10f -> prog / 0.10f
            else -> 1f
        }
    } else 0f

    if (bhStrength > 0.02f) {
        // Искривлённые гравитационные волны-линзы пространства-времени
        for (ring in 0 until 5) {
            val phase = 1f - ((elapsed * 0.95f + ring * 0.20f) % 1f)
            val waveR = (size.width * (0.14f + phase * 0.62f)).coerceAtLeast(4f)
            val waveAlpha = sin(phase * PI.toFloat()) * 0.22f * bhStrength
            val wobble = sin(elapsed * 3.4f + ring * 1.3f) * 0.08f
            rotate(degrees = elapsed * 24f + ring * 38f, pivot = Offset(bhX, bhY)) {
                drawScale(scaleX = 1f + wobble, scaleY = 1f - wobble, pivot = Offset(bhX, bhY)) {
                    drawCircle(
                        color = Color(0xFFFF9B54).copy(alpha = waveAlpha),
                        radius = waveR,
                        center = Offset(bhX, bhY),
                        style = Stroke(width = (3.5f * (1f - phase * 0.5f)).coerceAtLeast(1.2f)),
                        blendMode = BlendMode.Plus
                    )
                }
            }
        }
        // Спирально закручивающиеся силовые линии искажённого пространства
        for (m in 0 until 8) {
            val baseAng = m * (2f * PI.toFloat() / 8f) + elapsed * 0.45f
            val warpPath = Path().apply {
                for (step in 0..8) {
                    val f = step / 8f
                    val dist = size.width * (0.11f + f * 0.55f)
                    val twist = baseAng + (1f - f).pow(1.6f) * 1.45f
                    val px = bhX + cos(twist) * dist
                    val py = bhY + sin(twist) * dist
                    if (step == 0) moveTo(px, py) else lineTo(px, py)
                }
            }
            drawPath(
                path = warpPath,
                color = Color(0xFF9D4EDD).copy(alpha = 0.14f * bhStrength),
                style = Stroke(width = 2.0f),
                blendMode = BlendMode.Plus
            )
        }
    }

    for (st in stars) {
        val rawY = ((st.yFrac + elapsed * st.speed) % 1f) * size.height
        val rawX = st.xFrac * size.width
        val starAlpha = (st.alpha * (1f - relativeDarkening * 0.60f)).coerceIn(0.05f, 1f)
        if (bhStrength > 0.02f) {
            val dx = rawX - bhX
            val dy = rawY - bhY
            val dist = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
            val lensZone = size.width * 0.55f
            if (dist < lensZone) {
                val factor = ((1f - dist / lensZone).pow(1.5f)) * bhStrength
                val ang = atan2(dy, dx)
                // Тангенциальный изгиб (кольцо Эйнштейна) + радиальное затягивание
                val warpedAng = ang + factor * 0.72f
                val warpedDist = (dist * (1f - factor * 0.24f)).coerceAtLeast(size.width * 0.115f)
                val wx = bhX + cos(warpedAng) * warpedDist
                val wy = bhY + sin(warpedAng) * warpedDist
                val streakLen = (factor * 24f).coerceAtLeast(2f)
                val tx = -sin(warpedAng) * streakLen
                val ty = cos(warpedAng) * streakLen
                drawLine(
                    color = lerp(Color.White, Color(0xFFFFCE73), factor).copy(alpha = (starAlpha + 0.25f * factor).coerceIn(0f, 1f)),
                    start = Offset(wx - tx * 0.5f, wy - ty * 0.5f),
                    end = Offset(wx + tx * 0.5f, wy + ty * 0.5f),
                    strokeWidth = (st.radius * (1f + factor * 0.8f)).coerceAtLeast(1.2f),
                    cap = StrokeCap.Round,
                    blendMode = BlendMode.Plus
                )
            } else {
                drawCircle(color = Color.White.copy(alpha = starAlpha), radius = st.radius, center = Offset(rawX, rawY))
            }
        } else {
            drawCircle(
                color = Color.White.copy(alpha = starAlpha),
                radius = st.radius,
                center = Offset(rawX, rawY)
            )
        }
    }

    if (relativeDarkening > 0.01f) {
        drawRect(Color.Black.copy(alpha = (relativeDarkening * 0.72f).coerceIn(0f, 0.80f)))
    }
}

private data class NamelessDeityRig(
    val wing: ImageBitmap?,
    val wheel: ImageBitmap?,
    val blossom: ImageBitmap?,
    val vines: ImageBitmap?,
    val flower: ImageBitmap?,
    val body: ImageBitmap?,
    val arm: ImageBitmap?,
    val forearm: ImageBitmap?,
    val hand: ImageBitmap?
) {
    val isReady: Boolean
        get() = body != null && wing != null
}

private data class NamelessDeityVfxAssets(
    val bloomFlare: ImageBitmap?,
    val starFlare: ImageBitmap?,
    val glowRing: ImageBitmap?,
    val arcingStarburst: ImageBitmap?,
    val starburst: ImageBitmap?,
    val lightDagger: ImageBitmap?,
    val lightDaggerBloom: ImageBitmap?,
    val magicCircle: ImageBitmap?,
    val magicCircleCenter: ImageBitmap?,
    val fist: ImageBitmap?,
    val slashTelegraph: ImageBitmap?,
    val streakBloom: ImageBitmap?,
    val divineRose: ImageBitmap?,
    val galaxy1: ImageBitmap?,
    val galaxy2: ImageBitmap?,
    val palm: ImageBitmap? = null
)

private fun DrawScope.drawSpriteCentered(
    image: ImageBitmap,
    centerX: Float,
    centerY: Float,
    targetWidth: Float,
    alpha: Float = 1f,
    colorFilter: ColorFilter? = null
) {
    val w = targetWidth.roundToInt().coerceAtLeast(2)
    val aspect = image.height.toFloat() / image.width.coerceAtLeast(1).toFloat()
    val h = (w * aspect).roundToInt().coerceAtLeast(2)
    drawImage(
        image = image,
        dstOffset = IntOffset((centerX - w * 0.5f).roundToInt(), (centerY - h * 0.5f).roundToInt()),
        dstSize = IntSize(w, h),
        alpha = alpha.coerceIn(0f, 1f),
        colorFilter = colorFilter
    )
}

private fun DrawScope.drawAdditiveSpriteCentered(
    image: ImageBitmap,
    centerX: Float,
    centerY: Float,
    widthPx: Float,
    heightPx: Float = -1f,
    alpha: Float = 1f,
    tint: Color = Color.White
) {
    val a = alpha.coerceIn(0f, 1f)
    if (a <= 0.005f || widthPx < 1.5f) return
    val w = widthPx.roundToInt().coerceAtLeast(2)
    val h = if (heightPx > 0f) {
        heightPx.roundToInt().coerceAtLeast(2)
    } else {
        (w * (image.height.toFloat() / image.width.coerceAtLeast(1).toFloat())).roundToInt().coerceAtLeast(2)
    }
    drawImage(
        image = image,
        dstOffset = IntOffset((centerX - w * 0.5f).roundToInt(), (centerY - h * 0.5f).roundToInt()),
        dstSize = IntSize(w, h),
        alpha = 1f,
        colorFilter = ColorFilter.tint(tint.copy(alpha = (tint.alpha * a).coerceIn(0f, 1f)), BlendMode.Modulate),
        blendMode = BlendMode.Plus
    )
}

private fun DrawScope.drawSpriteSheetFrameCentered(
    image: ImageBitmap,
    frameIndex: Int,
    totalFrames: Int,
    centerX: Float,
    centerY: Float,
    targetWidth: Float,
    alpha: Float = 1f,
    tint: Color? = null,
    additive: Boolean = false
) {
    val a = alpha.coerceIn(0f, 1f)
    if (a <= 0.005f || totalFrames <= 0 || targetWidth < 1.5f) return
    val frameH = (image.height / totalFrames).coerceAtLeast(1)
    val clampedFrame = frameIndex.coerceIn(0, totalFrames - 1)
    val w = targetWidth.roundToInt().coerceAtLeast(2)
    val h = (w * (frameH.toFloat() / image.width.coerceAtLeast(1).toFloat())).roundToInt().coerceAtLeast(2)
    val cf = if (tint != null) {
        ColorFilter.tint(tint.copy(alpha = (tint.alpha * a).coerceIn(0f, 1f)), BlendMode.Modulate)
    } else null
    drawImage(
        image = image,
        srcOffset = IntOffset(0, clampedFrame * frameH),
        srcSize = IntSize(image.width.coerceAtLeast(1), frameH),
        dstOffset = IntOffset((centerX - w * 0.5f).roundToInt(), (centerY - h * 0.5f).roundToInt()),
        dstSize = IntSize(w, h),
        alpha = if (tint != null) 1f else a,
        colorFilter = cf,
        blendMode = if (additive) BlendMode.Plus else BlendMode.SrcOver
    )
}

private fun DrawScope.drawFourPointStarBackdrop(
    cx: Float,
    cy: Float,
    radiusX: Float,
    radiusY: Float,
    coreR: Float,
    alpha: Float,
    glowColor: Color
) {
    val starPath = Path().apply {
        moveTo(cx, cy - radiusY)
        lineTo(cx + coreR, cy - coreR)
        lineTo(cx + radiusX, cy)
        lineTo(cx + coreR, cy + coreR)
        lineTo(cx, cy + radiusY)
        lineTo(cx - coreR, cy + coreR)
        lineTo(cx - radiusX, cy)
        lineTo(cx - coreR, cy - coreR)
        close()
    }
    drawPath(starPath, color = Color(0xFFF5F7FF).copy(alpha = 0.86f * alpha))
    drawPath(starPath, color = glowColor.copy(alpha = 0.55f * alpha), style = Stroke(width = 4f))
}

private fun DrawScope.drawSpriteAnchored(
    image: ImageBitmap,
    anchorX: Float,
    anchorY: Float,
    pivotU: Float,
    pivotV: Float,
    targetWidth: Float,
    rotationDeg: Float,
    alpha: Float = 1f,
    colorFilter: ColorFilter? = null
) {
    val a = alpha.coerceIn(0f, 1f)
    if (a <= 0.005f || targetWidth < 1.5f) return
    val w = targetWidth.roundToInt().coerceIn(2, 4096)
    val aspect = image.height.toFloat() / image.width.coerceAtLeast(1).toFloat()
    val h = (w * aspect).roundToInt().coerceIn(2, 4096)
    rotate(degrees = rotationDeg, pivot = Offset(anchorX, anchorY)) {
        drawImage(
            image = image,
            dstOffset = IntOffset((anchorX - w * pivotU).roundToInt(), (anchorY - h * pivotV).roundToInt()),
            dstSize = IntSize(w, h),
            alpha = a,
            colorFilter = colorFilter
        )
    }
}

private fun DrawScope.drawNamelessDeity(
    cx: Float,
    cy: Float,
    elapsed: Float,
    wingAngleDeg: Float,
    wingSquish: Float,
    tiltDeg: Float,
    teleportScaleX: Float,
    teleportScaleY: Float,
    bossOpacity: Float,
    zPosition: Float,
    censorCxNorm: Float,
    censorCyNorm: Float,
    handSpreadFactor: Float,
    handRaiseLeft: Float,
    handRaiseRight: Float,
    extraHandsVisible: Boolean,
    multiArmFanIntensity: Float = 0f,
    bossPhase: Int,
    hitFlash: Float,
    attackPulse: Float,
    depthScale: Float,
    inBackground: Boolean,
    alive: Boolean,
    isShowcase: Boolean,
    rig: NamelessDeityRig,
    vfx: NamelessDeityVfxAssets
) {
    if (bossOpacity <= 0.01f || teleportScaleX <= 0.01f || teleportScaleY <= 0.01f) return

    val scale = (if (alive) 1f else 0.72f) * depthScale
    val primaryGlow = when {
        hitFlash > 0.2f -> Color.White
        bossPhase == 1 -> Color(0xFFFFDC82)
        bossPhase == 2 -> Color(0xFFC59BFF)
        else -> Color(0xFFFF4D73)
    }
    val depthDarken = ((zPosition - 0.8f) / 4.5f).coerceIn(0f, 0.52f)
    val depthTint = if (depthDarken > 0.02f) {
        ColorFilter.tint(Color(0xFF8D605C).copy(alpha = depthDarken), BlendMode.SrcAtop)
    } else null

    val lift = ((wingAngleDeg + 150f) / 175f).coerceIn(0f, 1f)

    if (rig.isReady) {
        val bodyW = size.width * (if (isShowcase) 0.24f else 0.19f) * scale
        val bodyBobY = cy + sin(elapsed * 2.2f) * (bodyW * 0.022f) + (lift - 0.5f) * (bodyW * 0.055f)
        val masterAlpha = (if (alive) 1f else 0.65f) * (if (inBackground) 0.76f else 1f) * bossOpacity.coerceIn(0f, 1f)
        val starPulse = 1f + 0.04f * sin(elapsed * 2.6f)

        drawScale(scaleX = teleportScaleX, scaleY = teleportScaleY, pivot = Offset(cx, bodyBobY)) {
            rotate(degrees = tiltDeg, pivot = Offset(cx, bodyBobY)) {
                // 1. Божественное HDR-сияние и большая 4-лучевая звезда позади всего силуэта
                val starGlowR = (bodyW * 1.55f).coerceAtLeast(2f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.36f * masterAlpha), primaryGlow.copy(alpha = 0.20f * masterAlpha), Color.Transparent),
                        center = Offset(cx, bodyBobY),
                        radius = starGlowR
                    ),
                    radius = starGlowR,
                    center = Offset(cx, bodyBobY),
                    blendMode = BlendMode.Plus
                )
                vfx.bloomFlare?.let { bf ->
                    rotate(degrees = elapsed * 14f, pivot = Offset(cx, bodyBobY)) {
                        drawAdditiveSpriteCentered(
                            image = bf,
                            centerX = cx,
                            centerY = bodyBobY,
                            widthPx = bodyW * (2.6f + attackPulse * 0.45f) * starPulse,
                            alpha = (0.36f + attackPulse * 0.22f) * masterAlpha,
                            tint = primaryGlow
                        )
                    }
                }
                vfx.glowRing?.let { gr ->
                    drawAdditiveSpriteCentered(
                        image = gr,
                        centerX = cx,
                        centerY = bodyBobY,
                        widthPx = bodyW * 2.15f * starPulse,
                        alpha = 0.26f * masterAlpha,
                        tint = Color(0xFFFFF1D0)
                    )
                }
                drawFourPointStarBackdrop(
                    cx = cx,
                    cy = bodyBobY + bodyW * 0.05f,
                    radiusX = bodyW * 1.95f * starPulse,
                    radiusY = bodyW * 2.15f * starPulse,
                    coreR = bodyW * 0.22f,
                    alpha = masterAlpha,
                    glowColor = primaryGlow
                )

                // 2. Золотое колесо сверху (плавно вращается)
                rig.wheel?.let { wheel ->
                    val wheelSpeed = when (bossPhase) {
                        1 -> 26f
                        2 -> -44f
                        else -> 76f
                    }
                    val wheelY = bodyBobY - bodyW * 0.56f
                    rotate(degrees = elapsed * wheelSpeed, pivot = Offset(cx, wheelY)) {
                        drawSpriteCentered(wheel, cx, wheelY, bodyW * 0.70f, alpha = masterAlpha, colorFilter = depthTint)
                    }
                }

                // 3. Белые ангельские крылья (кривая NamelessDeityWingSet с 3D-сжатием и размахом ~175°)
                rig.wing?.let { wing ->
                    val wingPivotX = cx - bodyW * 0.26f
                    val wingPivotY = bodyBobY - bodyW * 0.14f
                    val wingCenterX = cx - bodyW * 0.58f
                    val wingCenterY = bodyBobY - bodyW * 0.62f
                    val wingScaleY = (1f - wingSquish).coerceIn(0.28f, 1f)

                    rotate(degrees = wingAngleDeg, pivot = Offset(wingPivotX, wingPivotY)) {
                        drawScale(scaleX = 1f, scaleY = wingScaleY, pivot = Offset(wingPivotX, wingPivotY)) {
                            drawSpriteCentered(wing, wingCenterX, wingCenterY, bodyW * 0.94f, alpha = masterAlpha, colorFilter = depthTint)
                        }
                    }
                    drawScale(scaleX = -1f, scaleY = 1f, pivot = Offset(cx, bodyBobY)) {
                        rotate(degrees = wingAngleDeg, pivot = Offset(wingPivotX, wingPivotY)) {
                            drawScale(scaleX = 1f, scaleY = wingScaleY, pivot = Offset(wingPivotX, wingPivotY)) {
                                drawSpriteCentered(wing, wingCenterX, wingCenterY, bodyW * 0.94f, alpha = masterAlpha, colorFilter = depthTint)
                            }
                        }
                    }
                }

                // 4. Розовые цветущие ветки у основания крыльев
                rig.blossom?.let { blossom ->
                    val bScale = 1f + 0.03f * sin(elapsed * 2.3f)
                    val bY = bodyBobY - bodyW * 0.26f
                    drawSpriteCentered(blossom, cx, bY, bodyW * 1.65f * bScale, alpha = masterAlpha, colorFilter = depthTint)
                }

                // 5. Светло-сиреневые нити вертикально вниз из-под торса
                rig.vines?.let { vines ->
                    val swayDeg = sin(elapsed * 1.9f) * 5f
                    val vineX = cx - bodyW * 0.30f
                    val vinePivotY = bodyBobY + bodyW * 0.34f
                    val vineCy = bodyBobY + bodyW * 0.94f
                    rotate(degrees = swayDeg, pivot = Offset(vineX, vinePivotY)) {
                        drawSpriteCentered(vines, vineX, vineCy, bodyW * 0.24f, alpha = masterAlpha * 0.96f, colorFilter = depthTint)
                    }
                    drawScale(scaleX = -1f, scaleY = 1f, pivot = Offset(cx, bodyBobY)) {
                        rotate(degrees = swayDeg, pivot = Offset(vineX, vinePivotY)) {
                            drawSpriteCentered(vines, vineX, vineCy, bodyW * 0.24f, alpha = masterAlpha * 0.96f, colorFilter = depthTint)
                        }
                    }
                }

                // 6. Ярко-розовые розы за плечами
                rig.flower?.let { flower ->
                    val fOffset = bodyW * 0.60f
                    val fy = bodyBobY + bodyW * 0.14f
                    val fPulse = 1f + 0.05f * sin(elapsed * 2.7f)
                    rotate(degrees = elapsed * 12f, pivot = Offset(cx - fOffset, fy)) {
                        drawSpriteCentered(flower, cx - fOffset, fy, bodyW * 0.62f * fPulse, alpha = masterAlpha, colorFilter = depthTint)
                    }
                    rotate(degrees = -elapsed * 12f, pivot = Offset(cx + fOffset, fy)) {
                        drawSpriteCentered(flower, cx + fOffset, fy, bodyW * 0.62f * fPulse, alpha = masterAlpha, colorFilter = depthTint)
                    }
                }

                // 7. Сочленённые 3-сегментные руки на точной прямой кинематике (плечо -> локоть -> запястье, без разрыва суставов!)
                fun drawConnectedArmChain(
                    shoulderOffX: Float,
                    shoulderOffY: Float,
                    upperArmWorldDeg: Float,
                    forearmWorldDeg: Float,
                    wristExtraDeg: Float,
                    armScale: Float,
                    alphaMul: Float = 1f
                ) {
                    val segAlpha = (masterAlpha * alphaMul).coerceIn(0f, 1f)
                    if (segAlpha <= 0.01f) return
                    val shoulderX = cx + bodyW * shoulderOffX
                    val shoulderY = bodyBobY + bodyW * shoulderOffY

                    val armImg = rig.arm
                    val forearmImg = rig.forearm
                    val handImg = rig.hand

                    val armW = bodyW * 0.64f * armScale
                    val armAspect = if (armImg != null) armImg.height.toFloat() / armImg.width.coerceAtLeast(1) else 0.8545f
                    val armH = armW * armAspect
                    val armRotDeg = upperArmWorldDeg - 39.0f
                    val armRad = armRotDeg * (PI.toFloat() / 180f)
                    val elbowLocalX = (0.86f - 0.26f) * armW
                    val elbowLocalY = (0.82f - 0.25f) * armH
                    val elbowX = shoulderX + elbowLocalX * cos(armRad) - elbowLocalY * sin(armRad)
                    val elbowY = shoulderY + elbowLocalX * sin(armRad) + elbowLocalY * cos(armRad)

                    val forearmW = bodyW * 0.58f * armScale
                    val forearmAspect = if (forearmImg != null) forearmImg.height.toFloat() / forearmImg.width.coerceAtLeast(1) else 0.3818f
                    val forearmH = forearmW * forearmAspect
                    val forearmRotDeg = forearmWorldDeg + 9.75f
                    val forearmRad = forearmRotDeg * (PI.toFloat() / 180f)
                    val wristLocalX = (0.90f - 0.165f) * forearmW
                    val wristLocalY = (0.27f - 0.60f) * forearmH
                    val wristX = elbowX + wristLocalX * cos(forearmRad) - wristLocalY * sin(forearmRad)
                    val wristY = elbowY + wristLocalX * sin(forearmRad) + wristLocalY * cos(forearmRad)

                    val handW = bodyW * 0.46f * armScale
                    val handRotDeg = forearmWorldDeg + wristExtraDeg

                    // Правильный порядок слоёв: предплечье -> парчовый рукав поверх локтя -> ладонь с золотым манжетом поверх запястья
                    forearmImg?.let { fa ->
                        drawSpriteAnchored(fa, elbowX, elbowY, 0.165f, 0.60f, forearmW, forearmRotDeg, segAlpha, depthTint)
                    }
                    armImg?.let { ar ->
                        drawSpriteAnchored(ar, shoulderX, shoulderY, 0.26f, 0.25f, armW, armRotDeg, segAlpha, depthTint)
                    }
                    handImg?.let { ha ->
                        drawSpriteAnchored(ha, wristX, wristY, 0.16f, 0.74f, handW, handRotDeg, segAlpha, depthTint)
                    }
                }

                fun drawPrimaryArticulatedArm(raise: Float, phaseShift: Float) {
                    val spread = handSpreadFactor.coerceIn(0.60f, 1.35f)
                    val waveShoulder = sin(elapsed * 1.75f + phaseShift) * 4.5f
                    val waveForearm = sin(elapsed * 1.75f + phaseShift - 0.55f) * 6.2f
                    val waveWrist = sin(elapsed * 1.75f + phaseShift - 1.10f) * 7.2f

                    val upperDeg: Float
                    val foreDeg: Float
                    if (raise >= 0f) {
                        val r = raise.coerceIn(0f, 1.15f)
                        upperDeg = 38f - r * 78f + waveShoulder - attackPulse * 7f
                        foreDeg = -26f - r * 50f + waveForearm - attackPulse * 10f
                    } else {
                        val d = (-raise).coerceIn(0f, 1f)
                        upperDeg = 38f + d * 26f + waveShoulder
                        foreDeg = -26f + d * 56f + waveForearm
                    }
                    val wristAdd = -6f + waveWrist - attackPulse * 8f

                    drawConnectedArmChain(
                        shoulderOffX = 0.27f * spread,
                        shoulderOffY = 0.02f,
                        upperArmWorldDeg = upperDeg,
                        forearmWorldDeg = foreDeg,
                        wristExtraDeg = wristAdd,
                        armScale = 1f
                    )
                }

                // Веер из 3 дополнительных пар полностью сочленённых рук (8 рук всего — RealityTearDaggers, Скрин 2!)
                if (multiArmFanIntensity > 0.01f) {
                    val f = multiArmFanIntensity.coerceIn(0f, 1f)
                    val fanPoses = arrayOf(
                        floatArrayOf(0.24f, -0.06f, -52f, -72f, -12f, 0.90f),
                        floatArrayOf(0.26f, 0.00f, -14f, -34f, -6f, 0.94f),
                        floatArrayOf(0.27f, 0.08f, 24f, 6f, 4f, 0.92f)
                    )
                    for ((idx, pose) in fanPoses.withIndex()) {
                        val sway = sin(elapsed * 3.8f + idx * 1.3f) * 7f
                        drawConnectedArmChain(
                            shoulderOffX = pose[0],
                            shoulderOffY = pose[1],
                            upperArmWorldDeg = pose[2] + sway * 0.6f,
                            forearmWorldDeg = pose[3] + sway,
                            wristExtraDeg = pose[4] + sway * 0.8f,
                            armScale = pose[5] * (0.72f + 0.28f * f),
                            alphaMul = f * 0.94f
                        )
                    }
                    drawScale(scaleX = -1f, scaleY = 1f, pivot = Offset(cx, bodyBobY)) {
                        for ((idx, pose) in fanPoses.withIndex()) {
                            val sway = sin(elapsed * 3.8f + idx * 1.3f + 0.8f) * 7f
                            drawConnectedArmChain(
                                shoulderOffX = pose[0],
                                shoulderOffY = pose[1],
                                upperArmWorldDeg = pose[2] + sway * 0.6f,
                                forearmWorldDeg = pose[3] + sway,
                                wristExtraDeg = pose[4] + sway * 0.8f,
                                armScale = pose[5] * (0.72f + 0.28f * f),
                                alphaMul = f * 0.94f
                            )
                        }
                    }
                }

                drawPrimaryArticulatedArm(handRaiseRight, 0f)
                drawScale(scaleX = -1f, scaleY = 1f, pivot = Offset(cx, bodyBobY)) {
                    drawPrimaryArticulatedArm(handRaiseLeft, 0.45f)
                }

                // Дополнительная пара сочленённых рук (при сжатии звезды и Moment of Creation)
                if (extraHandsVisible) {
                    val exSway = sin(elapsed * 3.2f) * 5f
                    drawConnectedArmChain(0.25f, -0.05f, -38f + exSway, -64f + exSway, -8f, 0.86f, alphaMul = 0.88f)
                    drawScale(scaleX = -1f, scaleY = 1f, pivot = Offset(cx, bodyBobY)) {
                        drawConnectedArmChain(0.25f, -0.05f, -38f - exSway, -64f - exSway, -8f, 0.86f, alphaMul = 0.88f)
                    }
                }

                // 8. Мраморный торс по центру (вспышка урона + RGB-глитч в 3-й фазе)
                rig.body?.let { body ->
                    val bodyTargetW = bodyW * 1.00f
                    val bodyCy = bodyBobY + bodyW * 0.06f
                    if (bossPhase == 3) {
                        val jx = sin(elapsed * 53f) * 6f
                        val jy = cos(elapsed * 61f) * 4f
                        drawSpriteCentered(
                            body, cx - jx, bodyCy + jy, bodyTargetW, alpha = 0.32f * masterAlpha,
                            colorFilter = ColorFilter.tint(Color(0xFFFF2A5F), BlendMode.SrcIn)
                        )
                        drawSpriteCentered(
                            body, cx + jx, bodyCy - jy, bodyTargetW, alpha = 0.32f * masterAlpha,
                            colorFilter = ColorFilter.tint(Color(0xFF39C5BB), BlendMode.SrcIn)
                        )
                    }
                    drawSpriteCentered(body, cx, bodyCy, bodyTargetW, alpha = masterAlpha, colorFilter = depthTint)
                    if (hitFlash > 0.12f) {
                        drawSpriteCentered(
                            body, cx, bodyCy, bodyTargetW, alpha = (hitFlash * 0.7f * masterAlpha).coerceIn(0f, 0.75f),
                            colorFilter = ColorFilter.tint(Color.White, BlendMode.SrcAtop)
                        )
                    }
                }

                // 9. Двойное бело-розовое светящееся кольцо ПОВЕРХ торса (HDR BlendMode.Plus)
                val closeUpBoost = if (depthScale > 1.35f) 1.25f else 1f
                val ringR = bodyW * 0.72f
                val ringCy = bodyBobY + bodyW * 0.02f
                vfx.glowRing?.let { gr ->
                    drawAdditiveSpriteCentered(
                        image = gr,
                        centerX = cx,
                        centerY = ringCy,
                        widthPx = ringR * 2.35f,
                        alpha = (0.42f * closeUpBoost * masterAlpha).coerceIn(0f, 1f),
                        tint = if (depthScale > 1.35f) Color(0xFFFFF0B8) else Color(0xFFFFD1E8)
                    )
                }
                drawCircle(
                    color = (if (depthScale > 1.35f) Color(0xFFFFE29A) else Color(0xFFFFD1E8)).copy(alpha = (0.55f * closeUpBoost * masterAlpha).coerceIn(0f, 1f)),
                    radius = ringR,
                    center = Offset(cx, ringCy),
                    style = Stroke(width = 6.5f * scale),
                    blendMode = BlendMode.Plus
                )
                drawCircle(
                    color = Color.White.copy(alpha = (0.90f * masterAlpha).coerceIn(0f, 1f)),
                    radius = ringR * 0.90f,
                    center = Offset(cx, ringCy),
                    style = Stroke(width = 3.2f * scale),
                    blendMode = BlendMode.Plus
                )
            }

            // 10. Прерывистый прямоугольник цензуры (CensorPosition) поверх лица
            val jitterX = sin(elapsed * 53f) * (if (bossPhase == 3) 6f else 1.8f)
            val jitterY = cos(elapsed * 61f) * (if (bossPhase == 3) 4f else 1.2f)
            val boxW = bodyW * 0.46f
            val boxH = bodyW * 0.62f
            val censorCx = censorCxNorm * size.width + jitterX
            val censorCy = censorCyNorm * size.height + jitterY
            drawRect(
                color = Color(0x99FF2A5F).copy(alpha = 0.75f * masterAlpha),
                topLeft = Offset(censorCx - boxW * 0.5f - 3f, censorCy - boxH * 0.5f),
                size = Size(boxW, boxH)
            )
            drawRect(
                color = Color(0x9939C5BB).copy(alpha = 0.75f * masterAlpha),
                topLeft = Offset(censorCx - boxW * 0.5f + 3f, censorCy - boxH * 0.5f),
                size = Size(boxW, boxH)
            )
            drawRect(
                color = Color(0xFF040A1E).copy(alpha = masterAlpha),
                topLeft = Offset(censorCx - boxW * 0.5f, censorCy - boxH * 0.5f),
                size = Size(boxW, boxH)
            )
        }
        return
    }

    // Процедурный фолбэк (если текстура не загрузилась)
    val haloRadius = (56f * scale).coerceAtLeast(2f)
    rotate(degrees = elapsed * 24f, pivot = Offset(cx, cy)) {
        drawCircle(
            color = primaryGlow.copy(alpha = 0.50f),
            radius = haloRadius,
            center = Offset(cx, cy),
            style = Stroke(width = 3f)
        )
    }
}

private fun DrawScope.drawDivineRose(
    cx: Float,
    cy: Float,
    elapsed: Float,
    timer: Float,
    scale: Float,
    exploded: Boolean,
    vfx: NamelessDeityVfxAssets
) {
    val s = scale.coerceIn(0.05f, 1.4f)
    val roseW = (size.width * 0.46f * s).coerceAtLeast(16f)
    val alpha = if (exploded) 0.78f else (0.35f + 0.65f * s).coerceIn(0f, 1f)

    // 6 радужных HSL лучей bloomFlare перед и во время детонации (DivineRoseSystem.cs lines 137-147)
    val rainbowPalette = listOf(
        Color(0xFFFF4D6D),
        Color(0xFFFF9F1C),
        Color(0xFFFFE066),
        Color(0xFF4CC9F0),
        Color(0xFF9D4EDD),
        Color(0xFFFF75C3)
    )
    vfx.bloomFlare?.let { bf ->
        val rayAlpha = if (exploded) 0.48f else (0.25f + 0.55f * (timer / 0.95f).coerceIn(0f, 1f))
        for (i in 0 until 6) {
            rotate(degrees = elapsed * 42f + i * 60f, pivot = Offset(cx, cy)) {
                drawAdditiveSpriteCentered(
                    image = bf,
                    centerX = cx,
                    centerY = cy,
                    widthPx = roseW * (1.25f + i * 0.09f),
                    alpha = rayAlpha * 0.55f,
                    tint = rainbowPalette[i]
                )
            }
        }
    }

    val roseTex = vfx.divineRose
    if (roseTex != null) {
        val totalFrames = 13
        val frameIdx = if (exploded) {
            totalFrames - 1
        } else {
            ((timer / 0.92f).coerceIn(0f, 1f) * (totalFrames - 1)).toInt()
        }
        rotate(degrees = 8f, pivot = Offset(cx, cy)) {
            drawSpriteSheetFrameCentered(
                image = roseTex,
                frameIndex = frameIdx,
                totalFrames = totalFrames,
                centerX = cx,
                centerY = cy,
                targetWidth = roseW,
                alpha = alpha,
                tint = Color.White,
                additive = true
            )
            if (exploded) {
                val pulse = (elapsed * 3.8f) % 1f
                drawSpriteSheetFrameCentered(
                    image = roseTex,
                    frameIndex = totalFrames - 1,
                    totalFrames = totalFrames,
                    centerX = cx,
                    centerY = cy,
                    targetWidth = roseW * (1f + pulse * 0.24f),
                    alpha = (1f - pulse) * 0.65f,
                    tint = Color(0xFFFFE59E),
                    additive = true
                )
            }
        }
        // Аутентичный прерывистый квадрат цензуры над центром розы перед взрывом (DivineRoseSystem.DrawCensor)
        if (timer >= 0.45f) {
            val jx = sin((elapsed * 15f).toInt() * 19.3f) * 3.5f
            val jy = cos((elapsed * 15f).toInt() * 23.7f) * 3.5f
            val cSize = roseW * 0.28f
            val cCy = cy - roseW * 0.14f
            drawRect(
                color = Color(0xFF04060D).copy(alpha = 0.92f),
                topLeft = Offset(cx + jx - cSize * 0.5f, cCy + jy - cSize * 0.5f),
                size = Size(cSize, cSize)
            )
        }
    } else {
        val baseR = (size.width * 0.14f * s).coerceAtLeast(4f)
        val glowR = (baseR * 2.2f).coerceAtLeast(4f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFF3B0).copy(alpha = alpha), Color(0xFFFF6B8B).copy(alpha = alpha * 0.45f), Color.Transparent),
                center = Offset(cx, cy),
                radius = glowR
            ),
            radius = glowR,
            center = Offset(cx, cy),
            blendMode = BlendMode.Plus
        )
    }
}

@Composable
private fun NamelessDeityIntroOverlay(
    step: Int,
    accentColor: Color,
    onSkip: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (step == 0) Color(0xCC03040A) else Color(0x5503040A)
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0x66121622),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .clip(RoundedCornerShape(18.dp))
                .clickable(onClick = onSkip)
        ) {
            Text(
                text = "Пропустить",
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }

        if (step == 0) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "ФАНАТСКИЙ ТРИБЬЮТ • НЕКОММЕРЧЕСКАЯ ПАСХАЛКА",
                    color = accentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.3.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Calamity: Wrath of the Gods",
                    color = Color(0xFFFFE59E),
                    fontSize = 23.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xAA0F121D),
                    border = BorderStroke(1.dp, Color(0x44FFD875)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Авторы оригинального мода и босса",
                            color = Color(0xFF9EA8C2),
                            fontSize = 11.5.sp
                        )
                        Text(
                            text = "TheFifthCircle & Lucille Karma",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Звуковые эффекты (SFX)",
                            color = Color(0xFF9EA8C2),
                            fontSize = 11.5.sp
                        )
                        Text(
                            text = "Moonburn & Lucille Karma",
                            color = Color(0xFFFFE4A1),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Музыка",
                            color = Color(0xFF9EA8C2),
                            fontSize = 11.5.sp
                        )
                        Text(
                            text = "ENNWAY!, Heart Plus Up & CDMusic",
                            color = Color(0xFFFFE4A1),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "NAMELESS DEITY OF LIGHT",
                    color = Color(0xFFFFD875),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.2.sp,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "БЕЗЫМЯННОЕ Б▓Ж░СТВО",
                    color = Color(0xFFFFF6D6),
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.6.sp,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "«Ты нашёл то, что не должно было быть найдено...»",
                    color = Color(0xFFDDE3F4),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onSkip,
                    border = BorderStroke(1.dp, Color(0x99FFD875))
                ) {
                    Text("Продолжить", color = Color(0xFFFFE8A3))
                }
            }
        }
    }
}

private fun DrawScope.drawControlledStar(
    sx: Float,
    sy: Float,
    scale: Float,
    pressure: Float,
    elapsed: Float,
    vfx: NamelessDeityVfxAssets
) {
    if (scale <= 0.01f) return
    val p = pressure.coerceIn(0f, 1f)
    val jitter = p * 9f
    val jx = if (jitter > 0.2f) sin(elapsed * 83f) * jitter else 0f
    val jy = if (jitter > 0.2f) cos(elapsed * 97f) * jitter else 0f
    val cx = sx + jx
    val cy = sy + jy

    val sunR = (size.width * 0.088f * scale).coerceAtLeast(2f)
    // Переход цвета ControlledStar.cs: от огненно-золотого (pressure=0) к ослепительному электрическому сине-белому (pressure=1)
    val coreCol = lerp(Color(0xFFFFF8D6), Color(0xFFFFFFFF), p)
    val midCol = lerp(Color(0xFFFFB703), Color(0xFF64D2FF), p)
    val outerCol = lerp(Color(0xFFFB5607), Color(0xFF7B61FF), p)

    val haloR = (sunR * (2.8f + 0.65f * p)).coerceAtLeast(3f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(coreCol, midCol.copy(alpha = 0.85f), outerCol.copy(alpha = 0.35f), Color.Transparent),
            center = Offset(cx, cy),
            radius = haloR
        ),
        radius = haloR,
        center = Offset(cx, cy),
        blendMode = BlendMode.Plus
    )

    // Две встречно вращающиеся солнечные короны (BloomFlare HDR)
    vfx.bloomFlare?.let { bf ->
        rotate(degrees = elapsed * (55f + 165f * p), pivot = Offset(cx, cy)) {
            drawAdditiveSpriteCentered(bf, cx, cy, sunR * (4.4f + 0.9f * p), alpha = 0.78f, tint = outerCol)
        }
        rotate(degrees = -elapsed * (42f + 130f * p), pivot = Offset(cx, cy)) {
            drawAdditiveSpriteCentered(bf, cx, cy, sunR * (3.2f + 0.6f * p), alpha = 0.92f, tint = midCol)
        }
    }

    // Внутренняя огненная сфера
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White, coreCol, midCol),
            center = Offset(cx, cy),
            radius = sunR.coerceAtLeast(2f)
        ),
        radius = sunR,
        center = Offset(cx, cy)
    )

    // Сжимающиеся кольца нестабильного магнитного давления при коллапсе в чёрную дыру
    if (p > 0.03f) {
        vfx.glowRing?.let { gr ->
            val suck1 = 1f - ((elapsed * (1.8f + p * 2.2f)) % 1f)
            val suck2 = 1f - (((elapsed * (1.8f + p * 2.2f)) + 0.5f) % 1f)
            drawAdditiveSpriteCentered(gr, cx, cy, sunR * (1.4f + suck1 * 3.8f), alpha = (1f - suck1) * (0.4f + 0.6f * p), tint = midCol)
            drawAdditiveSpriteCentered(gr, cx, cy, sunR * (1.4f + suck2 * 3.8f), alpha = (1f - suck2) * (0.4f + 0.6f * p), tint = Color.White)
        }
        vfx.starFlare?.let { sf ->
            rotate(degrees = elapsed * 210f, pivot = Offset(cx, cy)) {
                drawAdditiveSpriteCentered(sf, cx, cy, sunR * (2.6f + 2.4f * p), alpha = 0.45f + 0.55f * p, tint = Color(0xFFD8F6FF))
            }
        }
    }
}

private fun DrawScope.drawSupernovaBlast(
    cx: Float,
    cy: Float,
    progress: Float,
    elapsed: Float,
    isRoseExplosion: Boolean,
    vfx: NamelessDeityVfxAssets
) {
    val p = progress.coerceIn(0f, 1f)
    val easeOut = 1f - (1f - p).pow(3)
    val fade = (1f - p).pow(1.4f).coerceIn(0f, 1f)
    if (fade <= 0.005f) return

    val primaryTint = if (isRoseExplosion) Color(0xFFFF75C3) else Color(0xFFF5693D)
    val secondaryTint = if (isRoseExplosion) Color(0xFF70E4FF) else Color(0xFFFFD875)

    // 1. Расширяющаяся ударная волна с хроматическим краем
    val shockR = (size.width * (0.08f + 1.38f * easeOut)).coerceAtLeast(4f)
    vfx.glowRing?.let { gr ->
        drawAdditiveSpriteCentered(gr, cx, cy, shockR * 2.04f, alpha = fade * 0.72f, tint = Color(0xFF39C5BB))
        drawAdditiveSpriteCentered(gr, cx, cy, shockR * 1.96f, alpha = fade * 0.85f, tint = secondaryTint)
    }
    drawCircle(
        color = Color.White.copy(alpha = fade * 0.75f),
        radius = shockR,
        center = Offset(cx, cy),
        style = Stroke(width = (16f * fade).coerceAtLeast(1.5f)),
        blendMode = BlendMode.Plus
    )

    // 2. Пылающее облако сверхновой (Supernova.cs — встречно вращающиеся BloomFlare слои)
    val cloudSize = (size.width * (0.28f + 1.15f * easeOut)).coerceAtLeast(8f)
    vfx.bloomFlare?.let { bf ->
        rotate(degrees = elapsed * 45f, pivot = Offset(cx, cy)) {
            drawAdditiveSpriteCentered(bf, cx, cy, cloudSize * 1.15f, alpha = fade * 0.88f, tint = primaryTint)
        }
        rotate(degrees = -elapsed * 62f, pivot = Offset(cx, cy)) {
            drawAdditiveSpriteCentered(bf, cx, cy, cloudSize * 0.82f, alpha = fade * 0.92f, tint = secondaryTint)
        }
    }

    // 3. Ослепительная вспышка в первые 30% детонации
    if (p < 0.38f) {
        val flashA = (1f - p / 0.38f).pow(1.6f).coerceIn(0f, 1f)
        val flashR = (size.width * (0.22f + 0.65f * (p / 0.38f))).coerceAtLeast(4f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = flashA), secondaryTint.copy(alpha = flashA * 0.7f), Color.Transparent),
                center = Offset(cx, cy),
                radius = flashR
            ),
            radius = flashR,
            center = Offset(cx, cy),
            blendMode = BlendMode.Plus
        )
        vfx.starFlare?.let { sf ->
            drawAdditiveSpriteCentered(sf, cx, cy, size.width * (0.65f + 0.95f * (p / 0.38f)), alpha = flashA, tint = Color.White)
        }
    }
}

private fun DrawScope.drawGargantuaBlackHole(
    cx: Float,
    cy: Float,
    elapsed: Float,
    progress: Float,
    tiltDeg: Float,
    vfx: NamelessDeityVfxAssets
) {
    // Живая анимация Чёрной дыры: быстрое раскрытие -> стабильное дыхание -> яростная нестабильность и сжатие прямо перед взрывом!
    val destabilize = ((progress - 0.86f) / 0.14f).coerceIn(0f, 1f)
    val scaleFactor = when {
        progress < 0.09f -> {
            val t = (progress / 0.09f).coerceIn(0f, 1f)
            1f - (1f - t).pow(4)
        }
        destabilize > 0f -> {
            (1f - destabilize * 0.32f + sin(elapsed * 78f) * 0.12f * destabilize).coerceIn(0.45f, 1.35f)
        }
        else -> 1f + 0.045f * sin(elapsed * 5.2f)
    }.coerceIn(0f, 1.4f)

    val jx = if (destabilize > 0.01f) sin(elapsed * 95f) * 10f * destabilize else 0f
    val jy = if (destabilize > 0.01f) cos(elapsed * 112f) * 10f * destabilize else 0f
    val hCx = cx + jx
    val hCy = cy + jy

    val holeR = size.width * 0.105f * scaleFactor
    if (scaleFactor <= 0.01f || holeR < 2f) return

    val gargantuaOrange = Color(0xFFF5693D)
    val gargantuaCrimson = Color(0xFFCC2E18)
    val gargantuaGold = Color(0xFFFFCE73)
    val gargantuaHot = Color(0xFFFFFBF0)

    // Слой 1: Гравитационное поле, тёмная линза и втягиваемые внутрь вспышки плазмы
    val outerGlowR = (holeR * 4.2f).coerceAtLeast(4f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xEE000000), gargantuaCrimson.copy(alpha = 0.32f * scaleFactor.coerceAtMost(1f)), Color.Transparent),
            center = Offset(hCx, hCy),
            radius = outerGlowR
        ),
        radius = outerGlowR,
        center = Offset(hCx, hCy)
    )

    // Искривляющиеся концентрические кольца-линзы пространства вокруг горизонта событий
    for (ring in 0 until 3) {
        val phase = 1f - ((elapsed * 1.45f + ring * 0.333f) % 1f)
        val lensRingR = (holeR * (1.28f + phase * 2.55f)).coerceAtLeast(3f)
        val a = sin(phase * PI.toFloat()) * (0.45f + 0.35f * destabilize)
        rotate(degrees = elapsed * (55f + ring * 18f), pivot = Offset(hCx, hCy)) {
            drawScale(scaleX = 1.09f, scaleY = 0.91f, pivot = Offset(hCx, hCy)) {
                drawCircle(
                    color = lerp(gargantuaOrange, Color(0xFF70E4FF), destabilize * 0.65f).copy(alpha = a.coerceIn(0f, 1f)),
                    radius = lensRingR,
                    center = Offset(hCx, hCy),
                    style = Stroke(width = (3.4f * (1f - phase * 0.45f)).coerceAtLeast(1.2f)),
                    blendMode = BlendMode.Plus
                )
            }
        }
    }

    vfx.glowRing?.let { gr ->
        for (k in 0 until 3) {
            val suck = 1f - ((elapsed * 1.75f + k * 0.333f) % 1f)
            val ringW = holeR * (2.1f + suck * 4.6f)
            val a = sin(suck * PI.toFloat()) * 0.46f
            drawAdditiveSpriteCentered(gr, hCx, hCy, ringW, alpha = a, tint = gargantuaOrange)
        }
    }

    // 6 живых спиральных вихревых рукавов аккреции, закручивающихся внутрь
    for (s in 0 until 12) {
        val phase = 1f - ((elapsed * 1.45f + s * (1f / 12f)) % 1f)
        val ang = s * (2f * PI.toFloat() / 12f) + (1f - phase) * 4.2f + elapsed * 2.1f
        val rStart = holeR * (1.15f + phase * 2.45f)
        val rEnd = holeR * (1.02f + (phase - 0.14f).coerceAtLeast(0f) * 2.45f)
        val sx = hCx + cos(ang) * rStart
        val sy = hCy + sin(ang) * rStart
        val ex = hCx + cos(ang + 0.28f) * rEnd
        val ey = hCy + sin(ang + 0.28f) * rEnd
        val sparkA = sin(phase * PI.toFloat()) * 0.82f
        drawLine(
            color = if (s % 2 == 0) gargantuaGold.copy(alpha = sparkA) else gargantuaOrange.copy(alpha = sparkA),
            start = Offset(sx, sy),
            end = Offset(ex, ey),
            strokeWidth = (2.6f + 2.4f * (1f - phase)).coerceAtLeast(1f),
            cap = StrokeCap.Round,
            blendMode = BlendMode.Plus
        )
    }

    rotate(degrees = tiltDeg, pivot = Offset(hCx, hCy)) {
        // Слой 2: Релятивистское гравитационное линзирование (верхняя и нижняя огненные арки вокруг сферы)
        val lensR = (holeR * 1.62f).coerceAtLeast(3f)
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.54f to Color.Transparent,
                    0.65f to gargantuaHot.copy(alpha = 0.88f),
                    0.76f to gargantuaGold.copy(alpha = 0.74f),
                    0.88f to gargantuaOrange.copy(alpha = 0.50f),
                    1.0f to Color.Transparent
                ),
                center = Offset(hCx, hCy),
                radius = lensR
            ),
            radius = lensR,
            center = Offset(hCx, hCy),
            blendMode = BlendMode.Plus
        )
        drawScale(scaleX = 1.08f, scaleY = 1.02f, pivot = Offset(hCx, hCy)) {
            drawCircle(
                color = gargantuaOrange.copy(alpha = 0.78f),
                radius = holeR * 1.18f,
                center = Offset(hCx, hCy - holeR * 0.06f),
                style = Stroke(width = (holeR * 0.24f).coerceAtLeast(3f)),
                blendMode = BlendMode.Plus
            )
            drawCircle(
                color = gargantuaGold.copy(alpha = 0.68f),
                radius = holeR * 1.12f,
                center = Offset(hCx, hCy + holeR * 0.05f),
                style = Stroke(width = (holeR * 0.14f).coerceAtLeast(2f)),
                blendMode = BlendMode.Plus
            )
        }

        drawScale(scaleX = 1f, scaleY = 0.24f, pivot = Offset(hCx, hCy)) {
            vfx.bloomFlare?.let { bf ->
                rotate(degrees = elapsed * 165f, pivot = Offset(hCx, hCy)) {
                    drawAdditiveSpriteCentered(bf, hCx, hCy, holeR * 6.5f, alpha = 0.75f, tint = gargantuaOrange)
                }
            }
        }

        // Слой 3: Горизонт событий + раскалённое пульсирующее Фотонное Кольцо
        drawCircle(
            color = Color.Black,
            radius = holeR,
            center = Offset(hCx, hCy)
        )
        drawCircle(
            color = lerp(gargantuaHot, Color.White, destabilize).copy(alpha = 0.96f),
            radius = holeR * (1.015f + 0.03f * sin(elapsed * 22f)),
            center = Offset(hCx, hCy),
            style = Stroke(width = (holeR * (0.06f + 0.08f * destabilize)).coerceAtLeast(2.2f)),
            blendMode = BlendMode.Plus
        )
        drawCircle(
            color = Color(0xFF70E4FF).copy(alpha = 0.45f + 0.45f * destabilize),
            radius = holeR * 0.99f,
            center = Offset(hCx - holeR * 0.03f, hCy),
            style = Stroke(width = (holeR * 0.035f).coerceAtLeast(1.2f)),
            blendMode = BlendMode.Plus
        )

        // Слой 4: Передняя часть вращающегося 3D аккреционного диска
        drawScale(scaleX = 1f, scaleY = 0.24f, pivot = Offset(hCx, hCy)) {
            val diskOuterR = (holeR * 3.25f).coerceAtLeast(4f)
            val diskGrad = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    gargantuaHot.copy(alpha = 0.94f),
                    gargantuaGold.copy(alpha = 0.96f),
                    gargantuaOrange.copy(alpha = 0.86f),
                    gargantuaCrimson.copy(alpha = 0.56f),
                    Color.Transparent
                ),
                startX = hCx - diskOuterR,
                endX = hCx + diskOuterR
            )
            drawLine(
                brush = diskGrad,
                start = Offset(hCx - diskOuterR, hCy + holeR * 0.18f),
                end = Offset(hCx + diskOuterR, hCy + holeR * 0.18f),
                strokeWidth = (holeR * 0.94f).coerceAtLeast(6f),
                cap = StrokeCap.Round,
                blendMode = BlendMode.Plus
            )
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.98f),
                        gargantuaHot.copy(alpha = 0.92f),
                        gargantuaGold.copy(alpha = 0.65f),
                        Color.Transparent
                    ),
                    startX = hCx - diskOuterR * 0.88f,
                    endX = hCx + diskOuterR * 0.88f
                ),
                start = Offset(hCx - diskOuterR * 0.88f, hCy + holeR * 0.14f),
                end = Offset(hCx + diskOuterR * 0.88f, hCy + holeR * 0.14f),
                strokeWidth = (holeR * 0.34f).coerceAtLeast(3f),
                cap = StrokeCap.Round,
                blendMode = BlendMode.Plus
            )
            vfx.glowRing?.let { gr ->
                rotate(degrees = elapsed * 240f, pivot = Offset(hCx, hCy)) {
                    drawAdditiveSpriteCentered(gr, hCx, hCy, holeR * 4.6f, alpha = 0.76f, tint = gargantuaGold)
                }
                rotate(degrees = -elapsed * 180f, pivot = Offset(hCx, hCy)) {
                    drawAdditiveSpriteCentered(gr, hCx, hCy, holeR * 5.8f, alpha = 0.56f, tint = gargantuaOrange)
                }
            }
        }
    }

    // Ослепительная критическая вспышка ядра в последние мгновения перед взрывом
    if (destabilize > 0.05f) {
        val coreR = (holeR * (0.9f + destabilize * 1.4f)).coerceAtLeast(4f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = destabilize * 0.95f),
                    Color(0xFF70E4FF).copy(alpha = destabilize * 0.55f),
                    Color.Transparent
                ),
                center = Offset(hCx, hCy),
                radius = coreR
            ),
            radius = coreR,
            center = Offset(hCx, hCy),
            blendMode = BlendMode.Plus
        )
    }
}

private fun DrawScope.drawBeamHazard(
    b: NamelessDeityEngine.BeamHazard,
    shakeOffsetX: Float,
    shakeOffsetY: Float,
    elapsed: Float,
    vfx: NamelessDeityVfxAssets
) {
    val start = Offset(b.x1 * size.width + shakeOffsetX, b.y1 * size.height + shakeOffsetY)
    val end = Offset(b.x2 * size.width + shakeOffsetX, b.y2 * size.height + shakeOffsetY)
    val beamW = (b.widthNorm * size.width).coerceAtLeast(4f)
    val dx = end.x - start.x
    val dy = end.y - start.y
    val len = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
    val nx = -dy / len
    val ny = dx / len
    val midX = (start.x + end.x) * 0.5f
    val midY = (start.y + end.y) * 0.5f

    if (b.timer < b.telegraphSec) {
        val prog = (b.timer / b.telegraphSec).coerceIn(0f, 1f)
        val isSlash = b.kind == 2 || b.kind == 3
        val warnOuter = if (isSlash) Color(0xFFCD5C5C) else Color(0xFFFFB703)
        val warnCore = if (b.kind == 3) Color(0xFFE0FFFF) else Color(0xFFF5DEB3)
        // Сужающийся телеграф (LightSlash / VergilScreenSlice: широкая дымка сжимается в бритвенную линию перед ударом)
        val outerW = (beamW * (1.25f - 0.85f * prog)).coerceAtLeast(4f)
        drawLine(
            color = warnOuter.copy(alpha = 0.22f + 0.42f * prog),
            start = start,
            end = end,
            strokeWidth = outerW,
            blendMode = BlendMode.Plus
        )
        drawLine(
            color = warnCore.copy(alpha = 0.45f + 0.55f * prog),
            start = start,
            end = end,
            strokeWidth = (2.2f + 2.8f * prog),
            blendMode = BlendMode.Plus
        )
        // Бликующая звезда-прицел в центре линии телеграфа
        val glintSize = (size.width * (0.09f + 0.08f * prog)).coerceAtLeast(10f)
        val tex = if (isSlash) vfx.slashTelegraph ?: vfx.starFlare else vfx.starFlare
        tex?.let { t ->
            rotate(degrees = atan2(dy, dx) * (180f / PI.toFloat()), pivot = Offset(midX, midY)) {
                drawAdditiveSpriteCentered(t, midX, midY, glintSize, alpha = 0.35f + 0.60f * prog, tint = warnCore)
            }
        }
    } else {
        val activeP = ((b.timer - b.telegraphSec) / b.activeSec.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
        val fade = (1f - activeP * activeP).coerceIn(0f, 1f)
        if (b.kind == 3) {
            // Размашистые изогнутые ало-розовые разрезы реальности с дымным шлейфом на чёрном экране (Фаза 3, Фото 1!)
            val bow = (len * 0.24f).coerceIn(32f, 130f) * (1f - activeP * 0.28f)
            val halfW = (beamW * 0.92f * (0.58f + 0.52f * fade)).coerceAtLeast(4f)
            fun buildCurvedArc(offsetN: Float, widthScale: Float): Path {
                val hw = halfW * widthScale
                return Path().apply {
                    moveTo(start.x, start.y)
                    quadraticTo(
                        midX + nx * (bow + offsetN + hw),
                        midY + ny * (bow + offsetN + hw),
                        end.x,
                        end.y
                    )
                    quadraticTo(
                        midX + nx * (bow + offsetN - hw),
                        midY + ny * (bow + offsetN - hw),
                        start.x,
                        start.y
                    )
                    close()
                }
            }
            // Широкий дымно-алый смазанный шлейф движения позади дуги
            drawPath(
                path = buildCurvedArc(-halfW * 2.4f, 4.6f),
                color = Color(0xFF3A1014).copy(alpha = 0.42f * fade)
            )
            drawPath(
                path = buildCurvedArc(-halfW * 1.15f, 2.75f),
                color = Color(0xFFAA2030).copy(alpha = 0.45f * fade),
                blendMode = BlendMode.Plus
            )
            // Внешнее пылающее ало-розовое свечение дуги + вспомогательные параллельные дуги-лезвия
            drawPath(
                path = buildCurvedArc(0f, 1.95f),
                color = Color(0xFFFF3855).copy(alpha = 0.72f * fade),
                blendMode = BlendMode.Plus
            )
            drawPath(
                path = buildCurvedArc(-halfW * 0.95f, 0.48f),
                color = Color(0xFFFF8899).copy(alpha = 0.70f * fade),
                blendMode = BlendMode.Plus
            )
            drawPath(
                path = buildCurvedArc(halfW * 0.90f, 0.42f),
                color = Color(0xFFFF7A8A).copy(alpha = 0.65f * fade),
                blendMode = BlendMode.Plus
            )
            // Ослепительное розово-белое ядро разреза
            drawPath(
                path = buildCurvedArc(0f, 1.05f),
                color = Color(0xFFFFD6DC).copy(alpha = 0.94f * fade),
                blendMode = BlendMode.Plus
            )
            drawPath(
                path = buildCurvedArc(0f, 0.48f),
                color = Color.White.copy(alpha = fade),
                blendMode = BlendMode.Plus
            )
            vfx.starFlare?.let { sf ->
                drawAdditiveSpriteCentered(
                    sf,
                    midX + nx * bow * 0.5f,
                    midY + ny * bow * 0.5f,
                    beamW * 4.8f * fade,
                    alpha = 0.92f * fade,
                    tint = Color(0xFFFFC0CB)
                )
            }
        } else if (b.kind == 2) {
            // Изогнутый конусообразный катана-разрез с хроматическим RGB-расколом (VergilScreenSlice)
            val bow = 12f * (1f - activeP * 0.4f)
            val halfW = (beamW * 0.72f * (0.6f + 0.6f * fade)).coerceAtLeast(3f)
            fun buildSlashRibbon(offsetX: Float, offsetY: Float, widthScale: Float): Path {
                val hw = halfW * widthScale
                return Path().apply {
                    moveTo(start.x + offsetX, start.y + offsetY)
                    quadraticTo(
                        midX + nx * (bow + hw) + offsetX,
                        midY + ny * (bow + hw) + offsetY,
                        end.x + offsetX,
                        end.y + offsetY
                    )
                    quadraticTo(
                        midX + nx * (bow - hw) + offsetX,
                        midY + ny * (bow - hw) + offsetY,
                        start.x + offsetX,
                        start.y + offsetY
                    )
                    close()
                }
            }
            drawPath(
                path = buildSlashRibbon(-nx * 4.5f, -ny * 4.5f, 1.35f),
                color = Color(0xFFFF2A5F).copy(alpha = 0.68f * fade),
                blendMode = BlendMode.Plus
            )
            drawPath(
                path = buildSlashRibbon(nx * 4.5f, ny * 4.5f, 1.35f),
                color = Color(0xFF39C5BB).copy(alpha = 0.68f * fade),
                blendMode = BlendMode.Plus
            )
            drawPath(
                path = buildSlashRibbon(0f, 0f, 0.85f),
                color = Color(0xFFE0FFFF).copy(alpha = 0.92f * fade),
                blendMode = BlendMode.Plus
            )
            drawPath(
                path = buildSlashRibbon(0f, 0f, 0.42f),
                color = Color.White.copy(alpha = fade),
                blendMode = BlendMode.Plus
            )
            vfx.starFlare?.let { sf ->
                drawAdditiveSpriteCentered(sf, midX, midY, beamW * 4.2f * fade, alpha = fade, tint = Color(0xFFA5F3FC))
            }
        } else {
            // Портальный / солнечный луч с HDR-оболочкой и вспышкой в портале
            val activeColor = if (b.kind == 1) Color(0xFFFF9F1C) else Color(0xFFFFD166)
            drawLine(
                color = activeColor.copy(alpha = 0.55f * fade),
                start = start,
                end = end,
                strokeWidth = beamW * 1.75f * (0.7f + 0.3f * fade),
                cap = StrokeCap.Round,
                blendMode = BlendMode.Plus
            )
            drawLine(
                color = Color(0xFFFFF3B0).copy(alpha = 0.85f * fade),
                start = start,
                end = end,
                strokeWidth = beamW * 0.95f * fade,
                cap = StrokeCap.Round,
                blendMode = BlendMode.Plus
            )
            drawLine(
                color = Color.White.copy(alpha = fade),
                start = start,
                end = end,
                strokeWidth = beamW * 0.42f * fade,
                cap = StrokeCap.Round,
                blendMode = BlendMode.Plus
            )
            vfx.bloomFlare?.let { bf ->
                rotate(degrees = elapsed * 180f, pivot = start) {
                    drawAdditiveSpriteCentered(bf, start.x, start.y, beamW * 4.5f, alpha = 0.85f * fade, tint = activeColor)
                }
            }
        }
    }
}

private fun DrawScope.drawScreenCracks(
    cracks: List<NamelessDeityEngine.ScreenSplitCrack>,
    shakeOffsetX: Float,
    shakeOffsetY: Float
) {
    for (cr in cracks) {
        val alpha = (cr.life / cr.maxLife.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
        val x1 = cr.x1 * size.width + shakeOffsetX
        val y1 = cr.y1 * size.height + shakeOffsetY
        val x2 = cr.x2 * size.width + shakeOffsetX
        val y2 = cr.y2 * size.height + shakeOffsetY
        val dx = x2 - x1
        val dy = y2 - y1
        val len = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
        val nx = -dy / len
        val ny = dx / len

        val crackPath = Path().apply {
            moveTo(x1, y1)
            val segments = 7
            for (s in 1 until segments) {
                val t = s.toFloat() / segments
                val jitter = sin(cr.seed * 41f + s * 3.7f) * 9f * alpha
                lineTo(x1 + dx * t + nx * jitter, y1 + dy * t + ny * jitter)
            }
            lineTo(x2, y2)
        }
        drawPath(
            path = crackPath,
            color = Color(0xFFFF2A5F).copy(alpha = alpha * 0.48f),
            style = Stroke(width = 5.5f * alpha),
            blendMode = BlendMode.Plus
        )
        drawPath(
            path = crackPath,
            color = Color(0xFF70E4FF).copy(alpha = alpha * 0.65f),
            style = Stroke(width = 2.6f * alpha),
            blendMode = BlendMode.Plus
        )
        drawPath(
            path = crackPath,
            color = Color.White.copy(alpha = alpha * 0.85f),
            style = Stroke(width = 1.2f * alpha),
            blendMode = BlendMode.Plus
        )
    }
}

private fun DrawScope.drawSuperCosmicBeam(
    scb: NamelessDeityEngine.SuperCosmicBeamState,
    shakeOffsetX: Float,
    shakeOffsetY: Float,
    elapsed: Float,
    vfx: NamelessDeityVfxAssets
) {
    val ox = scb.originX * size.width + shakeOffsetX
    val oy = scb.originY * size.height + shakeOffsetY
    val ux = cos(scb.angle)
    val uy = sin(scb.angle)
    val nx = -uy
    val ny = ux
    val lenPx = max(size.width, size.height) * 1.55f

    val chargeP = (scb.timer / scb.chargeDuration.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
    val sweepP = (scb.sweptRad / (2f * PI.toFloat())).coerceIn(0f, 1f)
    val endFade = if (sweepP > 0.90f) ((1f - sweepP) / 0.10f).coerceIn(0f, 1f) else 1f
    val ringAlpha = (if (scb.timer < scb.chargeDuration) (0.28f + 0.72f * chargeP) else endFade).coerceIn(0f, 1f)

    // Точка пентаграммы-излучателя слегка вынесена вдоль оси луча и ПОВОРАЧИВАЕТСЯ ВМЕСТЕ С ЛУЧОМ!
    val emitterOffset = size.width * 0.12f
    val ex = ox + ux * emitterOffset
    val ey = oy + uy * emitterOffset
    val endPt = Offset(ex + ux * lenPx, ey + uy * lenPx)
    val beamDeg = scb.angle * (180f / PI.toFloat())

    val violetDeep = Color(0xFF3B0F8C)
    val violetMid = Color(0xFF8B3DFF)
    val violetBright = Color(0xFFE0AAFF)

    // ==================== 1. Космический луч, бьющий ИЗ ПЕНТАГРАММЫ (Фото 3) ====================
    if (scb.timer < scb.chargeDuration) {
        drawLine(
            color = violetMid.copy(alpha = 0.28f + 0.48f * chargeP),
            start = Offset(ex, ey),
            end = endPt,
            strokeWidth = (22f * (1f - chargeP * 0.58f)).coerceAtLeast(4f),
            blendMode = BlendMode.Plus
        )
        drawLine(
            color = Color(0xFFE9D5FF).copy(alpha = 0.55f + 0.45f * chargeP),
            start = Offset(ex, ey),
            end = endPt,
            strokeWidth = 3.5f + 2.5f * chargeP,
            blendMode = BlendMode.Plus
        )
    } else {
        val pulse = 1f + 0.08f * sin(elapsed * 44f)
        val beamW = scb.widthNorm * size.width * pulse * endFade

        // Глубокий индиго-фиолетовый космический ореол (как на Фото 3)
        drawLine(
            color = violetDeep.copy(alpha = 0.62f * endFade),
            start = Offset(ex, ey),
            end = endPt,
            strokeWidth = (beamW * 2.55f).coerceAtLeast(10f),
            cap = StrokeCap.Round,
            blendMode = BlendMode.Plus
        )
        // Насыщенный неоново-фиолетовый столб
        drawLine(
            color = violetMid.copy(alpha = 0.72f * endFade),
            start = Offset(ex, ey),
            end = endPt,
            strokeWidth = (beamW * 1.78f).coerceAtLeast(8f),
            cap = StrokeCap.Round,
            blendMode = BlendMode.Plus
        )
        // Внутренние переливающиеся лавандовые ленты космической плазмы вдоль луча
        for (ribbon in -2..2) {
            val offsetFrac = ribbon * 0.34f
            val wavePhase = elapsed * 22f + ribbon * 1.4f
            val rPath = Path().apply {
                val segs = 16
                for (s in 0..segs) {
                    val f = s.toFloat() / segs.toFloat()
                    val dist = f * lenPx
                    val wobble = sin(wavePhase - f * 14f) * (beamW * 0.16f)
                    val lateral = offsetFrac * beamW * 0.85f + wobble
                    val px = ex + ux * dist + nx * lateral
                    val py = ey + uy * dist + ny * lateral
                    if (s == 0) moveTo(px, py) else lineTo(px, py)
                }
            }
            val ribColor = if (ribbon % 2 == 0) Color(0xFFE9D5FF) else Color(0xFF90D5FF)
            drawPath(
                path = rPath,
                color = ribColor.copy(alpha = (0.52f - abs(ribbon) * 0.08f) * endFade),
                style = Stroke(width = (beamW * 0.24f).coerceAtLeast(3f), cap = StrokeCap.Round),
                blendMode = BlendMode.Plus
            )
        }
        // Бегущие звёздные искры внутри луча (как на Фото 3!)
        for (mote in 0 until 22) {
            val flow = ((elapsed * 1.85f + mote * 0.137f) % 1f)
            val dist = flow * lenPx * 0.82f
            val side = sin(mote * 3.7f + elapsed * 4f) * (beamW * 0.65f)
            val mx = ex + ux * dist + nx * side
            val my = ey + uy * dist + ny * side
            val mr = (2.2f + (mote % 3) * 1.6f) * endFade
            drawCircle(
                color = Color.White.copy(alpha = (0.85f * (1f - flow * 0.5f) * endFade).coerceIn(0f, 1f)),
                radius = mr.coerceAtLeast(1f),
                center = Offset(mx, my),
                blendMode = BlendMode.Plus
            )
        }
        // Внутренний лавандово-белый поток и ослепительный белый сердечник
        drawLine(
            color = Color(0xFFF3E8FF).copy(alpha = 0.92f * endFade),
            start = Offset(ex, ey),
            end = endPt,
            strokeWidth = (beamW * 0.96f).coerceAtLeast(5f),
            cap = StrokeCap.Round,
            blendMode = BlendMode.Plus
        )
        drawLine(
            color = Color.White.copy(alpha = endFade),
            start = Offset(ex, ey),
            end = endPt,
            strokeWidth = (beamW * 0.48f).coerceAtLeast(3f),
            cap = StrokeCap.Round,
            blendMode = BlendMode.Plus
        )
    }

    // ==================== 2. Вращающаяся 3D-пентаграмма в основании луча (поворачивается вместе с лучом, как на Фото 3!) ====================
    val pentR = (size.width * (0.20f + 0.05f * chargeP)).coerceAtLeast(34f)
    rotate(degrees = beamDeg - 90f, pivot = Offset(ex, ey)) {
        // Перспективное сжатие вдоль оси луча (scaleY = 0.42f), чтобы пентаграмма смотрела ровно в сторону выстрела!
        drawScale(scaleX = 1.0f, scaleY = 0.42f, pivot = Offset(ex, ey)) {
            // Ореол пентаграммы
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.65f * ringAlpha),
                        violetBright.copy(alpha = 0.55f * ringAlpha),
                        violetDeep.copy(alpha = 0.68f * ringAlpha),
                        Color.Transparent
                    ),
                    center = Offset(ex, ey),
                    radius = pentR * 1.22f
                ),
                radius = pentR * 1.22f,
                center = Offset(ex, ey),
                blendMode = BlendMode.Plus
            )

            // Официальная текстура магического круга WotG (nd_vfx_magic_circle + center)
            vfx.magicCircle?.let { mc ->
                rotate(degrees = elapsed * 42f * scb.sweepDir, pivot = Offset(ex, ey)) {
                    drawAdditiveSpriteCentered(mc, ex, ey, pentR * 2.12f, alpha = 0.92f * ringAlpha, tint = Color(0xFFE8CCFF))
                }
            }
            vfx.magicCircleCenter?.let { mcc ->
                rotate(degrees = -elapsed * 64f * scb.sweepDir, pivot = Offset(ex, ey)) {
                    drawAdditiveSpriteCentered(mcc, ex, ey, pentR * 1.15f, alpha = 0.88f * ringAlpha, tint = Color.White)
                }
            }

            // Внешнее двойное священное кольцо и 10 связанных кружков-рун по ободу (Фото 3)
            drawCircle(
                color = Color(0xFF2E1065).copy(alpha = 0.72f * ringAlpha),
                radius = pentR * 0.94f,
                center = Offset(ex, ey),
                style = Stroke(width = pentR * 0.16f)
            )
            drawCircle(
                color = violetBright.copy(alpha = 0.96f * ringAlpha),
                radius = pentR * 1.02f,
                center = Offset(ex, ey),
                style = Stroke(width = 6.0f),
                blendMode = BlendMode.Plus
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.98f * ringAlpha),
                radius = pentR * 1.02f,
                center = Offset(ex, ey),
                style = Stroke(width = 2.4f),
                blendMode = BlendMode.Plus
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.92f * ringAlpha),
                radius = pentR * 0.78f,
                center = Offset(ex, ey),
                style = Stroke(width = 3.2f),
                blendMode = BlendMode.Plus
            )

            // Чёткая 5-конечная светящаяся пентаграмма внутри круга (вращается вместе с зарядкой и лучом!)
            val spinRad = elapsed * 1.35f * scb.sweepDir
            val starR = pentR * 0.75f
            val pentagramPath = Path()
            val starOrder = intArrayOf(0, 2, 4, 1, 3, 0)
            for (i in starOrder.indices) {
                val a = spinRad + starOrder[i] * (2f * PI.toFloat() / 5f)
                val px = ex + cos(a) * starR
                val py = ey + sin(a) * starR
                if (i == 0) pentagramPath.moveTo(px, py) else pentagramPath.lineTo(px, py)
            }
            drawPath(
                path = pentagramPath,
                color = violetBright.copy(alpha = 0.90f * ringAlpha),
                style = Stroke(width = 5.5f, join = StrokeJoin.Round),
                blendMode = BlendMode.Plus
            )
            drawPath(
                path = pentagramPath,
                color = Color.White.copy(alpha = 0.98f * ringAlpha),
                style = Stroke(width = 2.4f, join = StrokeJoin.Round),
                blendMode = BlendMode.Plus
            )

            // Малые рунные круги-цепи по ободу (как на Фото 3)
            val nodeCount = 10
            val nodeOrbitR = pentR * 0.88f
            val nodeR = (pentR * 0.072f).coerceAtLeast(3.5f)
            for (n in 0 until nodeCount) {
                val a = -spinRad * 0.65f + n * (2f * PI.toFloat() / nodeCount)
                val rnx = ex + cos(a) * nodeOrbitR
                val rny = ey + sin(a) * nodeOrbitR
                drawCircle(
                    color = Color.White.copy(alpha = 0.95f * ringAlpha),
                    radius = nodeR,
                    center = Offset(rnx, rny),
                    style = Stroke(width = 2.2f),
                    blendMode = BlendMode.Plus
                )
            }
        }
    }

    // Ослепительная звезда-вспышка прямо в центре устья пентаграммы
    vfx.starFlare?.let { sf ->
        val flareSize = if (scb.timer < scb.chargeDuration) {
            size.width * (0.24f + 0.30f * chargeP)
        } else {
            size.width * 0.56f * (1f + 0.08f * sin(elapsed * 44f)) * endFade
        }
        rotate(degrees = -elapsed * 110f, pivot = Offset(ex, ey)) {
            drawAdditiveSpriteCentered(sf, ex, ey, flareSize, alpha = 0.96f * ringAlpha, tint = Color.White)
        }
    }
}

private fun DrawScope.drawSwordConstellation(
    hx: Float,
    hy: Float,
    angleRad: Float,
    slashProgress: Float,
    slashDir: Int,
    lungePhase: Int,
    lockAimAngle: Float,
    elapsed: Float,
    vfx: NamelessDeityVfxAssets
) {
    // Удлинённый величественный клинок-созвездие (0.72 ширины арены)
    val bladeLen = size.width * 0.72f
    val deg = angleRad * (180f / PI.toFloat())

    if (lungePhase == 1) {
        val aimEnd = Offset(hx + cos(lockAimAngle) * size.width * 1.55f, hy + sin(lockAimAngle) * size.width * 1.55f)
        drawLine(
            color = Color(0xFFFF3864).copy(alpha = 0.42f),
            start = Offset(hx, hy),
            end = aimEnd,
            strokeWidth = 9f,
            blendMode = BlendMode.Plus
        )
        drawLine(
            color = Color(0xFF80FFFA).copy(alpha = 0.85f),
            start = Offset(hx, hy),
            end = aimEnd,
            strokeWidth = 2.6f,
            blendMode = BlendMode.Plus
        )
    }

    rotate(degrees = deg, pivot = Offset(hx, hy)) {
        if (lungePhase == 2 || slashProgress > 0.58f) {
            val sweepPath = Path().apply {
                moveTo(hx, hy)
                lineTo(hx + bladeLen * 1.08f, hy)
                quadraticTo(
                    hx + bladeLen * 0.88f,
                    hy - slashDir * bladeLen * 0.54f,
                    hx + bladeLen * 0.14f,
                    hy - slashDir * bladeLen * 0.24f
                )
                close()
            }
            drawPath(
                path = sweepPath,
                color = Color(0xFFFF2A5F).copy(alpha = 0.26f),
                blendMode = BlendMode.Plus
            )
            drawPath(
                path = sweepPath,
                color = Color(0xFFFFD875).copy(alpha = 0.34f),
                blendMode = BlendMode.Plus
            )
            drawPath(
                path = sweepPath,
                color = Color(0xFF70E4FF).copy(alpha = 0.26f),
                blendMode = BlendMode.Plus
            )
        }

        val guardX = hx + bladeLen * 0.15f
        val guardHalf = bladeLen * 0.14f
        val tipX = hx + bladeLen * 1.08f
        val swordOutline = Path().apply {
            moveTo(hx, hy)
            lineTo(guardX, hy - guardHalf)
            lineTo(guardX + bladeLen * 0.08f, hy - guardHalf * 0.42f)
            lineTo(tipX, hy)
            lineTo(guardX + bladeLen * 0.08f, hy + guardHalf * 0.42f)
            lineTo(guardX, hy + guardHalf)
            close()
        }
        drawPath(swordOutline, color = Color(0xFFFFB703).copy(alpha = 0.42f), blendMode = BlendMode.Plus)
        drawPath(swordOutline, color = Color(0xFFFFF3B0).copy(alpha = 0.94f), style = Stroke(width = 3.6f), blendMode = BlendMode.Plus)
        drawLine(
            color = Color.White,
            start = Offset(hx, hy),
            end = Offset(tipX, hy),
            strokeWidth = 7.5f,
            cap = StrokeCap.Round,
            blendMode = BlendMode.Plus
        )

        if (lungePhase == 1) {
            vfx.starFlare?.let { sf ->
                rotate(degrees = elapsed * 220f, pivot = Offset(guardX, hy)) {
                    drawAdditiveSpriteCentered(sf, guardX, hy, size.width * 0.34f, alpha = 0.98f, tint = Color(0xFF80FFFA))
                }
            }
        }

        val starNodes = listOf(
            Offset(guardX, hy - guardHalf),
            Offset(guardX, hy + guardHalf),
            Offset(hx + bladeLen * 0.36f, hy),
            Offset(hx + bladeLen * 0.60f, hy),
            Offset(hx + bladeLen * 0.84f, hy),
            Offset(tipX, hy)
        )
        vfx.starFlare?.let { sf ->
            for ((idx, pt) in starNodes.withIndex()) {
                val sz = if (idx == starNodes.lastIndex) size.width * 0.16f else size.width * 0.09f
                rotate(degrees = elapsed * 95f + idx * 35f, pivot = pt) {
                    drawAdditiveSpriteCentered(sf, pt.x, pt.y, sz, alpha = 0.94f, tint = Color(0xFFFFE59E))
                }
            }
        }

        vfx.fist?.let { fistImg ->
            drawSpriteCentered(fistImg, hx, hy, size.width * 0.155f, alpha = 0.95f)
        }
    }
}

private fun DrawScope.drawSmashFistPair(
    sf: NamelessDeityEngine.SmashFistPair,
    shakeOffsetX: Float,
    shakeOffsetY: Float,
    elapsed: Float,
    rig: NamelessDeityRig,
    vfx: NamelessDeityVfxAssets
) {
    val cx = sf.centerX * size.width + shakeOffsetX
    val cy = sf.centerY * size.height + shakeOffsetY
    val deg = sf.angle * (180f / PI.toFloat())
    val inChaseSpin = sf.timer < sf.chaseSpinSec
    val inFreeze = sf.timer >= sf.chaseSpinSec && sf.timer < sf.telegraphSec
    val inSlamOrAfter = sf.timer >= sf.telegraphSec
    val sep = (sf.orbitRadiusNorm * size.width).coerceAtLeast(size.width * 0.035f)

    if (inChaseSpin) {
        val spinP = (sf.timer / sf.chaseSpinSec.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
        val arcSweep = 55f + 65f * spinP
        drawArc(
            color = Color(0xFFFF3864).copy(alpha = 0.38f + 0.25f * spinP),
            startAngle = deg - arcSweep,
            sweepAngle = arcSweep,
            useCenter = false,
            topLeft = Offset(cx - sep, cy - sep),
            size = Size(sep * 2f, sep * 2f),
            style = Stroke(width = 8f, cap = StrokeCap.Round),
            blendMode = BlendMode.Plus
        )
        drawArc(
            color = Color(0xFFFFD875).copy(alpha = 0.42f + 0.30f * spinP),
            startAngle = deg + 180f - arcSweep,
            sweepAngle = arcSweep,
            useCenter = false,
            topLeft = Offset(cx - sep, cy - sep),
            size = Size(sep * 2f, sep * 2f),
            style = Stroke(width = 8f, cap = StrokeCap.Round),
            blendMode = BlendMode.Plus
        )
    }

    rotate(degrees = deg, pivot = Offset(cx, cy)) {
        val bandH = size.height * 0.072f
        if (inFreeze) {
            val freezeP = ((sf.timer - sf.chaseSpinSec) / sf.freezeSec.coerceAtLeast(0.03f)).coerceIn(0f, 1f)
            drawRect(
                color = Color(0xFFFF2A5F).copy(alpha = 0.24f + 0.28f * freezeP),
                topLeft = Offset(cx - sep * 1.15f, cy - bandH * 0.5f),
                size = Size(sep * 2.3f, bandH),
                blendMode = BlendMode.Plus
            )
            drawLine(
                color = Color.White.copy(alpha = 0.85f + 0.15f * freezeP),
                start = Offset(cx - sep, cy),
                end = Offset(cx + sep, cy),
                strokeWidth = 4.2f,
                blendMode = BlendMode.Plus
            )
        } else if (inChaseSpin) {
            drawLine(
                color = Color(0xFFFFE59E).copy(alpha = 0.28f),
                start = Offset(cx - sep, cy),
                end = Offset(cx + sep, cy),
                strokeWidth = 2f,
                blendMode = BlendMode.Plus
            )
        }

        val fistAlpha = if (sf.timer > sf.telegraphSec + sf.slamSec) {
            (1f - (sf.timer - sf.telegraphSec - sf.slamSec) / sf.lingerSec.coerceAtLeast(0.03f)).coerceIn(0f, 1f)
        } else 1f
        val fistW = size.width * 0.24f
        val fistTex = vfx.fist ?: rig.hand
        if (fistTex != null) {
            drawSpriteCentered(fistTex, cx - sep, cy, fistW, alpha = fistAlpha)
            drawScale(scaleX = -1f, scaleY = 1f, pivot = Offset(cx + sep, cy)) {
                drawSpriteCentered(fistTex, cx + sep, cy, fistW, alpha = fistAlpha)
            }
        } else {
            drawCircle(color = Color(0xFFFFE59E).copy(alpha = fistAlpha), radius = 28f, center = Offset(cx - sep, cy))
            drawCircle(color = Color(0xFFFFE59E).copy(alpha = fistAlpha), radius = 28f, center = Offset(cx + sep, cy))
        }

        if (inFreeze) {
            vfx.starFlare?.let { sfTex ->
                drawAdditiveSpriteCentered(sfTex, cx - sep, cy, size.width * 0.20f, alpha = 0.90f, tint = Color(0xFFFFE59E))
                drawAdditiveSpriteCentered(sfTex, cx + sep, cy, size.width * 0.20f, alpha = 0.90f, tint = Color(0xFFFFE59E))
            }
        }

        if (inSlamOrAfter) {
            vfx.glowRing?.let { gr ->
                val ringW = size.width * (0.18f + (1f - fistAlpha) * 0.62f)
                drawAdditiveSpriteCentered(gr, cx, cy, ringW, alpha = fistAlpha * 0.88f, tint = Color(0xFFFF4D6D))
            }
            vfx.starFlare?.let { sfTex ->
                drawAdditiveSpriteCentered(sfTex, cx, cy, size.width * 0.45f * fistAlpha, alpha = fistAlpha, tint = Color.White)
            }
            val bolt = Path().apply {
                val leftX = cx - size.width * 0.50f
                val span = size.width * 1.00f
                moveTo(leftX, cy)
                for (k in 1..8) {
                    val bx = leftX + span * (k / 9f)
                    val by = cy + sin(elapsed * 65f + k * 2.9f) * 14f * fistAlpha
                    lineTo(bx, by)
                }
                lineTo(cx + size.width * 0.50f, cy)
            }
            drawPath(bolt, color = Color(0xFF39C5BB).copy(alpha = fistAlpha * 0.82f), style = Stroke(width = 8f * fistAlpha), blendMode = BlendMode.Plus)
            drawPath(bolt, color = Color.White.copy(alpha = fistAlpha), style = Stroke(width = 3.5f * fistAlpha), blendMode = BlendMode.Plus)
        }
    }
}

private fun DrawScope.drawDeityProjectile(
    p: NamelessDeityEngine.Projectile?,
    cx: Float,
    cy: Float,
    radiusPx: Float,
    kind: Int,
    elapsed: Float,
    shakeOffsetX: Float,
    shakeOffsetY: Float,
    vfx: NamelessDeityVfxAssets
) {
    val outerColor = when (kind) {
        0 -> Color(0xFFFFC857)
        1 -> Color(0xFF70E4FF)
        2 -> Color(0xFFFF3864)
        else -> Color(0xFFF5693D)
    }
    val secondaryColor = when (kind) {
        0 -> Color(0xFF39C5BB)
        1 -> Color(0xFFC084FC)
        2 -> Color(0xFFFFD875)
        else -> Color(0xFF9D4EDD)
    }

    // 1. Многоцветный конусообразный шлейф позади снаряда (HDR BlendMode.Plus)
    if (p != null && p.trailCount >= 2) {
        var prevX = cx
        var prevY = cy
        for (i in 0 until p.trailCount) {
            val tx = p.trailX[i] * size.width + shakeOffsetX
            val ty = p.trailY[i] * size.height + shakeOffsetY
            val frac = 1f - (i.toFloat() / p.trailCount.toFloat())
            val segAlpha = frac * frac * 0.72f
            val segW = (radiusPx * 1.45f * frac).coerceAtLeast(1.8f)
            drawLine(
                color = lerp(secondaryColor, outerColor, frac).copy(alpha = segAlpha),
                start = Offset(prevX, prevY),
                end = Offset(tx, ty),
                strokeWidth = segW,
                cap = StrokeCap.Round,
                blendMode = BlendMode.Plus
            )
            drawLine(
                color = Color.White.copy(alpha = segAlpha * 0.65f),
                start = Offset(prevX, prevY),
                end = Offset(tx, ty),
                strokeWidth = (segW * 0.42f).coerceAtLeast(1f),
                cap = StrokeCap.Round,
                blendMode = BlendMode.Plus
            )
            prevX = tx
            prevY = ty
        }
    }

    val velDeg = if (p != null && (p.vx != 0f || p.vy != 0f)) {
        atan2(p.vy * size.height, p.vx * size.width) * (180f / PI.toFloat())
    } else {
        elapsed * 140f
    }

    // 2. Оригинальные спрайты снарядов WotG по типу атаки
    when (kind) {
        0 -> {
            // ArcingStarburst.cs: встречное свечение Turquoise + Gold + 6-кадровый анимированный спрайт
            vfx.bloomFlare?.let { bf ->
                drawAdditiveSpriteCentered(bf, cx, cy, radiusPx * 3.4f, alpha = 0.58f, tint = Color(0xFF39C5BB))
                drawAdditiveSpriteCentered(bf, cx, cy, radiusPx * 2.5f, alpha = 0.76f, tint = Color(0xFFFFD875))
            }
            val sheet = vfx.arcingStarburst
            if (sheet != null) {
                val frame = ((elapsed * 12f).toInt() % 6 + 6) % 6
                rotate(degrees = velDeg + 90f, pivot = Offset(cx, cy)) {
                    drawSpriteSheetFrameCentered(
                        image = sheet,
                        frameIndex = frame,
                        totalFrames = 6,
                        centerX = cx,
                        centerY = cy,
                        targetWidth = radiusPx * 2.7f,
                        alpha = 1f,
                        tint = Color(0xFFFFF3C4),
                        additive = true
                    )
                }
            } else {
                drawFallbackStarProjectile(cx, cy, radiusPx, outerColor, elapsed)
            }
        }
        1 -> {
            // LightDagger.png + LightDaggerBloom.png, ориентированные по вектору полёта
            val dagger = vfx.lightDagger
            val bloom = vfx.lightDaggerBloom
            if (dagger != null) {
                rotate(degrees = velDeg + 90f, pivot = Offset(cx, cy)) {
                    bloom?.let { bImg ->
                        drawAdditiveSpriteCentered(bImg, cx, cy, radiusPx * 3.8f, alpha = 0.85f, tint = Color(0xFF8BE9FD))
                    }
                    drawSpriteCentered(dagger, cx, cy, radiusPx * 2.8f, alpha = 1f)
                }
                vfx.starFlare?.let { sf ->
                    drawAdditiveSpriteCentered(sf, cx, cy, radiusPx * 2.2f, alpha = 0.72f, tint = Color.White)
                }
            } else {
                drawFallbackStarProjectile(cx, cy, radiusPx, outerColor, elapsed)
            }
        }
        2 -> {
            // Starburst.png (6 кадров) + ало-золотое HDR-сияние
            vfx.bloomFlare?.let { bf ->
                drawAdditiveSpriteCentered(bf, cx, cy, radiusPx * 3.2f, alpha = 0.72f, tint = Color(0xFFFF3864))
            }
            val sheet = vfx.starburst
            if (sheet != null) {
                val frame = ((elapsed * 11f).toInt() % 6 + 6) % 6
                rotate(degrees = elapsed * 140f, pivot = Offset(cx, cy)) {
                    drawSpriteSheetFrameCentered(
                        image = sheet,
                        frameIndex = frame,
                        totalFrames = 6,
                        centerX = cx,
                        centerY = cy,
                        targetWidth = radiusPx * 2.6f,
                        alpha = 1f,
                        tint = Color(0xFFFFC2D1),
                        additive = false
                    )
                }
            } else {
                drawFallbackStarProjectile(cx, cy, radiusPx, outerColor, elapsed)
            }
            vfx.starFlare?.let { sf ->
                drawAdditiveSpriteCentered(sf, cx, cy, radiusPx * 2.2f, alpha = 0.75f, tint = Color(0xFFFFD875))
            }
        }
        4 -> {
            // Боевой световой клинок со Скрина 4: полый белый ромб-навершие + крестовина + игла + цепочка затухающих ромбов позади!
            val bladeLen = (radiusPx * 4.8f).coerceAtLeast(28f)
            val pommelR = (radiusPx * 0.72f).coerceAtLeast(5.5f)
            rotate(degrees = velDeg, pivot = Offset(cx, cy)) {
                // 1. Шлейф из 5 затухающих полых ромбов (◇) позади клинка
                for (k in 1..5) {
                    val backX = cx - pommelR * 2.1f - k * (pommelR * 2.15f)
                    val a = ((1f - k / 6.2f) * 0.78f).coerceIn(0f, 1f)
                    val dr = (pommelR * (1f - k * 0.10f)).coerceAtLeast(2.5f)
                    val trailDiamond = Path().apply {
                        moveTo(backX + dr, cy)
                        lineTo(backX, cy - dr)
                        lineTo(backX - dr, cy)
                        lineTo(backX, cy + dr)
                        close()
                    }
                    val col = if (k % 2 == 0) Color(0xFF9F7AEA) else Color(0xFF70E4FF)
                    drawPath(trailDiamond, color = col.copy(alpha = a * 0.40f), blendMode = BlendMode.Plus)
                    drawPath(trailDiamond, color = col.copy(alpha = a), style = Stroke(width = 2.0f), blendMode = BlendMode.Plus)
                }

                // 2. Главный светящийся белый полый ромб на рукояти (◇)
                val pommelX = cx - bladeLen * 0.28f
                val pommelPath = Path().apply {
                    moveTo(pommelX + pommelR, cy)
                    lineTo(pommelX, cy - pommelR)
                    lineTo(pommelX - pommelR, cy)
                    lineTo(pommelX, cy + pommelR)
                    close()
                }
                drawPath(pommelPath, color = Color(0xFF0A0D18).copy(alpha = 0.85f))
                drawPath(pommelPath, color = Color(0xFF8BE9FD).copy(alpha = 0.75f), style = Stroke(width = 4.6f), blendMode = BlendMode.Plus)
                drawPath(pommelPath, color = Color.White, style = Stroke(width = 2.4f), blendMode = BlendMode.Plus)

                // 3. Крестовина + острое бело-бирюзовое лезвие-игла
                val guardX = pommelX + pommelR * 1.95f
                val tipX = cx + bladeLen * 0.78f
                val guardHalf = (pommelR * 1.25f).coerceAtLeast(6f)
                val bladePath = Path().apply {
                    moveTo(pommelX + pommelR * 0.9f, cy)
                    lineTo(guardX, cy - guardHalf)
                    lineTo(guardX + pommelR * 0.65f, cy - pommelR * 0.42f)
                    lineTo(tipX, cy)
                    lineTo(guardX + pommelR * 0.65f, cy + pommelR * 0.42f)
                    lineTo(guardX, cy + guardHalf)
                    close()
                }
                drawPath(bladePath, color = Color(0xFF70E4FF).copy(alpha = 0.68f), style = Stroke(width = 6.5f, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
                drawPath(bladePath, color = Color.White, blendMode = BlendMode.Plus)
                drawLine(
                    color = Color.White,
                    start = Offset(pommelX + pommelR, cy),
                    end = Offset(tipX + bladeLen * 0.14f, cy),
                    strokeWidth = (radiusPx * 0.34f).coerceAtLeast(2.4f),
                    cap = StrokeCap.Round,
                    blendMode = BlendMode.Plus
                )
            }
            vfx.lightDaggerBloom?.let { bImg ->
                rotate(degrees = velDeg + 90f, pivot = Offset(cx, cy)) {
                    drawAdditiveSpriteCentered(bImg, cx, cy, radiusPx * 4.4f, alpha = 0.65f, tint = Color(0xFF8BE9FD))
                }
            }
        }
        else -> {
            // Плазма аккреции Квазара (огненно-оранжевая + фиолетовый ореол Гаргантюа)
            vfx.bloomFlare?.let { bf ->
                rotate(degrees = elapsed * 180f, pivot = Offset(cx, cy)) {
                    drawAdditiveSpriteCentered(bf, cx, cy, radiusPx * 3.6f, alpha = 0.85f, tint = Color(0xFFF5693D))
                }
            }
            vfx.starFlare?.let { sf ->
                rotate(degrees = -elapsed * 130f, pivot = Offset(cx, cy)) {
                    drawAdditiveSpriteCentered(sf, cx, cy, radiusPx * 2.6f, alpha = 0.92f, tint = Color(0xFFFFE59E))
                }
            } ?: drawFallbackStarProjectile(cx, cy, radiusPx, outerColor, elapsed)
            drawCircle(color = Color.White, radius = (radiusPx * 0.52f).coerceAtLeast(2f), center = Offset(cx, cy), blendMode = BlendMode.Plus)
        }
    }
}

private fun DrawScope.drawFallbackStarProjectile(
    cx: Float,
    cy: Float,
    radiusPx: Float,
    outerColor: Color,
    elapsed: Float
) {
    drawCircle(
        color = outerColor.copy(alpha = 0.35f),
        radius = radiusPx * 1.65f,
        center = Offset(cx, cy),
        blendMode = BlendMode.Plus
    )
    rotate(degrees = elapsed * 140f, pivot = Offset(cx, cy)) {
        val star = Path().apply {
            val rLong = radiusPx * 1.25f
            val rShort = radiusPx * 0.42f
            for (i in 0 until 8) {
                val r = if (i % 2 == 0) rLong else rShort
                val a = i * (PI.toFloat() / 4f)
                val px = cx + cos(a) * r
                val py = cy + sin(a) * r
                if (i == 0) moveTo(px, py) else lineTo(px, py)
            }
            close()
        }
        drawPath(star, color = outerColor, blendMode = BlendMode.Plus)
        drawCircle(color = Color.White, radius = radiusPx * 0.42f, center = Offset(cx, cy))
    }
}

private fun DrawScope.drawLightOrb(
    x: Float,
    y: Float,
    elapsed: Float,
    accent: Color,
    vfx: NamelessDeityVfxAssets
) {
    val pulse = 1f + 0.14f * sin(elapsed * 6.5f)
    val orbGlowRadius = (36f * pulse).coerceAtLeast(1f)
    vfx.starFlare?.let { sf ->
        rotate(degrees = elapsed * 55f, pivot = Offset(x, y)) {
            drawAdditiveSpriteCentered(sf, x, y, 56f * pulse, alpha = 0.85f, tint = accent)
        }
    }
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(accent.copy(alpha = 0.65f), Color.Transparent),
            center = Offset(x, y),
            radius = orbGlowRadius
        ),
        radius = orbGlowRadius,
        center = Offset(x, y),
        blendMode = BlendMode.Plus
    )
    drawCircle(
        color = accent,
        radius = 13f * pulse,
        center = Offset(x, y)
    )
    drawCircle(
        color = Color.White,
        radius = 6.5f * pulse,
        center = Offset(x, y)
    )
}

private fun DrawScope.drawCelestialClock(
    cx: Float,
    cy: Float,
    deathRadiusPx: Float,
    handAngle: Float,
    minuteAngle: Float,
    reversed: Boolean,
    elapsed: Float,
    alpha: Float,
    vfx: NamelessDeityVfxAssets
) {
    val r = deathRadiusPx.coerceAtLeast(10f)
    val baseCol = if (reversed) Color(0xFF70E4FF) else Color(0xFFFFD875)
    val col = baseCol.copy(alpha = alpha)

    vfx.magicCircle?.let { mc ->
        rotate(degrees = elapsed * (if (reversed) -38f else 22f), pivot = Offset(cx, cy)) {
            drawAdditiveSpriteCentered(mc, cx, cy, r * 2.15f, alpha = 0.28f * alpha, tint = baseCol)
        }
    }
    vfx.glowRing?.let { gr ->
        drawAdditiveSpriteCentered(gr, cx, cy, r * 2.08f, alpha = 0.55f * alpha, tint = Color(0xFFFF4D6D))
    }

    drawCircle(
        color = Color(0xFFFF4D6D).copy(alpha = alpha * 0.45f),
        radius = r * 1.03f,
        center = Offset(cx, cy),
        style = Stroke(width = 5f),
        blendMode = BlendMode.Plus
    )
    drawCircle(color = col, radius = r, center = Offset(cx, cy), style = Stroke(width = 3.5f), blendMode = BlendMode.Plus)
    drawCircle(color = col.copy(alpha = alpha * 0.55f), radius = r * 0.88f, center = Offset(cx, cy), style = Stroke(width = 1.6f), blendMode = BlendMode.Plus)
    for (h in 0 until 12) {
        val a = h * (PI.toFloat() / 6f)
        val tickInner = if (h % 3 == 0) 0.82f else 0.89f
        val tickW = if (h % 3 == 0) 4.5f else 2.5f
        val tx = cx + cos(a) * r
        val ty = cy + sin(a) * r
        drawLine(
            color = col,
            start = Offset(cx + cos(a) * r * tickInner, cy + sin(a) * r * tickInner),
            end = Offset(tx, ty),
            strokeWidth = tickW,
            blendMode = BlendMode.Plus
        )
        if (h % 3 == 0) {
            vfx.starFlare?.let { sf ->
                drawAdditiveSpriteCentered(sf, tx, ty, r * 0.16f, alpha = 0.78f * alpha, tint = baseCol)
            }
        }
    }
    drawLine(
        color = baseCol.copy(alpha = alpha * 0.55f),
        start = Offset(cx, cy),
        end = Offset(cx + cos(minuteAngle) * r * 0.74f, cy + sin(minuteAngle) * r * 0.74f),
        strokeWidth = 9f,
        cap = StrokeCap.Round,
        blendMode = BlendMode.Plus
    )
    drawLine(
        color = Color.White.copy(alpha = alpha),
        start = Offset(cx, cy),
        end = Offset(cx + cos(minuteAngle) * r * 0.74f, cy + sin(minuteAngle) * r * 0.74f),
        strokeWidth = 3.5f,
        cap = StrokeCap.Round,
        blendMode = BlendMode.Plus
    )
    drawLine(
        color = baseCol.copy(alpha = alpha * 0.65f),
        start = Offset(cx, cy),
        end = Offset(cx + cos(handAngle) * r * 0.50f, cy + sin(handAngle) * r * 0.50f),
        strokeWidth = 11f,
        cap = StrokeCap.Round,
        blendMode = BlendMode.Plus
    )
    drawLine(
        color = Color.White.copy(alpha = alpha),
        start = Offset(cx, cy),
        end = Offset(cx + cos(handAngle) * r * 0.50f, cy + sin(handAngle) * r * 0.50f),
        strokeWidth = 4.5f,
        cap = StrokeCap.Round,
        blendMode = BlendMode.Plus
    )
    vfx.starFlare?.let { sf ->
        drawAdditiveSpriteCentered(sf, cx, cy, r * 0.30f, alpha = 0.9f * alpha, tint = Color.White)
    }
}

private fun DrawScope.drawDeathChromaticBursts(
    bursts: List<NamelessDeityEngine.DeathChromaticBurst>,
    shakeOffsetX: Float,
    shakeOffsetY: Float,
    vfx: NamelessDeityVfxAssets
) {
    for (b in bursts) {
        val p = (b.timer / b.duration.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
        val alpha = (1f - p).pow(1.4f).coerceIn(0f, 1f)
        if (alpha <= 0.005f) continue
        val bx = b.x * size.width + shakeOffsetX
        val by = b.y * size.height + shakeOffsetY
        val radiusPx = (size.width * (0.08f + 0.62f * p)).coerceAtLeast(4f)
        val col = if (b.golden) Color(0xFFFFE59E) else Color(0xFFFF5C8A)

        vfx.glowRing?.let { gr ->
            drawAdditiveSpriteCentered(gr, bx, by, radiusPx * 2.15f, alpha = alpha * 0.85f, tint = col)
            drawAdditiveSpriteCentered(gr, bx - 4f, by, radiusPx * 2.25f, alpha = alpha * 0.45f, tint = Color(0xFF39C5BB))
        }
        vfx.bloomFlare?.let { bf ->
            drawAdditiveSpriteCentered(bf, bx, by, radiusPx * 1.45f, alpha = alpha * 0.65f, tint = Color.White)
        }
        drawCircle(
            color = col.copy(alpha = alpha * 0.78f),
            radius = radiusPx,
            center = Offset(bx, by),
            style = Stroke(width = (6f * alpha).coerceAtLeast(1.2f)),
            blendMode = BlendMode.Plus
        )
    }
}

private fun DrawScope.drawDeathSpiralHands(
    hands: List<NamelessDeityEngine.DeathSpiralHand>,
    bossX: Float,
    bossY: Float,
    elapsed: Float,
    shakeOffsetX: Float,
    shakeOffsetY: Float,
    rig: NamelessDeityRig,
    vfx: NamelessDeityVfxAssets
) {
    val palmImg = vfx.palm ?: rig.hand
    val baseW = size.width * 0.115f

    // 1. Огненные оранжево-жёлтые облака-вспышки позади свежих ладоней (точно как на Фото 4!)
    for (h in hands) {
        if (h.alpha <= 0.01f) continue
        val fireLife = (1f - (h.spawnAge / 0.85f)).coerceIn(0f, 1f)
        if (fireLife <= 0.02f) continue

        val hx = h.x * size.width + shakeOffsetX
        val hy = h.y * size.height + shakeOffsetY
        val w = (baseW * h.scale).coerceAtLeast(12f)
        val cloudR = w * (0.92f + (1f - fireLife) * 0.45f)

        // Многолепестковое огненное облако (красный жар -> оранжевый -> жёлто-белое пламя)
        for (lobe in 0 until 4) {
            val lobeAng = h.index * 1.7f + lobe * (PI.toFloat() * 0.5f) + elapsed * 1.4f
            val ldx = cos(lobeAng) * cloudR * 0.30f
            val ldy = sin(lobeAng) * cloudR * 0.30f
            val lr = cloudR * (0.68f + (lobe % 2) * 0.22f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFF2A6).copy(alpha = 0.88f * fireLife),
                        Color(0xFFFF9500).copy(alpha = 0.72f * fireLife),
                        Color(0xFFD93800).copy(alpha = 0.45f * fireLife),
                        Color.Transparent
                    ),
                    center = Offset(hx + ldx, hy + ldy),
                    radius = lr.coerceAtLeast(4f)
                ),
                radius = lr.coerceAtLeast(4f),
                center = Offset(hx + ldx, hy + ldy),
                blendMode = BlendMode.Plus
            )
        }
    }

    // 2. Сами светящиеся белые раскрытые ладони (официальный ассет NamelessDeityPalm.png!) на чисто-чёрном экране
    for (h in hands) {
        if (h.alpha <= 0.01f) continue
        val hx = h.x * size.width + shakeOffsetX
        val hy = h.y * size.height + shakeOffsetY
        val w = (baseW * h.scale).coerceAtLeast(10f)

        // Мягкий белый ореол вокруг каждой ладони
        vfx.bloomFlare?.let { bf ->
            drawAdditiveSpriteCentered(
                image = bf,
                centerX = hx,
                centerY = hy,
                widthPx = w * 1.85f,
                alpha = 0.38f * h.alpha,
                tint = Color.White
            )
        }

        rotate(degrees = h.rotationDeg, pivot = Offset(hx, hy)) {
            if (palmImg != null) {
                // При стремительном броске в камеру (scale > 1.25) добавляем хроматический RGB-сдвиг для мощного импакта!
                if (h.scale > 1.25f) {
                    val splitPx = ((h.scale - 1.25f) * 7f).coerceAtMost(18f)
                    drawSpriteCentered(
                        image = palmImg,
                        centerX = hx - splitPx,
                        centerY = hy,
                        targetWidth = w,
                        alpha = 0.48f * h.alpha,
                        colorFilter = ColorFilter.tint(Color(0xFF00F2EA), BlendMode.SrcIn)
                    )
                    drawSpriteCentered(
                        image = palmImg,
                        centerX = hx + splitPx,
                        centerY = hy,
                        targetWidth = w,
                        alpha = 0.48f * h.alpha,
                        colorFilter = ColorFilter.tint(Color(0xFFFF0050), BlendMode.SrcIn)
                    )
                }
                drawSpriteCentered(
                    image = palmImg,
                    centerX = hx,
                    centerY = hy,
                    targetWidth = w,
                    alpha = h.alpha,
                    colorFilter = if (vfx.palm != null) null else ColorFilter.tint(Color.White, BlendMode.SrcIn)
                )
            } else {
                drawCircle(
                    color = Color.White.copy(alpha = h.alpha),
                    radius = w * 0.36f,
                    center = Offset(hx, hy),
                    blendMode = BlendMode.Plus
                )
            }
        }
    }
}

private fun DrawScope.drawDeathShatterOverlay(
    da: NamelessDeityEngine.DeathAnimationState,
    shakeOffsetX: Float,
    shakeOffsetY: Float
) {
    val chromOffset = da.chromaticAberration * 10f
    for (sh in da.shards) {
        val sx = sh.x * size.width + shakeOffsetX
        val sy = sh.y * size.height + shakeOffsetY
        val r = (sh.sizeNorm * size.width).coerceAtLeast(4f)
        val fade = (1f - (da.timeSinceShatter / 1.95f)).coerceIn(0f, 1f)
        if (fade <= 0.01f) continue

        val edgeCol = when (sh.tintKind) {
            0 -> Color(0xFF70E4FF)
            1 -> Color(0xFFFFE59E)
            else -> Color(0xFFFF4D6D)
        }
        val facetCol = when (sh.tintKind) {
            0 -> Color(0x6612243A)
            1 -> Color(0x662A1F14)
            else -> Color(0x662B1228)
        }

        rotate(degrees = sh.rotDeg, pivot = Offset(sx, sy)) {
            val poly = Path().apply {
                moveTo(sx + sh.v0x * r, sy + sh.v0y * r)
                lineTo(sx + sh.v1x * r, sy + sh.v1y * r)
                lineTo(sx + sh.v2x * r, sy + sh.v2y * r)
                close()
            }
            if (chromOffset > 0.4f) {
                val shift = Path().apply {
                    moveTo(sx + chromOffset + sh.v0x * r, sy + sh.v0y * r)
                    lineTo(sx + chromOffset + sh.v1x * r, sy + sh.v1y * r)
                    lineTo(sx + chromOffset + sh.v2x * r, sy + sh.v2y * r)
                    close()
                }
                drawPath(shift, color = Color(0xFFFF2A5F).copy(alpha = 0.48f * fade), style = Stroke(width = 2.4f), blendMode = BlendMode.Plus)
            }
            drawPath(poly, color = facetCol.copy(alpha = facetCol.alpha * fade))
            drawLine(
                color = Color.White.copy(alpha = 0.42f * fade),
                start = Offset(sx + sh.v0x * r * 0.55f, sy + sh.v0y * r * 0.55f),
                end = Offset(sx + sh.v2x * r * 0.55f, sy + sh.v2y * r * 0.55f),
                strokeWidth = 2.0f,
                blendMode = BlendMode.Plus
            )
            drawPath(poly, color = edgeCol.copy(alpha = 0.88f * fade), style = Stroke(width = 2.4f), blendMode = BlendMode.Plus)
            drawPath(poly, color = Color.White.copy(alpha = 0.65f * fade), style = Stroke(width = 1.1f), blendMode = BlendMode.Plus)
        }
    }

    if (da.timeSinceShatter in 0.001f..1.25f) {
        val sp = (da.timeSinceShatter / 1.25f).coerceIn(0f, 1f)
        val sr = size.width * (0.08f + 1.25f * (1f - (1f - sp).pow(3)))
        val sa = (1f - sp).coerceIn(0f, 1f)
        val scx = size.width * 0.5f + shakeOffsetX
        val scy = size.height * 0.48f + shakeOffsetY
        drawCircle(
            color = Color(0xFF00F5FF).copy(alpha = sa * 0.65f),
            radius = sr * 1.03f,
            center = Offset(scx, scy),
            style = Stroke(width = (14f * sa).coerceAtLeast(2f)),
            blendMode = BlendMode.Plus
        )
        drawCircle(
            color = Color(0xFFFF2A5F).copy(alpha = sa * 0.65f),
            radius = sr * 0.97f,
            center = Offset(scx, scy),
            style = Stroke(width = (14f * sa).coerceAtLeast(2f)),
            blendMode = BlendMode.Plus
        )
    }

    if (da.whiteFlash > 0.005f) {
        drawRect(Color.White.copy(alpha = da.whiteFlash.coerceIn(0f, 1f)))
    }
}

@Composable
private fun CrimsonGlowOutlinedText(
    text: String,
    fontSize: TextUnit,
    fontWeight: FontWeight = FontWeight.Black,
    strokeWidthPx: Float = 9f,
    letterSpacing: TextUnit = 0.6.sp
) {
    Box {
        Text(
            text = text,
            fontSize = fontSize,
            fontWeight = fontWeight,
            letterSpacing = letterSpacing,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(
                color = Color(0xFFD01014),
                drawStyle = Stroke(width = strokeWidthPx, join = StrokeJoin.Round),
                shadow = Shadow(
                    color = Color(0xFFFF2020),
                    offset = Offset.Zero,
                    blurRadius = 24f
                )
            )
        )
        Text(
            text = text,
            fontSize = fontSize,
            fontWeight = fontWeight,
            letterSpacing = letterSpacing,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(
                color = Color(0xFFFF3626),
                drawStyle = Stroke(width = strokeWidthPx * 0.56f, join = StrokeJoin.Round)
            )
        )
        Text(
            text = text,
            color = Color.White,
            fontSize = fontSize,
            fontWeight = fontWeight,
            letterSpacing = letterSpacing,
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun DrawScope.drawIntroCrimsonNebula(
    stars: List<StarBackdropDot>,
    elapsed: Float,
    alpha: Float,
    vfx: NamelessDeityVfxAssets
) {
    val a = alpha.coerceIn(0f, 1f)
    if (a <= 0.005f) return

    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFF4B0E26).copy(alpha = a),
                Color(0xFF280619).copy(alpha = a),
                Color(0xFF0A030B).copy(alpha = a)
            ),
            center = Offset(size.width * 0.5f, size.height * 0.48f),
            radius = (size.height * 0.72f).coerceAtLeast(8f)
        )
    )

    val cloudRadiusA = (size.width * 0.78f).coerceAtLeast(8f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFF2E63).copy(alpha = 0.28f * a), Color.Transparent),
            center = Offset(size.width * 0.24f, size.height * 0.42f),
            radius = cloudRadiusA
        ),
        radius = cloudRadiusA,
        center = Offset(size.width * 0.24f, size.height * 0.42f),
        blendMode = BlendMode.Plus
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFF884D).copy(alpha = 0.24f * a), Color.Transparent),
            center = Offset(size.width * 0.76f, size.height * 0.56f),
            radius = cloudRadiusA
        ),
        radius = cloudRadiusA,
        center = Offset(size.width * 0.76f, size.height * 0.56f),
        blendMode = BlendMode.Plus
    )

    vfx.galaxy1?.let { g1 ->
        rotate(degrees = elapsed * 6f, pivot = Offset(size.width * 0.30f, size.height * 0.36f)) {
            drawAdditiveSpriteCentered(
                image = g1,
                centerX = size.width * 0.30f,
                centerY = size.height * 0.36f,
                widthPx = size.width * 0.95f,
                alpha = 0.26f * a,
                tint = Color(0xFFFF4D8D)
            )
        }
    }
    vfx.galaxy2?.let { g2 ->
        rotate(degrees = -elapsed * 5f, pivot = Offset(size.width * 0.72f, size.height * 0.62f)) {
            drawAdditiveSpriteCentered(
                image = g2,
                centerX = size.width * 0.72f,
                centerY = size.height * 0.62f,
                widthPx = size.width * 0.95f,
                alpha = 0.24f * a,
                tint = Color(0xFFDF7BFF)
            )
        }
    }

    for ((idx, st) in stars.withIndex()) {
        val sx = ((st.xFrac + elapsed * st.speed * 0.25f) % 1f) * size.width
        val sy = ((st.yFrac + sin(elapsed * 0.3f + idx) * 0.01f + 1f) % 1f) * size.height
        val tint = when (idx % 4) {
            0 -> Color(0xFFFF6CA8)
            1 -> Color(0xFFFFD88E)
            2 -> Color(0xFFE0A4FF)
            else -> Color.White
        }
        val twinkle = 0.62f + 0.38f * sin(elapsed * 4.5f + idx * 1.7f)
        val r = (st.radius * 1.35f).coerceAtLeast(1.2f)
        drawCircle(
            color = tint.copy(alpha = (st.alpha * twinkle * a).coerceIn(0f, 1f)),
            radius = r,
            center = Offset(sx, sy),
            blendMode = BlendMode.Plus
        )
    }
}

private fun DrawScope.drawIntroHorizontalLensFlare(
    cx: Float,
    cy: Float,
    alpha: Float,
    elapsed: Float,
    vfx: NamelessDeityVfxAssets
) {
    val a = alpha.coerceIn(0f, 1f)
    if (a <= 0.005f) return

    val bandH = (size.width * 0.26f).coerceAtLeast(24f)
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                Color(0xFFFFAE52).copy(alpha = 0.42f * a),
                Color(0xFFFFF4CC).copy(alpha = 0.85f * a),
                Color.White.copy(alpha = 0.95f * a),
                Color(0xFFFFF4CC).copy(alpha = 0.85f * a),
                Color(0xFFFFAE52).copy(alpha = 0.42f * a),
                Color.Transparent
            ),
            startY = cy - bandH * 0.5f,
            endY = cy + bandH * 0.5f
        ),
        topLeft = Offset(0f, cy - bandH * 0.5f),
        size = Size(size.width, bandH),
        blendMode = BlendMode.Plus
    )

    drawLine(
        brush = Brush.horizontalGradient(
            colors = listOf(
                Color(0xFFFFC978).copy(alpha = 0.45f * a),
                Color.White.copy(alpha = 0.98f * a),
                Color.White.copy(alpha = 0.98f * a),
                Color(0xFFFFC978).copy(alpha = 0.45f * a)
            )
        ),
        start = Offset(0f, cy),
        end = Offset(size.width, cy),
        strokeWidth = (size.width * 0.042f).coerceAtLeast(8f),
        blendMode = BlendMode.Plus
    )

    vfx.streakBloom?.let { sb ->
        rotate(degrees = 90f, pivot = Offset(cx, cy)) {
            drawAdditiveSpriteCentered(
                image = sb,
                centerX = cx,
                centerY = cy,
                widthPx = size.width * 0.24f,
                heightPx = size.width * 1.25f,
                alpha = 0.80f * a,
                tint = Color(0xFFFFE7AD)
            )
        }
    }
    vfx.starFlare?.let { sf ->
        rotate(degrees = elapsed * 18f, pivot = Offset(cx, cy)) {
            drawAdditiveSpriteCentered(
                image = sf,
                centerX = cx,
                centerY = cy,
                widthPx = size.width * 1.15f,
                alpha = 0.65f * a,
                tint = Color(0xFFFFEBB8)
            )
        }
    }
}

private fun DrawScope.drawIntroForegroundStage(
    ia: NamelessDeityEngine.IntroAnimationState,
    elapsed: Float,
    shakeOffsetX: Float,
    shakeOffsetY: Float,
    rig: NamelessDeityRig,
    vfx: NamelessDeityVfxAssets
) {
    val cx = size.width * 0.5f + shakeOffsetX
    val stormAlpha = ia.stormSkyAlpha.coerceIn(0f, 1f)
    val forestAlpha = ia.forestAlpha.coerceIn(0f, 1f)
    val lakeAlpha = ia.lakeAlpha.coerceIn(0f, 1f)
    val camZoom = ia.cameraZoom.coerceIn(1f, 1.25f)
    val sigilCy = size.height * 0.27f + shakeOffsetY
    val camPivot = Offset(size.width * 0.5f, sigilCy)

    // Строим ломаную рваную линию вертикального разреза реальности
    val steps = 18
    val slopePx = -0.095f
    val seamCenters = FloatArray(steps + 1)
    val seamYs = FloatArray(steps + 1)
    for (k in 0..steps) {
        val frac = k.toFloat() / steps.toFloat()
        val y = -24f + frac * (size.height + 48f)
        val baseX = size.width * 0.5f + (y - size.height * 0.5f) * slopePx + shakeOffsetX
        val jag = if (k == 0 || k == steps) 0f else {
            sin(k * 2.15f + 0.7f) * (size.width * 0.022f) + cos(k * 3.85f) * (size.width * 0.012f)
        }
        seamCenters[k] = baseX + jag
        seamYs[k] = y
    }

    drawScale(scaleX = camZoom, scaleY = camZoom, pivot = camPivot) {
        // 1. Ночное звёздное небо + хвойный лес + озеро с живым отражением сигила (единые в Акте 1, разрываемые пополам в Акте 2)
        if (stormAlpha > 0.01f) {
            if (ia.seamWidth <= 0.002f) {
                drawIntroNightLakeBackdrop(
                    skyAlpha = stormAlpha,
                    forestAlpha = forestAlpha,
                    lakeAlpha = lakeAlpha,
                    sigilAlpha = ia.sigilAlpha,
                    sigilScale = ia.sigilScale,
                    sigilGlow = ia.sigilGlow,
                    sigilCy = sigilCy,
                    elapsed = elapsed,
                    vfx = vfx
                )
            } else {
                val gapHalf = (ia.seamWidth * size.width * 0.46f).coerceAtLeast(1f)
                val leftPath = Path().apply {
                    moveTo(-size.width, -24f)
                    for (k in 0..steps) {
                        lineTo(seamCenters[k] - gapHalf * 0.85f, seamYs[k])
                    }
                    lineTo(-size.width, size.height + 24f)
                    close()
                }
                val rightPath = Path().apply {
                    moveTo(seamCenters[0] + gapHalf * 0.85f, seamYs[0])
                    lineTo(size.width * 2f, -24f)
                    lineTo(size.width * 2f, size.height + 24f)
                    for (k in steps downTo 0) {
                        lineTo(seamCenters[k] + gapHalf * 0.85f, seamYs[k])
                    }
                    close()
                }
                val slideShift = gapHalf * 0.55f
                clipPath(leftPath) {
                    translate(left = -slideShift) {
                        drawIntroNightLakeBackdrop(
                            skyAlpha = stormAlpha,
                            forestAlpha = forestAlpha,
                            lakeAlpha = lakeAlpha,
                            sigilAlpha = 0f,
                            sigilScale = 1f,
                            sigilGlow = 0.25f,
                            sigilCy = sigilCy,
                            elapsed = elapsed,
                            vfx = vfx
                        )
                    }
                }
                clipPath(rightPath) {
                    translate(left = slideShift) {
                        drawIntroNightLakeBackdrop(
                            skyAlpha = stormAlpha,
                            forestAlpha = forestAlpha,
                            lakeAlpha = lakeAlpha,
                            sigilAlpha = 0f,
                            sigilScale = 1f,
                            sigilGlow = 0.25f,
                            sigilCy = sigilCy,
                            elapsed = elapsed,
                            vfx = vfx
                        )
                    }
                }
            }
        }

        // 2. Акт 1: Ослепительный Сигил Божества над озером + плавная имплозия в звезду
        if (ia.sigilAlpha > 0.01f) {
            val compressYScale = (1f - ia.starCompressProgress * 0.55f).coerceIn(0.35f, 1f)
            val sigilSize = min(size.width, size.height) * 0.40f * ia.sigilScale
            drawScale(scaleX = 1f - ia.starCompressProgress * 0.25f, scaleY = compressYScale, pivot = Offset(cx, sigilCy)) {
                drawIntroSigilSymbol(
                    cx = cx,
                    cy = sigilCy,
                    sigilRadius = sigilSize,
                    alpha = ia.sigilAlpha,
                    glow = ia.sigilGlow,
                    elapsed = elapsed,
                    vfx = vfx
                )
            }
        }

        if (ia.implosionProgress > 0.01f) {
            drawIntroImplosionVfx(
                cx = ia.starX * size.width + shakeOffsetX,
                cy = ia.starY * size.height + shakeOffsetY,
                progress = ia.implosionProgress,
                elapsed = elapsed
            )
        }

        // 3. Акт 2: Прогрессивный вертикальный прорез пространства звездой сверху вниз
        if (ia.seamAlpha > 0.01f && ia.seamCutProgress > 0.01f) {
            val sa = ia.seamAlpha.coerceIn(0f, 1f)
            val cutY = -24f + ia.seamCutProgress.coerceIn(0f, 1f) * (size.height + 48f)
            val gapHalf = (ia.seamWidth * size.width * 0.46f).coerceAtLeast(size.width * 0.014f)

            val activePoints = ArrayList<Pair<Float, Float>>(steps + 2)
            for (k in 0..steps) {
                if (seamYs[k] <= cutY) {
                    activePoints.add(seamCenters[k] to seamYs[k])
                } else {
                    if (k > 0 && seamYs[k - 1] < cutY) {
                        val frac = ((cutY - seamYs[k - 1]) / (seamYs[k] - seamYs[k - 1]).coerceAtLeast(1f)).coerceIn(0f, 1f)
                        val interpX = seamCenters[k - 1] + (seamCenters[k] - seamCenters[k - 1]) * frac
                        activePoints.add(interpX to cutY)
                    }
                    break
                }
            }

            if (activePoints.size >= 2) {
                val crackPoly = Path().apply {
                    moveTo(activePoints[0].first - gapHalf * 0.55f, activePoints[0].second)
                    for (k in 1 until activePoints.size) {
                        val taper = if (ia.seamCutProgress < 0.99f && k == activePoints.lastIndex) 0.08f else 0.55f
                        lineTo(activePoints[k].first - gapHalf * taper, activePoints[k].second)
                    }
                    for (k in activePoints.lastIndex downTo 0) {
                        val taper = if (ia.seamCutProgress < 0.99f && k == activePoints.lastIndex) 0.08f else 0.55f
                        lineTo(activePoints[k].first + gapHalf * taper, activePoints[k].second)
                    }
                    close()
                }
                val edgeBaseW = (size.width * 0.042f).coerceAtLeast(9f)
                drawPath(
                    path = crackPoly,
                    color = Color(0xFFFF385C).copy(alpha = 0.65f * sa),
                    style = Stroke(width = edgeBaseW * 2.0f, join = StrokeJoin.Round),
                    blendMode = BlendMode.Plus
                )
                drawPath(
                    path = crackPoly,
                    color = Color(0xFFFFD4C2).copy(alpha = 0.88f * sa),
                    style = Stroke(width = edgeBaseW * 0.90f, join = StrokeJoin.Round),
                    blendMode = BlendMode.Plus
                )
                if (ia.seamWidth < 0.16f) {
                    val whiteFillAlpha = ((1f - (ia.seamWidth / 0.16f)) * sa).coerceIn(0f, 1f)
                    drawPath(
                        path = crackPoly,
                        color = Color.White.copy(alpha = whiteFillAlpha),
                        blendMode = BlendMode.Plus
                    )
                } else {
                    val leftRim = Path().apply {
                        moveTo(activePoints[0].first - gapHalf * 0.85f, activePoints[0].second)
                        for (k in 1 until activePoints.size) lineTo(activePoints[k].first - gapHalf * 0.85f, activePoints[k].second)
                    }
                    val rightRim = Path().apply {
                        moveTo(activePoints[0].first + gapHalf * 0.85f, activePoints[0].second)
                        for (k in 1 until activePoints.size) lineTo(activePoints[k].first + gapHalf * 0.85f, activePoints[k].second)
                    }
                    drawPath(leftRim, color = Color(0xFF4BFF88).copy(alpha = 0.45f * sa), style = Stroke(width = edgeBaseW * 0.85f), blendMode = BlendMode.Plus)
                    drawPath(rightRim, color = Color(0xFFFF2A5F).copy(alpha = 0.45f * sa), style = Stroke(width = edgeBaseW * 0.85f), blendMode = BlendMode.Plus)
                    drawPath(leftRim, color = Color.White.copy(alpha = 0.96f * sa), style = Stroke(width = edgeBaseW * 0.42f), blendMode = BlendMode.Plus)
                    drawPath(rightRim, color = Color.White.copy(alpha = 0.96f * sa), style = Stroke(width = edgeBaseW * 0.42f), blendMode = BlendMode.Plus)
                }

                for (bIdx in 1 until activePoints.size step 2) {
                    val pt = activePoints[bIdx]
                    val side = if (bIdx % 4 == 1) -1f else 1f
                    val reach = (gapHalf + size.width * (0.09f + 0.06f * sin(elapsed * 29f + bIdx))) * side
                    val lightning = Path().apply {
                        moveTo(pt.first + side * gapHalf * 0.5f, pt.second)
                        lineTo(
                            pt.first + reach * 0.52f,
                            pt.second + sin(elapsed * 47f + bIdx * 2.3f) * 16f
                        )
                        lineTo(
                            pt.first + reach,
                            pt.second + cos(elapsed * 39f + bIdx * 1.9f) * 22f
                        )
                    }
                    drawPath(
                        path = lightning,
                        color = (if (side < 0f) Color(0xFF70E4FF) else Color(0xFFFF3864)).copy(alpha = 0.62f * sa),
                        style = Stroke(width = 4.2f, cap = StrokeCap.Round),
                        blendMode = BlendMode.Plus
                    )
                    drawPath(
                        path = lightning,
                        color = Color.White.copy(alpha = 0.85f * sa),
                        style = Stroke(width = 1.6f, cap = StrokeCap.Round),
                        blendMode = BlendMode.Plus
                    )
                }

                vfx.streakBloom?.let { sb ->
                    val midY = (activePoints.first().second + activePoints.last().second) * 0.5f
                    val spanH = (activePoints.last().second - activePoints.first().second).coerceAtLeast(16f)
                    drawAdditiveSpriteCentered(
                        image = sb,
                        centerX = activePoints[activePoints.size / 2].first,
                        centerY = midY,
                        widthPx = (gapHalf * 2.2f + size.width * 0.14f).coerceAtLeast(14f),
                        heightPx = spanH * 1.05f,
                        alpha = (0.72f * sa * (1f - ia.seamWidth * 0.65f)).coerceIn(0f, 0.85f),
                        tint = Color(0xFFFFD8D0)
                    )
                }
            }
        }

        // 4. Пылающая звезда-лезвие (при сжатии, взлёте вверх и во время стремительного прореза экрана сверху вниз!)
        if (ia.starFlareScale > 0.01f) {
            val sx = ia.starX * size.width + shakeOffsetX
            val sy = ia.starY * size.height + shakeOffsetY
            val starR = (size.width * 0.36f * ia.starFlareScale).coerceAtLeast(8f)
            val starAlpha = (ia.starFlareScale / 1.15f).coerceIn(0f, 1f)

            if (ia.stage == 2 && ia.seamCutProgress > 0.01f) {
                drawLine(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color(0xFF70E4FF).copy(alpha = 0.65f * starAlpha), Color.White.copy(alpha = starAlpha)),
                        startY = (sy - size.height * 0.28f),
                        endY = sy
                    ),
                    start = Offset(sx + size.height * 0.28f * 0.095f, sy - size.height * 0.28f),
                    end = Offset(sx, sy),
                    strokeWidth = (size.width * 0.035f).coerceAtLeast(8f),
                    cap = StrokeCap.Round,
                    blendMode = BlendMode.Plus
                )
            }

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.94f * starAlpha),
                        Color(0xFFFF75A8).copy(alpha = 0.55f * starAlpha),
                        Color.Transparent
                    ),
                    center = Offset(sx, sy),
                    radius = (starR * 0.95f).coerceAtLeast(4f)
                ),
                radius = (starR * 0.95f).coerceAtLeast(4f),
                center = Offset(sx, sy),
                blendMode = BlendMode.Plus
            )
            drawFourPointStarBackdrop(
                cx = sx,
                cy = sy,
                radiusX = starR * 1.05f,
                radiusY = starR * 1.55f,
                coreR = (starR * 0.13f).coerceAtLeast(3f),
                alpha = starAlpha,
                glowColor = Color(0xFF70E4FF)
            )
            vfx.starFlare?.let { sf ->
                rotate(degrees = elapsed * 135f, pivot = Offset(sx, sy)) {
                    drawAdditiveSpriteCentered(
                        image = sf,
                        centerX = sx,
                        centerY = sy,
                        widthPx = starR * 2.0f,
                        alpha = starAlpha,
                        tint = Color.White
                    )
                }
            }
        }

        // 5. Оригинальные спрайты рук Божества (rig.forearm + rig.hand), высовывающиеся из шва и разрывающие пространство!
        if (ia.seamHands.isNotEmpty()) {
            val handW = (size.width * 0.29f).coerceAtLeast(36f)
            val forearmW = (size.width * 0.36f).coerceAtLeast(44f)
            val leftOuterClip = Path().apply {
                moveTo(-size.width, -24f)
                for (k in 0..steps) lineTo(seamCenters[k], seamYs[k])
                lineTo(-size.width, size.height + 24f)
                close()
            }
            val rightOuterClip = Path().apply {
                moveTo(seamCenters[0], seamYs[0])
                lineTo(size.width * 2f, -24f)
                lineTo(size.width * 2f, size.height + 24f)
                for (k in steps downTo 0) lineTo(seamCenters[k], seamYs[k])
                close()
            }

            for (h in ia.seamHands) {
                if (h.alpha <= 0.01f || h.emergeProgress <= 0.01f) continue
                val hx = h.x * size.width + shakeOffsetX
                val hy = h.y * size.height + shakeOffsetY
                val ha = h.alpha.coerceIn(0f, 1f)
                val em = h.emergeProgress.coerceIn(0f, 1f)
                val flipX = if (h.leftSide) -1f else 1f
                val sideClip = if (h.leftSide) leftOuterClip else rightOuterClip

                vfx.bloomFlare?.let { bf ->
                    drawAdditiveSpriteCentered(
                        image = bf,
                        centerX = hx,
                        centerY = hy,
                        widthPx = handW * (1.25f + 0.35f * h.strainAmp),
                        alpha = 0.42f * ha,
                        tint = Color(0xFFFFC888)
                    )
                }

                clipPath(sideClip) {
                    drawScale(scaleX = flipX, scaleY = 1f, pivot = Offset(hx, hy)) {
                        // Оригинальное предплечье с золотыми браслетами (ассет rig.forearm) + лёгкий хроматический шлейф
                        rig.forearm?.let { faImg ->
                            val faW = forearmW * h.scale * (0.76f + 0.24f * em)
                            val faRot = h.forearmAngleDeg * flipX
                            drawSpriteAnchored(faImg, hx - 4f, hy - 1.5f, 0.88f, 0.32f, faW, faRot, 0.36f * ha, ColorFilter.tint(Color(0xFF4BFF88), BlendMode.SrcIn))
                            drawSpriteAnchored(faImg, hx + 4f, hy + 1.5f, 0.88f, 0.32f, faW, faRot, 0.36f * ha, ColorFilter.tint(Color(0xFFFF2E55), BlendMode.SrcIn))
                            drawSpriteAnchored(faImg, hx, hy, 0.88f, 0.32f, faW, faRot, ha, null)
                        }
                        // Оригинальная кисть Божества (ассет rig.hand) в натуральных цветах
                        rig.hand?.let { handImg ->
                            val w = handW * h.scale * (0.78f + 0.22f * em)
                            val hRot = h.rotationDeg * flipX
                            drawSpriteAnchored(handImg, hx - 4f, hy - 1.5f, 0.16f, 0.74f, w, hRot, 0.40f * ha, ColorFilter.tint(Color(0xFF4BFF88), BlendMode.SrcIn))
                            drawSpriteAnchored(handImg, hx + 4f, hy + 1.5f, 0.16f, 0.74f, w, hRot, 0.40f * ha, ColorFilter.tint(Color(0xFFFF2E55), BlendMode.SrcIn))
                            drawSpriteAnchored(handImg, hx, hy, 0.16f, 0.74f, w, hRot, ha, null)
                        }
                    }
                }
            }
        }
    }

    // Ударная хроматическая волна
    if (ia.shockwaveAlpha > 0.01f) {
        val swCx = size.width * 0.5f + shakeOffsetX
        val swCy = (if (ia.stage == 1) 0.27f else 0.48f) * size.height + shakeOffsetY
        val swR = size.width * (0.08f + 1.15f * ia.shockwaveProgress)
        val swA = ia.shockwaveAlpha.coerceIn(0f, 1f)
        drawCircle(
            color = Color(0xFF70E4FF).copy(alpha = 0.55f * swA),
            radius = swR * 1.03f,
            center = Offset(swCx, swCy),
            style = Stroke(width = (12f * swA).coerceAtLeast(2f)),
            blendMode = BlendMode.Plus
        )
        drawCircle(
            color = Color(0xFFFF3864).copy(alpha = 0.58f * swA),
            radius = swR * 0.97f,
            center = Offset(swCx, swCy),
            style = Stroke(width = (12f * swA).coerceAtLeast(2f)),
            blendMode = BlendMode.Plus
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.80f * swA),
            radius = swR,
            center = Offset(swCx, swCy),
            style = Stroke(width = (4.5f * swA).coerceAtLeast(1.5f)),
            blendMode = BlendMode.Plus
        )
    }
}

private fun DrawScope.drawIntroNightLakeBackdrop(
    skyAlpha: Float,
    forestAlpha: Float,
    lakeAlpha: Float,
    sigilAlpha: Float,
    sigilScale: Float,
    sigilGlow: Float,
    sigilCy: Float,
    elapsed: Float,
    vfx: NamelessDeityVfxAssets
) {
    val sa = skyAlpha.coerceIn(0f, 1f)
    if (sa <= 0.005f) return

    val horizonY = size.height * 0.61f

    // Глубокое звёздное ночное небо (как на Кадре 1)
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color(0xFF050812).copy(alpha = sa),
                Color(0xFF0D172B).copy(alpha = sa),
                Color(0xFF1F2E46).copy(alpha = sa),
                Color(0xFF141E2F).copy(alpha = sa)
            )
        )
    )

    // Мелкие далёкие звёзды в верхней части ночного неба
    for (i in 0 until 38) {
        val sx = ((i * 197 + 41) % 1000) / 1000f * size.width
        val sy = ((i * 313 + 73) % 1000) / 1000f * (horizonY * 0.92f)
        val twinkle = 0.45f + 0.55f * sin(elapsed * 2.8f + i * 1.4f)
        drawCircle(
            color = Color(0xFFD8E8FF).copy(alpha = 0.55f * twinkle * sa),
            radius = if (i % 5 == 0) 2.2f else 1.3f,
            center = Offset(sx, sy),
            blendMode = BlendMode.Plus
        )
    }

    // Тёплое кораллово-золотое сияние и объёмные лучи от фигуры в ночном небе
    val glowStrength = (sigilAlpha * (0.65f + 0.35f * sigilGlow)).coerceIn(0f, 1f)
    if (glowStrength > 0.01f) {
        val centerGlowR = (size.width * 0.95f).coerceAtLeast(8f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFD8A8).copy(alpha = 0.62f * glowStrength * sa),
                    Color(0xFFFF6842).copy(alpha = 0.34f * glowStrength * sa),
                    Color(0xFF992622).copy(alpha = 0.14f * glowStrength * sa),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.5f, sigilCy),
                radius = centerGlowR
            ),
            radius = centerGlowR,
            center = Offset(size.width * 0.5f, sigilCy),
            blendMode = BlendMode.Plus
        )

        val rayOrigin = Offset(size.width * 0.5f, sigilCy)
        val rayLen = max(size.width, size.height) * 1.15f
        for (r in 0 until 14) {
            val ang = (r / 14f) * 2f * PI.toFloat() + sin(elapsed * 0.25f) * 0.06f
            val endPt = Offset(rayOrigin.x + cos(ang) * rayLen, rayOrigin.y + sin(ang) * rayLen)
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFFFBD8A).copy(alpha = 0.22f * glowStrength * sa),
                        Color.Transparent
                    ),
                    start = rayOrigin,
                    end = endPt
                ),
                start = rayOrigin,
                end = endPt,
                strokeWidth = (size.width * 0.11f).coerceAtLeast(14f),
                blendMode = BlendMode.Plus
            )
        }
    }

    // Мягкие ночные облака
    for (c in 0 until 4) {
        val cyCloud = horizonY * (0.28f + c * 0.20f)
        val cxCloud = size.width * (0.20f + (c % 3) * 0.30f + sin(elapsed * 0.22f + c) * 0.03f)
        drawOval(
            color = Color(0xFF0A101E).copy(alpha = 0.34f * sa),
            topLeft = Offset(cxCloud - size.width * 0.52f, cyCloud - size.height * 0.04f),
            size = Size(size.width * 1.04f, size.height * 0.08f)
        )
    }

    // ==================== Зеркальное ночное озеро в нижней части (Кадр 1) ====================
    val la = (lakeAlpha * sa).coerceIn(0f, 1f)
    if (la > 0.01f) {
        val lakeH = (size.height - horizonY).coerceAtLeast(1f)
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF152236).copy(alpha = la),
                    Color(0xFF0B1424).copy(alpha = la),
                    Color(0xFF050A14).copy(alpha = la)
                ),
                startY = horizonY,
                endY = size.height
            ),
            topLeft = Offset(0f, horizonY),
            size = Size(size.width, lakeH)
        )

        // Отражение сигила и огненного столба света на поверхности озера
        if (glowStrength > 0.01f) {
            val lakeClip = Path().apply {
                moveTo(0f, horizonY)
                lineTo(size.width, horizonY)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            clipPath(lakeClip) {
                // Мягкое тёплое зарево на воде
                val waterGlowR = (size.width * 0.72f).coerceAtLeast(8f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFA570).copy(alpha = 0.42f * glowStrength * la),
                            Color(0xFFCC3B2B).copy(alpha = 0.18f * glowStrength * la),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, horizonY + lakeH * 0.30f),
                        radius = waterGlowR
                    ),
                    radius = waterGlowR,
                    center = Offset(size.width * 0.5f, horizonY + lakeH * 0.30f),
                    blendMode = BlendMode.Plus
                )

                // Перевёрнутое зеркальное отражение фигуры в воде
                val distAboveHorizon = (horizonY - sigilCy).coerceAtLeast(size.height * 0.12f)
                val reflectedY = horizonY + distAboveHorizon * 0.68f
                val reflectedR = min(size.width, size.height) * 0.36f * sigilScale
                drawScale(scaleX = 1.04f, scaleY = -0.68f, pivot = Offset(size.width * 0.5f, reflectedY)) {
                    drawIntroSigilSymbol(
                        cx = size.width * 0.5f,
                        cy = reflectedY,
                        sigilRadius = reflectedR,
                        alpha = sigilAlpha * 0.56f * la,
                        glow = sigilGlow * 0.85f,
                        elapsed = elapsed,
                        vfx = vfx
                    )
                }

                // Живая горизонтальная водная рябь (мерцающие золотые полоски + тёмные волны)
                val rippleRows = 22
                for (r in 0 until rippleRows) {
                    val frac = r.toFloat() / rippleRows.toFloat()
                    val ry = horizonY + frac * lakeH
                    val waveShift = sin(elapsed * 3.4f + r * 0.95f) * (size.width * (0.015f + 0.025f * frac))
                    val rippleW = size.width * (0.14f + 0.36f * sin(frac * PI.toFloat())) * (0.85f + 0.15f * cos(elapsed * 2.1f + r))
                    val shimmer = (0.35f + 0.65f * ((sin(elapsed * 4.2f + r * 1.3f) + 1f) * 0.5f)) * (1f - frac * 0.65f)
                    drawLine(
                        color = Color(0xFFFFD8A8).copy(alpha = 0.28f * shimmer * glowStrength * la),
                        start = Offset(size.width * 0.5f - rippleW * 0.5f + waveShift, ry),
                        end = Offset(size.width * 0.5f + rippleW * 0.5f + waveShift, ry),
                        strokeWidth = (1.6f + 2.4f * frac),
                        cap = StrokeCap.Round,
                        blendMode = BlendMode.Plus
                    )
                    // Тёмные межволновые полосы для глубины воды
                    drawLine(
                        color = Color(0xFF040811).copy(alpha = 0.34f * la),
                        start = Offset(0f, ry + 3.2f),
                        end = Offset(size.width, ry + 3.2f),
                        strokeWidth = 1.8f + 1.6f * frac
                    )
                }
            }
        }
    }

    // ==================== Силуэт берегов и хвойного леса на горизонте (Кадр 1) ====================
    val fa = (forestAlpha * sa).coerceIn(0f, 1f)
    if (fa > 0.01f) {
        val shoreY = horizonY + 2f
        val forestPath = Path().apply {
            moveTo(-size.width * 0.1f, shoreY + 6f)
            lineTo(-size.width * 0.1f, shoreY)
            val treeCount = 38
            val totalSpan = size.width * 1.2f
            for (i in 0..treeCount) {
                val tx = -size.width * 0.1f + (i.toFloat() / treeCount) * totalSpan
                val centerClear = (abs(tx - size.width * 0.5f) / (size.width * 0.5f)).coerceIn(0f, 1f)
                val heightBoost = 0.42f + 0.78f * centerClear
                val tipH = size.height * (0.026f + ((i * 37) % 11) * 0.0038f) * heightBoost
                val halfBase = totalSpan / treeCount * 0.68f
                lineTo(tx - halfBase, shoreY)
                lineTo(tx, shoreY - tipH)
                lineTo(tx + halfBase, shoreY)
            }
            lineTo(size.width * 1.1f, shoreY)
            lineTo(size.width * 1.1f, shoreY + 6f)
            close()
        }
        drawPath(forestPath, color = Color(0xFF060A12).copy(alpha = fa))

        // Тонкая блестящая кромка воды вдоль берега
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFF283A52).copy(alpha = 0.35f * fa),
                    Color(0xFFFFD8A6).copy(alpha = (0.55f * glowStrength + 0.15f) * fa),
                    Color(0xFF283A52).copy(alpha = 0.35f * fa)
                )
            ),
            start = Offset(0f, shoreY + 2f),
            end = Offset(size.width, shoreY + 2f),
            strokeWidth = 2.5f,
            blendMode = BlendMode.Plus
        )
    }
}

private fun DrawScope.drawIntroImplosionVfx(
    cx: Float,
    cy: Float,
    progress: Float,
    elapsed: Float
) {
    val p = progress.coerceIn(0f, 1f)
    val maxR = max(size.width, size.height) * 0.78f

    // 3 стремительно сжимающихся ударных кольца к центру звезды (Кадр 2)
    for (ring in 0 until 3) {
        val rp = ((p * 1.35f - ring * 0.22f) % 1f).coerceIn(0f, 1f)
        val easeR = (1f - rp) * (1f - rp)
        val radius = (maxR * easeR).coerceAtLeast(6f)
        val ringAlpha = sin(rp * PI.toFloat()).coerceIn(0f, 1f) * (1f - ((p - 0.78f) / 0.22f).coerceIn(0f, 1f))
        if (ringAlpha > 0.01f) {
            drawCircle(
                color = Color(0xFF8BE8FF).copy(alpha = 0.42f * ringAlpha),
                radius = radius,
                center = Offset(cx, cy),
                style = Stroke(width = (10f * easeR + 2.5f)),
                blendMode = BlendMode.Plus
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.65f * ringAlpha),
                radius = radius,
                center = Offset(cx, cy),
                style = Stroke(width = 2.2f),
                blendMode = BlendMode.Plus
            )
        }
    }

    // 28 радиальных спидлайнов, втягивающихся внутрь
    val lineFade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
    if (lineFade > 0.01f) {
        val count = 28
        for (i in 0 until count) {
            val ang = (i.toFloat() / count) * 2f * PI.toFloat() + sin(i * 1.7f) * 0.06f
            val phase = ((p * 2.2f + i * 0.13f) % 1f)
            val outerR = maxR * (1.05f - 0.72f * phase)
            val innerR = (outerR - maxR * (0.20f + 0.10f * (i % 3))).coerceAtLeast(18f)
            val start = Offset(cx + cos(ang) * outerR, cy + sin(ang) * outerR)
            val end = Offset(cx + cos(ang) * innerR, cy + sin(ang) * innerR)
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, Color(0xFFBDF2FF).copy(alpha = 0.65f * lineFade)),
                    start = start,
                    end = end
                ),
                start = start,
                end = end,
                strokeWidth = if (i % 3 == 0) 3.2f else 1.8f,
                cap = StrokeCap.Round,
                blendMode = BlendMode.Plus
            )
        }
    }
}

private fun DrawScope.drawIntroSigilSymbol(
    cx: Float,
    cy: Float,
    sigilRadius: Float,
    alpha: Float,
    glow: Float,
    elapsed: Float,
    vfx: NamelessDeityVfxAssets
) {
    val a = alpha.coerceIn(0f, 1f)
    if (a <= 0.005f || sigilRadius <= 2f) return
    val s = sigilRadius

    // Полумесяц рогами вверх (открытая чаша сигила)
    val crescentPath = Path().apply {
        moveTo(cx - s * 0.44f, cy - s * 0.56f)
        cubicTo(
            cx - s * 0.60f, cy - s * 0.08f,
            cx - s * 0.38f, cy + s * 0.30f,
            cx, cy + s * 0.30f
        )
        cubicTo(
            cx + s * 0.38f, cy + s * 0.30f,
            cx + s * 0.60f, cy - s * 0.08f,
            cx + s * 0.44f, cy - s * 0.56f
        )
        cubicTo(
            cx + s * 0.48f, cy - s * 0.14f,
            cx + s * 0.28f, cy + s * 0.14f,
            cx, cy + s * 0.14f
        )
        cubicTo(
            cx - s * 0.28f, cy + s * 0.14f,
            cx - s * 0.48f, cy - s * 0.14f,
            cx - s * 0.44f, cy - s * 0.56f
        )
        close()
    }

    // Длинные острые боковые крылья-шипы + нижние диагональные лучи + отвесная игла вниз
    val spikesPath = Path().apply {
        // Левый длинный шип
        moveTo(cx - s * 0.42f, cy - s * 0.16f)
        lineTo(cx - s * 1.12f, cy - s * 0.19f)
        lineTo(cx - s * 0.40f, cy + s * 0.03f)
        close()

        // Правый длинный шип
        moveTo(cx + s * 0.42f, cy - s * 0.16f)
        lineTo(cx + s * 1.12f, cy - s * 0.19f)
        lineTo(cx + s * 0.40f, cy + s * 0.03f)
        close()

        // Левый нижний диагональный шип
        moveTo(cx - s * 0.36f, cy + s * 0.12f)
        lineTo(cx - s * 0.68f, cy + s * 0.35f)
        lineTo(cx - s * 0.24f, cy + s * 0.22f)
        close()

        // Правый нижний диагональный шип
        moveTo(cx + s * 0.36f, cy + s * 0.12f)
        lineTo(cx + s * 0.68f, cy + s * 0.35f)
        lineTo(cx + s * 0.24f, cy + s * 0.22f)
        close()

        // Длинный отвесный нижний шип-игла к горизонту
        moveTo(cx - s * 0.075f, cy + s * 0.22f)
        lineTo(cx, cy + s * 1.24f)
        lineTo(cx + s * 0.075f, cy + s * 0.22f)
        close()
    }

    // Полый ромб-глаз внутри чаши полумесяца
    val eyeCy = cy - s * 0.06f
    val diamondPath = Path().apply {
        moveTo(cx, eyeCy - s * 0.12f)
        lineTo(cx + s * 0.145f, eyeCy)
        lineTo(cx, eyeCy + s * 0.12f)
        lineTo(cx - s * 0.145f, eyeCy)
        close()
    }

    // Три аддитивных HDR-слоя свечения (коралловый ореол -> золотистый -> ослепительно-белый)
    val outerW = (s * 0.16f * (0.85f + 0.35f * glow)).coerceAtLeast(6f)
    val midW = (s * 0.08f).coerceAtLeast(3f)

    drawPath(crescentPath, color = Color(0xFFFF4B3E).copy(alpha = 0.62f * a), style = Stroke(width = outerW, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
    drawPath(spikesPath, color = Color(0xFFFF4B3E).copy(alpha = 0.62f * a), style = Stroke(width = outerW * 0.85f, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
    drawPath(diamondPath, color = Color(0xFFFF5E47).copy(alpha = 0.72f * a), style = Stroke(width = outerW * 0.9f, join = StrokeJoin.Round), blendMode = BlendMode.Plus)

    drawPath(crescentPath, color = Color(0xFFFFD8A6).copy(alpha = 0.85f * a), style = Stroke(width = midW, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
    drawPath(spikesPath, color = Color(0xFFFFD8A6).copy(alpha = 0.85f * a), style = Stroke(width = midW * 0.85f, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
    drawPath(diamondPath, color = Color(0xFFFFE5BA).copy(alpha = 0.90f * a), style = Stroke(width = midW * 0.9f, join = StrokeJoin.Round), blendMode = BlendMode.Plus)

    drawPath(crescentPath, color = Color.White.copy(alpha = a), blendMode = BlendMode.Plus)
    drawPath(spikesPath, color = Color.White.copy(alpha = a), blendMode = BlendMode.Plus)
    drawPath(diamondPath, color = Color.White.copy(alpha = a), style = Stroke(width = (s * 0.042f).coerceAtLeast(3f), join = StrokeJoin.Round), blendMode = BlendMode.Plus)

    // Верхняя вспышка-шар над чашей между рогами полумесяца
    val topOrbY = cy - s * 0.58f
    vfx.bloomFlare?.let { bf ->
        drawAdditiveSpriteCentered(
            image = bf,
            centerX = cx,
            centerY = topOrbY,
            widthPx = s * 0.85f,
            alpha = 0.72f * a,
            tint = Color(0xFFFFE0BE)
        )
    }
    vfx.starFlare?.let { sf ->
        rotate(degrees = elapsed * 24f, pivot = Offset(cx, topOrbY)) {
            drawAdditiveSpriteCentered(
                image = sf,
                centerX = cx,
                centerY = topOrbY,
                widthPx = s * 0.56f,
                alpha = 0.88f * a,
                tint = Color.White
            )
        }
    }
}

private fun DrawScope.drawIntroDiagonalCinemaBars(progress: Float) {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0.005f) return

    // Наклон -11.5°: tan(11.5°) ≈ 0.2035f (левый край ниже, правый край выше)
    val slopeDropPx = size.width * 0.2035f
    val topLeftFinalY = max(slopeDropPx + size.height * 0.055f, size.height * 0.205f)
    val topRightFinalY = topLeftFinalY - slopeDropPx
    val topOffset = (1f - p) * -(topLeftFinalY + 36f)

    val topBarPath = Path().apply {
        moveTo(0f, -24f)
        lineTo(size.width, -24f)
        lineTo(size.width, topRightFinalY + topOffset)
        lineTo(0f, topLeftFinalY + topOffset)
        close()
    }
    drawPath(
        path = topBarPath,
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xF5070306), Color(0xEC1B0809))
        )
    )
    drawLine(
        color = Color(0xBBFF3624),
        start = Offset(0f, topLeftFinalY + topOffset),
        end = Offset(size.width, topRightFinalY + topOffset),
        strokeWidth = 6f,
        blendMode = BlendMode.Plus
    )
    drawLine(
        color = Color(0xFFFF8E70),
        start = Offset(0f, topLeftFinalY + topOffset),
        end = Offset(size.width, topRightFinalY + topOffset),
        strokeWidth = 2f
    )

    val botRightFinalY = min(size.height - slopeDropPx - size.height * 0.055f, size.height * 0.785f)
    val botLeftFinalY = botRightFinalY + slopeDropPx
    val botOffset = (1f - p) * (size.height - botRightFinalY + 36f)

    val bottomBarPath = Path().apply {
        moveTo(0f, botLeftFinalY + botOffset)
        lineTo(size.width, botRightFinalY + botOffset)
        lineTo(size.width, size.height + 24f)
        lineTo(0f, size.height + 24f)
        close()
    }
    drawPath(
        path = bottomBarPath,
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xEC1B0809), Color(0xF5070306))
        )
    )
    drawLine(
        color = Color(0xBBFF3624),
        start = Offset(0f, botLeftFinalY + botOffset),
        end = Offset(size.width, botRightFinalY + botOffset),
        strokeWidth = 6f,
        blendMode = BlendMode.Plus
    )
    drawLine(
        color = Color(0xFFFF8E70),
        start = Offset(0f, botLeftFinalY + botOffset),
        end = Offset(size.width, botRightFinalY + botOffset),
        strokeWidth = 2f
    )
}

private fun DrawScope.drawDecorativeDaggers(
    daggers: List<NamelessDeityEngine.DecorativeDagger>,
    shakeOffsetX: Float,
    shakeOffsetY: Float
) {
    for (dd in daggers) {
        val lifeFrac = (1f - dd.age / dd.maxLife.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
        val alpha = (lifeFrac * 0.82f).coerceIn(0f, 1f)
        if (alpha <= 0.02f) continue

        val hx = dd.x * size.width + shakeOffsetX
        val hy = dd.y * size.height + shakeOffsetY
        val vxPx = dd.vx * size.width
        val vyPx = dd.vy * size.height
        val spd = sqrt(vxPx * vxPx + vyPx * vyPx).coerceAtLeast(1f)
        val ux = vxPx / spd
        val uy = vyPx / spd
        val len = (size.width * 0.16f * (0.65f + 0.35f * lifeFrac)).coerceAtLeast(18f)
        val tailX = hx - ux * len
        val tailY = hy - uy * len

        val glowCol = when (dd.colorKind) {
            0 -> Color(0xFFE0FFFF)
            1 -> Color(0xFF70E4FF)
            else -> Color(0xFFFF90E8)
        }
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, glowCol.copy(alpha = alpha * 0.72f), Color.White.copy(alpha = alpha)),
                start = Offset(tailX, tailY),
                end = Offset(hx, hy)
            ),
            start = Offset(tailX, tailY),
            end = Offset(hx, hy),
            strokeWidth = 7.5f,
            cap = StrokeCap.Round,
            blendMode = BlendMode.Plus
        )
        drawLine(
            color = Color.White.copy(alpha = alpha),
            start = Offset(hx - ux * len * 0.45f, hy - uy * len * 0.45f),
            end = Offset(hx, hy),
            strokeWidth = 2.6f,
            cap = StrokeCap.Round,
            blendMode = BlendMode.Plus
        )
    }
}

private fun DrawScope.drawDaggerTelegraphLines(
    lines: List<NamelessDeityEngine.DaggerLineTelegraph>,
    shakeOffsetX: Float,
    shakeOffsetY: Float,
    vfx: NamelessDeityVfxAssets
) {
    for (line in lines) {
        val sx = line.startX * size.width + shakeOffsetX
        val sy = line.startY * size.height + shakeOffsetY
        val ex = line.endX * size.width + shakeOffsetX
        val ey = line.endY * size.height + shakeOffsetY
        val alpha = if (line.timer < line.telegraphSec) {
            val p = (line.timer / line.telegraphSec.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
            0.25f + 0.70f * p
        } else {
            val f = ((line.timer - line.telegraphSec) / line.lingerSec.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
            (1f - f).pow(1.4f) * 0.85f
        }.coerceIn(0f, 1f)
        if (alpha <= 0.01f) continue

        drawLine(
            color = Color(0xFF5CE1E6).copy(alpha = alpha * 0.48f),
            start = Offset(sx, sy),
            end = Offset(ex, ey),
            strokeWidth = 7.5f,
            blendMode = BlendMode.Plus
        )
        drawLine(
            color = Color(0xFFE0FFFF).copy(alpha = alpha * 0.92f),
            start = Offset(sx, sy),
            end = Offset(ex, ey),
            strokeWidth = 2.1f,
            blendMode = BlendMode.Plus
        )
        if (line.timer < line.telegraphSec) {
            val p = (line.timer / line.telegraphSec.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
            val gx = sx + (ex - sx) * (0.28f + 0.44f * p)
            val gy = sy + (ey - sy) * (0.28f + 0.44f * p)
            vfx.starFlare?.let { sf ->
                drawAdditiveSpriteCentered(sf, gx, gy, (size.width * 0.09f).coerceAtLeast(10f), alpha = alpha * 0.85f, tint = Color(0xFFA5F3FC))
            }
        }
    }
}

private fun DrawScope.drawSolarNeedleWave(
    snw: NamelessDeityEngine.SolarNeedleWaveState,
    sunRadiusPx: Float,
    shakeOffsetX: Float,
    shakeOffsetY: Float,
    elapsed: Float,
    vfx: NamelessDeityVfxAssets
) {
    val cx = snw.cx * size.width + shakeOffsetX
    val cy = snw.cy * size.height + shakeOffsetY
    val count = max(3, snw.needleCount)
    val inSpin = snw.timer < snw.spinDuration
    val inLock = snw.timer >= snw.spinDuration && snw.timer < snw.spinDuration + snw.lockDuration
    val inFire = snw.timer >= snw.spinDuration + snw.lockDuration
    val beamLen = max(size.width, size.height) * 1.35f

    for (k in 0 until count) {
        val ang = snw.angle + k * (2f * PI.toFloat() / count)
        val deg = ang * (180f / PI.toFloat())
        val ux = cos(ang)
        val uy = sin(ang)

        if (inSpin || inLock) {
            val lockFrac = if (inLock) ((snw.timer - snw.spinDuration) / snw.lockDuration.coerceAtLeast(0.05f)).coerceIn(0f, 1f) else 0f
            val growFrac = (snw.timer / 0.22f).coerceIn(0f, 1f)
            val needleLen = (sunRadiusPx * (2.75f + 0.60f * lockFrac) * growFrac).coerceAtLeast(10f)
            val baseHalfW = (sunRadiusPx * (0.72f - 0.14f * lockFrac)).coerceAtLeast(9f)

            rotate(degrees = deg, pivot = Offset(cx, cy)) {
                val outerSpike = Path().apply {
                    moveTo(cx + sunRadiusPx * 0.52f, cy - baseHalfW)
                    quadraticTo(cx + sunRadiusPx * 1.48f, cy - baseHalfW * 0.42f, cx + needleLen, cy)
                    quadraticTo(cx + sunRadiusPx * 1.48f, cy + baseHalfW * 0.42f, cx + sunRadiusPx * 0.52f, cy + baseHalfW)
                    close()
                }
                val coreSpike = Path().apply {
                    moveTo(cx + sunRadiusPx * 0.62f, cy - baseHalfW * 0.56f)
                    lineTo(cx + needleLen * 0.96f, cy)
                    lineTo(cx + sunRadiusPx * 0.62f, cy + baseHalfW * 0.56f)
                    close()
                }
                drawPath(
                    path = outerSpike,
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color(0xFFFF7B00), Color(0xFFFFD166), Color(0xFFFFF3B0).copy(alpha = 0.48f)),
                        startX = cx + sunRadiusPx * 0.5f,
                        endX = cx + needleLen
                    ),
                    blendMode = BlendMode.Plus
                )
                drawPath(
                    path = coreSpike,
                    color = Color.White.copy(alpha = (0.86f + 0.14f * lockFrac).coerceIn(0f, 1f)),
                    blendMode = BlendMode.Plus
                )
            }

            if (inLock) {
                val endPt = Offset(cx + ux * beamLen, cy + uy * beamLen)
                drawLine(
                    color = Color(0xFFFF595E).copy(alpha = 0.34f + 0.52f * lockFrac),
                    start = Offset(cx, cy),
                    end = endPt,
                    strokeWidth = (28f * (1f - lockFrac * 0.55f)).coerceAtLeast(7f),
                    blendMode = BlendMode.Plus
                )
                drawLine(
                    color = Color(0xFFFFF3B0).copy(alpha = 0.65f + 0.35f * lockFrac),
                    start = Offset(cx, cy),
                    end = endPt,
                    strokeWidth = 6.0f,
                    blendMode = BlendMode.Plus
                )
            }
        } else if (inFire) {
            val fireP = ((snw.timer - snw.spinDuration - snw.lockDuration) / snw.fireDuration.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
            val fade = (1f - fireP * fireP).coerceIn(0f, 1f)
            val wUnit = (size.width / 400f).coerceIn(0.85f, 1.55f)
            val pulse = 1f + 0.08f * sin(elapsed * 54f + k)
            val endPt = Offset(cx + ux * beamLen, cy + uy * beamLen)

            // 4-слойный сверхжирный солнечный плазменный луч (~в 1.9x толще прежнего)
            drawLine(
                color = Color(0xFFFF3D00).copy(alpha = 0.48f * fade),
                start = Offset(cx, cy),
                end = endPt,
                strokeWidth = (176f * wUnit * pulse * (0.74f + 0.36f * fade)).coerceAtLeast(18f),
                cap = StrokeCap.Round,
                blendMode = BlendMode.Plus
            )
            drawLine(
                color = Color(0xFFFF7A00).copy(alpha = 0.74f * fade),
                start = Offset(cx, cy),
                end = endPt,
                strokeWidth = (122f * wUnit * pulse * (0.70f + 0.34f * fade)).coerceAtLeast(14f),
                cap = StrokeCap.Round,
                blendMode = BlendMode.Plus
            )
            drawLine(
                color = Color(0xFFFFE066).copy(alpha = 0.92f * fade),
                start = Offset(cx, cy),
                end = endPt,
                strokeWidth = (78f * wUnit * (0.64f + 0.38f * fade)).coerceAtLeast(9f),
                cap = StrokeCap.Round,
                blendMode = BlendMode.Plus
            )
            drawLine(
                color = Color.White.copy(alpha = fade),
                start = Offset(cx, cy),
                end = endPt,
                strokeWidth = (38f * wUnit * (0.58f + 0.44f * fade)).coerceAtLeast(5.5f),
                cap = StrokeCap.Round,
                blendMode = BlendMode.Plus
            )
        }
    }

    if (inFire) {
        val fireP = ((snw.timer - snw.spinDuration - snw.lockDuration) / snw.fireDuration.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
        val fade = (1f - fireP * fireP).coerceIn(0f, 1f)
        vfx.starFlare?.let { sf ->
            rotate(degrees = elapsed * 120f, pivot = Offset(cx, cy)) {
                drawAdditiveSpriteCentered(sf, cx, cy, sunRadiusPx * 5.2f * (0.72f + 0.42f * fade), alpha = fade, tint = Color(0xFFFFE59E))
            }
        }
    }
}
