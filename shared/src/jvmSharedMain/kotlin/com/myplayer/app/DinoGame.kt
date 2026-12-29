package com.myplayer.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

private const val DINO_PREFS = "baka_backer_dino_prefs"
private const val KEY_DINO_HIGH_SCORE = "dino_high_score"
private const val KEY_DINO_HIGH_SCORE_TURBO = "dino_high_score_turbo"
private const val KEY_DINO_HAS_SAVED = "dino_has_saved_run"
private const val KEY_DINO_SAVED_MODE = "dino_saved_mode"
private const val KEY_DINO_SAVED_SCORE = "dino_saved_score"
private const val KEY_DINO_SAVED_PRE_HIGH = "dino_saved_pre_high"
private const val KEY_DINO_SAVED_ANNOUNCED_REC = "dino_saved_announced_rec"
private const val KEY_DINO_SAVED_SPEED = "dino_saved_speed"
private const val KEY_DINO_SAVED_DISTANCE = "dino_saved_distance"
private const val KEY_DINO_SAVED_BOTTOM_Y = "dino_saved_bottom_y"
private const val KEY_DINO_SAVED_VY = "dino_saved_vy"
private const val KEY_DINO_SAVED_RUN_ANIM = "dino_saved_run_anim"
private const val KEY_DINO_SAVED_NIGHT_BLEND = "dino_saved_night_blend"
private const val KEY_DINO_SAVED_WAS_NIGHT = "dino_saved_was_night"
private const val KEY_DINO_SAVED_MOON_X = "dino_saved_moon_x"
private const val KEY_DINO_SAVED_MOON_PHASE = "dino_saved_moon_phase"
private const val KEY_DINO_SAVED_LAST_MILESTONE = "dino_saved_last_milestone"
private const val KEY_DINO_SAVED_INIT_SPAWN = "dino_saved_init_spawn"
private const val KEY_DINO_SAVED_NEXT_GAP = "dino_saved_next_gap"
private const val KEY_DINO_SAVED_LAST_RIGHT_X = "dino_saved_last_right_x"
private const val KEY_DINO_SAVED_LAST_WIDTH = "dino_saved_last_width"
private const val KEY_DINO_SAVED_LAST_PTERO = "dino_saved_last_ptero"
private const val KEY_DINO_SAVED_OBSTACLES = "dino_saved_obstacles"

/**
 * Трекер 5 последовательных свайпов за границу списка игр для открытия секретной игры
 * (вверх у нижней границы — секретный босс, вниз у верхней границы — визуальная новелла).
 */
class ArcadeSecretSwipeTracker {
    companion object {
        const val REQUIRED_SWIPES = 5
    }

    var swipeCount: Int = 0
        private set
    private var accumPx: Float = 0f
    private var countedThisGesture: Boolean = false

    val isUnlocked: Boolean
        get() = swipeCount >= REQUIRED_SWIPES

    fun onOverscroll(deltaPx: Float, thresholdPx: Float): Boolean {
        if (isUnlocked || deltaPx <= 0f || countedThisGesture) return false
        accumPx += deltaPx
        if (accumPx >= thresholdPx.coerceAtLeast(8f)) {
            swipeCount++
            countedThisGesture = true
            return true
        }
        return false
    }

    fun onUpwardOverscroll(deltaPx: Float, thresholdPx: Float): Boolean =
        onOverscroll(deltaPx, thresholdPx)

    fun onDownwardOverscroll(deltaPx: Float, thresholdPx: Float): Boolean =
        onOverscroll(deltaPx, thresholdPx)

    fun onGestureEnd() {
        accumPx = 0f
        countedThisGesture = false
    }

    fun reset() {
        swipeCount = 0
        accumPx = 0f
        countedThisGesture = false
    }
}

enum class DinoGameStatus {
    READY,
    RUNNING,
    PAUSED,
    GAME_OVER
}

enum class DinoEvent {
    JUMP,
    MILESTONE,
    NEW_RECORD,
    GAME_OVER
}

enum class DinoSpeedMode(
    val label: String,
    val startSpeed: Float,
    val maxSpeed: Float,
    val acceleration: Float,
    val prefsKey: String
) {
    CLASSIC(
        label = "Классика",
        startSpeed = 320f,
        maxSpeed = 760f,
        acceleration = 7.2f,
        prefsKey = KEY_DINO_HIGH_SCORE
    ),
    TURBO(
        label = "Турбо",
        startSpeed = 460f,
        maxSpeed = 840f,
        acceleration = 9.0f,
        prefsKey = KEY_DINO_HIGH_SCORE_TURBO
    )
}

enum class DinoObstacleType {
    SMALL_CACTUS_1,
    SMALL_CACTUS_2,
    SMALL_CACTUS_3,
    LARGE_CACTUS_1,
    LARGE_CACTUS_2,
    LARGE_CACTUS_3,
    PTERODACTYL
}

