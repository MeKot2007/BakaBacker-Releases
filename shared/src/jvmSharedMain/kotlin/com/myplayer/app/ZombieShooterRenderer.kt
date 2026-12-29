package com.myplayer.app

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// ==================== Палитра шутера под темы мини-игр ====================

internal data class ZombieArenaPalette(
    val screenBg: Color,
    val barBg: Color,
    val cardBg: Color,
    val floorBg: Color,
    val floorGrid: Color,
    val borderColor: Color,
    val playerBody: Color,
    val playerAccent: Color,
    val walkerColor: Color,
    val runnerColor: Color,
    val spitterColor: Color,
    val bruteColor: Color,
    val bossColor: Color,
    val accent: Color,
    val onAccent: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val isNeon: Boolean
)

internal fun buildZombiePalette(
    gameTheme: GameTheme,
    appTheme: AppTheme,
    amoledBlack: Boolean,
    secondaryTheme: AppTheme,
    vividTheme: Boolean
): ZombieArenaPalette {
    val scheme = appThemeColorScheme(appTheme, amoledBlack, vividTheme)
    val secAccent = secondaryTheme.previewAccentFor(amoledBlack, vividTheme)
    return when (gameTheme) {
        GameTheme.CLASSIC -> ZombieArenaPalette(
            screenBg = if (amoledBlack) Color.Black else Color(0xFF0A0E0C),
            barBg = if (amoledBlack) Color(0xFF101512) else Color(0xFF141B17),
            cardBg = if (amoledBlack) Color(0xFF141B17) else Color(0xFF1A231E),
            floorBg = if (amoledBlack) Color(0xFF090C0A) else Color(0xFF141B17),
            floorGrid = Color(0xFF28382F).copy(alpha = 0.45f),
            borderColor = if (vividTheme) Color(0xFF00FF44).copy(alpha = 0.72f) else Color(0xFF52796F),
            playerBody = Color(0xFF38BDF8),
            playerAccent = Color(0xFFE0F2FE),
            walkerColor = Color(0xFF6B7765),
            runnerColor = Color(0xFF8F3A3A),
            spitterColor = Color(0xFF7B8F36),
            bruteColor = Color(0xFF99222B),
            bossColor = Color(0xFFB91C1C),
            accent = if (vividTheme) Color(0xFF00FF44) else Color(0xFF74C69D),
            onAccent = Color(0xFF061A0E),
            textPrimary = Color(0xFFECFDF3),
            textMuted = Color(0xFF93ADA0),
            isNeon = vividTheme
        )
        GameTheme.NEON -> ZombieArenaPalette(
            screenBg = if (amoledBlack) Color.Black else Color(0xFF070A12),
            barBg = Color(0xFF101626),
            cardBg = Color(0xFF151C30),
            floorBg = Color(0xFF0A0E1B),
            floorGrid = scheme.primary.copy(alpha = 0.14f),
            borderColor = scheme.primary.copy(alpha = if (vividTheme) 0.85f else 0.58f),
            playerBody = scheme.primary,
            playerAccent = Color.White,
            walkerColor = Color(0xFF6B7765),
            runnerColor = Color(0xFF993838),
            spitterColor = Color(0xFF7D9434),
            bruteColor = secAccent,
            bossColor = Color(0xFFB91C1C),
            accent = scheme.primary,
            onAccent = scheme.onPrimary,
            textPrimary = Color(0xFFEAF0FF),
            textMuted = Color(0xFF8F9BB8),
            isNeon = true
        )
        GameTheme.SIMPLE -> ZombieArenaPalette(
            screenBg = if (amoledBlack) Color.Black else scheme.background,
            barBg = scheme.surface,
            cardBg = lerp(scheme.surface, scheme.surfaceVariant, 0.45f),
            floorBg = lerp(scheme.background, scheme.surface, 0.65f),
            floorGrid = scheme.onBackground.copy(alpha = 0.08f),
            borderColor = scheme.primary.copy(alpha = if (vividTheme) 0.62f else 0.35f),
            playerBody = scheme.primary,
            playerAccent = scheme.onPrimary,
            walkerColor = Color(0xFF6B7765),
            runnerColor = Color(0xFF993838),
            spitterColor = Color(0xFF7D9434),
            bruteColor = secAccent,
            bossColor = Color(0xFFB91C1C),
            accent = scheme.primary,
            onAccent = scheme.onPrimary,
            textPrimary = scheme.onBackground,
            textMuted = scheme.onSurfaceVariant,
            isNeon = vividTheme
        )
    }
}

private data class BrassShellCasing(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var angle: Float,
    var life: Float,
    val maxLife: Float
)

private class ZombiePoseScratch {
    var bodyOffX = 0f
    var bodyOffY = 0f
    var torsoTwistDeg = 0f
    var headOffX = 0.14f
    var headOffY = 0f
    var shieldOffX = 0f
    var sacScale = 1f
    var jawOpen = 0f
    // Левая (-1, индекс 0) и правая (+1, индекс 1) руки в локальных единицах радиуса r
    var lShX = 0f; var lShY = 0f; var lElX = 0f; var lElY = 0f; var lHaX = 0f; var lHaY = 0f
    var rShX = 0f; var rShY = 0f; var rElX = 0f; var rElY = 0f; var rHaX = 0f; var rHaY = 0f
    // След взмаха (вторичный эффект в фазе STRIKE)
    var slashAlpha = 0f
    var slashRadius = 1.6f
    var slashStartDeg = 0f
    var slashSweepDeg = 0f
    var slashColor: Color = Color(0xFFFFD6D6)
    var dualSlash = false
}

private class RendererFxState {
    val fog = ArenaDarkness()
    val shells = ArrayList<BrassShellCasing>(36)
    val lastMuzzleByPeer = HashMap<String, Float>(4)
    var lastElapsedSec = 0f
    val scratchPath = Path()
    val pose = ZombiePoseScratch()
    val finaleBossScratch = Array(ZombieBossType.entries.size) { idx ->
        val bt = ZombieBossType.entries[idx]
        ZombieShooterEngine.ZombieEntity(
            id = -1 - idx, x = 0f, y = 0f, angle = 0f, kind = ZombieKind.RIOT_SHIELD,
            bossType = bt, eliteMod = ZombieEliteMod.NONE, hp = 1f, maxHp = 1f, baseSpeed = 1f, radius = bt.radius
        )
    }
    private var cachedScaleKey = -1
    var dash10_6: PathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))
    var dash12_10: PathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
    var dash14_9: PathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 9f))
    var dash8_5: PathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 5f))
    var dash7_5: PathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 5f))
    private var cachedVigW = -1
    private var cachedVigH = -1
    var vignetteBrush: Brush? = null

    fun ensureVignette(w: Float, h: Float): Brush {
        val wi = w.toInt()
        val hi = h.toInt()
        val existing = vignetteBrush
        if (existing != null && wi == cachedVigW && hi == cachedVigH) return existing
        cachedVigW = wi
        cachedVigH = hi
        val rad = max(w, h) * 0.78f
        return Brush.radialGradient(
            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.48f)),
            center = Offset(w * 0.5f, h * 0.5f),
            radius = rad.coerceAtLeast(2f)
        ).also { vignetteBrush = it }
    }

    fun ensureScale(s: Float) {
        val key = (s * 100f).toInt().coerceAtLeast(1)
        if (key == cachedScaleKey) return
        cachedScaleKey = key
        val sf = key / 100f
        dash10_6 = PathEffect.dashPathEffect(floatArrayOf(10f * sf, 6f * sf))
        dash12_10 = PathEffect.dashPathEffect(floatArrayOf(12f * sf, 10f * sf))
        dash14_9 = PathEffect.dashPathEffect(floatArrayOf(14f * sf, 9f * sf))
        dash8_5 = PathEffect.dashPathEffect(floatArrayOf(8f * sf, 5f * sf))
        dash7_5 = PathEffect.dashPathEffect(floatArrayOf(7f * sf, 5f * sf))
    }
}

private fun tileHash(ix: Int, iy: Int): Int {
    var h = ix * 374761393 + iy * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    return h xor (h ushr 16)
}

// ==================== Главный Canvas арены (AA multi-layer) ====================

@Composable
internal fun ZombieArenaCanvas(
    engine: ZombieShooterEngine,
    frameTickProvider: () -> Int,
    palette: ZombieArenaPalette,
    modifier: Modifier = Modifier,
    deathFinale: ZombieDeathFinalePlayer? = null
) {
    val textMeasurer = rememberTextMeasurer(cacheSize = 96)
    val fxState = remember(engine) { RendererFxState() }

    Canvas(modifier = modifier) {
        @Suppress("UNUSED_EXPRESSION")
        frameTickProvider()

        if (size.width <= 1f || size.height <= 1f) return@Canvas

        val activeFinale = deathFinale?.takeIf { it.isActive }

        // Обновление локальных гильз (в обычном бою; в финале гильзы мягко замирают)
        val curT = engine.elapsedSec
        if (activeFinale == null) {
            val dt = (curT - fxState.lastElapsedSec).coerceIn(0f, 0.05f)
            fxState.lastElapsedSec = curT
            if (dt > 0f) {
                for (i in fxState.shells.indices.reversed()) {
                    val sh = fxState.shells[i]
                    sh.life -= dt
                    if (sh.life <= 0f) {
                        fxState.shells.removeAt(i)
                    } else {
                        sh.x += sh.vx * dt
                        sh.y += sh.vy * dt
                        sh.vx *= (1f - 5.5f * dt).coerceAtLeast(0.2f)
                        sh.vy *= (1f - 5.5f * dt).coerceAtLeast(0.2f)
                        sh.angle += 9f * dt
                    }
                }
            }
            for (p in engine.players) {
                if (!p.alive || p.downed) continue
                val prev = fxState.lastMuzzleByPeer[p.peerId] ?: 0f
                val wCat = p.currentWeapon?.category
                if (p.muzzleFlashTimer > prev + 0.01f && wCat != null && wCat != ZombieWeaponCategory.PLASMA) {
                    if (fxState.shells.size >= 32) fxState.shells.removeAt(0)
                    val ejectAng = p.angle + PI.toFloat() * 0.55f + ((curT * 37f) % 0.35f - 0.17f)
                    val ejectSpd = 65f + ((curT * 91f) % 45f)
                    fxState.shells.add(
                        BrassShellCasing(
                            x = p.x + cos(p.angle) * 10f,
                            y = p.y + sin(p.angle) * 10f,
                            vx = cos(ejectAng) * ejectSpd,
                            vy = sin(ejectAng) * ejectSpd,
                            angle = p.angle,
                            life = 0.85f,
                            maxLife = 0.85f
                        )
                    )
                }
                fxState.lastMuzzleByPeer[p.peerId] = p.muzzleFlashTimer
            }
        }

        val cam = activeFinale?.cameraRect ?: engine.cameraRect
        val sx = size.width / cam.width.coerceAtLeast(1f)
        val sy = size.height / cam.height.coerceAtLeast(1f)
        val s = min(sx, sy)
        fxState.ensureScale(s)

        val shakePx = if (activeFinale != null) 0f else engine.screenShake * 13.dp.toPx()
        val shakeX = if (shakePx > 0.2f) (sin(curT * 92f) * 0.72f + cos(curT * 147f) * 0.28f) * shakePx else 0f
        val shakeY = if (shakePx > 0.2f) (cos(curT * 103f) * 0.72f + sin(curT * 161f) * 0.28f) * shakePx else 0f

        fun wx(x: Float) = (x - cam.left) * sx
        fun wy(y: Float) = (y - cam.top) * sy
        fun inView(x: Float, y: Float, margin: Float = 80f): Boolean =
            x >= cam.left - margin && x <= cam.right + margin &&
                y >= cam.top - margin && y <= cam.bottom + margin

        clipRect {
            // Слой 0: Базовый тон пола
            drawRect(engine.location.floorPrimary)

            withTransform({
                if (shakeX != 0f || shakeY != 0f) translate(shakeX, shakeY)
            }) {
                // Слой 1: Панельный пол с текстурным износом, швами, трещинами и разметкой локации
                drawLocationFloor(engine.location, cam, sx, sy, s, curT, palette, fxState)

                // Слой 2: Периметр карты с предупредительной каймой
                drawWorldPerimeter(cam, sx, sy, s, engine.location.accentColor, fxState)

                if (engine.location.blackout && activeFinale == null)
                    fxState.fog.draw(this, engine, wx(0f), wy(0f), sx, sy)

                // Слой 3: Опасные клапаны и кислотные/радиационные лужи
                drawHazardVentsAndPools(engine, ::wx, ::wy, ::inView, s, curT, fxState)

                // Слой 4: Органические брызги крови, кислоты и гари
                drawOrganicDecals(engine.decals, ::wx, ::wy, ::inView, s)

                // Слой 5: Активные поля (Био-поле лечения / Крио-зона)
                drawActiveFields(engine, ::wx, ::wy, ::inView, s, curT, fxState)

                // Слой 6: Интерактивные терминалы боеприпасов и турельные площадки
                drawInteractivePads(engine, ::wx, ::wy, ::inView, s, curT, textMeasurer)

                // Слой 7: Взрывные и крио-бочки
                drawHazardBarrels(engine, ::wx, ::wy, ::inView, s, curT, fxState)

                // Слой 8: Отработанные латунные гильзы с бликом
                for (sh in fxState.shells) {
                    if (!inView(sh.x, sh.y, 16f)) continue
                    val a = (sh.life / sh.maxLife).coerceIn(0f, 1f)
                    val sxPos = wx(sh.x)
                    val syPos = wy(sh.y)
                    withTransform({ rotate(sh.angle * 57.2958f, Offset(sxPos, syPos)) }) {
                        drawRoundRect(
                            color = Color(0xFFD97706).copy(alpha = a * 0.92f),
                            topLeft = Offset(sxPos - 2.6f * s, syPos - 1.2f * s),
                            size = Size(5.2f * s, 2.4f * s),
                            cornerRadius = CornerRadius(1f * s, 1f * s)
                        )
                        drawRect(
                            color = Color(0xFFFEF08A).copy(alpha = a * 0.85f),
                            topLeft = Offset(sxPos - 1.6f * s, syPos - 0.6f * s),
                            size = Size(2.4f * s, 1.0f * s)
                        )
                    }
                }

                // Слой 8.5: Оторванные конечности, черепа, ошмётки и осколки брони/щитов на полу и в полёте
                drawSeveredGibs(engine.gibs, ::wx, ::wy, ::inView, s, fxState)

                // Слой 9: Лут / дроп и персональные кейсы с боссов
                drawPickups(engine, ::wx, ::wy, ::inView, s, curT, fxState)
                drawBossCaseDrops(engine, ::wx, ::wy, ::inView, s, curT)

                // Слой 10: Боевые турели
                drawActiveTurrets(engine, ::wx, ::wy, ::inView, s, curT)

                // Слой 11: Призрачный след рывка (без аллокации радиального шейдера на каждый след)
                for (g in engine.dashGhosts) {
                    if (!inView(g.x, g.y, 32f)) continue
                    val a = (g.life / g.maxLife.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                    val gOff = Offset(wx(g.x), wy(g.y))
                    val gRad = (ZombieShooterEngine.PLAYER_RADIUS * s * 1.25f).coerceAtLeast(3f)
                    drawCircle(g.color.copy(alpha = a * 0.16f), gRad * 1.35f, gOff)
                    drawCircle(g.color.copy(alpha = a * 0.34f), gRad * 0.78f, gOff)
                }

                // Слой 12: Конусы тактических фонарей и свет от выстрелов на полу
                if (!engine.location.blackout) for (p in engine.players) {
                    if (!p.alive || p.downed || !inView(p.x, p.y, 280f)) continue
                    drawFlashlightCone(wx(p.x), wy(p.y), p.angle, s, p.loadout.selectedClass.accentColor, p.muzzleFlashTimer > 0f)
                }

                // Слой 13: Псевдо-3D препятствия и укрытия с 3 гранями и тенями
                drawMapObstacles(engine.mapLayout.obstacles, ::wx, ::wy, cam, s, curT, fxState)

                // Слой 14: Детализированные зомби и боссы (участники сцены гибели рисуются ровно один раз в слое 15)
                val finaleIds = activeFinale?.participatingZombieIds
                for (z in engine.zombies) {
                    if (activeFinale == null && !engine.illuminated(z.x, z.y)) continue
                    if (finaleIds != null && z.id in finaleIds) continue
                    if (!inView(z.x, z.y, z.radius + 48f)) continue
                    drawDetailedZombie(z, wx(z.x), wy(z.y), s, curT, palette, ::wx, ::wy, fxState)
                }

                // Слой 15: Скульптурные оперативники (в бою) ИЛИ многослойная сцена гибели с перетягиванием руки
                if (activeFinale != null) {
                    drawDeathFinaleScene(
                        finale = activeFinale,
                        wx = ::wx,
                        wy = ::wy,
                        s = s,
                        palette = palette,
                        fxState = fxState
                    )
                } else {
                    for (p in engine.players) {
                        if (!p.alive) continue
                        if (!inView(p.x, p.y, 72f)) continue
                        val isLocal = p.index == engine.localPlayerIndex
                        val blinkPulse = p.invulnTimer > 0f && p.dashTimer <= 0f && !p.downed && ((p.invulnTimer * 18f).toInt() % 2 == 0)
                        // Локального игрока не прячем полностью при мигании неуязвимости — оставляем читаемым в толпе
                        if (!blinkPulse || isLocal) {
                            drawDetailedPlayer(
                                p = p,
                                cx = wx(p.x),
                                cy = wy(p.y),
                                s = s,
                                elapsedSec = curT,
                                isLocal = isLocal,
                                invulnHighlight = blinkPulse,
                                showNameplate = engine.players.size > 1 || engine.isCoopMatch,
                                textMeasurer = textMeasurer,
                                fxState = fxState
                            )
                        }
                    }

                    // Слой 15.5: Контрастный маркер своего персонажа поверх толпы + указатель на терминал патронов
                    val lpCrowd = engine.localPlayer
                    if (lpCrowd.alive && inView(lpCrowd.x, lpCrowd.y, 90f)) {
                        drawLocalPlayerCrowdMarker(
                            p = lpCrowd,
                            cx = wx(lpCrowd.x),
                            cy = wy(lpCrowd.y),
                            s = s,
                            elapsedSec = curT,
                            engine = engine,
                            fxState = fxState
                        )
                    }

                    // Слой 15.8: Предупреждения и телеграфы атак боссов и сталкеров (видны в любой теме)
                    drawBossAndEnemyTelegraphs(engine, ::wx, ::wy, ::inView, s, curT, fxState)
                }

                // Слой 16: Трассеры пуль и снаряды врагов
                drawBulletsAndProjectiles(engine, ::wx, ::wy, ::inView, s, fxState)
                for (g in engine.grenades) {
                    if (!inView(g.x, g.y, 90f)) continue
                    val ground = Offset(wx(g.x), wy(g.y))
                    val center = ground - Offset(0f, g.height * s)
                    val r = (8f * s).coerceAtLeast(5f)
                    val fuse = 1f - g.age / ZombieShooterEngine.FragGrenade.FUSE
                    val blinkOn = fuse < 0.45f && ((g.age * (if (fuse < 0.22f) 24f else 14f)).toInt() % 2 == 0)
                    val glow = if (fuse < 0.35f) Color(0xFFFF4522) else Color(0xFFFFCE66)
                    drawCircle(Color.Black.copy(alpha = 0.58f), r * 0.86f, ground)
                    if (fuse < 0.48f) {
                        val blast = ZombieShooterEngine.FragGrenade.RADIUS * s
                        val warnPulse = if (blinkOn) 0.12f else 0.05f
                        drawCircle(glow.copy(alpha = warnPulse), blast, ground)
                        drawCircle(glow.copy(alpha = if (blinkOn) 0.78f else 0.38f), blast, ground, style = Stroke((1.8f * s).coerceAtLeast(1.1f)))
                    }
                    // Корпус тактической гранаты М67, вращающаяся чека и мигающий диод взрывателя
                    drawCircle(Color(0xFF10141A), r * 1.24f, center)
                    drawCircle(Color(0xFF47573B), r * 0.86f, center)
                    if (blinkOn) {
                        drawCircle(Color(0xFFFF331F).copy(alpha = 0.55f), r * 1.35f, center)
                        drawCircle(Color(0xFFFFE5A0), r * 0.42f, center)
                    }
                    val pin = Offset(cos(g.age * 14f), sin(g.age * 14f)) * r
                    drawLine(Color(0xFFE2E8F0), center + pin * 0.4f, center + pin * 1.25f, r * 0.34f)
                    drawArc(glow, -90f, 360f * fuse, false,
                        topLeft = center - Offset(r, r) * 1.55f,
                        size = Size(r * 3.1f, r * 3.1f), style = Stroke(r * 0.35f, cap = StrokeCap.Round))
                }

                // Слой 16.5: Предпросмотр прицельного броска гранаты / крио-бомбы по физике
                if (activeFinale == null && engine.throwPreviewActive) {
                    val lpPrev = engine.localPlayer
                    if (lpPrev.alive && !lpPrev.downed) {
                        val cls = lpPrev.loadout.selectedClass
                        val isFrag = cls == ZombieClass.ASSAULT
                        val previewCol = if (isFrag) Color(0xFFFF6B3D) else Color(0xFF38BDF8)
                        val blastR = if (isFrag) ZombieShooterEngine.FragGrenade.RADIUS else 140f
                        val (landX, landY) = if (isFrag) {
                            engine.simulateGrenadeLanding(lpPrev.x, lpPrev.y, engine.throwPreviewTargetX, engine.throwPreviewTargetY)
                        } else {
                            engine.throwPreviewTargetX to engine.throwPreviewTargetY
                        }
                        // Пунктирная параболическая дуга от игрока до точки приземления
                        val steps = 14
                        for (i in 1..steps) {
                            val t = i.toFloat() / steps
                            val px = lpPrev.x + (landX - lpPrev.x) * t
                            val py = lpPrev.y + (landY - lpPrev.y) * t
                            val arcLift = if (isFrag) sin(t * PI.toFloat()) * 46f else sin(t * PI.toFloat()) * 24f
                            val dotOff = Offset(wx(px), wy(py) - arcLift * s)
                            drawCircle(
                                color = previewCol.copy(alpha = 0.40f + 0.50f * t),
                                radius = (2.8f * s).coerceIn(2f, 4.5f),
                                center = dotOff
                            )
                        }
                        // Зона поражения в точке детонации
                        val landOff = Offset(wx(landX), wy(landY))
                        val blastPx = blastR * s
                        drawCircle(previewCol.copy(alpha = 0.13f), blastPx, landOff)
                        drawCircle(
                            color = previewCol.copy(alpha = 0.82f),
                            radius = blastPx,
                            center = landOff,
                            style = Stroke(width = (1.8f * s).coerceAtLeast(1.2f), pathEffect = fxState.dash10_6)
                        )
                        val cr = (9f * s).coerceAtLeast(6f)
                        drawCircle(previewCol, (3f * s).coerceAtLeast(2f), landOff)
                        drawLine(previewCol, Offset(landOff.x - cr, landOff.y), Offset(landOff.x + cr, landOff.y), (1.6f * s).coerceAtLeast(1.1f))
                        drawLine(previewCol, Offset(landOff.x, landOff.y - cr), Offset(landOff.x, landOff.y + cr), (1.6f * s).coerceAtLeast(1.1f))
                    }
                }

                // Слой 17: Ударные волны и частицы со свечением (без лишней аллокации Brush на кадр)
                for (sw in engine.shockwaves) {
                    if (!inView(sw.x, sw.y, sw.maxRadius + 24f)) continue
                    val prog = (1f - sw.life / sw.maxLife.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                    val curR = (sw.maxRadius * prog * s).coerceAtLeast(2f)
                    val alpha = (1f - prog).coerceIn(0f, 1f)
                    val swOff = Offset(wx(sw.x), wy(sw.y))
                    drawCircle(
                        color = sw.color.copy(alpha = alpha * 0.14f),
                        radius = curR,
                        center = swOff
                    )
                    drawCircle(
                        color = sw.color.copy(alpha = alpha * 0.92f),
                        radius = curR,
                        center = swOff,
                        style = Stroke(width = (3.6f * s * (1f - prog * 0.5f)).coerceAtLeast(1.5f))
                    )
                }

                for (pt in engine.particles) {
                    if (!inView(pt.x, pt.y, 24f)) continue
                    val a = (pt.life / pt.maxLife.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                    val pr = (pt.radius * s * (0.4f + 0.6f * a)).coerceAtLeast(1.2f)
                    val pOff = Offset(wx(pt.x), wy(pt.y))
                    drawCircle(color = pt.color.copy(alpha = a * 0.30f), radius = pr * 1.9f, center = pOff)
                    drawCircle(color = pt.color.copy(alpha = a * 0.95f), radius = pr, center = pOff)
                }

                // Слой 17.2: Многослойные импактные взрывы (бело-горячее ядро, огненный шар, осколки, густой дым)
                drawExplosionEffects(engine.explosions, ::wx, ::wy, ::inView, s, fxState)

                // Слой 18: Вращающиеся лучи прожектора на вертолётной площадке
                if (engine.location == ZombieLocation.ONSLAUGHT_HELIPAD) {
                    drawHelipadSearchlight(wx(640f), wy(430f), s, curT)
                }

                // Слой 19: Тактический прицел курсора на ПК (виден и при наведении с Авто ВКЛ для E/ПКМ)
                val lp = engine.localPlayer
                if (activeFinale == null && lp.alive && !lp.downed && lp.hasAimTarget && inView(lp.aimTargetX, lp.aimTargetY, 40f)) {
                    val reticleAccent = when {
                        lp.apAmmoTimer > 0f -> ZombieShooterEngine.AP_TRACER_COLOR
                        lp.currentWeapon != null -> lp.currentWeapon!!.tracerColor
                        else -> lp.loadout.selectedClass.accentColor
                    }
                    drawTacticalReticle(
                        cx = wx(lp.aimTargetX) - shakeX,
                        cy = wy(lp.aimTargetY) - shakeY,
                        s = s,
                        accent = reticleAccent,
                        spreadKick = (lp.muzzleFlashTimer * 18f).coerceIn(0f, 1f),
                        alpha = if (lp.pointerAiming) 1f else 0.90f
                    )
                }

                // Слой 20: Всплывающие цифры урона, критов и хила (в финале скрываем, чтобы не заслонять сцену)
                if (activeFinale == null) {
                    drawFloatingPopups(engine.popups, ::wx, ::wy, ::inView, s, textMeasurer)
                }
            }

            // Слой 21: Атмосферная виньетка (кэшированный Brush по размеру вьюпорта)
            drawRect(brush = fxState.ensureVignette(size.width, size.height))

            if (activeFinale == null) {
                val picked = engine.bossCaseDrops.lastOrNull { it.pickupAge >= 0f }
                if (picked != null) {
                    val age = picked.pickupAge
                    val alpha = min(age / .12f, (2f - age) / .4f).coerceIn(0f, 1f)
                    val label = textMeasurer.measure(
                        text = "✓  КЕЙС ПОЛУЧЕН  ·  " + picked.tier.shortTitle.uppercase(),
                        style = TextStyle(fontWeight = FontWeight.Black, fontSize = 13.sp),
                        maxLines = 1
                    )
                    val x = (size.width - label.size.width) * .5f
                    val y = size.height * .28f + (1f - alpha) * 10.dp.toPx()
                    val pad = 9.dp.toPx()
                    val origin = Offset(x - pad, y - pad * .6f)
                    val box = Size(label.size.width + pad * 2f, label.size.height + pad * 1.2f)
                    val tint = picked.tier.accentColor
                    drawRoundRect(Color(0xFF090E19).copy(alpha = .94f * alpha), origin, box, CornerRadius(pad))
                    drawRoundRect(tint.copy(alpha = alpha), origin, box, CornerRadius(pad), style = Stroke(1.dp.toPx()))
                    drawText(label, color = tint.copy(alpha = alpha), topLeft = Offset(x, y))
                }
            }

            // Слой 22: Красная вспышка при ранении и тёплый отблеск взрыва (в сцене гибели не заслоняют действие)
            if (activeFinale == null && engine.blastFlash > 0.01f) {
                drawRect(color = Color(0xFFFFD9A0).copy(alpha = (engine.blastFlash * 0.85f).coerceIn(0f, 0.24f)))
            }
            if (activeFinale == null && engine.hurtFlash > 0.01f) {
                val rad = max(size.width, size.height) * 0.72f
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Transparent, Color(0xFFFF1E42).copy(alpha = engine.hurtFlash * 0.55f)),
                        center = Offset(size.width * 0.5f, size.height * 0.5f),
                        radius = rad.coerceAtLeast(2f)
                    )
                )
            }

            // Мягкое затемнение перед открытием экрана статистики в самом конце сцены гибели
            if (activeFinale != null && activeFinale.outroFadeAlpha > 0.01f) {
                drawRect(Color.Black.copy(alpha = activeFinale.outroFadeAlpha * 0.78f))
            }
        }
    }
}

// ==================== Панельный пол локаций с текстурой и светом ====================

