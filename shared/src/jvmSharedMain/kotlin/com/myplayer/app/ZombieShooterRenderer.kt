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
            walkerColor = if (vividTheme) Color(0xFF39D353) else Color(0xFF52B788),
            runnerColor = if (vividTheme) Color(0xFFFFB703) else Color(0xFFF4A261),
            spitterColor = Color(0xFFA3E635),
            bruteColor = if (vividTheme) Color(0xFFFF0033) else Color(0xFFE76F51),
            bossColor = Color(0xFFFF1E56),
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
            walkerColor = Color(0xFF4ADE80),
            runnerColor = Color(0xFFFBBF24),
            spitterColor = Color(0xFFA3E635),
            bruteColor = secAccent,
            bossColor = Color(0xFFFF1E56),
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
            walkerColor = Color(0xFF4ADE80),
            runnerColor = Color(0xFFFBBF24),
            spitterColor = Color(0xFFA3E635),
            bruteColor = secAccent,
            bossColor = Color(0xFFEF4444),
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
                if (p.muzzleFlashTimer > prev + 0.01f && p.currentWeapon.category != ZombieWeaponCategory.PLASMA) {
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

        val shakePx = if (activeFinale != null) 0f else engine.screenShake * 10.dp.toPx()
        val shakeX = if (shakePx > 0.2f) sin(curT * 85f) * shakePx else 0f
        val shakeY = if (shakePx > 0.2f) cos(curT * 97f) * shakePx else 0f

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

                // Слой 9: Лут / дроп
                drawPickups(engine, ::wx, ::wy, ::inView, s, curT, fxState)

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
                for (p in engine.players) {
                    if (!p.alive || p.downed || !inView(p.x, p.y, 280f)) continue
                    drawFlashlightCone(wx(p.x), wy(p.y), p.angle, s, p.loadout.selectedClass.accentColor, p.muzzleFlashTimer > 0f)
                }

                // Слой 13: Псевдо-3D препятствия и укрытия с 3 гранями и тенями
                drawMapObstacles(engine.mapLayout.obstacles, ::wx, ::wy, cam, s, curT, fxState)

                // Слой 14: Детализированные зомби и боссы (участники сцены гибели рисуются ровно один раз в слое 15)
                val finaleIds = activeFinale?.participatingZombieIds
                for (z in engine.zombies) {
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
                    val glow = if (fuse < 0.30f) Color(0xFFFF5533) else Color(0xFFFFCE66)
                    drawCircle(Color.Black.copy(alpha = 0.58f), r * 0.86f, ground)
                    if (fuse < 0.38f) {
                        val blast = ZombieShooterEngine.FragGrenade.RADIUS * s
                        drawCircle(glow.copy(alpha = 0.06f), blast, ground)
                        drawCircle(glow.copy(alpha = 0.5f), blast, ground, style = Stroke(1.5f * s))
                    }
                    // Дуга запала и вращающаяся чека остаются читаемыми поверх толпы.
                    drawCircle(Color(0xFF131820), r * 1.24f, center)
                    drawCircle(Color(0xFF729054), r * 0.83f, center)
                    val pin = Offset(cos(g.age * 14f), sin(g.age * 14f)) * r
                    drawLine(Color.White, center + pin * 0.4f, center + pin * 1.25f, r * 0.36f)
                    drawArc(glow, -90f, 360f * fuse, false,
                        topLeft = center - Offset(r, r) * 1.55f,
                        size = Size(r * 3.1f, r * 3.1f), style = Stroke(r * 0.35f, cap = StrokeCap.Round))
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

                // Слой 18: Вращающиеся лучи прожектора на вертолётной площадке
                if (engine.location == ZombieLocation.ONSLAUGHT_HELIPAD) {
                    drawHelipadSearchlight(wx(640f), wy(430f), s, curT)
                }

                // Слой 19: Тактический прицел курсора на ПК (виден и при наведении с Авто ВКЛ для E/ПКМ)
                val lp = engine.localPlayer
                if (activeFinale == null && lp.alive && !lp.downed && lp.hasAimTarget && inView(lp.aimTargetX, lp.aimTargetY, 40f)) {
                    drawTacticalReticle(
                        cx = wx(lp.aimTargetX) - shakeX,
                        cy = wy(lp.aimTargetY) - shakeY,
                        s = s,
                        accent = lp.currentWeapon.tracerColor,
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

            // Слой 22: Красная вспышка при ранении (в сцене гибели не заслоняет действие)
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
        if (!inView(d.x, d.y, d.radius + 24f)) continue
        val a = (d.life / d.maxLife.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
        val cx = wx(d.x)
        val cy = wy(d.y)
        val r = (d.radius * s).coerceAtLeast(2.2f)
        val seed = (d.x * 13f + d.y * 29f).toInt()
        drawCircle(color = d.color.copy(alpha = 0.36f * a), radius = r, center = Offset(cx, cy))
        for (k in 0..3) {
            val ang = ((seed + k * 97) % 360) * (PI.toFloat() / 180f)
            val dist = r * (0.65f + ((seed + k * 31) and 7) * 0.11f)
            val dr = r * (0.28f + (k % 2) * 0.16f)
            drawCircle(
                color = d.color.copy(alpha = 0.28f * a),
                radius = dr,
                center = Offset(cx + cos(ang) * dist, cy + sin(ang) * dist)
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

    for (pool in engine.hazardPools) {
        if (!inView(pool.x, pool.y, pool.radius + 20f)) continue
        val a = (pool.life / pool.maxLife.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
        val cx = wx(pool.x)
        val cy = wy(pool.y)
        val r = (pool.radius * s).coerceAtLeast(6f)
        val col = if (pool.kind == ZombieShooterEngine.HazardPoolKind.ACID) Color(0xFF4ADE80) else Color(0xFFFACC15)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(col.copy(alpha = 0.44f * a), col.copy(alpha = 0.18f * a), Color.Transparent),
                center = Offset(cx, cy),
                radius = r.coerceAtLeast(2f)
            ),
            radius = r,
            center = Offset(cx, cy)
        )
        // Пунктирный контур опасной лужи + всплывающие полые пузыри (не путается с био-полем)
        drawCircle(
            color = col.copy(alpha = 0.78f * a),
            radius = r * 0.94f,
            center = Offset(cx, cy),
            style = Stroke(width = (2.0f * s).coerceAtLeast(1.2f), pathEffect = fxState.dash7_5)
        )
        for (b in 0..2) {
            val phase = (elapsedSec * 1.6f + b * 0.33f) % 1f
            val ang = elapsedSec * 1.2f + b * 2.1f
            val br = r * (0.20f + 0.45f * phase)
            drawCircle(
                color = col.copy(alpha = (1f - phase) * 0.80f * a),
                radius = ((2.2f + 3.6f * phase) * s).coerceAtLeast(1.5f),
                center = Offset(cx + cos(ang) * br, cy + sin(ang) * br),
                style = Stroke((1.4f * s).coerceAtLeast(1f))
            )
        }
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
        val bodyCol = if (b.kind == ZombieBarrelKind.EXPLOSIVE) Color(0xFFB91C1C) else Color(0xFF0369A1)
        val rimLight = if (b.kind == ZombieBarrelKind.EXPLOSIVE) Color(0xFFEF4444) else Color(0xFF38BDF8)
        val stripeCol = if (b.kind == ZombieBarrelKind.EXPLOSIVE) Color(0xFFFACC15) else Color(0xFFE0F2FE)

        // Тёплое / холодное свечение вокруг бочки (лёгкие круги вместо per-barrel Brush)
        drawCircle(rimLight.copy(alpha = 0.14f), r * 1.95f, Offset(cx, cy))
        // Тень
        drawCircle(Color.Black.copy(alpha = 0.50f), r * 1.12f, Offset(cx + 3.5f * s, cy + 4.5f * s))
        // Корпус бочки с бликом
        drawCircle(bodyCol, r, Offset(cx, cy))
        drawCircle(rimLight.copy(alpha = 0.65f), r * 0.52f, Offset(cx - r * 0.22f, cy - r * 0.22f))
        drawCircle(Color(0xFF0F172A), r, Offset(cx, cy), style = Stroke((2f * s).coerceAtLeast(1.2f)))
        drawCircle(stripeCol.copy(alpha = 0.85f), r * 0.62f, Offset(cx, cy), style = Stroke((2.2f * s).coerceAtLeast(1.3f)))
        // Пробка и знак опасности
        drawCircle(Color(0xFF1E293B), r * 0.20f, Offset(cx + r * 0.28f, cy - r * 0.24f))
        val d = r * 0.30f
        val warnDiamond = fxState.scratchPath
        warnDiamond.reset()
        warnDiamond.moveTo(cx, cy - d)
        warnDiamond.lineTo(cx + d, cy)
        warnDiamond.lineTo(cx, cy + d)
        warnDiamond.lineTo(cx - d, cy)
        warnDiamond.close()
        drawPath(warnDiamond, stripeCol)
        if (b.hp < b.maxHp) {
            val blink = 0.45f + 0.45f * sin(elapsedSec * 20f)
            drawCircle(Color(0xFFFFEA00).copy(alpha = blink), r * 1.38f, Offset(cx, cy), style = Stroke((2.4f * s).coerceAtLeast(1.4f)))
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
                drawRoundRect(Color(0xFF4E3824), Offset(left, top + 2f * s), Size(w, h), CornerRadius(9f * s, 9f * s))
                for (c in 0 until cols) {
                    val bx = left + c * segW + 1.5f * s
                    val bw = max(3f, segW - 3f * s)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFFB6966C), Color(0xFF8C6B46), Color(0xFF63482E)),
                            startY = top,
                            endY = top + h
                        ),
                        topLeft = Offset(bx, top),
                        size = Size(bw, max(3f, h - 2f * s)),
                        cornerRadius = CornerRadius(8f * s, 8f * s)
                    )
                    // Шов мешка
                    drawLine(Color(0xFF45311E).copy(alpha = 0.6f), Offset(bx + 3f * s, top + h * 0.46f), Offset(bx + bw - 3f * s, top + h * 0.46f), (1.2f * s).coerceAtLeast(1f))
                    drawRoundRect(Color(0xFF3F2B19).copy(alpha = 0.55f), Offset(bx, top), Size(bw, max(3f, h - 2f * s)), CornerRadius(8f * s, 8f * s), style = Stroke((1.2f * s).coerceAtLeast(1f)))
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
    val tier = p.loadout.tierOf(weapon)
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

    // Лазерный целеуказатель
    if (!p.downed) {
        val laserLen = when (weapon.category) {
            ZombieWeaponCategory.SNIPER -> 280f * s
            ZombieWeaponCategory.PLASMA, ZombieWeaponCategory.ASSAULT_RIFLE -> 160f * s
            else -> 120f * s
        }
        val laserCol = if (weapon.category == ZombieWeaponCategory.SNIPER) Color(0xFFEF4444) else weapon.tracerColor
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
    val muzzleDist = drawSculptedOperativeRig(
        cx = cx,
        cy = cy,
        r = r,
        angleDeg = deg,
        cls = cls,
        weapon = weapon,
        weaponTier = tier,
        isLocal = isLocal,
        stride = sin(p.walkPhase),
        recoil = recoilAmt,
        hurt = p.hurtFlash > 0.2f || invulnHighlight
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
    if (p.muzzleFlashTimer > 0f && !p.downed) {
        val mx = cx + cos(p.angle) * (muzzleDist + r * 0.20f)
        val my = cy + sin(p.angle) * (muzzleDist + r * 0.20f)
        val flashR = r * (0.68f + (if (weapon.category == ZombieWeaponCategory.SHOTGUN) 0.36f else 0f))
        drawMuzzleStar(mx, my, flashR, weapon.tracerColor)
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
    val baseColor = when {
        z.bossType != null -> z.bossType.accentColor
        z.kind == ZombieKind.SHAMBLER -> palette.walkerColor
        z.kind == ZombieKind.RUNNER -> palette.runnerColor
        z.kind == ZombieKind.BLOATER -> Color(0xFF4ADE80)
        z.kind == ZombieKind.SPITTER -> palette.spitterColor
        z.kind == ZombieKind.RIOT_SHIELD -> Color(0xFF64748B)
        z.kind == ZombieKind.STALKER -> Color(0xFF38BDF8)
        else -> Color(0xFFA855F7)
    }

    val skinColor = when {
        z.hitFlash > 0f -> Color.White
        z.cryoTimer > 0f -> lerp(baseColor, Color(0xFF7DD3FC), 0.58f)
        else -> lerp(baseColor, Color(0xFF1F2937), 0.25f)
    }
    val darkTone = lerp(baseColor, Color(0xFF090D12), 0.68f)
    val stalkerVisible = z.stalkerLungeTimer > 0f || z.attackPhase != ZombieAttackPhase.IDLE || z.hitFlash > 0f
    val alpha = if (z.kind == ZombieKind.STALKER && !stalkerVisible) 0.56f else 1f
    val deg = z.angle * (180f / PI.toFloat())

    val pose = fxState.pose
    if (!z.isBoss) {
        computeStandardZombiePose(z, pose)
    } else {
        pose.bodyOffX = 0f; pose.bodyOffY = 0f; pose.torsoTwistDeg = 0f; pose.slashAlpha = 0f
    }

    // Элитный модификатор
    if (z.isElite) {
        val pulse = 1.30f + 0.10f * sin(elapsedSec * 7f)
        drawCircle(z.eliteMod.rimColor.copy(alpha = 0.22f), r * pulse, Offset(cx, cy))
        drawCircle(z.eliteMod.rimColor.copy(alpha = 0.88f), r * pulse, Offset(cx, cy), style = Stroke((2.2f * s).coerceAtLeast(1.4f)))
    }

    // Призрачный ореол Сталкера
    if (z.kind == ZombieKind.STALKER && (z.stalkerLungeTimer > 0f || z.stalkerTelegraphTimer > 0f)) {
        drawCircle(Color(0xFF38BDF8).copy(alpha = 0.30f), r * 1.50f, Offset(cx, cy), style = Stroke((2f * s).coerceAtLeast(1.2f)))
    }

    // Некротическая руна под некромантом (разгорается при касте)
    if (z.kind == ZombieKind.NECRO_SPAWNER) {
        val castBoost = if (z.attackKind == ZombieAttackKind.NECRO_CAST && z.attackPhase != ZombieAttackPhase.IDLE) 0.26f else 0f
        val runeR = r * (1.42f + 0.10f * sin(elapsedSec * 5f) + castBoost)
        drawCircle(
            color = Color(0xFFA855F7).copy(alpha = (0.48f + castBoost).coerceAtMost(0.88f)),
            radius = runeR,
            center = Offset(cx, cy),
            style = Stroke((2f * s).coerceAtLeast(1.2f), pathEffect = fxState.dash8_5)
        )
    }

    // Мягкая тень на земле следует за смещением корпуса при замахе/ударе
    val cosA = cos(z.angle)
    val sinA = sin(z.angle)
    val shadowOffX = (pose.bodyOffX * cosA - pose.bodyOffY * sinA) * r
    val shadowOffY = (pose.bodyOffX * sinA + pose.bodyOffY * cosA) * r
    drawCircle(Color.Black.copy(alpha = 0.46f * alpha), r * 1.10f, Offset(cx + shadowOffX + 2.8f * s, cy + shadowOffY + 4.0f * s))

    withTransform({
        rotate(degrees = deg, pivot = Offset(cx, cy))
    }) {
        if (z.isBoss) {
            drawBossBody(z, cx, cy, r, s, elapsedSec, skinColor, baseColor, darkTone, fxState)
        } else {
            val bx = cx + pose.bodyOffX * r
            val by = cy + pose.bodyOffY * r
            val armW = (r * 0.27f).coerceAtLeast(2.2f)
            val clawCol = if (z.kind == ZombieKind.STALKER) Color(0xFF7DD3FC) else Color(0xFF991B1B)

            // 1. Вторичный лёгкий след взмаха строго в фазе STRIKE (без вспышек и шума)
            if (pose.slashAlpha > 0.02f && abs(pose.slashSweepDeg) > 4f) {
                val sr = r * pose.slashRadius
                drawArc(
                    color = pose.slashColor.copy(alpha = pose.slashAlpha * alpha),
                    startAngle = pose.slashStartDeg,
                    sweepAngle = pose.slashSweepDeg,
                    useCenter = false,
                    topLeft = Offset(cx - sr, cy - sr),
                    size = Size(sr * 2f, sr * 2f),
                    style = Stroke(width = (3.0f * s).coerceAtLeast(1.8f), cap = StrokeCap.Round)
                )
                if (pose.dualSlash) {
                    val sr2 = sr * 0.86f
                    drawArc(
                        color = Color.White.copy(alpha = pose.slashAlpha * 0.65f * alpha),
                        startAngle = -pose.slashStartDeg,
                        sweepAngle = -pose.slashSweepDeg,
                        useCenter = false,
                        topLeft = Offset(cx - sr2, cy - sr2),
                        size = Size(sr2 * 2f, sr2 * 2f),
                        style = Stroke(width = (2.0f * s).coerceAtLeast(1.2f), cap = StrokeCap.Round)
                    )
                }
            }

            // 2. Сочленённые руки (плечо -> локоть -> когтистая кисть) в системе центра зомби
            for (sIdx in 0..1) {
                val side = if (sIdx == 0) -1f else 1f
                val sh = Offset(
                    bx + (if (sIdx == 0) pose.lShX else pose.rShX) * r,
                    by + (if (sIdx == 0) pose.lShY else pose.rShY) * r
                )
                val elbow = Offset(
                    cx + (if (sIdx == 0) pose.lElX else pose.rElX) * r,
                    cy + (if (sIdx == 0) pose.lElY else pose.rElY) * r
                )
                val hand = Offset(
                    cx + (if (sIdx == 0) pose.lHaX else pose.rHaX) * r,
                    cy + (if (sIdx == 0) pose.lHaY else pose.rHaY) * r
                )
                drawLine(darkTone.copy(alpha = alpha), sh, elbow, armW + 1.5f * s, StrokeCap.Round)
                drawLine(skinColor.copy(alpha = alpha), sh, elbow, armW, StrokeCap.Round)
                drawLine(darkTone.copy(alpha = alpha), elbow, hand, armW * 0.92f + 1.2f * s, StrokeCap.Round)
                drawLine(skinColor.copy(alpha = alpha), elbow, hand, armW * 0.88f, StrokeCap.Round)

                // Когти / энергетические клинки направлены вдоль предплечья!
                val fdx = hand.x - elbow.x
                val fdy = hand.y - elbow.y
                val flen = hypot(fdx, fdy).coerceAtLeast(1f)
                val ux = fdx / flen
                val uy = fdy / flen
                if (z.kind == ZombieKind.STALKER) {
                    val bladeLen = r * 0.72f
                    drawLine(
                        Color(0xFF7DD3FC).copy(alpha = alpha),
                        Offset(elbow.x + ux * flen * 0.55f, elbow.y + uy * flen * 0.55f),
                        Offset(hand.x + ux * bladeLen, hand.y + uy * bladeLen),
                        (2.5f * s).coerceAtLeast(1.4f),
                        StrokeCap.Round
                    )
                    drawLine(
                        Color.White.copy(alpha = 0.75f * alpha),
                        hand,
                        Offset(hand.x + ux * bladeLen, hand.y + uy * bladeLen),
                        (1.2f * s).coerceAtLeast(0.8f),
                        StrokeCap.Round
                    )
                } else {
                    val clawLen = if (z.kind == ZombieKind.RUNNER) r * 0.30f else r * 0.26f
                    val perpX = -uy * side * r * 0.07f
                    val perpY = ux * side * r * 0.07f
                    drawLine(
                        clawCol.copy(alpha = alpha),
                        hand,
                        Offset(hand.x + ux * clawLen + perpX, hand.y + uy * clawLen + perpY),
                        (1.9f * s).coerceAtLeast(1.1f),
                        StrokeCap.Round
                    )
                }
            }

            // 3. Поворачивающийся корпус (плечи + броня/маркеры следуют за скручиванием торса)
            withTransform({
                rotate(degrees = pose.torsoTwistDeg, pivot = Offset(bx, by))
            }) {
                drawRoundRect(
                    color = darkTone.copy(alpha = alpha),
                    topLeft = Offset(bx - r * 0.66f, by - r * 0.96f),
                    size = Size(r * 1.26f, r * 1.92f),
                    cornerRadius = CornerRadius(r * 0.56f, r * 0.56f)
                )
                drawRoundRect(
                    color = skinColor.copy(alpha = alpha),
                    topLeft = Offset(bx - r * 0.56f, by - r * 0.84f),
                    size = Size(r * 1.06f, r * 1.68f),
                    cornerRadius = CornerRadius(r * 0.48f, r * 0.48f)
                )
                drawLine(
                    color = darkTone.copy(alpha = 0.72f * alpha),
                    start = Offset(bx - r * 0.44f, by),
                    end = Offset(bx + r * 0.16f, by),
                    strokeWidth = (2.2f * s).coerceAtLeast(1.2f),
                    cap = StrokeCap.Round
                )

                when (z.kind) {
                    ZombieKind.RUNNER -> {
                        drawLine(Color(0xFFFDE047), Offset(bx - r * 0.35f, by - r * 0.45f), Offset(bx + r * 0.25f, by - r * 0.22f), (2f * s).coerceAtLeast(1.2f), StrokeCap.Round)
                        drawLine(Color(0xFFFDE047), Offset(bx - r * 0.35f, by + r * 0.45f), Offset(bx + r * 0.25f, by + r * 0.22f), (2f * s).coerceAtLeast(1.2f), StrokeCap.Round)
                    }
                    ZombieKind.BLOATER -> {
                        val sacPulse = (0.90f + 0.16f * sin(elapsedSec * 7f)) * pose.sacScale
                        drawCircle(Color(0xFFA3E635).copy(alpha = 0.45f), r * 0.58f * sacPulse, Offset(bx - r * 0.26f, by - r * 0.48f))
                        drawCircle(Color(0xFFBEF264), r * 0.36f * sacPulse, Offset(bx - r * 0.26f, by - r * 0.48f))
                        drawCircle(Color(0xFFA3E635).copy(alpha = 0.45f), r * 0.54f * sacPulse, Offset(bx - r * 0.22f, by + r * 0.48f))
                        drawCircle(Color(0xFFBEF264), r * 0.34f * sacPulse, Offset(bx - r * 0.22f, by + r * 0.48f))
                        drawCircle(Color(0xFFD9F99D), r * 0.26f * sacPulse, Offset(bx - r * 0.42f, by))
                    }
                    else -> Unit
                }
            }

            // 4. Щит Бронезомби всегда выровнен строго по фронтальной защите z.angle и двигается при таране
            if (z.kind == ZombieKind.RIOT_SHIELD) {
                val sxPos = bx + (0.62f + pose.shieldOffX) * r
                drawRoundRect(
                    color = Color(0xFF1E293B),
                    topLeft = Offset(sxPos, by - r * 1.05f),
                    size = Size(r * 0.44f, r * 2.10f),
                    cornerRadius = CornerRadius(4f * s, 4f * s)
                )
                drawRoundRect(
                    color = Color(0xFF94A3B8),
                    topLeft = Offset(sxPos + r * 0.06f, by - r * 0.96f),
                    size = Size(r * 0.32f, r * 1.92f),
                    cornerRadius = CornerRadius(3f * s, 3f * s)
                )
                drawRoundRect(
                    color = Color(0xFF0F172A),
                    topLeft = Offset(sxPos + r * 0.12f, by - r * 0.38f),
                    size = Size(r * 0.20f, r * 0.76f),
                    cornerRadius = CornerRadius(1.5f * s, 1.5f * s)
                )
                drawLine(Color(0xFF38BDF8), Offset(sxPos + r * 0.22f, by - r * 0.26f), Offset(sxPos + r * 0.22f, by + r * 0.26f), (1.6f * s).coerceAtLeast(1f))
            } else if (z.kind == ZombieKind.NECRO_SPAWNER) {
                val orbX = cx + ((pose.lHaX + pose.rHaX) * 0.5f + 0.14f) * r
                val orbR = r * 0.42f * pose.sacScale
                drawCircle(Color(0xFFE879F9).copy(alpha = 0.44f), orbR, Offset(orbX, by))
                drawCircle(Color(0xFFF5D0FE), orbR * 0.50f, Offset(orbX, by))
            }

            // 5. Скульптурная голова (при плевке откидывается назад и подаётся вперёд, при замахе смотрит на цель)
            val hx = cx + (pose.bodyOffX * 0.5f + pose.headOffX) * r
            val hy = cy + (pose.bodyOffY * 0.5f + pose.headOffY) * r
            val headR = r * 0.54f
            drawCircle(darkTone.copy(alpha = alpha), headR * 1.12f, Offset(hx, hy))
            drawCircle(lerp(skinColor, Color.White, 0.12f).copy(alpha = alpha), headR, Offset(hx + r * 0.02f, hy))

            if (z.kind == ZombieKind.SPITTER) {
                // Светящийся кислотный мешок в пасти поверх переднего края головы (раздувается на замахе плевка!)
                val sacR = r * 0.36f * pose.sacScale
                val mouthX = hx + r * (0.44f + (pose.sacScale - 1f) * 0.18f)
                drawCircle(Color(0xFF84CC16).copy(alpha = 0.55f), sacR * 1.38f, Offset(mouthX, hy))
                drawCircle(Color(0xFFD9F99D), sacR * 0.76f, Offset(mouthX, hy))
            }

            val eyeCol = when (z.kind) {
                ZombieKind.SPITTER, ZombieKind.BLOATER -> Color(0xFFD9F99D)
                ZombieKind.STALKER -> Color(0xFF38BDF8)
                ZombieKind.NECRO_SPAWNER -> Color(0xFFE879F9)
                else -> Color(0xFFFF2A55)
            }
            for (eIdx in 0..1) {
                val ey = if (eIdx == 0) -r * 0.20f else r * 0.20f
                val ePos = Offset(hx + r * 0.32f, hy + ey)
                drawCircle(eyeCol.copy(alpha = 0.42f * alpha), (r * 0.26f).coerceAtLeast(2.4f), ePos)
                drawCircle(eyeCol.copy(alpha = alpha), (r * 0.13f).coerceAtLeast(1.4f), ePos)
            }
        }
    }

    if (z.cryoTimer > 0f) {
        drawCircle(Color(0xFF38BDF8).copy(alpha = 0.52f), r * 1.14f, Offset(cx, cy), style = Stroke((2f * s).coerceAtLeast(1f)))
    }
    if (z.burnTimer > 0f) {
        drawCircle(Color(0xFFE040FB).copy(alpha = 0.52f), r * 1.20f, Offset(cx, cy), style = Stroke((2f * s).coerceAtLeast(1f)))
    }

    // Полоска HP
    if (z.hp < z.maxHp || z.isBoss || z.isElite || z.kind == ZombieKind.RIOT_SHIELD) {
        val barW = r * 2.15f
        val barH = (3.6f * s).coerceAtLeast(2.4f)
        val left = cx - barW * 0.5f
        val top = cy - r - barH - 6f * s
        val frac = (z.hp / z.maxHp.coerceAtLeast(1f)).coerceIn(0f, 1f)
        drawRoundRect(Color.Black.copy(alpha = 0.78f), Offset(left, top), Size(barW, barH), CornerRadius(barH * 0.5f, barH * 0.5f))
        drawRoundRect(
            color = if (z.isBoss) Color(0xFFFF1E56) else baseColor,
            topLeft = Offset(left, top),
            size = Size(barW * frac, barH),
            cornerRadius = CornerRadius(barH * 0.5f, barH * 0.5f)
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
    skinColor: Color,
    baseColor: Color,
    darkTone: Color,
    fxState: RendererFxState
) {
    // Плавные параметры ближнего замаха/удара/возврата для 3 боссов (0..1)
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

    // Угрожающая аура босса (без выделения radialGradient на кадр)
    val auraPulse = 1.38f + 0.12f * sin(elapsedSec * 5f)
    drawCircle(
        color = baseColor.copy(alpha = if (z.bossPhase2) 0.18f else 0.11f),
        radius = r * auraPulse,
        center = Offset(cx, cy)
    )

    when (z.bossType) {
        ZombieBossType.REGURGITATOR -> {
            // Замах: откидывание + широкое раскрытие челюстей и лап; удар: бросок вперёд и смыкание челюстей
            val vomitPrep = if (z.bossTelegraphTimer > 0f) {
                (1f - z.bossTelegraphTimer / z.bossTelegraphMax.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
            } else 0f
            val bodyShift = (-0.18f * windFactor + 0.44f * strikeFactor - 0.12f * vomitPrep) * r
            val bx = cx + bodyShift

            if (inStrike) {
                val sr = r * 1.54f
                drawArc(
                    color = Color(0xFFBEF264).copy(alpha = 0.50f * sin(u * PI.toFloat()).coerceAtLeast(0f)),
                    startAngle = -58f,
                    sweepAngle = 116f * strikeFactor,
                    useCenter = false,
                    topLeft = Offset(cx - sr, cy - sr),
                    size = Size(sr * 2f, sr * 2f),
                    style = Stroke((4.2f * s).coerceAtLeast(2.2f), cap = StrokeCap.Round)
                )
            }

            // Массивные мутировавшие лапы раскрываются на замахе и смыкаются на укусе
            for (sIdx in 0..1) {
                val side = if (sIdx == 0) -1f else 1f
                val clawX = bx + lerpF(lerpF(1.32f, 0.72f, windFactor), 1.52f, strikeFactor) * r
                val clawY = cy + side * lerpF(lerpF(0.46f, 1.18f, windFactor), 0.24f, strikeFactor) * r
                drawLine(darkTone, Offset(bx + r * 0.1f, cy + side * r * 0.78f), Offset(clawX, clawY), (r * 0.40f).coerceAtLeast(5f), StrokeCap.Round)
                drawLine(skinColor, Offset(bx + r * 0.1f, cy + side * r * 0.78f), Offset(clawX, clawY), (r * 0.30f).coerceAtLeast(4f), StrokeCap.Round)
                drawLine(Color(0xFFD9F99D), Offset(clawX, clawY), Offset(clawX + r * 0.24f, clawY - side * r * 0.10f), (3f * s).coerceAtLeast(2f), StrokeCap.Round)
            }

            // Ребристое тело + кислотные мешки
            drawRoundRect(darkTone, Offset(bx - r * 0.96f, cy - r * 1.04f), Size(r * 1.88f, r * 2.08f), CornerRadius(r * 0.72f, r * 0.72f))
            drawRoundRect(skinColor, Offset(bx - r * 0.84f, cy - r * 0.92f), Size(r * 1.66f, r * 1.84f), CornerRadius(r * 0.62f, r * 0.62f))
            val pulse = (0.88f + 0.16f * sin(elapsedSec * 7f)) * (1f + 0.18f * vomitPrep + 0.10f * windFactor)
            drawCircle(Color(0xFFA3E635).copy(alpha = 0.45f), r * 0.38f * 1.35f * pulse, Offset(bx - r * 0.34f, cy - r * 0.58f))
            drawCircle(Color(0xFFBEF264), r * 0.38f * pulse, Offset(bx - r * 0.34f, cy - r * 0.58f))
            drawCircle(Color(0xFFA3E635).copy(alpha = 0.45f), r * 0.38f * 1.35f * pulse, Offset(bx - r * 0.34f, cy + r * 0.58f))
            drawCircle(Color(0xFFBEF264), r * 0.38f * pulse, Offset(bx - r * 0.34f, cy + r * 0.58f))
            drawCircle(Color(0xFFBEF264), r * 0.30f * pulse, Offset(bx - r * 0.52f, cy))

            // Раскрывающиеся челюсти (явный телеграф укуса)
            val jawSpread = (0.16f + 0.36f * windFactor * (1f - strikeFactor * 0.75f) + 0.20f * vomitPrep) * r
            val jawTipX = bx + (0.76f + 0.38f * strikeFactor) * r
            drawCircle(darkTone, r * 0.54f, Offset(bx + r * 0.36f, cy))
            for (jIdx in 0..1) {
                val jSide = if (jIdx == 0) -1f else 1f
                drawLine(darkTone, Offset(bx + r * 0.48f, cy + jSide * r * 0.18f), Offset(jawTipX, cy + jSide * jawSpread), (r * 0.24f).coerceAtLeast(3.5f), StrokeCap.Round)
                drawLine(Color(0xFFD9F99D), Offset(bx + r * 0.62f, cy + jSide * jawSpread * 0.6f), Offset(jawTipX + r * 0.12f, cy + jSide * jawSpread * 0.85f), (2.4f * s).coerceAtLeast(1.5f), StrokeCap.Round)
            }
            drawCircle(Color(0xFFBEF264), r * (0.22f + 0.14f * windFactor + 0.14f * vomitPrep), Offset(bx + r * 0.72f, cy))
        }

        ZombieBossType.DEVASTATOR -> {
            // Замах плечом: поворот корпуса и отведение массивного бронеплеча -> таран плечом вперёд
            val chargeLean = if (z.bossChargeTimer > 0f) 0.22f else if (z.bossTelegraphTimer > 0f) -0.18f else 0f
            val bodyShift = (-0.18f * windFactor + 0.44f * strikeFactor + chargeLean) * r
            val twistDeg = lerpF(atkSide * 28f * windFactor, -atkSide * 24f, strikeFactor)
            val bx = cx + bodyShift

            if (inStrike) {
                val sr = r * 1.50f
                drawArc(
                    color = Color(0xFFFFB74D).copy(alpha = 0.56f * sin(u * PI.toFloat()).coerceAtLeast(0f)),
                    startAngle = if (atkSide < 0f) -68f else 68f,
                    sweepAngle = if (atkSide < 0f) 110f * strikeFactor else -110f * strikeFactor,
                    useCenter = false,
                    topLeft = Offset(cx - sr, cy - sr),
                    size = Size(sr * 2f, sr * 2f),
                    style = Stroke((4.8f * s).coerceAtLeast(2.5f), cap = StrokeCap.Round)
                )
            }

            withTransform({
                rotate(degrees = twistDeg, pivot = Offset(bx, cy))
            }) {
                for (sIdx in 0..1) {
                    val side = if (sIdx == 0) -1f else 1f
                    drawRoundRect(Color(0xFF0F172A), Offset(bx - r * 0.2f, cy + side * r * 0.88f - r * 0.22f), Size(r * 1.55f, r * 0.44f), CornerRadius(4f * s, 4f * s))
                    drawLine(Color(0xFF94A3B8), Offset(bx + r * 0.4f, cy + side * r * 0.88f), Offset(bx + r * 1.48f, cy + side * r * 0.88f), (3.5f * s).coerceAtLeast(2f), StrokeCap.Butt)
                }
                drawRoundRect(Color(0xFF0F172A), Offset(bx - r * 0.98f, cy - r * 1.12f), Size(r * 1.96f, r * 2.24f), CornerRadius(10f * s, 10f * s))
                drawRoundRect(
                    color = lerp(baseColor, Color(0xFF1E293B), 0.52f),
                    topLeft = Offset(bx - r * 0.88f, cy - r * 1.00f),
                    size = Size(r * 1.76f, r * 2.00f),
                    cornerRadius = CornerRadius(8f * s, 8f * s)
                )
                // Выступающая таранная плечевая бронеплита
                val ramPlateY = cy + atkSide * r * 0.84f
                drawRoundRect(
                    color = Color(0xFFF97316),
                    topLeft = Offset(bx + r * 0.10f, ramPlateY - r * 0.34f),
                    size = Size(r * 0.92f, r * 0.68f),
                    cornerRadius = CornerRadius(5f * s, 5f * s)
                )
                drawRoundRect(Color(0xFFF97316), Offset(bx - r * 0.60f, cy - r * 0.34f), Size(r * 0.32f, r * 0.68f), CornerRadius(3f * s, 3f * s))
                drawRoundRect(Color(0xFFFEF08A), Offset(bx - r * 0.52f, cy - r * 0.22f), Size(r * 0.16f, r * 0.44f), CornerRadius(2f * s, 2f * s))
                drawRoundRect(Color(0xFF1E293B), Offset(bx + r * 0.05f, cy - r * 0.52f), Size(r * 0.72f, r * 1.04f), CornerRadius(6f * s, 6f * s))
                drawRoundRect(Color(0xFFFF3B5C), Offset(bx + r * 0.46f, cy - r * 0.36f), Size(r * 0.24f, r * 0.72f), CornerRadius(3f * s, 3f * s))
            }
            if (z.bossShieldTimer > 0f) {
                drawCircle(Color(0xFF38BDF8).copy(alpha = 0.80f), r * 1.34f, Offset(bx, cy), style = Stroke((3.5f * s).coerceAtLeast(2f)))
            }
        }

        ZombieBossType.WICKER_APEX -> {
            // Рубящая дуга багрового серпа с переиспользованием scratchPath
            val bodyShift = (-0.22f * windFactor + 0.50f * strikeFactor) * r
            val twistDeg = lerpF(atkSide * 30f * windFactor, -atkSide * 28f, strikeFactor)
            val bx = cx + bodyShift

            if (inStrike) {
                val sr = r * 1.74f
                drawArc(
                    color = Color(0xFFF43F5E).copy(alpha = 0.62f * sin(u * PI.toFloat()).coerceAtLeast(0f)),
                    startAngle = if (atkSide < 0f) -86f else 86f,
                    sweepAngle = if (atkSide < 0f) 152f * strikeFactor else -152f * strikeFactor,
                    useCenter = false,
                    topLeft = Offset(cx - sr, cy - sr),
                    size = Size(sr * 2f, sr * 2f),
                    style = Stroke((4.6f * s).coerceAtLeast(2.4f), cap = StrokeCap.Round)
                )
            }

            val bladeCol = if (z.hitFlash > 0f) Color.White else Color(0xFFF43F5E)
            val scythe = fxState.scratchPath
            withTransform({
                rotate(degrees = twistDeg, pivot = Offset(bx, cy))
            }) {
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
                        scythe.reset()
                        scythe.moveTo(bx, cy + side * r * 0.72f)
                        scythe.cubicTo(
                            bx + r * 0.55f, cy + side * r * 1.05f,
                            bx + r * 1.25f, cy + side * r * 0.92f,
                            bx + r * 1.76f, cy + side * r * 0.18f
                        )
                        scythe.lineTo(bx + r * 1.15f, cy + side * r * 0.55f)
                        scythe.close()
                        drawPath(scythe, bladeCol)
                        drawPath(scythe, Color(0xFFFFE4E6), style = Stroke((1.4f * s).coerceAtLeast(1f)))
                    }
                }
                drawRoundRect(darkTone, Offset(bx - r * 0.84f, cy - r * 0.90f), Size(r * 1.64f, r * 1.80f), CornerRadius(r * 0.52f, r * 0.52f))
                drawRoundRect(skinColor, Offset(bx - r * 0.72f, cy - r * 0.78f), Size(r * 1.42f, r * 1.56f), CornerRadius(r * 0.44f, r * 0.44f))
                for (k in -2..1) {
                    drawCircle(Color(0xFFFDE047), r * 0.13f, Offset(bx + k * r * 0.24f, cy))
                }
            }
        }
        null -> Unit
    }

    // Светящиеся глаза босса (кроме визора Разрушителя)
    if (z.bossType != ZombieBossType.DEVASTATOR) {
        val eyeShift = (-0.18f * windFactor + 0.44f * strikeFactor) * r
        for (eIdx in 0..1) {
            val ey = if (eIdx == 0) -r * 0.22f else r * 0.22f
            val ep = Offset(cx + eyeShift + r * 0.52f, cy + ey)
            drawCircle(Color(0xFFFFEA00).copy(alpha = 0.48f), (r * 0.26f).coerceAtLeast(3f), ep)
            drawCircle(Color(0xFFFFEA00), (r * 0.13f).coerceAtLeast(1.8f), ep)
        }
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
        // Быстрые двухслойные трассеры без per-bullet Brush.linearGradient шейдеров
        drawLine(b.color.copy(alpha = 0.36f), p1, p2, thick * 2.4f, StrokeCap.Round)
        drawLine(b.color.copy(alpha = 0.92f), p1, p2, thick, StrokeCap.Round)
        drawCircle(Color.White, (b.radius * s * 0.62f).coerceAtLeast(1.5f), p2)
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
        targetArmSide = hp.missingArmSide,
        intactArmShScreen = Offset(wx(hp.intactArmShoulderX), wy(hp.intactArmShoulderY)),
        intactArmHandScreen = Offset(wx(hp.intactArmHandX), wy(hp.intactArmHandY)),
        weaponDropped = hp.weaponDropped,
        weaponScreenPos = Offset(wx(hp.weaponX), wy(hp.weaponY)),
        weaponAngleDeg = hp.weaponAngle * radToDeg
    )

    // Слой C: Фоновые поедатели (до 3 реальных зомби вокруг корпуса героя, вне центра схватки)
    for (i in finale.feeders.indices) {
        val feeder = finale.feeders[i]
        drawFinaleZombieActorBody(feeder, wx, wy, s, finale.elapsedSec, palette, fxState, drawFarArms = true)
        drawFinaleZombieIkHandsOverlay(feeder, wx, wy, s, palette, nearOnly = true)
    }

    // Слой D: Дальние кисти и корпуса основных участников (A и B)
    val actorA = finale.primaryA
    val actorB = finale.primaryB
    if (actorA != null) {
        drawFinaleZombieActorBody(actorA, wx, wy, s, finale.elapsedSec, palette, fxState, drawFarArms = true)
    }
    if (actorB != null) {
        drawFinaleZombieActorBody(actorB, wx, wy, s, finale.elapsedSec, palette, fxState, drawFarArms = true)
    }

    // Слой E: ЕДИНСТВЕННАЯ оторванная рука в мире (между корпусами и ближними пальцами!)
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

    // Слой F: Ближние предплечья и сжимающие пальцы/когти основных участников ПОВЕРХ руки!
    if (actorA != null) {
        drawFinaleZombieIkHandsOverlay(actorA, wx, wy, s, palette, nearOnly = true)
    }
    if (actorB != null) {
        drawFinaleZombieIkHandsOverlay(actorB, wx, wy, s, palette, nearOnly = true)
    }

    // Слой G: Ограниченные капли/брызги на отрыве и срыве хвата (до 28 структур без аллокаций)
    for (i in finale.droplets.indices) {
        val d = finale.droplets[i]
        if (!d.active || d.life <= 0f) continue
        val a = (d.life / d.maxLife.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
        val pr = (d.radius * s * (0.45f + 0.55f * a)).coerceAtLeast(1.3f)
        drawCircle(d.color.copy(alpha = a * 0.92f), pr, Offset(wx(d.x), wy(d.y)))
    }
}

private fun finaleZombieBaseColor(snap: FinaleZombieSnapshot, palette: ZombieArenaPalette): Color = when {
    snap.bossType != null -> snap.bossType.accentColor
    snap.kind == ZombieKind.SHAMBLER -> palette.walkerColor
    snap.kind == ZombieKind.RUNNER -> palette.runnerColor
    snap.kind == ZombieKind.BLOATER -> Color(0xFF4ADE80)
    snap.kind == ZombieKind.SPITTER -> palette.spitterColor
    snap.kind == ZombieKind.RIOT_SHIELD -> Color(0xFF64748B)
    snap.kind == ZombieKind.STALKER -> Color(0xFF38BDF8)
    else -> Color(0xFFA855F7)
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
    val baseColor = finaleZombieBaseColor(snap, palette)
    val skinColor = if (snap.cryoTimer > 0f) lerp(baseColor, Color(0xFF7DD3FC), 0.58f) else lerp(baseColor, Color(0xFF1F2937), 0.25f)
    val darkTone = lerp(baseColor, Color(0xFF090D12), 0.68f)
    val deg = actor.angle * (180f / PI.toFloat())

    // Тень следует за отклоном корпуса
    val cosA = cos(actor.angle)
    val sinA = sin(actor.angle)
    val shadowOffX = (actor.bodyOffX * cosA - actor.bodyOffY * sinA) * r
    val shadowOffY = (actor.bodyOffX * sinA + actor.bodyOffY * cosA) * r
    drawCircle(Color.Black.copy(alpha = 0.46f), r * 1.12f, Offset(cx + shadowOffX + 2.8f * s, cy + shadowOffY + 4.0f * s))

    // Дальние IK-руки рисуются ПОД корпусом и рукой-добычей
    if (drawFarArms) {
        drawFinaleZombieIkHandsOverlay(actor, wx, wy, s, palette, nearOnly = false)
    }

    // Элитный ободок (если враг был элитным)
    if (snap.isElite) {
        drawCircle(snap.eliteMod.rimColor.copy(alpha = 0.18f), r * 1.28f, Offset(cx, cy))
        drawCircle(snap.eliteMod.rimColor.copy(alpha = 0.72f), r * 1.28f, Offset(cx, cy), style = Stroke((1.8f * s).coerceAtLeast(1.2f)))
    }

    val bossType = snap.bossType
    if (bossType != null) {
        // Используем переиспользуемый слот босса и существующую геометрию drawBossBody без аллокаций на кадр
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
            // Упирающиеся ноги босса
            drawFinaleBracedBoots(cx, cy, r, actor.stepBrace, darkTone)
            drawBossBody(
                z = scratch,
                cx = cx + actor.bodyOffX * r * 0.6f,
                cy = cy + actor.bodyOffY * r * 0.6f,
                r = r,
                s = s,
                elapsedSec = elapsedSec,
                skinColor = skinColor,
                baseColor = baseColor,
                darkTone = darkTone,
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

        // 1. Видимые шаги с упором (нога уходит назад при рывке, вперёд при скольжении!)
        drawFinaleBracedBoots(cx, cy, r, actor.stepBrace, darkTone)

        // 2. Свободные (не занятые IK) руки рисуются через базовую геометрию зомби
        val armW = (r * 0.27f).coerceAtLeast(2.2f)
        val sway = sin(actor.walkPhase) * 0.22f
        if (!actor.leftArmIk.active) {
            val sh = Offset(bx + 0.05f * r, by - 0.68f * r)
            val el = Offset(cx + (0.58f - sway * 0.4f) * r, cy - 0.84f * r)
            val ha = Offset(cx + (1.12f - sway) * r, cy - 0.56f * r)
            drawLine(darkTone, sh, el, armW + 1.5f * s, StrokeCap.Round)
            drawLine(skinColor, sh, el, armW, StrokeCap.Round)
            drawLine(darkTone, el, ha, armW * 0.92f + 1.2f * s, StrokeCap.Round)
            drawLine(skinColor, el, ha, armW * 0.88f, StrokeCap.Round)
        }
        if (!actor.rightArmIk.active) {
            val sh = Offset(bx + 0.05f * r, by + 0.68f * r)
            val el = Offset(cx + (0.58f + sway * 0.4f) * r, cy + 0.84f * r)
            val ha = Offset(cx + (1.12f + sway) * r, cy + 0.56f * r)
            drawLine(darkTone, sh, el, armW + 1.5f * s, StrokeCap.Round)
            drawLine(skinColor, sh, el, armW, StrokeCap.Round)
            drawLine(darkTone, el, ha, armW * 0.92f + 1.2f * s, StrokeCap.Round)
            drawLine(skinColor, el, ha, armW * 0.88f, StrokeCap.Round)
        }

        // 3. Скручивающийся корпус (плечи наклоняются по натяжению рывка!)
        withTransform({
            rotate(degrees = actor.torsoTwistDeg, pivot = Offset(bx, by))
        }) {
            drawRoundRect(
                color = darkTone,
                topLeft = Offset(bx - r * 0.66f, by - r * 0.96f),
                size = Size(r * 1.26f, r * 1.92f),
                cornerRadius = CornerRadius(r * 0.56f, r * 0.56f)
            )
            drawRoundRect(
                color = skinColor,
                topLeft = Offset(bx - r * 0.56f, by - r * 0.84f),
                size = Size(r * 1.06f, r * 1.68f),
                cornerRadius = CornerRadius(r * 0.48f, r * 0.48f)
            )
            drawLine(
                color = darkTone.copy(alpha = 0.72f),
                start = Offset(bx - r * 0.44f, by),
                end = Offset(bx + r * 0.16f, by),
                strokeWidth = (2.2f * s).coerceAtLeast(1.2f),
                cap = StrokeCap.Round
            )
            when (snap.kind) {
                ZombieKind.RUNNER -> {
                    drawLine(Color(0xFFFDE047), Offset(bx - r * 0.35f, by - r * 0.45f), Offset(bx + r * 0.25f, by - r * 0.22f), (2f * s).coerceAtLeast(1.2f), StrokeCap.Round)
                    drawLine(Color(0xFFFDE047), Offset(bx - r * 0.35f, by + r * 0.45f), Offset(bx + r * 0.25f, by + r * 0.22f), (2f * s).coerceAtLeast(1.2f), StrokeCap.Round)
                }
                ZombieKind.BLOATER -> {
                    val sacPulse = 0.92f + 0.14f * sin(elapsedSec * 7f)
                    drawCircle(Color(0xFFA3E635).copy(alpha = 0.45f), r * 0.56f * sacPulse, Offset(bx - r * 0.26f, by - r * 0.48f))
                    drawCircle(Color(0xFFBEF264), r * 0.35f * sacPulse, Offset(bx - r * 0.26f, by - r * 0.48f))
                    drawCircle(Color(0xFFA3E635).copy(alpha = 0.45f), r * 0.52f * sacPulse, Offset(bx - r * 0.22f, by + r * 0.48f))
                    drawCircle(Color(0xFFBEF264), r * 0.33f * sacPulse, Offset(bx - r * 0.22f, by + r * 0.48f))
                }
                else -> Unit
            }
        }

        // 4. Щит Бронезомби (при перетягивании отталкивает соперника левой стороной, освобождая правую руку!)
        if (snap.kind == ZombieKind.RIOT_SHIELD) {
            val sxPos = bx + (0.52f + actor.shieldOffX) * r
            val syShift = -r * 0.58f
            drawRoundRect(Color(0xFF1E293B), Offset(sxPos, by + syShift - r * 0.52f), Size(r * 0.42f, r * 1.16f), CornerRadius(4f * s, 4f * s))
            drawRoundRect(Color(0xFF94A3B8), Offset(sxPos + r * 0.06f, by + syShift - r * 0.45f), Size(r * 0.30f, r * 1.02f), CornerRadius(3f * s, 3f * s))
            drawLine(Color(0xFF38BDF8), Offset(sxPos + r * 0.20f, by + syShift - r * 0.20f), Offset(sxPos + r * 0.20f, by + syShift + r * 0.20f), (1.6f * s).coerceAtLeast(1f))
        }

        // 5. Голова с поворотом взгляда (headYawDeg) и раскрытием пасти при укусе (jawOpen)
        val hx = cx + (actor.bodyOffX * 0.5f + actor.headOffX) * r
        val hy = cy + (actor.bodyOffY * 0.5f + actor.headOffY) * r
        val headR = r * 0.54f
        withTransform({
            if (abs(actor.headYawDeg) > 0.5f) rotate(degrees = actor.headYawDeg, pivot = Offset(hx, hy))
        }) {
            if (actor.jawOpen > 0.12f) {
                val jawR = headR * (0.44f + 0.34f * actor.jawOpen)
                drawCircle(Color(0xFF450A0A), jawR, Offset(hx + r * 0.34f, hy))
                drawCircle(Color(0xFFDC2626), jawR * 0.62f, Offset(hx + r * 0.38f, hy))
            }
            drawCircle(darkTone, headR * 1.12f, Offset(hx, hy))
            drawCircle(lerp(skinColor, Color.White, 0.12f), headR, Offset(hx + r * 0.02f, hy))
            val eyeCol = when (snap.kind) {
                ZombieKind.SPITTER, ZombieKind.BLOATER -> Color(0xFFD9F99D)
                ZombieKind.STALKER -> Color(0xFF38BDF8)
                ZombieKind.NECRO_SPAWNER -> Color(0xFFE879F9)
                else -> Color(0xFFFF2A55)
            }
            for (eIdx in 0..1) {
                val ey = if (eIdx == 0) -r * 0.20f else r * 0.20f
                val ePos = Offset(hx + r * 0.32f, hy + ey)
                drawCircle(eyeCol.copy(alpha = 0.42f), (r * 0.24f).coerceAtLeast(2.2f), ePos)
                drawCircle(eyeCol, (r * 0.13f).coerceAtLeast(1.4f), ePos)
            }
        }
    }
}

private fun DrawScope.drawFinaleBracedBoots(
    cx: Float,
    cy: Float,
    r: Float,
    stepBrace: Float,
    darkTone: Color
) {
    val bootCol = lerp(darkTone, Color.Black, 0.45f)
    val frontShift = r * (0.34f + 0.42f * stepBrace)
    val backShift = r * (-0.34f + 0.26f * stepBrace)
    drawRoundRect(
        color = bootCol,
        topLeft = Offset(cx + frontShift - r * 0.24f, cy - r * 0.68f),
        size = Size(r * 0.56f, r * 0.32f),
        cornerRadius = CornerRadius(r * 0.12f, r * 0.12f)
    )
    drawRoundRect(
        color = bootCol,
        topLeft = Offset(cx + backShift - r * 0.24f, cy + r * 0.36f),
        size = Size(r * 0.56f, r * 0.32f),
        cornerRadius = CornerRadius(r * 0.12f, r * 0.12f)
    )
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
    val baseColor = finaleZombieBaseColor(snap, palette)
    val skinColor = if (snap.cryoTimer > 0f) lerp(baseColor, Color(0xFF7DD3FC), 0.58f) else lerp(baseColor, Color(0xFF1F2937), 0.22f)
    val darkTone = lerp(baseColor, Color(0xFF090D12), 0.68f)
    val armW = (r * (if (snap.isBoss) 0.26f else 0.29f)).coerceAtLeast(2.4f)
    val clawCol = if (snap.kind == ZombieKind.STALKER) Color(0xFF7DD3FC) else Color(0xFF991B1B)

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