class DinoGameEngine(
    private val random: Random = Random(System.nanoTime())
) {
    companion object {
        const val WORLD_WIDTH = 600f
        const val WORLD_HEIGHT = 220f
        const val GROUND_Y = 180f
        const val DINO_X = 56f

        const val DINO_STAND_WIDTH = 40f
        const val DINO_STAND_HEIGHT = 44f
        const val DINO_DUCK_WIDTH = 56f
        const val DINO_DUCK_HEIGHT = 26f

        const val GRAVITY = 2600f
        const val FAST_FALL_GRAVITY = 6400f
        const val JUMP_VELOCITY = -790f
        const val FULL_JUMP_AIRTIME_SEC = (-2f * JUMP_VELOCITY) / GRAVITY
        const val BASE_SPEED = 320f
        const val MAX_SPEED = 760f
        const val ACCELERATION = 7.2f
        const val JUMP_BUFFER_SEC = 0.095f
        const val GAME_OVER_COOLDOWN_SEC = 0.25f
        const val IMPACT_SHAKE_SEC = 0.18f
    }

    data class DinoObstacle(
        var x: Float,
        val y: Float,
        val width: Float,
        val height: Float,
        val type: DinoObstacleType,
        var wingTimer: Float = 0f,
        val variant: Int = 0
    )

    data class DinoCloud(
        var x: Float,
        val y: Float,
        val scale: Float
    )

    data class DinoDust(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var life: Float,
        val maxLife: Float
    )

    data class DinoGroundBump(
        var x: Float,
        val width: Float,
        val height: Float,
        val isDip: Boolean
    )

    data class NightStar(
        var x: Float,
        val y: Float,
        val size: Float,
        val phase: Float
    )

    var status: DinoGameStatus = DinoGameStatus.READY
        private set
    var speedMode: DinoSpeedMode = DinoSpeedMode.CLASSIC
        private set
    var score: Int = 0
        private set
    var highScore: Int = 0
        private set
    var speed: Float = BASE_SPEED
        private set
    var distance: Float = 0f
        private set

    var dinoBottomY: Float = GROUND_Y
        private set
    var dinoVy: Float = 0f
        private set
    var isDucking: Boolean = false
        private set
    val isGrounded: Boolean
        get() = dinoBottomY >= GROUND_Y - 0.001f

    val dinoWidth: Float
        get() = if (isDucking && isGrounded) DINO_DUCK_WIDTH else DINO_STAND_WIDTH
    val dinoHeight: Float
        get() = if (isDucking && isGrounded) DINO_DUCK_HEIGHT else DINO_STAND_HEIGHT
    val dinoTopY: Float
        get() = dinoBottomY - dinoHeight

    var runAnimTimer: Float = 0f
        private set
    var idleBlinkTimer: Float = 0f
        private set
    var milestoneFlashTimer: Float = 0f
        private set
    var lastMilestoneScore: Int = 0
        private set
    var newRecordBannerTimer: Float = 0f
        private set
    var impactShakeTimer: Float = 0f
        private set
    var nightBlend: Float = 0f
        private set
    var moonX: Float = 470f
        private set
    var moonPhase: Int = 0
        private set
    var elapsedSec: Float = 0f
        private set

    val hasActiveGameOverEffects: Boolean
        get() = gameOverCooldown > 0f || impactShakeTimer > 0f || dust.isNotEmpty()

    private var preRunHighScore: Int = 0
    private var announcedNewRecord: Boolean = false
    private var wasNightActive: Boolean = false
    private var jumpBufferTimer: Float = 0f
    private var gameOverCooldown: Float = 0f
    private var initialSpawnDistancePx: Float = 260f
    private var nextSpawnClearGapPx: Float = 280f
    private var lastObstacleRightEdgeX: Float = Float.NEGATIVE_INFINITY
    private var lastObstacleWidth: Float = 0f
    private var lastObstacleWasPtero: Boolean = false
    private var nextCloudPx: Float = 140f
    private var dustAccum: Float = 0f

    val obstacles = ArrayList<DinoObstacle>(12)
    val clouds = ArrayList<DinoCloud>(8)
    val dust = ArrayList<DinoDust>(28)
    val groundBumps = ArrayList<DinoGroundBump>(24)
    val nightStars = ArrayList<NightStar>(16)

    init {
        seedEnvironment()
    }

    private fun seedEnvironment() {
        clouds.clear()
        clouds.add(DinoCloud(160f, 52f, 0.9f))
        clouds.add(DinoCloud(380f, 36f, 1.1f))
        clouds.add(DinoCloud(540f, 64f, 0.8f))

        groundBumps.clear()
        var gx = 10f
        repeat(18) { idx ->
            val w = 3f + (idx % 5) * 2.5f
            val h = if (idx % 3 == 0) 2.5f else 1.5f
            groundBumps.add(DinoGroundBump(gx, w, h, isDip = idx % 4 == 0))
            gx += 28f + (idx % 3) * 14f
        }

        nightStars.clear()
        for (i in 0 until 14) {
            nightStars.add(
                NightStar(
                    x = (i * 47f + 22f) % WORLD_WIDTH,
                    y = 22f + ((i * 29) % 86).toFloat(),
                    size = if (i % 3 == 0) 3.5f else 2.2f,
                    phase = i * 0.9f
                )
            )
        }
    }

    fun computeMinClearGap(
        currentSpeed: Float,
        prevWidth: Float,
        involvesPtero: Boolean
    ): Float {
        val jumpTravel = currentSpeed * FULL_JUMP_AIRTIME_SEC
        val landingAfterPrev = max(0f, jumpTravel - prevWidth)
        val reactionAndRecovery = currentSpeed * 0.26f + 56f
        val baseMin = max(landingAfterPrev + reactionAndRecovery, currentSpeed * 0.74f + 52f)
        return if (involvesPtero) baseMin + 48f else baseMin
    }

    fun setHighScore(value: Int) {
        if (value > highScore) highScore = value
    }

    fun setSpeedMode(mode: DinoSpeedMode, savedHighScore: Int) {
        speedMode = mode
        highScore = max(0, savedHighScore)
        resetInternal(targetStatus = DinoGameStatus.READY)
    }

    fun pressJump(): List<DinoEvent> {
        val events = ArrayList<DinoEvent>(2)
        when (status) {
            DinoGameStatus.READY -> {
                preRunHighScore = highScore
                announcedNewRecord = false
                status = DinoGameStatus.RUNNING
                performJump(events)
            }
            DinoGameStatus.RUNNING -> {
                if (isGrounded) {
                    performJump(events)
                } else {
                    jumpBufferTimer = JUMP_BUFFER_SEC
                }
            }
            DinoGameStatus.PAUSED -> Unit
            DinoGameStatus.GAME_OVER -> {
                if (gameOverCooldown <= 0f) {
                    restart(highScore)
                    performJump(events)
                }
            }
        }
        return events
    }

    fun setDucking(ducking: Boolean) {
        isDucking = ducking
    }

    fun togglePause() {
        when (status) {
            DinoGameStatus.RUNNING -> {
                status = DinoGameStatus.PAUSED
                isDucking = false
            }
            DinoGameStatus.PAUSED -> status = DinoGameStatus.RUNNING
            else -> Unit
        }
    }

    fun pause() {
        if (status == DinoGameStatus.RUNNING) {
            status = DinoGameStatus.PAUSED
            isDucking = false
        }
    }

    fun restart(initialHighScore: Int = highScore) {
        highScore = max(highScore, initialHighScore)
        resetInternal(targetStatus = DinoGameStatus.RUNNING)
    }

    fun saveToPrefs(prefs: SharedPreferences) {
        val editor = prefs.edit()
        val savedBest = prefs.getInt(speedMode.prefsKey, 0)
        if (highScore > savedBest) {
            editor.putInt(speedMode.prefsKey, highScore)
        }
        editor.putString(KEY_DINO_SAVED_MODE, speedMode.name)

        val hasActiveRun = (status == DinoGameStatus.RUNNING || status == DinoGameStatus.PAUSED) &&
                (distance > 0f || score > 0 || obstacles.isNotEmpty() || !isGrounded)
        if (!hasActiveRun) {
            editor.putBoolean(KEY_DINO_HAS_SAVED, false).apply()
            return
        }

        val obstaclesEncoded = obstacles.joinToString(";") { ob ->
            "${ob.x},${ob.y},${ob.width},${ob.height},${ob.type.name},${ob.wingTimer},${ob.variant}"
        }
        editor
            .putBoolean(KEY_DINO_HAS_SAVED, true)
            .putInt(KEY_DINO_SAVED_SCORE, score)
            .putInt(KEY_DINO_SAVED_PRE_HIGH, preRunHighScore)
            .putBoolean(KEY_DINO_SAVED_ANNOUNCED_REC, announcedNewRecord)
            .putFloat(KEY_DINO_SAVED_SPEED, speed)
            .putFloat(KEY_DINO_SAVED_DISTANCE, distance)
            .putFloat(KEY_DINO_SAVED_BOTTOM_Y, dinoBottomY)
            .putFloat(KEY_DINO_SAVED_VY, dinoVy)
            .putFloat(KEY_DINO_SAVED_RUN_ANIM, runAnimTimer)
            .putFloat(KEY_DINO_SAVED_NIGHT_BLEND, nightBlend)
            .putBoolean(KEY_DINO_SAVED_WAS_NIGHT, wasNightActive)
            .putFloat(KEY_DINO_SAVED_MOON_X, moonX)
            .putInt(KEY_DINO_SAVED_MOON_PHASE, moonPhase)
            .putInt(KEY_DINO_SAVED_LAST_MILESTONE, lastMilestoneScore)
            .putFloat(KEY_DINO_SAVED_INIT_SPAWN, initialSpawnDistancePx)
            .putFloat(KEY_DINO_SAVED_NEXT_GAP, nextSpawnClearGapPx)
            .putFloat(
                KEY_DINO_SAVED_LAST_RIGHT_X,
                if (lastObstacleRightEdgeX.isFinite()) lastObstacleRightEdgeX else -999_999f
            )
            .putFloat(KEY_DINO_SAVED_LAST_WIDTH, lastObstacleWidth)
            .putBoolean(KEY_DINO_SAVED_LAST_PTERO, lastObstacleWasPtero)
            .putString(KEY_DINO_SAVED_OBSTACLES, obstaclesEncoded)
            .apply()
    }

    fun clearSavedRun(prefs: SharedPreferences) {
        prefs.edit().putBoolean(KEY_DINO_HAS_SAVED, false).apply()
    }

    fun restoreFromPrefs(prefs: SharedPreferences): Boolean {
        val savedModeName = prefs.getString(KEY_DINO_SAVED_MODE, DinoSpeedMode.CLASSIC.name)
        val restoredMode = DinoSpeedMode.entries.firstOrNull { it.name == savedModeName }
            ?: DinoSpeedMode.CLASSIC
        val savedBest = prefs.getInt(restoredMode.prefsKey, 0)
        speedMode = restoredMode
        highScore = max(0, savedBest)

        if (!prefs.getBoolean(KEY_DINO_HAS_SAVED, false)) {
            resetInternal(targetStatus = DinoGameStatus.READY)
            return false
        }

        return runCatching {
            resetInternal(targetStatus = DinoGameStatus.PAUSED)
            score = prefs.getInt(KEY_DINO_SAVED_SCORE, 0).coerceAtLeast(0)
            highScore = max(savedBest, score)
            preRunHighScore = prefs.getInt(KEY_DINO_SAVED_PRE_HIGH, savedBest).coerceAtLeast(0)
            announcedNewRecord = prefs.getBoolean(KEY_DINO_SAVED_ANNOUNCED_REC, false)
            speed = prefs.getFloat(KEY_DINO_SAVED_SPEED, speedMode.startSpeed)
                .coerceIn(speedMode.startSpeed, speedMode.maxSpeed)
            distance = prefs.getFloat(KEY_DINO_SAVED_DISTANCE, 0f).coerceAtLeast(0f)
            dinoBottomY = prefs.getFloat(KEY_DINO_SAVED_BOTTOM_Y, GROUND_Y).coerceIn(20f, GROUND_Y)
            dinoVy = prefs.getFloat(KEY_DINO_SAVED_VY, 0f)
            isDucking = false
            runAnimTimer = prefs.getFloat(KEY_DINO_SAVED_RUN_ANIM, 0f).coerceAtLeast(0f)
            nightBlend = prefs.getFloat(KEY_DINO_SAVED_NIGHT_BLEND, 0f).coerceIn(0f, 1f)
            wasNightActive = prefs.getBoolean(KEY_DINO_SAVED_WAS_NIGHT, false)
            moonX = prefs.getFloat(KEY_DINO_SAVED_MOON_X, 470f)
            moonPhase = prefs.getInt(KEY_DINO_SAVED_MOON_PHASE, 0).coerceIn(0, 4)
            lastMilestoneScore = prefs.getInt(KEY_DINO_SAVED_LAST_MILESTONE, 0).coerceAtLeast(0)
            initialSpawnDistancePx = prefs.getFloat(KEY_DINO_SAVED_INIT_SPAWN, 260f)
            nextSpawnClearGapPx = prefs.getFloat(KEY_DINO_SAVED_NEXT_GAP, 280f).coerceAtLeast(120f)
            val savedRightX = prefs.getFloat(KEY_DINO_SAVED_LAST_RIGHT_X, -999_999f)
            lastObstacleRightEdgeX = if (savedRightX < -500_000f) Float.NEGATIVE_INFINITY else savedRightX
            lastObstacleWidth = prefs.getFloat(KEY_DINO_SAVED_LAST_WIDTH, 0f).coerceAtLeast(0f)
            lastObstacleWasPtero = prefs.getBoolean(KEY_DINO_SAVED_LAST_PTERO, false)

            obstacles.clear()
            val encoded = prefs.getString(KEY_DINO_SAVED_OBSTACLES, "").orEmpty()
            if (encoded.isNotBlank()) {
                for (token in encoded.split(";")) {
                    if (token.isBlank()) continue
                    val p = token.split(",")
                    if (p.size < 7) continue
                    val type = DinoObstacleType.entries.firstOrNull { it.name == p[4] } ?: continue
                    obstacles.add(
                        DinoObstacle(
                            x = p[0].toFloat(),
                            y = p[1].toFloat(),
                            width = p[2].toFloat(),
                            height = p[3].toFloat(),
                            type = type,
                            wingTimer = p[5].toFloat(),
                            variant = p[6].toInt()
                        )
                    )
                }
            }
            true
        }.getOrElse {
            resetInternal(targetStatus = DinoGameStatus.READY)
            clearSavedRun(prefs)
            false
        }
    }

    private fun resetInternal(targetStatus: DinoGameStatus) {
        status = targetStatus
        score = 0
        preRunHighScore = highScore
        announcedNewRecord = false
        speed = speedMode.startSpeed
        distance = 0f
        dinoBottomY = GROUND_Y
        dinoVy = 0f
        isDucking = false
        runAnimTimer = 0f
        idleBlinkTimer = 0f
        milestoneFlashTimer = 0f
        lastMilestoneScore = 0
        newRecordBannerTimer = 0f
        impactShakeTimer = 0f
        nightBlend = 0f
        wasNightActive = false
        moonX = 470f
        moonPhase = 0
        jumpBufferTimer = 0f
        gameOverCooldown = 0f
        initialSpawnDistancePx = 260f
        nextSpawnClearGapPx = 280f
        lastObstacleRightEdgeX = Float.NEGATIVE_INFINITY
        lastObstacleWidth = 0f
        lastObstacleWasPtero = false
        nextCloudPx = 140f
        dustAccum = 0f
        obstacles.clear()
        dust.clear()
        seedEnvironment()
    }

    private fun performJump(events: MutableList<DinoEvent>) {
        dinoVy = JUMP_VELOCITY
        dinoBottomY = GROUND_Y - 0.5f
        jumpBufferTimer = 0f
        spawnDust(DINO_X + 12f, GROUND_Y - 2f, 5)
        events.add(DinoEvent.JUMP)
    }

    fun step(rawDt: Float): List<DinoEvent> {
        val dt = rawDt.coerceIn(0f, 0.05f)
        val events = ArrayList<DinoEvent>(3)
        elapsedSec += dt

        if (status == DinoGameStatus.READY) {
            idleBlinkTimer += dt
            if (idleBlinkTimer >= 3.4f) idleBlinkTimer = 0f
            return events
        }

        if (status == DinoGameStatus.GAME_OVER) {
            gameOverCooldown = max(0f, gameOverCooldown - dt)
            impactShakeTimer = max(0f, impactShakeTimer - dt)
            updateDust(dt)
            return events
        }

        if (status != DinoGameStatus.RUNNING) {
            return events
        }

        if (jumpBufferTimer > 0f) jumpBufferTimer = max(0f, jumpBufferTimer - dt)
        if (milestoneFlashTimer > 0f) milestoneFlashTimer = max(0f, milestoneFlashTimer - dt)
        if (newRecordBannerTimer > 0f) newRecordBannerTimer = max(0f, newRecordBannerTimer - dt)

        speed = min(speedMode.maxSpeed, speed + speedMode.acceleration * dt)
        val moveDx = speed * dt
        distance += moveDx

        val newScore = (distance * 0.025f).toInt()
        if (newScore > score) {
            val prevHundred = score / 100
            val nextHundred = newScore / 100
            score = newScore
            if (score > highScore) {
                highScore = score
            }
            if (preRunHighScore > 0 && score > preRunHighScore && !announcedNewRecord) {
                announcedNewRecord = true
                newRecordBannerTimer = 2.2f
                events.add(DinoEvent.NEW_RECORD)
            }
            if (nextHundred > prevHundred && nextHundred > 0) {
                lastMilestoneScore = nextHundred * 100
                milestoneFlashTimer = 1.25f
                events.add(DinoEvent.MILESTONE)
            }
        }

        // Ночной цикл каждые ~700 очков из 950 + смена фаз луны
        val nightActive = score >= 700 && (score % 950) >= 700
        if (nightActive && !wasNightActive) {
            moonPhase = (moonPhase + 1) % 5
        }
        wasNightActive = nightActive
        nightBlend = if (nightActive) {
            min(1f, nightBlend + dt * 0.85f)
        } else {
            max(0f, nightBlend - dt * 0.85f)
        }
        moonX -= moveDx * 0.05f
        if (moonX < -40f) moonX = WORLD_WIDTH + 30f
        for (st in nightStars) {
            st.x -= moveDx * 0.04f
            if (st.x < -8f) st.x += WORLD_WIDTH + 16f
        }

        // Физика прыжка и ускоренного падения (без обрезки высоты при быстром тапе)
        if (!isGrounded || dinoVy < 0f) {
            val g = if (isDucking) FAST_FALL_GRAVITY else GRAVITY
            dinoVy += g * dt
            dinoBottomY += dinoVy * dt
            if (dinoBottomY >= GROUND_Y) {
                val landedFromFastFall = isDucking && dinoVy > 420f
                dinoBottomY = GROUND_Y
                dinoVy = 0f
                if (landedFromFastFall) {
                    spawnDust(DINO_X + 18f, GROUND_Y - 2f, 6)
                }
                if (jumpBufferTimer > 0f) {
                    performJump(events)
                }
            }
        }

        if (isGrounded) {
            runAnimTimer += dt * (speed / BASE_SPEED)
            dustAccum += dt
            if (dustAccum >= 0.095f) {
                dustAccum = 0f
                spawnDust(DINO_X + 10f, GROUND_Y - 1.5f, 1)
            }
        }

        // Облака и рельеф дороги
        for (i in clouds.indices.reversed()) {
            clouds[i].x -= moveDx * 0.22f
            if (clouds[i].x < -64f) clouds.removeAt(i)
        }
        nextCloudPx -= moveDx * 0.22f
        if (nextCloudPx <= 0f) {
            nextCloudPx = 150f + random.nextFloat() * 170f
            clouds.add(DinoCloud(WORLD_WIDTH + 48f, 26f + random.nextFloat() * 68f, 0.78f + random.nextFloat() * 0.44f))
        }

        for (b in groundBumps) {
            b.x -= moveDx
            if (b.x + b.width < -10f) {
                b.x += WORLD_WIDTH + 60f + random.nextFloat() * 40f
            }
        }

        updateDust(dt)

        // Движение препятствий с единой горизонтальной скоростью 1.0x (нулевой риск догоняния птеродактилем)
        for (i in obstacles.indices.reversed()) {
            val ob = obstacles[i]
            ob.x -= moveDx
            if (ob.type == DinoObstacleType.PTERODACTYL) {
                ob.wingTimer += dt
            }
            if (ob.x + ob.width < -30f) {
                obstacles.removeAt(i)
            }
        }
        if (lastObstacleRightEdgeX > -10000f) {
            lastObstacleRightEdgeX -= moveDx
        }

        // Гарантированно проходимый спавнер от правого края предыдущего препятствия
        val spawnEdgeX = WORLD_WIDTH + 30f
        if (lastObstacleRightEdgeX == Float.NEGATIVE_INFINITY) {
            initialSpawnDistancePx -= moveDx
            if (initialSpawnDistancePx <= 0f) {
                spawnNextObstacle(spawnEdgeX)
            }
        } else {
            val currentClearGap = spawnEdgeX - lastObstacleRightEdgeX
            if (currentClearGap >= nextSpawnClearGapPx) {
                spawnNextObstacle(spawnEdgeX)
            }
        }

        // Честный прощающий AABB-хитбокс
        if (checkCollision()) {
            status = DinoGameStatus.GAME_OVER
            gameOverCooldown = GAME_OVER_COOLDOWN_SEC
            impactShakeTimer = IMPACT_SHAKE_SEC
            highScore = max(highScore, score)
            events.add(DinoEvent.GAME_OVER)
        }

        return events
    }

    private fun spawnNextObstacle(defaultSpawnX: Float) {
        val pteroUnlockScore = if (speedMode == DinoSpeedMode.TURBO) 120 else 250
        val largeCluster3UnlockScore = if (speedMode == DinoSpeedMode.TURBO) 120 else 280
        val canSpawnPtero = score >= pteroUnlockScore
        val roll = random.nextFloat()

        val nextType: DinoObstacleType
        val width: Float
        val height: Float
        val yTop: Float
        val variant: Int

        if (canSpawnPtero && roll < 0.25f) {
            nextType = DinoObstacleType.PTERODACTYL
            width = 44f
            height = 28f
            val heightSlot = random.nextInt(3)
            yTop = when (heightSlot) {
                0 -> GROUND_Y - 34f // Низкий — перепрыгиваем
                1 -> GROUND_Y - 56f // Средний — пригибаемся или перепрыгиваем
                else -> GROUND_Y - 84f // Высокий — пробегаем или пригибаемся
            }
            variant = heightSlot
        } else {
            val large = (speedMode == DinoSpeedMode.TURBO || score >= 120) && random.nextBoolean()
            val cluster = when {
                score >= largeCluster3UnlockScore && random.nextFloat() < 0.34f -> 3
                (speedMode == DinoSpeedMode.TURBO || score >= 150) && random.nextFloat() < 0.54f -> 2
                else -> 1
            }
            nextType = if (large) {
                when (cluster) {
                    1 -> DinoObstacleType.LARGE_CACTUS_1
                    2 -> DinoObstacleType.LARGE_CACTUS_2
                    else -> DinoObstacleType.LARGE_CACTUS_3
                }
            } else {
                when (cluster) {
                    1 -> DinoObstacleType.SMALL_CACTUS_1
                    2 -> DinoObstacleType.SMALL_CACTUS_2
                    else -> DinoObstacleType.SMALL_CACTUS_3
                }
            }
            width = if (large) cluster * 24f else cluster * 17f
            height = if (large) 48f else 34f
            yTop = GROUND_Y - height
            variant = random.nextInt(3)
        }

        val isPtero = nextType == DinoObstacleType.PTERODACTYL
        var spawnX = defaultSpawnX
        if (lastObstacleRightEdgeX > -10000f) {
            val involvesPtero = lastObstacleWasPtero || isPtero
            val requiredGap = computeMinClearGap(speed, lastObstacleWidth, involvesPtero)
            val minSpawnX = lastObstacleRightEdgeX + requiredGap
            if (spawnX < minSpawnX) {
                spawnX = minSpawnX
            }
        }

        obstacles.add(
            DinoObstacle(
                x = spawnX,
                y = yTop,
                width = width,
                height = height,
                type = nextType,
                variant = variant
            )
        )
        lastObstacleRightEdgeX = spawnX + width
        lastObstacleWidth = width
        lastObstacleWasPtero = isPtero
        nextSpawnClearGapPx = computeMinClearGap(speed, width, isPtero) +
                random.nextFloat() * (145f + speed * 0.16f)
    }

    private fun checkCollision(): Boolean {
        val padX = 8f
        val padYTop = if (isDucking && isGrounded) 4f else 6f
        val dLeft = DINO_X + padX
        val dRight = DINO_X + dinoWidth - padX
        val dTop = dinoTopY + padYTop
        val dBottom = dinoBottomY - 3f

        for (ob in obstacles) {
            val obPadX = if (ob.type == DinoObstacleType.PTERODACTYL) 5f else 4f
            val obPadY = if (ob.type == DinoObstacleType.PTERODACTYL) 5f else 3f
            val oLeft = ob.x + obPadX
            val oRight = ob.x + ob.width - obPadX
            val oTop = ob.y + obPadY
            val oBottom = ob.y + ob.height - obPadY
            if (dRight > oLeft && dLeft < oRight && dBottom > oTop && dTop < oBottom) {
                return true
            }
        }
        return false
    }

    private fun spawnDust(x: Float, y: Float, count: Int) {
        repeat(count) {
            if (dust.size >= 24) dust.removeAt(0)
            val maxL = 0.24f + random.nextFloat() * 0.22f
            dust.add(
                DinoDust(
                    x = x + (random.nextFloat() - 0.5f) * 8f,
                    y = y - random.nextFloat() * 4f,
                    vx = -(70f + random.nextFloat() * 90f),
                    vy = -(18f + random.nextFloat() * 42f),
                    life = maxL,
                    maxLife = maxL
                )
            )
        }
    }

    private fun updateDust(dt: Float) {
        for (i in dust.indices.reversed()) {
            val p = dust[i]
            p.life -= dt
            if (p.life <= 0f) {
                dust.removeAt(i)
            } else {
                p.x += p.vx * dt
                p.y += p.vy * dt
                p.vy += 120f * dt
            }
        }
    }
}

