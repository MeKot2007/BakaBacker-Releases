package com.myplayer.app

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.clickable
import androidx.compose.ui.geometry.CornerRadius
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

import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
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

private const val BEAT_PREFS = "baka_comm_beatflight_prefs"
private const val BEAT_HEIGHT = 540f
private const val BEAT_X = 76f
private const val BEAT_RADIUS = 14f
private const val BEAT_HALF = 19f
private const val BEAT_EDGE = 12f
private const val BEAT_GRAVITY = 975f
private const val BEAT_KICK = -276f

internal enum class BeatPhase { READY, ARMED, RUNNING, PAUSED, OVER }
internal enum class BeatPilot(val label: String, val theme: AppTheme) {
    COMET("Комета", AppTheme.MIKU),
    RUBY("Руби", AppTheme.TETO),
    RAY("Луч", AppTheme.NERU),
    MINT("Мята", AppTheme.GUMI)
}

internal class BeatGate(var x: Float, val mid: Float, val gap: Float) {
    var scored = false
    var collected = false
    var open = false

    // Circle against the nearest point of either speaker stack.
    fun touches(y: Float): Boolean {
        val dx = max(0f, abs(x - BEAT_X) - BEAT_HALF)
        val dy = max(0f, gap * .5f - abs(y - mid))
        return dx * dx + dy * dy < BEAT_RADIUS * BEAT_RADIUS
    }
}

internal class BeatFlight(
    best: Int,
    pilotIndex: Int,
    private val random: kotlin.random.Random = kotlin.random.Random.Default
) {
    var phase by mutableStateOf(BeatPhase.READY)
    var pilot by mutableStateOf(BeatPilot.values().getOrElse(pilotIndex) { BeatPilot.COMET })
    var score by mutableIntStateOf(0)
    var record by mutableIntStateOf(best)
    var charge by mutableIntStateOf(0)
    var frame by mutableIntStateOf(0)
    var round by mutableIntStateOf(0)
    var gatesPassed by mutableIntStateOf(0)
    val gates = ArrayList<BeatGate>(8)
    var y = BEAT_HEIGHT / 2f
    var vy = 0f
    var distance = 0f
    var blink = 0f
    var wing = 0f
    var flash = 0f
    var flashY = 0f
    var saved = false
    var resumeDelay = 0f
    val shield get() = charge == 4
    val speed get() = 120f + min(62f, gatesPassed * 1.65f)

    init { resetRoute() }

    private fun resetRoute() {
        gates.clear()
        gates.add(BeatGate(292f, BEAT_HEIGHT / 2f, 194f))
        replenish()
    }

    private fun replenish() {
        while (gates.last().x < 1050f) {
            val previous = gates.last()
            val difficulty = min(1f, (gatesPassed + gates.size) / 38f)
            val delta = (random.nextFloat() * 2f - 1f) * (77f + 32f * difficulty)
            val center = (previous.mid + delta).coerceIn(145f, BEAT_HEIGHT - 145f)
            gates.add(BeatGate(previous.x + 185f + random.nextFloat() * 19f,
                center, 184f - difficulty * 56f))
        }
    }

    fun start() {
        score = 0
        charge = 0
        gatesPassed = 0
        y = BEAT_HEIGHT / 2f
        vy = 0f
        distance = 0f
        flash = 0f
        blink = 0f
        wing = 0f
        saved = false
        resumeDelay = 0f
        resetRoute()
        round++
        frame++
        phase = BeatPhase.ARMED
    }

    fun pause() {
        if (phase == BeatPhase.RUNNING) phase = BeatPhase.PAUSED
    }

    fun resume() {
        if (phase == BeatPhase.PAUSED) {
            resumeDelay = .65f
            phase = BeatPhase.RUNNING
        }
    }

    fun flap() {
        if (phase == BeatPhase.ARMED) phase = BeatPhase.RUNNING
        if (phase != BeatPhase.RUNNING) return
        resumeDelay = 0f
        wing = .21f
        vy = BEAT_KICK
    }

    private fun burst(wasRescue: Boolean) {
        saved = wasRescue
        flashY = y
        flash = .38f
    }

    private fun collide(gate: BeatGate?): Int {
        if (!shield) {
            phase = BeatPhase.OVER
            return 4
        }
        charge = 0
        burst(true)
        blink = .72f
        if (gate != null) {
            gate.open = true
            gate.collected = true
            vy = (gate.mid - y).coerceIn(-180f, 95f)
        } else {
            y = y.coerceIn(44f, BEAT_HEIGHT - 44f)
            vy = if (y < BEAT_HEIGHT / 2f) 62f else BEAT_KICK
        }
        return 3
    }

    fun step(dt: Float): Int {
        if (phase != BeatPhase.RUNNING || dt <= 0f) return 0
        if (resumeDelay > 0f) {
            resumeDelay = max(0f, resumeDelay - dt)
            return 0
        }
        val dx = speed * dt
        distance += dx
        wing = max(0f, wing - dt)
        flash = max(0f, flash - dt)
        blink = max(0f, blink - dt)
        y += vy * dt + .5f * BEAT_GRAVITY * dt * dt
        vy = min(440f, vy + BEAT_GRAVITY * dt)
        var event = 0
        if (y < BEAT_EDGE + BEAT_RADIUS || y > BEAT_HEIGHT - BEAT_EDGE - BEAT_RADIUS) {
            event = collide(null)
            if (phase == BeatPhase.OVER) return event
        }
        for (i in gates.indices) {
            val gate = gates[i]
            gate.x -= dx
            if (!gate.open && gate.touches(y)) {
                if (blink > 0f) gate.open = true
                else {
                    event = collide(gate)
                    if (phase == BeatPhase.OVER) return event
                }
            }
            val sx = gate.x - BEAT_X
            val sy = gate.mid - y
            if (!gate.collected && !gate.open && sx*sx + sy*sy <= 26f*26f) {
                gate.collected = true
                charge = min(4, charge + 1)
                score += 1
                burst(false)
                event = max(event, 2)
            }
            if (!gate.scored && gate.x + BEAT_HALF + BEAT_RADIUS < BEAT_X) {
                gate.scored = true
                gatesPassed++
                score += 1
                event = max(event, 1)
            }
        }
        record = max(record, score)
        if (gates.first().x < -40f) gates.removeAt(0)
        replenish()
        return event
    }
}

