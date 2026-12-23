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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.*

private const val BG_PREFS = "baka_comm_backgammon_prefs"
private const val BG_OFF = -1
private const val BG_NONE = -2
internal enum class BgPhase { READY, RUNNING, PAUSED, OVER }
internal data class BgStep(val from: Int, val to: Int, val die: Int)
internal data class BgUndo(val board: IntArray, val dice: List<Int>, val last: BgStep?)

// White moves from 24 to 1, black from 1 to 24. Slots 0 and 25 are bars.
private fun bgBar(side: Int) = if (side == 1) 25 else 0
private fun bgDistance(point: Int, side: Int) = if (side == 1) point else 25 - point
private fun bgStart() = IntArray(26).apply {
    this[24] = 2
    this[13] = 5
    this[8] = 3
    this[6] = 5
    for (p in intArrayOf(24,13,8,6)) this[25-p] = -this[p]
}

private fun bgOff(board: IntArray, side: Int): Int =
    15 - board.sumOf { (it * side).coerceAtLeast(0) }

private fun bgOptions(b: IntArray, side: Int, d: Int): List<BgStep> {
    val bar = bgBar(side)
    if (b[bar] != 0) {
        val dest = bar - side * d
        return if (b[dest] * side >= -1) listOf(BgStep(bar, dest, d)) else emptyList()
    }
    var far = 0
    for (p in 1..24) if (b[p] * side > 0) far = max(far, bgDistance(p, side))
    return buildList {
        for (p in 1..24) {
            if (b[p] * side <= 0) continue
            val dest = p - side * d
            if (dest in 1..24) {
                if (b[dest] * side >= -1) add(BgStep(p, dest, d))
            } else if (far <= 6 && (bgDistance(p, side) == d || bgDistance(p, side) == far)) {
                add(BgStep(p, BG_OFF, d))
            }
        }
    }
}

private fun bgApply(board: IntArray, side: Int, step: BgStep): IntArray {
    val b = board.copyOf()
    b[step.from] -= side
    if (step.to != BG_OFF) {
        if (b[step.to] == -side) {
            b[step.to] = 0
            b[bgBar(-side)] -= side
        }
        b[step.to] += side
    }
    return b
}

// Legal prefixes must permit the maximum number of moves, even on doubles.
private fun bgDepth(b: IntArray, side: Int, dice: List<Int>): Int {
    if (dice.isEmpty()) return 0
    var best = 0
    for (die in dice.distinct()) {
        val rest = dice - die
        for (step in bgOptions(b, side, die)) {
            val depth = 1 + bgDepth(bgApply(b, side, step), side, rest)
            if (depth == dice.size) return depth
            best = max(best, depth)
        }
    }
    return best
}

private fun bgLegal(b: IntArray, side: Int, dice: List<Int>): List<BgStep> {
    val result = mutableListOf<BgStep>()
    var best = 0
    for (d in dice.distinct().sortedDescending()) {
        val rest = dice - d
        for (move in bgOptions(b, side, d)) {
            val count = 1 + bgDepth(bgApply(b, side, move), side, rest)
            if (count > best) {
                result.clear()
                best = count
            }
            if (count == best && (best > 1 || result.isEmpty() || result.first().die == d)) result.add(move)
        }
    }
    return result
}

private fun bgBot(b: IntArray, side: Int, moves: List<BgStep>): BgStep =
    moves.maxBy { m ->
        val after = bgApply(b, side, m)
        var score = m.die * .55 + kotlin.random.Random.nextDouble()
        if (m.to == BG_OFF) score += 12.0
        else if (b[m.to] == -side) score += 8 + bgDistance(m.to, side) * .3
        for (i in 1..24) {
            val n = after[i] * side
            val distance = bgDistance(i, side)
            if (n >= 2) score += if (distance <= 6) 3.2 else 2.0
            if (n == 1 && (after[bgBar(-side)] != 0 || (1..12).any { d ->
                val origin = i - side * d
                origin in 1..24 && after[origin] * side < 0
            })) score -= 2.6
            if (n > 0 && distance > 18) score -= n * .8
        }
        score
    }

