package com.myplayer.app

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.*

private const val GO_PREFS = "baka_comm_go_prefs"
private const val GO_SIZE = 9
private const val GO_CELLS = GO_SIZE * GO_SIZE
internal const val GO_PASS = -1
internal const val GO_BLACK = 1
internal const val GO_WHITE = 2
private const val GO_KOMI = 7.5

private val goNeighbors = Array(GO_CELLS) { i ->
    buildList {
        if (i >= GO_SIZE) add(i - GO_SIZE)
        if (i < GO_CELLS - GO_SIZE) add(i + GO_SIZE)
        if (i % GO_SIZE != 0) add(i - 1)
        if (i % GO_SIZE != GO_SIZE - 1) add(i + 1)
    }.toIntArray()
}

private data class GoChain(val points: List<Int>, val liberties: Int, val border: Int)

// A flood fill works for both stones and vacant regions. Border is a bit mask.
private fun goChain(board: IntArray, start: Int): GoChain {
    val found = BooleanArray(GO_CELLS)
    val queue = arrayListOf(start)
    found[start] = true
    var liberties = 0
    var border = 0
    var head = 0
    while (head < queue.size) {
        for (n in goNeighbors[queue[head++]]) {
            if (found[n]) continue
            found[n] = true
            when (board[n]) {
                board[start] -> queue.add(n)
                0 -> liberties++
                else -> border = border or board[n]
            }
        }
    }
    return GoChain(queue, liberties, border)
}

private data class GoMove(val board: IntArray, val taken: Int, val liberties: Int)

private fun goMove(board: IntArray, at: Int, color: Int): GoMove? {
    if (at !in board.indices || board[at] != 0) return null
    val next = board.copyOf()
    next[at] = color
    var taken = 0
    for (n in goNeighbors[at]) {
        if (next[n] != 3 - color) continue
        val chain = goChain(next, n)
        if (chain.liberties == 0) {
            for (p in chain.points) next[p] = 0
            taken += chain.points.size
        }
    }
    val own = goChain(next, at)
    return if (own.liberties == 0) null else GoMove(next, taken, own.liberties)
}

private data class GoArea(val black: Int, val white: Double, val owner: IntArray) {
    val label get() = "Чёрные  $black   ·   Белые  " + white.toString().replace('.', ',')
}

private fun goArea(board: IntArray): GoArea {
    val owner = board.copyOf()
    val seen = BooleanArray(GO_CELLS)
    for (i in board.indices) {
        if (board[i] != 0 || seen[i]) continue
        val region = goChain(board, i)
        for (p in region.points) {
            seen[p] = true
            if (region.border == GO_BLACK || region.border == GO_WHITE) owner[p] = region.border
        }
    }
    return GoArea(owner.count { it == GO_BLACK }, owner.count { it == GO_WHITE } + GO_KOMI, owner)
}

private fun goKey(board: IntArray) = String(CharArray(GO_CELLS) { board[it].toChar() })

// White prefers captures, escapes from atari and pressure on nearby chains.
private fun goChoose(board: IntArray, history: Set<String>, passed: Boolean): Int {
    val area = goArea(board)
    var choice = GO_PASS
    var best = if (passed && area.owner.count { it == 0 } <= 4 && area.white > area.black) 5.0 else 0.0
    for (i in board.indices) {
        if (board[i] != 0) continue
        val move = goMove(board, i, GO_WHITE) ?: continue
        if (goKey(move.board) in history) continue
        var value = move.taken * 22.0
        val checked = BooleanArray(GO_CELLS)
        for (n in goNeighbors[i]) {
            if (board[n] == 0 || checked[n]) continue
            val group = goChain(board, n)
            for (p in group.points) checked[p] = true
            if (board[n] == GO_WHITE && group.liberties == 1 && move.liberties > 1)
                value += 13.0 * group.points.size
            if (board[n] == GO_BLACK && group.liberties == 2) value += 5.0
        }
        if (move.liberties == 1 && move.taken == 0) continue
        val x = i % GO_SIZE
        val y = i / GO_SIZE
        val edge = min(min(x, 8 - x), min(y, 8 - y))
        if (area.owner[i] == GO_WHITE && board.any { it == GO_BLACK }) value -= 11.0
        if (area.owner[i] == GO_BLACK && move.taken == 0 && board.any { it == GO_WHITE }) value -= 9.0
        value += min(move.liberties, 4) * .55 + if (edge == 2) 1.8 else if (edge == 0) -.7 else .4
        value += goNeighbors[i].count { board[it] == GO_BLACK } * .6
        value += kotlin.random.Random.nextDouble() * .65
        if (value > best) {
            best = value
            choice = i
        }
    }
    return choice
}

