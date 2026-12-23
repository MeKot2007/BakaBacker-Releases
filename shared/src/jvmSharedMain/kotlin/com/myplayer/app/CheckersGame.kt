package com.myplayer.app

import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

private const val BOARD_SIZE = 8
private const val CHECKERS_PREFS = "baka_backer_checkers_prefs"

internal enum class CheckersMode(val title: String) {
    VS_BOT("Бот"),
    TWO_PLAYERS("2 игрока"),
    BLUETOOTH("Онлайн / BT")
}

internal enum class CheckersDifficulty(val title: String, val depth: Int, val maxThinkMs: Long) {
    EASY("Лёгкий", 1, 80L),
    MEDIUM("Средний", 3, 200L),
    HARD("Сложный", 5, 350L)
}

internal enum class CheckerColor {
    WHITE,
    BLACK;

    fun opposite(): CheckerColor = if (this == WHITE) BLACK else WHITE
    fun kingRow(): Int = if (this == WHITE) 0 else BOARD_SIZE - 1
    fun forwardRowDelta(): Int = if (this == WHITE) -1 else 1
}

internal data class CheckerPiece(
    val color: CheckerColor,
    val isKing: Boolean = false
)

internal data class CheckersPos(val row: Int, val col: Int)

internal data class CheckersMove(
    val from: CheckersPos,
    val steps: List<CheckersPos>,
    val captured: List<CheckersPos> = emptyList(),
    val finalIsKing: Boolean = false
) {
    val to: CheckersPos get() = steps.last()
}

internal enum class CheckersStatus {
    PLAYING,
    WHITE_WON,
    BLACK_WON,
    DRAW
}

internal data class CheckersSnapshot(
    val board: Array<Array<CheckerPiece?>>,
    val turn: CheckerColor,
    val lastMoveFrom: CheckersPos?,
    val lastMoveTo: CheckersPos?,
    val movesWithoutCaptureOrMan: Int
)

internal data class CheckersMoveAnimation(
    val id: Int,
    val piece: CheckerPiece,
    val waypoints: List<CheckersPos>,
    val capturedPieces: List<Pair<CheckersPos, CheckerPiece>>,
    val destinationPos: CheckersPos,
    val promotedToKing: Boolean
)

internal object CheckersRules {
    private val ALL_DIAGS = arrayOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)

    fun createInitialBoard(): Array<Array<CheckerPiece?>> {
        val b = Array(BOARD_SIZE) { arrayOfNulls<CheckerPiece>(BOARD_SIZE) }
        for (r in 0 until BOARD_SIZE) {
            for (c in 0 until BOARD_SIZE) {
                if ((r + c) % 2 == 1) {
                    if (r < 3) b[r][c] = CheckerPiece(CheckerColor.BLACK, false)
                    else if (r > 4) b[r][c] = CheckerPiece(CheckerColor.WHITE, false)
                }
            }
        }
        return b
    }

    fun copyBoard(board: Array<Array<CheckerPiece?>>): Array<Array<CheckerPiece?>> =
        Array(BOARD_SIZE) { r -> board[r].copyOf() }

    fun generateLegalMoves(board: Array<Array<CheckerPiece?>>, turn: CheckerColor): List<CheckersMove> {
        val captures = ArrayList<CheckersMove>(16)
        for (r in 0 until BOARD_SIZE) {
            for (c in 0 until BOARD_SIZE) {
                val p = board[r][c] ?: continue
                if (p.color != turn) continue
                val start = CheckersPos(r, c)
                findCaptureSequences(
                    board = board,
                    origin = start,
                    curPos = start,
                    curPiece = p,
                    capturedSoFar = emptyList(),
                    stepsSoFar = emptyList(),
                    out = captures
                )
            }
        }
        if (captures.isNotEmpty()) return captures

        val quiet = ArrayList<CheckersMove>(24)
        for (r in 0 until BOARD_SIZE) {
            for (c in 0 until BOARD_SIZE) {
                val p = board[r][c] ?: continue
                if (p.color != turn) continue
                val from = CheckersPos(r, c)
                if (p.isKing) {
                    for ((dr, dc) in ALL_DIAGS) {
                        var nr = r + dr
                        var nc = c + dc
                        while (nr in 0 until BOARD_SIZE && nc in 0 until BOARD_SIZE && board[nr][nc] == null) {
                            quiet.add(
                                CheckersMove(
                                    from = from,
                                    steps = listOf(CheckersPos(nr, nc)),
                                    captured = emptyList(),
                                    finalIsKing = true
                                )
                            )
                            nr += dr
                            nc += dc
                        }
                    }
                } else {
                    val dr = turn.forwardRowDelta()
                    for (dc in intArrayOf(-1, 1)) {
                        val nr = r + dr
                        val nc = c + dc
                        if (nr in 0 until BOARD_SIZE && nc in 0 until BOARD_SIZE && board[nr][nc] == null) {
                            quiet.add(
                                CheckersMove(
                                    from = from,
                                    steps = listOf(CheckersPos(nr, nc)),
                                    captured = emptyList(),
                                    finalIsKing = nr == turn.kingRow()
                                )
                            )
                        }
                    }
                }
            }
        }
        return quiet
    }

    private fun findCaptureSequences(
        board: Array<Array<CheckerPiece?>>,
        origin: CheckersPos,
        curPos: CheckersPos,
        curPiece: CheckerPiece,
        capturedSoFar: List<CheckersPos>,
        stepsSoFar: List<CheckersPos>,
        out: MutableList<CheckersMove>
    ) {
        val continued = ArrayList<CheckersMove>(8)
        val terminal = ArrayList<CheckersMove>(8)

        for ((dr, dc) in ALL_DIAGS) {
            if (curPiece.isKing) {
                var sr = curPos.row + dr
                var sc = curPos.col + dc
                while (sr in 0 until BOARD_SIZE && sc in 0 until BOARD_SIZE) {
                    val cell = board[sr][sc]
                    val pos = CheckersPos(sr, sc)
                    if (cell == null) {
                        sr += dr
                        sc += dc
                        continue
                    }
                    // Захваченная ранее в этой цепочке шашка блокирует путь, как и своя
                    if (cell.color == curPiece.color || pos in capturedSoFar) break

                    // Встретили шашку противника — собираем пустые клетки за ней
                    var lr = sr + dr
                    var lc = sc + dc
                    val landings = ArrayList<CheckersPos>(6)
                    while (lr in 0 until BOARD_SIZE && lc in 0 until BOARD_SIZE && board[lr][lc] == null) {
                        landings.add(CheckersPos(lr, lc))
                        lr += dr
                        lc += dc
                    }
                    if (landings.isNotEmpty()) {
                        val nextCaptured = capturedSoFar + pos
                        val savedOrigin = board[curPos.row][curPos.col]
                        board[curPos.row][curPos.col] = null
                        for (land in landings) {
                            val branchOut = ArrayList<CheckersMove>(4)
                            board[land.row][land.col] = curPiece
                            findCaptureSequences(
                                board = board,
                                origin = origin,
                                curPos = land,
                                curPiece = curPiece,
                                capturedSoFar = nextCaptured,
                                stepsSoFar = stepsSoFar + land,
                                out = branchOut
                            )
                            board[land.row][land.col] = null
                            if (branchOut.isNotEmpty()) {
                                continued.addAll(branchOut)
                            } else {
                                terminal.add(
                                    CheckersMove(
                                        from = origin,
                                        steps = stepsSoFar + land,
                                        captured = nextCaptured,
                                        finalIsKing = true
                                    )
                                )
                            }
                        }
                        board[curPos.row][curPos.col] = savedOrigin
                    }
                    break
                }
            } else {
                val er = curPos.row + dr
                val ec = curPos.col + dc
                val lr = curPos.row + dr * 2
                val lc = curPos.col + dc * 2
                if (lr !in 0 until BOARD_SIZE || lc !in 0 until BOARD_SIZE) continue
                val enemyPos = CheckersPos(er, ec)
                val enemy = board[er][ec] ?: continue
                if (enemy.color == curPiece.color || enemyPos in capturedSoFar) continue
                if (board[lr][lc] != null) continue

                val land = CheckersPos(lr, lc)
                val nextPiece = if (lr == curPiece.color.kingRow()) {
                    curPiece.copy(isKing = true)
                } else {
                    curPiece
                }
                val nextCaptured = capturedSoFar + enemyPos
                val savedOrigin = board[curPos.row][curPos.col]
                board[curPos.row][curPos.col] = null
                board[land.row][land.col] = nextPiece

                val branchOut = ArrayList<CheckersMove>(4)
                findCaptureSequences(
                    board = board,
                    origin = origin,
                    curPos = land,
                    curPiece = nextPiece,
                    capturedSoFar = nextCaptured,
                    stepsSoFar = stepsSoFar + land,
                    out = branchOut
                )
                board[land.row][land.col] = null
                board[curPos.row][curPos.col] = savedOrigin

                if (branchOut.isNotEmpty()) {
                    continued.addAll(branchOut)
                } else {
                    terminal.add(
                        CheckersMove(
                            from = origin,
                            steps = stepsSoFar + land,
                            captured = nextCaptured,
                            finalIsKing = nextPiece.isKing
                        )
                    )
                }
            }
        }

        // По правилам русских шашек: если продолжение боя возможно, нужно бить дальше
        if (continued.isNotEmpty()) {
            out.addAll(continued)
        } else {
            out.addAll(terminal)
        }
    }

    fun applyMove(board: Array<Array<CheckerPiece?>>, move: CheckersMove): Array<Array<CheckerPiece?>> {
        val next = copyBoard(board)
        val moving = next[move.from.row][move.from.col] ?: return next
        next[move.from.row][move.from.col] = null
        for (cap in move.captured) {
            next[cap.row][cap.col] = null
        }
        next[move.to.row][move.to.col] = moving.copy(isKing = moving.isKing || move.finalIsKing)
        return next
    }
}

