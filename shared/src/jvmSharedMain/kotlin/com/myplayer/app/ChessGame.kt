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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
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
import kotlin.math.sin

private const val CHESS_BOARD_SIZE = 8
private const val CHESS_PREFS = "baka_backer_chess_prefs"

internal enum class ChessMode(val title: String) {
    VS_BOT("Бот"),
    TWO_PLAYERS("2 игрока"),
    BLUETOOTH("Онлайн / BT")
}

internal enum class ChessDifficulty(val title: String, val depth: Int, val maxThinkMs: Long) {
    EASY("Лёгкий", 1, 100L),
    MEDIUM("Средний", 2, 240L),
    HARD("Сложный", 3, 420L)
}

internal enum class ChessColor {
    WHITE,
    BLACK;

    fun opposite(): ChessColor = if (this == WHITE) BLACK else WHITE
    fun pawnDir(): Int = if (this == WHITE) -1 else 1
    fun promotionRow(): Int = if (this == WHITE) 0 else 7
    fun backRow(): Int = if (this == WHITE) 7 else 0
}

internal enum class ChessPieceType(val material: Int) {
    PAWN(100),
    KNIGHT(320),
    BISHOP(330),
    ROOK(500),
    QUEEN(900),
    KING(20_000)
}

internal data class ChessPiece(
    val color: ChessColor,
    val type: ChessPieceType
)

internal data class ChessPos(val row: Int, val col: Int)

internal data class ChessCastlingRights(
    val wK: Boolean = true,
    val wQ: Boolean = true,
    val bK: Boolean = true,
    val bQ: Boolean = true
)

internal data class ChessMove(
    val from: ChessPos,
    val to: ChessPos,
    val promotion: ChessPieceType? = null,
    val isCastleKingSide: Boolean = false,
    val isCastleQueenSide: Boolean = false,
    val isEnPassant: Boolean = false
)

internal data class ChessPositionState(
    val board: Array<Array<ChessPiece?>>,
    val turn: ChessColor,
    val castling: ChessCastlingRights,
    val enPassantTarget: ChessPos?,
    val halfMoveClock: Int
)

internal enum class ChessStatus {
    PLAYING,
    WHITE_WON,
    BLACK_WON,
    STALEMATE,
    DRAW_MATERIAL,
    DRAW_50_MOVES,
    DRAW_REPETITION
}

internal data class ChessSnapshot(
    val position: ChessPositionState,
    val lastMoveFrom: ChessPos?,
    val lastMoveTo: ChessPos?,
    val capturedByWhite: List<ChessPieceType>,
    val capturedByBlack: List<ChessPieceType>
)

internal data class ChessMoveAnimation(
    val id: Int,
    val movingPiece: ChessPiece,
    val finalPiece: ChessPiece,
    val from: ChessPos,
    val to: ChessPos,
    val rookFrom: ChessPos? = null,
    val rookTo: ChessPos? = null,
    val rookPiece: ChessPiece? = null,
    val capturedAt: ChessPos? = null,
    val capturedPiece: ChessPiece? = null
)