private fun bgDice(a: Int, b: Int) = if (a == b) List(4) { a } else listOf(a,b)
private fun bgRoll() = kotlin.random.Random.nextInt(1,7)

internal class BgMatch(best: Int) {
    var phase by mutableStateOf(BgPhase.READY)
    var solo by mutableStateOf(true)
    var board by mutableStateOf(bgStart())
    var side by mutableIntStateOf(1)
    var dice by mutableStateOf(emptyList<Int>())
    var thrown by mutableStateOf(emptyList<Int>())
    var legal by mutableStateOf(emptyList<BgStep>())
    var selected by mutableIntStateOf(BG_NONE)
    var chosen by mutableIntStateOf(0)
    var last by mutableStateOf<BgStep?>(null)
    /** Перетаскиваемая шашка (Desktop): курсор в координатах доски. */
    var drag by mutableStateOf<Offset?>(null)
    var turn by mutableIntStateOf(0)
    var revision by mutableIntStateOf(0)
    var record by mutableIntStateOf(best)
    var streak by mutableIntStateOf(0)
    var progress by mutableFloatStateOf(1f)
    private val undo = mutableListOf<BgUndo>()
    val bot get() = solo && side == -1
    val active get() = phase == BgPhase.RUNNING && !bot
    val canUndo get() = undo.isNotEmpty()
    val waiting get() = thrown.isEmpty()
    val options get() = if (chosen == 0) legal else legal.filter { it.die == chosen }

    fun pause() {
        drag = null
        if (phase == BgPhase.RUNNING) phase = BgPhase.PAUSED
    }

    fun reset() {
        if (solo && (phase == BgPhase.RUNNING || phase == BgPhase.PAUSED)) streak = 0
        phase = BgPhase.READY
        board = bgStart()
        turn = 0
        side = 1
        last = null
        undo.clear()
        thrown = emptyList()
        dice = emptyList()
        update()
    }

    fun start(onePlayer: Boolean) {
        reset()
        solo = onePlayer
        turn = 1
        val white = bgRoll()
        var black = bgRoll()
        while (black == white) black = bgRoll()
        side = if (white > black) 1 else -1
        phase = BgPhase.RUNNING
        thrown = listOf(white, black)
        dice = thrown
        update()
    }

    internal fun update() {
        chosen = 0
        legal = bgLegal(board, side, dice)
        selected = if (legal.isNotEmpty() && board[bgBar(side)] != 0) bgBar(side) else BG_NONE
        revision++
        progress = if (phase == BgPhase.RUNNING) 0f else 1f
    }

    fun roll() {
        if (phase != BgPhase.RUNNING || !waiting) return
        thrown = bgDice(bgRoll(), bgRoll())
        dice = thrown
        update()
    }

    fun endTurn() {
        if (phase != BgPhase.RUNNING || waiting || legal.isNotEmpty()) return
        undo.clear()
        turn++
        side = -side
        thrown = emptyList()
        dice = emptyList()
        update()
    }

    fun move(step: BgStep) {
        if (phase != BgPhase.RUNNING || step !in legal) return
        undo.add(BgUndo(board, dice, last))
        board = bgApply(board, side, step)
        last = step
        dice = dice - step.die
        if (bgOff(board, side) == 15) {
            phase = BgPhase.OVER
            if (solo) {
                streak = if (side == 1) streak + 1 else 0
                record = max(record, streak)
            }
        }
        update()
    }

    fun back() {
        if (!active || !canUndo) return
        val snapshot = undo.removeAt(undo.lastIndex)
        board = snapshot.board
        dice = snapshot.dice
        last = snapshot.last
        update()
    }

    fun chooseDie(d: Int) {
        if (!active || legal.none { it.die == d }) return
        chosen = if (chosen == d) 0 else d
        if (options.none { it.from == selected }) selected = BG_NONE
    }

