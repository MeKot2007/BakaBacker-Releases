package com.myplayer.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// ==================== Тактический фон хаба (SAS 4 атмосфера) ====================

@Composable
internal fun ZombieTacticalBackdrop(
    location: ZombieLocation,
    accent: Color,
    palette: ZombieArenaPalette,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        // Глубокий градиент с атмосферным оттенком выбранной локации
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    lerp(palette.screenBg, location.floorPrimary, 0.45f),
                    palette.screenBg,
                    lerp(palette.screenBg, Color.Black, 0.35f)
                )
            )
        )

        // Верхне-правое и нижне-левое свечение
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(location.accentColor.copy(alpha = 0.14f), Color.Transparent),
                center = Offset(w * 0.82f, h * 0.18f),
                radius = min(w, h) * 0.72f
            ),
            radius = min(w, h) * 0.72f,
            center = Offset(w * 0.82f, h * 0.18f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.09f), Color.Transparent),
                center = Offset(w * 0.16f, h * 0.84f),
                radius = min(w, h) * 0.65f
            ),
            radius = min(w, h) * 0.65f,
            center = Offset(w * 0.16f, h * 0.84f)
        )

        // Тонкая тактическая микро-сетка
        val step = 34.dp.toPx().coerceAtLeast(18f)
        val gridCol = Color.White.copy(alpha = 0.032f)
        var x = 0f
        while (x < w) {
            drawLine(gridCol, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
            x += step
        }
        var y = 0f
        while (y < h) {
            drawLine(gridCol, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
            y += step
        }

        // Тонкие радарные дуги на фоне
        val radCenter = Offset(w * 0.78f, h * 0.56f)
        val baseR = min(w, h) * 0.24f
        for (k in 1..3) {
            drawCircle(
                color = location.accentColor.copy(alpha = 0.055f / k),
                radius = baseR * k,
                center = radCenter,
                style = Stroke(width = 1.2f)
            )
        }
    }
}

// ==================== Стеклянно-тактическая карточка с уголками ====================

@Composable
internal fun TacticalCard(
    accent: Color,
    palette: ZombieArenaPalette,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    cornerRadius: Dp = 12.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val bgTop = if (highlighted) {
        lerp(palette.cardBg, accent, 0.16f)
    } else {
        lerp(palette.cardBg, Color(0xFF1A2233), 0.35f)
    }
    val bgBot = if (highlighted) {
        lerp(palette.barBg, accent, 0.07f)
    } else {
        palette.barBg.copy(alpha = 0.94f)
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(bgTop, bgBot)))
            .border(
                width = if (highlighted) 1.4.dp else 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        if (highlighted) accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.13f),
                        if (highlighted) accent.copy(alpha = 0.35f) else palette.borderColor.copy(alpha = 0.16f)
                    )
                ),
                shape = shape
            )
    ) {
        // Едва заметные техно-уголки (SAS 4 HUD aesthetic)
        Canvas(modifier = Modifier.matchParentSize()) {
            val tick = 9.dp.toPx()
            val stroke = 1.6.dp.toPx()
            val c = if (highlighted) accent.copy(alpha = 0.92f) else accent.copy(alpha = 0.34f)
            val pad = 2.dp.toPx()
            // Top-left
            drawLine(c, Offset(pad, pad + tick), Offset(pad, pad), stroke, StrokeCap.Square)
            drawLine(c, Offset(pad, pad), Offset(pad + tick, pad), stroke, StrokeCap.Square)
            // Bottom-right
            drawLine(c, Offset(size.width - pad - tick, size.height - pad), Offset(size.width - pad, size.height - pad), stroke, StrokeCap.Square)
            drawLine(c, Offset(size.width - pad, size.height - pad - tick), Offset(size.width - pad, size.height - pad), stroke, StrokeCap.Square)
        }
        content()
    }
}

// ==================== Портреты классов (3/4 SAS 4) и верхние силуэты оперативников ====================

private val operativeScratchPathTl: ThreadLocal<Path> = ThreadLocal.withInitial { Path() }

private data class OperativePalette(
    val ink: Color,
    val armorDark: Color,
    val armorMid: Color,
    val armorLight: Color,
    val trim: Color,
    val accent: Color,
    val visorGlow: Color,
    val underSuit: Color
)

private fun operativePaletteFor(cls: ZombieClass): OperativePalette = when (cls) {
    ZombieClass.ASSAULT -> OperativePalette(
        ink = Color(0xFF050609),
        armorDark = Color(0xFF10131A),
        armorMid = Color(0xFF1D222D),
        armorLight = Color(0xFF333B4B),
        trim = Color(0xFF4F5A6E),
        accent = Color(0xFFFF2442),
        visorGlow = Color(0xFFFF526B),
        underSuit = Color(0xFF0B0D13)
    )
    ZombieClass.MEDIC -> OperativePalette(
        ink = Color(0xFF05080B),
        armorDark = Color(0xFF10161B),
        armorMid = Color(0xFF1C242B),
        armorLight = Color(0xFF313E47),
        trim = Color(0xFF4C5E6B),
        accent = Color(0xFF2EE59D),
        visorGlow = Color(0xFF54FFB8),
        underSuit = Color(0xFF0B1014)
    )
    ZombieClass.HEAVY -> OperativePalette(
        ink = Color(0xFF060608),
        armorDark = Color(0xFF121418),
        armorMid = Color(0xFF20232B),
        armorLight = Color(0xFF373C48),
        trim = Color(0xFF555C6D),
        accent = Color(0xFFFFD60A),
        visorGlow = Color(0xFFFFF066),
        underSuit = Color(0xFF0C0E12)
    )
}

private inline fun DrawScope.drawPoly(
    fill: Color,
    stroke: Color? = null,
    strokeWidth: Float = 0f,
    build: Path.() -> Unit
) {
    val p = operativeScratchPathTl.get() ?: Path().also { operativeScratchPathTl.set(it) }
    p.reset()
    p.build()
    p.close()
    drawPath(p, fill)
    if (stroke != null && strokeWidth > 0f) {
        drawPath(p, stroke, style = Stroke(width = strokeWidth, join = StrokeJoin.Miter))
    }
}

private inline fun DrawScope.drawPolyBrush(
    brush: Brush,
    stroke: Color? = null,
    strokeWidth: Float = 0f,
    build: Path.() -> Unit
) {
    val p = operativeScratchPathTl.get() ?: Path().also { operativeScratchPathTl.set(it) }
    p.reset()
    p.build()
    p.close()
    drawPath(p, brush)
    if (stroke != null && strokeWidth > 0f) {
        drawPath(p, stroke, style = Stroke(width = strokeWidth, join = StrokeJoin.Miter))
    }
}

@Composable
internal fun ZombieOperativeShowcase(
    cls: ZombieClass,
    weapon: ZombieWeaponDef?,
    weaponTier: ZombieItemTier = ZombieItemTier.STANDARD,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 2f || h <= 2f) return@Canvas
        drawOperativePortraitBust(
            cls = cls,
            weapon = weapon,
            weaponTier = weaponTier,
            compactAvatar = false
        )
    }
}

@Composable
internal fun ZombieOperativeAvatar(
    cls: ZombieClass,
    weapon: ZombieWeaponDef?,
    weaponTier: ZombieItemTier = ZombieItemTier.STANDARD,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 2f || h <= 2f) return@Canvas
        drawOperativePortraitBust(
            cls = cls,
            weapon = weapon,
            weaponTier = weaponTier,
            compactAvatar = true
        )
    }
}

/**
 * Детализированный 2D-портрет оперативника в 3/4.
 * Вся геометрия в нормализованных координатах [0..1] относительно квадратной рамки — чёткий на любом DPI.
 */
internal fun DrawScope.drawOperativePortraitBust(
    cls: ZombieClass,
    weapon: ZombieWeaponDef?,
    weaponTier: ZombieItemTier,
    compactAvatar: Boolean
) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val pal = operativePaletteFor(cls)
    val inkW = (u * (if (compactAvatar) 0.022f else 0.015f)).coerceAtLeast(1.1f)
    val thinW = (u * 0.008f).coerceAtLeast(0.8f)

    // 1. Атмосферный тёмный тактический фон + контровой свет класса
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                lerp(Color(0xFF0A101A), pal.accent, 0.08f),
                Color(0xFF0D1420),
                lerp(Color(0xFF070B12), pal.accent, 0.14f)
            )
        )
    )
    // Диагональные тактические полосы на фоне
    val stripeCol = pal.accent.copy(alpha = 0.06f)
    for (i in 0..3) {
        val sx = w * (0.06f + i * 0.24f)
        drawLine(
            color = stripeCol,
            start = Offset(sx, h),
            end = Offset(sx + w * 0.36f, 0f),
            strokeWidth = u * 0.045f
        )
    }
    // Контровое свечение за плечами и шлемом
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                pal.accent.copy(alpha = if (compactAvatar) 0.34f else 0.30f),
                pal.accent.copy(alpha = 0.08f),
                Color.Transparent
            ),
            center = Offset(w * 0.48f, h * 0.42f),
            radius = u * 0.62f
        ),
        radius = u * 0.62f,
        center = Offset(w * 0.48f, h * 0.42f)
    )
    // Тонкая радарная дуга позади бойца (только в большой витрине)
    if (!compactAvatar) {
        drawCircle(
            color = pal.accent.copy(alpha = 0.16f),
            radius = u * 0.41f,
            center = Offset(w * 0.50f, h * 0.46f),
            style = Stroke(width = thinW, pathEffect = PathEffect.dashPathEffect(floatArrayOf(u * 0.06f, u * 0.04f)))
        )
    }

    // Приближение в компактной аватарке, чтобы шлем, оптика и наплечники читались на 44..64 dp
    val scale = if (compactAvatar) 1.24f else 1.0f
    val shiftY = if (compactAvatar) h * 0.08f else 0f
    withTransform({
        translate(left = w * 0.5f * (1f - scale), top = h * 0.44f * (1f - scale) + shiftY)
        scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
    }) {
        fun px(nx: Float) = w * nx
        fun py(ny: Float) = h * ny

        when (cls) {
            ZombieClass.ASSAULT -> drawAssaultPortraitLayers(pal, weapon, weaponTier, u, inkW, thinW, ::px, ::py)
            ZombieClass.MEDIC -> drawMedicPortraitLayers(pal, weapon, weaponTier, u, inkW, thinW, ::px, ::py)
            ZombieClass.HEAVY -> drawHeavyPortraitLayers(pal, weapon, weaponTier, u, inkW, thinW, ::px, ::py)
        }
    }

    // Нижняя виньетка (для контраста бейджа LV.X) и искры/пыль на переднем плане
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to Color.Transparent,
                0.68f to Color.Transparent,
                1.0f to Color(0xCC06090F)
            )
        )
    )
    if (!compactAvatar) {
        drawCircle(pal.accent.copy(alpha = 0.55f), u * 0.010f, Offset(w * 0.16f, h * 0.24f))
        drawCircle(Color.White.copy(alpha = 0.45f), u * 0.007f, Offset(w * 0.84f, h * 0.19f))
        drawCircle(pal.accent.copy(alpha = 0.42f), u * 0.009f, Offset(w * 0.88f, h * 0.62f))
        // Индикатор редкости оружия — тонкая полоска сверху
        if (weaponTier != ZombieItemTier.STANDARD) {
            drawLine(
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, weaponTier.color.copy(alpha = 0.85f), Color.Transparent)
                ),
                start = Offset(w * 0.14f, h * 0.025f),
                end = Offset(w * 0.86f, h * 0.025f),
                strokeWidth = (u * 0.016f).coerceAtLeast(1.5f),
                cap = StrokeCap.Round
            )
        }
    }
}

private fun DrawScope.drawAssaultPortraitLayers(
    pal: OperativePalette,
    weapon: ZombieWeaponDef?,
    weaponTier: ZombieItemTier,
    u: Float,
    inkW: Float,
    thinW: Float,
    px: (Float) -> Float,
    py: (Float) -> Float
) {
    // 1. Радиоантенна за левым плечом + компактный штурмовой ранец
    drawLine(
        color = pal.ink,
        start = Offset(px(0.24f), py(0.58f)),
        end = Offset(px(0.14f), py(0.08f)),
        strokeWidth = (u * 0.024f).coerceAtLeast(1.8f),
        cap = StrokeCap.Round
    )
    drawLine(
        color = Color(0xFF64748B),
        start = Offset(px(0.24f), py(0.58f)),
        end = Offset(px(0.14f), py(0.08f)),
        strokeWidth = (u * 0.011f).coerceAtLeast(1f),
        cap = StrokeCap.Round
    )
    drawCircle(pal.accent, u * 0.015f, Offset(px(0.14f), py(0.08f)))

    drawPoly(pal.armorDark, pal.ink, inkW) {
        moveTo(px(0.18f), py(0.49f))
        lineTo(px(0.32f), py(0.46f))
        lineTo(px(0.30f), py(0.76f))
        lineTo(px(0.14f), py(0.72f))
    }

    // 2. Торс и угловатый плитоносец (3/4 разворот с тенью на правой стороне)
    drawPolyBrush(
        Brush.linearGradient(listOf(pal.armorLight, pal.armorMid, pal.armorDark), Offset(px(0.16f), py(0.50f)), Offset(px(0.86f), py(1.00f))),
        stroke = pal.ink,
        strokeWidth = inkW
    ) {
        moveTo(px(0.15f), py(0.65f))
        lineTo(px(0.29f), py(0.52f))
        lineTo(px(0.70f), py(0.52f))
        lineTo(px(0.86f), py(0.64f))
        lineTo(px(0.92f), py(1.02f))
        lineTo(px(0.08f), py(1.02f))
    }
    // Сел-шейд теневая плоскость на правой стороне торса
    drawPoly(Color(0x55060910)) {
        moveTo(px(0.56f), py(0.53f))
        lineTo(px(0.70f), py(0.52f))
        lineTo(px(0.86f), py(0.64f))
        lineTo(px(0.92f), py(1.02f))
        lineTo(px(0.58f), py(1.02f))
    }

    // Левый угловатый наплечник (сверху блик, внизу тень, двойной оранжевый шеврон)
    drawPolyBrush(
        Brush.linearGradient(listOf(pal.trim, pal.armorMid, pal.armorDark), Offset(px(0.10f), py(0.54f)), Offset(px(0.35f), py(0.86f))),
        stroke = pal.ink,
        strokeWidth = inkW
    ) {
        moveTo(px(0.11f), py(0.66f))
        lineTo(px(0.24f), py(0.53f))
        lineTo(px(0.36f), py(0.59f))
        lineTo(px(0.32f), py(0.82f))
        lineTo(px(0.10f), py(0.86f))
    }
    // Яркие алые шевроны и боевой кант на чёрном наплечнике
    drawLine(pal.accent, Offset(px(0.145f), py(0.675f)), Offset(px(0.285f), py(0.615f)), (u * 0.032f).coerceAtLeast(1.9f), StrokeCap.Butt)
    drawLine(pal.visorGlow, Offset(px(0.145f), py(0.748f)), Offset(px(0.285f), py(0.688f)), (u * 0.022f).coerceAtLeast(1.4f), StrokeCap.Butt)
    drawLine(pal.accent.copy(alpha = 0.92f), Offset(px(0.12f), py(0.66f)), Offset(px(0.24f), py(0.54f)), thinW * 1.7f, StrokeCap.Round)

    // Правый наплечник в 3/4 с алой полосой
    drawPoly(pal.armorMid, pal.ink, inkW) {
        moveTo(px(0.68f), py(0.55f))
        lineTo(px(0.84f), py(0.61f))
        lineTo(px(0.88f), py(0.82f))
        lineTo(px(0.72f), py(0.80f))
    }
    drawLine(pal.accent, Offset(px(0.73f), py(0.66f)), Offset(px(0.84f), py(0.69f)), (u * 0.024f).coerceAtLeast(1.5f), StrokeCap.Butt)

    // Плитоносец (глубокий матовый чёрный MOLLE-жилет с алыми стропами и акцентами)
    drawPoly(Color(0xFF12151C), pal.ink, inkW) {
        moveTo(px(0.34f), py(0.58f))
        lineTo(px(0.67f), py(0.58f))
        lineTo(px(0.71f), py(0.96f))
        lineTo(px(0.31f), py(0.96f))
    }
    drawLine(pal.accent.copy(alpha = 0.85f), Offset(px(0.35f), py(0.60f)), Offset(px(0.66f), py(0.60f)), thinW * 1.4f)
    drawPoly(Color(0xFF232936), pal.ink, thinW) {
        moveTo(px(0.33f), py(0.51f)); lineTo(px(0.41f), py(0.51f)); lineTo(px(0.43f), py(0.69f)); lineTo(px(0.34f), py(0.69f))
    }
    drawPoly(Color(0xFF232936), pal.ink, thinW) {
        moveTo(px(0.60f), py(0.51f)); lineTo(px(0.68f), py(0.51f)); lineTo(px(0.67f), py(0.69f)); lineTo(px(0.59f), py(0.69f))
    }
    // Пряжки на лямках (алый акцент) и блок тангенты рации
    drawRoundRect(pal.accent, Offset(px(0.35f), py(0.60f)), Size(px(0.06f), py(0.055f)), CornerRadius(u * 0.008f, u * 0.008f))
    drawRoundRect(pal.ink, Offset(px(0.605f), py(0.59f)), Size(px(0.068f), py(0.075f)), CornerRadius(u * 0.01f, u * 0.01f))
    drawRoundRect(Color(0xFF2B3240), Offset(px(0.615f), py(0.60f)), Size(px(0.048f), py(0.055f)), CornerRadius(u * 0.006f, u * 0.006f))
    drawCircle(pal.accent, u * 0.011f, Offset(px(0.639f), py(0.625f)))
    // 3 тактических подсумка
    for (k in 0..2) {
        val mx = 0.35f + k * 0.11f
        drawRoundRect(Color(0xFF252B37), Offset(px(mx), py(0.72f)), Size(px(0.092f), py(0.16f)), CornerRadius(u * 0.012f, u * 0.012f))
        drawRoundRect(pal.ink, Offset(px(mx), py(0.72f)), Size(px(0.092f), py(0.16f)), CornerRadius(u * 0.012f, u * 0.012f), style = Stroke(thinW))
        drawLine(pal.accent.copy(alpha = 0.95f), Offset(px(mx + 0.015f), py(0.76f)), Offset(px(mx + 0.075f), py(0.76f)), thinW * 1.6f)
    }

    // 3. Тактический шарф-шемаг с диагональными складками на шее
    drawPoly(Color(0xFF1F2937), pal.ink, inkW) {
        moveTo(px(0.35f), py(0.55f))
        lineTo(px(0.41f), py(0.44f))
        lineTo(px(0.62f), py(0.44f))
        lineTo(px(0.67f), py(0.55f))
        lineTo(px(0.53f), py(0.62f))
    }
    drawLine(Color(0xFF475569), Offset(px(0.39f), py(0.52f)), Offset(px(0.62f), py(0.50f)), thinW * 1.2f, StrokeCap.Round)
    drawLine(Color(0xFF334155), Offset(px(0.42f), py(0.56f)), Offset(px(0.60f), py(0.54f)), thinW * 1.1f, StrokeCap.Round)

    // 4. Голова в 3/4: скошенная баллистическая полумаска + шлем Ops-Core FAST + гарнитура + агрессивные очки
    drawPolyBrush(
        Brush.linearGradient(listOf(Color(0xFF283444), Color(0xFF141B24)), Offset(px(0.39f), py(0.36f)), Offset(px(0.66f), py(0.52f))),
        stroke = pal.ink,
        strokeWidth = inkW
    ) {
        moveTo(px(0.38f), py(0.36f))
        lineTo(px(0.64f), py(0.35f))
        lineTo(px(0.67f), py(0.43f))
        lineTo(px(0.62f), py(0.50f))
        lineTo(px(0.51f), py(0.53f))
        lineTo(px(0.41f), py(0.47f))
    }
    // Ребристая решётка маски на скуле/подбородке
    drawPoly(Color(0xFF0E141D), pal.ink, thinW * 0.8f) {
        moveTo(px(0.50f), py(0.39f))
        lineTo(px(0.63f), py(0.39f))
        lineTo(px(0.62f), py(0.485f))
        lineTo(px(0.52f), py(0.495f))
    }
    for (rIdx in 0..2) {
        val ry = 0.415f + rIdx * 0.025f
        drawLine(Color(0xFF64748B), Offset(px(0.52f), py(ry)), Offset(px(0.61f), py(ry - 0.005f)), thinW * 1.1f, StrokeCap.Round)
    }

    // Купол шлема Ops-Core FAST (матовый чёрный с алой тактической полосой)
    drawPolyBrush(
        Brush.linearGradient(listOf(pal.armorLight, pal.armorMid, pal.armorDark), Offset(px(0.33f), py(0.13f)), Offset(px(0.69f), py(0.35f))),
        stroke = pal.ink,
        strokeWidth = inkW
    ) {
        moveTo(px(0.33f), py(0.34f))
        lineTo(px(0.35f), py(0.20f))
        lineTo(px(0.44f), py(0.13f))
        lineTo(px(0.59f), py(0.14f))
        lineTo(px(0.68f), py(0.22f))
        lineTo(px(0.69f), py(0.295f))
        lineTo(px(0.56f), py(0.285f))
        lineTo(px(0.44f), py(0.305f))
        lineTo(px(0.40f), py(0.36f))
    }
    // Верхняя освещённая грань и алый боевой гребень шлема
    drawPoly(Color(0x28FFFFFF)) {
        moveTo(px(0.37f), py(0.21f))
        lineTo(px(0.45f), py(0.145f))
        lineTo(px(0.57f), py(0.155f))
        lineTo(px(0.48f), py(0.23f))
    }
    drawLine(pal.accent, Offset(px(0.39f), py(0.22f)), Offset(px(0.51f), py(0.155f)), (u * 0.024f).coerceAtLeast(1.5f), StrokeCap.Round)
    // Кронштейн ПНВ на лбу + крепёжная пластина
    drawPoly(pal.armorDark, pal.ink, thinW) {
        moveTo(px(0.52f), py(0.17f))
        lineTo(px(0.62f), py(0.18f))
        lineTo(px(0.63f), py(0.265f))
        lineTo(px(0.53f), py(0.255f))
    }
    drawLine(pal.accent, Offset(px(0.545f), py(0.205f)), Offset(px(0.60f), py(0.21f)), thinW * 1.8f)
    // Боковая рельса + активный наушник Peltor (чёрный с алым кольцом) и микрофон
    drawPoly(pal.armorDark, pal.ink, inkW) {
        moveTo(px(0.31f), py(0.305f))
        lineTo(px(0.405f), py(0.305f))
        lineTo(px(0.415f), py(0.425f))
        lineTo(px(0.325f), py(0.415f))
    }
    drawCircle(pal.accent, u * 0.017f, Offset(px(0.365f), py(0.365f)))
    drawLine(pal.ink, Offset(px(0.38f), py(0.405f)), Offset(px(0.51f), py(0.455f)), (u * 0.016f).coerceAtLeast(1.2f), StrokeCap.Round)
    drawCircle(pal.armorLight, u * 0.014f, Offset(px(0.52f), py(0.455f)))

    // Агрессивно скошенные двойные тактические очки (прищур к переносице — суровый боевой взгляд!)
    drawPoly(pal.ink) {
        moveTo(px(0.42f), py(0.285f))
        lineTo(px(0.56f), py(0.305f))
        lineTo(px(0.68f), py(0.275f))
        lineTo(px(0.685f), py(0.365f))
        lineTo(px(0.58f), py(0.385f))
        lineTo(px(0.555f), py(0.355f))
        lineTo(px(0.525f), py(0.385f))
        lineTo(px(0.425f), py(0.37f))
    }
    drawPolyBrush(
        Brush.linearGradient(listOf(Color(0xFFFF8FA3), pal.accent, Color(0xFF8A0E22)), Offset(px(0.43f), py(0.30f)), Offset(px(0.54f), py(0.37f)))
    ) {
        moveTo(px(0.438f), py(0.302f))
        lineTo(px(0.545f), py(0.316f))
        lineTo(px(0.538f), py(0.368f))
        lineTo(px(0.442f), py(0.356f))
    }
    drawPolyBrush(
        Brush.linearGradient(listOf(Color(0xFFFF8FA3), pal.accent, Color(0xFF8A0E22)), Offset(px(0.58f), py(0.29f)), Offset(px(0.67f), py(0.36f)))
    ) {
        moveTo(px(0.578f), py(0.314f))
        lineTo(px(0.668f), py(0.292f))
        lineTo(px(0.668f), py(0.354f))
        lineTo(px(0.584f), py(0.368f))
    }
    drawLine(Color.White.copy(alpha = 0.88f), Offset(px(0.455f), py(0.312f)), Offset(px(0.495f), py(0.348f)), thinW * 1.4f, StrokeCap.Round)
    drawLine(Color.White.copy(alpha = 0.88f), Offset(px(0.598f), py(0.312f)), Offset(px(0.635f), py(0.342f)), thinW * 1.4f, StrokeCap.Round)
    // Контровой оранжевый свет слева
    drawLine(pal.accent.copy(alpha = 0.90f), Offset(px(0.335f), py(0.32f)), Offset(px(0.355f), py(0.20f)), thinW * 1.7f, StrokeCap.Round)

    // 5. Детализированный штурмовой карабин (ствольная коробка, коллиматор, цевьё, тактическая перчатка)
    if (weapon != null) {
        drawPoly(Color(0xFF161E29), pal.ink, inkW) {
            moveTo(px(0.20f), py(1.01f))
            lineTo(px(0.84f), py(0.73f))
            lineTo(px(0.90f), py(0.82f))
            lineTo(px(0.44f), py(1.02f))
        }
        // Верхняя планка Пикатинни и коллиматорный прицел на стволе
        drawPoly(Color(0xFF283444), pal.ink, thinW) {
            moveTo(px(0.48f), py(0.885f))
            lineTo(px(0.60f), py(0.83f))
            lineTo(px(0.57f), py(0.785f))
            lineTo(px(0.45f), py(0.84f))
        }
        drawLine(weapon.tracerColor.copy(alpha = 0.92f), Offset(px(0.64f), py(0.855f)), Offset(px(0.83f), py(0.775f)), thinW * 1.9f, StrokeCap.Round)
        // Рука в перчатке на цевье
        drawPoly(Color(0xFF334155), pal.ink, thinW) {
            moveTo(px(0.66f), py(0.84f))
            lineTo(px(0.75f), py(0.80f))
            lineTo(px(0.79f), py(0.89f))
            lineTo(px(0.70f), py(0.93f))
        }
        if (weaponTier != ZombieItemTier.STANDARD) {
            drawCircle(weaponTier.color, u * 0.015f, Offset(px(0.85f), py(0.76f)))
        }
    } else {
        // Без оружия: сжатая тактическая перчатка-кулак
        drawRoundRect(Color(0xFF2B3444), Offset(px(0.63f), py(0.78f)), Size(px(0.18f), py(0.16f)), CornerRadius(u * 0.03f, u * 0.03f))
        drawRoundRect(pal.ink, Offset(px(0.63f), py(0.78f)), Size(px(0.18f), py(0.16f)), CornerRadius(u * 0.03f, u * 0.03f), style = Stroke(inkW))
        drawLine(pal.accent, Offset(px(0.65f), py(0.83f)), Offset(px(0.79f), py(0.83f)), thinW * 1.8f, StrokeCap.Round)
    }
}