private val beatCyan = Color(0xFF00F2EA)
private val beatMagenta = Color(0xFFFF0050)
private val beatCardBlack = Color(0xFF0A0A0C)

private data class BeatColors(
    val screenBg: Color, val field: Color, val card: Color, val ink: Color,
    val accent: Color, val secondary: Color, val border: Color,
    val neon: Boolean, val simple: Boolean, val isGlitch: Boolean
) {
    val classic = !neon && !simple
    val onAccent = if (accent.luminance() > 0.52f) Color.Black else Color.White
}

private fun beatPalette(
    appTheme: AppTheme, gameTheme: GameTheme, secondary: AppTheme,
    amoledBlack: Boolean, vividTheme: Boolean, isGlitch: Boolean
): BeatColors {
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
    val card = if (amoledBlack) beatCardBlack else base.surface
    val field = when {
        amoledBlack -> beatCardBlack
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
        isGlitch && secondary == AppTheme.GLITCH -> if (neon || simple) beatCyan else beatMagenta
        dark && secondary.isLight -> appThemeColorScheme(secondary, true, vividTheme).primary
        !dark && (secondary == AppTheme.DARK || secondary == AppTheme.GLITCH) -> base.onBackground
        else -> appThemeColorScheme(secondary, false, vividTheme).primary
    }
    val accent = visible(base.primary)
    val border = if (neon) accent else lerp(base.surfaceVariant, accent, if (simple) .22f else .56f)
    return BeatColors(bg, field, card, base.onBackground, accent, visible(other), border, neon, simple, isGlitch)
}

/** Текущий полёт: проверке нужно заглянуть в игру снаружи. */
internal object BeatFlightSession {
    @Volatile
    var game: BeatFlight? = null
}