internal enum class GoPhase { READY, RUNNING, PAUSED, REVIEW, OVER }

internal class GoMatch(best: Int) {
    var phase by mutableStateOf(GoPhase.READY)
    var solo by mutableStateOf(true)
    var board by mutableStateOf(IntArray(GO_CELLS))
    var turn by mutableIntStateOf(GO_BLACK)
    var last by mutableIntStateOf(GO_PASS)
    var selected by mutableIntStateOf(GO_PASS)
    /** Пересечение под курсором (Desktop): камень-призрак виден до клика. */
    var hover by mutableIntStateOf(GO_PASS)
    var moves by mutableIntStateOf(0)
    var passes by mutableIntStateOf(0)
    var blackTakes by mutableIntStateOf(0)
    var whiteTakes by mutableIntStateOf(0)
    var record by mutableIntStateOf(best)
    var note by mutableStateOf("")
    var dead by mutableStateOf(emptySet<Int>())
    var progress by mutableFloatStateOf(1f)
    val history = hashSetOf(goKey(board))
    val botTurn get() = solo && turn == GO_WHITE
    val playing get() = phase == GoPhase.RUNNING && !botTurn
    val scoredBoard get() = if (dead.isEmpty()) board else board.copyOf().also { b ->
        for (i in dead) b[i] = 0
    }

    fun reset() {
        board = IntArray(GO_CELLS)
        history.clear()
        history.add(goKey(board))
        last = GO_PASS
        selected = GO_PASS
        hover = GO_PASS
        moves = 0
        passes = 0
        blackTakes = 0
        whiteTakes = 0
        turn = GO_BLACK
        note = ""
        dead = emptySet()
        progress = 1f
        phase = GoPhase.READY
    }

    fun pause() {
        if (phase == GoPhase.RUNNING) phase = GoPhase.PAUSED
    }

    fun select(i: Int) {
        if (phase == GoPhase.REVIEW && board[i] != 0) {
            val group = goChain(board, i).points
            dead = if (i in dead) dead - group.toSet() else dead + group
            return
        }
        if (!playing) return
        selected = GO_PASS
        note = ""
        if (board[i] != 0) {
            note = "Здесь уже стоит камень"
            return
        }
        val move = goMove(board, i, turn)
        if (move == null) note = "У группы не останется свободных точек"
        else if (goKey(move.board) in history) note = "Суперко: повтор позиции запрещён"
        else selected = i
    }

    fun play(i: Int): Boolean {
        if (phase != GoPhase.RUNNING) return false
        if (i == GO_PASS) {
            passes++
            note = if (turn == GO_BLACK) "Чёрные пасуют" else "Белые пасуют"
        } else {
            val move = goMove(board, i, turn) ?: return false
            if (!history.add(goKey(move.board))) return false
            board = move.board
            passes = 0
            if (turn == GO_BLACK) blackTakes += move.taken else whiteTakes += move.taken
            note = if (move.taken > 0) "Снято камней: ${move.taken}" else ""
        }
        last = i
        progress = if (i == GO_PASS) 1f else 0f
        selected = GO_PASS
        moves++
        turn = 3 - turn
        if (passes == 2) {
            if (solo) finish() else phase = GoPhase.REVIEW
        }
        return true
    }