private fun DrawScope.drawMedicPortraitLayers(
    pal: OperativePalette,
    weapon: ZombieWeaponDef?,
    weaponTier: ZombieItemTier,
    u: Float,
    inkW: Float,
    thinW: Float,
    px: (Float) -> Float,
    py: (Float) -> Float
) {
    // 1. Парные био-капсулы с крепежом за плечами
    drawRoundRect(pal.armorDark, Offset(px(0.15f), py(0.33f)), Size(px(0.11f), py(0.27f)), CornerRadius(u * 0.035f, u * 0.035f))
    drawRoundRect(pal.accent.copy(alpha = 0.80f), Offset(px(0.175f), py(0.37f)), Size(px(0.06f), py(0.16f)), CornerRadius(u * 0.02f, u * 0.02f))
    drawLine(Color.White.copy(alpha = 0.7f), Offset(px(0.19f), py(0.385f)), Offset(px(0.19f), py(0.51f)), thinW, StrokeCap.Round)
    drawRoundRect(pal.ink, Offset(px(0.15f), py(0.33f)), Size(px(0.11f), py(0.27f)), CornerRadius(u * 0.035f, u * 0.035f), style = Stroke(inkW))

    drawRoundRect(pal.armorDark, Offset(px(0.74f), py(0.37f)), Size(px(0.10f), py(0.23f)), CornerRadius(u * 0.032f, u * 0.032f))
    drawRoundRect(pal.accent.copy(alpha = 0.65f), Offset(px(0.765f), py(0.405f)), Size(px(0.05f), py(0.13f)), CornerRadius(u * 0.018f, u * 0.018f))
    drawRoundRect(pal.ink, Offset(px(0.74f), py(0.37f)), Size(px(0.10f), py(0.23f)), CornerRadius(u * 0.032f, u * 0.032f), style = Stroke(inkW))

    // 2. Тёмный герметичный биокостюм + объёмная керамическая броня со светотенью
    drawPoly(pal.underSuit, pal.ink, inkW) {
        moveTo(px(0.14f), py(0.65f))
        lineTo(px(0.30f), py(0.52f))
        lineTo(px(0.70f), py(0.52f))
        lineTo(px(0.86f), py(0.65f))
        lineTo(px(0.90f), py(1.02f))
        lineTo(px(0.10f), py(1.02f))
    }
    // Сегментированная чёрная карбон-керамическая кираса с изумрудной тактической окантовкой
    drawPolyBrush(
        Brush.linearGradient(listOf(pal.armorLight, pal.armorMid, pal.armorDark), Offset(px(0.26f), py(0.54f)), Offset(px(0.74f), py(0.96f))),
        stroke = pal.ink,
        strokeWidth = inkW
    ) {
        moveTo(px(0.30f), py(0.55f))
        lineTo(px(0.70f), py(0.55f))
        lineTo(px(0.75f), py(0.77f))
        lineTo(px(0.65f), py(0.96f))
        lineTo(px(0.35f), py(0.96f))
        lineTo(px(0.26f), py(0.77f))
    }
    // Сел-шейд тень справа на кирасе + тёмные ключичные ремни с зелёными стропами
    drawPoly(Color(0x52050A0E)) {
        moveTo(px(0.56f), py(0.56f))
        lineTo(px(0.70f), py(0.55f))
        lineTo(px(0.75f), py(0.77f))
        lineTo(px(0.65f), py(0.96f))
        lineTo(px(0.55f), py(0.96f))
    }
    drawPoly(pal.armorDark, pal.ink, thinW) {
        moveTo(px(0.33f), py(0.54f)); lineTo(px(0.40f), py(0.54f)); lineTo(px(0.42f), py(0.67f)); lineTo(px(0.34f), py(0.67f))
    }
    drawPoly(pal.armorDark, pal.ink, thinW) {
        moveTo(px(0.60f), py(0.54f)); lineTo(px(0.67f), py(0.54f)); lineTo(px(0.66f), py(0.67f)); lineTo(px(0.58f), py(0.67f))
    }
    drawLine(pal.accent, Offset(px(0.34f), py(0.64f)), Offset(px(0.42f), py(0.64f)), thinW * 1.6f)
    drawLine(pal.accent, Offset(px(0.58f), py(0.64f)), Offset(px(0.66f), py(0.64f)), thinW * 1.6f)

    // Левый чёрный наплечник с ярким зелёным медицинским крестом
    drawPolyBrush(
        Brush.linearGradient(listOf(pal.armorLight, pal.armorMid, pal.armorDark), Offset(px(0.10f), py(0.53f)), Offset(px(0.35f), py(0.84f))),
        stroke = pal.ink,
        strokeWidth = inkW
    ) {
        moveTo(px(0.11f), py(0.65f))
        lineTo(px(0.24f), py(0.52f))
        lineTo(px(0.35f), py(0.59f))
        lineTo(px(0.30f), py(0.84f))
        lineTo(px(0.10f), py(0.86f))
    }
    drawRoundRect(Color(0xFF0A241B), Offset(px(0.155f), py(0.605f)), Size(px(0.125f), py(0.125f)), CornerRadius(u * 0.02f, u * 0.02f))
    drawRoundRect(pal.accent, Offset(px(0.155f), py(0.605f)), Size(px(0.125f), py(0.125f)), CornerRadius(u * 0.02f, u * 0.02f), style = Stroke(thinW * 1.1f))
    drawLine(pal.accent, Offset(px(0.217f), py(0.625f)), Offset(px(0.217f), py(0.710f)), (u * 0.028f).coerceAtLeast(1.8f), StrokeCap.Butt)
    drawLine(pal.accent, Offset(px(0.175f), py(0.667f)), Offset(px(0.260f), py(0.667f)), (u * 0.028f).coerceAtLeast(1.8f), StrokeCap.Butt)
    drawLine(pal.accent.copy(alpha = 0.90f), Offset(px(0.12f), py(0.78f)), Offset(px(0.28f), py(0.76f)), thinW * 1.8f, StrokeCap.Butt)

    // Правый чёрный наплечник с зелёной полосой
    drawPolyBrush(
        Brush.linearGradient(listOf(pal.armorMid, pal.armorDark), Offset(px(0.68f), py(0.55f)), Offset(px(0.88f), py(0.84f))),
        stroke = pal.ink,
        strokeWidth = inkW
    ) {
        moveTo(px(0.67f), py(0.54f))
        lineTo(px(0.83f), py(0.61f))
        lineTo(px(0.87f), py(0.82f))
        lineTo(px(0.71f), py(0.81f))
    }
    drawLine(pal.accent, Offset(px(0.73f), py(0.66f)), Offset(px(0.84f), py(0.69f)), (u * 0.024f).coerceAtLeast(1.5f), StrokeCap.Butt)

    // Вертикальная капсула био-геля на груди с рисками дозиметра
    drawRoundRect(pal.armorDark, Offset(px(0.435f), py(0.66f)), Size(px(0.13f), py(0.22f)), CornerRadius(u * 0.025f, u * 0.025f))
    drawRoundRect(pal.accent, Offset(px(0.458f), py(0.695f)), Size(px(0.084f), py(0.15f)), CornerRadius(u * 0.016f, u * 0.016f))
    drawLine(Color.White.copy(alpha = 0.85f), Offset(px(0.476f), py(0.71f)), Offset(px(0.476f), py(0.825f)), thinW * 1.4f, StrokeCap.Round)
    drawLine(pal.armorDark, Offset(px(0.455f), py(0.745f)), Offset(px(0.545f), py(0.745f)), thinW)
    drawLine(pal.armorDark, Offset(px(0.455f), py(0.795f)), Offset(px(0.545f), py(0.795f)), thinW)

    // 3. Герметичный ребристый воротник-уплотнитель
    drawPoly(pal.armorDark, pal.ink, inkW) {
        moveTo(px(0.35f), py(0.56f))
        lineTo(px(0.39f), py(0.46f))
        lineTo(px(0.63f), py(0.46f))
        lineTo(px(0.67f), py(0.56f))
        lineTo(px(0.51f), py(0.62f))
    }
    drawLine(pal.accent.copy(alpha = 0.7f), Offset(px(0.40f), py(0.545f)), Offset(px(0.62f), py(0.545f)), thinW * 1.3f, StrokeCap.Round)

    // 4. Чёрный тактический био-шлем + угловатый противогаз с изумрудными акцентами
    drawPolyBrush(
        Brush.linearGradient(listOf(pal.armorLight, pal.armorMid, pal.armorDark), Offset(px(0.33f), py(0.13f)), Offset(px(0.69f), py(0.46f))),
        stroke = pal.ink,
        strokeWidth = inkW
    ) {
        moveTo(px(0.34f), py(0.38f))
        lineTo(px(0.34f), py(0.23f))
        lineTo(px(0.43f), py(0.13f))
        lineTo(px(0.59f), py(0.13f))
        lineTo(px(0.67f), py(0.22f))
        lineTo(px(0.68f), py(0.38f))
        lineTo(px(0.60f), py(0.49f))
        lineTo(px(0.42f), py(0.49f))
    }
    // Центральный графитовый гребень с диодом
    drawPoly(pal.armorDark, pal.ink, thinW) {
        moveTo(px(0.47f), py(0.13f))
        lineTo(px(0.55f), py(0.13f))
        lineTo(px(0.56f), py(0.26f))
        lineTo(px(0.48f), py(0.26f))
    }
    drawLine(pal.accent, Offset(px(0.515f), py(0.155f)), Offset(px(0.515f), py(0.235f)), thinW * 1.6f, StrokeCap.Round)

    // Узкий V-образный угловатый био-визор
    drawPoly(pal.ink) {
        moveTo(px(0.375f), py(0.275f))
        lineTo(px(0.535f), py(0.305f))
        lineTo(px(0.67f), py(0.275f))
        lineTo(px(0.665f), py(0.345f))
        lineTo(px(0.535f), py(0.375f))
        lineTo(px(0.39f), py(0.345f))
    }
    drawPolyBrush(
        Brush.horizontalGradient(listOf(Color(0xFF0D9488), pal.visorGlow, Color(0xFF059669)), px(0.39f), px(0.66f))
    ) {
        moveTo(px(0.40f), py(0.295f))
        lineTo(px(0.535f), py(0.320f))
        lineTo(px(0.655f), py(0.295f))
        lineTo(px(0.650f), py(0.332f))
        lineTo(px(0.535f), py(0.356f))
        lineTo(px(0.408f), py(0.330f))
    }
    drawLine(Color.White.copy(alpha = 0.88f), Offset(px(0.425f), py(0.307f)), Offset(px(0.51f), py(0.323f)), thinW * 1.3f, StrokeCap.Round)

    // Угловатый нижний блок тактического противогаза (боковые шестигранные картриджи + центральный клапан с рёбрами — НЕ «кружки-глазки»!)
    // Левый скошенный боковой фильтр-картридж
    drawPoly(pal.armorDark, pal.ink, inkW) {
        moveTo(px(0.33f), py(0.405f))
        lineTo(px(0.44f), py(0.385f))
        lineTo(px(0.45f), py(0.495f))
        lineTo(px(0.36f), py(0.515f))
        lineTo(px(0.32f), py(0.465f))
    }
    drawLine(pal.accent, Offset(px(0.355f), py(0.43f)), Offset(px(0.425f), py(0.42f)), thinW * 1.5f, StrokeCap.Round)
    drawLine(pal.trim, Offset(px(0.355f), py(0.465f)), Offset(px(0.425f), py(0.455f)), thinW * 1.3f, StrokeCap.Round)
    // Правый скошенный боковой фильтр-картридж
    drawPoly(pal.armorDark, pal.ink, inkW) {
        moveTo(px(0.60f), py(0.385f))
        lineTo(px(0.70f), py(0.405f))
        lineTo(px(0.71f), py(0.465f))
        lineTo(px(0.67f), py(0.515f))
        lineTo(px(0.59f), py(0.495f))
    }
    drawLine(pal.accent, Offset(px(0.615f), py(0.42f)), Offset(px(0.68f), py(0.43f)), thinW * 1.5f, StrokeCap.Round)
    drawLine(pal.trim, Offset(px(0.615f), py(0.455f)), Offset(px(0.68f), py(0.465f)), thinW * 1.3f, StrokeCap.Round)
    // Центральный респираторный блок (суровая трапеция с вертикальными прорезями клапана)
    drawPoly(Color(0xFF233344), pal.ink, inkW) {
        moveTo(px(0.445f), py(0.385f))
        lineTo(px(0.595f), py(0.385f))
        lineTo(px(0.585f), py(0.525f))
        lineTo(px(0.52f), py(0.555f))
        lineTo(px(0.455f), py(0.525f))
    }
    drawLine(pal.trim, Offset(px(0.49f), py(0.42f)), Offset(px(0.49f), py(0.50f)), thinW * 1.3f, StrokeCap.Round)
    drawLine(pal.trim, Offset(px(0.52f), py(0.42f)), Offset(px(0.52f), py(0.515f)), thinW * 1.3f, StrokeCap.Round)
    drawLine(pal.trim, Offset(px(0.55f), py(0.42f)), Offset(px(0.55f), py(0.50f)), thinW * 1.3f, StrokeCap.Round)

    // Контровой бирюзовый свет слева
    drawLine(pal.accent.copy(alpha = 0.88f), Offset(px(0.34f), py(0.36f)), Offset(px(0.35f), py(0.22f)), thinW * 1.6f, StrokeCap.Round)

    // 5. Фрагмент крио/мед-карабина внизу справа с перчаткой
    if (weapon != null) {
        drawPoly(pal.armorDark, pal.ink, inkW) {
            moveTo(px(0.28f), py(1.01f))
            lineTo(px(0.84f), py(0.77f))
            lineTo(px(0.89f), py(0.86f))
            lineTo(px(0.48f), py(1.02f))
        }
        drawLine(weapon.tracerColor.copy(alpha = 0.92f), Offset(px(0.58f), py(0.89f)), Offset(px(0.80f), py(0.80f)), thinW * 1.8f, StrokeCap.Round)
        drawPoly(pal.armorMid, pal.ink, thinW) {
            moveTo(px(0.65f), py(0.86f))
            lineTo(px(0.74f), py(0.82f))
            lineTo(px(0.78f), py(0.91f))
            lineTo(px(0.69f), py(0.94f))
        }
        if (weaponTier != ZombieItemTier.STANDARD) {
            drawCircle(weaponTier.color, u * 0.015f, Offset(px(0.82f), py(0.79f)))
        }
    } else {
        drawRoundRect(pal.armorMid, Offset(px(0.62f), py(0.79f)), Size(px(0.18f), py(0.16f)), CornerRadius(u * 0.03f, u * 0.03f))
        drawRoundRect(pal.ink, Offset(px(0.62f), py(0.79f)), Size(px(0.18f), py(0.16f)), CornerRadius(u * 0.03f, u * 0.03f), style = Stroke(inkW))
        drawLine(pal.accent, Offset(px(0.65f), py(0.84f)), Offset(px(0.77f), py(0.84f)), thinW * 1.8f, StrokeCap.Round)
    }
}