internal object ChessRules {
    private val KNIGHT_STEPS = arrayOf(
        -2 to -1, -2 to 1, -1 to -2, -1 to 2,
        1 to -2, 1 to 2, 2 to -1, 2 to 1
    )
    private val DIAG_DIRS = arrayOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)
    private val ORTHO_DIRS = arrayOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
    private val ALL_DIRS = arrayOf(
        -1 to -1, -1 to 0, -1 to 1,
        0 to -1, 0 to 1,
        1 to -1, 1 to 0, 1 to 1
    )

    fun createInitialState(): ChessPositionState {
        val b = Array(CHESS_BOARD_SIZE) { arrayOfNulls<ChessPiece>(CHESS_BOARD_SIZE) }
        val backRank = arrayOf(
            ChessPieceType.ROOK, ChessPieceType.KNIGHT, ChessPieceType.BISHOP, ChessPieceType.QUEEN,
            ChessPieceType.KING, ChessPieceType.BISHOP, ChessPieceType.KNIGHT, ChessPieceType.ROOK
        )
        for (c in 0 until CHESS_BOARD_SIZE) {
            b[0][c] = ChessPiece(ChessColor.BLACK, backRank[c])
            b[1][c] = ChessPiece(ChessColor.BLACK, ChessPieceType.PAWN)
            b[6][c] = ChessPiece(ChessColor.WHITE, ChessPieceType.PAWN)
            b[7][c] = ChessPiece(ChessColor.WHITE, backRank[c])
        }
        return ChessPositionState(
            board = b,
            turn = ChessColor.WHITE,
            castling = ChessCastlingRights(),
            enPassantTarget = null,
            halfMoveClock = 0
        )
    }

    fun copyBoard(board: Array<Array<ChessPiece?>>): Array<Array<ChessPiece?>> =
        Array(CHESS_BOARD_SIZE) { r -> board[r].copyOf() }

    fun findKing(board: Array<Array<ChessPiece?>>, color: ChessColor): ChessPos? {
        for (r in 0 until CHESS_BOARD_SIZE) {
            for (c in 0 until CHESS_BOARD_SIZE) {
                val p = board[r][c]
                if (p != null && p.color == color && p.type == ChessPieceType.KING) {
                    return ChessPos(r, c)
                }
            }
        }
        return null
    }

    fun isSquareAttacked(
        board: Array<Array<ChessPiece?>>,
        row: Int,
        col: Int,
        byColor: ChessColor
    ): Boolean {
        // Пешки противника атакуют на шаг со своей стороны
        val pawnAttackFromRow = row - byColor.pawnDir()
        if (pawnAttackFromRow in 0 until CHESS_BOARD_SIZE) {
            for (dc in intArrayOf(-1, 1)) {
                val pc = col + dc
                if (pc in 0 until CHESS_BOARD_SIZE) {
                    val p = board[pawnAttackFromRow][pc]
                    if (p != null && p.color == byColor && p.type == ChessPieceType.PAWN) return true
                }
            }
        }

        // Кони
        for ((dr, dc) in KNIGHT_STEPS) {
            val nr = row + dr
            val nc = col + dc
            if (nr in 0 until CHESS_BOARD_SIZE && nc in 0 until CHESS_BOARD_SIZE) {
                val p = board[nr][nc]
                if (p != null && p.color == byColor && p.type == ChessPieceType.KNIGHT) return true
            }
        }

        // Слон / Ферзь по диагоналям
        for ((dr, dc) in DIAG_DIRS) {
            var nr = row + dr
            var nc = col + dc
            while (nr in 0 until CHESS_BOARD_SIZE && nc in 0 until CHESS_BOARD_SIZE) {
                val p = board[nr][nc]
                if (p != null) {
                    if (p.color == byColor && (p.type == ChessPieceType.BISHOP || p.type == ChessPieceType.QUEEN)) {
                        return true
                    }
                    break
                }
                nr += dr
                nc += dc
            }
        }

        // Ладья / Ферзь по вертикалям и горизонталям
        for ((dr, dc) in ORTHO_DIRS) {
            var nr = row + dr
            var nc = col + dc
            while (nr in 0 until CHESS_BOARD_SIZE && nc in 0 until CHESS_BOARD_SIZE) {
                val p = board[nr][nc]
                if (p != null) {
                    if (p.color == byColor && (p.type == ChessPieceType.ROOK || p.type == ChessPieceType.QUEEN)) {
                        return true
                    }
                    break
                }
                nr += dr
                nc += dc
            }
        }

        // Король
        for ((dr, dc) in ALL_DIRS) {
            val nr = row + dr
            val nc = col + dc
            if (nr in 0 until CHESS_BOARD_SIZE && nc in 0 until CHESS_BOARD_SIZE) {
                val p = board[nr][nc]
                if (p != null && p.color == byColor && p.type == ChessPieceType.KING) return true
            }
        }

        return false
    }

    fun isInCheck(board: Array<Array<ChessPiece?>>, color: ChessColor): Boolean {
        val kp = findKing(board, color) ?: return false
        return isSquareAttacked(board, kp.row, kp.col, color.opposite())
    }

    fun applyMove(state: ChessPositionState, move: ChessMove): ChessPositionState {
        val nextBoard = copyBoard(state.board)
        val moving = nextBoard[move.from.row][move.from.col] ?: return state
        val capturedDirect = nextBoard[move.to.row][move.to.col]

        nextBoard[move.from.row][move.from.col] = null
        if (move.isEnPassant) {
            nextBoard[move.from.row][move.to.col] = null
        }

        val finalType = move.promotion ?: moving.type
        nextBoard[move.to.row][move.to.col] = ChessPiece(moving.color, finalType)

        if (move.isCastleKingSide) {
            val r = move.from.row
            val rook = nextBoard[r][7]
            nextBoard[r][7] = null
            nextBoard[r][5] = rook
        } else if (move.isCastleQueenSide) {
            val r = move.from.row
            val rook = nextBoard[r][0]
            nextBoard[r][0] = null
            nextBoard[r][3] = rook
        }

        var wK = state.castling.wK
        var wQ = state.castling.wQ
        var bK = state.castling.bK
        var bQ = state.castling.bQ

        if (moving.type == ChessPieceType.KING) {
            if (moving.color == ChessColor.WHITE) { wK = false; wQ = false }
            else { bK = false; bQ = false }
        }
        if (moving.type == ChessPieceType.ROOK) {
            when (move.from) {
                ChessPos(7, 7) -> wK = false
                ChessPos(7, 0) -> wQ = false
                ChessPos(0, 7) -> bK = false
                ChessPos(0, 0) -> bQ = false
            }
        }
        if (capturedDirect?.type == ChessPieceType.ROOK) {
            when (move.to) {
                ChessPos(7, 7) -> wK = false
                ChessPos(7, 0) -> wQ = false
                ChessPos(0, 7) -> bK = false
                ChessPos(0, 0) -> bQ = false
            }
        }

        val nextEp = if (moving.type == ChessPieceType.PAWN && abs(move.to.row - move.from.row) == 2) {
            ChessPos((move.from.row + move.to.row) / 2, move.from.col)
        } else {
            null
        }

        val resetsClock = moving.type == ChessPieceType.PAWN || capturedDirect != null || move.isEnPassant
        val nextHalfClock = if (resetsClock) 0 else state.halfMoveClock + 1

        return ChessPositionState(
            board = nextBoard,
            turn = state.turn.opposite(),
            castling = ChessCastlingRights(wK, wQ, bK, bQ),
            enPassantTarget = nextEp,
            halfMoveClock = nextHalfClock
        )
    }

    fun generateLegalMoves(state: ChessPositionState): List<ChessMove> {
        val pseudo = ArrayList<ChessMove>(40)
        val turn = state.turn
        val opp = turn.opposite()
        val board = state.board

        for (r in 0 until CHESS_BOARD_SIZE) {
            for (c in 0 until CHESS_BOARD_SIZE) {
                val p = board[r][c] ?: continue
                if (p.color != turn) continue
                val from = ChessPos(r, c)

                when (p.type) {
                    ChessPieceType.PAWN -> {
                        val dir = turn.pawnDir()
                        val startRow = if (turn == ChessColor.WHITE) 6 else 1
                        val promoRow = turn.promotionRow()
                        val nr = r + dir
                        if (nr in 0 until CHESS_BOARD_SIZE && board[nr][c] == null) {
                            if (nr == promoRow) {
                                for (pt in arrayOf(ChessPieceType.QUEEN, ChessPieceType.ROOK, ChessPieceType.BISHOP, ChessPieceType.KNIGHT)) {
                                    pseudo.add(ChessMove(from, ChessPos(nr, c), promotion = pt))
                                }
                            } else {
                                pseudo.add(ChessMove(from, ChessPos(nr, c)))
                                if (r == startRow) {
                                    val nr2 = r + dir * 2
                                    if (board[nr2][c] == null) {
                                        pseudo.add(ChessMove(from, ChessPos(nr2, c)))
                                    }
                                }
                            }
                        }
                        for (dc in intArrayOf(-1, 1)) {
                            val nc = c + dc
                            if (nr !in 0 until CHESS_BOARD_SIZE || nc !in 0 until CHESS_BOARD_SIZE) continue
                            val target = board[nr][nc]
                            if (target != null && target.color == opp) {
                                if (nr == promoRow) {
                                    for (pt in arrayOf(ChessPieceType.QUEEN, ChessPieceType.ROOK, ChessPieceType.BISHOP, ChessPieceType.KNIGHT)) {
                                        pseudo.add(ChessMove(from, ChessPos(nr, nc), promotion = pt))
                                    }
                                } else {
                                    pseudo.add(ChessMove(from, ChessPos(nr, nc)))
                                }
                            } else if (state.enPassantTarget != null &&
                                state.enPassantTarget.row == nr && state.enPassantTarget.col == nc
                            ) {
                                val adj = board[r][nc]
                                if (adj != null && adj.color == opp && adj.type == ChessPieceType.PAWN) {
                                    pseudo.add(ChessMove(from, ChessPos(nr, nc), isEnPassant = true))
                                }
                            }
                        }
                    }

                    ChessPieceType.KNIGHT -> {
                        for ((dr, dc) in KNIGHT_STEPS) {
                            val nr = r + dr
                            val nc = c + dc
                            if (nr !in 0 until CHESS_BOARD_SIZE || nc !in 0 until CHESS_BOARD_SIZE) continue
                            val target = board[nr][nc]
                            if (target == null || target.color == opp) {
                                pseudo.add(ChessMove(from, ChessPos(nr, nc)))
                            }
                        }
                    }

                    ChessPieceType.BISHOP -> addSliderMoves(board, from, opp, DIAG_DIRS, pseudo)
                    ChessPieceType.ROOK -> addSliderMoves(board, from, opp, ORTHO_DIRS, pseudo)
                    ChessPieceType.QUEEN -> addSliderMoves(board, from, opp, ALL_DIRS, pseudo)

                    ChessPieceType.KING -> {
                        for ((dr, dc) in ALL_DIRS) {
                            val nr = r + dr
                            val nc = c + dc
                            if (nr !in 0 until CHESS_BOARD_SIZE || nc !in 0 until CHESS_BOARD_SIZE) continue
                            val target = board[nr][nc]
                            if (target == null || target.color == opp) {
                                pseudo.add(ChessMove(from, ChessPos(nr, nc)))
                            }
                        }
                        val homeRow = turn.backRow()
                        if (r == homeRow && c == 4 && !isSquareAttacked(board, homeRow, 4, opp)) {
                            val canK = if (turn == ChessColor.WHITE) state.castling.wK else state.castling.bK
                            val canQ = if (turn == ChessColor.WHITE) state.castling.wQ else state.castling.bQ
                            if (canK &&
                                board[homeRow][5] == null && board[homeRow][6] == null &&
                                board[homeRow][7]?.let { it.color == turn && it.type == ChessPieceType.ROOK } == true &&
                                !isSquareAttacked(board, homeRow, 5, opp) &&
                                !isSquareAttacked(board, homeRow, 6, opp)
                            ) {
                                pseudo.add(ChessMove(from, ChessPos(homeRow, 6), isCastleKingSide = true))
                            }
                            if (canQ &&
                                board[homeRow][3] == null && board[homeRow][2] == null && board[homeRow][1] == null &&
                                board[homeRow][0]?.let { it.color == turn && it.type == ChessPieceType.ROOK } == true &&
                                !isSquareAttacked(board, homeRow, 3, opp) &&
                                !isSquareAttacked(board, homeRow, 2, opp)
                            ) {
                                pseudo.add(ChessMove(from, ChessPos(homeRow, 2), isCastleQueenSide = true))
                            }
                        }
                    }
                }
            }
        }

        val legal = ArrayList<ChessMove>(pseudo.size)
        for (m in pseudo) {
            val next = applyMove(state, m)
            if (!isInCheck(next.board, turn)) {
                legal.add(m)
            }
        }
        return legal
    }

    private fun addSliderMoves(
        board: Array<Array<ChessPiece?>>,
        from: ChessPos,
        opp: ChessColor,
        dirs: Array<Pair<Int, Int>>,
        out: MutableList<ChessMove>
    ) {
        for ((dr, dc) in dirs) {
            var nr = from.row + dr
            var nc = from.col + dc
            while (nr in 0 until CHESS_BOARD_SIZE && nc in 0 until CHESS_BOARD_SIZE) {
                val t = board[nr][nc]
                if (t == null) {
                    out.add(ChessMove(from, ChessPos(nr, nc)))
                } else {
                    if (t.color == opp) out.add(ChessMove(from, ChessPos(nr, nc)))
                    break
                }
                nr += dr
                nc += dc
            }
        }
    }

    fun isInsufficientMaterial(board: Array<Array<ChessPiece?>>): Boolean {
        var whiteMinors = 0
        var blackMinors = 0
        var whiteBishopColor = -1
        var blackBishopColor = -1
        var totalBishops = 0
        var totalKnights = 0

        for (r in 0 until CHESS_BOARD_SIZE) {
            for (c in 0 until CHESS_BOARD_SIZE) {
                val p = board[r][c] ?: continue
                when (p.type) {
                    ChessPieceType.PAWN, ChessPieceType.ROOK, ChessPieceType.QUEEN -> return false
                    ChessPieceType.KING -> Unit
                    ChessPieceType.KNIGHT -> {
                        totalKnights++
                        if (p.color == ChessColor.WHITE) whiteMinors++ else blackMinors++
                    }
                    ChessPieceType.BISHOP -> {
                        totalBishops++
                        val sqColor = (r + c) and 1
                        if (p.color == ChessColor.WHITE) {
                            whiteMinors++
                            whiteBishopColor = sqColor
                        } else {
                            blackMinors++
                            blackBishopColor = sqColor
                        }
                    }
                }
            }
        }

        if (whiteMinors == 0 && blackMinors == 0) return true
        if ((whiteMinors == 1 && blackMinors == 0) || (blackMinors == 1 && whiteMinors == 0)) return true
        if (totalKnights == 0 && totalBishops == 2 && whiteMinors == 1 && blackMinors == 1 &&
            whiteBishopColor == blackBishopColor
        ) {
            return true
        }
        return false
    }

    fun positionKey(state: ChessPositionState): String {
        val sb = StringBuilder(80)
        for (r in 0 until CHESS_BOARD_SIZE) {
            for (c in 0 until CHESS_BOARD_SIZE) {
                val p = state.board[r][c]
                if (p == null) sb.append('.')
                else {
                    val ch = when (p.type) {
                        ChessPieceType.PAWN -> 'p'
                        ChessPieceType.KNIGHT -> 'n'
                        ChessPieceType.BISHOP -> 'b'
                        ChessPieceType.ROOK -> 'r'
                        ChessPieceType.QUEEN -> 'q'
                        ChessPieceType.KING -> 'k'
                    }
                    sb.append(if (p.color == ChessColor.WHITE) ch.uppercaseChar() else ch)
                }
            }
        }
        sb.append(if (state.turn == ChessColor.WHITE) 'W' else 'B')
        if (state.castling.wK) sb.append('K')
        if (state.castling.wQ) sb.append('Q')
        if (state.castling.bK) sb.append('k')
        if (state.castling.bQ) sb.append('q')
        state.enPassantTarget?.let { sb.append(it.row).append(it.col) }
        return sb.toString()
    }
}

internal object ChessBotAi {
    private class SearchContext(val deadlineMs: Long) {
        var nodesVisited: Int = 0
        var timedOut: Boolean = false
    }