private fun DrawScope.drawLocationFloor(
    location: ZombieLocation,
    cam: ZombieShooterEngine.CameraRect,
    sx: Float,
    sy: Float,
    s: Float,
    elapsedSec: Float,
    palette: ZombieArenaPalette,
    fxState: RendererFxState
) {
    val tileWorld = when (location) {
        ZombieLocation.OUTPOST_7 -> 72f
        ZombieLocation.MELTDOWN_LAB -> 64f
        ZombieLocation.VACCINE_SUBWAY -> 64f
        ZombieLocation.ONSLAUGHT_HELIPAD -> 80f
    }
    val ix0 = (cam.left / tileWorld).toInt() - 1
    val ix1 = (cam.right / tileWorld).toInt() + 1
    val iy0 = (cam.top / tileWorld).toInt() - 1
    val iy1 = (cam.bottom / tileWorld).toInt() + 1

    val tileW = tileWorld * sx
    val tileH = tileWorld * sy
    val seamCol = Color.Black.copy(alpha = 0.34f)
    val bevelCol = Color.White.copy(alpha = 0.032f)
    val seamStroke = (1.1f * s).coerceAtLeast(1f)

    // Текстурные плиты с детерминированным износом (без 600 лишних поштучных линий швов)
    for (iy in iy0..iy1) {
        val py = (iy * tileWorld - cam.top) * sy
        for (ix in ix0..ix1) {
            val px = (ix * tileWorld - cam.left) * sx
            val h = tileHash(ix, iy)
            val tone = ((h and 0xFF) / 255f - 0.5f) * 0.14f
            if (tone > 0.015f || tone < -0.015f) {
                val baseCol = if (tone >= 0f) {
                    lerp(location.floorPrimary, location.floorSecondary, (0.35f + tone * 2f).coerceIn(0f, 0.8f))
                } else {
                    lerp(location.floorPrimary, Color.Black, (-tone * 1.4f).coerceIn(0f, 0.28f))
                }
                drawRect(baseCol, Offset(px, py), Size(tileW + 0.6f, tileH + 0.6f))
            }

            // Заклёпки / трещины / пятна масла (редкие, для живого бетона/стали)
            val det = (h ushr 8) and 0x1F
            if (det < 3) {
                val c1x = px + tileW * (0.2f + ((h ushr 16) and 7) * 0.06f)
                val c1y = py + tileH * (0.2f + ((h ushr 19) and 7) * 0.06f)
                val c2x = c1x + tileW * 0.22f
                val c2y = c1y + tileH * 0.15f
                val c3x = c2x + tileW * 0.14f
                val c3y = c2y - tileH * 0.08f
                drawLine(Color.Black.copy(alpha = 0.28f), Offset(c1x, c1y), Offset(c2x, c2y), (1.2f * s).coerceAtLeast(1f))
                drawLine(Color.Black.copy(alpha = 0.22f), Offset(c2x, c2y), Offset(c3x, c3y), (1.0f * s).coerceAtLeast(1f))
            } else if (det == 4) {
                drawCircle(
                    color = Color.Black.copy(alpha = 0.14f),
                    radius = tileW * 0.26f,
                    center = Offset(px + tileW * 0.55f, py + tileH * 0.48f)
                )
            } else if (det == 5 && (location == ZombieLocation.MELTDOWN_LAB || location == ZombieLocation.ONSLAUGHT_HELIPAD)) {
                val rDot = (1.6f * s).coerceAtLeast(1f)
                val off = 6f * s
                val rCol = Color.White.copy(alpha = 0.09f)
                drawCircle(rCol, rDot, Offset(px + off, py + off))
                drawCircle(rCol, rDot, Offset(px + tileW - off, py + off))
                drawCircle(rCol, rDot, Offset(px + off, py + tileH - off))
                drawCircle(rCol, rDot, Offset(px + tileW - off, py + tileH - off))
            }
        }
    }

    // Непрерывные линии швов и фасок (в 12× меньше вызовов drawLine!)
    for (iy in iy0..iy1 + 1) {
        val py = (iy * tileWorld - cam.top) * sy
        drawLine(seamCol, Offset(0f, py), Offset(size.width, py), seamStroke)
        drawLine(bevelCol, Offset(0f, py + 1.2f), Offset(size.width, py + 1.2f), 1f)
    }
    for (ix in ix0..ix1 + 1) {
        val px = (ix * tileWorld - cam.left) * sx
        drawLine(seamCol, Offset(px, 0f), Offset(px, size.height), seamStroke)
        drawLine(bevelCol, Offset(px + 1.2f, 0f), Offset(px + 1.2f, size.height), 1f)
    }

    // Биомные ориентиры и атмосферный свет
    when (location) {
        ZombieLocation.OUTPOST_7 -> {
            val cx = (640f - cam.left) * sx
            val cy = (430f - cam.top) * sy
            val boxW = 240f * sx
            val boxH = 156f * sy
            // Потёртая карантинная разметка в центре двора
            drawRect(Color(0xFF0A0D10).copy(alpha = 0.22f), Offset(cx - boxW * 0.5f, cy - boxH * 0.5f), Size(boxW, boxH))
            drawRect(
                color = Color(0xFFF59E0B).copy(alpha = 0.32f),
                topLeft = Offset(cx - boxW * 0.5f, cy - boxH * 0.5f),
                size = Size(boxW, boxH),
                style = Stroke(width = (3.4f * s).coerceAtLeast(1.6f), pathEffect = fxState.dash14_9)
            )
            // Внутренний крест высадки
            drawLine(Color(0xFFF59E0B).copy(alpha = 0.14f), Offset(cx - 28f * s, cy), Offset(cx + 28f * s, cy), 3f * s)
            drawLine(Color(0xFFF59E0B).copy(alpha = 0.14f), Offset(cx, cy - 28f * s), Offset(cx, cy + 28f * s), 3f * s)

            // Тёплый свет аварийных фонарей по 4 углам
            val beaconPulse = 0.42f + 0.30f * sin(elapsedSec * 4.5f)
            for ((dx, dy) in listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f)) {
                val bx = cx + dx * boxW * 0.5f
                val by = cy + dy * boxH * 0.5f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFF59E0B).copy(alpha = beaconPulse * 0.35f), Color.Transparent),
                        center = Offset(bx, by),
                        radius = (52f * s).coerceAtLeast(4f)
                    ),
                    radius = 52f * s,
                    center = Offset(bx, by)
                )
                drawCircle(Color(0xFF1F2937), 6f * s, Offset(bx, by))
                drawCircle(Color(0xFFFBBF24), 3.4f * s, Offset(bx, by))
            }
        }
        ZombieLocation.MELTDOWN_LAB -> {
            val cx = (640f - cam.left) * sx
            val cy = (430f - cam.top) * sy
            val glowAlpha = 0.24f + 0.08f * sin(elapsedSec * 3.5f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF10B981).copy(alpha = glowAlpha), Color(0xFF065F46).copy(alpha = 0.08f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = (300f * s).coerceAtLeast(4f)
                ),
                radius = 300f * s,
                center = Offset(cx, cy)
            )
            drawCircle(Color(0xFF10B981).copy(alpha = 0.30f), 175f * s, Offset(cx, cy), style = Stroke((2.4f * s).coerceAtLeast(1.2f)))
            drawCircle(
                color = Color(0xFF34D399).copy(alpha = 0.22f),
                radius = 128f * s,
                center = Offset(cx, cy),
                style = Stroke((1.8f * s).coerceAtLeast(1f), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f * s, 8f * s)))
            )
            val pods = listOf(273f to 232f, 1007f to 232f, 273f to 628f, 1007f to 628f)
            for ((px, py) in pods) {
                val ex = (px - cam.left) * sx
                val ey = (py - cam.top) * sy
                drawLine(Color(0xFF0E7490).copy(alpha = 0.42f), Offset(cx, cy), Offset(ex, ey), (7f * s).coerceAtLeast(3f))
                drawLine(Color(0xFF22D3EE).copy(alpha = 0.35f), Offset(cx, cy), Offset(ex, ey), (2.2f * s).coerceAtLeast(1.2f))
            }
        }
        ZombieLocation.VACCINE_SUBWAY -> {
            val trackTopY = (257f - cam.top) * sy
            val trackBotY = (607f - cam.top) * sy
            // Углублённые рельсовые тоннели
            drawRect(Color(0xFF090D16).copy(alpha = 0.65f), Offset(0f, trackTopY - 26f * sy), Size(size.width, 52f * sy))
            drawRect(Color(0xFF090D16).copy(alpha = 0.65f), Offset(0f, trackBotY - 26f * sy), Size(size.width, 52f * sy))
            val tieColor = Color(0xFF334155).copy(alpha = 0.65f)
            var tieX = ((cam.left / 26f).toInt() - 1) * 26f
            while (tieX <= cam.right + 26f) {
                val px = (tieX - cam.left) * sx
                drawLine(tieColor, Offset(px, trackTopY - 20f * sy), Offset(px, trackTopY + 20f * sy), (4.5f * s).coerceAtLeast(2f))
                drawLine(tieColor, Offset(px, trackBotY - 20f * sy), Offset(px, trackBotY + 20f * sy), (4.5f * s).coerceAtLeast(2f))
                tieX += 26f
            }
            // Стальные рельсы с металлическим бликом
            for (railY in listOf(trackTopY - 14f * sy, trackTopY + 14f * sy, trackBotY - 14f * sy, trackBotY + 14f * sy)) {
                drawLine(Color(0xFF475569), Offset(0f, railY), Offset(size.width, railY), (3.6f * s).coerceAtLeast(1.8f))
                drawLine(Color(0xFFCBD5E1).copy(alpha = 0.45f), Offset(0f, railY - 0.8f * s), Offset(size.width, railY - 0.8f * s), (1.1f * s).coerceAtLeast(0.8f))
            }
            // Жёлтые тактильные линии платформы
            val warnTop = (325f - cam.top) * sy
            val warnBot = (535f - cam.top) * sy
            drawLine(Color(0xFFFACC15).copy(alpha = 0.55f), Offset(0f, warnTop), Offset(size.width, warnTop), (4.2f * s).coerceAtLeast(2f))
            drawLine(Color(0xFFFACC15).copy(alpha = 0.55f), Offset(0f, warnBot), Offset(size.width, warnBot), (4.2f * s).coerceAtLeast(2f))
        }
        ZombieLocation.ONSLAUGHT_HELIPAD -> {
            val cx = (640f - cam.left) * sx
            val cy = (430f - cam.top) * sy
            val padR = 170f * s
            drawCircle(Color(0xFF191F2E), padR, Offset(cx, cy))
            drawCircle(Color(0xFFF59E0B).copy(alpha = 0.58f), padR, Offset(cx, cy), style = Stroke((5.5f * s).coerceAtLeast(2.5f)))
            drawCircle(
                color = Color(0xFFF59E0B).copy(alpha = 0.30f),
                radius = padR * 0.84f,
                center = Offset(cx, cy),
                style = Stroke((2.4f * s).coerceAtLeast(1.2f), pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f * s, 10f * s)))
            )
            val hW = 48f * s
            val hH = 74f * s
            val hStroke = (11f * s).coerceAtLeast(4f)
            val hColor = Color(0xFFF59E0B).copy(alpha = 0.42f)
            drawLine(hColor, Offset(cx - hW * 0.5f, cy - hH * 0.5f), Offset(cx - hW * 0.5f, cy + hH * 0.5f), hStroke, StrokeCap.Butt)
            drawLine(hColor, Offset(cx + hW * 0.5f, cy - hH * 0.5f), Offset(cx + hW * 0.5f, cy + hH * 0.5f), hStroke, StrokeCap.Butt)
            drawLine(hColor, Offset(cx - hW * 0.5f, cy), Offset(cx + hW * 0.5f, cy), hStroke, StrokeCap.Butt)

            for (k in 0 until 8) {
                val a = k * (PI.toFloat() / 4f)
                val lx = cx + cos(a) * (padR + 12f * s)
                val ly = cy + sin(a) * (padR + 12f * s)
                val blink = 0.45f + 0.55f * abs(sin(elapsedSec * 2.5f + k * 0.6f))
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFEF4444).copy(alpha = blink * 0.42f), Color.Transparent),
                        center = Offset(lx, ly),
                        radius = (20f * s).coerceAtLeast(3f)
                    ),
                    radius = 20f * s,
                    center = Offset(lx, ly)
                )
                drawCircle(Color(0xFFEF4444).copy(alpha = blink), 3.6f * s, Offset(lx, ly))
            }
        }
    }
}

private fun DrawScope.drawWorldPerimeter(
    cam: ZombieShooterEngine.CameraRect,
    sx: Float,
    sy: Float,
    s: Float,
    accent: Color,
    fxState: RendererFxState
) {
    val left = (0f - cam.left) * sx
    val top = (0f - cam.top) * sy
    val right = (ZombieShooterEngine.WORLD_W - cam.left) * sx
    val bottom = (ZombieShooterEngine.WORLD_H - cam.top) * sy
    drawRect(
        color = accent.copy(alpha = 0.62f),
        topLeft = Offset(left, top),
        size = Size(right - left, bottom - top),
        style = Stroke(width = (4.5f * s).coerceAtLeast(2f))
    )
    // Внутренний пунктир безопасного края + угловые скобы (читаемо по форме, не только по цвету)
    val inset = 14f * s
    val corner = 26f * s
    val strokeW = (2.2f * s).coerceAtLeast(1.3f)
    drawRect(
        color = Color.White.copy(alpha = 0.20f),
        topLeft = Offset(left + inset, top + inset),
        size = Size(max(2f, right - left - inset * 2f), max(2f, bottom - top - inset * 2f)),
        style = Stroke(width = (1.3f * s).coerceAtLeast(1f), pathEffect = fxState.dash12_10)
    )
    val cCol = accent.copy(alpha = 0.85f)
    val x0 = left + inset; val y0 = top + inset
    val x1 = right - inset; val y1 = bottom - inset
    drawLine(cCol, Offset(x0, y0), Offset(x0 + corner, y0), strokeW, StrokeCap.Square)
    drawLine(cCol, Offset(x0, y0), Offset(x0, y0 + corner), strokeW, StrokeCap.Square)
    drawLine(cCol, Offset(x1, y0), Offset(x1 - corner, y0), strokeW, StrokeCap.Square)
    drawLine(cCol, Offset(x1, y0), Offset(x1, y0 + corner), strokeW, StrokeCap.Square)
    drawLine(cCol, Offset(x0, y1), Offset(x0 + corner, y1), strokeW, StrokeCap.Square)
    drawLine(cCol, Offset(x0, y1), Offset(x0, y1 - corner), strokeW, StrokeCap.Square)
    drawLine(cCol, Offset(x1, y1), Offset(x1 - corner, y1), strokeW, StrokeCap.Square)
    drawLine(cCol, Offset(x1, y1), Offset(x1, y1 - corner), strokeW, StrokeCap.Square)
}

private fun DrawScope.drawOrganicDecals(
    decals: List<ZombieShooterEngine.GroundDecal>,
    wx: (Float) -> Float,
    wy: (Float) -> Float,
    inView: (Float, Float, Float) -> Boolean,
    s: Float
) {
    for (d in decals) {
        if (!inView(d.x, d.y, d.radius + 36f)) continue
        val a = (d.life / d.maxLife.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
        val cx = wx(d.x)
        val cy = wy(d.y)
        val r = (d.radius * s).coerceAtLeast(2.2f)
        val seed = (d.x * 13f + d.y * 29f).toInt()
        if (d.isCrater) {
            // Рваная обугленная воронка от взрыва: ореол копоти + радиальные лучи сажи + яма + остывающие угли
            val fade = (a * 1.4f).coerceIn(0f, 1f)
            drawCircle(Color(0xFF0A0909).copy(alpha = 0.44f * fade), r * 1.24f, Offset(cx, cy))
            for (k in 0..7) {
                val ang = ((seed + k * 47) % 360) * (PI.toFloat() / 180f)
                val rayLen = r * (0.95f + ((seed + k * 19) and 7) * 0.08f)
                drawLine(
                    color = Color(0xFF141110).copy(alpha = 0.46f * fade),
                    start = Offset(cx + cos(ang) * r * 0.35f, cy + sin(ang) * r * 0.35f),
                    end = Offset(cx + cos(ang) * rayLen, cy + sin(ang) * rayLen),
                    strokeWidth = (r * 0.20f).coerceAtLeast(2.2f),
                    cap = StrokeCap.Round
                )
            }
            drawCircle(Color(0xFF1A1513).copy(alpha = 0.68f * fade), r * 0.72f, Offset(cx, cy))
            drawCircle(Color(0xFF070606).copy(alpha = 0.76f * fade), r * 0.44f, Offset(cx, cy))
            drawCircle(Color(0xFF3E3530).copy(alpha = 0.36f * fade), r * 0.74f, Offset(cx, cy), style = Stroke((1.8f * s).coerceAtLeast(1f)))
            // Тлеющие оранжевые угольки в первые 2.5 секунды после взрыва
            val emberAlpha = ((d.life - (d.maxLife - 2.6f)) / 2.6f).coerceIn(0f, 1f)
            if (emberAlpha > 0.02f) {
                for (k in 0..4) {
                    val ea = ((seed * 3 + k * 73) % 360) * (PI.toFloat() / 180f)
                    val ed = r * (0.18f + (k * 0.13f))
                    drawCircle(
                        color = Color(0xFFFF6B1A).copy(alpha = 0.85f * emberAlpha),
                        radius = (2.1f * s).coerceAtLeast(1.1f),
                        center = Offset(cx + cos(ea) * ed, cy + sin(ea) * ed)
                    )
                }
            }
        } else if (!d.dirAngle.isNaN()) {
            // Направленный артериальный шлейф крови за спиной зомби
            val dx = cos(d.dirAngle)
            val dy = sin(d.dirAngle)
            drawCircle(color = d.color.copy(alpha = 0.52f * a), radius = r * 0.92f, center = Offset(cx, cy))
            for (k in 1..4) {
                val spread = ((seed + k * 41) % 15 - 7) * 0.055f
                val ca = d.dirAngle + spread
                val dist = r * (0.55f + k * 0.62f)
                val dr = (r * (0.48f - k * 0.075f)).coerceAtLeast(1.3f)
                drawCircle(
                    color = d.color.copy(alpha = (0.48f - k * 0.06f) * a),
                    radius = dr,
                    center = Offset(cx + cos(ca) * dist, cy + sin(ca) * dist)
                )
            }
            // Тонкая полоса разбрызгивания
            drawLine(
                color = d.color.copy(alpha = 0.42f * a),
                start = Offset(cx - dx * r * 0.25f, cy - dy * r * 0.25f),
                end = Offset(cx + dx * r * 1.9f, cy + dy * r * 1.9f),
                strokeWidth = (r * 0.34f).coerceAtLeast(1.4f),
                cap = StrokeCap.Round
            )
        } else {
            drawCircle(color = d.color.copy(alpha = 0.44f * a), radius = r, center = Offset(cx, cy))
            for (k in 0..3) {
                val ang = ((seed + k * 97) % 360) * (PI.toFloat() / 180f)
                val dist = r * (0.65f + ((seed + k * 31) and 7) * 0.11f)
                val dr = r * (0.28f + (k % 2) * 0.16f)
                drawCircle(
                    color = d.color.copy(alpha = 0.34f * a),
                    radius = dr,
                    center = Offset(cx + cos(ang) * dist, cy + sin(ang) * dist)
                )
            }
        }
    }
}

private fun DrawScope.drawSeveredGibs(
    gibs: List<ZombieShooterEngine.SeveredGibEntity>,
    wx: (Float) -> Float,
    wy: (Float) -> Float,
    inView: (Float, Float, Float) -> Boolean,
    s: Float,
    fxState: RendererFxState
) {
    val path = fxState.scratchPath
    val inkCol = Color(0xFF09080A)
    for (g in gibs) {
        if (!inView(g.x, g.y, g.radius + 24f)) continue
        val fade = (g.life / 2.2f).coerceIn(0f, 1f)
        val gx = wx(g.x)
        val gy = wy(g.y)
        val liftY = gy - g.height * s
        val r = (g.radius * s).coerceAtLeast(3.2f)
        val deg = g.angle * (180f / PI.toFloat())
        val inkW = (1.1f * s).coerceAtLeast(0.8f)

        // Мягкая тень на полу (при полёте смещается вниз)
        drawCircle(
            color = Color.Black.copy(alpha = (0.38f - (g.height * 0.004f)).coerceIn(0.12f, 0.38f) * fade),
            radius = r * 0.86f,
            center = Offset(gx + 1.5f * s, gy + 2.0f * s)
        )

        withTransform({
            rotate(degrees = deg, pivot = Offset(gx, liftY))
        }) {
            when (g.kind) {
                ZombieShooterEngine.ZombieGibKind.ARM -> {
                    val half = r * 1.18f
                    val armW = (r * 0.44f).coerceAtLeast(2.4f)
                    // Выступающая белая кость на месте отрыва + кровавая культя
                    drawLine(Color(0xFFE7DFCF).copy(alpha = fade), Offset(gx - half * 1.12f, liftY), Offset(gx - half * 0.58f, liftY), (armW * 0.46f).coerceAtLeast(1.4f), StrokeCap.Round)
                    drawCircle(g.bloodColor.copy(alpha = 0.94f * fade), armW * 0.62f, Offset(gx - half * 0.64f, liftY))
                    // Рукав и трупное предплечье с кистью и когтями
                    drawLine(inkCol.copy(alpha = fade), Offset(gx - half * 0.60f, liftY), Offset(gx + half * 0.78f, liftY), armW + 1.6f * s, StrokeCap.Round)
                    drawLine(g.sleeveColor.copy(alpha = fade), Offset(gx - half * 0.56f, liftY), Offset(gx + half * 0.12f, liftY), armW, StrokeCap.Round)
                    drawLine(g.skinColor.copy(alpha = fade), Offset(gx + half * 0.08f, liftY), Offset(gx + half * 0.78f, liftY), armW * 0.86f, StrokeCap.Round)
                    // Когти
                    drawLine(g.accentColor.copy(alpha = fade), Offset(gx + half * 0.78f, liftY - armW * 0.25f), Offset(gx + half * 1.18f, liftY - armW * 0.35f), (1.3f * s).coerceAtLeast(0.8f), StrokeCap.Round)
                    drawLine(g.accentColor.copy(alpha = fade), Offset(gx + half * 0.78f, liftY + armW * 0.25f), Offset(gx + half * 1.14f, liftY + armW * 0.30f), (1.3f * s).coerceAtLeast(0.8f), StrokeCap.Round)
                }
                ZombieShooterEngine.ZombieGibKind.HEAD -> {
                    // Оторванная черепная голова зомби с кровавым разрывом шеи
                    drawCircle(g.bloodColor.copy(alpha = 0.90f * fade), r * 0.68f, Offset(gx - r * 0.42f, liftY))
                    drawZombiePoly(path, g.skinColor.copy(alpha = fade), inkCol.copy(alpha = fade), inkW) {
                        moveTo(gx - r * 0.78f, liftY - r * 0.56f)
                        lineTo(gx + r * 0.15f, liftY - r * 0.82f)
                        lineTo(gx + r * 0.88f, liftY - r * 0.28f)
                        lineTo(gx + r * 0.88f, liftY + r * 0.28f)
                        lineTo(gx + r * 0.15f, liftY + r * 0.82f)
                        lineTo(gx - r * 0.78f, liftY + r * 0.56f)
                    }
                    // Тёмные глазницы и кровавый след
                    drawCircle(inkCol.copy(alpha = 0.88f * fade), (r * 0.17f).coerceAtLeast(1.1f), Offset(gx + r * 0.42f, liftY - r * 0.26f))
                    drawCircle(inkCol.copy(alpha = 0.88f * fade), (r * 0.17f).coerceAtLeast(1.1f), Offset(gx + r * 0.42f, liftY + r * 0.26f))
                    drawCircle(g.bloodColor.copy(alpha = 0.82f * fade), r * 0.26f, Offset(gx - r * 0.18f, liftY + r * 0.20f))
                }
                ZombieShooterEngine.ZombieGibKind.SHIELD_SHARD -> {
                    // Искорёженный стальной осколок брони/щита с металлическим бликом
                    drawZombiePoly(path, Color(0xFF334155).copy(alpha = fade), inkCol.copy(alpha = fade), inkW) {
                        moveTo(gx - r * 0.95f, liftY - r * 0.32f)
                        lineTo(gx + r * 0.32f, liftY - r * 0.72f)
                        lineTo(gx + r * 0.98f, liftY + r * 0.14f)
                        lineTo(gx - r * 0.16f, liftY + r * 0.64f)
                    }
                    drawLine(Color(0xFFCBD5E1).copy(alpha = 0.78f * fade), Offset(gx - r * 0.48f, liftY - r * 0.20f), Offset(gx + r * 0.44f, liftY - r * 0.36f), (1.4f * s).coerceAtLeast(0.8f))
                }
                ZombieShooterEngine.ZombieGibKind.CHUNK -> {
                    // Рваный кусок плоти с костяным сколом и тёмной кровью
                    drawZombiePoly(path, g.bloodColor.copy(alpha = 0.96f * fade), inkCol.copy(alpha = 0.85f * fade), inkW * 0.85f) {
                        moveTo(gx - r * 0.88f, liftY - r * 0.34f)
                        lineTo(gx + r * 0.12f, liftY - r * 0.82f)
                        lineTo(gx + r * 0.92f, liftY - r * 0.10f)
                        lineTo(gx + r * 0.38f, liftY + r * 0.78f)
                        lineTo(gx - r * 0.64f, liftY + r * 0.62f)
                    }
                    drawCircle(g.skinColor.copy(alpha = 0.72f * fade), r * 0.36f, Offset(gx + r * 0.14f, liftY - r * 0.12f))
                    drawLine(Color(0xFFE7DFCF).copy(alpha = 0.86f * fade), Offset(gx - r * 0.28f, liftY + r * 0.10f), Offset(gx + r * 0.42f, liftY + r * 0.24f), (1.6f * s).coerceAtLeast(0.9f), StrokeCap.Round)
                }
            }
        }
    }
}

private fun DrawScope.drawExplosionEffects(
    explosions: List<ZombieShooterEngine.ExplosionEffectEntity>,
    wx: (Float) -> Float,
    wy: (Float) -> Float,
    inView: (Float, Float, Float) -> Boolean,
    s: Float,
    fxState: RendererFxState
) {
    val path = fxState.scratchPath
    for (ex in explosions) {
        if (!inView(ex.x, ex.y, ex.maxRadius + 80f)) continue
        val t = (ex.age / ex.duration.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
        val cx = wx(ex.x)
        val cy = wy(ex.y)
        val maxR = (ex.maxRadius * s).coerceAtLeast(24f)

        // 1. Клубы тёмного дыма и огненный шар (6 детерминированных долей — разлетаются и чернеют)
        val smokeProg = ((t - 0.06f) / 0.94f).coerceIn(0f, 1f)
        if (smokeProg > 0f) {
            val smokeEase = 1f - (1f - smokeProg) * (1f - smokeProg)
            val smokeFade = (1f - smokeProg).coerceIn(0f, 1f)
            val lobeCount = if (ex.isHeavyGrenade) 7 else 5
            for (k in 0 until lobeCount) {
                val ang = ((ex.seed + k * 53) % 360) * (PI.toFloat() / 180f)
                val distFrac = 0.18f + (k % 3) * 0.20f
                val dist = maxR * distFrac * smokeEase
                val lx = cx + cos(ang) * dist
                val ly = cy + sin(ang) * dist
                val lr = maxR * (0.28f + (k % 2) * 0.12f) * (0.55f + 0.55f * smokeEase)
                // Тёмный дым снаружи
                drawCircle(
                    color = Color(0xFF1A1716).copy(alpha = 0.56f * smokeFade),
                    radius = lr * 1.15f,
                    center = Offset(lx, ly)
                )
                // Огненное сердце внутри дыма (быстро остывает из ярко-оранжевого в багровый)
                val fireFade = (1f - t * 1.95f).coerceIn(0f, 1f)
                if (fireFade > 0.02f) {
                    val lobeFire = lerp(Color(0xFFB91C1C), ex.fireColor, fireFade)
                    drawCircle(
                        color = lobeFire.copy(alpha = 0.86f * fireFade),
                        radius = lr * (0.78f * fireFade + 0.18f),
                        center = Offset(lx, ly)
                    )
                }
            }
        }

        // 2. Раскалённые лучи-осколки, вылетающие за кромку взрыва
        val shrapProg = (t / 0.52f).coerceIn(0f, 1f)
        if (shrapProg < 1f) {
            val shrapFade = (1f - shrapProg).coerceIn(0f, 1f)
            val rayCount = if (ex.isHeavyGrenade) 12 else 8
            for (k in 0 until rayCount) {
                val ang = ((ex.seed * 7 + k * (360 / rayCount) + (k * 13 % 19)) % 360) * (PI.toFloat() / 180f)
                val speedMul = 0.82f + ((ex.seed + k * 29) and 7) * 0.09f
                val headD = maxR * (0.24f + 1.12f * shrapProg) * speedMul
                val tailD = (headD - maxR * (0.28f * (1f - shrapProg * 0.6f))).coerceAtLeast(0f)
                val sx0 = cx + cos(ang) * tailD
                val sy0 = cy + sin(ang) * tailD
                val sx1 = cx + cos(ang) * headD
                val sy1 = cy + sin(ang) * headD
                drawLine(
                    color = Color(0xFFFFA938).copy(alpha = 0.90f * shrapFade),
                    start = Offset(sx0, sy0),
                    end = Offset(sx1, sy1),
                    strokeWidth = (2.8f * s * shrapFade).coerceAtLeast(1.1f),
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = Color(0xFFFFFBE6).copy(alpha = 0.95f * shrapFade),
                    radius = (2.4f * s * shrapFade).coerceAtLeast(1.0f),
                    center = Offset(sx1, sy1)
                )
            }
        }

        // 3. Ослепляющее бело-золотое ядро вспышки + органическая рваная огненная корона (без геом. палочек)
        val flashProg = (t / 0.26f).coerceIn(0f, 1f)
        if (flashProg < 1f) {
            val ff = 1f - flashProg
            val coreR = maxR * (0.36f + 0.56f * (1f - ff * ff))
            // Мягкое горячее зарево по краю взрыва
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ex.coreColor.copy(alpha = 0.96f * ff),
                        Color(0xFFFFA928).copy(alpha = 0.78f * ff),
                        Color(0xFFDC2626).copy(alpha = 0.36f * ff),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = (coreR * 1.65f).coerceAtLeast(4f)
                ),
                radius = coreR * 1.65f,
                center = Offset(cx, cy)
            )
            // Рваная многозубчатая огненная корона (острые языки пламени через Path, 0 аллокаций)
            val spikes = if (ex.isHeavyGrenade) 11 else 8
            path.reset()
            for (k in 0 until spikes * 2) {
                val baseA = (k.toFloat() / (spikes * 2)) * 2f * PI.toFloat() + (ex.seed and 63) * 0.04f
                val isTip = (k and 1) == 0
                val jitter = (((ex.seed + k * 53) and 15) / 15f)
                val rad = if (isTip) coreR * (0.98f + jitter * 0.44f) else coreR * (0.50f + jitter * 0.16f)
                val px = cx + cos(baseA) * rad
                val py = cy + sin(baseA) * rad
                if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            drawPath(path, Color(0xFFFF7A18).copy(alpha = 0.86f * ff))
            // Внутренние рваные огненные сгустки (объёмный кипящий шар пламени)
            for (k in 0..5) {
                val pa = ((ex.seed * 5 + k * 61) % 360) * (PI.toFloat() / 180f)
                val pd = coreR * (0.28f + (k % 3) * 0.14f)
                val pr = coreR * (0.34f + (k % 2) * 0.12f)
                drawCircle(
                    color = if (k % 2 == 0) Color(0xFFFFD86B).copy(alpha = 0.85f * ff) else Color(0xFFFF9224).copy(alpha = 0.82f * ff),
                    radius = pr,
                    center = Offset(cx + cos(pa) * pd, cy + sin(pa) * pd)
                )
            }
            // Бело-раскалённое сердце взрыва
            drawCircle(
                color = ex.coreColor.copy(alpha = 0.98f * ff),
                radius = coreR * 0.46f,
                center = Offset(cx, cy)
            )
        }
    }
}

// ==================== Клапаны, лужи, поля, терминалы, бочки ====================

private fun DrawScope.drawHazardVentsAndPools(
    engine: ZombieShooterEngine,
    wx: (Float) -> Float,
    wy: (Float) -> Float,
    inView: (Float, Float, Float) -> Boolean,
    s: Float,
    elapsedSec: Float,
    fxState: RendererFxState
) {
    for (v in engine.vents) {
        if (!inView(v.def.x, v.def.y, v.def.radius + 24f)) continue
        val cx = wx(v.def.x)
        val cy = wy(v.def.y)
        val r = (v.def.radius * s).coerceAtLeast(8f)
        val baseCol = if (v.def.kind == ZombieVentKind.ACID) Color(0xFF4ADE80) else Color(0xFFFACC15)
        val warnWindow = v.def.periodSec - v.def.activeSec
        val telegraph = !v.isActive && v.cycleTimer >= warnWindow - 1.4f

        drawCircle(Color(0xFF1E293B), r * 0.40f, Offset(cx, cy))
        for (bar in -1..1) {
            drawLine(
                Color(0xFF0F172A),
                Offset(cx - r * 0.30f, cy + bar * r * 0.12f),
                Offset(cx + r * 0.30f, cy + bar * r * 0.12f),
                (2.2f * s).coerceAtLeast(1.2f)
            )
        }
        drawCircle(baseCol.copy(alpha = 0.45f), r * 0.40f, Offset(cx, cy), style = Stroke((1.8f * s).coerceAtLeast(1f)))

        if (v.isActive) {
            val pulse = 0.86f + 0.14f * sin(elapsedSec * 12f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(baseCol.copy(alpha = 0.54f), baseCol.copy(alpha = 0.16f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = (r * pulse).coerceAtLeast(2f)
                ),
                radius = r * pulse,
                center = Offset(cx, cy)
            )
            // Отличие по форме и движению: кислота = пульсирующие пузыри + шевроны, радиация = вращающийся трилистник
            if (v.def.kind == ZombieVentKind.ACID) {
                drawCircle(
                    baseCol.copy(alpha = 0.90f),
                    r * pulse,
                    Offset(cx, cy),
                    style = Stroke((2.6f * s).coerceAtLeast(1.5f), pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f * s, 5f * s)))
                )
                for (b in 0..3) {
                    val phase = (elapsedSec * 1.4f + b * 0.25f) % 1f
                    val ang = b * 1.57f + elapsedSec * 0.9f
                    val bx = cx + cos(ang) * r * (0.28f + 0.44f * phase)
                    val by = cy + sin(ang) * r * (0.28f + 0.44f * phase)
                    drawCircle(baseCol.copy(alpha = (1f - phase) * 0.85f), (2.5f + 5.5f * phase) * s, Offset(bx, by), style = Stroke((1.6f * s).coerceAtLeast(1f)))
                }
            } else {
                drawCircle(baseCol.copy(alpha = 0.90f), r * pulse, Offset(cx, cy), style = Stroke((2.6f * s).coerceAtLeast(1.5f)))
                val rotDeg = elapsedSec * 55f
                for (sector in 0..2) {
                    drawArc(
                        color = baseCol.copy(alpha = 0.34f),
                        startAngle = rotDeg + sector * 120f,
                        sweepAngle = 52f,
                        useCenter = true,
                        topLeft = Offset(cx - r * 0.82f, cy - r * 0.82f),
                        size = Size(r * 1.64f, r * 1.64f)
                    )
                }
            }
        } else if (telegraph) {
            val warnProgress = ((v.cycleTimer - (warnWindow - 1.4f)) / 1.4f).coerceIn(0f, 1f)
            val blink = 0.45f + 0.48f * abs(sin(elapsedSec * 14f))
            // Чёткое предупреждение выброса с заполняющимся контуром и сходящимся кольцом
            drawCircle(baseCol.copy(alpha = 0.14f + 0.14f * warnProgress), r, Offset(cx, cy))
            drawCircle(
                color = baseCol.copy(alpha = blink),
                radius = r,
                center = Offset(cx, cy),
                style = Stroke(width = (2.8f * s).coerceAtLeast(1.5f), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f * s, 6f * s)))
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.72f),
                radius = (r * (1f - warnProgress * 0.62f)).coerceAtLeast(4f),
                center = Offset(cx, cy),
                style = Stroke(width = (1.8f * s).coerceAtLeast(1.1f))
            )
            drawArc(
                color = baseCol,
                startAngle = -90f,
                sweepAngle = 360f * warnProgress,
                useCenter = false,
                topLeft = Offset(cx - r * 0.52f, cy - r * 0.52f),
                size = Size(r * 1.04f, r * 1.04f),
                style = Stroke((2.6f * s).coerceAtLeast(1.5f), cap = StrokeCap.Round)
            )
        } else {
            drawCircle(baseCol.copy(alpha = 0.22f), r, Offset(cx, cy), style = Stroke((1.3f * s).coerceAtLeast(1f), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f * s, 8f * s))))
        }
    }

    val contourPath = fxState.scratchPath
    for (pool in engine.hazardPools) {
        if (!inView(pool.x, pool.y, pool.radius * 1.35f + 24f)) continue
        val age = (pool.maxLife - pool.life).coerceAtLeast(0f)
        val scale = ZombieShooterEngine.acidPoolVisualScale(age, pool.maxLife)
        if (scale <= 0.04f) continue
        val fadeAlpha = min(1f, scale * 1.65f)
        val cx = wx(pool.x)
        val cy = wy(pool.y)
        val isAcid = pool.kind == ZombieShooterEngine.HazardPoolKind.ACID
        val deepCol = if (isAcid) Color(0xFF14451E) else Color(0xFF4A3806)
        val midCol = if (isAcid) Color(0xFF34A832) else Color(0xFFD99B16)
        val rimCol = if (isAcid) Color(0xFFBEF264) else Color(0xFFFEF08A)
        val foamCol = if (isAcid) Color(0xFFECFCCB) else Color(0xFFFFFBEB)
        val baseRpx = (pool.radius * s).coerceAtLeast(6f)
        val steps = if (engine.reducedEffects) 24 else 42
        val stepAng = (2f * PI.toFloat()) / steps

        // Слой A: тёмный влажный ореол пропитки за кромкой
        contourPath.reset()
        for (k in 0 until steps) {
            val ang = k * stepAng
            val rr = ZombieShooterEngine.acidPoolRadiusAt(pool.radius, ang, pool.seed) * scale * s * 1.07f
            val px = cx + cos(ang) * rr
            val py = cy + sin(ang) * rr
            if (k == 0) contourPath.moveTo(px, py) else contourPath.lineTo(px, py)
        }
        contourPath.close()
        drawPath(contourPath, Color(0xFF071A0A).copy(alpha = 0.36f * fadeAlpha))

        // Слой B: основной органический контур (строго совпадает с isPointInsideHazardPool!)
        contourPath.reset()
        for (k in 0 until steps) {
            val ang = k * stepAng
            val rr = ZombieShooterEngine.acidPoolRadiusAt(pool.radius, ang, pool.seed) * scale * s
            val px = cx + cos(ang) * rr
            val py = cy + sin(ang) * rr
            if (k == 0) contourPath.moveTo(px, py) else contourPath.lineTo(px, py)
        }
        contourPath.close()
        drawPath(contourPath, midCol.copy(alpha = 0.44f * fadeAlpha))
        // Яркая светящаяся кромка точно по опасной границе урона
        drawPath(
            path = contourPath,
            color = rimCol.copy(alpha = 0.88f * fadeAlpha),
            style = Stroke(width = (2.4f * s).coerceAtLeast(1.3f), join = StrokeJoin.Round)
        )

        // Слой C: полупрозрачная внутренняя глубина со смещённым вихрем
        val swirlOffX = cos(elapsedSec * 0.7f + (pool.seed and 7)) * baseRpx * 0.08f * scale
        val swirlOffY = sin(elapsedSec * 0.6f + ((pool.seed ushr 3) and 7)) * baseRpx * 0.08f * scale
        contourPath.reset()
        for (k in 0 until steps) {
            val ang = k * stepAng
            val rr = ZombieShooterEngine.acidPoolRadiusAt(pool.radius * 0.64f, ang + 0.35f, pool.seed xor 0x5A5A) * scale * s
            val px = cx + swirlOffX + cos(ang) * rr
            val py = cy + swirlOffY + sin(ang) * rr
            if (k == 0) contourPath.moveTo(px, py) else contourPath.lineTo(px, py)
        }
        contourPath.close()
        drawPath(contourPath, deepCol.copy(alpha = 0.54f * fadeAlpha))
        drawPath(
            path = contourPath,
            color = rimCol.copy(alpha = 0.32f * fadeAlpha),
            style = Stroke(width = (1.2f * s).coerceAtLeast(0.8f), join = StrokeJoin.Round)
        )

        // Слой D: короткий всплеск при появлении лужи
        if (age < 0.30f) {
            val spFrac = (age / 0.30f).coerceIn(0f, 1f)
            val spR = baseRpx * (0.42f + 0.82f * spFrac)
            drawCircle(
                color = foamCol.copy(alpha = (1f - spFrac) * 0.76f),
                radius = spR,
                center = Offset(cx, cy),
                style = Stroke((2.6f * s * (1f - spFrac * 0.5f)).coerceAtLeast(1.2f))
            )
        }

        // Слой E: кипящие пузырьки (строго ограничены до 4 на лужу, 0 аллокаций)
        val bubbleCount = if (engine.reducedEffects) 2 else 4
        for (b in 0 until bubbleCount) {
            val bSeed = (pool.seed * 31 + b * 17)
            val bPhase = (age * (.76f + (b and 1) * .23f) + (bSeed and 15) * 0.07f) % 1f
            val bAng = ((bSeed ushr 4) and 63) * 0.098f + b * 1.55f + .12f * sin(age * 2f + b)
            val maxContourR = ZombieShooterEngine.acidPoolRadiusAt(pool.radius, bAng, pool.seed) * scale * s * 0.72f
            val distFrac = 0.18f + (((bSeed ushr 10) and 7) / 10f)
            val bx = cx + cos(bAng) * maxContourR * distFrac
            val by = cy + sin(bAng) * maxContourR * distFrac
            val bRad = ((1.8f + 3.8f * bPhase) * s * scale).coerceAtLeast(1.2f)
            val bAlpha = sin(PI.toFloat() * bPhase).coerceIn(0f, 1f)
            drawCircle(deepCol.copy(alpha = 0.55f * bAlpha * fadeAlpha), bRad, Offset(bx, by))
            drawCircle(rimCol.copy(alpha = 0.88f * bAlpha * fadeAlpha), bRad, Offset(bx, by), style = Stroke((1.2f * s).coerceAtLeast(0.9f)))
            if (bAlpha > .01f) {
                drawCircle(foamCol.copy(alpha = 0.85f * bAlpha * fadeAlpha), (bRad * 0.28f).coerceAtLeast(0.8f), Offset(bx - bRad * 0.30f, by - bRad * 0.30f))
            }
        }
    }
}

