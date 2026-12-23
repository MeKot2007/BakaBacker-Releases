package android.util

/** Desktop-реализация android.util.Size (ширина и высота в пикселях). */
class Size(val width: Int, val height: Int) {

    override fun equals(other: Any?): Boolean =
        other is Size && other.width == width && other.height == height

    override fun hashCode(): Int = width xor (height shl 16) xor (height ushr 16)

    override fun toString(): String = "${width}x$height"
}
