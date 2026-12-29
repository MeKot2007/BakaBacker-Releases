package com.myplayer.app

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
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

private const val KL_PREFS = "baka_comm_klondike_prefs"
private const val KL_WASTE = 11
private const val KL_STOCK = 12
private val klSuits = listOf("♠", "♥", "♣", "♦")
private val klRanks = listOf("A","2","3","4","5","6","7","8","9","10","J","Q","K")
internal enum class KlPhase { READY, RUNNING, PAUSED, WON }
internal data class KlPick(val pile: Int, val index: Int)
internal data class KlMove(val pick: KlPick, val dest: Int)
private val klDraw = KlMove(KlPick(KL_STOCK, 0), KL_WASTE)

// Columns 0..6, foundations 7..10, waste 11, stock 12. The last card is on top.
// Suits alternate black and red. Only the dealt columns have face-down cards.
internal class KlBoard(
    val piles: Array<List<Int>>,
    val hidden: IntArray,
    val moves: Int
) {
    val home = (7..10).sumOf { piles[it].size }
    val score = home * 10 + (21 - hidden.sum()) * 5 + if (home == 52) max(0, 300 - moves) else 0
    val won get() = home == 52

    fun pickable(p: KlPick): Boolean {
        if (p.pile !in 0..KL_WASTE || p.index !in piles[p.pile].indices) return false
        return if (p.pile < 7) p.index >= hidden[p.pile] else p.index == piles[p.pile].lastIndex
    }

    fun allows(p: KlPick, dest: Int): Boolean {
        if (dest !in 0..10 || dest == p.pile || !pickable(p)) return false
        val src = piles[p.pile]
        val card = src[p.index]
        val rank = card % 13
        val suit = card / 13
        val target = piles[dest]
        if (dest >= 7) return dest == 7 + suit && p.index == src.lastIndex && rank == target.size
        if (target.isEmpty()) return rank == 12
        val top = target.last()
        return top % 13 == rank + 1 && (top / 13) % 2 != suit % 2
    }

    fun next(move: KlMove, count: Int): KlBoard? {
        val copy = piles.copyOf()
        val faceDown = hidden.copyOf()
        if (move == klDraw) {
            val stock = piles[KL_STOCK]
            val waste = piles[KL_WASTE]
            if (stock.isEmpty()) {
                if (waste.isEmpty()) return null
                copy[KL_STOCK] = waste.reversed()
                copy[KL_WASTE] = emptyList()
            } else {
                val n = min(count,stock.size)
                copy[KL_STOCK] = stock.dropLast(n)
                copy[KL_WASTE] = waste + stock.takeLast(n).reversed()
            }
        } else {
            val p = move.pick
            if (!allows(p,move.dest)) return null
            val src = piles[p.pile]
            copy[p.pile] = src.take(p.index)
            copy[move.dest] = piles[move.dest] + src.drop(p.index)
            if (p.pile < 7 && p.index > 0 && p.index == hidden[p.pile]) faceDown[p.pile]--
        }
        return KlBoard(copy,faceDown,moves+1)
    }

    fun options(): List<KlMove> = buildList {
        for (src in 0..KL_WASTE) {
            val cards = piles[src]
            if (cards.isEmpty()) continue
            val first = if (src < 7) hidden[src] else cards.lastIndex
            for (i in first..cards.lastIndex) {
                val p = KlPick(src,i)
                for (d in 0..10) {
                    if (d < 7 && src < 7 && i == 0 && piles[d].isEmpty()) continue
                    if (allows(p,d)) add(KlMove(p,d))
                }
            }
        }
    }

    // Check both the rest of this pass and a full pass after recycling.
    // In draw-three mode only the exposed card of each packet can be used.
    fun hasUsefulDraw(count: Int): Boolean {
        var state = this
        var recycled = false
        val current = piles[KL_WASTE].lastOrNull()
        while (true) {
            if (state.piles[KL_STOCK].isEmpty()) {
                if (recycled) return false
                recycled = true
            }
            state = state.next(klDraw,count) ?: return false
            val waste = state.piles[KL_WASTE]
            if (waste.isEmpty() || waste.last() == current) continue
            val top = KlPick(KL_WASTE,waste.lastIndex)
            if ((0..10).any { state.allows(top,it) }) return true
        }
    }

    fun rankMove(m: KlMove): Int {
        val p = m.pick
        val reveals = p.pile < 7 && p.index > 0 && p.index == hidden[p.pile]
        return (if (reveals) 100 else 0) + when {
            m.dest >= 7 -> 70
            p.pile == KL_WASTE -> 50
            p.pile >= 7 -> 5
            else -> 25
        }
    }

    // Only offer automatic play after proving a complete sequence to all four kings.
    fun finishPlan(count: Int): List<KlMove> {
        if (hidden.any { it > 0 } || won) return emptyList()
        var b = this
        val result = mutableListOf<KlMove>()
        var draws = 0
        while (!b.won) {
            var move = klDraw
            for (src in 0..KL_WASTE) {
                if (src in 7..10) continue
                val cards = b.piles[src]
                if (cards.isEmpty()) continue
                val p = KlPick(src,cards.lastIndex)
                val d = 7 + cards.last()/13
                if (b.allows(p,d)) {
                    move = KlMove(p,d)
                    break
                }
            }
            if (move == klDraw) {
                if (++draws > 2 + (b.piles[KL_STOCK].size + b.piles[KL_WASTE].size + count - 1)/count)
                    return emptyList()
            } else draws = 0
            b = b.next(move,count) ?: return emptyList()
            result.add(move)
        }
        return result
    }
}