private fun DrawScope.drawBossCaseDrops(
    engine: ZombieShooterEngine,
    wx: (Float) -> Float,
    wy: (Float) -> Float,
    inView: (Float, Float, Float) -> Boolean,
    s: Float,
    elapsedSec: Float
) {
    for (drop in engine.bossCaseDrops) {
        if (!inView(drop.x, drop.y, 48f)) continue
        val t = (drop.pickupAge / .32f).coerceIn(0f, 1f)
        if (t >= 1f) continue
        val fade = 1f - t * t
        val cx = wx(drop.x + (engine.playerX - drop.x) * t)
        val cy = wy(drop.y + (engine.playerY - drop.y) * t) - 24f * s * sin(t * PI.toFloat())
        val col = drop.tier.accentColor
        val pulse = 0.85f + 0.18f * sin(elapsedSec * 7f)
        val r = (13f * s).coerceAtLeast(7f)

        // Вертикальный луч-маяк редкости кейса
        val beamH = (76f * s * (0.65f + 0.35f * fade)).coerceAtLeast(24f)
        drawLine(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, col.copy(alpha = 0.55f * fade)),
                startY = cy - beamH,
                endY = cy
            ),
            start = Offset(cx, cy - beamH),
            end = Offset(cx, cy),
            strokeWidth = (r * 0.95f).coerceAtLeast(5f),
            cap = StrokeCap.Round
        )
        drawCircle(col.copy(alpha = 0.24f * fade), r * 1.55f * pulse, Offset(cx, cy))
        drawCircle(col.copy(alpha = 0.88f * fade), r * 1.25f, Offset(cx, cy), style = Stroke((1.8f * s).coerceAtLeast(1.1f)))
        // Силуэт контейнера на земле
        val bob = sin(elapsedSec * 5.5f) * 2.5f * s
        drawRoundRect(Color(0xFF0E1420).copy(alpha = 0.94f * fade), Offset(cx - r * 0.85f, cy - r * 0.58f + bob), Size(r * 1.70f, r * 1.16f), CornerRadius(3f * s, 3f * s))
        drawRoundRect(col.copy(alpha = 0.95f * fade), Offset(cx - r * 0.85f, cy - r * 0.58f + bob), Size(r * 1.70f, r * 1.16f), CornerRadius(3f * s, 3f * s), style = Stroke((1.8f * s).coerceAtLeast(1.1f)))
        drawLine(col.copy(alpha = 0.95f * fade), Offset(cx - r * 0.72f, cy + bob), Offset(cx + r * 0.72f, cy + bob), (2.0f * s).coerceAtLeast(1.2f))
    }
}

private fun DrawScope.drawActiveFields(
    engine: ZombieShooterEngine,
    wx: (Float) -> Float,
    wy: (Float) -> Float,
    inView: (Float, Float, Float) -> Boolean,
    s: Float,
    elapsedSec: Float,
    fxState: RendererFxState
) {
    for (f in engine.activeFields) {
        if (!inView(f.x, f.y, f.radius + 20f)) continue
        val cx = wx(f.x)
        val cy = wy(f.y)
        val r = (f.radius * s).coerceAtLeast(10f)
        val fade = (f.life / min(0.8f, f.maxLife)).coerceIn(0f, 1f)
        if (f.kind == ZombieShooterEngine.ActiveFieldKind.HEALING_FIELD) {
            val col = Color(0xFF2EE59D)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(col.copy(alpha = 0.12f * fade), col.copy(alpha = 0.28f * fade), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = r.coerceAtLeast(2f)
                ),
                radius = r,
                center = Offset(cx, cy)
            )
            // Двойное сплошное кольцо + расходящаяся волна лечения + крест по центру
            drawCircle(col.copy(alpha = 0.90f * fade), r, Offset(cx, cy), style = Stroke((2.8f * s).coerceAtLeast(1.5f)))
            val waveFrac = (elapsedSec * 0.9f) % 1f
            drawCircle(col.copy(alpha = (1f - waveFrac) * 0.55f * fade), (r * waveFrac).coerceAtLeast(2f), Offset(cx, cy), style = Stroke((1.8f * s).coerceAtLeast(1f)))
            val cross = 15f * s
            val thick = (4.6f * s).coerceAtLeast(2.2f)
            drawLine(col.copy(alpha = 0.90f * fade), Offset(cx - cross, cy), Offset(cx + cross, cy), thick, StrokeCap.Round)
            drawLine(col.copy(alpha = 0.90f * fade), Offset(cx, cy - cross), Offset(cx, cy + cross), thick, StrokeCap.Round)
            // 4 малых плюса по орбите (чёткая форма лечебного поля)
            val mini = 4.5f * s
            for (k in 0..3) {
                val a = elapsedSec * 0.7f + k * (PI.toFloat() * 0.5f)
                val mx = cx + cos(a) * r * 0.62f
                val my = cy + sin(a) * r * 0.62f
                drawLine(Color.White.copy(alpha = 0.68f * fade), Offset(mx - mini, my), Offset(mx + mini, my), (1.8f * s).coerceAtLeast(1.1f), StrokeCap.Round)
                drawLine(Color.White.copy(alpha = 0.68f * fade), Offset(mx, my - mini), Offset(mx, my + mini), (1.8f * s).coerceAtLeast(1.1f), StrokeCap.Round)
            }
        } else {
            // Крио-зона: резкий шестиугольный ледяной контур + вращающаяся 6-лучевая снежинка
            val col = Color(0xFF38BDF8)
            val hex = fxState.scratchPath
            hex.reset()
            for (k in 0..5) {
                val a = k * (PI.toFloat() / 3f) + elapsedSec * 0.25f
                val px = cx + cos(a) * r
                val py = cy + sin(a) * r
                if (k == 0) hex.moveTo(px, py) else hex.lineTo(px, py)
            }
            hex.close()
            drawPath(hex, col.copy(alpha = 0.22f * fade))
            drawPath(hex, col.copy(alpha = 0.92f * fade), style = Stroke((2.6f * s).coerceAtLeast(1.5f), join = StrokeJoin.Miter))
            for (k in 0..2) {
                val a = k * (PI.toFloat() / 3f) - elapsedSec * 0.45f
                val dx = cos(a) * r * 0.76f
                val dy = sin(a) * r * 0.76f
                drawLine(Color(0xFFE0F2FE).copy(alpha = 0.65f * fade), Offset(cx - dx, cy - dy), Offset(cx + dx, cy + dy), (1.8f * s).coerceAtLeast(1.1f), StrokeCap.Round)
            }
        }
    }
}

private fun DrawScope.drawInteractivePads(
    engine: ZombieShooterEngine,
    wx: (Float) -> Float,
    wy: (Float) -> Float,
    inView: (Float, Float, Float) -> Boolean,
    s: Float,
    elapsedSec: Float,
    textMeasurer: TextMeasurer
) {
    for (pad in engine.pads) {
        if (!inView(pad.def.x, pad.def.y, pad.def.radius + 30f)) continue
        val cx = wx(pad.def.x)
        val cy = wy(pad.def.y)
        val r = (pad.def.radius * s).coerceAtLeast(10f)
        val ready = pad.cooldownTimer <= 0f
        val accent = if (pad.def.kind == ZombiePadKind.AMMO_TERMINAL) Color(0xFF4CC9F0) else Color(0xFF38BDF8)

        if (ready) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.26f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = r * 1.75f
                ),
                radius = r * 1.75f,
                center = Offset(cx, cy)
            )
        }
        drawCircle(Color(0xFF0C1322), r, Offset(cx, cy))
        drawCircle(
            color = if (ready) accent else Color(0xFF64748B),
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = (2.6f * s).coerceAtLeast(1.5f))
        )

        if (!ready) {
            val frac = (1f - pad.cooldownTimer / pad.def.cooldownSec.coerceAtLeast(1f)).coerceIn(0f, 1f)
            drawArc(
                color = accent.copy(alpha = 0.78f),
                startAngle = -90f,
                sweepAngle = 360f * frac,
                useCenter = false,
                topLeft = Offset(cx - r * 0.75f, cy - r * 0.75f),
                size = Size(r * 1.5f, r * 1.5f),
                style = Stroke(width = (3f * s).coerceAtLeast(1.5f), cap = StrokeCap.Round)
            )
        }

        val label = when {
            !ready -> "${pad.cooldownTimer.toInt() + 1}с"
            pad.def.kind == ZombiePadKind.AMMO_TERMINAL -> "AMMO [F]"
            else -> "ТУРЕЛЬ $${pad.def.costCredits}"
        }
        val measured = textMeasurer.measure(
            text = label,
            style = TextStyle(
                color = if (ready) accent else Color(0xFFCBD5E1),
                fontSize = (9.5f * s).coerceIn(7f, 12f).sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            ),
            maxLines = 1
        )
        drawText(measured, topLeft = Offset(cx - measured.size.width * 0.5f, cy - measured.size.height * 0.5f))
    }
}

private fun DrawScope.drawHazardBarrels(
    engine: ZombieShooterEngine,
    wx: (Float) -> Float,
    wy: (Float) -> Float,
    inView: (Float, Float, Float) -> Boolean,
    s: Float,
    elapsedSec: Float,
    fxState: RendererFxState
) {
    for (b in engine.barrels) {
        if (!inView(b.x, b.y, 44f)) continue
        val cx = wx(b.x)
        val cy = wy(b.y)
        val r = (b.radius * s).coerceAtLeast(5f)
        if (!b.intact) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF09090B).copy(alpha = 0.85f), Color(0xFF18181B).copy(alpha = 0.35f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = r * 1.75f
                ),
                radius = r * 1.75f,
                center = Offset(cx, cy)
            )
            drawCircle(Color(0xFF27272A).copy(alpha = 0.65f), r * 0.9f, Offset(cx, cy), style = Stroke(1.5f * s))
            continue
        }
        val bodyCol = if (b.kind == ZombieBarrelKind.EXPLOSIVE) Color(0xFF7A1D20) else Color(0xFF1E4C66)
        val innerCol = if (b.kind == ZombieBarrelKind.EXPLOSIVE) Color(0xFF5A1417) else Color(0xFF143548)
        val rimSteel = Color(0xFF525D6B)
        val hazardStencil = if (b.kind == ZombieBarrelKind.EXPLOSIVE) Color(0xFFD49A1A) else Color(0xFF93C5FD)

        // Плотная приземлённая тень (без мультяшного светящегося ореола)
        drawCircle(Color.Black.copy(alpha = 0.58f), r * 1.16f, Offset(cx + 3.2f * s, cy + 4.4f * s))
        // Завальцованный стальной обод и утопленная крышка промышленной 200-литровой бочки
        drawCircle(Color(0xFF0A0D12), r * 1.04f, Offset(cx, cy))
        drawCircle(bodyCol, r, Offset(cx, cy))
        drawCircle(innerCol, r * 0.78f, Offset(cx + r * 0.04f, cy + r * 0.04f))
        drawCircle(rimSteel.copy(alpha = 0.78f), r * 0.94f, Offset(cx, cy), style = Stroke((1.8f * s).coerceAtLeast(1.1f)))
        drawCircle(Color(0xFF12161E), r * 0.78f, Offset(cx, cy), style = Stroke((1.2f * s).coerceAtLeast(0.9f)))
        // Парные резьбовые пробки (большая заливная и малая воздушная)
        drawCircle(Color(0xFF0F131A), r * 0.19f, Offset(cx + r * 0.34f, cy - r * 0.24f))
        drawCircle(rimSteel, r * 0.11f, Offset(cx + r * 0.34f, cy - r * 0.24f))
        drawCircle(Color(0xFF0F131A), r * 0.12f, Offset(cx - r * 0.38f, cy + r * 0.26f))
        drawCircle(rimSteel, r * 0.06f, Offset(cx - r * 0.38f, cy + r * 0.26f))
        // Небольшой потёртый трафаретный ромб опасности
        val d = r * 0.26f
        val warnDiamond = fxState.scratchPath
        warnDiamond.reset()
        warnDiamond.moveTo(cx - r * 0.08f, cy - d)
        warnDiamond.lineTo(cx - r * 0.08f + d, cy)
        warnDiamond.lineTo(cx - r * 0.08f, cy + d)
        warnDiamond.lineTo(cx - r * 0.08f - d, cy)
        warnDiamond.close()
        drawPath(warnDiamond, Color(0xFF0B0E14))
        drawPath(warnDiamond, hazardStencil.copy(alpha = 0.84f), style = Stroke((1.5f * s).coerceAtLeast(1.0f)))
        if (b.hp < b.maxHp) {
            val blink = 0.45f + 0.45f * sin(elapsedSec * 20f)
            drawCircle(Color(0xFFEF4444).copy(alpha = blink), r * 1.32f, Offset(cx, cy), style = Stroke((2.2f * s).coerceAtLeast(1.3f)))
        }
    }
}

private fun DrawScope.drawPickups(
    engine: ZombieShooterEngine,
    wx: (Float) -> Float,
    wy: (Float) -> Float,
    inView: (Float, Float, Float) -> Boolean,
    s: Float,
    elapsedSec: Float,
    fxState: RendererFxState
) {
    for (p in engine.pickups) {
        if (!inView(p.x, p.y, 32f)) continue
        val blink = p.maxLife - p.age < 2.5f && ((p.age * 10f).toInt() % 2 == 0)
        if (blink) continue
        val pulse = 1f + 0.14f * sin(elapsedSec * 7f + p.age)
        val px = wx(p.x)
        val py = wy(p.y)
        val r = (12.5f * s * pulse).coerceAtLeast(4.5f)
        drawCircle(p.kind.color.copy(alpha = 0.20f), r * 1.85f, Offset(px, py))
        drawCircle(color = Color(0xFF0B1120), radius = r, center = Offset(px, py))
        drawCircle(color = p.kind.color, radius = r, center = Offset(px, py), style = Stroke(width = (2.2f * s).coerceAtLeast(1.4f)))
        when (p.kind) {
            ZombiePickupKind.MEDKIT -> {
                val arm = r * 0.52f
                val thick = (r * 0.30f).coerceAtLeast(2f)
                drawLine(p.kind.color, Offset(px - arm, py), Offset(px + arm, py), thick, StrokeCap.Round)
                drawLine(p.kind.color, Offset(px, py - arm), Offset(px, py + arm), thick, StrokeCap.Round)
            }
            ZombiePickupKind.SHIELD -> {
                drawCircle(p.kind.color.copy(alpha = 0.62f), r * 0.56f, Offset(px, py))
            }
            ZombiePickupKind.STRONGBOX -> {
                drawRoundRect(
                    color = p.kind.color,
                    topLeft = Offset(px - r * 0.55f, py - r * 0.42f),
                    size = Size(r * 1.1f, r * 0.84f),
                    cornerRadius = CornerRadius(2f * s, 2f * s)
                )
                drawLine(Color(0xFFFDE047), Offset(px - r * 0.55f, py), Offset(px + r * 0.55f, py), (2f * s).coerceAtLeast(1.2f))
            }
            else -> {
                val d = r * 0.52f
                val diamond = fxState.scratchPath
                diamond.reset()
                diamond.moveTo(px, py - d)
                diamond.lineTo(px + d, py)
                diamond.lineTo(px, py + d)
                diamond.lineTo(px - d, py)
                diamond.close()
                drawPath(diamond, color = p.kind.color)
            }
        }
    }
}

private fun DrawScope.drawActiveTurrets(
    engine: ZombieShooterEngine,
    wx: (Float) -> Float,
    wy: (Float) -> Float,
    inView: (Float, Float, Float) -> Boolean,
    s: Float,
    elapsedSec: Float
) {
    for (t in engine.activeTurrets) {
        if (!inView(t.x, t.y, 44f)) continue
        val cx = wx(t.x)
        val cy = wy(t.y)
        val r = (15.5f * s).coerceAtLeast(5f)
        drawCircle(Color.Black.copy(alpha = 0.44f), r * 1.15f, Offset(cx + 2.5f * s, cy + 3.5f * s))
        for (leg in 0..2) {
            val la = leg * 2.094f + 0.52f
            drawLine(
                color = Color(0xFF475569),
                start = Offset(cx, cy),
                end = Offset(cx + cos(la) * r * 1.32f, cy + sin(la) * r * 1.32f),
                strokeWidth = (3.6f * s).coerceAtLeast(2f),
                cap = StrokeCap.Round
            )
        }
        drawCircle(Color(0xFF1E293B), r * 0.82f, Offset(cx, cy))
        drawCircle(Color(0xFF38BDF8), r * 0.82f, Offset(cx, cy), style = Stroke((2f * s).coerceAtLeast(1.2f)))
        withTransform({ rotate(t.angle * 57.2958f, Offset(cx, cy)) }) {
            val barrelW = (3.4f * s).coerceAtLeast(1.8f)
            drawLine(Color(0xFF94A3B8), Offset(cx, cy - r * 0.25f), Offset(cx + r * 1.42f, cy - r * 0.25f), barrelW, StrokeCap.Round)
            drawLine(Color(0xFF94A3B8), Offset(cx, cy + r * 0.25f), Offset(cx + r * 1.42f, cy + r * 0.25f), barrelW, StrokeCap.Round)
            if (t.fireCooldown > 0.11f) {
                drawMuzzleStar(cx + r * 1.50f, cy, r * 0.52f, Color(0xFF38BDF8))
            }
        }
        val frac = (t.life / t.maxLife.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
        drawArc(
            color = Color(0xFF38BDF8).copy(alpha = 0.72f + 0.2f * sin(elapsedSec * 6f)),
            startAngle = -90f,
            sweepAngle = 360f * frac,
            useCenter = false,
            topLeft = Offset(cx - r * 1.18f, cy - r * 1.18f),
            size = Size(r * 2.36f, r * 2.36f),
            style = Stroke((2f * s).coerceAtLeast(1.2f))
        )
    }
}

// ==================== Псевдо-3D препятствия (3 грани, блики, заклёпки) ====================

private fun DrawScope.drawMapObstacles(
    obstacles: List<ZombieMapObstacle>,
    wx: (Float) -> Float,
    wy: (Float) -> Float,
    cam: ZombieShooterEngine.CameraRect,
    s: Float,
    elapsedSec: Float,
    fxState: RendererFxState
) {
    val sx = size.width / cam.width.coerceAtLeast(1f)
    val sy = size.height / cam.height.coerceAtLeast(1f)
    for (obs in obstacles) {
        if (obs.x + obs.w < cam.left - 30f || obs.x > cam.right + 30f ||
            obs.y + obs.h < cam.top - 30f || obs.y > cam.bottom + 30f
        ) continue

        val left = wx(obs.x)
        val top = wy(obs.y)
        val w = obs.w * sx
        val h = obs.h * sy
        val depth = when (obs.kind) {
            ZombieObstacleKind.SANDBAG, ZombieObstacleKind.JERSEY_BARRIER -> 7f * s
            else -> 13f * s
        }

        // Направленная тень
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.50f),
            topLeft = Offset(left + depth * 0.55f, top + depth * 0.90f),
            size = Size(w, h),
            cornerRadius = CornerRadius(6f * s, 6f * s)
        )

        when (obs.kind) {
            ZombieObstacleKind.CONCRETE_WALL -> {
                val cr = CornerRadius(4f * s, 4f * s)
                // Нижняя вертикальная стена (3D глубина)
                drawRoundRect(Color(0xFF1E293B), Offset(left, top), Size(w, h), cr)
                // Верхняя освещённая грань бетона
                val topH = max(4f, h - depth * 0.58f)
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color(0xFF64748B), Color(0xFF475569)),
                        startY = top,
                        endY = top + topH
                    ),
                    topLeft = Offset(left + 1.5f * s, top + 1.5f * s),
                    size = Size(max(2f, w - 3f * s), topH),
                    cornerRadius = CornerRadius(3f * s, 3f * s)
                )
                // Тонкая верхняя фаска и заклёпки
                drawLine(Color.White.copy(alpha = 0.28f), Offset(left + 4f * s, top + 2f * s), Offset(left + w - 4f * s, top + 2f * s), (1.3f * s).coerceAtLeast(1f))
                // Жёлто-чёрная предупредительная полоса на южной грани
                val stripeY = top + topH + (h - topH) * 0.5f
                drawLine(
                    color = Color(0xFFF59E0B).copy(alpha = 0.45f),
                    start = Offset(left + 6f * s, stripeY),
                    end = Offset(left + w - 6f * s, stripeY),
                    strokeWidth = (2.4f * s).coerceAtLeast(1.2f),
                    pathEffect = fxState.dash8_5
                )
                drawRoundRect(Color(0xFF94A3B8).copy(alpha = 0.32f), Offset(left, top), Size(w, h), cr, style = Stroke((1.3f * s).coerceAtLeast(1f)))
            }
            ZombieObstacleKind.SANDBAG -> {
                val cols = max(2, (obs.w / 24f).toInt())
                val segW = w / cols
                drawRoundRect(Color(0xFF201D17), Offset(left, top + 2.5f * s), Size(w, h), CornerRadius(6f * s, 6f * s))
                for (c in 0 until cols) {
                    val bx = left + c * segW + 1.2f * s
                    val bw = max(3f, segW - 2.4f * s)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFF6B6350), Color(0xFF4D4638), Color(0xFF312C23)),
                            startY = top,
                            endY = top + h
                        ),
                        topLeft = Offset(bx, top),
                        size = Size(bw, max(3f, h - 2f * s)),
                        cornerRadius = CornerRadius(5.5f * s, 5.5f * s)
                    )
                    // Прошитый шов и складки мешковины
                    drawLine(Color(0xFF1F1B14).copy(alpha = 0.65f), Offset(bx + 2.5f * s, top + h * 0.48f), Offset(bx + bw - 2.5f * s, top + h * 0.48f), (1.2f * s).coerceAtLeast(1f))
                    drawRoundRect(Color(0xFF14120E).copy(alpha = 0.78f), Offset(bx, top), Size(bw, max(3f, h - 2f * s)), CornerRadius(5.5f * s, 5.5f * s), style = Stroke((1.3f * s).coerceAtLeast(1f)))
                }
            }
            ZombieObstacleKind.REACTOR_CORE -> {
                val cx = left + w * 0.5f
                val cy = top + h * 0.5f
                val rad = min(w, h) * 0.5f
                val pulse = 0.68f + 0.32f * sin(elapsedSec * 4.5f)
                drawRoundRect(Color(0xFF111827), Offset(left, top), Size(w, h), CornerRadius(14f * s, 14f * s))
                drawRoundRect(Color(0xFF1F2937), Offset(left + 3f * s, top + 3f * s), Size(w - 6f * s, h - 8f * s), CornerRadius(11f * s, 11f * s))
                drawCircle(Color(0xFF06131C), rad * 0.80f, Offset(cx, cy))
                // Вращающиеся лопасти турбины реактора
                for (k in 0..3) {
                    val a = elapsedSec * 1.4f + k * (PI.toFloat() * 0.5f)
                    drawLine(
                        Color(0xFF10B981).copy(alpha = 0.72f),
                        Offset(cx + cos(a) * rad * 0.28f, cy + sin(a) * rad * 0.28f),
                        Offset(cx + cos(a) * rad * 0.72f, cy + sin(a) * rad * 0.72f),
                        (4.2f * s).coerceAtLeast(2f),
                        StrokeCap.Round
                    )
                }
                drawCircle(Color(0xFF10B981).copy(alpha = pulse * 0.58f), rad * 0.58f, Offset(cx, cy))
                drawCircle(Color(0xFFA7F3D0), rad * 0.28f, Offset(cx, cy))
                drawRoundRect(Color(0xFF10B981).copy(alpha = 0.8f), Offset(left, top), Size(w, h), CornerRadius(14f * s, 14f * s), style = Stroke((2.4f * s).coerceAtLeast(1.4f)))
            }
            ZombieObstacleKind.LAB_POD -> {
                drawRoundRect(Color(0xFF0F2937), Offset(left, top), Size(w, h), CornerRadius(10f * s, 10f * s))
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFF22D3EE).copy(alpha = 0.55f), Color(0xFF0891B2).copy(alpha = 0.35f))),
                    topLeft = Offset(left + 6f * s, top + 6f * s),
                    size = Size(max(2f, w - 12f * s), max(2f, h - 12f * s)),
                    cornerRadius = CornerRadius(6f * s, 6f * s)
                )
                // Стеклянный блик капсулы
                drawLine(Color.White.copy(alpha = 0.55f), Offset(left + 10f * s, top + 10f * s), Offset(left + w - 14f * s, top + 10f * s), (2f * s).coerceAtLeast(1.2f), StrokeCap.Round)
                drawRoundRect(Color(0xFF67E8F9).copy(alpha = 0.72f), Offset(left, top), Size(w, h), CornerRadius(10f * s, 10f * s), style = Stroke((1.8f * s).coerceAtLeast(1f)))
            }
            ZombieObstacleKind.TRAIN_CAR -> {
                drawRoundRect(Color(0xFF0F172A), Offset(left, top), Size(w, h), CornerRadius(8f * s, 8f * s))
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFF475569), Color(0xFF1E293B))),
                    topLeft = Offset(left + 4f * s, top + 4f * s),
                    size = Size(max(2f, w - 8f * s), max(2f, h - 12f * s)),
                    cornerRadius = CornerRadius(5f * s, 5f * s)
                )
                drawLine(Color(0xFF38BDF8).copy(alpha = 0.80f), Offset(left + 8f * s, top + h * 0.5f), Offset(left + w - 8f * s, top + h * 0.5f), (3.8f * s).coerceAtLeast(2f))
                val winCount = 5
                val winStep = (w - 28f * s) / winCount
                for (i in 0 until winCount) {
                    val wx0 = left + 16f * s + i * winStep
                    drawRoundRect(Color(0xFF0B1120), Offset(wx0, top + 8f * s), Size(winStep * 0.62f, 9f * s), CornerRadius(2f * s, 2f * s))
                    drawLine(Color(0xFF7DD3FC).copy(alpha = 0.4f), Offset(wx0 + 2f * s, top + 10f * s), Offset(wx0 + winStep * 0.5f, top + 10f * s), (1.2f * s).coerceAtLeast(1f))
                }
            }
            ZombieObstacleKind.TICKET_BOOTH -> {
                drawRoundRect(Color(0xFF27272A), Offset(left, top), Size(w, h), CornerRadius(6f * s, 6f * s))
                drawRoundRect(Color(0xFF3F3F46), Offset(left + 3f * s, top + 3f * s), Size(max(2f, w - 6f * s), max(2f, h - 9f * s)), CornerRadius(4f * s, 4f * s))
                drawRoundRect(Color(0xFFF59E0B).copy(alpha = 0.72f), Offset(left + 5f * s, top + 5f * s), Size(max(2f, w - 10f * s), max(2f, h - 12f * s)), CornerRadius(4f * s, 4f * s), style = Stroke((2f * s).coerceAtLeast(1f)))
            }
            ZombieObstacleKind.JERSEY_BARRIER -> {
                drawRoundRect(Color(0xFF334155), Offset(left, top), Size(w, h), CornerRadius(4f * s, 4f * s))
                drawRoundRect(Color(0xFF94A3B8), Offset(left + 3f * s, top + 2f * s), Size(max(2f, w - 6f * s), max(2f, h - 7f * s)), CornerRadius(3f * s, 3f * s))
                drawLine(Color(0xFFEF4444).copy(alpha = 0.85f), Offset(left + 5f * s, top + h * 0.45f), Offset(left + w - 5f * s, top + h * 0.45f), (3.2f * s).coerceAtLeast(1.5f), pathEffect = fxState.dash10_6)
            }
        }
    }
}

