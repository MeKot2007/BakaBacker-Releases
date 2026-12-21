package com.myplayer.app

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.*

private const val SEAL_PREFS = "baka_comm_seal_sumo_prefs"
private const val SEAL_RADIUS = .185f
private const val SEAL_RELOAD = 1.55f
internal enum class SealPhase { READY, RUNNING, PAUSED, OVER }

private fun Offset.sealUnit() = this / getDistance().coerceAtLeast(.0001f)

internal class SumoSeal(start: Float) {
    var pos = Offset(start, 0f)
    var velocity = Offset.Zero
    var boost = 0f
    var stun = 0f
    var reload = 0f

    fun dash(direction: Offset) {
        velocity = direction.sealUnit() * 3.45f
        reload = SEAL_RELOAD
        boost = .155f
    }

    fun move(input: Offset, speed: Float, dt: Float) {
        reload = (reload - dt).coerceAtLeast(0f)
        boost = (boost - dt).coerceAtLeast(0f)
        stun = (stun - dt).coerceAtLeast(0f)
        if (boost == 0f) {
            if (stun > 0f) velocity *= exp(-2.2f * dt)
            else velocity += (input * speed - velocity) * (1f - exp(-6f * dt))
        }
        pos += velocity * dt
    }
}

internal class SealMatch(best: Int) {
    var phase by mutableStateOf(SealPhase.READY)
    var wins by mutableIntStateOf(0)
    var losses by mutableIntStateOf(0)
    var streak by mutableIntStateOf(0)
    var record by mutableIntStateOf(best)
    var banner by mutableStateOf("")
    var frame by mutableIntStateOf(0)
    var canDash by mutableStateOf(false)
    var player = SumoSeal(-.47f)
    var rival = SumoSeal(.47f)
    var stick = Offset.Zero
    var origin: Offset? = null
    var clock = 0f
    var warning = 0f
    var aim = Offset.Zero
    var spark = Offset.Zero
    var flash = 0f
    private var breakTime = 0f
    private var age = 0f
    private var nextAttack = 0f

    fun release() {
        stick = Offset.Zero
        origin = null
    }

    fun pause() {
        release()
        if (phase == SealPhase.RUNNING) phase = SealPhase.PAUSED
    }

    fun start() {
        if (wins != 3) streak = 0
        wins = 0
        losses = 0
        release()
        round()
        phase = SealPhase.RUNNING
    }

    private fun round() {
        player = SumoSeal(-.47f)
        rival = SumoSeal(.47f)
        age = 0f
        warning = 0f
        flash = 0f
        breakTime = 0f
        nextAttack = .58f
        canDash = true
        banner = ""
        frame++
    }

    fun dash(): Boolean {
        if (!canDash || phase != SealPhase.RUNNING) return false
        player.dash(if (stick.getDistance() > .2f) stick else rival.pos - player.pos)
        canDash = false
        return true
    }

    // Positions are measured in arena radii. Substeps keep fast lunges from
    // passing through a seal even when a display frame takes 50 ms.
    fun step(dt: Float): Boolean {
        clock += dt
        if (breakTime > 0f) {
            breakTime -= dt
            if (breakTime <= 0f) {
                if (wins == 3 || losses == 3) phase = SealPhase.OVER else round()
            }
            return false
        }
        age += dt
        flash = (flash - dt).coerceAtLeast(0f)
        val p = player
        val r = rival
        val delta = p.pos - r.pos
        val distance = delta.getDistance()
        val level = min(streak, 5)
        val side = Offset(-delta.y, delta.x).sealUnit()
        val target = p.pos * .84f - r.pos + side * (.14f * sin(age * 3f + wins + losses))
        var steering = target.sealUnit()
        if (r.stun > 0f) warning = 0f
        if (warning > 0f) {
            steering = Offset.Zero
            warning -= dt
            if (warning <= 0f) {
                r.dash(aim)
                nextAttack = age + 2.2f - .1f * level
            }
        } else if (age >= nextAttack && distance < .79f && r.stun == 0f &&
            r.reload == 0f && (r.pos.getDistance() < .83f || distance < .48f)) {
            aim = (delta + p.velocity * .08f).sealUnit()
            warning = .5f - .035f * level
        }
        p.move(stick, 1.04f, dt)
        r.move(steering, .72f + .045f * level, dt)
        var hit = false
        val gap = r.pos - p.pos
        val length = gap.getDistance()
        if (length < 2f * SEAL_RADIUS) {
            val n = if (length < .0001f) Offset(1f, 0f) else gap / length
            val correction = n * (SEAL_RADIUS - length / 2f)
            p.pos -= correction
            r.pos += correction
            val v = p.velocity - r.velocity
            val impact = v.x * n.x + v.y * n.y
            if (impact > 0f) {
                val impulse = n * (impact * if (impact > 1.2f) .86f else .56f)
                p.velocity -= impulse
                r.velocity += impulse
                if (impact > 1.2f) {
                    hit = true
                    flash = .2f
                    spark = (p.pos + r.pos) / 2f
                    p.stun = if (r.boost > 0f) .16f else .07f
                    r.stun = if (p.boost > 0f) .16f else .07f
                    p.boost = 0f
                    r.boost = 0f
                }
            }
        }
        canDash = p.reload == 0f && p.stun == 0f
        val a = p.pos.getDistance() >= 1f
        val b = r.pos.getDistance() >= 1f
        if (a || b) {
            banner = when {
                a && b -> "Ничья"
                b -> { wins++; "Ваше очко!" }
                else -> { losses++; "Очко соперника" }
            }
            if (wins == 3) {
                streak++
                record = max(record, streak)
            }
            if (losses == 3) streak = 0
            breakTime = 1.05f
            canDash = false
            warning = 0f
            return true
        }
        return hit
    }
}

