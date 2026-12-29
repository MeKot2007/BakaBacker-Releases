package android.graphics

/**
 * Desktop-реализация android.graphics.Color: цвет — int ARGB (непремультиплированный).
 */
object Color {
    const val BLACK = 0xFF000000.toInt()
    const val DKGRAY = 0xFF444444.toInt()
    const val GRAY = 0xFF888888.toInt()
    const val LTGRAY = 0xFFCCCCCC.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()
    const val RED = 0xFFFF0000.toInt()
    const val GREEN = 0xFF00FF00.toInt()
    const val BLUE = 0xFF0000FF.toInt()
    const val YELLOW = 0xFFFFFF00.toInt()
    const val CYAN = 0xFF00FFFF.toInt()
    const val MAGENTA = 0xFFFF00FF.toInt()
    const val TRANSPARENT = 0x00000000

    /** Собирает цвет из компонентов alpha/red/green/blue (0..255). */
    fun argb(alpha: Int, red: Int, green: Int, blue: Int): Int =
        (alpha shl 24) or (red shl 16) or (green shl 8) or blue

    /** Собирает непрозрачный цвет из компонентов red/green/blue (0..255). */
    fun rgb(red: Int, green: Int, blue: Int): Int = argb(255, red, green, blue)

    /** Разбирает «#RGB», «#RRGGBB» или «#AARRGGBB» (именованные цвета, как на Android, не поддерживаются). */
    fun parseColor(colorString: String): Int {
        if (colorString.isEmpty()) throw IllegalArgumentException("Unknown color")
        if (colorString[0] == '#') {
            val hex = colorString.substring(1)
            return when (hex.length) {
                3 -> {
                    val r = hexComponent(hex, 0)
                    val g = hexComponent(hex, 1)
                    val b = hexComponent(hex, 2)
                    argb(255, r * 17, g * 17, b * 17)
                }
                6 -> {
                    val value = hex.toLongOrNull(16)
                        ?: throw IllegalArgumentException("Unknown color: $colorString")
                    (value or 0xFF000000L).toInt()
                }
                8 -> hex.toLongOrNull(16)?.toInt()
                    ?: throw IllegalArgumentException("Unknown color: $colorString")
                else -> throw IllegalArgumentException("Unknown color: $colorString")
            }
        }
        throw IllegalArgumentException("Unknown color: $colorString")
    }

    private fun hexComponent(hex: String, index: Int): Int {
        val digit = Character.digit(hex[index], 16)
        if (digit < 0) throw IllegalArgumentException("Unknown color: #$hex")
        return digit
    }

    fun alpha(color: Int): Int = color ushr 24
    fun red(color: Int): Int = (color shr 16) and 0xFF
    fun green(color: Int): Int = (color shr 8) and 0xFF
    fun blue(color: Int): Int = color and 0xFF

    /** Цвет [color] с заменённым альфа-каналом (аналог Compose Color.withAlpha). */
    fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or ((alpha and 0xFF) shl 24)
}
