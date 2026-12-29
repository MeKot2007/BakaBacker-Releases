package coil.size

/**
 * Целевой размер декодированного изображения (аналог coil.size.Size из Coil 2).
 *
 * Измерение со значением <= 0 означает «не задано»: соответствующая сторона вычисляется
 * из пропорций источника. [ORIGINAL] — декодировать в исходном размере без даунсэмплинга.
 */
class Size(val width: Int, val height: Int) {

    override fun equals(other: Any?): Boolean =
        other is Size && other.width == width && other.height == height

    override fun hashCode(): Int = 31 * width + height

    override fun toString(): String = "Size(width=$width, height=$height)"

    companion object {
        /** Декодировать в исходном размере. */
        val ORIGINAL: Size = Size(-1, -1)
    }
}

/**
 * Правило вписывания исходного изображения в целевой размер (аналог coil.size.Scale):
 * [FIT] — сохранить пропорции внутри границ, [FILL] — заполнить границы целиком.
 */
enum class Scale { FIT, FILL }