    fun touch(p: Int) {
        if (!active) return
        val target = options.firstOrNull { it.from == selected && it.to == p }
        when {
            target != null -> move(target)
            options.any { it.from == p } -> selected = if (selected == p && p in 1..24) BG_NONE else p
            board[bgBar(side)] == 0 -> selected = BG_NONE
        }
    }

    fun advanceBot() {
        if (!bot || phase != BgPhase.RUNNING) return
        when {
            waiting -> roll()
            legal.isEmpty() -> endTurn()
            else -> move(bgBot(board, side, legal))
        }
    }
}

private val bgCyan = Color(0xFF00F2EA)
private val bgMagenta = Color(0xFFFF0050)
private val bgCardBlack = Color(0xFF0A0A0C)

private data class BgColors(
    val screenBg: Color, val field: Color, val card: Color, val ink: Color,
    val accent: Color, val secondary: Color, val border: Color,
    val neon: Boolean, val simple: Boolean, val isGlitch: Boolean
) {
    val classic = !neon && !simple
    val onAccent = if (accent.luminance() > 0.52f) Color.Black else Color.White
}

private fun bgPalette(
    appTheme: AppTheme, gameTheme: GameTheme, secondary: AppTheme,
    amoledBlack: Boolean, vividTheme: Boolean, isGlitch: Boolean
): BgColors {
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
    val card = if (amoledBlack) bgCardBlack else base.surface
    val field = when {
        amoledBlack -> bgCardBlack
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
        isGlitch && secondary == AppTheme.GLITCH -> if (neon || simple) bgCyan else bgMagenta
        dark && secondary.isLight -> appThemeColorScheme(secondary, true, vividTheme).primary
        !dark && (secondary == AppTheme.DARK || secondary == AppTheme.GLITCH) -> base.onBackground
        else -> appThemeColorScheme(secondary, false, vividTheme).primary
    }
    val accent = visible(base.primary)
    val border = if (neon) accent else lerp(base.surfaceVariant, accent, if (simple) .22f else .56f)
    return BgColors(bg, field, card, base.onBackground, accent, visible(other), border, neon, simple, isGlitch)
}

/** Текущая партия: проверке нужно заглянуть в игру снаружи. */
internal object BackgammonSession {
    @Volatile
    var game: BgMatch? = null
}