internal object CheckersBotAi {
    private class SearchContext(val deadlineMs: Long) {
        var nodesVisited: Int = 0
        var timedOut: Boolean = false
    }

    fun chooseBestMove(
        board: Array<Array<CheckerPiece?>>,
        aiColor: CheckerColor,
        difficulty: CheckersDifficulty
    ): CheckersMove? {
        val legal = CheckersRules.generateLegalMoves(board, aiColor)
        if (legal.isEmpty()) return null
        if (legal.size == 1) return legal.first()

        if (difficulty == CheckersDifficulty.EASY) {
            val scored = legal.map { move ->
                val nextBoard = CheckersRules.applyMove(board, move)
                val oppLegal = CheckersRules.generateLegalMoves(nextBoard, aiColor.opposite())
                val score = if (oppLegal.isEmpty()) 100_000 else -evaluate(nextBoard, aiColor.opposite(), oppLegal.size)
                move to score
            }
            val bestScore = scored.maxOf { it.second }
            return scored.filter { it.second >= bestScore - 35 }.random().first
        }

        val deadline = SystemClock.elapsedRealtime() + difficulty.maxThinkMs
        var ordered = orderMoves(legal)
        var overallBestMove = ordered.first()

        for (targetDepth in 1..difficulty.depth) {
            val ctx = SearchContext(deadline)
            var alpha = -1_000_000
            var bestScore = Int.MIN_VALUE
            val bestMovesAtDepth = ArrayList<CheckersMove>(4)

            for (move in ordered) {
                val nextBoard = CheckersRules.applyMove(board, move)
                val valScore = -alphaBeta(
                    board = nextBoard,
                    turn = aiColor.opposite(),
                    depth = targetDepth - 1,
                    alpha = -1_000_000,
                    beta = -alpha,
                    ctx = ctx
                )
                if (ctx.timedOut) break
                if (valScore > bestScore) {
                    bestScore = valScore
                    bestMovesAtDepth.clear()
                    bestMovesAtDepth.add(move)
                } else if (valScore == bestScore) {
                    bestMovesAtDepth.add(move)
                }
                if (valScore > alpha) alpha = valScore
            }

            if (ctx.timedOut) break

            if (bestMovesAtDepth.isNotEmpty()) {
                overallBestMove = bestMovesAtDepth.random()
                // Ставим лучший ход текущей глубины первым для максимального отсечения на следующей
                ordered = listOf(overallBestMove) + ordered.filter { it !== overallBestMove }
            }

            if (bestScore >= 90_000 || SystemClock.elapsedRealtime() >= deadline) break
        }

        return overallBestMove
    }

    private fun orderMoves(moves: List<CheckersMove>): List<CheckersMove> =
        if (moves.size <= 1) moves
        else moves.sortedByDescending { m ->
            m.captured.size * 100 + (if (m.finalIsKing) 35 else 0) + (3 - abs(3 - m.to.col))
        }

    private fun alphaBeta(
        board: Array<Array<CheckerPiece?>>,
        turn: CheckerColor,
        depth: Int,
        alpha: Int,
        beta: Int,
        ctx: SearchContext
    ): Int {
        if ((ctx.nodesVisited and 63) == 0 && SystemClock.elapsedRealtime() >= ctx.deadlineMs) {
            ctx.timedOut = true
            return 0
        }
        ctx.nodesVisited++

        val legal = CheckersRules.generateLegalMoves(board, turn)
        if (legal.isEmpty()) return -100_000 - depth * 10
        if (depth <= 0) return evaluate(board, turn, legal.size)

        val movesToSearch = if (depth <= 1) legal else orderMoves(legal)
        var a = alpha
        var best = -1_000_000
        for (move in movesToSearch) {
            val nextBoard = CheckersRules.applyMove(board, move)
            val score = -alphaBeta(nextBoard, turn.opposite(), depth - 1, -beta, -a, ctx)
            if (ctx.timedOut) return 0
            if (score > best) best = score
            if (score > a) a = score
            if (a >= beta) break
        }
        return best
    }

    private fun evaluate(board: Array<Array<CheckerPiece?>>, perspective: CheckerColor, mobility: Int): Int {
        var score = 0
        for (r in 0 until BOARD_SIZE) {
            for (c in 0 until BOARD_SIZE) {
                val p = board[r][c] ?: continue
                var v = if (p.isKing) 340 else 100
                if (!p.isKing) {
                    val adv = if (p.color == CheckerColor.WHITE) (7 - r) else r
                    v += adv * 6
                    // Защита тылового (золотого) ряда
                    val homeRow = if (p.color == CheckerColor.WHITE) 7 else 0
                    if (r == homeRow) v += 10
                } else if (r in 2..5 && c in 2..5) {
                    v += 16
                }
                if (c in 2..5 && r in 2..5) v += 8
                if (p.color == perspective) score += v else score -= v
            }
        }
        score += mobility * 2
        return score
    }
}

internal object CheckersSession {
    private var engine: CheckersEngine? = null

    fun getOrCreate(context: Context): CheckersEngine {
        return engine ?: CheckersEngine(context.applicationContext).also { engine = it }
    }
}

