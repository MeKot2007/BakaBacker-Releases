package androidx.core.view

import android.view.View
import android.view.Window
import android.view.WindowInsetsController

/**
 * androidx.core.view.WindowCompat и WindowInsetsControllerCompat: на Android управляют системными
 * полосами и вставками. На ПК их нет — контроллер ничего не делает, свойства appearance принимаются.
 */
class WindowCompat private constructor() {
    companion object {
        fun getInsetsController(window: Window, view: View): WindowInsetsControllerCompat = WindowInsetsControllerCompat()
    }
}

class WindowInsetsControllerCompat internal constructor() : WindowInsetsController {
    override var isAppearanceLightStatusBars: Boolean = false

    override var isAppearanceLightNavigationBars: Boolean = false

    override fun show(typeMask: Int) {}

    override fun hide(typeMask: Int) {}

    override fun setSystemBarsAppearance(appearance: Int, mask: Int) {}

    override fun getSystemBarsAppearance(): Int = 0

    companion object {
        const val BEHAVIOR_SHOW_BARS_BY_TOUCH = 1
        const val BEHAVIOR_SHOW_BARS_BY_SWIPE = 2
        const val BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE = 3
        const val APPEARANCE_OPAQUE = 0
        const val APPEARANCE_LIGHT_STATUS_BARS = 8
        const val APPEARANCE_LIGHT_NAVIGATION_BARS = 16
    }
}
