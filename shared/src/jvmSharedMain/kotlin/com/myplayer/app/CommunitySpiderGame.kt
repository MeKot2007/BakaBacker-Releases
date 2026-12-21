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
import androidx.compose.ui.layout.onSizeChanged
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

private const val SP_PREFS = "baka_comm_spider_prefs"
private val spSuits = listOf("♠", "♥", "♣", "♦")
private val spRanks = listOf("A","2","3","4","5","6","7","8","9","10","J","Q","K")
private val spModes = listOf(1,2,4)
private fun spMode(n: Int) = if (n == 1) "1 масть" else "$n масти"
internal enum class SpPhase { READY, RUNNING, PAUSED, WON, BLOCKED }
internal data class SpPick(val pile: Int, val index: Int)
internal data class SpMove(val pick: SpPick, val dest: Int)

// Identity is unique even in single-suit games. Rank 0 is an ace, rank 12 a king.
internal class SpBoard(
    val count: Int,
    val piles: Array<List<Int>>,
    val hidden: IntArray,
    val stock: List<Int>,
    val finished: List<Int>,
    val moves: Int
) {
    val score = 500 - moves + 100 * finished.size
    val won get() = finished.size == 8
    val canDeal get() = stock.size >= 10 && piles.none { it.isEmpty() }
    fun suit(id: Int) = id / 13 % count
    private fun linked(a: Int,b: Int) = a%13 == b%13+1 && suit(a) == suit(b)

    // The topmost card is last. Every suffix starting at or above this
    // index is a descending sequence of one suit and can move as a unit.
    val first = IntArray(10) { col ->
        val cards = piles[col]
        var i = cards.lastIndex
        while (i > hidden[col] && linked(cards[i-1],cards[i])) i--
        max(0,i)
    }

    fun pickable(p: SpPick) = p.pile in 0..9 && p.index in first[p.pile]..piles[p.pile].lastIndex

    fun allows(p: SpPick, dest: Int): Boolean {
        if (dest !in 0..9 || dest == p.pile || !pickable(p)) return false
        val top = piles[dest].lastOrNull() ?: return true
        return top%13 == piles[p.pile][p.index]%13 + 1
    }

    private fun normalize(next: Array<List<Int>>, reserve: List<Int>): SpBoard {
        val covered = hidden.copyOf()
        val done = finished.toMutableList()
        for (c in 0..9) {
            while (true) {
                val cards = next[c]
                covered[c] = min(covered[c],max(0,cards.lastIndex))
                if (cards.size - covered[c] < 13 || cards.last()%13 != 0) break
                val start = cards.size - 13
                if ((start until cards.lastIndex).any { !linked(cards[it],cards[it+1]) }) break
                done.add(suit(cards.last()))
                next[c] = cards.take(start)
            }
        }
        return SpBoard(count,next,covered,reserve,done,moves+1)
    }

    fun transfer(m: SpMove): SpBoard? {
        val p = m.pick
        if (!allows(p,m.dest)) return null
        val next = piles.copyOf()
        next[p.pile] = piles[p.pile].take(p.index)
        next[m.dest] = piles[m.dest] + piles[p.pile].drop(p.index)
        return normalize(next,stock)
    }

    fun deal(): SpBoard? {
        if (!canDeal) return null
        val next = Array(10) { piles[it] + stock[it] }
        return normalize(next,stock.drop(10))
    }

    fun options(): List<SpMove> = buildList {
        for (c in 0..9) {
            for (i in first[c]..piles[c].lastIndex) {
                val pick = SpPick(c,i)
                for (d in 0..9) {
                    // Moving a whole column to an empty slot only changes its position.
                    if (i == 0 && piles[d].isEmpty()) continue
                    if (allows(pick,d)) add(SpMove(pick,d))
                }
            }
        }
    }

    fun priority(move: SpMove): Int {
        val (col,i) = move.pick
        val target = piles[move.dest]
        val match = target.isNotEmpty() && suit(target.last()) == suit(piles[col][i])
        val completes = match && target.size - first[move.dest] + piles[col].size - i == 13
        var value = if (completes) 1000 else 0
        if (i == hidden[col] && i > 0) value += 130
        if (match) value += 65
        if (i == 0) value += 30
        if (i > first[col]) value -= 45
        if (target.isEmpty() && i != hidden[col]) value -= 15
        return value + piles[col].size - i
    }
}

