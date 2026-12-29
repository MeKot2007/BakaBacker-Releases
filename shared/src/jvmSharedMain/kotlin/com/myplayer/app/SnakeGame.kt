package com.myplayer.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlinx.coroutines.isActive
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

private const val SNAKE_PREFS = "baka_backer_snake_prefs"
private const val KEY_SNAKE_BEST_CLASSIC = "snake_best_classic"
private const val KEY_SNAKE_BEST_WRAP = "snake_best_wrap"
private const val KEY_SNAKE_BEST_TURBO = "snake_best_turbo"
private const val KEY_SNAKE_HAS_SAVED = "snake_has_saved"
private const val KEY_SNAKE_SAVED_MODE = "snake_saved_mode"
private const val KEY_SNAKE_SAVED_SCORE = "snake_saved_score"
private const val KEY_SNAKE_SAVED_APPLES = "snake_saved_apples"
private const val KEY_SNAKE_SAVED_DIR = "snake_saved_dir"
private const val KEY_SNAKE_SAVED_BODY = "snake_saved_body"
private const val KEY_SNAKE_SAVED_FOOD = "snake_saved_food"
private const val KEY_SNAKE_SAVED_BONUS = "snake_saved_bonus"
private const val KEY_SNAKE_SAVED_BONUS_TTL = "snake_saved_bonus_ttl"
private const val KEY_SNAKE_SAVED_PENDING_GROW = "snake_saved_pending_grow"
private const val KEY_SNAKE_SAVED_PRE_BEST = "snake_saved_pre_best"
private const val KEY_SNAKE_SAVED_ANNOUNCED = "snake_saved_announced"

enum class SnakeMode(
    val title: String,
    val baseStepSec: Float,
    val minStepSec: Float,
    val stepDecayPerApple: Float,
    val wrapWalls: Boolean,
    val bestKey: String
) {
    CLASSIC(
        title = "Классика",
        baseStepSec = 0.148f,
        minStepSec = 0.072f,
        stepDecayPerApple = 0.0022f,
        wrapWalls = false,
        bestKey = KEY_SNAKE_BEST_CLASSIC
    ),
    NO_WALLS(
        title = "Без стен",
        baseStepSec = 0.142f,
        minStepSec = 0.074f,
        stepDecayPerApple = 0.0019f,
        wrapWalls = true,
        bestKey = KEY_SNAKE_BEST_WRAP
    ),
    TURBO(
        title = "Турбо",
        baseStepSec = 0.102f,
        minStepSec = 0.056f,
        stepDecayPerApple = 0.0020f,
        wrapWalls = false,
        bestKey = KEY_SNAKE_BEST_TURBO
    )
}

enum class SnakeStatus {
    READY,
    RUNNING,
    PAUSED,
    GAME_OVER,
    VICTORY
}

enum class SnakeDirection(val dx: Int, val dy: Int) {
    UP(0, -1),
    DOWN(0, 1),
    LEFT(-1, 0),
    RIGHT(1, 0);

    fun isOpposite(other: SnakeDirection): Boolean = dx == -other.dx && dy == -other.dy
}

enum class SnakeEvent {
    TURN,
    EAT,
    EAT_GOLDEN,
    NEW_RECORD,
    GAME_OVER,
    VICTORY
}

data class SnakeCell(val x: Int, val y: Int)

data class SnakeParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    val maxLife: Float,
    val isGolden: Boolean
)

/**
 * Игровой движок Змейки с 2-шаговым буфером поворотов, плавной интерполяцией кадров,
 * временными золотыми яблоками и автосохранением.
 */
