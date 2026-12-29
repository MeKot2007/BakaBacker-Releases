package com.myplayer.app

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DirectionsBoat
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

const val BS_SIZE = 10
val BS_FLEET_SPEC = listOf(4, 3, 3, 2, 2, 2, 1, 1, 1, 1)
val BS_COL_LABELS = charArrayOf('А', 'Б', 'В', 'Г', 'Д', 'Е', 'Ж', 'З', 'И', 'К')
private const val BATTLESHIP_PREFS = "baka_backer_battleship_prefs"

enum class BattleshipMode(val title: String) {
    VS_BOT("Бот"),
    BLUETOOTH("Онлайн / BT")
}

enum class BattleshipDifficulty(val title: String) {
    EASY("Лёгкий"),
    MEDIUM("Средний"),
    HARD("Сложный")
}

enum class BsPhase {
    SETUP,
    BATTLE,
    FINISHED
}

enum class BsBoardTab(val title: String) {
    ENEMY("Поле врага"),
    MINE("Мой флот")
}

data class BsPos(val row: Int, val col: Int)

data class BsShip(
    val id: Int,
    val row: Int,
    val col: Int,
    val length: Int,
    val horizontal: Boolean
) {
    fun cells(): List<BsPos> = List(length) { i ->
        if (horizontal) BsPos(row, col + i) else BsPos(row + i, col)
    }
}

enum class BsCellMark {
    UNKNOWN,
    MISS,
    HIT,
    SUNK
}

enum class BsShotOutcome {
    MISS,
    HIT,
    SUNK,
    WIN
}

internal data class BsShotAnimation(
    val id: Int,
    val pos: BsPos,
    val isHit: Boolean,
    val isSunk: Boolean,
    val onEnemyBoard: Boolean,
    val haloCells: List<BsPos> = emptyList()
)

internal data class BsShipRotateAnim(
    val id: Int,
    val shipId: Int,
    val fromRow: Int,
    val fromCol: Int,
    val fromHorizontal: Boolean,
    val toRow: Int,
    val toCol: Int,
    val toHorizontal: Boolean
)

internal data class BsShipShakeAnim(
    val id: Int,
    val shipId: Int
)

internal data class BsDragPreview(
    val row: Int,
    val col: Int,
    val length: Int,
    val horizontal: Boolean,
    val isValid: Boolean
)

internal data class BsActiveDrag(
    val shipId: Int?,
    val length: Int,
    val horizontal: Boolean,
    val grabCellIndex: Int,
    val pointerInRoot: Offset,
    val preview: BsDragPreview?
)

object BattleshipRules {

    fun emptyMarks(): Array<Array<BsCellMark>> = Array(BS_SIZE) { Array(BS_SIZE) { BsCellMark.UNKNOWN } }

    fun copyMarks(src: Array<Array<BsCellMark>>): Array<Array<BsCellMark>> =
        Array(BS_SIZE) { r -> src[r].clone() }

    fun canPlaceShip(
        ships: List<BsShip>,
        row: Int,
        col: Int,
        length: Int,
        horizontal: Boolean,
        ignoreShipId: Int = -1
    ): Boolean {
        if (length !in 1..4) return false
        val endR = if (horizontal) row else row + length - 1
        val endC = if (horizontal) col + length - 1 else col
        if (row !in 0 until BS_SIZE || col !in 0 until BS_SIZE) return false
        if (endR !in 0 until BS_SIZE || endC !in 0 until BS_SIZE) return false

        val forbidden = HashSet<BsPos>(64)
        for (ship in ships) {
            if (ship.id == ignoreShipId) continue
            for (cell in ship.cells()) {
                for (dr in -1..1) {
                    for (dc in -1..1) {
                        val nr = cell.row + dr
                        val nc = cell.col + dc
                        if (nr in 0 until BS_SIZE && nc in 0 until BS_SIZE) {
                            forbidden.add(BsPos(nr, nc))
                        }
                    }
                }
            }
        }

        for (i in 0 until length) {
            val pos = if (horizontal) BsPos(row, col + i) else BsPos(row + i, col)
            if (pos in forbidden) return false
        }
        return true
    }

    fun findRotatedPlacement(ships: List<BsShip>, ship: BsShip): BsShip? {
        val targetHoriz = !ship.horizontal
        val candidates = LinkedHashSet<BsPos>()

        // 1) Якорь верхнего левого угла с привязкой к границам поля
        val topR = if (!targetHoriz) ship.row.coerceAtMost(BS_SIZE - ship.length) else ship.row
        val topC = if (targetHoriz) ship.col.coerceAtMost(BS_SIZE - ship.length) else ship.col
        candidates.add(BsPos(topR, topC))

        // 2) Поворот относительно центра корабля
        val midR = ship.row + if (ship.horizontal) 0 else ship.length / 2
        val midC = ship.col + if (ship.horizontal) ship.length / 2 else 0
        val pivotR = if (targetHoriz) midR.coerceIn(0, BS_SIZE - 1) else (midR - ship.length / 2).coerceIn(0, BS_SIZE - ship.length)
        val pivotC = if (targetHoriz) (midC - ship.length / 2).coerceIn(0, BS_SIZE - ship.length) else midC.coerceIn(0, BS_SIZE - 1)
        candidates.add(BsPos(pivotR, pivotC))

        // 3) Небольшие сдвиги вдоль новой ориентации, если рядом борт или другой корабль
        for (delta in listOf(-1, 1, -2, 2)) {
            val sr = if (targetHoriz) topR else (topR + delta).coerceIn(0, BS_SIZE - ship.length)
            val sc = if (targetHoriz) (topC + delta).coerceIn(0, BS_SIZE - ship.length) else topC
            candidates.add(BsPos(sr, sc))
        }

        for (pos in candidates) {
            if (canPlaceShip(ships, pos.row, pos.col, ship.length, targetHoriz, ignoreShipId = ship.id)) {
                return ship.copy(row = pos.row, col = pos.col, horizontal = targetHoriz)
            }
        }
        return null
    }

    fun generateRandomFleet(rng: Random = Random.Default): List<BsShip> {
        repeat(80) {
            val placed = ArrayList<BsShip>(BS_FLEET_SPEC.size)
            var nextId = 1
            var allOk = true
            for (len in BS_FLEET_SPEC) {
                val candidates = ArrayList<Triple<Int, Int, Boolean>>(120)
                for (r in 0 until BS_SIZE) {
                    for (c in 0 until BS_SIZE) {
                        if (canPlaceShip(placed, r, c, len, true)) {
                            candidates.add(Triple(r, c, true))
                        }
                        if (len > 1 && canPlaceShip(placed, r, c, len, false)) {
                            candidates.add(Triple(r, c, false))
                        }
                    }
                }
                if (candidates.isEmpty()) {
                    allOk = false
                    break
                }
                val pick = candidates[rng.nextInt(candidates.size)]
                placed.add(BsShip(id = nextId++, row = pick.first, col = pick.second, length = len, horizontal = pick.third))
            }
            if (allOk && placed.size == BS_FLEET_SPEC.size) {
                return placed
            }
        }
        return emptyList()
    }

    fun surroundingHalo(cells: List<BsPos>): Set<BsPos> {
        val own = cells.toHashSet()
        val halo = HashSet<BsPos>(cells.size * 6)
        for (cell in cells) {
            for (dr in -1..1) {
                for (dc in -1..1) {
                    val nr = cell.row + dr
                    val nc = cell.col + dc
                    if (nr in 0 until BS_SIZE && nc in 0 until BS_SIZE) {
                        val candidate = BsPos(nr, nc)
                        if (candidate !in own) halo.add(candidate)
                    }
                }
            }
        }
        return halo
    }

    fun evaluateShot(
        ships: List<BsShip>,
        existingHits: Set<BsPos>,
        target: BsPos
    ): Pair<BsShotOutcome, BsShip?> {
        val hitShip = ships.firstOrNull { target in it.cells() }
            ?: return BsShotOutcome.MISS to null

        val allHitsNow = existingHits + target
        val shipCells = hitShip.cells()
        val isShipSunk = shipCells.all { it in allHitsNow }
        if (!isShipSunk) {
            return BsShotOutcome.HIT to hitShip
        }

        val allFleetCells = ships.flatMapTo(HashSet()) { it.cells() }
        val allSunk = allFleetCells.isNotEmpty() && allFleetCells.all { it in allHitsNow }
        return (if (allSunk) BsShotOutcome.WIN else BsShotOutcome.SUNK) to hitShip
    }

    fun encodeFleet(ships: List<BsShip>): String = ships.joinToString(";") { s ->
        "${s.row},${s.col},${s.length},${if (s.horizontal) "H" else "V"}"
    }

    fun decodeFleet(raw: String): List<BsShip> {
        if (raw.isBlank()) return emptyList()
        val result = ArrayList<BsShip>(BS_FLEET_SPEC.size)
        var nextId = 1
        for (token in raw.split(';')) {
            if (token.isBlank()) continue
            val parts = token.split(',')
            if (parts.size != 4) continue
            val r = parts[0].toIntOrNull() ?: continue
            val c = parts[1].toIntOrNull() ?: continue
            val len = parts[2].toIntOrNull() ?: continue
            val horiz = when (parts[3]) {
                "H" -> true
                "V" -> false
                else -> continue
            }
            if (r in 0 until BS_SIZE && c in 0 until BS_SIZE && len in 1..4) {
                result.add(BsShip(id = nextId++, row = r, col = c, length = len, horizontal = horiz))
            }
        }
        return result
    }
}

object BattleshipBotAi {

    fun chooseShot(
        marks: Array<Array<BsCellMark>>,
        remainingShipLengths: List<Int>,
        difficulty: BattleshipDifficulty,
        rng: Random = Random.Default
    ): BsPos {
        val unknowns = ArrayList<BsPos>(BS_SIZE * BS_SIZE)
        val woundedHits = ArrayList<BsPos>(8)
        for (r in 0 until BS_SIZE) {
            for (c in 0 until BS_SIZE) {
                when (marks[r][c]) {
                    BsCellMark.UNKNOWN -> unknowns.add(BsPos(r, c))
                    BsCellMark.HIT -> woundedHits.add(BsPos(r, c))
                    else -> Unit
                }
            }
        }
        if (unknowns.isEmpty()) return BsPos(0, 0)

        // Режим добивания раненого корабля
        val useTargetLogic = woundedHits.isNotEmpty() &&
            (difficulty != BattleshipDifficulty.EASY || rng.nextFloat() < 0.45f)
        if (useTargetLogic) {
            val targets = targetCandidates(marks, woundedHits)
            if (targets.isNotEmpty()) {
                return targets[rng.nextInt(targets.size)]
            }
        }

        return when (difficulty) {
            BattleshipDifficulty.EASY -> unknowns[rng.nextInt(unknowns.size)]

            BattleshipDifficulty.MEDIUM -> {
                val needsParity = remainingShipLengths.any { it >= 2 }
                val parity = if (needsParity) unknowns.filter { (it.row + it.col) % 2 == 0 } else emptyList()
                val pool = if (parity.isNotEmpty()) parity else unknowns
                pool[rng.nextInt(pool.size)]
            }

            BattleshipDifficulty.HARD -> {
                val lengthsToCheck = remainingShipLengths.ifEmpty { listOf(1) }
                val heatmap = Array(BS_SIZE) { IntArray(BS_SIZE) }
                for (len in lengthsToCheck) {
                    for (r in 0 until BS_SIZE) {
                        for (c in 0 until BS_SIZE) {
                            if (c + len <= BS_SIZE && isValidPlacementForHeatmap(marks, r, c, len, true)) {
                                for (k in 0 until len) heatmap[r][c + k]++
                            }
                            if (len > 1 && r + len <= BS_SIZE && isValidPlacementForHeatmap(marks, r, c, len, false)) {
                                for (k in 0 until len) heatmap[r + k][c]++
                            }
                        }
                    }
                }
                var bestScore = -1
                val bestCells = ArrayList<BsPos>(16)
                for (pos in unknowns) {
                    val s = heatmap[pos.row][pos.col]
                    if (s > bestScore) {
                        bestScore = s
                        bestCells.clear()
                        bestCells.add(pos)
                    } else if (s == bestScore) {
                        bestCells.add(pos)
                    }
                }
                bestCells[rng.nextInt(bestCells.size)]
            }
        }
    }

    private fun targetCandidates(marks: Array<Array<BsCellMark>>, woundedHits: List<BsPos>): List<BsPos> {
        if (woundedHits.size >= 2) {
            val sameRow = woundedHits.all { it.row == woundedHits.first().row }
            val sameCol = woundedHits.all { it.col == woundedHits.first().col }
            if (sameRow) {
                val r = woundedHits.first().row
                val minC = woundedHits.minOf { it.col }
                val maxC = woundedHits.maxOf { it.col }
                val lineEnds = ArrayList<BsPos>(2)
                if (minC - 1 >= 0 && marks[r][minC - 1] == BsCellMark.UNKNOWN) lineEnds.add(BsPos(r, minC - 1))
                if (maxC + 1 < BS_SIZE && marks[r][maxC + 1] == BsCellMark.UNKNOWN) lineEnds.add(BsPos(r, maxC + 1))
                if (lineEnds.isNotEmpty()) return lineEnds
            } else if (sameCol) {
                val c = woundedHits.first().col
                val minR = woundedHits.minOf { it.row }
                val maxR = woundedHits.maxOf { it.row }
                val lineEnds = ArrayList<BsPos>(2)
                if (minR - 1 >= 0 && marks[minR - 1][c] == BsCellMark.UNKNOWN) lineEnds.add(BsPos(minR - 1, c))
                if (maxR + 1 < BS_SIZE && marks[maxR + 1][c] == BsCellMark.UNKNOWN) lineEnds.add(BsPos(maxR + 1, c))
                if (lineEnds.isNotEmpty()) return lineEnds
            }
        }

        val orth = ArrayList<BsPos>(4)
        val dirs = arrayOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
        for (h in woundedHits) {
            for ((dr, dc) in dirs) {
                val nr = h.row + dr
                val nc = h.col + dc
                if (nr in 0 until BS_SIZE && nc in 0 until BS_SIZE && marks[nr][nc] == BsCellMark.UNKNOWN) {
                    val p = BsPos(nr, nc)
                    if (p !in orth) orth.add(p)
                }
            }
        }
        return orth
    }

