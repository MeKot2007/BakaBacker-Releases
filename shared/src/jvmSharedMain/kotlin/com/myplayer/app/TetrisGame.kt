package com.myplayer.app
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private const val TETRIS_COLS = 10
private const val TETRIS_ROWS = 20
private const val TETRIS_PREFS = "baka_backer_tetris_prefs"
private const val KEY_HIGH_SCORE = "tetris_high_score"
private const val KEY_HAS_SAVED = "tetris_has_saved_game"
private const val KEY_BOARD = "tetris_saved_board"
private const val KEY_PIECE_TYPE = "tetris_saved_piece_type"
private const val KEY_PIECE_ROT = "tetris_saved_piece_rot"
private const val KEY_PIECE_X = "tetris_saved_piece_x"
private const val KEY_PIECE_Y = "tetris_saved_piece_y"
private const val KEY_NEXT_TYPE = "tetris_saved_next_type"
private const val KEY_HOLD_TYPE = "tetris_saved_hold_type"
private const val KEY_HOLD_USED = "tetris_saved_hold_used"
private const val KEY_SCORE = "tetris_saved_score"
private const val KEY_LINES = "tetris_saved_lines"
private const val KEY_LEVEL = "tetris_saved_level"

internal data class Cell(val x: Int, val y: Int)

internal enum class TetrominoType(
    val colorId: Int,
    val color: Color,
    val rotations: List<List<Cell>>
) {
    I(
        colorId = 1,
        color = Color(0xFF39C5BB),
        rotations = listOf(
            listOf(Cell(0, 1), Cell(1, 1), Cell(2, 1), Cell(3, 1)),
            listOf(Cell(2, 0), Cell(2, 1), Cell(2, 2), Cell(2, 3)),
            listOf(Cell(0, 2), Cell(1, 2), Cell(2, 2), Cell(3, 2)),
            listOf(Cell(1, 0), Cell(1, 1), Cell(1, 2), Cell(1, 3))
        )
    ),
    O(
        colorId = 2,
        color = Color(0xFFF5C518),
        rotations = listOf(
            listOf(Cell(1, 0), Cell(2, 0), Cell(1, 1), Cell(2, 1)),
            listOf(Cell(1, 0), Cell(2, 0), Cell(1, 1), Cell(2, 1)),
            listOf(Cell(1, 0), Cell(2, 0), Cell(1, 1), Cell(2, 1)),
            listOf(Cell(1, 0), Cell(2, 0), Cell(1, 1), Cell(2, 1))
        )
    ),
    T(
        colorId = 3,
        color = Color(0xFFB36BFF),
        rotations = listOf(
            listOf(Cell(1, 0), Cell(0, 1), Cell(1, 1), Cell(2, 1)),
            listOf(Cell(1, 0), Cell(1, 1), Cell(2, 1), Cell(1, 2)),
            listOf(Cell(0, 1), Cell(1, 1), Cell(2, 1), Cell(1, 2)),
            listOf(Cell(1, 0), Cell(0, 1), Cell(1, 1), Cell(1, 2))
        )
    ),
    S(
        colorId = 4,
        color = Color(0xFF69E050),
        rotations = listOf(
            listOf(Cell(1, 0), Cell(2, 0), Cell(0, 1), Cell(1, 1)),
            listOf(Cell(1, 0), Cell(1, 1), Cell(2, 1), Cell(2, 2)),
            listOf(Cell(1, 1), Cell(2, 1), Cell(0, 2), Cell(1, 2)),
            listOf(Cell(0, 0), Cell(0, 1), Cell(1, 1), Cell(1, 2))
        )
    ),
    Z(
        colorId = 5,
        color = Color(0xFFE63956),
        rotations = listOf(
            listOf(Cell(0, 0), Cell(1, 0), Cell(1, 1), Cell(2, 1)),
            listOf(Cell(2, 0), Cell(1, 1), Cell(2, 1), Cell(1, 2)),
            listOf(Cell(0, 1), Cell(1, 1), Cell(1, 2), Cell(2, 2)),
            listOf(Cell(1, 0), Cell(0, 1), Cell(1, 1), Cell(0, 2))
        )
    ),
    J(
        colorId = 6,
        color = Color(0xFF4D8BFF),
        rotations = listOf(
            listOf(Cell(0, 0), Cell(0, 1), Cell(1, 1), Cell(2, 1)),
            listOf(Cell(1, 0), Cell(2, 0), Cell(1, 1), Cell(1, 2)),
            listOf(Cell(0, 1), Cell(1, 1), Cell(2, 1), Cell(2, 2)),
            listOf(Cell(1, 0), Cell(1, 1), Cell(0, 2), Cell(1, 2))
        )
    ),
    L(
        colorId = 7,
        color = Color(0xFFFF8C42),
        rotations = listOf(
            listOf(Cell(2, 0), Cell(0, 1), Cell(1, 1), Cell(2, 1)),
            listOf(Cell(1, 0), Cell(1, 1), Cell(1, 2), Cell(2, 2)),
            listOf(Cell(0, 1), Cell(1, 1), Cell(2, 1), Cell(0, 2)),
            listOf(Cell(0, 0), Cell(1, 0), Cell(1, 1), Cell(1, 2))
        )
    );

    companion object {
        fun colorForId(id: Int): Color = entries.firstOrNull { it.colorId == id }?.color ?: Color.Transparent
    }
}

internal data class ActivePiece(
    val type: TetrominoType,
    val rotation: Int = 0,
    val x: Int = 3,
    val y: Int = 0
) {
    fun cells(): List<Cell> = type.rotations[rotation].map { Cell(x + it.x, y + it.y) }
}

internal data class TetrisState(
    val board: List<List<Int>>,
    val currentPiece: ActivePiece,
    val nextType: TetrominoType,
    val holdType: TetrominoType? = null,
    val holdUsed: Boolean = false,
    val score: Int = 0,
    val highScore: Int = 0,
    val lines: Int = 0,
    val level: Int = 1,
    val isPaused: Boolean = false,
    val isGameOver: Boolean = false
)

internal data class TetrisClearSpark(
    val row: Int,
    val colFrac: Float,
    val vx: Float,
    val vy: Float,
    val sizeFrac: Float,
    val colorId: Int,
    val isSparkStreak: Boolean = true
)

internal data class TetrisLineClearAnim(
    val id: Int,
    val clearedRows: List<Int>,
    val boardBeforeClear: List<List<Int>>,
    val sparks: List<TetrisClearSpark>,
    val isTetris: Boolean
)

internal data class TetrisHardDropDust(
    val colFrac: Float,
    val row: Int,
    val vx: Float,
    val vy: Float,
    val sizeFrac: Float
)

internal data class TetrisHardDropImpact(
    val id: Int,
    val cells: List<Cell>,
    val startY: Int,
    val endY: Int,
    val droppedRows: Int,
    val colorId: Int,
    val dust: List<TetrisHardDropDust>
)

internal data class TetrisLockFlash(
    val id: Int,
    val cells: List<Cell>,
    val colorId: Int
)

internal data class TetrisBannerEvent(
    val id: Int,
    val title: String,
    val subtitle: String,
    val isTetris: Boolean
)

internal object TetrisSession {
    private var engine: TetrisEngine? = null

    fun getOrCreate(context: Context): TetrisEngine {
        return engine ?: TetrisEngine(context.applicationContext).also { engine = it }
    }
}

