package android.graphics

import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Font
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin

/**
 * Desktop-реализация android.graphics.Paint поверх org.jetbrains.skia.Paint.
 *
 * Текст рисуется системным шрифтом через [Font]; толщина/наклон берутся из [typeface],
 * фальш-жирность имитируется обводкой, тень — отдельным проходом с блюром.
 * Для каждой краски доступны обе формы доступа Android: `paint.color = …` и `paint.setColor(…)`.
 */
class Paint() {

    internal val skia = org.jetbrains.skia.Paint()

    constructor(flags: Int) : this() {
        isAntiAlias = flags and ANTI_ALIAS_FLAG != 0
        isDither = flags and DITHER_FLAG != 0
        isFilterBitmap = flags and FILTER_BITMAP_FLAG != 0
        isFakeBoldText = flags and FAKE_BOLD_TEXT_FLAG != 0
        isUnderlineText = flags and UNDERLINE_TEXT_FLAG != 0
        isStrikeThruText = flags and STRIKE_THRU_TEXT_FLAG != 0
    }

    constructor(other: Paint?) : this() {
        if (other == null) return
        isAntiAlias = other.isAntiAlias
        isDither = other.isDither
        isFilterBitmap = other.isFilterBitmap
        isFakeBoldText = other.isFakeBoldText
        isUnderlineText = other.isUnderlineText
        isStrikeThruText = other.isStrikeThruText
        color = other.color
        style = other.style
        strokeWidth = other.strokeWidth
        strokeCap = other.strokeCap
        strokeJoin = other.strokeJoin
        strokeMiter = other.strokeMiter
        textSize = other.textSize
        typeface = other.typeface
        textAlign = other.textAlign
        textScaleX = other.textScaleX
        textSkewX = other.textSkewX
        letterSpacing = other.letterSpacing
        shader = other.shader
        xfermode = other.xfermode
        pathEffect = other.pathEffect
        if (other.hasShadow) setShadowLayer(other.shadowRadius, other.shadowDx, other.shadowDy, other.shadowColor)
    }

    enum class Style(internal val skia: PaintMode) {
        FILL(PaintMode.FILL),
        STROKE(PaintMode.STROKE),
        FILL_AND_STROKE(PaintMode.STROKE_AND_FILL)
    }

    enum class Cap(internal val skia: PaintStrokeCap) {
        BUTT(PaintStrokeCap.BUTT),
        ROUND(PaintStrokeCap.ROUND),
        SQUARE(PaintStrokeCap.SQUARE)
    }

    enum class Join(internal val skia: PaintStrokeJoin) {
        MITER(PaintStrokeJoin.MITER),
        ROUND(PaintStrokeJoin.ROUND),
        BEVEL(PaintStrokeJoin.BEVEL)
    }

    /** Выравнивание текста относительно координаты x при drawText. */
    enum class Align {
        LEFT,
        CENTER,
        RIGHT
    }

    /** Метрики шрифта относительно базовой линии (ascent отрицателен, как у Android). */
    class FontMetrics(
        var top: Float = 0f,
        var ascent: Float = 0f,
        var descent: Float = 0f,
        var bottom: Float = 0f,
        var leading: Float = 0f
    )

    companion object {
        const val ANTI_ALIAS_FLAG = 0x01
        const val FILTER_BITMAP_FLAG = 0x02
        const val DITHER_FLAG = 0x04
        const val UNDERLINE_TEXT_FLAG = 0x08
        const val STRIKE_THRU_TEXT_FLAG = 0x10
        const val FAKE_BOLD_TEXT_FLAG = 0x20
        const val LINEAR_TEXT_FLAG = 0x40
        const val SUBPIXEL_TEXT_FLAG = 0x80
        const val EMBEDDED_BITMAP_TEXT_FLAG = 0x400
    }