private fun DrawScope.drawHeavyPortraitLayers(
    pal: OperativePalette,
    weapon: ZombieWeaponDef?,
    weaponTier: ZombieItemTier,
    u: Float,
    inkW: Float,
    thinW: Float,
    px: (Float) -> Float,
    py: (Float) -> Float
) {
    // 1. Заплечные выхлопные турбины экзо-реактора + силовые кабели к воротнику
    drawPoly(pal.armorDark, pal.ink, inkW) {
        moveTo(px(0.13f), py(0.23f))
        lineTo(px(0.28f), py(0.21f))
        lineTo(px(0.30f), py(0.52f))
        lineTo(px(0.13f), py(0.52f))
    }
    drawLine(pal.accent, Offset(px(0.17f), py(0.265f)), Offset(px(0.24f), py(0.255f)), thinW * 2.2f, StrokeCap.Round)
    drawLine(pal.accent, Offset(px(0.17f), py(0.315f)), Offset(px(0.24f), py(0.305f)), thinW * 2.2f, StrokeCap.Round)
    drawLine(pal.accent.copy(alpha = 0.7f), Offset(px(0.17f), py(0.365f)), Offset(px(0.24f), py(0.355f)), thinW * 1.8f, StrokeCap.Round)

    drawPoly(pal.armorDark, pal.ink, inkW) {
        moveTo(px(0.71f), py(0.23f))
        lineTo(px(0.85f), py(0.25f))
        lineTo(px(0.85f), py(0.52f))
        lineTo(px(0.70f), py(0.52f))
    }
    drawLine(pal.accent, Offset(px(0.74f), py(0.285f)), Offset(px(0.81f), py(0.295f)), thinW * 2.2f, StrokeCap.Round)
    drawLine(pal.accent, Offset(px(0.74f), py(0.335f)), Offset(px(0.81f), py(0.345f)), thinW * 2.2f, StrokeCap.Round)
    drawLine(pal.accent.copy(alpha = 0.7f), Offset(px(0.74f), py(0.385f)), Offset(px(0.81f), py(0.395f)), thinW * 1.8f, StrokeCap.Round)

    // Толстые силовые шланги от турбин к броневоротнику
    drawLine(pal.ink, Offset(px(0.25f), py(0.39f)), Offset(px(0.34f), py(0.45f)), (u * 0.036f).coerceAtLeast(2.2f), StrokeCap.Round)
    drawLine(Color(0xFF475569), Offset(px(0.25f), py(0.39f)), Offset(px(0.34f), py(0.45f)), (u * 0.018f).coerceAtLeast(1.2f), StrokeCap.Round)
    drawLine(pal.ink, Offset(px(0.75f), py(0.40f)), Offset(px(0.66f), py(0.45f)), (u * 0.036f).coerceAtLeast(2.2f), StrokeCap.Round)
    drawLine(Color(0xFF475569), Offset(px(0.75f), py(0.40f)), Offset(px(0.66f), py(0.45f)), (u * 0.018f).coerceAtLeast(1.2f), StrokeCap.Round)

    // 2. Массивный торс джаггернаута
    drawPolyBrush(
        Brush.linearGradient(listOf(pal.armorLight, pal.armorMid, pal.armorDark), Offset(px(0.10f), py(0.48f)), Offset(px(0.92f), py(1.02f))),
        stroke = pal.ink,
        strokeWidth = inkW
    ) {
        moveTo(px(0.05f), py(0.62f))
        lineTo(px(0.24f), py(0.46f))
        lineTo(px(0.76f), py(0.46f))
        lineTo(px(0.95f), py(0.62f))
        lineTo(px(0.98f), py(1.02f))
        lineTo(px(0.02f), py(1.02f))
    }

    // Громадные чёрные многослойные трапециевидные наплечники с яркими жёлтыми полосами опасности
    drawPolyBrush(
        Brush.linearGradient(listOf(pal.armorLight, pal.armorMid, pal.armorDark), Offset(px(0.04f), py(0.46f)), Offset(px(0.34f), py(0.86f))),
        stroke = pal.ink,
        strokeWidth = inkW
    ) {
        moveTo(px(0.04f), py(0.64f))
        lineTo(px(0.14f), py(0.44f))
        lineTo(px(0.33f), py(0.49f))
        lineTo(px(0.31f), py(0.80f))
        lineTo(px(0.05f), py(0.86f))
    }
    // Вторая накладная чёрная бронеплита + ярко-жёлтые индустриальные полосы и заклёпки
    drawPoly(pal.armorDark, pal.ink, thinW) {
        moveTo(px(0.08f), py(0.63f))
        lineTo(px(0.16f), py(0.48f))
        lineTo(px(0.28f), py(0.52f))
        lineTo(px(0.26f), py(0.74f))
        lineTo(px(0.09f), py(0.78f))
    }
    drawLine(pal.accent, Offset(px(0.115f), py(0.665f)), Offset(px(0.25f), py(0.625f)), (u * 0.038f).coerceAtLeast(2.2f), StrokeCap.Butt)
    // Индустриальные ярко-жёлтые штрихи опасности внизу левого чёрного наплечника
    drawLine(pal.accent, Offset(px(0.095f), py(0.815f)), Offset(px(0.155f), py(0.76f)), thinW * 2.4f, StrokeCap.Butt)
    drawLine(pal.accent, Offset(px(0.175f), py(0.798f)), Offset(px(0.235f), py(0.743f)), thinW * 2.4f, StrokeCap.Butt)
    drawCircle(pal.accent, u * 0.011f, Offset(px(0.16f), py(0.52f)))
    drawCircle(pal.accent, u * 0.011f, Offset(px(0.25f), py(0.55f)))

    // Правый массивный чёрный наплечник с ярко-жёлтой полосой
    drawPolyBrush(
        Brush.linearGradient(listOf(pal.armorLight, pal.armorMid, pal.armorDark), Offset(px(0.68f), py(0.46f)), Offset(px(0.95f), py(0.84f))),
        stroke = pal.ink,
        strokeWidth = inkW
    ) {
        moveTo(px(0.67f), py(0.49f))
        lineTo(px(0.85f), py(0.45f))
        lineTo(px(0.96f), py(0.64f))
        lineTo(px(0.93f), py(0.85f))
        lineTo(px(0.69f), py(0.80f))
    }
    drawLine(pal.accent, Offset(px(0.74f), py(0.635f)), Offset(px(0.89f), py(0.68f)), (u * 0.036f).coerceAtLeast(2.0f), StrokeCap.Butt)
    drawCircle(pal.accent, u * 0.011f, Offset(px(0.82f), py(0.51f)))

    // Шестиугольная тёмная бронеплита груди с ярко-жёлтым энергореактором
    drawPoly(Color(0xFF181A22), pal.ink, inkW) {
        moveTo(px(0.33f), py(0.56f))
        lineTo(px(0.67f), py(0.56f))
        lineTo(px(0.72f), py(0.76f))
        lineTo(px(0.63f), py(0.96f))
        lineTo(px(0.37f), py(0.96f))
        lineTo(px(0.28f), py(0.76f))
    }
    drawCircle(pal.accent, u * 0.010f, Offset(px(0.36f), py(0.63f)))
    drawCircle(pal.accent, u * 0.010f, Offset(px(0.64f), py(0.63f)))
    // Энергоядро щита в центре груди
    drawPoly(Color(0xFF100E07), pal.accent, thinW * 1.5f) {
        moveTo(px(0.43f), py(0.67f))
        lineTo(px(0.57f), py(0.67f))
        lineTo(px(0.60f), py(0.77f))
        lineTo(px(0.55f), py(0.86f))
        lineTo(px(0.45f), py(0.86f))
        lineTo(px(0.40f), py(0.77f))
    }
    drawLine(pal.visorGlow, Offset(px(0.44f), py(0.73f)), Offset(px(0.56f), py(0.73f)), (u * 0.024f).coerceAtLeast(1.6f), StrokeCap.Round)
    drawLine(pal.accent, Offset(px(0.45f), py(0.79f)), Offset(px(0.55f), py(0.79f)), (u * 0.022f).coerceAtLeast(1.4f), StrokeCap.Round)

    // 3. Высокий бронированный взрывозащитный воротник (тёмная сталь с жёлтой кромкой)
    drawPolyBrush(
        Brush.verticalGradient(listOf(Color(0xFF3E4452), Color(0xFF232732), Color(0xFF14161D)), py(0.42f), py(0.60f)),
        stroke = pal.ink,
        strokeWidth = inkW
    ) {
        moveTo(px(0.28f), py(0.45f))
        lineTo(px(0.37f), py(0.41f))
        lineTo(px(0.63f), py(0.41f))
        lineTo(px(0.72f), py(0.45f))
        lineTo(px(0.68f), py(0.58f))
        lineTo(px(0.50f), py(0.63f))
        lineTo(px(0.32f), py(0.58f))
    }
    drawLine(pal.accent, Offset(px(0.34f), py(0.56f)), Offset(px(0.50f), py(0.605f)), thinW * 1.4f, StrokeCap.Round)
    drawLine(pal.accent, Offset(px(0.66f), py(0.56f)), Offset(px(0.50f), py(0.605f)), thinW * 1.4f, StrokeCap.Round)

    // 4. Гранёный матовый чёрный шлем Дредноута / EOD с ярко-жёлтыми боевыми полосами, щелью и сенсорами
    drawPolyBrush(
        Brush.linearGradient(listOf(pal.armorLight, pal.armorMid, pal.armorDark), Offset(px(0.34f), py(0.13f)), Offset(px(0.68f), py(0.48f))),
        stroke = pal.ink,
        strokeWidth = inkW
    ) {
        moveTo(px(0.34f), py(0.43f))
        lineTo(px(0.32f), py(0.26f))
        lineTo(px(0.41f), py(0.14f))
        lineTo(px(0.59f), py(0.14f))
        lineTo(px(0.68f), py(0.26f))
        lineTo(px(0.66f), py(0.43f))
        lineTo(px(0.56f), py(0.51f))
        lineTo(px(0.44f), py(0.51f))
    }
    // Центральный чёрно-жёлтый бронегребень + 2 тактических сенсора на лбу
    drawPoly(pal.armorDark, pal.ink, thinW) {
        moveTo(px(0.45f), py(0.14f))
        lineTo(px(0.55f), py(0.14f))
        lineTo(px(0.57f), py(0.28f))
        lineTo(px(0.43f), py(0.28f))
    }
    drawLine(pal.accent, Offset(px(0.47f), py(0.165f)), Offset(px(0.53f), py(0.165f)), (u * 0.022f).coerceAtLeast(1.5f), StrokeCap.Butt)
    drawCircle(pal.accent, u * 0.010f, Offset(px(0.475f), py(0.23f)))
    drawCircle(pal.accent, u * 0.010f, Offset(px(0.525f), py(0.23f)))
    // Глубокая теневая прорезь под бронебровью
    drawPoly(pal.ink) {
        moveTo(px(0.36f), py(0.29f))
        lineTo(px(0.64f), py(0.29f))
        lineTo(px(0.63f), py(0.36f))
        lineTo(px(0.53f), py(0.37f))
        lineTo(px(0.50f), py(0.415f))
        lineTo(px(0.47f), py(0.37f))
        lineTo(px(0.37f), py(0.36f))
    }
    // Узкая яростная светящаяся боевая щель (ярко-жёлтая)
    drawLine(pal.accent, Offset(px(0.39f), py(0.325f)), Offset(px(0.61f), py(0.325f)), (u * 0.028f).coerceAtLeast(1.9f), StrokeCap.Butt)
    drawLine(Color.White.copy(alpha = 0.90f), Offset(px(0.42f), py(0.325f)), Offset(px(0.56f), py(0.325f)), thinW * 1.1f, StrokeCap.Round)
    // Бронированные вертикальные прорези вокс-решётки на подбородке + жёлтые скуловые метки
    drawLine(pal.accent, Offset(px(0.38f), py(0.415f)), Offset(px(0.435f), py(0.445f)), thinW * 1.9f, StrokeCap.Round)
    drawLine(pal.accent, Offset(px(0.62f), py(0.415f)), Offset(px(0.565f), py(0.445f)), thinW * 1.9f, StrokeCap.Round)
    drawLine(pal.ink, Offset(px(0.475f), py(0.435f)), Offset(px(0.475f), py(0.485f)), thinW * 1.5f, StrokeCap.Round)
    drawLine(pal.ink, Offset(px(0.500f), py(0.435f)), Offset(px(0.500f), py(0.490f)), thinW * 1.5f, StrokeCap.Round)
    drawLine(pal.ink, Offset(px(0.525f), py(0.435f)), Offset(px(0.525f), py(0.485f)), thinW * 1.5f, StrokeCap.Round)
    // Контровой жёлтый свет по левой грани
    drawLine(pal.accent.copy(alpha = 0.92f), Offset(px(0.05f), py(0.63f)), Offset(px(0.14f), py(0.45f)), thinW * 1.9f, StrokeCap.Round)
    drawLine(pal.accent.copy(alpha = 0.88f), Offset(px(0.33f), py(0.38f)), Offset(px(0.34f), py(0.25f)), thinW * 1.7f, StrokeCap.Round)

    if (weapon != null) {
        // 5. Перфорированный кожух тяжёлого пулемёта + бронеперчатка внизу
        drawPoly(Color(0xFF151E2B), pal.ink, inkW) {
            moveTo(px(0.20f), py(1.01f))
            lineTo(px(0.86f), py(0.74f))
            lineTo(px(0.93f), py(0.87f))
            lineTo(px(0.52f), py(1.02f))
        }
        for (k in 0..3) {
            val kx = 0.56f + k * 0.072f
            val ky = 0.895f - k * 0.028f
            drawCircle(Color(0xFF060A11), u * 0.015f, Offset(px(kx), py(ky)))
        }
        drawLine(weapon.tracerColor.copy(alpha = 0.92f), Offset(px(0.54f), py(0.925f)), Offset(px(0.84f), py(0.805f)), (u * 0.019f).coerceAtLeast(1.4f), StrokeCap.Round)
        if (weaponTier != ZombieItemTier.STANDARD) {
            drawCircle(weaponTier.color, u * 0.016f, Offset(px(0.86f), py(0.79f)))
        }
    } else {
        drawRoundRect(Color(0xFF232833), Offset(px(0.61f), py(0.77f)), Size(px(0.21f), py(0.18f)), CornerRadius(u * 0.03f, u * 0.03f))
        drawRoundRect(pal.ink, Offset(px(0.61f), py(0.77f)), Size(px(0.21f), py(0.18f)), CornerRadius(u * 0.03f, u * 0.03f), style = Stroke(inkW))
        drawLine(pal.accent, Offset(px(0.64f), py(0.83f)), Offset(px(0.79f), py(0.83f)), thinW * 2.1f, StrokeCap.Round)
    }
}

/**
 * Детализированная верхняя проекция бойца на боевой арене с 3 разными тактическими силуэтами классов,
 * поддержкой безоружного боя (кулаки) и подсветки бронебойного режима Штурмовика.
 */
internal fun DrawScope.drawSculptedOperativeRig(
    cx: Float,
    cy: Float,
    r: Float,
    angleDeg: Float,
    cls: ZombieClass,
    weapon: ZombieWeaponDef?,
    weaponTier: ZombieItemTier = ZombieItemTier.STANDARD,
    isLocal: Boolean = true,
    recoil: Float = 0f,
    hurt: Boolean = false,
    punchTimer: Float = 0f,
    punchSide: Int = 1,
    apActive: Boolean = false
): Float {
    val s = (r / 15f).coerceAtLeast(0.35f)
    val pal = operativePaletteFor(cls)
    val shoulderOffsetY = when (cls) {
        ZombieClass.ASSAULT -> r * 0.56f
        ZombieClass.MEDIC -> r * 0.59f
        ZombieClass.HEAVY -> r * 0.72f
    }

    // Мягкая тень на земле (у Тяжеловеса шире)
    val shadowR = if (cls == ZombieClass.HEAVY) r * 1.24f else r * 1.10f
    drawCircle(Color.Black.copy(alpha = 0.44f), shadowR, Offset(cx + 2.6f * s, cy + 3.8f * s))

    var muzzleWorldDist = r * 1.85f
    withTransform({
        rotate(degrees = angleDeg, pivot = Offset(cx, cy))
    }) {
        // 2. Классовый тактический ранец / био-капсулы / экзо-реактор
        drawOperativeBackpack(cx, cy, r, s, cls, pal.armorDark, pal.accent)

        // 3. Предплечья и светлые перчатки: удержание оружия ИЛИ боевая стойка кулаков с джебом
        val armW = (r * (if (cls == ZombieClass.HEAVY) 0.32f else 0.26f)).coerceAtLeast(2f)
        val sleeveCol = pal.armorMid
        if (weapon == null) {
            val punchFrac = (punchTimer / 0.20f).coerceIn(0f, 1f)
            val punchThrust = sin(punchFrac * PI.toFloat()).coerceAtLeast(0f)
            val leftReach = if (punchSide < 0) r * (0.72f + 0.96f * punchThrust) else r * (0.68f - 0.16f * punchThrust)
            val rightReach = if (punchSide >= 0) r * (0.72f + 0.96f * punchThrust) else r * (0.68f - 0.16f * punchThrust)
            val leftY = cy - r * (if (punchSide < 0) (0.42f - 0.24f * punchThrust) else 0.46f)
            val rightY = cy + r * (if (punchSide >= 0) (0.42f - 0.24f * punchThrust) else 0.46f)

            drawLine(pal.ink, Offset(cx + r * 0.08f, cy - shoulderOffsetY), Offset(cx + leftReach, leftY), armW + 1.8f * s, StrokeCap.Round)
            drawLine(sleeveCol, Offset(cx + r * 0.08f, cy - shoulderOffsetY), Offset(cx + leftReach, leftY), armW, StrokeCap.Round)
            drawLine(pal.ink, Offset(cx + r * 0.08f, cy + shoulderOffsetY), Offset(cx + rightReach, rightY), armW + 1.8f * s, StrokeCap.Round)
            drawLine(sleeveCol, Offset(cx + r * 0.08f, cy + shoulderOffsetY), Offset(cx + rightReach, rightY), armW, StrokeCap.Round)

            val knuckleCol = if (apActive) ZombieShooterEngine.AP_TRACER_COLOR else pal.accent
            val fistR = armW * 0.56f
            drawCircle(pal.ink, fistR + 1.1f * s, Offset(cx + leftReach, leftY))
            drawCircle(Color(0xFFD8E4F0), fistR, Offset(cx + leftReach, leftY))
            drawCircle(knuckleCol, fistR * 0.48f, Offset(cx + leftReach + fistR * 0.28f, leftY))
            drawCircle(pal.ink, fistR + 1.1f * s, Offset(cx + rightReach, rightY))
            drawCircle(Color(0xFFD8E4F0), fistR, Offset(cx + rightReach, rightY))
            drawCircle(knuckleCol, fistR * 0.48f, Offset(cx + rightReach + fistR * 0.28f, rightY))

            if (punchThrust > 0.12f) {
                val arcR = r * (1.28f + 0.34f * punchThrust)
                val arcCol = if (apActive) ZombieShooterEngine.AP_TRACER_COLOR else Color.White
                drawArc(
                    color = arcCol.copy(alpha = 0.72f * punchThrust),
                    startAngle = if (punchSide < 0) -62f else -14f,
                    sweepAngle = 76f,
                    useCenter = false,
                    topLeft = Offset(cx - arcR * 0.55f, cy - arcR),
                    size = Size(arcR * 2f, arcR * 2f),
                    style = Stroke(width = (3.4f * s).coerceAtLeast(1.8f), cap = StrokeCap.Round)
                )
            }
            muzzleWorldDist = r * 1.15f
        } else {
            val kick = recoil * r * 0.18f
            val gripX = cx + r * 0.88f - kick
            drawLine(pal.ink, Offset(cx + r * 0.10f, cy - shoulderOffsetY), Offset(gripX + r * 0.12f, cy - r * 0.12f), armW + 1.8f * s, StrokeCap.Round)
            drawLine(sleeveCol, Offset(cx + r * 0.10f, cy - shoulderOffsetY), Offset(gripX + r * 0.12f, cy - r * 0.12f), armW, StrokeCap.Round)
            drawLine(pal.ink, Offset(cx + r * 0.10f, cy + shoulderOffsetY), Offset(gripX - r * 0.10f, cy + r * 0.14f), armW + 1.8f * s, StrokeCap.Round)
            drawLine(sleeveCol, Offset(cx + r * 0.10f, cy + shoulderOffsetY), Offset(gripX - r * 0.10f, cy + r * 0.14f), armW, StrokeCap.Round)
            drawCircle(Color(0xFFD8E4F0), armW * 0.44f, Offset(gripX + r * 0.12f, cy - r * 0.12f))
            drawCircle(Color(0xFFD8E4F0), armW * 0.44f, Offset(gripX - r * 0.10f, cy + r * 0.14f))

            // 4. Классовые угловатые броненаплечники
            drawOperativePauldron(cx, cy, -1f, shoulderOffsetY, r, s, cls, pal, hurt)
            drawOperativePauldron(cx, cy, 1f, shoulderOffsetY, r, s, cls, pal, hurt)

            // 5. Многодетальное оружие в руках (индивидуальный силуэт модели + отдача + ББ-свечение)
            val gunEndX = drawTopDownWeaponDetailed(cx - kick, cy, r, s, weapon, weaponTier, apActive = apActive)
            muzzleWorldDist = (gunEndX - cx)
        }

        if (weapon == null) {
            drawOperativePauldron(cx, cy, -1f, shoulderOffsetY, r, s, cls, pal, hurt)
            drawOperativePauldron(cx, cy, 1f, shoulderOffsetY, r, s, cls, pal, hurt)
        }

        // 6. Угловатая нагрудная броня / плитоносец / броневоротник
        drawOperativeChestPlate(cx, cy, r, s, cls, pal, hurt)

        // 7. Уникальный тактический шлем класса (гарнитура+очки / био-респиратор / щелевой дредноут)
        drawOperativeHelmet(cx, cy, r, s, cls, pal, isLocal, visorAlpha = 1f)
    }
    return muzzleWorldDist
}

internal fun DrawScope.drawOperativeBackpack(
    cx: Float,
    cy: Float,
    r: Float,
    s: Float,
    cls: ZombieClass,
    armorDark: Color,
    accent: Color
) {
    val strokeW = (1.25f * s).coerceAtLeast(1f)
    when (cls) {
        ZombieClass.ASSAULT -> {
            // Узкий трапециевидный штурмовой ранец + длинная тактическая радиоантенна
            drawPoly(Color(0xFF1A222F), Color(0xFF070B12), strokeW) {
                moveTo(cx - r * 0.56f, cy - r * 0.52f)
                lineTo(cx - r * 1.06f, cy - r * 0.36f)
                lineTo(cx - r * 1.06f, cy + r * 0.36f)
                lineTo(cx - r * 0.56f, cy + r * 0.52f)
            }
            // Ремни MOLLE и оранжевая светоотражающая полоска
            drawLine(Color(0xFF334155), Offset(cx - r * 0.94f, cy - r * 0.24f), Offset(cx - r * 0.68f, cy - r * 0.24f), (1.6f * s).coerceAtLeast(1f))
            drawLine(Color(0xFF334155), Offset(cx - r * 0.94f, cy + r * 0.24f), Offset(cx - r * 0.68f, cy + r * 0.24f), (1.6f * s).coerceAtLeast(1f))
            drawLine(accent, Offset(cx - r * 0.98f, cy - r * 0.16f), Offset(cx - r * 0.98f, cy + r * 0.16f), (2.2f * s).coerceAtLeast(1.3f), StrokeCap.Round)
            // Угловая штыревая антенна рации назад-влево
            drawLine(
                color = Color(0xFF0A0F18),
                start = Offset(cx - r * 0.86f, cy - r * 0.34f),
                end = Offset(cx - r * 1.56f, cy - r * 0.78f),
                strokeWidth = (2.1f * s).coerceAtLeast(1.2f),
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFF64748B),
                start = Offset(cx - r * 0.86f, cy - r * 0.34f),
                end = Offset(cx - r * 1.56f, cy - r * 0.78f),
                strokeWidth = (1.0f * s).coerceAtLeast(0.8f),
                cap = StrokeCap.Round
            )
            drawCircle(accent, (1.6f * s).coerceAtLeast(1.1f), Offset(cx - r * 1.56f, cy - r * 0.78f))
        }
        ZombieClass.MEDIC -> {
            // Жёсткий белый мед-кейс с двумя боковыми капсулами био-геля и контрастным крестом
            // Боковые капсулы био-геля
            drawRoundRect(
                color = Color(0xFF0E1D27),
                topLeft = Offset(cx - r * 1.08f, cy - r * 0.74f),
                size = Size(r * 0.44f, r * 0.24f),
                cornerRadius = CornerRadius(2.5f * s, 2.5f * s)
            )
            drawRoundRect(
                color = accent,
                topLeft = Offset(cx - r * 1.02f, cy - r * 0.70f),
                size = Size(r * 0.30f, r * 0.15f),
                cornerRadius = CornerRadius(1.8f * s, 1.8f * s)
            )
            drawRoundRect(
                color = Color(0xFF0E1D27),
                topLeft = Offset(cx - r * 1.08f, cy + r * 0.50f),
                size = Size(r * 0.44f, r * 0.24f),
                cornerRadius = CornerRadius(2.5f * s, 2.5f * s)
            )
            drawRoundRect(
                color = accent,
                topLeft = Offset(cx - r * 1.02f, cy + r * 0.55f),
                size = Size(r * 0.30f, r * 0.15f),
                cornerRadius = CornerRadius(1.8f * s, 1.8f * s)
            )
            // Основной скошенный чёрный мед-кейс с ярким зелёным крестом
            drawPoly(Color(0xFF1A2229), Color(0xFF05080B), strokeW) {
                moveTo(cx - r * 0.58f, cy - r * 0.52f)
                lineTo(cx - r * 1.14f, cy - r * 0.46f)
                lineTo(cx - r * 1.22f, cy - r * 0.32f)
                lineTo(cx - r * 1.22f, cy + r * 0.32f)
                lineTo(cx - r * 1.14f, cy + r * 0.46f)
                lineTo(cx - r * 0.58f, cy + r * 0.52f)
            }
            // Контрастный ярко-зелёный медицинский крест
            drawLine(accent, Offset(cx - r * 1.05f, cy), Offset(cx - r * 0.77f, cy), (2.7f * s).coerceAtLeast(1.5f), StrokeCap.Butt)
            drawLine(accent, Offset(cx - r * 0.91f, cy - r * 0.18f), Offset(cx - r * 0.91f, cy + r * 0.18f), (2.7f * s).coerceAtLeast(1.5f), StrokeCap.Butt)
        }
        ZombieClass.HEAVY -> {
            // Мощный двойной экзо-реактор джаггернаута с кабелями к наплечникам
            drawLine(Color(0xFF070B12), Offset(cx - r * 0.74f, cy - r * 0.48f), Offset(cx - r * 0.12f, cy - r * 0.70f), (3.4f * s).coerceAtLeast(1.8f), StrokeCap.Round)
            drawLine(Color(0xFF070B12), Offset(cx - r * 0.74f, cy + r * 0.48f), Offset(cx - r * 0.12f, cy + r * 0.70f), (3.4f * s).coerceAtLeast(1.8f), StrokeCap.Round)
            drawPoly(Color(0xFF172233), Color(0xFF060A11), strokeW) {
                moveTo(cx - r * 0.56f, cy - r * 0.74f)
                lineTo(cx - r * 1.22f, cy - r * 0.66f)
                lineTo(cx - r * 1.34f, cy - r * 0.44f)
                lineTo(cx - r * 1.34f, cy + r * 0.44f)
                lineTo(cx - r * 1.22f, cy + r * 0.66f)
                lineTo(cx - r * 0.56f, cy + r * 0.74f)
            }
            // Парные охлаждающие турбины с ярко-жёлтым свечением
            for (sign in listOf(-1f, 1f)) {
                val ty = cy + sign * r * 0.34f
                drawCircle(Color(0xFF100E07), r * 0.24f, Offset(cx - r * 0.98f, ty))
                drawCircle(accent.copy(alpha = 0.92f), r * 0.14f, Offset(cx - r * 0.98f, ty))
                drawCircle(Color(0xFFFFF7B2), r * 0.06f, Offset(cx - r * 0.98f, ty))
            }
            // Центральная перемычка корпуса
            drawLine(Color(0xFF64748B), Offset(cx - r * 1.28f, cy), Offset(cx - r * 0.68f, cy), (2.2f * s).coerceAtLeast(1.2f))
        }
    }
}

