package android.graphics

/**
 * Desktop-реализация android.graphics.Rect: прямоугольник в целочисленных координатах.
 */
class Rect() {
    var left: Int = 0
    var top: Int = 0
    var right: Int = 0
    var bottom: Int = 0

    constructor(left: Int, top: Int, right: Int, bottom: Int) : this() {
        set(left, top, right, bottom)
    }

    constructor(other: Rect) : this(other.left, other.top, other.right, other.bottom)

    constructor(other: RectF) : this(
        other.left.roundToIntClamped(),
        other.top.roundToIntClamped(),
        other.right.roundToIntClamped(),
        other.bottom.roundToIntClamped()
    )

    fun set(left: Int, top: Int, right: Int, bottom: Int) {
        this.left = left
        this.top = top
        this.right = right
        this.bottom = bottom
    }

    fun set(src: Rect) = set(src.left, src.top, src.right, src.bottom)
    fun set(src: RectF) = set(src.left.roundToIntClamped(), src.top.roundToIntClamped(), src.right.roundToIntClamped(), src.bottom.roundToIntClamped())

    fun setEmpty() = set(0, 0, 0, 0)

    fun width(): Int = right - left
    fun height(): Int = bottom - top

    fun centerX(): Int = (left + right) / 2
    fun centerY(): Int = (top + bottom) / 2
    fun exactCenterX(): Float = (left + right) / 2f
    fun exactCenterY(): Float = (top + bottom) / 2f

    fun isEmpty(): Boolean = left >= right || top >= bottom

    fun contains(x: Int, y: Int): Boolean = x >= left && x < right && y >= top && y < bottom
    fun contains(l: Int, t: Int, r: Int, b: Int): Boolean =
        isEmpty() || (l < r && t < b && l >= left && t >= top && r <= right && b <= bottom)

    fun contains(other: Rect): Boolean = contains(other.left, other.top, other.right, other.bottom)

    fun setIntersect(a: Rect, b: Rect): Boolean {
        if (a.isEmpty() || b.isEmpty()) {
            setEmpty()
            return false
        }
        val l = maxOf(a.left, b.left)
        val t = maxOf(a.top, b.top)
        val r = minOf(a.right, b.right)
        val bo = minOf(a.bottom, b.bottom)
        if (l >= r || t >= bo) {
            setEmpty()
            return false
        }
        set(l, t, r, bo)
        return true
    }

    fun intersect(l: Int, t: Int, r: Int, b: Int): Boolean {
        if (left < l) left = l
        if (top < t) top = t
        if (right > r) right = r
        if (bottom > b) bottom = b
        return !isEmpty()
    }

    fun intersect(other: Rect): Boolean = intersect(other.left, other.top, other.right, other.bottom)

    fun union(l: Int, t: Int, r: Int, b: Int) {
        if (l < r && t < b) {
            if (isEmpty()) {
                set(l, t, r, b)
            } else {
                if (left > l) left = l
                if (top > t) top = t
                if (right < r) right = r
                if (bottom < b) bottom = b
            }
        }
    }

    fun union(other: Rect) = union(other.left, other.top, other.right, other.bottom)
    fun union(x: Int, y: Int) = union(x, y, x + 1, y + 1)

    fun offset(dx: Int, dy: Int) {
        left += dx
        top += dy
        right += dx
        bottom += dy
    }

    fun offsetTo(newLeft: Int, newTop: Int) {
        val dx = newLeft - left
        val dy = newTop - top
        offset(dx, dy)
    }

    fun inset(dx: Int, dy: Int) {
        left += dx
        top += dy
        right -= dx
        bottom -= dy
    }

    fun sort() {
        if (left > right) {
            val t = left; left = right; right = t
        }
        if (top > bottom) {
            val t = top; top = bottom; bottom = t
        }
    }

    fun toShortString(): String = "$left $top $right $bottom"

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Rect) return false
        return left == other.left && top == other.top && right == other.right && bottom == other.bottom
    }

    override fun hashCode(): Int {
        var result = left
        result = 31 * result + top
        result = 31 * result + right
        result = 31 * result + bottom
        return result
    }

    override fun toString(): String = "Rect($left, $top - $right, $bottom)"
}

/**
 * Desktop-реализация android.graphics.RectF: прямоугольник в вещественных координатах.
 */
class RectF() {
    var left: Float = 0f
    var top: Float = 0f
    var right: Float = 0f
    var bottom: Float = 0f

    constructor(left: Float, top: Float, right: Float, bottom: Float) : this() {
        set(left, top, right, bottom)
    }