private fun DrawScope.drawFlashlightCone(
    cx: Float,
    cy: Float,
    angle: Float,
    s: Float,
    tint: Color,
    muzzleActive: Boolean
) {
    val coneLen = if (muzzleActive) 290f * s else 245f * s
    val halfSpread = 0.44f
    val p1 = Offset(cx + cos(angle - halfSpread) * coneLen, cy + sin(angle - halfSpread) * coneLen)
    val p2 = Offset(cx + cos(angle + halfSpread) * coneLen, cy + sin(angle + halfSpread) * coneLen)
    val conePath = Path().apply {
        moveTo(cx, cy)
        lineTo(p1.x, p1.y)
        lineTo(p2.x, p2.y)
        close()
    }
    drawPath(
        path = conePath,
        brush = Brush.radialGradient(
            colors = listOf(
                if (muzzleActive) Color(0xFFFFF3B0).copy(alpha = 0.28f) else tint.copy(alpha = 0.16f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = coneLen.coerceAtLeast(4f)
        )
    )
    if (muzzleActive) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFE066).copy(alpha = 0.26f), Color.Transparent),
                center = Offset(cx + cos(angle) * 28f * s, cy + sin(angle) * 28f * s),
                radius = 90f * s
            ),
            radius = 90f * s,
            center = Offset(cx + cos(angle) * 28f * s, cy + sin(angle) * 28f * s)
        )
    }
}

private fun DrawScope.drawHelipadSearchlight(
    cx: Float,
    cy: Float,
    s: Float,
    elapsedSec: Float
) {
    val sweepAng = elapsedSec * 0.65f
    val len = 480f * s
    for (offset in listOf(0f, PI.toFloat())) {
        val a = sweepAng + offset
        val path = Path().apply {
            moveTo(cx, cy)
            lineTo(cx + cos(a - 0.20f) * len, cy + sin(a - 0.20f) * len)
            lineTo(cx + cos(a + 0.20f) * len, cy + sin(a + 0.20f) * len)
            close()
        }
        drawPath(
            path = path,
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFEF08A).copy(alpha = 0.16f), Color.Transparent),
                center = Offset(cx, cy),
                radius = len.coerceAtLeast(4f)
            )
        )
    }
}

private fun DrawScope.drawMuzzleStar(cx: Float, cy: Float, r: Float, color: Color) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White, color.copy(alpha = 0.85f), Color.Transparent),
            center = Offset(cx, cy),
            radius = (r * 1.9f).coerceAtLeast(3f)
        ),
        radius = r * 1.9f,
        center = Offset(cx, cy)
    )
    val star = Path().apply {
        for (i in 0 until 8) {
            val a = i * (PI.toFloat() / 4f)
            val rad = if (i % 2 == 0) r * 1.45f else r * 0.45f
            val px = cx + cos(a) * rad
            val py = cy + sin(a) * rad
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
        close()
    }
    drawPath(star, Color.White)
}

private fun DrawScope.drawTacticalReticle(
    cx: Float,
    cy: Float,
    s: Float,
    accent: Color,
    spreadKick: Float,
    alpha: Float = 1f
) {
    val gap = (5.5f + spreadKick * 5f) * s
    val len = 7.5f * s
    val stroke = (1.8f * s).coerceAtLeast(1.3f)
    val a = alpha.coerceIn(0.15f, 1f)
    drawCircle(accent.copy(alpha = 0.22f * a), gap + len * 0.6f, Offset(cx, cy), style = Stroke((1.2f * s).coerceAtLeast(1f)))
    drawLine(accent.copy(alpha = a), Offset(cx - gap - len, cy), Offset(cx - gap, cy), stroke, StrokeCap.Round)
    drawLine(accent.copy(alpha = a), Offset(cx + gap, cy), Offset(cx + gap + len, cy), stroke, StrokeCap.Round)
    drawLine(accent.copy(alpha = a), Offset(cx, cy - gap - len), Offset(cx, cy - gap), stroke, StrokeCap.Round)
    drawLine(accent.copy(alpha = a), Offset(cx, cy + gap), Offset(cx, cy + gap + len), stroke, StrokeCap.Round)
    drawCircle(Color.White.copy(alpha = a), (1.8f * s).coerceAtLeast(1.2f), Offset(cx, cy))
}

// ==================== Отрисовка игроков (скульптурный риг) ====================

private fun DrawScope.drawDetailedPlayer(
    p: ZombieShooterEngine.PlayerActor,
    cx: Float,
    cy: Float,
    s: Float,
    elapsedSec: Float,
    isLocal: Boolean,
    invulnHighlight: Boolean = false,
    showNameplate: Boolean,
    textMeasurer: TextMeasurer,
    fxState: RendererFxState
) {
    val r = (ZombieShooterEngine.PLAYER_RADIUS * s).coerceAtLeast(5.5f)
    val deg = p.angle * (180f / PI.toFloat())
    val cls = p.loadout.selectedClass
    val weapon = p.currentWeapon
    val tier = weapon?.let { p.loadout.tierOf(it) } ?: ZombieItemTier.STANDARD
    val classColor = cls.accentColor

    if (p.downed) {
        val sosPulse = 1f + 0.22f * sin(elapsedSec * 9f)
        drawCircle(Color(0xFFFF3B5C).copy(alpha = 0.26f), r * 1.95f * sosPulse, Offset(cx, cy))
        drawCircle(Color(0xFFFF3B5C), r * 1.55f, Offset(cx, cy), style = Stroke((2.2f * s).coerceAtLeast(1.5f)))
        if (p.reviveProgress > 0f) {
            drawArc(
                color = Color(0xFF2EE59D),
                startAngle = -90f,
                sweepAngle = 360f * p.reviveProgress,
                useCenter = false,
                topLeft = Offset(cx - r * 1.95f, cy - r * 1.95f),
                size = Size(r * 3.9f, r * 3.9f),
                style = Stroke((3.2f * s).coerceAtLeast(2f), cap = StrokeCap.Round)
            )
        }
    }

    if (p.overdriveTimer > 0f) {
        drawCircle(
            color = Color(0xFFFFEA00).copy(alpha = 0.26f + 0.10f * sin(elapsedSec * 14f)),
            radius = r * 1.80f,
            center = Offset(cx, cy),
            style = Stroke(width = (2.4f * s).coerceAtLeast(1.6f))
        )
    }
    if (p.skillQActiveTimer > 0f) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(classColor.copy(alpha = 0.24f), Color.Transparent),
                center = Offset(cx, cy),
                radius = r * 1.95f
            ),
            radius = r * 1.95f,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = classColor.copy(alpha = 0.72f),
            radius = r * 1.65f,
            center = Offset(cx, cy),
            style = Stroke(width = (2.2f * s).coerceAtLeast(1.5f), pathEffect = fxState.dash8_5)
        )
    }

    // Энергощит
    if (p.shield > 0) {
        val hexR = r * 1.52f
        val hex = fxState.scratchPath
        hex.reset()
        for (k in 0..5) {
            val a = k * (PI.toFloat() / 3f) + elapsedSec * 0.8f
            val hx = cx + cos(a) * hexR
            val hy = cy + sin(a) * hexR
            if (k == 0) hex.moveTo(hx, hy) else hex.lineTo(hx, hy)
        }
        hex.close()
        drawPath(hex, Color(0xFF38BDF8).copy(alpha = 0.14f))
        drawPath(hex, Color(0xFF38BDF8).copy(alpha = 0.88f), style = Stroke((2f * s).coerceAtLeast(1.4f)))
    }

    // Золотисто-голубое кольцо активного режима ББ-пуль Штурмовика (5.0с)
    if (p.apAmmoTimer > 0f && !p.downed) {
        val apFrac = (p.apAmmoTimer / ZombieClass.ASSAULT.tacticalSkillDuration.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val apR = r * 1.72f
        drawCircle(ZombieShooterEngine.AP_TRACER_COLOR.copy(alpha = 0.18f), apR, Offset(cx, cy))
        drawArc(
            color = ZombieShooterEngine.AP_TRACER_COLOR,
            startAngle = -90f,
            sweepAngle = 360f * apFrac,
            useCenter = false,
            topLeft = Offset(cx - apR, cy - apR),
            size = Size(apR * 2f, apR * 2f),
            style = Stroke((2.6f * s).coerceAtLeast(1.6f), cap = StrokeCap.Round)
        )
    }

    // Лазерный целеуказатель (только при экипированном оружии)
    if (!p.downed && weapon != null) {
        val laserLen = when (weapon.category) {
            ZombieWeaponCategory.SNIPER -> 280f * s
            ZombieWeaponCategory.PLASMA, ZombieWeaponCategory.ASSAULT_RIFLE -> 160f * s
            else -> 120f * s
        }
        val laserCol = when {
            p.apAmmoTimer > 0f -> ZombieShooterEngine.AP_TRACER_COLOR
            weapon.category == ZombieWeaponCategory.SNIPER -> Color(0xFFEF4444)
            else -> weapon.tracerColor
        }
        val startX = cx + cos(p.angle) * r * 1.25f
        val startY = cy + sin(p.angle) * r * 1.25f
        val endX = startX + cos(p.angle) * laserLen
        val endY = startY + sin(p.angle) * laserLen
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(laserCol.copy(alpha = 0.58f), Color.Transparent),
                start = Offset(startX, startY),
                end = Offset(endX, endY)
            ),
            start = Offset(startX, startY),
            end = Offset(endX, endY),
            strokeWidth = (1.6f * s).coerceAtLeast(1.1f)
        )
    }

    // Основной скульптурный риг из ZombieShooterArt.kt
    val recoilAmt = (p.muzzleFlashTimer * 14f).coerceIn(0f, 1f)
    p.gait.update(p.x, p.y, p.angle, ZombieShooterEngine.PLAYER_RADIUS)
    drawWalkingLegs(p.gait, cx, cy, r, classColor, false, 1f)
    val muzzleDist = drawSculptedOperativeRig(
        cx = cx,
        cy = cy,
        r = r,
        angleDeg = deg,
        cls = cls,
        weapon = weapon,
        weaponTier = tier,
        isLocal = isLocal,
        recoil = recoilAmt,
        hurt = p.hurtFlash > 0.2f || invulnHighlight,
        punchTimer = p.punchTimer,
        punchSide = p.punchSide,
        apActive = p.apAmmoTimer > 0f
    )

    if (invulnHighlight) {
        drawCircle(
            color = Color.White.copy(alpha = 0.72f),
            radius = r * 1.24f,
            center = Offset(cx, cy),
            style = Stroke((2.4f * s).coerceAtLeast(1.4f))
        )
    }

    // Звёздная вспышка выстрела у дульного среза
    if (p.muzzleFlashTimer > 0f && !p.downed && weapon != null) {
        val mx = cx + cos(p.angle) * (muzzleDist + r * 0.20f)
        val my = cy + sin(p.angle) * (muzzleDist + r * 0.20f)
        val flashR = r * (0.68f + (if (weapon.category == ZombieWeaponCategory.SHOTGUN) 0.36f else 0f))
        drawMuzzleStar(mx, my, flashR, if (p.apAmmoTimer > 0f) ZombieShooterEngine.AP_TRACER_COLOR else weapon.tracerColor)
    }

    // Круговой индикатор перезарядки
    if (p.reloadTimer > 0f && p.reloadTotalSec > 0f) {
        val frac = (1f - p.reloadTimer / p.reloadTotalSec).coerceIn(0f, 1f)
        val arcR = r * 1.38f
        drawCircle(Color.Black.copy(alpha = 0.58f), arcR, Offset(cx, cy), style = Stroke((3.2f * s).coerceAtLeast(2f)))
        drawArc(
            color = Color(0xFFFACC15),
            startAngle = -90f,
            sweepAngle = 360f * frac,
            useCenter = false,
            topLeft = Offset(cx - arcR, cy - arcR),
            size = Size(arcR * 2f, arcR * 2f),
            style = Stroke((3.2f * s).coerceAtLeast(2f), cap = StrokeCap.Round)
        )
    }

    // Имя тиммейта в коопе
    if (showNameplate) {
        val label = if (p.downed) "SOS · ${p.name}" else p.name
        val nameStyle = TextStyle(
            color = if (p.downed) Color(0xFFFF4D6D) else classColor,
            fontSize = (9.5f * s).coerceIn(8f, 12f).sp,
            fontWeight = FontWeight.Bold
        )
        val m = textMeasurer.measure(label, nameStyle, maxLines = 1)
        val topY = cy - r * 1.90f - m.size.height
        val padX = 4f * s
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.62f),
            topLeft = Offset(cx - m.size.width * 0.5f - padX, topY - 1f * s),
            size = Size(m.size.width + padX * 2f, m.size.height + 2f * s),
            cornerRadius = CornerRadius(4f * s, 4f * s)
        )
        drawText(m, topLeft = Offset(cx - m.size.width * 0.5f, topY))
    }
}

/**
 * Контрастный слой выделения локального оперативника поверх толпы зомби:
 * кольцо с тёмным контуром, верхний маркер-шеврон и стрелка на терминал патронов при пустом запасе.
 */
private fun DrawScope.drawLocalPlayerCrowdMarker(
    p: ZombieShooterEngine.PlayerActor,
    cx: Float,
    cy: Float,
    s: Float,
    elapsedSec: Float,
    engine: ZombieShooterEngine,
    fxState: RendererFxState
) {
    val r = (ZombieShooterEngine.PLAYER_RADIUS * s).coerceAtLeast(6f)
    val accent = if (p.dashTimer > 0f) Color(0xFF7DD3FC) else if (p.invulnTimer > 0f) Color.White else p.loadout.selectedClass.accentColor
    val ringR = r * (if (p.dashTimer > 0f) 1.54f else 1.38f)

    // Тёмный контрастный ободок + яркое кольцо поверх любых врагов
    drawCircle(Color.Black.copy(alpha = 0.78f), ringR, Offset(cx, cy), style = Stroke((3.8f * s).coerceAtLeast(2.4f)))
    drawCircle(accent.copy(alpha = 0.92f), ringR, Offset(cx, cy), style = Stroke((1.9f * s).coerceAtLeast(1.3f)))

    // Верхний контрастный маркер «▼» над головой персонажа (виден в рывке и при неуязвимости)
    val bob = sin(elapsedSec * 7f) * 2f * s
    val tipY = cy - r * 1.72f + bob
    val halfW = (5.5f * s).coerceAtLeast(4f)
    val h = (6.5f * s).coerceAtLeast(4.5f)
    val chevron = fxState.scratchPath
    chevron.reset()
    chevron.moveTo(cx, tipY)
    chevron.lineTo(cx - halfW, tipY - h)
    chevron.lineTo(cx + halfW, tipY - h)
    chevron.close()
    drawPath(chevron, Color.Black.copy(alpha = 0.85f), style = Stroke((2.6f * s).coerceAtLeast(1.6f), join = StrokeJoin.Round))
    drawPath(chevron, Color.White)

    // Направляющая стрелка к доступному терминалу боеприпасов при низком/пустом резерве
    if (!p.downed && engine.isLowOrEmptyReserve(p.index)) {
        val term = engine.findNearestReadyAmmoTerminal(p.x, p.y)
        if (term != null) {
            val tdx = term.def.x - p.x
            val tdy = term.def.y - p.y
            val tDist = kotlin.math.hypot(tdx, tdy)
            if (tDist > term.def.radius + 45f) {
                val ang = kotlin.math.atan2(tdy, tdx)
                val orbitR = r * 2.45f
                val ax = cx + cos(ang) * orbitR
                val ay = cy + sin(ang) * orbitR
                val arrowSz = (7.5f * s).coerceAtLeast(5f)
                val perpX = -sin(ang)
                val perpY = cos(ang)
                val arrow = fxState.scratchPath
                arrow.reset()
                arrow.moveTo(ax + cos(ang) * arrowSz, ay + sin(ang) * arrowSz)
                arrow.lineTo(ax - cos(ang) * arrowSz * 0.55f + perpX * arrowSz * 0.65f, ay - sin(ang) * arrowSz * 0.55f + perpY * arrowSz * 0.65f)
                arrow.lineTo(ax - cos(ang) * arrowSz * 0.55f - perpX * arrowSz * 0.65f, ay - sin(ang) * arrowSz * 0.55f - perpY * arrowSz * 0.65f)
                arrow.close()
                drawPath(arrow, Color.Black.copy(alpha = 0.85f), style = Stroke((2.4f * s).coerceAtLeast(1.5f), join = StrokeJoin.Round))
                drawPath(arrow, Color(0xFF4CC9F0))
            }
        }
    }
}

/**
 * Слой предупреждений для боссов (Регургитатор, Разрушитель, Жнец) и прыжков сталкеров.
 * Сохраняется при любых настройках темы/эффектов, геометрия совпадает с фактической атакой.
 */