class SnakeGameEngine(
    private val random: Random = Random(System.nanoTime())
) {
    companion object {
        const val GRID_SIZE = 17
        const val GOLDEN_APPLE_INTERVAL = 5
        const val GOLDEN_APPLE_TTL_SEC = 6.5f
        const val IMPACT_SHAKE_SEC = 0.22f
    }

    var mode: SnakeMode = SnakeMode.CLASSIC
        private set
    var status: SnakeStatus = SnakeStatus.READY
        private set
    var score: Int = 0
        private set
    var highScore: Int = 0
        private set
    var applesEaten: Int = 0
        private set
    var direction: SnakeDirection = SnakeDirection.RIGHT
        private set

    // Индекс 0 — голова, последний — хвост
    val body = ArrayList<SnakeCell>(GRID_SIZE * GRID_SIZE)
    val prevBody = ArrayList<SnakeCell>(GRID_SIZE * GRID_SIZE)
    val particles = ArrayList<SnakeParticle>(48)

    var food: SnakeCell = SnakeCell(12, 8)
        private set
    var bonusFood: SnakeCell? = null
        private set
    var bonusTimerSec: Float = 0f
        private set

    var tickProgress: Float = 1f
        private set
    var elapsedSec: Float = 0f
        private set
    var impactShakeTimer: Float = 0f
        private set
    var newRecordBannerTimer: Float = 0f
        private set

    val hasActiveDecayEffects: Boolean
        get() = impactShakeTimer > 0f || particles.isNotEmpty()

    private val inputQueue = ArrayDeque<SnakeDirection>(2)
    private var stepAccumSec: Float = 0f
    private var pendingGrowth: Int = 0
    private var preRunBest: Int = 0
    private var announcedNewRecord: Boolean = false

    init {
        resetInternal(SnakeStatus.READY)
    }

    fun currentStepIntervalSec(): Float {
        val raw = mode.baseStepSec - applesEaten * mode.stepDecayPerApple
        return raw.coerceIn(mode.minStepSec, mode.baseStepSec)
    }

    fun setMode(newMode: SnakeMode, savedBest: Int) {
        mode = newMode
        highScore = max(0, savedBest)
        resetInternal(SnakeStatus.READY)
    }

    fun restart(savedBest: Int = highScore) {
        highScore = max(highScore, savedBest)
        resetInternal(SnakeStatus.RUNNING)
    }

    fun togglePause() {
        when (status) {
            SnakeStatus.RUNNING -> status = SnakeStatus.PAUSED
            SnakeStatus.PAUSED -> status = SnakeStatus.RUNNING
            SnakeStatus.READY -> {
                preRunBest = highScore
                announcedNewRecord = false
                status = SnakeStatus.RUNNING
            }
            else -> Unit
        }
    }

    fun pause() {
        if (status == SnakeStatus.RUNNING) {
            status = SnakeStatus.PAUSED
        }
    }

    /**
     * Постановка поворота в 2-шаговый буфер: позволяет мгновенно делать U-развороты
     * (например, Вверх -> Влево за долю секунды) без случайного самоубийства.
     */
    fun queueDirection(next: SnakeDirection): Boolean {
        if (status == SnakeStatus.PAUSED || status == SnakeStatus.GAME_OVER || status == SnakeStatus.VICTORY) {
            return false
        }
        if (status == SnakeStatus.READY) {
            // Запускаем игру сразу первым свайпом/кнопкой, если не пытаемся пойти назад в собственный хвост
            if (next.isOpposite(direction)) return false
            preRunBest = highScore
            announcedNewRecord = false
            status = SnakeStatus.RUNNING
            if (next != direction) {
                inputQueue.clear()
                inputQueue.addLast(next)
            }
            return true
        }

        val referenceDir = inputQueue.lastOrNull() ?: direction
        if (next == referenceDir || next.isOpposite(referenceDir)) return false

        if (inputQueue.size >= 2) {
            inputQueue.removeLast()
        }
        inputQueue.addLast(next)
        return true
    }

    fun step(rawDt: Float): List<SnakeEvent> {
        val dt = rawDt.coerceIn(0f, 0.05f)
        val events = ArrayList<SnakeEvent>(3)
        elapsedSec += dt

        if (impactShakeTimer > 0f) impactShakeTimer = max(0f, impactShakeTimer - dt)
        if (newRecordBannerTimer > 0f) newRecordBannerTimer = max(0f, newRecordBannerTimer - dt)
        updateParticles(dt)

        if (status != SnakeStatus.RUNNING) {
            return events
        }

        // Таймер золотого яблока
        if (bonusFood != null) {
            bonusTimerSec -= dt
            if (bonusTimerSec <= 0f) {
                bonusFood = null
                bonusTimerSec = 0f
            }
        }

        val stepInterval = currentStepIntervalSec()
        stepAccumSec += dt

        var guard = 0
        while (stepAccumSec >= stepInterval && status == SnakeStatus.RUNNING && guard < 3) {
            stepAccumSec -= stepInterval
            advanceGridTick(events)
            guard++
        }

        tickProgress = if (status == SnakeStatus.RUNNING) {
            (stepAccumSec / currentStepIntervalSec()).coerceIn(0f, 1f)
        } else {
            1f
        }

        return events
    }

    private fun advanceGridTick(events: MutableList<SnakeEvent>) {
        if (inputQueue.isNotEmpty()) {
            val nextDir = inputQueue.removeFirst()
            if (!nextDir.isOpposite(direction)) {
                direction = nextDir
            }
        }

        val head = body.first()
        var nx = head.x + direction.dx
        var ny = head.y + direction.dy

        if (mode.wrapWalls) {
            nx = (nx + GRID_SIZE) % GRID_SIZE
            ny = (ny + GRID_SIZE) % GRID_SIZE
        } else if (nx !in 0 until GRID_SIZE || ny !in 0 until GRID_SIZE) {
            triggerGameOver(events)
            return
        }

        val nextHead = SnakeCell(nx, ny)
        val ateRegular = nextHead == food
        val ateBonus = bonusFood != null && nextHead == bonusFood
        val willGrow = ateRegular || ateBonus || pendingGrowth > 0

        // Хвост освобождается на этом же шаге, если змейка не растёт — проверять его как препятствие нельзя
        val checkCount = if (willGrow) body.size else (body.size - 1).coerceAtLeast(0)
        for (i in 0 until checkCount) {
            if (body[i] == nextHead) {
                triggerGameOver(events)
                return
            }
        }

        // Сохраняем предыдущее положение для плавной 60fps-интерполяции
        prevBody.clear()
        prevBody.addAll(body)

        body.add(0, nextHead)
        if (ateRegular) {
            applesEaten++
            score += 1
            spawnParticles(nextHead.x + 0.5f, nextHead.y + 0.5f, count = 10, isGolden = false)
            events.add(SnakeEvent.EAT)
            checkNewRecord(events)
            if (applesEaten % GOLDEN_APPLE_INTERVAL == 0 && bonusFood == null) {
                spawnBonusFood()
            }
            if (!spawnRegularFood()) {
                status = SnakeStatus.VICTORY
                highScore = max(highScore, score)
                events.add(SnakeEvent.VICTORY)
                return
            }
        } else if (ateBonus) {
            bonusFood = null
            bonusTimerSec = 0f
            score += 3
            pendingGrowth += 1 // Золотое яблоко даёт +2 к длине (1 сейчас + 1 на след. тике) и +3 очка
            spawnParticles(nextHead.x + 0.5f, nextHead.y + 0.5f, count = 16, isGolden = true)
            events.add(SnakeEvent.EAT_GOLDEN)
            checkNewRecord(events)
            if (body.size >= GRID_SIZE * GRID_SIZE) {
                status = SnakeStatus.VICTORY
                highScore = max(highScore, score)
                events.add(SnakeEvent.VICTORY)
                return
            }
        } else if (pendingGrowth > 0) {
            pendingGrowth--
        } else {
            body.removeAt(body.lastIndex)
        }
    }

    private fun checkNewRecord(events: MutableList<SnakeEvent>) {
        if (score > highScore) {
            highScore = score
        }
        if (preRunBest > 0 && score > preRunBest && !announcedNewRecord) {
            announcedNewRecord = true
            newRecordBannerTimer = 2.2f
            events.add(SnakeEvent.NEW_RECORD)
        }
    }

    private fun triggerGameOver(events: MutableList<SnakeEvent>) {
        status = SnakeStatus.GAME_OVER
        impactShakeTimer = IMPACT_SHAKE_SEC
        highScore = max(highScore, score)
        val head = body.firstOrNull()
        if (head != null) {
            spawnParticles(head.x + 0.5f, head.y + 0.5f, count = 14, isGolden = false)
        }
        events.add(SnakeEvent.GAME_OVER)
    }

    private fun spawnRegularFood(): Boolean {
        val free = collectFreeCells(excludeBonus = true)
        if (free.isEmpty()) return false
        food = free[random.nextInt(free.size)]
        return true
    }

    private fun spawnBonusFood() {
        val free = collectFreeCells(excludeBonus = false).filter { it != food }
        if (free.isEmpty()) return
        bonusFood = free[random.nextInt(free.size)]
        bonusTimerSec = GOLDEN_APPLE_TTL_SEC
    }

    private fun collectFreeCells(excludeBonus: Boolean): List<SnakeCell> {
        val occupied = HashSet<SnakeCell>(body.size + 2)
        occupied.addAll(body)
        if (excludeBonus) bonusFood?.let { occupied.add(it) }
        val free = ArrayList<SnakeCell>((GRID_SIZE * GRID_SIZE - occupied.size).coerceAtLeast(0))
        for (y in 0 until GRID_SIZE) {
            for (x in 0 until GRID_SIZE) {
                val cell = SnakeCell(x, y)
                if (cell !in occupied) free.add(cell)
            }
        }
        return free
    }

    private fun spawnParticles(cx: Float, cy: Float, count: Int, isGolden: Boolean) {
        repeat(count) {
            if (particles.size >= 44) particles.removeAt(0)
            val ang = random.nextFloat() * 2f * PI.toFloat()
            val spd = 1.6f + random.nextFloat() * 3.8f
            val maxL = 0.28f + random.nextFloat() * 0.26f
            particles.add(
                SnakeParticle(
                    x = cx,
                    y = cy,
                    vx = cos(ang) * spd,
                    vy = sin(ang) * spd,
                    life = maxL,
                    maxLife = maxL,
                    isGolden = isGolden
                )
            )
        }
    }

    private fun updateParticles(dt: Float) {
        for (i in particles.indices.reversed()) {
            val p = particles[i]
            p.life -= dt
            if (p.life <= 0f) {
                particles.removeAt(i)
            } else {
                p.x += p.vx * dt
                p.y += p.vy * dt
                p.vx *= (1f - 2.6f * dt).coerceAtLeast(0.4f)
                p.vy *= (1f - 2.6f * dt).coerceAtLeast(0.4f)
            }
        }
    }

    private fun resetInternal(targetStatus: SnakeStatus) {
        status = targetStatus
        score = 0
        applesEaten = 0
        preRunBest = highScore
        announcedNewRecord = false
        direction = SnakeDirection.RIGHT
        inputQueue.clear()
        stepAccumSec = 0f
        tickProgress = 1f
        pendingGrowth = 0
        impactShakeTimer = 0f
        newRecordBannerTimer = 0f
        bonusFood = null
        bonusTimerSec = 0f
        particles.clear()

        val cy = GRID_SIZE / 2
        body.clear()
        body.add(SnakeCell(6, cy))
        body.add(SnakeCell(5, cy))
        body.add(SnakeCell(4, cy))
        body.add(SnakeCell(3, cy))
        prevBody.clear()
        prevBody.addAll(body)

        food = SnakeCell(12, cy)
    }

    fun saveToPrefs(prefs: SharedPreferences) {
        val editor = prefs.edit()
        val prevBest = prefs.getInt(mode.bestKey, 0)
        if (highScore > prevBest) {
            editor.putInt(mode.bestKey, highScore)
        }
        editor.putString(KEY_SNAKE_SAVED_MODE, mode.name)

        val hasActive = (status == SnakeStatus.RUNNING || status == SnakeStatus.PAUSED) &&
                (score > 0 || body.firstOrNull() != SnakeCell(6, GRID_SIZE / 2))
        if (!hasActive) {
            editor.putBoolean(KEY_SNAKE_HAS_SAVED, false).apply()
            return
        }

        val bodyEncoded = body.joinToString(";") { "${it.x}:${it.y}" }
        val bonusEncoded = bonusFood?.let { "${it.x}:${it.y}" }.orEmpty()
        editor
            .putBoolean(KEY_SNAKE_HAS_SAVED, true)
            .putInt(KEY_SNAKE_SAVED_SCORE, score)
            .putInt(KEY_SNAKE_SAVED_APPLES, applesEaten)
            .putString(KEY_SNAKE_SAVED_DIR, direction.name)
            .putString(KEY_SNAKE_SAVED_BODY, bodyEncoded)
            .putString(KEY_SNAKE_SAVED_FOOD, "${food.x}:${food.y}")
            .putString(KEY_SNAKE_SAVED_BONUS, bonusEncoded)
            .putFloat(KEY_SNAKE_SAVED_BONUS_TTL, bonusTimerSec)
            .putInt(KEY_SNAKE_SAVED_PENDING_GROW, pendingGrowth)
            .putInt(KEY_SNAKE_SAVED_PRE_BEST, preRunBest)
            .putBoolean(KEY_SNAKE_SAVED_ANNOUNCED, announcedNewRecord)
            .apply()
    }

    fun clearSavedRun(prefs: SharedPreferences) {
        prefs.edit().putBoolean(KEY_SNAKE_HAS_SAVED, false).apply()
    }

    fun restoreFromPrefs(prefs: SharedPreferences): Boolean {
        val modeName = prefs.getString(KEY_SNAKE_SAVED_MODE, SnakeMode.CLASSIC.name)
        val restoredMode = SnakeMode.entries.firstOrNull { it.name == modeName } ?: SnakeMode.CLASSIC
        val savedBest = prefs.getInt(restoredMode.bestKey, 0)
        mode = restoredMode
        highScore = max(0, savedBest)

        if (!prefs.getBoolean(KEY_SNAKE_HAS_SAVED, false)) {
            resetInternal(SnakeStatus.READY)
            return false
        }

        return runCatching {
            fun parseCell(raw: String?): SnakeCell? {
                if (raw.isNullOrBlank()) return null
                val p = raw.split(":")
                if (p.size != 2) return null
                val x = p[0].toIntOrNull() ?: return null
                val y = p[1].toIntOrNull() ?: return null
                return if (x in 0 until GRID_SIZE && y in 0 until GRID_SIZE) SnakeCell(x, y) else null
            }

            val parsedBody = prefs.getString(KEY_SNAKE_SAVED_BODY, "").orEmpty()
                .split(";")
                .mapNotNull(::parseCell)
            val parsedFood = parseCell(prefs.getString(KEY_SNAKE_SAVED_FOOD, null))
            val parsedDir = SnakeDirection.entries.firstOrNull {
                it.name == prefs.getString(KEY_SNAKE_SAVED_DIR, null)
            }
            if (parsedBody.size < 3 || parsedFood == null || parsedDir == null) {
                resetInternal(SnakeStatus.READY)
                clearSavedRun(prefs)
                return false
            }

            resetInternal(SnakeStatus.PAUSED)
            body.clear()
            body.addAll(parsedBody)
            prevBody.clear()
            prevBody.addAll(parsedBody)
            food = parsedFood
            direction = parsedDir
            bonusFood = parseCell(prefs.getString(KEY_SNAKE_SAVED_BONUS, null))
            bonusTimerSec = prefs.getFloat(KEY_SNAKE_SAVED_BONUS_TTL, 0f).coerceIn(0f, GOLDEN_APPLE_TTL_SEC)
            if (bonusFood != null && bonusTimerSec <= 0f) bonusFood = null
            score = prefs.getInt(KEY_SNAKE_SAVED_SCORE, 0).coerceAtLeast(0)
            applesEaten = prefs.getInt(KEY_SNAKE_SAVED_APPLES, 0).coerceAtLeast(0)
            pendingGrowth = prefs.getInt(KEY_SNAKE_SAVED_PENDING_GROW, 0).coerceAtLeast(0)
            highScore = max(savedBest, score)
            preRunBest = prefs.getInt(KEY_SNAKE_SAVED_PRE_BEST, savedBest).coerceAtLeast(0)
            announcedNewRecord = prefs.getBoolean(KEY_SNAKE_SAVED_ANNOUNCED, false)
            true
        }.getOrElse {
            resetInternal(SnakeStatus.READY)
            clearSavedRun(prefs)
            false
        }
    }
}

