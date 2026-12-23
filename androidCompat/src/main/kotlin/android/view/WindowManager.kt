package android.view

/**
 * Desktop-реализация android.view.WindowManager: на Desktop окно одно и им управляет Compose,
 * поэтому менеджер предоставляет только LayoutParams с флагами окна (тот же набор битов, что у Android).
 */
interface WindowManager {
    /** Модель флагов/размеров окна. */
    class LayoutParams(var width: Int = MATCH_PARENT, var height: Int = MATCH_PARENT) {
        var flags: Int = 0
        var gravity: Int = Gravity.START or Gravity.TOP

        companion object {
            const val MATCH_PARENT = -1
            const val WRAP_CONTENT = -2

            const val FLAG_ALLOW_LOCK_WHILE_SCREEN_ON = 0x00000001
            const val FLAG_DIM_BEHIND = 0x00000002
            const val FLAG_NOT_FOCUSABLE = 0x00000008
            const val FLAG_NOT_TOUCHABLE = 0x00000010
            const val FLAG_NOT_TOUCH_MODAL = 0x00000020
            const val FLAG_KEEP_SCREEN_ON = 0x00000080
            const val FLAG_LAYOUT_IN_SCREEN = 0x00000100
            const val FLAG_LAYOUT_NO_LIMITS = 0x00000200
            const val FLAG_FULLSCREEN = 0x00000400
            const val FLAG_FORCE_NOT_FULLSCREEN = 0x00000800
            const val FLAG_SHOW_WHEN_LOCKED = 0x00080000
            const val FLAG_TURN_SCREEN_ON = 0x00200000
            const val FLAG_DISMISS_KEYGUARD = 0x00400000
            const val FLAG_HARDWARE_ACCELERATED = 0x01000000

            /** Флаги «поверх экрана блокировки / разбудить экран»: пробуждают экран и показывают окно поверх блокировки. */
            const val SHOW_OVER_LOCK_MASK =
                FLAG_SHOW_WHEN_LOCKED or FLAG_TURN_SCREEN_ON or FLAG_DISMISS_KEYGUARD or FLAG_ALLOW_LOCK_WHILE_SCREEN_ON
        }
    }
}
