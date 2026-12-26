package android.view

/** android.view.WindowInsetsController: на Desktop системных полос нет, интерфейс хранит только appearance. */
interface WindowInsetsController {
    var isAppearanceLightStatusBars: Boolean
    var isAppearanceLightNavigationBars: Boolean
    fun show(typeMask: Int)
    fun hide(typeMask: Int)
    fun setSystemBarsAppearance(appearance: Int, mask: Int)
    fun getSystemBarsAppearance(): Int
}