    fun resumePlay() {
        passes = 0
        dead = emptySet()
        note = ""
        phase = GoPhase.RUNNING
    }

    fun finish() {
        val area = goArea(scoredBoard)
        if (solo && area.black > area.white) record = max(record, area.black)
        phase = GoPhase.OVER
    }
}


private val goCyan = Color(0xFF00F2EA)
private val goMagenta = Color(0xFFFF0050)
private val goCardBlack = Color(0xFF0A0A0C)

private data class GoColors(
    val screenBg: Color, val field: Color, val card: Color, val ink: Color,
    val accent: Color, val secondary: Color, val border: Color,
    val neon: Boolean, val simple: Boolean, val isGlitch: Boolean
) {
    val classic = !neon && !simple
    val onAccent = if (accent.luminance() > 0.52f) Color.Black else Color.White
}

private fun goPalette(
    appTheme: AppTheme, gameTheme: GameTheme, secondary: AppTheme,
    amoledBlack: Boolean, vividTheme: Boolean, isGlitch: Boolean
): GoColors {
    val scheme = appThemeColorScheme(appTheme, amoledBlack, vividTheme)
    val neon = gameTheme == GameTheme.NEON
    val simple = gameTheme == GameTheme.SIMPLE
    val dark = neon || amoledBlack || !appTheme.isLight
    val base = if (neon && appTheme.isLight)
        appThemeColorScheme(appTheme, amoledBlack = true, vividTheme = vividTheme) else scheme
    val bg = when {
        amoledBlack -> Color.Black
        neon -> lerp(base.background, Color.Black, .35f)
        else -> base.background
    }
    val card = if (amoledBlack) goCardBlack else base.surface
    val field = when {
        amoledBlack -> goCardBlack
        neon -> lerp(bg, base.primary, .045f)
        simple -> base.surface
        else -> lerp(base.surface, base.surfaceVariant, .42f)
    }
    fun visible(raw: Color): Color {
        val surface = field.luminance()
        var color = raw
        repeat(10) {
            val value = color.luminance()
            if ((max(value, surface) + .05f) / (min(value, surface) + .05f) >= 3f) return color
            color = lerp(color, base.onBackground, .18f)
        }
        return base.onBackground
    }
    val other = when {
        isGlitch && secondary == AppTheme.GLITCH -> if (neon || simple) goCyan else goMagenta
        dark && secondary.isLight -> appThemeColorScheme(secondary, true, vividTheme).primary
        !dark && (secondary == AppTheme.DARK || secondary == AppTheme.GLITCH) -> base.onBackground
        else -> appThemeColorScheme(secondary, false, vividTheme).primary
    }
    val accent = visible(base.primary)
    val border = if (neon) accent else lerp(base.surfaceVariant, accent, if (simple) .22f else .56f)
    return GoColors(bg, field, card, base.onBackground, accent, visible(other), border, neon, simple, isGlitch)
}

/** Текущая партия: проверке нужно заглянуть в игру снаружи. */
internal object GoSession {
    @Volatile
    var game: GoMatch? = null
}