private data class SealColors(
    val bg: Color, val sea: Color, val ink: Color, val accent: Color,
    val ice: Color, val rim: Color, val neon: Boolean, val simple: Boolean
)

private val sealBlue = Color(0xFF1674ED)
private val sealRed = Color(0xFFE64158)
private val sealInk = Color(0xFF122641)

/** Текущий матч: проверке нужно заглянуть в игру снаружи. */
internal object SealSumoSession {
    @Volatile
    var game: SealMatch? = null
}

@Composable
fun CommunitySealSumoScreen(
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
    val prefs = remember(context) { context.getSharedPreferences(SEAL_PREFS, Context.MODE_PRIVATE) }
    val game = remember { SealMatch(prefs.getInt("best", 0)) }
    // Desktop: клавиатура вместо виртуального стика
    val keyboardControl = AppPlatform.current.handlesGameKeys
    val keys = remember { MoveKeys() }
    DisposableEffect(game) {
        SealSumoSession.game = game
        onDispose { if (SealSumoSession.game === game) SealSumoSession.game = null }
    }
    val vivid = LocalIsVividTheme.current
    val colors = remember(appTheme, gameTheme, gameSecondaryTheme, amoledBlack, vivid) {
        val scheme = appThemeColorScheme(appTheme, amoledBlack, vivid)
        val neon = gameTheme == GameTheme.NEON
        val simple = gameTheme == GameTheme.SIMPLE
        val bg = when {
            amoledBlack -> Color.Black
            simple -> scheme.background
            neon -> Color(0xFF090921)
            else -> Color(0xFF081E33)
        }
        val ink = if (simple && !amoledBlack) scheme.onBackground else Color.White
        val base = if (neon) gameSecondaryTheme.previewAccentFor(amoledBlack, vivid) else scheme.primary
        val accent = if (abs(base.luminance() - bg.luminance()) < .27f) lerp(base, ink, .6f) else base
        SealColors(bg, when {
            simple -> lerp(bg, ink, .09f)
            neon -> Color(0xFF121136)
            else -> Color(0xFF0B496B)
        }, ink, accent, when {
            neon -> Color(0xFF202052)
            simple -> lerp(bg, accent, .18f)
            else -> Color(0xFFCAEFF9)
        }, if (simple || neon) accent else Color(0xFFF4FFFF), neon, simple)
    }
    val owner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    fun save() {
        prefs.edit().putInt("best", game.record).apply()
        GlobalLeaderboardManager.submitScore(context, LeaderboardGame.SEAL_SUMO, game.record)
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
        if (game.phase != SealPhase.RUNNING) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (game.phase == SealPhase.RUNNING) {
            val now = withFrameNanos { it }
            if (game.phase != SealPhase.RUNNING) break
            val rawDt = (now - last) / 1_000_000_000f
            last = now
            val dt = rawDt.coerceIn(0f, .05f)
            if (keyboardControl) game.stick = if (keys.active) Offset(keys.x, keys.y).sealUnit() else Offset.Zero
            val steps = ceil(dt * 120f).toInt().coerceAtLeast(1)
            var hit = false
            val oldBest = game.record
            for (i in 0 until steps) {
                if (game.phase != SealPhase.RUNNING) break
                if (game.step(dt / steps)) hit = true
            }
            game.frame++
            if (hit) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            if (oldBest != game.record) save()
        }
    }
    val running = game.phase == SealPhase.RUNNING
    val paused = game.phase == SealPhase.PAUSED
    val ready = game.phase == SealPhase.READY
    val screenBg = colors.bg
    val buttonColors = ButtonDefaults.buttonColors(
        containerColor = colors.accent,
        contentColor = if (colors.accent.luminance() > .18f) Color.Black else Color.White,
        disabledContainerColor = colors.ink.copy(alpha = .14f),
        disabledContentColor = colors.ink.copy(alpha = .75f)
    )
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .gameKeys(
                onReleaseAll = {
                    keys.clear()
                    game.release()
                }
            ) { event ->
                when {
                    // Enter — главная кнопка: старт, заново, продолжить
                    // фазу читаем у движка, а не из снимка композиции: пауза может встать и между кадрами
                    event.pressed(Key.Enter) && game.phase != SealPhase.RUNNING -> {
                        if (game.phase == SealPhase.PAUSED) {
                            game.phase = SealPhase.RUNNING
                        } else {
                            tap()
                            game.start()
                        }
                        true
                    }
                    // Space — рывок в сторону движения, а стоя — к сопернику
                    event.pressed(Key.Spacebar) -> {
                        if (game.dash()) tap()
                        true
                    }
                    keys.onKey(event) -> true
                    else -> false
                }
            },
        color = screenBg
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
                        Text("Тюлень-сумо", color = colors.ink, fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (currentTrack != null) Icon(Icons.Rounded.MusicNote, null, Modifier.size(13.dp), colors.accent)
                            Text(currentTrack?.title ?: "До трёх побед", maxLines = 1, overflow = TextOverflow.Ellipsis,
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
                        leaderboardGame = LeaderboardGame.SEAL_SUMO,
                        onRestart = { tap(); game.start() },
                        restartLabel = "Начать заново",
                        onMenuOpened = {
                            if (running) {
                                game.pause()
                                save()
                            }
                        },
                        isPaused = paused,
                        onResume = { game.phase = SealPhase.RUNNING }
                    )
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically) {
                    SealScore("Вы", game.wins, sealBlue, colors.ink)
                    Text("  ${game.wins} : ${game.losses}  ", color = colors.ink,
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                    SealScore("Бот", game.losses, sealRed, colors.ink)
                }
            },
            controls = {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 6.dp)) {
                        Text(when {
                            ready -> if (keyboardControl) "Вы в синем. WASD или стрелки — движение. Вытолкните бота рывком за круг."
                            else "Вы в синем. Ведите пальцем по льду. Вытолкните бота рывком за круг."
                            paused -> "Без движения рывок направлен на бота."
                            !running -> "Матч до трёх побед"
                            else -> if (keyboardControl) "Без движения рывок направлен на бота.\nКрасная стрелка — атака!"
                            else "Отпустите палец для автоприцела.\nКрасная стрелка — атака!"
                        }, color = colors.ink, style = MaterialTheme.typography.bodySmall)
                        if (keyboardControl) GameKeyHints(
                            hints = listOf("WASD" to "движение", "Space" to "рывок", "Enter" to "старт"),
                            capColor = screenBg,
                            borderColor = colors.ink.copy(alpha = .25f),
                            textColor = colors.ink,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Button(onClick = {
                            when (game.phase) {
                                SealPhase.RUNNING -> if (game.dash()) tap()
                                SealPhase.PAUSED -> game.phase = SealPhase.RUNNING
                                else -> { tap(); game.start() }
                            }
                        }, enabled = !running || game.canDash, colors = buttonColors,
                            modifier = Modifier.height(48.dp).widthIn(min = 116.dp)) {
                            Text(when {
                                ready -> "Играть"
                                paused -> "Продолжить"
                                !running -> if (game.wins == 3) "Дальше" else "Реванш"
                                else -> "Рывок"
                            }, fontWeight = FontWeight.Bold)
                        }
                        if (running) Canvas(Modifier.padding(top = 3.dp).size(90.dp, 3.dp)) {
                            game.frame
                            drawRect(colors.ink.copy(alpha = .18f))
                            drawRect(colors.accent, size = Size(size.width * (1f - game.player.reload / SEAL_RELOAD), size.height))
                        }
                    }
                }
            }
        ) {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp))
                .background(colors.sea), contentAlignment = Alignment.Center) {
                val control = if (!running || keyboardControl) Modifier else Modifier.pointerInput(game) {
                    val radius = 46.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        game.origin = down.position
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val d = change.position - (game.origin ?: break)
                                game.stick = d / max(radius, d.getDistance())
                                change.consume()
                            }
                        } finally {
                            game.release()
                        }
                    }
                }
                Canvas(Modifier.fillMaxSize().then(control)) {
                    game.frame // Redraw only the canvas on physics ticks.
                    drawSealArena(game, colors)
                }
                if (running && game.banner.isNotEmpty()) {
                    Text(game.banner, Modifier.background(sealInk.copy(alpha = .88f), RoundedCornerShape(18.dp))
                        .padding(horizontal = 18.dp, vertical = 9.dp), color = Color.White, fontWeight = FontWeight.Bold)
                }
                if (paused || game.phase == SealPhase.OVER) {
                    Column(Modifier.fillMaxSize().background(Color(0xCC061328)),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text(if (paused) "Пауза" else if (game.wins == 3) "Победа!" else "Бот победил",
                            color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                        Text("${game.wins} : ${game.losses}", color = Color.White, style = MaterialTheme.typography.headlineLarge)
                        Text("Серия побед  ${game.streak}    •    Рекорд  ${game.record}", color = Color(0xFFB5E5FF))
                    }
                }
            }
        }
    }
}