private fun DrawScope.drawBossAndEnemyTelegraphs(
    engine: ZombieShooterEngine,
    wx: (Float) -> Float,
    wy: (Float) -> Float,
    inView: (Float, Float, Float) -> Boolean,
    s: Float,
    elapsedSec: Float,
    fxState: RendererFxState
) {
    val dashPat = fxState.dash10_6
    for (z in engine.zombies) {
        if (!engine.illuminated(z.x, z.y)) continue
        if (!z.isBoss) {
            if (z.kind == ZombieKind.STALKER && z.stalkerTelegraphTimer > 0f && inView(z.x, z.y, 180f)) {
                val cx = wx(z.x)
                val cy = wy(z.y)
                val len = 115f * s
                val ex = cx + cos(z.angle) * len
                val ey = cy + sin(z.angle) * len
                drawLine(Color(0xFF38BDF8).copy(alpha = 0.85f), Offset(cx, cy), Offset(ex, ey), (3.0f * s).coerceAtLeast(1.8f), StrokeCap.Round, pathEffect = dashPat)
            }
            continue
        }

        val cx = wx(z.x)
        val cy = wy(z.y)
        val r = (z.radius * s).coerceAtLeast(8f)

        when (z.bossType) {
            ZombieBossType.SCAVENGER_BRUTE -> {
                // Читаемый сектор тяжёлого замаха мини-босса 1-й волны (чтобы безоружный боец мог увернуться)
                if (z.attackPhase == ZombieAttackPhase.WINDUP && z.attackKind == ZombieAttackKind.BOSS_BRUTE_SLAM && inView(z.x, z.y, 180f)) {
                    val prog = z.attackProgress
                    val reachPx = ZombieShooterEngine.attackHitReach(z, ZombieAttackKind.BOSS_BRUTE_SLAM) * s
                    val aimDeg = kotlin.math.atan2(z.attackDirY, z.attackDirX) * (180f / PI.toFloat())
                    val halfDeg = 68f
                    drawArc(
                        color = Color(0xFFF59E0B).copy(alpha = 0.14f + 0.18f * prog),
                        startAngle = aimDeg - halfDeg,
                        sweepAngle = halfDeg * 2f,
                        useCenter = true,
                        topLeft = Offset(cx - reachPx, cy - reachPx),
                        size = Size(reachPx * 2f, reachPx * 2f)
                    )
                    val innerR = (reachPx * prog).coerceAtLeast(4f)
                    drawArc(
                        color = Color(0xFFFBBF24).copy(alpha = 0.32f),
                        startAngle = aimDeg - halfDeg,
                        sweepAngle = halfDeg * 2f,
                        useCenter = true,
                        topLeft = Offset(cx - innerR, cy - innerR),
                        size = Size(innerR * 2f, innerR * 2f)
                    )
                    drawArc(
                        color = Color(0xFFFDE047).copy(alpha = 0.92f),
                        startAngle = aimDeg - halfDeg,
                        sweepAngle = halfDeg * 2f,
                        useCenter = true,
                        topLeft = Offset(cx - reachPx, cy - reachPx),
                        size = Size(reachPx * 2f, reachPx * 2f),
                        style = Stroke((2.2f * s).coerceAtLeast(1.4f), pathEffect = dashPat)
                    )
                }
            }
            ZombieBossType.REGURGITATOR -> {
                if (z.bossTelegraphTimer > 0f && inView(z.x, z.y, 320f)) {
                    val prog = (1f - z.bossTelegraphTimer / z.bossTelegraphMax.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
                    val count = if (z.bossPhase2) 8 else 5
                    val arc = if (z.bossPhase2) 2f * PI.toFloat() else 0.95f
                    val start = if (z.bossPhase2) 0f else z.bossAimAngle - arc * 0.5f
                    val step = if (z.bossPhase2) arc / count else arc / (count - 1)
                    val rayLen = 250f * s
                    if (!z.bossPhase2) {
                        val startDeg = (z.bossAimAngle - arc * 0.5f) * (180f / PI.toFloat())
                        drawArc(
                            color = Color(0xFF4ADE80).copy(alpha = 0.14f + 0.14f * prog),
                            startAngle = startDeg,
                            sweepAngle = arc * (180f / PI.toFloat()),
                            useCenter = true,
                            topLeft = Offset(cx - rayLen, cy - rayLen),
                            size = Size(rayLen * 2f, rayLen * 2f)
                        )
                    }
                    repeat(count) { idx ->
                        val a = start + idx * step
                        drawLine(
                            color = Color(0xFFBEF264).copy(alpha = 0.55f + 0.40f * prog),
                            start = Offset(cx, cy),
                            end = Offset(cx + cos(a) * rayLen, cy + sin(a) * rayLen),
                            strokeWidth = (2.6f * s).coerceAtLeast(1.5f),
                            pathEffect = dashPat
                        )
                    }
                    // Сходящееся кольцо момента удара
                    drawCircle(
                        color = Color(0xFFBEF264).copy(alpha = 0.9f),
                        radius = (r * (2.6f - 1.4f * prog)).coerceAtLeast(4f),
                        center = Offset(cx, cy),
                        style = Stroke((2.6f * s).coerceAtLeast(1.5f))
                    )
                }
            }
            ZombieBossType.DEVASTATOR -> {
                if (z.bossTelegraphTimer > 0f && inView(z.x, z.y, 400f)) {
                    val prog = (1f - z.bossTelegraphTimer / z.bossTelegraphMax.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
                    val chargeDist = 340f * 0.65f // фактическая дистанция рывка
                    val dirAng = kotlin.math.atan2(z.bossChargeDirY, z.bossChargeDirX)
                    val lenPx = chargeDist * s
                    val halfW = r
                    withTransform({ rotate(dirAng * (180f / PI.toFloat()), Offset(cx, cy)) }) {
                        // Коридор тарана шириной точно по хитбоксу босса
                        drawRect(
                            color = Color(0xFFEF4444).copy(alpha = 0.16f + 0.16f * prog),
                            topLeft = Offset(cx, cy - halfW),
                            size = Size(lenPx, halfW * 2f)
                        )
                        drawRect(
                            color = Color(0xFFFF6B35).copy(alpha = 0.34f),
                            topLeft = Offset(cx, cy - halfW),
                            size = Size(lenPx * prog, halfW * 2f)
                        )
                        drawRect(
                            color = Color(0xFFFF3B5C).copy(alpha = 0.92f),
                            topLeft = Offset(cx, cy - halfW),
                            size = Size(lenPx, halfW * 2f),
                            style = Stroke((2.4f * s).coerceAtLeast(1.5f), pathEffect = dashPat)
                        )
                    }
                }
                if (z.bossSecondaryTelegraphTimer > 0f && inView(z.x, z.y, 340f)) {
                    val prog = (1f - z.bossSecondaryTelegraphTimer / z.bossSecondaryTelegraphMax.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
                    val rayLen = 270f * s
                    repeat(6) { idx ->
                        val a = z.bossAimAngle + (idx - 2.5f) * 0.16f
                        drawLine(
                            color = Color(0xFFFFB74D).copy(alpha = 0.55f + 0.42f * prog),
                            start = Offset(cx, cy),
                            end = Offset(cx + cos(a) * rayLen, cy + sin(a) * rayLen),
                            strokeWidth = (2.2f * s).coerceAtLeast(1.3f),
                            pathEffect = dashPat
                        )
                    }
                }
            }
            ZombieBossType.WICKER_APEX -> {
                if (z.bossSecondaryTelegraphTimer > 0f) {
                    val prog = (1f - z.bossSecondaryTelegraphTimer / z.bossSecondaryTelegraphMax.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
                    val dxPos = wx(z.bossBlinkDestX)
                    val dyPos = wy(z.bossBlinkDestY)
                    val landingR = 85f * s
                    drawLine(
                        color = Color(0xFFF43F5E).copy(alpha = 0.65f),
                        start = Offset(cx, cy),
                        end = Offset(dxPos, dyPos),
                        strokeWidth = (2.0f * s).coerceAtLeast(1.2f),
                        pathEffect = dashPat
                    )
                    drawCircle(Color(0xFFF43F5E).copy(alpha = 0.14f + 0.14f * prog), landingR, Offset(dxPos, dyPos))
                    drawCircle(Color(0xFFF43F5E).copy(alpha = 0.92f), landingR, Offset(dxPos, dyPos), style = Stroke((2.4f * s).coerceAtLeast(1.4f), pathEffect = dashPat))
                    drawCircle(Color.White.copy(alpha = 0.85f), (landingR * (1f - prog * 0.72f)).coerceAtLeast(4f), Offset(dxPos, dyPos), style = Stroke((2f * s).coerceAtLeast(1.2f)))
                    val cr = 10f * s
                    drawLine(Color(0xFFFFE4E6), Offset(dxPos - cr, dyPos - cr), Offset(dxPos + cr, dyPos + cr), (2.4f * s).coerceAtLeast(1.4f), StrokeCap.Round)
                    drawLine(Color(0xFFFFE4E6), Offset(dxPos + cr, dyPos - cr), Offset(dxPos - cr, dyPos + cr), (2.4f * s).coerceAtLeast(1.4f), StrokeCap.Round)
                }
                if (z.bossTelegraphTimer > 0f && inView(z.x, z.y, 320f)) {
                    val prog = (1f - z.bossTelegraphTimer / z.bossTelegraphMax.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
                    val lanes = if (z.bossPhase2) 5 else 3
                    val rayLen = 260f * s
                    repeat(lanes) { idx ->
                        val a = z.bossAimAngle + (idx - (lanes - 1) * 0.5f) * 0.24f
                        drawLine(
                            color = Color(0xFFF43F5E).copy(alpha = 0.55f + 0.42f * prog),
                            start = Offset(cx, cy),
                            end = Offset(cx + cos(a) * rayLen, cy + sin(a) * rayLen),
                            strokeWidth = (2.6f * s).coerceAtLeast(1.5f),
                            pathEffect = dashPat
                        )
                    }
                }
            }
            null -> Unit
        }
    }
}

// ==================== Скульптурные зомби и многослойные боссы ====================

private fun easeOutCubic(t: Float): Float {
    val inv = 1f - t.coerceIn(0f, 1f)
    return 1f - inv * inv * inv
}

private fun easeOutQuart(t: Float): Float {
    val inv = 1f - t.coerceIn(0f, 1f)
    val inv2 = inv * inv
    return 1f - inv2 * inv2
}

private fun easeInOutCubic(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return if (c < 0.5f) 4f * c * c * c else {
        val f = -2f * c + 2f
        1f - f * f * f * 0.5f
    }
}

private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/** Быстрый вынос к пику удара, короткая читаемая фиксация на пике и мягкое начало возврата */
private fun strikeWhipCurve(u: Float): Float {
    val c = u.coerceIn(0f, 1f)
    return when {
        c < 0.48f -> easeOutQuart(c / 0.48f)
        c < 0.82f -> 1f
        else -> 1f - 0.06f * ((c - 0.82f) / 0.18f)
    }
}

/**
 * Вычисляет сочленённую позу корпуса, головы и рук зомби в локальных координатах (единицы радиуса r)
 * без аллокаций на кадр. Плавно смешивается с циклом ходьбы walkPhase.
 */
private fun computeStandardZombiePose(
    z: ZombieShooterEngine.ZombieEntity,
    out: ZombiePoseScratch
) {
    val idleReach = if (z.kind == ZombieKind.RUNNER || z.kind == ZombieKind.STALKER) 1.36f else 1.18f
    val sway = sin(z.walkPhase) * 0.24f
    val idleTwist = sin(z.walkPhase) * 4.5f

    // Базовая поза ходьбы (левая = -1, правая = +1)
    val baseLShX = 0.05f; val baseLShY = -0.68f
    val baseLElX = 0.62f - sway * 0.5f; val baseLElY = -0.80f
    val baseLHaX = idleReach - sway; val baseLHaY = -0.50f

    val baseRShX = 0.05f; val baseRShY = 0.68f
    val baseRElX = 0.62f + sway * 0.5f; val baseRElY = 0.80f
    val baseRHaX = idleReach + sway; val baseRHaY = 0.50f

    out.bodyOffX = 0f
    out.bodyOffY = 0f
    out.torsoTwistDeg = idleTwist
    out.headOffX = 0.14f
    out.headOffY = 0f
    out.shieldOffX = 0f
    out.sacScale = 1f
    out.jawOpen = 0f
    out.lShX = baseLShX; out.lShY = baseLShY; out.lElX = baseLElX; out.lElY = baseLElY; out.lHaX = baseLHaX; out.lHaY = baseLHaY
    out.rShX = baseRShX; out.rShY = baseRShY; out.rElX = baseRElX; out.rElY = baseRElY; out.rHaX = baseRHaX; out.rHaY = baseRHaY
    out.slashAlpha = 0f
    out.dualSlash = false

    val phase = z.attackPhase
    if (phase == ZombieAttackPhase.IDLE || z.attackKind == ZombieAttackKind.NONE) return

    val u = z.attackProgress
    val atkSide = if (z.attackSide == 0) -1f else 1f // -1 = левая рука, +1 = правая рука

    // Вспомогательная запись ударной и опорной руки (для одноруких атак)
    fun setSingleArm(
        isLeft: Boolean,
        shX: Float, shY: Float, elX: Float, elY: Float, haX: Float, haY: Float
    ) {
        if (isLeft) {
            out.lShX = shX; out.lShY = shY; out.lElX = elX; out.lElY = elY; out.lHaX = haX; out.lHaY = haY
        } else {
            out.rShX = shX; out.rShY = shY; out.rElX = elX; out.rElY = elY; out.rHaX = haX; out.rHaY = haY
        }
    }

    fun blendTowardIdle(t: Float) {
        // Небольшая затухающая инерция возврата (4% синусной волны)
        val rec = easeInOutCubic(t)
        val settle = sin(t.coerceIn(0f, 1f) * PI.toFloat()) * 0.04f
        val k = (rec + settle).coerceIn(0f, 1f)
        out.bodyOffX = lerpF(out.bodyOffX, 0f, k)
        out.bodyOffY = lerpF(out.bodyOffY, 0f, k)
        out.torsoTwistDeg = lerpF(out.torsoTwistDeg, idleTwist, k)
        out.headOffX = lerpF(out.headOffX, 0.14f, k)
        out.headOffY = lerpF(out.headOffY, 0f, k)
        out.shieldOffX = lerpF(out.shieldOffX, 0f, k)
        out.sacScale = lerpF(out.sacScale, 1f, k)
        out.lShX = lerpF(out.lShX, baseLShX, k); out.lShY = lerpF(out.lShY, baseLShY, k)
        out.lElX = lerpF(out.lElX, baseLElX, k); out.lElY = lerpF(out.lElY, baseLElY, k)
        out.lHaX = lerpF(out.lHaX, baseLHaX, k); out.lHaY = lerpF(out.lHaY, baseLHaY, k)
        out.rShX = lerpF(out.rShX, baseRShX, k); out.rShY = lerpF(out.rShY, baseRShY, k)
        out.rElX = lerpF(out.rElX, baseRElX, k); out.rElY = lerpF(out.rElY, baseRElY, k)
        out.rHaX = lerpF(out.rHaX, baseRHaX, k); out.rHaY = lerpF(out.rHaY, baseRHaY, k)
    }

    when (z.attackKind) {
        ZombieAttackKind.SHAMBLER_SWIPE, ZombieAttackKind.SPITTER_CLAW, ZombieAttackKind.NECRO_SWIPE -> {
            val isLeftAtk = atkSide < 0f
            val reachPeak = when (z.attackKind) {
                ZombieAttackKind.SPITTER_CLAW -> 1.56f
                ZombieAttackKind.NECRO_SWIPE -> 1.62f
                else -> 1.66f // + когти 0.26r = 1.92r (совпадает с hitReachMul)
            }
            val widePull = if (z.attackKind == ZombieAttackKind.NECRO_SWIPE) 1.48f else 1.38f

            fun applyPose(wind: Float, whip: Float) {
                // Замах (wind 0..1) -> удар по диагональной дуге (whip 0..1)
                val wBodyX = -0.16f * wind
                val wBodyY = atkSide * 0.08f * wind
                val wTwist = lerpF(idleTwist, atkSide * 28f, wind)
                val wHeadX = lerpF(0.14f, 0.06f, wind)

                // Ударная рука в конце замаха: плечо назад, локоть согнут широко вбок-назад, кисть отведена
                val wShX = lerpF(0.05f, -0.24f, wind)
                val wShY = atkSide * lerpF(0.68f, 0.86f, wind)
                val wElX = lerpF(0.62f, -0.44f, wind)
                val wElY = atkSide * lerpF(0.80f, 1.24f, wind)
                val wHaX = lerpF(idleReach, 0.04f, wind)
                val wHaY = atkSide * lerpF(0.50f, widePull, wind)

                // Противоположная рука впереди (опора)
                val oShX = 0.08f; val oShY = -atkSide * 0.66f
                val oElX = lerpF(0.62f, 0.68f, wind); val oElY = -atkSide * lerpF(0.80f, 0.72f, wind)
                val oHaX = lerpF(idleReach, 1.18f, wind); val oHaY = -atkSide * lerpF(0.50f, 0.34f, wind)

                if (whip <= 0f) {
                    out.bodyOffX = wBodyX
                    out.bodyOffY = wBodyY
                    out.torsoTwistDeg = wTwist
                    out.headOffX = wHeadX
                    setSingleArm(isLeftAtk, wShX, wShY, wElX, wElY, wHaX, wHaY)
                    setSingleArm(!isLeftAtk, oShX, oShY, oElX, oElY, oHaX, oHaY)
                } else {
                    out.bodyOffX = lerpF(wBodyX, 0.26f, whip)
                    out.bodyOffY = lerpF(wBodyY, -atkSide * 0.06f, whip)
                    out.torsoTwistDeg = lerpF(wTwist, -atkSide * 26f, whip)
                    out.headOffX = lerpF(wHeadX, 0.36f, whip)
                    // Круговая диагональная дуга выноса руки от стороны замаха через центр
                    val startAng = atkSide * 1.46f
                    val endAng = -atkSide * 0.16f
                    val arcAng = lerpF(startAng, endAng, whip)
                    val armExt = lerpF(1.36f, reachPeak - 0.14f, whip)
                    val sShX = lerpF(wShX, 0.32f, whip)
                    val sShY = atkSide * lerpF(0.86f, 0.56f, whip)
                    val sElX = 0.08f + cos(arcAng * 0.72f) * (armExt * 0.62f)
                    val sElY = sin(arcAng * 0.72f) * (armExt * 0.62f) + atkSide * (1f - whip) * 0.18f
                    val sHaX = 0.16f + cos(arcAng) * armExt
                    val sHaY = sin(arcAng) * armExt
                    setSingleArm(isLeftAtk, sShX, sShY, sElX, sElY, sHaX, sHaY)
                    // Опорная рука отходит назад для баланса
                    setSingleArm(
                        !isLeftAtk,
                        lerpF(oShX, -0.08f, whip), -atkSide * lerpF(0.66f, 0.76f, whip),
                        lerpF(oElX, 0.28f, whip), -atkSide * lerpF(0.72f, 0.90f, whip),
                        lerpF(oHaX, 0.64f, whip), -atkSide * lerpF(0.34f, 0.86f, whip)
                    )
                }
            }

            when (phase) {
                ZombieAttackPhase.WINDUP -> applyPose(easeOutCubic(u), 0f)
                ZombieAttackPhase.STRIKE -> {
                    val whip = strikeWhipCurve(u)
                    applyPose(1f, whip)
                    out.slashAlpha = 0.52f * sin(u * PI.toFloat()).coerceAtLeast(0f)
                    out.slashRadius = reachPeak + 0.14f
                    out.slashStartDeg = if (atkSide < 0f) -78f else 78f
                    out.slashSweepDeg = if (atkSide < 0f) 94f * whip else -94f * whip
                    out.slashColor = if (z.attackKind == ZombieAttackKind.NECRO_SWIPE) Color(0xFFE879F9) else Color(0xFFFFD6D6)
                }
                ZombieAttackPhase.RECOVERY -> {
                    applyPose(1f, 0.94f)
                    blendTowardIdle(u)
                }
                ZombieAttackPhase.IDLE -> Unit
            }
        }

        ZombieAttackKind.RUNNER_LUNGE -> {
            val isLeftAtk = atkSide < 0f
            fun applyPose(wind: Float, whip: Float) {
                val wBodyX = -0.32f * wind
                val wTwist = lerpF(idleTwist, atkSide * 22f, wind)
                val wShX = lerpF(0.05f, -0.22f, wind); val wShY = atkSide * lerpF(0.68f, 0.78f, wind)
                val wElX = lerpF(0.62f, -0.44f, wind); val wElY = atkSide * lerpF(0.80f, 1.06f, wind)
                val wHaX = lerpF(idleReach, 0.12f, wind); val wHaY = atkSide * lerpF(0.50f, 1.14f, wind)
                val oElX = lerpF(0.62f, 0.72f, wind); val oElY = -atkSide * lerpF(0.80f, 0.68f, wind)
                val oHaX = lerpF(idleReach, 1.24f, wind); val oHaY = -atkSide * lerpF(0.50f, 0.30f, wind)
                if (whip <= 0f) {
                    out.bodyOffX = wBodyX
                    out.torsoTwistDeg = wTwist
                    out.headOffX = lerpF(0.14f, 0.04f, wind)
                    setSingleArm(isLeftAtk, wShX, wShY, wElX, wElY, wHaX, wHaY)
                    setSingleArm(!isLeftAtk, 0.08f, -atkSide * 0.66f, oElX, oElY, oHaX, oHaY)
                } else {
                    out.bodyOffX = lerpF(wBodyX, 0.38f, whip)
                    out.torsoTwistDeg = lerpF(wTwist, -atkSide * 18f, whip)
                    out.headOffX = lerpF(0.04f, 0.44f, whip)
                    setSingleArm(
                        isLeftAtk,
                        lerpF(wShX, 0.40f, whip), atkSide * lerpF(0.78f, 0.44f, whip),
                        lerpF(wElX, 1.12f, whip), atkSide * lerpF(1.06f, 0.22f, whip),
                        lerpF(wHaX, 1.76f, whip), atkSide * lerpF(1.14f, -0.06f, whip)
                    )
                    setSingleArm(
                        !isLeftAtk,
                        -0.10f, -atkSide * 0.74f,
                        lerpF(oElX, 0.12f, whip), -atkSide * lerpF(0.68f, 0.94f, whip),
                        lerpF(oHaX, 0.48f, whip), -atkSide * lerpF(0.30f, 0.96f, whip)
                    )
                }
            }
            when (phase) {
                ZombieAttackPhase.WINDUP -> applyPose(easeOutCubic(u), 0f)
                ZombieAttackPhase.STRIKE -> {
                    val whip = strikeWhipCurve(u)
                    applyPose(1f, whip)
                    out.slashAlpha = 0.56f * sin(u * PI.toFloat()).coerceAtLeast(0f)
                    out.slashRadius = 1.92f
                    out.slashStartDeg = if (atkSide < 0f) -40f else 40f
                    out.slashSweepDeg = if (atkSide < 0f) 56f * whip else -56f * whip
                    out.slashColor = Color(0xFFFEF08A)
                }
                ZombieAttackPhase.RECOVERY -> {
                    applyPose(1f, 0.94f)
                    blendTowardIdle(u)
                }
                ZombieAttackPhase.IDLE -> Unit
            }
        }

        ZombieAttackKind.BLOATER_SLAM -> {
            fun applyPose(wind: Float, whip: Float) {
                val wBodyX = -0.30f * wind
                val wShX = lerpF(0.05f, -0.22f, wind)
                val wElX = lerpF(0.62f, -0.26f, wind); val wElY = lerpF(0.80f, 1.36f, wind)
                val wHaX = lerpF(idleReach, 0.08f, wind); val wHaY = lerpF(0.50f, 1.44f, wind)
                if (whip <= 0f) {
                    out.bodyOffX = wBodyX
                    out.torsoTwistDeg = 0f
                    out.headOffX = lerpF(0.14f, -0.02f, wind)
                    out.sacScale = 1f + 0.16f * wind
                    out.lShX = wShX; out.lShY = -0.82f; out.lElX = wElX; out.lElY = -wElY; out.lHaX = wHaX; out.lHaY = -wHaY
                    out.rShX = wShX; out.rShY = 0.82f; out.rElX = wElX; out.rElY = wElY; out.rHaX = wHaX; out.rHaY = wHaY
                } else {
                    out.bodyOffX = lerpF(wBodyX, 0.28f, whip)
                    out.torsoTwistDeg = 0f
                    out.headOffX = lerpF(-0.02f, 0.34f, whip)
                    out.sacScale = lerpF(1.16f, 0.96f, whip)
                    val sShX = lerpF(wShX, 0.32f, whip)
                    val sElX = lerpF(wElX, 0.98f, whip); val sElY = lerpF(wElY, 0.78f, whip)
                    val sHaX = lerpF(wHaX, 1.54f, whip); val sHaY = lerpF(wHaY, 0.24f, whip)
                    out.lShX = sShX; out.lShY = -0.74f; out.lElX = sElX; out.lElY = -sElY; out.lHaX = sHaX; out.lHaY = -sHaY
                    out.rShX = sShX; out.rShY = 0.74f; out.rElX = sElX; out.rElY = sElY; out.rHaX = sHaX; out.rHaY = sHaY
                }
            }
            when (phase) {
                ZombieAttackPhase.WINDUP -> applyPose(easeOutCubic(u), 0f)
                ZombieAttackPhase.STRIKE -> {
                    val whip = strikeWhipCurve(u)
                    applyPose(1f, whip)
                    out.slashAlpha = 0.50f * sin(u * PI.toFloat()).coerceAtLeast(0f)
                    out.slashRadius = 1.72f
                    out.slashStartDeg = -64f
                    out.slashSweepDeg = 128f * whip
                    out.slashColor = Color(0xFFBEF264)
                }
                ZombieAttackPhase.RECOVERY -> {
                    applyPose(1f, 0.94f)
                    blendTowardIdle(u)
                }
                ZombieAttackPhase.IDLE -> Unit
            }
        }

        ZombieAttackKind.SHIELD_BASH -> {
            fun applyPose(wind: Float, whip: Float) {
                val wBodyX = -0.18f * wind
                val wShield = -0.28f * wind
                if (whip <= 0f) {
                    out.bodyOffX = wBodyX
                    out.torsoTwistDeg = 8f * wind
                    out.headOffX = lerpF(0.14f, 0.04f, wind)
                    out.shieldOffX = wShield
                    out.lShX = -0.08f; out.lShY = -0.72f; out.lElX = 0.28f; out.lElY = -0.82f; out.lHaX = 0.62f + wShield; out.lHaY = -0.52f
                    out.rShX = -0.08f; out.rShY = 0.72f; out.rElX = 0.28f; out.rElY = 0.82f; out.rHaX = 0.62f + wShield; out.rHaY = 0.52f
                } else {
                    val sShield = lerpF(wShield, 0.54f, whip)
                    out.bodyOffX = lerpF(wBodyX, 0.24f, whip)
                    out.torsoTwistDeg = lerpF(8f, -6f, whip)
                    out.headOffX = lerpF(0.04f, 0.26f, whip)
                    out.shieldOffX = sShield
                    out.lShX = 0.20f; out.lShY = -0.68f; out.lElX = 0.72f; out.lElY = -0.76f; out.lHaX = 0.78f + sShield; out.lHaY = -0.54f
                    out.rShX = 0.20f; out.rShY = 0.68f; out.rElX = 0.72f; out.rElY = 0.76f; out.rHaX = 0.78f + sShield; out.rHaY = 0.54f
                }
            }
            when (phase) {
                ZombieAttackPhase.WINDUP -> applyPose(easeOutCubic(u), 0f)
                ZombieAttackPhase.STRIKE -> {
                    val whip = strikeWhipCurve(u)
                    applyPose(1f, whip)
                    out.slashAlpha = 0.62f * sin(u * PI.toFloat()).coerceAtLeast(0f)
                    out.slashRadius = 1.92f
                    out.slashStartDeg = -50f
                    out.slashSweepDeg = 100f * whip
                    out.slashColor = Color(0xFFBAE6FD)
                }
                ZombieAttackPhase.RECOVERY -> {
                    applyPose(1f, 0.94f)
                    blendTowardIdle(u)
                }
                ZombieAttackPhase.IDLE -> Unit
            }
        }

        ZombieAttackKind.SPITTER_SPIT -> {
            fun applyPose(wind: Float, whip: Float) {
                if (whip <= 0f) {
                    out.bodyOffX = -0.22f * wind
                    out.headOffX = lerpF(0.14f, -0.18f, wind)
                    out.sacScale = 1f + 0.58f * wind
                    out.torsoTwistDeg = 0f
                    out.lElX = lerpF(0.62f, 0.34f, wind); out.lElY = -lerpF(0.80f, 1.02f, wind)
                    out.lHaX = lerpF(idleReach, 0.74f, wind); out.lHaY = -lerpF(0.50f, 0.82f, wind)
                    out.rElX = lerpF(0.62f, 0.34f, wind); out.rElY = lerpF(0.80f, 1.02f, wind)
                    out.rHaX = lerpF(idleReach, 0.74f, wind); out.rHaY = lerpF(0.50f, 0.82f, wind)
                } else {
                    out.bodyOffX = lerpF(-0.22f, 0.28f, whip)
                    out.headOffX = lerpF(-0.18f, 0.48f, whip)
                    out.sacScale = lerpF(1.58f, 0.88f, whip)
                    out.lElX = lerpF(0.34f, 0.78f, whip); out.lElY = -lerpF(1.02f, 0.88f, whip)
                    out.lHaX = lerpF(0.74f, 1.32f, whip); out.lHaY = -lerpF(0.82f, 0.62f, whip)
                    out.rElX = lerpF(0.34f, 0.78f, whip); out.rElY = lerpF(1.02f, 0.88f, whip)
                    out.rHaX = lerpF(0.74f, 1.32f, whip); out.rHaY = lerpF(0.82f, 0.62f, whip)
                }
            }
            when (phase) {
                ZombieAttackPhase.WINDUP -> applyPose(easeOutCubic(u), 0f)
                ZombieAttackPhase.STRIKE -> applyPose(1f, strikeWhipCurve(u))
                ZombieAttackPhase.RECOVERY -> {
                    applyPose(1f, 0.94f)
                    blendTowardIdle(u)
                }
                ZombieAttackPhase.IDLE -> Unit
            }
        }

        ZombieAttackKind.STALKER_SLASH, ZombieAttackKind.STALKER_POUNCE -> {
            val isPounce = z.attackKind == ZombieAttackKind.STALKER_POUNCE
            fun applyPose(wind: Float, whip: Float) {
                val wBodyX = (if (isPounce) -0.34f else -0.24f) * wind
                val wElX = lerpF(0.62f, -0.36f, wind); val wElY = lerpF(0.80f, 1.28f, wind)
                val wHaX = lerpF(idleReach, -0.06f, wind); val wHaY = lerpF(0.50f, 1.38f, wind)
                if (whip <= 0f) {
                    out.bodyOffX = wBodyX
                    out.headOffX = lerpF(0.14f, 0.02f, wind)
                    out.torsoTwistDeg = 0f
                    out.lShX = -0.18f * wind; out.lShY = -0.78f; out.lElX = wElX; out.lElY = -wElY; out.lHaX = wHaX; out.lHaY = -wHaY
                    out.rShX = -0.18f * wind; out.rShY = 0.78f; out.rElX = wElX; out.rElY = wElY; out.rHaX = wHaX; out.rHaY = wHaY
                } else {
                    out.bodyOffX = lerpF(wBodyX, 0.32f, whip)
                    out.headOffX = lerpF(0.02f, 0.36f, whip)
                    val sShX = lerpF(-0.18f, 0.30f, whip)
                    val sElX = lerpF(wElX, 0.96f, whip); val sElY = lerpF(wElY, 0.62f, whip)
                    // Перекрёстный взмах (руки сходятся к центру с лёгким перехлёстом)
                    val sHaX = lerpF(wHaX, 1.44f, whip); val sHaY = lerpF(wHaY, -0.16f, whip)
                    out.lShX = sShX; out.lShY = -0.66f; out.lElX = sElX; out.lElY = -sElY; out.lHaX = sHaX; out.lHaY = -sHaY
                    out.rShX = sShX; out.rShY = 0.66f; out.rElX = sElX; out.rElY = sElY; out.rHaX = sHaX; out.rHaY = sHaY
                }
            }
            when (phase) {
                ZombieAttackPhase.WINDUP -> applyPose(easeOutCubic(u), 0f)
                ZombieAttackPhase.STRIKE -> {
                    val whip = if (isPounce) strikeWhipCurve((u * 1.45f).coerceAtMost(1f)) else strikeWhipCurve(u)
                    applyPose(1f, whip)
                    out.slashAlpha = 0.62f * sin(u.coerceIn(0f, 1f) * PI.toFloat()).coerceAtLeast(0f)
                    out.slashRadius = 1.90f
                    out.slashStartDeg = -68f
                    out.slashSweepDeg = 136f * whip
                    out.slashColor = Color(0xFF7DD3FC)
                    out.dualSlash = true
                }
                ZombieAttackPhase.RECOVERY -> {
                    applyPose(1f, 0.94f)
                    blendTowardIdle(u)
                }
                ZombieAttackPhase.IDLE -> Unit
            }
        }

        ZombieAttackKind.NECRO_CAST -> {
            fun applyPose(wind: Float, whip: Float) {
                if (whip <= 0f) {
                    out.bodyOffX = -0.14f * wind
                    out.sacScale = 1f + 0.62f * wind
                    out.lElX = lerpF(0.62f, 0.34f, wind); out.lElY = -lerpF(0.80f, 1.24f, wind)
                    out.lHaX = lerpF(idleReach, 0.80f, wind); out.lHaY = -lerpF(0.50f, 1.20f, wind)
                    out.rElX = lerpF(0.62f, 0.34f, wind); out.rElY = lerpF(0.80f, 1.24f, wind)
                    out.rHaX = lerpF(idleReach, 0.80f, wind); out.rHaY = lerpF(0.50f, 1.20f, wind)
                } else {
                    out.bodyOffX = lerpF(-0.14f, 0.20f, whip)
                    out.sacScale = lerpF(1.62f, 1.05f, whip)
                    out.lElX = lerpF(0.34f, 0.88f, whip); out.lElY = -lerpF(1.24f, 0.96f, whip)
                    out.lHaX = lerpF(0.80f, 1.42f, whip); out.lHaY = -lerpF(1.20f, 0.64f, whip)
                    out.rElX = lerpF(0.34f, 0.88f, whip); out.rElY = lerpF(1.24f, 0.96f, whip)
                    out.rHaX = lerpF(0.80f, 1.42f, whip); out.rHaY = lerpF(1.20f, 0.64f, whip)
                }
            }
            when (phase) {
                ZombieAttackPhase.WINDUP -> applyPose(easeOutCubic(u), 0f)
                ZombieAttackPhase.STRIKE -> applyPose(1f, strikeWhipCurve(u))
                ZombieAttackPhase.RECOVERY -> {
                    applyPose(1f, 0.94f)
                    blendTowardIdle(u)
                }
                ZombieAttackPhase.IDLE -> Unit
            }
        }

        else -> Unit
    }
}

private data class GrittyZombieColors(
    val ink: Color,
    val skin: Color,
    val skinShade: Color,
    val cloth: Color,
    val clothShade: Color,
    val blood: Color,
    val accent: Color,
    val claw: Color
)

private fun grittyZombieColorsFor(
    kind: ZombieKind,
    bossType: ZombieBossType?,
    hitFlash: Float,
    cryoTimer: Float
): GrittyZombieColors {
    val raw = when {
        bossType == ZombieBossType.SCAVENGER_BRUTE -> GrittyZombieColors(
            ink = Color(0xFF0A0806),
            skin = Color(0xFF6B5D4D),
            skinShade = Color(0xFF3E352B),
            cloth = Color(0xFF3B2E24),
            clothShade = Color(0xFF211914),
            blood = Color(0xFF6E1418),
            accent = Color(0xFFF59E0B),
            claw = Color(0xFFD6C7AE)
        )
        bossType == ZombieBossType.REGURGITATOR -> GrittyZombieColors(
            ink = Color(0xFF070907),
            skin = Color(0xFF4F5947),
            skinShade = Color(0xFF2D3428),
            cloth = Color(0xFF26231F),
            clothShade = Color(0xFF171513),
            blood = Color(0xFF5C1118),
            accent = Color(0xFF9CB538),
            claw = Color(0xFFC2B79B)
        )
        bossType == ZombieBossType.DEVASTATOR -> GrittyZombieColors(
            ink = Color(0xFF07090D),
            skin = Color(0xFF3E4652),
            skinShade = Color(0xFF232830),
            cloth = Color(0xFF2B313B),
            clothShade = Color(0xFF171B21),
            blood = Color(0xFF7F1D1D),
            accent = Color(0xFFD97706),
            claw = Color(0xFF8B95A5)
        )
        bossType == ZombieBossType.WICKER_APEX -> GrittyZombieColors(
            ink = Color(0xFF090608),
            skin = Color(0xFF3A242B),
            skinShade = Color(0xFF1F1217),
            cloth = Color(0xFF1B1418),
            clothShade = Color(0xFF0F0B0D),
            blood = Color(0xFF881326),
            accent = Color(0xFFD4C9B4),
            claw = Color(0xFFB5A996)
        )
        kind == ZombieKind.SHAMBLER -> GrittyZombieColors(
            ink = Color(0xFF090B0C),
            skin = Color(0xFF788272),
            skinShade = Color(0xFF4B5347),
            cloth = Color(0xFF393E37),
            clothShade = Color(0xFF242823),
            blood = Color(0xFF5E1218),
            accent = Color(0xFF9C252E),
            claw = Color(0xFF4A181B)
        )
        kind == ZombieKind.RUNNER -> GrittyZombieColors(
            ink = Color(0xFF0A0708),
            skin = Color(0xFF8E7A72),
            skinShade = Color(0xFF56443F),
            cloth = Color(0xFF3C1C20),
            clothShade = Color(0xFF241013),
            blood = Color(0xFF8A141D),
            accent = Color(0xFFB91C28),
            claw = Color(0xFF5C1116)
        )
        kind == ZombieKind.BLOATER -> GrittyZombieColors(
            ink = Color(0xFF080A08),
            skin = Color(0xFF5A6650),
            skinShade = Color(0xFF374031),
            cloth = Color(0xFF2F2A24),
            clothShade = Color(0xFF1D1A16),
            blood = Color(0xFF4C1722),
            accent = Color(0xFF9EB53F),
            claw = Color(0xFF4A3F32)
        )
        kind == ZombieKind.SPITTER -> GrittyZombieColors(
            ink = Color(0xFF080A09),
            skin = Color(0xFF747D64),
            skinShade = Color(0xFF48503D),
            cloth = Color(0xFF2E332C),
            clothShade = Color(0xFF1B1F1A),
            blood = Color(0xFF3D4B19),
            accent = Color(0xFFA2BD33),
            claw = Color(0xFF4E5E24)
        )
        kind == ZombieKind.RIOT_SHIELD -> GrittyZombieColors(
            ink = Color(0xFF07090D),
            skin = Color(0xFF6B7369),
            skinShade = Color(0xFF404740),
            cloth = Color(0xFF2C333D),
            clothShade = Color(0xFF1A1F26),
            blood = Color(0xFF611319),
            accent = Color(0xFF8B97A8),
            claw = Color(0xFF475569)
        )
        kind == ZombieKind.STALKER -> GrittyZombieColors(
            ink = Color(0xFF06080B),
            skin = Color(0xFF353D47),
            skinShade = Color(0xFF1C2128),
            cloth = Color(0xFF1B2026),
            clothShade = Color(0xFF101317),
            blood = Color(0xFF52131D),
            accent = Color(0xFFB8C7D9),
            claw = Color(0xFF9AA8B8)
        )
        else -> GrittyZombieColors( // NECRO_SPAWNER
            ink = Color(0xFF08060B),
            skin = Color(0xFF7B7670),
            skinShade = Color(0xFF4C4845),
            cloth = Color(0xFF2B1F32),
            clothShade = Color(0xFF1A1220),
            blood = Color(0xFF5A1636),
            accent = Color(0xFF9E56D8),
            claw = Color(0xFFC8BFA9)
        )
    }
    return when {
        hitFlash > 0f -> raw.copy(
            skin = Color(0xFFEAECEF),
            skinShade = Color(0xFFB8BDC4),
            cloth = Color(0xFFD0D5DC),
            clothShade = Color(0xFF8C929C)
        )
        cryoTimer > 0f -> raw.copy(
            skin = lerp(raw.skin, Color(0xFF7DD3FC), 0.52f),
            skinShade = lerp(raw.skinShade, Color(0xFF38BDF8), 0.48f),
            cloth = lerp(raw.cloth, Color(0xFF60A5FA), 0.36f)
        )
        else -> raw
    }
}

private inline fun DrawScope.drawZombiePoly(
    path: Path,
    fill: Color,
    stroke: Color? = null,
    strokeWidth: Float = 0f,
    build: Path.() -> Unit
) {
    path.reset()
    path.build()
    path.close()
    drawPath(path, fill)
    if (stroke != null && strokeWidth > 0f) {
        drawPath(path, stroke, style = Stroke(width = strokeWidth, join = StrokeJoin.Miter))
    }
}

private fun DrawScope.drawGrittyZombieTorso(
    kind: ZombieKind,
    bx: Float,
    by: Float,
    r: Float,
    s: Float,
    elapsedSec: Float,
    sacScale: Float,
    alpha: Float,
    c: GrittyZombieColors,
    path: Path
) {
    val inkW = (1.35f * s).coerceAtLeast(1.0f)
    val ink = c.ink.copy(alpha = alpha)
    when (kind) {
        ZombieKind.SHAMBLER -> {
            // Рваная грязная куртка с асимметричными сутулыми плечами и засохшей кровью
            drawZombiePoly(path, c.cloth.copy(alpha = alpha), ink, inkW) {
                moveTo(bx - r * 0.54f, by - r * 0.84f)
                lineTo(bx + r * 0.20f, by - r * 0.90f)
                lineTo(bx + r * 0.52f, by - r * 0.52f)
                lineTo(bx + r * 0.44f, by + r * 0.56f)
                lineTo(bx + r * 0.14f, by + r * 0.88f)
                lineTo(bx - r * 0.58f, by + r * 0.78f)
                lineTo(bx - r * 0.66f, by + r * 0.12f)
                lineTo(bx - r * 0.56f, by - r * 0.30f)
            }
            // Теневые складки спины и рваный лоскут с обнажённым плечом
            drawZombiePoly(path, c.clothShade.copy(alpha = alpha)) {
                moveTo(bx - r * 0.54f, by - r * 0.30f)
                lineTo(bx + r * 0.10f, by - r * 0.24f)
                lineTo(bx + r * 0.14f, by + r * 0.82f)
                lineTo(bx - r * 0.54f, by + r * 0.74f)
            }
            // Прореха на левом плече — видно трупную кожу и засохшую кровь
            drawZombiePoly(path, c.skin.copy(alpha = alpha)) {
                moveTo(bx - r * 0.18f, by - r * 0.82f)
                lineTo(bx + r * 0.24f, by - r * 0.84f)
                lineTo(bx + r * 0.36f, by - r * 0.44f)
                lineTo(bx - r * 0.08f, by - r * 0.48f)
            }
            drawCircle(c.blood.copy(alpha = 0.85f * alpha), r * 0.26f, Offset(bx + r * 0.12f, by - r * 0.56f))
            drawCircle(c.blood.copy(alpha = 0.72f * alpha), r * 0.20f, Offset(bx - r * 0.22f, by + r * 0.32f))
            // Выступающий сгорбленный позвоночник
            drawLine(ink.copy(alpha = 0.75f * alpha), Offset(bx - r * 0.46f, by), Offset(bx + r * 0.16f, by), (2.0f * s).coerceAtLeast(1.1f), StrokeCap.Round)
        }

        ZombieKind.RUNNER -> {
            // Худой, костлявый, агрессивно сутулый силуэт с ободранной окровавленной спиной и рёбрами
            drawZombiePoly(path, c.skin.copy(alpha = alpha), ink, inkW) {
                moveTo(bx - r * 0.62f, by - r * 0.54f)
                lineTo(bx + r * 0.12f, by - r * 0.84f)
                lineTo(bx + r * 0.54f, by - r * 0.44f)
                lineTo(bx + r * 0.54f, by + r * 0.44f)
                lineTo(bx + r * 0.12f, by + r * 0.84f)
                lineTo(bx - r * 0.62f, by + r * 0.54f)
                lineTo(bx - r * 0.72f, by)
            }
            // Обнажённые багровые мышцы вдоль хребта и костяные позвонки
            drawZombiePoly(path, c.blood.copy(alpha = 0.90f * alpha)) {
                moveTo(bx - r * 0.52f, by - r * 0.28f)
                lineTo(bx + r * 0.22f, by - r * 0.44f)
                lineTo(bx + r * 0.22f, by + r * 0.44f)
                lineTo(bx - r * 0.52f, by + r * 0.28f)
            }
            // Костяные позвонки и рёбра (вместо мультяшных жёлтых полос!)
            val boneCol = Color(0xFFD6CEBE).copy(alpha = 0.85f * alpha)
            for (k in -2..1) {
                val vx = bx + k * r * 0.20f
                drawLine(boneCol, Offset(vx, by - r * 0.24f), Offset(vx + r * 0.08f, by + r * 0.24f), (1.4f * s).coerceAtLeast(0.9f), StrokeCap.Round)
            }
            drawLine(boneCol, Offset(bx - r * 0.52f, by), Offset(bx + r * 0.20f, by), (2.0f * s).coerceAtLeast(1.1f), StrokeCap.Round)
        }

        ZombieKind.BLOATER -> {
            // Асимметричная раздутая гниющая туша с рваными ремнями и гнойными нарывами (НЕ неоновые круги!)
            drawZombiePoly(path, c.skinShade.copy(alpha = alpha), ink, inkW * 1.15f) {
                moveTo(bx - r * 0.76f, by - r * 0.86f)
                lineTo(bx - r * 0.18f, by - r * 1.08f)
                lineTo(bx + r * 0.42f, by - r * 0.92f)
                lineTo(bx + r * 0.66f, by - r * 0.40f)
                lineTo(bx + r * 0.62f, by + r * 0.48f)
                lineTo(bx + r * 0.34f, by + r * 0.96f)
                lineTo(bx - r * 0.32f, by + r * 1.04f)
                lineTo(bx - r * 0.80f, by + r * 0.74f)
                lineTo(bx - r * 0.86f, by - r * 0.10f)
            }
            drawZombiePoly(path, c.skin.copy(alpha = alpha)) {
                moveTo(bx - r * 0.64f, by - r * 0.74f)
                lineTo(bx - r * 0.10f, by - r * 0.92f)
                lineTo(bx + r * 0.48f, by - r * 0.44f)
                lineTo(bx + r * 0.46f, by + r * 0.52f)
                lineTo(bx - r * 0.24f, by + r * 0.88f)
                lineTo(bx - r * 0.72f, by + r * 0.56f)
            }
            // Врезающиеся в тушу остатки тёмных ремней/спецовки
            drawLine(c.clothShade.copy(alpha = alpha), Offset(bx - r * 0.66f, by - r * 0.42f), Offset(bx + r * 0.46f, by + r * 0.36f), (3.0f * s).coerceAtLeast(1.6f))
            drawLine(c.clothShade.copy(alpha = alpha), Offset(bx - r * 0.62f, by + r * 0.48f), Offset(bx + r * 0.40f, by - r * 0.30f), (2.4f * s).coerceAtLeast(1.3f))
            // Грозди пульсирующих нарывов с багрово-синюшным воспалением и мутно-жёлтым гноем
            val sacPulse = (0.92f + 0.12f * sin(elapsedSec * 6f)) * sacScale
            val sacs = arrayOf(
                Triple(-0.28f, -0.50f, 0.34f),
                Triple(-0.20f, 0.46f, 0.32f),
                Triple(-0.50f, 0.04f, 0.25f),
                Triple(0.14f, -0.58f, 0.20f)
            )
            for ((ox, oy, rad) in sacs) {
                val pPos = Offset(bx + ox * r, by + oy * r)
                drawCircle(c.blood.copy(alpha = 0.85f * alpha), r * rad * 1.26f * sacPulse, pPos)
                drawCircle(c.accent.copy(alpha = 0.82f * alpha), r * rad * 0.92f * sacPulse, pPos)
                drawCircle(Color(0xFFDDE89B).copy(alpha = 0.75f * alpha), r * rad * 0.44f * sacPulse, Offset(pPos.x - r * 0.04f, pPos.y - r * 0.04f))
            }
        }

        ZombieKind.SPITTER -> {
            // Искривлённый тощий мутант в рваном обгорелом халате с выступающим искривлённым хребтом
            drawZombiePoly(path, c.cloth.copy(alpha = alpha), ink, inkW) {
                moveTo(bx - r * 0.72f, by - r * 0.46f)
                lineTo(bx - r * 0.04f, by - r * 0.86f)
                lineTo(bx + r * 0.46f, by - r * 0.50f)
                lineTo(bx + r * 0.46f, by + r * 0.50f)
                lineTo(bx - r * 0.04f, by + r * 0.86f)
                lineTo(bx - r * 0.72f, by + r * 0.46f)
                lineTo(bx - r * 0.82f, by + r * 0.08f)
            }
            // Прожжённые кислотой пятна и узлы хребта на спине
            drawZombiePoly(path, c.skin.copy(alpha = 0.90f * alpha)) {
                moveTo(bx - r * 0.44f, by - r * 0.32f)
                lineTo(bx + r * 0.24f, by - r * 0.38f)
                lineTo(bx + r * 0.24f, by + r * 0.38f)
                lineTo(bx - r * 0.44f, by + r * 0.32f)
            }
            drawCircle(c.accent.copy(alpha = 0.55f * alpha), r * 0.22f, Offset(bx - r * 0.20f, by - r * 0.14f))
            drawCircle(c.accent.copy(alpha = 0.45f * alpha), r * 0.16f, Offset(bx - r * 0.34f, by + r * 0.18f))
            drawLine(ink, Offset(bx - r * 0.56f, by), Offset(bx + r * 0.18f, by), (2.1f * s).coerceAtLeast(1.1f), StrokeCap.Round)
        }

        ZombieKind.RIOT_SHIELD -> {
            // Заражённый боец SWAT в потёртом тёмном кевларе с броненаплечниками и брызгами крови
            drawZombiePoly(path, c.clothShade.copy(alpha = alpha), ink, inkW * 1.1f) {
                moveTo(bx - r * 0.60f, by - r * 0.94f)
                lineTo(bx + r * 0.24f, by - r * 0.96f)
                lineTo(bx + r * 0.56f, by - r * 0.58f)
                lineTo(bx + r * 0.56f, by + r * 0.58f)
                lineTo(bx + r * 0.24f, by + r * 0.96f)
                lineTo(bx - r * 0.60f, by + r * 0.94f)
            }
            // Кевларовые плиты спины и наплечники
            drawZombiePoly(path, c.cloth.copy(alpha = alpha), ink, inkW * 0.8f) {
                moveTo(bx - r * 0.48f, by - r * 0.64f)
                lineTo(bx + r * 0.30f, by - r * 0.66f)
                lineTo(bx + r * 0.42f, by - r * 0.36f)
                lineTo(bx + r * 0.42f, by + r * 0.36f)
                lineTo(bx + r * 0.30f, by + r * 0.66f)
                lineTo(bx - r * 0.48f, by + r * 0.64f)
            }
            // Ремни тактической разгрузки + брызги запёкшейся крови
            drawLine(Color(0xFF11151B).copy(alpha = alpha), Offset(bx - r * 0.46f, by - r * 0.34f), Offset(bx + r * 0.36f, by - r * 0.34f), (2.2f * s).coerceAtLeast(1.2f))
            drawLine(Color(0xFF11151B).copy(alpha = alpha), Offset(bx - r * 0.46f, by + r * 0.34f), Offset(bx + r * 0.36f, by + r * 0.34f), (2.2f * s).coerceAtLeast(1.2f))
            drawCircle(c.blood.copy(alpha = 0.82f * alpha), r * 0.22f, Offset(bx - r * 0.14f, by - r * 0.56f))
            drawCircle(c.blood.copy(alpha = 0.72f * alpha), r * 0.16f, Offset(bx + r * 0.14f, by + r * 0.46f))
        }

        ZombieKind.STALKER -> {
            // Приземистый хищный силуэт из тёмного обугленного хитина с острым белым костяным хребтом
            drawZombiePoly(path, c.skinShade.copy(alpha = alpha), ink, inkW) {
                moveTo(bx - r * 0.74f, by - r * 0.38f)
                lineTo(bx - r * 0.08f, by - r * 0.86f)
                lineTo(bx + r * 0.56f, by - r * 0.42f)
                lineTo(bx + r * 0.56f, by + r * 0.42f)
                lineTo(bx - r * 0.08f, by + r * 0.86f)
                lineTo(bx - r * 0.74f, by + r * 0.38f)
                lineTo(bx - r * 0.90f, by)
            }
            drawZombiePoly(path, c.skin.copy(alpha = alpha)) {
                moveTo(bx - r * 0.56f, by - r * 0.26f)
                lineTo(bx + r * 0.06f, by - r * 0.64f)
                lineTo(bx + r * 0.42f, by - r * 0.30f)
                lineTo(bx + r * 0.42f, by + r * 0.30f)
                lineTo(bx + r * 0.06f, by + r * 0.64f)
                lineTo(bx - r * 0.56f, by + r * 0.26f)
            }
            // Острые костяные шипы вдоль хребта (белая кость вместо неоновых полос)
            val spineBone = Color(0xFFB8C0C8).copy(alpha = 0.88f * alpha)
            for (k in 0..3) {
                val sx = bx - r * (0.58f - k * 0.24f)
                drawLine(spineBone, Offset(sx - r * 0.06f, by), Offset(sx + r * 0.08f, by), (2.2f * s).coerceAtLeast(1.2f), StrokeCap.Round)
            }
        }

        ZombieKind.NECRO_SPAWNER -> {
            // Рваный мрачный чумной балахон с костяным воротником и выступающими рёбрами
            drawZombiePoly(path, c.clothShade.copy(alpha = alpha), ink, inkW * 1.1f) {
                moveTo(bx - r * 0.84f, by - r * 0.56f)
                lineTo(bx - r * 0.22f, by - r * 0.96f)
                lineTo(bx + r * 0.40f, by - r * 0.74f)
                lineTo(bx + r * 0.56f, by - r * 0.24f)
                lineTo(bx + r * 0.56f, by + r * 0.24f)
                lineTo(bx + r * 0.40f, by + r * 0.74f)
                lineTo(bx - r * 0.22f, by + r * 0.96f)
                lineTo(bx - r * 0.84f, by + r * 0.56f)
                lineTo(bx - r * 0.96f, by + r * 0.16f)
                lineTo(bx - r * 0.74f, by)
                lineTo(bx - r * 0.96f, by - r * 0.16f)
            }
            drawZombiePoly(path, c.cloth.copy(alpha = alpha)) {
                moveTo(bx - r * 0.64f, by - r * 0.44f)
                lineTo(bx - r * 0.10f, by - r * 0.76f)
                lineTo(bx + r * 0.36f, by - r * 0.50f)
                lineTo(bx + r * 0.36f, by + r * 0.50f)
                lineTo(bx - r * 0.10f, by + r * 0.76f)
                lineTo(bx - r * 0.64f, by + r * 0.44f)
            }
            // Бледные костяные рёбра-наплечники по краям мантии
            val bone = c.claw.copy(alpha = 0.92f * alpha)
            drawLine(bone, Offset(bx - r * 0.30f, by - r * 0.66f), Offset(bx + r * 0.18f, by - r * 0.46f), (2.2f * s).coerceAtLeast(1.2f), StrokeCap.Round)
            drawLine(bone, Offset(bx - r * 0.30f, by + r * 0.66f), Offset(bx + r * 0.18f, by + r * 0.46f), (2.2f * s).coerceAtLeast(1.2f), StrokeCap.Round)
            drawLine(bone, Offset(bx - r * 0.50f, by - r * 0.36f), Offset(bx - r * 0.14f, by - r * 0.20f), (1.7f * s).coerceAtLeast(1.0f), StrokeCap.Round)
            drawLine(bone, Offset(bx - r * 0.50f, by + r * 0.36f), Offset(bx - r * 0.14f, by + r * 0.20f), (1.7f * s).coerceAtLeast(1.0f), StrokeCap.Round)
        }
    }
}

private fun DrawScope.drawGrittyRiotShield(
    sxPos: Float,
    by: Float,
    r: Float,
    s: Float,
    heightMul: Float,
    alpha: Float,
    path: Path
) {
    val halfH = r * 1.04f * heightMul
    val inkW = (1.4f * s).coerceAtLeast(1.0f)
    // Скошенный тяжёлый стальной полицейский щит с потёртостями и кровью
    drawZombiePoly(path, Color(0xFF151920).copy(alpha = alpha), Color(0xFF06080B).copy(alpha = alpha), inkW) {
        moveTo(sxPos, by - halfH * 0.92f)
        lineTo(sxPos + r * 0.34f, by - halfH)
        lineTo(sxPos + r * 0.46f, by - halfH * 0.76f)
        lineTo(sxPos + r * 0.46f, by + halfH * 0.76f)
        lineTo(sxPos + r * 0.34f, by + halfH)
        lineTo(sxPos, by + halfH * 0.92f)
    }
    // Матовая стальная лицевая плита
    drawZombiePoly(path, Color(0xFF47505C).copy(alpha = alpha)) {
        moveTo(sxPos + r * 0.08f, by - halfH * 0.84f)
        lineTo(sxPos + r * 0.30f, by - halfH * 0.90f)
        lineTo(sxPos + r * 0.39f, by - halfH * 0.70f)
        lineTo(sxPos + r * 0.39f, by + halfH * 0.70f)
        lineTo(sxPos + r * 0.30f, by + halfH * 0.90f)
        lineTo(sxPos + r * 0.08f, by + halfH * 0.84f)
    }
    // Узкая тёмная бронированная смотровая щель с трещиной (без неоновой полосы!)
    drawRoundRect(
        color = Color(0xFF0D1117).copy(alpha = alpha),
        topLeft = Offset(sxPos + r * 0.14f, by - halfH * 0.32f),
        size = Size(r * 0.20f, halfH * 0.64f),
        cornerRadius = CornerRadius(1.2f * s, 1.2f * s)
    )
    drawLine(Color(0xFF94A3B8).copy(alpha = 0.45f * alpha), Offset(sxPos + r * 0.26f, by - halfH * 0.22f), Offset(sxPos + r * 0.20f, by + halfH * 0.12f), (1.1f * s).coerceAtLeast(0.8f))
    // Засохшие следы крови и царапины на передней кромке тарана
    drawLine(Color(0xFF5C1116).copy(alpha = 0.85f * alpha), Offset(sxPos + r * 0.36f, by - halfH * 0.64f), Offset(sxPos + r * 0.38f, by - halfH * 0.24f), (2.2f * s).coerceAtLeast(1.2f), StrokeCap.Round)
    drawLine(Color(0xFF7A1820).copy(alpha = 0.75f * alpha), Offset(sxPos + r * 0.35f, by + halfH * 0.30f), Offset(sxPos + r * 0.38f, by + halfH * 0.62f), (2.0f * s).coerceAtLeast(1.1f), StrokeCap.Round)
    // Заклёпки по краям щита
    drawCircle(Color(0xFF1F242C).copy(alpha = alpha), (1.4f * s).coerceAtLeast(0.9f), Offset(sxPos + r * 0.24f, by - halfH * 0.68f))
    drawCircle(Color(0xFF1F242C).copy(alpha = alpha), (1.4f * s).coerceAtLeast(0.9f), Offset(sxPos + r * 0.24f, by + halfH * 0.68f))
}

private fun DrawScope.drawGrittyZombieHead(
    kind: ZombieKind,
    hx: Float,
    hy: Float,
    r: Float,
    s: Float,
    sacScale: Float,
    jawOpen: Float,
    alpha: Float,
    c: GrittyZombieColors,
    path: Path
) {
    val headR = r * 0.50f
    val inkW = (1.3f * s).coerceAtLeast(1.0f)
    val ink = c.ink.copy(alpha = alpha)

    // Раскрытая окровавленная пасть (при укусе в финале)
    if (jawOpen > 0.12f) {
        val jawR = headR * (0.44f + 0.32f * jawOpen)
        drawCircle(Color(0xFF33060A).copy(alpha = alpha), jawR, Offset(hx + r * 0.34f, hy))
        drawCircle(Color(0xFF8C141E).copy(alpha = alpha), jawR * 0.58f, Offset(hx + r * 0.38f, hy))
    }

    // Тень головы на плечах
    drawCircle(Color.Black.copy(alpha = 0.45f * alpha), headR * 1.12f, Offset(hx + r * 0.03f, hy + r * 0.05f))

    when (kind) {
        ZombieKind.RIOT_SHIELD -> {
            // Потёртый треснутый шлем SWAT с тёмным забралом (без мультяшных глаз!)
            drawZombiePoly(path, Color(0xFF232933).copy(alpha = alpha), ink, inkW) {
                moveTo(hx - headR * 0.96f, hy - headR * 0.72f)
                lineTo(hx + headR * 0.22f, hy - headR * 0.98f)
                lineTo(hx + headR * 0.98f, hy - headR * 0.58f)
                lineTo(hx + headR * 1.04f, hy + headR * 0.58f)
                lineTo(hx + headR * 0.22f, hy + headR * 0.98f)
                lineTo(hx - headR * 0.96f, hy + headR * 0.72f)
            }
            // Поцарапанное тёмное забрало шлема
            drawZombiePoly(path, Color(0xFF0E131B).copy(alpha = alpha)) {
                moveTo(hx + headR * 0.36f, hy - headR * 0.68f)
                lineTo(hx + headR * 0.94f, hy - headR * 0.50f)
                lineTo(hx + headR * 0.96f, hy + headR * 0.50f)
                lineTo(hx + headR * 0.36f, hy + headR * 0.68f)
            }
            drawLine(Color(0xFF94A3B8).copy(alpha = 0.55f * alpha), Offset(hx + headR * 0.52f, hy - headR * 0.40f), Offset(hx + headR * 0.78f, hy + headR * 0.14f), (1.1f * s).coerceAtLeast(0.8f))
            // Трещина и пятно крови на макушке шлема
            drawCircle(c.blood.copy(alpha = 0.85f * alpha), headR * 0.28f, Offset(hx - headR * 0.26f, hy - headR * 0.20f))
        }

        ZombieKind.NECRO_SPAWNER -> {
            // Капюшон с костяным черепом-короной и глубокими глазницами
            drawZombiePoly(path, c.cloth.copy(alpha = alpha), ink, inkW) {
                moveTo(hx - headR * 1.15f, hy - headR * 0.72f)
                lineTo(hx + headR * 0.12f, hy - headR * 0.95f)
                lineTo(hx + headR * 0.96f, hy - headR * 0.42f)
                lineTo(hx + headR * 0.96f, hy + headR * 0.42f)
                lineTo(hx + headR * 0.12f, hy + headR * 0.95f)
                lineTo(hx - headR * 1.15f, hy + headR * 0.72f)
                lineTo(hx - headR * 1.32f, hy)
            }
            // Костяная лицевая маска / рога
            val bone = c.claw.copy(alpha = alpha)
            drawZombiePoly(path, bone, ink, inkW * 0.75f) {
                moveTo(hx - headR * 0.15f, hy - headR * 0.54f)
                lineTo(hx + headR * 0.88f, hy - headR * 0.36f)
                lineTo(hx + headR * 0.96f, hy)
                lineTo(hx + headR * 0.88f, hy + headR * 0.36f)
                lineTo(hx - headR * 0.15f, hy + headR * 0.54f)
            }
            drawLine(bone, Offset(hx - headR * 0.10f, hy - headR * 0.50f), Offset(hx - headR * 0.72f, hy - headR * 1.12f), (2.2f * s).coerceAtLeast(1.2f), StrokeCap.Round)
            drawLine(bone, Offset(hx - headR * 0.10f, hy + headR * 0.50f), Offset(hx - headR * 0.72f, hy + headR * 1.12f), (2.2f * s).coerceAtLeast(1.2f), StrokeCap.Round)
            // Маленькие зловещие тёмно-фиолетовые точки в прорезях черепа
            for (sign in listOf(-1f, 1f)) {
                val ePos = Offset(hx + headR * 0.56f, hy + sign * headR * 0.24f)
                drawCircle(ink, (r * 0.11f).coerceAtLeast(1.4f), ePos)
                drawCircle(c.accent.copy(alpha = 0.90f * alpha), (r * 0.065f).coerceAtLeast(0.9f), ePos)
            }
        }

        ZombieKind.STALKER -> {
            // Узкий вытянутый хищный череп-клин без огромных глаз
            drawZombiePoly(path, c.skin.copy(alpha = alpha), ink, inkW) {
                moveTo(hx - headR * 0.92f, hy - headR * 0.58f)
                lineTo(hx + headR * 0.26f, hy - headR * 0.74f)
                lineTo(hx + headR * 1.12f, hy - headR * 0.22f)
                lineTo(hx + headR * 1.12f, hy + headR * 0.22f)
                lineTo(hx + headR * 0.26f, hy + headR * 0.74f)
                lineTo(hx - headR * 0.92f, hy + headR * 0.58f)
            }
            drawLine(Color(0xFFB8C0C8).copy(alpha = 0.85f * alpha), Offset(hx - headR * 0.68f, hy), Offset(hx + headR * 0.74f, hy), (1.6f * s).coerceAtLeast(0.9f))
            for (sign in listOf(-1f, 1f)) {
                val ePos = Offset(hx + headR * 0.64f, hy + sign * headR * 0.26f)
                drawCircle(ink, (r * 0.10f).coerceAtLeast(1.2f), ePos)
                drawCircle(Color(0xFFDBEAFE).copy(alpha = 0.88f * alpha), (r * 0.055f).coerceAtLeast(0.8f), ePos)
            }
        }

        else -> {
            // Органическая угловато-черепная голова заражённого (НЕ ровный мультяшный кружок!)
            val skullW = if (kind == ZombieKind.RUNNER || kind == ZombieKind.SPITTER) 0.84f else 1.0f
            drawZombiePoly(path, c.skin.copy(alpha = alpha), ink, inkW) {
                moveTo(hx - headR * 0.90f, hy - headR * 0.64f * skullW)
                lineTo(hx - headR * 0.10f, hy - headR * 0.94f * skullW)
                lineTo(hx + headR * 0.76f, hy - headR * 0.70f * skullW)
                lineTo(hx + headR * 0.98f, hy - headR * 0.28f * skullW)
                lineTo(hx + headR * 0.98f, hy + headR * 0.28f * skullW)
                lineTo(hx + headR * 0.76f, hy + headR * 0.70f * skullW)
                lineTo(hx - headR * 0.10f, hy + headR * 0.94f * skullW)
                lineTo(hx - headR * 0.90f, hy + headR * 0.64f * skullW)
                lineTo(hx - headR * 1.02f, hy)
            }
            // Спутанные тёмные волосы / рана на черепе (у каждого типа свой шрам)
            when (kind) {
                ZombieKind.SHAMBLER -> {
                    drawZombiePoly(path, Color(0xFF1D1B1A).copy(alpha = 0.85f * alpha)) {
                        moveTo(hx - headR * 0.84f, hy - headR * 0.56f)
                        lineTo(hx + headR * 0.10f, hy - headR * 0.78f)
                        lineTo(hx - headR * 0.08f, hy + headR * 0.22f)
                        lineTo(hx - headR * 0.76f, hy + headR * 0.44f)
                    }
                    drawCircle(c.blood.copy(alpha = 0.80f * alpha), headR * 0.22f, Offset(hx + headR * 0.16f, hy + headR * 0.30f))
                }
                ZombieKind.RUNNER -> {
                    drawLine(c.blood.copy(alpha = 0.90f * alpha), Offset(hx - headR * 0.56f, hy - headR * 0.16f), Offset(hx + headR * 0.44f, hy + headR * 0.24f), (2.2f * s).coerceAtLeast(1.2f), StrokeCap.Round)
                }
                ZombieKind.BLOATER -> {
                    drawCircle(c.blood.copy(alpha = 0.75f * alpha), headR * 0.34f, Offset(hx - headR * 0.18f, hy + headR * 0.22f))
                    drawCircle(c.accent.copy(alpha = 0.75f * alpha), headR * 0.20f, Offset(hx - headR * 0.18f, hy + headR * 0.22f))
                }
                ZombieKind.SPITTER -> {
                    // Раздутый мутно-жёлтый кислотный зоб с тёмной обожжённой окантовкой (выпирает на замахе)
                    val sacR = r * 0.30f * sacScale
                    val mouthX = hx + r * (0.42f + (sacScale - 1f) * 0.16f)
                    drawCircle(Color(0xFF283018).copy(alpha = 0.92f * alpha), sacR * 1.24f, Offset(mouthX, hy))
                    drawCircle(c.accent.copy(alpha = 0.88f * alpha), sacR * 0.92f, Offset(mouthX, hy))
                    drawCircle(Color(0xFFE0EC9C).copy(alpha = 0.72f * alpha), sacR * 0.42f, Offset(mouthX + r * 0.04f, hy - r * 0.04f))
                }
                else -> Unit
            }
            // Утопленные тёмные глазницы с маленькими не-мультяшными хищными точками
            val glintCol = when (kind) {
                ZombieKind.SPITTER, ZombieKind.BLOATER -> Color(0xFFD0DE78)
                else -> Color(0xFFD9363E)
            }
            for (sign in listOf(-1f, 1f)) {
                val ePos = Offset(hx + headR * 0.64f, hy + sign * headR * 0.32f * skullW)
                drawCircle(ink.copy(alpha = 0.92f * alpha), (r * 0.11f).coerceAtLeast(1.3f), ePos)
                drawCircle(glintCol.copy(alpha = 0.88f * alpha), (r * 0.055f).coerceAtLeast(0.8f), Offset(ePos.x + r * 0.02f, ePos.y))
            }
        }
    }
}

private fun DrawScope.drawDetailedZombie(
    z: ZombieShooterEngine.ZombieEntity,
    cx: Float,
    cy: Float,
    s: Float,
    elapsedSec: Float,
    palette: ZombieArenaPalette,
    wx: (Float) -> Float,
    wy: (Float) -> Float,
    fxState: RendererFxState
) {
    val r = (z.radius * s).coerceAtLeast(5f)
    val c = grittyZombieColorsFor(z.kind, z.bossType, z.hitFlash, z.cryoTimer)
    val baseColor = z.bossType?.accentColor ?: c.accent
    val stalkerVisible = z.stalkerLungeTimer > 0f || z.attackPhase != ZombieAttackPhase.IDLE || z.hitFlash > 0f
    val alpha = if (z.kind == ZombieKind.STALKER && !stalkerVisible) 0.56f else 1f
    val deg = z.angle * (180f / PI.toFloat())

    val pose = fxState.pose
    if (!z.isBoss) {
        computeStandardZombiePose(z, pose)
    } else {
        pose.bodyOffX = 0f; pose.bodyOffY = 0f; pose.torsoTwistDeg = 0f; pose.slashAlpha = 0f
    }

    // Элитный модификатор (строгий не-кричащий тактический контур)
    if (z.isElite) {
        val pulse = 1.28f + 0.08f * sin(elapsedSec * 7f)
        drawCircle(z.eliteMod.rimColor.copy(alpha = 0.14f), r * pulse, Offset(cx, cy))
        drawCircle(z.eliteMod.rimColor.copy(alpha = 0.78f), r * pulse, Offset(cx, cy), style = Stroke((2.0f * s).coerceAtLeast(1.3f)))
    }

    // Призрачный ореол Сталкера при рывке/телеграфе (холодная сталь, не неон)
    if (z.kind == ZombieKind.STALKER && (z.stalkerLungeTimer > 0f || z.stalkerTelegraphTimer > 0f)) {
        drawCircle(Color(0xFF94A3B8).copy(alpha = 0.34f), r * 1.48f, Offset(cx, cy), style = Stroke((1.8f * s).coerceAtLeast(1.1f)))
    }

    // Приглушённая оккультная печать под некромантом
    if (z.kind == ZombieKind.NECRO_SPAWNER) {
        val castBoost = if (z.attackKind == ZombieAttackKind.NECRO_CAST && z.attackPhase != ZombieAttackPhase.IDLE) 0.24f else 0f
        val runeR = r * (1.40f + 0.08f * sin(elapsedSec * 5f) + castBoost)
        drawCircle(
            color = Color(0xFF7E22CE).copy(alpha = (0.38f + castBoost).coerceAtMost(0.76f)),
            radius = runeR,
            center = Offset(cx, cy),
            style = Stroke((1.8f * s).coerceAtLeast(1.1f), pathEffect = fxState.dash8_5)
        )
    }

    // Мягкая тень на земле следует за смещением корпуса при замахе/ударе
    val cosA = cos(z.angle)
    val sinA = sin(z.angle)
    val shadowOffX = (pose.bodyOffX * cosA - pose.bodyOffY * sinA) * r
    val shadowOffY = (pose.bodyOffX * sinA + pose.bodyOffY * cosA) * r
    drawCircle(Color.Black.copy(alpha = 0.52f * alpha), r * 1.12f, Offset(cx + shadowOffX + 2.8f * s, cy + shadowOffY + 4.0f * s))
    z.gait.update(z.x, z.y, z.angle, z.radius)
    drawWalkingLegs(z.gait, cx, cy, r, c.cloth, true, alpha)

    withTransform({
        rotate(degrees = deg, pivot = Offset(cx, cy))
    }) {
        if (z.isBoss) {
            drawBossBody(z, cx, cy, r, s, elapsedSec, c, fxState)
        } else {
            val bx = cx + pose.bodyOffX * r
            val by = cy + pose.bodyOffY * r
            val armW = (r * (if (z.kind == ZombieKind.RUNNER || z.kind == ZombieKind.SPITTER) 0.22f else 0.26f)).coerceAtLeast(2.0f)
            val sleeveCol = if (z.kind == ZombieKind.SHAMBLER || z.kind == ZombieKind.RIOT_SHIELD || z.kind == ZombieKind.NECRO_SPAWNER) c.cloth else c.skin

            // 1. Вторичный лёгкий след взмаха строго в фазе STRIKE (скрываем, если ударная рука отстрелена)
            val activeArmPresent = when {
                z.lostArmCount >= 2 -> false
                pose.dualSlash -> z.hasLeftArm || z.hasRightArm
                z.attackSide == 0 -> z.hasLeftArm
                else -> z.hasRightArm
            }
            if (activeArmPresent && pose.slashAlpha > 0.02f && abs(pose.slashSweepDeg) > 4f) {
                val sr = r * pose.slashRadius
                drawArc(
                    color = pose.slashColor.copy(alpha = pose.slashAlpha * 0.78f * alpha),
                    startAngle = pose.slashStartDeg,
                    sweepAngle = pose.slashSweepDeg,
                    useCenter = false,
                    topLeft = Offset(cx - sr, cy - sr),
                    size = Size(sr * 2f, sr * 2f),
                    style = Stroke(width = (2.6f * s).coerceAtLeast(1.5f), cap = StrokeCap.Round)
                )
                if (pose.dualSlash && z.hasLeftArm && z.hasRightArm) {
                    val sr2 = sr * 0.86f
                    drawArc(
                        color = Color(0xFFDDE5EE).copy(alpha = pose.slashAlpha * 0.55f * alpha),
                        startAngle = -pose.slashStartDeg,
                        sweepAngle = -pose.slashSweepDeg,
                        useCenter = false,
                        topLeft = Offset(cx - sr2, cy - sr2),
                        size = Size(sr2 * 2f, sr2 * 2f),
                        style = Stroke(width = (1.8f * s).coerceAtLeast(1.1f), cap = StrokeCap.Round)
                    )
                }
            }

            // 2. Сочленённые руки (или кровавый обрубок с выступающей костью, если конечность отстрелена!)
            for (sIdx in 0..1) {
                val armIntact = if (sIdx == 0) z.hasLeftArm else z.hasRightArm
                val side = if (sIdx == 0) -1f else 1f
                val sh = Offset(
                    bx + (if (sIdx == 0) pose.lShX else pose.rShX) * r,
                    by + (if (sIdx == 0) pose.lShY else pose.rShY) * r
                )
                if (!armIntact) {
                    // Кровавый обрубок плеча + торчащий белый обломок кости
                    val stumpEnd = Offset(sh.x + r * 0.24f, sh.y + side * r * 0.16f)
                    val boneEnd = Offset(sh.x + r * 0.42f, sh.y + side * r * 0.24f)
                    drawLine(c.ink.copy(alpha = alpha), sh, stumpEnd, armW + 1.4f * s, StrokeCap.Round)
                    drawLine(sleeveCol.copy(alpha = alpha), sh, stumpEnd, armW * 0.92f, StrokeCap.Round)
                    drawCircle(Color(0xFF8F111A).copy(alpha = 0.95f * alpha), armW * 0.60f, stumpEnd)
                    drawLine(Color(0xFFEAE2D2).copy(alpha = alpha), stumpEnd, boneEnd, (armW * 0.36f).coerceAtLeast(1.3f), StrokeCap.Round)
                    continue
                }
                val elbow = Offset(
                    cx + (if (sIdx == 0) pose.lElX else pose.rElX) * r,
                    cy + (if (sIdx == 0) pose.lElY else pose.rElY) * r
                )
                val hand = Offset(
                    cx + (if (sIdx == 0) pose.lHaX else pose.rHaX) * r,
                    cy + (if (sIdx == 0) pose.lHaY else pose.rHaY) * r
                )
                drawLine(c.ink.copy(alpha = alpha), sh, elbow, armW + 1.8f * s, StrokeCap.Round)
                drawLine(sleeveCol.copy(alpha = alpha), sh, elbow, armW, StrokeCap.Round)
                drawLine(c.ink.copy(alpha = alpha), elbow, hand, armW * 0.86f + 1.6f * s, StrokeCap.Round)
                drawLine(c.skin.copy(alpha = alpha), elbow, hand, armW * 0.82f, StrokeCap.Round)

                val fdx = hand.x - elbow.x
                val fdy = hand.y - elbow.y
                val flen = hypot(fdx, fdy).coerceAtLeast(1f)
                val ux = fdx / flen
                val uy = fdy / flen
                if (z.kind == ZombieKind.STALKER) {
                    // Холодные стальные/костяные лезвия Сталкера (сталь + заточенная кромка, не неон!)
                    val bladeLen = r * 0.78f
                    val basePt = Offset(elbow.x + ux * flen * 0.45f, elbow.y + uy * flen * 0.45f)
                    val tipPt = Offset(hand.x + ux * bladeLen, hand.y + uy * bladeLen)
                    drawLine(c.ink.copy(alpha = alpha), basePt, tipPt, (3.4f * s).coerceAtLeast(1.8f), StrokeCap.Butt)
                    drawLine(Color(0xFF94A3B8).copy(alpha = alpha), basePt, tipPt, (2.0f * s).coerceAtLeast(1.2f), StrokeCap.Butt)
                    drawLine(Color(0xFFE2E8F0).copy(alpha = 0.85f * alpha), hand, tipPt, (0.9f * s).coerceAtLeast(0.7f), StrokeCap.Round)
                } else {
                    // Парные острые окровавленные/костяные когти
                    val clawLen = if (z.kind == ZombieKind.RUNNER) r * 0.34f else r * 0.26f
                    val perpX = -uy * r * 0.08f
                    val perpY = ux * r * 0.08f
                    drawLine(
                        c.claw.copy(alpha = alpha),
                        Offset(hand.x + perpX, hand.y + perpY),
                        Offset(hand.x + ux * clawLen + perpX * 1.15f, hand.y + uy * clawLen + perpY * 1.15f),
                        (1.6f * s).coerceAtLeast(0.95f),
                        StrokeCap.Round
                    )
                    drawLine(
                        c.claw.copy(alpha = alpha),
                        Offset(hand.x - perpX, hand.y - perpY),
                        Offset(hand.x + ux * clawLen * 0.88f - perpX * 1.15f, hand.y + uy * clawLen * 0.88f - perpY * 1.15f),
                        (1.5f * s).coerceAtLeast(0.9f),
                        StrokeCap.Round
                    )
                }
            }

            // 3. Поворачивающийся анатомичный корпус + прогрессивные боевые раны по мере падения HP
            val dmgRatio = z.damageRatio
            withTransform({
                rotate(degrees = pose.torsoTwistDeg, pivot = Offset(bx, by))
            }) {
                drawGrittyZombieTorso(z.kind, bx, by, r, s, elapsedSec, pose.sacScale, alpha, c, fxState.scratchPath)
                if (dmgRatio > 0.28f) {
                    // Раны от пуль и свежая кровь на корпусе
                    val woundCol = if (z.kind == ZombieKind.BLOATER || z.kind == ZombieKind.SPITTER) Color(0xFF5D1318) else Color(0xFF8C101A)
                    drawCircle(woundCol.copy(alpha = 0.86f * alpha), r * 0.25f, Offset(bx - r * 0.16f, by - r * 0.22f))
                    drawLine(Color(0xFF2B0509).copy(alpha = 0.90f * alpha), Offset(bx - r * 0.26f, by - r * 0.30f), Offset(bx + r * 0.06f, by - r * 0.10f), (1.8f * s).coerceAtLeast(1f), StrokeCap.Round)
                }
                if (dmgRatio > 0.62f) {
                    // Тяжёлая рваная рана с просвечивающими рёбрами/плотью
                    drawCircle(Color(0xFF5A0910).copy(alpha = 0.92f * alpha), r * 0.34f, Offset(bx - r * 0.06f, by + r * 0.24f))
                    drawCircle(Color(0xFFBB1824).copy(alpha = 0.88f * alpha), r * 0.18f, Offset(bx - r * 0.04f, by + r * 0.24f))
                    drawLine(Color(0xFFE6DEC8).copy(alpha = 0.85f * alpha), Offset(bx - r * 0.16f, by + r * 0.18f), Offset(bx + r * 0.10f, by + r * 0.28f), (1.3f * s).coerceAtLeast(0.8f), StrokeCap.Round)
                }
            }

            // 4. Боевой потёртый стальной щит Бронезомби (со сколами и трещинами при повреждении) или тёмная сфера некроманта
            if (z.kind == ZombieKind.RIOT_SHIELD) {
                val sxPos = bx + (0.62f + pose.shieldOffX) * r
                drawGrittyRiotShield(sxPos, by, r, s, heightMul = 1.0f, alpha = alpha, path = fxState.scratchPath)
                if ((z.limbFlags and ZombieShooterEngine.LIMB_ARMOR_DAMAGED) != 0 || dmgRatio > 0.38f) {
                    // Глубокие пробоины и трещина на стальном щите
                    drawLine(Color(0xFF0A0D12).copy(alpha = alpha), Offset(sxPos - r * 0.08f, by - r * 0.44f), Offset(sxPos + r * 0.12f, by + r * 0.08f), (2.0f * s).coerceAtLeast(1.1f))
                    drawLine(Color(0xFFE2E8F0).copy(alpha = 0.72f * alpha), Offset(sxPos - r * 0.04f, by - r * 0.42f), Offset(sxPos + r * 0.14f, by + r * 0.06f), (0.9f * s).coerceAtLeast(0.7f))
                    drawCircle(Color(0xFF101318).copy(alpha = alpha), r * 0.13f, Offset(sxPos + r * 0.06f, by + r * 0.34f))
                }
            } else if (z.kind == ZombieKind.NECRO_SPAWNER) {
                val orbX = cx + ((pose.lHaX + pose.rHaX) * 0.5f + 0.14f) * r
                val orbR = r * 0.36f * pose.sacScale
                drawCircle(Color(0xFF4C1D95).copy(alpha = 0.55f), orbR * 1.15f, Offset(orbX, by))
                drawCircle(Color(0xFFA855F7).copy(alpha = 0.82f), orbR * 0.58f, Offset(orbX, by))
                drawCircle(Color(0xFFF3E8FF).copy(alpha = 0.85f), orbR * 0.22f, Offset(orbX, by))
            }

            // 5. Реалистичная черепная/шлемная голова (если обе руки отстрелены — выпад головой при ударе!)
            val headbuttExtra = if (z.lostArmCount >= 2 && z.attackPhase == ZombieAttackPhase.STRIKE) 0.26f * sin(z.attackProgress * PI.toFloat()) else 0f
            val hx = cx + (pose.bodyOffX * 0.5f + pose.headOffX + headbuttExtra) * r
            val hy = cy + (pose.bodyOffY * 0.5f + pose.headOffY) * r
            drawGrittyZombieHead(z.kind, hx, hy, r, s, pose.sacScale, jawOpen = 0f, alpha = alpha, c = c, path = fxState.scratchPath)
            if (dmgRatio > 0.52f) {
                // Кровавый скол/рассечение на черепе при тяжёлых ранениях
                drawCircle(Color(0xFF991B1B).copy(alpha = 0.84f * alpha), r * 0.18f, Offset(hx - r * 0.08f, hy - r * 0.14f))
            }
        }
    }

    if (z.cryoTimer > 0f) {
        drawCircle(Color(0xFF38BDF8).copy(alpha = 0.45f), r * 1.14f, Offset(cx, cy), style = Stroke((1.8f * s).coerceAtLeast(1f)))
    }
    if (z.burnTimer > 0f) {
        drawCircle(Color(0xFFEA580C).copy(alpha = 0.52f), r * 1.20f, Offset(cx, cy), style = Stroke((1.8f * s).coerceAtLeast(1f)))
    }

    // Строгая тактическая полоска HP (тёмно-красная вместо конфетного неона)
    if (z.hp < z.maxHp || z.isBoss || z.isElite || z.kind == ZombieKind.RIOT_SHIELD) {
        val barW = r * 2.15f
        val barH = (3.4f * s).coerceAtLeast(2.2f)
        val left = cx - barW * 0.5f
        val top = cy - r - barH - 6f * s
        val frac = if (z.isBoss) ZombieShooterEngine.bossBarFractionFor(z) else (z.hp / z.maxHp.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val hpFill = when {
            z.isBoss -> Color(0xFFDC2626)
            z.kind == ZombieKind.RIOT_SHIELD -> Color(0xFF94A3B8)
            else -> Color(0xFFB91C1C)
        }
        drawRoundRect(Color.Black.copy(alpha = 0.82f), Offset(left, top), Size(barW, barH), CornerRadius(barH * 0.4f, barH * 0.4f))
        drawRoundRect(
            color = hpFill,
            topLeft = Offset(left, top),
            size = Size(barW * frac, barH),
            cornerRadius = CornerRadius(barH * 0.4f, barH * 0.4f)
        )
    }
}

private fun DrawScope.drawBossBody(
    z: ZombieShooterEngine.ZombieEntity,
    cx: Float,
    cy: Float,
    r: Float,
    s: Float,
    elapsedSec: Float,
    c: GrittyZombieColors,
    fxState: RendererFxState
) {
    val u = z.attackProgress
    val atkSide = if (z.attackSide == 0) -1f else 1f
    val windFactor = when (z.attackPhase) {
        ZombieAttackPhase.WINDUP -> easeOutCubic(u)
        ZombieAttackPhase.STRIKE -> 1f
        ZombieAttackPhase.RECOVERY -> 1f - easeInOutCubic(u)
        ZombieAttackPhase.IDLE -> 0f
    }
    val strikeFactor = when (z.attackPhase) {
        ZombieAttackPhase.STRIKE -> strikeWhipCurve(u)
        ZombieAttackPhase.RECOVERY -> 0.94f * (1f - easeInOutCubic(u))
        else -> 0f
    }
    val inStrike = z.attackPhase == ZombieAttackPhase.STRIKE
    val inkW = (1.8f * s).coerceAtLeast(1.2f)
    val path = fxState.scratchPath

    // Сдержанная тёмная аура босса
    val auraPulse = 1.32f + 0.08f * sin(elapsedSec * 5f)
    drawCircle(
        color = c.blood.copy(alpha = if (z.bossPhase2) 0.24f else 0.14f),
        radius = r * auraPulse,
        center = Offset(cx, cy)
    )

    when (z.bossType) {
        ZombieBossType.SCAVENGER_BRUTE -> {
            // Ранний слабый мини-босс 1-й волны: массивный сутулый громила в кустарной броне с чётким замахом
            val bodyShift = (-0.26f * windFactor + 0.50f * strikeFactor) * r
            val bx = cx + bodyShift

            if (inStrike) {
                val sr = r * 1.62f
                drawArc(
                    color = c.accent.copy(alpha = 0.55f * sin(u * PI.toFloat()).coerceAtLeast(0f)),
                    startAngle = -68f,
                    sweepAngle = 136f * strikeFactor,
                    useCenter = false,
                    topLeft = Offset(cx - sr, cy - sr),
                    size = Size(sr * 2f, sr * 2f),
                    style = Stroke((4.4f * s).coerceAtLeast(2.2f), cap = StrokeCap.Round)
                )
            }

            // Тяжёлые кулаки-кувалды (поднимаются и широко отводятся на замахе!)
            for (sIdx in 0..1) {
                val side = if (sIdx == 0) -1f else 1f
                val armX = bx + lerpF(lerpF(1.05f, 0.36f, windFactor), 1.54f, strikeFactor) * r
                val armY = cy + side * lerpF(lerpF(0.68f, 1.24f, windFactor), 0.22f, strikeFactor) * r
                drawLine(c.ink, Offset(bx + r * 0.06f, cy + side * r * 0.72f), Offset(armX, armY), (r * 0.42f).coerceAtLeast(5f), StrokeCap.Round)
                drawLine(c.skin, Offset(bx + r * 0.06f, cy + side * r * 0.72f), Offset(armX, armY), (r * 0.30f).coerceAtLeast(3.8f), StrokeCap.Round)
                // Самодельные стальные кастеты
                drawCircle(Color(0xFF27272A), r * 0.26f, Offset(armX, armY))
                drawCircle(c.accent, r * 0.13f, Offset(armX + r * 0.08f, armY))
            }

            // Широкий угловатый корпус с клёпаным наплечником из дорожного знака
            drawZombiePoly(path, c.cloth, c.ink, inkW) {
                moveTo(bx - r * 0.90f, cy - r * 0.72f)
                lineTo(bx - r * 0.28f, cy - r * 1.04f)
                lineTo(bx + r * 0.48f, cy - r * 0.88f)
                lineTo(bx + r * 0.82f, cy - r * 0.40f)
                lineTo(bx + r * 0.82f, cy + r * 0.40f)
                lineTo(bx + r * 0.48f, cy + r * 0.88f)
                lineTo(bx - r * 0.28f, cy + r * 1.04f)
                lineTo(bx - r * 0.90f, cy + r * 0.72f)
            }
            // Жёлто-чёрный кустарный щиток на плече
            drawZombiePoly(path, Color(0xFFD97706), c.ink, inkW * 0.8f) {
                moveTo(bx - r * 0.34f, cy - r * 0.96f)
                lineTo(bx + r * 0.44f, cy - r * 0.82f)
                lineTo(bx + r * 0.36f, cy - r * 0.40f)
                lineTo(bx - r * 0.42f, cy - r * 0.54f)
            }
            drawLine(c.ink, Offset(bx - r * 0.16f, cy - r * 0.86f), Offset(bx + r * 0.10f, cy - r * 0.48f), (2.4f * s).coerceAtLeast(1.3f))
            // Бугристая голова и янтарные глаза
            drawCircle(c.skin, r * 0.44f, Offset(bx + r * 0.28f, cy))
            drawCircle(c.ink, r * 0.44f, Offset(bx + r * 0.28f, cy), style = Stroke(inkW * 0.85f))
            for (sign in listOf(-1f, 1f)) {
                drawCircle(c.accent, (r * 0.08f).coerceAtLeast(1.6f), Offset(bx + r * 0.54f, cy + sign * r * 0.18f))
            }
        }
        ZombieBossType.REGURGITATOR -> {
            val vomitPrep = if (z.bossTelegraphTimer > 0f) {
                (1f - z.bossTelegraphTimer / z.bossTelegraphMax.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
            } else 0f
            val bodyShift = (-0.18f * windFactor + 0.44f * strikeFactor - 0.12f * vomitPrep) * r
            val bx = cx + bodyShift

            if (inStrike) {
                val sr = r * 1.54f
                drawArc(
                    color = c.accent.copy(alpha = 0.48f * sin(u * PI.toFloat()).coerceAtLeast(0f)),
                    startAngle = -58f,
                    sweepAngle = 116f * strikeFactor,
                    useCenter = false,
                    topLeft = Offset(cx - sr, cy - sr),
                    size = Size(sr * 2f, sr * 2f),
                    style = Stroke((4.0f * s).coerceAtLeast(2.0f), cap = StrokeCap.Round)
                )
            }

            // Узловатые массивные лапы с костяными когтями
            for (sIdx in 0..1) {
                val side = if (sIdx == 0) -1f else 1f
                val clawX = bx + lerpF(lerpF(1.30f, 0.72f, windFactor), 1.50f, strikeFactor) * r
                val clawY = cy + side * lerpF(lerpF(0.48f, 1.18f, windFactor), 0.24f, strikeFactor) * r
                drawLine(c.ink, Offset(bx + r * 0.08f, cy + side * r * 0.78f), Offset(clawX, clawY), (r * 0.38f).coerceAtLeast(5f), StrokeCap.Round)
                drawLine(c.skin, Offset(bx + r * 0.08f, cy + side * r * 0.78f), Offset(clawX, clawY), (r * 0.28f).coerceAtLeast(3.8f), StrokeCap.Round)
                drawLine(c.claw, Offset(clawX, clawY), Offset(clawX + r * 0.28f, clawY - side * r * 0.12f), (3.0f * s).coerceAtLeast(1.8f), StrokeCap.Round)
                drawLine(c.claw, Offset(clawX, clawY + side * r * 0.08f), Offset(clawX + r * 0.24f, clawY + side * r * 0.04f), (2.4f * s).coerceAtLeast(1.4f), StrokeCap.Round)
            }

            // Неровная раздутая мутировавшая туша Пожирателя (НЕ скруглённый прямоугольник!)
            drawZombiePoly(path, c.skinShade, c.ink, inkW) {
                moveTo(bx - r * 0.94f, cy - r * 0.74f)
                lineTo(bx - r * 0.34f, cy - r * 1.10f)
                lineTo(bx + r * 0.46f, cy - r * 0.96f)
                lineTo(bx + r * 0.88f, cy - r * 0.44f)
                lineTo(bx + r * 0.88f, cy + r * 0.44f)
                lineTo(bx + r * 0.46f, cy + r * 0.96f)
                lineTo(bx - r * 0.34f, cy + r * 1.10f)
                lineTo(bx - r * 0.94f, cy + r * 0.74f)
                lineTo(bx - r * 1.06f, cy)
            }
            drawZombiePoly(path, c.skin) {
                moveTo(bx - r * 0.80f, cy - r * 0.62f)
                lineTo(bx - r * 0.26f, cy - r * 0.92f)
                lineTo(bx + r * 0.42f, cy - r * 0.78f)
                lineTo(bx + r * 0.68f, cy - r * 0.34f)
                lineTo(bx + r * 0.68f, cy + r * 0.34f)
                lineTo(bx + r * 0.42f, cy + r * 0.78f)
                lineTo(bx - r * 0.26f, cy + r * 0.92f)
                lineTo(bx - r * 0.80f, cy + r * 0.62f)
            }
            // Рваные тёмные ремни сдерживания и багрово-гнойные нарывы
            drawLine(c.clothShade, Offset(bx - r * 0.78f, cy - r * 0.40f), Offset(bx + r * 0.56f, cy + r * 0.40f), (4.2f * s).coerceAtLeast(2.2f))
            drawLine(c.clothShade, Offset(bx - r * 0.78f, cy + r * 0.40f), Offset(bx + r * 0.56f, cy - r * 0.40f), (4.2f * s).coerceAtLeast(2.2f))
            val pulse = (0.90f + 0.14f * sin(elapsedSec * 6f)) * (1f + 0.16f * vomitPrep + 0.10f * windFactor)
            for (pos in arrayOf(
                Triple(-0.38f, -0.54f, 0.35f),
                Triple(-0.22f, 0.58f, 0.28f),
                Triple(-0.62f, 0.14f, 0.23f),
                Triple(0.06f, -0.60f, 0.18f)
            )) {
                val pPos = Offset(bx + pos.first * r, cy + pos.second * r)
                drawCircle(c.blood.copy(alpha = 0.88f), r * pos.third * 1.28f * pulse, pPos)
                drawCircle(c.accent.copy(alpha = 0.80f), r * pos.third * 0.90f * pulse, pPos)
                drawCircle(Color(0xFFD5E08E).copy(alpha = 0.68f), r * pos.third * 0.38f * pulse, Offset(pPos.x - r * 0.04f, pPos.y - r * 0.03f))
            }

            // Раскрывающиеся костяные жвалы и кроваво-кислотная глотка
            val jawSpread = (0.18f + 0.36f * windFactor * (1f - strikeFactor * 0.75f) + 0.20f * vomitPrep) * r
            val jawTipX = bx + (0.80f + 0.36f * strikeFactor) * r
            drawCircle(Color(0xFF2B080D), r * (0.28f + 0.14f * windFactor + 0.14f * vomitPrep), Offset(bx + r * 0.66f, cy))
            drawCircle(c.accent.copy(alpha = 0.80f), r * (0.14f + 0.10f * vomitPrep), Offset(bx + r * 0.72f, cy))
            for (jIdx in 0..1) {
                val jSide = if (jIdx == 0) -1f else 1f
                drawLine(c.ink, Offset(bx + r * 0.44f, cy + jSide * r * 0.20f), Offset(jawTipX, cy + jSide * jawSpread), (r * 0.24f).coerceAtLeast(3.5f), StrokeCap.Round)
                drawLine(c.claw, Offset(bx + r * 0.56f, cy + jSide * jawSpread * 0.52f), Offset(jawTipX + r * 0.14f, cy + jSide * jawSpread * 0.86f), (2.8f * s).coerceAtLeast(1.6f), StrokeCap.Round)
            }
            // Массивный бугристый череп и утопленные хищные глаза-точки
            drawZombiePoly(path, c.skin, c.ink, inkW * 0.85f) {
                moveTo(bx - r * 0.10f, cy - r * 0.46f)
                lineTo(bx + r * 0.54f, cy - r * 0.42f)
                lineTo(bx + r * 0.74f, cy - r * 0.16f)
                lineTo(bx + r * 0.74f, cy + r * 0.16f)
                lineTo(bx + r * 0.54f, cy + r * 0.42f)
                lineTo(bx - r * 0.10f, cy + r * 0.46f)
            }
            for (sign in listOf(-1f, 1f)) {
                val ep = Offset(bx + r * 0.54f, cy + sign * r * 0.22f)
                drawCircle(c.ink, (r * 0.11f).coerceAtLeast(2.0f), ep)
                drawCircle(Color(0xFFD9E67A), (r * 0.055f).coerceAtLeast(1.2f), ep)
            }
        }

        ZombieBossType.DEVASTATOR -> {
            // Тяжёлый осадный джаггернаут в клёпаной тёмной стали с таранным плечом и узкой красной щелью
            val chargeLean = if (z.bossChargeTimer > 0f) 0.22f else if (z.bossTelegraphTimer > 0f) -0.18f else 0f
            val bodyShift = (-0.18f * windFactor + 0.44f * strikeFactor + chargeLean) * r
            val twistDeg = lerpF(atkSide * 28f * windFactor, -atkSide * 24f, strikeFactor)
            val bx = cx + bodyShift

            if (inStrike) {
                val sr = r * 1.50f
                drawArc(
                    color = Color(0xFFD97706).copy(alpha = 0.52f * sin(u * PI.toFloat()).coerceAtLeast(0f)),
                    startAngle = if (atkSide < 0f) -68f else 68f,
                    sweepAngle = if (atkSide < 0f) 110f * strikeFactor else -110f * strikeFactor,
                    useCenter = false,
                    topLeft = Offset(cx - sr, cy - sr),
                    size = Size(sr * 2f, sr * 2f),
                    style = Stroke((4.4f * s).coerceAtLeast(2.2f), cap = StrokeCap.Round)
                )
            }

            withTransform({
                rotate(degrees = twistDeg, pivot = Offset(bx, cy))
            }) {
                // Гидравлические руки-молоты
                for (sIdx in 0..1) {
                    val side = if (sIdx == 0) -1f else 1f
                    drawZombiePoly(path, Color(0xFF1F242C), c.ink, inkW * 0.85f) {
                        moveTo(bx - r * 0.16f, cy + side * r * 0.72f)
                        lineTo(bx + r * 1.28f, cy + side * r * 0.68f)
                        lineTo(bx + r * 1.44f, cy + side * r * 0.86f)
                        lineTo(bx + r * 1.26f, cy + side * r * 1.12f)
                        lineTo(bx - r * 0.16f, cy + side * r * 1.08f)
                    }
                    drawLine(Color(0xFF8B95A5), Offset(bx + r * 0.36f, cy + side * r * 0.90f), Offset(bx + r * 1.32f, cy + side * r * 0.90f), (2.8f * s).coerceAtLeast(1.6f))
                }
                // Восьмиугольный бронированный стальной корпус с заклёпками и ржавчиной
                drawZombiePoly(path, c.cloth, c.ink, inkW * 1.1f) {
                    moveTo(bx - r * 0.96f, cy - r * 0.86f)
                    lineTo(bx - r * 0.42f, cy - r * 1.12f)
                    lineTo(bx + r * 0.56f, cy - r * 1.04f)
                    lineTo(bx + r * 0.96f, cy - r * 0.62f)
                    lineTo(bx + r * 0.96f, cy + r * 0.62f)
                    lineTo(bx + r * 0.56f, cy + r * 1.04f)
                    lineTo(bx - r * 0.42f, cy + r * 1.12f)
                    lineTo(bx - r * 0.96f, cy + r * 0.86f)
                }
                drawZombiePoly(path, c.skin, c.ink, inkW * 0.7f) {
                    moveTo(bx - r * 0.78f, cy - r * 0.68f)
                    lineTo(bx + r * 0.48f, cy - r * 0.82f)
                    lineTo(bx + r * 0.76f, cy - r * 0.46f)
                    lineTo(bx + r * 0.76f, cy + r * 0.46f)
                    lineTo(bx + r * 0.48f, cy + r * 0.82f)
                    lineTo(bx - r * 0.78f, cy + r * 0.68f)
                }
                // Тяжёлая таранная плечевая плита с потёртой промышленной разметкой
                val ramY = cy + atkSide * r * 0.86f
                drawZombiePoly(path, Color(0xFFB45309), c.ink, inkW * 0.9f) {
                    moveTo(bx + r * 0.04f, ramY - r * 0.34f)
                    lineTo(bx + r * 0.94f, ramY - r * 0.28f)
                    lineTo(bx + r * 1.04f, ramY + r * 0.16f)
                    lineTo(bx + r * 0.12f, ramY + r * 0.34f)
                }
                drawLine(c.ink, Offset(bx + r * 0.28f, ramY - r * 0.28f), Offset(bx + r * 0.52f, ramY + r * 0.24f), (3.0f * s).coerceAtLeast(1.6f))
                drawLine(c.ink, Offset(bx + r * 0.58f, ramY - r * 0.26f), Offset(bx + r * 0.82f, ramY + r * 0.20f), (3.0f * s).coerceAtLeast(1.6f))
                // Раскалённая решётка печного реактора сзади
                drawRoundRect(Color(0xFF14171D), Offset(bx - r * 0.72f, cy - r * 0.40f), Size(r * 0.36f, r * 0.80f), CornerRadius(2.5f * s, 2.5f * s))
                drawLine(Color(0xFFEA580C), Offset(bx - r * 0.62f, cy - r * 0.26f), Offset(bx - r * 0.46f, cy - r * 0.26f), (2.6f * s).coerceAtLeast(1.4f))
                drawLine(Color(0xFFF59E0B), Offset(bx - r * 0.62f, cy), Offset(bx - r * 0.46f, cy), (2.6f * s).coerceAtLeast(1.4f))
                drawLine(Color(0xFFEA580C), Offset(bx - r * 0.62f, cy + r * 0.26f), Offset(bx - r * 0.46f, cy + r * 0.26f), (2.6f * s).coerceAtLeast(1.4f))
                // Сварной стальной шлем-забрало с узкой кроваво-красной щелью (НЕ розовый прямоугольник!)
                drawZombiePoly(path, Color(0xFF232830), c.ink, inkW) {
                    moveTo(bx - r * 0.12f, cy - r * 0.44f)
                    lineTo(bx + r * 0.52f, cy - r * 0.50f)
                    lineTo(bx + r * 0.76f, cy - r * 0.32f)
                    lineTo(bx + r * 0.76f, cy + r * 0.32f)
                    lineTo(bx + r * 0.52f, cy + r * 0.50f)
                    lineTo(bx - r * 0.12f, cy + r * 0.44f)
                }
                drawLine(c.ink, Offset(bx + r * 0.62f, cy - r * 0.30f), Offset(bx + r * 0.62f, cy + r * 0.30f), (4.2f * s).coerceAtLeast(2.2f))
                drawLine(Color(0xFFDC2626), Offset(bx + r * 0.64f, cy - r * 0.24f), Offset(bx + r * 0.64f, cy + r * 0.24f), (2.0f * s).coerceAtLeast(1.2f))
            }
            if (z.bossShieldTimer > 0f) {
                drawCircle(Color(0xFF38BDF8).copy(alpha = 0.72f), r * 1.34f, Offset(bx, cy), style = Stroke((3.2f * s).coerceAtLeast(1.8f)))
            }
        }

        ZombieBossType.WICKER_APEX -> {
            // Кошмарный костяно-хитиновый хищник-жнец с зазубренными стальными/костяными серпами и позвоночником
            val bodyShift = (-0.22f * windFactor + 0.50f * strikeFactor) * r
            val twistDeg = lerpF(atkSide * 30f * windFactor, -atkSide * 28f, strikeFactor)
            val bx = cx + bodyShift

            if (inStrike) {
                val sr = r * 1.74f
                drawArc(
                    color = Color(0xFFB91C1C).copy(alpha = 0.58f * sin(u * PI.toFloat()).coerceAtLeast(0f)),
                    startAngle = if (atkSide < 0f) -86f else 86f,
                    sweepAngle = if (atkSide < 0f) 152f * strikeFactor else -152f * strikeFactor,
                    useCenter = false,
                    topLeft = Offset(cx - sr, cy - sr),
                    size = Size(sr * 2f, sr * 2f),
                    style = Stroke((4.2f * s).coerceAtLeast(2.2f), cap = StrokeCap.Round)
                )
            }

            val bladeBody = if (z.hitFlash > 0f) Color.White else Color(0xFF8C8275)
            val bladeEdge = Color(0xFF991B1B)
            withTransform({
                rotate(degrees = twistDeg, pivot = Offset(bx, cy))
            }) {
                // Парные изогнутые костяно-кровавые серпы
                for (sIdx in 0..1) {
                    val side = if (sIdx == 0) -1f else 1f
                    val isMainBlade = side == atkSide
                    val swingDeg = if (isMainBlade) {
                        lerpF(side * 46f * windFactor, -side * 54f, strikeFactor)
                    } else {
                        -side * 12f * windFactor
                    }
                    withTransform({
                        rotate(degrees = swingDeg, pivot = Offset(bx, cy + side * r * 0.72f))
                    }) {
                        path.reset()
                        path.moveTo(bx - r * 0.08f, cy + side * r * 0.72f)
                        path.cubicTo(
                            bx + r * 0.55f, cy + side * r * 1.08f,
                            bx + r * 1.25f, cy + side * r * 0.94f,
                            bx + r * 1.80f, cy + side * r * 0.16f
                        )
                        path.lineTo(bx + r * 1.14f, cy + side * r * 0.56f)
                        path.close()
                        drawPath(path, bladeBody)
                        drawPath(path, c.ink, style = Stroke((1.8f * s).coerceAtLeast(1.1f)))
                        // Окровавленная режущая кромка
                        drawLine(bladeEdge, Offset(bx + r * 1.16f, cy + side * r * 0.56f), Offset(bx + r * 1.78f, cy + side * r * 0.18f), (2.2f * s).coerceAtLeast(1.2f))
                    }
                }
                // Острый хитиновый панцирь (НЕ скруглённый прямоугольник!)
                drawZombiePoly(path, c.cloth, c.ink, inkW) {
                    moveTo(bx - r * 0.96f, cy - r * 0.44f)
                    lineTo(bx - r * 0.24f, cy - r * 0.94f)
                    lineTo(bx + r * 0.54f, cy - r * 0.72f)
                    lineTo(bx + r * 0.76f, cy - r * 0.28f)
                    lineTo(bx + r * 0.76f, cy + r * 0.28f)
                    lineTo(bx + r * 0.54f, cy + r * 0.72f)
                    lineTo(bx - r * 0.24f, cy + r * 0.94f)
                    lineTo(bx - r * 0.96f, cy + r * 0.44f)
                    lineTo(bx - r * 1.12f, cy)
                }
                drawZombiePoly(path, c.skin) {
                    moveTo(bx - r * 0.74f, cy - r * 0.34f)
                    lineTo(bx - r * 0.16f, cy - r * 0.72f)
                    lineTo(bx + r * 0.48f, cy - r * 0.52f)
                    lineTo(bx + r * 0.48f, cy + r * 0.52f)
                    lineTo(bx - r * 0.16f, cy + r * 0.72f)
                    lineTo(bx - r * 0.74f, cy + r * 0.34f)
                }
                // Бледные костяные позвонки и рёбра вдоль спины (вместо жёлтых горошин!)
                for (k in -2..1) {
                    val vx = bx + k * r * 0.24f
                    drawLine(c.accent, Offset(vx - r * 0.04f, cy - r * 0.32f), Offset(vx + r * 0.06f, cy + r * 0.32f), (2.2f * s).coerceAtLeast(1.2f), StrokeCap.Round)
                }
                drawLine(c.accent, Offset(bx - r * 0.68f, cy), Offset(bx + r * 0.32f, cy), (2.8f * s).coerceAtLeast(1.5f), StrokeCap.Round)
                // Рогатый хищный череп с узкими багровыми щелями глаз
                drawZombiePoly(path, c.accent, c.ink, inkW * 0.85f) {
                    moveTo(bx + r * 0.10f, cy - r * 0.38f)
                    lineTo(bx + r * 0.74f, cy - r * 0.30f)
                    lineTo(bx + r * 0.98f, cy)
                    lineTo(bx + r * 0.74f, cy + r * 0.30f)
                    lineTo(bx + r * 0.10f, cy + r * 0.38f)
                }
                for (sign in listOf(-1f, 1f)) {
                    drawLine(c.ink, Offset(bx + r * 0.48f, cy + sign * r * 0.14f), Offset(bx + r * 0.76f, cy + sign * r * 0.22f), (2.6f * s).coerceAtLeast(1.5f))
                    drawLine(Color(0xFFDC2626), Offset(bx + r * 0.52f, cy + sign * r * 0.15f), Offset(bx + r * 0.74f, cy + sign * r * 0.21f), (1.4f * s).coerceAtLeast(0.9f))
                }
            }
        }
        null -> Unit
    }

    // Прогрессивные боевые повреждения на теле/броне боссов
    val bossDmg = z.damageRatio
    if (bossDmg > 0.30f) {
        drawLine(Color(0xFF14070A), Offset(cx - r * 0.42f, cy - r * 0.34f), Offset(cx + r * 0.18f, cy + r * 0.12f), (3.0f * s).coerceAtLeast(1.6f), StrokeCap.Round)
        drawCircle(c.blood.copy(alpha = 0.82f), r * 0.22f, Offset(cx - r * 0.18f, cy - r * 0.16f))
    }
    if (bossDmg > 0.62f || (z.limbFlags and ZombieShooterEngine.LIMB_ARMOR_DAMAGED) != 0) {
        drawLine(Color(0xFF1A0609), Offset(cx + r * 0.22f, cy - r * 0.48f), Offset(cx - r * 0.24f, cy + r * 0.42f), (3.2f * s).coerceAtLeast(1.8f), StrokeCap.Round)
        drawCircle(Color(0xFF991B1B).copy(alpha = 0.86f), r * 0.26f, Offset(cx + r * 0.08f, cy + r * 0.28f))
        drawLine(Color(0xFFE2E8F0).copy(alpha = 0.62f), Offset(cx + r * 0.24f, cy - r * 0.46f), Offset(cx - r * 0.20f, cy + r * 0.40f), (1.1f * s).coerceAtLeast(0.8f))
    }
}

// ==================== Трассеры пуль, снаряды и цифры урона ====================

private fun DrawScope.drawBulletsAndProjectiles(
    engine: ZombieShooterEngine,
    wx: (Float) -> Float,
    wy: (Float) -> Float,
    inView: (Float, Float, Float) -> Boolean,
    s: Float,
    fxState: RendererFxState
) {
    val p = fxState.scratchPath
    for (sp in engine.enemyProjectiles) {
        if (!inView(sp.x, sp.y, 24f)) continue
        val cx = wx(sp.x)
        val cy = wy(sp.y)
        val r = (sp.radius * s).coerceAtLeast(2.8f)
        val ang = kotlin.math.atan2(sp.vy, sp.vx)
        val dirX = cos(ang)
        val dirY = sin(ang)
        val perpX = -dirY
        val perpY = dirX
        p.reset()
        if (sp.leavesAcidPool) {
            p.moveTo(cx + dirX * r * 1.45f, cy + dirY * r * 1.45f)
            p.lineTo(cx - dirX * r * 0.45f + perpX * r * 0.92f, cy - dirY * r * 0.45f + perpY * r * 0.92f)
            p.lineTo(cx - dirX * r * 1.35f, cy - dirY * r * 1.35f)
            p.lineTo(cx - dirX * r * 0.45f - perpX * r * 0.92f, cy - dirY * r * 0.45f - perpY * r * 0.92f)
            p.close()
            drawPath(p, Color.Black.copy(alpha = 0.80f), style = Stroke((2.4f * s).coerceAtLeast(1.5f), join = StrokeJoin.Round))
            drawPath(p, sp.color)
            drawCircle(Color(0xFFECFCCB), r * 0.36f, Offset(cx + dirX * r * 0.25f, cy + dirY * r * 0.25f))
        } else {
            p.moveTo(cx + dirX * r * 1.65f, cy + dirY * r * 1.65f)
            p.lineTo(cx - dirX * r * 0.85f + perpX * r * 1.15f, cy - dirY * r * 0.85f + perpY * r * 1.15f)
            p.lineTo(cx - dirX * r * 0.25f, cy - dirY * r * 0.25f)
            p.lineTo(cx - dirX * r * 0.85f - perpX * r * 1.15f, cy - dirY * r * 0.85f - perpY * r * 1.15f)
            p.close()
            drawPath(p, Color.Black.copy(alpha = 0.85f), style = Stroke((2.6f * s).coerceAtLeast(1.6f), join = StrokeJoin.Miter))
            drawPath(p, sp.color)
            drawCircle(Color.White, r * 0.35f, Offset(cx + dirX * r * 0.35f, cy + dirY * r * 0.35f))
        }
    }

    for (b in engine.bullets) {
        if (!inView(b.x, b.y, 44f) && !inView(b.prevX, b.prevY, 44f)) continue
        val p1 = Offset(wx(b.prevX), wy(b.prevY))
        val p2 = Offset(wx(b.x), wy(b.y))
        val thick = (b.radius * s * 1.18f).coerceAtLeast(2f)
        if (b.isArmorPiercing) {
            // Длинный пробивающий золотисто-голубой трассер бронебойной пули Штурмовика
            val dx = p2.x - p1.x
            val dy = p2.y - p1.y
            val tail = Offset(p2.x - dx * 2.4f, p2.y - dy * 2.4f)
            drawLine(Color(0xFF38BDF8).copy(alpha = 0.46f), tail, p2, thick * 3.1f, StrokeCap.Round)
            drawLine(ZombieShooterEngine.AP_TRACER_COLOR.copy(alpha = 0.96f), tail, p2, thick * 1.55f, StrokeCap.Round)
            drawLine(Color.White.copy(alpha = 0.95f), p1, p2, (thick * 0.72f).coerceAtLeast(1.5f), StrokeCap.Round)
            drawCircle(Color.White, (b.radius * s * 0.90f).coerceAtLeast(2.2f), p2)
        } else {
            // Быстрые двухслойные трассеры без per-bullet Brush.linearGradient шейдеров
            drawLine(b.color.copy(alpha = 0.36f), p1, p2, thick * 2.4f, StrokeCap.Round)
            drawLine(b.color.copy(alpha = 0.92f), p1, p2, thick, StrokeCap.Round)
            drawCircle(Color.White, (b.radius * s * 0.62f).coerceAtLeast(1.5f), p2)
        }
    }
}

private fun DrawScope.drawFloatingPopups(
    popups: List<ZombieShooterEngine.FloatingPopup>,
    wx: (Float) -> Float,
    wy: (Float) -> Float,
    inView: (Float, Float, Float) -> Boolean,
    s: Float,
    textMeasurer: TextMeasurer
) {
    // Квантируем размер шрифта и измеряем с Color.Unspecified 1 раз на текст (100% кэш TextMeasurer!)
    val normalSp = ((10.5f * s).coerceIn(8.5f, 18f) * 2f).toInt() / 2f
    val critSp = ((13.5f * s).coerceIn(8.5f, 18f) * 2f).toInt() / 2f
    val normalStyle = TextStyle(fontSize = normalSp.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
    val critStyle = TextStyle(fontSize = critSp.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)

    var drawnNonCrit = 0
    for (i in popups.indices.reversed()) {
        val pop = popups[i]
        if (!inView(pop.x, pop.y, 40f)) continue
        if (!pop.isCrit && pop.text.firstOrNull()?.isDigit() == true) {
            if (drawnNonCrit >= 10) continue
            drawnNonCrit++
        }
        val a = (pop.life / pop.maxLife.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
        val px = wx(pop.x)
        val py = wy(pop.y)
        val layout = textMeasurer.measure(
            text = pop.text,
            style = if (pop.isCrit) critStyle else normalStyle,
            maxLines = 1
        )
        val ox = px - layout.size.width * 0.5f
        val oy = py - layout.size.height * 0.5f
        drawText(layout, color = Color.Black.copy(alpha = a * 0.88f), topLeft = Offset(ox + 1.2f * s, oy + 1.2f * s))
        drawText(layout, color = pop.color.copy(alpha = a), topLeft = Offset(ox, oy))
    }
}

// ==================== Отрисовка сцены гибели (падение, перетягивание руки, поедание) ====================

private fun DrawScope.drawDeathFinaleScene(
    finale: ZombieDeathFinalePlayer,
    wx: (Float) -> Float,
    wy: (Float) -> Float,
    s: Float,
    palette: ZombieArenaPalette,
    fxState: RendererFxState
) {
    val radToDeg = 180f / PI.toFloat()

    // Слой A: Тёмные пятна на полу под павшим телом и в точке отрыва
    for (i in finale.stains.indices) {
        val st = finale.stains[i]
        if (!st.active || st.alpha <= 0.01f) continue
        val sx = wx(st.x)
        val sy = wy(st.y)
        val sr = (st.radius * s).coerceAtLeast(4f)
        drawCircle(st.color.copy(alpha = st.alpha * 0.52f), sr * 1.35f, Offset(sx, sy))
        drawCircle(st.color.copy(alpha = st.alpha), sr, Offset(sx + sr * 0.14f, sy - sr * 0.08f))
    }

    // Слой B: Павший оперативник (единожды!) + скользящее оружие
    val hp = finale.heroPose
    val heroSnap = finale.snapshot.hero
    drawFallenOperativeRig(
        cx = wx(hp.x),
        cy = wy(hp.y),
        r = (ZombieShooterEngine.PLAYER_RADIUS * s).coerceAtLeast(6f),
        angleDeg = hp.angle * radToDeg,
        cls = heroSnap.cls,
        weapon = heroSnap.weapon,
        weaponTier = heroSnap.weaponTier,
        isLocal = heroSnap.isLocal,
        collapseFrac = hp.collapseFrac,
        legBuckle = hp.legBuckle,
        armDetached = hp.armDetached,
        fragments = finale.fragments,
        targetArmSide = hp.missingArmSide,
        intactArmShScreen = Offset(wx(hp.intactArmShoulderX), wy(hp.intactArmShoulderY)),
        intactArmHandScreen = Offset(wx(hp.intactArmHandX), wy(hp.intactArmHandY)),
        weaponDropped = hp.weaponDropped,
        weaponScreenPos = Offset(wx(hp.weaponX), wy(hp.weaponY)),
        weaponAngleDeg = hp.weaponAngle * radToDeg
    )

    // Слой C: Дальние IK-руки и корпуса всех участников (поедатели тушки, утаскиватели конечностей, основные A и B)
    for (i in finale.torsoFeeders.indices) {
        drawFinaleZombieActorBody(finale.torsoFeeders[i], wx, wy, s, finale.elapsedSec, palette, fxState, drawFarArms = true)
    }
    for (i in finale.limbTakers.indices) {
        val lt = finale.limbTakers[i] ?: continue
        drawFinaleZombieActorBody(lt, wx, wy, s, finale.elapsedSec, palette, fxState, drawFarArms = true)
    }
    val actorA = finale.primaryA
    val actorB = finale.primaryB
    if (actorA != null) {
        drawFinaleZombieActorBody(actorA, wx, wy, s, finale.elapsedSec, palette, fxState, drawFarArms = true)
    }
    if (actorB != null) {
        drawFinaleZombieActorBody(actorB, wx, wy, s, finale.elapsedSec, palette, fxState, drawFarArms = true)
    }

    // Слой D: ВСЕ оторванные конечности в мировых координатах (между корпусами зомби и их сжимающими лапами!)
    for (i in finale.fragments.indices) {
        val frag = finale.fragments[i]
        if (!frag.active) continue
        when (frag.kind) {
            FinaleLimbKind.OTHER_ARM -> drawSeveredOperativeArm(
                cx = wx(frag.x),
                cy = wy(frag.y),
                angleDeg = frag.angle * radToDeg,
                halfLenPx = (frag.halfLen * s).coerceAtLeast(7.5f),
                s = s,
                cls = heroSnap.cls,
                tensionFrac = frag.tensionFrac
            )
            FinaleLimbKind.LEFT_LEG, FinaleLimbKind.RIGHT_LEG -> drawSeveredOperativeLeg(
                cx = wx(frag.x),
                cy = wy(frag.y),
                angleDeg = frag.angle * radToDeg,
                halfLenPx = (frag.halfLen * s).coerceAtLeast(7.0f),
                s = s,
                cls = heroSnap.cls,
                tensionFrac = frag.tensionFrac
            )
        }
    }
    val arm = finale.severedArm
    if (arm.active) {
        drawSeveredOperativeArm(
            cx = wx(arm.x),
            cy = wy(arm.y),
            angleDeg = arm.angle * radToDeg,
            halfLenPx = (arm.halfLen * s).coerceAtLeast(8f),
            s = s,
            cls = heroSnap.cls,
            tensionFrac = arm.tensionFrac
        )
    }

    // Слой E: Ближние предплечья и сжимающие когти ВСЕХ участников ПОВЕРХ конечностей и тушки!
    for (i in finale.torsoFeeders.indices) {
        drawFinaleZombieIkHandsOverlay(finale.torsoFeeders[i], wx, wy, s, palette, nearOnly = true)
    }
    for (i in finale.limbTakers.indices) {
        val lt = finale.limbTakers[i] ?: continue
        drawFinaleZombieIkHandsOverlay(lt, wx, wy, s, palette, nearOnly = true)
    }
    if (actorA != null) {
        drawFinaleZombieIkHandsOverlay(actorA, wx, wy, s, palette, nearOnly = true)
    }
    if (actorB != null) {
        drawFinaleZombieIkHandsOverlay(actorB, wx, wy, s, palette, nearOnly = true)
    }

    // Слой F: Сочные брызги крови при каждом из 4 отрывов, срыве хвата и укусах (до 112 структур без аллокаций)
    for (i in finale.droplets.indices) {
        val d = finale.droplets[i]
        if (!d.active || d.life <= 0f) continue
        val a = (d.life / d.maxLife.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
        val pr = (d.radius * s * (0.45f + 0.55f * a)).coerceAtLeast(1.4f)
        val dxPx = wx(d.x)
        val dyPx = wy(d.y)
        val spd = hypot(d.vx, d.vy)
        if (spd > 35f) {
            val tailX = wx(d.x - d.vx * 0.022f)
            val tailY = wy(d.y - d.vy * 0.022f)
            drawLine(
                color = d.color.copy(alpha = a * 0.72f),
                start = Offset(tailX, tailY),
                end = Offset(dxPx, dyPx),
                strokeWidth = pr * 1.15f,
                cap = StrokeCap.Round
            )
        }
        drawCircle(d.color.copy(alpha = a * 0.94f), pr, Offset(dxPx, dyPx))
    }
}

private fun DrawScope.drawFinaleZombieActorBody(
    actor: FinaleActorState,
    wx: (Float) -> Float,
    wy: (Float) -> Float,
    s: Float,
    elapsedSec: Float,
    palette: ZombieArenaPalette,
    fxState: RendererFxState,
    drawFarArms: Boolean
) {
    val snap = actor.snap
    val cx = wx(actor.x)
    val cy = wy(actor.y)
    val r = (snap.radius * s * actor.crouchScale).coerceAtLeast(5.5f)
    val c = grittyZombieColorsFor(snap.kind, snap.bossType, hitFlash = 0f, cryoTimer = snap.cryoTimer)
    val deg = actor.angle * (180f / PI.toFloat())

    // Тень следует за отклоном корпуса
    val cosA = cos(actor.angle)
    val sinA = sin(actor.angle)
    val shadowOffX = (actor.bodyOffX * cosA - actor.bodyOffY * sinA) * r
    val shadowOffY = (actor.bodyOffX * sinA + actor.bodyOffY * cosA) * r
    drawCircle(Color.Black.copy(alpha = 0.50f), r * 1.12f, Offset(cx + shadowOffX + 2.8f * s, cy + shadowOffY + 4.0f * s))

    actor.gait.update(actor.x, actor.y, actor.angle, snap.radius)
    drawWalkingLegs(actor.gait, cx, cy, r, c.cloth, true, 1f)
    // Дальние IK-руки рисуются ПОД корпусом и рукой-добычей
    if (drawFarArms) {
        drawFinaleZombieIkHandsOverlay(actor, wx, wy, s, palette, nearOnly = false)
    }

    // Элитный ободок (если враг был элитным)
    if (snap.isElite) {
        drawCircle(snap.eliteMod.rimColor.copy(alpha = 0.16f), r * 1.28f, Offset(cx, cy))
        drawCircle(snap.eliteMod.rimColor.copy(alpha = 0.72f), r * 1.28f, Offset(cx, cy), style = Stroke((1.8f * s).coerceAtLeast(1.2f)))
    }

    val bossType = snap.bossType
    if (bossType != null) {
        val scratch = fxState.finaleBossScratch[bossType.ordinal]
        scratch.x = actor.x
        scratch.y = actor.y
        scratch.angle = actor.angle
        scratch.hp = snap.hp
        scratch.walkPhase = actor.walkPhase
        scratch.attackPhase = if (actor.jawOpen > 0.15f) ZombieAttackPhase.STRIKE else ZombieAttackPhase.IDLE
        scratch.attackTimer = actor.jawOpen * 0.10f
        scratch.attackPhaseDuration = 0.14f
        withTransform({ rotate(degrees = deg, pivot = Offset(cx, cy)) }) {
            drawBossBody(
                z = scratch,
                cx = cx + actor.bodyOffX * r * 0.6f,
                cy = cy + actor.bodyOffY * r * 0.6f,
                r = r,
                s = s,
                elapsedSec = elapsedSec,
                c = c,
                fxState = fxState
            )
        }
        return
    }

    withTransform({
        rotate(degrees = deg, pivot = Offset(cx, cy))
    }) {
        val bx = cx + actor.bodyOffX * r
        val by = cy + actor.bodyOffY * r

        // 1. Видимые шаги с упором

        // 2. Свободные (не занятые IK) руки
        val armW = (r * 0.26f).coerceAtLeast(2.0f)
        val sleeveCol = if (snap.kind == ZombieKind.SHAMBLER || snap.kind == ZombieKind.RIOT_SHIELD || snap.kind == ZombieKind.NECRO_SPAWNER) c.cloth else c.skin
        val sway = sin(actor.walkPhase) * 0.22f
        if (!actor.leftArmIk.active) {
            val sh = Offset(bx + 0.05f * r, by - 0.68f * r)
            val el = Offset(cx + (0.58f - sway * 0.4f) * r, cy - 0.84f * r)
            val ha = Offset(cx + (1.12f - sway) * r, cy - 0.56f * r)
            drawLine(c.ink, sh, el, armW + 1.6f * s, StrokeCap.Round)
            drawLine(sleeveCol, sh, el, armW, StrokeCap.Round)
            drawLine(c.ink, el, ha, armW * 0.88f + 1.4f * s, StrokeCap.Round)
            drawLine(c.skin, el, ha, armW * 0.84f, StrokeCap.Round)
        }
        if (!actor.rightArmIk.active) {
            val sh = Offset(bx + 0.05f * r, by + 0.68f * r)
            val el = Offset(cx + (0.58f + sway * 0.4f) * r, cy + 0.84f * r)
            val ha = Offset(cx + (1.12f + sway) * r, cy + 0.56f * r)
            drawLine(c.ink, sh, el, armW + 1.6f * s, StrokeCap.Round)
            drawLine(sleeveCol, sh, el, armW, StrokeCap.Round)
            drawLine(c.ink, el, ha, armW * 0.88f + 1.4f * s, StrokeCap.Round)
            drawLine(c.skin, el, ha, armW * 0.84f, StrokeCap.Round)
        }

        // 3. Скручивающийся анатомичный корпус того же стиля, что в бою
        withTransform({
            rotate(degrees = actor.torsoTwistDeg, pivot = Offset(bx, by))
        }) {
            drawGrittyZombieTorso(snap.kind, bx, by, r, s, elapsedSec, sacScale = 1.0f, alpha = 1.0f, c = c, path = fxState.scratchPath)
        }

        // 4. Щит Бронезомби
        if (snap.kind == ZombieKind.RIOT_SHIELD) {
            val sxPos = bx + (0.52f + actor.shieldOffX) * r
            drawGrittyRiotShield(sxPos, by - r * 0.58f, r, s, heightMul = 0.56f, alpha = 1.0f, path = fxState.scratchPath)
        }

        // 5. Голова с поворотом взгляда (headYawDeg) и раскрытием пасти при укусе (jawOpen)
        val hx = cx + (actor.bodyOffX * 0.5f + actor.headOffX) * r
        val hy = cy + (actor.bodyOffY * 0.5f + actor.headOffY) * r
        withTransform({
            if (abs(actor.headYawDeg) > 0.5f) rotate(degrees = actor.headYawDeg, pivot = Offset(hx, hy))
        }) {
            drawGrittyZombieHead(snap.kind, hx, hy, r, s, sacScale = 1.0f, jawOpen = actor.jawOpen, alpha = 1.0f, c = c, path = fxState.scratchPath)
        }
    }
}

/**
 * Отрисовка сочленённых IK-рук (плечо -> локоть -> кисть с когтями/пальцами) строго от мировых точек хвата!
 * [nearOnly] = true рисует ближний слой поверх оторванной руки; false — дальний слой под корпусом и добычей.
 */
private fun DrawScope.drawFinaleZombieIkHandsOverlay(
    actor: FinaleActorState,
    wx: (Float) -> Float,
    wy: (Float) -> Float,
    s: Float,
    palette: ZombieArenaPalette,
    nearOnly: Boolean
) {
    val snap = actor.snap
    val r = (snap.radius * s * actor.crouchScale).coerceAtLeast(5.5f)
    val c = grittyZombieColorsFor(snap.kind, snap.bossType, hitFlash = 0f, cryoTimer = snap.cryoTimer)
    val skinColor = c.skin
    val darkTone = c.ink
    val armW = (r * (if (snap.isBoss) 0.26f else 0.27f)).coerceAtLeast(2.2f)
    val clawCol = c.claw

    for (armIdx in 0..1) {
        val ik = if (armIdx == 0) actor.leftArmIk else actor.rightArmIk
        if (!ik.active || ik.isNearLayer != nearOnly) continue
        val side = if (armIdx == 0) -1f else 1f
        val sh = Offset(wx(ik.shX), wy(ik.shY))
        val el = Offset(wx(ik.elX), wy(ik.elY))
        val ha = Offset(wx(ik.haX), wy(ik.haY))

        drawLine(darkTone, sh, el, armW + 1.6f * s, StrokeCap.Round)
        drawLine(skinColor, sh, el, armW, StrokeCap.Round)
        drawLine(darkTone, el, ha, armW * 0.92f + 1.4f * s, StrokeCap.Round)
        drawLine(skinColor, el, ha, armW * 0.88f, StrokeCap.Round)

        // Выразительный сустав локтя и кисть с обхватывающими пальцами/когтями поверх точки хвата
        val fdx = ha.x - el.x
        val fdy = ha.y - el.y
        val flen = hypot(fdx, fdy).coerceAtLeast(1f)
        val ux = fdx / flen
        val uy = fdy / flen
        val px = -uy * side
        val py = ux * side

        drawCircle(darkTone, armW * 0.54f + 0.8f * s, ha)
        drawCircle(lerp(skinColor, Color.White, 0.14f), armW * 0.48f, ha)

        val clawLen = if (actor.holdingArm) r * 0.22f else r * 0.30f
        // Два обхватывающих когтя, замыкающихся на руке при хвате
        val tip1 = Offset(ha.x + ux * clawLen + px * r * 0.12f, ha.y + uy * clawLen + py * r * 0.12f)
        val tip2 = Offset(ha.x + ux * clawLen * 0.92f - px * r * 0.10f, ha.y + uy * clawLen * 0.92f - py * r * 0.10f)
        drawLine(clawCol, ha, tip1, (1.9f * s).coerceAtLeast(1.2f), StrokeCap.Round)
        drawLine(clawCol, ha, tip2, (1.8f * s).coerceAtLeast(1.1f), StrokeCap.Round)
    }
}

// ==================== Тактическая миникарта / радар ====================

@Composable
internal fun ZombieMinimapCanvas(
    engine: ZombieShooterEngine,
    frameTickProvider: () -> Int = { 0 },
    palette: ZombieArenaPalette,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        @Suppress("UNUSED_EXPRESSION")
        frameTickProvider()
        if (size.width <= 1f || size.height <= 1f) return@Canvas

        val mx = size.width / ZombieShooterEngine.WORLD_W
        val my = size.height / ZombieShooterEngine.WORLD_H

        drawRect(Color(0xDF080C14))

        val cam = engine.cameraRect
        drawRect(
            color = palette.accent.copy(alpha = 0.28f),
            topLeft = Offset(cam.left * mx, cam.top * my),
            size = Size(cam.width * mx, cam.height * my),
            style = Stroke(width = 1.dp.toPx())
        )

        for (obs in engine.mapLayout.obstacles) {
            drawRect(
                color = Color(0xFF64748B).copy(alpha = 0.65f),
                topLeft = Offset(obs.x * mx, obs.y * my),
                size = Size((obs.w * mx).coerceAtLeast(2f), (obs.h * my).coerceAtLeast(2f))
            )
        }

        for (pad in engine.pads) {
            drawCircle(
                color = if (pad.cooldownTimer <= 0f) Color(0xFF38BDF8) else Color(0xFF475569),
                radius = 2.2.dp.toPx(),
                center = Offset(pad.def.x * mx, pad.def.y * my)
            )
        }

        for (z in engine.zombies) {
            if (!engine.illuminated(z.x, z.y)) continue
            val zCol = when {
                z.isBoss -> Color(0xFFFF1E56)
                z.isElite -> Color(0xFFFACC15)
                else -> Color(0xFFEF4444).copy(alpha = 0.85f)
            }
            val zr = if (z.isBoss) 3.4.dp.toPx() else 1.7.dp.toPx()
            drawCircle(zCol, zr, Offset(z.x * mx, z.y * my))
        }

        for (p in engine.players) {
            if (!p.alive) continue
            val col = when {
                p.downed -> Color(0xFFFF3B5C)
                p.index == engine.localPlayerIndex -> Color.White
                else -> p.loadout.selectedClass.accentColor
            }
            drawCircle(col, if (p.index == engine.localPlayerIndex) 3.dp.toPx() else 2.4.dp.toPx(), Offset(p.x * mx, p.y * my))
        }
    }
}

/**
 * Круглый тактический радар мобильного HUD с внешними сегментированными дугами HP и щита
 * (вдохновлено SAS 4, полностью векторный рендер без переаллокаций).
 */
@Composable
internal fun ZombieCircularRadarCanvas(
    engine: ZombieShooterEngine,
    hp: Int,
    maxHp: Int,
    shield: Int,
    maxShield: Int,
    frameTickProvider: () -> Int = { 0 },
    modifier: Modifier = Modifier
) {
    val clipCirclePath = remember { Path() }
    val playerArrowPath = remember { Path() }

    Canvas(modifier = modifier) {
        @Suppress("UNUSED_EXPRESSION")
        frameTickProvider()
        if (size.width <= 4f || size.height <= 4f) return@Canvas

        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val outerR = size.minDimension * 0.5f
        val arcThickness = (outerR * 0.145f).coerceIn(3.5.dp.toPx(), 6.5.dp.toPx())
        val arcRadius = outerR - arcThickness * 0.5f - 1.dp.toPx()
        val radarR = (arcRadius - arcThickness * 0.5f - 2.5.dp.toPx()).coerceAtLeast(12f)

        // 1. Внешняя сегментированная дуга ЩИТА (левая сторона, от 126° вверх до 234°)
        val shieldFrac = if (maxShield > 0) (shield.toFloat() / maxShield).coerceIn(0f, 1f) else 0f
        val shieldSegments = 16
        val shieldStartDeg = 126f
        val shieldSweepTotal = 108f
        val shieldStep = shieldSweepTotal / shieldSegments
        val segStroke = arcThickness
        for (i in 0 until shieldSegments) {
            val segMid = (i + 0.5f) / shieldSegments
            val lit = shield > 0 && segMid <= shieldFrac + 0.02f
            val deg = shieldStartDeg + i * shieldStep + shieldStep * 0.5f
            val rad = deg * (PI.toFloat() / 180f)
            val cosA = cos(rad)
            val sinA = sin(rad)
            val rIn = arcRadius - segStroke * 0.45f
            val rOut = arcRadius + segStroke * 0.45f
            drawLine(
                color = if (lit) Color(0xFF38BDF8) else Color(0xFF1E293B).copy(alpha = 0.55f),
                start = Offset(cx + cosA * rIn, cy + sinA * rIn),
                end = Offset(cx + cosA * rOut, cy + sinA * rOut),
                strokeWidth = (2.1.dp.toPx()).coerceAtLeast(1.8f),
                cap = StrokeCap.Round
            )
        }

        // 2. Внешняя сегментированная дуга HP (правая и нижняя сторона, от -54° по часовой до +114°)
        val hpFrac = (hp.toFloat() / maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
        val hpColor = when {
            hpFrac < 0.30f -> Color(0xFFFF2442)
            hpFrac < 0.58f -> Color(0xFFFACC15)
            else -> Color(0xFF22E58B)
        }
        val hpSegments = 24
        val hpStartDeg = 114f // заполняется снизу-вверх по правой стороне (как на референсе)
        val hpSweepTotal = -168f
        val hpStep = hpSweepTotal / hpSegments
        for (i in 0 until hpSegments) {
            val segMid = (i + 0.5f) / hpSegments
            val lit = hp > 0 && segMid <= hpFrac + 0.02f
            val deg = hpStartDeg + i * hpStep + hpStep * 0.5f
            val rad = deg * (PI.toFloat() / 180f)
            val cosA = cos(rad)
            val sinA = sin(rad)
            val rIn = arcRadius - segStroke * 0.45f
            val rOut = arcRadius + segStroke * 0.45f
            drawLine(
                color = if (lit) hpColor else Color(0xFF1E293B).copy(alpha = 0.55f),
                start = Offset(cx + cosA * rIn, cy + sinA * rIn),
                end = Offset(cx + cosA * rOut, cy + sinA * rOut),
                strokeWidth = (2.1.dp.toPx()).coerceAtLeast(1.8f),
                cap = StrokeCap.Round
            )
        }

        // 3. Внутренний круг радара (центрирован на локальном игроке)
        drawCircle(color = Color(0xD80A090E), radius = radarR, center = Offset(cx, cy))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x28FF2442), Color(0x00FF2442)),
                center = Offset(cx, cy),
                radius = radarR
            ),
            radius = radarR,
            center = Offset(cx, cy)
        )

        clipCirclePath.reset()
        clipCirclePath.addOval(
            androidx.compose.ui.geometry.Rect(
                left = cx - radarR,
                top = cy - radarR,
                right = cx + radarR,
                bottom = cy + radarR
            )
        )

        val lp = engine.localPlayer
        val radarRangeWorld = 520f
        val rScale = radarR / radarRangeWorld
        fun rx(wx: Float) = cx + (wx - lp.x) * rScale
        fun ry(wy: Float) = cy + (wy - lp.y) * rScale

        clipPath(clipCirclePath) {
            // Сетка дальности и перекрестие
            val gridCol = Color(0xFFFF2442).copy(alpha = 0.16f)
            drawCircle(gridCol, radarR * 0.52f, Offset(cx, cy), style = Stroke(1.dp.toPx()))
            drawLine(gridCol, Offset(cx - radarR, cy), Offset(cx + radarR, cy), 0.8.dp.toPx())
            drawLine(gridCol, Offset(cx, cy - radarR), Offset(cx, cy + radarR), 0.8.dp.toPx())

            // Периметр арены
            val wLeft = rx(0f)
            val wTop = ry(0f)
            drawRect(
                color = Color(0xFFFF3B5C).copy(alpha = 0.55f),
                topLeft = Offset(wLeft, wTop),
                size = Size(ZombieShooterEngine.WORLD_W * rScale, ZombieShooterEngine.WORLD_H * rScale),
                style = Stroke(1.4.dp.toPx())
            )

            // Препятствия в красной тактической стилистике
            for (obs in engine.mapLayout.obstacles) {
                val ox = rx(obs.x)
                val oy = ry(obs.y)
                val ow = (obs.w * rScale).coerceAtLeast(2f)
                val oh = (obs.h * rScale).coerceAtLeast(2f)
                drawRect(
                    color = Color(0xFF4C1D24).copy(alpha = 0.78f),
                    topLeft = Offset(ox, oy),
                    size = Size(ow, oh)
                )
                drawRect(
                    color = Color(0xFFFF4D6D).copy(alpha = 0.45f),
                    topLeft = Offset(ox, oy),
                    size = Size(ow, oh),
                    style = Stroke(0.8.dp.toPx())
                )
            }

            // Терминалы / площадки
            for (pad in engine.pads) {
                val px = rx(pad.def.x)
                val py = ry(pad.def.y)
                drawCircle(
                    color = if (pad.cooldownTimer <= 0f) Color(0xFF38BDF8) else Color(0xFF475569),
                    radius = 2.4.dp.toPx(),
                    center = Offset(px, py)
                )
            }

            // Зомби и боссы (прижимаем дальних боссов к кромке радара, чтобы было видно направление!)
            for (z in engine.zombies) {
                if (!engine.illuminated(z.x, z.y)) continue
                var dx = (z.x - lp.x) * rScale
                var dy = (z.y - lp.y) * rScale
                val d = hypot(dx, dy)
                if (d > radarR - 3f) {
                    if (!z.isBoss) continue
                    val clamp = (radarR - 3.5f) / d
                    dx *= clamp
                    dy *= clamp
                }
                val zCol = when {
                    z.isBoss -> Color(0xFFFF3B5C)
                    z.isElite -> Color(0xFFFACC15)
                    else -> Color(0xFFEF4444).copy(alpha = 0.9f)
                }
                val zr = if (z.isBoss) 3.4.dp.toPx() else 1.7.dp.toPx()
                drawCircle(zCol, zr, Offset(cx + dx, cy + dy))
            }

            // Союзники в коопе
            for (p in engine.players) {
                if (!p.alive || p.index == engine.localPlayerIndex) continue
                var dx = (p.x - lp.x) * rScale
                var dy = (p.y - lp.y) * rScale
                val d = hypot(dx, dy)
                if (d > radarR - 3f) {
                    val clamp = (radarR - 3f) / d
                    dx *= clamp
                    dy *= clamp
                }
                val allyCol = if (p.downed) Color(0xFFFF3B5C) else p.loadout.selectedClass.accentColor
                drawCircle(allyCol, 2.6.dp.toPx(), Offset(cx + dx, cy + dy))
            }

            // Локальный игрок в центре: белая стрелка направления взгляда
            val ca = cos(lp.angle)
            val sa = sin(lp.angle)
            val tipR = 4.6.dp.toPx()
            val tailR = 3.2.dp.toPx()
            playerArrowPath.reset()
            playerArrowPath.moveTo(cx + ca * tipR, cy + sa * tipR)
            playerArrowPath.lineTo(cx - ca * tailR - sa * 2.6.dp.toPx(), cy - sa * tailR + ca * 2.6.dp.toPx())
            playerArrowPath.lineTo(cx - ca * (tailR * 0.45f), cy - sa * (tailR * 0.45f))
            playerArrowPath.lineTo(cx - ca * tailR + sa * 2.6.dp.toPx(), cy - sa * tailR - ca * 2.6.dp.toPx())
            playerArrowPath.close()
            drawPath(playerArrowPath, Color.White)
        }

        // Тонкий красный ободок самого стекла радара
        drawCircle(
            color = Color(0xFFFF2442).copy(alpha = 0.78f),
            radius = radarR,
            center = Offset(cx, cy),
            style = Stroke(width = 1.4.dp.toPx())
        )
    }
}