private class SpritePath(
    val cols: Int,
    val rows: Int,
    val path: Path
)

private object DinoPixelArt {
    private val STAND_ROWS = arrayOf(
        "...........########.",
        "..........##########",
        "..........##.#######",
        "..........##########",
        "..........#####.....",
        "..........########..",
        "#........######.....",
        "#.......########....",
        "##.....##########...",
        "###...############..",
        "##################..",
        "#################...",
        ".###############....",
        "..############......",
        "...##########.......",
        "....########........",
        ".....###..##........",
        ".....##...##........",
        ".....###..###......."
    )

    private val RUN_1_ROWS = arrayOf(
        "...........########.",
        "..........##########",
        "..........##.#######",
        "..........##########",
        "..........#####.....",
        "..........########..",
        "#........######.....",
        "#.......########....",
        "##.....##########...",
        "###...############..",
        "##################..",
        "#################...",
        ".###############....",
        "..############......",
        "...##########.......",
        "....########........",
        ".....###..###.......",
        ".....##.............",
        ".....###............"
    )

    private val RUN_2_ROWS = arrayOf(
        "...........########.",
        "..........##########",
        "..........##.#######",
        "..........##########",
        "..........#####.....",
        "..........########..",
        "#........######.....",
        "#.......########....",
        "##.....##########...",
        "###...############..",
        "##################..",
        "#################...",
        ".###############....",
        "..############......",
        "...##########.......",
        "....########........",
        ".....###..##........",
        "..........##........",
        "..........###......."
    )

