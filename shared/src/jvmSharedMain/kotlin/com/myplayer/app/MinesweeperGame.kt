package com.myplayer.app
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private const val MINESWEEPER_PREFS = "baka_backer_minesweeper_prefs"

internal enum class MinesweeperDifficulty(
    val title: String,
    val cols: Int,
    val rows: Int,
    val mines: Int
) {
    EASY("Лёгкий", 9, 11, 12),
    MEDIUM("Средний", 10, 14, 25),
    HARD("Сложный", 12, 16, 42)
}

internal enum class MinesweeperStatus {
    READY,
    PLAYING,
    WON,
    LOST
}

internal data class MineCell(
    val row: Int,
    val col: Int,
    val isMine: Boolean = false,
    val isRevealed: Boolean = false,
    val isFlagged: Boolean = false,
    val isExploded: Boolean = false,
    val adjacentMines: Int = 0
)

internal data class MineExplosionParticle(
    val angleRad: Float,
    val speedCells: Float,
    val sizeDp: Float,
    val color: Color,
    val isSpark: Boolean
)

internal data class MineExplosionEvent(
    val id: Int,
    val row: Int,
    val col: Int,
    val particles: List<MineExplosionParticle>
)

internal object MinesweeperSession {
    private var engine: MinesweeperEngine? = null

    fun getOrCreate(context: Context): MinesweeperEngine {
        return engine ?: MinesweeperEngine(context.applicationContext).also { engine = it }
    }
}

