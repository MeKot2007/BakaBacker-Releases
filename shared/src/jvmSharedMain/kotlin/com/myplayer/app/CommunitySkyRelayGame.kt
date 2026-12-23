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
import androidx.compose.ui.input.pointer.PointerEventType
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

private const val SKY_PREFS = "baka_comm_skyrelay_prefs"
private const val SKY_WIDTH = 360f
private const val SKY_HEIGHT = 560f
private const val SKY_GRAVITY = 1160f
private const val SKY_THRUST = 570f
internal enum class SkyPhase { READY, RUNNING, PAUSED, OVER }
internal enum class SkyPilot(val label: String, val theme: AppTheme) {
    COMET("Комета", AppTheme.MIKU),
    RUBY("Руби", AppTheme.TETO),
    RAY("Луч", AppTheme.NERU),
    MINT("Мята", AppTheme.GUMI)
}

internal class SkyPad(
    val origin: Float, val y: Float, val width: Float, val wave: Float,
    val offset: Float, var star: Boolean, val spring: Boolean
) {
    var x = origin
    var pulse = 0f
}

internal class SkyRun(best: Int, pilotIndex: Int, private val random: kotlin.random.Random = kotlin.random.Random.Default) {
    var phase by mutableStateOf(SkyPhase.READY)
    var pilot by mutableStateOf(SkyPilot.values().getOrElse(pilotIndex) { SkyPilot.COMET })
    var score by mutableIntStateOf(0)
    var record by mutableIntStateOf(best)
    var charge by mutableIntStateOf(0)
    var frame by mutableIntStateOf(0)
    var round by mutableIntStateOf(0)
    val pads = ArrayList<SkyPad>(16)
    var x = 180f
    var y = 0f
    var vx = 0f
    var vy = 0f
    var target: Float? = null
    var camera = 0f
    var time = 0f
    var jet = 0f
    var burst = 0f
    var burstX = 0f
    var burstY = 0f
    private var sequence = 0

    init { resetField() }

    private fun resetField() {
        pads.clear()
        pads.add(SkyPad(180f, 0f, 110f, 0f, 0f, false, false))
        sequence = 0
        score = 0
        charge = 0
        x = 180f
        y = 0f
        vx = 0f
        vy = SKY_THRUST
        camera = 0f
        time = 0f
        target = null
        jet = 0f
        burst = 0f
        populate()
        frame++
    }

    fun start() {
        resetField()
        round++
        phase = SkyPhase.RUNNING
    }

    fun pause() {
        target = null
        if (phase == SkyPhase.RUNNING) phase = SkyPhase.PAUSED
    }

    // One continuous route. A normal leap rises about 140 units, even at
    // maximum difficulty the next platform is at most 108 units higher.
    private fun populate() {
        while (pads.last().y < camera + 650f) {
            val prev = pads.last()
            sequence++
            val difficulty = (sequence / 65f).coerceAtMost(1f)
            val gap = 77f + 15f * difficulty + 16f * random.nextFloat()
            val width = 89f - 30f * difficulty + 9f * random.nextFloat()
            val wave = if (sequence > 4 && sequence % 3 == 0) 17f + difficulty * 13f else 0f
            val margin = width / 2f + wave + 5f
            val step = 61f + random.nextFloat() * (42f + difficulty * 19f)
            val dir = when {
                prev.origin < 135f -> 1f
                prev.origin > 225f -> -1f
                random.nextBoolean() -> 1f
                else -> -1f
            }
            val center = (prev.origin + dir * step).coerceIn(margin, SKY_WIDTH - margin)
            val spring = sequence % 9 == 0
            pads.add(SkyPad(center, prev.y + gap, width, wave, random.nextFloat() * 6.28f,
                !spring && sequence % 2 == 1, spring))
        }
    }

    fun aim(value: Float) {
        if (phase == SkyPhase.RUNNING) target = value.coerceIn(16f, SKY_WIDTH - 16f)
    }