@Composable
fun CommunityBackgammonScreen(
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
    val prefs = remember(context) { context.getSharedPreferences(BG_PREFS, Context.MODE_PRIVATE) }
    val game = remember { BgMatch(prefs.getInt("best", 0)) }
    DisposableEffect(game) {
        BackgammonSession.game = game
        onDispose { if (BackgammonSession.game === game) BackgammonSession.game = null }
    }
    val vividTheme = LocalIsVividTheme.current
    val isGlitch = LocalIsGlitchTheme.current
    val colors = remember(appTheme, gameTheme, gameSecondaryTheme, amoledBlack, vividTheme, isGlitch) {
        bgPalette(appTheme, gameTheme, gameSecondaryTheme, amoledBlack, vividTheme, isGlitch)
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
    val running = game.phase == BgPhase.RUNNING
    val paused = game.phase == BgPhase.PAUSED
    val ready = game.phase == BgPhase.READY
    val revision = game.revision
    LaunchedEffect(game.phase, revision) {
        if (!running) return@LaunchedEffect
        val bot = game.bot
        val duration = when {
            !bot -> .19f
            game.legal.isEmpty() && !game.waiting -> .85f
            else -> .56f
        }
        var previous = withFrameNanos { it }
        var age = 0f
        while (game.phase == BgPhase.RUNNING && game.revision == revision && age < duration) {
            val now = withFrameNanos { it }
            val rawDt = (now - previous) / 1_000_000_000f
            previous = now
            age += rawDt.coerceIn(0f, .05f)
            game.progress = min(1f, age / .19f)
        }
        if (bot && game.phase == BgPhase.RUNNING && game.revision == revision) {
            game.advanceBot()
            tap()
            if (game.phase == BgPhase.OVER) save()
        }
    }
    fun touch(p: Int) {
        if (!game.active) return
        val before = game.selected
        val version = game.revision
        game.touch(p)
        if (version != game.revision || before != game.selected) tap()
        if (game.phase == BgPhase.OVER) save()
    }
    val whiteOff = bgOff(game.board, 1)
    val blackOff = bgOff(game.board, -1)
    val current = if (game.side == 1) "белых" else "чёрных"
    val canBear = game.active && game.options.any { it.from == game.selected && it.to == BG_OFF }
    val score = "Снято с доски   ○ $whiteOff   ·   ● $blackOff"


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
                    event.pressed(Key.Enter) && game.phase != BgPhase.RUNNING -> {
                        tap()
                        when {
                            game.phase == BgPhase.READY -> game.start(true)
                            game.phase == BgPhase.PAUSED -> game.phase = BgPhase.RUNNING
                            else -> game.start(game.solo)
                        }
                        true
                    }
                    else -> false
                }
            },
        color = colors.screenBg
    ) {
        val winner = if (game.side == 1) "Белые победили" else "Чёрные победили"
        val title = when {
            ready -> "Короткие нарды"
            paused -> "Пауза"
            !running -> winner
            game.bot -> "Ход бота"
            else -> "Ход $current"
        }
        AdaptiveGameScaffold(
            playfieldAspectRatio = 1.65f / 1.28f,
            contentPadding = PaddingValues(horizontal = 10.dp),
            top = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Close, "Закрыть", tint = colors.ink)
                    }
                    Column(Modifier.weight(1f)) {
                        ChromaticGlitchText(text = "Нарды", enabled = isGlitch, color = colors.ink, fontWeight = FontWeight.Bold,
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
                        onResume = { game.phase = BgPhase.RUNNING }
                    )
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = colors.ink, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f))
                    Text("○ $whiteOff / 15     ● $blackOff / 15", color = colors.ink,
                        style = MaterialTheme.typography.labelLarge)
                }
            },
            controls = {
                val hint = when {
                    ready -> "Цель — первым снять все 15 шашек."
                    paused -> "Нажмите на кость, чтобы выбрать её. Дубль даёт четыре перемещения."
                    !running -> "Партия завершена"
                    game.waiting -> if (game.bot) "Бот бросает кости…" else "Бросьте кости"
                    game.legal.isEmpty() && game.dice.isNotEmpty() -> "Нет доступных ходов"
                    game.legal.isEmpty() -> "Все кости сыграны"
                    game.bot -> "Чёрные выбирают ход…"
                    game.board[bgBar(game.side)] != 0 -> "Верните шашку с бара на подсвеченный пункт"
                    canBear -> "Можно снять шашку с доски"
                    game.selected != BG_NONE -> "Нажмите на подсвеченный пункт"
                    game.turn == 1 && !game.canUndo -> "Первый бросок: ○ ${game.thrown[0]}  ● ${game.thrown[1]}. Выберите шашку."
                    else -> "Выберите шашку и пункт. Кость можно выбрать нажатием."
                }
                Text(hint, Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 6.dp),
                    textAlign = TextAlign.Center, color = colors.ink, style = MaterialTheme.typography.bodySmall)
                if (running) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        IconButton(onClick = { game.back(); tap() }, enabled = game.active && game.canUndo,
                            modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Rounded.Replay, "Отменить перемещение",
                                tint = colors.ink.copy(alpha = if (game.active && game.canUndo) 1f else .3f))
                        }
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally)) {
                            for ((index, d) in game.thrown.withIndex()) {
                                val used = if (game.thrown.size == 4) index < 4 - game.dice.size else d !in game.dice
                                val enabled = !used && game.active && game.legal.any { it.die == d }
                                val selected = !used && game.chosen == d
                                val face = if (selected) colors.accent else colors.ink
                                val pips = if (selected) colors.onAccent else colors.screenBg
                                Box(Modifier.weight(1f, fill = false).size(40.dp)
                                    .clickable(enabled = enabled) { game.chooseDie(d); tap() },
                                    contentAlignment = Alignment.Center) {
                                    Canvas(Modifier.fillMaxSize()) {
                                        drawBgDie(d, face, pips, if (used) .24f else 1f)
                                    }
                                }
                            }
                        }
                        val end = !game.waiting && game.legal.isEmpty()
                        val enabled = game.active && (game.waiting || end || canBear)
                        Button(onClick = {
                            when {
                                game.waiting -> { game.roll(); tap() }
                                end -> { game.endTurn(); tap() }
                                canBear -> touch(BG_OFF)
                            }
                        }, enabled = enabled, shape = keyShape, colors = buttonColors,
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.height(48.dp).widthIn(min = 100.dp)
                                .chromaticSplitShape(enabled = isGlitch && enabled, shape = keyShape)) {
                            Text(when {
                                game.bot -> "Бот"
                                game.waiting -> "Бросить"
                                end -> "Завершить"
                                canBear -> "Снять"
                                else -> "Ход ${game.turn}"
                            }, maxLines = 1)
                        }
                    }
                }
            }
        ) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val width = minOf(maxWidth, maxHeight * 1.65f)
                val height = minOf(maxHeight, width * 1.28f)
                val keyboardControl = AppPlatform.current.handlesGameKeys
                val input = if (!game.active) Modifier else Modifier.pointerInput(game, revision, keyboardControl) {
                    fun pointAt(at: Offset): Int {
                        val col = (at.x * 13f / size.width).toInt().coerceIn(0, 12)
                        return bgPoint(col, at.y < size.height / 2f)
                    }
                    if (keyboardControl) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            val from = pointAt(down.position)
                            val canDrag = game.options.any { it.from == from }
                            var moved = false
                            try {
                                while (true) {
                                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                    if (change.isConsumed || !game.active) break
                                    val delta = change.position - down.position
                                    if (!moved && delta.getDistance() > viewConfiguration.touchSlop) {
                                        moved = true
                                        if (canDrag) game.selected = from
                                    }
                                    if (!change.pressed) {
                                        val to = pointAt(change.position)
                                        val step = game.options.firstOrNull { it.from == from && it.to == to }
                                        when {
                                            // шашка, отпущенная над нужной точкой, идёт туда; иначе — как клик
                                            moved && canDrag && step != null -> game.move(step)
                                            else -> touch(from)
                                        }
                                        change.consume()
                                        break
                                    }
                                    if (moved && canDrag) game.drag = change.position
                                    change.consume()
                                }
                            } finally {
                                game.drag = null
                            }
                        }
                    } else {
                        detectTapGestures { point ->
                            val col = (point.x * 13f / size.width).toInt().coerceIn(0, 12)
                            val upper = point.y < size.height / 2f
                            touch(bgPoint(col, upper))
                        }
                    }
                }
                BgBoard(game, colors, Modifier.size(width, height)
                    .chromaticSplitShape(enabled = isGlitch, shape = boardShape)
                    .clip(boardShape).background(colors.field)
                    .border(if (colors.neon) 1.5.dp else 1.dp, colors.border, boardShape)
                    .then(input).testTag("bg-board"))
                if (!running) {
                    Column(Modifier.padding(8.dp).widthIn(max = 346.dp)
                        .chromaticSplitShape(enabled = isGlitch, shape = keyShape)
                        .clip(keyShape).background(colors.card.copy(alpha = .96f))
                        .border(1.dp, colors.border, keyShape)
                        .verticalScroll(rememberScrollState()).padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        ChromaticGlitchText(text = title, enabled = isGlitch, color = colors.ink,
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(score, color = colors.ink, textAlign = TextAlign.Center)
                        Text("Победы подряд с ботом   ${game.streak}   ·   Рекорд   ${game.record}",
                            color = colors.ink.copy(alpha = .82f), textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodySmall)
                        Text(when {
                            ready -> "Белые идут влево по верху и вправо по низу. Чёрные идут влево по низу и вправо по верху. Первый бросок автоматический."
                            paused -> "Сначала верните сбитые шашки с бара. Дом белых справа внизу, чёрных — справа вверху. Соберите все шашки дома, чтобы начать снятие."
                            else -> "Ходов в партии: ${game.turn}"
                        }, color = colors.ink, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                        Button(onClick = {
                            tap()
                            when {
                                ready -> game.start(true)
                                paused -> game.phase = BgPhase.RUNNING
                                else -> game.start(game.solo)
                            }
                        }, colors = buttonColors, shape = keyShape, modifier = Modifier.fillMaxWidth()
                            .chromaticSplitShape(enabled = isGlitch, shape = keyShape)) {
                            Text(if (ready) "С ботом · вы за белых" else if (paused) "Продолжить" else "Ещё партия")
                        }
                        if (!paused) OutlinedButton(onClick = {
                            tap()
                            if (ready) game.start(false) else game.reset()
                        }, shape = keyShape, modifier = Modifier.fillMaxWidth()) {
                            Text(if (ready) "Вдвоём на одном экране" else "Выбрать режим", color = colors.ink)
                        }
                    }
                }
            }
        }
    }
}

