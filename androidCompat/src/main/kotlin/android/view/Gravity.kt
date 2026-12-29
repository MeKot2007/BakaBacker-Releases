package android.view

/** Desktop-реализация android.view.Gravity — константы выравнивания с теми же числовыми значениями. */
object Gravity {
    const val NO_GRAVITY = 0
    const val START = 8388611
    const val END = 8388613

    const val LEFT = 3
    const val RIGHT = 5
    const val TOP = 48
    const val BOTTOM = 80

    const val CENTER_VERTICAL = 16
    const val CENTER_HORIZONTAL = 1
    const val CENTER = CENTER_VERTICAL or CENTER_HORIZONTAL

    const val FILL_VERTICAL = 112
    const val FILL_HORIZONTAL = 7
    const val FILL = FILL_VERTICAL or FILL_HORIZONTAL

    const val CLIP_VERTICAL = 128
    const val CLIP_HORIZONTAL = 8

    const val AXIS_X_SHIFT = 0
    const val AXIS_Y_SHIFT = 4
}