internal class CheckersEngine(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(CHECKERS_PREFS, Context.MODE_PRIVATE)

    var mode by mutableStateOf(loadMode())
        private set
    var difficulty by mutableStateOf(loadDifficulty())
        private set
    var board by mutableStateOf(CheckersRules.createInitialBoard())
        private set
    var turn by mutableStateOf(CheckerColor.WHITE)
        private set
    var status by mutableStateOf(CheckersStatus.PLAYING)
        private set
    var selectedPos by mutableStateOf<CheckersPos?>(null)
        private set
    var lastMoveFrom by mutableStateOf<CheckersPos?>(null)
        private set
    var lastMoveTo by mutableStateOf<CheckersPos?>(null)
        private set
    var isBotThinking by mutableStateOf(false)
        private set
    var whiteWinsCount by mutableIntStateOf(prefs.getInt("ck_white_wins", 0))
        private set
    var botWinsCount by mutableIntStateOf(prefs.getInt("ck_bot_wins", 0))
        private set
    var boardVersion by mutableIntStateOf(0)
        private set
    var gameNonce by mutableIntStateOf(0)
        private set
    var activeAnimation by mutableStateOf<CheckersMoveAnimation?>(null)
        private set
    var btLocalColor by mutableStateOf(CheckerColor.WHITE)
    var btConnected by mutableStateOf(false)
    var endReason by mutableStateOf<String?>(null)
        private set
    var onLocalBtMove: ((CheckersMove) -> Unit)? = null
    private var animIdCounter = 0

    fun clearAnimation(id: Int) {
        if (activeAnimation?.id == id) activeAnimation = null
    }

    // Состояние пошаговой цепочки взятий для игрока
    private var activeChainStepIndex by mutableIntStateOf(0)
    private var chainMovesPool: List<CheckersMove> = emptyList()
    private var chainCapturedSoFar: List<CheckersPos> = emptyList()
    private var chainPreSnapshot: CheckersSnapshot? = null
    private var movesWithoutCaptureOrMan: Int = 0

    private val undoStack = ArrayList<CheckersSnapshot>(64)

    var legalMoves: List<CheckersMove> = CheckersRules.generateLegalMoves(board, turn)
        private set

    val hasMustCapture: Boolean
        get() = legalMoves.isNotEmpty() && legalMoves.first().captured.isNotEmpty()

    val canUndo: Boolean
        get() = undoStack.isNotEmpty() && !isBotThinking && mode != CheckersMode.BLUETOOTH

    val isChainInProgress: Boolean
        get() = activeChainStepIndex > 0

    private fun loadMode(): CheckersMode {
        val raw = prefs.getString("ck_mode", CheckersMode.VS_BOT.name)
        val parsed = CheckersMode.entries.firstOrNull { it.name == raw } ?: CheckersMode.VS_BOT
        return if (parsed == CheckersMode.BLUETOOTH) CheckersMode.VS_BOT else parsed
    }

    private fun loadDifficulty(): CheckersDifficulty {
        val raw = prefs.getString("ck_diff", CheckersDifficulty.MEDIUM.name)
        return CheckersDifficulty.entries.firstOrNull { it.name == raw } ?: CheckersDifficulty.MEDIUM
    }

    fun selectMode(newMode: CheckersMode) {
        if (newMode == mode) return
        mode = newMode
        if (newMode != CheckersMode.BLUETOOTH) {
            prefs.edit().putString("ck_mode", newMode.name).apply()
        }
        restart()
    }

    fun selectDifficulty(newDiff: CheckersDifficulty) {
        if (newDiff == difficulty) return
        difficulty = newDiff
        prefs.edit().putString("ck_diff", newDiff.name).apply()
        if (mode == CheckersMode.VS_BOT) restart()
    }

    fun restart() {
        board = CheckersRules.createInitialBoard()
        turn = CheckerColor.WHITE
        status = CheckersStatus.PLAYING
        endReason = null
        selectedPos = null
        lastMoveFrom = null
        lastMoveTo = null
        isBotThinking = false
        activeChainStepIndex = 0
        chainMovesPool = emptyList()
        chainCapturedSoFar = emptyList()
        chainPreSnapshot = null
        movesWithoutCaptureOrMan = 0
        undoStack.clear()
        activeAnimation = null
        legalMoves = CheckersRules.generateLegalMoves(board, turn)
        gameNonce++
        boardVersion++
    }

    fun validTargetsForSelection(): Set<CheckersPos> {
        val sel = selectedPos ?: return emptySet()
        return if (activeChainStepIndex > 0) {
            chainMovesPool.mapNotNullTo(HashSet()) { it.steps.getOrNull(activeChainStepIndex) }
        } else {
            legalMoves.filter { it.from == sel }.mapTo(HashSet()) { it.steps.first() }
        }
    }

    fun capturedInActiveChain(): Set<CheckersPos> = chainCapturedSoFar.toHashSet()

    fun mandatoryOriginSquares(): Set<CheckersPos> {
        if (activeChainStepIndex > 0) {
            return selectedPos?.let { setOf(it) } ?: emptySet()
        }
        if (!hasMustCapture) return emptySet()
        return legalMoves.mapTo(HashSet()) { it.from }
    }

    fun onSquareTap(row: Int, col: Int): Boolean {
        if (!canMoveNow()) return false

        val pos = CheckersPos(row, col)

        if (activeChainStepIndex > 0) {
            val matching = chainMovesPool.filter { it.steps.getOrNull(activeChainStepIndex) == pos }
            if (matching.isEmpty()) return false
            advanceInteractiveStep(matching, pos)
            return true
        }

        val sel = selectedPos
        if (sel != null) {
            val matching = legalMoves.filter { it.from == sel && it.steps.firstOrNull() == pos }
            if (matching.isNotEmpty()) {
                chainPreSnapshot = CheckersSnapshot(
                    board = CheckersRules.copyBoard(board),
                    turn = turn,
                    lastMoveFrom = lastMoveFrom,
                    lastMoveTo = lastMoveTo,
                    movesWithoutCaptureOrMan = movesWithoutCaptureOrMan
                )
                advanceInteractiveStep(matching, pos)
                return true
            }
        }

        // Выбор шашки
        val hasMovesFromHere = legalMoves.any { it.from == pos }
        if (hasMovesFromHere) {
            selectedPos = if (selectedPos == pos) null else pos
            boardVersion++
            return true
        }

        if (selectedPos != null) {
            selectedPos = null
            boardVersion++
        }
        return false
    }

    /** Ходить можно: партия идёт, бот не думает и сейчас ход локального игрока. */
    private fun canMoveNow(): Boolean =
        status == CheckersStatus.PLAYING && !isBotThinking &&
            (mode != CheckersMode.VS_BOT || turn == CheckerColor.WHITE) &&
            (mode != CheckersMode.BLUETOOTH || (btConnected && turn == btLocalColor))

    /** С этой клетки шашку можно взять мышью (Desktop); в середине цепочки взятий — нельзя. */
    fun canPickUp(row: Int, col: Int): Boolean =
        canMoveNow() && activeChainStepIndex == 0 && legalMoves.any { it.from == CheckersPos(row, col) }

    /** Начало перетаскивания: клетка выбирается, видны возможные ходы. */
    fun onDragStart(row: Int, col: Int) {
        if (selectedPos != CheckersPos(row, col)) {
            selectedPos = CheckersPos(row, col)
            boardVersion++
        }
    }

    /** Шашку отпустили над клеткой: первый шаг легального хода исполняется как при клике. */
    fun onSquareDrop(fromRow: Int, fromCol: Int, toRow: Int, toCol: Int): Boolean {
        if (!canMoveNow() || activeChainStepIndex > 0) return false
        val from = CheckersPos(fromRow, fromCol)
        val to = CheckersPos(toRow, toCol)
        val matching = legalMoves.filter { it.from == from && it.steps.firstOrNull() == to }
        if (matching.isEmpty()) return false
        selectedPos = from
        chainPreSnapshot = CheckersSnapshot(
            board = CheckersRules.copyBoard(board),
            turn = turn,
            lastMoveFrom = lastMoveFrom,
            lastMoveTo = lastMoveTo,
            movesWithoutCaptureOrMan = movesWithoutCaptureOrMan
        )
        advanceInteractiveStep(matching, to)
        return true
    }

    private fun advanceInteractiveStep(matching: List<CheckersMove>, dest: CheckersPos) {
        val stepIdx = activeChainStepIndex
        val representative = matching.first()

        // Если это единственный/последний шаг — завершаем ход полностью
        val isTerminalHere = matching.all { it.steps.size == stepIdx + 1 }
        if (isTerminalHere) {
            chainPreSnapshot?.let { undoStack.add(it) }
            val origin = representative.from
            val curPos = selectedPos!!
            val movedPiece = board[curPos.row][curPos.col] ?: return
            val stepCapPos = representative.captured.getOrNull(stepIdx)
            val animCaptured = if (stepCapPos != null) {
                board[stepCapPos.row][stepCapPos.col]?.let { listOf(stepCapPos to it) } ?: emptyList()
            } else emptyList()

            val next = CheckersRules.copyBoard(board)
            next[curPos.row][curPos.col] = null
            for (cap in representative.captured) {
                next[cap.row][cap.col] = null
            }
            val becameKing = movedPiece.isKing || representative.finalIsKing || dest.row == turn.kingRow()
            next[dest.row][dest.col] = CheckerPiece(turn, becameKing)

            val wasMan = !movedPiece.isKing
            finalizeTurn(
                nextBoard = next,
                moveFrom = origin,
                moveTo = dest,
                wasCaptureOrManMove = representative.captured.isNotEmpty() || wasMan
            )
            activeAnimation = CheckersMoveAnimation(
                id = ++animIdCounter,
                piece = movedPiece,
                waypoints = listOf(curPos, dest),
                capturedPieces = animCaptured,
                destinationPos = dest,
                promotedToKing = becameKing
            )
            if (mode == CheckersMode.BLUETOOTH) {
                onLocalBtMove?.invoke(representative)
            }
            return
        }

        // Иначе продолжаем пошаговую цепочку взятия
        val cur = selectedPos!!
        val moving = board[cur.row][cur.col]!!
        val next = CheckersRules.copyBoard(board)
        next[cur.row][cur.col] = null
        val becameKing = moving.isKing || dest.row == turn.kingRow()
        next[dest.row][dest.col] = moving.copy(isKing = becameKing)

        board = next
        selectedPos = dest
        activeChainStepIndex = stepIdx + 1
        chainMovesPool = matching.filter { it.steps.size > stepIdx + 1 }
        chainCapturedSoFar = representative.captured.take(stepIdx + 1)
        activeAnimation = CheckersMoveAnimation(
            id = ++animIdCounter,
            piece = moving,
            waypoints = listOf(cur, dest),
            capturedPieces = emptyList(),
            destinationPos = dest,
            promotedToKing = becameKing
        )
        boardVersion++
    }

    suspend fun performBotTurnIfNeeded() {
        if (status != CheckersStatus.PLAYING || mode != CheckersMode.VS_BOT || turn != CheckerColor.BLACK) return
        if (isBotThinking) return
        isBotThinking = true
        try {
            val boardCopy = CheckersRules.copyBoard(board)
            val diff = difficulty
            delay(240L)
            val chosen = withContext(Dispatchers.Default) {
                CheckersBotAi.chooseBestMove(boardCopy, CheckerColor.BLACK, diff)
            }
            if (status == CheckersStatus.PLAYING && turn == CheckerColor.BLACK) {
                if (chosen == null) {
                    status = CheckersStatus.WHITE_WON
                    recordWin(CheckerColor.WHITE)
                    boardVersion++
                } else {
                    val movingPiece = board[chosen.from.row][chosen.from.col] ?: CheckerPiece(CheckerColor.BLACK, false)
                    val capturedList = chosen.captured.mapNotNull { pos ->
                        board[pos.row][pos.col]?.let { pos to it }
                    }
                    val wasMan = !movingPiece.isKing
                    val next = CheckersRules.applyMove(board, chosen)
                    finalizeTurn(
                        nextBoard = next,
                        moveFrom = chosen.from,
                        moveTo = chosen.to,
                        wasCaptureOrManMove = chosen.captured.isNotEmpty() || wasMan
                    )
                    activeAnimation = CheckersMoveAnimation(
                        id = ++animIdCounter,
                        piece = movingPiece,
                        waypoints = listOf(chosen.from) + chosen.steps,
                        capturedPieces = capturedList,
                        destinationPos = chosen.to,
                        promotedToKing = movingPiece.isKing || chosen.finalIsKing
                    )
                }
            }
        } finally {
            isBotThinking = false
        }
    }

    private fun finalizeTurn(
        nextBoard: Array<Array<CheckerPiece?>>,
        moveFrom: CheckersPos,
        moveTo: CheckersPos,
        wasCaptureOrManMove: Boolean
    ) {
        board = nextBoard
        selectedPos = null
        lastMoveFrom = moveFrom
        lastMoveTo = moveTo
        activeChainStepIndex = 0
        chainMovesPool = emptyList()
        chainCapturedSoFar = emptyList()
        chainPreSnapshot = null
        movesWithoutCaptureOrMan = if (wasCaptureOrManMove) 0 else movesWithoutCaptureOrMan + 1

        val nextTurn = turn.opposite()
        turn = nextTurn

        if (movesWithoutCaptureOrMan >= 50) {
            status = CheckersStatus.DRAW
            legalMoves = emptyList()
            boardVersion++
            return
        }

        val nextLegal = CheckersRules.generateLegalMoves(nextBoard, nextTurn)
        legalMoves = nextLegal
        if (nextLegal.isEmpty()) {
            val winner = nextTurn.opposite()
            status = if (winner == CheckerColor.WHITE) CheckersStatus.WHITE_WON else CheckersStatus.BLACK_WON
            recordWin(winner)
        }
        boardVersion++
    }

    private fun recordWin(winner: CheckerColor) {
        if (mode == CheckersMode.VS_BOT) {
            if (winner == CheckerColor.WHITE) {
                whiteWinsCount++
                prefs.edit().putInt("ck_white_wins", whiteWinsCount).apply()
            } else {
                botWinsCount++
                prefs.edit().putInt("ck_bot_wins", botWinsCount).apply()
            }
        }
    }

    fun undo(): Boolean {
        if (!canUndo) return false
        if (activeChainStepIndex > 0 && chainPreSnapshot != null) {
            val snap = chainPreSnapshot!!
            restoreSnapshot(snap)
            return true
        }
        val snap = undoStack.removeAt(undoStack.lastIndex)
        restoreSnapshot(snap)
        return true
    }

    private fun restoreSnapshot(snap: CheckersSnapshot) {
        board = CheckersRules.copyBoard(snap.board)
        turn = snap.turn
        lastMoveFrom = snap.lastMoveFrom
        lastMoveTo = snap.lastMoveTo
        movesWithoutCaptureOrMan = snap.movesWithoutCaptureOrMan
        status = CheckersStatus.PLAYING
        selectedPos = null
        activeChainStepIndex = 0
        chainMovesPool = emptyList()
        chainCapturedSoFar = emptyList()
        chainPreSnapshot = null
        activeAnimation = null
        legalMoves = CheckersRules.generateLegalMoves(board, turn)
        gameNonce++
        boardVersion++
    }

    fun applyRemoteMove(from: CheckersPos, steps: List<CheckersPos>): Boolean {
        if (status != CheckersStatus.PLAYING) return false
        val move = legalMoves.firstOrNull { it.from == from && it.steps == steps } ?: return false
        val movingPiece = board[move.from.row][move.from.col] ?: return false
        val capturedList = move.captured.mapNotNull { pos ->
            board[pos.row][pos.col]?.let { pos to it }
        }
        val wasMan = !movingPiece.isKing
        val next = CheckersRules.applyMove(board, move)
        finalizeTurn(
            nextBoard = next,
            moveFrom = move.from,
            moveTo = move.to,
            wasCaptureOrManMove = move.captured.isNotEmpty() || wasMan
        )
        activeAnimation = CheckersMoveAnimation(
            id = ++animIdCounter,
            piece = movingPiece,
            waypoints = listOf(move.from) + move.steps,
            capturedPieces = capturedList,
            destinationPos = move.to,
            promotedToKing = movingPiece.isKing || move.finalIsKing
        )
        return true
    }

    fun resign(loser: CheckerColor, reason: String) {
        if (status != CheckersStatus.PLAYING) return
        status = if (loser == CheckerColor.WHITE) CheckersStatus.BLACK_WON else CheckersStatus.WHITE_WON
        endReason = reason
        selectedPos = null
        activeChainStepIndex = 0
        chainMovesPool = emptyList()
        chainCapturedSoFar = emptyList()
        chainPreSnapshot = null
        activeAnimation = null
        legalMoves = emptyList()
        boardVersion++
    }

    fun exportBtState(): String {
        val sb = StringBuilder(64)
        for (r in 0 until BOARD_SIZE) {
            for (c in 0 until BOARD_SIZE) {
                val p = board[r][c]
                sb.append(
                    when {
                        p == null -> '.'
                        p.color == CheckerColor.WHITE && p.isKing -> 'W'
                        p.color == CheckerColor.WHITE -> 'w'
                        p.isKing -> 'B'
                        else -> 'b'
                    }
                )
            }
        }
        val turnCode = if (turn == CheckerColor.WHITE) "W" else "B"
        val lmf = lastMoveFrom?.let { "${it.row},${it.col}" } ?: "-"
        val lmt = lastMoveTo?.let { "${it.row},${it.col}" } ?: "-"
        val reasonClean = endReason.orEmpty().replace(";", ",").replace("|", "/")
        return "$sb;$turnCode;${status.name};$movesWithoutCaptureOrMan;$lmf;$lmt;$reasonClean"
    }

    fun importBtState(encoded: String): Boolean {
        val parts = encoded.split(';', limit = 7)
        if (parts.size < 6 || parts[0].length != 64) return false
        val newBoard = Array(BOARD_SIZE) { arrayOfNulls<CheckerPiece>(BOARD_SIZE) }
        val chars = parts[0]
        for (i in 0 until 64) {
            val r = i / BOARD_SIZE
            val c = i % BOARD_SIZE
            newBoard[r][c] = when (chars[i]) {
                'w' -> CheckerPiece(CheckerColor.WHITE, false)
                'W' -> CheckerPiece(CheckerColor.WHITE, true)
                'b' -> CheckerPiece(CheckerColor.BLACK, false)
                'B' -> CheckerPiece(CheckerColor.BLACK, true)
                '.' -> null
                else -> return false
            }
        }
        val newTurn = when (parts[1]) {
            "W" -> CheckerColor.WHITE
            "B" -> CheckerColor.BLACK
            else -> return false
        }
        val newStatus = CheckersStatus.entries.firstOrNull { it.name == parts[2] } ?: return false
        val newMovesNoCap = parts[3].toIntOrNull() ?: 0
        fun parsePos(raw: String): CheckersPos? {
            if (raw == "-") return null
            val seg = raw.split(',')
            if (seg.size != 2) return null
            val r = seg[0].toIntOrNull() ?: return null
            val c = seg[1].toIntOrNull() ?: return null
            return if (r in 0..7 && c in 0..7) CheckersPos(r, c) else null
        }

        board = newBoard
        turn = newTurn
        status = newStatus
        movesWithoutCaptureOrMan = newMovesNoCap
        lastMoveFrom = parsePos(parts[4])
        lastMoveTo = parsePos(parts[5])
        endReason = parts.getOrNull(6)?.takeIf { it.isNotBlank() }
        selectedPos = null
        activeChainStepIndex = 0
        chainMovesPool = emptyList()
        chainCapturedSoFar = emptyList()
        chainPreSnapshot = null
        undoStack.clear()
        activeAnimation = null
        legalMoves = if (status == CheckersStatus.PLAYING) CheckersRules.generateLegalMoves(board, turn) else emptyList()
        gameNonce++
        boardVersion++
        return true
    }

    fun countPieces(color: CheckerColor): Int {
        var count = 0
        for (r in 0 until BOARD_SIZE) {
            for (c in 0 until BOARD_SIZE) {
                if (board[r][c]?.color == color) count++
            }
        }
        return count
    }
}

