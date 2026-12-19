package android.view

import android.content.Context

/**
 * Desktop-реализация android.view.ViewGroup: контейнер с базовыми LayoutParams.
 * Настоящей иерархии виджетов на Desktop нет — общий код использует только константы
 * MATCH_PARENT/WRAP_CONTENT и размеры, поэтому структура потомков хранится формально.
 */
open class ViewGroup(context: Context) : View(context) {
    class LayoutParams(val width: Int, val height: Int) {
        companion object {
            const val MATCH_PARENT = -1
            const val WRAP_CONTENT = -2
        }
    }

    fun addView(child: View?) {
        if (child != null && children.none { it === child }) children.add(child)
    }

    fun removeView(child: View?) {
        children.removeAll { it === child }
    }

    fun removeAllViews() {
        children.clear()
    }

    fun getChildCount(): Int = children.size

    fun getChildAt(index: Int): View? = children.getOrNull(index)

    private val children = ArrayList<View>()
}