private fun klDeal(deck: List<Int> = (0..51).shuffled()): KlBoard {
    var i = 0
    val cards = Array(13) { mutableListOf<Int>() }
    for (row in 0..6) for (col in row..6) cards[col].add(deck[i++])
    cards[KL_STOCK].addAll(deck.drop(i).reversed())
    return KlBoard(Array(13) { cards[it].toList() }, IntArray(7) { it }, 0)
}

internal class KlGame(best: Int, mode: Int) {
    var phase by mutableStateOf(KlPhase.READY)
    var board by mutableStateOf(klDeal())
    var count by mutableIntStateOf(if (mode == 3) 3 else 1)
    var record by mutableIntStateOf(best)
    var selected by mutableStateOf<KlPick?>(null)
    var drag by mutableStateOf<Offset?>(null)
    var hint by mutableStateOf<KlMove?>(null)
    var note by mutableStateOf("")
    var auto by mutableStateOf(false)
    var pulse by mutableFloatStateOf(0f)
    var highlight by mutableIntStateOf(-1)
    private var initial = board
    private val pending = ArrayDeque<KlMove>()
    private var hintIndex = 0
    private val history = ArrayDeque<KlBoard>()
    val canUndo get() = history.isNotEmpty()
    val active get() = phase == KlPhase.RUNNING && !auto

    fun clear() {
        selected = null
        drag = null
        hint = null
        note = ""
    }

    fun menu() {
        auto = false
        phase = KlPhase.READY
        history.clear()
        board = klDeal()
        initial = board
        highlight = -1
        hintIndex = 0
        clear()
    }

    fun replay() {
        clear()
        history.clear()
        board = initial
        highlight = -1
        pulse = 0f
        hintIndex = 0
        phase = KlPhase.RUNNING
    }

    fun collect(plan: List<KlMove>) {
        if (!active || plan.isEmpty()) return
        clear()
        pending.clear()
        pending.addAll(plan)
        auto = true
    }

    fun collectNext() {
        if (auto && (pending.isEmpty() || !applyMove(pending.removeFirst()))) auto = false
    }

    fun start(n: Int) {
        count = n
        phase = KlPhase.RUNNING
    }

    fun pause() {
        if (phase == KlPhase.RUNNING) phase = KlPhase.PAUSED
        auto = false
        drag = null
    }