@Composable
fun CheckersScreen(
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
    val engine = remember { CheckersSession.getOrCreate(context) }
    val btManager = remember { BluetoothDuelManager(context.applicationContext, BtGameType.CHECKERS) }
    var showResignDialog by remember { mutableStateOf(false) }
    var localRematchRequested by remember { mutableStateOf(false) }
    var peerRematchRequested by remember { mutableStateOf(false) }

    val palette = remember(gameTheme, appTheme, amoledBlack, gameSecondaryTheme) {
        gameTheme.checkersPalette(appTheme, amoledBlack, gameSecondaryTheme)
    }

    DisposableEffect(btManager) {
        btManager.onHostStateRequested = { engine.exportBtState() }
        btManager.onConnectedFresh = { hostPlaysWhite ->
            val localColor = if (btManager.role == BtRole.HOST) {
                if (hostPlaysWhite) CheckerColor.WHITE else CheckerColor.BLACK
            } else {
                if (hostPlaysWhite) CheckerColor.BLACK else CheckerColor.WHITE
            }
            engine.btLocalColor = localColor
            engine.btConnected = true
            localRematchRequested = false
            peerRematchRequested = false
            engine.restart()
        }
        btManager.onConnectedReconnect = { hostPlaysWhite, payload ->
            val localColor = if (btManager.role == BtRole.HOST) {
                if (hostPlaysWhite) CheckerColor.WHITE else CheckerColor.BLACK
            } else {
                if (hostPlaysWhite) CheckerColor.BLACK else CheckerColor.WHITE
            }
            engine.btLocalColor = localColor
            engine.btConnected = true
            if (btManager.role == BtRole.GUEST && payload.isNotBlank()) {
                engine.importBtState(payload)
            }
        }
        btManager.onPacketReceived = { packet ->
            when (packet) {
                is BtPacket.CheckersMovePacket -> {
                    engine.applyRemoteMove(
                        from = CheckersPos(packet.fromRow, packet.fromCol),
                        steps = packet.steps.map { CheckersPos(it.first, it.second) }
                    )
                }
                is BtPacket.SyncState -> {
                    val localColor = if (btManager.role == BtRole.HOST) {
                        if (packet.hostPlaysWhite) CheckerColor.WHITE else CheckerColor.BLACK
                    } else {
                        if (packet.hostPlaysWhite) CheckerColor.BLACK else CheckerColor.WHITE
                    }
                    engine.btLocalColor = localColor
                    engine.importBtState(packet.statePayload)
                }
                BtPacket.Resign -> {
                    engine.resign(engine.btLocalColor.opposite(), "Соперник сдался")
                }
                BtPacket.RematchRequest -> {
                    peerRematchRequested = true
                    if (localRematchRequested && btManager.role == BtRole.HOST) {
                        val newHostWhite = !btManager.hostPlaysWhite
                        btManager.hostPlaysWhite = newHostWhite
                        btManager.sendPacket(BtPacket.RematchAccept(newHostWhite))
                        engine.btLocalColor = if (newHostWhite) CheckerColor.WHITE else CheckerColor.BLACK
                        localRematchRequested = false
                        peerRematchRequested = false
                        engine.restart()
                    }
                }
                is BtPacket.RematchAccept -> {
                    btManager.hostPlaysWhite = packet.newHostPlaysWhite
                    engine.btLocalColor = if (btManager.role == BtRole.HOST) {
                        if (packet.newHostPlaysWhite) CheckerColor.WHITE else CheckerColor.BLACK
                    } else {
                        if (packet.newHostPlaysWhite) CheckerColor.BLACK else CheckerColor.WHITE
                    }
                    localRematchRequested = false
                    peerRematchRequested = false
                    engine.restart()
                }
                else -> Unit
            }
        }
        engine.onLocalBtMove = { move ->
            btManager.sendPacket(
                BtPacket.CheckersMovePacket(
                    fromRow = move.from.row,
                    fromCol = move.from.col,
                    steps = move.steps.map { it.row to it.col }
                )
            )
        }
        onDispose {
            engine.onLocalBtMove = null
            btManager.dispose()
        }
    }

    LaunchedEffect(btManager.connectionState) {
        engine.btConnected = (btManager.connectionState == BtConnectionState.CONNECTED)
    }

    val currentAnimId = engine.activeAnimation?.id
    val moveAnimProgress = remember(currentAnimId) { Animatable(0f) }

    LaunchedEffect(currentAnimId) {
        val anim = engine.activeAnimation ?: return@LaunchedEffect
        val hops = (anim.waypoints.size - 1).coerceAtLeast(1)
        moveAnimProgress.animateTo(
            targetValue = hops.toFloat(),
            animationSpec = tween(durationMillis = hops * 215, easing = FastOutSlowInEasing)
        )
        engine.clearAnimation(anim.id)
    }

    LaunchedEffect(engine.turn, engine.status, engine.mode, engine.gameNonce) {
        engine.performBotTurnIfNeeded()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = palette.screenBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Верхняя панель
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (engine.mode == CheckersMode.BLUETOOTH) {
                            btManager.disconnect(sendBye = true, resetMatch = true)
                        }
                        onClose()
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Закрыть", tint = palette.textPrimary)
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                    Text(
                        text = "Шашки",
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
                if (engine.mode == CheckersMode.BLUETOOTH) {
                    if (btManager.hasActiveMatch && btManager.connectionState == BtConnectionState.CONNECTED && engine.status == CheckersStatus.PLAYING) {
                        IconButton(onClick = { showResignDialog = true }, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.Rounded.Flag, contentDescription = "Сдаться", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    if (btManager.hasActiveMatch || btManager.connectionState != BtConnectionState.IDLE) {
                        IconButton(
                            onClick = {
                                btManager.disconnect(sendBye = true, resetMatch = true)
                                localRematchRequested = false
                                peerRematchRequested = false
                                engine.restart()
                            },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(Icons.Rounded.BluetoothDisabled, contentDescription = "Отключиться", tint = palette.textPrimary)
                        }
                    }
                } else {
                    IconButton(
                        onClick = { if (engine.undo()) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                        enabled = engine.canUndo,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Undo,
                            contentDescription = "Отменить ход",
                            tint = if (engine.canUndo) palette.textPrimary else palette.textMuted.copy(alpha = 0.35f)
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
                    onRestart = { engine.restart() },
                    restartLabel = "Новая игра",
                    restartEnabled = engine.mode != CheckersMode.BLUETOOTH
                )
            }

            Spacer(Modifier.height(6.dp))

            // Переключатель режима: Бот / 2 игрока / Bluetooth
            Row(
                modifier = Modifier
                    .adaptiveContentWidth().fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.cardBg)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CheckersMode.entries.forEach { m ->
                    val selected = m == engine.mode
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) palette.accent else Color.Transparent)
                            .clickable {
                                val prevMode = engine.mode
                                engine.selectMode(m)
                                if (prevMode == CheckersMode.BLUETOOTH && m != CheckersMode.BLUETOOTH) {
                                    btManager.disconnect(sendBye = true, resetMatch = true)
                                    localRematchRequested = false
                                    peerRematchRequested = false
                                }
                            }
                            .padding(vertical = 7.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = when (m) {
                                CheckersMode.VS_BOT -> Icons.Rounded.SmartToy
                                CheckersMode.TWO_PLAYERS -> Icons.Rounded.Person
                                CheckersMode.BLUETOOTH -> Icons.Rounded.Bluetooth
                            },
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = if (selected) palette.onAccent else palette.textMuted
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = m.title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) palette.onAccent else palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (engine.mode == CheckersMode.VS_BOT) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .adaptiveContentWidth().fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.cardBg)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CheckersDifficulty.entries.forEach { diff ->
                        val sel = diff == engine.difficulty
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (sel) palette.accent.copy(alpha = 0.24f) else Color.Transparent)
                                .border(
                                    width = if (sel) 1.dp else 0.dp,
                                    color = if (sel) palette.accent else Color.Transparent,
                                    shape = RoundedCornerShape(9.dp)
                                )
                                .clickable { engine.selectDifficulty(diff) }
                                .padding(vertical = 5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = diff.title,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                color = if (sel) palette.accent else palette.textMuted
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            if (engine.mode == CheckersMode.BLUETOOTH && !btManager.hasActiveMatch) {
                Spacer(Modifier.height(10.dp))
                BluetoothLobbyPanel(
                    manager = btManager,
                    accent = palette.accent,
                    onAccent = palette.onAccent,
                    cardBg = palette.cardBg,
                    frameBg = palette.frameBg,
                    textPrimary = palette.textPrimary,
                    textMuted = palette.textMuted,
                    modifier = Modifier.weight(1f).adaptiveContentWidth().fillMaxWidth()
                )
            } else {
            // Панель статуса партии
            CheckersStatusBar(
                whiteCount = engine.countPieces(CheckerColor.WHITE),
                blackCount = engine.countPieces(CheckerColor.BLACK),
                turn = engine.turn,
                isBotMode = engine.mode == CheckersMode.VS_BOT,
                isBtMode = engine.mode == CheckersMode.BLUETOOTH,
                btLocalColor = engine.btLocalColor,
                btPeerName = btManager.peerName,
                isBotThinking = engine.isBotThinking,
                mustCapture = engine.hasMustCapture,
                isChain = engine.isChainInProgress,
                whiteWins = engine.whiteWinsCount,
                botWins = engine.botWinsCount,
                palette = palette
            )

            Spacer(Modifier.height(10.dp))

            // Доска 8x8
            val flipBoard = engine.mode == CheckersMode.BLUETOOTH && engine.btLocalColor == CheckerColor.BLACK
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                // Доска ограничена меньшей стороной и не растёт больше 640 dp на больших планшетах

                val boardSide = AdaptiveLayoutMath.squareBoardSideDp(maxWidth.value, maxHeight.value, maxSideDp = 640f).dp
                val validTargets = remember(engine.boardVersion, engine.selectedPos) { engine.validTargetsForSelection() }
                val mandatoryOrigins = remember(engine.boardVersion) { engine.mandatoryOriginSquares() }
                val capturedInChain = remember(engine.boardVersion) { engine.capturedInActiveChain() }

                val frameCorner = if (palette.isClassicWood) 10.dp else 14.dp
                Box(
                    modifier = Modifier
                        .size(boardSide)
                        .clip(RoundedCornerShape(frameCorner))
                        .background(palette.frameBg)
                        .border(2.dp, palette.frameBorder, RoundedCornerShape(frameCorner))
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // Desktop: шашку несут за курсором с тем же захватом, с каким её взяли
                    var dragFrom by remember { mutableStateOf<Pair<Int, Int>?>(null) }
                    var dragPos by remember { mutableStateOf(Offset.Zero) }
                    var grabDelta by remember { mutableStateOf(Offset.Zero) }
                    var boardPx by remember { mutableStateOf(0) }
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(6.dp))
                            .testTag("checkers-board")
                            .onSizeChanged { boardPx = it.width }
                            .boardDrag(
                                cellAt = { offset ->
                                    if (boardPx <= 0) {
                                        null
                                    } else {
                                        val cellPx = boardPx / BOARD_SIZE.toFloat()
                                        val dispCol = (offset.x / cellPx).toInt().coerceIn(0, BOARD_SIZE - 1)
                                        val dispRow = (offset.y / cellPx).toInt().coerceIn(0, BOARD_SIZE - 1)
                                        flipBoardCoord(dispRow, flipBoard) to flipBoardCoord(dispCol, flipBoard)
                                    }
                                },
                                canPickUp = { row, col -> engine.canPickUp(row, col) },
                                onTap = { row, col ->
                                    if (engine.onSquareTap(row, col)) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                },
                                onDrop = { fromRow, fromCol, toRow, toCol ->
                                    if (engine.onSquareDrop(fromRow, fromCol, toRow, toCol)) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                },
                                onDrag = { from, position ->
                                    if (from != null && dragFrom != from) {
                                        val cellPx = boardPx / BOARD_SIZE.toFloat()
                                        grabDelta = position - Offset(
                                            (flipBoardCoord(from.second, flipBoard) + 0.5f) * cellPx,
                                            (flipBoardCoord(from.first, flipBoard) + 0.5f) * cellPx
                                        )
                                        engine.onDragStart(from.first, from.second)
                                    }
                                    dragFrom = from
                                    dragPos = position
                                }
                            )
                    ) {
                        @Suppress("UNUSED_VARIABLE")
                        val v = engine.boardVersion
                        val cellPx = size.width / BOARD_SIZE.toFloat()
                        val anim = engine.activeAnimation
                        val animProg = moveAnimProgress.value

                        for (r in 0 until BOARD_SIZE) {
                            for (c in 0 until BOARD_SIZE) {
                                val dispR = flipBoardCoord(r, flipBoard)
                                val dispC = flipBoardCoord(c, flipBoard)
                                val isDark = (r + c) % 2 == 1
                                val pos = CheckersPos(r, c)
                                val topLeft = Offset(dispC * cellPx, dispR * cellPx)
                                drawRect(
                                    color = if (isDark) palette.darkSquare else palette.lightSquare,
                                    topLeft = topLeft,
                                    size = Size(cellPx, cellPx)
                                )

                                if (pos == engine.lastMoveFrom || pos == engine.lastMoveTo) {
                                    val totalHops = if (anim != null) (anim.waypoints.size - 1).coerceAtLeast(1).toFloat() else 1f
                                    val destFade = if (anim != null && pos == engine.lastMoveTo) {
                                        (animProg / totalHops).coerceIn(0f, 1f)
                                    } else 1f
                                    if (destFade > 0.02f) {
                                        drawRect(
                                            color = palette.lastMoveTint.copy(alpha = palette.lastMoveTint.alpha * destFade),
                                            topLeft = topLeft,
                                            size = Size(cellPx, cellPx)
                                        )
                                    }
                                }

                                if (pos == engine.selectedPos && anim == null) {
                                    drawRect(
                                        color = palette.selectionRing.copy(alpha = 0.25f),
                                        topLeft = topLeft,
                                        size = Size(cellPx, cellPx)
                                    )
                                    drawRect(
                                        color = palette.selectionRing,
                                        topLeft = topLeft + Offset(1.5f, 1.5f),
                                        size = Size(cellPx - 3f, cellPx - 3f),
                                        style = Stroke(width = 2.5.dp.toPx())
                                    )
                                } else if (pos in mandatoryOrigins && engine.status == CheckersStatus.PLAYING && !engine.isBotThinking && anim == null &&
                                    (engine.mode != CheckersMode.BLUETOOTH || engine.turn == engine.btLocalColor)
                                ) {
                                    drawCircle(
                                        color = palette.captureHintRing.copy(alpha = 0.85f),
                                        radius = cellPx * 0.43f,
                                        center = Offset((dispC + 0.5f) * cellPx, (dispR + 0.5f) * cellPx),
                                        style = Stroke(width = 2.2.dp.toPx())
                                    )
                                }

                                val piece = engine.board[r][c]
                                val hiddenByAnim = anim != null && pos == anim.destinationPos
                                if (piece != null && !hiddenByAnim) {
                                    val isDimmedCaptured = pos in capturedInChain
                                    val scaleBoost = if (anim == null && pos == engine.selectedPos) 1.07f else 1f
                                    drawCheckerPiece(
                                        center = Offset((dispC + 0.5f) * cellPx, (dispR + 0.5f) * cellPx),
                                        radius = cellPx * 0.37f * scaleBoost,
                                        piece = piece,
                                        palette = palette,
                                        alpha = if (isDimmedCaptured) 0.28f else 1f
                                    )
                                }

                                if (anim == null && pos in validTargets) {
                                    val center = Offset((dispC + 0.5f) * cellPx, (dispR + 0.5f) * cellPx)
                                    drawCircle(
                                        color = palette.validMoveDot.copy(alpha = 0.26f),
                                        radius = cellPx * 0.25f,
                                        center = center
                                    )
                                    drawCircle(
                                        color = palette.validMoveDot,
                                        radius = cellPx * 0.14f,
                                        center = center
                                    )
                                }
                            }
                        }

                        if (anim != null) {
                            val totalHops = (anim.waypoints.size - 1).coerceAtLeast(1)
                            val clampedProg = animProg.coerceIn(0f, totalHops.toFloat())

                            anim.capturedPieces.forEachIndexed { capIdx, (capPos, capPiece) ->
                                val fade = (1f - ((clampedProg - capIdx - 0.2f) / 0.55f)).coerceIn(0f, 1f)
                                if (fade > 0.02f) {
                                    val capDispC = flipBoardCoord(capPos.col, flipBoard)
                                    val capDispR = flipBoardCoord(capPos.row, flipBoard)
                                    drawCheckerPiece(
                                        center = Offset((capDispC + 0.5f) * cellPx, (capDispR + 0.5f) * cellPx),
                                        radius = cellPx * 0.37f * (0.72f + 0.28f * fade),
                                        piece = capPiece,
                                        palette = palette,
                                        alpha = fade
                                    )
                                }
                            }

                            val hopIdx = if (clampedProg >= totalHops.toFloat()) {
                                totalHops - 1
                            } else {
                                floor(clampedProg).toInt().coerceIn(0, totalHops - 1)
                            }
                            val localT = if (clampedProg >= totalHops.toFloat()) {
                                1f
                            } else {
                                (clampedProg - hopIdx).coerceIn(0f, 1f)
                            }
                            val eased = localT * localT * (3f - 2f * localT)
                            val fromWp = anim.waypoints[hopIdx]
                            val toWp = anim.waypoints[hopIdx + 1]
                            val fromDispC = flipBoardCoord(fromWp.col, flipBoard)
                            val fromDispR = flipBoardCoord(fromWp.row, flipBoard)
                            val toDispC = flipBoardCoord(toWp.col, flipBoard)
                            val toDispR = flipBoardCoord(toWp.row, flipBoard)
                            val cx = ((fromDispC + (toDispC - fromDispC) * eased) + 0.5f) * cellPx
                            val cy = ((fromDispR + (toDispR - fromDispR) * eased) + 0.5f) * cellPx
                            val lift = sin(localT * PI).toFloat()
                            val showKing = anim.piece.isKing || (anim.promotedToKing && clampedProg >= totalHops - 0.25f)
                            drawCheckerPiece(
                                center = Offset(cx, cy - lift * cellPx * 0.08f),
                                radius = cellPx * 0.37f * (1f + lift * 0.13f),
                                piece = anim.piece.copy(isKing = showKing),
                                palette = palette,
                                alpha = 1f
                            )
                        }
                    }

                    if (engine.status != CheckersStatus.PLAYING) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.screenBg.copy(alpha = 0.86f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(16.dp)
                            ) {
                                val title = when {
                                    engine.mode == CheckersMode.BLUETOOTH -> when (engine.status) {
                                        CheckersStatus.WHITE_WON -> if (engine.btLocalColor == CheckerColor.WHITE) "ПОБЕДА!" else "ПОРАЖЕНИЕ"
                                        CheckersStatus.BLACK_WON -> if (engine.btLocalColor == CheckerColor.BLACK) "ПОБЕДА!" else "ПОРАЖЕНИЕ"
                                        CheckersStatus.DRAW -> "НИЧЬЯ"
                                        CheckersStatus.PLAYING -> ""
                                    }
                                    engine.status == CheckersStatus.WHITE_WON -> if (engine.mode == CheckersMode.VS_BOT) "ПОБЕДА!" else "ПОБЕДА БЕЛЫХ!"
                                    engine.status == CheckersStatus.BLACK_WON -> if (engine.mode == CheckersMode.VS_BOT) "БОТ ПОБЕДИЛ" else "ПОБЕДА ЧЁРНЫХ!"
                                    engine.status == CheckersStatus.DRAW -> "НИЧЬЯ"
                                    else -> ""
                                }
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = palette.accent
                                )
                                Spacer(Modifier.height(6.dp))
                                val subtitleText = engine.endReason
                                    ?: "Русские шашки • Белых: ${engine.countPieces(CheckerColor.WHITE)}, Чёрных: ${engine.countPieces(CheckerColor.BLACK)}"
                                Text(
                                    text = subtitleText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textMuted
                                )
                                Spacer(Modifier.height(16.dp))
                                if (engine.mode == CheckersMode.BLUETOOTH) {
                                    val connected = btManager.connectionState == BtConnectionState.CONNECTED
                                    if (connected) {
                                        val rematchLabel = when {
                                            localRematchRequested -> "Ждём соперника..."
                                            peerRematchRequested -> "Принять реванш (смена цвета)"
                                            else -> "Предложить реванш"
                                        }
                                        Button(
                                            onClick = {
                                                localRematchRequested = true
                                                if (peerRematchRequested && btManager.role == BtRole.HOST) {
                                                    val newHostWhite = !btManager.hostPlaysWhite
                                                    btManager.hostPlaysWhite = newHostWhite
                                                    btManager.sendPacket(BtPacket.RematchAccept(newHostWhite))
                                                    engine.btLocalColor = if (newHostWhite) CheckerColor.WHITE else CheckerColor.BLACK
                                                    localRematchRequested = false
                                                    peerRematchRequested = false
                                                    engine.restart()
                                                } else {
                                                    btManager.sendPacket(BtPacket.RematchRequest)
                                                }
                                            },
                                            enabled = !localRematchRequested
                                        ) {
                                            Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(rematchLabel)
                                        }
                                        Spacer(Modifier.height(8.dp))
                                    }
                                    OutlinedButton(onClick = {
                                        btManager.disconnect(sendBye = true, resetMatch = true)
                                        localRematchRequested = false
                                        peerRematchRequested = false
                                        engine.restart()
                                    }) {
                                        Text("Выйти в лобби")
                                    }
                                } else {
                                    Button(onClick = { engine.restart() }) {
                                        Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Играть снова")
                                    }
                                }
                            }
                        }
                    }

                    if (engine.mode == CheckersMode.BLUETOOTH && btManager.connectionState != BtConnectionState.CONNECTED) {
                        BluetoothDisconnectOverlay(
                            manager = btManager,
                            accent = palette.accent,
                            onAccent = palette.onAccent,
                            cardBg = palette.cardBg,
                            screenBg = palette.screenBg,
                            textPrimary = palette.textPrimary,
                            textMuted = palette.textMuted,
                            onExitToLobby = {
                                btManager.disconnect(sendBye = false, resetMatch = true)
                                localRematchRequested = false
                                peerRematchRequested = false
                                engine.restart()
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = "Русские шашки: взятие обязательно • бить можно назад • дальнобойная дамка",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            }
        }
    }

    if (showResignDialog) {
        AlertDialog(
            onDismissRequest = { showResignDialog = false },
            title = { Text("Сдаться в партии?") },
            text = { Text("Соперник получит победу, а партия по Bluetooth завершится.") },
            confirmButton = {
                Button(onClick = {
                    showResignDialog = false
                    btManager.sendPacket(BtPacket.Resign)
                    engine.resign(engine.btLocalColor, "Вы сдались")
                }) { Text("Сдаться") }
            },
            dismissButton = {
                TextButton(onClick = { showResignDialog = false }) { Text("Отмена") }
            }
        )
    }
}

@Composable
private fun CheckersStatusBar(
    whiteCount: Int,
    blackCount: Int,
    turn: CheckerColor,
    isBotMode: Boolean,
    isBtMode: Boolean,
    btLocalColor: CheckerColor,
    btPeerName: String?,
    isBotThinking: Boolean,
    mustCapture: Boolean,
    isChain: Boolean,
    whiteWins: Int,
    botWins: Int,
    palette: CheckersThemePalette
) {
    Row(
        modifier = Modifier
            .adaptiveContentWidth().fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.cardBg)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(palette.whitePieceFill)
                    .border(2.dp, palette.whitePieceRing, CircleShape)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = whiteCount.toString(),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val statusLabel = when {
                isBotThinking -> "Бот думает..."
                isBtMode -> {
                    val myTurn = turn == btLocalColor
                    val colorHint = if (btLocalColor == CheckerColor.WHITE) "Белые" else "Чёрные"
                    when {
                        myTurn && isChain -> "Продолжите взятие!"
                        myTurn && mustCapture -> "Обязательное взятие!"
                        myTurn -> "Ваш ход ($colorHint)"
                        else -> "Ход соперника"
                    }
                }
                isChain -> "Продолжите взятие!"
                mustCapture -> "Обязательное взятие!"
                turn == CheckerColor.WHITE -> if (isBotMode) "Ваш ход (Белые)" else "Ход белых"
                else -> if (isBotMode) "Ход бота" else "Ход чёрных"
            }
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (mustCapture || isChain) palette.captureHintRing else palette.accent
            )
            if (isBtMode && !btPeerName.isNullOrBlank()) {
                Text(
                    text = "Bluetooth • $btPeerName",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (isBotMode && (whiteWins > 0 || botWins > 0)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.EmojiEvents, null, tint = Color(0xFFF5C518), modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "$whiteWins : $botWins",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = blackCount.toString(),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary
            )
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(palette.blackPieceFill)
                    .border(2.dp, palette.blackPieceRing, CircleShape)
            )
        }
    }
}