    // Таблицы позиционных оценок (для белых; для чёрных зеркалится по row)
    private val PAWN_PST = intArrayOf(
        0, 0, 0, 0, 0, 0, 0, 0,
        50, 50, 50, 50, 50, 50, 50, 50,
        10, 10, 20, 30, 30, 20, 10, 10,
        5, 5, 10, 27, 27, 10, 5, 5,
        0, 0, 0, 24, 24, 0, 0, 0,
        5, -5, -10, 0, 0, -10, -5, 5,
        5, 10, 10, -22, -22, 10, 10, 5,
        0, 0, 0, 0, 0, 0, 0, 0
    )
    private val KNIGHT_PST = intArrayOf(
        -50, -40, -30, -30, -30, -30, -40, -50,
        -40, -20, 0, 0, 0, 0, -20, -40,
        -30, 0, 10, 15, 15, 10, 0, -30,
        -30, 5, 15, 20, 20, 15, 5, -30,
        -30, 0, 15, 20, 20, 15, 0, -30,
        -30, 5, 10, 15, 15, 10, 5, -30,
        -40, -20, 0, 5, 5, 0, -20, -40,
        -50, -40, -30, -30, -30, -30, -40, -50
    )
    private val BISHOP_PST = intArrayOf(
        -20, -10, -10, -10, -10, -10, -10, -20,
        -10, 0, 0, 0, 0, 0, 0, -10,
        -10, 0, 6, 12, 12, 6, 0, -10,
        -10, 6, 6, 12, 12, 6, 6, -10,
        -10, 0, 12, 12, 12, 12, 0, -10,
        -10, 10, 10, 10, 10, 10, 10, -10,
        -10, 6, 0, 0, 0, 0, 6, -10,
        -20, -10, -10, -10, -10, -10, -10, -20
    )
    private val ROOK_PST = intArrayOf(
        0, 0, 0, 0, 0, 0, 0, 0,
        6, 12, 12, 12, 12, 12, 12, 6,
        -5, 0, 0, 0, 0, 0, 0, -5,
        -5, 0, 0, 0, 0, 0, 0, -5,
        -5, 0, 0, 0, 0, 0, 0, -5,
        -5, 0, 0, 0, 0, 0, 0, -5,
        -5, 0, 0, 0, 0, 0, 0, -5,
        0, 0, 0, 6, 6, 0, 0, 0
    )
    private val QUEEN_PST = intArrayOf(
        -20, -10, -10, -5, -5, -10, -10, -20,
        -10, 0, 0, 0, 0, 0, 0, -10,
        -10, 0, 5, 5, 5, 5, 0, -10,
        -5, 0, 5, 5, 5, 5, 0, -5,
        0, 0, 5, 5, 5, 5, 0, -5,
        -10, 5, 5, 5, 5, 5, 0, -10,
        -10, 0, 5, 0, 0, 0, 0, -10,
        -20, -10, -10, -5, -5, -10, -10, -20
    )
    private val KING_MID_PST = intArrayOf(
        -30, -40, -40, -50, -50, -40, -40, -30,
        -30, -40, -40, -50, -50, -40, -40, -30,
        -30, -40, -40, -50, -50, -40, -40, -30,
        -30, -40, -40, -50, -50, -40, -40, -30,
        -20, -30, -30, -40, -40, -30, -30, -20,
        -10, -20, -20, -20, -20, -20, -20, -10,
        20, 20, 0, 0, 0, 0, 20, 20,
        20, 30, 10, 0, 0, 10, 30, 20
    )

    fun chooseBestMove(
        state: ChessPositionState,
        difficulty: ChessDifficulty
    ): ChessMove? {
        val legal = ChessRules.generateLegalMoves(state)
        if (legal.isEmpty()) return null
        if (legal.size == 1) return legal.first()

        if (difficulty == ChessDifficulty.EASY) {
            val scored = legal.map { move ->
                val next = ChessRules.applyMove(state, move)
                val oppMoves = ChessRules.generateLegalMoves(next)
                val s = when {
                    oppMoves.isEmpty() && ChessRules.isInCheck(next.board, next.turn) -> 90_000
                    oppMoves.isEmpty() -> 0
                    else -> -evaluate(next, oppMoves.size)
                }
                move to s
            }
            val best = scored.maxOf { it.second }
            return scored.filter { it.second >= best - 60 }.random().first
        }

        val pieceCount = countNonKingPieces(state.board)
        val maxDepth = if (difficulty == ChessDifficulty.HARD && pieceCount <= 10) {
            difficulty.depth + 1
        } else {
            difficulty.depth
        }

        val deadline = SystemClock.elapsedRealtime() + difficulty.maxThinkMs
        var ordered = orderMoves(state, legal)
        var overallBestMove = ordered.first()

        for (targetDepth in 1..maxDepth) {
            val ctx = SearchContext(deadline)
            var alpha = -1_000_000
            var bestScore = Int.MIN_VALUE
            val bestMovesAtDepth = ArrayList<ChessMove>(4)

            for (move in ordered) {
                val next = ChessRules.applyMove(state, move)
                val score = -alphaBeta(
                    state = next,
                    depth = targetDepth - 1,
                    alpha = -1_000_000,
                    beta = -alpha,
                    ctx = ctx
                )
                if (ctx.timedOut) break
                if (score > bestScore) {
                    bestScore = score
                    bestMovesAtDepth.clear()
                    bestMovesAtDepth.add(move)
                } else if (score == bestScore) {
                    bestMovesAtDepth.add(move)
                }
                if (score > alpha) alpha = score
            }

            if (ctx.timedOut) break
            if (bestMovesAtDepth.isNotEmpty()) {
                overallBestMove = bestMovesAtDepth.random()
                ordered = listOf(overallBestMove) + ordered.filter { it !== overallBestMove }
            }
            if (bestScore >= 85_000 || SystemClock.elapsedRealtime() >= deadline) break
        }

        return overallBestMove
    }

    private fun countNonKingPieces(board: Array<Array<ChessPiece?>>): Int {
        var c = 0
        for (r in 0 until CHESS_BOARD_SIZE) {
            for (col in 0 until CHESS_BOARD_SIZE) {
                val p = board[r][col]
                if (p != null && p.type != ChessPieceType.KING) c++
            }
        }
        return c
    }

    private fun orderMoves(state: ChessPositionState, moves: List<ChessMove>): List<ChessMove> {
        if (moves.size <= 1) return moves
        return moves.sortedByDescending { m ->
            val victim = state.board[m.to.row][m.to.col]?.type?.material
                ?: if (m.isEnPassant) 100 else 0
            val attacker = state.board[m.from.row][m.from.col]?.type?.material ?: 100
            val promoBonus = m.promotion?.material ?: 0
            val castleBonus = if (m.isCastleKingSide || m.isCastleQueenSide) 65 else 0
            (if (victim > 0) 1000 + victim * 10 - attacker else 0) + promoBonus + castleBonus
        }
    }

    private fun alphaBeta(
        state: ChessPositionState,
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

        val legal = ChessRules.generateLegalMoves(state)
        if (legal.isEmpty()) {
            return if (ChessRules.isInCheck(state.board, state.turn)) -90_000 - depth * 100 else 0
        }
        if (ChessRules.isInsufficientMaterial(state.board) || state.halfMoveClock >= 100) {
            return 0
        }
        if (depth <= 0) {
            return evaluate(state, legal.size)
        }

        val moves = if (depth >= 2) orderMoves(state, legal) else legal
        var a = alpha
        var best = -1_000_000
        for (move in moves) {
            val next = ChessRules.applyMove(state, move)
            val score = -alphaBeta(next, depth - 1, -beta, -a, ctx)
            if (ctx.timedOut) return 0
            if (score > best) best = score
            if (score > a) a = score
            if (a >= beta) break
        }
        return best
    }

    private fun evaluate(state: ChessPositionState, mobility: Int): Int {
        var whiteScore = 0
        var blackScore = 0
        val board = state.board
        for (r in 0 until CHESS_BOARD_SIZE) {
            for (c in 0 until CHESS_BOARD_SIZE) {
                val p = board[r][c] ?: continue
                val pstRow = if (p.color == ChessColor.WHITE) r else (7 - r)
                val idx = pstRow * 8 + c
                val pst = when (p.type) {
                    ChessPieceType.PAWN -> PAWN_PST[idx]
                    ChessPieceType.KNIGHT -> KNIGHT_PST[idx]
                    ChessPieceType.BISHOP -> BISHOP_PST[idx]
                    ChessPieceType.ROOK -> ROOK_PST[idx]
                    ChessPieceType.QUEEN -> QUEEN_PST[idx]
                    ChessPieceType.KING -> KING_MID_PST[idx]
                }
                val valTotal = p.type.material + pst
                if (p.color == ChessColor.WHITE) whiteScore += valTotal else blackScore += valTotal
            }
        }
        val perspectiveScore = if (state.turn == ChessColor.WHITE) whiteScore - blackScore else blackScore - whiteScore
        return perspectiveScore + mobility * 3
    }
}

internal object ChessSession {
    private var engine: ChessEngine? = null

    fun getOrCreate(context: Context): ChessEngine {
        return engine ?: ChessEngine(context.applicationContext).also { engine = it }
    }
}