private fun spDeal(count: Int, deck: List<Int> = (0..103).shuffled()): SpBoard {
    val cols = Array(10) { mutableListOf<Int>() }
    for (i in 0 until 54) cols[i%10].add(deck[i])
    return SpBoard(count,Array(10) { cols[it].toList() },
        IntArray(10) { cols[it].lastIndex },deck.drop(54),emptyList(),0)
}

internal class SpGame(val records: IntArray, mode: Int, large: Boolean) {
    var count by mutableIntStateOf(if (mode in spModes) mode else 1)
    var zoom by mutableStateOf(large)
    var phase by mutableStateOf(SpPhase.READY)
    var board by mutableStateOf(spDeal(count))
    var selected by mutableStateOf<SpPick?>(null)
    var drag by mutableStateOf<Offset?>(null)
    var hint by mutableStateOf<SpMove?>(null)
    var note by mutableStateOf("")
    var pulse by mutableFloatStateOf(0f)
    var highlight by mutableIntStateOf(-1)
    private var initial = board
    private var hintIndex = 0
    private val history = ArrayDeque<SpBoard>()
    val active get() = phase == SpPhase.RUNNING
    val canUndo get() = history.isNotEmpty()
    val record get() = records[count]

    fun clear() {
        selected = null
        drag = null
        hint = null
        note = ""
    }

    fun menu() {
        clear()
        phase = SpPhase.READY
        history.clear()
        board = spDeal(count)
        pulse = 0f
        highlight = -1
    }

    fun start(n: Int) {
        count = n
        initial = if (board.count == n && board.moves == 0) board else spDeal(n)
        replay()
    }

    fun replay() {
        clear()
        history.clear()
        board = initial
        hintIndex = 0
        pulse = 0f
        highlight = -1
        phase = SpPhase.RUNNING
    }

    fun pause() {
        drag = null
        if (active) phase = SpPhase.PAUSED
    }

    private fun commit(next: SpBoard, dest: Int) {
        val added = next.finished.size - board.finished.size
        if (history.size >= 400) history.removeFirst()
        history.addLast(board)
        clear()
        board = next
        hintIndex = 0
        pulse = 1f
        highlight = dest
        if (added > 0) note = "Собрано рядов: $added   ·   +${added * 100} очков"
        if (next.won) {
            records[count] = max(record,next.score)
            phase = SpPhase.WON
        } else if (!next.canDeal && next.options().isEmpty()) phase = SpPhase.BLOCKED
    }

    fun applyMove(move: SpMove): Boolean {
        if (!active) return false
        val next = board.transfer(move) ?: return false
        commit(next,move.dest)
        return true
    }

    fun deal() {
        if (!active) return
        clear()
        val next = board.deal()
        if (next == null) {
            note = if (board.stock.isEmpty()) "В колоде нет карт" else "Перед раздачей заполните пустые столбцы"
        } else commit(next,10)
    }

    fun undo() {
        if ((!active && phase != SpPhase.BLOCKED) || !canUndo) return
        board = history.removeLast()
        phase = SpPhase.RUNNING
        hintIndex = 0
        highlight = -1
        pulse = 0f
        clear()
    }

    fun suggest() {
        if (!active) return
        clear()
        val candidates = board.options().sortedByDescending { board.priority(it) }
        if (candidates.isEmpty()) {
            note = if (board.canDeal) "Раздайте следующий ряд" else "Других ходов нет"
            return
        }
        val move = candidates[hintIndex++ % candidates.size]
        selected = move.pick
        hint = move
        note = "Из столбца ${move.pick.pile+1} в столбец ${move.dest+1}"
    }

    fun tap(p: SpPick?) {
        if (!active) return
        val old = selected
        clear()
        if (p == null) return
        if (old != null && applyMove(SpMove(old,p.pile))) return
        if (p == old) {
            val move = board.options().filter { it.pick == p }.maxByOrNull { board.priority(it) }
            if (move != null) applyMove(move) else note = "Для этой карты нет хода"
        } else if (board.pickable(p)) {
            selected = p
            if ((0..9).none { board.allows(p,it) }) note = "Для этой карты нет хода"
        } else if (p.index >= board.hidden[p.pile]) {
            note = "Вместе движутся только карты одной масти по убыванию"
        } else if (p.index >= 0) note = "Сначала освободите закрытую карту"
    }
}

private val spCyan = Color(0xFF00F2EA)
private val spMagenta = Color(0xFFFF0050)
private val spCardBlack = Color(0xFF0A0A0C)

