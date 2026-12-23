package android.graphics

import org.jetbrains.skia.PathDirection
import org.jetbrains.skia.PathFillMode
import org.jetbrains.skia.RRect

/**
 * Desktop-реализация android.graphics.Path поверх org.jetbrains.skia.Path.
 */
class Path() {

    internal val skia = org.jetbrains.skia.Path()

    constructor(src: Path) : this() {
        set(src)
    }

    /** Направление обхода при добавлении фигур. */
    enum class Direction {
        CW,
        CCW;

        internal val skia: PathDirection
            get() = if (this == CW) PathDirection.CLOCKWISE else PathDirection.COUNTER_CLOCKWISE
    }

    /** Правило заполнения контура. */
    enum class FillType {
        WINDING,
        EVEN_ODD,
        INVERSE_WINDING,
        INVERSE_EVEN_ODD;

        internal val skia: PathFillMode
            get() = when (this) {
                WINDING -> PathFillMode.WINDING
                EVEN_ODD -> PathFillMode.EVEN_ODD
                INVERSE_WINDING -> PathFillMode.INVERSE_WINDING
                INVERSE_EVEN_ODD -> PathFillMode.INVERSE_EVEN_ODD
            }
    }

    fun set(src: Path) {
        skia.reset()
        skia.addPath(src.skia, false)
    }

    fun reset() {
        skia.reset()
    }

    fun rewind() {
        skia.rewind()
    }

    fun moveTo(x: Float, y: Float) {
        skia.moveTo(x, y)
    }

    fun rMoveTo(dx: Float, dy: Float) {
        skia.rMoveTo(dx, dy)
    }

    fun lineTo(x: Float, y: Float) {
        skia.lineTo(x, y)
    }

    fun rLineTo(dx: Float, dy: Float) {
        skia.rLineTo(dx, dy)
    }

    fun quadTo(x1: Float, y1: Float, x2: Float, y2: Float) {
        skia.quadTo(x1, y1, x2, y2)
    }

    fun rQuadTo(dx1: Float, dy1: Float, dx2: Float, dy2: Float) {
        skia.rQuadTo(dx1, dy1, dx2, dy2)
    }