@Composable
fun CommunityGoScreen(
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
    val prefs = remember(context) { context.getSharedPreferences(GO_PREFS, Context.MODE_PRIVATE) }
    val game = remember { GoMatch(prefs.getInt("best", 0)) }
    DisposableEffect(game) {
        GoSession.game = game
        onDispose { if (GoSession.game === game) GoSession.game = null }
    }
    // Desktop: призрак камня под курсором, клик сразу ставит камень
    val keyboardControl = AppPlatform.current.handlesGameKeys
    val vividTheme = LocalIsVividTheme.current
    val isGlitch = LocalIsGlitchTheme.current
    val colors = remember(appTheme, gameTheme, gameSecondaryTheme, amoledBlack, vividTheme, isGlitch) {
        goPalette(appTheme, gameTheme, gameSecondaryTheme, amoledBlack, vividTheme, isGlitch)
    }
    val owner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    fun save() { prefs.edit().putInt("best", game.record).apply() }
    fun tap() { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    DisposableEffect(owner, game) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                game.pause()
                save()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            game.pause()
            save()
        }
    }
    val running = game.phase == GoPhase.RUNNING
    val paused = game.phase == GoPhase.PAUSED
    val ready = game.phase == GoPhase.READY
    val review = game.phase == GoPhase.REVIEW
    val over = game.phase == GoPhase.OVER
    val area = remember(game.board, game.dead) { goArea(game.scoredBoard) }
    val version = game.moves
    LaunchedEffect(game.phase, version, game.solo) {
        if (!running) return@LaunchedEffect
        val thinking = game.botTurn
        if (!thinking && game.progress >= 1f) return@LaunchedEffect
        var lastFrame = withFrameNanos { it }
        var elapsed = 0f
        while (game.phase == GoPhase.RUNNING && game.moves == version &&
            (game.progress < 1f || (thinking && elapsed < .48f))) {
            val now = withFrameNanos { it }
            val rawDt = (now - lastFrame) / 1_000_000_000f
            val dt = rawDt.coerceIn(0f, .05f)
            lastFrame = now
            elapsed += dt
            game.progress = min(1f, game.progress + dt / .16f)
        }
        if (thinking && game.phase == GoPhase.RUNNING && game.moves == version) {
            val snapshot = game.board
            val visited = game.history.toSet()
            val passed = game.passes > 0
            val response = withContext(Dispatchers.Default) { goChoose(snapshot, visited, passed) }
            if (game.phase == GoPhase.RUNNING && game.botTurn && game.board === snapshot && game.moves == version) {
                game.play(response)
                tap()
                save()
            }
        }
    }
    fun submit(point: Int) {
        if (game.playing && game.play(point)) {
            tap()
            if (game.phase == GoPhase.OVER) save()
        }
    }
    val showPanel = ready || paused || over
    val score = area.label


    val boardShape = RoundedCornerShape(22.dp)
    val keyShape = RoundedCornerShape(17.dp)
    val buttonColors = ButtonDefaults.buttonColors(
        containerColor = colors.accent, contentColor = colors.onAccent,
        disabledContainerColor = colors.ink.copy(alpha = .12f),
        disabledContentColor = colors.ink.copy(alpha = .55f)
    )
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .gameKeys { event ->
                when {
                    // на заставке и на паузе Enter — главная кнопка
                    event.pressed(Key.Enter) && (game.phase == GoPhase.READY || game.phase == GoPhase.PAUSED) -> {
                        tap()
                        if (game.phase == GoPhase.READY) {
                            game.solo = true
                            game.phase = GoPhase.RUNNING
                        } else game.phase = GoPhase.RUNNING
                        true
                    }
                    else -> false
                }
            },
        color = colors.screenBg
    ) {
        val current = if (game.turn == GO_BLACK) "чёрных" else "белых"
        val heading = when {
            ready -> "Доска 9 × 9"
            review -> "Подсчёт площади"
            over -> if (area.black > area.white) "Чёрные победили" else "Белые победили"
            paused -> "Пауза"
            game.botTurn -> "Бот думает…"
            else -> "Ход $current"
        }
        var inspect by remember(game.phase) { mutableStateOf(false) }
        val panel = showPanel && !inspect
        AdaptiveGameScaffold(
            playfieldAspectRatio = 1f,
            contentPadding = PaddingValues(horizontal = 10.dp),
            top = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Close, "Закрыть", tint = colors.ink)
                    }
                    Column(Modifier.weight(1f)) {
                        ChromaticGlitchText(text = "Го · 9×9", enabled = isGlitch, color = colors.ink, fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (currentTrack != null) Icon(Icons.Rounded.MusicNote, null, Modifier.size(13.dp), colors.accent)
                            Text(currentTrack?.title ?: "от Codex", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall, color = colors.ink.copy(alpha = .72f))
                        }
                    }
                    if (currentTrack != null) {
                        IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(36.dp)) {
                            Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Музыка", tint = colors.accent)
                        }
                        IconButton(onClick = onSkipNext, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.SkipNext, "Следующий трек", tint = colors.ink)
                        }
                    }
                    GameMenuIconButton(
                        currentTheme = gameTheme,
                        currentSecondaryTheme = gameSecondaryTheme,
                        amoledBlack = amoledBlack,
                        onSelectTheme = onSelectGameTheme,
                        onSelectSecondaryTheme = onSelectGameSecondaryTheme,
                        tint = colors.accent,
                        onRestart = { tap(); save(); game.reset() },
                        restartLabel = "Новая партия",
                        onMenuOpened = {
                            if (running) {
                                game.pause()
                                save()
                            }
                        },
                        isPaused = paused,
                        onResume = { game.phase = GoPhase.RUNNING }
                    )
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(heading, color = colors.ink, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f))
                    Text(if (over || review) "Ходов  ${game.moves}" else "Снято   ● ${game.blackTakes}   ○ ${game.whiteTakes}",
                        color = colors.ink, style = MaterialTheme.typography.labelLarge)
                }
            },
            controls = {
                val hint = when {
                    review -> "Отметьте мёртвые группы касанием. Если не согласны, продолжите игру."
                    over && inspect -> "Квадраты отмечают территорию. Белые получили 7,5 очка коми."
                    over -> "Площадь — камни и территория. У белых учтены 7,5 очка коми."
                    ready || paused -> "Два паса подряд завершают игру. В партии с ботом снимите спорные группы до паса."
                    game.selected >= 0 -> "Выбрано " + "ABCDEFGHJ"[game.selected % 9] + (9 - game.selected / 9) + " · подтвердите ход"
                    game.note.isNotEmpty() -> game.note
                    game.botTurn -> "Белые выбирают ход"
                    else -> if (keyboardControl) "Кликните по пересечению — камень встанет, как призрак под курсором"
                    else "Коснитесь пересечения и нажмите «Ход»"
                }
                Text(hint, Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 7.dp),
                    color = colors.ink, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                if (running || review || inspect) {
                    if (review || inspect) Text(score, Modifier.fillMaxWidth(), color = colors.ink,
                        textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!inspect) OutlinedButton(onClick = {
                            if (review) game.resumePlay() else submit(GO_PASS)
                        }, enabled = review || game.playing, shape = keyShape,
                            modifier = Modifier.weight(1f).height(48.dp)) {
                            Text(if (review) "Доиграть" else "Пас", color = colors.ink.copy(alpha = if (review || game.playing) 1f else .45f))
                        }
                        val enabled = inspect || review || (game.playing && game.selected >= 0)
                        Button(onClick = {
                            when {
                                inspect -> inspect = false
                                review -> { game.finish(); save(); tap() }
                                game.selected >= 0 -> submit(game.selected)
                            }
                        }, enabled = enabled, shape = keyShape, colors = buttonColors,
                            modifier = Modifier.weight(1f).height(48.dp)
                                .chromaticSplitShape(enabled = isGlitch && enabled, shape = keyShape)) {
                            Text(when {
                                inspect -> "Итог партии"
                                review -> "Итог"
                                else -> "Ход"
                            })
                        }
                    }
                }
            }
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val input = if (running || review) Modifier.pointerInput(game, version, game.phase, keyboardControl) {
                    fun cellAt(at: Offset): Int {
                        val step = min(size.width, size.height) / 9.4f
                        val x = ((at.x - size.width / 2f) / step + 4f).roundToInt()
                        val y = ((at.y - size.height / 2f) / step + 4f).roundToInt()
                        return if (x in 0..8 && y in 0..8) y * GO_SIZE + x else GO_PASS
                    }
                    if (keyboardControl) {
                        // курсор показывает камень заранее; клик ставит его
                        awaitPointerEventScope {
                            var pressed: PointerId? = null
                            var down = Offset.Zero
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull()
                                if (change != null) when (event.type) {
                                    // курсор может въехать в поле уже снаружи — тогда событие Enter, а не Move
                                    PointerEventType.Move, PointerEventType.Enter -> game.hover = cellAt(change.position)
                                    PointerEventType.Press -> {
                                        pressed = change.id
                                        down = change.position
                                    }
                                    PointerEventType.Release -> if (change.id == pressed) {
                                        pressed = null
                                        val cell = cellAt(change.position)
                                        val still = (change.position - down).getDistance() < viewConfiguration.touchSlop
                                        if (cell >= 0 && still && (game.playing || game.phase == GoPhase.REVIEW)) {
                                            // призрак под курсором и был превью: клик сразу ставит камень,
                                            // запретную точку объясняет select()
                                            game.select(cell)
                                            if (game.playing) submit(cell) else tap()
                                        }
                                    }
                                    PointerEventType.Exit -> game.hover = GO_PASS
                                }
                            }
                        }
                    } else {
                        detectTapGestures { point ->
                            val step = min(size.width, size.height) / 9.4f
                            val x = ((point.x - size.width / 2f) / step + 4f).roundToInt()
                            val y = ((point.y - size.height / 2f) / step + 4f).roundToInt()
                            if (x in 0..8 && y in 0..8 && (game.playing || game.phase == GoPhase.REVIEW)) {
                                game.select(y * GO_SIZE + x)
                                tap()
                            }
                        }
                    }
                } else Modifier
                Canvas(Modifier.aspectRatio(1f)
                    .chromaticSplitShape(enabled = isGlitch, shape = boardShape)
                    .clip(boardShape).background(colors.field)
                    .border(if (colors.neon) 1.5.dp else 1.dp, colors.border, boardShape)
                    .then(input).testTag("go-board")) {
                    drawGoBoard(game, colors, if (review || over) area else null)
                }
                if (panel) {
                    Column(Modifier.padding(10.dp).widthIn(max = 340.dp)
                        .chromaticSplitShape(enabled = isGlitch, shape = keyShape)
                        .clip(keyShape).background(colors.card.copy(alpha = .96f))
                        .border(1.dp, colors.border, keyShape)
                        .verticalScroll(rememberScrollState()).padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        ChromaticGlitchText(text = if (ready) "Го · 9×9" else heading, enabled = isGlitch,
                            color = colors.ink, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(if (paused) "Площадь сейчас · $score" else score,
                            color = colors.ink, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                        Text("Рекорд за чёрных против бота: ${game.record}", color = colors.ink.copy(alpha = .8f),
                            style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                        if (!over) {
                            Text(if (ready) "Ставьте камни на пересечения. Окружите группу со всех сторон по линиям, чтобы снять её."
                                else "Очки дают камни на доске и окружённые пустые точки. Белым добавляется 7,5 очка. Пленные отдельно не считаются.",
                                color = colors.ink, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                        }
                        Button(onClick = {
                            tap()
                            when {
                                ready -> { game.solo = true; game.phase = GoPhase.RUNNING }
                                paused -> game.phase = GoPhase.RUNNING
                                else -> game.reset()
                            }
                        }, colors = buttonColors, shape = keyShape, modifier = Modifier.fillMaxWidth()
                            .chromaticSplitShape(enabled = isGlitch, shape = keyShape)) {
                            Text(if (ready) "С ботом · вы за чёрных" else if (paused) "Продолжить" else "Новая партия")
                        }
                        if (!paused) OutlinedButton(onClick = {
                            tap()
                            if (ready) { game.solo = false; game.phase = GoPhase.RUNNING }
                            else inspect = true
                        }, shape = keyShape, modifier = Modifier.fillMaxWidth()) {
                            Text(if (ready) "Вдвоём на одном экране" else "Разбор доски", color = colors.ink)
                        }
                    }
                }
            }
        }
    }
}