    fun applyMove(move: KlMove): Boolean {
        if (phase != KlPhase.RUNNING) return false
        val next = board.next(move,count) ?: return false
        if (history.size >= 300) history.removeFirst()
        history.addLast(board)
        board = next
        clear()
        hintIndex = 0
        highlight = if (move == klDraw && board.piles[KL_WASTE].isEmpty()) KL_STOCK else move.dest
        pulse = 1f
        record = max(record, board.score)
        if (board.won) {
            auto = false
            phase = KlPhase.WON
        }
        return true
    }

    fun undo() {
        if (!active || !canUndo) return
        board = history.removeLast()
        hintIndex = 0
        highlight = -1
        clear()
    }

    fun suggest() {
        if (!active) return
        clear()
        val candidates = board.options().sortedByDescending { board.rankMove(it) }.toMutableList()
        val stock = board.piles[KL_STOCK]
        if (board.hasUsefulDraw(count)) {
            val index = candidates.indexOfFirst { board.rankMove(it) < 50 }
            candidates.add(if (index < 0) candidates.size else index, klDraw)
        }
        if (candidates.isEmpty()) {
            note = "Ходов нет. Отмените ход или начните новую партию."
            return
        }
        val move = candidates[hintIndex++ % candidates.size]
        hint = move
        if (move == klDraw) note = if (stock.isEmpty()) "Переверните стопку слева" else "Откройте карты из колоды"
        else {
            selected = move.pick
            note = "Перенесите карту на отмеченное место"
        }
    }

    fun tap(p: KlPick?) {
        if (!active) return
        val old = selected
        clear()
        if (p == null) return
        if (p.pile == KL_STOCK) {
            if (!applyMove(klDraw)) note = "Колода закончилась"
            return
        }
        if (old != null && applyMove(KlMove(old,p.pile))) return
        if (old == p) {
            val best = board.options().filter { it.pick == p }.maxByOrNull { board.rankMove(it) }
            if (best != null) applyMove(best) else note = "Для этой карты нет хода"
        } else if (board.pickable(p)) {
            selected = p
            if ((0..10).none { board.allows(p,it) }) note = "Для этой карты нет хода"
        }
    }
}

private val klCyan = Color(0xFF00F2EA)
private val klMagenta = Color(0xFFFF0050)
private val klCardBlack = Color(0xFF0A0A0C)

private data class KlColors(
    val screenBg: Color, val field: Color, val card: Color, val ink: Color,
    val accent: Color, val secondary: Color, val border: Color,
    val neon: Boolean, val simple: Boolean, val isGlitch: Boolean
) {
    val classic = !neon && !simple
    val onAccent = if (accent.luminance() > 0.52f) Color.Black else Color.White
}

private fun klPalette(
    appTheme: AppTheme, gameTheme: GameTheme, secondary: AppTheme,
    amoledBlack: Boolean, vividTheme: Boolean, isGlitch: Boolean
): KlColors {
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
    val card = if (amoledBlack) klCardBlack else base.surface
    val field = when {
        amoledBlack -> klCardBlack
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
        isGlitch && secondary == AppTheme.GLITCH -> if (neon || simple) klCyan else klMagenta
        dark && secondary.isLight -> appThemeColorScheme(secondary, true, vividTheme).primary
        !dark && (secondary == AppTheme.DARK || secondary == AppTheme.GLITCH) -> base.onBackground
        else -> appThemeColorScheme(secondary, false, vividTheme).primary
    }
    val accent = visible(base.primary)
    val border = if (neon) accent else lerp(base.surfaceVariant, accent, if (simple) .22f else .56f)
    return KlColors(bg, field, card, base.onBackground, accent, visible(other), border, neon, simple, isGlitch)
}

/** Текущая партия и геометрия карт: проверке нужно заглянуть в игру снаружи. */
internal object KlondikeSession {
    @Volatile
    var game: KlGame? = null
    /** Центр видимой полосы карты и левый верхний угол полотна — для мыши в проверках. */
    @Volatile
    var centreOf: ((KlPick) -> Offset)? = null
    @Volatile
    var originInRoot: Offset? = null
}