private fun DrawScope.drawOperativePauldron(
    cx: Float,
    cy: Float,
    sign: Float,
    shoulderOffsetY: Float,
    r: Float,
    s: Float,
    cls: ZombieClass,
    pal: OperativePalette,
    hurt: Boolean
) {
    val strokeW = (1.25f * s).coerceAtLeast(1f)
    val baseFill = if (hurt) Color(0xFFFF6B6B) else pal.armorMid
    val sy = cy + sign * shoulderOffsetY
    when (cls) {
        ZombieClass.ASSAULT -> {
            // Заострённый чёрный тактический наплечник с ало-красной полосой
            drawPoly(baseFill, pal.ink, strokeW) {
                moveTo(cx - r * 0.30f, sy - sign * r * 0.16f)
                lineTo(cx + r * 0.34f, sy - sign * r * 0.12f)
                lineTo(cx + r * 0.44f, sy + sign * r * 0.10f)
                lineTo(cx - r * 0.06f, sy + sign * r * 0.24f)
                lineTo(cx - r * 0.36f, sy + sign * r * 0.12f)
            }
            drawLine(pal.accent, Offset(cx - r * 0.18f, sy + sign * r * 0.03f), Offset(cx + r * 0.26f, sy + sign * r * 0.04f), (2.4f * s).coerceAtLeast(1.3f), StrokeCap.Butt)
        }
        ZombieClass.MEDIC -> {
            // Чёрная карбоновая плечевая пластина с яркой зелёной полосой
            drawPoly(baseFill, pal.ink, strokeW) {
                moveTo(cx - r * 0.30f, sy - sign * r * 0.18f)
                lineTo(cx + r * 0.32f, sy - sign * r * 0.16f)
                lineTo(cx + r * 0.40f, sy + sign * r * 0.12f)
                lineTo(cx + r * 0.04f, sy + sign * r * 0.26f)
                lineTo(cx - r * 0.36f, sy + sign * r * 0.14f)
            }
            drawLine(pal.accent, Offset(cx - r * 0.22f, sy + sign * r * 0.06f), Offset(cx + r * 0.26f, sy + sign * r * 0.06f), (2.4f * s).coerceAtLeast(1.3f), StrokeCap.Round)
        }
        ZombieClass.HEAVY -> {
            // Массивный чёрный многослойный наплечник джаггернаута с яркой жёлтой полосой опасности
            drawPoly(if (hurt) Color(0xFFFF6B6B) else pal.armorMid, pal.ink, strokeW * 1.15f) {
                moveTo(cx - r * 0.48f, sy - sign * r * 0.22f)
                lineTo(cx + r * 0.44f, sy - sign * r * 0.20f)
                lineTo(cx + r * 0.56f, sy + sign * r * 0.16f)
                lineTo(cx + r * 0.18f, sy + sign * r * 0.36f)
                lineTo(cx - r * 0.38f, sy + sign * r * 0.34f)
                lineTo(cx - r * 0.56f, sy + sign * r * 0.08f)
            }
            // Внутренняя ступенька брони и ярко-жёлтая полоса
            drawPoly(if (hurt) Color(0xFFFF8A8A) else pal.armorDark, pal.ink, strokeW * 0.8f) {
                moveTo(cx - r * 0.30f, sy - sign * r * 0.06f)
                lineTo(cx + r * 0.28f, sy - sign * r * 0.06f)
                lineTo(cx + r * 0.34f, sy + sign * r * 0.18f)
                lineTo(cx - r * 0.28f, sy + sign * r * 0.18f)
            }
            drawLine(pal.accent, Offset(cx - r * 0.24f, sy + sign * r * 0.06f), Offset(cx + r * 0.26f, sy + sign * r * 0.06f), (2.7f * s).coerceAtLeast(1.5f), StrokeCap.Butt)
        }
    }
}

private fun DrawScope.drawOperativeChestPlate(
    cx: Float,
    cy: Float,
    r: Float,
    s: Float,
    cls: ZombieClass,
    pal: OperativePalette,
    hurt: Boolean
) {
    val strokeW = (1.3f * s).coerceAtLeast(1f)
    val mainCol = if (hurt) Color(0xFFFF5C77) else pal.armorMid
    when (cls) {
        ZombieClass.ASSAULT -> {
            // Угловатый сужающийся к груди тактический плитоносец (восьмиугольник, НЕ овал!)
            drawPoly(pal.armorDark, pal.ink, strokeW) {
                moveTo(cx - r * 0.58f, cy - r * 0.50f)
                lineTo(cx + r * 0.28f, cy - r * 0.56f)
                lineTo(cx + r * 0.58f, cy - r * 0.32f)
                lineTo(cx + r * 0.58f, cy + r * 0.32f)
                lineTo(cx + r * 0.28f, cy + r * 0.56f)
                lineTo(cx - r * 0.58f, cy + r * 0.50f)
            }
            drawPoly(mainCol, pal.armorLight.copy(alpha = 0.45f), strokeW * 0.7f) {
                moveTo(cx - r * 0.46f, cy - r * 0.40f)
                lineTo(cx + r * 0.24f, cy - r * 0.44f)
                lineTo(cx + r * 0.46f, cy - r * 0.24f)
                lineTo(cx + r * 0.46f, cy + r * 0.24f)
                lineTo(cx + r * 0.24f, cy + r * 0.44f)
                lineTo(cx - r * 0.46f, cy + r * 0.40f)
            }
            // Подсумки спереди на груди и тактические лямки
            drawLine(pal.accent, Offset(cx - r * 0.40f, cy - r * 0.28f), Offset(cx - r * 0.10f, cy - r * 0.36f), (1.8f * s).coerceAtLeast(1f))
            drawLine(pal.accent, Offset(cx - r * 0.40f, cy + r * 0.28f), Offset(cx - r * 0.10f, cy + r * 0.36f), (1.8f * s).coerceAtLeast(1f))
        }
        ZombieClass.MEDIC -> {
            // Чёрная карбоновая грудная пластина биозащиты с яркими зелёными полосами
            drawPoly(pal.armorDark, pal.ink, strokeW) {
                moveTo(cx - r * 0.60f, cy - r * 0.56f)
                lineTo(cx + r * 0.26f, cy - r * 0.60f)
                lineTo(cx + r * 0.56f, cy - r * 0.36f)
                lineTo(cx + r * 0.56f, cy + r * 0.36f)
                lineTo(cx + r * 0.26f, cy + r * 0.60f)
                lineTo(cx - r * 0.60f, cy + r * 0.56f)
            }
            drawPoly(if (hurt) Color(0xFFFF5C77) else pal.armorMid, pal.armorLight.copy(alpha = 0.55f), strokeW * 0.8f) {
                moveTo(cx - r * 0.46f, cy - r * 0.44f)
                lineTo(cx + r * 0.24f, cy - r * 0.46f)
                lineTo(cx + r * 0.44f, cy - r * 0.24f)
                lineTo(cx + r * 0.44f, cy + r * 0.24f)
                lineTo(cx + r * 0.24f, cy + r * 0.46f)
                lineTo(cx - r * 0.46f, cy + r * 0.44f)
            }
            drawLine(pal.accent, Offset(cx - r * 0.38f, cy - r * 0.34f), Offset(cx + r * 0.28f, cy - r * 0.34f), (2.0f * s).coerceAtLeast(1.1f))
            drawLine(pal.accent, Offset(cx - r * 0.38f, cy + r * 0.34f), Offset(cx + r * 0.28f, cy + r * 0.34f), (2.0f * s).coerceAtLeast(1.1f))
        }
        ZombieClass.HEAVY -> {
            // Широкая чёрная шестиугольная кираса + высокий взрывозащитный горжет с ярко-жёлтым кантом
            drawPoly(pal.armorDark, pal.ink, strokeW * 1.15f) {
                moveTo(cx - r * 0.68f, cy - r * 0.68f)
                lineTo(cx + r * 0.28f, cy - r * 0.72f)
                lineTo(cx + r * 0.66f, cy - r * 0.44f)
                lineTo(cx + r * 0.66f, cy + r * 0.44f)
                lineTo(cx + r * 0.28f, cy + r * 0.72f)
                lineTo(cx - r * 0.68f, cy + r * 0.68f)
            }
            drawPoly(mainCol, pal.armorLight.copy(alpha = 0.65f), strokeW * 0.9f) {
                moveTo(cx - r * 0.56f, cy - r * 0.56f)
                lineTo(cx + r * 0.24f, cy - r * 0.58f)
                lineTo(cx + r * 0.52f, cy - r * 0.34f)
                lineTo(cx + r * 0.52f, cy + r * 0.34f)
                lineTo(cx + r * 0.24f, cy + r * 0.58f)
                lineTo(cx - r * 0.56f, cy + r * 0.56f)
            }
            // Поднятый чёрный бронированный горжет позади головы с ярко-жёлтой кромкой
            drawPoly(pal.armorLight, pal.ink, strokeW) {
                moveTo(cx - r * 0.52f, cy - r * 0.54f)
                lineTo(cx - r * 0.14f, cy - r * 0.62f)
                lineTo(cx - r * 0.04f, cy - r * 0.42f)
                lineTo(cx - r * 0.34f, cy - r * 0.36f)
                lineTo(cx - r * 0.34f, cy + r * 0.36f)
                lineTo(cx - r * 0.04f, cy + r * 0.42f)
                lineTo(cx - r * 0.14f, cy + r * 0.62f)
                lineTo(cx - r * 0.52f, cy + r * 0.54f)
            }
            drawLine(pal.accent, Offset(cx - r * 0.46f, cy - r * 0.46f), Offset(cx - r * 0.46f, cy + r * 0.46f), (2.1f * s).coerceAtLeast(1.2f), StrokeCap.Butt)
        }
    }
}

private fun DrawScope.drawOperativeHelmet(
    cx: Float,
    cy: Float,
    r: Float,
    s: Float,
    cls: ZombieClass,
    pal: OperativePalette,
    isLocal: Boolean,
    visorAlpha: Float = 1f
) {
    val strokeW = (1.25f * s).coerceAtLeast(1f)
    val va = visorAlpha.coerceIn(0.22f, 1f)
    // Тень шлема на бронежилете
    drawCircle(Color.Black.copy(alpha = 0.42f), r * 0.56f, Offset(cx + r * 0.04f, cy + r * 0.05f))

    when (cls) {
        ZombieClass.ASSAULT -> {
            // Активные наушники Peltor по бокам шлема (мгновенно отличают солдата от «амогуса»)
            drawRoundRect(
                color = pal.ink,
                topLeft = Offset(cx - r * 0.22f, cy - r * 0.58f),
                size = Size(r * 0.34f, r * 0.24f),
                cornerRadius = CornerRadius(2.2f * s, 2.2f * s)
            )
            drawRoundRect(
                color = Color(0xFF475569),
                topLeft = Offset(cx - r * 0.17f, cy - r * 0.54f),
                size = Size(r * 0.24f, r * 0.16f),
                cornerRadius = CornerRadius(1.5f * s, 1.5f * s)
            )
            drawRoundRect(
                color = pal.ink,
                topLeft = Offset(cx - r * 0.22f, cy + r * 0.34f),
                size = Size(r * 0.34f, r * 0.24f),
                cornerRadius = CornerRadius(2.2f * s, 2.2f * s)
            )
            drawRoundRect(
                color = Color(0xFF475569),
                topLeft = Offset(cx - r * 0.17f, cy + r * 0.38f),
                size = Size(r * 0.24f, r * 0.16f),
                cornerRadius = CornerRadius(1.5f * s, 1.5f * s)
            )
            // Гранёный купол шлема Ops-Core FAST
            drawPoly(pal.armorMid, pal.ink, strokeW) {
                moveTo(cx - r * 0.44f, cy - r * 0.34f)
                lineTo(cx - r * 0.14f, cy - r * 0.46f)
                lineTo(cx + r * 0.30f, cy - r * 0.38f)
                lineTo(cx + r * 0.48f, cy - r * 0.18f)
                lineTo(cx + r * 0.48f, cy + r * 0.18f)
                lineTo(cx + r * 0.30f, cy + r * 0.38f)
                lineTo(cx - r * 0.14f, cy + r * 0.46f)
                lineTo(cx - r * 0.44f, cy + r * 0.34f)
                lineTo(cx - r * 0.50f, cy)
            }
            // Верхняя тактическая ало-красная полоса и крепление ПНВ
            drawLine(pal.accent.copy(alpha = 0.95f * va), Offset(cx - r * 0.38f, cy), Offset(cx + r * 0.24f, cy), (2.4f * s).coerceAtLeast(1.3f), StrokeCap.Butt)
            // ДВЕ раздельные угловатые линзы очков ПНВ спереди (НЕ один овальный визор!)
            val lensCol = pal.visorGlow.copy(alpha = va)
            drawPoly(pal.ink) {
                moveTo(cx + r * 0.28f, cy - r * 0.36f)
                lineTo(cx + r * 0.58f, cy - r * 0.26f)
                lineTo(cx + r * 0.58f, cy - r * 0.05f)
                lineTo(cx + r * 0.30f, cy - r * 0.08f)
            }
            drawPoly(lensCol) {
                moveTo(cx + r * 0.34f, cy - r * 0.30f)
                lineTo(cx + r * 0.53f, cy - r * 0.23f)
                lineTo(cx + r * 0.53f, cy - r * 0.09f)
                lineTo(cx + r * 0.35f, cy - r * 0.11f)
            }
            drawPoly(pal.ink) {
                moveTo(cx + r * 0.28f, cy + r * 0.36f)
                lineTo(cx + r * 0.58f, cy + r * 0.26f)
                lineTo(cx + r * 0.58f, cy + r * 0.05f)
                lineTo(cx + r * 0.30f, cy + r * 0.08f)
            }
            drawPoly(lensCol) {
                moveTo(cx + r * 0.34f, cy + r * 0.30f)
                lineTo(cx + r * 0.53f, cy + r * 0.23f)
                lineTo(cx + r * 0.53f, cy + r * 0.09f)
                lineTo(cx + r * 0.35f, cy + r * 0.11f)
            }
        }

        ZombieClass.MEDIC -> {
            // Парные респираторные фильтры, выступающие вперёд по бокам щёк
            for (sign in listOf(-1f, 1f)) {
                drawCircle(pal.ink, r * 0.20f, Offset(cx + r * 0.34f, cy + sign * r * 0.34f))
                drawCircle(pal.armorDark, r * 0.15f, Offset(cx + r * 0.34f, cy + sign * r * 0.34f))
                drawCircle(pal.accent.copy(alpha = va), r * 0.08f, Offset(cx + r * 0.36f, cy + sign * r * 0.34f))
            }
            // Чёрный угловатый био-шлем с яркой зелёной полосой гребня и V-визором
            drawPoly(pal.armorMid, pal.ink, strokeW) {
                moveTo(cx - r * 0.46f, cy - r * 0.32f)
                lineTo(cx - r * 0.12f, cy - r * 0.44f)
                lineTo(cx + r * 0.32f, cy - r * 0.36f)
                lineTo(cx + r * 0.52f, cy)
                lineTo(cx + r * 0.32f, cy + r * 0.36f)
                lineTo(cx - r * 0.12f, cy + r * 0.44f)
                lineTo(cx - r * 0.46f, cy + r * 0.32f)
            }
            // Графитовый центральный гребень с ярким зелёным диодом
            drawLine(pal.armorDark, Offset(cx - r * 0.42f, cy), Offset(cx + r * 0.22f, cy), (3.0f * s).coerceAtLeast(1.5f), StrokeCap.Butt)
            drawLine(pal.accent.copy(alpha = va), Offset(cx - r * 0.34f, cy), Offset(cx + r * 0.16f, cy), (2.0f * s).coerceAtLeast(1.1f), StrokeCap.Round)
            // Узкая V-образная изумрудная полоса визора на передней грани
            val vCol = pal.visorGlow.copy(alpha = va)
            drawLine(pal.ink, Offset(cx + r * 0.24f, cy - r * 0.30f), Offset(cx + r * 0.47f, cy), (3.2f * s).coerceAtLeast(1.8f), StrokeCap.Round)
            drawLine(pal.ink, Offset(cx + r * 0.24f, cy + r * 0.30f), Offset(cx + r * 0.47f, cy), (3.2f * s).coerceAtLeast(1.8f), StrokeCap.Round)
            drawLine(vCol, Offset(cx + r * 0.26f, cy - r * 0.27f), Offset(cx + r * 0.46f, cy), (1.8f * s).coerceAtLeast(1.1f), StrokeCap.Round)
            drawLine(vCol, Offset(cx + r * 0.26f, cy + r * 0.27f), Offset(cx + r * 0.46f, cy), (1.8f * s).coerceAtLeast(1.1f), StrokeCap.Round)
        }

        ZombieClass.HEAVY -> {
            // Массивный гранёный шестиугольный шлем джаггернаута / EOD
            drawPoly(pal.armorMid, pal.ink, strokeW * 1.15f) {
                moveTo(cx - r * 0.46f, cy - r * 0.40f)
                lineTo(cx + r * 0.14f, cy - r * 0.48f)
                lineTo(cx + r * 0.54f, cy - r * 0.28f)
                lineTo(cx + r * 0.58f, cy + r * 0.28f)
                lineTo(cx + r * 0.14f, cy + r * 0.48f)
                lineTo(cx - r * 0.46f, cy + r * 0.40f)
            }
            // Внутренняя бронепластина крыши шлема + две ярко-жёлтые боевые полосы
            drawPoly(pal.armorLight, pal.ink, strokeW * 0.8f) {
                moveTo(cx - r * 0.32f, cy - r * 0.26f)
                lineTo(cx + r * 0.20f, cy - r * 0.30f)
                lineTo(cx + r * 0.38f, cy - r * 0.16f)
                lineTo(cx + r * 0.38f, cy + r * 0.16f)
                lineTo(cx + r * 0.20f, cy + r * 0.30f)
                lineTo(cx - r * 0.32f, cy + r * 0.26f)
            }
            drawLine(pal.accent.copy(alpha = 0.95f * va), Offset(cx - r * 0.24f, cy - r * 0.14f), Offset(cx + r * 0.24f, cy - r * 0.14f), (1.8f * s).coerceAtLeast(1.1f), StrokeCap.Butt)
            drawLine(pal.accent.copy(alpha = 0.95f * va), Offset(cx - r * 0.24f, cy + r * 0.14f), Offset(cx + r * 0.24f, cy + r * 0.14f), (1.8f * s).coerceAtLeast(1.1f), StrokeCap.Butt)
            // Узкая боевая щель под лобным козырьком (#38BDF8)
            val slitColor = (if (isLocal) pal.visorGlow else pal.accent).copy(alpha = va)
            drawLine(pal.ink, Offset(cx + r * 0.44f, cy - r * 0.27f), Offset(cx + r * 0.44f, cy + r * 0.27f), (3.4f * s).coerceAtLeast(1.8f), StrokeCap.Butt)
            drawLine(slitColor, Offset(cx + r * 0.46f, cy - r * 0.23f), Offset(cx + r * 0.46f, cy + r * 0.23f), (1.8f * s).coerceAtLeast(1.1f), StrokeCap.Butt)
            drawLine(Color.White.copy(alpha = 0.85f * va), Offset(cx + r * 0.46f, cy - r * 0.12f), Offset(cx + r * 0.46f, cy + r * 0.12f), (0.9f * s).coerceAtLeast(0.7f), StrokeCap.Round)
        }
    }
}

/**
 * Отрисовка павшего оперативника в сцене гибели с сохранением класса, брони, цветов и оружия.
 * До момента отрыва целевая рука рисуется как часть позы; после отрыва остаётся только разорванное плечо.
 */