    constructor(other: RectF) : this(other.left, other.top, other.right, other.bottom)
    constructor(other: Rect) : this(other.left.toFloat(), other.top.toFloat(), other.right.toFloat(), other.bottom.toFloat())

    fun set(left: Float, top: Float, right: Float, bottom: Float) {
        this.left = left
        this.top = top
        this.right = right
        this.bottom = bottom
    }

    fun set(src: RectF) = set(src.left, src.top, src.right, src.bottom)
    fun set(src: Rect) = set(src.left.toFloat(), src.top.toFloat(), src.right.toFloat(), src.bottom.toFloat())

    fun setEmpty() = set(0f, 0f, 0f, 0f)

    fun width(): Float = right - left
    fun height(): Float = bottom - top

    fun centerX(): Float = (left + right) / 2f
    fun centerY(): Float = (top + bottom) / 2f

    fun isEmpty(): Boolean = left >= right || top >= bottom

    fun contains(x: Float, y: Float): Boolean =
        x >= left && x < right && y >= top && y < bottom

    fun contains(l: Float, t: Float, r: Float, b: Float): Boolean =
        isEmpty() || (l < r && t < b && l >= left && t >= top && r <= right && b <= bottom)

    fun contains(other: RectF): Boolean = contains(other.left, other.top, other.right, other.bottom)

    fun setIntersect(a: RectF, b: RectF): Boolean {
        if (a.isEmpty() || b.isEmpty()) {
            setEmpty()
            return false
        }
        val l = maxOf(a.left, b.left)
        val t = maxOf(a.top, b.top)
        val r = minOf(a.right, b.right)
        val bo = minOf(a.bottom, b.bottom)
        if (l >= r || t >= bo) {
            setEmpty()
            return false
        }
        set(l, t, r, bo)
        return true
    }

    fun intersect(l: Float, t: Float, r: Float, b: Float): Boolean {
        if (left < l) left = l
        if (top < t) top = t
        if (right > r) right = r
        if (bottom > b) bottom = b
        return !isEmpty()
    }

    fun intersect(other: RectF): Boolean = intersect(other.left, other.top, other.right, other.bottom)

    fun union(l: Float, t: Float, r: Float, b: Float) {
        if (l < r && t < b) {
            if (isEmpty()) {
                set(l, t, r, b)
            } else {
                if (left > l) left = l
                if (top > t) top = t
                if (right < r) right = r
                if (bottom < b) bottom = b
            }
        }
    }

    fun union(other: RectF) = union(other.left, other.top, other.right, other.bottom)
    fun union(x: Float, y: Float) = union(x, y, x, y)

    fun offset(dx: Float, dy: Float) {
        left += dx
        top += dy
        right += dx
        bottom += dy
    }

    fun offsetTo(newLeft: Float, newTop: Float) {
        val dx = newLeft - left
        val dy = newTop - top
        offset(dx, dy)
    }

    fun inset(dx: Float, dy: Float) {
        left += dx
        top += dy
        right -= dx
        bottom -= dy
    }

    fun sort() {
        if (left > right) {
            val t = left; left = right; right = t
        }
        if (top > bottom) {
            val t = top; top = bottom; bottom = t
        }
    }

    fun round(dst: Rect) = dst.set(left.roundToIntClamped(), top.roundToIntClamped(), right.roundToIntClamped(), bottom.roundToIntClamped())
    fun round(): Rect = Rect(left.roundToIntClamped(), top.roundToIntClamped(), right.roundToIntClamped(), bottom.roundToIntClamped())
    fun roundOut(dst: Rect) = dst.set(left.toIntFloor(), top.toIntFloor(), right.toIntCeil(), bottom.toIntCeil())
    fun roundOut(): Rect = Rect(left.toIntFloor(), top.toIntFloor(), right.toIntCeil(), bottom.toIntCeil())

    fun toShortString(): String = "${left}f ${top}f ${right}f ${bottom}f"

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RectF) return false
        return left == other.left && top == other.top && right == other.right && bottom == other.bottom
    }

    override fun hashCode(): Int {
        var result = left.hashCode()
        result = 31 * result + top.hashCode()
        result = 31 * result + right.hashCode()
        result = 31 * result + bottom.hashCode()
        return result
    }

    override fun toString(): String = "RectF($left, $top - $right, $bottom)"
}

internal fun Float.roundToIntClamped(): Int = Math.round(this)
internal fun Float.toIntFloor(): Int = kotlin.math.floor(this).toInt()
internal fun Float.toIntCeil(): Int = kotlin.math.ceil(this).toInt()
