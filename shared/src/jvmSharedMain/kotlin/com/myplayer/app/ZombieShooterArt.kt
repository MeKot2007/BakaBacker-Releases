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

// ==================== Голографический превью-стенд оперативника ====================

@Composable
internal fun ZombieOperativeShowcase(
    cls: ZombieClass,
    weapon: ZombieWeaponDef,
    weaponTier: ZombieItemTier,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 2f || h <= 2f) return@Canvas
        val cx = w * 0.46f
        val cy = h * 0.52f
        val unit = min(w, h) * 0.25f

        // Голографический постамент и прицельные кольца
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(cls.accentColor.copy(alpha = 0.26f), cls.accentColor.copy(alpha = 0.06f), Color.Transparent),
                center = Offset(cx, cy),
                radius = unit * 2.15f
            ),
            radius = unit * 2.15f,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = cls.accentColor.copy(alpha = 0.36f),
            radius = unit * 1.62f,
            center = Offset(cx, cy),
            style = Stroke(
                width = 1.6f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f))
            )
        )
        drawCircle(
            color = weaponTier.color.copy(alpha = 0.24f),
            radius = unit * 1.92f,
            center = Offset(cx, cy),
            style = Stroke(width = 1f)
        )
        // Шестиугольник на полу постамента
        val hex = Path().apply {
            val hr = unit * 1.32f
            for (k in 0..5) {
                val a = k * (PI.toFloat() / 3f) + 0.52f
                val hx = cx + cos(a) * hr
                val hy = cy + sin(a) * hr
                if (k == 0) moveTo(hx, hy) else lineTo(hx, hy)
            }
            close()
        }
        drawPath(hex, cls.accentColor.copy(alpha = 0.08f))
        drawPath(hex, cls.accentColor.copy(alpha = 0.32f), style = Stroke(1.2f))

        // Сам оперативник в высоком масштабе (под углом -14°, смотрит вправо-вверх)
        drawSculptedOperativeRig(
            cx = cx,
            cy = cy,
            r = unit,
            angleDeg = -14f,
            cls = cls,
            weapon = weapon,
            weaponTier = weaponTier,
            isLocal = true,
            stride = 0.2f,
            recoil = 0f,
            hurt = false
        )
    }
}

@Composable
internal fun ZombieOperativeAvatar(
    cls: ZombieClass,
    weapon: ZombieWeaponDef,
    weaponTier: ZombieItemTier = ZombieItemTier.STANDARD,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 2f || h <= 2f) return@Canvas
        val cx = w * 0.44f
        val cy = h * 0.50f
        val r = min(w, h) * 0.28f

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(cls.accentColor.copy(alpha = 0.24f), Color.Transparent),
                center = Offset(w * 0.5f, h * 0.5f),
                radius = min(w, h) * 0.52f
            ),
            radius = min(w, h) * 0.52f,
            center = Offset(w * 0.5f, h * 0.5f)
        )
        drawSculptedOperativeRig(
            cx = cx,
            cy = cy,
            r = r,
            angleDeg = -12f,
            cls = cls,
            weapon = weapon,
            weaponTier = weaponTier,
            isLocal = true,
            stride = 0f,
            recoil = 0f,
            hurt = false
        )
    }
}

/**
 * Общая детализированная верхняя проекция бойца — используется и в витрине меню, и на боевой арене!
 */