internal fun DrawScope.drawFallenOperativeRig(
    cx: Float,
    cy: Float,
    r: Float,
    angleDeg: Float,
    cls: ZombieClass,
    weapon: ZombieWeaponDef?,
    weaponTier: ZombieItemTier,
    isLocal: Boolean,
    collapseFrac: Float,
    legBuckle: Float,
    armDetached: Boolean,
    fragments: Array<ZombieDeathFinalePlayer.FallenFragment>,
    targetArmSide: Int,
    intactArmShScreen: Offset,
    intactArmHandScreen: Offset,
    weaponDropped: Boolean,
    weaponScreenPos: Offset,
    weaponAngleDeg: Float
) {
    val s = (r / 15f).coerceAtLeast(0.35f)
    val pal = operativePaletteFor(cls)
    val gloveLight = Color(0xFFEAF6FF)
    val armW = (r * (if (cls == ZombieClass.HEAVY) 0.34f else 0.30f)).coerceAtLeast(2.4f)

    // 1. Выскользнувшее оружие на полу (отдельным визуальным слоем, инвентарь не трогаем)
    if (weaponDropped && weapon != null) {
        withTransform({
            rotate(degrees = weaponAngleDeg, pivot = weaponScreenPos)
        }) {
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.38f),
                topLeft = Offset(weaponScreenPos.x - r * 0.15f + 2f * s, weaponScreenPos.y - r * 0.22f + 3f * s),
                size = Size(r * 1.65f, r * 0.44f),
                cornerRadius = CornerRadius(3f * s, 3f * s)
            )
            drawTopDownWeaponDetailed(weaponScreenPos.x - r * 0.65f, weaponScreenPos.y, r * 0.94f, s, weapon, weaponTier)
        }
    }

    // 2. Тень павшего бойца (слегка расширяется при падении плашмя)
    val shadowSpread = 1.08f + 0.34f * collapseFrac
    drawCircle(Color.Black.copy(alpha = 0.45f), r * shadowSpread, Offset(cx + 2.5f * s, cy + 3.5f * s))

    // 3. Целая целевая рука ДО отрыва рисуется в тех же мировых координатах, что и будущий оторванный объект!
    if (!armDetached) {
        drawOperativeLimbSegment(
            sh = intactArmShScreen,
            hand = intactArmHandScreen,
            armW = armW,
            s = s,
            armorDark = pal.ink,
            armorMid = pal.armorMid,
            accent = pal.accent,
            gloveLight = gloveLight
        )
    }

    withTransform({
        rotate(degrees = angleDeg, pivot = Offset(cx, cy))
    }) {
        // Подламывающиеся ноги и ботинки (до отрыва на теле; после отрыва — отдельный мировой объект в лапах зомби + кровавый обрубок!)
        val bootCol = Color(0xFF0F172A)
        val legOut = r * (0.28f + 0.84f * collapseFrac)
        val legSplay = r * (0.44f + 0.24f * legBuckle)
        if (!fragments[1].active) {
            drawRoundRect(
                color = pal.armorDark,
                topLeft = Offset(cx - legOut - r * 0.44f, cy - legSplay - r * 0.16f),
                size = Size(r * 0.90f, r * 0.34f),
                cornerRadius = CornerRadius(r * 0.14f, r * 0.14f)
            )
            drawRoundRect(
                color = bootCol,
                topLeft = Offset(cx - legOut - r * 0.56f, cy - legSplay - r * 0.15f),
                size = Size(r * 0.44f, r * 0.32f),
                cornerRadius = CornerRadius(r * 0.12f, r * 0.12f)
            )
        } else {
            val lHip = Offset(cx - r * 0.58f, cy - legSplay * 0.86f)
            drawCircle(Color(0xFF4C0A15), r * 0.30f, lHip)
            drawCircle(Color(0xFF991B1B), r * 0.19f, lHip)
        }
        if (!fragments[2].active) {
            drawRoundRect(
                color = pal.armorDark,
                topLeft = Offset(cx - legOut * 0.86f - r * 0.42f, cy + legSplay * 0.78f - r * 0.16f),
                size = Size(r * 0.86f, r * 0.34f),
                cornerRadius = CornerRadius(r * 0.14f, r * 0.14f)
            )
            drawRoundRect(
                color = bootCol,
                topLeft = Offset(cx - legOut * 0.86f - r * 0.54f, cy + legSplay * 0.78f - r * 0.15f),
                size = Size(r * 0.44f, r * 0.32f),
                cornerRadius = CornerRadius(r * 0.12f, r * 0.12f)
            )
        } else {
            val rHip = Offset(cx - r * 0.50f, cy + legSplay * 0.74f)
            drawCircle(Color(0xFF4C0A15), r * 0.30f, rHip)
            drawCircle(Color(0xFF991B1B), r * 0.19f, rHip)
        }
        // Вторая рука раскидывается в сторону по мере падения (исчезает с тела в момент отрыва — без дубля!)
        val otherSign = -targetArmSide.toFloat()
        val shoulderOffsetY = when (cls) {
            ZombieClass.ASSAULT -> r * 0.56f
            ZombieClass.MEDIC -> r * 0.59f
            ZombieClass.HEAVY -> r * 0.72f
        }
        if (!fragments[0].active) {
            val otherSh = Offset(cx + r * 0.08f, cy + otherSign * shoulderOffsetY)
            val otherHand = Offset(
                cx + r * (0.86f - 0.52f * collapseFrac),
                cy + otherSign * r * (0.14f + 1.38f * collapseFrac)
            )
            drawOperativeLimbSegment(otherSh, otherHand, armW, s, pal.ink, pal.armorMid, pal.accent, gloveLight)
        }

        // Ранец, наплечники, нагрудная броня класса
        drawOperativeBackpack(cx, cy, r, s, cls, pal.armorDark, pal.accent)

        if (!fragments[0].active) {
            drawOperativePauldron(cx, cy, otherSign, shoulderOffsetY, r, s, cls, pal, hurt = false)
        } else {
            val otherStump = Offset(cx + r * 0.06f, cy + otherSign * shoulderOffsetY)
            drawCircle(Color(0xFF4C0A15), r * 0.30f, otherStump)
            drawCircle(Color(0xFF991B1B), r * 0.20f, otherStump)
        }
        if (!armDetached) {
            drawOperativePauldron(cx, cy, targetArmSide.toFloat(), shoulderOffsetY, r, s, cls, pal, hurt = false)
        } else {
            val stumpOff = Offset(cx + r * 0.06f, cy + targetArmSide * shoulderOffsetY)
            drawCircle(Color(0xFF4C0A15), r * 0.30f, stumpOff)
            drawCircle(Color(0xFF991B1B), r * 0.20f, stumpOff)
        }

        if (!weaponDropped && weapon != null) {
            drawTopDownWeaponDetailed(cx, cy, r, s, weapon, weaponTier)
        }

        drawOperativeChestPlate(cx, cy, r, s, cls, pal, hurt = collapseFrac < 0.25f)

        // Шлем слегка запрокидывается, оптика/визор мягко притухают
        val helmOffX = r * (0.16f * collapseFrac)
        val helmOffY = r * (0.08f * collapseFrac * -targetArmSide)
        drawOperativeHelmet(
            cx = cx + helmOffX,
            cy = cy + helmOffY,
            r = r,
            s = s,
            cls = cls,
            pal = pal,
            isLocal = isLocal,
            visorAlpha = (1f - 0.68f * collapseFrac).coerceIn(0.24f, 1f)
        )
    }
}

private fun DrawScope.drawOperativeLimbSegment(
    sh: Offset,
    hand: Offset,
    armW: Float,
    s: Float,
    armorDark: Color,
    armorMid: Color,
    accent: Color,
    gloveLight: Color
) {
    val dx = hand.x - sh.x
    val dy = hand.y - sh.y
    val wrist = Offset(sh.x + dx * 0.72f, sh.y + dy * 0.72f)
    val stripeA = Offset(sh.x + dx * 0.28f, sh.y + dy * 0.28f)
    val stripeB = Offset(sh.x + dx * 0.64f, sh.y + dy * 0.64f)

    // Бронерукав
    drawLine(armorDark, sh, wrist, armW + 1.8f * s, StrokeCap.Round)
    drawLine(armorMid, sh, wrist, armW, StrokeCap.Round)
    drawLine(accent, stripeA, stripeB, (armW * 0.36f).coerceAtLeast(1.4f), StrokeCap.Round)

    // Светлая читаемая тактическая перчатка на конце
    drawLine(armorDark, wrist, hand, armW * 0.96f + 1.8f * s, StrokeCap.Round)
    drawLine(gloveLight, wrist, hand, armW * 0.88f, StrokeCap.Round)
    drawCircle(armorDark, (armW * 0.56f + 0.9f * s), hand)
    drawCircle(gloveLight, armW * 0.50f, hand)
}

/**
 * Единственный мировой объект оторванной руки бойца в сцене перетягивания.
 * Локальный -X: разорванный край рукава; +X: светлая контрастная перчатка с пальцами.
 */
internal fun DrawScope.drawSeveredOperativeArm(
    cx: Float,
    cy: Float,
    angleDeg: Float,
    halfLenPx: Float,
    s: Float,
    cls: ZombieClass,
    tensionFrac: Float
) {
    val pal = operativePaletteFor(cls)
    val accent = pal.accent
    val armorDark = pal.ink
    val armorMid = pal.armorMid
    val gloveLight = Color(0xFFF1F8FF)
    val gloveTrim = Color(0xFFCBD5E1)
    val armW = (5.4f * s).coerceAtLeast(3.6f)

    // Тень под приподнятой рукой
    drawLine(
        color = Color.Black.copy(alpha = 0.42f),
        start = Offset(cx - cos(angleDeg * PI.toFloat() / 180f) * halfLenPx + 2.2f * s, cy - sin(angleDeg * PI.toFloat() / 180f) * halfLenPx + 3.4f * s),
        end = Offset(cx + cos(angleDeg * PI.toFloat() / 180f) * halfLenPx + 2.2f * s, cy + sin(angleDeg * PI.toFloat() / 180f) * halfLenPx + 3.4f * s),
        strokeWidth = armW + 1.4f * s,
        cap = StrokeCap.Round
    )

    withTransform({
        rotate(degrees = angleDeg, pivot = Offset(cx, cy))
    }) {
        val startX = cx - halfLenPx
        val wristX = cx + halfLenPx * 0.34f
        val palmX = cx + halfLenPx * 0.78f
        val tipX = cx + halfLenPx * 1.06f

        // Лёгкий контрастный ободок натяжения, чтобы центр схватки всегда читался даже на миниатюре
        if (tensionFrac > 0.35f) {
            drawLine(
                color = Color.White.copy(alpha = (tensionFrac - 0.35f).coerceIn(0f, 0.38f)),
                start = Offset(startX, cy),
                end = Offset(tipX, cy),
                strokeWidth = armW + 4.2f * s,
                cap = StrokeCap.Round
            )
        }

        // 1. Разорванный проксимальный край (тёмно-красный срез мышцы/рукава)
        drawCircle(Color(0xFF4C0A15), armW * 0.68f, Offset(startX, cy))
        drawCircle(Color(0xFFB91C1C), armW * 0.44f, Offset(startX - 0.8f * s, cy))

        // 2. Бронированное предплечье с цветами и полосой класса
        drawLine(armorDark, Offset(startX + 1.5f * s, cy), Offset(wristX, cy), armW + 2.2f * s, StrokeCap.Round)
        drawLine(armorMid, Offset(startX + 1.5f * s, cy), Offset(wristX, cy), armW, StrokeCap.Round)
        // Классовая полоска и манжета наруча
        drawLine(accent, Offset(startX + halfLenPx * 0.26f, cy), Offset(wristX - 1.5f * s, cy), (armW * 0.42f).coerceAtLeast(1.8f), StrokeCap.Round)
        drawLine(Color(0xFF94A3B8), Offset(wristX - 1.6f * s, cy - armW * 0.44f), Offset(wristX - 1.6f * s, cy + armW * 0.44f), (1.8f * s).coerceAtLeast(1.1f), StrokeCap.Round)

        // 3. Яркая светлая тактическая перчатка с выразительной кистью и пальцами
        drawLine(armorDark, Offset(wristX, cy), Offset(palmX, cy), armW * 1.05f + 2.2f * s, StrokeCap.Round)
        drawLine(gloveLight, Offset(wristX, cy), Offset(palmX, cy), armW * 0.96f, StrokeCap.Round)
        // Ладонь и костяшки
        drawCircle(armorDark, armW * 0.64f + 1.0f * s, Offset(palmX, cy))
        drawCircle(gloveLight, armW * 0.58f, Offset(palmX, cy))
        drawLine(gloveTrim, Offset(palmX - 1.0f * s, cy - armW * 0.36f), Offset(palmX - 1.0f * s, cy + armW * 0.36f), (1.5f * s).coerceAtLeast(1f), StrokeCap.Round)
        // Пальцы и отведённый большой палец (узнаваемый силуэт кисти на миниатюре!)
        val fingerW = (1.9f * s).coerceAtLeast(1.2f)
        drawLine(armorDark, Offset(palmX, cy - armW * 0.24f), Offset(tipX, cy - armW * 0.28f), fingerW + 1.2f * s, StrokeCap.Round)
        drawLine(gloveLight, Offset(palmX, cy - armW * 0.24f), Offset(tipX, cy - armW * 0.28f), fingerW, StrokeCap.Round)
        drawLine(armorDark, Offset(palmX, cy + armW * 0.04f), Offset(tipX + 0.8f * s, cy + armW * 0.04f), fingerW + 1.2f * s, StrokeCap.Round)
        drawLine(gloveLight, Offset(palmX, cy + armW * 0.04f), Offset(tipX + 0.8f * s, cy + armW * 0.04f), fingerW, StrokeCap.Round)
        drawLine(armorDark, Offset(palmX, cy + armW * 0.30f), Offset(palmX + halfLenPx * 0.22f, cy + armW * 0.62f), fingerW + 1.2f * s, StrokeCap.Round)
        drawLine(gloveLight, Offset(palmX, cy + armW * 0.30f), Offset(palmX + halfLenPx * 0.22f, cy + armW * 0.62f), fingerW, StrokeCap.Round)
    }
}

/**
 * Оторванная нога бойца в мировых координатах (утаскивается и грызётся зомби в лапах).
 * Локальный -X: разорванный край бедра; +X: тяжёлый тактический ботинок с мыском.
 */
internal fun DrawScope.drawSeveredOperativeLeg(
    cx: Float,
    cy: Float,
    angleDeg: Float,
    halfLenPx: Float,
    s: Float,
    cls: ZombieClass,
    tensionFrac: Float
) {
    val pal = operativePaletteFor(cls)
    val legW = (6.2f * s).coerceAtLeast(4.0f)
    val rad = angleDeg * (PI.toFloat() / 180f)
    val c = cos(rad)
    val sn = sin(rad)

    // Тень под приподнятой ногой
    drawLine(
        color = Color.Black.copy(alpha = 0.42f),
        start = Offset(cx - c * halfLenPx + 2.2f * s, cy - sn * halfLenPx + 3.4f * s),
        end = Offset(cx + c * halfLenPx + 2.2f * s, cy + sn * halfLenPx + 3.4f * s),
        strokeWidth = legW + 1.6f * s,
        cap = StrokeCap.Round
    )

    withTransform({
        rotate(degrees = angleDeg, pivot = Offset(cx, cy))
    }) {
        val hipX = cx - halfLenPx
        val kneeX = cx - halfLenPx * 0.06f
        val ankleX = cx + halfLenPx * 0.44f
        val toeX = cx + halfLenPx * 1.02f

        if (tensionFrac > 0.35f) {
            drawLine(
                color = Color.White.copy(alpha = (tensionFrac - 0.35f).coerceIn(0f, 0.28f)),
                start = Offset(hipX, cy),
                end = Offset(toeX, cy),
                strokeWidth = legW + 3.4f * s,
                cap = StrokeCap.Round
            )
        }

        // 1. Разорванный срез бедра (выразительный тёмно-алый край с яркой сердцевиной)
        drawCircle(Color(0xFF4C0A15), legW * 0.74f, Offset(hipX, cy))
        drawCircle(Color(0xFFDC2626), legW * 0.48f, Offset(hipX - 0.8f * s, cy))

        // 2. Бронированное бедро, голень, контрастный наколенник и яркая полоска класса
        drawLine(pal.ink, Offset(hipX + 1.5f * s, cy), Offset(ankleX, cy), legW + 2.4f * s, StrokeCap.Round)
        drawLine(pal.armorMid, Offset(hipX + 1.5f * s, cy), Offset(ankleX, cy), legW, StrokeCap.Round)
        drawLine(pal.accent, Offset(hipX + halfLenPx * 0.24f, cy), Offset(ankleX - 1.0f * s, cy), (legW * 0.44f).coerceAtLeast(1.9f), StrokeCap.Round)
        // Наколенник со стальной накладкой
        drawCircle(pal.ink, legW * 0.60f, Offset(kneeX, cy))
        drawCircle(Color(0xFF94A3B8), legW * 0.42f, Offset(kneeX, cy))

        // 3. Тактический ботинок с контрастным светло-стальным мыском и манжетой
        drawRoundRect(
            color = Color(0xFF0F172A),
            topLeft = Offset(ankleX - 1.5f * s, cy - legW * 0.66f),
            size = Size((toeX - ankleX) + 3.8f * s, legW * 1.32f),
            cornerRadius = CornerRadius(3.0f * s, 3.0f * s)
        )
        drawRoundRect(
            color = Color(0xFFCBD5E1),
            topLeft = Offset(ankleX + (toeX - ankleX) * 0.46f, cy - legW * 0.48f),
            size = Size((toeX - ankleX) * 0.56f, legW * 0.96f),
            cornerRadius = CornerRadius(2.4f * s, 2.4f * s)
        )
        // Светлая манжета голенища
        drawLine(
            color = Color(0xFFE2E8F0),
            start = Offset(ankleX + 1.0f * s, cy - legW * 0.46f),
            end = Offset(ankleX + 1.0f * s, cy + legW * 0.46f),
            strokeWidth = (1.8f * s).coerceAtLeast(1.1f),
            cap = StrokeCap.Round
        )
    }
}