internal object SnakeSession {
    private var engine: SnakeGameEngine? = null

    fun getOrCreate(context: Context): SnakeGameEngine {
        return engine ?: SnakeGameEngine().also { created ->
            val prefs = context.applicationContext.getSharedPreferences(SNAKE_PREFS, Context.MODE_PRIVATE)
            created.restoreFromPrefs(prefs)
            engine = created
        }
    }

    fun pauseAndSave(context: Context) {
        val cur = engine ?: return
        cur.pause()
        val prefs = context.applicationContext.getSharedPreferences(SNAKE_PREFS, Context.MODE_PRIVATE)
        cur.saveToPrefs(prefs)
        GlobalLeaderboardManager.submitScore(context, LeaderboardGame.SNAKE, cur.highScore, cur.mode.title)
    }

    fun saveState(context: Context) {
        val cur = engine ?: return
        val prefs = context.applicationContext.getSharedPreferences(SNAKE_PREFS, Context.MODE_PRIVATE)
        cur.saveToPrefs(prefs)
        GlobalLeaderboardManager.submitScore(context, LeaderboardGame.SNAKE, cur.highScore, cur.mode.title)
    }
}

private data class SnakeBoardPalette(
    val screenBg: Color,
    val barBg: Color,
    val boardCellA: Color,
    val boardCellB: Color,
    val borderColor: Color,
    val snakeHead: Color,
    val snakeTail: Color,
    val snakeEyeBg: Color,
    val snakePupil: Color,
    val foodColor: Color,
    val goldenColor: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val accent: Color,
    val onAccent: Color,
    val isNeonGlow: Boolean
)