@Composable
fun CommunityKlondikeScreen(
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
    val prefs = remember(context) { context.getSharedPreferences(KL_PREFS, Context.MODE_PRIVATE) }
    val game = remember { KlGame(prefs.getInt("best", 0), prefs.getInt("draw", 1)) }
    DisposableEffect(game) {
        KlondikeSession.game = game
        onDispose { if (KlondikeSession.game === game) KlondikeSession.game = null }
    }
    DisposableEffect(game) {
        onDispose {
            KlondikeSession.centreOf = null
            KlondikeSession.originInRoot = null
        }
    }
    val vividTheme = LocalIsVividTheme.current
    val isGlitch = LocalIsGlitchTheme.current
    val colors = remember(appTheme, gameTheme, gameSecondaryTheme, amoledBlack, vividTheme, isGlitch) {
        klPalette(appTheme, gameTheme, gameSecondaryTheme, amoledBlack, vividTheme, isGlitch)
    }
    val owner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    fun save() { prefs.edit().putInt("best", game.record).putInt("draw", game.count).apply() }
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
    val running = game.phase == KlPhase.RUNNING
    val paused = game.phase == KlPhase.PAUSED
    val ready = game.phase == KlPhase.READY
    val won = game.phase == KlPhase.WON
    val b = game.board
    val plan = remember(b, game.count, game.auto) {
        if (game.auto) emptyList() else b.finishPlan(game.count)
    }
    LaunchedEffect(game.phase, game.auto, b) {
        if (!running) return@LaunchedEffect
        if (!game.auto && game.pulse <= 0f) return@LaunchedEffect
        var prev = withFrameNanos { it }
        var elapsed = 0f
        while (game.phase == KlPhase.RUNNING && game.board === b && elapsed < .15f) {
            val now = withFrameNanos { it }
            val rawDt = (now - prev) / 1_000_000_000f
            prev = now
            elapsed += rawDt.coerceIn(0f, .05f)
            game.pulse = max(0f, 1f - elapsed / .15f)
        }
        if (game.auto && game.board === b && game.phase == KlPhase.RUNNING) {
            game.collectNext()
        }
    }
    LaunchedEffect(won) {
        if (won) {
            save()
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }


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
                    // фазу читаем у движка, а не из снимка композиции: пауза может встать и между кадрами
                    event.pressed(Key.Enter) && game.phase != KlPhase.RUNNING -> {
                        tap()
                        when {
                            game.phase == KlPhase.PAUSED -> game.phase = KlPhase.RUNNING
                            game.phase == KlPhase.READY -> game.start(game.count)
                            else -> game.menu()
                        }
                        save()
                        true
                    }
                    else -> false
                }
            },
        color = colors.screenBg
    ) {
        AdaptiveGameScaffold(
            playfieldAspectRatio = 7.62f / 5.25f,
            contentPadding = PaddingValues(horizontal = 10.dp),
            top = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Close, "Закрыть", tint = colors.ink)
                    }
                    Column(Modifier.weight(1f)) {
                        ChromaticGlitchText(text = "Косынка", enabled = isGlitch, color = colors.ink, fontWeight = FontWeight.Bold,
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
                        onRestart = { tap(); save(); game.menu() },
                        restartLabel = "Новая партия",
                        onMenuOpened = {
                            if (running) {
                                game.pause()
                                save()
                            }
                        },
                        isPaused = paused,
                        onResume = { game.phase = KlPhase.RUNNING }
                    )
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Счёт  ${b.score}", color = colors.ink, fontWeight = FontWeight.Bold)
                    Text("Ходы  ${b.moves}", color = colors.ink, style = MaterialTheme.typography.labelLarge)
                    Text("Собрано  ${b.home}/52", color = colors.ink, style = MaterialTheme.typography.labelLarge)
                }
            },
            controls = {
                val message = when {
                    !running -> "В дом +10   ·   За открытие карты +5"
                    game.auto -> "Карты собираются по мастям…"
                    game.note.isNotEmpty() -> game.note
                    game.selected != null -> "Нажмите на место назначения или повторно на карту"
                    plan.isNotEmpty() -> "Можно собрать оставшиеся карты автоматически"
                    else -> "В колоде ${b.piles[KL_STOCK].size}   ·   За раз: ${game.count}   ·   Рекорд ${game.record}"
                }
                Text(message, Modifier.fillMaxWidth().padding(vertical = 7.dp),
                    color = colors.ink, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                if (running) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        val undo = game.active && game.canUndo
                        OutlinedButton(onClick = { game.undo(); tap() }, enabled = undo,
                            modifier = Modifier.weight(1f).height(46.dp), shape = keyShape,
                            contentPadding = PaddingValues(horizontal = 5.dp)) {
                            Text("Отмена", color = colors.ink.copy(alpha = if (undo) 1f else .4f))
                        }
                        val collect = game.auto || plan.isNotEmpty()
                        Button(onClick = {
                            tap()
                            when {
                                game.auto -> game.auto = false
                                collect -> game.collect(plan)
                                else -> game.suggest()
                            }
                        }, colors = buttonColors, shape = keyShape, contentPadding = PaddingValues(horizontal = 4.dp),
                            modifier = Modifier.weight(1.25f).height(46.dp)
                                .chromaticSplitShape(enabled = isGlitch, shape = keyShape)) {
                            Text(if (game.auto) "Стоп" else if (collect) "Собрать" else "Подсказка")
                        }
                    }
                }
            }
        ) {
            Box(Modifier.fillMaxSize()
                .chromaticSplitShape(enabled = isGlitch, shape = boardShape)
                .clip(boardShape).background(colors.field)
                .border(if (colors.neon) 1.5.dp else 1.dp, colors.border, boardShape),
                contentAlignment = Alignment.Center) {
                val controls = if (!game.active) Modifier else Modifier.pointerInput(b, game.count) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        val layout = KlLayout(size.width.toFloat(), size.height.toFloat(), b, game.count)
                        val start = layout.hit(down.position)
                        val canDrag = start != null && b.pickable(start)
                        var moved = false
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (change.isConsumed || !game.active || game.board !== b) break
                                val delta = change.position - down.position
                                if (!moved && delta.getDistance() > viewConfiguration.touchSlop) {
                                    moved = true
                                    if (canDrag) {
                                        game.clear()
                                        game.selected = start
                                    }
                                }
                                if (!change.pressed) {
                                    if (!moved) game.tap(start)
                                    else if (start != null && canDrag) {
                                        val dest = layout.hit(change.position)?.pile
                                        val center = layout.pos(start) + delta + Offset(layout.w, layout.h) * .5f
                                        val fallback = layout.hit(center)?.pile
                                        val target = when {
                                            dest != null && b.allows(start,dest) -> dest
                                            fallback != null && b.allows(start,fallback) -> fallback
                                            else -> -1
                                        }
                                        if (target >= 0) game.applyMove(KlMove(start,target))
                                        else game.note = "Сюда нельзя. Выберите другой столбец."
                                    }
                                    if (game.board !== b) tap()
                                    change.consume()
                                    break
                                }
                                if (moved && canDrag) game.drag = delta
                                change.consume()
                            }
                        } finally {
                            game.drag = null
                        }
                    }
                }
                KlCards(game, colors, Modifier.fillMaxSize().padding(5.dp).then(controls)
                    .onGloballyPositioned { KlondikeSession.originInRoot = it.positionInRoot() }
                    .testTag("klondike-board"))
                if (!running) {
                    Column(Modifier.padding(12.dp).widthIn(max = 346.dp)
                        .chromaticSplitShape(enabled = isGlitch, shape = keyShape)
                        .clip(keyShape).background(colors.card.copy(alpha = .97f))
                        .border(1.dp, colors.border, keyShape)
                        .verticalScroll(rememberScrollState()).padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ChromaticGlitchText(text = when {
                            ready -> "Косынка"
                            paused -> "Пауза"
                            else -> "Победа!"
                        }, enabled = isGlitch, color = colors.ink,
                            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                        Text("Счёт  ${b.score}    ·    Рекорд  ${game.record}", color = colors.ink,
                            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                        Text(when {
                            ready -> "Соберите четыре масти от туза до короля. В столбцах чередуйте цвета по убыванию."
                            paused -> "В пустой столбец можно положить короля или стопку с королём. Колоду можно листать сколько угодно раз."
                            else -> "Собраны все 52 карты. Ходов — ${b.moves}. Бонус за экономию ходов — ${max(0,300-b.moves)}."
                        }, color = colors.ink, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                        fun modeLabel(mode: Int) = if (mode == 1) "По одной карте" else "По три карты"
                        Button(onClick = {
                            tap()
                            when {
                                paused -> game.phase = KlPhase.RUNNING
                                ready -> game.start(game.count)
                                else -> game.menu()
                            }
                            save()
                        }, colors = buttonColors, shape = keyShape,
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                                .chromaticSplitShape(enabled = isGlitch, shape = keyShape)) {
                            Text(if (paused) "Продолжить" else if (ready) modeLabel(game.count) else "Новая партия")
                        }
                        if (paused) {
                            OutlinedButton(onClick = { tap(); game.replay() },
                                modifier = Modifier.fillMaxWidth(), shape = keyShape) {
                                Text("Повторить раздачу", color = colors.ink)
                            }
                        }
                        if (ready) {
                            val other = if (game.count == 1) 3 else 1
                            OutlinedButton(onClick = { tap(); game.start(other); save() },
                                modifier = Modifier.fillMaxWidth(), shape = keyShape) {
                                Text(modeLabel(other), color = colors.ink)
                            }
                        }
                    }
                }
            }
        }
    }
}