    /** Цвет краски (ARGB int, непремультиплированный): `color`, `getColor()`, `setColor()`, `setARGB()`. */
    var color: Int = 0xFF000000.toInt()
        set(value) {
            field = value
            skia.color = value
        }

    fun setARGB(a: Int, r: Int, g: Int, b: Int) {
        color = Color.argb(a, r, g, b)
    }

    /** Отдельный альфа-канал краски (rgb сохраняется). */
    var alpha: Int
        get() = color ushr 24
        set(value) {
            color = (color and 0x00FFFFFF) or ((value and 0xFF) shl 24)
        }

    var style: Style = Style.FILL
        set(value) {
            field = value
            skia.mode = value.skia
        }

    var strokeWidth: Float = 1f
        set(value) {
            field = value
            skia.strokeWidth = value
        }

    var strokeCap: Cap = Cap.BUTT
        set(value) {
            field = value
            skia.strokeCap = value.skia
        }

    var strokeJoin: Join = Join.MITER
        set(value) {
            field = value
            skia.strokeJoin = value.skia
        }

    var strokeMiter: Float = 4f
        set(value) {
            field = value
            skia.strokeMiter = value
        }

    @set:JvmName("isAntiAliasProp") var isAntiAlias: Boolean = false
        set(value) {
            field = value
            skia.isAntiAlias = value
        }

    fun setAntiAlias(aa: Boolean) {
        isAntiAlias = aa
    }

    @set:JvmName("isDitherProp") var isDither: Boolean = false
        set(value) {
            field = value
            skia.isDither = value
        }

    fun setDither(dither: Boolean) {
        isDither = dither
    }

    /** Фильтрация (билинейная интерполяция) при масштабировании растровых изображений. */
    @set:JvmName("isFilterBitmapProp") var isFilterBitmap: Boolean = false

    fun setFilterBitmap(filter: Boolean) {
        isFilterBitmap = filter
    }

    /** Фальш-жирность: текст рисуется с дополнительной обводкой. */
    @set:JvmName("isFakeBoldTextProp") var isFakeBoldText: Boolean = false

    fun setFakeBoldText(fakeBoldText: Boolean) {
        isFakeBoldText = fakeBoldText
    }

    @set:JvmName("isUnderlineTextProp") var isUnderlineText: Boolean = false

    fun setUnderlineText(underlineText: Boolean) {
        isUnderlineText = underlineText
    }

    @set:JvmName("isStrikeThruTextProp") var isStrikeThruText: Boolean = false

    fun setStrikeThruText(strikeThruText: Boolean) {
        isStrikeThruText = strikeThruText
    }

    /** Размер текста в пикселях. */
    var textSize: Float = 12f

    /** Шрифт текста; null при чтении/установке возвращает к [Typeface.DEFAULT] (как Android setTypeface). */
    var typeface: Typeface? = Typeface.DEFAULT

    var textAlign: Align = Align.LEFT

    /** Горизонтальный масштаб текста. */
    var textScaleX: Float = 1f

    /** Горизонтальный наклон текста. */
    var textSkewX: Float = 0f

    /** Межбуквенное расстояние в «em» (как на Android). */
    var letterSpacing: Float = 0f

    /** Градиентная заливка; null — сплошной [color]. */
    var shader: Shader? = null
        set(value) {
            field = value
            skia.shader = value?.skia
        }

    /** Режим наложения (Xfermode); поддержан [PorterDuffXfermode], null — SRC_OVER. */
    var xfermode: Xfermode? = null
        set(value) {
            field = value
            val blend = (value as? PorterDuffXfermode)?.blendMode ?: BlendMode.SRC_OVER
            skia.blendMode = blend
        }

    /** Эффект контура ([DashPathEffect] и др.). */
    var pathEffect: PathEffect? = null
        set(value) {
            field = value
            skia.pathEffect = value?.skia
        }

    var shadowRadius: Float = 0f
        private set
    var shadowDx: Float = 0f
        private set
    var shadowDy: Float = 0f
        private set
    var shadowColor: Int = 0
        private set

