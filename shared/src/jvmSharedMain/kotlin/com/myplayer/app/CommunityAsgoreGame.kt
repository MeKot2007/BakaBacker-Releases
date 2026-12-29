package com.myplayer.app

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.isActive
import kotlin.random.Random

private const val ASGORE_PREFS = "baka_comm_asgore_prefs"
private const val ASGORE_BEST = "best_score"
private val ASGORE_RED = Color(0xFFFF334F)
private val ASGORE_GOLD = Color(0xFFFFD45A)

private enum class AsgoreState { READY, RUNNING, PAUSED, WON, LOST }

private data class AsgoreShot(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val radius: Float,
    val kind: Int
)

private data class AsgoreSpark(var x: Float, var y: Float, var taken: Boolean = false)

private data class AsgorePalette(
    val bg: Color,
    val board: Color,
    val border: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val secondary: Color,
    val dark: Boolean,
    val neon: Boolean,
    val classic: Boolean,
    val glitch: Boolean
)

private fun asgorePalette(
    appTheme: AppTheme,
    amoled: Boolean,
    gameTheme: GameTheme,
    secondaryTheme: AppTheme,
    vivid: Boolean,
    glitch: Boolean
): AsgorePalette {
    val scheme = appThemeColorScheme(appTheme, amoledBlack = amoled, vividTheme = vivid)
    val darkMode = gameTheme == GameTheme.NEON || !appTheme.isLight || amoled
    val darkScheme = appThemeColorScheme(
        appTheme,
        amoledBlack = amoled || appTheme.isLight,
        vividTheme = vivid
    )
    val accent = if (gameTheme == GameTheme.NEON) darkScheme.primary else scheme.primary
    val secondary = when {
        darkMode && secondaryTheme.isLight ->
            appThemeColorScheme(secondaryTheme, true, vivid).primary
        !darkMode && (secondaryTheme == AppTheme.DARK || secondaryTheme == AppTheme.GLITCH) ->
            Color(0xFF27272A)
        else -> appThemeColorScheme(secondaryTheme, false, vivid).primary
    }
    val board = when (gameTheme) {
        GameTheme.NEON -> if (amoled) Color(0xFF050507) else lerp(darkScheme.background, Color.Black, 0.3f)
        GameTheme.SIMPLE -> if (amoled) Color(0xFF0A0A0C) else scheme.surface
        GameTheme.CLASSIC -> when {
            amoled -> Color(0xFF0B0C10)
            appTheme == AppTheme.SEPIA -> Color(0xFFE7DEC9)
            appTheme == AppTheme.LIGHT -> Color(0xFFECEEF2)
            else -> lerp(scheme.surface, Color(0xFF1A202C), 0.25f)
        }
    }
    return AsgorePalette(
        bg = if (amoled) Color.Black else if (gameTheme == GameTheme.NEON) darkScheme.background else scheme.background,
        board = board,
        border = if (gameTheme == GameTheme.NEON) accent else scheme.surfaceVariant,
        text = if (gameTheme == GameTheme.NEON) darkScheme.onBackground else scheme.onBackground,
        muted = if (gameTheme == GameTheme.NEON) darkScheme.onSurfaceVariant else scheme.onSurfaceVariant,
        accent = accent,
        secondary = secondary,
        dark = board.luminance() < 0.45f,
        neon = gameTheme == GameTheme.NEON,
        classic = gameTheme == GameTheme.CLASSIC,
        glitch = glitch
    )
}

