package com.myplayer.app

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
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
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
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

private const val PIN_PREFS = "baka_comm_pinball_prefs"
private const val PIN_RADIUS = 9f
internal enum class PinPhase { READY, RUNNING, PAUSED, OVER }
private data class PinRail(val a: Offset, val b: Offset, val kick: Boolean = false)
private val pinPosts = listOf(Offset(104f, 142f), Offset(226f, 142f), Offset(165f, 234f))
private val pinRails = buildList {
    fun rail(x: Float, y: Float, u: Float, v: Float, kick: Boolean = false) {
        add(PinRail(Offset(x,y), Offset(u,v), kick))
    }
    rail(16f, 116f, 16f, 456f)
    rail(116f, 16f, 244f, 16f)
    rail(344f, 116f, 344f, 576f)
    rail(314f, 123f, 314f, 576f)
    for (side in listOf(-1f, 1f)) {
        fun arc(i: Int): Offset {
            val a = i * PI.toFloat() / 28f
            return Offset(180f + side * (64f + 100f * sin(a)), 116f - 100f * cos(a))
        }
        for (i in 0 until 14) add(PinRail(arc(i), arc(i+1)))
        fun x(d: Float) = 165f + side * d
        rail(x(149f),456f,x(67f),519f)
        rail(x(102f),389f,x(102f),449f)
        rail(x(102f),449f,x(54f),477f)
        rail(x(54f),477f,x(102f),389f,true)
        rail(x(149f),273f,x(119f),316f,true)
        rail(x(119f),316f,x(149f),339f)
    }
}

private fun Offset.pinDot(other: Offset) = x * other.x + y * other.y

internal class PinFlipper(val side: Float) {
    val pivot = Offset(165f + side * 67f,519f)
    var angle = .43f
    var omega = 0f
    var pressed by mutableStateOf(false)
    var hold = 0f
    /** Флиппер держат пальцем/мышью либо клавишей (Desktop). */
    var pointerHeld = false
    var keyHeld = false

    fun refresh() {
        val next = pointerHeld || keyHeld
        if (next && !pressed) hold = .077f
        pressed = next
    }
    val tip get() = pivot + Offset(-side * cos(angle),sin(angle)) * 52f

    fun update(dt: Float) {
        val up = pressed || hold > 0f
        hold = max(0f, hold - dt)
        val next = (angle + dt * if (up) -14f else 8f).coerceIn(-.51f,.43f)
        omega = -side * (next-angle) / dt
        angle = next
    }
}

internal class PinTable(best: Int) {
    var phase by mutableStateOf(PinPhase.READY)
    var score by mutableIntStateOf(0)
    var record by mutableIntStateOf(best)
    var balls by mutableIntStateOf(3)
    var multiplier by mutableIntStateOf(1)
    var frame by mutableIntStateOf(0)
    val left = PinFlipper(-1f)
    val right = PinFlipper(1f)
    val flippers = listOf(left, right)
    var ball = Offset(329f,534f)
    var speed = Offset.Zero
    var launching = true
    val glow = FloatArray(3)
    var lit = 0
    var burst = Offset.Zero
    var flash = 0f

    private var quiet = 0f
    private var gate = 0f
    private var strike = false

    fun release() {
        // клавиша может остаться зажатой: следующий кадр флиппера поднимет его снова
        left.pointerHeld = false
        right.pointerHeld = false
        left.pressed = false
        right.pressed = false
        left.hold = 0f
        right.hold = 0f
    }

    /** Фокус ушёл или экран закрылся — отпустить и клавиатурные флипперы. */
    fun releaseKeys() {
        left.keyHeld = false
        right.keyHeld = false
        left.refresh()
        right.refresh()
    }

    fun pause() {
        release()
        if (phase == PinPhase.RUNNING) phase = PinPhase.PAUSED
    }

    fun start() {
        score = 0
        balls = 3
        launch()
    }

    fun launch() {
        release()
        left.angle = .43f
        right.angle = .43f
        ball = Offset(329f,534f)
        speed = Offset(0f,-(1210f + (3-balls)*38f))
        launching = true
        quiet = 0f
        gate = 0f
        lit = 0
        multiplier = 1

        flash = 0f
        glow.fill(0f)
        phase = PinPhase.RUNNING
        frame++
    }