private data class SpColors(
    val screenBg: Color, val field: Color, val card: Color, val ink: Color,
    val accent: Color, val secondary: Color, val border: Color,
    val neon: Boolean, val simple: Boolean, val isGlitch: Boolean
) {
    val classic = !neon && !simple
    val onAccent = if (accent.luminance() > 0.52f) Color.Black else Color.White
}

private fun spPalette(
    appTheme: AppTheme, gameTheme: GameTheme, secondary: AppTheme,
    amoledBlack: Boolean, vividTheme: Boolean, isGlitch: Boolean
): SpColors {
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
    val card = if (amoledBlack) spCardBlack else base.surface
    val field = when {
        amoledBlack -> spCardBlack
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
        isGlitch && secondary == AppTheme.GLITCH -> if (neon || simple) spCyan else spMagenta
        dark && secondary.isLight -> appThemeColorScheme(secondary, true, vividTheme).primary
        !dark && (secondary == AppTheme.DARK || secondary == AppTheme.GLITCH) -> base.onBackground
        else -> appThemeColorScheme(secondary, false, vividTheme).primary
    }
    val accent = visible(base.primary)
    val border = if (neon) accent else lerp(base.surfaceVariant, accent, if (simple) .22f else .56f)
    return SpColors(bg, field, card, base.onBackground, accent, visible(other), border, neon, simple, isGlitch)
}

/** Текущая партия и геометрия карт: проверке нужно заглянуть в игру снаружи. */
internal object SpiderSession {
    @Volatile
    var game: SpGame? = null
    /** Центр видимой полосы карты и левый верхний угол полотна — для мыши в проверках. */
    @Volatile
    var centreOf: ((SpPick) -> Offset)? = null
    @Volatile
    var originInRoot: Offset? = null
}