internal fun DrawScope.drawTopDownWeaponDetailed(
    cx: Float,
    cy: Float,
    r: Float,
    s: Float,
    weapon: ZombieWeaponDef,
    tier: ZombieItemTier,
    apActive: Boolean = false
): Float {
    val gunDark = Color(0xFF0E1520)
    val gunMetal = when (tier) {
        ZombieItemTier.STANDARD -> Color(0xFF475569)
        ZombieItemTier.RED -> Color(0xFF881919)
        ZombieItemTier.BLACK -> Color(0xFF172033)
    }
    val gunTrim = when {
        apActive -> ZombieShooterEngine.AP_TRACER_COLOR
        tier == ZombieItemTier.STANDARD -> Color(0xFF94A3B8)
        tier == ZombieItemTier.RED -> Color(0xFFEF4444)
        else -> Color(0xFF38BDF8)
    }
    val accent = if (apActive) ZombieShooterEngine.AP_TRACER_COLOR else weapon.tracerColor

    val muzzleX = when (weapon) {
        ZombieWeaponDef.HVM_001_PISTOL -> {
            val len = r * 1.48f
            drawRoundRect(gunDark, Offset(cx + r * 0.42f, cy - r * 0.17f), Size(len - r * 0.42f, r * 0.34f), CornerRadius(2f * s, 2f * s))
            drawRoundRect(gunMetal, Offset(cx + r * 0.48f, cy - r * 0.11f), Size(len - r * 0.56f, r * 0.22f), CornerRadius(1.5f * s, 1.5f * s))
            drawLine(accent, Offset(cx + r * 0.80f, cy), Offset(cx + len - r * 0.08f, cy), (1.8f * s).coerceAtLeast(1f))
            cx + len
        }
        ZombieWeaponDef.MAGNUM_REVOLVER -> {
            val len = r * 1.62f
            // Широкий барабан револьвера + массивный длинный ствол
            drawRoundRect(gunMetal, Offset(cx + r * 0.52f, cy - r * 0.26f), Size(r * 0.36f, r * 0.52f), CornerRadius(3f * s, 3f * s))
            drawRoundRect(gunDark, Offset(cx + r * 0.84f, cy - r * 0.15f), Size(len - r * 0.84f, r * 0.30f), CornerRadius(1.5f * s, 1.5f * s))
            drawLine(gunTrim, Offset(cx + r * 0.56f, cy - r * 0.18f), Offset(cx + r * 0.82f, cy - r * 0.18f), (1.6f * s).coerceAtLeast(1f))
            drawLine(accent, Offset(cx + r * 0.88f, cy), Offset(cx + len, cy), (2.2f * s).coerceAtLeast(1.2f))
            cx + len
        }
        ZombieWeaponDef.MP5_KRAKEN -> {
            val len = r * 1.66f
            drawRoundRect(gunDark, Offset(cx + r * 0.34f, cy - r * 0.20f), Size(len - r * 0.34f, r * 0.40f), CornerRadius(2.5f * s, 2.5f * s))
            drawRoundRect(gunMetal, Offset(cx + r * 0.82f, cy + r * 0.14f), Size(r * 0.28f, r * 0.34f), CornerRadius(1.5f * s, 1.5f * s))
            drawLine(gunTrim, Offset(cx + r * 0.46f, cy - r * 0.05f), Offset(cx + len * 0.92f, cy - r * 0.05f), (2.0f * s).coerceAtLeast(1.2f))
            drawLine(accent, Offset(cx + r * 1.24f, cy), Offset(cx + len, cy), (2.2f * s).coerceAtLeast(1.2f))
            cx + len
        }
        ZombieWeaponDef.PULSE_VECTOR_SMG -> {
            val len = r * 1.58f
            // Угловатый широкий корпус-кожух с интегрированным глушителем
            drawRoundRect(gunDark, Offset(cx + r * 0.36f, cy - r * 0.24f), Size(r * 0.78f, r * 0.48f), CornerRadius(2f * s, 2f * s))
            drawRoundRect(gunMetal, Offset(cx + r * 1.10f, cy - r * 0.16f), Size(len - r * 1.10f, r * 0.32f), CornerRadius(2.5f * s, 2.5f * s))
            drawLine(accent, Offset(cx + r * 0.48f, cy - r * 0.12f), Offset(cx + r * 1.04f, cy - r * 0.12f), (1.8f * s).coerceAtLeast(1f))
            drawLine(gunTrim, Offset(cx + r * 0.48f, cy + r * 0.12f), Offset(cx + r * 1.04f, cy + r * 0.12f), (1.8f * s).coerceAtLeast(1f))
            cx + len
        }
        ZombieWeaponDef.STRIPPER_SHOTGUN -> {
            val len = r * 1.84f
            drawRoundRect(gunDark, Offset(cx + r * 0.22f, cy - r * 0.22f), Size(len - r * 0.22f, r * 0.44f), CornerRadius(2.5f * s, 2.5f * s))
            drawRoundRect(Color(0xFF9A3412), Offset(cx + r * 0.72f, cy - r * 0.18f), Size(r * 0.64f, r * 0.36f), CornerRadius(2f * s, 2f * s))
            drawLine(gunTrim, Offset(cx + r * 1.32f, cy - r * 0.08f), Offset(cx + len, cy - r * 0.08f), (2.2f * s).coerceAtLeast(1.3f))
            drawLine(gunTrim, Offset(cx + r * 1.32f, cy + r * 0.08f), Offset(cx + len, cy + r * 0.08f), (2.2f * s).coerceAtLeast(1.3f))
            cx + len
        }
        ZombieWeaponDef.SCALPEL_FLECHETTE -> {
            val len = r * 1.90f
            // Барабан-диск сбоку + узкий кожух флешетт-ствола
            drawCircle(Color(0xFF1F2937), r * 0.36f, Offset(cx + r * 0.86f, cy + r * 0.22f))
            drawCircle(gunTrim, r * 0.36f, Offset(cx + r * 0.86f, cy + r * 0.22f), style = Stroke((1.2f * s).coerceAtLeast(1f)))
            drawRoundRect(gunDark, Offset(cx + r * 0.24f, cy - r * 0.20f), Size(len - r * 0.24f, r * 0.40f), CornerRadius(2.5f * s, 2.5f * s))
            drawLine(accent, Offset(cx + r * 0.70f, cy), Offset(cx + len - r * 0.06f, cy), (2.6f * s).coerceAtLeast(1.4f))
            cx + len
        }
        ZombieWeaponDef.BASTION_DOUBLE_BARREL -> {
            val len = r * 1.60f
            // Короткая широкая горизонтальная двустволка-обрез
            drawRoundRect(Color(0xFF7C2D12), Offset(cx + r * 0.26f, cy - r * 0.20f), Size(r * 0.50f, r * 0.40f), CornerRadius(2f * s, 2f * s))
            drawRoundRect(gunDark, Offset(cx + r * 0.68f, cy - r * 0.25f), Size(len - r * 0.68f, r * 0.50f), CornerRadius(2f * s, 2f * s))
            drawLine(gunTrim, Offset(cx + r * 0.76f, cy - r * 0.11f), Offset(cx + len, cy - r * 0.11f), (2.6f * s).coerceAtLeast(1.4f))
            drawLine(gunTrim, Offset(cx + r * 0.76f, cy + r * 0.11f), Offset(cx + len, cy + r * 0.11f), (2.6f * s).coerceAtLeast(1.4f))
            drawLine(accent, Offset(cx + r * 0.78f, cy), Offset(cx + len - r * 0.12f, cy), (1.3f * s).coerceAtLeast(0.9f))
            cx + len
        }
        ZombieWeaponDef.MIXMASTER_AR -> {
            val len = r * 1.96f
            drawRoundRect(gunDark, Offset(cx + r * 0.22f, cy - r * 0.20f), Size(len - r * 0.22f, r * 0.40f), CornerRadius(2.5f * s, 2.5f * s))
            drawRoundRect(gunMetal, Offset(cx + r * 0.44f, cy - r * 0.15f), Size(r * 0.94f, r * 0.30f), CornerRadius(2f * s, 2f * s))
            drawRoundRect(gunTrim, Offset(cx + r * 0.56f, cy - r * 0.10f), Size(r * 0.34f, r * 0.20f), CornerRadius(1.5f * s, 1.5f * s))
            drawLine(accent, Offset(cx + r * 1.38f, cy), Offset(cx + len - r * 0.08f, cy), (2.4f * s).coerceAtLeast(1.4f))
            drawRoundRect(gunTrim, Offset(cx + len - r * 0.14f, cy - r * 0.14f), Size(r * 0.14f, r * 0.28f), CornerRadius(1f * s, 1f * s))
            cx + len
        }
        ZombieWeaponDef.VALKYRIE_CARBINE -> {
            val len = r * 1.78f
            // Компактный буллпап-карабин со скошенным цевьём
            drawRoundRect(gunDark, Offset(cx + r * 0.14f, cy - r * 0.22f), Size(r * 1.24f, r * 0.44f), CornerRadius(3f * s, 3f * s))
            drawRoundRect(gunMetal, Offset(cx + r * 0.24f, cy - r * 0.15f), Size(r * 0.96f, r * 0.30f), CornerRadius(2f * s, 2f * s))
            drawLine(accent, Offset(cx + r * 1.34f, cy), Offset(cx + len, cy), (2.4f * s).coerceAtLeast(1.3f))
            drawLine(gunTrim, Offset(cx + r * 0.46f, cy - r * 0.17f), Offset(cx + r * 1.18f, cy - r * 0.17f), (1.8f * s).coerceAtLeast(1f))
            cx + len
        }
        ZombieWeaponDef.SPECTRE_DMR -> {
            val len = r * 2.18f
            drawRoundRect(gunDark, Offset(cx + r * 0.18f, cy - r * 0.18f), Size(len - r * 0.18f, r * 0.36f), CornerRadius(2f * s, 2f * s))
            drawRoundRect(gunMetal, Offset(cx + r * 0.42f, cy - r * 0.13f), Size(r * 0.88f, r * 0.26f), CornerRadius(1.5f * s, 1.5f * s))
            // Оптика и перфорированный ствол
            drawRoundRect(gunTrim, Offset(cx + r * 0.48f, cy - r * 0.20f), Size(r * 0.56f, r * 0.16f), CornerRadius(1.5f * s, 1.5f * s))
            drawLine(accent, Offset(cx + r * 1.32f, cy), Offset(cx + len - r * 0.10f, cy), (2.2f * s).coerceAtLeast(1.2f))
            drawRoundRect(gunTrim, Offset(cx + len - r * 0.18f, cy - r * 0.13f), Size(r * 0.18f, r * 0.26f), CornerRadius(1.2f * s, 1.2f * s))
            cx + len
        }
        ZombieWeaponDef.HOTSPOT_LMG -> {
            val len = r * 2.08f
            drawRoundRect(Color(0xFF1F2937), Offset(cx + r * 0.62f, cy - r * 0.46f), Size(r * 0.52f, r * 0.92f), CornerRadius(3f * s, 3f * s))
            drawRoundRect(gunTrim.copy(alpha = 0.6f), Offset(cx + r * 0.62f, cy - r * 0.46f), Size(r * 0.52f, r * 0.92f), CornerRadius(3f * s, 3f * s), style = Stroke((1.2f * s).coerceAtLeast(1f)))
            drawRoundRect(gunDark, Offset(cx + r * 0.20f, cy - r * 0.24f), Size(len - r * 0.20f, r * 0.48f), CornerRadius(2.5f * s, 2.5f * s))
            drawLine(gunTrim, Offset(cx + r * 1.16f, cy - r * 0.09f), Offset(cx + len, cy - r * 0.09f), (2.4f * s).coerceAtLeast(1.4f))
            drawLine(accent, Offset(cx + r * 1.16f, cy + r * 0.09f), Offset(cx + len, cy + r * 0.09f), (2.4f * s).coerceAtLeast(1.4f))
            cx + len
        }
        ZombieWeaponDef.ROTARY_MINIGUN -> {
            val len = r * 2.18f
            // Привод мотора + связка из 3 видимых верхних стволов ротора + хомут
            drawRoundRect(gunDark, Offset(cx + r * 0.26f, cy - r * 0.34f), Size(r * 0.84f, r * 0.68f), CornerRadius(4f * s, 4f * s))
            drawRoundRect(gunMetal, Offset(cx + r * 0.36f, cy - r * 0.24f), Size(r * 0.66f, r * 0.48f), CornerRadius(3f * s, 3f * s))
            for (dy in listOf(-0.15f, 0f, 0.15f)) {
                drawLine(gunTrim, Offset(cx + r * 1.06f, cy + dy * r), Offset(cx + len, cy + dy * r), (2.0f * s).coerceAtLeast(1.2f))
            }
            drawRoundRect(accent, Offset(cx + r * 1.54f, cy - r * 0.24f), Size(r * 0.14f, r * 0.48f), CornerRadius(1.5f * s, 1.5f * s))
            drawRoundRect(gunDark, Offset(cx + len - r * 0.14f, cy - r * 0.24f), Size(r * 0.14f, r * 0.48f), CornerRadius(1.5f * s, 1.5f * s))
            cx + len
        }
        ZombieWeaponDef.HEAVY_AUTOCANNON -> {
            val len = r * 2.16f
            // Мощный толстый ствол автопушки + боковой короб снарядов + раструб дульного тормоза
            drawRoundRect(Color(0xFF1F2937), Offset(cx + r * 0.56f, cy + r * 0.14f), Size(r * 0.56f, r * 0.42f), CornerRadius(2.5f * s, 2.5f * s))
            drawRoundRect(gunDark, Offset(cx + r * 0.18f, cy - r * 0.26f), Size(len - r * 0.36f, r * 0.52f), CornerRadius(2.5f * s, 2.5f * s))
            drawRoundRect(gunMetal, Offset(cx + r * 0.32f, cy - r * 0.18f), Size(r * 0.92f, r * 0.36f), CornerRadius(2f * s, 2f * s))
            drawLine(accent, Offset(cx + r * 1.24f, cy), Offset(cx + len - r * 0.16f, cy), (3.6f * s).coerceAtLeast(2.0f))
            drawRoundRect(gunTrim, Offset(cx + len - r * 0.24f, cy - r * 0.26f), Size(r * 0.24f, r * 0.52f), CornerRadius(2f * s, 2f * s))
            cx + len
        }
        ZombieWeaponDef.JUPITER_SNIPER -> {
            val len = r * 2.34f
            drawRoundRect(gunDark, Offset(cx + r * 0.18f, cy - r * 0.17f), Size(len - r * 0.18f, r * 0.34f), CornerRadius(2f * s, 2f * s))
            drawRoundRect(gunMetal, Offset(cx + r * 0.38f, cy - r * 0.13f), Size(r * 0.98f, r * 0.26f), CornerRadius(1.5f * s, 1.5f * s))
            drawRoundRect(gunTrim, Offset(cx + r * 0.52f, cy - r * 0.25f), Size(r * 0.72f, r * 0.20f), CornerRadius(2f * s, 2f * s))
            drawLine(accent, Offset(cx + r * 1.38f, cy - r * 0.08f), Offset(cx + len, cy - r * 0.08f), (1.8f * s).coerceAtLeast(1.1f))
            drawLine(accent, Offset(cx + r * 1.38f, cy + r * 0.08f), Offset(cx + len, cy + r * 0.08f), (1.8f * s).coerceAtLeast(1.1f))
            drawRoundRect(gunTrim, Offset(cx + len - r * 0.18f, cy - r * 0.16f), Size(r * 0.18f, r * 0.32f), CornerRadius(1.2f * s, 1.2f * s))
            cx + len
        }
        ZombieWeaponDef.FROSTLINE_AMR -> {
            val len = r * 2.48f
            // Крупнокалиберный корпус + массивный Т-образный дульный тормоз
            drawRoundRect(gunDark, Offset(cx + r * 0.14f, cy - r * 0.22f), Size(r * 1.28f, r * 0.44f), CornerRadius(2.5f * s, 2.5f * s))
            drawRoundRect(gunMetal, Offset(cx + r * 0.32f, cy - r * 0.16f), Size(r * 0.94f, r * 0.32f), CornerRadius(2f * s, 2f * s))
            drawLine(gunDark, Offset(cx + r * 1.38f, cy), Offset(cx + len - r * 0.22f, cy), (4.2f * s).coerceAtLeast(2.2f))
            drawLine(accent, Offset(cx + r * 1.38f, cy), Offset(cx + len - r * 0.22f, cy), (2.0f * s).coerceAtLeast(1.1f))
            // Огромный дульный тормоз
            drawRoundRect(gunTrim, Offset(cx + len - r * 0.28f, cy - r * 0.28f), Size(r * 0.28f, r * 0.56f), CornerRadius(2f * s, 2f * s))
            cx + len
        }
        ZombieWeaponDef.SHOCKFIELD_PLASMA -> {
            val len = r * 1.94f
            drawRoundRect(Color(0xFF1E1B4B), Offset(cx + r * 0.24f, cy - r * 0.27f), Size(len - r * 0.24f, r * 0.54f), CornerRadius(4f * s, 4f * s))
            drawRoundRect(Color(0xFF4338CA), Offset(cx + r * 0.34f, cy - r * 0.19f), Size(len - r * 0.44f, r * 0.38f), CornerRadius(3f * s, 3f * s))
            for (k in 0..2) {
                val kx = cx + r * (0.82f + k * 0.32f)
                drawLine(accent, Offset(kx, cy - r * 0.28f), Offset(kx, cy + r * 0.28f), (2.8f * s).coerceAtLeast(1.5f), StrokeCap.Round)
            }
            drawCircle(Color(0xFFF0ABFC), r * 0.16f, Offset(cx + len - r * 0.08f, cy))
            cx + len
        }
        ZombieWeaponDef.GIGAVOLT_LAUNCHER -> {
            val len = r * 2.12f
            drawRoundRect(Color(0xFF27272A), Offset(cx - r * 0.24f, cy - r * 0.08f), Size(len + r * 0.24f, r * 0.54f), CornerRadius(3.5f * s, 3.5f * s))
            drawRoundRect(gunTrim, Offset(cx + r * 0.35f, cy - r * 0.04f), Size(r * 0.72f, r * 0.46f), CornerRadius(2f * s, 2f * s))
            drawRoundRect(Color(0xFFEF4444), Offset(cx + len - r * 0.30f, cy - r * 0.10f), Size(r * 0.32f, r * 0.58f), CornerRadius(2.5f * s, 2.5f * s))
            cx + len
        }
        ZombieWeaponDef.ROTARY_GRENADE_LAUNCHER -> {
            val len = r * 1.94f
            // Револьверный 6-каморный барабан гранатомёта + широкий короткий ствол
            drawRoundRect(gunDark, Offset(cx + r * 0.24f, cy - r * 0.22f), Size(len - r * 0.24f, r * 0.44f), CornerRadius(3f * s, 3f * s))
            drawCircle(Color(0xFF1F2937), r * 0.42f, Offset(cx + r * 0.88f, cy))
            drawCircle(gunTrim, r * 0.42f, Offset(cx + r * 0.88f, cy), style = Stroke((1.4f * s).coerceAtLeast(1f)))
            drawRoundRect(accent, Offset(cx + len - r * 0.26f, cy - r * 0.20f), Size(r * 0.26f, r * 0.40f), CornerRadius(2f * s, 2f * s))
            cx + len
        }
    }

    if (apActive) {
        drawCircle(ZombieShooterEngine.AP_TRACER_COLOR.copy(alpha = 0.55f), r * 0.26f, Offset(muzzleX, cy))
        drawCircle(Color.White, r * 0.11f, Offset(muzzleX, cy))
    }
    return muzzleX
}

// ==================== Иллюстрированные мини-карты 4 локаций ====================

@Composable
internal fun ZombieLocationArt(
    location: ZombieLocation,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 2f || h <= 2f) return@Canvas
        val sx = w / 220f
        val sy = h / 120f
        val s = min(sx, sy)

        // Базовый пол
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(location.floorPrimary, lerp(location.floorPrimary, location.floorSecondary, 0.7f)),
                start = Offset.Zero,
                end = Offset(w, h)
            )
        )

        // Тонкая плитка
        val tile = 22f * s
        val gridCol = location.accentColor.copy(alpha = 0.08f)
        var gx = 0f
        while (gx < w) {
            drawLine(gridCol, Offset(gx, 0f), Offset(gx, h), 1f)
            gx += tile
        }
        var gy = 0f
        while (gy < h) {
            drawLine(gridCol, Offset(0f, gy), Offset(w, gy), 1f)
            gy += tile
        }

        when (location) {
            ZombieLocation.OUTPOST_7 -> {
                // Жёлтая карантинная зона в центре
                val cw = w * 0.42f
                val ch = h * 0.42f
                val cx = w * 0.5f
                val cy = h * 0.44f
                drawRect(
                    color = Color(0xFFF59E0B).copy(alpha = 0.34f),
                    topLeft = Offset(cx - cw * 0.5f, cy - ch * 0.5f),
                    size = Size(cw, ch),
                    style = Stroke(width = 2f * s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f * s, 5f * s)))
                )
                // Бетонные бункеры по углам
                val bunkers = listOf(0.14f to 0.16f, 0.74f to 0.16f, 0.14f to 0.66f, 0.74f to 0.66f)
                for ((bx, by) in bunkers) {
                    drawRoundRect(Color.Black.copy(alpha = 0.45f), Offset(w * bx + 3f * s, h * by + 4f * s), Size(w * 0.14f, h * 0.12f), CornerRadius(3f * s, 3f * s))
                    drawRoundRect(Color(0xFF475569), Offset(w * bx, h * by), Size(w * 0.14f, h * 0.12f), CornerRadius(3f * s, 3f * s))
                }
                // Мешки с песком вокруг центра
                val bags = listOf(0.30f to 0.24f, 0.58f to 0.24f, 0.30f to 0.58f, 0.58f to 0.58f)
                for ((bx, by) in bags) {
                    drawRoundRect(Color(0xFF9A7B56), Offset(w * bx, h * by), Size(w * 0.12f, h * 0.08f), CornerRadius(4f * s, 4f * s))
                }
                // Взрывные бочки и тёплое свечение маячков
                val barrels = listOf(0.24f to 0.44f, 0.76f to 0.44f, 0.50f to 0.18f)
                for ((bx, by) in barrels) {
                    drawCircle(Color(0xFFEF4444).copy(alpha = 0.28f), 11f * s, Offset(w * bx, h * by))
                    drawCircle(Color(0xFFDC2626), 4.5f * s, Offset(w * bx, h * by))
                    drawCircle(Color(0xFFFACC15), 2.0f * s, Offset(w * bx, h * by))
                }
            }
            ZombieLocation.MELTDOWN_LAB -> {
                val cx = w * 0.5f
                val cy = h * 0.44f
                // Изумрудное свечение реактора
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF10B981).copy(alpha = 0.48f), Color(0xFF059669).copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(cx, cy),
                        radius = min(w, h) * 0.52f
                    ),
                    radius = min(w, h) * 0.52f,
                    center = Offset(cx, cy)
                )
                // Кабели к 4 капсулам
                val pods = listOf(0.20f to 0.22f, 0.80f to 0.22f, 0.20f to 0.66f, 0.80f to 0.66f)
                for ((px, py) in pods) {
                    drawLine(Color(0xFF06B6D4).copy(alpha = 0.40f), Offset(cx, cy), Offset(w * px, h * py), 2.5f * s)
                    drawRoundRect(Color(0xFF164E63), Offset(w * px - 12f * s, h * py - 8f * s), Size(24f * s, 16f * s), CornerRadius(4f * s, 4f * s))
                    drawRoundRect(Color(0xFF22D3EE).copy(alpha = 0.75f), Offset(w * px - 8f * s, h * py - 4f * s), Size(16f * s, 8f * s), CornerRadius(2f * s, 2f * s))
                }
                // Ядро реактора
                drawCircle(Color(0xFF0F172A), 18f * s, Offset(cx, cy))
                drawCircle(Color(0xFF10B981), 13f * s, Offset(cx, cy))
                drawCircle(Color(0xFFA7F3D0), 6f * s, Offset(cx, cy))
                drawCircle(Color(0xFF34D399), 26f * s, Offset(cx, cy), style = Stroke(1.6f * s))
            }
            ZombieLocation.VACCINE_SUBWAY -> {
                // Рельсы и шпалы
                for (ry in listOf(h * 0.24f, h * 0.66f)) {
                    var tx = 6f * s
                    while (tx < w) {
                        drawLine(Color(0xFF334155), Offset(tx, ry - 8f * s), Offset(tx, ry + 8f * s), 2.5f * s)
                        tx += 12f * s
                    }
                    drawLine(Color(0xFF64748B), Offset(0f, ry - 5f * s), Offset(w, ry - 5f * s), 1.8f * s)
                    drawLine(Color(0xFF64748B), Offset(0f, ry + 5f * s), Offset(w, ry + 5f * s), 1.8f * s)
                }
                // Жёлтые линии платформы
                drawLine(Color(0xFFFACC15).copy(alpha = 0.58f), Offset(0f, h * 0.37f), Offset(w, h * 0.37f), 2.2f * s)
                drawLine(Color(0xFFFACC15).copy(alpha = 0.58f), Offset(0f, h * 0.53f), Offset(w, h * 0.53f), 2.2f * s)
                // Вагоны метро с подсвеченными окнами
                val cars = listOf(0.10f to 0.14f, 0.54f to 0.56f)
                for ((cx, cy) in cars) {
                    val cw = w * 0.36f
                    val ch = h * 0.19f
                    drawRoundRect(Color(0xFF1E293B), Offset(w * cx, h * cy), Size(cw, ch), CornerRadius(5f * s, 5f * s))
                    drawRoundRect(Color(0xFF334155), Offset(w * cx + 2f * s, h * cy + 2f * s), Size(cw - 4f * s, ch - 5f * s), CornerRadius(3f * s, 3f * s))
                    drawLine(Color(0xFF38BDF8), Offset(w * cx + 6f * s, h * cy + ch * 0.5f), Offset(w * cx + cw - 6f * s, h * cy + ch * 0.5f), 2.4f * s)
                }
            }
            ZombieLocation.ONSLAUGHT_HELIPAD -> {
                val cx = w * 0.5f
                val cy = h * 0.44f
                val pr = min(w, h) * 0.33f
                // Двойной луч прожектора
                for (ang in listOf(-0.45f, 2.69f)) {
                    val beam = Path().apply {
                        val bl = maxOf(w, h) * 0.72f
                        moveTo(cx, cy)
                        lineTo(cx + cos(ang - 0.24f) * bl, cy + sin(ang - 0.24f) * bl)
                        lineTo(cx + cos(ang + 0.24f) * bl, cy + sin(ang + 0.24f) * bl)
                        close()
                    }
                    drawPath(
                        beam,
                        Brush.radialGradient(
                            colors = listOf(Color(0xFFFEF08A).copy(alpha = 0.22f), Color.Transparent),
                            center = Offset(cx, cy),
                            radius = maxOf(w, h) * 0.65f
                        )
                    )
                }
                // Круг H
                drawCircle(Color(0xFF1E2436), pr, Offset(cx, cy))
                drawCircle(Color(0xFFF59E0B).copy(alpha = 0.78f), pr, Offset(cx, cy), style = Stroke(2.8f * s))
                val hw = pr * 0.45f
                val hh = pr * 0.72f
                drawLine(Color(0xFFF59E0B).copy(alpha = 0.7f), Offset(cx - hw, cy - hh), Offset(cx - hw, cy + hh), 4f * s)
                drawLine(Color(0xFFF59E0B).copy(alpha = 0.7f), Offset(cx + hw, cy - hh), Offset(cx + hw, cy + hh), 4f * s)
                drawLine(Color(0xFFF59E0B).copy(alpha = 0.7f), Offset(cx - hw, cy), Offset(cx + hw, cy), 4f * s)
                // Красные огни и турельные точки
                for (k in 0..7) {
                    val a = k * (PI.toFloat() / 4f)
                    val lx = cx + cos(a) * (pr + 6f * s)
                    val ly = cy + sin(a) * (pr + 6f * s)
                    drawCircle(Color(0xFFEF4444).copy(alpha = 0.45f), 5.5f * s, Offset(lx, ly))
                    drawCircle(Color(0xFFEF4444), 2.2f * s, Offset(lx, ly))
                }
                for (tx in listOf(w * 0.18f, w * 0.82f)) {
                    drawCircle(Color(0xFF38BDF8).copy(alpha = 0.25f), 11f * s, Offset(tx, cy))
                    drawCircle(Color(0xFF38BDF8), 4.5f * s, Offset(tx, cy), style = Stroke(1.6f * s))
                }
            }
        }

        // Тёмный градиент снизу под название локации
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.22f), Color.Black.copy(alpha = 0.86f)),
                startY = h * 0.35f,
                endY = h
            )
        )
    }
}

// ==================== Оригинальные боковые силуэты всех 18 стволов и кулаков ====================