internal class MinesweeperEngine(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(MINESWEEPER_PREFS, Context.MODE_PRIVATE)

    var difficulty by mutableStateOf(loadSavedDifficulty())
        private set
    var status by mutableStateOf(MinesweeperStatus.READY)
        private set
    var isFlagMode by mutableStateOf(false)
    var flagCount by mutableIntStateOf(0)
        private set
    var boardVersion by mutableIntStateOf(0)
        private set
    var elapsedSeconds by mutableIntStateOf(0)
        private set
    var bestTimeSec by mutableIntStateOf(getBestTime(difficulty))
        private set
    var isNewRecord by mutableStateOf(false)
        private set
    var explosionEvent by mutableStateOf<MineExplosionEvent?>(null)
        private set

    var cells: List<List<MineCell>> = createEmptyBoard(difficulty)
        private set

    private var timerStartRealtimeMs: Long = 0L
    private var accumulatedElapsedMs: Long = 0L
    private var explosionCounter = 0

    private fun loadSavedDifficulty(): MinesweeperDifficulty {
        val saved = prefs.getString("ms_difficulty", MinesweeperDifficulty.EASY.name)
        return MinesweeperDifficulty.entries.firstOrNull { it.name == saved } ?: MinesweeperDifficulty.EASY
    }

    private fun getBestTime(diff: MinesweeperDifficulty): Int =
        prefs.getInt("ms_best_${diff.name}", -1)

    private fun saveBestTime(diff: MinesweeperDifficulty, seconds: Int) {
        prefs.edit().putInt("ms_best_${diff.name}", seconds).apply()
    }

    private fun createEmptyBoard(diff: MinesweeperDifficulty): List<List<MineCell>> =
        List(diff.rows) { r -> List(diff.cols) { c -> MineCell(r, c) } }

    fun selectDifficulty(newDiff: MinesweeperDifficulty) {
        if (newDiff == difficulty && status == MinesweeperStatus.READY) return
        difficulty = newDiff
        prefs.edit().putString("ms_difficulty", newDiff.name).apply()
        restart()
    }

    fun restart() {
        cells = createEmptyBoard(difficulty)
        status = MinesweeperStatus.READY
        isFlagMode = false
        flagCount = 0
        elapsedSeconds = 0
        accumulatedElapsedMs = 0L
        timerStartRealtimeMs = 0L
        bestTimeSec = getBestTime(difficulty)
        isNewRecord = false
        explosionEvent = null
        boardVersion++
    }

    fun refreshTimer() {
        if (status == MinesweeperStatus.PLAYING && timerStartRealtimeMs > 0L) {
            val totalMs = accumulatedElapsedMs + (SystemClock.elapsedRealtime() - timerStartRealtimeMs).coerceAtLeast(0L)
            elapsedSeconds = (totalMs / 1000L).toInt().coerceAtMost(5999)
        }
    }

    fun onCellTap(row: Int, col: Int): Boolean {
        if (status == MinesweeperStatus.WON || status == MinesweeperStatus.LOST) return false
        val cell = cells[row][col]

        // Быстрое раскрытие соседей (аккорд) по тапу на уже открытую цифру
        if (cell.isRevealed) {
            return chordReveal(row, col)
        }

        if (isFlagMode && status == MinesweeperStatus.PLAYING) {
            return toggleFlag(row, col)
        }

        if (cell.isFlagged) return false
        return revealCell(row, col)
    }

    fun onCellLongPress(row: Int, col: Int): Boolean {
        if (status == MinesweeperStatus.WON || status == MinesweeperStatus.LOST) return false
        val cell = cells[row][col]
        if (cell.isRevealed) return chordReveal(row, col)
        return toggleFlag(row, col)
    }

    private fun toggleFlag(row: Int, col: Int): Boolean {
        val current = cells[row][col]
        if (current.isRevealed) return false
        val nextFlagged = !current.isFlagged
        val mutable = cells.map { it.toMutableList() }
        mutable[row][col] = current.copy(isFlagged = nextFlagged)
        cells = mutable
        flagCount += if (nextFlagged) 1 else -1
        boardVersion++
        return true
    }

    private fun generateMinesSafe(safeRow: Int, safeCol: Int) {
        val rows = difficulty.rows
        val cols = difficulty.cols
        val totalMines = difficulty.mines

        val candidates = ArrayList<Pair<Int, Int>>(rows * cols)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if (abs(r - safeRow) <= 1 && abs(c - safeCol) <= 1) continue
                candidates.add(r to c)
            }
        }

        candidates.shuffle(Random(System.nanoTime()))
        val mineSet = candidates.take(totalMines).toHashSet()

        val board = Array(rows) { r ->
            Array(cols) { c ->
                val existing = cells[r][c]
                MineCell(
                    row = r,
                    col = c,
                    isMine = (r to c) in mineSet,
                    isFlagged = existing.isFlagged
                )
            }
        }

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if (board[r][c].isMine) continue
                var count = 0
                for (dr in -1..1) {
                    for (dc in -1..1) {
                        if (dr == 0 && dc == 0) continue
                        val nr = r + dr
                        val nc = c + dc
                        if (nr in 0 until rows && nc in 0 until cols && board[nr][nc].isMine) {
                            count++
                        }
                    }
                }
                board[r][c] = board[r][c].copy(adjacentMines = count)
            }
        }

        cells = board.map { it.toList() }
        status = MinesweeperStatus.PLAYING
        accumulatedElapsedMs = 0L
        timerStartRealtimeMs = SystemClock.elapsedRealtime()
    }

    private fun revealCell(row: Int, col: Int): Boolean {
        if (status == MinesweeperStatus.READY) {
            generateMinesSafe(row, col)
        }

        val mutable = cells.map { it.toMutableList() }
        val target = mutable[row][col]
        if (target.isRevealed || target.isFlagged) return false

        if (target.isMine) {
            triggerLoss(mutable, row, col)
            return true
        }

        floodReveal(mutable, row, col)
        finalizeBoardMutation(mutable)
        return true
    }

    private fun chordReveal(row: Int, col: Int): Boolean {
        if (status != MinesweeperStatus.PLAYING) return false
        val center = cells[row][col]
        if (!center.isRevealed || center.adjacentMines <= 0) return false

        val rows = difficulty.rows
        val cols = difficulty.cols
        var adjacentFlags = 0
        val unrevealedNeighbors = ArrayList<Pair<Int, Int>>(8)

        for (dr in -1..1) {
            for (dc in -1..1) {
                if (dr == 0 && dc == 0) continue
                val nr = row + dr
                val nc = col + dc
                if (nr in 0 until rows && nc in 0 until cols) {
                    val nb = cells[nr][nc]
                    if (nb.isFlagged) adjacentFlags++
                    else if (!nb.isRevealed) unrevealedNeighbors.add(nr to nc)
                }
            }
        }

        if (adjacentFlags != center.adjacentMines || unrevealedNeighbors.isEmpty()) return false

        val mutable = cells.map { it.toMutableList() }
        for ((nr, nc) in unrevealedNeighbors) {
            val nb = mutable[nr][nc]
            if (nb.isRevealed || nb.isFlagged) continue
            if (nb.isMine) {
                triggerLoss(mutable, nr, nc)
                return true
            }
            floodReveal(mutable, nr, nc)
        }

        finalizeBoardMutation(mutable)
        return true
    }

    private fun floodReveal(board: List<MutableList<MineCell>>, startRow: Int, startCol: Int) {
        val rows = difficulty.rows
        val cols = difficulty.cols
        val queue = ArrayDeque<Pair<Int, Int>>()
        queue.add(startRow to startCol)

        while (queue.isNotEmpty()) {
            val (r, c) = queue.removeFirst()
            val cur = board[r][c]
            if (cur.isRevealed || cur.isFlagged || cur.isMine) continue

            board[r][c] = cur.copy(isRevealed = true)
            if (cur.adjacentMines == 0) {
                for (dr in -1..1) {
                    for (dc in -1..1) {
                        if (dr == 0 && dc == 0) continue
                        val nr = r + dr
                        val nc = c + dc
                        if (nr in 0 until rows && nc in 0 until cols) {
                            val nb = board[nr][nc]
                            if (!nb.isRevealed && !nb.isFlagged && !nb.isMine) {
                                queue.add(nr to nc)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun triggerLoss(board: List<MutableList<MineCell>>, boomRow: Int, boomCol: Int) {
        refreshTimer()
        for (r in 0 until difficulty.rows) {
            for (c in 0 until difficulty.cols) {
                val cell = board[r][c]
                if (r == boomRow && c == boomCol) {
                    board[r][c] = cell.copy(isRevealed = true, isExploded = true)
                } else if (cell.isMine && !cell.isFlagged) {
                    board[r][c] = cell.copy(isRevealed = true)
                }
            }
        }
        val explosionPalette = listOf(
            Color.White,
            Color(0xFFFFEA00),
            Color(0xFFFF9100),
            Color(0xFFFF3D00),
            Color(0xFFE63956),
            Color(0xFF2B2B2B)
        )
        val rng = Random(System.nanoTime())
        val particles = List(30) { idx ->
            val angle = ((idx.toFloat() / 30f) * 2.0 * PI + (rng.nextDouble() - 0.5) * 0.35).toFloat()
            val isSpark = idx % 3 != 0
            val color = if (isSpark) {
                explosionPalette[rng.nextInt(explosionPalette.size - 1)]
            } else {
                explosionPalette[3 + rng.nextInt(3)]
            }
            MineExplosionParticle(
                angleRad = angle,
                speedCells = if (isSpark) 2.4f + rng.nextFloat() * 5.0f else 1.6f + rng.nextFloat() * 3.8f,
                sizeDp = if (isSpark) 2.4f + rng.nextFloat() * 2.4f else 3.2f + rng.nextFloat() * 3.2f,
                color = color,
                isSpark = isSpark
            )
        }
        explosionEvent = MineExplosionEvent(
            id = ++explosionCounter,
            row = boomRow,
            col = boomCol,
            particles = particles
        )
        cells = board
        status = MinesweeperStatus.LOST
        boardVersion++
    }

    private fun finalizeBoardMutation(board: List<MutableList<MineCell>>) {
        var revealedSafe = 0
        val totalSafe = difficulty.rows * difficulty.cols - difficulty.mines
        for (r in 0 until difficulty.rows) {
            for (c in 0 until difficulty.cols) {
                val cell = board[r][c]
                if (cell.isRevealed && !cell.isMine) revealedSafe++
            }
        }

        if (revealedSafe >= totalSafe) {
            refreshTimer()
            val finalTime = elapsedSeconds.coerceAtLeast(1)
            elapsedSeconds = finalTime
            var flags = 0
            for (r in 0 until difficulty.rows) {
                for (c in 0 until difficulty.cols) {
                    val cell = board[r][c]
                    if (cell.isMine) {
                        board[r][c] = cell.copy(isFlagged = true)
                        flags++
                    }
                }
            }
            flagCount = flags
            status = MinesweeperStatus.WON

            val prevBest = getBestTime(difficulty)
            if (prevBest < 0 || finalTime < prevBest) {
                saveBestTime(difficulty, finalTime)
                bestTimeSec = finalTime
                isNewRecord = true
            }
        }

        cells = board
        boardVersion++
    }
}

@Composable
fun MinesweeperScreen(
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
    val engine = remember { MinesweeperSession.getOrCreate(context) }
    val palette = remember(gameTheme, appTheme, amoledBlack) {
        gameTheme.minesweeperPalette(appTheme, amoledBlack)
    }

    val explosion = engine.explosionEvent
    val explosionProgress = remember(explosion?.id) { Animatable(0f) }
    var inHitStop by remember(explosion?.id) { mutableStateOf(false) }

    LaunchedEffect(explosion?.id) {
        if (explosion == null) return@LaunchedEffect
        triggerMineExplosionVibration(context)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        inHitStop = true
        delay(45L)
        inHitStop = false
        explosionProgress.animateTo(1f, animationSpec = tween(durationMillis = 780, easing = LinearEasing))
    }

    LaunchedEffect(engine.status) {
        if (engine.status != MinesweeperStatus.PLAYING) return@LaunchedEffect
        while (engine.status == MinesweeperStatus.PLAYING) {
            engine.refreshTimer()
            delay(250L)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = palette.screenBg
    ) {
        AdaptiveGameScaffold(
            playfieldAspectRatio = null,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            top = {
                // Верхняя панель (как в Тетрисе: выход, играющий трек, рестарт)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть", tint = palette.textPrimary)
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(
                            text = "Сапёр",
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
                        onRestart = { engine.restart() },
                        restartLabel = "Новая игра"
                    )
                }

                Spacer(Modifier.height(6.dp))

                // Выбор сложности
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.cardBg)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MinesweeperDifficulty.entries.forEach { diff ->
                        val selected = diff == engine.difficulty
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) palette.accent else Color.Transparent)
                                .clickable { engine.selectDifficulty(diff) }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = diff.title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) palette.onAccent else palette.textMuted
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Панель статистики: Мины | Время | Рекорд
                MinesweeperStatsBar(
                    minesRemaining = engine.difficulty.mines - engine.flagCount,
                    elapsedSeconds = engine.elapsedSeconds,
                    bestTimeSec = engine.bestTimeSec,
                    palette = palette
                )

                Spacer(Modifier.height(10.dp))

            },
            controls = {

                Spacer(Modifier.height(10.dp))

                // Нижняя панель: либо переключатель Копать/Флажок, либо итог партии
                when (engine.status) {
                    MinesweeperStatus.WON, MinesweeperStatus.LOST -> {
                        val isWin = engine.status == MinesweeperStatus.WON
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = palette.cardBg,
                            border = BorderStroke(
                                1.5.dp,
                                if (isWin) palette.accent else MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isWin) "ПОБЕДА!" else "БАБАХ! МИНА",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isWin) palette.accent else MaterialTheme.colorScheme.error
                                    )
                                    val sub = if (isWin) {
                                        buildString {
                                            append("Время: ${formatMsSeconds(engine.elapsedSeconds)}")
                                            if (engine.isNewRecord) append(" • Новый рекорд!")
                                        }
                                    } else {
                                        "Нажмите «Заново» и попробуйте ещё раз"
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.textMuted
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Button(
                                    onClick = { engine.restart() },
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Заново")
                                }
                            }
                        }
                    }

                    else -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val digSelected = !engine.isFlagMode
                            Surface(
                                onClick = { engine.isFlagMode = false },
                                shape = RoundedCornerShape(16.dp),
                                color = if (digSelected) palette.accent else palette.cardBg,
                                border = BorderStroke(
                                    1.dp,
                                    if (digSelected) palette.accent else palette.boardBorder.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier.weight(1f).height(52.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.TouchApp,
                                        contentDescription = null,
                                        tint = if (digSelected) palette.onAccent else palette.textPrimary
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Копать",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (digSelected) palette.onAccent else palette.textPrimary
                                    )
                                }
                            }

                            val flagSelected = engine.isFlagMode
                            Surface(
                                onClick = { engine.isFlagMode = true },
                                shape = RoundedCornerShape(16.dp),
                                color = if (flagSelected) palette.accent else palette.cardBg,
                                border = BorderStroke(
                                    1.dp,
                                    if (flagSelected) palette.accent else palette.boardBorder.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier.weight(1f).height(52.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Flag,
                                        contentDescription = null,
                                        tint = if (flagSelected) palette.onAccent else palette.flagColor
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Флажок",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (flagSelected) palette.onAccent else palette.textPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        ) {
            // Игровое поле
            MinesweeperBoard(
                cells = engine.cells,
                boardVersion = engine.boardVersion,
                status = engine.status,
                palette = palette,
                explosionEvent = explosion,
                explosionProgress = explosionProgress.value,
                inHitStop = inHitStop,
                modifier = Modifier.fillMaxSize(),
                onTapCell = { r, c ->
                    val changed = engine.onCellTap(r, c)
                    if (changed) {
                        val feedback = if (engine.status == MinesweeperStatus.LOST) {
                            HapticFeedbackType.LongPress
                        } else {
                            HapticFeedbackType.TextHandleMove
                        }
                        haptic.performHapticFeedback(feedback)
                    }
                },
                onLongPressCell = { r, c ->
                    if (engine.onCellLongPress(r, c)) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                }
            )
        }
    }

    // Ослепляющая вспышка экрана и красная шок-виньетка при детонации мины
    if (explosion != null && (inHitStop || explosionProgress.value < 0.42f)) {
        val p = explosionProgress.value
        val flashAlpha = if (inHitStop) 0.55f else ((1f - (p / 0.24f).coerceIn(0f, 1f)) * 0.52f)
        val vignetteAlpha = if (inHitStop) 0.45f else ((1f - (p / 0.42f).coerceIn(0f, 1f)) * 0.48f)
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (flashAlpha > 0.005f) {
                drawRect(color = lerp(Color(0xFFFFB74D), Color.White, 0.72f).copy(alpha = flashAlpha))
            }
            if (vignetteAlpha > 0.005f) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Transparent, Color(0xFFFF1744).copy(alpha = vignetteAlpha)),
                        center = Offset(size.width * 0.5f, size.height * 0.5f),
                        radius = size.maxDimension * 0.72f
                    )
                )
            }
        }
    }
    }
}