internal class TetrisEngine(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(TETRIS_PREFS, Context.MODE_PRIVATE)
    private val bag = ArrayDeque<TetrominoType>()

    var state by mutableStateOf(loadOrCreateState())
        private set
    var activeLineClear by mutableStateOf<TetrisLineClearAnim?>(null)
        private set
    var lastHardDropImpact by mutableStateOf<TetrisHardDropImpact?>(null)
        private set
    var lastLockFlash by mutableStateOf<TetrisLockFlash?>(null)
        private set
    var activeBanner by mutableStateOf<TetrisBannerEvent?>(null)
        private set

    private var pendingPostClearState: TetrisState? = null
    private var clearAnimCounter = 0
    private var hardDropCounter = 0
    private var lockFlashCounter = 0
    private var bannerCounter = 0

    private fun nextFromBag(): TetrominoType {
        if (bag.isEmpty()) {
            bag.addAll(TetrominoType.entries.shuffled())
        }
        return bag.removeFirst()
    }

    private fun emptyBoard(): List<List<Int>> = List(TETRIS_ROWS) { List(TETRIS_COLS) { 0 } }

    private fun loadOrCreateState(): TetrisState {
        if (!prefs.getBoolean(KEY_HAS_SAVED, false)) {
            return createInitialState()
        }

        val flat = prefs.getString(KEY_BOARD, null)
            ?.split(",")
            ?.mapNotNull { it.toIntOrNull() }
            ?: return createInitialState()
        if (flat.size != TETRIS_ROWS * TETRIS_COLS) return createInitialState()

        val board = List(TETRIS_ROWS) { r ->
            List(TETRIS_COLS) { c -> flat[r * TETRIS_COLS + c] }
        }
        val pieceType = TetrominoType.entries.firstOrNull {
            it.name == prefs.getString(KEY_PIECE_TYPE, null)
        } ?: return createInitialState()
        val nextType = TetrominoType.entries.firstOrNull {
            it.name == prefs.getString(KEY_NEXT_TYPE, null)
        } ?: return createInitialState()

        val rot = prefs.getInt(KEY_PIECE_ROT, 0).coerceIn(0, 3)
        val px = prefs.getInt(KEY_PIECE_X, 3)
        val py = prefs.getInt(KEY_PIECE_Y, 0)
        val score = prefs.getInt(KEY_SCORE, 0).coerceAtLeast(0)
        val lines = prefs.getInt(KEY_LINES, 0).coerceAtLeast(0)
        val level = prefs.getInt(KEY_LEVEL, 1).coerceAtLeast(1)
        val savedBest = prefs.getInt(KEY_HIGH_SCORE, 0).coerceAtLeast(score)
        // отложенная фигура сохраняется вместе с партией
        val holdType = TetrominoType.entries.firstOrNull { it.name == prefs.getString(KEY_HOLD_TYPE, null) }
        val holdUsed = holdType != null && prefs.getBoolean(KEY_HOLD_USED, false)
        val piece = ActivePiece(type = pieceType, rotation = rot, x = px, y = py)

        if (!canPlace(board, piece)) return createInitialState()

        val hasProgress = score > 0 || lines > 0 || py > 0 || flat.any { it != 0 }
        return TetrisState(
            board = board,
            currentPiece = piece,
            nextType = nextType,
            holdType = holdType,
            holdUsed = holdUsed,
            score = score,
            highScore = savedBest,
            lines = lines,
            level = level,
            isPaused = hasProgress,
            isGameOver = false
        )
    }

    private fun createInitialState(): TetrisState {
        bag.clear()
        val first = nextFromBag()
        val second = nextFromBag()
        val savedBest = prefs.getInt(KEY_HIGH_SCORE, 0)
        return TetrisState(
            board = emptyBoard(),
            currentPiece = ActivePiece(type = first, rotation = 0, x = 3, y = 0),
            nextType = second,
            highScore = savedBest
        )
    }

    fun restart() {
        pendingPostClearState = null
        activeLineClear = null
        lastHardDropImpact = null
        lastLockFlash = null
        activeBanner = null
        state = createInitialState()
        saveCurrentGame()
    }

    fun finishLineClear(animId: Int) {
        if (activeLineClear?.id == animId) {
            commitPendingClearIfNeeded()
        }
    }

    fun clearHardDropImpact(id: Int) {
        if (lastHardDropImpact?.id == id) lastHardDropImpact = null
    }

    fun clearLockFlash(id: Int) {
        if (lastLockFlash?.id == id) lastLockFlash = null
    }

    fun clearBanner(id: Int) {
        if (activeBanner?.id == id) activeBanner = null
    }

    private fun commitPendingClearIfNeeded() {
        val pending = pendingPostClearState
        if (pending != null) {
            state = pending
            pendingPostClearState = null
            activeLineClear = null
            saveCurrentGame()
        } else {
            activeLineClear = null
        }
    }

    fun togglePause() {
        if (state.isGameOver) return
        commitPendingClearIfNeeded()
        state = state.copy(isPaused = !state.isPaused)
        if (state.isPaused) saveCurrentGame()
    }

    fun pauseAndSave() {
        commitPendingClearIfNeeded()
        val s = state
        val hasProgress = s.score > 0 || s.lines > 0 || s.currentPiece.y > 0 ||
                s.board.any { row -> row.any { it != 0 } }
        if (!s.isGameOver && hasProgress) {
            state = s.copy(isPaused = true)
        }
        saveCurrentGame()
    }

    fun moveHorizontal(dx: Int): Boolean {
        val s = state
        if (s.isPaused || s.isGameOver || activeLineClear != null) return false
        val moved = s.currentPiece.copy(x = s.currentPiece.x + dx)
        if (canPlace(s.board, moved)) {
            state = s.copy(currentPiece = moved)
            return true
        }
        return false
    }

    fun rotate(): Boolean {
        val s = state
        if (s.isPaused || s.isGameOver || activeLineClear != null) return false
        val nextRot = (s.currentPiece.rotation + 1) % 4
        val kickOffsets = listOf(0, -1, 1, -2, 2)
        for (dx in kickOffsets) {
            val rotated = s.currentPiece.copy(rotation = nextRot, x = s.currentPiece.x + dx)
            if (canPlace(s.board, rotated)) {
                state = s.copy(currentPiece = rotated)
                return true
            }
        }
        return false
    }

    /**
     * Отложить фигуру в холд: на поле приходит запасная (или следующая, если холд пуст).
     * Один раз до блокировки фигуры — как в классическом Тетрисе.
     */
    fun hold(): Boolean {
        val s = state
        if (s.isPaused || s.isGameOver || activeLineClear != null || s.holdUsed) return false
        val current = s.currentPiece.type
        val incomingType = s.holdType ?: s.nextType
        val incoming = ActivePiece(type = incomingType, rotation = 0, x = 3, y = 0)
        if (!canPlace(s.board, incoming)) return false
        state = s.copy(
            currentPiece = incoming,
            nextType = if (s.holdType == null) nextFromBag() else s.nextType,
            holdType = current,
            holdUsed = true
        )
        return true
    }

    fun softDrop(): Boolean {
        val s = state
        if (s.isPaused || s.isGameOver || activeLineClear != null) return false
        val moved = s.currentPiece.copy(y = s.currentPiece.y + 1)
        return if (canPlace(s.board, moved)) {
            val newScore = s.score + 1
            val newBest = maxOf(s.highScore, newScore)
            if (newBest > s.highScore) saveHighScore(newBest)
            state = s.copy(currentPiece = moved, score = newScore, highScore = newBest)
            true
        } else {
            lockAndSpawn()
            false
        }
    }

    fun tick() {
        val s = state
        if (s.isPaused || s.isGameOver || activeLineClear != null) return
        val moved = s.currentPiece.copy(y = s.currentPiece.y + 1)
        if (canPlace(s.board, moved)) {
            state = s.copy(currentPiece = moved)
        } else {
            lockAndSpawn()
        }
    }

    fun hardDrop(): Int {
        val s = state
        if (s.isPaused || s.isGameOver || activeLineClear != null) return 0
        val startY = s.currentPiece.y
        var ghostY = startY
        while (canPlace(s.board, s.currentPiece.copy(y = ghostY + 1))) {
            ghostY++
        }
        val droppedRows = (ghostY - startY).coerceAtLeast(0)
        val landed = s.currentPiece.copy(y = ghostY)
        val landedCells = landed.cells()
        val bottomRow = landedCells.maxOfOrNull { it.y } ?: ghostY
        val bottomCols = landedCells.filter { it.y == bottomRow }.map { it.x }.ifEmpty { listOf(landed.x) }
        val rng = Random(System.nanoTime())
        val dust = List(10) { idx ->
            val baseCol = bottomCols[idx % bottomCols.size]
            val sideDir = if (idx % 2 == 0) -1f else 1f
            TetrisHardDropDust(
                colFrac = baseCol + 0.5f + sideDir * 0.25f,
                row = bottomRow.coerceIn(0, TETRIS_ROWS - 1),
                vx = sideDir * (0.9f + rng.nextFloat() * 1.9f),
                vy = -(0.6f + rng.nextFloat() * 1.5f),
                sizeFrac = 0.11f + rng.nextFloat() * 0.09f
            )
        }
        val bonus = droppedRows * 2
        state = s.copy(currentPiece = landed, score = s.score + bonus)
        lastHardDropImpact = TetrisHardDropImpact(
            id = ++hardDropCounter,
            cells = landedCells,
            startY = startY,
            endY = ghostY,
            droppedRows = droppedRows,
            colorId = landed.type.colorId,
            dust = dust
        )
        lockAndSpawn()
        return droppedRows
    }

    fun computeGhostY(): Int {
        val s = state
        var gy = s.currentPiece.y
        while (canPlace(s.board, s.currentPiece.copy(y = gy + 1))) {
            gy++
        }
        return gy
    }

    private fun lockAndSpawn() {
        val s = state
        val mutableBoard = s.board.map { it.toMutableList() }.toMutableList()
        for (cell in s.currentPiece.cells()) {
            if (cell.y in 0 until TETRIS_ROWS && cell.x in 0 until TETRIS_COLS) {
                mutableBoard[cell.y][cell.x] = s.currentPiece.type.colorId
            }
        }

        val fullRows = mutableBoard.indices.filter { r -> mutableBoard[r].all { it != 0 } }
        val remainingRows = mutableBoard.filterIndexed { index, _ -> index !in fullRows }
        val clearedCount = fullRows.size
        val newBoard = List(clearedCount) { List(TETRIS_COLS) { 0 } } + remainingRows.map { it.toList() }

        val linePoints = when (clearedCount) {
            1 -> 100
            2 -> 300
            3 -> 500
            4 -> 800
            else -> 0
        } * s.level

        val newLines = s.lines + clearedCount
        val newLevel = (newLines / 10) + 1
        val newScore = s.score + linePoints
        val newBest = maxOf(s.highScore, newScore)
        if (newBest > s.highScore) saveHighScore(newBest)

        val spawned = ActivePiece(type = s.nextType, rotation = 0, x = 3, y = 0)
        val upcoming = nextFromBag()
        val gameOver = !canPlace(newBoard, spawned)

        val nextState = s.copy(
            board = newBoard,
            currentPiece = spawned,
            nextType = upcoming,
            holdUsed = false,
            score = newScore,
            highScore = newBest,
            lines = newLines,
            level = newLevel,
            isGameOver = gameOver
        )

        if (fullRows.isEmpty()) {
            lastLockFlash = TetrisLockFlash(
                id = ++lockFlashCounter,
                cells = s.currentPiece.cells(),
                colorId = s.currentPiece.type.colorId
            )
            state = nextState
            saveCurrentGame()
        } else {
            val isTetris = clearedCount >= 4
            if (clearedCount >= 2) {
                val title = when (clearedCount) {
                    4 -> "ТЕТРИС!"
                    3 -> "ТРОЙНАЯ!"
                    else -> "ДВОЙНАЯ!"
                }
                activeBanner = TetrisBannerEvent(
                    id = ++bannerCounter,
                    title = title,
                    subtitle = "+$linePoints",
                    isTetris = isTetris
                )
            }
            val boardSnapshot = mutableBoard.map { it.toList() }
            val sparksPerRow = if (isTetris) 16 else 11
            val rng = Random(System.nanoTime())
            val sparks = buildList(clearedCount * sparksPerRow) {
                for (r in fullRows) {
                    repeat(sparksPerRow) { idx ->
                        val colFrac = 0.35f + rng.nextFloat() * (TETRIS_COLS - 0.7f)
                        val dirX = if (colFrac < TETRIS_COLS * 0.5f) -1f else 1f
                        val speedMul = if (isTetris) 1.55f else 1.0f
                        add(
                            TetrisClearSpark(
                                row = r,
                                colFrac = colFrac,
                                vx = (dirX * (1.5f + rng.nextFloat() * 4.8f) + (rng.nextFloat() - 0.5f) * 1.8f) * speedMul,
                                vy = -(2.4f + rng.nextFloat() * 4.8f) * (if (isTetris) 1.28f else 1f),
                                sizeFrac = (0.14f + rng.nextFloat() * 0.16f) * (if (isTetris) 1.18f else 1f),
                                colorId = boardSnapshot[r][colFrac.toInt().coerceIn(0, TETRIS_COLS - 1)],
                                isSparkStreak = idx % 3 != 0
                            )
                        )
                    }
                }
            }
            pendingPostClearState = nextState
            state = s.copy(
                board = boardSnapshot,
                score = newScore,
                highScore = newBest,
                lines = newLines,
                level = newLevel
            )
            activeLineClear = TetrisLineClearAnim(
                id = ++clearAnimCounter,
                clearedRows = fullRows,
                boardBeforeClear = boardSnapshot,
                sparks = sparks,
                isTetris = isTetris
            )
        }
    }

    private fun canPlace(board: List<List<Int>>, piece: ActivePiece): Boolean {
        for (cell in piece.cells()) {
            if (cell.x !in 0 until TETRIS_COLS || cell.y >= TETRIS_ROWS) return false
            if (cell.y >= 0 && board[cell.y][cell.x] != 0) return false
        }
        return true
    }

    private fun saveHighScore(best: Int) {
        prefs.edit().putInt(KEY_HIGH_SCORE, best).apply()
        GlobalLeaderboardManager.submitScore(appContext, LeaderboardGame.TETRIS, best)
    }

    private fun saveCurrentGame() {
        val s = state
        val flatBoard = s.board.flatten().joinToString(",")
        prefs.edit()
            .putBoolean(KEY_HAS_SAVED, !s.isGameOver)
            .putString(KEY_BOARD, flatBoard)
            .putString(KEY_PIECE_TYPE, s.currentPiece.type.name)
            .putInt(KEY_PIECE_ROT, s.currentPiece.rotation)
            .putInt(KEY_PIECE_X, s.currentPiece.x)
            .putInt(KEY_PIECE_Y, s.currentPiece.y)
            .putString(KEY_NEXT_TYPE, s.nextType.name)
            .putString(KEY_HOLD_TYPE, s.holdType?.name.orEmpty())
            .putBoolean(KEY_HOLD_USED, s.holdUsed)
            .putInt(KEY_SCORE, s.score)
            .putInt(KEY_LINES, s.lines)
            .putInt(KEY_LEVEL, s.level)
            .apply()
    }
}