@Composable
internal fun ZombieWeaponSideArt(
    weapon: ZombieWeaponDef?,
    tier: ZombieItemTier = ZombieItemTier.STANDARD,
    modifier: Modifier = Modifier,
    showBackdropGlow: Boolean = true
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas
        val cx = w * 0.5f
        val cy = h * 0.52f
        val scale = min(w / 140f, h / 56f)

        val primaryMetal = when (tier) {
            ZombieItemTier.STANDARD -> Color(0xFF64748B)
            ZombieItemTier.RED -> Color(0xFFB91C1C)
            ZombieItemTier.BLACK -> Color(0xFF334155)
        }
        val darkMetal = Color(0xFF0D131F)
        val highlight = when (tier) {
            ZombieItemTier.STANDARD -> Color(0xFFCBD5E1)
            ZombieItemTier.RED -> Color(0xFFFCA5A5)
            ZombieItemTier.BLACK -> Color(0xFF7DD3FC)
        }
        val accent = weapon?.tracerColor ?: Color(0xFF94A3B8)

        if (showBackdropGlow) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(tier.color.copy(alpha = 0.26f), accent.copy(alpha = 0.10f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = w * 0.48f
                ),
                radius = w * 0.48f,
                center = Offset(cx, cy)
            )
            drawLine(
                color = Color.White.copy(alpha = 0.07f),
                start = Offset(w * 0.08f, cy),
                end = Offset(w * 0.92f, cy),
                strokeWidth = 1f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))
            )
        }

        fun rx(v: Float) = cx + v * scale
        fun ry(v: Float) = cy + v * scale
        fun rr(x: Float, y: Float, rw: Float, rh: Float, col: Color, cr: Float = 2f) {
            val start = Offset(rx(x), ry(y))
            val bounds = Size(rw * scale, rh * scale)
            val corner = CornerRadius(cr * scale)
            if (scale < .85f || rh < 5f) {
                drawRoundRect(col, start, bounds, corner)
            } else {
                val metal = Brush.verticalGradient(listOf(
                    lerp(col, Color.White, .35f), col, lerp(col, Color.Black, .45f), col
                ), startY = start.y, endY = start.y + bounds.height)
                drawRoundRect(metal, start, bounds, corner)
                drawRoundRect(Color.White.copy(alpha=.22f), start, bounds, corner, style=Stroke(.46f*scale))
            }
        }

        if (weapon == null) {
            // Оригинальный силуэт тактических кулаков / перчаток (безоружный старт)
            for (dir in listOf(-1f, 1f)) {
                val ox = dir * 18f
                rr(ox - 13f, -12f, 26f, 18f, primaryMetal, 5f)
                rr(ox - 10f, -15f, 20f, 6f, highlight, 3f)
                rr(ox - 11f, 5f, 22f, 9f, darkMetal, 3f)
                rr(ox - 8f, -5f, 16f, 3.2f, Color(0xFFFACC15), 1.2f)
            }
            return@Canvas
        }

        when (weapon) {
            ZombieWeaponDef.HVM_001_PISTOL -> {
                val grip = Path().apply {
                    moveTo(rx(-22f), ry(-2f)); lineTo(rx(-6f), ry(-2f))
                    lineTo(rx(-12f), ry(21f)); lineTo(rx(-28f), ry(21f)); close()
                }
                drawPath(grip, darkMetal)
                drawRoundRect(darkMetal, Offset(rx(-8f), ry(-1f)), Size(14f * scale, 10f * scale), CornerRadius(3f * scale, 3f * scale), style = Stroke(2.2f * scale))
                rr(-24f, -15f, 54f, 14f, primaryMetal, 3f)
                rr(-22f, -13f, 48f, 4f, highlight.copy(alpha = 0.58f), 1.5f)
                rr(28f, -12f, 12f, 6f, darkMetal, 1.5f)
                rr(-10f, -6f, 26f, 3.2f, accent, 1f)
            }
            ZombieWeaponDef.MAGNUM_REVOLVER -> {
                // Изогнутая рукоять, массивный револьверный барабан, длинный тяжёлый ствол с верхним ребром
                val grip = Path().apply {
                    moveTo(rx(-30f), ry(0f)); lineTo(rx(-16f), ry(0f))
                    lineTo(rx(-24f), ry(22f)); lineTo(rx(-38f), ry(20f)); close()
                }
                drawPath(grip, Color(0xFF5C2D16))
                drawRoundRect(darkMetal, Offset(rx(-16f), ry(1f)), Size(14f * scale, 10f * scale), CornerRadius(4f * scale, 4f * scale), style = Stroke(2.2f * scale))
                // Барабан
                rr(-16f, -14f, 24f, 16f, darkMetal, 4f)
                rr(-13f, -11f, 18f, 4f, highlight.copy(alpha = 0.72f), 1.5f)
                rr(-13f, -4f, 18f, 4f, primaryMetal, 1.5f)
                // Массивный вентилируемый ствол
                rr(8f, -15f, 40f, 11f, primaryMetal, 2f)
                rr(10f, -13f, 36f, 3f, highlight.copy(alpha = 0.65f), 1f)
                for (i in 0..3) rr(12f + i * 8f, -9f, 5f, 2.5f, darkMetal, 0.8f)
                rr(42f, -18f, 4f, 4f, accent, 1f)
            }
            ZombieWeaponDef.MP5_KRAKEN -> {
                rr(-54f, -9f, 22f, 6f, darkMetal, 2f)
                rr(-56f, -11f, 6f, 14f, darkMetal, 2f)
                val mag = Path().apply {
                    moveTo(rx(6f), ry(3f)); lineTo(rx(16f), ry(3f))
                    lineTo(rx(23f), ry(24f)); lineTo(rx(13f), ry(24f)); close()
                }
                drawPath(mag, darkMetal)
                rr(-22f, 2f, 10f, 18f, darkMetal, 2f)
                rr(-34f, -13f, 68f, 16f, primaryMetal, 3f)
                rr(-30f, -11f, 58f, 4f, highlight.copy(alpha = 0.55f), 1.5f)
                rr(34f, -10f, 22f, 8f, darkMetal, 2f)
                rr(-14f, -20f, 18f, 7f, darkMetal, 2f)
                rr(-8f, -18f, 8f, 3f, accent, 1f)
                rr(4f, -4f, 24f, 3.5f, accent, 1f)
            }
            ZombieWeaponDef.PULSE_VECTOR_SMG -> {
                // Характерный скошенный нижний ресивер с длинным прямым магазином + интегрированный глушитель
                rr(-54f, -10f, 24f, 13f, darkMetal, 2.5f)
                rr(-48f, -6f, 12f, 5f, Color(0xFF070A12), 1.5f)
                rr(-22f, 2f, 9f, 16f, darkMetal, 2f)
                // Скошенный корпус затвора + длинный магазин
                val lower = Path().apply {
                    moveTo(rx(-8f), ry(2f)); lineTo(rx(22f), ry(2f))
                    lineTo(rx(14f), ry(16f)); lineTo(rx(-2f), ry(16f)); close()
                }
                drawPath(lower, primaryMetal)
                val mag = Path().apply {
                    moveTo(rx(6f), ry(12f)); lineTo(rx(16f), ry(12f))
                    lineTo(rx(24f), ry(26f)); lineTo(rx(14f), ry(26f)); close()
                }
                drawPath(mag, darkMetal)
                rr(-30f, -13f, 60f, 15f, primaryMetal, 2.5f)
                rr(-26f, -11f, 52f, 3.5f, highlight.copy(alpha = 0.6f), 1f)
                // Толстый тактический глушитель
                rr(28f, -11f, 28f, 11f, darkMetal, 3f)
                rr(32f, -7f, 20f, 3f, accent, 1f)
                rr(-12f, -19f, 16f, 6f, darkMetal, 2f)
                rr(-8f, -17f, 8f, 2.5f, accent, 1f)
            }
            ZombieWeaponDef.STRIPPER_SHOTGUN -> {
                val stock = Path().apply {
                    moveTo(rx(-60f), ry(-5f)); lineTo(rx(-28f), ry(-10f))
                    lineTo(rx(-26f), ry(4f)); lineTo(rx(-60f), ry(14f)); close()
                }
                drawPath(stock, Color(0xFF7C2D12))
                rr(-30f, -13f, 44f, 16f, primaryMetal, 3f)
                rr(-26f, -11f, 36f, 4f, highlight.copy(alpha = 0.55f), 1.5f)
                rr(12f, -12f, 48f, 6.5f, darkMetal, 1.5f)
                rr(12f, -4f, 40f, 5.5f, primaryMetal, 1.5f)
                rr(16f, -4f, 26f, 8.5f, Color(0xFF9A3412), 2.5f)
                rr(-12f, -5f, 16f, 3f, accent, 1f)
            }
            ZombieWeaponDef.SCALPEL_FLECHETTE -> {
                // Автоматический флешетт-дробовик с дисковым барабаном и вентилируемым кожухом
                rr(-58f, -11f, 26f, 15f, darkMetal, 3f)
                rr(-26f, 3f, 10f, 16f, darkMetal, 2f)
                // Барабанный магазин
                drawCircle(darkMetal, 13f * scale, Offset(rx(6f), ry(13f)))
                drawCircle(primaryMetal, 9.5f * scale, Offset(rx(6f), ry(13f)))
                drawCircle(accent, 3.5f * scale, Offset(rx(6f), ry(13f)))
                // Ресивер и длинный перфорированный кожух
                rr(-32f, -14f, 82f, 16f, primaryMetal, 3f)
                rr(-28f, -12f, 74f, 4f, highlight.copy(alpha = 0.6f), 1.5f)
                for (i in 0..4) rr(14f + i * 7f, -8f, 4f, 5f, darkMetal, 1f)
                rr(48f, -11f, 12f, 8f, darkMetal, 1.5f)
                rr(-14f, -20f, 20f, 6f, darkMetal, 2f)
                rr(-8f, -18f, 10f, 2.5f, accent, 1f)
            }
            ZombieWeaponDef.BASTION_DOUBLE_BARREL -> {
                // Короткий дерзкий обрез-двустволка с деревянной рукоятью и двумя толстыми стволами
                val grip = Path().apply {
                    moveTo(rx(-46f), ry(0f)); lineTo(rx(-22f), ry(-6f))
                    lineTo(rx(-16f), ry(6f)); lineTo(rx(-44f), ry(18f)); close()
                }
                drawPath(grip, Color(0xFF7C2D12))
                rr(-24f, -11f, 26f, 15f, primaryMetal, 2.5f)
                // Спарка толстых стволов
                rr(0f, -13f, 46f, 7f, darkMetal, 1.5f)
                rr(0f, -5f, 46f, 7f, primaryMetal, 1.5f)
                rr(2f, -12f, 42f, 2.5f, highlight.copy(alpha = 0.68f), 1f)
                // Цевьё под стволами
                rr(2f, 1f, 24f, 6.5f, Color(0xFF9A3412), 2f)
                rr(-14f, -5f, 12f, 3f, accent, 1f)
            }
            ZombieWeaponDef.MIXMASTER_AR -> {
                rr(-62f, -11f, 26f, 15f, darkMetal, 3f)
                rr(-56f, -7f, 14f, 6f, primaryMetal.copy(alpha = 0.5f), 1.5f)
                rr(-24f, 3f, 10f, 17f, darkMetal, 2f)
                val mag = Path().apply {
                    moveTo(rx(2f), ry(4f)); lineTo(rx(14f), ry(4f))
                    lineTo(rx(18f), ry(23f)); lineTo(rx(6f), ry(23f)); close()
                }
                drawPath(mag, darkMetal)
                rr(-36f, -14f, 70f, 18f, primaryMetal, 3f)
                rr(-32f, -12f, 62f, 4.5f, highlight.copy(alpha = 0.58f), 1.5f)
                rr(34f, -10f, 24f, 6f, darkMetal, 1.5f)
                rr(55f, -12f, 8f, 10f, highlight, 1.5f)
                rr(-18f, -22f, 24f, 8f, darkMetal, 2.5f)
                rr(-12f, -20f, 12f, 3.5f, accent, 1f)
                rr(4f, -4f, 24f, 3f, accent, 1f)
            }
            ZombieWeaponDef.VALKYRIE_CARBINE -> {
                // Футуристичный компактный буллпап-карабин (магазин позади рукояти!)
                val rearMag = Path().apply {
                    moveTo(rx(-44f), ry(4f)); lineTo(rx(-32f), ry(4f))
                    lineTo(rx(-35f), ry(22f)); lineTo(rx(-47f), ry(22f)); close()
                }
                drawPath(rearMag, darkMetal)
                rr(-12f, 3f, 10f, 17f, darkMetal, 2f)
                // Скошенный цельный корпус буллпапа
                val body = Path().apply {
                    moveTo(rx(-56f), ry(-13f)); lineTo(rx(30f), ry(-13f))
                    lineTo(rx(36f), ry(2f)); lineTo(rx(-52f), ry(6f)); close()
                }
                drawPath(body, Brush.verticalGradient(listOf(highlight,primaryMetal,lerp(primaryMetal,Color.Black,.65f)),
                    startY=ry(-15f),endY=ry(6f)))
                drawPath(body,highlight.copy(alpha=.65f),style=Stroke(.62f*scale))
                rr(-57f,-13f,5f,19f,darkMetal)
                rr(-49f,-7f,18f,9f,darkMetal)
                for (i in 0..3) rr(-47f+i*4f,-6f,2f,6f,primaryMetal,.5f)
                rr(-25f,-6f,22f,6f,darkMetal)
                rr(4f,-7f,24f,7f,darkMetal)
                for (i in 0..4) rr(6f+i*4.4f,-5.5f,2.4f,4f,highlight,.6f)
                for (i in 0..3) rr(-43f-i*.5f,7f+i*3f,8f,1f,Color(0xFF526071))
                rr(48f,-12f,11f,10f,darkMetal)
                for(i in 0..2) rr(49f+i*3f,-11f,1f,8f,highlight)
                rr(-50f, -11f, 76f, 4f, highlight.copy(alpha = 0.62f), 1.5f)
                // Наклонная передняя рукоять и короткий ствол
                rr(14f, 3f, 12f, 9f, darkMetal, 2f)
                rr(32f, -10f, 22f, 6.5f, darkMetal, 1.5f)
                rr(-20f, -20f, 30f, 7f, darkMetal, 2f)
                rr(-12f, -18f, 14f, 3f, accent, 1f)
                rr(-23f, -4f, 16f, 1.8f, accent, .5f)
            }
            ZombieWeaponDef.SPECTRE_DMR -> {
                // Точная полуавтоматическая марксманская винтовка с гребнем приклада, сошками и оптикой
                rr(-64f, -11f, 28f, 15f, darkMetal, 3f)
                rr(-56f, -15f, 16f, 5f, primaryMetal, 2f) // подщёчник
                rr(-28f, 3f, 9f, 16f, darkMetal, 2f)
                rr(-4f, 3f, 13f, 14f, darkMetal, 2f)
                rr(-36f, -12f, 66f, 15f, primaryMetal, 2.5f)
                rr(-32f, -10f, 58f, 3.5f, highlight.copy(alpha = 0.6f), 1f)
                rr(30f, -9f, 32f, 5f, darkMetal, 1.5f)
                rr(58f, -11f, 8f, 9f, highlight, 1.5f)
                // Короткие сошки и оптика
                drawLine(highlight, Offset(rx(30f), ry(1f)), Offset(rx(40f), ry(16f)), 2.2f * scale, StrokeCap.Round)
                rr(-22f, -21f, 34f, 8f, darkMetal, 2.5f)
                rr(-14f, -19f, 18f, 3f, accent, 1f)
            }
            ZombieWeaponDef.HOTSPOT_LMG -> {
                rr(-64f, -10f, 24f, 17f, darkMetal, 3f)
                rr(-28f, 4f, 10f, 17f, darkMetal, 2f)
                rr(-6f, 4f, 26f, 20f, Color(0xFF1F2937), 3f)
                rr(-2f, 8f, 18f, 4f, Color(0xFFFBBF24), 1f)
                rr(-40f, -16f, 78f, 21f, primaryMetal, 3.5f)
                rr(-34f, -14f, 66f, 4.5f, highlight.copy(alpha = 0.58f), 1.5f)
                rr(36f, -12f, 28f, 9f, darkMetal, 2f)
                for (i in 0..3) rr(39f + i * 6f, -10f, 3.2f, 4f, accent, 1f)
                drawLine(highlight, Offset(rx(40f), ry(0f)), Offset(rx(54f), ry(14f)), 2.4f * scale, StrokeCap.Round)
            }
            ZombieWeaponDef.ROTARY_MINIGUN -> {
                // Шестиствольный роторный пулемёт с верхней ручкой «бензопилы», мотором и 3 хомутами
                // Верхняя скоба-ручка
                drawLine(darkMetal, Offset(rx(-46f), ry(-10f)), Offset(rx(-42f), ry(-22f)), 3.2f * scale, StrokeCap.Round)
                drawLine(darkMetal, Offset(rx(-42f), ry(-22f)), Offset(rx(2f), ry(-22f)), 3.4f * scale, StrokeCap.Round)
                drawLine(darkMetal, Offset(rx(2f), ry(-22f)), Offset(rx(6f), ry(-10f)), 3.2f * scale, StrokeCap.Round)
                // Моторный блок и короб ленты снизу
                rr(-54f, -14f, 52f, 24f, primaryMetal, 4f)
                rr(-48f, -11f, 40f, 5f, highlight.copy(alpha = 0.6f), 1.5f)
                rr(-32f, 9f, 28f, 16f, Color(0xFF1F2937), 3f)
                rr(-26f, 13f, 16f, 4f, accent, 1f)
                // Блок из 4 видимых параллельных стволов ротора
                for (row in listOf(-12f, -6f, 0f, 6f)) {
                    rr(-2f, row, 64f, 3.6f, if (row == -6f) highlight else darkMetal, 1f)
                }
                // Два хомута-кольца и раскалённый передний обруч
                rr(18f, -14f, 7f, 25f, primaryMetal, 2f)
                rr(42f, -14f, 7f, 25f, primaryMetal, 2f)
                rr(56f, -13f, 7f, 23f, accent, 2f)
            }
            ZombieWeaponDef.HEAVY_AUTOCANNON -> {
                // Массивная 30-мм автопушка с гигантским дульным тормозом и барабанным подсумком
                rr(-64f, -12f, 28f, 20f, darkMetal, 3f)
                rr(-12f, 6f, 26f, 18f, Color(0xFF1F2937), 3f)
                rr(-38f, -16f, 68f, 22f, primaryMetal, 3f)
                rr(-34f, -14f, 60f, 5f, highlight.copy(alpha = 0.6f), 1.5f)
                // Толстый тяжёлый ствол и Т-образный пламегаситель
                rr(30f, -11f, 26f, 11f, darkMetal, 2f)
                rr(52f, -16f, 14f, 21f, highlight, 2.5f)
                rr(55f, -13f, 8f, 4f, darkMetal, 1f)
                rr(55f, -2f, 8f, 4f, darkMetal, 1f)
                rr(-18f, -23f, 28f, 7f, darkMetal, 2f)
                rr(-10f, -21f, 14f, 3f, accent, 1f)
                rr(-24f, -3f, 42f, 3.5f, accent, 1f)
            }
            ZombieWeaponDef.JUPITER_SNIPER -> {
                rr(-66f, -9f, 28f, 15f, darkMetal, 3f)
                rr(-60f, -4f, 16f, 6f, Color(0xFF070A12), 1.5f)
                rr(-28f, 3f, 9f, 15f, darkMetal, 2f)
                rr(-6f, 3f, 14f, 14f, darkMetal, 2f)
                rr(-38f, -11f, 58f, 14f, primaryMetal, 2.5f)
                // Две магнитные рельсы со светящимся зазором
                rr(20f, -11f, 44f, 4f, darkMetal, 1f)
                rr(20f, -4f, 44f, 4f, darkMetal, 1f)
                rr(22f, -7.2f, 40f, 3.4f, accent, 1f)
                rr(-24f, -22f, 42f, 8.5f, darkMetal, 3f)
                rr(-18f, -20f, 30f, 3f, highlight.copy(alpha = 0.65f), 1f)
                drawCircle(accent, 2.8f * scale, Offset(rx(18f), ry(-17.8f)))
            }
            ZombieWeaponDef.FROSTLINE_AMR -> {
                // Сверхтяжёлая антиматериальная винтовка с ручкой переноски, длиннющим стволом и огромным тормозом
                rr(-66f, -11f, 26f, 18f, darkMetal, 2.5f)
                rr(-28f, 4f, 10f, 16f, darkMetal, 2f)
                rr(-10f, 4f, 18f, 15f, darkMetal, 2f)
                rr(-40f, -14f, 62f, 18f, primaryMetal, 2.5f)
                rr(-36f, -12f, 54f, 4.5f, highlight.copy(alpha = 0.62f), 1.5f)
                // Ствол + массивный угловатый дульный тормоз
                rr(22f, -10f, 32f, 7f, darkMetal, 1.5f)
                rr(52f, -15f, 15f, 17f, highlight, 2f)
                rr(55f, -12f, 3.5f, 11f, darkMetal, 0.8f)
                rr(61f, -12f, 3.5f, 11f, darkMetal, 0.8f)
                // Большая оптика
                rr(-28f, -23f, 46f, 9f, darkMetal, 3f)
                rr(-20f, -20.5f, 30f, 3.5f, accent, 1f)
            }
            ZombieWeaponDef.SHOCKFIELD_PLASMA -> {
                rr(-58f, -10f, 24f, 18f, Color(0xFF1E1B4B), 4f)
                rr(-38f, -16f, 84f, 24f, Color(0xFF312E81), 5f)
                rr(-32f, -14f, 70f, 5f, Color(0xFF818CF8).copy(alpha = 0.55f), 2f)
                rr(-16f, 6f, 22f, 15f, Color(0xFF1E1B4B), 3f)
                rr(-11f, 9f, 12f, 8f, accent, 2f)
                for (i in 0..3) rr(6f + i * 10f, -12f, 5.5f, 16f, accent, 2f)
                drawCircle(accent.copy(alpha = 0.45f), 11f * scale, Offset(rx(52f), ry(-4f)))
                rr(44f, -11f, 14f, 14f, Color(0xFFE879F9), 4f)
            }
            ZombieWeaponDef.GIGAVOLT_LAUNCHER -> {
                rr(-60f, -15f, 114f, 24f, Color(0xFF334155), 5f)
                rr(-54f, -12f, 102f, 5f, highlight.copy(alpha = 0.48f), 2f)
                rr(-65f, -18f, 10f, 30f, darkMetal, 3f)
                rr(48f, -17f, 14f, 28f, Color(0xFFDC2626), 4f)
                rr(-16f, 9f, 10f, 15f, darkMetal, 2f)
                rr(14f, 9f, 10f, 14f, darkMetal, 2f)
                rr(-22f, -23f, 24f, 8f, darkMetal, 2.5f)
                rr(-16f, -21f, 12f, 3.5f, accent, 1f)
                rr(24f, -15f, 7f, 24f, Color(0xFFFACC15), 1f)
            }
            ZombieWeaponDef.ROTARY_GRENADE_LAUNCHER -> {
                // Барабанный 6-зарядный гранатомёт с крупным револьверным цилиндром
                rr(-60f, -10f, 26f, 14f, darkMetal, 2.5f)
                rr(-28f, 4f, 10f, 16f, darkMetal, 2f)
                rr(26f, 4f, 9f, 14f, darkMetal, 2f)
                // Револьверный барабан на 6 гранат
                rr(-18f, -13f, 36f, 24f, primaryMetal, 6f)
                for (i in 0..2) rr(-12f + i * 10f, -9f, 6f, 16f, darkMetal, 2f)
                // Короткий широкий ствол
                rr(18f, -12f, 38f, 16f, darkMetal, 3f)
                rr(22f, -10f, 30f, 4f, highlight.copy(alpha = 0.58f), 1.5f)
                rr(48f, -13f, 9f, 18f, accent, 2f)
                rr(-10f, -21f, 22f, 7f, darkMetal, 2f)
                rr(-4f, -19f, 10f, 3f, accent, 1f)
            }
        }


    }
}

// ==================== Оригинальные векторные силуэты всех 12 моделей брони ====================