internal class ChessEngine(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(CHESS_PREFS, Context.MODE_PRIVATE)

    var mode by mutableStateOf(loadMode())
        private set
    var difficulty by mutableStateOf(loadDifficulty())
        private set
    var position by mutableStateOf(ChessRules.createInitialState())
        private set
    var status by mutableStateOf(ChessStatus.PLAYING)
        private set
    var selectedPos by mutableStateOf<ChessPos?>(null)
        private set
    var lastMoveFrom by mutableStateOf<ChessPos?>(null)
        private set
    var lastMoveTo by mutableStateOf<ChessPos?>(null)
        private set
    var pendingPromotionFrom by mutableStateOf<ChessPos?>(null)
        private set
    var pendingPromotionTo by mutableStateOf<ChessPos?>(null)
        private set
    var isBotThinking by mutableStateOf(false)
        private set
    var capturedByWhite by mutableStateOf<List<ChessPieceType>>(emptyList())
        private set
    var capturedByBlack by mutableStateOf<List<ChessPieceType>>(emptyList())
        private set
    var whiteWinsCount by mutableIntStateOf(prefs.getInt("ch_white_wins", 0))
        private set
    var botWinsCount by mutableIntStateOf(prefs.getInt("ch_bot_wins", 0))
        private set
    var boardVersion by mutableIntStateOf(0)
        private set
    var gameNonce by mutableIntStateOf(0)
        private set
    var activeAnimation by mutableStateOf<ChessMoveAnimation?>(null)
        private set
    var btLocalColor by mutableStateOf(ChessColor.WHITE)
    var btConnected by mutableStateOf(false)
    var endReason by mutableStateOf<String?>(null)
        private set
    var onLocalBtMove: ((ChessMove) -> Unit)? = null

    private var animIdCounter = 0
    private val undoStack = ArrayList<ChessSnapshot>(64)
    private val repetitionCounts = HashMap<String, Int>(64)

    var legalMoves: List<ChessMove> = ChessRules.generateLegalMoves(position)
        private set

    val isCurrentKingInCheck: Boolean
        get() = ChessRules.isInCheck(position.board, position.turn)

    val canUndo: Boolean
        get() = !isBotThinking &&
                pendingPromotionTo == null &&
                mode != ChessMode.BLUETOOTH &&
                when (mode) {
                    ChessMode.VS_BOT -> undoStack.any { it.position.turn == ChessColor.WHITE }
                    else -> undoStack.isNotEmpty()
                }

    init {
        val initKey = ChessRules.positionKey(position)
        repetitionCounts[initKey] = 1
    }

    fun clearAnimation(id: Int) {
        if (activeAnimation?.id == id) activeAnimation = null
    }

    private fun loadMode(): ChessMode {
        val raw = prefs.getString("ch_mode", ChessMode.VS_BOT.name)
        val parsed = ChessMode.entries.firstOrNull { it.name == raw } ?: ChessMode.VS_BOT
        return if (parsed == ChessMode.BLUETOOTH) ChessMode.VS_BOT else parsed
    }

    private fun loadDifficulty(): ChessDifficulty {
        val raw = prefs.getString("ch_diff", ChessDifficulty.MEDIUM.name)
        return ChessDifficulty.entries.firstOrNull { it.name == raw } ?: ChessDifficulty.MEDIUM
    }

    fun selectMode(newMode: ChessMode) {
        if (newMode == mode) return
        mode = newMode
        if (newMode != ChessMode.BLUETOOTH) {
            prefs.edit().putString("ch_mode", newMode.name).apply()
        }
        restart()
    }

    fun selectDifficulty(newDiff: ChessDifficulty) {
        if (newDiff == difficulty) return
        difficulty = newDiff
        prefs.edit().putString("ch_diff", newDiff.name).apply()
        if (mode == ChessMode.VS_BOT) restart()
    }

    fun restart() {
        position = ChessRules.createInitialState()
        status = ChessStatus.PLAYING
        endReason = null
        selectedPos = null
        lastMoveFrom = null
        lastMoveTo = null
        pendingPromotionFrom = null
        pendingPromotionTo = null
        isBotThinking = false
        capturedByWhite = emptyList()
        capturedByBlack = emptyList()
        activeAnimation = null
        undoStack.clear()
        repetitionCounts.clear()
        repetitionCounts[ChessRules.positionKey(position)] = 1
        legalMoves = ChessRules.generateLegalMoves(position)
        gameNonce++
        boardVersion++
    }

    fun validMovesForSelection(): List<ChessMove> {
        val sel = selectedPos ?: return emptyList()
        return legalMoves.filter { it.from == sel }
    }

    fun materialAdvantage(): Int {
        var whiteMat = 0
        var blackMat = 0
        for (r in 0 until CHESS_BOARD_SIZE) {
            for (c in 0 until CHESS_BOARD_SIZE) {
                val p = position.board[r][c] ?: continue
                if (p.type == ChessPieceType.KING) continue
                if (p.color == ChessColor.WHITE) whiteMat += p.type.material / 100
                else blackMat += p.type.material / 100
            }
        }
        return whiteMat - blackMat
    }

    fun onSquareTap(row: Int, col: Int): Boolean {
        if (!canMoveNow()) return false

        val pos = ChessPos(row, col)
        val sel = selectedPos
        if (sel != null) {
            val matching = legalMoves.filter { it.from == sel && it.to == pos }
            if (matching.isNotEmpty()) {
                if (matching.size > 1 && matching.any { it.promotion != null }) {
                    pendingPromotionFrom = sel
                    pendingPromotionTo = pos
                    return true
                }
                executeMove(matching.first())
                return true
            }
        }

        val hasMoves = legalMoves.any { it.from == pos }
        if (hasMoves) {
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

    /** Ходить можно: партия идёт, бот не думает, очередь превращения не открыта и сейчас ход локального игрока. */
    private fun canMoveNow(): Boolean =
        status == ChessStatus.PLAYING && !isBotThinking && pendingPromotionTo == null &&
            (mode != ChessMode.VS_BOT || position.turn == ChessColor.WHITE) &&
            (mode != ChessMode.BLUETOOTH || (btConnected && position.turn == btLocalColor))

    /** С этой клетки фигуру можно взять мышью (Desktop). */
    fun canPickUp(row: Int, col: Int): Boolean = canMoveNow() && legalMoves.any { it.from == ChessPos(row, col) }

    /** Начало перетаскивания: клетка выбирается, видны возможные ходы. */
    fun onDragStart(row: Int, col: Int) {
        if (selectedPos != ChessPos(row, col)) {
            selectedPos = ChessPos(row, col)
            boardVersion++
        }
    }

    /** Фигуру отпустили над клеткой: легальный ход исполняется, превращение пешки открывает выбор. */
    fun onSquareDrop(fromRow: Int, fromCol: Int, toRow: Int, toCol: Int): Boolean {
        if (!canMoveNow()) return false
        val from = ChessPos(fromRow, fromCol)
        val to = ChessPos(toRow, toCol)
        val matching = legalMoves.filter { it.from == from && it.to == to }
        if (matching.isEmpty()) return false
        if (matching.size > 1 && matching.any { it.promotion != null }) {
            pendingPromotionFrom = from
            pendingPromotionTo = to
            return true
        }
        executeMove(matching.first())
        return true
    }

    fun confirmPromotion(type: ChessPieceType) {
        val from = pendingPromotionFrom ?: return
        val to = pendingPromotionTo ?: return
        val move = legalMoves.firstOrNull { it.from == from && it.to == to && it.promotion == type }
        pendingPromotionFrom = null
        pendingPromotionTo = null
        if (move != null) executeMove(move)
    }

    fun cancelPromotion() {
        pendingPromotionFrom = null
        pendingPromotionTo = null
    }

    private fun executeMove(move: ChessMove, isLocal: Boolean = true) {
        undoStack.add(
            ChessSnapshot(
                position = ChessPositionState(
                    board = ChessRules.copyBoard(position.board),
                    turn = position.turn,
                    castling = position.castling,
                    enPassantTarget = position.enPassantTarget,
                    halfMoveClock = position.halfMoveClock
                ),
                lastMoveFrom = lastMoveFrom,
                lastMoveTo = lastMoveTo,
                capturedByWhite = capturedByWhite,
                capturedByBlack = capturedByBlack
            )
        )

        val movingPiece = position.board[move.from.row][move.from.col] ?: return
        val capPos = if (move.isEnPassant) ChessPos(move.from.row, move.to.col) else move.to
        val capPiece = position.board[capPos.row][capPos.col]

        var rookFrom: ChessPos? = null
        var rookTo: ChessPos? = null
        var rookPiece: ChessPiece? = null
        if (move.isCastleKingSide) {
            rookFrom = ChessPos(move.from.row, 7)
            rookTo = ChessPos(move.from.row, 5)
            rookPiece = position.board[rookFrom.row][rookFrom.col]
        } else if (move.isCastleQueenSide) {
            rookFrom = ChessPos(move.from.row, 0)
            rookTo = ChessPos(move.from.row, 3)
            rookPiece = position.board[rookFrom.row][rookFrom.col]
        }

        if (capPiece != null) {
            if (movingPiece.color == ChessColor.WHITE) {
                capturedByWhite = (capturedByWhite + capPiece.type).sortedByDescending { it.material }
            } else {
                capturedByBlack = (capturedByBlack + capPiece.type).sortedByDescending { it.material }
            }
        }

        val nextState = ChessRules.applyMove(position, move)
        position = nextState
        selectedPos = null
        lastMoveFrom = move.from
        lastMoveTo = move.to

        val key = ChessRules.positionKey(nextState)
        val count = (repetitionCounts[key] ?: 0) + 1
        repetitionCounts[key] = count

        val nextLegal = ChessRules.generateLegalMoves(nextState)
        legalMoves = nextLegal

        when {
            nextLegal.isEmpty() -> {
                if (ChessRules.isInCheck(nextState.board, nextState.turn)) {
                    val winner = nextState.turn.opposite()
                    status = if (winner == ChessColor.WHITE) ChessStatus.WHITE_WON else ChessStatus.BLACK_WON
                    recordWin(winner)
                } else {
                    status = ChessStatus.STALEMATE
                }
            }
            ChessRules.isInsufficientMaterial(nextState.board) -> status = ChessStatus.DRAW_MATERIAL
            nextState.halfMoveClock >= 100 -> status = ChessStatus.DRAW_50_MOVES
            count >= 3 -> status = ChessStatus.DRAW_REPETITION
        }

        val renderedMoved = movingPiece.copy(type = move.promotion ?: movingPiece.type)
        activeAnimation = ChessMoveAnimation(
            id = ++animIdCounter,
            movingPiece = movingPiece,
            finalPiece = renderedMoved,
            from = move.from,
            to = move.to,
            rookFrom = rookFrom,
            rookTo = rookTo,
            rookPiece = rookPiece,
            capturedAt = if (capPiece != null) capPos else null,
            capturedPiece = capPiece
        )
        boardVersion++
        if (isLocal && mode == ChessMode.BLUETOOTH) {
            onLocalBtMove?.invoke(move)
        }
    }

    fun applyRemoteMove(from: ChessPos, to: ChessPos, promo: ChessPieceType?): Boolean {
        if (status != ChessStatus.PLAYING) return false
        val move = legalMoves.firstOrNull { it.from == from && it.to == to && it.promotion == promo } ?: return false
        executeMove(move, isLocal = false)
        return true
    }

    fun resign(loser: ChessColor, reason: String) {
        if (status != ChessStatus.PLAYING) return
        status = if (loser == ChessColor.WHITE) ChessStatus.BLACK_WON else ChessStatus.WHITE_WON
        endReason = reason
        selectedPos = null
        pendingPromotionFrom = null
        pendingPromotionTo = null
        activeAnimation = null
        legalMoves = emptyList()
        boardVersion++
    }

    fun exportBtState(): String {
        val sb = StringBuilder(64)
        for (r in 0 until CHESS_BOARD_SIZE) {
            for (c in 0 until CHESS_BOARD_SIZE) {
                val p = position.board[r][c]
                sb.append(
                    if (p == null) '.' else {
                        val ch = when (p.type) {
                            ChessPieceType.PAWN -> 'p'
                            ChessPieceType.KNIGHT -> 'n'
                            ChessPieceType.BISHOP -> 'b'
                            ChessPieceType.ROOK -> 'r'
                            ChessPieceType.QUEEN -> 'q'
                            ChessPieceType.KING -> 'k'
                        }
                        if (p.color == ChessColor.WHITE) ch.uppercaseChar() else ch
                    }
                )
            }
        }
        val t = if (position.turn == ChessColor.WHITE) "W" else "B"
        val cr = position.castling
        val cStr = "${if (cr.wK) 1 else 0}${if (cr.wQ) 1 else 0}${if (cr.bK) 1 else 0}${if (cr.bQ) 1 else 0}"
        val ep = position.enPassantTarget?.let { "${it.row},${it.col}" } ?: "-"
        val lmf = lastMoveFrom?.let { "${it.row},${it.col}" } ?: "-"
        val lmt = lastMoveTo?.let { "${it.row},${it.col}" } ?: "-"
        val capW = capturedByWhite.joinToString(",") { it.name }
        val capB = capturedByBlack.joinToString(",") { it.name }
        val reasonClean = endReason.orEmpty().replace(";", ",").replace("|", "/")
        return "$sb;$t;$cStr;$ep;${position.halfMoveClock};${status.name};$lmf;$lmt;$capW;$capB;$reasonClean"
    }

    fun importBtState(encoded: String): Boolean {
        val parts = encoded.split(';', limit = 11)
        if (parts.size < 8 || parts[0].length != 64 || parts[2].length != 4) return false
        val b = Array(CHESS_BOARD_SIZE) { arrayOfNulls<ChessPiece>(CHESS_BOARD_SIZE) }
        val chars = parts[0]
        for (i in 0 until 64) {
            val ch = chars[i]
            val r = i / CHESS_BOARD_SIZE
            val c = i % CHESS_BOARD_SIZE
            b[r][c] = if (ch == '.') null else {
                val color = if (ch.isUpperCase()) ChessColor.WHITE else ChessColor.BLACK
                val type = when (ch.lowercaseChar()) {
                    'p' -> ChessPieceType.PAWN
                    'n' -> ChessPieceType.KNIGHT
                    'b' -> ChessPieceType.BISHOP
                    'r' -> ChessPieceType.ROOK
                    'q' -> ChessPieceType.QUEEN
                    'k' -> ChessPieceType.KING
                    else -> return false
                }
                ChessPiece(color, type)
            }
        }
        val t = when (parts[1]) {
            "W" -> ChessColor.WHITE
            "B" -> ChessColor.BLACK
            else -> return false
        }
        val cStr = parts[2]
        val cr = ChessCastlingRights(
            wK = cStr[0] == '1',
            wQ = cStr[1] == '1',
            bK = cStr[2] == '1',
            bQ = cStr[3] == '1'
        )
        fun parsePos(raw: String): ChessPos? {
            if (raw == "-") return null
            val seg = raw.split(',')
            if (seg.size != 2) return null
            val r = seg[0].toIntOrNull() ?: return null
            val c = seg[1].toIntOrNull() ?: return null
            return if (r in 0..7 && c in 0..7) ChessPos(r, c) else null
        }
        val ep = parsePos(parts[3])
        val hmc = parts[4].toIntOrNull() ?: 0
        val newStatus = ChessStatus.entries.firstOrNull { it.name == parts[5] } ?: return false

        position = ChessPositionState(
            board = b,
            turn = t,
            castling = cr,
            enPassantTarget = ep,
            halfMoveClock = hmc
        )
        status = newStatus
        lastMoveFrom = parsePos(parts[6])
        lastMoveTo = parsePos(parts[7])
        capturedByWhite = parts.getOrNull(8)?.split(',')?.filter { it.isNotBlank() }
            ?.mapNotNull { n -> ChessPieceType.entries.firstOrNull { it.name == n } } ?: emptyList()
        capturedByBlack = parts.getOrNull(9)?.split(',')?.filter { it.isNotBlank() }
            ?.mapNotNull { n -> ChessPieceType.entries.firstOrNull { it.name == n } } ?: emptyList()
        endReason = parts.getOrNull(10)?.takeIf { it.isNotBlank() }
        selectedPos = null
        pendingPromotionFrom = null
        pendingPromotionTo = null
        activeAnimation = null
        undoStack.clear()
        repetitionCounts.clear()
        repetitionCounts[ChessRules.positionKey(position)] = 1
        legalMoves = if (status == ChessStatus.PLAYING) ChessRules.generateLegalMoves(position) else emptyList()
        gameNonce++
        boardVersion++
        return true
    }

    suspend fun performBotTurnIfNeeded() {
        if (status != ChessStatus.PLAYING || mode != ChessMode.VS_BOT || position.turn != ChessColor.BLACK) return
        if (isBotThinking) return
        isBotThinking = true
        try {
            val stateCopy = ChessPositionState(
                board = ChessRules.copyBoard(position.board),
                turn = position.turn,
                castling = position.castling,
                enPassantTarget = position.enPassantTarget,
                halfMoveClock = position.halfMoveClock
            )
            val diff = difficulty
            delay(240L)
            val chosen = withContext(Dispatchers.Default) {
                ChessBotAi.chooseBestMove(stateCopy, diff)
            }
            if (status == ChessStatus.PLAYING && position.turn == ChessColor.BLACK && chosen != null) {
                executeMove(chosen, isLocal = false)
            }
        } finally {
            isBotThinking = false
        }
    }

    private fun recordWin(winner: ChessColor) {
        if (mode == ChessMode.VS_BOT) {
            if (winner == ChessColor.WHITE) {
                whiteWinsCount++
                prefs.edit().putInt("ch_white_wins", whiteWinsCount).apply()
            } else {
                botWinsCount++
                prefs.edit().putInt("ch_bot_wins", botWinsCount).apply()
            }
        }
    }

    private fun revertWinIfNeeded(previousStatus: ChessStatus) {
        if (mode != ChessMode.VS_BOT) return
        when (previousStatus) {
            ChessStatus.WHITE_WON -> if (whiteWinsCount > 0) {
                whiteWinsCount--
                prefs.edit().putInt("ch_white_wins", whiteWinsCount).apply()
            }
            ChessStatus.BLACK_WON -> if (botWinsCount > 0) {
                botWinsCount--
                prefs.edit().putInt("ch_bot_wins", botWinsCount).apply()
            }
            else -> Unit
        }
    }

    private fun rebuildRepetitionCounts() {
        repetitionCounts.clear()
        for (snap in undoStack) {
            val key = ChessRules.positionKey(snap.position)
            repetitionCounts[key] = (repetitionCounts[key] ?: 0) + 1
        }
        val currentKey = ChessRules.positionKey(position)
        repetitionCounts[currentKey] = (repetitionCounts[currentKey] ?: 0) + 1
    }

    fun undo(): Boolean {
        if (!canUndo) return false

        val previousStatus = status
        val snap = if (mode == ChessMode.VS_BOT) {
            // В игре против бота откатываем полный ход (ход бота + ход игрока),
            // либо только последний ход игрока, если партия завершилась на его ходе
            var target: ChessSnapshot? = null
            while (undoStack.isNotEmpty()) {
                val candidate = undoStack.removeAt(undoStack.lastIndex)
                if (candidate.position.turn == ChessColor.WHITE) {
                    target = candidate
                    break
                }
            }
            target ?: return false
        } else {
            undoStack.removeAt(undoStack.lastIndex)
        }

        revertWinIfNeeded(previousStatus)

        position = ChessPositionState(
            board = ChessRules.copyBoard(snap.position.board),
            turn = snap.position.turn,
            castling = snap.position.castling,
            enPassantTarget = snap.position.enPassantTarget,
            halfMoveClock = snap.position.halfMoveClock
        )
        lastMoveFrom = snap.lastMoveFrom
        lastMoveTo = snap.lastMoveTo
        capturedByWhite = snap.capturedByWhite
        capturedByBlack = snap.capturedByBlack
        status = ChessStatus.PLAYING
        endReason = null
        selectedPos = null
        pendingPromotionFrom = null
        pendingPromotionTo = null
        activeAnimation = null
        rebuildRepetitionCounts()
        legalMoves = ChessRules.generateLegalMoves(position)
        gameNonce++
        boardVersion++
        return true
    }
}

@Composable
fun ChessScreen(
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
    val engine = remember { ChessSession.getOrCreate(context) }
    val btManager = remember { BluetoothDuelManager(context.applicationContext, BtGameType.CHESS) }
    var showResignDialog by remember { mutableStateOf(false) }
    var localRematchRequested by remember { mutableStateOf(false) }
    var peerRematchRequested by remember { mutableStateOf(false) }

    val palette = remember(gameTheme, appTheme, amoledBlack, gameSecondaryTheme, vividTheme) {
        gameTheme.chessPalette(appTheme, amoledBlack, gameSecondaryTheme)
    }

    DisposableEffect(btManager) {
        btManager.onHostStateRequested = { engine.exportBtState() }
        btManager.onConnectedFresh = { hostPlaysWhite ->
            val localColor = if (btManager.role == BtRole.HOST) {
                if (hostPlaysWhite) ChessColor.WHITE else ChessColor.BLACK
            } else {
                if (hostPlaysWhite) ChessColor.BLACK else ChessColor.WHITE
            }
            engine.btLocalColor = localColor
            engine.btConnected = true
            localRematchRequested = false
            peerRematchRequested = false
            engine.restart()
        }
        btManager.onConnectedReconnect = { hostPlaysWhite, payload ->
            val localColor = if (btManager.role == BtRole.HOST) {
                if (hostPlaysWhite) ChessColor.WHITE else ChessColor.BLACK
            } else {
                if (hostPlaysWhite) ChessColor.BLACK else ChessColor.WHITE
            }
            engine.btLocalColor = localColor
            engine.btConnected = true
            if (btManager.role == BtRole.GUEST && payload.isNotBlank()) {
                engine.importBtState(payload)
            }
        }
        btManager.onPacketReceived = { packet ->
            when (packet) {
                is BtPacket.ChessMovePacket -> {
                    val promo = packet.promo?.let { n -> ChessPieceType.entries.firstOrNull { it.name == n } }
                    engine.applyRemoteMove(
                        from = ChessPos(packet.fromRow, packet.fromCol),
                        to = ChessPos(packet.toRow, packet.toCol),
                        promo = promo
                    )
                }
                is BtPacket.SyncState -> {
                    val localColor = if (btManager.role == BtRole.HOST) {
                        if (packet.hostPlaysWhite) ChessColor.WHITE else ChessColor.BLACK
                    } else {
                        if (packet.hostPlaysWhite) ChessColor.BLACK else ChessColor.WHITE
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
                        engine.btLocalColor = if (newHostWhite) ChessColor.WHITE else ChessColor.BLACK
                        localRematchRequested = false
                        peerRematchRequested = false
                        engine.restart()
                    }
                }
                is BtPacket.RematchAccept -> {
                    btManager.hostPlaysWhite = packet.newHostPlaysWhite
                    engine.btLocalColor = if (btManager.role == BtRole.HOST) {
                        if (packet.newHostPlaysWhite) ChessColor.WHITE else ChessColor.BLACK
                    } else {
                        if (packet.newHostPlaysWhite) ChessColor.BLACK else ChessColor.WHITE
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
                BtPacket.ChessMovePacket(
                    fromRow = move.from.row,
                    fromCol = move.from.col,
                    toRow = move.to.row,
                    toCol = move.to.col,
                    promo = move.promotion?.name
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
        moveAnimProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 215, easing = FastOutSlowInEasing)
        )
        engine.clearAnimation(anim.id)
    }

    LaunchedEffect(engine.position.turn, engine.status, engine.mode, engine.gameNonce) {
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
                        if (engine.mode == ChessMode.BLUETOOTH) {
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
                        text = "Шахматы",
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
                if (engine.mode == ChessMode.BLUETOOTH) {
                    if (btManager.hasActiveMatch && btManager.connectionState == BtConnectionState.CONNECTED && engine.status == ChessStatus.PLAYING) {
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
                    restartEnabled = engine.mode != ChessMode.BLUETOOTH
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
                ChessMode.entries.forEach { m ->
                    val selected = m == engine.mode
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) palette.accent else Color.Transparent)
                            .clickable {
                                val prevMode = engine.mode
                                engine.selectMode(m)
                                if (prevMode == ChessMode.BLUETOOTH && m != ChessMode.BLUETOOTH) {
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
                                ChessMode.VS_BOT -> Icons.Rounded.SmartToy
                                ChessMode.TWO_PLAYERS -> Icons.Rounded.Person
                                ChessMode.BLUETOOTH -> Icons.Rounded.Bluetooth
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

            if (engine.mode == ChessMode.VS_BOT) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .adaptiveContentWidth().fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.cardBg)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ChessDifficulty.entries.forEach { diff ->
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

            if (engine.mode == ChessMode.BLUETOOTH && !btManager.hasActiveMatch) {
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
                ChessStatusBar(
                    turn = engine.position.turn,
                    isBotMode = engine.mode == ChessMode.VS_BOT,
                    isBtMode = engine.mode == ChessMode.BLUETOOTH,
                    btLocalColor = engine.btLocalColor,
                    btPeerName = btManager.peerName,
                    isBotThinking = engine.isBotThinking,
                    isInCheck = engine.isCurrentKingInCheck && engine.status == ChessStatus.PLAYING,
                    materialAdv = engine.materialAdvantage(),
                    capturedCountWhite = engine.capturedByWhite.size,
                    capturedCountBlack = engine.capturedByBlack.size,
                    whiteWins = engine.whiteWinsCount,
                    botWins = engine.botWinsCount,
                    palette = palette
                )

                Spacer(Modifier.height(10.dp))

                // Шахматная доска 8x8
                val flipBoard = engine.mode == ChessMode.BLUETOOTH && engine.btLocalColor == ChessColor.BLACK
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    // Доска ограничена меньшей стороной и не растёт больше 640 dp на больших планшетах

                    val boardSide = AdaptiveLayoutMath.squareBoardSideDp(maxWidth.value, maxHeight.value, maxSideDp = 640f).dp
                    val validMoves = remember(engine.boardVersion, engine.selectedPos) { engine.validMovesForSelection() }
                    val validDestMap = remember(validMoves) { validMoves.associateBy { it.to } }
                    val checkedKingPos = remember(engine.boardVersion) {
                        if (engine.isCurrentKingInCheck) ChessRules.findKing(engine.position.board, engine.position.turn) else null
                    }

                    val frameCorner = if (palette.isClassicWood) 10.dp else 14.dp
                    // Desktop: фигуру несут за курсором с тем же захватом, с каким её взяли
                    var dragFrom by remember { mutableStateOf<Pair<Int, Int>?>(null) }
                    var dragPos by remember { mutableStateOf(Offset.Zero) }
                    var grabDelta by remember { mutableStateOf(Offset.Zero) }
                    var boardPx by remember { mutableStateOf(0) }
                    Box(
                        modifier = Modifier
                            .size(boardSide)
                            .clip(RoundedCornerShape(frameCorner))
                            .background(palette.frameBg)
                            .border(2.dp, palette.frameBorder, RoundedCornerShape(frameCorner))
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(6.dp))
                                .testTag("chess-board")
                                .onSizeChanged { boardPx = it.width }
                                .boardDrag(
                                    cellAt = { offset ->
                                        if (boardPx <= 0) {
                                            null
                                        } else {
                                            val cellPx = boardPx / CHESS_BOARD_SIZE.toFloat()
                                            val dispCol = (offset.x / cellPx).toInt().coerceIn(0, CHESS_BOARD_SIZE - 1)
                                            val dispRow = (offset.y / cellPx).toInt().coerceIn(0, CHESS_BOARD_SIZE - 1)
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
                                            val cellPx = boardPx / CHESS_BOARD_SIZE.toFloat()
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
                            val cellPx = size.width / CHESS_BOARD_SIZE.toFloat()
                            val anim = engine.activeAnimation
                            val animProg = moveAnimProgress.value.coerceIn(0f, 1f)

                            val coordPaint = android.graphics.Paint().apply {
                                isAntiAlias = true
                                textSize = cellPx * 0.21f
                                typeface = android.graphics.Typeface.DEFAULT_BOLD
                            }

                            for (r in 0 until CHESS_BOARD_SIZE) {
                                for (c in 0 until CHESS_BOARD_SIZE) {
                                    val dispR = flipBoardCoord(r, flipBoard)
                                    val dispC = flipBoardCoord(c, flipBoard)
                                    val isLight = (r + c) % 2 == 0
                                    val pos = ChessPos(r, c)
                                    val topLeft = Offset(dispC * cellPx, dispR * cellPx)
                                    val sqColor = if (isLight) palette.lightSquare else palette.darkSquare
                                    drawRect(color = sqColor, topLeft = topLeft, size = Size(cellPx, cellPx))

                                    if (pos == engine.lastMoveFrom || pos == engine.lastMoveTo) {
                                        val destFade = if (anim != null && pos == engine.lastMoveTo) animProg else 1f
                                        if (destFade > 0.02f) {
                                            drawRect(
                                                color = palette.lastMoveTint.copy(alpha = palette.lastMoveTint.alpha * destFade),
                                                topLeft = topLeft,
                                                size = Size(cellPx, cellPx)
                                            )
                                        }
                                    }

                                    if (pos == checkedKingPos && anim == null) {
                                        drawCircle(
                                            color = palette.checkGlow.copy(alpha = 0.52f),
                                            radius = cellPx * 0.46f,
                                            center = Offset((dispC + 0.5f) * cellPx, (dispR + 0.5f) * cellPx)
                                        )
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
                                            style = Stroke(width = 2.4.dp.toPx())
                                        )
                                    }

                                    // Координаты по левому и нижнему краю доски
                                    coordPaint.color = (if (isLight) palette.darkSquare else palette.lightSquare).copy(alpha = 0.78f).toArgb()
                                    if (dispC == 0) {
                                        drawContext.canvas.nativeCanvas.drawText(
                                            "${8 - r}",
                                            topLeft.x + cellPx * 0.06f,
                                            topLeft.y + cellPx * 0.24f,
                                            coordPaint
                                        )
                                    }
                                    if (dispR == 7) {
                                        drawContext.canvas.nativeCanvas.drawText(
                                            ('a' + c).toString(),
                                            topLeft.x + cellPx * 0.80f,
                                            topLeft.y + cellPx * 0.93f,
                                            coordPaint
                                        )
                                    }

                                    val piece = engine.position.board[r][c]
                                    val hiddenByAnim = anim != null && (pos == anim.to || pos == anim.rookTo)
                                    if (piece != null && !hiddenByAnim && dragFrom != pos) {
                                        val boost = if (anim == null && pos == engine.selectedPos) 1.07f else 1f
                                        drawChessPiece(
                                            center = Offset((dispC + 0.5f) * cellPx, (dispR + 0.5f) * cellPx),
                                            cellPx = cellPx * boost,
                                            piece = piece,
                                            palette = palette,
                                            alpha = 1f
                                        )
                                    }

                                    val targetMove = if (anim == null) validDestMap[pos] else null
                                    if (targetMove != null) {
                                        val center = Offset((dispC + 0.5f) * cellPx, (dispR + 0.5f) * cellPx)
                                        val isCapture = piece != null || targetMove.isEnPassant
                                        if (isCapture) {
                                            drawCircle(
                                                color = palette.captureRing.copy(alpha = 0.88f),
                                                radius = cellPx * 0.43f,
                                                center = center,
                                                style = Stroke(width = 2.8.dp.toPx())
                                            )
                                        } else {
                                            drawCircle(
                                                color = palette.validMoveDot.copy(alpha = 0.28f),
                                                radius = cellPx * 0.22f,
                                                center = center
                                            )
                                            drawCircle(
                                                color = palette.validMoveDot,
                                                radius = cellPx * 0.13f,
                                                center = center
                                            )
                                        }
                                    }
                                }
                            }

                            dragFrom?.let { from ->
                                val piece = engine.position.board[from.first][from.second] ?: return@let
                                drawChessPiece(
                                    center = dragPos - grabDelta - Offset(0f, cellPx * 0.06f),
                                    cellPx = cellPx * 1.12f,
                                    piece = piece,
                                    palette = palette,
                                    alpha = 1f
                                )
                            }

                            if (anim != null) {
                                if (anim.capturedAt != null && anim.capturedPiece != null) {
                                    val fade = (1f - animProg * 1.4f).coerceIn(0f, 1f)
                                    if (fade > 0.02f) {
                                        val capDispC = flipBoardCoord(anim.capturedAt.col, flipBoard)
                                        val capDispR = flipBoardCoord(anim.capturedAt.row, flipBoard)
                                        drawChessPiece(
                                            center = Offset((capDispC + 0.5f) * cellPx, (capDispR + 0.5f) * cellPx),
                                            cellPx = cellPx * (0.75f + 0.25f * fade),
                                            piece = anim.capturedPiece,
                                            palette = palette,
                                            alpha = fade
                                        )
                                    }
                                }

                                if (anim.rookFrom != null && anim.rookTo != null && anim.rookPiece != null) {
                                    val rfC = flipBoardCoord(anim.rookFrom.col, flipBoard)
                                    val rfR = flipBoardCoord(anim.rookFrom.row, flipBoard)
                                    val rtC = flipBoardCoord(anim.rookTo.col, flipBoard)
                                    val rtR = flipBoardCoord(anim.rookTo.row, flipBoard)
                                    val rx = ((rfC + (rtC - rfC) * animProg) + 0.5f) * cellPx
                                    val ry = ((rfR + (rtR - rfR) * animProg) + 0.5f) * cellPx
                                    drawChessPiece(Offset(rx, ry), cellPx, anim.rookPiece, palette, 1f)
                                }

                                val fromDispC = flipBoardCoord(anim.from.col, flipBoard)
                                val fromDispR = flipBoardCoord(anim.from.row, flipBoard)
                                val toDispC = flipBoardCoord(anim.to.col, flipBoard)
                                val toDispR = flipBoardCoord(anim.to.row, flipBoard)
                                val lift = sin(animProg * PI).toFloat()
                                val mx = ((fromDispC + (toDispC - fromDispC) * animProg) + 0.5f) * cellPx
                                val my = ((fromDispR + (toDispR - fromDispR) * animProg) + 0.5f) * cellPx - lift * cellPx * 0.05f
                                val displayPiece = if (animProg >= 0.88f) anim.finalPiece else anim.movingPiece
                                drawChessPiece(Offset(mx, my), cellPx * (1f + lift * 0.08f), displayPiece, palette, 1f)
                            }
                        }

                        // Выбор фигуры при превращении пешки
                        if (engine.pendingPromotionTo != null) {
                            val promoColor = engine.position.turn
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.screenBg.copy(alpha = 0.78f))
                                    .clickable { engine.cancelPromotion() },
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = palette.cardBg,
                                    border = BorderStroke(1.5.dp, palette.accent),
                                    modifier = Modifier
                                        .padding(16.dp)
                                        .clickable(enabled = false) { }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = "Превращение пешки",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.textPrimary
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            for (pt in arrayOf(
                                                ChessPieceType.QUEEN,
                                                ChessPieceType.ROOK,
                                                ChessPieceType.BISHOP,
                                                ChessPieceType.KNIGHT
                                            )) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(58.dp)
                                                        .clip(RoundedCornerShape(14.dp))
                                                        .background(palette.frameBg.copy(alpha = 0.65f))
                                                        .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                                        .clickable {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            engine.confirmPromotion(pt)
                                                        },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Canvas(Modifier.fillMaxSize()) {
                                                        drawChessPiece(
                                                            center = Offset(size.width * 0.5f, size.height * 0.5f),
                                                            cellPx = size.minDimension * 0.86f,
                                                            piece = ChessPiece(promoColor, pt),
                                                            palette = palette,
                                                            alpha = 1f
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (engine.status != ChessStatus.PLAYING) {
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
                                        engine.mode == ChessMode.BLUETOOTH -> when (engine.status) {
                                            ChessStatus.WHITE_WON -> if (engine.btLocalColor == ChessColor.WHITE) "ПОБЕДА!" else "ПОРАЖЕНИЕ"
                                            ChessStatus.BLACK_WON -> if (engine.btLocalColor == ChessColor.BLACK) "ПОБЕДА!" else "ПОРАЖЕНИЕ"
                                            ChessStatus.STALEMATE -> "ПАТ — НИЧЬЯ"
                                            ChessStatus.DRAW_MATERIAL -> "НИЧЬЯ (НЕДОСТАТОЧНО ФИГУР)"
                                            ChessStatus.DRAW_50_MOVES -> "НИЧЬЯ (ПРАВИЛО 50 ХОДОВ)"
                                            ChessStatus.DRAW_REPETITION -> "НИЧЬЯ (ТРОЕКРАТНОЕ ПОВТОРЕНИЕ)"
                                            ChessStatus.PLAYING -> ""
                                        }
                                        engine.status == ChessStatus.WHITE_WON -> if (engine.mode == ChessMode.VS_BOT) "МАТ! ПОБЕДА!" else "МАТ! ПОБЕДА БЕЛЫХ!"
                                        engine.status == ChessStatus.BLACK_WON -> if (engine.mode == ChessMode.VS_BOT) "МАТ! БОТ ПОБЕДИЛ" else "МАТ! ПОБЕДА ЧЁРНЫХ!"
                                        engine.status == ChessStatus.STALEMATE -> "ПАТ — НИЧЬЯ"
                                        engine.status == ChessStatus.DRAW_MATERIAL -> "НИЧЬЯ (НЕДОСТАТОЧНО ФИГУР)"
                                        engine.status == ChessStatus.DRAW_50_MOVES -> "НИЧЬЯ (ПРАВИЛО 50 ХОДОВ)"
                                        ChessStatus.DRAW_REPETITION == engine.status -> "НИЧЬЯ (ТРОЕКРАТНОЕ ПОВТОРЕНИЕ)"
                                        else -> ""
                                    }
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = palette.accent
                                    )
                                    engine.endReason?.let { reason ->
                                        Spacer(Modifier.height(6.dp))
                                        Text(reason, style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                                    }
                                    Spacer(Modifier.height(14.dp))
                                    if (engine.mode == ChessMode.BLUETOOTH) {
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
                                                        engine.btLocalColor = if (newHostWhite) ChessColor.WHITE else ChessColor.BLACK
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

                        if (engine.mode == ChessMode.BLUETOOTH && btManager.connectionState != BtConnectionState.CONNECTED) {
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
                    text = "Рокировка • Взятие на проходе • Превращение пешки",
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
private fun ChessStatusBar(
    turn: ChessColor,
    isBotMode: Boolean,
    isBtMode: Boolean,
    btLocalColor: ChessColor,
    btPeerName: String?,
    isBotThinking: Boolean,
    isInCheck: Boolean,
    materialAdv: Int,
    capturedCountWhite: Int,
    capturedCountBlack: Int,
    whiteWins: Int,
    botWins: Int,
    palette: ChessThemePalette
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
                    .background(palette.whiteFill)
                    .border(2.dp, palette.whiteStroke, CircleShape)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = buildString {
                    append("×$capturedCountWhite")
                    if (materialAdv > 0) append(" (+$materialAdv)")
                },
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val statusLabel = when {
                isBotThinking -> "Бот думает..."
                isInCheck -> if (turn == ChessColor.WHITE) "ШАХ белым!" else "ШАХ чёрным!"
                isBtMode -> {
                    val myTurn = turn == btLocalColor
                    val colorHint = if (btLocalColor == ChessColor.WHITE) "Белые" else "Чёрные"
                    if (myTurn) "Ваш ход ($colorHint)" else "Ход соперника"
                }
                turn == ChessColor.WHITE -> if (isBotMode) "Ваш ход (Белые)" else "Ход белых"
                else -> if (isBotMode) "Ход бота" else "Ход чёрных"
            }
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (isInCheck) palette.checkGlow else palette.accent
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
                text = buildString {
                    if (materialAdv < 0) append("(+${-materialAdv}) ")
                    append("×$capturedCountBlack")
                },
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary
            )
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(palette.blackFill)
                    .border(2.dp, palette.blackStroke, CircleShape)
            )
        }
    }
}

private fun DrawScope.drawChessPiece(
    center: Offset,
    cellPx: Float,
    piece: ChessPiece,
    palette: ChessThemePalette,
    alpha: Float
) {
    val fill = (if (piece.color == ChessColor.WHITE) palette.whiteFill else palette.blackFill).copy(alpha = alpha)
    val stroke = (if (piece.color == ChessColor.WHITE) palette.whiteStroke else palette.blackStroke).copy(alpha = alpha)
    val s = cellPx * 0.42f
    val cx = center.x
    val cy = center.y
    val strokeWidth = (cellPx * if (palette.isNeon) 0.052f else 0.042f).coerceAtLeast(1.4f)

    fun drawShapePath(path: Path) {
        if (palette.isNeon) {
            drawPath(
                path = path,
                color = stroke.copy(alpha = 0.25f * alpha),
                style = Stroke(width = strokeWidth * 2.4f, join = StrokeJoin.Round, cap = StrokeCap.Round)
            )
        }
        drawPath(path = path, color = fill)
        drawPath(
            path = path,
            color = stroke,
            style = Stroke(width = strokeWidth, join = StrokeJoin.Round, cap = StrokeCap.Round)
        )
    }

    when (piece.type) {
        ChessPieceType.PAWN -> {
            drawCircle(
                color = fill,
                radius = s * 0.34f,
                center = Offset(cx, cy - s * 0.44f)
            )
            drawCircle(
                color = stroke,
                radius = s * 0.34f,
                center = Offset(cx, cy - s * 0.44f),
                style = Stroke(width = strokeWidth)
            )
            val body = Path().apply {
                moveTo(cx - s * 0.56f, cy + s * 0.82f)
                lineTo(cx + s * 0.56f, cy + s * 0.82f)
                lineTo(cx + s * 0.44f, cy + s * 0.55f)
                lineTo(cx + s * 0.22f, cy - s * 0.14f)
                lineTo(cx - s * 0.22f, cy - s * 0.14f)
                lineTo(cx - s * 0.44f, cy + s * 0.55f)
                close()
            }
            drawShapePath(body)
        }

        ChessPieceType.ROOK -> {
            val rook = Path().apply {
                moveTo(cx - s * 0.62f, cy + s * 0.82f)
                lineTo(cx + s * 0.62f, cy + s * 0.82f)
                lineTo(cx + s * 0.50f, cy + s * 0.54f)
                lineTo(cx + s * 0.42f, cy - s * 0.36f)
                lineTo(cx + s * 0.56f, cy - s * 0.50f)
                lineTo(cx + s * 0.56f, cy - s * 0.82f)
                lineTo(cx + s * 0.30f, cy - s * 0.82f)
                lineTo(cx + s * 0.30f, cy - s * 0.60f)
                lineTo(cx + s * 0.12f, cy - s * 0.60f)
                lineTo(cx + s * 0.12f, cy - s * 0.82f)
                lineTo(cx - s * 0.12f, cy - s * 0.82f)
                lineTo(cx - s * 0.12f, cy - s * 0.60f)
                lineTo(cx - s * 0.30f, cy - s * 0.60f)
                lineTo(cx - s * 0.30f, cy - s * 0.82f)
                lineTo(cx - s * 0.56f, cy - s * 0.82f)
                lineTo(cx - s * 0.56f, cy - s * 0.50f)
                lineTo(cx - s * 0.42f, cy - s * 0.36f)
                lineTo(cx - s * 0.50f, cy + s * 0.54f)
                close()
            }
            drawShapePath(rook)
        }

        ChessPieceType.KNIGHT -> {
            val knight = Path().apply {
                moveTo(cx - s * 0.60f, cy + s * 0.82f)
                lineTo(cx + s * 0.62f, cy + s * 0.82f)
                lineTo(cx + s * 0.54f, cy + s * 0.44f)
                cubicTo(
                    cx + s * 0.60f, cy - s * 0.15f,
                    cx + s * 0.45f, cy - s * 0.68f,
                    cx + s * 0.05f, cy - s * 0.84f
                )
                lineTo(cx - s * 0.06f, cy - s * 0.94f)
                lineTo(cx - s * 0.18f, cy - s * 0.72f)
                lineTo(cx - s * 0.58f, cy - s * 0.32f)
                lineTo(cx - s * 0.50f, cy - s * 0.08f)
                lineTo(cx - s * 0.14f, cy - s * 0.18f)
                cubicTo(
                    cx - s * 0.10f, cy + s * 0.05f,
                    cx - s * 0.35f, cy + s * 0.25f,
                    cx - s * 0.48f, cy + s * 0.55f
                )
                close()
            }
            drawShapePath(knight)
            drawCircle(color = stroke, radius = s * 0.07f, center = Offset(cx - s * 0.22f, cy - s * 0.42f))
        }

        ChessPieceType.BISHOP -> {
            val bishop = Path().apply {
                moveTo(cx - s * 0.58f, cy + s * 0.82f)
                lineTo(cx + s * 0.58f, cy + s * 0.82f)
                lineTo(cx + s * 0.44f, cy + s * 0.56f)
                cubicTo(
                    cx + s * 0.48f, cy + s * 0.08f,
                    cx + s * 0.42f, cy - s * 0.46f,
                    cx, cy - s * 0.76f
                )
                cubicTo(
                    cx - s * 0.42f, cy - s * 0.46f,
                    cx - s * 0.48f, cy + s * 0.08f,
                    cx - s * 0.44f, cy + s * 0.56f
                )
                close()
            }
            drawShapePath(bishop)
            drawCircle(color = fill, radius = s * 0.14f, center = Offset(cx, cy - s * 0.86f))
            drawCircle(color = stroke, radius = s * 0.14f, center = Offset(cx, cy - s * 0.86f), style = Stroke(width = strokeWidth))
            drawLine(
                color = stroke,
                start = Offset(cx - s * 0.16f, cy - s * 0.30f),
                end = Offset(cx + s * 0.16f, cy + s * 0.02f),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        }

        ChessPieceType.QUEEN -> {
            val queen = Path().apply {
                moveTo(cx - s * 0.60f, cy + s * 0.82f)
                lineTo(cx + s * 0.60f, cy + s * 0.82f)
                lineTo(cx + s * 0.46f, cy + s * 0.52f)
                lineTo(cx + s * 0.72f, cy - s * 0.48f)
                lineTo(cx + s * 0.34f, cy - s * 0.12f)
                lineTo(cx + s * 0.34f, cy - s * 0.70f)
                lineTo(cx + s * 0.12f, cy - s * 0.22f)
                lineTo(cx, cy - s * 0.80f)
                lineTo(cx - s * 0.12f, cy - s * 0.22f)
                lineTo(cx - s * 0.34f, cy - s * 0.70f)
                lineTo(cx - s * 0.34f, cy - s * 0.12f)
                lineTo(cx - s * 0.72f, cy - s * 0.48f)
                lineTo(cx - s * 0.46f, cy + s * 0.52f)
                close()
            }
            drawShapePath(queen)
            for (tip in arrayOf(
                Offset(cx - s * 0.72f, cy - s * 0.50f),
                Offset(cx - s * 0.34f, cy - s * 0.72f),
                Offset(cx, cy - s * 0.82f),
                Offset(cx + s * 0.34f, cy - s * 0.72f),
                Offset(cx + s * 0.72f, cy - s * 0.50f)
            )) {
                drawCircle(color = stroke, radius = s * 0.08f, center = tip)
            }
        }

        ChessPieceType.KING -> {
            drawLine(
                color = stroke,
                start = Offset(cx, cy - s * 0.96f),
                end = Offset(cx, cy - s * 0.54f),
                strokeWidth = strokeWidth * 1.45f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = stroke,
                start = Offset(cx - s * 0.20f, cy - s * 0.80f),
                end = Offset(cx + s * 0.20f, cy - s * 0.80f),
                strokeWidth = strokeWidth * 1.45f,
                cap = StrokeCap.Round
            )
            val king = Path().apply {
                moveTo(cx - s * 0.62f, cy + s * 0.82f)
                lineTo(cx + s * 0.62f, cy + s * 0.82f)
                lineTo(cx + s * 0.48f, cy + s * 0.50f)
                cubicTo(
                    cx + s * 0.76f, cy + s * 0.04f,
                    cx + s * 0.62f, cy - s * 0.52f,
                    cx, cy - s * 0.54f
                )
                cubicTo(
                    cx - s * 0.62f, cy - s * 0.52f,
                    cx - s * 0.76f, cy + s * 0.04f,
                    cx - s * 0.48f, cy + s * 0.50f
                )
                close()
            }
            drawShapePath(king)
            drawLine(
                color = stroke,
                start = Offset(cx, cy - s * 0.46f),
                end = Offset(cx, cy + s * 0.40f),
                strokeWidth = strokeWidth * 0.85f,
                cap = StrokeCap.Round
            )
        }
    }
}