@Composable
private fun SealScore(label: String, points: Int, tint: Color, ink: Color) {
    Text(label, color = ink, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
    Spacer(Modifier.width(6.dp))
    Canvas(Modifier.size(42.dp, 14.dp)) {
        repeat(3) { i ->
            val at = Offset(size.height * (i + .5f), center.y)
            drawCircle(tint, size.height * .39f, at)
            if (i >= points) drawCircle(Color(0xFF182A42), size.height * .24f, at)
        }
    }
}

private fun DrawScope.drawSealArena(game: SealMatch, c: SealColors) {
    val radius = size.minDimension * .407f
    val mid = center
    val t = game.clock
    if (!c.simple) {
        for (i in 0 until 40) {
            val x = size.width * ((i * .618034f) % 1f)
            val y = size.height * ((i * .3711f) % 1f) + sin(t * 1.4f + i) * radius * .018f
            val point = Offset(x, y)
            if ((point - mid).getDistance() < radius * 1.1f) continue
            if (i % 4 == 0) {
                rotate(i * 47f, point) {
                    val d = radius * (.035f + .012f * (i % 3))
                    drawRoundRect(c.rim.copy(alpha = .46f), point - Offset(d, d * .6f),
                        Size(2f * d, d * 1.2f), androidx.compose.ui.geometry.CornerRadius(d * .3f))
                }
            } else {
                drawLine(c.rim.copy(alpha = .25f), point, point + Offset(.08f * radius, 0f),
                    radius * .012f, StrokeCap.Round)
            }
        }
        drawCircle(c.rim.copy(alpha = .12f), radius * 1.15f, mid, style = Stroke(radius * .012f))
        drawCircle(if (c.neon) c.accent.copy(alpha = .27f) else Color(0xFF388EB7),
            radius * 1.04f, mid + Offset(0f, radius * .052f))
    }
    drawCircle(c.ice, radius * 1.036f, mid)
    drawCircle(c.rim, radius * 1.02f, mid, style = Stroke(radius * .034f))
    val mark = if (c.neon || c.simple) c.rim else Color(0xFF3F91BA)
    drawCircle(mark.copy(alpha = .56f), radius, mid, style = Stroke(radius * .012f))
    if (!c.simple) {
        repeat(24) { i ->
            rotate(i * 15f, mid) {
                val a = mid - Offset(0f, radius * .98f)
                drawLine(mark.copy(alpha = .42f), a, a + Offset(0f, radius * if (i % 3 == 0) .08f else .03f),
                    radius * .012f, StrokeCap.Round)
            }
        }
        repeat(6) { i ->
            rotate(i * 60f, mid) {
                fun iceLine(x: Float, y: Float, u: Float, v: Float) {
                    drawLine(mark.copy(alpha = .17f), mid + Offset(x, y) * radius,
                        mid + Offset(u, v) * radius, radius * .025f, StrokeCap.Round)
                }
                iceLine(0f, 0f, 0f, -.31f)
                iceLine(0f, -.17f, .08f, -.25f)
                iceLine(0f, -.17f, -.08f, -.25f)
            }
        }
    }
    val enemy = mid + game.rival.pos * radius
    if (game.warning > 0f) {
        val n = game.aim
        val wing = Offset(-n.y, n.x) * (.09f * radius)
        val tip = enemy + n * (radius * .72f)
        val back = tip - n * (radius * .13f)
        drawLine(sealRed.copy(alpha = .22f), enemy, tip, radius * .16f, StrokeCap.Round)
        for (point in listOf(enemy, back + wing, back - wing)) {
            drawLine(sealRed, point, tip, radius * .035f, StrokeCap.Round)
        }
    }
    drawSumoSeal(game.rival, enemy, radius, false, c.neon, t)
    drawSumoSeal(game.player, mid + game.player.pos * radius, radius, true, c.neon, t)
    if (game.flash > 0f) {
        val point = mid + game.spark * radius
        val f = game.flash / .2f
        repeat(9) { i ->
            rotate(i * 40f, point) {
                val start = point + Offset(0f, radius * (.28f - .24f * f))
                drawLine(Color(0xFFFFBF35).copy(alpha = f), start, start + Offset(0f, radius * .11f),
                    radius * .033f, StrokeCap.Round)
            }
        }
    }
    game.origin?.let { base ->
        val d = 46.dp.toPx()
        drawCircle(sealInk.copy(alpha = .25f), d, base)
        drawCircle(Color.White.copy(alpha = .8f), d, base, style = Stroke(2.dp.toPx()))
        drawCircle(Color.White.copy(alpha = .82f), d * .39f, base + game.stick * d)
    }
}

private fun DrawScope.drawSumoSeal(
    seal: SumoSeal, at: Offset, radius: Float, blue: Boolean, neon: Boolean, time: Float
) {
    val s = radius * SEAL_RADIUS
    val band = if (blue) sealBlue else sealRed
    val fur = if (blue) Color(0xFFF9FDFF) else Color(0xFFFFE6C6)
    val shade = if (blue) Color(0xFFB4D3E5) else Color(0xFFE7B591)
    val side = if (blue) -1f else 1f
    fun pt(x: Float, y: Float) = at + Offset(x, y) * s
    fun oval(color: Color, x: Float, y: Float, w: Float, h: Float) {
        drawOval(color, pt(x - w, y - h), Size(2f * w * s, 2f * h * s))
    }
    fun line(color: Color, x: Float, y: Float, u: Float, v: Float, weight: Float) {
        drawLine(color, pt(x, y), pt(u, v), weight * s, StrokeCap.Round)
    }
    if (seal.boost > 0f) {
        val tail = seal.velocity.sealUnit() * s
        drawLine(band.copy(alpha = .34f), at, at - tail * 1.9f, s * 1.48f, StrokeCap.Round)
    }
    if (neon) drawCircle(band.copy(alpha = .42f), s * 1.18f, at)
    oval(sealInk.copy(alpha = .22f), 0f, .68f, 1.05f, .4f)
    rotate((seal.velocity.x * 5f).coerceIn(-16f, 16f), at) {
        line(band, side * .56f, -.52f, side * 1.12f, -.87f, .21f)
        line(band, side * .56f, -.52f, side * 1.2f, -.46f, .18f)
        for (i in 0..1) {
            val k = if (i == 0) -1f else 1f
            val wave = sin(time * 10f) * min(1f, seal.velocity.getDistance()) * .22f
            line(sealInk, k * .64f, .22f, k * 1.04f, .59f + k * wave, .44f)
            line(shade, k * .64f, .22f, k * 1.04f, .59f + k * wave, .30f)
        }
        oval(sealInk, 0f, 0f, .99f, 1.02f)
        oval(shade, 0f, 0f, .92f, .95f)
        oval(fur, 0f, -.09f, .9f, .83f)
        line(band, -.77f, -.48f, .77f, -.48f, .26f)
        line(Color.White.copy(alpha = .55f), -.57f, -.54f, .57f, -.54f, .035f)
        oval(Color.White, 0f, -.48f, .135f, .135f)
        oval(band, 0f, -.48f, .074f, .074f)
        val look = -side * .085f
        for (i in 0..1) {
            val k = if (i == 0) -1f else 1f
            val x = look + k * .38f
            if (seal.stun > 0f || (time + side + 5f) % 4.3f < .105f) {
                line(sealInk, x - .09f, -.02f, x + .09f, .015f, .065f)
            } else {
                oval(sealInk, x, -.015f, .092f, .128f)
                oval(Color.White, x - .018f, -.06f, .035f, .035f)
            }
            oval(Color(0xFFFFA09C), look + k * .55f, .2f, .14f, .076f)
            oval(Color.White, look + k * .125f, .255f, .205f, .155f)
            line(sealInk, look, .22f, look + k * .105f, .31f, .042f)
            line(sealInk, look + k * .105f, .31f, look + k * .19f, .27f, .042f)
            line(sealInk, look + k * .36f, .31f, look + k * .78f, .38f, .03f)
            line(sealInk, look + k * .35f, .38f, look + k * .69f, .54f, .03f)
        }
        oval(sealInk, look, .155f, .13f, .09f)
    }
}