private fun buildSnakePalette(
    gameTheme: GameTheme,
    appTheme: AppTheme,
    amoledBlack: Boolean,
    secondaryTheme: AppTheme,
    vividTheme: Boolean
): SnakeBoardPalette {
    val scheme = appThemeColorScheme(appTheme, amoledBlack, vividTheme)
    val secAccent = secondaryTheme.previewAccentFor(amoledBlack, vividTheme)
    val isDark = !appTheme.isLight || amoledBlack

    return when (gameTheme) {
        GameTheme.CLASSIC -> if (vividTheme) {
            SnakeBoardPalette(
                screenBg = if (amoledBlack) Color.Black else Color(0xFF09160E),
                barBg = if (amoledBlack) Color(0xFF0A140D) else Color(0xFF102418),
                boardCellA = Color(0xFF122B1C),
                boardCellB = Color(0xFF0E2216),
                borderColor = Color(0xFF00FF44).copy(alpha = 0.75f),
                snakeHead = Color(0xFF00FF44),
                snakeTail = Color(0xFF00B832),
                snakeEyeBg = Color.White,
                snakePupil = Color(0xFF041208),
                foodColor = Color(0xFFFF0022),
                goldenColor = Color(0xFFFFEA00),
                textPrimary = Color(0xFFE9FFF0),
                textMuted = Color(0xFF88C99D),
                accent = Color(0xFF00FF44),
                onAccent = Color(0xFF001C07),
                isNeonGlow = true
            )
        } else {
            SnakeBoardPalette(
                screenBg = if (amoledBlack) Color.Black else Color(0xFF101814),
                barBg = if (amoledBlack) Color(0xFF0E1410) else Color(0xFF18251E),
                boardCellA = Color(0xFF1A2A20),
                boardCellB = Color(0xFF16241B),
                borderColor = Color(0xFF4ADE80).copy(alpha = 0.45f),
                snakeHead = Color(0xFF4ADE80),
                snakeTail = Color(0xFF16A34A),
                snakeEyeBg = Color.White,
                snakePupil = Color(0xFF0A140D),
                foodColor = Color(0xFFFF4D5A),
                goldenColor = Color(0xFFFFD54F),
                textPrimary = Color(0xFFECFDF3),
                textMuted = Color(0xFF94B5A0),
                accent = Color(0xFF4ADE80),
                onAccent = Color(0xFF05200E),
                isNeonGlow = false
            )
        }
        GameTheme.NEON -> SnakeBoardPalette(
            screenBg = if (amoledBlack) Color.Black else Color(0xFF080A14),
            barBg = Color(0xFF111526),
            boardCellA = Color(0xFF0D1120),
            boardCellB = Color(0xFF0A0E1B),
            borderColor = scheme.primary.copy(alpha = if (vividTheme) 0.80f else 0.55f),
            snakeHead = scheme.primary,
            snakeTail = lerp(scheme.primary, secAccent, if (vividTheme) 0.62f else 0.55f),
            snakeEyeBg = Color.White,
            snakePupil = Color(0xFF080A14),
            foodColor = secAccent,
            goldenColor = Color(0xFFFFEA00),
            textPrimary = Color(0xFFEAF0FF),
            textMuted = Color(0xFF919DBB),
            accent = scheme.primary,
            onAccent = scheme.onPrimary,
            isNeonGlow = true
        )
        GameTheme.SIMPLE -> SnakeBoardPalette(
            screenBg = if (amoledBlack) Color.Black else scheme.background,
            barBg = scheme.surface,
            boardCellA = scheme.surface,
            boardCellB = lerp(scheme.surface, scheme.surfaceVariant, 0.55f),
            borderColor = scheme.primary.copy(alpha = if (vividTheme) 0.60f else 0.32f),
            snakeHead = scheme.primary,
            snakeTail = lerp(scheme.primary, if (vividTheme) secAccent else scheme.surfaceVariant, 0.38f),
            snakeEyeBg = if (isDark) Color.White else Color.White,
            snakePupil = if (isDark) Color(0xFF0B0D12) else Color(0xFF18181B),
            foodColor = secAccent,
            goldenColor = if (vividTheme) Color(0xFFFFEA00) else Color(0xFFF5C518),
            textPrimary = scheme.onBackground,
            textMuted = scheme.onSurfaceVariant,
            accent = scheme.primary,
            onAccent = scheme.onPrimary,
            isNeonGlow = vividTheme
        )
    }
}