    private fun isValidPlacementForHeatmap(
        marks: Array<Array<BsCellMark>>,
        row: Int,
        col: Int,
        len: Int,
        horizontal: Boolean
    ): Boolean {
        for (i in 0 until len) {
            val r = if (horizontal) row else row + i
            val c = if (horizontal) col + i else col
            if (marks[r][c] == BsCellMark.MISS || marks[r][c] == BsCellMark.SUNK) return false
        }
        return true
    }
}

internal object BattleshipSession {
    private var engine: BattleshipEngine? = null

    fun getOrCreate(context: Context): BattleshipEngine {
        return engine ?: BattleshipEngine(context.applicationContext).also { engine = it }
    }
}

internal class BattleshipEngine(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(BATTLESHIP_PREFS, Context.MODE_PRIVATE)

    var mode by mutableStateOf(BattleshipMode.VS_BOT)
        private set
    var difficulty by mutableStateOf(loadDifficulty())
        private set
    var phase by mutableStateOf(BsPhase.SETUP)
        private set
    var activeBoardTab by mutableStateOf(BsBoardTab.ENEMY)

    var myShips by mutableStateOf<List<BsShip>>(emptyList())
        private set
    var myBoardMarks by mutableStateOf(BattleshipRules.emptyMarks())
        private set
    var enemyShips by mutableStateOf<List<BsShip>>(emptyList())
        private set
    var enemyBoardMarks by mutableStateOf(BattleshipRules.emptyMarks())
        private set

    var mySunkLengths by mutableStateOf<List<Int>>(emptyList())
        private set
    var enemySunkLengths by mutableStateOf<List<Int>>(emptyList())

    var selectedShipId by mutableStateOf<Int?>(null)
        private set
    var selectedDockLength by mutableStateOf<Int?>(4)
        private set
    var placementHorizontal by mutableStateOf(true)
        private set
    var invalidFlashPos by mutableStateOf<BsPos?>(null)
        private set

    var isMyTurn by mutableStateOf(true)
        private set
    var isBotShooting by mutableStateOf(false)
        private set
    var myReady by mutableStateOf(false)
        private set
    var peerReady by mutableStateOf(false)
        private set
    var hostStartsFirst by mutableStateOf(true)
    var btIsHost by mutableStateOf(true)
    var btConnected by mutableStateOf(false)
    var awaitingBtShotResult by mutableStateOf(false)
        private set
    var pendingBtShot by mutableStateOf<BsPos?>(null)
        private set

    var winnerIsMe by mutableStateOf<Boolean?>(null)
        private set
    var endReason by mutableStateOf<String?>(null)
        private set
    var lastMyShot by mutableStateOf<BsPos?>(null)
        private set
    var lastEnemyShot by mutableStateOf<BsPos?>(null)
        private set
    var activeShotAnim by mutableStateOf<BsShotAnimation?>(null)
        private set

    var botPlayerWins by mutableIntStateOf(prefs.getInt("bs_player_wins", 0))
        private set
    var botAiWins by mutableIntStateOf(prefs.getInt("bs_bot_wins", 0))
        private set

    var boardVersion by mutableIntStateOf(0)
        private set
    var gameNonce by mutableIntStateOf(0)
        private set
    var activeRotateAnim by mutableStateOf<BsShipRotateAnim?>(null)
        private set
    var activeShakeAnim by mutableStateOf<BsShipShakeAnim?>(null)
        private set
    var lastOpponentEventText by mutableStateOf<String?>(null)
        private set
    var lastOpponentEventIsHit by mutableStateOf(false)
        private set
    var unseenEnemyHitsOnMe by mutableIntStateOf(0)
        private set

    private var nextShipId = 1
    private var shotAnimCounter = 0
    private var rotateAnimCounter = 0
    private var shakeAnimCounter = 0

    var onLocalBtReady: (() -> Unit)? = null
    var onLocalBtShot: ((Int, Int) -> Unit)? = null
    var onSendBtShotResult: ((Int, Int, BsShotOutcome, List<BsPos>) -> Unit)? = null
    var onSendBtRevealFleet: ((String) -> Unit)? = null

    private fun loadDifficulty(): BattleshipDifficulty {
        val raw = prefs.getString("bs_diff", BattleshipDifficulty.MEDIUM.name)
        return BattleshipDifficulty.entries.firstOrNull { it.name == raw } ?: BattleshipDifficulty.MEDIUM
    }

    fun selectMode(newMode: BattleshipMode) {
        if (newMode == mode) return
        mode = newMode
        restartToSetup()
    }

    fun selectDifficulty(newDiff: BattleshipDifficulty) {
        if (newDiff == difficulty) return
        difficulty = newDiff
        prefs.edit().putString("bs_diff", newDiff.name).apply()
        if (mode == BattleshipMode.VS_BOT) restartToSetup()
    }

    fun clearShotAnimation(id: Int) {
        if (activeShotAnim?.id == id) activeShotAnim = null
    }

    fun clearRotateAnimation(id: Int) {
        if (activeRotateAnim?.id == id) activeRotateAnim = null
    }

    fun clearShakeAnimation(id: Int) {
        if (activeShakeAnim?.id == id) activeShakeAnim = null
    }

    fun selectBoardTab(tab: BsBoardTab) {
        activeBoardTab = tab
        if (tab == BsBoardTab.MINE) {
            unseenEnemyHitsOnMe = 0
        }
    }

    private fun formatCoord(pos: BsPos): String = "${BS_COL_LABELS[pos.col]}${pos.row + 1}"

    fun clearInvalidFlash() {
        invalidFlashPos = null
    }

    fun restartToSetup() {
        myShips = emptyList()
        enemyShips = emptyList()
        myBoardMarks = BattleshipRules.emptyMarks()
        enemyBoardMarks = BattleshipRules.emptyMarks()
        mySunkLengths = emptyList()
        enemySunkLengths = emptyList()
        phase = BsPhase.SETUP
        activeBoardTab = BsBoardTab.MINE
        selectedShipId = null
        selectedDockLength = 4
        placementHorizontal = true
        invalidFlashPos = null
        isMyTurn = if (mode == BattleshipMode.VS_BOT) true else (btIsHost == hostStartsFirst)
        isBotShooting = false
        myReady = false
        peerReady = false
        awaitingBtShotResult = false
        pendingBtShot = null
        winnerIsMe = null
        endReason = null
        lastMyShot = null
        lastEnemyShot = null
        activeShotAnim = null
        activeRotateAnim = null
        activeShakeAnim = null
        lastOpponentEventText = null
        lastOpponentEventIsHit = false
        unseenEnemyHitsOnMe = 0
        nextShipId = 1
        gameNonce++
        boardVersion++
    }

    fun remainingToPlaceForLength(len: Int): Int {
        val required = BS_FLEET_SPEC.count { it == len }
        val placed = myShips.count { it.length == len }
        return (required - placed).coerceAtLeast(0)
    }

    fun randomizeMyFleet() {
        if (phase != BsPhase.SETUP || myReady) return
        val fleet = BattleshipRules.generateRandomFleet()
        myShips = fleet
        nextShipId = (fleet.maxOfOrNull { it.id } ?: 0) + 1
        selectedShipId = null
        selectedDockLength = null
        invalidFlashPos = null
        activeRotateAnim = null
        activeShakeAnim = null
        boardVersion++
    }

    fun clearMyFleet() {
        if (phase != BsPhase.SETUP || myReady) return
        myShips = emptyList()
        selectedShipId = null
        selectedDockLength = 4
        invalidFlashPos = null
        activeRotateAnim = null
        activeShakeAnim = null
        nextShipId = 1
        boardVersion++
    }

    fun selectDockShip(length: Int) {
        if (phase != BsPhase.SETUP || myReady) return
        if (remainingToPlaceForLength(length) <= 0) return
        selectedShipId = null
        selectedDockLength = if (selectedDockLength == length) null else length
        boardVersion++
    }

    fun toggleOrRotatePlacement(): Boolean {
        if (phase != BsPhase.SETUP || myReady) return false
        val selId = selectedShipId
        if (selId != null) {
            val ship = myShips.firstOrNull { it.id == selId } ?: return false
            val rotated = BattleshipRules.findRotatedPlacement(myShips, ship)
            if (rotated != null) {
                activeShakeAnim = null
                activeRotateAnim = BsShipRotateAnim(
                    id = ++rotateAnimCounter,
                    shipId = ship.id,
                    fromRow = ship.row,
                    fromCol = ship.col,
                    fromHorizontal = ship.horizontal,
                    toRow = rotated.row,
                    toCol = rotated.col,
                    toHorizontal = rotated.horizontal
                )
                myShips = myShips.map { if (it.id == ship.id) rotated else it }
                placementHorizontal = rotated.horizontal
                boardVersion++
                return true
            }
            activeShakeAnim = BsShipShakeAnim(id = ++shakeAnimCounter, shipId = ship.id)
            boardVersion++
            return false
        } else {
            placementHorizontal = !placementHorizontal
            boardVersion++
            return true
        }
    }

    /** Правый клик по кораблю (Desktop): повернуть его на месте, даже если он не был выбран. */
    fun rotateShipAt(row: Int, col: Int): Boolean {
        if (phase != BsPhase.SETUP || myReady) return false
        val ship = myShips.firstOrNull { BsPos(row, col) in it.cells() } ?: return false
        selectedShipId = ship.id
        selectedDockLength = null
        return toggleOrRotatePlacement()
    }

    fun focusShip(shipId: Int) {
        if (phase != BsPhase.SETUP || myReady) return
        val ship = myShips.firstOrNull { it.id == shipId } ?: return
        selectedShipId = ship.id
        selectedDockLength = null
        placementHorizontal = ship.horizontal
        boardVersion++
    }

    fun moveShipTo(shipId: Int, row: Int, col: Int, horizontal: Boolean): Boolean {
        if (phase != BsPhase.SETUP || myReady) return false
        val ship = myShips.firstOrNull { it.id == shipId } ?: return false
        activeRotateAnim = null
        activeShakeAnim = null
        if (BattleshipRules.canPlaceShip(myShips, row, col, ship.length, horizontal, ignoreShipId = ship.id)) {
            myShips = myShips.map {
                if (it.id == ship.id) it.copy(row = row, col = col, horizontal = horizontal) else it
            }
            selectedShipId = ship.id
            selectedDockLength = null
            placementHorizontal = horizontal
            boardVersion++
            return true
        }
        invalidFlashPos = BsPos(row.coerceIn(0, BS_SIZE - 1), col.coerceIn(0, BS_SIZE - 1))
        selectedShipId = ship.id
        boardVersion++
        return false
    }

    fun placeNewShipFromDock(length: Int, row: Int, col: Int, horizontal: Boolean): Boolean {
        if (phase != BsPhase.SETUP || myReady || remainingToPlaceForLength(length) <= 0) return false
        if (BattleshipRules.canPlaceShip(myShips, row, col, length, horizontal)) {
            val newShip = BsShip(
                id = nextShipId++,
                row = row,
                col = col,
                length = length,
                horizontal = horizontal
            )
            myShips = myShips + newShip
            selectedShipId = newShip.id
            selectedDockLength = null
            placementHorizontal = horizontal
            boardVersion++
            return true
        }
        invalidFlashPos = BsPos(row.coerceIn(0, BS_SIZE - 1), col.coerceIn(0, BS_SIZE - 1))
        boardVersion++
        return false
    }

    fun removeSelectedShip() {
        if (phase != BsPhase.SETUP || myReady) return
        val selId = selectedShipId ?: return
        removeShipById(selId)
    }

    fun removeShipById(shipId: Int): Boolean {
        if (phase != BsPhase.SETUP || myReady) return false
        val ship = myShips.firstOrNull { it.id == shipId } ?: return false
        myShips = myShips.filterNot { it.id == shipId }
        if (selectedShipId == shipId) selectedShipId = null
        if (activeRotateAnim?.shipId == shipId) activeRotateAnim = null
        if (activeShakeAnim?.shipId == shipId) activeShakeAnim = null
        selectedDockLength = ship.length
        boardVersion++
        return true
    }

    fun onSetupCellTap(row: Int, col: Int): Boolean {
        if (phase != BsPhase.SETUP || myReady) return false
        val tappedPos = BsPos(row, col)
        val shipAtCell = myShips.firstOrNull { tappedPos in it.cells() }

        if (shipAtCell != null) {
            if (selectedShipId == shipAtCell.id) {
                return toggleOrRotatePlacement()
            } else {
                selectedShipId = shipAtCell.id
                selectedDockLength = null
                placementHorizontal = shipAtCell.horizontal
                boardVersion++
                return true
            }
        }

        val selId = selectedShipId
        if (selId != null) {
            val ship = myShips.firstOrNull { it.id == selId } ?: return false
            val r = if (!placementHorizontal) row.coerceAtMost(BS_SIZE - ship.length) else row
            val c = if (placementHorizontal) col.coerceAtMost(BS_SIZE - ship.length) else col
            if (BattleshipRules.canPlaceShip(myShips, r, c, ship.length, placementHorizontal, ignoreShipId = ship.id)) {
                myShips = myShips.map {
                    if (it.id == ship.id) it.copy(row = r, col = c, horizontal = placementHorizontal) else it
                }
                boardVersion++
                return true
            }
            invalidFlashPos = tappedPos
            boardVersion++
            return false
        }

        val dockLen = selectedDockLength ?: return false
        if (remainingToPlaceForLength(dockLen) <= 0) return false
        val r = if (!placementHorizontal) row.coerceAtMost(BS_SIZE - dockLen) else row
        val c = if (placementHorizontal) col.coerceAtMost(BS_SIZE - dockLen) else col
        if (BattleshipRules.canPlaceShip(myShips, r, c, dockLen, placementHorizontal)) {
            val newShip = BsShip(
                id = nextShipId++,
                row = r,
                col = c,
                length = dockLen,
                horizontal = placementHorizontal
            )
            myShips = myShips + newShip
            selectedShipId = newShip.id
            selectedDockLength = null
            boardVersion++
            return true
        }

        invalidFlashPos = tappedPos
        boardVersion++
        return false
    }

    fun confirmReady(): Boolean {
        if (phase != BsPhase.SETUP || myShips.size != BS_FLEET_SPEC.size || myReady) return false
        selectedShipId = null
        selectedDockLength = null
        activeRotateAnim = null
        activeShakeAnim = null
        lastOpponentEventText = null
        lastOpponentEventIsHit = false
        unseenEnemyHitsOnMe = 0
        myReady = true
        if (mode == BattleshipMode.VS_BOT) {
            enemyShips = BattleshipRules.generateRandomFleet()
            isMyTurn = true
            phase = BsPhase.BATTLE
            activeBoardTab = BsBoardTab.ENEMY
            boardVersion++
        } else {
            onLocalBtReady?.invoke()
            if (peerReady) {
                beginBluetoothBattle()
            } else {
                boardVersion++
            }
        }
        return true
    }

    fun onPeerReadyReceived() {
        if (mode != BattleshipMode.BLUETOOTH) return
        peerReady = true
        if (myReady && phase == BsPhase.SETUP) {
            beginBluetoothBattle()
        } else {
            boardVersion++
        }
    }

    private fun beginBluetoothBattle() {
        phase = BsPhase.BATTLE
        isMyTurn = (btIsHost == hostStartsFirst)
        activeBoardTab = if (isMyTurn) BsBoardTab.ENEMY else BsBoardTab.MINE
        boardVersion++
    }

    fun fireAtEnemy(row: Int, col: Int): Boolean {
        if (phase != BsPhase.BATTLE || !isMyTurn || isBotShooting || awaitingBtShotResult) return false
        if (row !in 0 until BS_SIZE || col !in 0 until BS_SIZE) return false
        if (enemyBoardMarks[row][col] != BsCellMark.UNKNOWN) return false

        val pos = BsPos(row, col)
        if (mode == BattleshipMode.VS_BOT) {
            val existingHits = collectHits(enemyBoardMarks)
            val (outcome, hitShip) = BattleshipRules.evaluateShot(enemyShips, existingHits, pos)
            val halo = applyOutcomeToMarks(
                marks = enemyBoardMarks,
                pos = pos,
                outcome = outcome,
                sunkCells = hitShip?.cells().orEmpty(),
                isEnemyBoard = true
            )
            lastMyShot = pos
            activeShotAnim = BsShotAnimation(
                id = ++shotAnimCounter,
                pos = pos,
                isHit = outcome != BsShotOutcome.MISS,
                isSunk = outcome == BsShotOutcome.SUNK || outcome == BsShotOutcome.WIN,
                onEnemyBoard = true,
                haloCells = halo
            )
            when (outcome) {
                BsShotOutcome.MISS -> isMyTurn = false
                BsShotOutcome.HIT -> isMyTurn = true
                BsShotOutcome.SUNK -> {
                    hitShip?.let { enemySunkLengths = enemySunkLengths + it.length }
                    isMyTurn = true
                }
                BsShotOutcome.WIN -> {
                    hitShip?.let { enemySunkLengths = enemySunkLengths + it.length }
                    finishMatch(iWon = true, reason = "Весь флот противника потоплен!")
                }
            }
            boardVersion++
            return true
        } else {
            if (!btConnected) return false
            awaitingBtShotResult = true
            pendingBtShot = pos
            lastMyShot = pos
            onLocalBtShot?.invoke(row, col)
            boardVersion++
            return true
        }
    }

    fun onRemoteShotResultReceived(
        row: Int,
        col: Int,
        outcome: BsShotOutcome,
        sunkCells: List<BsPos>
    ) {
        if (mode != BattleshipMode.BLUETOOTH) return
        awaitingBtShotResult = false
        pendingBtShot = null
        val pos = BsPos(row, col)
        val halo = applyOutcomeToMarks(
            marks = enemyBoardMarks,
            pos = pos,
            outcome = outcome,
            sunkCells = sunkCells,
            isEnemyBoard = true
        )
        lastMyShot = pos
        activeShotAnim = BsShotAnimation(
            id = ++shotAnimCounter,
            pos = pos,
            isHit = outcome != BsShotOutcome.MISS,
            isSunk = outcome == BsShotOutcome.SUNK || outcome == BsShotOutcome.WIN,
            onEnemyBoard = true,
            haloCells = halo
        )
        when (outcome) {
            BsShotOutcome.MISS -> isMyTurn = false
            BsShotOutcome.HIT -> isMyTurn = true
            BsShotOutcome.SUNK -> {
                if (sunkCells.isNotEmpty()) enemySunkLengths = enemySunkLengths + sunkCells.size
                isMyTurn = true
            }
            BsShotOutcome.WIN -> {
                if (sunkCells.isNotEmpty()) enemySunkLengths = enemySunkLengths + sunkCells.size
                onSendBtRevealFleet?.invoke(BattleshipRules.encodeFleet(myShips))
                finishMatch(iWon = true, reason = "Весь флот соперника потоплен!")
            }
        }
        boardVersion++
    }

    fun onRemoteShotReceived(row: Int, col: Int) {
        if (mode != BattleshipMode.BLUETOOTH) return
        if (phase != BsPhase.BATTLE && phase != BsPhase.FINISHED) return
        val pos = BsPos(row, col)

        // Идемпотентная обработка, если выстрел пришёл повторно после переподключения Bluetooth
        val existingMark = myBoardMarks[row][col]
        if (existingMark != BsCellMark.UNKNOWN) {
            val hitShip = myShips.firstOrNull { pos in it.cells() }
            val outcome = when (existingMark) {
                BsCellMark.MISS -> BsShotOutcome.MISS
                BsCellMark.HIT -> BsShotOutcome.HIT
                BsCellMark.SUNK -> if (phase == BsPhase.FINISHED && winnerIsMe == false) BsShotOutcome.WIN else BsShotOutcome.SUNK
                BsCellMark.UNKNOWN -> BsShotOutcome.MISS
            }
            val sunkCells = if (outcome == BsShotOutcome.SUNK || outcome == BsShotOutcome.WIN) {
                hitShip?.cells().orEmpty()
            } else emptyList()
            onSendBtShotResult?.invoke(row, col, outcome, sunkCells)
            return
        }

        val existingHits = collectHits(myBoardMarks)
        val (outcome, hitShip) = BattleshipRules.evaluateShot(myShips, existingHits, pos)
        val sunkCells = if (outcome == BsShotOutcome.SUNK || outcome == BsShotOutcome.WIN) {
            hitShip?.cells().orEmpty()
        } else emptyList()

        val halo = applyOutcomeToMarks(
            marks = myBoardMarks,
            pos = pos,
            outcome = outcome,
            sunkCells = sunkCells,
            isEnemyBoard = false
        )
        lastEnemyShot = pos
        activeShotAnim = BsShotAnimation(
            id = ++shotAnimCounter,
            pos = pos,
            isHit = outcome != BsShotOutcome.MISS,
            isSunk = outcome == BsShotOutcome.SUNK || outcome == BsShotOutcome.WIN,
            onEnemyBoard = false,
            haloCells = halo
        )
        lastOpponentEventText = when (outcome) {
            BsShotOutcome.MISS -> "Соперник: мимо (${formatCoord(pos)})"
            BsShotOutcome.HIT -> "Соперник: ранил! (${formatCoord(pos)})"
            BsShotOutcome.SUNK, BsShotOutcome.WIN -> "Соперник: потопил! (${formatCoord(pos)})"
        }
        lastOpponentEventIsHit = outcome != BsShotOutcome.MISS
        if (outcome != BsShotOutcome.MISS && activeBoardTab != BsBoardTab.MINE) {
            unseenEnemyHitsOnMe++
        }

        onSendBtShotResult?.invoke(row, col, outcome, sunkCells)

        when (outcome) {
            BsShotOutcome.MISS -> {
                isMyTurn = true
            }
            BsShotOutcome.HIT -> isMyTurn = false
            BsShotOutcome.SUNK -> {
                hitShip?.let { mySunkLengths = mySunkLengths + it.length }
                isMyTurn = false
            }
            BsShotOutcome.WIN -> {
                hitShip?.let { mySunkLengths = mySunkLengths + it.length }
                onSendBtRevealFleet?.invoke(BattleshipRules.encodeFleet(myShips))
                finishMatch(iWon = false, reason = "Соперник потопил все ваши корабли")
            }
        }
        boardVersion++
    }

    fun onRemoteRevealFleetReceived(payload: String) {
        val decoded = BattleshipRules.decodeFleet(payload)
        if (decoded.isNotEmpty()) {
            enemyShips = decoded
            boardVersion++
        }
    }

    suspend fun performBotTurnIfNeeded() {
        if (mode != BattleshipMode.VS_BOT || phase != BsPhase.BATTLE || isMyTurn || isBotShooting) return
        isBotShooting = true
        try {
            delay(360L)
            while (mode == BattleshipMode.VS_BOT && phase == BsPhase.BATTLE && !isMyTurn) {
                val target = BattleshipBotAi.chooseShot(
                    marks = myBoardMarks,
                    remainingShipLengths = remainingLengths(mySunkLengths),
                    difficulty = difficulty
                )
                val existingHits = collectHits(myBoardMarks)
                val (outcome, hitShip) = BattleshipRules.evaluateShot(myShips, existingHits, target)
                val halo = applyOutcomeToMarks(
                    marks = myBoardMarks,
                    pos = target,
                    outcome = outcome,
                    sunkCells = hitShip?.cells().orEmpty(),
                    isEnemyBoard = false
                )
                lastEnemyShot = target
                activeShotAnim = BsShotAnimation(
                    id = ++shotAnimCounter,
                    pos = target,
                    isHit = outcome != BsShotOutcome.MISS,
                    isSunk = outcome == BsShotOutcome.SUNK || outcome == BsShotOutcome.WIN,
                    onEnemyBoard = false,
                    haloCells = halo
                )
                lastOpponentEventText = when (outcome) {
                    BsShotOutcome.MISS -> "Бот: мимо (${formatCoord(target)})"
                    BsShotOutcome.HIT -> "Бот: ранил! (${formatCoord(target)})"
                    BsShotOutcome.SUNK, BsShotOutcome.WIN -> "Бот: потопил! (${formatCoord(target)})"
                }
                lastOpponentEventIsHit = outcome != BsShotOutcome.MISS
                if (outcome != BsShotOutcome.MISS && activeBoardTab != BsBoardTab.MINE) {
                    unseenEnemyHitsOnMe++
                }
                boardVersion++

                when (outcome) {
                    BsShotOutcome.MISS -> {
                        isMyTurn = true
                        boardVersion++
                        break
                    }
                    BsShotOutcome.HIT -> {
                        delay(540L)
                    }
                    BsShotOutcome.SUNK -> {
                        hitShip?.let { mySunkLengths = mySunkLengths + it.length }
                        delay(660L)
                    }
                    BsShotOutcome.WIN -> {
                        hitShip?.let { mySunkLengths = mySunkLengths + it.length }
                        finishMatch(iWon = false, reason = "Бот потопил весь ваш флот")
                        boardVersion++
                        break
                    }
                }
            }
        } finally {
            isBotShooting = false
        }
    }

    fun resign(iResigned: Boolean, reason: String) {
        if (phase == BsPhase.FINISHED) return
        onSendBtRevealFleet?.invoke(BattleshipRules.encodeFleet(myShips))
        finishMatch(iWon = !iResigned, reason = reason)
        boardVersion++
    }

    fun exportBtSyncMeta(): String {
        val turnFromHost = when {
            phase != BsPhase.BATTLE -> 1
            btIsHost -> if (isMyTurn) 1 else 0
            else -> if (isMyTurn) 0 else 1
        }
        val winnerCode = when (winnerIsMe) {
            true -> if (btIsHost) "H" else "G"
            false -> if (btIsHost) "G" else "H"
            null -> "-"
        }
        return "${phase.name};$turnFromHost;${if (myReady) 1 else 0};$winnerCode"
    }

    fun reconcileBtReconnect(hostFirst: Boolean, isHost: Boolean, peerMeta: String?) {
        btIsHost = isHost
        hostStartsFirst = hostFirst
        if (phase == BsPhase.SETUP && myReady) {
            onLocalBtReady?.invoke()
        } else if (phase == BsPhase.BATTLE && awaitingBtShotResult && pendingBtShot != null) {
            val s = pendingBtShot!!
            onLocalBtShot?.invoke(s.row, s.col)
        }
        if (!peerMeta.isNullOrBlank()) {
            val parts = peerMeta.split(';')
            val peerPhase = BsPhase.entries.firstOrNull { it.name == parts.getOrNull(0) }
            val peerReadyFlag = parts.getOrNull(2) == "1"
            if (peerReadyFlag) peerReady = true
            if (phase == BsPhase.SETUP && peerPhase == BsPhase.BATTLE && myReady) {
                beginBluetoothBattle()
            }
        }
        boardVersion++
    }

    private fun finishMatch(iWon: Boolean, reason: String) {
        phase = BsPhase.FINISHED
        winnerIsMe = iWon
        endReason = reason
        isMyTurn = false
        isBotShooting = false
        awaitingBtShotResult = false
        pendingBtShot = null
        if (mode == BattleshipMode.VS_BOT) {
            if (iWon) {
                botPlayerWins++
                prefs.edit().putInt("bs_player_wins", botPlayerWins).apply()
            } else {
                botAiWins++
                prefs.edit().putInt("bs_bot_wins", botAiWins).apply()
            }
        }
    }

    fun remainingLengths(sunkList: List<Int>): List<Int> {
        val remaining = BS_FLEET_SPEC.toMutableList()
        for (len in sunkList) {
            remaining.remove(len)
        }
        return remaining
    }

    private fun collectHits(marks: Array<Array<BsCellMark>>): Set<BsPos> {
        val set = HashSet<BsPos>(24)
        for (r in 0 until BS_SIZE) {
            for (c in 0 until BS_SIZE) {
                if (marks[r][c] == BsCellMark.HIT || marks[r][c] == BsCellMark.SUNK) {
                    set.add(BsPos(r, c))
                }
            }
        }
        return set
    }

    private fun applyOutcomeToMarks(
        marks: Array<Array<BsCellMark>>,
        pos: BsPos,
        outcome: BsShotOutcome,
        sunkCells: List<BsPos>,
        isEnemyBoard: Boolean
    ): List<BsPos> {
        val next = BattleshipRules.copyMarks(marks)
        val newHalo = mutableListOf<BsPos>()
        when (outcome) {
            BsShotOutcome.MISS -> next[pos.row][pos.col] = BsCellMark.MISS
            BsShotOutcome.HIT -> next[pos.row][pos.col] = BsCellMark.HIT
            BsShotOutcome.SUNK, BsShotOutcome.WIN -> {
                val shipCells = sunkCells.ifEmpty { listOf(pos) }
                for (cell in shipCells) {
                    next[cell.row][cell.col] = BsCellMark.SUNK
                }
                for (halo in BattleshipRules.surroundingHalo(shipCells)) {
                    if (next[halo.row][halo.col] == BsCellMark.UNKNOWN) {
                        next[halo.row][halo.col] = BsCellMark.MISS
                        newHalo.add(halo)
                    }
                }
            }
        }
        if (isEnemyBoard) enemyBoardMarks = next else myBoardMarks = next
        return newHalo
    }
}