private class KlLayout(width: Float, height: Float, val b: KlBoard, count: Int) {
    val w = min(width / 7.62f, height / 5.25f)
    val h = w * 1.48f
    private val pitch = w * 1.084f
    private val left = (width - 6f * pitch - w) / 2f
    private val top = w * .17f
    private val row = top + h + w * .36f
    private val spread = if (count == 3) min(3,b.piles[KL_WASTE].size) else min(1,b.piles[KL_WASTE].size)
    val wasteFirst = b.piles[KL_WASTE].size - spread
    private val available = (height - row - h - w * .14f).coerceAtLeast(w)
    private val back = w * .16f
    private val front = FloatArray(7) { col ->
        val n = max(1,b.piles[col].size - b.hidden[col] - 1)
        min(w * .54f, (available - b.hidden[col] * back) / n)
    }

    fun pos(p: KlPick): Offset {
        val col = p.pile
        return when {
            col == KL_STOCK -> Offset(left,top)
            col == KL_WASTE -> Offset(left + pitch + max(0,p.index-wasteFirst)*w*.49f,top)
            col >= 7 -> Offset(left+(col-4)*pitch,top)
            else -> Offset(left+col*pitch, row + min(p.index,b.hidden[col])*back +
                max(0,p.index-b.hidden[col])*front[col])
        }
    }