internal fun DrawScope.drawSculptedOperativeRig(
    cx: Float,
    cy: Float,
    r: Float,
    angleDeg: Float,
    cls: ZombieClass,
    weapon: ZombieWeaponDef,
    weaponTier: ZombieItemTier = ZombieItemTier.STANDARD,
    isLocal: Boolean = true,
    stride: Float = 0f,
    recoil: Float = 0f,
    hurt: Boolean = false
): Float {
    val s = (r / 15f).coerceAtLeast(0.35f)
    val accent = cls.accentColor
    val armorDark = Color(0xFF141B26)
    val armorMid = lerp(Color(0xFF283548), accent, 0.26f)
    val armorLight = lerp(armorMid, Color.White, 0.25f)

    // Мягкая тень на земле
    drawCircle(Color.Black.copy(alpha = 0.42f), r * 1.12f, Offset(cx + 2.6f * s, cy + 3.8f * s))

    var muzzleWorldDist = r * 1.85f
    withTransform({
        rotate(degrees = angleDeg, pivot = Offset(cx, cy))
    }) {
        // 1. Шагающие ботинки под торсом (анимация шага)
        val bootSlide = stride * r * 0.42f
        val bootCol = Color(0xFF0F172A)
        drawRoundRect(
            color = bootCol,
            topLeft = Offset(cx - r * 0.26f + bootSlide, cy - r * 0.62f),
            size = Size(r * 0.56f, r * 0.30f),
            cornerRadius = CornerRadius(r * 0.12f, r * 0.12f)
        )
        drawRoundRect(
            color = bootCol,
            topLeft = Offset(cx - r * 0.26f - bootSlide, cy + r * 0.32f),
            size = Size(r * 0.56f, r * 0.30f),
            cornerRadius = CornerRadius(r * 0.12f, r * 0.12f)
        )

        // 2. Классовый тактический ранец с подсветкой
        drawOperativeBackpack(cx, cy, r, s, cls, armorDark, accent)

        // 3. Широкие угловатые плечи и броне-наплечники
        val pauldronH = if (cls == ZombieClass.HEAVY) r * 0.58f else r * 0.44f
        val pauldronW = if (cls == ZombieClass.HEAVY) r * 0.82f else r * 0.68f
        val shoulderOffsetY = if (cls == ZombieClass.HEAVY) r * 0.66f else r * 0.58f

        // Предплечья и перчатки к оружию
        val kick = recoil * r * 0.18f
        val gripX = cx + r * 0.88f - kick
        val armW = (r * 0.27f).coerceAtLeast(2f)
        drawLine(armorDark, Offset(cx + r * 0.10f, cy - shoulderOffsetY), Offset(gripX + r * 0.12f, cy - r * 0.12f), armW + 1.4f * s, StrokeCap.Round)
        drawLine(armorMid, Offset(cx + r * 0.10f, cy - shoulderOffsetY), Offset(gripX + r * 0.12f, cy - r * 0.12f), armW, StrokeCap.Round)
        drawLine(armorDark, Offset(cx + r * 0.10f, cy + shoulderOffsetY), Offset(gripX - r * 0.10f, cy + r * 0.14f), armW + 1.4f * s, StrokeCap.Round)
        drawLine(armorMid, Offset(cx + r * 0.10f, cy + shoulderOffsetY), Offset(gripX - r * 0.10f, cy + r * 0.14f), armW, StrokeCap.Round)

        // Левый и правый броненаплечник со светлым бликом
        drawOperativePauldron(cx, cy, -1f, shoulderOffsetY, pauldronW, pauldronH, s, armorDark, armorMid, accent, hurt)
        drawOperativePauldron(cx, cy, 1f, shoulderOffsetY, pauldronW, pauldronH, s, armorDark, armorMid, accent, hurt)

        // 4. Многодетальное оружие в руках (с отдачей)
        val gunEndX = drawTopDownWeaponDetailed(cx - kick, cy, r, s, weapon, weaponTier)
        muzzleWorldDist = (gunEndX - cx)

        // 5. Нагрудная бронеплита
        drawOperativeChestPlate(cx, cy, r, s, armorDark, armorMid, armorLight, accent, hurt)

        // 6. Контурный тактический шлем + светящийся изогнутый визор
        drawOperativeHelmet(cx, cy, r, s, armorDark, accent, isLocal, visorAlpha = 1f)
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
    when (cls) {
        ZombieClass.ASSAULT -> {
            drawRoundRect(
                color = armorDark,
                topLeft = Offset(cx - r * 1.16f, cy - r * 0.56f),
                size = Size(r * 0.54f, r * 1.12f),
                cornerRadius = CornerRadius(3.5f * s, 3.5f * s)
            )
            drawRoundRect(
                color = accent.copy(alpha = 0.85f),
                topLeft = Offset(cx - r * 1.06f, cy - r * 0.34f),
                size = Size(r * 0.14f, r * 0.68f),
                cornerRadius = CornerRadius(1.5f * s, 1.5f * s)
            )
        }
        ZombieClass.MEDIC -> {
            drawRoundRect(
                color = Color(0xFFDCE6F2),
                topLeft = Offset(cx - r * 1.18f, cy - r * 0.58f),
                size = Size(r * 0.56f, r * 1.16f),
                cornerRadius = CornerRadius(4f * s, 4f * s)
            )
            drawRoundRect(
                color = Color(0xFF0F172A).copy(alpha = 0.25f),
                topLeft = Offset(cx - r * 1.18f, cy - r * 0.58f),
                size = Size(r * 0.56f, r * 1.16f),
                cornerRadius = CornerRadius(4f * s, 4f * s),
                style = Stroke((1.2f * s).coerceAtLeast(1f))
            )
            drawLine(Color(0xFF10B981), Offset(cx - r * 1.02f, cy), Offset(cx - r * 0.78f, cy), (2.6f * s).coerceAtLeast(1.4f), StrokeCap.Round)
            drawLine(Color(0xFF10B981), Offset(cx - r * 0.90f, cy - r * 0.18f), Offset(cx - r * 0.90f, cy + r * 0.18f), (2.6f * s).coerceAtLeast(1.4f), StrokeCap.Round)
        }
        ZombieClass.HEAVY -> {
            drawRoundRect(
                color = Color(0xFF182234),
                topLeft = Offset(cx - r * 1.30f, cy - r * 0.76f),
                size = Size(r * 0.72f, r * 1.52f),
                cornerRadius = CornerRadius(4.5f * s, 4.5f * s)
            )
            drawRoundRect(
                color = accent.copy(alpha = 0.45f),
                topLeft = Offset(cx - r * 1.30f, cy - r * 0.76f),
                size = Size(r * 0.72f, r * 1.52f),
                cornerRadius = CornerRadius(4.5f * s, 4.5f * s),
                style = Stroke((1.4f * s).coerceAtLeast(1f))
            )
            drawCircle(Color(0xFF38BDF8).copy(alpha = 0.35f), r * 0.32f, Offset(cx - r * 0.96f, cy))
            drawCircle(Color(0xFF7DD3FC), r * 0.16f, Offset(cx - r * 0.96f, cy))
        }
    }
}

internal fun DrawScope.drawOperativePauldron(
    cx: Float,
    cy: Float,
    sign: Float,
    shoulderOffsetY: Float,
    pauldronW: Float,
    pauldronH: Float,
    s: Float,
    armorDark: Color,
    armorMid: Color,
    accent: Color,
    hurt: Boolean
) {
    val py = cy + sign * shoulderOffsetY - pauldronH * 0.5f
    drawRoundRect(
        color = armorDark,
        topLeft = Offset(cx - pauldronW * 0.42f, py),
        size = Size(pauldronW, pauldronH),
        cornerRadius = CornerRadius(pauldronH * 0.42f, pauldronH * 0.42f)
    )
    drawRoundRect(
        color = if (hurt) Color(0xFFFF6B6B) else armorMid,
        topLeft = Offset(cx - pauldronW * 0.34f, py + 1.2f * s),
        size = Size(pauldronW * 0.82f, pauldronH - 2.4f * s),
        cornerRadius = CornerRadius(pauldronH * 0.35f, pauldronH * 0.35f)
    )
    drawLine(
        color = accent,
        start = Offset(cx - pauldronW * 0.12f, cy + sign * shoulderOffsetY),
        end = Offset(cx + pauldronW * 0.24f, cy + sign * shoulderOffsetY),
        strokeWidth = (2.1f * s).coerceAtLeast(1.2f),
        cap = StrokeCap.Round
    )
}

internal fun DrawScope.drawOperativeChestPlate(
    cx: Float,
    cy: Float,
    r: Float,
    s: Float,
    armorDark: Color,
    armorMid: Color,
    armorLight: Color,
    accent: Color,
    hurt: Boolean
) {
    val torsoColor = if (hurt) Color(0xFFFF5C77) else lerp(armorMid, accent, 0.18f)
    drawRoundRect(
        color = armorDark,
        topLeft = Offset(cx - r * 0.66f, cy - r * 0.72f),
        size = Size(r * 1.22f, r * 1.44f),
        cornerRadius = CornerRadius(r * 0.48f, r * 0.48f)
    )
    drawRoundRect(
        color = torsoColor,
        topLeft = Offset(cx - r * 0.56f, cy - r * 0.62f),
        size = Size(r * 1.04f, r * 1.24f),
        cornerRadius = CornerRadius(r * 0.40f, r * 0.40f)
    )
    drawRoundRect(
        color = armorLight.copy(alpha = 0.42f),
        topLeft = Offset(cx - r * 0.56f, cy - r * 0.62f),
        size = Size(r * 1.04f, r * 1.24f),
        cornerRadius = CornerRadius(r * 0.40f, r * 0.40f),
        style = Stroke((1.2f * s).coerceAtLeast(1f))
    )
}

internal fun DrawScope.drawOperativeHelmet(
    cx: Float,
    cy: Float,
    r: Float,
    s: Float,
    armorDark: Color,
    accent: Color,
    isLocal: Boolean,
    visorAlpha: Float = 1f
) {
    val helmR = r * 0.60f
    drawCircle(Color.Black.copy(alpha = 0.45f), helmR * 1.08f, Offset(cx + r * 0.02f, cy + r * 0.05f))
    drawCircle(
        color = lerp(accent, armorDark, 0.36f),
        radius = helmR,
        center = Offset(cx + r * 0.04f, cy)
    )
    drawCircle(
        color = lerp(accent, Color.White, 0.24f).copy(alpha = 0.72f),
        radius = helmR * 0.72f,
        center = Offset(cx - helmR * 0.08f, cy - helmR * 0.08f)
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.55f),
        radius = helmR,
        center = Offset(cx + r * 0.04f, cy),
        style = Stroke((1.3f * s).coerceAtLeast(1f))
    )
    val visorColor = (if (isLocal) Color(0xFF7DD3FC) else accent).copy(alpha = visorAlpha.coerceIn(0.18f, 1f))
    drawRoundRect(
        color = Color(0xFF0A1424),
        topLeft = Offset(cx + r * 0.20f, cy - r * 0.40f),
        size = Size(r * 0.40f, r * 0.80f),
        cornerRadius = CornerRadius(r * 0.22f, r * 0.22f)
    )
    drawRoundRect(
        color = visorColor,
        topLeft = Offset(cx + r * 0.26f, cy - r * 0.34f),
        size = Size(r * 0.30f, r * 0.68f),
        cornerRadius = CornerRadius(r * 0.16f, r * 0.16f)
    )
    drawLine(
        color = Color.White.copy(alpha = 0.82f * visorAlpha.coerceIn(0.2f, 1f)),
        start = Offset(cx + r * 0.38f, cy - r * 0.22f),
        end = Offset(cx + r * 0.38f, cy + r * 0.05f),
        strokeWidth = (1.6f * s).coerceAtLeast(1f),
        cap = StrokeCap.Round
    )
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
    weapon: ZombieWeaponDef,
    weaponTier: ZombieItemTier,
    isLocal: Boolean,
    collapseFrac: Float,
    legBuckle: Float,
    armDetached: Boolean,
    targetArmSide: Int,
    intactArmShScreen: Offset,
    intactArmHandScreen: Offset,
    weaponDropped: Boolean,
    weaponScreenPos: Offset,
    weaponAngleDeg: Float
) {
    val s = (r / 15f).coerceAtLeast(0.35f)
    val accent = cls.accentColor
    val armorDark = Color(0xFF141B26)
    val armorMid = lerp(Color(0xFF283548), accent, 0.26f)
    val armorLight = lerp(armorMid, Color.White, 0.25f)
    val gloveLight = Color(0xFFEAF6FF)
    val armW = (r * 0.31f).coerceAtLeast(2.4f)

    // 1. Выскользнувшее оружие на полу (отдельным визуальным слоем, инвентарь не трогаем)
    if (weaponDropped) {
        withTransform({
            rotate(degrees = weaponAngleDeg, pivot = weaponScreenPos)
        }) {
            // Тень от упавшего ствола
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
            armorDark = armorDark,
            armorMid = armorMid,
            accent = accent,
            gloveLight = gloveLight
        )
    }

    withTransform({
        rotate(degrees = angleDeg, pivot = Offset(cx, cy))
    }) {
        // Подламывающиеся ноги и ботинки (вытягиваются позади торса при падении)
        val bootCol = Color(0xFF0F172A)
        val legOut = r * (0.28f + 0.84f * collapseFrac)
        val legSplay = r * (0.44f + 0.24f * legBuckle)
        drawRoundRect(
            color = armorDark,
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
        drawRoundRect(
            color = armorDark,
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

        // Вторая (неотрываемая) рука раскидывается в сторону по мере падения
        val otherSign = -targetArmSide.toFloat()
        val shoulderOffsetY = if (cls == ZombieClass.HEAVY) r * 0.66f else r * 0.58f
        val otherSh = Offset(cx + r * 0.08f, cy + otherSign * shoulderOffsetY)
        val otherHand = Offset(
            cx + r * (0.86f - 0.52f * collapseFrac),
            cy + otherSign * r * (0.14f + 1.38f * collapseFrac)
        )
        drawOperativeLimbSegment(otherSh, otherHand, armW, s, armorDark, armorMid, accent, gloveLight)

        // Ранец, наплечники, нагрудная броня
        drawOperativeBackpack(cx, cy, r, s, cls, armorDark, accent)

        val pauldronH = if (cls == ZombieClass.HEAVY) r * 0.58f else r * 0.44f
        val pauldronW = if (cls == ZombieClass.HEAVY) r * 0.82f else r * 0.68f
        // Наплечник целой руки всегда на месте; наплечник оторванной руки — разорванный срез после отрыва
        drawOperativePauldron(cx, cy, otherSign, shoulderOffsetY, pauldronW, pauldronH, s, armorDark, armorMid, accent, hurt = false)
        if (!armDetached) {
            drawOperativePauldron(cx, cy, targetArmSide.toFloat(), shoulderOffsetY, pauldronW, pauldronH, s, armorDark, armorMid, accent, hurt = false)
        } else {
            val stumpOff = Offset(cx + r * 0.06f, cy + targetArmSide * shoulderOffsetY)
            drawCircle(Color(0xFF4C0A15), r * 0.30f, stumpOff)
            drawCircle(Color(0xFF991B1B), r * 0.20f, stumpOff)
        }

        if (!weaponDropped) {
            drawTopDownWeaponDetailed(cx, cy, r, s, weapon, weaponTier)
        }

        drawOperativeChestPlate(cx, cy, r, s, armorDark, armorMid, armorLight, accent, hurt = collapseFrac < 0.25f)

        // Шлем слегка запрокидывается, визор мягко притухает
        val helmOffX = r * (0.16f * collapseFrac)
        val helmOffY = r * (0.08f * collapseFrac * -targetArmSide)
        drawOperativeHelmet(
            cx = cx + helmOffX,
            cy = cy + helmOffY,
            r = r,
            s = s,
            armorDark = armorDark,
            accent = accent,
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
    val accent = cls.accentColor
    val armorDark = Color(0xFF0E1520)
    val armorMid = lerp(Color(0xFF2B3A50), accent, 0.30f)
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

internal fun DrawScope.drawTopDownWeaponDetailed(
    cx: Float,
    cy: Float,
    r: Float,
    s: Float,
    weapon: ZombieWeaponDef,
    tier: ZombieItemTier
): Float {
    val gunDark = Color(0xFF0E1520)
    val gunMetal = when (tier) {
        ZombieItemTier.STANDARD -> Color(0xFF475569)
        ZombieItemTier.RED -> Color(0xFF7F1D1D)
        ZombieItemTier.BLACK -> Color(0xFF1E293B)
    }
    val gunTrim = when (tier) {
        ZombieItemTier.STANDARD -> Color(0xFF94A3B8)
        ZombieItemTier.RED -> Color(0xFFEF4444)
        ZombieItemTier.BLACK -> Color(0xFF38BDF8)
    }
    val accent = weapon.tracerColor

    return when (weapon.category) {
        ZombieWeaponCategory.PISTOL -> {
            val len = r * 1.48f
            drawRoundRect(gunDark, Offset(cx + r * 0.42f, cy - r * 0.18f), Size(len - r * 0.42f, r * 0.36f), CornerRadius(2f * s, 2f * s))
            drawRoundRect(gunMetal, Offset(cx + r * 0.48f, cy - r * 0.12f), Size(len - r * 0.56f, r * 0.24f), CornerRadius(1.5f * s, 1.5f * s))
            drawLine(accent, Offset(cx + r * 0.82f, cy), Offset(cx + len - r * 0.08f, cy), (1.8f * s).coerceAtLeast(1f))
            cx + len
        }
        ZombieWeaponCategory.SMG -> {
            val len = r * 1.66f
            drawRoundRect(gunDark, Offset(cx + r * 0.34f, cy - r * 0.20f), Size(len - r * 0.34f, r * 0.40f), CornerRadius(2.5f * s, 2.5f * s))
            // Боковой магазин
            drawRoundRect(gunMetal, Offset(cx + r * 0.82f, cy + r * 0.14f), Size(r * 0.28f, r * 0.34f), CornerRadius(1.5f * s, 1.5f * s))
            drawLine(gunTrim, Offset(cx + r * 0.46f, cy - r * 0.05f), Offset(cx + len * 0.92f, cy - r * 0.05f), (2.0f * s).coerceAtLeast(1.2f))
            drawLine(accent, Offset(cx + r * 1.24f, cy), Offset(cx + len, cy), (2.2f * s).coerceAtLeast(1.2f))
            cx + len
        }
        ZombieWeaponCategory.SHOTGUN -> {
            val len = r * 1.84f
            drawRoundRect(gunDark, Offset(cx + r * 0.22f, cy - r * 0.22f), Size(len - r * 0.22f, r * 0.44f), CornerRadius(2.5f * s, 2.5f * s))
            // Широкое цевьё и двойной ствол
            drawRoundRect(Color(0xFF9A3412), Offset(cx + r * 0.72f, cy - r * 0.18f), Size(r * 0.64f, r * 0.36f), CornerRadius(2f * s, 2f * s))
            drawLine(gunTrim, Offset(cx + r * 1.32f, cy - r * 0.08f), Offset(cx + len, cy - r * 0.08f), (2.2f * s).coerceAtLeast(1.3f))
            drawLine(gunTrim, Offset(cx + r * 1.32f, cy + r * 0.08f), Offset(cx + len, cy + r * 0.08f), (2.2f * s).coerceAtLeast(1.3f))
            cx + len
        }
        ZombieWeaponCategory.ASSAULT_RIFLE -> {
            val len = r * 1.96f
            drawRoundRect(gunDark, Offset(cx + r * 0.22f, cy - r * 0.20f), Size(len - r * 0.22f, r * 0.40f), CornerRadius(2.5f * s, 2.5f * s))
            drawRoundRect(gunMetal, Offset(cx + r * 0.44f, cy - r * 0.15f), Size(r * 0.94f, r * 0.30f), CornerRadius(2f * s, 2f * s))
            // Коллиматор и дульный тормоз
            drawRoundRect(gunTrim, Offset(cx + r * 0.56f, cy - r * 0.10f), Size(r * 0.34f, r * 0.20f), CornerRadius(1.5f * s, 1.5f * s))
            drawLine(accent, Offset(cx + r * 1.38f, cy), Offset(cx + len - r * 0.08f, cy), (2.4f * s).coerceAtLeast(1.4f))
            drawRoundRect(gunTrim, Offset(cx + len - r * 0.14f, cy - r * 0.14f), Size(r * 0.14f, r * 0.28f), CornerRadius(1f * s, 1f * s))
            cx + len
        }
        ZombieWeaponCategory.LMG -> {
            val len = r * 2.08f
            // Короб с лентой
            drawRoundRect(Color(0xFF1F2937), Offset(cx + r * 0.62f, cy - r * 0.46f), Size(r * 0.52f, r * 0.92f), CornerRadius(3f * s, 3f * s))
            drawRoundRect(gunTrim.copy(alpha = 0.6f), Offset(cx + r * 0.62f, cy - r * 0.46f), Size(r * 0.52f, r * 0.92f), CornerRadius(3f * s, 3f * s), style = Stroke((1.2f * s).coerceAtLeast(1f)))
            drawRoundRect(gunDark, Offset(cx + r * 0.20f, cy - r * 0.24f), Size(len - r * 0.20f, r * 0.48f), CornerRadius(2.5f * s, 2.5f * s))
            drawLine(gunTrim, Offset(cx + r * 1.16f, cy - r * 0.09f), Offset(cx + len, cy - r * 0.09f), (2.4f * s).coerceAtLeast(1.4f))
            drawLine(accent, Offset(cx + r * 1.16f, cy + r * 0.09f), Offset(cx + len, cy + r * 0.09f), (2.4f * s).coerceAtLeast(1.4f))
            cx + len
        }
        ZombieWeaponCategory.SNIPER -> {
            val len = r * 2.34f
            drawRoundRect(gunDark, Offset(cx + r * 0.18f, cy - r * 0.17f), Size(len - r * 0.18f, r * 0.34f), CornerRadius(2f * s, 2f * s))
            drawRoundRect(gunMetal, Offset(cx + r * 0.38f, cy - r * 0.13f), Size(r * 0.98f, r * 0.26f), CornerRadius(1.5f * s, 1.5f * s))
            // Длинная оптика сверху
            drawRoundRect(gunTrim, Offset(cx + r * 0.52f, cy - r * 0.25f), Size(r * 0.72f, r * 0.20f), CornerRadius(2f * s, 2f * s))
            drawLine(accent, Offset(cx + r * 1.38f, cy), Offset(cx + len, cy), (2.2f * s).coerceAtLeast(1.2f))
            drawRoundRect(gunTrim, Offset(cx + len - r * 0.18f, cy - r * 0.16f), Size(r * 0.18f, r * 0.32f), CornerRadius(1.2f * s, 1.2f * s))
            cx + len
        }
        ZombieWeaponCategory.PLASMA -> {
            val len = r * 1.94f
            drawRoundRect(Color(0xFF1E1B4B), Offset(cx + r * 0.24f, cy - r * 0.27f), Size(len - r * 0.24f, r * 0.54f), CornerRadius(4f * s, 4f * s))
            drawRoundRect(Color(0xFF4338CA), Offset(cx + r * 0.34f, cy - r * 0.19f), Size(len - r * 0.44f, r * 0.38f), CornerRadius(3f * s, 3f * s))
            for (k in 0..2) {
                val kx = cx + r * (0.82f + k * 0.32f)
                drawLine(Color(0xFFE879F9), Offset(kx, cy - r * 0.28f), Offset(kx, cy + r * 0.28f), (2.8f * s).coerceAtLeast(1.5f), StrokeCap.Round)
            }
            drawCircle(Color(0xFFF0ABFC), r * 0.16f, Offset(cx + len - r * 0.08f, cy))
            cx + len
        }
        ZombieWeaponCategory.LAUNCHER -> {
            val len = r * 2.12f
            drawRoundRect(Color(0xFF27272A), Offset(cx - r * 0.24f, cy - r * 0.08f), Size(len + r * 0.24f, r * 0.54f), CornerRadius(3.5f * s, 3.5f * s))
            drawRoundRect(gunTrim, Offset(cx + r * 0.35f, cy - r * 0.04f), Size(r * 0.72f, r * 0.46f), CornerRadius(2f * s, 2f * s))
            drawRoundRect(Color(0xFFEF4444), Offset(cx + len - r * 0.30f, cy - r * 0.10f), Size(r * 0.32f, r * 0.58f), CornerRadius(2.5f * s, 2.5f * s))
            cx + len
        }
    }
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

// ==================== Боковые металлические рендеры всех 8 стволов ====================

@Composable
internal fun ZombieWeaponSideArt(
    weapon: ZombieWeaponDef,
    tier: ZombieItemTier,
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
            ZombieItemTier.BLACK -> Color(0xFF1E293B)
        }
        val darkMetal = Color(0xFF0F172A)
        val highlight = when (tier) {
            ZombieItemTier.STANDARD -> Color(0xFFCBD5E1)
            ZombieItemTier.RED -> Color(0xFFFCA5A5)
            ZombieItemTier.BLACK -> Color(0xFF7DD3FC)
        }
        val accent = weapon.tracerColor

        if (showBackdropGlow) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(tier.color.copy(alpha = 0.24f), accent.copy(alpha = 0.08f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = w * 0.48f
                ),
                radius = w * 0.48f,
                center = Offset(cx, cy)
            )
            // Горизонтальная линия-прицел чертежа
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
            drawRoundRect(
                color = col,
                topLeft = Offset(rx(x), ry(y)),
                size = Size(rw * scale, rh * scale),
                cornerRadius = CornerRadius(cr * scale, cr * scale)
            )
        }

        when (weapon.category) {
            ZombieWeaponCategory.PISTOL -> {
                // Рукоятка под углом
                val grip = Path().apply {
                    moveTo(rx(-22f), ry(-2f))
                    lineTo(rx(-6f), ry(-2f))
                    lineTo(rx(-12f), ry(21f))
                    lineTo(rx(-28f), ry(21f))
                    close()
                }
                drawPath(grip, darkMetal)
                // Спусковая скоба
                drawRoundRect(darkMetal, Offset(rx(-8f), ry(-1f)), Size(14f * scale, 10f * scale), CornerRadius(3f * scale, 3f * scale), style = Stroke(2.2f * scale))
                // Затвор и ствол
                rr(-24f, -15f, 54f, 14f, primaryMetal, 3f)
                rr(-22f, -13f, 48f, 4f, highlight.copy(alpha = 0.55f), 1.5f)
                rr(28f, -12f, 10f, 6f, darkMetal, 1.5f)
                // Тактическая вставка
                rr(-10f, -6f, 26f, 3.2f, accent, 1f)
            }
            ZombieWeaponCategory.SMG -> {
                // Приклад
                rr(-54f, -9f, 22f, 6f, darkMetal, 2f)
                rr(-56f, -11f, 6f, 14f, darkMetal, 2f)
                // Изогнутый магазин
                val mag = Path().apply {
                    moveTo(rx(6f), ry(3f))
                    lineTo(rx(16f), ry(3f))
                    lineTo(rx(23f), ry(24f))
                    lineTo(rx(13f), ry(24f))
                    close()
                }
                drawPath(mag, darkMetal)
                // Рукоять
                rr(-22f, 2f, 10f, 18f, darkMetal, 2f)
                // Корпус + перфорированное цевьё
                rr(-34f, -13f, 68f, 16f, primaryMetal, 3f)
                rr(-30f, -11f, 58f, 4f, highlight.copy(alpha = 0.5f), 1.5f)
                rr(34f, -10f, 22f, 8f, darkMetal, 2f)
                // Коллиматор
                rr(-14f, -20f, 18f, 7f, darkMetal, 2f)
                rr(-8f, -18f, 8f, 3f, accent, 1f)
                rr(4f, -4f, 24f, 3.5f, accent, 1f)
            }
            ZombieWeaponCategory.SHOTGUN -> {
                // Приклад
                val stock = Path().apply {
                    moveTo(rx(-60f), ry(-5f))
                    lineTo(rx(-28f), ry(-10f))
                    lineTo(rx(-26f), ry(4f))
                    lineTo(rx(-60f), ry(14f))
                    close()
                }
                drawPath(stock, Color(0xFF7C2D12))
                // Ствольная коробка
                rr(-30f, -13f, 44f, 16f, primaryMetal, 3f)
                rr(-26f, -11f, 36f, 4f, highlight.copy(alpha = 0.5f), 1.5f)
                // Ствол + подствольная трубка + помпа
                rr(12f, -12f, 48f, 6.5f, darkMetal, 1.5f)
                rr(12f, -4f, 40f, 5.5f, primaryMetal, 1.5f)
                rr(16f, -4f, 26f, 8.5f, Color(0xFF9A3412), 2.5f)
                rr(-12f, -5f, 16f, 3f, accent, 1f)
            }
            ZombieWeaponCategory.ASSAULT_RIFLE -> {
                // Тактический приклад
                rr(-62f, -11f, 26f, 15f, darkMetal, 3f)
                rr(-56f, -7f, 14f, 6f, primaryMetal.copy(alpha = 0.5f), 1.5f)
                // Рукоять и рожок
                rr(-24f, 3f, 10f, 17f, darkMetal, 2f)
                val mag = Path().apply {
                    moveTo(rx(2f), ry(4f))
                    lineTo(rx(14f), ry(4f))
                    lineTo(rx(18f), ry(23f))
                    lineTo(rx(6f), ry(23f))
                    close()
                }
                drawPath(mag, darkMetal)
                // Ресивер и цевьё RIS
                rr(-36f, -14f, 70f, 18f, primaryMetal, 3f)
                rr(-32f, -12f, 62f, 4.5f, highlight.copy(alpha = 0.55f), 1.5f)
                // Ствол и пламегаситель
                rr(34f, -10f, 24f, 6f, darkMetal, 1.5f)
                rr(55f, -12f, 8f, 10f, highlight, 1.5f)
                // Прицел ACOG
                rr(-18f, -22f, 24f, 8f, darkMetal, 2.5f)
                rr(-12f, -20f, 12f, 3.5f, accent, 1f)
                rr(4f, -4f, 24f, 3f, accent, 1f)
            }
            ZombieWeaponCategory.LMG -> {
                // Тяжёлый приклад и рукоять
                rr(-64f, -10f, 24f, 17f, darkMetal, 3f)
                rr(-28f, 4f, 10f, 17f, darkMetal, 2f)
                // Большой короб патронов
                rr(-6f, 4f, 26f, 20f, Color(0xFF1F2937), 3f)
                rr(-2f, 8f, 18f, 4f, Color(0xFFFBBF24), 1f)
                // Массивная ствольная коробка + перфорированный кожух ствола
                rr(-40f, -16f, 78f, 21f, primaryMetal, 3.5f)
                rr(-34f, -14f, 66f, 4.5f, highlight.copy(alpha = 0.55f), 1.5f)
                rr(36f, -12f, 28f, 9f, darkMetal, 2f)
                for (i in 0..3) {
                    rr(39f + i * 6f, -10f, 3.2f, 4f, accent, 1f)
                }
                // Сложенные сошки
                drawLine(highlight, Offset(rx(40f), ry(0f)), Offset(rx(54f), ry(14f)), 2.4f * scale, StrokeCap.Round)
            }
            ZombieWeaponCategory.SNIPER -> {
                // Скелетный приклад
                rr(-66f, -9f, 28f, 15f, darkMetal, 3f)
                rr(-60f, -4f, 16f, 6f, Color(0xFF070A12), 1.5f)
                // Магазин и рукоять
                rr(-28f, 3f, 9f, 15f, darkMetal, 2f)
                rr(-6f, 3f, 14f, 14f, darkMetal, 2f)
                // Узкий ресивер + сверхдлинный ствол
                rr(-38f, -11f, 58f, 14f, primaryMetal, 2.5f)
                rr(20f, -9f, 42f, 5.5f, darkMetal, 1.5f)
                rr(58f, -11.5f, 9f, 10f, highlight, 1.5f)
                // Большая снайперская оптика
                rr(-24f, -22f, 42f, 8.5f, darkMetal, 3f)
                rr(-18f, -20f, 30f, 3f, highlight.copy(alpha = 0.65f), 1f)
                drawCircle(accent, 2.8f * scale, Offset(rx(18f), ry(-17.8f)))
                rr(-10f, -4f, 26f, 2.6f, accent, 1f)
            }
            ZombieWeaponCategory.PLASMA -> {
                // Футуристический корпус
                rr(-58f, -10f, 24f, 18f, Color(0xFF1E1B4B), 4f)
                rr(-38f, -16f, 84f, 24f, Color(0xFF312E81), 5f)
                rr(-32f, -14f, 70f, 5f, Color(0xFF818CF8).copy(alpha = 0.55f), 2f)
                // Энергоядро и катушки
                rr(-16f, 6f, 22f, 15f, Color(0xFF1E1B4B), 3f)
                rr(-11f, 9f, 12f, 8f, accent, 2f)
                for (i in 0..3) {
                    rr(6f + i * 10f, -12f, 5.5f, 16f, accent, 2f)
                }
                // Светящийся излучатель
                drawCircle(accent.copy(alpha = 0.45f), 11f * scale, Offset(rx(52f), ry(-4f)))
                rr(44f, -11f, 14f, 14f, Color(0xFFE879F9), 4f)
            }
            ZombieWeaponCategory.LAUNCHER -> {
                // Массивная пусковая труба
                rr(-60f, -15f, 114f, 24f, Color(0xFF334155), 5f)
                rr(-54f, -12f, 102f, 5f, highlight.copy(alpha = 0.48f), 2f)
                // Раструб сзади и боеголовка спереди
                rr(-65f, -18f, 10f, 30f, darkMetal, 3f)
                rr(48f, -17f, 14f, 28f, Color(0xFFDC2626), 4f)
                // Рукояти и прицельный блок
                rr(-16f, 9f, 10f, 15f, darkMetal, 2f)
                rr(14f, 9f, 10f, 14f, darkMetal, 2f)
                rr(-22f, -23f, 24f, 8f, darkMetal, 2.5f)
                rr(-16f, -21f, 12f, 3.5f, accent, 1f)
                // Жёлтая предупредительная полоса
                rr(24f, -15f, 7f, 24f, Color(0xFFFACC15), 1f)
            }
        }
    }
}

// ==================== Векторные иконки 4 слотов брони ====================

@Composable
internal fun ZombieArmorArt(
    slot: ZombieArmorSlot,
    tier: ZombieItemTier,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas
        val cx = w * 0.5f
        val cy = h * 0.5f
        val u = min(w, h) * 0.38f

        val mainCol = lerp(Color(0xFF334155), tier.color, 0.35f)
        val darkCol = Color(0xFF0F172A)
        val glowCol = tier.color

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glowCol.copy(alpha = 0.24f), Color.Transparent),
                center = Offset(cx, cy),
                radius = u * 1.4f
            ),
            radius = u * 1.4f,
            center = Offset(cx, cy)
        )

        when (slot) {
            ZombieArmorSlot.HELMET -> {
                val helm = Path().apply {
                    moveTo(cx - u * 0.85f, cy + u * 0.35f)
                    cubicTo(cx - u * 0.9f, cy - u * 0.95f, cx + u * 0.9f, cy - u * 0.95f, cx + u * 0.85f, cy + u * 0.35f)
                    lineTo(cx + u * 0.62f, cy + u * 0.78f)
                    lineTo(cx - u * 0.62f, cy + u * 0.78f)
                    close()
                }
                drawPath(helm, mainCol)
                drawPath(helm, glowCol, style = Stroke(u * 0.14f, join = StrokeJoin.Round))
                // Визор
                drawRoundRect(
                    color = darkCol,
                    topLeft = Offset(cx - u * 0.58f, cy - u * 0.12f),
                    size = Size(u * 1.16f, u * 0.42f),
                    cornerRadius = CornerRadius(u * 0.16f, u * 0.16f)
                )
                drawRoundRect(
                    color = glowCol,
                    topLeft = Offset(cx - u * 0.48f, cy - u * 0.04f),
                    size = Size(u * 0.96f, u * 0.24f),
                    cornerRadius = CornerRadius(u * 0.10f, u * 0.10f)
                )
            }
            ZombieArmorSlot.VEST -> {
                val vest = Path().apply {
                    moveTo(cx - u * 0.62f, cy - u * 0.82f)
                    lineTo(cx - u * 0.28f, cy - u * 0.82f)
                    lineTo(cx - u * 0.20f, cy - u * 0.45f)
                    lineTo(cx + u * 0.20f, cy - u * 0.45f)
                    lineTo(cx + u * 0.28f, cy - u * 0.82f)
                    lineTo(cx + u * 0.62f, cy - u * 0.82f)
                    lineTo(cx + u * 0.84f, cy - u * 0.22f)
                    lineTo(cx + u * 0.74f, cy + u * 0.84f)
                    lineTo(cx - u * 0.74f, cy + u * 0.84f)
                    lineTo(cx - u * 0.84f, cy - u * 0.22f)
                    close()
                }
                drawPath(vest, mainCol)
                drawPath(vest, glowCol, style = Stroke(u * 0.13f, join = StrokeJoin.Round))
                // Бронепластина и подсумки
                drawRoundRect(darkCol, Offset(cx - u * 0.44f, cy - u * 0.20f), Size(u * 0.88f, u * 0.56f), CornerRadius(u * 0.10f, u * 0.10f))
                drawLine(glowCol, Offset(cx - u * 0.36f, cy + u * 0.54f), Offset(cx + u * 0.36f, cy + u * 0.54f), u * 0.14f, StrokeCap.Round)
            }
            ZombieArmorSlot.GLOVES -> {
                // Тактическая крага
                drawRoundRect(mainCol, Offset(cx - u * 0.54f, cy - u * 0.25f), Size(u * 1.08f, u * 1.05f), CornerRadius(u * 0.24f, u * 0.24f))
                for (i in 0..3) {
                    val fx = cx - u * 0.46f + i * u * 0.26f
                    drawRoundRect(mainCol, Offset(fx, cy - u * 0.80f), Size(u * 0.20f, u * 0.64f), CornerRadius(u * 0.10f, u * 0.10f))
                }
                // Накладка на костяшки
                drawRoundRect(glowCol, Offset(cx - u * 0.46f, cy - u * 0.14f), Size(u * 0.92f, u * 0.24f), CornerRadius(u * 0.10f, u * 0.10f))
                drawRoundRect(darkCol, Offset(cx - u * 0.46f, cy + u * 0.34f), Size(u * 0.92f, u * 0.30f), CornerRadius(u * 0.10f, u * 0.10f))
            }
            ZombieArmorSlot.BOOTS -> {
                val boot = Path().apply {
                    moveTo(cx - u * 0.52f, cy - u * 0.84f)
                    lineTo(cx + u * 0.16f, cy - u * 0.84f)
                    lineTo(cx + u * 0.22f, cy + u * 0.16f)
                    lineTo(cx + u * 0.84f, cy + u * 0.36f)
                    lineTo(cx + u * 0.84f, cy + u * 0.80f)
                    lineTo(cx - u * 0.62f, cy + u * 0.80f)
                    close()
                }
                drawPath(boot, mainCol)
                drawPath(boot, glowCol, style = Stroke(u * 0.13f, join = StrokeJoin.Round))
                drawLine(darkCol, Offset(cx - u * 0.62f, cy + u * 0.68f), Offset(cx + u * 0.84f, cy + u * 0.68f), u * 0.20f)
                drawLine(glowCol, Offset(cx - u * 0.36f, cy - u * 0.42f), Offset(cx + u * 0.04f, cy - u * 0.42f), u * 0.14f, StrokeCap.Round)
            }
        }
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