@Composable
fun TetrisScreen(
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
    val engine = remember { TetrisSession.getOrCreate(context) }
    val state = engine.state
    val palette = remember(gameTheme, appTheme, amoledBlack, vividTheme) {
        gameTheme.tetrisPalette(appTheme, amoledBlack)
    }

    DisposableEffect(context, engine) {
        val owner = context as? LifecycleOwner
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                engine.pauseAndSave()
            }
        }
        owner?.lifecycle?.addObserver(obs)
        onDispose {
            owner?.lifecycle?.removeObserver(obs)
            engine.pauseAndSave()
        }
    }

    val clearAnim = engine.activeLineClear
    val clearAnimId = clearAnim?.id
    val clearAnimProgress = remember(clearAnimId) { Animatable(0f) }
    var inTetrisHitStop by remember(clearAnimId) { mutableStateOf(false) }

    LaunchedEffect(clearAnimId) {
        val anim = engine.activeLineClear ?: return@LaunchedEffect
        if (anim.isTetris) {
            triggerTetrisVibration(context, kind = 2)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            inTetrisHitStop = true
            delay(45L)
            inTetrisHitStop = false
            clearAnimProgress.animateTo(1f, animationSpec = tween(durationMillis = 460, easing = LinearEasing))
        } else {
            triggerTetrisVibration(context, kind = 1)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            clearAnimProgress.animateTo(1f, animationSpec = tween(durationMillis = 300, easing = LinearEasing))
        }
        engine.finishLineClear(anim.id)
    }

    val hardDropImpact = engine.lastHardDropImpact
    val hardDropId = hardDropImpact?.id
    val hardDropTrailProgress = remember(hardDropId) { Animatable(0f) }
    val hardDropWellThud = remember { Animatable(0f) }
    LaunchedEffect(hardDropId) {
        val impact = engine.lastHardDropImpact ?: return@LaunchedEffect
        triggerTetrisVibration(context, kind = 0)
        launch {
            hardDropWellThud.snapTo(1f)
            hardDropWellThud.animateTo(
                0f,
                animationSpec = spring(dampingRatio = 0.48f, stiffness = Spring.StiffnessHigh)
            )
        }
        hardDropTrailProgress.animateTo(1f, animationSpec = tween(durationMillis = 190, easing = LinearEasing))
        engine.clearHardDropImpact(impact.id)
    }

    val lockFlash = engine.lastLockFlash
    val lockFlashId = lockFlash?.id
    val lockFlashProgress = remember(lockFlashId) { Animatable(0f) }
    LaunchedEffect(lockFlashId) {
        val flash = engine.lastLockFlash ?: return@LaunchedEffect
        lockFlashProgress.animateTo(1f, animationSpec = tween(durationMillis = 140, easing = LinearEasing))
        engine.clearLockFlash(flash.id)
    }

    val activeBanner = engine.activeBanner
    val bannerId = activeBanner?.id
    val bannerProgress = remember(bannerId) { Animatable(0f) }
    LaunchedEffect(bannerId) {
        val banner = engine.activeBanner ?: return@LaunchedEffect
        val dur = if (banner.isTetris) 1150 else 720
        bannerProgress.animateTo(1f, animationSpec = tween(durationMillis = dur, easing = LinearEasing))
        engine.clearBanner(banner.id)
    }

    var prevObservedScore by remember { mutableIntStateOf(state.score) }
    val scorePopScale = remember { Animatable(1f) }
    LaunchedEffect(state.score) {
        val delta = state.score - prevObservedScore
        prevObservedScore = state.score
        if (delta >= 100) {
            scorePopScale.snapTo(1.26f)
            scorePopScale.animateTo(
                1f,
                animationSpec = spring(dampingRatio = 0.50f, stiffness = Spring.StiffnessMedium)
            )
        }
    }

    LaunchedEffect(state.isPaused, state.isGameOver, state.level, clearAnimId != null) {
        if (state.isPaused || state.isGameOver || clearAnimId != null) return@LaunchedEffect
        val dropIntervalMs = (700L - (state.level - 1) * 55L).coerceAtLeast(95L)
        while (true) {
            delay(dropIntervalMs)
            engine.tick()
        }
    }

    val controlsEnabled = !state.isPaused && !state.isGameOver

    // клавиатура (Desktop): ←/→ или A/D — сдвиг, ↑/X — поворот, ↓/S — мягкий сброс, Space — сброс,
    // C или Shift — холд, P — пауза
    Box(
        modifier = Modifier
            .fillMaxSize()
            .gameKeys {
                when {
                    it.pressed(Key.DirectionLeft, Key.A) -> controlsEnabled && engine.moveHorizontal(-1)
                    it.pressed(Key.DirectionRight, Key.D) -> controlsEnabled && engine.moveHorizontal(1)
                    it.pressed(Key.DirectionUp, Key.X) -> controlsEnabled && engine.rotate()
                    it.pressed(Key.DirectionDown, Key.S) -> controlsEnabled && engine.softDrop()
                    it.pressed(Key.Spacebar) -> {
                        if (controlsEnabled) engine.hardDrop()
                        true
                    }
                    it.pressed(Key.C, Key.ShiftLeft, Key.ShiftRight) -> controlsEnabled && engine.hold()
                    it.pressed(Key.P) -> {
                        if (!state.isGameOver) engine.togglePause()
                        true
                    }
                    else -> false
                }
            }
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = palette.screenBg
        ) {
            AdaptiveGameScaffold(
                playfieldAspectRatio = 10f / 20f,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                top = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                engine.pauseAndSave()
                                onClose()
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Закрыть", tint = palette.textPrimary)
                        }
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                            Text(
                                text = "Тетрис",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary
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
                            leaderboardGame = LeaderboardGame.TETRIS,
                            onRestart = { engine.restart() },
                            restartLabel = "Заново",
                            onMenuOpened = {
                                if (!state.isGameOver && !state.isPaused) {
                                    engine.pauseAndSave()
                                }
                            },
                            isPaused = state.isPaused && !state.isGameOver,
                            onResume = { engine.togglePause() }
                        )
                    }

                    Spacer(Modifier.height(6.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(palette.cardBg)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier.graphicsLayer {
                                scaleX = scorePopScale.value
                                scaleY = scorePopScale.value
                            }
                        ) {
                            TetrisStatCell("Счёт", state.score.toString(), palette.accent, palette.textMuted)
                        }
                        TetrisStatCell("Рекорд", state.highScore.toString(), palette.textPrimary, palette.textMuted)
                        TetrisStatCell("Ур. ${state.level}", "${state.lines} лин.", palette.textPrimary, palette.textMuted)
                        // холд: отложенная фигура; щелчок по окошку откладывает текущую
                        if (AppPlatform.current.handlesGameKeys) {
                            TetrisPiecePreview(
                                label = "Холд",
                                type = state.holdType,
                                palette = palette,
                                modifier = Modifier.clickable(enabled = controlsEnabled && !state.holdUsed) { engine.hold() }
                            )
                        }
                        NextPiecePreview(nextType = state.nextType, palette = palette)
                    }

                    Spacer(Modifier.height(10.dp))

                },
                controls = {

                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ArcadeHoldButton(
                                icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "Влево",
                                enabled = controlsEnabled,
                                baseBgColor = palette.controlBg,
                                activeBgColor = palette.accent.copy(alpha = 0.35f),
                                iconTint = palette.textPrimary,
                                onAction = { engine.moveHorizontal(-1) }
                            )
                            ArcadeHoldButton(
                                icon = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Ускорить вниз",
                                enabled = controlsEnabled,
                                repeatDelayMs = 45L,
                                baseBgColor = palette.controlBg,
                                activeBgColor = palette.accent.copy(alpha = 0.35f),
                                iconTint = palette.textPrimary,
                                onAction = { engine.softDrop() }
                            )
                            ArcadeHoldButton(
                                icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Вправо",
                                enabled = controlsEnabled,
                                baseBgColor = palette.controlBg,
                                activeBgColor = palette.accent.copy(alpha = 0.35f),
                                iconTint = palette.textPrimary,
                                onAction = { engine.moveHorizontal(1) }
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(58.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(palette.controlBg)
                                    .clickable(enabled = controlsEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        engine.hardDrop()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VerticalAlignBottom,
                                    contentDescription = "Сбросить вниз",
                                    modifier = Modifier.size(28.dp),
                                    tint = palette.textPrimary
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(width = 74.dp, height = 58.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(palette.accent)
                                    .clickable(enabled = controlsEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        engine.rotate()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.RotateRight,
                                    contentDescription = "Повернуть",
                                    modifier = Modifier.size(32.dp),
                                    tint = palette.onAccent
                                )
                            }
                        }
                }
                }
            ) {
                BoxWithConstraints(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    val cellSize = minOf(maxWidth / TETRIS_COLS, maxHeight / TETRIS_ROWS)
                    val boardWidth = cellSize * TETRIS_COLS
                    val boardHeight = cellSize * TETRIS_ROWS
                    val ghostY = engine.computeGhostY()

                    val boardCorner = when (palette.renderStyle) {
                        BlockRenderStyle.CLASSIC_BEVEL -> 4.dp
                        BlockRenderStyle.NEON_GLOW -> 12.dp
                        BlockRenderStyle.FLAT_SIMPLE -> 10.dp
                    }
                    val boardShape = RoundedCornerShape(boardCorner)

                    val boardClear = engine.activeLineClear
                    val clearProg = clearAnimProgress.value.coerceIn(0f, 1f)
                    val dropTrailProg = hardDropTrailProgress.value.coerceIn(0f, 1f)
                    val lockProg = lockFlashProgress.value.coerceIn(0f, 1f)

                    // Свайп-управление поверх всей центральной области (стакан + боковые поля)
                    // Влево/вправо — сдвиг 1:1 по клеткам; вниз плавно — ускорение; быстрый свайп вниз — сброс; тап / свайп вверх — поворот
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(controlsEnabled, cellSize) {
                                if (!controlsEnabled) return@pointerInput
                                val tapSlopPx = 12.dp.toPx()
                                val horizStepPx = (cellSize.toPx() * 0.90f).coerceIn(22.dp.toPx(), 36.dp.toPx())
                                val softDropStepPx = 26.dp.toPx()
                                val hardDropMinDistPx = 44.dp.toPx()
                                val hardDropVelocityPxPerSec = 1350f
                                val swipeUpRotatePx = 34.dp.toPx()

                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = true)
                                    val startX = down.position.x
                                    val startY = down.position.y
                                    val startTimeMs = SystemClock.elapsedRealtime()

                                    var anchorX = startX
                                    var anchorY = startY
                                    var prevY = startY
                                    var prevTimeMs = startTimeMs
                                    var peakDownVel = 0f

                                    var movedHorizontally = false
                                    var softDroppedAny = false
                                    var rotatedBySwipeUp = false
                                    var gestureFinishedPiece = false
                                    var exceededTapSlop = false

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: event.changes.firstOrNull()
                                        if (change == null || change.changedToUpIgnoreConsumed() || !change.pressed) {
                                            break
                                        }
                                        if (change.isConsumed || gestureFinishedPiece) continue

                                        val nowMs = SystemClock.elapsedRealtime()
                                        val curX = change.position.x
                                        val curY = change.position.y
                                        val totalDx = curX - startX
                                        val totalDy = curY - startY
                                        if (!exceededTapSlop && (abs(totalDx) > tapSlopPx || abs(totalDy) > tapSlopPx)) {
                                            exceededTapSlop = true
                                        }

                                        val dtSec = ((nowMs - prevTimeMs).coerceAtLeast(1L)) / 1000f
                                        val stepDy = curY - prevY
                                        if (stepDy > 0f) {
                                            val instVel = stepDy / dtSec
                                            if (instVel > peakDownVel) peakDownVel = instVel
                                        }
                                        prevY = curY
                                        prevTimeMs = nowMs

                                        val dx = curX - anchorX
                                        val dy = curY - anchorY

                                        // 1. Быстрый флик вниз -> Hard Drop (защищён от случайного срабатывания при боковом сдвиге)
                                        if (!movedHorizontally &&
                                            !rotatedBySwipeUp &&
                                            totalDy >= hardDropMinDistPx &&
                                            abs(totalDy) > abs(totalDx) * 1.45f &&
                                            nowMs - startTimeMs <= 210L &&
                                            (peakDownVel >= hardDropVelocityPxPerSec || totalDy >= hardDropMinDistPx * 1.6f)
                                        ) {
                                            change.consume()
                                            if (engine.activeLineClear == null) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                engine.hardDrop()
                                            }
                                            gestureFinishedPiece = true
                                            continue
                                        }

                                        // 2. Горизонтальный свайп: плавный сдвиг 1:1 по клеткам с возможностью подруливать туда-обратно
                                        if (abs(dx) >= horizStepPx && abs(dx) >= abs(dy) * 0.85f) {
                                            val steps = (dx / horizStepPx).toInt()
                                            if (steps != 0) {
                                                change.consume()
                                                val dir = if (steps > 0) 1 else -1
                                                var movedAny = false
                                                repeat(abs(steps)) {
                                                    if (engine.moveHorizontal(dir)) movedAny = true
                                                }
                                                if (movedAny) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                                anchorX += steps * horizStepPx
                                                anchorY = curY
                                                movedHorizontally = true
                                                peakDownVel = 0f
                                                continue
                                            }
                                        }

                                        // 3. Плавный свайп вниз -> Soft Drop пошагово (останавливается после приземления текущей фигуры)
                                        if (dy >= softDropStepPx && dy > abs(dx) * 1.25f) {
                                            val steps = (dy / softDropStepPx).toInt()
                                            if (steps > 0) {
                                                change.consume()
                                                var locked = false
                                                repeat(steps) {
                                                    if (!locked && !engine.softDrop()) {
                                                        locked = true
                                                    }
                                                }
                                                anchorY += steps * softDropStepPx
                                                anchorX = curX
                                                softDroppedAny = true
                                                if (locked) {
                                                    gestureFinishedPiece = true
                                                }
                                                continue
                                            }
                                        }

                                        // 4. Свайп вверх -> Поворот фигуры
                                        if (!movedHorizontally &&
                                            !softDroppedAny &&
                                            !rotatedBySwipeUp &&
                                            dy <= -swipeUpRotatePx &&
                                            abs(dy) > abs(dx) * 1.3f
                                        ) {
                                            change.consume()
                                            if (engine.rotate()) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                            rotatedBySwipeUp = true
                                            anchorX = curX
                                            anchorY = curY
                                        }
                                    }

                                    // 5. Короткий тап по полю -> Поворот фигуры
                                    val elapsedMs = SystemClock.elapsedRealtime() - startTimeMs
                                    if (!exceededTapSlop &&
                                        !movedHorizontally &&
                                        !softDroppedAny &&
                                        !rotatedBySwipeUp &&
                                        !gestureFinishedPiece &&
                                        elapsedMs <= 280L
                                    ) {
                                        if (engine.rotate()) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = boardWidth, height = boardHeight)
                                .graphicsLayer {
                                    var tx = 0f
                                    var ty = 0f
                                    var rot = 0f
                                    var punch = 0f

                                    // Микроимпакт вниз при Hard Drop
                                    if (hardDropWellThud.value > 0.001f) {
                                        val dropFactor = ((hardDropImpact?.droppedRows ?: 4).coerceIn(1, 16)) / 16f
                                        ty += hardDropWellThud.value * (3.2f + 3.6f * dropFactor).dp.toPx()
                                    }

                                    // Импакт-тряска стакана при очищении полос
                                    if (boardClear != null && !inTetrisHitStop) {
                                        if (boardClear.isTetris && clearProg < 0.65f) {
                                            val decay = (1f - clearProg / 0.65f).let { it * it }
                                            tx += (sin(clearProg * 72f) * 9f + cos(clearProg * 41f) * 4f).dp.toPx() * decay
                                            ty += (cos(clearProg * 64f) * 8f + sin(clearProg * 35f) * 4f).dp.toPx() * decay
                                            rot += sin(clearProg * 52f) * 2.1f * decay
                                            if (clearProg < 0.14f) {
                                                punch = (1f - clearProg / 0.14f) * 0.052f
                                            }
                                        } else if (!boardClear.isTetris && clearProg < 0.35f) {
                                            val decay = 1f - clearProg / 0.35f
                                            ty += sin(clearProg * 48f) * 2.8.dp.toPx() * decay
                                            punch = 0.014f * decay
                                        }
                                    }

                                    translationX = tx
                                    translationY = ty
                                    rotationZ = rot
                                    scaleX = 1f + punch
                                    scaleY = 1f + punch
                                }
                                .clip(boardShape)
                                .background(palette.wellBg)
                                .border(
                                    width = if (palette.renderStyle == BlockRenderStyle.CLASSIC_BEVEL) 2.5.dp else 1.5.dp,
                                    color = palette.wellBorder,
                                    shape = boardShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val cellPx = size.width / TETRIS_COLS

                                for (c in 1 until TETRIS_COLS) {
                                    val x = c * cellPx
                                    drawLine(palette.gridLine, Offset(x, 0f), Offset(x, size.height), 1f)
                                }
                                for (r in 1 until TETRIS_ROWS) {
                                    val y = r * cellPx
                                    drawLine(palette.gridLine, Offset(0f, y), Offset(size.width, y), 1f)
                                }

                                // Вертикальный шлейф скорости при Hard Drop (позади блоков)
                                if (hardDropImpact != null && dropTrailProg < 1f && hardDropImpact.droppedRows > 0) {
                                    val trailAlpha = (1f - dropTrailProg) * 0.42f
                                    val trailCol = palette.colorForId(hardDropImpact.colorId)
                                    val colGroups = hardDropImpact.cells.groupBy { it.x }
                                    for ((col, colCells) in colGroups) {
                                        val minCellRow = colCells.minOf { it.y }
                                        val trailTopRow = (minCellRow - hardDropImpact.droppedRows).coerceAtLeast(0)
                                        val topPx = trailTopRow * cellPx
                                        val botPx = (minCellRow + 1) * cellPx
                                        if (botPx > topPx) {
                                            val pad = cellPx * 0.12f
                                            drawRect(
                                                brush = Brush.verticalGradient(
                                                    colors = listOf(
                                                        Color.Transparent,
                                                        trailCol.copy(alpha = trailAlpha * 0.55f),
                                                        Color.White.copy(alpha = trailAlpha * 0.85f)
                                                    ),
                                                    startY = topPx,
                                                    endY = botPx
                                                ),
                                                topLeft = Offset(col * cellPx + pad, topPx),
                                                size = Size((cellPx - pad * 2f).coerceAtLeast(1f), botPx - topPx)
                                            )
                                        }
                                    }
                                }

                                if (boardClear != null) {
                                    if (inTetrisHitStop) {
                                        // Кадр удара (hit-stop): очищаемые ряды ослепительно вспыхивают золотым
                                        val clearedSet = boardClear.clearedRows.toHashSet()
                                        for (r in 0 until TETRIS_ROWS) {
                                            for (c in 0 until TETRIS_COLS) {
                                                val colorId = boardClear.boardBeforeClear[r][c]
                                                if (colorId != 0) {
                                                    val baseCol = palette.colorForId(colorId)
                                                    val col = if (r in clearedSet) lerp(baseCol, Color.White, 0.90f) else baseCol
                                                    drawTetrisBlock(c, r.toFloat(), cellPx, col, palette.renderStyle)
                                                }
                                            }
                                        }
                                    } else {
                                        val p = clearProg
                                        val clearedSet = boardClear.clearedRows.toHashSet()
                                        val flashP = (p / 0.22f).coerceIn(0f, 1f)
                                        val wipeP = ((p - 0.16f) / 0.46f).coerceIn(0f, 1f)
                                        val dropP = ((p - 0.62f) / 0.38f).coerceIn(0f, 1f)
                                        val dropEased = dropP * dropP * (3f - 2f * dropP)
                                        val flashTint = if (boardClear.isTetris) Color(0xFFFFD700) else Color.White

                                        // Нестираемые ряды плавно опускаются после энергетического стирания
                                        for (r in 0 until TETRIS_ROWS) {
                                            if (r in clearedSet) continue
                                            val clearedBelow = boardClear.clearedRows.count { it > r }
                                            val drawRow = r + clearedBelow * dropEased
                                            for (c in 0 until TETRIS_COLS) {
                                                val colorId = boardClear.boardBeforeClear[r][c]
                                                if (colorId != 0) {
                                                    drawTetrisBlock(c, drawRow, cellPx, palette.colorForId(colorId), palette.renderStyle)
                                                }
                                            }
                                        }

                                        // Вспышка и волна стирания от центра к краям по очищаемым рядам
                                        if (p < 0.68f) {
                                            val flashWeight = if (p < 0.20f) flashP * 0.88f else (1f - wipeP) * 0.78f
                                            val wipeAlpha = (1f - ((p - 0.46f) / 0.22f).coerceIn(0f, 1f))
                                            val halfW = size.width * 0.5f
                                            val sweepHalfW = (halfW * wipeP.coerceAtLeast(0.06f)).coerceAtLeast(1f)

                                            for (r in boardClear.clearedRows) {
                                                for (c in 0 until TETRIS_COLS) {
                                                    val distFromCenter = abs((c + 0.5f) - TETRIS_COLS * 0.5f) / (TETRIS_COLS * 0.5f)
                                                    if (wipeP <= distFromCenter) {
                                                        val colorId = boardClear.boardBeforeClear[r][c]
                                                        if (colorId != 0) {
                                                            val baseCol = palette.colorForId(colorId)
                                                            val litCol = lerp(baseCol, flashTint, flashWeight.coerceIn(0f, 0.94f))
                                                            drawTetrisBlock(c, r.toFloat(), cellPx, litCol, palette.renderStyle)
                                                        }
                                                    }
                                                }

                                                // Энергетический луч стирания от центра к левому и правому краям
                                                val rowTop = r * cellPx
                                                val beamCollapse = ((p - 0.38f) / 0.28f).coerceIn(0f, 1f)
                                                val beamH = (cellPx * (1f - beamCollapse * 0.78f)).coerceAtLeast(2f)
                                                val beamTop = rowTop + (cellPx - beamH) * 0.5f
                                                drawRect(
                                                    brush = Brush.horizontalGradient(
                                                        colors = listOf(
                                                            Color.Transparent,
                                                            flashTint.copy(alpha = 0.82f * wipeAlpha),
                                                            Color.White.copy(alpha = 0.96f * wipeAlpha),
                                                            flashTint.copy(alpha = 0.82f * wipeAlpha),
                                                            Color.Transparent
                                                        ),
                                                        startX = (halfW - sweepHalfW).coerceAtLeast(0f),
                                                        endX = (halfW + sweepHalfW).coerceAtMost(size.width)
                                                    ),
                                                    topLeft = Offset((halfW - sweepHalfW).coerceAtLeast(0f), beamTop),
                                                    size = Size((sweepHalfW * 2f).coerceAtMost(size.width), beamH)
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    for (r in 0 until TETRIS_ROWS) {
                                        for (c in 0 until TETRIS_COLS) {
                                            val colorId = state.board[r][c]
                                            if (colorId != 0) {
                                                drawTetrisBlock(c, r.toFloat(), cellPx, palette.colorForId(colorId), palette.renderStyle)
                                            }
                                        }
                                    }

                                    // Блик фиксации фигуры при обычном приземлении
                                    if (lockFlash != null && lockProg < 1f) {
                                        val flashAlpha = (1f - lockProg) * 0.38f
                                        for (cell in lockFlash.cells) {
                                            if (cell.y in 0 until TETRIS_ROWS && cell.x in 0 until TETRIS_COLS) {
                                                val pad = cellPx * 0.06f
                                                drawRoundRect(
                                                    color = Color.White.copy(alpha = flashAlpha),
                                                    topLeft = Offset(cell.x * cellPx + pad, cell.y * cellPx + pad),
                                                    size = Size(cellPx - pad * 2f, cellPx - pad * 2f),
                                                    cornerRadius = CornerRadius(cellPx * 0.14f, cellPx * 0.14f)
                                                )
                                            }
                                        }
                                    }

                                    if (!state.isGameOver) {
                                        val ghostPiece = state.currentPiece.copy(y = ghostY)
                                        val activeColor = palette.colorForId(state.currentPiece.type.colorId)
                                        for (cell in ghostPiece.cells()) {
                                            if (cell.y in 0 until TETRIS_ROWS && cell.x in 0 until TETRIS_COLS) {
                                                val pad = cellPx * 0.08f
                                                val cornerR = when (palette.renderStyle) {
                                                    BlockRenderStyle.CLASSIC_BEVEL -> 1.5f
                                                    BlockRenderStyle.NEON_GLOW -> cellPx * 0.16f
                                                    BlockRenderStyle.FLAT_SIMPLE -> cellPx * 0.14f
                                                }
                                                drawRoundRect(
                                                    color = activeColor.copy(alpha = if (palette.renderStyle == BlockRenderStyle.NEON_GLOW) 0.14f else 0.12f),
                                                    topLeft = Offset(cell.x * cellPx + pad, cell.y * cellPx + pad),
                                                    size = Size(cellPx - pad * 2f, cellPx - pad * 2f),
                                                    cornerRadius = CornerRadius(cornerR, cornerR)
                                                )
                                                drawRoundRect(
                                                    color = activeColor.copy(alpha = if (palette.renderStyle == BlockRenderStyle.NEON_GLOW) 0.70f else 0.45f),
                                                    topLeft = Offset(cell.x * cellPx + pad, cell.y * cellPx + pad),
                                                    size = Size(cellPx - pad * 2f, cellPx - pad * 2f),
                                                    cornerRadius = CornerRadius(cornerR, cornerR),
                                                    style = Stroke(width = if (palette.renderStyle == BlockRenderStyle.NEON_GLOW) 2f else 1.4f)
                                                )
                                            }
                                        }

                                        for (cell in state.currentPiece.cells()) {
                                            if (cell.y in 0 until TETRIS_ROWS && cell.x in 0 until TETRIS_COLS) {
                                                drawTetrisBlock(cell.x, cell.y.toFloat(), cellPx, activeColor, palette.renderStyle)
                                            }
                                        }
                                    }
                                }

                                // Вспышка приземления и боковые искры-пыль при Hard Drop
                                if (hardDropImpact != null && dropTrailProg < 1f) {
                                    val impactAlpha = 1f - dropTrailProg
                                    for (cell in hardDropImpact.cells) {
                                        if (cell.y in 0 until TETRIS_ROWS && cell.x in 0 until TETRIS_COLS) {
                                            val pad = cellPx * 0.05f
                                            drawRoundRect(
                                                color = Color.White.copy(alpha = impactAlpha * 0.62f),
                                                topLeft = Offset(cell.x * cellPx + pad, cell.y * cellPx + pad),
                                                size = Size(cellPx - pad * 2f, cellPx - pad * 2f),
                                                cornerRadius = CornerRadius(cellPx * 0.14f, cellPx * 0.14f)
                                            )
                                        }
                                    }
                                    for (d in hardDropImpact.dust) {
                                        val px = (d.colFrac + d.vx * dropTrailProg) * cellPx
                                        val py = (d.row + 0.92f + d.vy * dropTrailProg + 2.4f * dropTrailProg * dropTrailProg) * cellPx
                                        val sPx = (d.sizeFrac * cellPx * (0.35f + 0.65f * impactAlpha)).coerceAtLeast(1.5f)
                                        drawCircle(
                                            color = Color.White.copy(alpha = impactAlpha * 0.85f),
                                            radius = sPx,
                                            center = Offset(px, py)
                                        )
                                    }
                                }
                            }

                            if (state.isPaused || state.isGameOver) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(palette.screenBg.copy(alpha = 0.86f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.padding(16.dp)
                                    ) {
                                        Text(
                                            text = if (state.isGameOver) "ИГРА ОКОНЧЕНА" else "ПАУЗА",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.accent
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = "Счёт: ${state.score}  •  Рекорд: ${state.highScore}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = palette.textPrimary
                                        )
                                        Spacer(Modifier.height(16.dp))
                                        Button(
                                            onClick = {
                                                if (state.isGameOver) engine.restart() else engine.togglePause()
                                            }
                                        ) {
                                            Text(if (state.isGameOver) "Играть снова" else "Продолжить")
                                        }
                                    }
                                }
                            }
                        }

                        // Необрезанный слой взрыва полос (ударная волна и 64 разлетающихся искры выходят за края стакана)
                        if (boardClear != null && !inTetrisHitStop) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val wellW = boardWidth.toPx()
                                val wellH = boardHeight.toPx()
                                val wellLeft = (size.width - wellW) * 0.5f
                                val wellTop = (size.height - wellH) * 0.5f
                                val cellPx = wellW / TETRIS_COLS
                                val p = clearProg
                                val midRow = boardClear.clearedRows.average().toFloat() + 0.5f
                                val epic = Offset(wellLeft + wellW * 0.5f, wellTop + midRow * cellPx)

                                if (boardClear.isTetris) {
                                    // Мощная золотая и акцентная ударная волна
                                    if (p < 0.55f) {
                                        val w1P = (p / 0.55f).coerceIn(0f, 1f)
                                        val w1Ease = 1f - (1f - w1P) * (1f - w1P)
                                        drawCircle(
                                            color = Color(0xFFFFEA00).copy(alpha = (1f - w1P) * 0.88f),
                                            radius = cellPx * 0.8f + wellW * 0.92f * w1Ease,
                                            center = epic,
                                            style = Stroke(width = (5.0f * (1f - w1P) + 1.4f).dp.toPx())
                                        )
                                    }
                                    if (p in 0.06f..0.72f) {
                                        val w2P = ((p - 0.06f) / 0.66f).coerceIn(0f, 1f)
                                        val w2Ease = 1f - (1f - w2P) * (1f - w2P) * (1f - w2P)
                                        drawCircle(
                                            color = palette.accent.copy(alpha = (1f - w2P) * 0.72f),
                                            radius = cellPx * 0.6f + wellW * 1.15f * w2Ease,
                                            center = epic,
                                            style = Stroke(width = (6.5f * (1f - w2P) + 1.0f).dp.toPx())
                                        )
                                    }

                                    // Горизонтальные лазерные вспышки, вылетающие за рамку стакана
                                    if (p < 0.52f) {
                                        val flareAlpha = (1f - p / 0.52f) * 0.85f
                                        val ext = 20.dp.toPx()
                                        val bandTop = wellTop + boardClear.clearedRows.min() * cellPx
                                        val bandBot = wellTop + (boardClear.clearedRows.max() + 1) * cellPx
                                        val bandMid = (bandTop + bandBot) * 0.5f
                                        val flareH = ((bandBot - bandTop) * (0.45f * (1f - p / 0.52f))).coerceAtLeast(3f)
                                        drawRect(
                                            brush = Brush.horizontalGradient(
                                                colors = listOf(
                                                    Color.Transparent,
                                                    Color(0xFFFFD700).copy(alpha = flareAlpha),
                                                    Color.White.copy(alpha = flareAlpha),
                                                    Color(0xFFFFD700).copy(alpha = flareAlpha),
                                                    Color.Transparent
                                                ),
                                                startX = wellLeft - ext,
                                                endX = wellLeft + wellW + ext
                                            ),
                                            topLeft = Offset(wellLeft - ext, bandMid - flareH * 0.5f),
                                            size = Size(wellW + ext * 2f, flareH)
                                        )
                                    }
                                }

                                // Искры и осколки, вылетающие за пределы стакана
                                val sparkT = ((p - 0.06f) / 0.92f).coerceIn(0f, 1f)
                                if (sparkT > 0f && sparkT < 1f) {
                                    val fade = 1f - sparkT
                                    for (sp in boardClear.sparks) {
                                        val px = wellLeft + (sp.colFrac + sp.vx * sparkT) * cellPx
                                        val py = wellTop + (sp.row + 0.5f + sp.vy * sparkT + 8.5f * sparkT * sparkT) * cellPx
                                        val baseCol = palette.colorForId(sp.colorId)
                                        val col = if (boardClear.isTetris) {
                                            lerp(baseCol, Color(0xFFFFEA00), 0.65f)
                                        } else {
                                            lerp(baseCol, Color.White, 0.55f)
                                        }
                                        if (sp.isSparkStreak) {
                                            val prevT = (sparkT - 0.08f).coerceAtLeast(0f)
                                            val tx = wellLeft + (sp.colFrac + sp.vx * prevT) * cellPx
                                            val ty = wellTop + (sp.row + 0.5f + sp.vy * prevT + 8.5f * prevT * prevT) * cellPx
                                            drawLine(
                                                color = col.copy(alpha = fade * 0.95f),
                                                start = Offset(tx, ty),
                                                end = Offset(px, py),
                                                strokeWidth = (sp.sizeFrac * cellPx * 0.72f * (0.35f + 0.65f * fade)).coerceAtLeast(1.8f),
                                                cap = StrokeCap.Round
                                            )
                                        } else {
                                            val sPx = (sp.sizeFrac * cellPx * (0.4f + 0.6f * fade)).coerceAtLeast(2f)
                                            drawRoundRect(
                                                color = col.copy(alpha = fade * 0.92f),
                                                topLeft = Offset(px - sPx * 0.5f, py - sPx * 0.5f),
                                                size = Size(sPx, sPx),
                                                cornerRadius = CornerRadius(sPx * 0.25f, sPx * 0.25f)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Независимый всплывающий баннер «ТЕТРИС!» / «ТРОЙНАЯ!» / «ДВОЙНАЯ!» (~1.15 сек)
                        if (activeBanner != null) {
                            val bp = bannerProgress.value.coerceIn(0f, 1f)
                            val popScale = when {
                                bp < 0.14f -> 0.55f + (bp / 0.14f) * 0.63f
                                bp < 0.24f -> 1.18f - ((bp - 0.14f) / 0.10f) * 0.14f
                                else -> 1.04f + sin((bp - 0.24f) * 14f) * 0.025f * (1f - bp)
                            }
                            val fadeAlpha = when {
                                bp < 0.08f -> bp / 0.08f
                                bp < 0.72f -> 1f
                                else -> (1f - (bp - 0.72f) / 0.28f).coerceIn(0f, 1f)
                            }
                            val liftY = -28f * ((bp - 0.20f).coerceAtLeast(0f))
                            val accentGold = if (activeBanner.isTetris) Color(0xFFFFD700) else palette.accent
                            Box(
                                modifier = Modifier
                                    .graphicsLayer {
                                        scaleX = popScale
                                        scaleY = popScale
                                        alpha = fadeAlpha
                                        translationY = liftY.dp.toPx()
                                    }
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.Black.copy(alpha = if (activeBanner.isTetris) 0.78f else 0.68f))
                                    .border(1.5.dp, accentGold.copy(alpha = 0.85f), RoundedCornerShape(16.dp))
                                    .padding(horizontal = 18.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = activeBanner.title,
                                        style = if (activeBanner.isTetris) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = accentGold
                                    )
                                    Text(
                                        text = activeBanner.subtitle,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Золотая вспышка экрана при 4-линейном ТЕТРИСЕ!
        val tetrisClear = engine.activeLineClear
        if (tetrisClear != null && tetrisClear.isTetris && (inTetrisHitStop || clearAnimProgress.value < 0.45f)) {
            val p = clearAnimProgress.value.coerceIn(0f, 1f)
            val flashAlpha = if (inTetrisHitStop) 0.40f else ((1f - (p / 0.24f).coerceIn(0f, 1f)) * 0.34f)
            val edgeAlpha = if (inTetrisHitStop) 0.36f else ((1f - (p / 0.45f).coerceIn(0f, 1f)) * 0.38f)
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (flashAlpha > 0.005f) {
                    drawRect(color = lerp(Color(0xFFFFD700), Color.White, 0.55f).copy(alpha = flashAlpha))
                }
                if (edgeAlpha > 0.005f) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.Transparent, Color(0xFFFFB300).copy(alpha = edgeAlpha)),
                            center = Offset(size.width * 0.5f, size.height * 0.5f),
                            radius = size.maxDimension * 0.72f
                        )
                    )
                }
            }
        }
    }
}

private fun triggerTetrisVibration(context: Context, kind: Int) {
    runCatching {
        val effect = when (kind) {
            0 -> VibrationEffect.createOneShot(18L, 100)
            1 -> VibrationEffect.createOneShot(28L, 155)
            else -> VibrationEffect.createWaveform(
                longArrayOf(0L, 45L, 28L, 90L),
                intArrayOf(0, 225, 0, 255),
                -1
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator?.vibrate(effect)
        } else {
            @Suppress("DEPRECATION")
            val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            v?.vibrate(effect)
        }
    }
}

@Composable
private fun ArcadeHoldButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    repeatDelayMs: Long = 60L,
    baseBgColor: Color,
    activeBgColor: Color,
    iconTint: Color,
    onAction: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val currentAction by rememberUpdatedState(onAction)
    var isPressed by remember { mutableStateOf(false) }

    val bgColor = if (isPressed && enabled) activeBgColor else baseBgColor

    Box(
        modifier = Modifier
            .size(58.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bgColor)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    currentAction()
                    val repeatJob = scope.launch {
                        delay(175L)
                        while (true) {
                            currentAction()
                            delay(repeatDelayMs)
                        }
                    }
                    waitForUpOrCancellation()
                    repeatJob.cancel()
                    isPressed = false
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(32.dp),
            tint = iconTint
        )
    }
}