internal fun bgPoint(col: Int, top: Boolean): Int = when {
    col == 6 -> if (top) 0 else 25
    top -> 13 + col - if (col > 6) 1 else 0
    else -> 12 - col + if (col > 6) 1 else 0
}

private fun DrawScope.drawBgDie(value: Int, face: Color, dots: Color, opacity: Float) {
    val s = size.minDimension * .94f
    drawRoundRect(face.copy(alpha = opacity), center - Offset(s,s)*.5f,
        Size(s,s), CornerRadius(s*.2f))
    fun pip(x: Int, y: Int) {
        drawCircle(dots.copy(alpha = opacity), s*.081f, center + Offset(x*s*.25f,y*s*.25f))
    }
    if (value % 2 == 1) pip(0,0)
    if (value >= 2) { pip(-1,1); pip(1,-1) }
    if (value >= 4) { pip(-1,-1); pip(1,1) }
    if (value == 6) { pip(-1,0); pip(1,0) }
}

@Composable
private fun BgBoard(game: BgMatch, c: BgColors, modifier: Modifier) {
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val triangle = remember { Path() }
    val dark = remember(c) { lerp(Color.Black, c.secondary, .13f) }
    val light = remember(c) { lerp(Color.White, c.accent, .06f) }
    val options = remember(game.legal, game.chosen) { game.options }
    Canvas(modifier) {
        val w = size.width / 13f
        val h = size.height
        val r = min(.435f * w, h * .075f)
        val line = w * .045f
        val margin = min(h * .047f, w * .49f)
        val half = h * .45f
        val bar = lerp(c.field, c.ink, if (c.neon) .14f else .1f)
        drawRect(bar, Offset(6*w,0f), Size(w,h))
        if (c.neon) {
            for (i in 1..12) {
                drawLine(c.accent.copy(alpha = .09f),Offset(w*i,0f),Offset(w*i,h),line*.55f)
                drawLine(c.accent.copy(alpha = .09f),Offset(0f,i*h/13),Offset(size.width,i*h/13),line*.55f)
            }
        }
        if (c.classic) {
            drawLine(Color.White.copy(alpha = .35f),Offset(6*w,0f),Offset(6*w,h),line*1.6f)
            drawLine(Color.Black.copy(alpha = .35f),Offset(7*w,0f),Offset(7*w,h),line*1.6f)
        }
        for (row in 0..1) {
            val top = row == 0
            val sign = if (top) 1f else -1f
            fun y(v: Float) = if (top) v else h-v
            for (col in 0..12) {
                val point = bgPoint(col,top)
                val x = (col+.5f)*w
                val count = abs(game.board[point])
                val selected = game.selected == point && game.active
                val source = game.active && game.selected == BG_NONE && options.any { it.from == point }
                val dest = game.active && options.any { it.from == game.selected && it.to == point }
                val accent = if (point % 2 == 0) c.accent else c.secondary
                if (col != 6) {
                    triangle.reset()
                    triangle.moveTo(x-w*.46f,y(margin))
                    triangle.lineTo(x+w*.46f,y(margin))
                    triangle.lineTo(x,y(half))
                    triangle.close()
                    val opacity = when {
                        dest -> .86f
                        selected -> .66f
                        point % 2 == 0 -> .38f
                        else -> .19f
                    }
                    drawPath(triangle,accent.copy(alpha = opacity))
                    if (dest || c.neon) drawPath(triangle,accent.copy(alpha = if (dest) 1f else .45f),
                        style = Stroke(if (dest) line*1.8f else line*.6f))
                    if (c.classic) {
                        drawLine(Color.White.copy(alpha = .24f),Offset(x-w*.46f,y(margin)),Offset(x,y(half)),line)
                        drawLine(Color.Black.copy(alpha = .24f),Offset(x+w*.46f,y(margin)),Offset(x,y(half)),line)
                    }
                }
                val visible = min(count, 5)
                val gap = min(r*2.08f, (half - margin - 2*r) / max(1,visible-1))
                val white = game.board[point] > 0
                val face = if (white) light else dark
                val contrast = if (white) dark else light
                val tint = if (white) c.accent else c.secondary
                for (j in 0 until visible) {
                    val isLast = j == visible-1
                    val recent = game.last?.to == point && isLast
                    val p = Offset(x,y(margin + r + j*gap))
                    val radius = if (recent) r*(.74f+.26f*game.progress) else r
                    if (c.neon) {
                        drawCircle(tint.copy(alpha = .11f),radius*1.35f,p)
                        drawCircle(tint.copy(alpha = .23f),radius*1.17f,p)
                    }
                    if (c.classic) drawCircle(Color.Black.copy(alpha = .38f),radius,p+Offset(line,line*1.8f))
                    if (c.isGlitch && (recent || (selected && isLast))) {
                        drawCircle(bgCyan.copy(alpha = .82f),radius+line,p+Offset(-3f,-1f))
                        drawCircle(bgMagenta.copy(alpha = .82f),radius+line,p+Offset(3f,1f))
                    }
                    drawCircle(if (c.isGlitch && recent) Color.White else contrast,radius,p)
                    drawCircle(face,radius-line*.78f,p)
                    if (c.classic) {
                        val dim = radius*1.57f
                        val corner = p - Offset(dim,dim)*.5f
                        drawArc(Color.White.copy(alpha = .52f),195f,96f,false,corner,Size(dim,dim),style = Stroke(line*1.2f))
                        drawArc(Color.Black.copy(alpha = .32f),20f,98f,false,corner,Size(dim,dim),style = Stroke(line*1.2f))
                    }
                    if (isLast && count > 5) {
                        val label = measurer.measure(count.toString(), style = TextStyle(
                            color = contrast, fontSize = (radius*.98f).toSp(), fontWeight = FontWeight.Black))
                        drawText(label, topLeft = p - Offset(label.size.width*.5f,label.size.height*.5f))
                    } else if (isLast && recent) {
                        drawCircle(contrast,radius*.21f,p)
                    }
                    if (selected && isLast) drawCircle(c.accent,radius*1.04f,p,style = Stroke(line*1.8f))
                }
                val marker = Offset(x, y(h*.472f))
                if (dest) {
                    drawCircle(c.ink,w*.205f,marker)
                    drawCircle(c.field,w*.092f,marker)
                } else if (source || selected) {
                    val base = marker + Offset(0f,sign*w*.08f)
                    for (k in -1..1 step 2) {
                        drawLine(c.accent,base+Offset(k*.15f*w,0f),base-Offset(0f,sign*w*.16f),line*1.75f,StrokeCap.Round)
                    }
                }
            }
        }
        drawLine(c.ink.copy(alpha = .16f),Offset(w*.3f,h*.5f),Offset(w*12.7f,h*.5f),line*.68f)
        // перетаскиваемая шашка едет за курсором
        game.drag?.let { at ->
            val white = game.side == 1
            drawCircle(if (white) dark else light, r * 1.08f, at)
            drawCircle(if (white) light else dark, r * 1.08f - line * .78f, at)
        }
    }
}


