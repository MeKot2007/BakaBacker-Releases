package android.graphics

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Desktop-реализация android.graphics.Matrix: аффинное (с перспективой) преобразование 3×3.
 *
 * Внутреннее представление — row-major float[9] в том же порядке, что и у Android:
 * [MSCALE_X, MSKEW_X, MTRANS_X, MSKEW_Y, MSCALE_Y, MTRANS_Y, MPERSP_0, MPERSP_1, MPERSP_2].
 */
class Matrix() {

    private var values = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)

    constructor(other: Matrix) : this() {
        set(other)
    }

    fun set(other: Matrix) {
        values = other.values.copyOf()
    }

    fun reset() {
        values = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
    }

    fun setValues(values: FloatArray) {
        require(values.size >= 9) { "values must hold 9 floats" }
        this.values = values.copyOf(9)
    }

    fun getValues(values: FloatArray) {
        require(values.size >= 9) { "values must hold 9 floats" }
        for (i in 0 until 9) values[i] = this.values[i]
    }

    fun setTranslate(dx: Float, dy: Float) {
        values = floatArrayOf(1f, 0f, dx, 0f, 1f, dy, 0f, 0f, 1f)
    }

    fun setScale(sx: Float, sy: Float) {
        values = floatArrayOf(sx, 0f, 0f, 0f, sy, 0f, 0f, 0f, 1f)
    }

    fun setScale(sx: Float, sy: Float, px: Float, py: Float) {
        setTranslate(px, py)
        postScale(sx, sy)
        preTranslate(-px, -py)
    }

    fun setRotate(degrees: Float) {
        setSinCos(degreesToSin(degrees), degreesToCos(degrees))
    }

    fun setRotate(degrees: Float, px: Float, py: Float) {
        setTranslate(px, py)
        postRotate(degrees)
        preTranslate(-px, -py)
    }

    fun setSinCos(sinValue: Float, cosValue: Float) {
        values = floatArrayOf(cosValue, -sinValue, 0f, sinValue, cosValue, 0f, 0f, 0f, 1f)
    }

    fun setSinCos(sinValue: Float, cosValue: Float, px: Float, py: Float) {
        setTranslate(px, py)
        postSinCos(sinValue, cosValue)
        preTranslate(-px, -py)
    }

    fun setSkew(kx: Float, ky: Float) {
        values = floatArrayOf(1f, kx, 0f, ky, 1f, 0f, 0f, 0f, 1f)
    }

    fun setSkew(kx: Float, ky: Float, px: Float, py: Float) {
        setTranslate(px, py)
        postSkew(kx, ky)
        preTranslate(-px, -py)
    }

    fun postTranslate(dx: Float, dy: Float): Boolean = post(Matrix().apply { setTranslate(dx, dy) })
    fun preTranslate(dx: Float, dy: Float): Boolean = pre(Matrix().apply { setTranslate(dx, dy) })

    fun postScale(sx: Float, sy: Float): Boolean = post(Matrix().apply { setScale(sx, sy) })
    fun postScale(sx: Float, sy: Float, px: Float, py: Float): Boolean = post(Matrix().apply { setScale(sx, sy, px, py) })
    fun preScale(sx: Float, sy: Float): Boolean = pre(Matrix().apply { setScale(sx, sy) })
    fun preScale(sx: Float, sy: Float, px: Float, py: Float): Boolean = pre(Matrix().apply { setScale(sx, sy, px, py) })

    fun postRotate(degrees: Float): Boolean = post(Matrix().apply { setRotate(degrees) })
    fun postRotate(degrees: Float, px: Float, py: Float): Boolean = post(Matrix().apply { setRotate(degrees, px, py) })
    fun preRotate(degrees: Float): Boolean = pre(Matrix().apply { setRotate(degrees) })
    fun preRotate(degrees: Float, px: Float, py: Float): Boolean = pre(Matrix().apply { setRotate(degrees, px, py) })

    fun postSinCos(sinValue: Float, cosValue: Float): Boolean = post(Matrix().apply { setSinCos(sinValue, cosValue) })
    fun preSinCos(sinValue: Float, cosValue: Float): Boolean = pre(Matrix().apply { setSinCos(sinValue, cosValue) })

    fun postSkew(kx: Float, ky: Float): Boolean = post(Matrix().apply { setSkew(kx, ky) })
    fun postSkew(kx: Float, ky: Float, px: Float, py: Float): Boolean = post(Matrix().apply { setSkew(kx, ky, px, py) })
    fun preSkew(kx: Float, ky: Float): Boolean = pre(Matrix().apply { setSkew(kx, ky) })
    fun preSkew(kx: Float, ky: Float, px: Float, py: Float): Boolean = pre(Matrix().apply { setSkew(kx, ky, px, py) })

    /** this = this * other (как postConcat у Android). */
    fun postConcat(other: Matrix): Boolean = post(other)
    /** this = other * this (как preConcat у Android). */
    fun preConcat(other: Matrix): Boolean = pre(other)

    /** Для Kotlin доступно как свойство `isIdentity`, для Java — метод `isIdentity()`. */
    val isIdentity: Boolean
        get() = values[MSCALE_X] == 1f && values[MSKEW_X] == 0f && values[MTRANS_X] == 0f &&
            values[MSKEW_Y] == 0f && values[MSCALE_Y] == 1f && values[MTRANS_Y] == 0f &&
            values[MPERSP_0] == 0f && values[MPERSP_1] == 0f && values[MPERSP_2] == 1f

    /** Пытается обратить текущее преобразование; false, если вырождено. */
    fun invert(inverse: Matrix?): Boolean {
        val m = values
        val a0 = m[0] * m[4] * m[8] + m[1] * m[5] * m[6] + m[2] * m[3] * m[7]
        val a1 = m[2] * m[4] * m[6] + m[1] * m[3] * m[8] + m[0] * m[5] * m[7]
        val det = a0 - a1
        if (det == 0f) return false
        val inv = FloatArray(9)
        inv[0] = (m[4] * m[8] - m[5] * m[7]) / det
        inv[1] = (m[2] * m[7] - m[1] * m[8]) / det
        inv[2] = (m[1] * m[5] - m[2] * m[4]) / det
        inv[3] = (m[5] * m[6] - m[3] * m[8]) / det
        inv[4] = (m[0] * m[8] - m[2] * m[6]) / det
        inv[5] = (m[2] * m[3] - m[0] * m[5]) / det
        inv[6] = (m[3] * m[7] - m[4] * m[6]) / det
        inv[7] = (m[1] * m[6] - m[0] * m[7]) / det
        inv[8] = (m[0] * m[4] - m[1] * m[3]) / det
        if (inverse != null) inverse.setValues(inv) else setValues(inv)
        return true
    }

    fun mapPoints(points: FloatArray) = mapPoints(points, 0, points.size / 2)
    fun mapPoints(dst: FloatArray, src: FloatArray) = mapPoints(dst, 0, src, 0, src.size / 2)
    fun mapPoints(dst: FloatArray, dstIndex: Int, src: FloatArray, srcIndex: Int, pointCount: Int) {
        for (i in 0 until pointCount) {
            val x = src[srcIndex + i * 2]
            val y = src[srcIndex + i * 2 + 1]
            dst[dstIndex + i * 2] = values[MSCALE_X] * x + values[MSKEW_X] * y + values[MTRANS_X]
            dst[dstIndex + i * 2 + 1] = values[MSKEW_Y] * x + values[MSCALE_Y] * y + values[MTRANS_Y]
        }
    }

    private fun mapPoints(points: FloatArray, start: Int, count: Int) {
        for (i in start until start + count) {
            val x = points[i * 2]
            val y = points[i * 2 + 1]
            points[i * 2] = values[MSCALE_X] * x + values[MSKEW_X] * y + values[MTRANS_X]
            points[i * 2 + 1] = values[MSKEW_Y] * x + values[MSCALE_Y] * y + values[MTRANS_Y]
        }
    }

    /** Преобразует направляющие векторы (без переноса). */
    fun mapVectors(vectors: FloatArray) {
        for (i in 0 until vectors.size / 2) {
            val x = vectors[i * 2]
            val y = vectors[i * 2 + 1]
            vectors[i * 2] = values[MSCALE_X] * x + values[MSKEW_X] * y
            vectors[i * 2 + 1] = values[MSKEW_Y] * x + values[MSCALE_Y] * y
        }
    }

    fun mapVectors(dst: FloatArray, src: FloatArray) {
        for (i in 0 until minOf(dst.size, src.size) / 2) {
            val x = src[i * 2]
            val y = src[i * 2 + 1]
            dst[i * 2] = values[MSCALE_X] * x + values[MSKEW_X] * y
            dst[i * 2 + 1] = values[MSKEW_Y] * x + values[MSCALE_Y] * y
        }
    }

    /** Возвращает true, если преобразование не сохраняет оси (прямоугольник расширяется). */
    fun mapRect(rect: RectF): Boolean = mapRect(rect, rect)

    fun mapRect(dst: RectF, src: RectF): Boolean {
        val points = floatArrayOf(src.left, src.top, src.right, src.top, src.right, src.bottom, src.left, src.bottom)
        mapPoints(points)
        dst.set(
            minOf(points[0], points[2], points[4], points[6]),
            minOf(points[1], points[3], points[5], points[7]),
            maxOf(points[0], points[2], points[4], points[6]),
            maxOf(points[1], points[3], points[5], points[7])
        )
        return values[MSKEW_X] != 0f || values[MSKEW_Y] != 0f
    }

    fun mapRadius(radius: Float): Float {
        val sx = values[MSCALE_X] * values[MSCALE_X] + values[MSKEW_Y] * values[MSKEW_Y]
        val sy = values[MSKEW_X] * values[MSKEW_X] + values[MSCALE_Y] * values[MSCALE_Y]
        val kxy = values[MSCALE_X] * values[MSKEW_X] + values[MSKEW_Y] * values[MSCALE_Y]
        val scale = sqrt(maxOf(sx, sy, kxy.coerceAtLeast(0f)))
        return radius * scale
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Matrix) return false
        return values.contentEquals(other.values)
    }

    override fun hashCode(): Int = values.contentHashCode()

    override fun toString(): String = "Matrix{${values.joinToString(prefix = "[", postfix = "]") { v -> "%.2f".format(v) }}}"

    private fun post(other: Matrix): Boolean {
        values = multiply(values, other.values)
        return true
    }

    private fun pre(other: Matrix): Boolean {
        values = multiply(other.values, values)
        return true
    }

    private fun degreesToSin(degrees: Float): Float = sin(Math.toRadians(degrees.toDouble())).toFloat()
    private fun degreesToCos(degrees: Float): Float = cos(Math.toRadians(degrees.toDouble())).toFloat()

    companion object {
        const val MSCALE_X = 0
        const val MSKEW_X = 1
        const val MTRANS_X = 2
        const val MSKEW_Y = 3
        const val MSCALE_Y = 4
        const val MTRANS_Y = 5
        const val MPERSP_0 = 6
        const val MPERSP_1 = 7
        const val MPERSP_2 = 8

        /** Произведение матриц a * b (row-major 3×3). */
        internal fun multiply(a: FloatArray, b: FloatArray): FloatArray {
            val out = FloatArray(9)
            for (row in 0 until 3) {
                for (col in 0 until 3) {
                    var sum = 0f
                    for (k in 0 until 3) sum += a[row * 3 + k] * b[k * 3 + col]
                    out[row * 3 + col] = sum
                }
            }
            return out
        }
    }
}