    fun cubicTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
        skia.cubicTo(x1, y1, x2, y2, x3, y3)
    }

    fun rCubicTo(dx1: Float, dy1: Float, dx2: Float, dy2: Float, dx3: Float, dy3: Float) {
        skia.rCubicTo(dx1, dy1, dx2, dy2, dx3, dy3)
    }

    fun close() {
        skia.closePath()
    }

    /** Дуга по овалу [oval] от [startAngle] градусов; текущая точка либо продолжает контур, либо переносится. */
    fun arcTo(oval: RectF, startAngle: Float, sweepAngle: Float, forceMoveTo: Boolean) {
        skia.arcTo(oval.skiaRect(), startAngle, sweepAngle, forceMoveTo)
    }

    fun addArc(oval: RectF, startAngle: Float, sweepAngle: Float) {
        skia.addArc(oval.skiaRect(), startAngle, sweepAngle)
    }

    fun addRect(rect: RectF, dir: Direction = Direction.CW) {
        skia.addRect(rect.skiaRect(), dir.skia)
    }

    fun addRect(left: Float, top: Float, right: Float, bottom: Float, dir: Direction = Direction.CW) {
        skia.addRect(org.jetbrains.skia.Rect.makeLTRB(left, top, right, bottom), dir.skia)
    }

    fun addOval(rect: RectF, dir: Direction = Direction.CW) {
        skia.addOval(rect.skiaRect(), dir.skia)
    }

    fun addOval(left: Float, top: Float, right: Float, bottom: Float, dir: Direction = Direction.CW) {
        skia.addOval(org.jetbrains.skia.Rect.makeLTRB(left, top, right, bottom), dir.skia)
    }

    fun addCircle(x: Float, y: Float, radius: Float, dir: Direction = Direction.CW) {
        skia.addCircle(x, y, radius, dir.skia)
    }

    /** Прямоугольник с одинаковыми радиусами [rx]/[ry] по всем углам. */
    fun addRoundRect(rect: RectF, rx: Float, ry: Float, dir: Direction = Direction.CW) {
        skia.addRRect(rrect(rect, rx, ry), dir.skia)
    }

    fun addRoundRect(left: Float, top: Float, right: Float, bottom: Float, rx: Float, ry: Float, dir: Direction = Direction.CW) {
        addRoundRect(RectF(left, top, right, bottom), rx, ry, dir)
    }

    /** Радиусы по углам в порядке Android: [TL-x, TL-y, TR-x, TR-y, BR-x, BR-y, BL-x, BL-y]. */
    fun addRoundRect(rect: RectF, radii: FloatArray, dir: Direction = Direction.CW) {
        require(radii.size >= 8) { "radii must hold 8 floats" }
        val rr = RRect.makeComplexLTRB(rect.left, rect.top, rect.right, rect.bottom, radii.copyOf(8))
        skia.addRRect(rr, dir.skia)
    }

    fun addPath(src: Path, dx: Float, dy: Float) {
        skia.addPath(src.skia, dx, dy, false)
    }

    fun addPath(src: Path) {
        skia.addPath(src.skia, false)
    }

    fun addPath(src: Path, matrix: Matrix) {
        skia.addPath(src.skia, matrix.toSkiaMatrix33(), false)
    }

    fun offset(dx: Float, dy: Float, dst: Path?) {
        if (dst == null || dst === this) {
            skia.offset(dx, dy)
        } else {
            dst.skia.reset()
            dst.skia.addPath(skia, dx, dy, false)
        }
    }

    fun offset(dx: Float, dy: Float) {
        skia.offset(dx, dy)
    }

    fun transform(matrix: Matrix, dst: Path?) {
        if (dst == null || dst === this) {
            skia.transform(matrix.toSkiaMatrix33())
        } else {
            dst.skia.reset()
            dst.skia.addPath(skia, matrix.toSkiaMatrix33(), false)
        }
    }

    fun transform(matrix: Matrix) {
        skia.transform(matrix.toSkiaMatrix33())
    }

    fun setLastPoint(x: Float, y: Float) {
        skia.setLastPt(x, y)
    }

    @get:JvmName("isEmptyProp") val isEmpty: Boolean
        get() = skia.isEmpty

    fun isEmpty(): Boolean = skia.isEmpty

    @get:JvmName("fillTypeProp") val fillType: FillType
        get() = FillType.entries.first { it.skia == skia.fillMode }

    fun getFillType(): FillType = fillType

    fun setFillType(fillType: FillType) {
        skia.fillMode = fillType.skia
    }

    /** Габариты контура. */
    fun computeBounds(): RectF {
        val r = skia.bounds
        return RectF(r.left, r.top, r.right, r.bottom)
    }

    /** Записывает габариты контура в [bounds] (как Android computeBounds(bounds, exact)). */
    fun computeBounds(bounds: RectF, @Suppress("UNUSED_PARAMETER") exact: Boolean) {
        val r = computeBounds()
        bounds.set(r)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Path) return false
        return skia == other.skia
    }

    override fun hashCode(): Int = skia.hashCode()

    override fun toString(): String = "Path(bounds=${computeBounds()})"
}

/** Skia-прямоугольник из [RectF]. */
internal fun RectF.skiaRect(): org.jetbrains.skia.Rect =
    org.jetbrains.skia.Rect.makeLTRB(left, top, right, bottom)

/** Skia-прямоугольник из [Rect]. */
internal fun Rect.skiaRect(): org.jetbrains.skia.Rect =
    org.jetbrains.skia.Rect.makeLTRB(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

/** Skia RRect с радиусами (rx, ry) на всех четырёх углах. */
internal fun rrect(rect: RectF, rx: Float, ry: Float): RRect =
    RRect.makeComplexLTRB(
        rect.left, rect.top, rect.right, rect.bottom,
        floatArrayOf(rx, ry, rx, ry, rx, ry, rx, ry)
    )

/** Матрица Android → Skia Matrix33 (тот же порядок девяти значений, что и у Android). */
internal fun Matrix.toSkiaMatrix33(): org.jetbrains.skia.Matrix33 {
    val v = FloatArray(9)
    getValues(v)
    return org.jetbrains.skia.Matrix33(*v)
}