    val hasShadow: Boolean
        get() = shadowRadius > 0f || shadowDx != 0f || shadowDy != 0f

    /** Тень под текстом/фигурами: радиус размытия [radius], смещение (dx, dy) и цвет. */
    fun setShadowLayer(radius: Float, dx: Float, dy: Float, color: Int) {
        shadowRadius = radius
        shadowDx = dx
        shadowDy = dy
        shadowColor = color
    }

    fun clearShadowLayer() {
        setShadowLayer(0f, 0f, 0f, 0)
    }

    /** Метрики шрифта в размере [textSize]: `fontMetrics` / `getFontMetrics()`. */
    val fontMetrics: FontMetrics
        get() = getFontMetrics(FontMetrics())

    /** Расстояние от базовой линии до верхней границы строки (отрицательное). */
    fun ascent(): Float = fontMetrics.ascent

    /** Расстояние от базовой линии до нижней границы строки. */
    fun descent(): Float = fontMetrics.descent

    fun getFontMetrics(dst: FontMetrics): FontMetrics {
        makeFont().use { font ->
            val m = font.metrics
            dst.top = m.top
            dst.ascent = m.ascent
            dst.descent = m.descent
            dst.bottom = m.bottom
            dst.leading = m.leading
        }
        return dst
    }

    /** Ширина строки (продвижение с учётом letterSpacing/textScaleX, как на Android). */
    fun measureText(text: String): Float = measureText(text, 0, text.length)

    fun measureText(text: String, start: Int, end: Int): Float {
        if (end <= start) return 0f
        val part = text.substring(start, end)
        var width = makeFont().use { font -> font.measureTextWidth(part) }
        if (letterSpacing != 0f && part.length > 1) width += letterSpacing * textSize * (part.length - 1)
        if (textScaleX != 1f) width *= textScaleX
        return width
    }

    fun measureText(text: CharSequence, start: Int, end: Int): Float = measureText(text.toString(), start, end)

    /** Записывает в [bounds] габариты строки (в пикселях, как Android getTextBounds). */
    fun getTextBounds(text: String, start: Int, end: Int, bounds: Rect) {
        val part = text.substring(start, end)
        makeFont().use { font ->
            val r = font.measureText(part, skia)
            bounds.set(
                r.left.toInt(),
                r.top.toInt(),
                r.right.toInt(),
                r.bottom.toInt()
            )
        }
    }

    fun getTextBounds(text: CharSequence, start: Int, end: Int, bounds: Rect) {
        getTextBounds(text.toString(), start, end, bounds)
    }

    fun reset() {
        isAntiAlias = false
        isDither = false
        isFilterBitmap = false
        isFakeBoldText = false
        isUnderlineText = false
        isStrikeThruText = false
        color = 0xFF000000.toInt()
        style = Style.FILL
        strokeWidth = 1f
        strokeCap = Cap.BUTT
        strokeJoin = Join.MITER
        strokeMiter = 4f
        textSize = 12f
        typeface = Typeface.DEFAULT
        textAlign = Align.LEFT
        textScaleX = 1f
        textSkewX = 0f
        letterSpacing = 0f
        shader = null
        xfermode = null
        pathEffect = null
        clearShadowLayer()
    }

    /** Шрифт для отрисовки/измерения текста этой краской. */
    internal fun makeFont(): Font {
        val face = typeface ?: Typeface.DEFAULT
        val font = Font(face.skia, textSize)
        if (textScaleX != 1f) font.scaleX = textScaleX
        if (textSkewX != 0f) font.skewX = textSkewX
        return font
    }

    /** Нужна ли имитация жирности (шрифт не имеет готового жирного начертания). */
    internal fun needsFakeBold(): Boolean {
        val face = typeface ?: Typeface.DEFAULT
        return isFakeBoldText || (face.isBold && !face.skia.isBold)
    }
}