    private val DEAD_ROWS = arrayOf(
        "...........########.",
        "..........##...#####",
        "..........#.#.######",
        "..........##...#####",
        "..........#####.....",
        "..........########..",
        "#........######.....",
        "#.......########....",
        "##.....##########...",
        "###...############..",
        "##################..",
        "#################...",
        ".###############....",
        "..############......",
        "...##########.......",
        "....########........",
        ".....###..##........",
        ".....##...##........",
        ".....###..###......."
    )

    private val DUCK_1_ROWS = arrayOf(
        "....................########.",
        "#..................##########",
        "##................###.#######",
        "####..#######################",
        "#############################",
        ".###########################.",
        "..####################.......",
        "....#############............",
        ".....####...###..............",
        ".....###.....................",
        ".....####...................."
    )

    private val DUCK_2_ROWS = arrayOf(
        "....................########.",
        "#..................##########",
        "##................###.#######",
        "####..#######################",
        "#############################",
        ".###########################.",
        "..####################.......",
        "....#############............",
        ".....###....####.............",
        "............###..............",
        "............####............."
    )

    private val CACTUS_A_ROWS = arrayOf(
        "....##....",
        "...####...",
        "...####...",
        "#..####...",
        "##.####..#",
        "##.####.##",
        "#######.##",
        ".######.##",
        "...#######",
        "...######.",
        "...####...",
        "...####...",
        "...####...",
        "...####...",
        "...####..."
    )

