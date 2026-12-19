package android.graphics

import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.Font
import org.jetbrains.skia.Image
import org.jetbrains.skia.MaskFilter
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.Paint as SkPaint
import org.jetbrains.skia.Rect as SkRect
import org.jetbrains.skia.SamplingMode

/**
 * Desktop-реализация android.graphics.Canvas поверх org.jetbrains.skia.Canvas.
 *
 * Все draw*-методы пишут в пиксели переданного [bitmap]. Краска [Paint] используется напрямую:
 * её skia-копия поддерживается актуальной самим [Paint] (цвет, стиль, обводка, шейдер, наложение).
 */
class Canvas private constructor(internal val skia: org.jetbrains.skia.Canvas, private val bitmap: Bitmap?) {

    constructor(bitmap: Bitmap) : this(org.jetbrains.skia.Canvas(bitmap.skia), bitmap)

    /** Холст поверх уже созданного Skia-холста (например, canvas Compose-композиции). */
    internal constructor(skia: org.jetbrains.skia.Canvas) : this(skia, null)

    /** Ширина холста (совпадает с шириной битмапа). */
    @get:JvmName("widthProp")
    val width: Int
        get() = bitmap?.width ?: 0

    /** Высота холста (совпадает с высотой битмапа). */
    @get:JvmName("heightProp")
    val height: Int
        get() = bitmap?.height ?: 0

    fun getWidth(): Int = width
    fun getHeight(): Int = height

    // ---- Сохранение состояния ----

    fun save(): Int = skia.save()

    fun saveLayer(bounds: RectF?, paint: Paint?): Int = skia.saveLayer(bounds?.skiaRect(), paint?.skia)

    fun saveLayer(left: Float, top: Float, right: Float, bottom: Float, paint: Paint?): Int =
        skia.saveLayer(left, top, right, bottom, paint?.skia ?: SkPaint())

    fun restore() {
        skia.restore()
    }

    fun restoreToCount(saveCount: Int) {
        skia.restoreToCount(saveCount)
    }

    fun getSaveCount(): Int = skia.saveCount

    // ---- Преобразования ----

    fun translate(dx: Float, dy: Float) {
        skia.translate(dx, dy)
    }

    fun scale(sx: Float, sy: Float) {
        skia.scale(sx, sy)
    }

    fun scale(sx: Float, sy: Float, px: Float, py: Float) {
        translate(px, py)
        skia.scale(sx, sy)
        translate(-px, -py)
    }

    fun rotate(degrees: Float) {
        skia.rotate(degrees)
    }

    fun rotate(degrees: Float, px: Float, py: Float) {
        skia.rotate(degrees, px, py)
    }

    fun skew(sx: Float, sy: Float) {
        skia.skew(sx, sy)
    }

    fun concat(matrix: Matrix) {
        skia.concat(matrix.toSkiaMatrix33())
    }

    // ---- Клипы ----

    fun clipRect(rect: RectF): Boolean = clipRect(rect.left, rect.top, rect.right, rect.bottom)

    fun clipRect(rect: Rect): Boolean =
        clipRect(rect.left.toFloat(), rect.top.toFloat(), rect.right.toFloat(), rect.bottom.toFloat())

    fun clipRect(left: Float, top: Float, right: Float, bottom: Float): Boolean {
        skia.clipRect(SkRect.makeLTRB(left, top, right, bottom))
        return true
    }

    fun clipPath(path: Path): Boolean {
        skia.clipPath(path.skia)
        return true
    }

    // ---- Заливка холста ----

    fun drawColor(color: Int) {
        SkPaint().use { fill ->
            fill.color = color
            fill.blendMode = BlendMode.SRC_OVER
            skia.drawPaint(fill)
        }
    }

    fun drawColor(color: Int, mode: PorterDuff.Mode) {
        SkPaint().use { fill ->
            fill.color = color
            fill.blendMode = mode.skia
            skia.drawPaint(fill)
        }
    }

    fun drawARGB(a: Int, r: Int, g: Int, b: Int) {
        drawColor(Color.argb(a, r, g, b))
    }

    fun drawRGB(r: Int, g: Int, b: Int) {
        drawColor(Color.rgb(r, g, b))
    }

    fun drawPaint(paint: Paint) {
        skia.drawPaint(paint.skia)
    }

    // ---- Фигуры ----

    fun drawRect(rect: RectF, paint: Paint) {
        skia.drawRect(rect.skiaRect(), paint.skia)
    }

    fun drawRect(rect: Rect, paint: Paint) {
        skia.drawRect(rect.skiaRect(), paint.skia)
    }

    fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) {
        skia.drawRect(SkRect.makeLTRB(left, top, right, bottom), paint.skia)
    }

    fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
        skia.drawRRect(rrect(rect, rx, ry), paint.skia)
    }

    fun drawRoundRect(left: Float, top: Float, right: Float, bottom: Float, rx: Float, ry: Float, paint: Paint) {
        drawRoundRect(RectF(left, top, right, bottom), rx, ry, paint)
    }

    fun drawOval(rect: RectF, paint: Paint) {
        skia.drawOval(rect.skiaRect(), paint.skia)
    }

    fun drawOval(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) {
        drawOval(RectF(left, top, right, bottom), paint)
    }

    fun drawCircle(cx: Float, cy: Float, radius: Float, paint: Paint) {
        skia.drawCircle(cx, cy, radius, paint.skia)
    }

    fun drawArc(oval: RectF, startAngle: Float, sweepAngle: Float, useCenter: Boolean, paint: Paint) {
        skia.drawArc(oval.left, oval.top, oval.right, oval.bottom, startAngle, sweepAngle, useCenter, paint.skia)
    }

    fun drawArc(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        startAngle: Float,
        sweepAngle: Float,
        useCenter: Boolean,
        paint: Paint
    ) {
        drawArc(RectF(left, top, right, bottom), startAngle, sweepAngle, useCenter, paint)
    }

    fun drawPath(path: Path, paint: Paint) {
        skia.drawPath(path.skia, paint.skia)
    }

    // ---- Линии и точки ----

    fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) {
        skia.drawLine(startX, startY, stopX, stopY, paint.skia)
    }

    fun drawPoint(x: Float, y: Float, paint: Paint) {
        skia.drawPoint(x, y, paint.skia)
    }

    fun drawPoints(pts: FloatArray, paint: Paint) {
        skia.drawPoints(pts, paint.skia)
    }

    // ---- Растровые изображения ----

    fun drawBitmap(bitmap: Bitmap, left: Float, top: Float, paint: Paint?) {
        drawBitmap(bitmap, null, RectF(left, top, left + bitmap.width, top + bitmap.height), paint)
    }

    fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: RectF, paint: Paint?) {
        val image = Image.makeFromBitmap(bitmap.skia)
        image.use {
            val srcRect = src?.skiaRect() ?: SkRect.makeWH(bitmap.width.toFloat(), bitmap.height.toFloat())
            val sampling = if (paint?.isFilterBitmap == true) SamplingMode.LINEAR else SamplingMode.DEFAULT
            // drawImageRect требует краску: null на Android означает «краска по умолчанию»
            val fill = paint?.skia ?: SkPaint()
            try {
                skia.drawImageRect(image, srcRect, dst.skiaRect(), sampling, fill, true)
            } finally {
                // Краску Paint закрывать нельзя — она принадлежит вызывающему коду
                if (paint == null) fill.close()
            }
        }
    }

    fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: Rect, paint: Paint?) {
        drawBitmap(bitmap, src, RectF(dst), paint)
    }

    // ---- Текст ----

    /** Текст по базовой линии (x, y) с учётом textAlign/letterSpacing, тени и фальш-жирности. */
    fun drawText(text: String, x: Float, y: Float, paint: Paint) {
        val width = paint.measureText(text)
        val alignedX = when (paint.textAlign) {
            Paint.Align.LEFT -> x
            Paint.Align.CENTER -> x - width / 2f
            Paint.Align.RIGHT -> x - width
        }
        paint.makeFont().use { font ->
            if (paint.hasShadow) drawTextShadow(text, alignedX, y, font, paint)
            drawGlyphs(text, alignedX, y, font, paint.skia, paint)
            if (paint.needsFakeBold()) {
                fakeBoldPaint(paint).use { drawGlyphs(text, alignedX, y, font, it, paint) }
            }
        }
    }

    private fun drawTextShadow(text: String, x: Float, y: Float, font: Font, paint: Paint) {
        SkPaint().use { shadow ->
            shadow.color = paint.shadowColor
            shadow.isAntiAlias = paint.isAntiAlias
            if (paint.shadowRadius > 0f) {
                // Соответствие Android BlurMaskFilter: sigma = radius * 0.57735 + 0.5
                shadow.maskFilter = MaskFilter.makeBlur(FilterBlurMode.NORMAL, paint.shadowRadius * 0.57735f + 0.5f)
            }
            drawGlyphs(text, x + paint.shadowDx, y + paint.shadowDy, font, shadow, paint)
        }
    }

    /** Прорисовка строки: единым вызовом или посимвольно (letterSpacing). */
    private fun drawGlyphs(text: String, x: Float, y: Float, font: Font, fill: SkPaint, paint: Paint) {
        if (paint.letterSpacing == 0f) {
            skia.drawString(text, x, y, font, fill)
            return
        }
        var cursor = x
        for (ch in text) {
            val glyph = ch.toString()
            skia.drawString(glyph, cursor, y, font, fill)
            cursor += font.measureTextWidth(glyph, fill) + paint.letterSpacing * paint.textSize
        }
    }

    /** Краска-обводка для фальш-жирности: контур толщиной в 1/24 кегля поверх заливки (как в Skia). */
    private fun fakeBoldPaint(paint: Paint): SkPaint = SkPaint().apply {
        color = paint.color
        blendMode = paint.skia.blendMode
        shader = paint.skia.shader
        isAntiAlias = paint.isAntiAlias
        mode = PaintMode.STROKE
        strokeWidth = paint.textSize / 24f
        strokeCap = PaintStrokeCap.ROUND
        strokeJoin = PaintStrokeJoin.ROUND
    }
}