private fun DrawScope.drawCheckerPiece(
    center: Offset,
    radius: Float,
    piece: CheckerPiece,
    palette: CheckersThemePalette,
    alpha: Float
) {
    val fill = (if (piece.color == CheckerColor.WHITE) palette.whitePieceFill else palette.blackPieceFill).copy(alpha = alpha)
    val ring = (if (piece.color == CheckerColor.WHITE) palette.whitePieceRing else palette.blackPieceRing).copy(alpha = alpha)

    if (palette.isNeon) {
        drawCircle(
            color = ring.copy(alpha = 0.25f * alpha),
            radius = radius * 1.14f,
            center = center
        )
    } else {
        drawCircle(
            color = Color.Black.copy(alpha = 0.28f * alpha),
            radius = radius,
            center = center + Offset(0f, radius * 0.12f)
        )
    }

    drawCircle(color = fill, radius = radius, center = center)
    drawCircle(
        color = ring,
        radius = radius,
        center = center,
        style = Stroke(width = (radius * 0.14f).coerceAtLeast(2f))
    )

    if (palette.isClassicWood || palette.isNeon) {
        drawCircle(
            color = lerp(ring, Color.White, 0.28f).copy(alpha = 0.45f * alpha),
            radius = radius * 0.68f,
            center = center,
            style = Stroke(width = (radius * 0.08f).coerceAtLeast(1.2f))
        )
    }

    if (piece.isKing) {
        val crownColor = (if (piece.color == CheckerColor.WHITE) palette.crownWhite else palette.crownBlack).copy(alpha = alpha)
        val cw = radius * 0.92f
        val ch = radius * 0.66f
        val path = Path().apply {
            moveTo(center.x - cw * 0.5f, center.y + ch * 0.42f)
            lineTo(center.x - cw * 0.55f, center.y - ch * 0.25f)
            lineTo(center.x - cw * 0.20f, center.y + ch * 0.08f)
            lineTo(center.x, center.y - ch * 0.45f)
            lineTo(center.x + cw * 0.20f, center.y + ch * 0.08f)
            lineTo(center.x + cw * 0.55f, center.y - ch * 0.25f)
            lineTo(center.x + cw * 0.5f, center.y + ch * 0.42f)
            close()
        }
        drawPath(path, color = crownColor)
        drawPath(
            path,
            color = Color.Black.copy(alpha = 0.35f * alpha),
            style = Stroke(width = 1.4f, join = StrokeJoin.Round, cap = StrokeCap.Round)
        )
    }
}