    private val CACTUS_B_ROWS = arrayOf(
        "....##....",
        "...####...",
        "##.####...",
        "##.####...",
        "#######...",
        ".######..#",
        "...####.##",
        "...#######",
        "...######.",
        "...####...",
        "...####...",
        "...####...",
        "...####...",
        "...####...",
        "...####..."
    )

    private val CACTUS_C_ROWS = arrayOf(
        "....##....",
        "...####...",
        "...####.##",
        "...####.##",
        "#..#######",
        "##.######.",
        "#######...",
        ".######...",
        "...####...",
        "...####...",
        "...####...",
        "...####...",
        "...####...",
        "...####...",
        "...####..."
    )

    private val PTERO_UP_ROWS = arrayOf(
        "......##...........",
        ".....####..........",
        "....#####..........",
        "##.######..........",
        "#########..........",
        "..###########......",
        "...################",
        ".....##########....",
        ".......######......"
    )

    private val PTERO_DOWN_ROWS = arrayOf(
        "##.................",
        "####...............",
        "######.............",
        "..###########......",
        "...################",
        ".....##########....",
        "......######.......",
        "......####.........",
        ".......##.........."
    )

    val STAND_PATH = buildSpritePath(STAND_ROWS)
    val STAND_BLINK_PATH = buildSpritePath(STAND_ROWS, skipBlinkEye = true)
    val RUN_1_PATH = buildSpritePath(RUN_1_ROWS)
    val RUN_2_PATH = buildSpritePath(RUN_2_ROWS)
    val DEAD_PATH = buildSpritePath(DEAD_ROWS)
    val DUCK_1_PATH = buildSpritePath(DUCK_1_ROWS)
    val DUCK_2_PATH = buildSpritePath(DUCK_2_ROWS)

    val CACTUS_PATHS = arrayOf(
        buildSpritePath(CACTUS_A_ROWS),
        buildSpritePath(CACTUS_B_ROWS),
        buildSpritePath(CACTUS_C_ROWS)
    )

    val PTERO_UP_PATH = buildSpritePath(PTERO_UP_ROWS)
    val PTERO_DOWN_PATH = buildSpritePath(PTERO_DOWN_ROWS)

    private fun buildSpritePath(rows: Array<String>, skipBlinkEye: Boolean = false): SpritePath {
        val rowCount = rows.size
        val colCount = rows.firstOrNull()?.length ?: 1
        val path = Path()
        for (r in 0 until rowCount) {
            val line = rows[r]
            var c = 0
            while (c < min(colCount, line.length)) {
                val isPixel = line[c] == '#' && !(skipBlinkEye && r in 1..3 && c in 11..13)
                if (!isPixel) {
                    c++
                    continue
                }
                val startC = c
                while (c < min(colCount, line.length)) {
                    val nextPixel = line[c] == '#' && !(skipBlinkEye && r in 1..3 && c in 11..13)
                    if (!nextPixel) break
                    c++
                }
                path.addRect(Rect(startC.toFloat(), r.toFloat(), c.toFloat(), (r + 1).toFloat()))
            }
        }
        return SpritePath(colCount, rowCount, path)
    }
}

private data class DinoSkinStyle(
    val themeTint: Color?,
    val horizonGlow: Color?
)

private fun resolveDinoSkinStyle(
    appTheme: AppTheme,
    playerScheme: ColorScheme
): DinoSkinStyle = when (appTheme) {
    AppTheme.DARK, AppTheme.LIGHT, AppTheme.SEPIA -> DinoSkinStyle(
        themeTint = null,
        horizonGlow = null
    )
    else -> DinoSkinStyle(
        themeTint = playerScheme.primary,
        horizonGlow = playerScheme.primary
    )
}

private fun DrawScope.drawSpritePath(
    sprite: SpritePath,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    color: Color
) {
    withTransform({
        translate(left = left, top = top)
        scale(
            scaleX = width / sprite.cols.toFloat(),
            scaleY = height / sprite.rows.toFloat(),
            pivot = Offset.Zero
        )
    }) {
        drawPath(path = sprite.path, color = color)
    }
}