    fun step(dt: Float): Int {
        if (phase != SkyPhase.RUNNING || dt <= 0f) return 0
        time += dt
        jet = max(0f, jet - dt)
        burst = max(0f, burst - dt)
        val dx = (target ?: x) - x
        val desired = (dx * 14f).coerceIn(-405f, 405f)
        vx += (desired - vx) * (1f - exp(-19f * dt))
        x = (x + vx * dt).coerceIn(16f, SKY_WIDTH - 16f)
        val old = y
        y += vy * dt - .5f * SKY_GRAVITY * dt * dt
        vy -= SKY_GRAVITY * dt
        var event = 0
        var landing: SkyPad? = null
        for (i in pads.indices) {
            val p = pads[i]
            p.x = p.origin + sin(time * 1.9f + p.offset) * p.wave
            p.pulse = max(0f, p.pulse - dt)
            if (p.star && abs(x - p.x) < 25f && abs(y + 21f - (p.y + 35f)) < 26f) {
                p.star = false
                charge++
                event = 2
                burstX = p.x
                burstY = p.y + 35f
                burst = .36f
                if (charge == 5) {
                    charge = 0
                    vy = 950f
                    jet = .84f
                    event = 3
                }
            }
            if (vy < 0f && old >= p.y && y <= p.y && abs(x - p.x) <= p.width / 2f + 10f) landing = p
        }
        if (landing != null && vy < 0f) {
            y = landing.y
            vy = if (landing.spring) 785f else SKY_THRUST
            landing.pulse = .21f
            if (landing.spring) jet = .5f
            event = max(event, if (landing.spring) 3 else 1)
        }
        // The lower edge rises slowly so an idle player cannot bounce forever.
        val drift = if (time > 3f) min(51f, 21f + time * .24f) else 0f
        camera = max(camera + drift * dt, y - 222f)
        score = max(score, (y / 10f).toInt())
        record = max(record, score)
        populate()
        while (pads.size > 1 && pads[0].y < camera - 130f) pads.removeAt(0)
        if (y < camera - 114f) {
            target = null
            phase = SkyPhase.OVER
            return 4
        }
        return event
    }
}

private val skyCyan = Color(0xFF00F2EA)
private val skyMagenta = Color(0xFFFF0050)
private val skyCardBlack = Color(0xFF0A0A0C)

private data class SkyColors(
    val screenBg: Color, val field: Color, val card: Color, val ink: Color,
    val accent: Color, val secondary: Color, val border: Color,
    val neon: Boolean, val simple: Boolean, val isGlitch: Boolean
) {
    val classic = !neon && !simple
    val onAccent = if (accent.luminance() > 0.52f) Color.Black else Color.White
}

private fun skyPalette(
    appTheme: AppTheme, gameTheme: GameTheme, secondary: AppTheme,
    amoledBlack: Boolean, vividTheme: Boolean, isGlitch: Boolean
): SkyColors {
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
    val card = if (amoledBlack) skyCardBlack else base.surface
    val field = when {
        amoledBlack -> skyCardBlack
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
        isGlitch && secondary == AppTheme.GLITCH -> if (neon || simple) skyCyan else skyMagenta
        dark && secondary.isLight -> appThemeColorScheme(secondary, true, vividTheme).primary
        !dark && (secondary == AppTheme.DARK || secondary == AppTheme.GLITCH) -> base.onBackground
        else -> appThemeColorScheme(secondary, false, vividTheme).primary
    }
    val accent = visible(base.primary)
    val border = if (neon) accent else lerp(base.surfaceVariant, accent, if (simple) .22f else .56f)
    return SkyColors(bg, field, card, base.onBackground, accent, visible(other), border, neon, simple, isGlitch)
}

/** Текущий забег: проверке нужно заглянуть в игру снаружи. */
internal object SkyRelaySession {
    @Volatile
    var game: SkyRun? = null
}