    private fun award(value: Int) {
        score += value * multiplier
        record = max(record, score)
        flash = .22f
        burst = ball
        strike = true
    }

    // Resolve contact against a capsule in the local frame of its moving surface.
    private fun contact(a: Offset, b: Offset, width: Float, bounce: Float,
                        omega: Float = 0f, kick: Float = 0f): Float {
        val line = b-a
        val u = ((ball-a).pinDot(line) / max(.001f,line.pinDot(line))).coerceIn(0f,1f)
        val arm = line * u
        val diff = ball - (a+arm)
        val limit = PIN_RADIUS + width
        val squared = diff.pinDot(diff)
        if (squared >= limit*limit) return 0f
        val d = sqrt(squared)
        val normal = if (d < .001f) Offset(0f,-1f) else diff / d
        ball += normal * (limit-d+.015f)
        val surface = Offset(-arm.y, arm.x) * omega
        val incoming = (surface-speed).pinDot(normal)
        if (incoming <= 0f) return 0f
        speed += normal * ((1f+bounce)*incoming + kick)
        return incoming
    }

    private fun bat(f: PinFlipper, dt: Float) {
        f.update(dt)
        val impact = contact(f.pivot, f.tip, 7f, .68f, f.omega)
        if (impact > 80f && f.omega * f.side > 0f && ball.y < f.pivot.y + 16f) {
            speed = Offset(speed.x, min(speed.y, -680f))
            strike = true
        }
    }

    fun step(dt: Float): Boolean {
        if (phase != PinPhase.RUNNING || dt <= 0f) return false
        strike = false

        gate = max(0f, gate-dt)
        flash = max(0f, flash-dt)
        speed = (speed + Offset(0f, 930f * dt)) * (1f - .085f * dt)
        ball += speed * dt
        if (ball.x < 304f) launching = false
        if (!launching) contact(Offset(314f,123f), Offset(344f,123f), 3f, .85f)
        for (rail in pinRails) {
            val active = rail.kick && gate <= 0f
            val hit = contact(rail.a, rail.b, 4f, .83f, kick = if (active) 235f else 0f)
            if (active && hit > 0f) {
                gate = .095f
                award(25)
            }
        }
        for (i in pinPosts.indices) {
            val p = pinPosts[i]
            glow[i] = max(0f, glow[i]-dt)
            val live = glow[i] < .16f
            if (contact(p,p,27f,.94f,kick = if (live) 335f else 0f) > 0f && live) {
                glow[i] = .25f
                award(100)
                lit = lit or (1 shl i)
                if (lit == 7) {
                    award(300)
                    multiplier = min(5,multiplier+1)
                    lit = 0
                }
            }
        }
        bat(left,dt)
        bat(right,dt)
        val magnitude = speed.getDistance()
        if (magnitude > 1420f) speed *= 1420f/magnitude
        quiet = if (magnitude < 42f) quiet + dt else 0f
        if (quiet > 1.65f) {
            speed = Offset(if (ball.x < 165f) 155f else -155f, -360f)
            quiet = 0f
        }
        if (ball.y > 603f) {
            release()
            balls--
            phase = if (balls == 0) PinPhase.OVER else PinPhase.READY
            return true
        }
        return strike
    }
}

private val pinCyan = Color(0xFF00F2EA)
private val pinMagenta = Color(0xFFFF0050)
private val pinCardBlack = Color(0xFF0A0A0C)

private data class PinColors(
    val screenBg: Color, val field: Color, val card: Color, val ink: Color,
    val accent: Color, val bumper: Color, val border: Color,
    val neon: Boolean, val simple: Boolean, val isGlitch: Boolean
) {
    val classic = !neon && !simple
    val onAccent = if (accent.luminance() > 0.52f) Color.Black else Color.White
}