@Composable
fun BattleshipScreen(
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
    val engine = remember { BattleshipSession.getOrCreate(context) }
    val keyboardControl = AppPlatform.current.handlesGameKeys
    val btManager = remember { BluetoothDuelManager(context.applicationContext, BtGameType.BATTLESHIP) }

    var showResignDialog by remember { mutableStateOf(false) }
    var localRematchRequested by remember { mutableStateOf(false) }
    var peerRematchRequested by remember { mutableStateOf(false) }
    var peekBoardsAfterFinish by remember { mutableStateOf(false) }
    var rootOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var setupGridRectInRoot by remember { mutableStateOf<Rect?>(null) }
    var activeDrag by remember { mutableStateOf<BsActiveDrag?>(null) }

    fun computeBoardPreview(
        pointerInRoot: Offset,
        length: Int,
        horizontal: Boolean,
        grabIdx: Int,
        ignoreShipId: Int
    ): BsDragPreview? {
        val rect = setupGridRectInRoot ?: return null
        val margin = rect.width / 11f
        val cellPx = (rect.width - margin) / BS_SIZE.toFloat()
        if (cellPx <= 0f) return null
        val boardLeft = rect.left + margin
        val boardTop = rect.top + margin
        val boardSize = cellPx * BS_SIZE
        if (pointerInRoot.x !in (boardLeft - cellPx * 0.45f)..(boardLeft + boardSize + cellPx * 0.45f) ||
            pointerInRoot.y !in (boardTop - cellPx * 0.45f)..(boardTop + boardSize + cellPx * 0.45f)
        ) {
            return null
        }
        val rawCol = ((pointerInRoot.x - boardLeft) / cellPx).toInt()
        val rawRow = ((pointerInRoot.y - boardTop) / cellPx).toInt()
        val anchorRow = (if (horizontal) rawRow else rawRow - grabIdx)
            .coerceIn(0, if (horizontal) BS_SIZE - 1 else BS_SIZE - length)
        val anchorCol = (if (horizontal) rawCol - grabIdx else rawCol)
            .coerceIn(0, if (horizontal) BS_SIZE - length else BS_SIZE - 1)
        val valid = BattleshipRules.canPlaceShip(
            ships = engine.myShips,
            row = anchorRow,
            col = anchorCol,
            length = length,
            horizontal = horizontal,
            ignoreShipId = ignoreShipId
        )
        return BsDragPreview(anchorRow, anchorCol, length, horizontal, valid)
    }

    val palette = remember(gameTheme, appTheme, amoledBlack, gameSecondaryTheme) {
        gameTheme.battleshipPalette(appTheme, amoledBlack, gameSecondaryTheme)
    }

    DisposableEffect(btManager) {
        btManager.onHostStateRequested = { engine.exportBtSyncMeta() }
        btManager.onConnectedFresh = { hostFirst ->
            engine.btIsHost = (btManager.role == BtRole.HOST)
            engine.hostStartsFirst = hostFirst
            engine.btConnected = true
            localRematchRequested = false
            peerRematchRequested = false
            peekBoardsAfterFinish = false
            engine.restartToSetup()
        }
        btManager.onConnectedReconnect = { hostFirst, payload ->
            engine.btConnected = true
            engine.reconcileBtReconnect(
                hostFirst = hostFirst,
                isHost = (btManager.role == BtRole.HOST),
                peerMeta = payload
            )
        }
        btManager.onPacketReceived = { packet ->
            when (packet) {
                BtPacket.BsReady -> engine.onPeerReadyReceived()
                is BtPacket.BsShot -> engine.onRemoteShotReceived(packet.row, packet.col)
                is BtPacket.BsShotResult -> {
                    val outcome = runCatching { BsShotOutcome.valueOf(packet.outcome) }
                        .getOrDefault(BsShotOutcome.MISS)
                    engine.onRemoteShotResultReceived(
                        row = packet.row,
                        col = packet.col,
                        outcome = outcome,
                        sunkCells = packet.sunkCells.map { BsPos(it.first, it.second) }
                    )
                }
                is BtPacket.BsRevealFleet -> engine.onRemoteRevealFleetReceived(packet.shipsPayload)
                BtPacket.Resign -> {
                    engine.resign(iResigned = false, reason = "Соперник сдался")
                }
                BtPacket.RematchRequest -> {
                    peerRematchRequested = true
                    if (localRematchRequested && btManager.role == BtRole.HOST) {
                        val newHostFirst = !btManager.hostPlaysWhite
                        btManager.hostPlaysWhite = newHostFirst
                        btManager.sendPacket(BtPacket.RematchAccept(newHostFirst))
                        engine.btIsHost = true
                        engine.hostStartsFirst = newHostFirst
                        localRematchRequested = false
                        peerRematchRequested = false
                        peekBoardsAfterFinish = false
                        engine.restartToSetup()
                    }
                }
                is BtPacket.RematchAccept -> {
                    btManager.hostPlaysWhite = packet.newHostPlaysWhite
                    engine.btIsHost = (btManager.role == BtRole.HOST)
                    engine.hostStartsFirst = packet.newHostPlaysWhite
                    localRematchRequested = false
                    peerRematchRequested = false
                    peekBoardsAfterFinish = false
                    engine.restartToSetup()
                }
                else -> Unit
            }
        }
        engine.onLocalBtReady = { btManager.sendPacket(BtPacket.BsReady) }
        engine.onLocalBtShot = { r, c -> btManager.sendPacket(BtPacket.BsShot(r, c)) }
        engine.onSendBtShotResult = { r, c, outcome, sunkCells ->
            btManager.sendPacket(
                BtPacket.BsShotResult(
                    row = r,
                    col = c,
                    outcome = outcome.name,
                    sunkCells = sunkCells.map { it.row to it.col }
                )
            )
        }
        engine.onSendBtRevealFleet = { payload ->
            btManager.sendPacket(BtPacket.BsRevealFleet(payload))
        }
        onDispose {
            engine.onLocalBtReady = null
            engine.onLocalBtShot = null
            engine.onSendBtShotResult = null
            engine.onSendBtRevealFleet = null
            btManager.dispose()
        }
    }

    LaunchedEffect(btManager.connectionState) {
        engine.btConnected = (btManager.connectionState == BtConnectionState.CONNECTED)
    }

    LaunchedEffect(engine.phase, engine.isMyTurn, engine.mode, engine.gameNonce) {
        engine.performBotTurnIfNeeded()
    }

    LaunchedEffect(engine.invalidFlashPos) {
        if (engine.invalidFlashPos == null) return@LaunchedEffect
        delay(360L)
        engine.clearInvalidFlash()
    }

    LaunchedEffect(engine.phase, engine.myReady, engine.gameNonce) {
        activeDrag = null
    }

    val currentAnimId = engine.activeShotAnim?.id
    val shotAnimProgress = remember(currentAnimId) { Animatable(0f) }
    LaunchedEffect(currentAnimId) {
        val anim = engine.activeShotAnim ?: return@LaunchedEffect
        shotAnimProgress.animateTo(1f, animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing))
        engine.clearShotAnimation(anim.id)
    }

    val currentRotateAnimId = engine.activeRotateAnim?.id
    val rotateAnimProgress = remember(currentRotateAnimId) { Animatable(0f) }
    LaunchedEffect(currentRotateAnimId) {
        val anim = engine.activeRotateAnim ?: return@LaunchedEffect
        rotateAnimProgress.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium)
        )
        engine.clearRotateAnimation(anim.id)
    }

    val currentShakeAnimId = engine.activeShakeAnim?.id
    val shakeAnimProgress = remember(currentShakeAnimId) { Animatable(0f) }
    LaunchedEffect(currentShakeAnimId) {
        val anim = engine.activeShakeAnim ?: return@LaunchedEffect
        shakeAnimProgress.animateTo(1f, animationSpec = tween(durationMillis = 280, easing = LinearEasing))
        engine.clearShakeAnimation(anim.id)
    }

    val battleSwipeScope = rememberCoroutineScope()
    val boardSwipeOffsetPx = remember { Animatable(0f) }
    var boardSwipeWidthPx by remember { mutableFloatStateOf(900f) }
    var boardSwipeLastDelta by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(engine.phase, engine.gameNonce) {
        boardSwipeOffsetPx.snapTo(0f)
    }
    fun animateSwitchBoardTab(targetTab: BsBoardTab) {
        if (targetTab == engine.activeBoardTab) return
        val dir = if (targetTab == BsBoardTab.MINE) -1f else 1f
        battleSwipeScope.launch {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            boardSwipeOffsetPx.animateTo(
                dir * boardSwipeWidthPx * 0.92f,
                tween(durationMillis = 160, easing = FastOutSlowInEasing)
            )
            engine.selectBoardTab(targetTab)
            boardSwipeOffsetPx.snapTo(-dir * boardSwipeWidthPx * 0.68f)
            boardSwipeOffsetPx.animateTo(
                0f,
                spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { rootOriginInRoot = it.positionInRoot() }
    ) {
    Surface(
        modifier = Modifier
            .fillMaxSize()
            // R поворачивает выбранный корабль или ориентацию следующего; остальные клавиши проходят дальше
            .gameShortcuts(enabled = keyboardControl && engine.phase == BsPhase.SETUP && !engine.myReady) { event ->
                if (event.pressed(Key.R)) {
                    if (engine.toggleOrRotatePlacement()) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    true
                } else {
                    false
                }
            },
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
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        if (engine.mode == BattleshipMode.BLUETOOTH) {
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
                        text = "Морской бой",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    if (currentTrack != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.MusicNote, null, modifier = Modifier.size(12.dp), tint = palette.accent)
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
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Следующий трек", tint = palette.textMuted)
                    }
                }
                if (engine.mode == BattleshipMode.BLUETOOTH) {
                    if (btManager.hasActiveMatch && btManager.connectionState == BtConnectionState.CONNECTED && engine.phase != BsPhase.FINISHED) {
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
                                peekBoardsAfterFinish = false
                                engine.restartToSetup()
                            },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(Icons.Rounded.BluetoothDisabled, contentDescription = "Отключиться", tint = palette.textPrimary)
                        }
                    }
                }
                GameMenuIconButton(
                    currentTheme = gameTheme,
                    currentSecondaryTheme = gameSecondaryTheme,
                    amoledBlack = amoledBlack,
                    onSelectTheme = onSelectGameTheme,
                    onSelectSecondaryTheme = onSelectGameSecondaryTheme,
                    tint = palette.accent,
                    onRestart = {
                        peekBoardsAfterFinish = false
                        engine.restartToSetup()
                    },
                    restartLabel = "Новая игра",
                    restartEnabled = engine.mode != BattleshipMode.BLUETOOTH
                )
            }

            Spacer(Modifier.height(6.dp))

            // Переключатель режима: Бот / Bluetooth
            Row(
                modifier = Modifier
                    .adaptiveContentWidth().fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.cardBg)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                BattleshipMode.entries.forEach { m ->
                    val selected = m == engine.mode
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) palette.accent else Color.Transparent)
                            .clickable {
                                val prev = engine.mode
                                engine.selectMode(m)
                                peekBoardsAfterFinish = false
                                if (prev == BattleshipMode.BLUETOOTH && m != BattleshipMode.BLUETOOTH) {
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
                            imageVector = if (m == BattleshipMode.VS_BOT) Icons.Rounded.SmartToy else Icons.Rounded.Bluetooth,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (selected) palette.onAccent else palette.textMuted
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = m.title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) palette.onAccent else palette.textMuted
                        )
                    }
                }
            }

            if (engine.mode == BattleshipMode.VS_BOT) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .adaptiveContentWidth().fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.cardBg)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BattleshipDifficulty.entries.forEach { diff ->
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
                                .clickable {
                                    peekBoardsAfterFinish = false
                                    engine.selectDifficulty(diff)
                                }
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

            if (engine.mode == BattleshipMode.BLUETOOTH && !btManager.hasActiveMatch) {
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
            } else if (engine.phase == BsPhase.SETUP) {
                Spacer(Modifier.height(8.dp))

                // Заголовок фазы расстановки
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
                        Icon(Icons.Rounded.DirectionsBoat, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        val setupLabel = when {
                            engine.myReady -> "Готово! Ждём соперника..."
                            engine.peerReady -> "Соперник готов! Расставьте флот"
                            else -> "Расставьте флот (${engine.myShips.size}/10)"
                        }
                        Text(
                            text = setupLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = palette.accent
                        )
                    }
                    if (!engine.myReady) {
                        val hint = when {
                            engine.selectedShipId != null -> "Тяните или нажмите «Повернуть»"
                            engine.myShips.size < BS_FLEET_SPEC.size -> "Перетащите корабль на поле"
                            else -> null
                        }
                        if (hint != null) {
                            Text(
                                text = hint,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Поле расстановки 10×10
                BoxWithConstraints(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    // Доска ограничена меньшей стороной и не растёт больше 640 dp на больших планшетах

                    val boardSide = AdaptiveLayoutMath.squareBoardSideDp(maxWidth.value, maxHeight.value, maxSideDp = 640f).dp
                    val frameCorner = if (palette.isClassicPaper) 10.dp else 14.dp
                    Box(
                        modifier = Modifier
                            .size(boardSide)
                            .clip(RoundedCornerShape(frameCorner))
                            .background(palette.frameBg)
                            .border(2.dp, palette.frameBorder, RoundedCornerShape(frameCorner))
                            .padding(6.dp)
                    ) {
                        BattleshipGridCanvas(
                            ships = engine.myShips,
                            marks = engine.myBoardMarks,
                            showShips = true,
                            isEnemyBoard = false,
                            selectedShipId = engine.selectedShipId,
                            lastShot = null,
                            invalidFlashPos = engine.invalidFlashPos,
                            activeAnim = null,
                            animProgress = 1f,
                            palette = palette,
                            boardVersion = engine.boardVersion,
                            activeRotateAnim = engine.activeRotateAnim,
                            rotateAnimProgress = rotateAnimProgress.value,
                            activeShakeAnim = engine.activeShakeAnim,
                            shakeAnimProgress = shakeAnimProgress.value,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("bs-grid")
                                .onGloballyPositioned { setupGridRectInRoot = it.boundsInRoot() },
                            enableShipDrag = !engine.myReady,
                            onCellRightClick = if (keyboardControl) {
                                { row, col ->
                                    if (engine.rotateShipAt(row, col)) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            } else {
                                null
                            },
                            hiddenShipId = activeDrag?.shipId,
                            dragPreview = activeDrag?.preview,
                            onBoardDragStart = { ship, grabIdx, localOffset ->
                                engine.focusShip(ship.id)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val pointerRoot = (setupGridRectInRoot?.topLeft ?: Offset.Zero) + localOffset
                                activeDrag = BsActiveDrag(
                                    shipId = ship.id,
                                    length = ship.length,
                                    horizontal = ship.horizontal,
                                    grabCellIndex = grabIdx,
                                    pointerInRoot = pointerRoot,
                                    preview = computeBoardPreview(
                                        pointerInRoot = pointerRoot,
                                        length = ship.length,
                                        horizontal = ship.horizontal,
                                        grabIdx = grabIdx,
                                        ignoreShipId = ship.id
                                    )
                                )
                            },
                            onBoardDragMove = { localOffset ->
                                val cur = activeDrag ?: return@BattleshipGridCanvas
                                if (cur.shipId == null) return@BattleshipGridCanvas
                                val pointerRoot = (setupGridRectInRoot?.topLeft ?: Offset.Zero) + localOffset
                                activeDrag = cur.copy(
                                    pointerInRoot = pointerRoot,
                                    preview = computeBoardPreview(
                                        pointerInRoot = pointerRoot,
                                        length = cur.length,
                                        horizontal = cur.horizontal,
                                        grabIdx = cur.grabCellIndex,
                                        ignoreShipId = cur.shipId
                                    )
                                )
                            },
                            onBoardDragEnd = {
                                val cur = activeDrag
                                if (cur != null && cur.shipId != null) {
                                    val prev = cur.preview
                                    val draggedDownToDock = setupGridRectInRoot?.let {
                                        cur.pointerInRoot.y > it.bottom + 8f
                                    } == true
                                    if (prev != null) {
                                        if (engine.moveShipTo(cur.shipId, prev.row, prev.col, cur.horizontal)) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        } else {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                    } else if (draggedDownToDock) {
                                        if (engine.removeShipById(cur.shipId)) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                }
                                activeDrag = null
                            },
                            onBoardDragCancel = { activeDrag = null },
                            onCellTap = { r, c ->
                                if (engine.onSetupCellTap(r, c)) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                } else if (engine.invalidFlashPos != null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            }
                        )

                        if (engine.mode == BattleshipMode.BLUETOOTH && btManager.connectionState != BtConnectionState.CONNECTED) {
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
                                    engine.restartToSetup()
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Док кораблей для расстановки (4, 3, 2, 1) — тап или перетаскивание на поле
                val latestActiveDrag by rememberUpdatedState(activeDrag)
                val latestPlacementHoriz by rememberUpdatedState(engine.placementHorizontal)
                val latestComputePreview by rememberUpdatedState(::computeBoardPreview)
                Row(
                    modifier = Modifier
                        .adaptiveContentWidth().fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.cardBg)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (len in listOf(4, 3, 2, 1)) {
                        val rem = engine.remainingToPlaceForLength(len)
                        val isSel = engine.selectedDockLength == len && engine.selectedShipId == null
                        val dockEnabled = !engine.myReady && rem > 0
                        var itemOriginInRoot by remember(len) { mutableStateOf(Offset.Zero) }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .onGloballyPositioned { itemOriginInRoot = it.positionInRoot() }
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        isSel -> palette.accent.copy(alpha = 0.22f)
                                        rem > 0 -> palette.frameBg.copy(alpha = 0.14f)
                                        else -> Color.Transparent
                                    }
                                )
                                .border(
                                    width = if (isSel) 1.5.dp else 1.dp,
                                    color = if (isSel) palette.accent else palette.gridLine.copy(alpha = if (rem > 0) 0.45f else 0.2f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .pointerInput(len, dockEnabled) {
                                    if (!dockEnabled) return@pointerInput
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val startPos = down.position
                                        var dragged = false
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id }
                                                ?: event.changes.firstOrNull()
                                            if (change == null || !change.pressed) {
                                                if (dragged) {
                                                    val cur = latestActiveDrag
                                                    val prev = cur?.preview
                                                    if (cur != null && prev != null) {
                                                        if (engine.placeNewShipFromDock(cur.length, prev.row, prev.col, cur.horizontal)) {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        } else {
                                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        }
                                                    } else {
                                                        engine.selectDockShip(len)
                                                    }
                                                    activeDrag = null
                                                } else {
                                                    engine.selectDockShip(len)
                                                }
                                                break
                                            }
                                            if (!dragged && (change.position - startPos).getDistance() > viewConfiguration.touchSlop) {
                                                dragged = true
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                val ptrRoot = itemOriginInRoot + change.position
                                                val horiz = latestPlacementHoriz
                                                val grabIdx = (len - 1) / 2
                                                activeDrag = BsActiveDrag(
                                                    shipId = null,
                                                    length = len,
                                                    horizontal = horiz,
                                                    grabCellIndex = grabIdx,
                                                    pointerInRoot = ptrRoot,
                                                    preview = latestComputePreview(ptrRoot, len, horiz, grabIdx, -1)
                                                )
                                            } else if (dragged) {
                                                change.consume()
                                                val ptrRoot = itemOriginInRoot + change.position
                                                val cur = latestActiveDrag
                                                val horiz = cur?.horizontal ?: latestPlacementHoriz
                                                val grabIdx = cur?.grabCellIndex ?: ((len - 1) / 2)
                                                activeDrag = BsActiveDrag(
                                                    shipId = null,
                                                    length = len,
                                                    horizontal = horiz,
                                                    grabCellIndex = grabIdx,
                                                    pointerInRoot = ptrRoot,
                                                    preview = latestComputePreview(ptrRoot, len, horiz, grabIdx, -1)
                                                )
                                            }
                                        }
                                    }
                                }
                                .padding(vertical = 7.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                BattleshipMiniShipIcon(
                                    length = len,
                                    horizontal = true,
                                    fillColor = palette.myShipFill,
                                    strokeColor = palette.myShipStroke,
                                    accentColor = palette.accent,
                                    isSelected = isSel,
                                    isNeon = palette.isNeon,
                                    isClassicPaper = palette.isClassicPaper,
                                    alpha = if (rem > 0) 1f else 0.30f,
                                    cellSize = 13.dp
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = if (rem > 0) "×$rem" else "✓",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (rem > 0) palette.textPrimary else palette.accent
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Кнопки управления расстановкой + старт боя
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = { engine.randomizeMyFleet() },
                        enabled = !engine.myReady,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Авто", fontSize = 12.sp, maxLines = 1)
                    }
                    val hasFocusedShip = engine.selectedShipId != null
                    FilledTonalButton(
                        onClick = {
                            if (engine.toggleOrRotatePlacement()) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } else {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        },
                        enabled = !engine.myReady,
                        colors = if (hasFocusedShip) {
                            ButtonDefaults.filledTonalButtonColors(
                                containerColor = palette.accent.copy(alpha = 0.24f),
                                contentColor = palette.accent
                            )
                        } else {
                            ButtonDefaults.filledTonalButtonColors()
                        },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Rounded.Sync, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (hasFocusedShip) "Повернуть" else if (engine.placementHorizontal) "Гориз." else "Верт.",
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            if (engine.selectedShipId != null) engine.removeSelectedShip() else engine.clearMyFleet()
                        },
                        enabled = !engine.myReady && engine.myShips.isNotEmpty(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, null, modifier = Modifier.size(18.dp))
                    }
                    Button(
                        onClick = { engine.confirmReady() },
                        enabled = !engine.myReady && engine.myShips.size == BS_FLEET_SPEC.size,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = when {
                                engine.myReady -> "Ждём..."
                                engine.mode == BattleshipMode.BLUETOOTH -> "Готов!"
                                else -> "В бой!"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            } else {
                // Фаза BATTLE и FINISHED
                Spacer(Modifier.height(8.dp))

                BattleshipStatusBar(
                    isMyTurn = engine.isMyTurn,
                    phase = engine.phase,
                    isBotMode = engine.mode == BattleshipMode.VS_BOT,
                    btPeerName = btManager.peerName,
                    awaitingBtShotResult = engine.awaitingBtShotResult,
                    myRemainingShips = BS_FLEET_SPEC.size - engine.mySunkLengths.size,
                    enemyRemainingShips = BS_FLEET_SPEC.size - engine.enemySunkLengths.size,
                    botPlayerWins = engine.botPlayerWins,
                    botAiWins = engine.botAiWins,
                    lastOpponentEventText = engine.lastOpponentEventText,
                    lastOpponentEventIsHit = engine.lastOpponentEventIsHit,
                    palette = palette
                )

                Spacer(Modifier.height(6.dp))

                // Переключатель: Поле врага / Мой флот (тап или горизонтальный свайп поля)
                Row(
                    modifier = Modifier
                        .adaptiveContentWidth().fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.cardBg)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BsBoardTab.entries.forEach { tab ->
                        val sel = tab == engine.activeBoardTab
                        val badgeCount = if (tab == BsBoardTab.MINE) engine.unseenEnemyHitsOnMe else 0
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (sel) palette.accent.copy(alpha = 0.24f) else Color.Transparent)
                                .border(
                                    width = if (sel) 1.dp else 0.dp,
                                    color = if (sel) palette.accent else Color.Transparent,
                                    shape = RoundedCornerShape(9.dp)
                                )
                                .clickable { animateSwitchBoardTab(tab) }
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (tab == BsBoardTab.ENEMY) Icons.Rounded.MyLocation else Icons.Rounded.Shield,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = if (sel) palette.accent else palette.textMuted
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = tab.title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                color = if (sel) palette.accent else palette.textMuted
                            )
                            if (badgeCount > 0) {
                                Spacer(Modifier.width(5.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(palette.hitColor)
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "+$badgeCount",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Поле боя 10×10 (свайп влево/вправо переключает Поле врага ↔ Мой флот)
                val viewingEnemy = engine.activeBoardTab == BsBoardTab.ENEMY
                val latestActiveTab by rememberUpdatedState(engine.activeBoardTab)
                val swipeEnabled = !(engine.phase == BsPhase.FINISHED && !peekBoardsAfterFinish) &&
                    (engine.mode != BattleshipMode.BLUETOOTH || btManager.connectionState == BtConnectionState.CONNECTED)
                val settleBoardSwipe: () -> Unit = {
                    val cur = boardSwipeOffsetPx.value
                    val width = boardSwipeWidthPx.coerceAtLeast(1f)
                    val threshold = width * 0.18f
                    val curTab = latestActiveTab
                    val fastLeft = boardSwipeLastDelta < -16f && cur < -width * 0.05f
                    val fastRight = boardSwipeLastDelta > 16f && cur > width * 0.05f
                    battleSwipeScope.launch {
                        when {
                            curTab == BsBoardTab.ENEMY && (cur < -threshold || fastLeft) -> {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                boardSwipeOffsetPx.animateTo(-width * 0.92f, tween(160, easing = FastOutSlowInEasing))
                                engine.selectBoardTab(BsBoardTab.MINE)
                                boardSwipeOffsetPx.snapTo(width * 0.68f)
                                boardSwipeOffsetPx.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow))
                            }
                            curTab == BsBoardTab.MINE && (cur > threshold || fastRight) -> {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                boardSwipeOffsetPx.animateTo(width * 0.92f, tween(160, easing = FastOutSlowInEasing))
                                engine.selectBoardTab(BsBoardTab.ENEMY)
                                boardSwipeOffsetPx.snapTo(-width * 0.68f)
                                boardSwipeOffsetPx.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow))
                            }
                            else -> {
                                boardSwipeOffsetPx.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium))
                            }
                        }
                        boardSwipeLastDelta = 0f
                    }
                }
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onSizeChanged { boardSwipeWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                        .then(
                            if (swipeEnabled) {
                                Modifier.pointerInput(Unit) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { boardSwipeLastDelta = 0f },
                                        onDragCancel = settleBoardSwipe,
                                        onDragEnd = settleBoardSwipe
                                    ) { change, delta ->
                                        change.consume()
                                        boardSwipeLastDelta = delta
                                        val w = boardSwipeWidthPx.coerceAtLeast(1f)
                                        val curTab = latestActiveTab
                                        val minBound = if (curTab == BsBoardTab.ENEMY) -w else -w * 0.16f
                                        val maxBound = if (curTab == BsBoardTab.MINE) w else w * 0.16f
                                        val damped = if ((curTab == BsBoardTab.ENEMY && delta > 0f) ||
                                            (curTab == BsBoardTab.MINE && delta < 0f)
                                        ) delta * 0.24f else delta
                                        battleSwipeScope.launch {
                                            boardSwipeOffsetPx.snapTo((boardSwipeOffsetPx.value + damped).coerceIn(minBound, maxBound))
                                        }
                                    }
                                }
                            } else Modifier
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    // Доска ограничена меньшей стороной и не растёт больше 640 dp на больших планшетах

                    val boardSide = AdaptiveLayoutMath.squareBoardSideDp(maxWidth.value, maxHeight.value, maxSideDp = 640f).dp
                    val frameCorner = if (palette.isClassicPaper) 10.dp else 14.dp
                    Box(
                        modifier = Modifier
                            .size(boardSide)
                            .graphicsLayer {
                                val width = boardSwipeWidthPx.coerceAtLeast(1f)
                                val curOff = boardSwipeOffsetPx.value
                                val progress = (abs(curOff) / width).coerceIn(0f, 1f)
                                translationX = curOff
                                rotationZ = (curOff / width) * 4.2f
                                val s = 1f - progress * 0.08f
                                scaleX = s
                                scaleY = s
                                alpha = (1f - progress * 0.75f).coerceIn(0.18f, 1f)
                            }
                            .clip(RoundedCornerShape(frameCorner))
                            .background(palette.frameBg)
                            .border(2.dp, palette.frameBorder, RoundedCornerShape(frameCorner))
                            .padding(6.dp)
                    ) {
                        val anim = engine.activeShotAnim
                        val showEnemyShipsNow = viewingEnemy && engine.phase == BsPhase.FINISHED
                        BattleshipGridCanvas(
                            ships = if (viewingEnemy) engine.enemyShips else engine.myShips,
                            marks = if (viewingEnemy) engine.enemyBoardMarks else engine.myBoardMarks,
                            showShips = !viewingEnemy || showEnemyShipsNow,
                            isEnemyBoard = viewingEnemy,
                            selectedShipId = null,
                            lastShot = if (viewingEnemy) engine.lastMyShot else engine.lastEnemyShot,
                            invalidFlashPos = null,
                            activeAnim = if (anim != null && anim.onEnemyBoard == viewingEnemy) anim else null,
                            animProgress = shotAnimProgress.value,
                            palette = palette,
                            boardVersion = engine.boardVersion,
                            onCellTap = { r, c ->
                                if (viewingEnemy && engine.phase == BsPhase.BATTLE) {
                                    if (engine.fireAtEnemy(r, c)) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            }
                        )

                        if (engine.phase == BsPhase.FINISHED && !peekBoardsAfterFinish) {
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
                                    val title = if (engine.winnerIsMe == true) "ПОБЕДА!" else "ПОРАЖЕНИЕ"
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (engine.winnerIsMe == true) palette.accent else palette.hitColor
                                    )
                                    engine.endReason?.let { reason ->
                                        Spacer(Modifier.height(6.dp))
                                        Text(reason, style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                                    }
                                    Spacer(Modifier.height(14.dp))
                                    if (engine.mode == BattleshipMode.BLUETOOTH) {
                                        val connected = btManager.connectionState == BtConnectionState.CONNECTED
                                        if (connected) {
                                            val rematchLabel = when {
                                                localRematchRequested -> "Ждём соперника..."
                                                peerRematchRequested -> "Принять реванш (смена хода)"
                                                else -> "Предложить реванш"
                                            }
                                            Button(
                                                onClick = {
                                                    localRematchRequested = true
                                                    if (peerRematchRequested && btManager.role == BtRole.HOST) {
                                                        val newHostFirst = !btManager.hostPlaysWhite
                                                        btManager.hostPlaysWhite = newHostFirst
                                                        btManager.sendPacket(BtPacket.RematchAccept(newHostFirst))
                                                        engine.btIsHost = true
                                                        engine.hostStartsFirst = newHostFirst
                                                        localRematchRequested = false
                                                        peerRematchRequested = false
                                                        peekBoardsAfterFinish = false
                                                        engine.restartToSetup()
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
                                        OutlinedButton(onClick = { peekBoardsAfterFinish = true }) {
                                            Icon(Icons.Rounded.Visibility, null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Посмотреть поля")
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        TextButton(onClick = {
                                            btManager.disconnect(sendBye = true, resetMatch = true)
                                            localRematchRequested = false
                                            peerRematchRequested = false
                                            peekBoardsAfterFinish = false
                                            engine.restartToSetup()
                                        }) {
                                            Text("Выйти в лобби")
                                        }
                                    } else {
                                        Button(onClick = {
                                            peekBoardsAfterFinish = false
                                            engine.restartToSetup()
                                        }) {
                                            Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Играть снова")
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        OutlinedButton(onClick = { peekBoardsAfterFinish = true }) {
                                            Icon(Icons.Rounded.Visibility, null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Посмотреть поля")
                                        }
                                    }
                                }
                            }
                        }

                        if (engine.mode == BattleshipMode.BLUETOOTH && btManager.connectionState != BtConnectionState.CONNECTED) {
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
                                    peekBoardsAfterFinish = false
                                    engine.restartToSetup()
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                if (engine.phase == BsPhase.FINISHED && peekBoardsAfterFinish) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { peekBoardsAfterFinish = false },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Показать итог", maxLines = 1)
                        }
                    }
                } else {
                    BattleshipFleetSummaryBar(
                        isEnemyFleet = viewingEnemy,
                        sunkLengths = if (viewingEnemy) engine.enemySunkLengths else engine.mySunkLengths,
                        palette = palette
                    )
                }
            }
        }
    }

    // Плавающий силуэт корабля при вытаскивании из дока или возврате вниз в док
    val floatingDrag = activeDrag
    val returningToDock = floatingDrag != null &&
        floatingDrag.shipId != null &&
        floatingDrag.preview == null &&
        setupGridRectInRoot?.let { floatingDrag.pointerInRoot.y > it.bottom + 8f } == true
    if (floatingDrag != null &&
        floatingDrag.preview == null &&
        (floatingDrag.shipId == null || returningToDock)
    ) {
        val localX = (floatingDrag.pointerInRoot.x - rootOriginInRoot.x).roundToInt()
        val localY = (floatingDrag.pointerInRoot.y - rootOriginInRoot.y).roundToInt()
        val overlayBorder = if (returningToDock) palette.hitColor else palette.accent
        Box(
            modifier = Modifier
                .offset { IntOffset((localX - 44).coerceAtLeast(0), (localY - 56).coerceAtLeast(0)) }
                .clip(RoundedCornerShape(10.dp))
                .background(palette.cardBg.copy(alpha = 0.94f))
                .border(1.5.dp, overlayBorder, RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                BattleshipMiniShipIcon(
                    length = floatingDrag.length,
                    horizontal = floatingDrag.horizontal,
                    fillColor = if (returningToDock) palette.hitColor.copy(alpha = 0.65f) else palette.myShipFill,
                    strokeColor = overlayBorder,
                    accentColor = overlayBorder,
                    isSelected = true,
                    isNeon = palette.isNeon,
                    isClassicPaper = palette.isClassicPaper,
                    alpha = 0.95f,
                    cellSize = 20.dp
                )
                if (returningToDock) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "В док",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.hitColor
                    )
                }
            }
        }
    }
    }

    if (showResignDialog) {
        AlertDialog(
            onDismissRequest = { showResignDialog = false },
            title = { Text("Сдаться в партии?") },
            text = { Text("Соперник получит победу, а корабли будут открыты.") },
            confirmButton = {
                Button(onClick = {
                    showResignDialog = false
                    btManager.sendPacket(BtPacket.Resign)
                    engine.resign(iResigned = true, reason = "Вы сдались")
                }) { Text("Сдаться") }
            },
            dismissButton = {
                TextButton(onClick = { showResignDialog = false }) { Text("Отмена") }
            }
        )
    }
}

@Composable
private fun BattleshipStatusBar(
    isMyTurn: Boolean,
    phase: BsPhase,
    isBotMode: Boolean,
    btPeerName: String?,
    awaitingBtShotResult: Boolean,
    myRemainingShips: Int,
    enemyRemainingShips: Int,
    botPlayerWins: Int,
    botAiWins: Int,
    lastOpponentEventText: String?,
    lastOpponentEventIsHit: Boolean,
    palette: BattleshipThemePalette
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
        Column(horizontalAlignment = Alignment.Start) {
            Text("Мой", style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
            Text(
                text = "$myRemainingShips/10",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = palette.accent
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val statusLabel = when {
                phase == BsPhase.FINISHED -> "Партия завершена"
                awaitingBtShotResult -> "Выстрел отправлен..."
                isMyTurn -> "Ваш выстрел!"
                isBotMode -> "Ход бота..."
                else -> "Ход соперника..."
            }
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (isMyTurn && !awaitingBtShotResult) palette.accent else palette.hitColor
            )
            if (!lastOpponentEventText.isNullOrBlank()) {
                Text(
                    text = lastOpponentEventText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (lastOpponentEventIsHit) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (lastOpponentEventIsHit) palette.hitColor else palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (!isBotMode && !btPeerName.isNullOrBlank()) {
                Text(
                    text = "Bluetooth • $btPeerName",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (isBotMode && (botPlayerWins > 0 || botAiWins > 0)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.EmojiEvents, null, tint = Color(0xFFF5C518), modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "$botPlayerWins : $botAiWins",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted
                    )
                }
            }
        }

        Column(horizontalAlignment = Alignment.End) {
            Text("Враг", style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
            Text(
                text = "$enemyRemainingShips/10",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = palette.hitColor
            )
        }
    }
}

@Composable
private fun BattleshipFleetSummaryBar(
    isEnemyFleet: Boolean,
    sunkLengths: List<Int>,
    palette: BattleshipThemePalette
) {
    Row(
        modifier = Modifier
            .adaptiveContentWidth().fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.cardBg)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (isEnemyFleet) "Флот врага:" else "Ваш флот:",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textMuted
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            for (len in listOf(4, 3, 2, 1)) {
                val total = BS_FLEET_SPEC.count { it == len }
                val sunk = sunkLengths.count { it == len }
                val alive = (total - sunk).coerceAtLeast(0)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(1.5.dp)) {
                        repeat(len) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(RoundedCornerShape(1.5.dp))
                                    .background(
                                        if (alive > 0) {
                                            if (isEnemyFleet) palette.hitColor else palette.accent
                                        } else {
                                            palette.textMuted.copy(alpha = 0.25f)
                                        }
                                    )
                            )
                        }
                    }
                    if (total > 1) {
                        Text(
                            text = "×$alive",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (alive > 0) palette.textPrimary else palette.textMuted.copy(alpha = 0.45f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalComposeUiApi::class)
private fun BattleshipGridCanvas(
    ships: List<BsShip>,
    marks: Array<Array<BsCellMark>>,
    showShips: Boolean,
    isEnemyBoard: Boolean,
    selectedShipId: Int?,
    lastShot: BsPos?,
    invalidFlashPos: BsPos?,
    activeAnim: BsShotAnimation?,
    animProgress: Float,
    palette: BattleshipThemePalette,
    boardVersion: Int,
    onCellTap: (Int, Int) -> Unit,
    /** Правая кнопка над клеткой (Desktop): поворот корабля при расстановке. */
    onCellRightClick: ((Int, Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
    enableShipDrag: Boolean = false,
    hiddenShipId: Int? = null,
    dragPreview: BsDragPreview? = null,
    activeRotateAnim: BsShipRotateAnim? = null,
    rotateAnimProgress: Float = 1f,
    activeShakeAnim: BsShipShakeAnim? = null,
    shakeAnimProgress: Float = 1f,
    onBoardDragStart: ((BsShip, Int, Offset) -> Unit)? = null,
    onBoardDragMove: ((Offset) -> Unit)? = null,
    onBoardDragEnd: (() -> Unit)? = null,
    onBoardDragCancel: (() -> Unit)? = null
) {
    val latestOnCellTap by rememberUpdatedState(onCellTap)
    val latestOnCellRightClick by rememberUpdatedState(onCellRightClick)
    val latestShips by rememberUpdatedState(ships)
    val latestOnDragStart by rememberUpdatedState(onBoardDragStart)
    val latestOnDragMove by rememberUpdatedState(onBoardDragMove)
    val latestOnDragEnd by rememberUpdatedState(onBoardDragEnd)
    val latestOnDragCancel by rememberUpdatedState(onBoardDragCancel)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(6.dp))
            .background(palette.cellBg)
            .pointerInput(isEnemyBoard, enableShipDrag) {
                if (enableShipDrag) {
                    awaitEachGesture {
                        // первое событие жеста смотрим сами: правая кнопка над кораблём поворачивает его
                        val press = awaitPointerEvent()
                        val down = press.changes.firstOrNull() ?: return@awaitEachGesture
                        if (!down.pressed) return@awaitEachGesture
                        if (latestOnCellRightClick != null && press.gameButton() == GameMouseButton.SECONDARY) {
                            val margin = size.width / 11f
                            val cellPx = (size.width - margin) / BS_SIZE.toFloat()
                            if (down.position.x >= margin && down.position.y >= margin && cellPx > 0f) {
                                val col = ((down.position.x - margin) / cellPx).toInt().coerceIn(0, BS_SIZE - 1)
                                val row = ((down.position.y - margin) / cellPx).toInt().coerceIn(0, BS_SIZE - 1)
                                latestOnCellRightClick?.invoke(row, col)
                            }
                            return@awaitEachGesture
                        }
                        val margin = size.width / 11f
                        val cellPx = (size.width - margin) / BS_SIZE.toFloat()
                        val startPos = down.position
                        val downInBoard = startPos.x >= margin && startPos.y >= margin && cellPx > 0f
                        val startCol = if (downInBoard) ((startPos.x - margin) / cellPx).toInt().coerceIn(0, BS_SIZE - 1) else -1
                        val startRow = if (downInBoard) ((startPos.y - margin) / cellPx).toInt().coerceIn(0, BS_SIZE - 1) else -1
                        val hitShip = if (downInBoard) {
                            latestShips.firstOrNull { BsPos(startRow, startCol) in it.cells() }
                        } else null

                        var dragged = false
                        var completedNormally = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                completedNormally = true
                                if (dragged) {
                                    latestOnDragEnd?.invoke()
                                } else if (downInBoard) {
                                    latestOnCellTap(startRow, startCol)
                                }
                                break
                            }
                            if (!dragged && hitShip != null && (change.position - startPos).getDistance() > viewConfiguration.touchSlop) {
                                dragged = true
                                val grabIdx = if (hitShip.horizontal) {
                                    (startCol - hitShip.col).coerceIn(0, hitShip.length - 1)
                                } else {
                                    (startRow - hitShip.row).coerceIn(0, hitShip.length - 1)
                                }
                                latestOnDragStart?.invoke(hitShip, grabIdx, change.position)
                            }
                            if (dragged) {
                                change.consume()
                                latestOnDragMove?.invoke(change.position)
                            }
                        }
                        if (!completedNormally && dragged) {
                            latestOnDragCancel?.invoke()
                        }
                    }
                } else {
                    detectTapGestures { offset ->
                        val margin = size.width / 11f
                        if (offset.x < margin || offset.y < margin) return@detectTapGestures
                        val cellPx = (size.width - margin) / BS_SIZE.toFloat()
                        val col = ((offset.x - margin) / cellPx).toInt().coerceIn(0, BS_SIZE - 1)
                        val row = ((offset.y - margin) / cellPx).toInt().coerceIn(0, BS_SIZE - 1)
                        latestOnCellTap(row, col)
                    }
                }
            }
    ) {
        @Suppress("UNUSED_VARIABLE")
        val v = boardVersion
        val margin = size.width / 11f
        val cellPx = (size.width - margin) / BS_SIZE.toFloat()

        // Фон поля
        drawRect(
            color = palette.cellBg,
            topLeft = Offset(margin, margin),
            size = Size(cellPx * BS_SIZE, cellPx * BS_SIZE)
        )

        // Линии тетрадной/радарной сетки 10×10
        val lineStroke = if (palette.isClassicPaper) 1.2f else 1.4f
        for (i in 0..BS_SIZE) {
            val offset = margin + i * cellPx
            drawLine(
                color = palette.gridLine,
                start = Offset(offset, margin),
                end = Offset(offset, margin + cellPx * BS_SIZE),
                strokeWidth = if (i == 0 || i == BS_SIZE) lineStroke * 1.8f else lineStroke
            )
            drawLine(
                color = palette.gridLine,
                start = Offset(margin, offset),
                end = Offset(margin + cellPx * BS_SIZE, offset),
                strokeWidth = if (i == 0 || i == BS_SIZE) lineStroke * 1.8f else lineStroke
            )
        }

        // Координаты А–К и 1–10
        val coordPaint = android.graphics.Paint().apply {
            isAntiAlias = true
            color = palette.coordColor.toArgb()
            textSize = cellPx * 0.44f
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        val textBaselineOffset = -(coordPaint.descent() + coordPaint.ascent()) * 0.5f
        for (i in 0 until BS_SIZE) {
            val colCx = margin + (i + 0.5f) * cellPx
            drawContext.canvas.nativeCanvas.drawText(
                BS_COL_LABELS[i].toString(),
                colCx,
                margin * 0.5f + textBaselineOffset,
                coordPaint
            )
            val rowCy = margin + (i + 0.5f) * cellPx
            drawContext.canvas.nativeCanvas.drawText(
                "${i + 1}",
                margin * 0.5f,
                rowCy + textBaselineOffset,
                coordPaint
            )
        }

        // Подсветка последнего выстрела и ошибочной клетки
        lastShot?.let { ls ->
            drawRect(
                color = palette.lastShotTint,
                topLeft = Offset(margin + ls.col * cellPx, margin + ls.row * cellPx),
                size = Size(cellPx, cellPx)
            )
        }
        invalidFlashPos?.let { inv ->
            drawRect(
                color = palette.hitColor.copy(alpha = 0.36f),
                topLeft = Offset(margin + inv.col * cellPx, margin + inv.row * cellPx),
                size = Size(cellPx, cellPx)
            )
        }

        // Отрисовка кораблей и предпросмотра перетаскивания
        if (showShips) {
            val fillCol = if (isEnemyBoard) palette.enemyShipFill else palette.myShipFill
            val strokeCol = if (isEnemyBoard) palette.enemyShipStroke else palette.myShipStroke
            for (ship in ships) {
                val isHiddenOrigin = ship.id == hiddenShipId
                val rotAnim = if (!isHiddenOrigin && activeRotateAnim?.shipId == ship.id) activeRotateAnim else null
                val shakeAnim = if (!isHiddenOrigin && activeShakeAnim?.shipId == ship.id) activeShakeAnim else null
                var centerOverride: Offset? = null
                var angleOverride: Float? = null
                var shakePx = 0f

                if (rotAnim != null) {
                    val fromCenter = Offset(
                        x = margin + (rotAnim.fromCol + if (rotAnim.fromHorizontal) ship.length * 0.5f else 0.5f) * cellPx,
                        y = margin + (rotAnim.fromRow + if (rotAnim.fromHorizontal) 0.5f else ship.length * 0.5f) * cellPx
                    )
                    val toCenter = Offset(
                        x = margin + (rotAnim.toCol + if (rotAnim.toHorizontal) ship.length * 0.5f else 0.5f) * cellPx,
                        y = margin + (rotAnim.toRow + if (rotAnim.toHorizontal) 0.5f else ship.length * 0.5f) * cellPx
                    )
                    val p = rotateAnimProgress
                    centerOverride = Offset(
                        x = fromCenter.x + (toCenter.x - fromCenter.x) * p,
                        y = fromCenter.y + (toCenter.y - fromCenter.y) * p
                    )
                    val fromDeg = if (rotAnim.fromHorizontal) 0f else -90f
                    val toDeg = if (rotAnim.toHorizontal) 0f else -90f
                    angleOverride = fromDeg + (toDeg - fromDeg) * p
                }
                if (shakeAnim != null) {
                    val sp = shakeAnimProgress.coerceIn(0f, 1f)
                    shakePx = sin(sp * PI * 6.0).toFloat() * (1f - sp) * (cellPx * 0.14f)
                }

                drawBattleshipHull(
                    margin = margin,
                    cellPx = cellPx,
                    row = ship.row,
                    col = ship.col,
                    length = ship.length,
                    horizontal = ship.horizontal,
                    fillColor = fillCol,
                    strokeColor = if (shakeAnim != null) palette.hitColor else strokeCol,
                    accentColor = if (shakeAnim != null) palette.hitColor else palette.accent,
                    isSelected = !isHiddenOrigin && ship.id == selectedShipId,
                    isNeon = palette.isNeon,
                    isClassicPaper = palette.isClassicPaper,
                    alpha = if (isHiddenOrigin) 0.22f else 1f,
                    centerOverride = centerOverride,
                    angleDegreesOverride = angleOverride,
                    shakeOffsetX = shakePx
                )
            }

            if (dragPreview != null) {
                val previewTint = if (dragPreview.isValid) {
                    palette.accent.copy(alpha = 0.20f)
                } else {
                    palette.hitColor.copy(alpha = 0.26f)
                }
                for (i in 0 until dragPreview.length) {
                    val pr = if (dragPreview.horizontal) dragPreview.row else dragPreview.row + i
                    val pc = if (dragPreview.horizontal) dragPreview.col + i else dragPreview.col
                    drawRect(
                        color = previewTint,
                        topLeft = Offset(margin + pc * cellPx + 1f, margin + pr * cellPx + 1f),
                        size = Size(cellPx - 2f, cellPx - 2f)
                    )
                }
                drawBattleshipHull(
                    margin = margin,
                    cellPx = cellPx,
                    row = dragPreview.row,
                    col = dragPreview.col,
                    length = dragPreview.length,
                    horizontal = dragPreview.horizontal,
                    fillColor = if (dragPreview.isValid) fillCol else palette.hitColor.copy(alpha = 0.55f),
                    strokeColor = if (dragPreview.isValid) palette.accent else palette.hitColor,
                    accentColor = if (dragPreview.isValid) palette.accent else palette.hitColor,
                    isSelected = true,
                    isNeon = palette.isNeon,
                    isClassicPaper = palette.isClassicPaper,
                    alpha = 0.90f
                )
            }
        }

        // Отметки выстрелов (мимо — полная заливка клетки с анимацией / ранен / потоплен)
        for (r in 0 until BS_SIZE) {
            for (c in 0 until BS_SIZE) {
                val mark = marks[r][c]
                if (mark == BsCellMark.UNKNOWN) continue
                val tl = Offset(margin + c * cellPx, margin + r * cellPx)
                val center = Offset(tl.x + cellPx * 0.5f, tl.y + cellPx * 0.5f)
                when (mark) {
                    BsCellMark.MISS -> {
                        val cellPos = BsPos(r, c)
                        val missProg = when {
                            activeAnim != null && !activeAnim.isHit && cellPos == activeAnim.pos -> animProgress
                            activeAnim != null && cellPos in activeAnim.haloCells -> ((animProgress - 0.14f) / 0.86f).coerceIn(0f, 1f)
                            else -> 1f
                        }
                        drawMissCellFill(
                            topLeft = tl,
                            cellPx = cellPx,
                            palette = palette,
                            progress = missProg
                        )
                    }
                    BsCellMark.HIT -> {
                        drawHitCross(center, cellPx, palette.hitColor, thick = false)
                    }
                    BsCellMark.SUNK -> {
                        drawRect(
                            color = palette.sunkFill,
                            topLeft = tl + Offset(1f, 1f),
                            size = Size(cellPx - 2f, cellPx - 2f)
                        )
                        drawRect(
                            color = palette.hitColor.copy(alpha = 0.72f),
                            topLeft = tl + Offset(1.5f, 1.5f),
                            size = Size(cellPx - 3f, cellPx - 3f),
                            style = Stroke(width = 1.4.dp.toPx())
                        )
                        drawHitCross(center, cellPx, palette.hitColor, thick = true)
                    }
                    BsCellMark.UNKNOWN -> Unit
                }
            }
        }

        // Волна анимации последнего выстрела
        if (activeAnim != null) {
            val tl = Offset(margin + activeAnim.pos.col * cellPx, margin + activeAnim.pos.row * cellPx)
            val cx = tl.x + cellPx * 0.5f
            val cy = tl.y + cellPx * 0.5f
            val prog = animProgress.coerceIn(0f, 1f)
            val animColor = if (activeAnim.isHit) palette.hitColor else palette.missColor
            if (!activeAnim.isHit && prog < 0.65f) {
                drawRect(
                    color = animColor.copy(alpha = (1f - prog / 0.65f) * 0.24f),
                    topLeft = tl + Offset(1f, 1f),
                    size = Size(cellPx - 2f, cellPx - 2f)
                )
            }
            val maxR = cellPx * if (activeAnim.isSunk) 0.92f else 0.65f
            drawCircle(
                color = animColor.copy(alpha = (1f - prog) * 0.78f),
                radius = cellPx * 0.15f + maxR * prog,
                center = Offset(cx, cy),
                style = Stroke(width = (3.2f * (1f - prog) + 1f).dp.toPx())
            )
            if (activeAnim.isHit && prog < 0.7f) {
                drawCircle(
                    color = animColor.copy(alpha = (1f - prog / 0.7f) * 0.32f),
                    radius = cellPx * (0.28f + 0.25f * prog),
                    center = Offset(cx, cy)
                )
            }
        }
    }
}

@Composable
private fun BattleshipMiniShipIcon(
    length: Int,
    horizontal: Boolean,
    fillColor: Color,
    strokeColor: Color,
    accentColor: Color,
    isSelected: Boolean,
    isNeon: Boolean,
    isClassicPaper: Boolean,
    alpha: Float,
    cellSize: Dp
) {
    val w = if (horizontal) cellSize * length else cellSize
    val h = if (horizontal) cellSize else cellSize * length
    Canvas(modifier = Modifier.size(width = w, height = h)) {
        val cellPx = if (horizontal) size.height else size.width
        drawBattleshipHull(
            margin = 0f,
            cellPx = cellPx,
            row = 0,
            col = 0,
            length = length,
            horizontal = horizontal,
            fillColor = fillColor,
            strokeColor = strokeColor,
            accentColor = accentColor,
            isSelected = isSelected,
            isNeon = isNeon,
            isClassicPaper = isClassicPaper,
            alpha = alpha
        )
    }
}

private fun DrawScope.drawBattleshipHull(
    margin: Float,
    cellPx: Float,
    row: Int,
    col: Int,
    length: Int,
    horizontal: Boolean,
    fillColor: Color,
    strokeColor: Color,
    accentColor: Color,
    isSelected: Boolean,
    isNeon: Boolean,
    isClassicPaper: Boolean,
    alpha: Float = 1f,
    centerOverride: Offset? = null,
    angleDegreesOverride: Float? = null,
    shakeOffsetX: Float = 0f
) {
    val lenPx = length * cellPx
    val useNotebookLightDeck = isClassicPaper && length < 4
    val baseDeckFill = if (useNotebookLightDeck) Color(0xFFF9FBFE) else fillColor
    val bodyFill = if (isSelected) lerp(baseDeckFill, accentColor, if (useNotebookLightDeck) 0.22f else 0.35f) else baseDeckFill
    val bodyStroke = if (isSelected) accentColor else if (useNotebookLightDeck) fillColor else strokeColor
    val detailBase = if (useNotebookLightDeck) fillColor else if (bodyFill.luminance() < 0.45f) Color.White else bodyStroke

    val hullStrokeW = (cellPx * if (isSelected) 0.078f else 0.055f).coerceIn(1.1f, if (isSelected) 2.7.dp.toPx() else 2.0.dp.toPx())
    val detailStrokeW = (cellPx * 0.036f).coerceIn(0.8f, 1.3.dp.toPx())

    val padX = cellPx * 0.08f
    val padY = cellPx * 0.13f
    val cy = cellPx * 0.5f
    val topY = padY
    val botY = cellPx - padY
    val sternX = padX
    val bowTipX = lenPx - padX
    val bevel = cellPx * 0.05f

    val hullPath = Path().apply {
        if (length == 1) {
            val shoulderX = lenPx * 0.58f
            moveTo(sternX, topY + bevel)
            lineTo(sternX + bevel, topY)
            lineTo(shoulderX, topY)
            quadraticTo(bowTipX, topY + cellPx * 0.04f, bowTipX, cy)
            quadraticTo(bowTipX, botY - cellPx * 0.04f, shoulderX, botY)
            lineTo(sternX + bevel, botY)
            lineTo(sternX, botY - bevel)
            close()
        } else {
            val shoulderX = lenPx - cellPx * (if (length == 2) 0.58f else 0.72f)
            val ctrlX = shoulderX + (bowTipX - shoulderX) * 0.55f
            moveTo(sternX, topY + bevel)
            lineTo(sternX + bevel, topY)
            lineTo(shoulderX, topY)
            quadraticTo(ctrlX, topY, bowTipX, cy)
            quadraticTo(ctrlX, botY, shoulderX, botY)
            lineTo(sternX + bevel, botY)
            lineTo(sternX, botY - bevel)
            close()
        }
    }

    withTransform({
        if (centerOverride != null && angleDegreesOverride != null) {
            translate(left = centerOverride.x + shakeOffsetX, top = centerOverride.y)
            rotate(degrees = angleDegreesOverride, pivot = Offset.Zero)
            translate(left = -lenPx * 0.5f, top = -cellPx * 0.5f)
        } else if (horizontal) {
            translate(left = margin + col * cellPx + shakeOffsetX, top = margin + row * cellPx)
        } else {
            translate(left = margin + col * cellPx + shakeOffsetX, top = margin + (row + length) * cellPx)
            rotate(degrees = -90f, pivot = Offset.Zero)
        }
    }) {
        if (isNeon) {
            drawPath(
                path = hullPath,
                color = bodyStroke.copy(alpha = 0.24f * alpha),
                style = Stroke(width = (hullStrokeW * 2.4f).coerceAtLeast(3f), join = StrokeJoin.Round)
            )
        }

        drawPath(
            path = hullPath,
            color = bodyFill.copy(alpha = bodyFill.alpha * alpha)
        )
        drawPath(
            path = hullPath,
            color = bodyStroke.copy(alpha = bodyStroke.alpha * alpha),
            style = Stroke(width = hullStrokeW, join = StrokeJoin.Round)
        )

        val detailCol = detailBase.copy(alpha = 0.86f * alpha)
        when (length) {
            1 -> {
                // Патрульный катер: рубка/турель + два коротких ствола вперёд
                val cabinW = lenPx * 0.30f
                val cabinH = cellPx * 0.36f
                val cabinLeft = lenPx * 0.24f
                drawRoundRect(
                    color = detailCol,
                    topLeft = Offset(cabinLeft, cy - cabinH * 0.5f),
                    size = Size(cabinW, cabinH),
                    cornerRadius = CornerRadius(cellPx * 0.08f, cellPx * 0.08f)
                )
                val barrelStart = cabinLeft + cabinW
                val barrelEnd = lenPx * 0.75f
                val barrelDy = cellPx * 0.09f
                drawLine(detailCol, Offset(barrelStart, cy - barrelDy), Offset(barrelEnd, cy - barrelDy), strokeWidth = detailStrokeW * 1.15f, cap = StrokeCap.Round)
                drawLine(detailCol, Offset(barrelStart, cy + barrelDy), Offset(barrelEnd, cy + barrelDy), strokeWidth = detailStrokeW * 1.15f, cap = StrokeCap.Round)
            }
            2 -> {
                // Корвет/эсминец: носовой радар + кормовая надстройка
                val radarCx = lenPx * 0.68f
                val radarR = cellPx * 0.09f
                drawCircle(detailCol, radius = radarR, center = Offset(radarCx, cy), style = Stroke(width = detailStrokeW))
                drawCircle(detailCol, radius = radarR * 0.32f, center = Offset(radarCx, cy))

                val aftLeft = lenPx * 0.16f
                val aftW = lenPx * 0.30f
                val aftH = cellPx * 0.34f
                drawRoundRect(
                    color = detailCol,
                    topLeft = Offset(aftLeft, cy - aftH * 0.5f),
                    size = Size(aftW, aftH),
                    cornerRadius = CornerRadius(cellPx * 0.06f, cellPx * 0.06f),
                    style = Stroke(width = detailStrokeW)
                )
                drawLine(
                    color = detailCol,
                    start = Offset(aftLeft + aftW * 0.25f, cy),
                    end = Offset(aftLeft + aftW * 0.80f, cy),
                    strokeWidth = detailStrokeW,
                    cap = StrokeCap.Round
                )
            }
            3 -> {
                // Крейсер: носовая башня со стволами + радар/вертолётная метка + кормовая рубка
                val turretLeft = lenPx * 0.56f
                val turretW = lenPx * 0.13f
                val turretH = cellPx * 0.28f
                drawRoundRect(
                    color = detailCol,
                    topLeft = Offset(turretLeft, cy - turretH * 0.5f),
                    size = Size(turretW, turretH),
                    cornerRadius = CornerRadius(cellPx * 0.05f, cellPx * 0.05f),
                    style = Stroke(width = detailStrokeW)
                )
                val gunStart = turretLeft + turretW
                val gunEnd = lenPx * 0.81f
                val gunDy = cellPx * 0.06f
                drawLine(detailCol, Offset(gunStart, cy - gunDy), Offset(gunEnd, cy - gunDy), strokeWidth = detailStrokeW, cap = StrokeCap.Round)
                drawLine(detailCol, Offset(gunStart, cy + gunDy), Offset(gunEnd, cy + gunDy), strokeWidth = detailStrokeW, cap = StrokeCap.Round)

                val midCx = lenPx * 0.43f
                val midR = cellPx * 0.105f
                drawCircle(detailCol, radius = midR, center = Offset(midCx, cy), style = Stroke(width = detailStrokeW))
                drawLine(detailCol, Offset(midCx - midR * 0.55f, cy), Offset(midCx + midR * 0.55f, cy), strokeWidth = detailStrokeW * 0.85f)
                drawLine(detailCol, Offset(midCx, cy - midR * 0.55f), Offset(midCx, cy + midR * 0.55f), strokeWidth = detailStrokeW * 0.85f)

                val aftLeft = lenPx * 0.11f
                val aftW = lenPx * 0.19f
                val aftH = cellPx * 0.34f
                drawRoundRect(
                    color = detailCol,
                    topLeft = Offset(aftLeft, cy - aftH * 0.5f),
                    size = Size(aftW, aftH),
                    cornerRadius = CornerRadius(cellPx * 0.05f, cellPx * 0.05f),
                    style = Stroke(width = detailStrokeW)
                )
            }
            4 -> {
                // Авианосец: взлётные полосы + кормовой мостик + два истребителя
                val runwayCol = detailBase.copy(alpha = 0.42f * alpha)
                val laneStart = lenPx * 0.27f
                val laneEnd = lenPx * 0.78f
                val laneOffset = cellPx * 0.22f
                drawLine(runwayCol, Offset(laneStart, cy - laneOffset), Offset(laneEnd, cy - laneOffset), strokeWidth = detailStrokeW * 0.9f)
                drawLine(runwayCol, Offset(laneStart, cy + laneOffset), Offset(laneEnd, cy + laneOffset), strokeWidth = detailStrokeW * 0.9f)

                val bridgeLeft = lenPx * 0.07f
                val bridgeW = lenPx * 0.15f
                val bridgeH = cellPx * 0.38f
                drawRoundRect(
                    color = detailCol,
                    topLeft = Offset(bridgeLeft, cy - bridgeH * 0.5f),
                    size = Size(bridgeW, bridgeH),
                    cornerRadius = CornerRadius(cellPx * 0.04f, cellPx * 0.04f),
                    style = Stroke(width = detailStrokeW)
                )
                drawRect(
                    color = detailCol,
                    topLeft = Offset(bridgeLeft + bridgeW * 0.25f, cy - bridgeH * 0.24f),
                    size = Size(bridgeW * 0.50f, bridgeH * 0.48f),
                    style = Stroke(width = detailStrokeW * 0.85f)
                )

                val jetSize = cellPx * 0.24f
                drawMiniCarrierJet(cx = lenPx * 0.46f, cy = cy, size = jetSize, color = detailCol)
                drawMiniCarrierJet(cx = lenPx * 0.69f, cy = cy, size = jetSize, color = detailCol)
            }
        }
    }
}

private fun DrawScope.drawMiniCarrierJet(
    cx: Float,
    cy: Float,
    size: Float,
    color: Color
) {
    val jet = Path().apply {
        moveTo(cx + size, cy)                               // нос вперёд
        lineTo(cx + size * 0.18f, cy - size * 0.18f)
        lineTo(cx - size * 0.22f, cy - size * 0.90f)        // верхнее крыло
        lineTo(cx - size * 0.42f, cy - size * 0.90f)
        lineTo(cx - size * 0.28f, cy - size * 0.22f)
        lineTo(cx - size * 0.66f, cy - size * 0.22f)
        lineTo(cx - size * 0.88f, cy - size * 0.50f)        // хвостовое оперение
        lineTo(cx - size * 0.96f, cy - size * 0.50f)
        lineTo(cx - size * 0.80f, cy)
        lineTo(cx - size * 0.96f, cy + size * 0.50f)
        lineTo(cx - size * 0.88f, cy + size * 0.50f)
        lineTo(cx - size * 0.66f, cy + size * 0.22f)
        lineTo(cx - size * 0.28f, cy + size * 0.22f)
        lineTo(cx - size * 0.42f, cy + size * 0.90f)
        lineTo(cx - size * 0.22f, cy + size * 0.90f)        // нижнее крыло
        lineTo(cx + size * 0.18f, cy + size * 0.18f)
        close()
    }
    drawPath(path = jet, color = color)
}

private fun DrawScope.drawMissCellFill(
    topLeft: Offset,
    cellPx: Float,
    palette: BattleshipThemePalette,
    progress: Float
) {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0.001f) return
    val inset = 1f
    val maxSide = (cellPx - inset * 2f).coerceAtLeast(1f)
    val side = maxSide * (0.16f + 0.84f * p)
    val off = (cellPx - side) * 0.5f
    val corner = cellPx * 0.30f * (1f - p)
    val targetAlpha = if (palette.isClassicPaper) 0.30f else if (palette.isNeon) 0.34f else 0.30f

    drawRoundRect(
        color = palette.missColor.copy(alpha = targetAlpha * (0.35f + 0.65f * p)),
        topLeft = Offset(topLeft.x + off, topLeft.y + off),
        size = Size(side, side),
        cornerRadius = CornerRadius(corner, corner)
    )
    drawRoundRect(
        color = palette.missColor.copy(alpha = 0.42f * p),
        topLeft = Offset(topLeft.x + off + 0.5f, topLeft.y + off + 0.5f),
        size = Size((side - 1f).coerceAtLeast(1f), (side - 1f).coerceAtLeast(1f)),
        cornerRadius = CornerRadius(corner, corner),
        style = Stroke(width = 0.9.dp.toPx())
    )
}

private fun DrawScope.drawHitCross(
    center: Offset,
    cellPx: Float,
    color: Color,
    thick: Boolean
) {
    val half = cellPx * 0.30f
    val stroke = (cellPx * if (thick) 0.12f else 0.095f).coerceAtLeast(2f)
    drawLine(
        color = color,
        start = Offset(center.x - half, center.y - half),
        end = Offset(center.x + half, center.y + half),
        strokeWidth = stroke,
        cap = StrokeCap.Round
    )
    drawLine(
        color = color,
        start = Offset(center.x + half, center.y - half),
        end = Offset(center.x - half, center.y + half),
        strokeWidth = stroke,
        cap = StrokeCap.Round
    )
}
