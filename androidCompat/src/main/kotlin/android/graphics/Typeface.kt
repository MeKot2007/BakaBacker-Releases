package android.graphics

import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontSlant
import org.jetbrains.skia.FontStyle

/**
 * Desktop-реализация android.graphics.Typeface поверх системных шрифтов Skia (FontMgr).
 *
 * Толщина/наклон выбираются по флагам [NORMAL], [BOLD], [ITALIC], [BOLD_ITALIC]; если у семьи
 * нет готового начертания, фальш-жирность имитируется при отрисовке текста ([Paint.isFakeBoldText]).
 */
class Typeface internal constructor(
    internal val skia: org.jetbrains.skia.Typeface,
    private val styleFlags: Int
) {

    @get:JvmName("styleProp")
    val style: Int
        get() = styleFlags

    fun getStyle(): Int = style

    /** Для Kotlin — свойство `isBold`, для Java — метод `isBold()`. */
    val isBold: Boolean
        get() = (styleFlags and BOLD) != 0

    /** Для Kotlin — свойство `isItalic`, для Java — метод `isItalic()`. */
    val isItalic: Boolean
        get() = (styleFlags and ITALIC) != 0

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Typeface) return false
        return styleFlags == other.styleFlags && skia.uniqueId == other.skia.uniqueId
    }

    override fun hashCode(): Int = skia.uniqueId * 31 + styleFlags

    override fun toString(): String = "Typeface(${runCatching { skia.familyName }.getOrNull() ?: "default"}, style=$styleFlags)"

    companion object {
        const val NORMAL = 0
        const val BOLD = 1
        const val ITALIC = 2
        const val BOLD_ITALIC = BOLD or ITALIC

        private val DEFAULT_FAMILIES = listOf(
            "sans-serif", "DejaVu Sans", "Liberation Sans", "Arial", "Helvetica", "Noto Sans", "Ubuntu", "Roboto"
        )
        private val SERIF_FAMILIES = listOf(
            "serif", "DejaVu Serif", "Liberation Serif", "Times New Roman", "Times", "Noto Serif", "Georgia"
        )
        private val MONOSPACE_FAMILIES = listOf(
            "monospace", "DejaVu Sans Mono", "Liberation Mono", "Courier New", "Noto Sans Mono", "Consolas"
        )

        val DEFAULT: Typeface by lazy { create(DEFAULT_FAMILIES, NORMAL) }
        val DEFAULT_BOLD: Typeface by lazy { create(DEFAULT_FAMILIES, BOLD) }
        val SERIF: Typeface by lazy { create(SERIF_FAMILIES, NORMAL) }
        val SANS_SERIF: Typeface by lazy { create(DEFAULT_FAMILIES, NORMAL) }
        val MONOSPACE: Typeface by lazy { create(MONOSPACE_FAMILIES, NORMAL) }

        /** Шрифт семьи [familyName] («sans-serif», «serif», «monospace», имя системного шрифта) со стилем [style]. */
        fun create(familyName: String?, style: Int): Typeface = create(familiesOf(familyName), style)

        /** Шрифт [typeface] с заменённым стилем [style] (то же семейство, новое начертание). */
        fun create(typeface: Typeface?, style: Int): Typeface {
            if (typeface != null && typeface.styleFlags == style) return typeface
            val family = runCatching { typeface?.skia?.familyName }.getOrNull()
            return create(familiesOf(family), style)
        }

        fun defaultFromStyle(style: Int): Typeface = create(DEFAULT, style)

        /** Шрифт из файла (TTF/OTF); при неудаче — системный шрифт по умолчанию. */
        fun createFromFile(path: String): Typeface {
            val made = FontMgr.default.makeFromFile(path, 0)
            return Typeface(made ?: DEFAULT.skia, NORMAL)
        }

        fun createFromFile(file: java.io.File): Typeface = createFromFile(file.absolutePath)

        private fun familiesOf(familyName: String?): List<String> = when (familyName?.lowercase()) {
            null, "sans-serif", "sans-serif-normal", "sans-serif-light", "sans-serif-thin",
            "sans-serif-medium", "sans-serif-black", "sans-serif-condensed" -> DEFAULT_FAMILIES
            "serif" -> SERIF_FAMILIES
            "monospace" -> MONOSPACE_FAMILIES
            else -> listOf(familyName) + DEFAULT_FAMILIES
        }

        private fun create(families: List<String>, style: Int): Typeface {
            val manager = FontMgr.default
            val skiaStyle = skiaStyle(style)
            for (family in families) {
                manager.matchFamilyStyle(family, skiaStyle)?.let { return Typeface(it, style) }
            }
            // Последний рубеж — встроенный в Skia пустой шрифт (системные семьи не найдены)
            val legacy = manager.legacyMakeTypeface(families.firstOrNull() ?: "sans-serif", skiaStyle)
            return if (legacy != null) Typeface(legacy, style) else Typeface(org.jetbrains.skia.Typeface.makeEmpty(), style)
        }

        private fun skiaStyle(style: Int): FontStyle = FontStyle(
            if (style and BOLD != 0) 700 else 400,
            5,
            if (style and ITALIC != 0) FontSlant.ITALIC else FontSlant.UPRIGHT
        )
    }
}