private fun triggerMineExplosionVibration(context: Context) {
    runCatching {
        val timings = longArrayOf(0L, 65L, 35L, 110L)
        val amplitudes = intArrayOf(0, 255, 0, 185)
        val effect = VibrationEffect.createWaveform(timings, amplitudes, -1)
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
private fun MinesweeperStatsBar(
    minesRemaining: Int,
    elapsedSeconds: Int,
    bestTimeSec: Int,
    palette: MinesweeperThemePalette
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.cardBg)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Flag, null, tint = palette.flagColor, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = minesRemaining.toString(),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Timer, null, tint = palette.accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = formatMsSeconds(elapsedSeconds),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = palette.accent
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.EmojiEvents, null, tint = Color(0xFFF5C518), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = if (bestTimeSec >= 0) formatMsSeconds(bestTimeSec) else "--:--",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textMuted
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MinesweeperBoard(
    cells: List<List<MineCell>>,
    boardVersion: Int,
    status: MinesweeperStatus,
    palette: MinesweeperThemePalette,
    explosionEvent: MineExplosionEvent? = null,
    explosionProgress: Float = 1f,
    inHitStop: Boolean = false,
    modifier: Modifier = Modifier,
    onTapCell: (Int, Int) -> Unit,
    onLongPressCell: (Int, Int) -> Unit
) {
    @Suppress("UNUSED_VARIABLE")
    val version = boardVersion
    val rows = cells.size
    val cols = cells.firstOrNull()?.size ?: 0
    if (rows == 0 || cols == 0) return

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val boardPadding = 5.dp
        val gap = if (palette.isClassicBevel) 1.dp else 2.5.dp
        val usableW = (maxWidth - boardPadding * 2).coerceAtLeast(60.dp)
        val usableH = (maxHeight - boardPadding * 2).coerceAtLeast(60.dp)
        val cellSize = minOf(
            (usableW - gap * (cols - 1)) / cols,
            (usableH - gap * (rows - 1)) / rows
        )
        val cellCorner = if (palette.isClassicBevel) 0.dp else (cellSize * 0.22f).coerceIn(3.dp, 8.dp)
        val boardCorner = if (palette.isClassicBevel) 4.dp else 14.dp
        val numberSp = (cellSize.value * 0.56f).coerceIn(11f, 20f).sp
        val totalBoardW = boardPadding * 2 + cellSize * cols + gap * (cols - 1)
        val totalBoardH = boardPadding * 2 + cellSize * rows + gap * (rows - 1)

        Box(
            modifier = Modifier
                .size(width = totalBoardW, height = totalBoardH)
                .graphicsLayer {
                    if (explosionEvent != null && !inHitStop && explosionProgress < 0.58f) {
                        val decay = (1f - explosionProgress / 0.58f).let { it * it }
                        translationX = (sin(explosionProgress * 78f) * 14f + cos(explosionProgress * 43f) * 7f).dp.toPx() * decay
                        translationY = (cos(explosionProgress * 69f) * 12f + sin(explosionProgress * 37f) * 6f).dp.toPx() * decay
                        rotationZ = sin(explosionProgress * 54f) * 2.6f * decay
                        val punch = if (explosionProgress < 0.12f) (1f - explosionProgress / 0.12f) * 0.045f else 0f
                        scaleX = 1f + punch
                        scaleY = 1f + punch
                    }
                }
                .clip(RoundedCornerShape(boardCorner))
                .background(palette.boardBg)
                .border(1.5.dp, palette.boardBorder, RoundedCornerShape(boardCorner))
                .padding(boardPadding)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                for (r in 0 until rows) {
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        for (c in 0 until cols) {
                            val cell = cells[r][c]
                            val isWrongFlag = status == MinesweeperStatus.LOST && cell.isFlagged && !cell.isMine

                            val cellBg = when {
                                cell.isExploded -> Color(0xFFE63956)
                                cell.isRevealed -> palette.openCellBg
                                isWrongFlag -> Color(0xFFE63956).copy(alpha = 0.28f)
                                else -> palette.closedCellBg
                            }
                            val cellBorder = when {
                                cell.isExploded -> Color.White.copy(alpha = 0.7f)
                                cell.isRevealed -> palette.openBorder
                                cell.isFlagged -> palette.flagColor.copy(alpha = 0.75f)
                                else -> palette.closedBorder
                            }

                            val classicBevelMod = if (palette.isClassicBevel && !cell.isRevealed && !cell.isExploded) {
                                Modifier.drawBehind {
                                    val b = 2.dp.toPx()
                                    val w = size.width
                                    val h = size.height
                                    val lightPath = Path().apply {
                                        moveTo(0f, 0f); lineTo(w, 0f); lineTo(w - b, b); lineTo(b, b)
                                        lineTo(b, h - b); lineTo(0f, h); close()
                                    }
                                    drawPath(lightPath, Color.White.copy(alpha = 0.85f))
                                    val darkPath = Path().apply {
                                        moveTo(w, 0f); lineTo(w, h); lineTo(0f, h); lineTo(b, h - b)
                                        lineTo(w - b, h - b); lineTo(w - b, b); close()
                                    }
                                    drawPath(darkPath, Color(0xFF7B7B7B))
                                }
                            } else Modifier

                            Box(
                                modifier = Modifier
                                    .size(cellSize)
                                    .clip(RoundedCornerShape(cellCorner))
                                    .background(cellBg)
                                    .then(classicBevelMod)
                                    .then(
                                        if (palette.isClassicBevel && !cell.isRevealed && !cell.isExploded) Modifier
                                        else Modifier.border(
                                            width = if (palette.isNeonGlow && !cell.isRevealed) 1.dp else 0.8.dp,
                                            color = cellBorder,
                                            shape = RoundedCornerShape(cellCorner)
                                        )
                                    )
                                    // аккорд мышью: средняя кнопка или левая вместе с правой на открытой цифре
                                    .testTag("mine-$r-$c")
                                    .mouseChord(enabled = cell.isRevealed) { onLongPressCell(r, c) }
                                    .combinedClickable(
                                        onClick = { onTapCell(r, c) },
                                        onLongClick = { onLongPressCell(r, c) }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                when {
                                    cell.isRevealed && cell.isMine -> {
                                        MineVectorIcon(
                                            size = cellSize * 0.62f,
                                            color = if (cell.isExploded) Color.White else palette.mineColor
                                        )
                                    }

                                    cell.isRevealed && cell.adjacentMines > 0 -> {
                                        Text(
                                            text = cell.adjacentMines.toString(),
                                            fontSize = numberSp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = palette.colorForNumber(cell.adjacentMines)
                                        )
                                    }

                                    cell.isFlagged -> {
                                        Icon(
                                            imageVector = Icons.Rounded.Flag,
                                            contentDescription = "Флаг",
                                            modifier = Modifier.size(cellSize * 0.58f),
                                            tint = palette.flagColor
                                        )
                                        if (isWrongFlag) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = null,
                                                modifier = Modifier.size(cellSize * 0.72f),
                                                tint = Color.White.copy(alpha = 0.9f)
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

        // Необрезанный слой взрыва: кратер, огненный шар, двойная ударная волна и осколки
        if (explosionEvent != null && (inHitStop || explosionProgress < 1f)) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cellPx = cellSize.toPx()
                    val gapPx = gap.toPx()
                    val padPx = boardPadding.toPx()
                    val boardPxW = totalBoardW.toPx()
                    val boardPxH = totalBoardH.toPx()
                    val boardOriginX = (size.width - boardPxW) * 0.5f
                    val boardOriginY = (size.height - boardPxH) * 0.5f
                    val epicX = boardOriginX + padPx + explosionEvent.col * (cellPx + gapPx) + cellPx * 0.5f
                    val epicY = boardOriginY + padPx + explosionEvent.row * (cellPx + gapPx) + cellPx * 0.5f
                    val epic = Offset(epicX, epicY)

                    if (inHitStop) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.White, Color(0xFFFFD54F), Color(0xFFFF3D00).copy(alpha = 0.65f), Color.Transparent),
                                center = epic,
                                radius = cellPx * 1.6f
                            ),
                            radius = cellPx * 1.6f,
                            center = epic
                        )
                    } else {
                        val p = explosionProgress.coerceIn(0f, 1f)
                        val inv = 1f - p
                        val easeOut = 1f - inv * inv * inv

                        // Тлеющий кратер на месте подрыва
                        val craterAlpha = (1f - p * 0.68f) * 0.72f
                        val craterR = cellPx * (1.7f + 0.5f * easeOut)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0xFFFF3D00).copy(alpha = craterAlpha), Color(0xFFE63956).copy(alpha = craterAlpha * 0.4f), Color.Transparent),
                                center = epic,
                                radius = craterR
                            ),
                            radius = craterR,
                            center = epic
                        )

                        // Раскалённое ядро огненного шара
                        if (p < 0.42f) {
                            val coreP = (p / 0.42f).coerceIn(0f, 1f)
                            val coreR = cellPx * (0.65f + 1.85f * sin(coreP * PI).toFloat())
                            val coreA = 1f - coreP * coreP
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = coreA),
                                        Color(0xFFFFEA00).copy(alpha = coreA * 0.90f),
                                        Color(0xFFFF6D00).copy(alpha = coreA * 0.55f),
                                        Color.Transparent
                                    ),
                                    center = epic,
                                    radius = coreR.coerceAtLeast(2f)
                                ),
                                radius = coreR.coerceAtLeast(2f),
                                center = epic
                            )
                        }

                        // Быстрая первичная ударная волна
                        if (p < 0.46f) {
                            val w1P = (p / 0.46f).coerceIn(0f, 1f)
                            val w1Ease = 1f - (1f - w1P) * (1f - w1P)
                            val w1R = cellPx * (0.35f + 5.2f * w1Ease)
                            drawCircle(
                                color = Color(0xFFFFF59D).copy(alpha = (1f - w1P) * 0.92f),
                                radius = w1R,
                                center = epic,
                                style = Stroke(width = (5.5f * (1f - w1P) + 1.5f).dp.toPx())
                            )
                        }

                        // Тяжёлая вторичная ударная волна
                        if (p in 0.05f..0.72f) {
                            val w2P = ((p - 0.05f) / 0.67f).coerceIn(0f, 1f)
                            val w2Ease = 1f - (1f - w2P) * (1f - w2P) * (1f - w2P)
                            val w2R = cellPx * (0.4f + 7.0f * w2Ease)
                            drawCircle(
                                color = Color(0xFFFF5722).copy(alpha = (1f - w2P) * 0.78f),
                                radius = w2R,
                                center = epic,
                                style = Stroke(width = (7.5f * (1f - w2P) + 1.2f).dp.toPx())
                            )
                        }

                        // 30 разлетающихся огненных искр и осколков
                        val partAlpha = (1f - ((p - 0.35f) / 0.65f).coerceIn(0f, 1f))
                        for (pt in explosionEvent.particles) {
                            val dist = pt.speedCells * cellPx * easeOut
                            val px = epicX + cos(pt.angleRad.toDouble()).toFloat() * dist
                            val py = epicY + sin(pt.angleRad.toDouble()).toFloat() * dist + cellPx * 0.55f * p * p
                            if (pt.isSpark) {
                                val tailDist = (dist - cellPx * 0.55f * (1f - p)).coerceAtLeast(0f)
                                val tx = epicX + cos(pt.angleRad.toDouble()).toFloat() * tailDist
                                val ty = epicY + sin(pt.angleRad.toDouble()).toFloat() * tailDist + cellPx * 0.55f * p * p
                                drawLine(
                                    color = pt.color.copy(alpha = partAlpha),
                                    start = Offset(tx, ty),
                                    end = Offset(px, py),
                                    strokeWidth = (pt.sizeDp * (0.4f + 0.6f * partAlpha)).dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            } else {
                                val sPx = (pt.sizeDp * (0.35f + 0.65f * partAlpha)).dp.toPx()
                                drawRect(
                                    color = pt.color.copy(alpha = partAlpha * 0.92f),
                                    topLeft = Offset(px - sPx * 0.5f, py - sPx * 0.5f),
                                    size = Size(sPx, sPx)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

@Composable
private fun MineVectorIcon(size: Dp, color: Color) {
    Canvas(modifier = Modifier.size(size)) {
        val cx = this.size.width * 0.5f
        val cy = this.size.height * 0.5f
        val bodyR = this.size.minDimension * 0.30f
        val spikeR = this.size.minDimension * 0.46f
        val strokeW = (this.size.minDimension * 0.11f).coerceAtLeast(1.5f)

        for (i in 0 until 8) {
            val angle = i * (PI / 4.0)
            val ex = cx + (cos(angle) * spikeR).toFloat()
            val ey = cy + (sin(angle) * spikeR).toFloat()
            drawLine(color, Offset(cx, cy), Offset(ex, ey), strokeW, StrokeCap.Round)
        }
        drawCircle(color = color, radius = bodyR, center = Offset(cx, cy))
        drawCircle(
            color = Color.White.copy(alpha = 0.7f),
            radius = bodyR * 0.28f,
            center = Offset(cx - bodyR * 0.30f, cy - bodyR * 0.30f)
        )
    }
}

private fun formatMsSeconds(totalSeconds: Int): String {
    val s = totalSeconds.coerceAtLeast(0)
    return "%02d:%02d".format(s / 60, s % 60)
}