@Composable
internal fun ZombieArmorArt(
    armor: ZombieArmorDef,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas
        val cx = w * 0.5f
        val cy = h * 0.5f
        val u = min(w, h) * 0.38f

        val mainCol = lerp(Color(0xFF283244), armor.tier.color, 0.28f)
        val lightCol = lerp(Color(0xFF475569), armor.tier.color, 0.42f)
        val darkCol = Color(0xFF0C121D)
        val glowCol = armor.tier.color

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glowCol.copy(alpha = 0.28f), Color.Transparent),
                center = Offset(cx, cy),
                radius = u * 1.45f
            ),
            radius = u * 1.45f,
            center = Offset(cx, cy)
        )

        when (armor) {
            ZombieArmorDef.HVM_HELMET -> {
                // Лёгкий тактический шлем «Разведчик» с очками
                val helm = Path().apply {
                    moveTo(cx - u * 0.80f, cy + u * 0.26f)
                    cubicTo(cx - u * 0.85f, cy - u * 0.90f, cx + u * 0.85f, cy - u * 0.90f, cx + u * 0.80f, cy + u * 0.26f)
                    lineTo(cx + u * 0.58f, cy + u * 0.62f); lineTo(cx - u * 0.58f, cy + u * 0.62f); close()
                }
                drawPath(helm, mainCol)
                drawPath(helm, glowCol, style = Stroke(u * 0.12f, join = StrokeJoin.Round))
                drawRoundRect(darkCol, Offset(cx - u * 0.56f, cy - u * 0.16f), Size(u * 0.50f, u * 0.36f), CornerRadius(u * 0.12f, u * 0.12f))
                drawRoundRect(darkCol, Offset(cx + u * 0.06f, cy - u * 0.16f), Size(u * 0.50f, u * 0.36f), CornerRadius(u * 0.12f, u * 0.12f))
                drawRoundRect(glowCol, Offset(cx - u * 0.48f, cy - u * 0.08f), Size(u * 0.34f, u * 0.20f), CornerRadius(u * 0.07f, u * 0.07f))
                drawRoundRect(glowCol, Offset(cx + u * 0.14f, cy - u * 0.08f), Size(u * 0.34f, u * 0.20f), CornerRadius(u * 0.07f, u * 0.07f))
            }
            ZombieArmorDef.GRAPHENE_VISOR -> {
                // Гладкий панорамный кибер-визор «Агат-Р» с угловатой челюстью
                val helm = Path().apply {
                    moveTo(cx - u * 0.86f, cy - u * 0.10f)
                    lineTo(cx - u * 0.55f, cy - u * 0.82f); lineTo(cx + u * 0.55f, cy - u * 0.82f)
                    lineTo(cx + u * 0.86f, cy - u * 0.10f); lineTo(cx + u * 0.64f, cy + u * 0.78f)
                    lineTo(cx, cy + u * 0.90f); lineTo(cx - u * 0.64f, cy + u * 0.78f); close()
                }
                drawPath(helm, mainCol)
                drawPath(helm, glowCol, style = Stroke(u * 0.13f, join = StrokeJoin.Round))
                val visor = Path().apply {
                    moveTo(cx - u * 0.72f, cy - u * 0.22f); lineTo(cx + u * 0.72f, cy - u * 0.22f)
                    lineTo(cx + u * 0.54f, cy + u * 0.30f); lineTo(cx, cy + u * 0.14f)
                    lineTo(cx - u * 0.54f, cy + u * 0.30f); close()
                }
                drawPath(visor, darkCol)
                drawLine(glowCol, Offset(cx - u * 0.56f, cy - u * 0.04f), Offset(cx + u * 0.56f, cy - u * 0.04f), u * 0.16f, StrokeCap.Round)
            }
            ZombieArmorDef.DRAGONFLY_HELM -> {
                // Футуристичный шлем «Стрекоза-X» с двойными антеннами-крыльями и V-визором
                drawLine(glowCol, Offset(cx - u * 0.55f, cy - u * 0.45f), Offset(cx - u * 0.92f, cy - u * 0.94f), u * 0.14f, StrokeCap.Round)
                drawLine(glowCol, Offset(cx + u * 0.55f, cy - u * 0.45f), Offset(cx + u * 0.92f, cy - u * 0.94f), u * 0.14f, StrokeCap.Round)
                val helm = Path().apply {
                    moveTo(cx, cy - u * 0.92f); lineTo(cx + u * 0.82f, cy - u * 0.26f)
                    lineTo(cx + u * 0.62f, cy + u * 0.72f); lineTo(cx, cy + u * 0.94f)
                    lineTo(cx - u * 0.62f, cy + u * 0.72f); lineTo(cx - u * 0.82f, cy - u * 0.26f); close()
                }
                drawPath(helm, mainCol)
                drawPath(helm, glowCol, style = Stroke(u * 0.14f, join = StrokeJoin.Round))
                drawLine(glowCol, Offset(cx - u * 0.56f, cy - u * 0.12f), Offset(cx, cy + u * 0.24f), u * 0.18f, StrokeCap.Round)
                drawLine(glowCol, Offset(cx + u * 0.56f, cy - u * 0.12f), Offset(cx, cy + u * 0.24f), u * 0.18f, StrokeCap.Round)
                drawCircle(Color.White, u * 0.11f, Offset(cx, cy - u * 0.44f))
            }
            ZombieArmorDef.HVM_VEST -> {
                // Лёгкий разгрузочный жилет «Контур»
                val vest = Path().apply {
                    moveTo(cx - u * 0.58f, cy - u * 0.80f); lineTo(cx - u * 0.24f, cy - u * 0.80f)
                    lineTo(cx - u * 0.16f, cy - u * 0.40f); lineTo(cx + u * 0.16f, cy - u * 0.40f)
                    lineTo(cx + u * 0.24f, cy - u * 0.80f); lineTo(cx + u * 0.58f, cy - u * 0.80f)
                    lineTo(cx + u * 0.74f, cy + u * 0.80f); lineTo(cx - u * 0.74f, cy + u * 0.80f); close()
                }
                drawPath(vest, mainCol)
                drawPath(vest, glowCol, style = Stroke(u * 0.12f, join = StrokeJoin.Round))
                for (k in -1..1) {
                    drawRoundRect(darkCol, Offset(cx + k * u * 0.42f - u * 0.16f, cy + u * 0.12f), Size(u * 0.32f, u * 0.46f), CornerRadius(u * 0.08f, u * 0.08f))
                }
                drawLine(glowCol, Offset(cx - u * 0.42f, cy - u * 0.08f), Offset(cx + u * 0.42f, cy - u * 0.08f), u * 0.12f, StrokeCap.Round)
            }
            ZombieArmorDef.RUBICON_RIG -> {
                // Угловатая штурмовая кираса «Рубикон» с V-образной нагрудной плитой
                val vest = Path().apply {
                    moveTo(cx - u * 0.70f, cy - u * 0.82f); lineTo(cx - u * 0.28f, cy - u * 0.82f)
                    lineTo(cx, cy - u * 0.46f); lineTo(cx + u * 0.28f, cy - u * 0.82f)
                    lineTo(cx + u * 0.70f, cy - u * 0.82f); lineTo(cx + u * 0.90f, cy - u * 0.18f)
                    lineTo(cx + u * 0.72f, cy + u * 0.84f); lineTo(cx - u * 0.72f, cy + u * 0.84f)
                    lineTo(cx - u * 0.90f, cy - u * 0.18f); close()
                }
                drawPath(vest, mainCol)
                drawPath(vest, glowCol, style = Stroke(u * 0.13f, join = StrokeJoin.Round))
                val plate = Path().apply {
                    moveTo(cx - u * 0.56f, cy - u * 0.22f); lineTo(cx + u * 0.56f, cy - u * 0.22f)
                    lineTo(cx + u * 0.42f, cy + u * 0.48f); lineTo(cx, cy + u * 0.66f)
                    lineTo(cx - u * 0.42f, cy + u * 0.48f); close()
                }
                drawPath(plate, darkCol)
                drawLine(glowCol, Offset(cx - u * 0.42f, cy + u * 0.02f), Offset(cx, cy + u * 0.28f), u * 0.14f, StrokeCap.Round)
                drawLine(glowCol, Offset(cx + u * 0.42f, cy + u * 0.02f), Offset(cx, cy + u * 0.28f), u * 0.14f, StrokeCap.Round)
            }
            ZombieArmorDef.TITAN_PLATE -> {
                // Тяжёлая плита джаггернаута «Монолит» с высоким броневоротником и энергоядром
                drawRoundRect(lightCol, Offset(cx - u * 0.58f, cy - u * 0.92f), Size(u * 1.16f, u * 0.44f), CornerRadius(u * 0.18f, u * 0.18f))
                val armorBody = Path().apply {
                    moveTo(cx - u * 0.92f, cy - u * 0.52f); lineTo(cx + u * 0.92f, cy - u * 0.52f)
                    lineTo(cx + u * 0.96f, cy + u * 0.18f); lineTo(cx + u * 0.72f, cy + u * 0.88f)
                    lineTo(cx - u * 0.72f, cy + u * 0.88f); lineTo(cx - u * 0.96f, cy + u * 0.18f); close()
                }
                drawPath(armorBody, mainCol)
                drawPath(armorBody, glowCol, style = Stroke(u * 0.14f, join = StrokeJoin.Round))
                drawCircle(darkCol, u * 0.34f, Offset(cx, cy + u * 0.08f))
                drawCircle(glowCol, u * 0.18f, Offset(cx, cy + u * 0.08f))
                drawCircle(Color.White, u * 0.08f, Offset(cx, cy + u * 0.08f))
            }
            ZombieArmorDef.HVM_GLOVES -> {
                drawRoundRect(mainCol, Offset(cx - u * 0.50f, cy - u * 0.18f), Size(u * 1.00f, u * 0.96f), CornerRadius(u * 0.22f, u * 0.22f))
                for (i in 0..3) {
                    val fx = cx - u * 0.44f + i * u * 0.24f
                    drawRoundRect(lightCol, Offset(fx, cy - u * 0.66f), Size(u * 0.18f, u * 0.54f), CornerRadius(u * 0.08f, u * 0.08f))
                }
                drawRoundRect(glowCol, Offset(cx - u * 0.44f, cy - u * 0.08f), Size(u * 0.88f, u * 0.20f), CornerRadius(u * 0.08f, u * 0.08f))
            }
            ZombieArmorDef.TITAN_GRIPS -> {
                // Усиленные штурмовые краги «Бастион» с угловатой броненакладкой
                drawRoundRect(mainCol, Offset(cx - u * 0.58f, cy - u * 0.24f), Size(u * 1.16f, u * 1.08f), CornerRadius(u * 0.20f, u * 0.20f))
                drawRoundRect(glowCol, Offset(cx - u * 0.58f, cy - u * 0.24f), Size(u * 1.16f, u * 1.08f), CornerRadius(u * 0.20f, u * 0.20f), style = Stroke(u * 0.12f))
                for (i in 0..3) {
                    val fx = cx - u * 0.48f + i * u * 0.26f
                    drawRoundRect(darkCol, Offset(fx, cy - u * 0.82f), Size(u * 0.21f, u * 0.64f), CornerRadius(u * 0.08f, u * 0.08f))
                }
                drawRoundRect(glowCol, Offset(cx - u * 0.50f, cy - u * 0.14f), Size(u * 1.00f, u * 0.28f), CornerRadius(u * 0.09f, u * 0.09f))
                drawRoundRect(darkCol, Offset(cx - u * 0.44f, cy + u * 0.34f), Size(u * 0.88f, u * 0.32f), CornerRadius(u * 0.08f, u * 0.08f))
            }
            ZombieArmorDef.CERBERUS_GAUNTLETS -> {
                // Экзо-краги «Цербер-X» с энергокостяшками и широкой манжетой
                drawRoundRect(darkCol, Offset(cx - u * 0.64f, cy + u * 0.22f), Size(u * 1.28f, u * 0.66f), CornerRadius(u * 0.16f, u * 0.16f))
                drawRoundRect(mainCol, Offset(cx - u * 0.58f, cy - u * 0.30f), Size(u * 1.16f, u * 0.82f), CornerRadius(u * 0.20f, u * 0.20f))
                for (i in 0..3) {
                    val fx = cx - u * 0.50f + i * u * 0.27f
                    drawRoundRect(lightCol, Offset(fx, cy - u * 0.88f), Size(u * 0.20f, u * 0.66f), CornerRadius(u * 0.08f, u * 0.08f))
                    drawCircle(glowCol, u * 0.10f, Offset(fx + u * 0.10f, cy - u * 0.22f))
                }
                drawLine(Color.White, Offset(cx - u * 0.42f, cy + u * 0.52f), Offset(cx + u * 0.42f, cy + u * 0.52f), u * 0.14f, StrokeCap.Round)
            }
            ZombieArmorDef.HVM_BOOTS -> {
                val boot = Path().apply {
                    moveTo(cx - u * 0.50f, cy - u * 0.80f); lineTo(cx + u * 0.14f, cy - u * 0.80f)
                    lineTo(cx + u * 0.20f, cy + u * 0.16f); lineTo(cx + u * 0.80f, cy + u * 0.36f)
                    lineTo(cx + u * 0.80f, cy + u * 0.78f); lineTo(cx - u * 0.60f, cy + u * 0.78f); close()
                }
                drawPath(boot, mainCol)
                drawPath(boot, glowCol, style = Stroke(u * 0.12f, join = StrokeJoin.Round))
                drawLine(darkCol, Offset(cx - u * 0.60f, cy + u * 0.66f), Offset(cx + u * 0.80f, cy + u * 0.66f), u * 0.18f)
                for (k in 0..2) {
                    val ly = cy - u * (0.50f - k * 0.22f)
                    drawLine(glowCol, Offset(cx - u * 0.26f, ly), Offset(cx + u * 0.08f, ly), u * 0.10f, StrokeCap.Round)
                }
            }
            ZombieArmorDef.VECTOR_GREAVES -> {
                // Бронированные поножи «Вектор» с наколенным щитком и красной стрелкой скорости
                val boot = Path().apply {
                    moveTo(cx - u * 0.58f, cy - u * 0.88f); lineTo(cx + u * 0.24f, cy - u * 0.88f)
                    lineTo(cx + u * 0.28f, cy + u * 0.10f); lineTo(cx + u * 0.88f, cy + u * 0.32f)
                    lineTo(cx + u * 0.84f, cy + u * 0.82f); lineTo(cx - u * 0.64f, cy + u * 0.82f); close()
                }
                drawPath(boot, mainCol)
                drawPath(boot, glowCol, style = Stroke(u * 0.13f, join = StrokeJoin.Round))
                drawRoundRect(darkCol, Offset(cx - u * 0.44f, cy - u * 0.74f), Size(u * 0.54f, u * 0.58f), CornerRadius(u * 0.12f, u * 0.12f))
                drawLine(glowCol, Offset(cx - u * 0.32f, cy - u * 0.44f), Offset(cx + u * 0.02f, cy - u * 0.44f), u * 0.14f, StrokeCap.Round)
                drawLine(glowCol, Offset(cx + u * 0.16f, cy + u * 0.44f), Offset(cx + u * 0.66f, cy + u * 0.54f), u * 0.14f, StrokeCap.Round)
            }
            ZombieArmorDef.SHADOW_BOOTS -> {
                // Кибер-сапоги «Призрак» со светящимся ускорителем на пятке
                val boot = Path().apply {
                    moveTo(cx - u * 0.56f, cy - u * 0.90f); lineTo(cx + u * 0.22f, cy - u * 0.78f)
                    lineTo(cx + u * 0.24f, cy + u * 0.06f); lineTo(cx + u * 0.92f, cy + u * 0.40f)
                    lineTo(cx + u * 0.84f, cy + u * 0.82f); lineTo(cx - u * 0.68f, cy + u * 0.82f); close()
                }
                drawPath(boot, mainCol)
                drawPath(boot, glowCol, style = Stroke(u * 0.14f, join = StrokeJoin.Round))
                // Светящаяся подошва и сопло ускорителя на пятке
                drawLine(glowCol, Offset(cx - u * 0.66f, cy + u * 0.72f), Offset(cx + u * 0.82f, cy + u * 0.72f), u * 0.16f, StrokeCap.Round)
                drawCircle(Color.White, u * 0.14f, Offset(cx - u * 0.44f, cy + u * 0.42f))
                drawLine(glowCol, Offset(cx - u * 0.40f, cy - u * 0.52f), Offset(cx + u * 0.06f, cy - u * 0.10f), u * 0.14f, StrokeCap.Round)
            }
        }
    }
}

@Composable
internal fun ZombieArmorArt(
    slot: ZombieArmorSlot,
    tier: ZombieItemTier,
    modifier: Modifier = Modifier
) {
    val matched = ZombieArmorDef.entries.firstOrNull { it.slot == slot && it.tier == tier }
        ?: ZombieArmorDef.starterFor(slot)
    ZombieArmorArt(armor = matched, modifier = modifier)
}

// ==================== Оригинальная векторная иконка кейса с босса ====================

@Composable
internal fun ZombieCaseArt(
    tier: ZombieCaseTier,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas
        val cx = w * 0.5f
        val cy = h * 0.52f
        val u = min(w, h) * 0.40f
        val accent = tier.accentColor
        val bodyDark = Color(0xFF0E1420)
        val bodyMid = lerp(Color(0xFF1E293B), accent, 0.24f)

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.34f), Color.Transparent),
                center = Offset(cx, cy),
                radius = u * 1.45f
            ),
            radius = u * 1.45f,
            center = Offset(cx, cy)
        )

        // Ручка контейнера сверху
        drawRoundRect(
            color = accent.copy(alpha = 0.85f),
            topLeft = Offset(cx - u * 0.42f, cy - u * 0.96f),
            size = Size(u * 0.84f, u * 0.34f),
            cornerRadius = CornerRadius(u * 0.12f, u * 0.12f),
            style = Stroke(u * 0.14f)
        )
        // Основной бронированный корпус кейса
        drawRoundRect(
            color = bodyMid,
            topLeft = Offset(cx - u * 1.04f, cy - u * 0.68f),
            size = Size(u * 2.08f, u * 1.42f),
            cornerRadius = CornerRadius(u * 0.22f, u * 0.22f)
        )
        drawRoundRect(
            color = accent,
            topLeft = Offset(cx - u * 1.04f, cy - u * 0.68f),
            size = Size(u * 2.08f, u * 1.42f),
            cornerRadius = CornerRadius(u * 0.22f, u * 0.22f),
            style = Stroke(u * 0.12f)
        )
        // Крышка, разделительный шов и световая полоса редкости
        drawLine(bodyDark, Offset(cx - u * 1.02f, cy - u * 0.12f), Offset(cx + u * 1.02f, cy - u * 0.12f), u * 0.18f)
        drawLine(accent, Offset(cx - u * 0.86f, cy - u * 0.12f), Offset(cx + u * 0.86f, cy - u * 0.12f), u * 0.08f, StrokeCap.Round)
        // Две тактические защёлки
        for (sign in listOf(-1f, 1f)) {
            drawRoundRect(
                color = bodyDark,
                topLeft = Offset(cx + sign * u * 0.56f - u * 0.14f, cy - u * 0.30f),
                size = Size(u * 0.28f, u * 0.44f),
                cornerRadius = CornerRadius(u * 0.06f, u * 0.06f)
            )
            drawRoundRect(
                color = accent,
                topLeft = Offset(cx + sign * u * 0.56f - u * 0.08f, cy - u * 0.18f),
                size = Size(u * 0.16f, u * 0.20f),
                cornerRadius = CornerRadius(u * 0.04f, u * 0.04f)
            )
        }
        // Центральная эмблема-ромб
        val diamond = Path().apply {
            moveTo(cx, cy + u * 0.04f)
            lineTo(cx + u * 0.26f, cy + u * 0.30f)
            lineTo(cx, cy + u * 0.56f)
            lineTo(cx - u * 0.26f, cy + u * 0.30f)
            close()
        }
        drawPath(diamond, bodyDark)
        drawPath(diamond, accent, style = Stroke(u * 0.10f, join = StrokeJoin.Round))
        drawCircle(Color.White.copy(alpha = 0.90f), u * 0.08f, Offset(cx, cy + u * 0.30f))
    }
}

// ==================== Векторные иконки узлов дерева навыков ====================

@Composable
internal fun ZombieSkillGlyph(
    cls: ZombieClass,
    nodeIndex: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val u = min(size.width, size.height) * 0.36f
        val st = (u * 0.22f).coerceAtLeast(1.8f)

        when (nodeIndex) {
            0 -> when (cls) {
                ZombieClass.ASSAULT -> {
                    // Прицел с искрой (серия убийств)
                    drawCircle(accent, u * 0.78f, Offset(cx, cy), style = Stroke(st))
                    drawLine(accent, Offset(cx - u, cy), Offset(cx - u * 0.45f, cy), st, StrokeCap.Round)
                    drawLine(accent, Offset(cx + u * 0.45f, cy), Offset(cx + u, cy), st, StrokeCap.Round)
                    drawLine(accent, Offset(cx, cy - u), Offset(cx, cy - u * 0.45f), st, StrokeCap.Round)
                    drawLine(accent, Offset(cx, cy + u * 0.45f), Offset(cx, cy + u), st, StrokeCap.Round)
                    drawCircle(Color.White, u * 0.22f, Offset(cx, cy))
                }
                ZombieClass.MEDIC -> {
                    // Аура-крест
                    drawCircle(accent.copy(alpha = 0.25f), u, Offset(cx, cy))
                    drawLine(accent, Offset(cx - u * 0.62f, cy), Offset(cx + u * 0.62f, cy), st * 1.4f, StrokeCap.Round)
                    drawLine(accent, Offset(cx, cy - u * 0.62f), Offset(cx, cy + u * 0.62f), st * 1.4f, StrokeCap.Round)
                }
                ZombieClass.HEAVY -> {
                    // Шестиугольный щит
                    val shield = Path().apply {
                        moveTo(cx, cy - u)
                        lineTo(cx + u * 0.82f, cy - u * 0.46f)
                        lineTo(cx + u * 0.68f, cy + u * 0.48f)
                        lineTo(cx, cy + u)
                        lineTo(cx - u * 0.68f, cy + u * 0.48f)
                        lineTo(cx - u * 0.82f, cy - u * 0.46f)
                        close()
                    }
                    drawPath(shield, accent.copy(alpha = 0.26f))
                    drawPath(shield, accent, style = Stroke(st, join = StrokeJoin.Round))
                }
            }
            1 -> {
                // Молния / импульс тактического навыка
                val bolt = Path().apply {
                    moveTo(cx + u * 0.16f, cy - u)
                    lineTo(cx - u * 0.65f, cy + u * 0.08f)
                    lineTo(cx - u * 0.02f, cy + u * 0.08f)
                    lineTo(cx - u * 0.22f, cy + u)
                    lineTo(cx + u * 0.66f, cy - u * 0.10f)
                    lineTo(cx + u * 0.04f, cy - u * 0.10f)
                    close()
                }
                drawPath(bolt, accent)
            }
            2 -> {
                // Живучесть и скорость (сердце-щит + стрелки)
                drawCircle(accent.copy(alpha = 0.22f), u * 0.92f, Offset(cx, cy))
                drawCircle(accent, u * 0.92f, Offset(cx, cy), style = Stroke(st))
                val chev = Path().apply {
                    moveTo(cx - u * 0.44f, cy + u * 0.16f)
                    lineTo(cx, cy - u * 0.36f)
                    lineTo(cx + u * 0.44f, cy + u * 0.16f)
                }
                drawPath(chev, Color.White, style = Stroke(st, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            else -> {
                // Оружейная школа (звезда + пуля)
                for (k in 0..5) {
                    val a = k * (PI.toFloat() / 3f)
                    drawLine(
                        accent,
                        Offset(cx + cos(a) * u * 0.35f, cy + sin(a) * u * 0.35f),
                        Offset(cx + cos(a) * u * 0.92f, cy + sin(a) * u * 0.92f),
                        st,
                        StrokeCap.Round
                    )
                }
                drawCircle(Color.White, u * 0.28f, Offset(cx, cy))
            }
        }
    }
}