    fun headerSize(col: Int) = if (col >= 7) w*.41f else min(w*.41f,front[col]*.88f)

    fun hit(p: Offset): KlPick? {
        if (w <= 0f || p.x < left-w*.12f || p.x > left+6f*pitch+w*1.12f || p.y < 0f) return null
        val col = ((p.x-left+(pitch-w)/2f)/pitch).toInt().coerceIn(0,6)
        if (p.y < row-w*.15f) {
            val src = when (col) {
                0 -> KL_STOCK
                1,2 -> KL_WASTE
                else -> col+4
            }
            if (src == KL_WASTE) {
                val x = pos(KlPick(src,b.piles[src].lastIndex)).x
                if (p.x < x || p.x > x+w) return null
            }
            return KlPick(src,b.piles[src].lastIndex)
        }
        for (i in b.piles[col].indices.reversed()) {
            val pick = KlPick(col,i)
            if (pos(pick).y <= p.y) return pick
        }
        return KlPick(col,-1)
    }
}

@Composable
private fun KlCards(game: KlGame, c: KlColors, modifier: Modifier) {
    val measure = rememberTextMeasurer(cacheSize = 110)
    val b = game.board
    val red = remember(c) {
        val heart = appThemeColorScheme(AppTheme.TETO, false, false).primary
        if (heart.luminance() > .2f) lerp(heart,Color.Black,.24f) else heart
    }
    val dark = remember(c) { lerp(Color.Black,c.accent,.09f) }
    val paper = remember(c) { lerp(Color.White,c.field,.065f) }
    Canvas(modifier) {
        if (size.minDimension <= 0f) return@Canvas
        val l = KlLayout(size.width,size.height,b,game.count)
        // центры карт в координатах полотна: у прикрытой карты это центр её видимой полосы
        KlondikeSession.centreOf = { pick ->
            val at = l.pos(pick)
            val shown = if (pick.pile in 0..6 && pick.index < b.piles[pick.pile].lastIndex)
                l.pos(KlPick(pick.pile,pick.index+1)).y - at.y else l.h
            at + Offset(l.w,shown) * .5f
        }
        val w = l.w
        val h = l.h
        val dim = Size(w,h)
        val corners = CornerRadius(w*.12f)
        val edge = w*.026f
        val selected = game.selected
        val drag = game.drag
        val target = game.hint?.dest
        val active = game.phase == KlPhase.RUNNING
        val faceBack = lerp(c.field,c.accent,.52f)
        fun label(text: String, center: Offset, px: Float, tint: Color) {
            val glyph = measure.measure(text, style = TextStyle(
                fontSize = px.toSp(), fontWeight = FontWeight.Bold, color = tint),
                maxLines = 1, softWrap = false)
            drawText(glyph,topLeft = center - Offset(glyph.size.width*.5f,glyph.size.height*.5f))
        }
        fun outline(at: Offset, color: Color, strength: Float) {
            val grow = w*.024f
            if (c.neon) drawRoundRect(color.copy(alpha=.21f),at,dim,corners,style=Stroke(edge*4f))
            drawRoundRect(color,at-Offset(grow,grow),Size(w+2*grow,h+2*grow),corners,style=Stroke(edge*strength))
        }
        fun card(at: Offset, id: Int, down: Boolean, col: Int, full: Boolean, focused: Boolean) {
            if (c.isGlitch && focused) {
                drawRoundRect(klCyan.copy(alpha=.83f),at+Offset(-3f,-1f),dim,corners)
                drawRoundRect(klMagenta.copy(alpha=.83f),at+Offset(3f,1f),dim,corners)
            }
            if (c.classic) drawRoundRect(Color.Black.copy(alpha=.25f),at+Offset(edge,edge*2),dim,corners)
            if (c.neon && full) drawRoundRect(c.accent.copy(alpha=.18f),at,dim,corners,style=Stroke(edge*3f))
            drawRoundRect(if (down) faceBack else paper,at,dim,corners)
            drawRoundRect(if (down) c.accent else dark.copy(alpha=.56f),at,dim,corners,style=Stroke(edge))
            if (c.classic) {
                drawLine(Color.White.copy(alpha=.62f),at+Offset(w*.12f,edge),at+Offset(w*.88f,edge),edge)
                drawLine(Color.Black.copy(alpha=.2f),at+Offset(w-edge,w*.12f),at+Offset(w-edge,h-w*.12f),edge)
            }
            if (down) {
                val inset = w*.074f
                drawRoundRect(c.ink.copy(alpha=.5f),at+Offset(inset,inset),
                    Size(w-2*inset,h-2*inset),CornerRadius(w*.07f),style=Stroke(edge*.74f))
                if (full) {
                    val mid = at + Offset(w*.5f,h*.5f)
                    for (i in 0..2) {
                        val r = w*(.105f+i*.079f)
                        rotate(45f,mid) {
                            drawRoundRect(c.ink.copy(alpha=.68f),mid-Offset(r,r),Size(2*r,2*r),
                                CornerRadius(edge),style=Stroke(edge))
                        }
                    }
                }
            } else {
                val suit = id / 13
                val rank = klRanks[id%13]
                val tint = if (suit%2 == 1) red else dark
                val font = if (full) w*.42f else l.headerSize(col)
                val centerY = if (full) w*.268f else font*.57f
                label(rank,at+Offset(w*.28f,centerY),font,tint)
                label(klSuits[suit],at+Offset(w*.748f,centerY),font*1.07f,tint)
                if (full) label(klSuits[suit],at+Offset(w*.5f,h*.655f),w*.71f,tint)
            }
            if (focused) outline(at,if (c.isGlitch) Color.White else c.accent,2.1f)
        }

        if (c.neon) {
            for (i in 0..16) {
                val x = i * size.width/16f
                val y = i * size.height/16f
                drawLine(c.accent.copy(alpha=.065f),Offset(x,0f),Offset(x,size.height),edge*.5f)
                drawLine(c.accent.copy(alpha=.065f),Offset(0f,y),Offset(size.width,y),edge*.5f)
            }
        }
        val separator = l.pos(KlPick(0,0)).y-w*.18f
        drawLine(c.border,Offset(w*.16f,separator),Offset(size.width-w*.16f,separator),edge*.7f)
        for (col in 0..KL_STOCK) {
            val cards = b.piles[col]
            val slot = l.pos(KlPick(col,0))
            val mid = slot+Offset(w/2,h/2)
            drawRoundRect(c.ink.copy(alpha=.052f),slot,dim,corners)
            drawRoundRect(c.ink.copy(alpha=.22f),slot,dim,corners,style=Stroke(edge))
            if (cards.isEmpty() || (drag != null && selected?.pile == col)) {
                val symbol = when (col) {
                    KL_STOCK -> if (b.piles[KL_WASTE].isNotEmpty()) "↻" else "–"
                    KL_WASTE -> ""
                    in 7..10 -> klSuits[col-7]
                    else -> "K"
                }
                if (symbol.isNotEmpty()) label(symbol,mid,w*.56f,c.ink.copy(alpha=.4f))
            }
            val first = when {
                col == KL_WASTE -> l.wasteFirst
                col >= 7 -> max(0,cards.lastIndex)
                else -> 0
            }
            for (index in first..cards.lastIndex) {
                if (drag != null && selected != null && selected.pile == col && index >= selected.index) break
                val p = KlPick(col,index)
                val down = col == KL_STOCK || (col < 7 && index < b.hidden[col])
                val at = l.pos(p)
                card(at,cards[index],down,col,index == cards.lastIndex,p==selected)
                if (index == cards.lastIndex && active && game.highlight == col && game.pulse > 0f) {
                    outline(at,c.accent.copy(alpha=game.pulse),2f)
                }
            }
            val drawHint = col == KL_STOCK && game.hint == klDraw
            if (drawHint || (selected != null && b.allows(selected,col))) {
                val at = l.pos(KlPick(col,max(0,cards.lastIndex)))
                val strong = drawHint || col == target
                val color = if (strong) c.secondary else c.accent
                outline(at,color,if (strong) 2.45f else 1.4f)
                val dot = at + Offset(w*.78f,h*.8f)
                drawCircle(c.field,w*.135f,dot)
                drawCircle(color,w*.095f,dot)
            }
        }
        if (selected != null && drag != null) {
            val cards = b.piles[selected.pile]
            for (i in selected.index..cards.lastIndex) {
                val at = l.pos(KlPick(selected.pile,i)) + drag
                card(at,cards[i],false,selected.pile,i==cards.lastIndex,i==selected.index)
            }
        }
    }
}