@Composable
fun CommunityBeatFlightScreen(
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
    val prefs = remember(context) { context.getSharedPreferences(BEAT_PREFS, Context.MODE_PRIVATE) }
    val game = remember { BeatFlight(prefs.getInt("best", 0), prefs.getInt("pilot", 0)) }
    // Desktop: удержание ЛКМ или Space — непрерывный взмах вместо отдельных касаний
    val keyboardControl = AppPlatform.current.handlesGameKeys
    var holding by remember { mutableStateOf(false) }
    DisposableEffect(game) {
        BeatFlightSession.game = game
        onDispose { if (BeatFlightSession.game === game) BeatFlightSession.game = null }
    }
    val vividTheme = LocalIsVividTheme.current
    val isGlitch = LocalIsGlitchTheme.current
    val colors = remember(appTheme, gameTheme, gameSecondaryTheme, amoledBlack, vividTheme, isGlitch) {
        beatPalette(appTheme, gameTheme, gameSecondaryTheme, amoledBlack, vividTheme, isGlitch)
    }
    val owner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    fun save() {
        prefs.edit().putInt("best", game.record).putInt("pilot", game.pilot.ordinal).apply()
        GlobalLeaderboardManager.submitScore(context, LeaderboardGame.BEAT_FLIGHT, game.record)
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
    val armed = game.phase == BeatPhase.ARMED
    val running = game.phase == BeatPhase.RUNNING
    val paused = game.phase == BeatPhase.PAUSED
    val ready = game.phase == BeatPhase.READY
    val round = game.round
    val pilots = remember { BeatPilot.values() }
    val suits = remember(amoledBlack, vividTheme, colors) {
        pilots.map { p ->
            val raw = appThemeColorScheme(p.theme, amoledBlack, vividTheme).primary
            if (abs(raw.luminance() - colors.field.luminance()) < .15f) lerp(raw, colors.ink, .32f) else raw
        }
    }
    LaunchedEffect(game.phase, round) {
        if (!running) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (game.phase == BeatPhase.RUNNING && game.round == round) {
            val now = withFrameNanos { it }
            if (game.phase != BeatPhase.RUNNING || game.round != round) break
            val rawDt = (now - previous) / 1_000_000_000f
            val dt = rawDt.coerceIn(0f, .05f)
            previous = now
            if (keyboardControl && holding) game.flap()
            val n = ceil(dt * 120f).toInt().coerceAtLeast(1)
            var event = 0
            repeat(n) { event = max(event, game.step(dt / n)) }
            game.frame++
            if (event >= 3) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            else if (event == 2) tap()
            if (game.phase == BeatPhase.OVER) save()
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
            .gameKeys(onReleaseAll = { holding = false }) { event ->
                when {
                    // Enter — главная кнопка: старт, заново, продолжить
                    // фазу читаем у движка, а не из снимка композиции: пауза может встать и между кадрами
                    event.pressed(Key.Enter) && game.phase != BeatPhase.RUNNING -> {
                        tap()
                        if (game.phase == BeatPhase.PAUSED) game.resume() else game.start()
                        true
                    }
                    event.pressed(Key.Spacebar) -> {
                        holding = true
                        game.flap()
                        true
                    }
                    event.released(Key.Spacebar) -> {
                        holding = false
                        true
                    }
                    else -> false
                }
            },
        color = colors.screenBg
    ) {
        val suit = suits[game.pilot.ordinal]
        val control = if (!running && !armed) Modifier else Modifier.pointerInput(game, round) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                game.flap()
                if (keyboardControl) {
                    // удержание кнопки мыши = взмах каждый кадр
                    holding = true
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                        }
                    } finally {
                        holding = false
                    }
                }
            }
        }
        AdaptiveGameScaffold(
            playfieldAspectRatio = 930f / 540f,
            contentPadding = PaddingValues(horizontal = 10.dp),
            top = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Close, "Закрыть", tint = colors.ink)
                    }
                    Column(Modifier.weight(1f)) {
                        ChromaticGlitchText(text = "На волне", enabled = isGlitch, color = colors.ink, fontWeight = FontWeight.Bold,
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
                        leaderboardGame = LeaderboardGame.BEAT_FLIGHT,
                        onRestart = { tap(); save(); game.start() },
                        restartLabel = "Заново",
                        onMenuOpened = {
                            if (running) {
                                game.pause()
                                save()
                            }
                        },
                        isPaused = paused,
                        onResume = { game.resume() }
                    )
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Счёт  ${game.score}", color = colors.ink, fontWeight = FontWeight.Black,
                        style = MaterialTheme.typography.titleMedium)
                    Canvas(Modifier.size(86.dp, 23.dp)) {
                        for (i in 0..3) {
                            val color = if (i < game.charge) colors.secondary else colors.ink.copy(alpha = .26f)
                            beatNote(Offset(size.width * (i+.5f)/4f,center.y),size.height*.4f,color)
                        }
                    }
                    Text("Рекорд  ${game.record}", color = colors.ink, style = MaterialTheme.typography.labelLarge)
                }
            }
        ) {
            Column(Modifier.fillMaxSize().then(control).testTag("beat-field")) {
                if (keyboardControl) {
                    GameKeyHints(
                        hints = listOf("ЛКМ" to "взмах", "Space" to "взмах", "Enter" to "старт"),
                        capColor = colors.screenBg,
                        borderColor = colors.ink.copy(alpha = .25f),
                        textColor = colors.ink,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                    )
                }
                Box(Modifier.fillMaxWidth().weight(1f)
                    .chromaticSplitShape(enabled = isGlitch, shape = boardShape)
                    .clip(boardShape).background(colors.field)
                    .border(if (colors.neon) 1.5.dp else 1.dp, colors.border, boardShape),
                    contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        game.frame
                        val k = min(size.width / 280f, size.height / BEAT_HEIGHT)
                        if (k > 0f) {
                            val width = min(size.width / k, 930f)
                            val origin = Offset(center.x - width * k / 2f, center.y - BEAT_HEIGHT * k / 2f)
                            withTransform({
                                translate(origin.x, origin.y)
                                scale(k,k,Offset.Zero)
                            }) {
                                clipRect(0f,0f,width,BEAT_HEIGHT) { drawBeatField(game,colors,suit,width) }
                            }
                        }
                    }
                    if (armed) {
                        Text("Коснитесь для взлёта",
                            Modifier.align(Alignment.BottomCenter).padding(bottom = 34.dp)
                                .background(colors.card.copy(alpha = .96f),keyShape)
                                .border(1.dp,colors.border,keyShape).padding(horizontal = 18.dp, vertical = 10.dp),
                            color = colors.ink, fontWeight = FontWeight.Bold)
                    }
                    if (!running && !armed) {

                        Column(Modifier.padding(10.dp).widthIn(max = 370.dp)
                            .chromaticSplitShape(enabled = isGlitch, shape = keyShape)
                            .clip(keyShape).background(colors.card.copy(alpha = .96f))
                            .border(1.dp, colors.border, keyShape)
                            .verticalScroll(rememberScrollState()).padding(15.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            ChromaticGlitchText(text = when {
                                ready -> "На волне"
                                paused -> "Пауза"
                                else -> "Полёт окончен"
                            }, enabled = isGlitch, color = colors.ink, style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Black)
                            Text("Счёт  ${game.score}    ·    Рекорд  ${game.record}", color = colors.ink,
                                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                            if (!paused) {
                                Text("Палитра пилота · ${game.pilot.theme.name}", color = colors.ink,
                                    style = MaterialTheme.typography.labelMedium)
                                Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    for (pilot in pilots) {
                                        val active = pilot == game.pilot
                                        val tint = suits[pilot.ordinal]
                                        val shape = RoundedCornerShape(13.dp)
                                        Column(Modifier.weight(1f).clip(shape)
                                            .background(tint.copy(alpha = if (active) .18f else .05f))
                                            .border(if (active) 2.dp else 1.dp,
                                                if (active) tint else colors.border.copy(alpha = .45f), shape)
                                            .clickable { game.pilot = pilot; tap(); save() }
                                            .padding(vertical = 7.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally) {
                                            Canvas(Modifier.fillMaxWidth().height(62.dp)) {
                                                beatAvatar(center,
                                                    min(size.width/66f,size.height/60f),pilot,tint,colors,0f,0f)
                                            }
                                            Text(pilot.label, color = colors.ink, maxLines = 1,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                                        }
                                    }
                                }
                            }
                            Text(if (paused) "Каждые четыре ноты дают щит от одного столкновения. Щиты не суммируются."
                                else if (!ready) "Ворот пройдено: ${game.gatesPassed}    ·    Нот собрано: ${game.score - game.gatesPassed}"
                                else "Касайтесь экрана, чтобы взлетать. Пролетайте между колонками и собирайте ноты.",
                                color = colors.ink, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                            Button(onClick = {
                                tap()
                                if (paused) game.resume() else game.start()
                            }, colors = buttonColors, shape = keyShape, modifier = Modifier.fillMaxWidth()
                                .height(48.dp).chromaticSplitShape(enabled = isGlitch, shape = keyShape)) {
                                Text(if (paused) "Продолжить" else if (ready) "На старт" else "Ещё раз",
                                    fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                Text(when {
                    !running && !armed -> "+1 за ворота   ·   +1 за ноту"
                    game.shield -> "Щит защитит от одного столкновения"
                    else -> "Ноты  ${game.charge} / 4   ·   Соберите четыре для щита"
                }, Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    color = colors.ink, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun DrawScope.beatNote(p: Offset, r: Float, color: Color) {
    drawOval(color, p + Offset(-.72f,.2f)*r, Size(.94f*r,.71f*r))
    drawLine(color,p+Offset(.1f,.51f)*r,p+Offset(.1f,-.82f)*r,r*.25f,StrokeCap.Round)
    drawLine(color,p+Offset(.1f,-.82f)*r,p+Offset(.69f,-.54f)*r,r*.32f,StrokeCap.Round)
}

private fun DrawScope.beatAvatar(
    pos: Offset, factor: Float, pilot: BeatPilot, suit: Color, c: BeatColors,
    tilt: Float, flap: Float
) {
    val ink = lerp(Color.Black,suit,.17f)
    val shine = lerp(Color.White,suit,.1f)
    val shell = lerp(suit,ink,.25f)
    withTransform({
        translate(pos.x,pos.y)
        scale(factor,factor,Offset.Zero)
        rotate(tilt,Offset.Zero)
    }) {
        fun stroke(a: Offset,b: Offset,w: Float,tint: Color) {
            drawLine(ink,a,b,w+2.6f,StrokeCap.Round)
            drawLine(tint,a,b,w,StrokeCap.Round)
        }
        fun disc(center: Offset,r: Float,fill: Color) {
            drawCircle(ink,r+1.4f,center)
            drawCircle(fill,r,center)
        }
        if (c.neon) {
            drawCircle(suit.copy(alpha=.1f),31f,Offset.Zero)
            drawCircle(suit.copy(alpha=.21f),25f,Offset.Zero)
        }
        if (c.isGlitch) {
            drawCircle(beatCyan.copy(alpha=.82f),20f,Offset(-3f,-1f))
            drawCircle(beatMagenta.copy(alpha=.82f),20f,Offset(3f,1f))
            drawCircle(Color.White,20f,Offset.Zero)
        }
        // Each helmet has a unique silhouette and a matching pair of fins.
        when (pilot) {
            BeatPilot.COMET -> {
                stroke(Offset(-6f,-13f),Offset(-12f,-24f),2.6f,shine)
                disc(Offset(-12f,-24f),4.3f,suit)
                stroke(Offset(4f,-13f),Offset(8f,-20f),3f,suit)
            }
            BeatPilot.RUBY -> {
                stroke(Offset(-8f,-12f),Offset(-16f,-24f),7f,suit)
                stroke(Offset(4f,-12f),Offset(3f,-26f),7f,suit)
                drawLine(shine,Offset(-9f,-14f),Offset(-16f,-24f),2.2f,StrokeCap.Round)
                drawLine(shine,Offset(4f,-14f),Offset(3f,-26f),2.2f,StrokeCap.Round)
            }
            BeatPilot.RAY -> {
                for (i in -2..2) {
                    val angle = i*.49f
                    val v = Offset(sin(angle),-cos(angle))
                    stroke(v*13f,v*24f,4.7f,suit)
                }
            }
            BeatPilot.MINT -> {
                stroke(Offset(-1f,-14f),Offset(-1f,-21f),3f,shell)
                stroke(Offset(-2f,-20f),Offset(-12f,-25f),6f,suit)
                stroke(Offset(0f,-21f),Offset(7f,-26f),6f,suit)
            }
        }
        disc(Offset.Zero,17.5f,suit)
        if (c.classic) {
            drawArc(shine.copy(alpha=.76f),208f,80f,false,Offset(-15f,-15f),Size(30f,30f),style=Stroke(2.5f))
        }
        drawRoundRect(ink,Offset(-9f,-10f),Size(27f,21f),CornerRadius(10f))
        if (c.classic) drawRoundRect(shine.copy(alpha=.13f),Offset(-5f,-8.5f),Size(19f,5f),CornerRadius(3f))
        for (i in 0..1) {
            val x = .4f+i*10f
            if (pilot == BeatPilot.RAY) {
                drawLine(shine,Offset(x-2f,0f),Offset(x,-3f),2f,StrokeCap.Round)
                drawLine(shine,Offset(x,-3f),Offset(x+2f,0f),2f,StrokeCap.Round)
            } else {
                drawLine(shine,Offset(x,-3f),Offset(x,.7f),2.8f,StrokeCap.Round)
            }
        }
        drawArc(shine,5f,170f,false,Offset(3.2f,2.1f),Size(4.5f,3.8f),style=Stroke(1.6f))
        stroke(Offset(-6f,13f),Offset(9f,13f),5.2f,shine)
        rotate(-20f+flap*64f,Offset(-12f,4f)) {
            stroke(Offset(-13f,4f),Offset(-29f,-4f),6.2f,shine)
            stroke(Offset(-14f,7f),Offset(-26f,5f),4.5f,suit)
        }
        disc(Offset(-13f,1f),7.6f,shell)
        drawCircle(suit,5.6f,Offset(-13f,1f))
        beatNote(Offset(-13f,1f),4.2f,if (suit.luminance()>.52f) Color.Black else Color.White)
    }
}

private fun DrawScope.beatTower(x: Float, end: Float, top: Boolean, c: BeatColors, ghost: Boolean) {
    val dir = if (top) -1f else 1f
    val length = if (top) end else BEAT_HEIGHT-end
    val tint = if (top) c.accent else c.secondary
    val alpha = if (ghost) .16f else 1f
    val fill = lerp(c.field,tint,if (c.simple) .44f else .26f).copy(alpha=alpha)
    val light = tint.copy(alpha=alpha)
    val corner = CornerRadius(6f)
    val start = Offset(x-BEAT_HALF, if (top) -6f else end)
    val bounds = Size(2f*BEAT_HALF,length+6f)
    if (c.neon) {
        drawRoundRect(light.copy(alpha=.07f*alpha),start-Offset(8f,8f),Size(bounds.width+16f,bounds.height+16f),CornerRadius(14f))
        drawRoundRect(light.copy(alpha=.17f*alpha),start-Offset(4f,4f),Size(bounds.width+8f,bounds.height+8f),CornerRadius(10f))
    }
    drawRoundRect(fill,start,bounds,corner)
    drawRoundRect(light,start,bounds,corner,style=Stroke(2f))
    if (c.classic) {
        drawLine(Color.White.copy(alpha=.28f*alpha),Offset(x-16f,end+dir*6f),Offset(x-16f,end+dir*length),2.4f)
        drawLine(Color.Black.copy(alpha=.24f*alpha),Offset(x+16f,end+dir*6f),Offset(x+16f,end+dir*length),3.2f)
    }
    val hub = Offset(x,end+dir*21f)
    drawCircle(light,14f,hub)
    drawCircle(c.field.copy(alpha=alpha),11f,hub)
    drawCircle(light,6.6f,hub)
    if (!c.simple) {
        drawCircle(c.field.copy(alpha=.48f*alpha),3.7f,hub)
        for (i in 0 until ((length-39f)/12f).toInt()) {
            val y = end+dir*(44f+i*12f)
            drawLine(tint.copy(alpha=alpha*(if (i%4==0) .86f else .47f)),
                Offset(x-10f,y),Offset(x+10f,y),4.5f,StrokeCap.Round)
        }
    }
    drawLine(light,Offset(x-13f,end+dir*1.5f),Offset(x+13f,end+dir*1.5f),3.2f,StrokeCap.Round)
}

private fun DrawScope.drawBeatField(g: BeatFlight, c: BeatColors, suit: Color, width: Float) {
    val distance = g.distance
    if (!c.simple) {
        val moon = Offset(width*.71f-distance*.026f% (width+160f),118f)
        val centerMoon = if (moon.x < -80f) moon + Offset(width+160f,0f) else moon
        drawCircle(c.secondary.copy(alpha=.095f),72f,centerMoon)
        drawCircle(c.secondary.copy(alpha=.12f),59f,centerMoon)
        drawCircle(c.secondary.copy(alpha=.16f),45f,centerMoon,style=Stroke(1.4f))
        drawCircle(c.field,16f,centerMoon)
        drawCircle(c.secondary.copy(alpha=.28f),6f,centerMoon)
        if (c.neon) {
            val line = c.accent.copy(alpha=.08f)
            for (i in 0..(width/36f).toInt()+1) {
                val x = i*36f-distance*.25f%36f
                drawLine(line,Offset(x,0f),Offset(x,BEAT_HEIGHT),1f)
            }
            for (i in 1..14) drawLine(line,Offset(0f,i*36f),Offset(width,i*36f),1f)
        }
        for (i in 0..52) {
            val span = width+16f
            val x = ((i*97f+span-distance*(.08f+i%3*.065f)%span)%span)-8f
            val y = 31f+(i*83%461)
            if (i%8==0) beatNote(Offset(x,y),6f,c.ink.copy(alpha=.18f))
            else drawCircle(c.ink.copy(alpha=.19f),.8f+.38f*(i%3),Offset(x,y))
        }
        // Two layers of scrolling equalizer bars.
        for (j in 0..1) {
            val scroll = distance*(.14f+.19f*j)
            val index = (scroll/14f).toInt()
            for (i in 0..(width/14f).toInt()+1) {
                val x = 14f*i-scroll%14f
                val h = 23f + (1f+sin((i+index)*1.13f+j*7f))*(31f-17f*j)
                drawRoundRect((if (j==0) c.accent else c.secondary).copy(alpha=.095f+j*.05f),
                    Offset(x,BEAT_HEIGHT-h),Size(11f,h),CornerRadius(3f))
            }
        }
    }
    for (i in g.gates.indices) {
        val gate = g.gates[i]
        val x = gate.x
        if (x > width+30f) break
        val upper = gate.mid-gate.gap/2f
        val lower = gate.mid+gate.gap/2f
        beatTower(x,upper,true,c,gate.open)
        beatTower(x,lower,false,c,gate.open)
        if (!gate.collected && !gate.open) {
            val p = Offset(x,gate.mid)
            if (!c.simple) drawCircle(c.secondary.copy(alpha=.16f),18f+sin(distance*.04f)*2f,p)
            drawCircle(c.field,13.4f,p)
            drawCircle(c.secondary,13.4f,p,style=Stroke(1.6f))
            beatNote(p,9f,c.secondary)
        }
    }
    for (i in 0..1) {
        val y = if (i==0) 0f else BEAT_HEIGHT-BEAT_EDGE
        val tint = if (i==0) c.accent else c.secondary
        drawRect(tint.copy(alpha=.38f),Offset(0f,y),Size(width,BEAT_EDGE))
        val edge = if (i==0) BEAT_EDGE else y
        drawLine(tint,Offset(0f,edge),Offset(width,edge),1.6f)
        for (k in 0..(width/23f).toInt()+1) {
            val x = 23f*k-distance%23f
            drawLine(tint.copy(alpha=.6f),Offset(x,y+2f),Offset(x+6f,y+10f),2.4f)
        }
    }
    val p = Offset(BEAT_X,g.y)
    if (!c.simple) {
        for (i in 1..7) {
            val trail = p-Offset(i*9f+10f,g.vy*.012f*i+sin(i+distance*.062f)*2f)
            drawCircle(suit.copy(alpha=.56f-.071f*i),6f-.64f*i,trail)
        }
    }
    if (g.shield || g.blink > 0f) {
        drawCircle(suit.copy(alpha=.14f),27f,p)
        drawCircle(c.secondary.copy(alpha=.85f),26f,p,style=Stroke(1.9f))
        drawArc(c.ink.copy(alpha=.85f),distance*2f,63f,false,p-Offset(28f,28f),Size(56f,56f),style=Stroke(2f))
    }
    if (g.flash > 0f) {
        val f = g.flash/.38f
        val hit = Offset(BEAT_X,g.flashY)
        val tint = if (g.saved) suit else c.secondary
        drawCircle(tint.copy(alpha=f*.66f),18f+35f*(1f-f),hit,style=Stroke(2f))
        for (i in 0..7) {
            val a = i*PI.toFloat()/4f
            drawCircle(tint.copy(alpha=f),3f*f,hit+Offset(cos(a),sin(a))*(61f-34f*f))
        }
    }
    beatAvatar(p,.84f,g.pilot,suit,c,(g.vy*.071f).coerceIn(-18f,26f),g.wing/.21f)
    if (g.resumeDelay > 0f) drawCircle(c.ink.copy(alpha=.65f),30f+g.resumeDelay*52f,p,style=Stroke(2f))
}