@Composable
private fun TetrisStatCell(label: String, value: String, valueColor: Color, labelColor: Color) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = labelColor
        )
        Text(
            text = value,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = valueColor
        )
    }
}

@Composable
private fun NextPiecePreview(nextType: TetrominoType, palette: TetrisThemePalette) =
    TetrisPiecePreview(label = "Далее", type = nextType, palette = palette)

/** Окошко с фигурой («Далее», «Холд»); null — там пока ничего нет. */
@Composable
private fun TetrisPiecePreview(label: String, type: TetrominoType?, palette: TetrisThemePalette, modifier: Modifier = Modifier) {
    val cells = type?.rotations[0]
    val pieceColor = type?.let { palette.colorForId(it.colorId) } ?: palette.textMuted
    Row(
        modifier = modifier.semantics { contentDescription = "$label: ${type?.name ?: "пусто"}" },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = palette.textMuted
        )
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(width = 48.dp, height = 34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.previewBg)
                .padding(4.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (cells == null) {
                    // пустой холд: тусклая черта вместо фигуры
                    drawLine(
                        color = pieceColor.copy(alpha = 0.55f),
                        start = Offset(size.width * 0.28f, size.height / 2f),
                        end = Offset(size.width * 0.72f, size.height / 2f),
                        strokeWidth = 2f
                    )
                    return@Canvas
                }
                val minX = cells.minOf { it.x }
                val maxX = cells.maxOf { it.x }
                val minY = cells.minOf { it.y }
                val maxY = cells.maxOf { it.y }
                val cols = (maxX - minX + 1).coerceAtLeast(1)
                val rows = (maxY - minY + 1).coerceAtLeast(1)
                val cellPx = minOf(size.width / 4f, size.height / 2f)
                val offsetX = (size.width - cols * cellPx) / 2f
                val offsetY = (size.height - rows * cellPx) / 2f

                for (cell in cells) {
                    val left = offsetX + (cell.x - minX) * cellPx + 1f
                    val top = offsetY + (cell.y - minY) * cellPx + 1f
                    val s = (cellPx - 2f).coerceAtLeast(2f)
                    when (palette.renderStyle) {
                        BlockRenderStyle.NEON_GLOW -> {
                            drawRoundRect(
                                color = pieceColor.copy(alpha = 0.28f),
                                topLeft = Offset(left, top),
                                size = Size(s, s),
                                cornerRadius = CornerRadius(3f, 3f)
                            )
                            drawRoundRect(
                                color = pieceColor,
                                topLeft = Offset(left, top),
                                size = Size(s, s),
                                cornerRadius = CornerRadius(3f, 3f),
                                style = Stroke(width = 1.6f)
                            )
                        }

                        BlockRenderStyle.FLAT_SIMPLE -> {
                            drawRoundRect(
                                color = pieceColor,
                                topLeft = Offset(left, top),
                                size = Size(s, s),
                                cornerRadius = CornerRadius(2.5f, 2.5f)
                            )
                        }

                        BlockRenderStyle.CLASSIC_BEVEL -> {
                            drawRect(
                                color = pieceColor,
                                topLeft = Offset(left, top),
                                size = Size(s, s)
                            )
                            drawRect(
                                color = Color.White.copy(alpha = 0.35f),
                                topLeft = Offset(left, top),
                                size = Size(s, (s * 0.2f).coerceAtLeast(1f))
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawTetrisBlock(
    col: Int,
    row: Float,
    cellPx: Float,
    color: Color,
    style: BlockRenderStyle
) {
    when (style) {
        BlockRenderStyle.NEON_GLOW -> {
            val pad = cellPx * 0.07f
            val left = col * cellPx + pad
            val top = row * cellPx + pad
            val blockSize = (cellPx - pad * 2f).coerceAtLeast(2f)
            val radius = CornerRadius(cellPx * 0.18f, cellPx * 0.18f)

            // Внешнее мягкое неоновое свечение
            drawRoundRect(
                color = color.copy(alpha = 0.28f),
                topLeft = Offset(left - pad * 0.45f, top - pad * 0.45f),
                size = Size(blockSize + pad * 0.9f, blockSize + pad * 0.9f),
                cornerRadius = CornerRadius(cellPx * 0.24f, cellPx * 0.24f),
                style = Stroke(width = (cellPx * 0.12f).coerceAtLeast(2f))
            )
            // Полупрозрачная неоновая заливка
            drawRoundRect(
                color = color.copy(alpha = 0.30f),
                topLeft = Offset(left, top),
                size = Size(blockSize, blockSize),
                cornerRadius = radius
            )
            // Яркий неоновый контур
            drawRoundRect(
                color = color,
                topLeft = Offset(left, top),
                size = Size(blockSize, blockSize),
                cornerRadius = radius,
                style = Stroke(width = (cellPx * 0.09f).coerceAtLeast(1.8f))
            )
            // Внутренний светлый акцентный блик
            drawRoundRect(
                color = lerp(color, Color.White, 0.72f).copy(alpha = 0.82f),
                topLeft = Offset(left + blockSize * 0.24f, top + blockSize * 0.24f),
                size = Size(blockSize * 0.52f, blockSize * 0.52f),
                cornerRadius = CornerRadius(cellPx * 0.09f, cellPx * 0.09f)
            )
        }

        BlockRenderStyle.FLAT_SIMPLE -> {
            val pad = cellPx * 0.06f
            val left = col * cellPx + pad
            val top = row * cellPx + pad
            val blockSize = (cellPx - pad * 2f).coerceAtLeast(2f)
            val radius = CornerRadius(cellPx * 0.14f, cellPx * 0.14f)
            drawRoundRect(
                color = color,
                topLeft = Offset(left, top),
                size = Size(blockSize, blockSize),
                cornerRadius = radius
            )
        }

        BlockRenderStyle.CLASSIC_BEVEL -> {
            val pad = cellPx * 0.03f
            val left = col * cellPx + pad
            val top = row * cellPx + pad
            val s = (cellPx - pad * 2f).coerceAtLeast(2f)
            val bevel = (s * 0.15f).coerceAtLeast(2f)

            drawRect(color = color, topLeft = Offset(left, top), size = Size(s, s))

            val lightColor = lerp(color, Color.White, 0.52f)
            val darkColor = lerp(color, Color.Black, 0.48f)

            // Верхняя и левая светлые грани
            val topPath = Path().apply {
                moveTo(left, top)
                lineTo(left + s, top)
                lineTo(left + s - bevel, top + bevel)
                lineTo(left + bevel, top + bevel)
                lineTo(left + bevel, top + s - bevel)
                lineTo(left, top + s)
                close()
            }
            drawPath(topPath, color = lightColor)

            // Нижняя и правая тёмные грани
            val botPath = Path().apply {
                moveTo(left + s, top)
                lineTo(left + s, top + s)
                lineTo(left, top + s)
                lineTo(left + bevel, top + s - bevel)
                lineTo(left + s - bevel, top + s - bevel)
                lineTo(left + s - bevel, top + bevel)
                close()
            }
            drawPath(botPath, color = darkColor)

            // Центральный квадрат
            drawRect(
                color = lerp(color, Color.White, 0.12f),
                topLeft = Offset(left + bevel * 1.4f, top + bevel * 1.4f),
                size = Size((s - bevel * 2.8f).coerceAtLeast(1f), (s - bevel * 2.8f).coerceAtLeast(1f))
            )
        }
    }
}