@Composable
private fun DinoPlayfieldCanvas(
    engine: DinoGameEngine,
    frameTickProvider: () -> Int,
    gameTheme: GameTheme,
    playerScheme: ColorScheme,
    secondaryAccent: Color,
    skinStyle: DinoSkinStyle,
    vividTheme: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        @Suppress("UNUSED_EXPRESSION")
        frameTickProvider()

        val sx = size.width / DinoGameEngine.WORLD_WIDTH
        val sy = size.height / DinoGameEngine.WORLD_HEIGHT
        val night = engine.nightBlend

        val inkColor = when (gameTheme) {
            GameTheme.CLASSIC -> lerp(Color(0xFF535353), Color(0xFFDDE2EE), night)
            GameTheme.NEON -> playerScheme.primary
            GameTheme.SIMPLE -> if (vividTheme) {
                lerp(playerScheme.onBackground, playerScheme.primary, 0.42f + night * 0.40f)
            } else {
                lerp(playerScheme.onBackground, playerScheme.primary, night * 0.45f)
            }
        }
        val cactusColor = when (gameTheme) {
            GameTheme.CLASSIC -> if (skinStyle.horizonGlow != null) {
                lerp(inkColor, skinStyle.horizonGlow, if (vividTheme) 0.45f else 0.20f)
            } else {
                inkColor
            }
            GameTheme.NEON -> secondaryAccent
            GameTheme.SIMPLE -> if (vividTheme) secondaryAccent else inkColor
        }
        val canvasBg = when (gameTheme) {
            GameTheme.CLASSIC -> lerp(Color(0xFFF7F7F7), Color(0xFF1A1D24), night)
            GameTheme.NEON -> Color(0xFF0C101E)
            GameTheme.SIMPLE -> playerScheme.surface
        }

        drawRect(canvasBg)

        val shakeFrac = (engine.impactShakeTimer / DinoGameEngine.IMPACT_SHAKE_SEC).coerceIn(0f, 1f)
        val shakeX = if (shakeFrac > 0f) sin(engine.elapsedSec * 95f) * 3.5f * shakeFrac * sx else 0f
        val shakeY = if (shakeFrac > 0f) cos(engine.elapsedSec * 80f) * 2.5f * shakeFrac * sy else 0f

        withTransform({
            if (shakeX != 0f || shakeY != 0f) translate(shakeX, shakeY)
        }) {
            // Звёзды и фазы луны ночью
            if (night > 0.02f || gameTheme == GameTheme.NEON) {
                val na = if (gameTheme == GameTheme.NEON) max(0.35f, night) else night
                val starCol = (skinStyle.horizonGlow?.let { lerp(inkColor, it, 0.25f) } ?: inkColor)
                    .copy(alpha = 0.65f * na)
                for (st in engine.nightStars) {
                    val twinkle = 0.55f + 0.45f * sin(engine.elapsedSec * 3.5f + st.phase)
                    drawRect(
                        color = starCol.copy(alpha = (starCol.alpha * twinkle).coerceIn(0f, 1f)),
                        topLeft = Offset(st.x * sx, st.y * sy),
                        size = Size(st.size * sx, st.size * sy)
                    )
                }
                val moonCx = engine.moonX * sx
                val moonCy = 46f * sy
                val moonR = 13f * sx
                drawCircle(
                    color = inkColor.copy(alpha = 0.74f * na),
                    radius = moonR,
                    center = Offset(moonCx, moonCy)
                )
                // Фазы луны: 0 серп, 1 полумесяц, 2 выпуклая, 3 полнолуние, 4 убывающий серп
                when (engine.moonPhase) {
                    0 -> drawCircle(canvasBg, moonR * 0.86f, Offset(moonCx - moonR * 0.42f, moonCy - moonR * 0.12f))
                    1 -> drawCircle(canvasBg, moonR * 0.90f, Offset(moonCx - moonR * 0.75f, moonCy - moonR * 0.08f))
                    2 -> drawCircle(canvasBg, moonR * 0.82f, Offset(moonCx - moonR * 1.15f, moonCy - moonR * 0.05f))
                    3 -> Unit // Полнолуние
                    else -> drawCircle(canvasBg, moonR * 0.86f, Offset(moonCx + moonR * 0.44f, moonCy - moonR * 0.10f))
                }
            }

            // Пиксельные облака
            val cloudColor = inkColor.copy(alpha = 0.22f)
            for (cl in engine.clouds) {
                val cw = 42f * cl.scale * sx
                val ch = 12f * cl.scale * sy
                val cx = cl.x * sx
                val cy = cl.y * sy
                drawRoundRect(cloudColor, Offset(cx, cy), Size(cw, ch), CornerRadius(3f, 3f))
                drawRoundRect(
                    cloudColor,
                    Offset(cx + cw * 0.22f, cy - ch * 0.52f),
                    Size(cw * 0.52f, ch * 0.85f),
                    CornerRadius(3f, 3f)
                )
            }

            // Линия горизонта (+ тонкий тематический акцент под скин плеера) и кочки земли
            val gy = DinoGameEngine.GROUND_Y * sy
            if (skinStyle.horizonGlow != null) {
                val glowAlpha = when {
                    gameTheme == GameTheme.NEON && vividTheme -> 0.62f
                    gameTheme == GameTheme.NEON -> 0.42f
                    vividTheme -> 0.38f
                    else -> 0.22f
                }
                drawLine(
                    color = skinStyle.horizonGlow.copy(alpha = glowAlpha),
                    start = Offset(0f, gy + 2f),
                    end = Offset(size.width, gy + 2f),
                    strokeWidth = if (vividTheme) 5.5f else 4.5f,
                    cap = StrokeCap.Square
                )
            }
            drawLine(
                color = inkColor.copy(alpha = 0.85f),
                start = Offset(0f, gy),
                end = Offset(size.width, gy),
                strokeWidth = 2.4f,
                cap = StrokeCap.Square
            )
            for (b in engine.groundBumps) {
                val by = gy + if (b.isDip) 5f * sy else -b.height * sy * 0.6f
                drawRect(
                    color = inkColor.copy(alpha = 0.45f),
                    topLeft = Offset(b.x * sx, by),
                    size = Size(b.width * sx, b.height * sy)
                )
            }

            // Пыль под лапами
            val dustBaseColor = skinStyle.horizonGlow?.let { lerp(inkColor, it, 0.30f) } ?: inkColor
            for (pt in engine.dust) {
                val pa = (pt.life / pt.maxLife.coerceAtLeast(0.01f)).coerceIn(0f, 1f) * 0.55f
                drawRect(
                    color = dustBaseColor.copy(alpha = pa),
                    topLeft = Offset(pt.x * sx, pt.y * sy),
                    size = Size(3f * sx, 3f * sy)
                )
            }

            // Препятствия (разнообразные кактусы и машущий птеродактиль — по 1 drawPath на спрайт)
            for (ob in engine.obstacles) {
                val ox = ob.x * sx
                val oy = ob.y * sy
                val ow = ob.width * sx
                val oh = ob.height * sy
                if (ob.type == DinoObstacleType.PTERODACTYL) {
                    val wingUp = ((ob.wingTimer * 7f).toInt() % 2 == 0)
                    val hoverOffset = sin(ob.wingTimer * 7f) * 1.4f * sy
                    drawSpritePath(
                        sprite = if (wingUp) DinoPixelArt.PTERO_UP_PATH else DinoPixelArt.PTERO_DOWN_PATH,
                        left = ox,
                        top = oy + hoverOffset,
                        width = ow,
                        height = oh,
                        color = cactusColor
                    )
                } else {
                    val count = when (ob.type) {
                        DinoObstacleType.SMALL_CACTUS_1, DinoObstacleType.LARGE_CACTUS_1 -> 1
                        DinoObstacleType.SMALL_CACTUS_2, DinoObstacleType.LARGE_CACTUS_2 -> 2
                        else -> 3
                    }
                    val singleW = ow / count.toFloat()
                    for (c in 0 until count) {
                        val sprite = DinoPixelArt.CACTUS_PATHS[(ob.variant + c) % DinoPixelArt.CACTUS_PATHS.size]
                        val hScale = if (count >= 2 && c == 1) 0.90f else 1.0f
                        val cH = oh * hScale
                        val cTop = oy + (oh - cH)
                        drawSpritePath(
                            sprite = sprite,
                            left = ox + c * singleW,
                            top = cTop,
                            width = singleW,
                            height = cH,
                            color = cactusColor
                        )
                    }
                }
            }

            // Пиксельный T-Rex
            val dLeft = DinoGameEngine.DINO_X * sx
            val dTop = engine.dinoTopY * sy
            val dw = engine.dinoWidth * sx
            val dh = engine.dinoHeight * sy
            val stepFrame = ((engine.runAnimTimer * 9f).toInt() % 2 == 0)
            val isBlinking = engine.status == DinoGameStatus.READY && engine.idleBlinkTimer in 2.8f..3.05f
            val isDuckPose = engine.isDucking && engine.isGrounded
            val dinoSprite = when {
                engine.status == DinoGameStatus.GAME_OVER -> DinoPixelArt.DEAD_PATH
                isDuckPose -> if (stepFrame) DinoPixelArt.DUCK_1_PATH else DinoPixelArt.DUCK_2_PATH
                !engine.isGrounded -> DinoPixelArt.STAND_PATH
                engine.status == DinoGameStatus.READY -> if (isBlinking) DinoPixelArt.STAND_BLINK_PATH else DinoPixelArt.STAND_PATH
                stepFrame -> DinoPixelArt.RUN_1_PATH
                else -> DinoPixelArt.RUN_2_PATH
            }
            drawSpritePath(
                sprite = dinoSprite,
                left = dLeft,
                top = dTop,
                width = dw,
                height = dh,
                color = inkColor
            )
        }
    }
}

internal object DinoSession {
    private var engine: DinoGameEngine? = null