@Composable
fun CommunitySpiderScreen(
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
    val prefs = remember(context) { context.getSharedPreferences(SP_PREFS, Context.MODE_PRIVATE) }
    val game = remember(prefs) {
        SpGame(IntArray(5) { prefs.getInt("best_$it", 0) },
            prefs.getInt("suits", 1), prefs.getBoolean("zoom", false))
    }
    DisposableEffect(game) {
        SpiderSession.game = game
        onDispose { if (SpiderSession.game === game) SpiderSession.game = null }
    }
    DisposableEffect(game) {
        onDispose {
            SpiderSession.centreOf = null
            SpiderSession.originInRoot = null
        }
    }
    val vividTheme = LocalIsVividTheme.current
    val isGlitch = LocalIsGlitchTheme.current
    val colors = remember(appTheme, gameTheme, gameSecondaryTheme, amoledBlack, vividTheme, isGlitch) {
        spPalette(appTheme, gameTheme, gameSecondaryTheme, amoledBlack, vividTheme, isGlitch)
    }
    val owner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    fun save() {
        prefs.edit().putInt("best_${game.count}", game.record)
            .putInt("suits", game.count).putBoolean("zoom", game.zoom).apply()
    }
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
    var canZoom by remember { mutableStateOf(false) }
    val running = game.phase == SpPhase.RUNNING
    val paused = game.phase == SpPhase.PAUSED
    val ready = game.phase == SpPhase.READY
    val won = game.phase == SpPhase.WON
    val blocked = game.phase == SpPhase.BLOCKED
    val b = game.board
    LaunchedEffect(game.phase,b) {
        if (won) {
            save()
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        if (!running || game.pulse <= 0f) return@LaunchedEffect
        var prev = withFrameNanos { it }
        while (game.active && game.board === b && game.pulse > 0f) {
            val now = withFrameNanos { it }
            val rawDt = (now-prev) / 1_000_000_000f
            prev = now
            val dt = rawDt.coerceIn(0f,.05f)
            game.pulse = max(0f,game.pulse - dt / .26f)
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
                    event.pressed(Key.Enter) && game.phase != SpPhase.RUNNING -> {
                        tap()
                        when {
                            game.phase == SpPhase.PAUSED -> game.phase = SpPhase.RUNNING
                            game.phase == SpPhase.BLOCKED -> game.undo()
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
            playfieldAspectRatio = null,
            contentPadding = PaddingValues(horizontal = 10.dp),
            top = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Close, "Закрыть", tint = colors.ink)
                    }
                    Column(Modifier.weight(1f)) {
                        ChromaticGlitchText(text = "Паук", enabled = isGlitch, color = colors.ink, fontWeight = FontWeight.Bold,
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
                        onResume = { game.phase = SpPhase.RUNNING }
                    )
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 6.dp).heightIn(min = 34.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Счёт  ${b.score}", color = colors.ink, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall)
                    Text("Ходы  ${b.moves}", color = colors.ink, style = MaterialTheme.typography.labelLarge)
                    Text("Ряды  ${b.finished.size}/8", color = colors.ink, style = MaterialTheme.typography.labelLarge)
                    if (running && canZoom) {
                        IconButton(onClick = {
                            game.clear()
                            game.zoom = !game.zoom
                            save()
                            tap()
                        }, modifier = Modifier.size(34.dp)) {
                            Icon(if (game.zoom) Icons.Rounded.ZoomOut else Icons.Rounded.ZoomIn,
                                if (game.zoom) "Десять столбцов" else "Увеличить карты, два ряда по пять",
                                tint = colors.accent)
                        }
                    }
                }
            },
            controls = {
                val message = when {
                    !running -> "Старт 500   ·   Ход −1   ·   Ряд +100"
                    game.note.isNotEmpty() -> game.note
                    game.selected != null -> "Выберите столбец или снова нажмите на карту"
                    else -> "${spMode(game.count)}   ·   Рекорд ${game.record}   ·   В колоде ${b.stock.size}"
                }
                Text(message, Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    color = colors.ink, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                if (running) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { game.undo(); tap() }, enabled = game.canUndo,
                            modifier = Modifier.weight(1f).height(46.dp), shape = keyShape,
                            contentPadding = PaddingValues(horizontal = 3.dp)) {
                            Text("Отмена", color = colors.ink.copy(alpha = if (game.canUndo) 1f else .4f),
                                style = MaterialTheme.typography.labelLarge)
                        }
                        OutlinedButton(onClick = { game.suggest(); tap() },
                            modifier = Modifier.weight(1.16f).height(46.dp), shape = keyShape,
                            contentPadding = PaddingValues(horizontal = 3.dp)) {
                            Text("Подсказка", color = colors.ink, style = MaterialTheme.typography.labelLarge)
                        }
                        Button(onClick = { game.deal(); tap() }, enabled = b.stock.isNotEmpty(),
                            shape = keyShape, colors = buttonColors, contentPadding = PaddingValues(horizontal = 3.dp),
                            modifier = Modifier.weight(1.28f).height(46.dp)
                                .chromaticSplitShape(enabled = isGlitch && b.stock.isNotEmpty(), shape = keyShape)) {
                            Text("Раздать · ${b.stock.size/10}", style = MaterialTheme.typography.labelLarge)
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

                val controls = if (!game.active) Modifier else Modifier.pointerInput(b, game.zoom) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        val layout = SpLayout(size.width.toFloat(), size.height.toFloat(), b, game.zoom)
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
                                        if (target >= 0) game.applyMove(SpMove(start,target))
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
                SpCards(game, colors, Modifier.fillMaxSize().padding(4.dp)
                    .onSizeChanged { canZoom = it.height > it.width * .85f }.then(controls)
                    .onGloballyPositioned { SpiderSession.originInRoot = it.positionInRoot() }
                    .testTag("spider-board"))
                if (!running) {
                    Column(Modifier.padding(10.dp).widthIn(max = 350.dp)
                        .chromaticSplitShape(enabled = isGlitch, shape = keyShape)
                        .clip(keyShape).background(colors.card.copy(alpha = .97f))
                        .border(1.dp,colors.border,keyShape)
                        .verticalScroll(rememberScrollState()).padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ChromaticGlitchText(text = when {
                            ready -> "Паук"
                            paused -> "Пауза"
                            blocked -> "Ходов нет"
                            else -> "Победа!"
                        }, enabled = isGlitch, color = colors.ink,
                            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                        Text("Счёт  ${b.score}    ·    Рекорд  ${game.record}", color = colors.ink,
                            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                        Text(when {
                            ready -> "Соберите восемь рядов от короля до туза. Кладите карты на ранг выше любой масти. Вместе переносите только карты одной масти по убыванию."
                            paused -> "Кладите карту на ранг выше. В пустой столбец можно положить любую карту или одномастный ряд. Для раздачи заполните все столбцы."
                            blocked -> "Можно отменить последний ход или попробовать этот расклад заново."
                            else -> "Собраны все восемь рядов. Ходов — ${b.moves}."
                        }, color = colors.ink, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                        if (ready) {
                            for (n in spModes) {
                                val primary = game.count == n
                                val tint = if (primary) colors.accent else colors.field
                                val ink = if (primary) colors.onAccent else colors.ink
                                Button(onClick = {
                                    game.start(n)
                                    tap()
                                    save()
                                }, shape = keyShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = tint, contentColor = ink),
                                    modifier = Modifier.fillMaxWidth().height(49.dp)
                                        .chromaticSplitShape(enabled = isGlitch && primary, shape = keyShape)
                                        .border(1.dp,colors.border,keyShape),
                                    contentPadding = PaddingValues(horizontal = 14.dp)) {
                                    Text(spMode(n), fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.weight(1f))
                                    Text(spSuits.take(n).joinToString(" "), fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.weight(1f))
                                    Text("★ ${game.records[n]}",style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        } else {
                            Button(onClick = {
                                tap()
                                when {
                                    paused -> game.phase = SpPhase.RUNNING
                                    blocked -> game.undo()
                                    else -> game.menu()
                                }
                                save()
                            }, colors = buttonColors, shape = keyShape,
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                                    .chromaticSplitShape(enabled = isGlitch, shape = keyShape)) {
                                Text(when {
                                    paused -> "Продолжить"
                                    blocked -> "Отменить ход"
                                    else -> "Новая партия"
                                })
                            }
                            if (!won) OutlinedButton(onClick = { tap(); game.replay() },
                                modifier = Modifier.fillMaxWidth(), shape = keyShape) {
                                Text("Повторить раздачу", color = colors.ink)
                            }
                        }
                    }
                }
            }
        }
    }
}

private class SpLayout(val width: Float, val height: Float, val b: SpBoard, zoom: Boolean) {
    val split = zoom && height > width * .85f
    private val cols = if (split) 5 else 10
    val band = if (split) height * .5f else height
    private val pitch = min(width / cols, band / 3.24f)
    val w = pitch * .922f
    val h = w * 1.46f
    private val left = (width - cols*pitch)*.5f
    private val header = w*.47f
    private val available = max(w,band - header - h - w*.16f)
    private val back = min(w*.20f,available*.066f)
    private val front = FloatArray(10) { col ->
        val n = max(1,b.piles[col].size - b.hidden[col] - 1)
        min(w*.60f,(available - b.hidden[col]*back) / n)
    }

    fun pos(p: SpPick): Offset {
        val col = p.pile
        val y = band * (col / cols) + header + min(p.index,b.hidden[col])*back +
            max(0,p.index-b.hidden[col])*front[col]
        return Offset(left + (col % cols)*pitch + (pitch-w)*.5f, y)
    }

    fun headerSize(col: Int) = min(w*.426f,front[col]*.87f)

    fun hit(p: Offset): SpPick? {
        if (pitch <= 0f || p.x < left || p.x >= width-left || p.y !in 0f..height) return null
        val slot = ((p.x-left)/pitch).toInt().coerceIn(0,cols-1)
        val col = slot + if (split && p.y >= band) 5 else 0
        for (i in b.piles[col].indices.reversed()) {
            val pick = SpPick(col,i)
            if (pos(pick).y <= p.y) return pick
        }
        return SpPick(col,-1)
    }
}


@Composable
private fun SpCards(game: SpGame, c: SpColors, modifier: Modifier) {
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
        val l = SpLayout(size.width,size.height,b,game.zoom)
        // центры карт в координатах полотна: у прикрытой карты это центр её видимой полосы
        SpiderSession.centreOf = { pick ->
            val at = l.pos(pick)
            val shown = if (pick.index < b.piles[pick.pile].lastIndex)
                l.pos(SpPick(pick.pile,pick.index+1)).y - at.y else l.h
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
        val active = game.phase == SpPhase.RUNNING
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
            if (c.isGlitch && (focused || (full && game.highlight == col))) {
                drawRoundRect(spCyan.copy(alpha=.83f),at+Offset(-3f,-1f),dim,corners)
                drawRoundRect(spMagenta.copy(alpha=.83f),at+Offset(3f,1f),dim,corners)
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
                val suit = b.suit(id)
                val rank = spRanks[id%13]
                val tint = if (suit%2 == 1) red else dark
                val font = if (full) w*.425f else l.headerSize(col)
                val centerY = if (full) w*.268f else font*.57f
                label(rank,at+Offset(w*.28f,centerY),font,tint)
                label(spSuits[suit],at+Offset(w*.748f,centerY),font*1.07f,tint)
                if (full) label(spSuits[suit],at+Offset(w*.5f,h*.655f),w*.71f,tint)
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
        if (l.split) {
            drawLine(c.border,Offset(0f,l.band),Offset(size.width,l.band),edge*.75f)
        }
        if (!c.simple) {
            // A small web motif under the columns.
            val hub = Offset(center.x,size.height*.73f)
            val radius = min(size.width*.23f,size.height*.18f)
            val web = c.accent.copy(alpha = .085f)
            var previous = Offset(radius,0f)
            for (i in 1..10) {
                val angle = i * PI.toFloat() / 5f
                val dir = Offset(cos(angle),sin(angle)) * radius
                drawLine(web,hub,hub+dir,edge*.7f)
                for (j in 1..4) {
                    val f = j*.24f
                    drawLine(web,hub+previous*f,hub+dir*f,edge*.7f)
                }
                previous = dir
            }
        }
        for (col in 0..9) {
            val cards = b.piles[col]
            val slot = l.pos(SpPick(col,0))
            val mid = slot+Offset(w/2,h/2)
            val allowed = selected != null && b.allows(selected,col)
            val numberColor = if (col==target || col==selected?.pile) c.accent else c.ink.copy(alpha=.68f)
            label((col+1).toString(),slot+Offset(w*.5f,-w*.22f),w*.32f,numberColor)
            drawRoundRect(c.ink.copy(alpha=.05f),slot,dim,corners)
            drawRoundRect(c.ink.copy(alpha=.22f),slot,dim,corners,style=Stroke(edge))
            if (cards.isEmpty() || (drag != null && selected?.pile == col && selected.index==0)) {
                label("+",mid,w*.65f,c.ink.copy(alpha=.4f))
            }
            for (index in cards.indices) {
                if (drag != null && selected != null && selected.pile == col && index >= selected.index) break
                val p = SpPick(col,index)
                val down = index < b.hidden[col]
                val at = l.pos(p)
                val focused = selected == p
                card(at,cards[index],down,col,index == cards.lastIndex,focused)
                if (selected != null && selected.pile == col && index >= selected.index) {
                    val end = if (index == cards.lastIndex) at.y+h else l.pos(SpPick(col,index+1)).y
                    drawLine(c.accent,at+Offset(edge*1.6f,0f),Offset(at.x+edge*1.6f,end),edge*2.7f)
                }
                if (index == cards.lastIndex && active && (game.highlight==col || game.highlight==10) && game.pulse>0f) {
                    outline(at,c.accent.copy(alpha=game.pulse),2f)
                }
            }
            if (allowed) {
                val at = l.pos(SpPick(col,max(0,cards.lastIndex)))
                val strong = col == target
                val color = if (strong) c.secondary else c.accent
                outline(at,color,if (strong) 2.45f else 1.45f)
                val dot = at + Offset(w*.75f,h*.80f)
                drawCircle(c.field,w*.16f,dot)
                drawCircle(color,w*.105f,dot)
            }
        }
        // Use the free space below short columns without covering a long run.
        val badge = min(size.width / 11f, size.height * .075f)
        val stripY = size.height - badge * .81f
        val room = (0..9).all { col ->
            l.pos(SpPick(col,max(0,b.piles[col].lastIndex))).y + h < stripY - badge * .8f
        }
        if (room && active && drag == null) {
            for (i in 0..7) {
                val at = Offset(center.x + (i-3.5f)*badge*1.14f,stripY)
                val suit = b.finished.getOrNull(i)
                if (suit == null) {
                    drawCircle(c.ink.copy(alpha=.23f),badge*.31f,at,style=Stroke(badge*.042f))
                    drawCircle(c.ink.copy(alpha=.14f),badge*.084f,at)
                } else {
                    drawCircle(c.accent,badge*.485f,at)
                    drawCircle(paper,badge*.426f,at)
                    label(spSuits[suit],at,badge*.63f,if (suit%2 == 1) red else dark)
                }
            }
        }
        if (selected != null && drag != null && b.pickable(selected)) {
            val cards = b.piles[selected.pile]
            for (i in selected.index..cards.lastIndex) {
                val at = l.pos(SpPick(selected.pile,i)) + drag
                card(at,cards[i],false,selected.pile,i==cards.lastIndex,i==selected.index)
            }
        }
    }
}