private fun pinPalette(
    appTheme: AppTheme, gameTheme: GameTheme, secondary: AppTheme,
    amoledBlack: Boolean, vividTheme: Boolean, isGlitch: Boolean
): PinColors {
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
    val card = if (amoledBlack) pinCardBlack else base.surface
    val field = when {
        amoledBlack -> pinCardBlack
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
        isGlitch && secondary == AppTheme.GLITCH -> if (neon || simple) pinCyan else pinMagenta
        dark && secondary.isLight -> appThemeColorScheme(secondary, true, vividTheme).primary
        !dark && (secondary == AppTheme.DARK || secondary == AppTheme.GLITCH) -> base.onBackground
        else -> appThemeColorScheme(secondary, false, vividTheme).primary
    }
    val accent = visible(base.primary)
    val border = if (neon) accent else lerp(base.surfaceVariant, accent, if (simple) .22f else .56f)
    return PinColors(bg, field, card, base.onBackground, accent, visible(other), border, neon, simple, isGlitch)
}

/** Текущий стол: проверке нужно заглянуть в игру снаружи. */
internal object PinballSession {
    @Volatile
    var game: PinTable? = null
}

@Composable
fun CommunityPinballScreen(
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
    val prefs = remember(context) { context.getSharedPreferences(PIN_PREFS, Context.MODE_PRIVATE) }
    val game = remember { PinTable(prefs.getInt("best", 0)) }
    // Desktop: флипперы на клавишах
    val keyboardControl = AppPlatform.current.handlesGameKeys
    DisposableEffect(game) {
        PinballSession.game = game
        onDispose { if (PinballSession.game === game) PinballSession.game = null }
    }
    val vividTheme = LocalIsVividTheme.current
    val isGlitch = LocalIsGlitchTheme.current
    val colors = remember(appTheme, gameTheme, gameSecondaryTheme, amoledBlack, vividTheme, isGlitch) {
        pinPalette(appTheme, gameTheme, gameSecondaryTheme, amoledBlack, vividTheme, isGlitch)
    }
    val owner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    fun save() {
        prefs.edit().putInt("best", game.record).apply()
        GlobalLeaderboardManager.submitScore(context, LeaderboardGame.PINBALL, game.record)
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
    LaunchedEffect(game.phase) {
        if (game.phase != PinPhase.RUNNING) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (game.phase == PinPhase.RUNNING) {
            val now = withFrameNanos { it }
            if (game.phase != PinPhase.RUNNING) break
            val rawDt = (now - last) / 1_000_000_000f
            last = now
            val dt = rawDt.coerceIn(0f, .05f)
            if (keyboardControl) {
                game.left.refresh()
                game.right.refresh()
            }
            val steps = ceil(dt * 300f).toInt().coerceAtLeast(1)
            var hit = false
            for (i in 0 until steps) {
                if (game.phase != PinPhase.RUNNING) break
                if (game.step(dt / steps)) hit = true
            }
            game.frame++
            if (hit) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (game.phase != PinPhase.RUNNING) save()
        }
    }
    val running = game.phase == PinPhase.RUNNING
    val paused = game.phase == PinPhase.PAUSED
    val ready = game.phase == PinPhase.READY
    val boardShape = RoundedCornerShape(22.dp)
    val keyShape = RoundedCornerShape(17.dp)
    val buttonColors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
    val controls = if (!running) Modifier else Modifier.pointerInput(game) {
        awaitEachGesture {
            try {
                do {
                    val event = awaitPointerEvent()
                    var l = false
                    var r = false
                    for (change in event.changes) {
                        if (change.pressed) {
                            if (change.position.x < size.width / 2f) l = true else r = true
                        }
                        change.consume()
                    }
                    game.left.pointerHeld = l
                    game.right.pointerHeld = r
                    game.left.refresh()
                    game.right.refresh()
                } while (l || r)
            } finally {
                game.left.pointerHeld = false
                game.right.pointerHeld = false
                game.left.refresh()
                game.right.refresh()
            }
        }
    }
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .gameKeys(onReleaseAll = { game.releaseKeys() }) { event ->
                val left = event.key == Key.ShiftLeft || event.key == Key.Z
                val right = event.key == Key.ShiftRight || event.key == Key.M
                when {
                    // левый флиппер — левый Shift или Z, правый — правый Shift или M
                    event.type == KeyEventType.KeyDown && left -> {
                        game.left.keyHeld = true
                        game.left.refresh()
                        true
                    }
                    event.type == KeyEventType.KeyUp && left -> {
                        game.left.keyHeld = false
                        game.left.refresh()
                        true
                    }
                    event.type == KeyEventType.KeyDown && right -> {
                        game.right.keyHeld = true
                        game.right.refresh()
                        true
                    }
                    event.type == KeyEventType.KeyUp && right -> {
                        game.right.keyHeld = false
                        game.right.refresh()
                        true
                    }
                    // Space запускает шар, Enter — главная кнопка
                    event.pressed(Key.Spacebar) -> {
                        if (game.phase == PinPhase.READY) game.launch()
                        true
                    }
                    // фазу читаем у движка, а не из снимка композиции: пауза может встать и между кадрами
                    event.pressed(Key.Enter) && game.phase != PinPhase.RUNNING -> {
                        tap()
                        when (game.phase) {
                            PinPhase.READY -> game.launch()
                            PinPhase.OVER -> game.start()
                            PinPhase.PAUSED -> game.phase = PinPhase.RUNNING
                            else -> Unit
                        }
                        true
                    }
                    else -> false
                }
            },
        color = colors.screenBg
    ) {
        AdaptiveGameScaffold(
            playfieldAspectRatio = 360f / 600f,
            contentPadding = PaddingValues(horizontal = 10.dp),
            top = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Close, "Закрыть", tint = colors.ink)
                    }
                    Column(Modifier.weight(1f)) {
                        ChromaticGlitchText(text = "Пинбол", enabled = isGlitch, color = colors.ink, fontWeight = FontWeight.Bold,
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
                        leaderboardGame = LeaderboardGame.PINBALL,
                        onRestart = { tap(); save(); game.start() },
                        restartLabel = "Начать заново",
                        onMenuOpened = {
                            if (running) {
                                game.pause()
                                save()
                            }
                        },
                        isPaused = paused,
                        onResume = { game.phase = PinPhase.RUNNING }
                    )
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp, horizontal = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(game.score.toString().padStart(6,'0'), color = colors.ink,
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                    Text("×${game.multiplier}", color = colors.accent, fontWeight = FontWeight.Bold)
                    Text("Шары  ${game.balls}", color = colors.ink, fontWeight = FontWeight.Bold)
                }
            }
        ) {
            Column(Modifier.fillMaxSize().then(controls).testTag("pin-field")) {
                if (keyboardControl) {
                    GameKeyHints(
                        hints = listOf("LShift/Z" to "левый", "RShift/M" to "правый", "Space" to "запуск", "Enter" to "старт"),
                        capColor = colors.screenBg,
                        borderColor = colors.ink.copy(alpha = .25f),
                        textColor = colors.ink,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                    )
                }
                Box(Modifier.weight(1f).fillMaxWidth()
                    .chromaticSplitShape(enabled = isGlitch, shape = boardShape)
                    .clip(boardShape).border(if (colors.neon) 1.5.dp else 1.dp, colors.border, boardShape)
                    .background(colors.field), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        game.frame
                        val k = min(size.width/360f,size.height/600f)
                        if (k > 0f) withTransform({
                            translate(center.x - 180f*k,center.y - 300f*k)
                            scale(k,k,Offset.Zero)
                        }) { drawPinTable(game, colors, ready) }
                    }
                    if (!running) {
                        val title = when {
                            paused -> "Пауза"
                            !ready -> "Игра окончена"
                            game.balls == 3 -> "Пинбол · Орбита"
                            else -> "Шар ${4 - game.balls} из 3"
                        }
                        Column(
                            Modifier.padding(12.dp).widthIn(max = 320.dp)
                                .chromaticSplitShape(enabled = isGlitch, shape = keyShape)
                                .clip(keyShape).background(colors.card.copy(alpha = .95f))
                                .border(1.dp, colors.border, keyShape)
                                .verticalScroll(rememberScrollState()).padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            ChromaticGlitchText(text = title, enabled = isGlitch, color = colors.ink,
                                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("Счёт  ${game.score}    •    Рекорд  ${game.record}", color = colors.ink,
                                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                            Button(onClick = {
                                tap()
                                when (game.phase) {
                                    PinPhase.READY -> game.launch()
                                    PinPhase.OVER -> game.start()
                                    PinPhase.PAUSED -> game.phase = PinPhase.RUNNING
                                    else -> Unit
                                }
                            }, colors = buttonColors, shape = keyShape,
                                modifier = Modifier.height(48.dp).chromaticSplitShape(enabled = isGlitch, shape = keyShape)) {
                                Text(if (paused) "Продолжить" else if (ready) "Запуск" else "Ещё раз")
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (running) {
                        for (f in game.flippers) {
                            Box(Modifier.weight(1f).height(52.dp)
                                .chromaticSplitShape(enabled = isGlitch, shape = keyShape)
                                .background(if (f.pressed) colors.accent else colors.card, keyShape)
                                .border(1.dp, colors.border, keyShape), contentAlignment = Alignment.Center) {
                                Text(if (f.side < 0f) "↖  Левый" else "Правый  ↗",
                                    color = if (f.pressed) colors.onAccent else colors.ink, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        Text(if (ready && game.balls == 3) "Нажимайте на левую или правую половину экрана, чтобы отбивать шар."
                            else "Зажгите все три бампера, чтобы увеличить множитель до ×5.",
                            Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                            color = colors.ink, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

private val pinStar by lazy { Path().apply {
    repeat(8) { i ->
        val theta = i * PI.toFloat() / 4f
        val d = if (i % 2 == 0) 1f else .31f
        if (i == 0) moveTo(d, 0f) else lineTo(cos(theta) * d, sin(theta) * d)
    }
    close()
}
}

private val pinSides = floatArrayOf(-1f, 1f)
private val pinSlings by lazy { pinSides.map { side ->
    Path().apply {
        moveTo(165f + 102f * side, 389f)
        lineTo(165f + 102f * side, 449f)
        lineTo(165f + 54f * side, 477f)
        close()
    }
}
}

private fun DrawScope.drawPinTable(g: PinTable, c: PinColors, ready: Boolean) {
    val inset = c.field
    val rail = c.accent
    val gold = c.bumper
    fun bar(a: Offset, b: Offset, color: Color, width: Float) {
        drawLine(color,a,b,width,StrokeCap.Round)
    }
    fun star(p: Offset, r: Float, color: Color) {
        withTransform({ translate(p.x, p.y); scale(r, r, Offset.Zero) }) { drawPath(pinStar, color) }
    }
    if (c.neon) {
        val grid = rail.copy(alpha = .09f)
        for (x in 0..360 step 24) drawLine(grid, Offset(x.toFloat(),0f), Offset(x.toFloat(),600f), .8f)
        for (y in 0..600 step 24) drawLine(grid, Offset(0f,y.toFloat()), Offset(360f,y.toFloat()), .8f)
    }
    if (!c.simple) {
        for (i in 0..79) {
            val p = Offset(29f + i*73%270,60f + i*127%409)
            drawCircle(c.ink.copy(alpha = .14f + i%5*.055f),if (i%4 == 0) 1.5f else .8f,p)
        }
        val planet = Offset(165f,354f)
        val orbit = rail.copy(alpha = .27f)
        drawCircle(orbit,40f,planet,style = Stroke(2f))
        drawCircle(orbit,34f,planet,style = Stroke(1f))
        rotate(-21f,planet) {
            drawOval(orbit,planet-Offset(72f,13f),Size(144f,26f),style = Stroke(3f))
            drawCircle(gold,4f,planet+Offset(72f,0f))
        }
        star(planet,15f,gold.copy(alpha = .75f))
        star(Offset(165f,76f),10f,gold)
        star(Offset(143f,76f),4f,rail)
        star(Offset(187f,76f),4f,rail)
    }
    // Side lanes, slingshots and the one-way launch gate.
    for (index in pinSides.indices) {
        val side = pinSides[index]
        fun x(d: Float) = 165f + d*side
        drawPath(pinSlings[index],gold.copy(alpha = .2f))
        for (i in 0..2) drawCircle(gold,2.3f,Offset(x(90f-i*6f),426f+i*11f))
        repeat(3) { i ->
            val a = Offset(x(40f),431f+i*14f)
            bar(a,a+Offset(side*9f,7f),rail.copy(alpha = .5f),3f)
            bar(a,a+Offset(-side*9f,7f),rail.copy(alpha = .5f),3f)
        }
    }
    if (!g.launching) bar(Offset(314f,123f),Offset(344f,123f),rail,5f)
    for (r in pinRails) {
        val tint = if (r.kick) gold else rail
        if (c.neon) {
            bar(r.a,r.b,tint.copy(alpha = .07f),23f)
            bar(r.a,r.b,tint.copy(alpha = .19f),14f)
        }
        val bevel = Offset(1.5f, 1.5f)
        if (c.classic) bar(r.a+bevel,r.b+bevel,Color.Black.copy(alpha = .42f),10f)
        bar(r.a,r.b,tint,8f)
        if (c.classic) bar(r.a-bevel,r.b-bevel,Color.White.copy(alpha = .52f),2f)
    }
    repeat(4) { i ->
        val p = Offset(329f,246f + 52f*i)
        for (s in pinSides) bar(p,p+Offset(6f*s,8f),rail.copy(alpha = .66f),3f)
    }
    for (i in 0..5) {
        val y = 548f + i*5f
        bar(Offset(322f,y),Offset(336f,y),gold,2.5f)
    }
    for (i in pinPosts.indices) {
        val p = pinPosts[i]
        val on = g.lit and (1 shl i) != 0
        val color = if (on) rail else gold
        val fade = g.glow[i]*4f
        if (fade > 0f) drawCircle(color.copy(alpha = fade),44f-fade*15f,p,style = Stroke(3f))
        if (c.neon) {
            drawCircle(color.copy(alpha = .08f),40f,p)
            drawCircle(color.copy(alpha = .19f),33f,p)
        }
        if (c.classic) {
            drawCircle(Color.Black.copy(alpha = .45f),28f,p+Offset(2f,3f))
            drawCircle(Color.White.copy(alpha = .48f),28f,p-Offset(1f,1f))
        }
        drawCircle(color,27f,p)
        drawCircle(inset,23f,p)
        drawCircle(color,19f,p,style = Stroke(1.6f))
        if (on) drawCircle(color,16f,p)
        star(p,12f,if (on) inset else color)
        drawCircle(if (on) rail else gold.copy(alpha = .25f),5f,Offset(145f+i*20f,297f))
    }
    for (f in g.flippers) {
        val end = if (ready) f.pivot + Offset(-f.side*cos(.43f),sin(.43f))*52f else f.tip
        bar(f.pivot,end,inset,19f)
        bar(f.pivot,end,if (f.pressed) c.ink else gold,14f)
        drawCircle(inset,4f,f.pivot)
        drawCircle(rail,2f,f.pivot)
    }
    if (g.flash > 0f && !ready) {
        val t = g.flash/.22f
        repeat(8) { i ->
            val a = i * PI.toFloat()/4f
            val v = Offset(cos(a),sin(a))
            bar(g.burst + v*(32f-24f*t),g.burst + v*(40f-24f*t),gold.copy(alpha = t),2f)
        }
    }
    val p = if (ready) Offset(329f,534f) else g.ball
    if (!ready && !c.simple && g.speed.getDistance() > 150f) {
        for (i in 1..5) drawCircle(rail.copy(alpha = .29f-.05f*i),9f-i,p-g.speed*(i*.008f))
    }
    if (c.neon) {
        drawCircle(rail.copy(alpha = .12f), 21f, p)
        drawCircle(rail.copy(alpha = .29f), 15f, p)
    }
    if (c.isGlitch) {
        drawCircle(pinCyan.copy(alpha = .8f), 10f, p + Offset(-3f,-1f))
        drawCircle(pinMagenta.copy(alpha = .8f), 10f, p + Offset(3f,1f))
    }
    drawCircle(inset, 10.5f, p)
    drawCircle(if (c.isGlitch) Color.White else c.ink, PIN_RADIUS, p)
    if (c.classic) {
        drawCircle(lerp(c.ink, rail, .48f), 7f, p + Offset(1f,1f))
        drawCircle(Color.White, 2.6f, p - Offset(3f,4f))
    }
}