@Composable
private fun SnakeBoardCanvas(
    engine: SnakeGameEngine,
    frameTickProvider: () -> Int,
    palette: SnakeBoardPalette,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        @Suppress("UNUSED_EXPRESSION")
        frameTickProvider()

        val grid = SnakeGameEngine.GRID_SIZE
        val cellPx = size.width / grid.toFloat()
        val shakeFrac = (engine.impactShakeTimer / SnakeGameEngine.IMPACT_SHAKE_SEC).coerceIn(0f, 1f)
        val shakeX = if (shakeFrac > 0f) sin(engine.elapsedSec * 92f) * 5.dp.toPx() * shakeFrac else 0f
        val shakeY = if (shakeFrac > 0f) cos(engine.elapsedSec * 78f) * 4.dp.toPx() * shakeFrac else 0f

        withTransform({
            if (shakeX != 0f || shakeY != 0f) translate(shakeX, shakeY)
        }) {
            // 1. Шахматная сетка поля
            for (y in 0 until grid) {
                for (x in 0 until grid) {
                    val bg = if ((x + y) % 2 == 0) palette.boardCellA else palette.boardCellB
                    drawRect(
                        color = bg,
                        topLeft = Offset(x * cellPx, y * cellPx),
                        size = Size(cellPx + 0.5f, cellPx + 0.5f)
                    )
                }
            }

            // 2. Обычное яблоко с пульсацией
            val foodPulse = 1f + 0.08f * sin(engine.elapsedSec * 6.5f)
            drawApple(
                cx = (engine.food.x + 0.5f) * cellPx,
                cy = (engine.food.y + 0.5f) * cellPx,
                radius = cellPx * 0.34f * foodPulse,
                color = palette.foodColor,
                glow = palette.isNeonGlow
            )

            // 3. Золотое бонус-яблоко с убывающим кольцом таймера
            engine.bonusFood?.let { bonus ->
                val bx = (bonus.x + 0.5f) * cellPx
                val by = (bonus.y + 0.5f) * cellPx
                val ratio = (engine.bonusTimerSec / SnakeGameEngine.GOLDEN_APPLE_TTL_SEC).coerceIn(0f, 1f)
                val bPulse = 1f + 0.11f * sin(engine.elapsedSec * 10f)
                drawArc(
                    color = palette.goldenColor.copy(alpha = 0.85f),
                    startAngle = -90f,
                    sweepAngle = 360f * ratio,
                    useCenter = false,
                    topLeft = Offset(bx - cellPx * 0.46f, by - cellPx * 0.46f),
                    size = Size(cellPx * 0.92f, cellPx * 0.92f),
                    style = Stroke(width = (cellPx * 0.10f).coerceAtLeast(2f), cap = StrokeCap.Round)
                )
                drawApple(
                    cx = bx,
                    cy = by,
                    radius = cellPx * 0.33f * bPulse,
                    color = palette.goldenColor,
                    glow = true
                )
            }

            // 4. Плавная отрисовка змейки с интерполяцией каждого сегмента
            val body = engine.body
            val prev = engine.prevBody
            val t = engine.tickProgress.coerceIn(0f, 1f)
            if (body.isNotEmpty()) {
                val points = ArrayList<Offset>(body.size)
                for (i in body.indices) {
                    val cur = body[i]
                    val old = prev.getOrNull(i) ?: cur
                    val interpX: Float
                    val interpY: Float
                    if (abs(cur.x - old.x) <= 1 && abs(cur.y - old.y) <= 1) {
                        interpX = old.x + (cur.x - old.x) * t
                        interpY = old.y + (cur.y - old.y) * t
                    } else {
                        // При телепорте через край не тянем сегмент через всё поле
                        interpX = cur.x.toFloat()
                        interpY = cur.y.toFloat()
                    }
                    points.add(Offset((interpX + 0.5f) * cellPx, (interpY + 0.5f) * cellPx))
                }

                // Соединительные звенья от хвоста к голове
                val lastIdx = (points.size - 1).coerceAtLeast(1)
                for (i in points.lastIndex downTo 1) {
                    val a = points[i]
                    val b = points[i - 1]
                    val dist = abs(a.x - b.x) + abs(a.y - b.y)
                    val frac = i.toFloat() / lastIdx.toFloat()
                    val segColor = lerp(palette.snakeHead, palette.snakeTail, frac)
                    val width = cellPx * (0.76f - frac * 0.22f)

                    if (dist <= cellPx * 1.6f) {
                        if (palette.isNeonGlow) {
                            drawLine(
                                color = segColor.copy(alpha = 0.26f),
                                start = a,
                                end = b,
                                strokeWidth = width * 1.38f,
                                cap = StrokeCap.Round
                            )
                        }
                        drawLine(
                            color = segColor,
                            start = a,
                            end = b,
                            strokeWidth = width,
                            cap = StrokeCap.Round
                        )
                    } else {
                        drawCircle(color = segColor, radius = width * 0.5f, center = a)
                    }
                }

                // Голова змейки с глазами, смотрящими в сторону движения
                val headCenter = points.first()
                val headR = cellPx * 0.42f
                if (palette.isNeonGlow) {
                    drawCircle(
                        color = palette.snakeHead.copy(alpha = 0.30f),
                        radius = headR * 1.42f,
                        center = headCenter
                    )
                }
                drawCircle(
                    color = palette.snakeHead,
                    radius = headR,
                    center = headCenter
                )

                val dir = engine.direction
                val forwardX = dir.dx.toFloat()
                val forwardY = dir.dy.toFloat()
                val perpX = -forwardY
                val perpY = forwardX
                val eyeForward = cellPx * 0.14f
                val eyeSpread = cellPx * 0.17f
                val eyeR = cellPx * 0.115f
                val pupilR = eyeR * 0.55f

                for (side in intArrayOf(-1, 1)) {
                    val ex = headCenter.x + forwardX * eyeForward + perpX * eyeSpread * side
                    val ey = headCenter.y + forwardY * eyeForward + perpY * eyeSpread * side
                    drawCircle(color = palette.snakeEyeBg, radius = eyeR, center = Offset(ex, ey))
                    if (engine.status == SnakeStatus.GAME_OVER) {
                        // Крестики-глаза при проигрыше
                        val d = eyeR * 0.58f
                        drawLine(palette.snakePupil, Offset(ex - d, ey - d), Offset(ex + d, ey + d), strokeWidth = 2f)
                        drawLine(palette.snakePupil, Offset(ex + d, ey - d), Offset(ex - d, ey + d), strokeWidth = 2f)
                    } else {
                        drawCircle(
                            color = palette.snakePupil,
                            radius = pupilR,
                            center = Offset(ex + forwardX * eyeR * 0.28f, ey + forwardY * eyeR * 0.28f)
                        )
                    }
                }
            }

            // 5. Частицы от съеденных яблок
            for (pt in engine.particles) {
                val alpha = (pt.life / pt.maxLife.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                val col = if (pt.isGolden) palette.goldenColor else palette.foodColor
                drawCircle(
                    color = col.copy(alpha = alpha * 0.9f),
                    radius = cellPx * (0.09f + 0.10f * alpha),
                    center = Offset(pt.x * cellPx, pt.y * cellPx)
                )
            }
        }
    }
}