    fun getOrCreate(context: Context): DinoGameEngine {
        return engine ?: DinoGameEngine().also { created ->
            val prefs = context.applicationContext.getSharedPreferences(DINO_PREFS, Context.MODE_PRIVATE)
            created.restoreFromPrefs(prefs)
            engine = created
        }
    }

    fun pauseAndSave(context: Context) {
        val cur = engine ?: return
        cur.pause()
        val prefs = context.applicationContext.getSharedPreferences(DINO_PREFS, Context.MODE_PRIVATE)
        cur.saveToPrefs(prefs)
        GlobalLeaderboardManager.submitScore(context, LeaderboardGame.DINO, cur.highScore, cur.speedMode.label)
    }

    fun saveState(context: Context) {
        val cur = engine ?: return
        val prefs = context.applicationContext.getSharedPreferences(DINO_PREFS, Context.MODE_PRIVATE)
        cur.saveToPrefs(prefs)
        GlobalLeaderboardManager.submitScore(context, LeaderboardGame.DINO, cur.highScore, cur.speedMode.label)
    }
}

@Composable
fun DinoScreen(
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
    val prefs = remember(context) {
        context.getSharedPreferences(DINO_PREFS, Context.MODE_PRIVATE)
    }
    val playerScheme = remember(appTheme, amoledBlack, vividTheme) {
        appThemeColorScheme(appTheme, amoledBlack, vividTheme)
    }
    val secondaryAccent = remember(gameSecondaryTheme, amoledBlack, vividTheme) {
        gameSecondaryTheme.previewAccentFor(amoledBlack, vividTheme)
    }
    val skinStyle = remember(appTheme, playerScheme) {
        resolveDinoSkinStyle(appTheme, playerScheme)
    }

    val engine = remember { DinoSession.getOrCreate(context) }

    var speedMode by remember { mutableStateOf(engine.speedMode) }
    var statusState by remember { mutableStateOf(engine.status) }
    var scoreState by remember { mutableIntStateOf(engine.score) }
    var highScoreState by remember { mutableIntStateOf(engine.highScore) }
    var isNightUi by remember { mutableStateOf(engine.nightBlend >= 0.5f) }
    var milestoneBlinkText by remember { mutableStateOf<String?>(null) }
    var showNewRecordBadge by remember { mutableStateOf(false) }
    val frameTickState = remember { mutableIntStateOf(0) }

    fun saveHighScore(mode: DinoSpeedMode, value: Int) {
        val currentSaved = prefs.getInt(mode.prefsKey, 0)
        if (value > currentSaved) {
            prefs.edit().putInt(mode.prefsKey, value).apply()
        }
    }

    fun switchMode(newMode: DinoSpeedMode) {
        if (newMode == speedMode && statusState == DinoGameStatus.READY) return
        saveHighScore(speedMode, engine.highScore)
        val savedForMode = prefs.getInt(newMode.prefsKey, 0)
        engine.setSpeedMode(newMode, savedForMode)
        DinoSession.saveState(context)
        speedMode = newMode
        statusState = engine.status
        scoreState = engine.score
        highScoreState = engine.highScore
        isNightUi = false
        milestoneBlinkText = null
        showNewRecordBadge = false
        frameTickState.intValue++
    }

    fun restartRun() {
        engine.restart()
        engine.clearSavedRun(prefs)
        statusState = engine.status
        scoreState = engine.score
        highScoreState = engine.highScore
        isNightUi = false
        milestoneBlinkText = null
        showNewRecordBadge = false
        frameTickState.intValue++
    }

    // Автопауза и сохранение прогресса при сворачивании приложения и при выходе из экрана игры
    val lifecycleOwner: LifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, engine) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                DinoSession.pauseAndSave(context)
                statusState = engine.status
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            DinoSession.pauseAndSave(context)
        }
    }

    // Умный игровой цикл: 0% нагрузки на паузе/окончании, редкое мигание в READY, 60fps только в игре
    LaunchedEffect(statusState, speedMode) {
        when (statusState) {
            DinoGameStatus.PAUSED -> return@LaunchedEffect
            DinoGameStatus.READY -> {
                while (isActive) {
                    delay(220L)
                    engine.step(0.22f)
                    frameTickState.intValue++
                }
            }
            DinoGameStatus.GAME_OVER -> {
                var lastNanos = 0L
                while (isActive && engine.hasActiveGameOverEffects) {
                    withFrameNanos { nanos ->
                        if (lastNanos == 0L) lastNanos = nanos
                        val dt = (nanos - lastNanos) / 1_000_000_000f
                        lastNanos = nanos
                        engine.step(dt)
                        frameTickState.intValue++
                    }
                }
            }
            DinoGameStatus.RUNNING -> {
                var lastNanos = 0L
                while (isActive) {
                    withFrameNanos { nanos ->
                        if (lastNanos == 0L) lastNanos = nanos
                        val dt = (nanos - lastNanos) / 1_000_000_000f
                        lastNanos = nanos

                        val events = engine.step(dt)
                        for (ev in events) {
                            when (ev) {
                                DinoEvent.JUMP -> Unit
                                DinoEvent.MILESTONE, DinoEvent.NEW_RECORD -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                DinoEvent.GAME_OVER -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    saveHighScore(engine.speedMode, engine.highScore)
                                    engine.clearSavedRun(prefs)
                                }
                            }
                        }

                        if (statusState != engine.status) statusState = engine.status
                        if (scoreState != engine.score) scoreState = engine.score
                        if (highScoreState != engine.highScore) highScoreState = engine.highScore

                        val nightNow = engine.nightBlend >= 0.5f
                        if (isNightUi != nightNow) isNightUi = nightNow

                        val newRecNow = engine.newRecordBannerTimer > 0f
                        if (showNewRecordBadge != newRecNow) showNewRecordBadge = newRecNow

                        val nextMilestoneText = if (engine.milestoneFlashTimer > 0f && engine.lastMilestoneScore > 0) {
                            val visible = ((engine.milestoneFlashTimer * 8f).toInt() % 2 == 0)
                            if (visible) String.format(Locale.US, "%05d", engine.lastMilestoneScore) else "     "
                        } else {
                            null
                        }
                        if (milestoneBlinkText != nextMilestoneText) {
                            milestoneBlinkText = nextMilestoneText
                        }

                        frameTickState.intValue++
                    }
                }
            }
        }
    }

    val targetScreenBg = when (gameTheme) {
        GameTheme.CLASSIC -> if (isNightUi) Color(0xFF14161B) else Color(0xFFF7F7F7)
        GameTheme.NEON -> if (amoledBlack) Color.Black else Color(0xFF090B14)
        GameTheme.SIMPLE -> if (amoledBlack) Color.Black else playerScheme.background
    }
    val targetChromeBarBg = when (gameTheme) {
        GameTheme.CLASSIC -> if (isNightUi) Color(0xFF1F232B) else Color(0xFFECECEC)
        GameTheme.NEON -> Color(0xFF111524)
        GameTheme.SIMPLE -> playerScheme.surfaceVariant.copy(alpha = 0.72f)
    }
    val targetTextPrimary = when (gameTheme) {
        GameTheme.CLASSIC -> if (isNightUi) Color(0xFFE7EAF2) else Color(0xFF2B2B2B)
        GameTheme.NEON -> Color(0xFFEAF0FF)
        GameTheme.SIMPLE -> playerScheme.onBackground
    }
    val screenBg by animateColorAsState(targetScreenBg, tween(420), label = "dino_bg")
    val chromeBarBg by animateColorAsState(targetChromeBarBg, tween(420), label = "dino_bar")
    val textPrimary by animateColorAsState(targetTextPrimary, tween(420), label = "dino_text")
    val textMuted = textPrimary.copy(alpha = 0.65f)

    val accent = when (gameTheme) {
        GameTheme.CLASSIC -> skinStyle.themeTint ?: if (isNightUi) Color(0xFFE0E5EE) else Color(0xFF424242)
        GameTheme.NEON -> playerScheme.primary
        GameTheme.SIMPLE -> playerScheme.primary
    }
    val onAccentColor = when {
        gameTheme == GameTheme.CLASSIC && !isNightUi && skinStyle.themeTint == null -> Color.White
        gameTheme == GameTheme.CLASSIC && skinStyle.themeTint == null -> Color(0xFF0A0D12)
        else -> playerScheme.onPrimary
    }

    // Surface блокирует прохождение касаний на список треков под игрой (как в Тетрисе, Шашках и Шахматах)
    // клавиатура (Desktop): Space/↑/W — прыжок, ↓/S — присесть, пока клавиша держится
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .gameKeys {
                when {
                    it.pressed(Key.Spacebar, Key.DirectionUp, Key.W) -> {
                        if (engine.status != DinoGameStatus.PAUSED) {
                            engine.pressJump()
                            statusState = engine.status
                            scoreState = engine.score
                            frameTickState.intValue++
                        }
                        true
                    }
                    it.pressed(Key.DirectionDown, Key.S) -> {
                        engine.setDucking(true)
                        true
                    }
                    it.released(Key.DirectionDown, Key.S) -> {
                        engine.setDucking(false)
                        true
                    }
                    else -> false
                }
            },
        color = screenBg
    ) {
        AdaptiveGameScaffold(
            playfieldAspectRatio = 600f / (220f * 1.35f),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            top = {
                // Верхняя панель в едином стиле со всеми остальными мини-играми
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            DinoSession.pauseAndSave(context)
                            onClose()
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть", tint = textPrimary)
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(
                            text = "Динозаврик",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (currentTrack != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp),
                                    tint = accent
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = currentTrack.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (currentTrack != null) {
                        IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(38.dp)) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Музыка",
                                tint = accent
                            )
                        }
                        IconButton(onClick = onSkipNext, modifier = Modifier.size(38.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Следующий трек",
                                tint = textMuted
                            )
                        }
                    }
                    GameMenuIconButton(
                        currentTheme = gameTheme,
                        currentSecondaryTheme = gameSecondaryTheme,
                        amoledBlack = amoledBlack,
                        onSelectTheme = onSelectGameTheme,
                        onSelectSecondaryTheme = onSelectGameSecondaryTheme,
                        tint = accent,
                        leaderboardGame = LeaderboardGame.DINO,
                        onRestart = { restartRun() },
                        restartLabel = "Заново",
                        onMenuOpened = {
                            if (engine.status == DinoGameStatus.RUNNING) {
                                engine.pause()
                                DinoSession.saveState(context)
                                statusState = engine.status
                            }
                        },
                        isPaused = statusState == DinoGameStatus.PAUSED,
                        onResume = {
                            engine.togglePause()
                            statusState = engine.status
                        }
                    )
                }

                Spacer(Modifier.height(6.dp))

                // Панель счёта + переключатель режима старта (Классика / Турбо)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(chromeBarBg)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = String.format(Locale.US, "HI %05d", highScoreState),
                            color = textMuted,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        if (showNewRecordBadge) {
                            Text(
                                text = "★ НОВЫЙ РЕКОРД",
                                color = accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    // Компактный переключатель скорости старта
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(screenBg.copy(alpha = 0.65f))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DinoSpeedMode.entries.forEach { mode ->
                            val selected = mode == speedMode
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) accent else Color.Transparent)
                                    .clickable { switchMode(mode) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                if (mode == DinoSpeedMode.TURBO) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bolt,
                                        contentDescription = null,
                                        tint = if (selected) onAccentColor else textMuted,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                                Text(
                                    text = mode.label,
                                    color = if (selected) onAccentColor else textMuted,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Text(
                        text = milestoneBlinkText ?: String.format(Locale.US, "%05d", scoreState),
                        color = if (milestoneBlinkText != null) accent else textPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp
                    )
                }

                Spacer(Modifier.height(12.dp))

            },
            controls = {

                Spacer(Modifier.height(12.dp))

                // Эргономичные аркадные кнопки управления с нулевой задержкой: Пригнуться / Прыжок
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = chromeBarBg,
                        modifier = Modifier
                            .weight(1f)
                            .height(74.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    engine.setDucking(true)
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    waitForUpOrCancellation()
                                    engine.setDucking(false)
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Пригнуться",
                                tint = textPrimary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Пригнуться", color = textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = accent,
                        modifier = Modifier
                            .weight(1f)
                            .height(74.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    if (engine.status != DinoGameStatus.PAUSED) {
                                        val evs = engine.pressJump()
                                        if (evs.contains(DinoEvent.JUMP)) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        statusState = engine.status
                                        scoreState = engine.score
                                        frameTickState.intValue++
                                    }
                                    waitForUpOrCancellation()
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowUp,
                                contentDescription = "Прыжок",
                                tint = onAccentColor,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Прыжок", color = onAccentColor, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        }
                    }
                }
            }
        ) {
            // Игровая арена Google Dino
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(DinoGameEngine.WORLD_WIDTH / (DinoGameEngine.WORLD_HEIGHT * 1.35f))
                        .clip(RoundedCornerShape(18.dp))
                        .border(
                            width = if (gameTheme == GameTheme.NEON) 1.5.dp else 1.dp,
                            color = accent.copy(alpha = 0.28f),
                            shape = RoundedCornerShape(18.dp)
                        )
                        .pointerInput(Unit) {
                            val swipeThresholdPx = 18.dp.toPx()
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val downY = down.position.y
                                var isSwipingDown = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                        ?: event.changes.firstOrNull()
                                    if (change == null || change.changedToUpIgnoreConsumed() || !change.pressed) {
                                        break
                                    }
                                    val dy = change.position.y - downY
                                    if (!isSwipingDown && dy >= swipeThresholdPx) {
                                        isSwipingDown = true
                                        engine.setDucking(true)
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } else if (isSwipingDown && dy < swipeThresholdPx * 0.3f) {
                                        engine.setDucking(false)
                                    }
                                }
                                if (isSwipingDown) {
                                    engine.setDucking(false)
                                } else if (engine.status != DinoGameStatus.PAUSED) {
                                    val evs = engine.pressJump()
                                    if (evs.contains(DinoEvent.JUMP)) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    statusState = engine.status
                                    scoreState = engine.score
                                    frameTickState.intValue++
                                }
                            }
                        }
                ) {
                    DinoPlayfieldCanvas(
                        engine = engine,
                        frameTickProvider = { frameTickState.intValue },
                        gameTheme = gameTheme,
                        playerScheme = playerScheme,
                        secondaryAccent = secondaryAccent,
                        skinStyle = skinStyle,
                        vividTheme = vividTheme,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Подсказка старта
                    if (statusState == DinoGameStatus.READY) {
                        Text(
                            text = if (speedMode == DinoSpeedMode.TURBO) {
                                "Режим Турбо • Нажмите «Прыжок» или коснитесь экрана"
                            } else {
                                "Нажмите «Прыжок» или коснитесь экрана"
                            },
                            color = textMuted,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 20.dp, start = 16.dp, end = 16.dp)
                        )
                    }

                    // Оверлей Паузы (только «Продолжить») и Конец игры
                    if (statusState == DinoGameStatus.PAUSED || statusState == DinoGameStatus.GAME_OVER) {
                        val isOver = statusState == DinoGameStatus.GAME_OVER
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(screenBg.copy(alpha = 0.80f))
                                .clickable {
                                    if (isOver) restartRun()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(16.dp)
                            ) {
                                Text(
                                    text = if (isOver) "G A M E   O V E R" else "ПАУЗА",
                                    color = accent,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 20.sp
                                )
                                Text(
                                    text = "Счёт: $scoreState  •  Рекорд (${speedMode.label}): $highScoreState",
                                    color = textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(Modifier.height(4.dp))
                                if (isOver) {
                                    Surface(
                                        shape = CircleShape,
                                        color = accent,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .clickable { restartRun() }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = "Играть снова",
                                                tint = onAccentColor,
                                                modifier = Modifier.size(26.dp)
                                            )
                                        }
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            engine.togglePause()
                                            statusState = engine.status
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = accent)
                                    ) {
                                        Text(
                                            text = "Продолжить",
                                            color = onAccentColor,
                                            fontWeight = FontWeight.Bold
                                        )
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