@Composable
fun CommunitySkyRelayScreen(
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
    val prefs = remember(context) { context.getSharedPreferences(SKY_PREFS, Context.MODE_PRIVATE) }
    val game = remember { SkyRun(prefs.getInt("best", 0), prefs.getInt("pilot", 0)) }
    // Desktop: A/D и стрелки ведут цель, мышь целится и без нажатия
    val keyboardControl = AppPlatform.current.handlesGameKeys
    val keys = remember { MoveKeys() }
    DisposableEffect(game) {
        SkyRelaySession.game = game
        onDispose { if (SkyRelaySession.game === game) SkyRelaySession.game = null }
    }
    val vividTheme = LocalIsVividTheme.current
    val isGlitch = LocalIsGlitchTheme.current
    val colors = remember(appTheme, gameTheme, gameSecondaryTheme, amoledBlack, vividTheme, isGlitch) {
        skyPalette(appTheme, gameTheme, gameSecondaryTheme, amoledBlack, vividTheme, isGlitch)
    }
    val owner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    fun save() {
        prefs.edit().putInt("best", game.record).putInt("pilot", game.pilot.ordinal).apply()
        GlobalLeaderboardManager.submitScore(context, LeaderboardGame.SKY_RELAY, game.record)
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
    val running = game.phase == SkyPhase.RUNNING
    val paused = game.phase == SkyPhase.PAUSED
    val ready = game.phase == SkyPhase.READY
    val round = game.round
    val pilots = remember { SkyPilot.values() }
    val suits = remember(amoledBlack, vividTheme, colors) {
        pilots.map { p ->
            val raw = appThemeColorScheme(p.theme, amoledBlack, vividTheme).primary
            if (abs(raw.luminance() - colors.field.luminance()) < .15f) lerp(raw, colors.ink, .32f) else raw
        }
    }
    LaunchedEffect(game.phase, round) {
        if (!running) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (game.phase == SkyPhase.RUNNING && game.round == round) {
            val now = withFrameNanos { it }
            if (game.phase != SkyPhase.RUNNING || game.round != round) break
            val rawDt = (now - previous) / 1_000_000_000f
            val dt = rawDt.coerceIn(0f, .05f)
            previous = now
            if (keyboardControl && keys.x != 0f) game.aim((game.target ?: game.x) + keys.x * 300f * dt)
            val n = ceil(dt * 120f).toInt().coerceAtLeast(1)
            var event = 0
            repeat(n) { event = max(event, game.step(dt / n)) }
            game.frame++
            if (event >= 3) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            else if (event > 0) tap()
            if (game.phase == SkyPhase.OVER) save()
        }
    }


    val boardShape = RoundedCornerShape(22.dp)
    val keyShape = RoundedCornerShape(17.dp)
    val buttonColors = ButtonDefaults.buttonColors(
        containerColor = colors.accent, contentColor = colors.onAccent,
        disabledContainerColor = colors.ink.copy(alpha = .12f),
        disabledContentColor = colors.ink.copy(alpha = .55f)
    )
    val suit = suits[game.pilot.ordinal]
    val control = if (!running) Modifier else Modifier.pointerInput(game, round, keyboardControl) {
        fun aim(at: Offset) {
            val fieldHeight = size.height - 50.dp.roundToPx()
            val scale = min(size.width / SKY_WIDTH, fieldHeight / SKY_HEIGHT)
            if (scale <= 0f) return
            val goal = if (at.y >= fieldHeight) {
                val inset = 15.dp.toPx()
                SKY_WIDTH * (at.x - inset) / max(1f, size.width - 2f * inset)
            } else SKY_WIDTH / 2f + (at.x - size.width / 2f) / scale
            game.aim(goal)
        }
        if (keyboardControl) {
            // мышь целится и без нажатия: куда указала — туда бежит
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.type == PointerEventType.Move || event.type == PointerEventType.Enter) {
                        event.changes.firstOrNull()?.let { aim(it.position) }
                    }
                }
            }
        } else {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                // Retain the last target so a short tap works between frames.
                aim(down.position)
                while (true) {
                    val e = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!e.pressed) break
                    aim(e.position)
                    e.consume()
                }
            }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .gameKeys(onReleaseAll = { keys.clear() }) { event ->
                when {
                    // Enter — главная кнопка: старт, заново, продолжить
                    // фазу читаем у движка, а не из снимка композиции: пауза может встать и между кадрами
                    event.pressed(Key.Enter) && game.phase != SkyPhase.RUNNING -> {
                        tap()
                        if (game.phase == SkyPhase.PAUSED) game.phase = SkyPhase.RUNNING else game.start()
                        true
                    }
                    keys.onKey(event) -> true
                    else -> false
                }
            },
        color = colors.screenBg
    ) {
        AdaptiveGameScaffold(
            playfieldAspectRatio = 360f / 540f,
            contentPadding = PaddingValues(horizontal = 10.dp),
            top = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Close, "Закрыть", tint = colors.ink)
                    }
                    Column(Modifier.weight(1f)) {
                        ChromaticGlitchText(text = "Ввысь", enabled = isGlitch, color = colors.ink, fontWeight = FontWeight.Bold,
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
                        leaderboardGame = LeaderboardGame.SKY_RELAY,
                        onRestart = { tap(); save(); game.start() },
                        restartLabel = "Заново",
                        onMenuOpened = {
                            if (running) {
                                game.pause()
                                save()
                            }
                        },
                        isPaused = paused,
                        onResume = { game.phase = SkyPhase.RUNNING }
                    )
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("${game.score} м", color = colors.ink, fontWeight = FontWeight.Black,
                        style = MaterialTheme.typography.titleLarge)
                    Canvas(Modifier.size(96.dp,20.dp)) {
                        for (i in 0..4) {
                            val tint = if (i < game.charge) colors.secondary else colors.ink.copy(alpha = .23f)
                            skySpark(Offset(size.width * (i+.5f)/5f, center.y),size.height*.45f,tint)
                        }
                    }
                    Text("Рекорд  ${game.record} м", color = colors.ink,
                        style = MaterialTheme.typography.labelLarge)
                }
            }
        ) {
            Column(Modifier.fillMaxSize().then(control).testTag("sky-field")) {
                if (keyboardControl) {
                    GameKeyHints(
                        hints = listOf("A/D" to "движение", "мышь" to "цель", "Enter" to "старт"),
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
                        val k = min(size.width / SKY_WIDTH, size.height / SKY_HEIGHT)
                        if (k > 0f) withTransform({
                            translate(center.x - SKY_WIDTH * k / 2f, size.height - SKY_HEIGHT * k)
                            scale(k, k, Offset.Zero)
                        }) { drawSkyField(game, colors, suit, size.height / k) }
                    }
                    if (!running) {
                        Column(Modifier.padding(10.dp).widthIn(max = 370.dp)
                            .chromaticSplitShape(enabled = isGlitch, shape = keyShape)
                            .clip(keyShape).background(colors.card.copy(alpha = .96f))
                            .border(1.dp, colors.border, keyShape)
                            .verticalScroll(rememberScrollState()).padding(15.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            ChromaticGlitchText(text = when {
                                ready -> "Ввысь"
                                paused -> "Пауза"
                                else -> "Полёт окончен"
                            }, enabled = isGlitch, color = colors.ink, style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Black)
                            Text("Высота  ${game.score} м    ·    Рекорд  ${game.record} м", color = colors.ink,
                                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                            if (!paused) {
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
                                                skyAvatar(Offset(center.x,size.height*.95f),
                                                    min(size.width/58f,size.height/64f),pilot,tint,colors,0f,0f)
                                            }
                                            Text(pilot.label, color = colors.ink, maxLines = 1,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                                        }
                                    }
                                }
                            }
                            Text(if (paused) "Платформы со стрелками подбрасывают выше. Соберите пять звёзд для рывка."
                                else "Прыжки автоматические. Коснитесь нужного места или ведите пальцем по полосе внизу.",
                                color = colors.ink, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                            Button(onClick = {
                                tap()
                                if (paused) game.phase = SkyPhase.RUNNING else game.start()
                            }, colors = buttonColors, shape = keyShape, modifier = Modifier.fillMaxWidth()
                                .height(48.dp).chromaticSplitShape(enabled = isGlitch, shape = keyShape)) {
                                Text(if (paused) "Продолжить" else if (ready) "Взлететь" else "Ещё раз",
                                    fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                if (running) {
                    Canvas(Modifier.fillMaxWidth().height(50.dp)) {
                        game.frame
                        val r = 5.dp.toPx()
                        val w = size.width - 6*r
                        val start = Offset(3*r,center.y)
                        drawLine(colors.ink.copy(alpha = .21f),start,start+Offset(w,0f),r*.7f,StrokeCap.Round)
                        val p = start + Offset(game.x / SKY_WIDTH * w,0f)
                        drawCircle(suit.copy(alpha = .2f),r*2.7f,p)
                        drawCircle(suit,r*1.35f,p)
                        drawCircle(colors.ink,r*.56f,p)
                    }
                } else {
                    Text("5 звёзд дают реактивный прыжок", Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        color = colors.ink, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

private fun DrawScope.skySpark(at: Offset, r: Float, color: Color) {
    drawCircle(color,r*.43f,at)
    val x = Offset(r*.68f,0f)
    val y = Offset(0f,r*.88f)
    drawLine(color,at-x,at+x,r*.34f,StrokeCap.Round)
    drawLine(color,at-y,at+y,r*.34f,StrokeCap.Round)
}

private fun DrawScope.skyAvatar(
    feet: Offset, scaleFactor: Float, pilot: SkyPilot, suit: Color, c: SkyColors,
    lean: Float, lift: Float
) {
    val visor = lerp(Color.Black,suit,.18f)
    val glass = lerp(Color.White,suit,.14f)
    val outline = lerp(visor,c.ink,.16f)
    withTransform({
        translate(feet.x,feet.y)
        scale(scaleFactor,scaleFactor,Offset.Zero)
        rotate(lean, Offset(0f,-24f))
    }) {
        fun capsule(a: Offset,b: Offset,w: Float,fill: Color) {
            drawLine(outline,a,b,w+3f,StrokeCap.Round)
            drawLine(fill,a,b,w,StrokeCap.Round)
        }
        fun box(x: Float,y: Float,w: Float,h: Float,r: Float,fill: Color) {
            drawRoundRect(fill,Offset(x,y),Size(w,h),CornerRadius(r))
        }
        if (c.neon) {
            drawCircle(suit.copy(alpha = .09f),32f,Offset(0f,-27f))
            drawCircle(suit.copy(alpha = .19f),25f,Offset(0f,-27f))
        }
        if (c.isGlitch) {
            box(-23f,-46f,40f,34f,16f,skyCyan.copy(alpha = .8f))
            box(-17f,-44f,40f,34f,16f,skyMagenta.copy(alpha = .8f))
            box(-20f,-45f,40f,34f,16f,Color.White)
        }
        for (i in 0..1) {
            val sign = if (i == 0) -1f else 1f
            capsule(Offset(sign*5f,-10f),Offset(sign*7f,-3.6f - max(0f,lift*sign)*3f),6f,glass)
            capsule(Offset(sign*9f,-16f),Offset(sign*16f,-13f-lift*6f),6f,suit)
        }
        box(-12f,-25f,24f,20f,8f,outline)
        box(-10f,-24f,20f,17f,7f,suit)
        box(-6f,-17f,12f,8f,4f,glass)
        drawCircle(visor,2f,Offset(0f,-13f))
        when (pilot) {
            SkyPilot.COMET -> {
                capsule(Offset(-7f,-40f),Offset(-13f,-52f),3f,glass)
                drawCircle(outline,5.7f,Offset(-13f,-52f))
                drawCircle(suit,4.2f,Offset(-13f,-52f))
                skySpark(Offset(11f,-48f),5f,suit)
            }
            SkyPilot.RUBY -> {
                for (i in 0..1) {
                    val s = if (i == 0) -1f else 1f
                    capsule(Offset(7f*s,-39f),Offset(12f*s,-54f),7f,suit)
                    drawLine(glass,Offset(8f*s,-42f),Offset(12f*s,-53f),2.5f,StrokeCap.Round)
                }
            }
            SkyPilot.RAY -> {
                for (i in -2..2) {
                    val a = i*.57f
                    val v = Offset(sin(a),-cos(a))
                    capsule(Offset(0f,-29f)+v*15f,Offset(0f,-29f)+v*24f,5f,suit)
                }
            }
            SkyPilot.MINT -> {
                capsule(Offset(0f,-40f),Offset(0f,-49f),3f,suit)
                capsule(Offset(0f,-49f),Offset(-10f,-54f),6f,suit)
                capsule(Offset(2f,-49f),Offset(10f,-56f),7f,suit)
            }
        }
        box(-19f,-45f,38f,31f,14f,outline)
        box(-17.4f,-43.4f,34.8f,27.8f,13f,suit)
        if (c.classic) box(-11f,-42f,18f,4f,2f,Color.White.copy(alpha = .45f))
        box(-15f,-38f,30f,20f,10f,visor)
        for (i in 0..1) {
            val s = if (i == 0) -1f else 1f
            box(5.5f*s-1.6f+lean*.14f,-32f,3.2f,6.6f,1.6f,glass)
            box(10f*s-1.6f,-26f,3.2f,1.7f,.85f,suit)
            drawCircle(outline,4.4f,Offset(18f*s,-28f))
            drawCircle(suit,3f,Offset(18f*s,-28f))
        }
        drawArc(glass,15f,150f,false,Offset(-2.8f,-26.4f),Size(5.6f,4f),style = Stroke(1.35f))
    }
}

private fun DrawScope.drawSkyField(g: SkyRun, c: SkyColors, suit: Color, height: Float) {
    val base = 468f + g.camera
    val time = g.time
    if (!c.simple) {
        if (c.neon) {
            for (i in 0..10) drawLine(c.accent.copy(alpha = .085f),Offset(i*36f,560f-height),Offset(i*36f,560f),1f)
            for (i in 0..(height/36f).toInt()+1) {
                val y = 560f-i*36f+g.camera*.35f%36f
                drawLine(c.accent.copy(alpha = .085f),Offset(0f,y),Offset(360f,y),1f)
            }
        }
        val planet = Offset(274f,560f-height*.78f + 32f*sin(g.camera*.0014f))
        val halo = c.secondary.copy(alpha = .13f)
        drawCircle(halo,53f,planet)
        drawCircle(halo,61f,planet,style = Stroke(1.5f))
        rotate(-26f,planet) {
            drawOval(c.accent.copy(alpha = .23f),planet-Offset(79f,14f),Size(158f,28f),style = Stroke(3f))
            drawCircle(c.secondary.copy(alpha = .55f),4f,planet+Offset(79f,0f))
        }
        for (i in 1..62) {
            val p = Offset((i*137%357).toFloat(),560f-height+(i*83f+g.camera*(.09f+i%3*.065f))%height)
            val color = c.ink.copy(alpha = .12f + (i%5)*.064f)
            if (i%9==0) skySpark(p,4.6f,color) else drawCircle(color,.75f+i%3*.36f,p)
        }
    }
    for (i in g.pads.indices) {
        val pad = g.pads[i]
        val y = base - pad.y
        if (y < 530f-height || y > 565f) continue
        val x = pad.x
        val w = pad.width
        val tint = if (pad.spring || pad.wave > 0f) c.secondary else c.accent
        val at = Offset(x-w/2f,y)
        val r = CornerRadius(6f)
        if (c.neon) {
            drawRoundRect(tint.copy(alpha = .09f),at-Offset(9f,9f),Size(w+18f,30f),CornerRadius(15f))
            drawRoundRect(tint.copy(alpha = .21f),at-Offset(4f,4f),Size(w+8f,20f),CornerRadius(10f))
        }
        if (pad.pulse > 0f) {
            val f = pad.pulse/.21f
            drawOval(tint.copy(alpha = f*.7f),Offset(x-w*(1f-f*.5f),y-6f),Size(w*(2f-f),14f),style = Stroke(2f))
        }
        if (c.classic) drawRoundRect(lerp(tint,Color.Black,.46f),at+Offset(0f,4f),Size(w,13f),r)
        drawRoundRect(tint,at,Size(w,12f),r)
        if (c.classic) drawLine(Color.White.copy(alpha = .56f),at+Offset(6f,2.4f),at+Offset(w-6f,2.4f),2f,StrokeCap.Round)
        val mark = if (tint.luminance() > .52f) Color.Black else Color.White
        if (pad.spring) {
            for (k in -1..1) {
                val v = Offset(x+k*14f,y+3f)
                drawLine(mark,v-Offset(4f,-5f),v,2f,StrokeCap.Round)
                drawLine(mark,v+Offset(4f,5f),v,2f,StrokeCap.Round)
            }
        } else if (pad.wave > 0f) {
            drawLine(mark,Offset(x-10f,y+6f),Offset(x+10f,y+6f),1.6f)
            for (j in 0..1) {
                val s = if (j==0) -1f else 1f
                val tip = Offset(x+s*12f,y+6f)
                drawLine(mark,tip,tip+Offset(-4f*s,-3f),1.8f)
                drawLine(mark,tip,tip+Offset(-4f*s,3f),1.8f)
            }
        }
        if (pad.star) {
            val star = Offset(x,y-35f+sin(3f*time+x)*2.5f)
            drawCircle(c.secondary.copy(alpha = .16f),14f,star)
            skySpark(star,10f,c.secondary)
            drawCircle(c.field,2f,star)
        }
    }
    if (g.burst > 0f) {
        val f = g.burst/.36f
        for (i in 0..7) {
            val a = i*PI.toFloat()/4f
            skySpark(Offset(g.burstX,base-g.burstY)+Offset(cos(a),sin(a))*(49f-36f*f),
                4f*f,c.secondary.copy(alpha = f))
        }
    }
    val feet = Offset(g.x,base-g.y)
    if (g.jet > 0f) {
        for (i in 1..9) {
            val p = feet+Offset(5f*sin(time*22f+i),i*7f)
            drawCircle(suit.copy(alpha = (.92f-i*.09f)*min(1f,g.jet*5f)),11f-i,p)
        }
    }
    skyAvatar(feet,1f,g.pilot,suit,c,g.vx*.023f,(g.vy/570f).coerceIn(-1f,1f))
    drawLine(c.secondary.copy(alpha = .6f),Offset(0f,557f),Offset(360f,557f),3f)
}