private fun DrawScope.drawApple(
    cx: Float,
    cy: Float,
    radius: Float,
    color: Color,
    glow: Boolean
) {
    if (glow) {
        drawCircle(
            color = color.copy(alpha = 0.28f),
            radius = radius * 1.55f,
            center = Offset(cx, cy)
        )
    }
    drawCircle(color = color, radius = radius, center = Offset(cx, cy))
    // Светлый блик на яблоке
    drawCircle(
        color = Color.White.copy(alpha = 0.50f),
        radius = radius * 0.28f,
        center = Offset(cx - radius * 0.30f, cy - radius * 0.30f)
    )
    // Небольшой листик сверху
    drawRoundRect(
        color = Color(0xFF4ADE80),
        topLeft = Offset(cx - radius * 0.08f, cy - radius * 1.18f),
        size = Size(radius * 0.42f, radius * 0.26f),
        cornerRadius = CornerRadius(radius * 0.2f, radius * 0.2f)
    )
}

@Composable
fun SnakeScreen(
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
        context.getSharedPreferences(SNAKE_PREFS, Context.MODE_PRIVATE)
    }
    val palette = remember(gameTheme, appTheme, amoledBlack, gameSecondaryTheme, vividTheme) {
        buildSnakePalette(gameTheme, appTheme, amoledBlack, gameSecondaryTheme, vividTheme)
    }

    val engine = remember { SnakeSession.getOrCreate(context) }

    var modeState by remember { mutableStateOf(engine.mode) }
    var statusState by remember { mutableStateOf(engine.status) }
    var scoreState by remember { mutableIntStateOf(engine.score) }
    var highScoreState by remember { mutableIntStateOf(engine.highScore) }
    var showNewRecordBadge by remember { mutableStateOf(false) }
    val frameTickState = remember { mutableIntStateOf(0) }

    fun saveHighScore(mode: SnakeMode, value: Int) {
        val prev = prefs.getInt(mode.bestKey, 0)
        if (value > prev) {
            prefs.edit().putInt(mode.bestKey, value).apply()
        }
    }

    fun switchMode(nextMode: SnakeMode) {
        if (nextMode == modeState && statusState == SnakeStatus.READY) return
        saveHighScore(modeState, engine.highScore)
        val savedBest = prefs.getInt(nextMode.bestKey, 0)
        engine.setMode(nextMode, savedBest)
        SnakeSession.saveState(context)
        modeState = nextMode
        statusState = engine.status
        scoreState = engine.score
        highScoreState = engine.highScore
        showNewRecordBadge = false
        frameTickState.intValue++
    }

    fun restartRun() {
        engine.restart()
        engine.clearSavedRun(prefs)
        statusState = engine.status
        scoreState = engine.score
        highScoreState = engine.highScore
        showNewRecordBadge = false
        frameTickState.intValue++
    }

    fun sendDirection(dir: SnakeDirection) {
        if (engine.queueDirection(dir)) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            statusState = engine.status
            frameTickState.intValue++
        }
    }

    val lifecycleOwner: LifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, engine) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                SnakeSession.pauseAndSave(context)
                statusState = engine.status
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            SnakeSession.pauseAndSave(context)
        }
    }

    // 60 FPS игровой цикл только во время бега или короткого затухания частиц после удара
    LaunchedEffect(statusState, modeState) {
        when (statusState) {
            SnakeStatus.PAUSED, SnakeStatus.READY -> return@LaunchedEffect
            SnakeStatus.GAME_OVER, SnakeStatus.VICTORY -> {
                var lastNanos = 0L
                while (isActive && engine.hasActiveDecayEffects) {
                    withFrameNanos { nanos ->
                        if (lastNanos == 0L) lastNanos = nanos
                        val dt = (nanos - lastNanos) / 1_000_000_000f
                        lastNanos = nanos
                        engine.step(dt)
                        frameTickState.intValue++
                    }
                }
            }
            SnakeStatus.RUNNING -> {
                var lastNanos = 0L
                while (isActive) {
                    withFrameNanos { nanos ->
                        if (lastNanos == 0L) lastNanos = nanos
                        val dt = (nanos - lastNanos) / 1_000_000_000f
                        lastNanos = nanos

                        val events = engine.step(dt)
                        for (ev in events) {
                            when (ev) {
                                SnakeEvent.EAT -> haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                SnakeEvent.EAT_GOLDEN, SnakeEvent.NEW_RECORD -> haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                SnakeEvent.GAME_OVER, SnakeEvent.VICTORY -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    saveHighScore(engine.mode, engine.highScore)
                                    engine.clearSavedRun(prefs)
                                }
                                SnakeEvent.TURN -> Unit
                            }
                        }

                        if (statusState != engine.status) statusState = engine.status
                        if (scoreState != engine.score) scoreState = engine.score
                        if (highScoreState != engine.highScore) highScoreState = engine.highScore
                        val recNow = engine.newRecordBannerTimer > 0f
                        if (showNewRecordBadge != recNow) showNewRecordBadge = recNow
                        frameTickState.intValue++
                    }
                }
            }
        }
    }

    // клавиатура (Desktop): WASD/стрелки — поворот (очередь до двух поворотов не даёт врезаться
    // при быстрой смене направления), Space/Enter/P — пауза, R — заново
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .gameKeys {
                when {
                    it.pressed(Key.W, Key.DirectionUp) -> {
                        sendDirection(SnakeDirection.UP)
                        true
                    }
                    it.pressed(Key.S, Key.DirectionDown) -> {
                        sendDirection(SnakeDirection.DOWN)
                        true
                    }
                    it.pressed(Key.A, Key.DirectionLeft) -> {
                        sendDirection(SnakeDirection.LEFT)
                        true
                    }
                    it.pressed(Key.D, Key.DirectionRight) -> {
                        sendDirection(SnakeDirection.RIGHT)
                        true
                    }
                    it.pressed(Key.Spacebar, Key.Enter, Key.P) -> {
                        if (engine.status == SnakeStatus.GAME_OVER || engine.status == SnakeStatus.VICTORY) {
                            restartRun()
                        } else {
                            engine.togglePause()
                            statusState = engine.status
                            frameTickState.intValue++
                        }
                        true
                    }
                    it.pressed(Key.R) -> {
                        if (engine.status == SnakeStatus.GAME_OVER || engine.status == SnakeStatus.VICTORY) restartRun()
                        true
                    }
                    else -> false
                }
            },
        color = palette.screenBg
    ) {
        AdaptiveGameScaffold(
            playfieldAspectRatio = 1f,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            top = {
                // Верхняя панель в едином стиле со всеми играми
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            SnakeSession.pauseAndSave(context)
                            onClose()
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть", tint = palette.textPrimary)
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(
                            text = "Змейка",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (currentTrack != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp),
                                    tint = palette.accent
                                )
                                Spacer(Modifier.width(4.dp))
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
                        IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(38.dp)) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Музыка",
                                tint = palette.accent
                            )
                        }
                        IconButton(onClick = onSkipNext, modifier = Modifier.size(38.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Следующий трек",
                                tint = palette.textMuted
                            )
                        }
                    }
                    GameMenuIconButton(
                        currentTheme = gameTheme,
                        currentSecondaryTheme = gameSecondaryTheme,
                        amoledBlack = amoledBlack,
                        onSelectTheme = onSelectGameTheme,
                        onSelectSecondaryTheme = onSelectGameSecondaryTheme,
                        tint = palette.accent,
                        leaderboardGame = LeaderboardGame.SNAKE,
                        onRestart = { restartRun() },
                        restartLabel = "Новая игра",
                        onMenuOpened = {
                            if (engine.status == SnakeStatus.RUNNING) {
                                engine.pause()
                                SnakeSession.saveState(context)
                                statusState = engine.status
                            }
                        },
                        isPaused = statusState == SnakeStatus.PAUSED,
                        onResume = {
                            engine.togglePause()
                            statusState = engine.status
                        }
                    )
                }

                Spacer(Modifier.height(4.dp))

                // Переключатель режимов: Классика / Без стен / Турбо
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.barBg)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SnakeMode.entries.forEach { m ->
                        val selected = m == modeState
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (selected) palette.accent else Color.Transparent)
                                .clickable { switchMode(m) }
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (m == SnakeMode.TURBO) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = null,
                                    tint = if (selected) palette.onAccent else palette.textMuted,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(Modifier.width(2.dp))
                            }
                            Text(
                                text = m.title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) palette.onAccent else palette.textMuted,
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Счёт и рекорд
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.barBg)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.EmojiEvents,
                            contentDescription = null,
                            tint = palette.goldenColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = String.format(Locale.US, "%03d", highScoreState),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = palette.textMuted
                        )
                    }

                    if (showNewRecordBadge) {
                        Text(
                            text = "★ НОВЫЙ РЕКОРД",
                            color = palette.goldenColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    } else {
                        Text(
                            text = "Длина: ${engine.body.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textMuted
                        )
                    }

                    Text(
                        text = String.format(Locale.US, "%03d", scoreState),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        color = palette.accent
                    )
                }

                Spacer(Modifier.height(8.dp))

            },
        ) {
            // Игровая зона (поле + крестовина) с отзывчивым свайп-управлением по всей области
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        val firstThresholdPx = 16.dp.toPx()
                        val turnThresholdPx = 18.dp.toPx()
                        val anchorFollowPx = 8.dp.toPx()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = true)
                            var anchorX = down.position.x
                            var anchorY = down.position.y
                            var lastSwipeDir: SnakeDirection? = null
                            var swipedAny = false

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                if (change == null || change.changedToUpIgnoreConsumed() || !change.pressed) {
                                    break
                                }
                                if (change.isConsumed) continue

                                val dx = change.position.x - anchorX
                                val dy = change.position.y - anchorY
                                val absDx = abs(dx)
                                val absDy = abs(dy)
                                val threshold = if (lastSwipeDir == null) firstThresholdPx else turnThresholdPx

                                // Определяем преобладающую ось с небольшим запасом против диагонального дрожания
                                val detectedDir = when {
                                    absDx >= threshold && absDx >= absDy * 1.15f ->
                                        if (dx > 0f) SnakeDirection.RIGHT else SnakeDirection.LEFT
                                    absDy >= threshold && absDy >= absDx * 1.15f ->
                                        if (dy > 0f) SnakeDirection.DOWN else SnakeDirection.UP
                                    else -> null
                                }

                                if (detectedDir != null) {
                                    change.consume()
                                    if (detectedDir != lastSwipeDir) {
                                        sendDirection(detectedDir)
                                        lastSwipeDir = detectedDir
                                        swipedAny = true
                                    }
                                    anchorX = change.position.x
                                    anchorY = change.position.y
                                } else if (lastSwipeDir != null) {
                                    // Подтягиваем точку отсчёта вдоль уже активного направления,
                                    // чтобы резкий поворот на 90° («Г»-жест) срабатывал мгновенно от точки излома
                                    val alongSameDir = when (lastSwipeDir) {
                                        SnakeDirection.RIGHT -> dx > anchorFollowPx && absDx > absDy
                                        SnakeDirection.LEFT -> dx < -anchorFollowPx && absDx > absDy
                                        SnakeDirection.DOWN -> dy > anchorFollowPx && absDy > absDx
                                        SnakeDirection.UP -> dy < -anchorFollowPx && absDy > absDx
                                    }
                                    if (alongSameDir) {
                                        change.consume()
                                        anchorX = change.position.x
                                        anchorY = change.position.y
                                    }
                                }
                            }

                            if (!swipedAny && engine.status == SnakeStatus.READY) {
                                engine.togglePause()
                                statusState = engine.status
                            }
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    val boardSide = minOf(maxWidth, maxHeight)
                    Box(
                        modifier = Modifier
                            .size(boardSide)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .border(2.dp, palette.borderColor, RoundedCornerShape(16.dp))
                    ) {
                        SnakeBoardCanvas(
                            engine = engine,
                            frameTickProvider = { frameTickState.intValue },
                            palette = palette,
                            modifier = Modifier.fillMaxSize()
                        )

                        if (statusState == SnakeStatus.READY) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 14.dp, start = 16.dp, end = 16.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.screenBg.copy(alpha = 0.76f))
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Свайпайте в любом месте или жмите кнопки",
                                    color = palette.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        if (statusState == SnakeStatus.PAUSED || statusState == SnakeStatus.GAME_OVER || statusState == SnakeStatus.VICTORY) {
                            val isOver = statusState == SnakeStatus.GAME_OVER
                            val isWin = statusState == SnakeStatus.VICTORY
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(palette.screenBg.copy(alpha = 0.80f))
                                    .clickable {
                                        if (isOver || isWin) restartRun()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(18.dp)
                                ) {
                                    Text(
                                        text = when {
                                            isWin -> "ПОЛЕ ЗАПОЛНЕНО!"
                                            isOver -> "ИГРА ОКОНЧЕНА"
                                            else -> "ПАУЗА"
                                        },
                                        color = if (isWin) palette.goldenColor else palette.accent,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Black,
                                        fontSize = 20.sp
                                    )
                                    Text(
                                        text = "Счёт: $scoreState  •  Рекорд (${modeState.title}): $highScoreState",
                                        color = palette.textPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    if (isOver || isWin) {
                                        Surface(
                                            shape = CircleShape,
                                            color = palette.accent,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(CircleShape)
                                                .clickable { restartRun() }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Refresh,
                                                    contentDescription = "Играть снова",
                                                    tint = palette.onAccent,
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
                                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                                        ) {
                                            Text(
                                                text = "Продолжить",
                                                color = palette.onAccent,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Крупные круглые кнопки управления в виде эргономичной крестовины
                Box(
                    modifier = Modifier
                        .size(width = 208.dp, height = 178.dp)
                        .padding(bottom = 4.dp)
                ) {
                    SnakeDirectionButton(
                        icon = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = "Вверх",
                        bg = palette.barBg,
                        accent = palette.accent,
                        onAccent = palette.onAccent,
                        tint = palette.textPrimary,
                        borderColor = palette.borderColor,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .size(64.dp),
                        onPress = { sendDirection(SnakeDirection.UP) }
                    )
                    SnakeDirectionButton(
                        icon = Icons.Rounded.ChevronLeft,
                        contentDescription = "Влево",
                        bg = palette.barBg,
                        accent = palette.accent,
                        onAccent = palette.onAccent,
                        tint = palette.textPrimary,
                        borderColor = palette.borderColor,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .size(64.dp),
                        onPress = { sendDirection(SnakeDirection.LEFT) }
                    )
                    SnakeDirectionButton(
                        icon = Icons.Rounded.ChevronRight,
                        contentDescription = "Вправо",
                        bg = palette.barBg,
                        accent = palette.accent,
                        onAccent = palette.onAccent,
                        tint = palette.textPrimary,
                        borderColor = palette.borderColor,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .size(64.dp),
                        onPress = { sendDirection(SnakeDirection.RIGHT) }
                    )
                    SnakeDirectionButton(
                        icon = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Вниз",
                        bg = palette.barBg,
                        accent = palette.accent,
                        onAccent = palette.onAccent,
                        tint = palette.textPrimary,
                        borderColor = palette.borderColor,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .size(64.dp),
                        onPress = { sendDirection(SnakeDirection.DOWN) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SnakeDirectionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    bg: Color,
    accent: Color,
    onAccent: Color,
    tint: Color,
    borderColor: Color,
    modifier: Modifier = Modifier,
    onPress: () -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = tween(durationMillis = 70),
        label = "snake_btn_scale"
    )

    Surface(
        shape = CircleShape,
        color = if (pressed) accent else bg,
        modifier = modifier
            .scale(scale)
            .clip(CircleShape)
            .border(
                width = 1.5.dp,
                color = if (pressed) accent else borderColor.copy(alpha = 0.55f),
                shape = CircleShape
            )
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    onPress()
                    waitForUpOrCancellation()
                    pressed = false
                }
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (pressed) onAccent else tint,
                modifier = Modifier.size(34.dp)
            )
        }
    }
}