@Composable
fun CommunityAsgoreScreen(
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
    val vivid = LocalIsVividTheme.current
    val glitch = LocalIsGlitchTheme.current
    val prefs = remember(context) {
        context.getSharedPreferences(ASGORE_PREFS, Context.MODE_PRIVATE)
    }
    val palette = remember(appTheme, amoledBlack, gameTheme, gameSecondaryTheme, vivid, glitch) {
        asgorePalette(appTheme, amoledBlack, gameTheme, gameSecondaryTheme, vivid, glitch)
    }

    var state by remember { mutableStateOf(AsgoreState.READY) }
    var score by remember { mutableIntStateOf(0) }
    var best by remember { mutableIntStateOf(prefs.getInt(ASGORE_BEST, 0)) }
    var hp by remember { mutableIntStateOf(100) }
    var playerHp by remember { mutableIntStateOf(5) }
    var phase by remember { mutableIntStateOf(1) }
    var elapsed by remember { mutableFloatStateOf(0f) }
    var frameTick by remember { mutableIntStateOf(0) }
    var arenaSize by remember { mutableStateOf(IntSize(1, 1)) }
    var heart by remember { mutableStateOf(Offset(0.5f, 0.78f)) }
    val shots = remember { ArrayList<AsgoreShot>(64) }
    val sparks = remember { ArrayList<AsgoreSpark>(8) }
    var spawnClock by remember { mutableFloatStateOf(0f) }
    var sparkClock by remember { mutableFloatStateOf(0f) }
    var invulnerable by remember { mutableFloatStateOf(0f) }

    fun resetGame() {
        score = 0
        hp = 100
        playerHp = 5
        phase = 1
        elapsed = 0f
        spawnClock = 0f
        sparkClock = 0f
        invulnerable = 0f
        heart = Offset(0.5f, 0.78f)
        shots.clear()
        sparks.clear()
        repeat(3) {
            sparks.add(AsgoreSpark(0.22f + it * 0.28f, 0.46f + Random.nextFloat() * 0.22f))
        }
        frameTick++
        state = AsgoreState.RUNNING
    }

    fun finishIfNeeded() {
        if (hp <= 0) {
            state = AsgoreState.WON
            if (score > best) {
                best = score
                prefs.edit().putInt(ASGORE_BEST, best).apply()
            }
        } else if (playerHp <= 0) {
            state = AsgoreState.LOST
            if (score > best) {
                best = score
                prefs.edit().putInt(ASGORE_BEST, best).apply()
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && state == AsgoreState.RUNNING) {
                state = AsgoreState.PAUSED
                prefs.edit().putInt(ASGORE_BEST, best).apply()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            prefs.edit().putInt(ASGORE_BEST, best).apply()
        }
    }

    BackHandler(enabled = state != AsgoreState.READY) {
        if (state == AsgoreState.RUNNING) state = AsgoreState.PAUSED
        else if (state == AsgoreState.PAUSED) state = AsgoreState.RUNNING
        else state = AsgoreState.READY
    }

    LaunchedEffect(state) {
        if (state != AsgoreState.RUNNING) return@LaunchedEffect
        var last = 0L
        while (isActive && state == AsgoreState.RUNNING) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now
                elapsed += dt
                invulnerable = (invulnerable - dt).coerceAtLeast(0f)
                spawnClock += dt
                sparkClock += dt

                val interval = (0.92f - phase * 0.13f).coerceAtLeast(0.43f)
                if (spawnClock >= interval) {
                    spawnClock = 0f
                    val lane = Random.nextInt(0, 3)
                    val speed = 0.27f + phase * 0.075f
                    when ((elapsed.toInt() / 4) % 4) {
                        0 -> {
                            val x = Random.nextFloat() * 0.82f + 0.09f
                            shots.add(AsgoreShot(x, -0.04f, 0f, speed, 0.025f, 0))
                            shots.add(AsgoreShot(1f - x, -0.08f, 0f, speed * 0.86f, 0.022f, 0))
                        }
                        1 -> {
                            val x = if (lane == 0) 0.08f else if (lane == 1) 0.5f else 0.92f
                            shots.add(AsgoreShot(x, -0.05f, (0.5f - x) * 0.12f, speed * 1.15f, 0.032f, 1))
                        }
                        2 -> {
                            for (i in 0..4) {
                                val x = 0.12f + i * 0.19f
                                shots.add(AsgoreShot(x, -0.04f, 0f, speed * (0.8f + Random.nextFloat() * 0.4f), 0.021f, 0))
                            }
                        }
                        else -> {
                            // Веер огненных ударов
                            for (i in -2..2) {
                                shots.add(
                                    AsgoreShot(
                                        0.5f, 0.13f,
                                        i * 0.19f,
                                        speed * 0.88f,
                                        0.027f,
                                        1
                                    )
                                )
                            }
                        }
                    }
                }

                if (sparkClock >= 2.8f && sparks.count { !it.taken } < 4) {
                    sparkClock = 0f
                    sparks.add(AsgoreSpark(0.12f + Random.nextFloat() * 0.76f, 0.26f + Random.nextFloat() * 0.54f))
                }

                // Аспект-корректная проверка столкновений в экранных пропорциях
                val wPx = arenaSize.width.coerceAtLeast(1).toFloat()
                val hPx = arenaSize.height.coerceAtLeast(1).toFloat()
                val aspectY = hPx / wPx
                val heartRadiusW = 0.026f

                val iterator = shots.iterator()
                while (iterator.hasNext()) {
                    val shot = iterator.next()
                    shot.x += shot.vx * dt
                    shot.y += shot.vy * dt
                    val dx = shot.x - heart.x
                    val dy = (shot.y - heart.y) * aspectY
                    val hitR = heartRadiusW + shot.radius
                    if (invulnerable <= 0f && dx * dx + dy * dy < hitR * hitR) {
                        playerHp--
                        invulnerable = 1.05f
                        iterator.remove()
                        continue
                    }
                    if (shot.y > 1.12f || shot.x < -0.15f || shot.x > 1.15f) iterator.remove()
                }

                val sparkCollectR = heartRadiusW + 0.032f
                sparks.forEach { spark ->
                    if (!spark.taken) {
                        val dx = spark.x - heart.x
                        val dy = (spark.y - heart.y) * aspectY
                        if (dx * dx + dy * dy < sparkCollectR * sparkCollectR) {
                            spark.taken = true
                            hp = (hp - 5).coerceAtLeast(0)
                            score += 100
                        }
                    }
                }
                sparks.removeAll { it.taken }
                phase = when {
                    hp <= 35 -> 3
                    hp <= 70 -> 2
                    else -> 1
                }
                finishIfNeeded()
                frameTick++
            }
        }
    }

    val shape = RoundedCornerShape(18.dp)
    Surface(modifier = Modifier.fillMaxSize(), color = palette.bg) {
        AdaptiveGameScaffold(
            playfieldAspectRatio = null,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            top = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть", tint = palette.text)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        ChromaticGlitchText(
                            text = "ASGORE BOSS FIGHT",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.text,
                            enabled = glitch,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (currentTrack != null) {
                                Icon(Icons.Rounded.MusicNote, null, tint = palette.accent, modifier = Modifier.size(12.dp))
                                Spacer(Modifier.width(3.dp))
                            }
                            Text(
                                currentTrack?.title ?: "от Luk_Kuk1337 • Босс-файт",
                                color = palette.muted,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (currentTrack != null) {
                        IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(34.dp)) {
                            Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = palette.accent)
                        }
                        IconButton(onClick = onSkipNext, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.SkipNext, null, tint = palette.muted)
                        }
                    }
                    GameMenuIconButton(
                        currentTheme = gameTheme,
                        currentSecondaryTheme = gameSecondaryTheme,
                        amoledBlack = amoledBlack,
                        onSelectTheme = onSelectGameTheme,
                        onSelectSecondaryTheme = onSelectGameSecondaryTheme,
                        tint = palette.accent,
                        onRestart = { resetGame() },
                        restartLabel = "Заново",
                        onMenuOpened = {
                            if (state == AsgoreState.RUNNING) state = AsgoreState.PAUSED
                        },
                        isPaused = state == AsgoreState.PAUSED,
                        onResume = {
                            if (state == AsgoreState.PAUSED) state = AsgoreState.RUNNING
                        }
                    )
                }

                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("АСГОР  •  ФАЗА $phase", color = palette.text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text("❤ $playerHp     ✦ $score", color = palette.text, style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.height(5.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.muted.copy(alpha = 0.22f))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth((hp / 100f).coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .background(ASGORE_RED)
                    )
                }
                Text("Здоровье Асгора: $hp%", color = palette.muted, style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.height(8.dp))

            },
            controls = {
                Spacer(Modifier.height(7.dp))
                Text(
                    "УПРАВЛЕНИЕ: перетаскивай ❤️ пальцем по арене • Собирай ✦ • Не касайся атак",
                    color = palette.muted,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { arenaSize = it }
                    .clip(shape)
                    .background(palette.board)
                    .border(if (palette.neon) 1.5.dp else 1.dp, palette.border, shape)
                    .pointerInput(state) {
                        if (state != AsgoreState.RUNNING) return@pointerInput
                        detectDragGestures(
                            onDragStart = { pos ->
                                heart = Offset(
                                    (pos.x / size.width).coerceIn(0.04f, 0.96f),
                                    (pos.y / size.height).coerceIn(0.06f, 0.94f)
                                )
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                heart = Offset(
                                    (change.position.x / size.width).coerceIn(0.04f, 0.96f),
                                    (change.position.y / size.height).coerceIn(0.06f, 0.94f)
                                )
                            }
                        )
                    }
                    .pointerInput(state) {
                        if (state != AsgoreState.RUNNING) return@pointerInput
                        detectTapGestures { pos ->
                            heart = Offset(
                                (pos.x / size.width).coerceIn(0.04f, 0.96f),
                                (pos.y / size.height).coerceIn(0.06f, 0.94f)
                            )
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    // Читаем frameTick, чтобы Canvas гарантированно перерисовывался на каждом кадре
                    @Suppress("UNUSED_VARIABLE")
                    val tick = frameTick
                    val w = size.width
                    val h = size.height
                    if (palette.neon) {
                        for (i in 1..7) {
                            val x = w * i / 8f
                            drawLine(palette.accent.copy(alpha = 0.09f), Offset(x, 0f), Offset(x, h), 1f)
                        }
                        for (i in 1..8) {
                            val y = h * i / 9f
                            drawLine(palette.accent.copy(alpha = 0.09f), Offset(0f, y), Offset(w, y), 1f)
                        }
                    } else {
                        drawRect(palette.border.copy(alpha = 0.14f), style = Stroke(2f))
                    }

                    // Асгор — стилизованный силуэт короля с короной и трезубцем.
                    val bx = w * 0.5f
                    val by = h * 0.13f
                    drawCircle(Color(0xFF6B3D35), w * 0.055f, Offset(bx, by))
                    drawCircle(Color(0xFFFFD8B0), w * 0.027f, Offset(bx, by - h * 0.008f))
                    val crown = Path().apply {
                        moveTo(bx - w * 0.05f, by - h * 0.04f)
                        lineTo(bx - w * 0.045f, by - h * 0.075f)
                        lineTo(bx - w * 0.02f, by - h * 0.05f)
                        lineTo(bx, by - h * 0.082f)
                        lineTo(bx + w * 0.02f, by - h * 0.05f)
                        lineTo(bx + w * 0.045f, by - h * 0.075f)
                        lineTo(bx + w * 0.05f, by - h * 0.04f)
                        close()
                    }
                    drawPath(crown, ASGORE_GOLD)
                    drawLine(ASGORE_GOLD, Offset(bx + w * 0.06f, by + h * 0.015f), Offset(bx + w * 0.13f, by - h * 0.07f), w * 0.012f)
                    drawLine(ASGORE_GOLD, Offset(bx + w * 0.115f, by - h * 0.07f), Offset(bx + w * 0.145f, by - h * 0.045f), w * 0.009f)
                    drawLine(ASGORE_GOLD, Offset(bx + w * 0.115f, by - h * 0.07f), Offset(bx + w * 0.12f, by - h * 0.105f), w * 0.009f)
                    drawLine(ASGORE_GOLD, Offset(bx + w * 0.115f, by - h * 0.07f), Offset(bx + w * 0.09f, by - h * 0.045f), w * 0.009f)

                    sparks.forEach {
                        val p = Offset(it.x * w, it.y * h)
                        drawCircle(ASGORE_GOLD.copy(alpha = 0.22f), w * 0.035f, p)
                        drawCircle(ASGORE_GOLD, w * 0.012f, p)
                        drawLine(Color.White, p + Offset(-w * 0.018f, 0f), p + Offset(w * 0.018f, 0f), 2f)
                        drawLine(Color.White, p + Offset(0f, -w * 0.018f), p + Offset(0f, w * 0.018f), 2f)
                    }

                    shots.forEach { shot ->
                        val p = Offset(shot.x * w, shot.y * h)
                        val c = if (shot.kind == 1) ASGORE_GOLD else ASGORE_RED
                        if (palette.neon) drawCircle(c.copy(alpha = 0.22f), shot.radius * w * 2.3f, p)
                        drawCircle(c, shot.radius * w, p)
                        if (shot.kind == 1) {
                            drawLine(Color.White.copy(alpha = 0.7f), p + Offset(-w * 0.012f, -w * 0.012f), p + Offset(w * 0.012f, w * 0.012f), 2f)
                        }
                    }

                    val heartPos = Offset(heart.x * w, heart.y * h)
                    if (glitch) {
                        drawCircle(Color(0xFF00F2EA).copy(alpha = 0.7f), w * 0.022f, heartPos + Offset(-3f, -1f))
                        drawCircle(Color(0xFFFF0050).copy(alpha = 0.7f), w * 0.022f, heartPos + Offset(3f, 1f))
                    } else if (palette.neon) {
                        drawCircle(ASGORE_RED.copy(alpha = 0.25f), w * 0.045f, heartPos)
                    }
                    val heartPath = Path().apply {
                        moveTo(heartPos.x, heartPos.y + w * 0.026f)
                        cubicTo(heartPos.x - w * 0.055f, heartPos.y - w * 0.005f, heartPos.x - w * 0.035f, heartPos.y - w * 0.05f, heartPos.x, heartPos.y - w * 0.022f)
                        cubicTo(heartPos.x + w * 0.035f, heartPos.y - w * 0.05f, heartPos.x + w * 0.055f, heartPos.y - w * 0.005f, heartPos.x, heartPos.y + w * 0.026f)
                        close()
                    }
                    drawPath(heartPath, if (invulnerable > 0f && (elapsed * 12f).toInt() % 2 == 0) Color.White else ASGORE_RED)

                    if (state != AsgoreState.RUNNING) {
                        drawRect(Color.Black.copy(alpha = 0.62f))
                    }
                }

                if (state != AsgoreState.RUNNING) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(palette.bg.copy(alpha = 0.94f))
                            .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                            .padding(horizontal = 24.dp, vertical = 20.dp)
                    ) {
                        val heading = when (state) {
                            AsgoreState.READY -> "ASGORE"
                            AsgoreState.PAUSED -> "ПАУЗА"
                            AsgoreState.WON -> "ПОБЕДА!"
                            AsgoreState.LOST -> "ТЫ ПРОИГРАЛ"
                            else -> ""
                        }
                        ChromaticGlitchText(
                            text = heading,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Black,
                            color = palette.text,
                            enabled = glitch
                        )
                        Text(
                            when (state) {
                                AsgoreState.READY -> "Уворачивайся от атак и собирай золотые искры."
                                AsgoreState.PAUSED -> "Счёт: $score  •  Рекорд: $best"
                                AsgoreState.WON -> "Асгор повержен! Счёт: $score"
                                AsgoreState.LOST -> "Счёт: $score  •  Попробуй ещё раз."
                                else -> ""
                            },
                            color = palette.muted,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Button(
                            onClick = {
                                if (state == AsgoreState.PAUSED) state = AsgoreState.RUNNING
                                else resetGame()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = if (palette.accent.luminance() > 0.52f) Color.Black else Color.White
                            )
                        ) {
                            Text(if (state == AsgoreState.PAUSED) "Продолжить" else if (state == AsgoreState.READY) "Начать бой" else "Ещё раз")
                        }
                    }
                }
            }
        }
    }
}