private val goStars = intArrayOf(20, 24, 40, 56, 60)

private fun DrawScope.drawGoBoard(game: GoMatch, c: GoColors, area: GoArea?) {
    val step = size.minDimension / 9.4f
    val origin = center - Offset(4f * step, 4f * step)
    fun point(i: Int) = origin + Offset((i % 9) * step, (i / 9) * step)
    val line = if (c.neon) c.accent else c.ink
    val black = lerp(Color.Black, c.accent, .12f)
    val white = lerp(Color.White, c.secondary, .09f)
    val edge = step * .036f
    if (c.classic) {
        val a = origin - Offset(.45f, .45f) * step
        val b = point(80) + Offset(.45f, .45f) * step
        drawLine(Color.White.copy(alpha = .32f), a, Offset(b.x, a.y), edge)
        drawLine(Color.White.copy(alpha = .32f), a, Offset(a.x, b.y), edge)
        drawLine(Color.Black.copy(alpha = .4f), b, Offset(b.x, a.y), edge)
        drawLine(Color.Black.copy(alpha = .4f), b, Offset(a.x, b.y), edge)
    }
    for (i in 0..8) {
        val w = if (i == 0 || i == 8) edge * 1.4f else edge * .72f
        val grid = line.copy(alpha = if (c.neon) .57f else .42f)
        if (c.neon) {
            drawLine(line.copy(alpha = .09f), point(i), point(72+i), w*5)
            drawLine(line.copy(alpha = .09f), point(9*i), point(9*i+8), w*5)
        }
        drawLine(grid, point(i), point(72+i), w)
        drawLine(grid, point(9*i), point(9*i+8), w)
    }
    for (i in goStars) drawCircle(line, step * .082f, point(i))
    for (i in game.board.indices) {
        val p = point(i)
        val hovered = game.hover == i && game.selected != i && game.board[i] == 0 && game.playing
        val preview = game.selected == i || hovered
        val stone = if (preview) game.turn else game.board[i]
        val removed = i in game.dead
        if (stone != 0) {
            val dark = stone == GO_BLACK
            val face = if (dark) black else white
            val opposite = if (dark) white else black
            val tint = if (dark) c.accent else c.secondary
            val radius = step * .437f * if (i == game.last) (.65f + .35f * game.progress) else 1f
            val alpha = if (removed) .24f else if (game.selected == i) .61f else if (hovered) .36f else 1f
            if (c.neon) {
                drawCircle(tint.copy(alpha = .09f), radius * 1.34f, p)
                drawCircle(tint.copy(alpha = .22f), radius * 1.15f, p)
            }
            if (c.classic) drawCircle(Color.Black.copy(alpha = .3f * alpha), radius, p + Offset(.05f,.08f)*step)
            if (c.isGlitch && (i == game.last || preview)) {
                drawCircle(goCyan.copy(alpha = .8f), radius + edge, p + Offset(-3f,-1f))
                drawCircle(goMagenta.copy(alpha = .8f), radius + edge, p + Offset(3f,1f))
            }
            drawCircle(if (c.isGlitch && i == game.last) Color.White else tint.copy(alpha = alpha), radius + edge, p)
            drawCircle(face.copy(alpha = alpha), radius, p)
            if (c.classic) {
                drawArc(Color.White.copy(alpha = .46f * alpha), 195f, 85f, false,
                    p - Offset(radius,radius)*.84f, Size(radius*1.68f,radius*1.68f), style = Stroke(edge*1.5f))
                drawArc(Color.Black.copy(alpha = .34f * alpha), 25f, 70f, false,
                    p - Offset(radius,radius)*.86f, Size(radius*1.72f,radius*1.72f), style = Stroke(edge*1.4f))
            }
            if (!removed && (preview || i == game.last)) {
                drawCircle(opposite, radius * if (preview) .65f else .29f, p, style = Stroke(edge*1.6f))
            }
        }
        if (area != null && (removed || stone == 0) && area.owner[i] != 0) {
            val dark = area.owner[i] == GO_BLACK
            val d = step * .14f
            drawRect(if (dark) white else black, p - Offset(d,d), Size(d*2,d*2))
            drawRect(if (dark) black else white, p - Offset(d,d)*.78f, Size(d*1.56f,d*1.56f))
        }
    }
}


