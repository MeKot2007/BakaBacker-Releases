package com.myplayer.app.system

import android.content.Context
import android.content.SharedPreferences

/** Настройки, которые существуют только на Desktop: автозапуск, сворачивание в трей. */
internal object DesktopSettings {
    private const val PREFS = "baka_backer_desktop_prefs"
    private const val KEY_CLOSE_TO_TRAY = "close_to_tray"

    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Крестик главного окна сворачивает приложение в трей, а не завершает его (по умолчанию — да). */
    fun closeToTray(context: Context): Boolean =
        prefs(context).getBoolean(KEY_CLOSE_TO_TRAY, true)

    fun setCloseToTray(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_CLOSE_TO_TRAY, value).apply()
    }

    // ---- виджет рабочего стола -----------------------------------------------------------------------------------

    private const val KEY_WIDGET_SIZE = "widget_size"
    private const val KEY_WIDGET_MODE = "widget_mode"
    private const val KEY_WIDGET_X = "widget_x"
    private const val KEY_WIDGET_Y = "widget_y"

    /** Идентификатор виджета в общем хранилище настроек (кнопки, исполнитель, автопалитра). */
    const val WIDGET_ID = 1

    /** Размер виджета: компактный — одна строка, расширенный — обложка, текст и кнопки. */
    enum class WidgetSize { COMPACT, EXTENDED }

    /** Поверх всех окон либо «прикреплён» к рабочему столу (не забирает фокус). */
    enum class WidgetMode { ALWAYS_ON_TOP, DESKTOP }

    /** Положение виджета на экране в точках; null — ещё не двигали (окно выбирает само). */
    data class WidgetPosition(val x: Int, val y: Int)

    fun widgetSize(context: Context): WidgetSize =
        prefs(context).getString(KEY_WIDGET_SIZE, null)?.let { name -> WidgetSize.entries.firstOrNull { it.name == name } }
            ?: WidgetSize.EXTENDED

    fun widgetMode(context: Context): WidgetMode =
        prefs(context).getString(KEY_WIDGET_MODE, null)?.let { name -> WidgetMode.entries.firstOrNull { it.name == name } }
            ?: WidgetMode.ALWAYS_ON_TOP

    fun widgetPosition(context: Context): WidgetPosition? {
        val p = prefs(context)
        return if (p.contains(KEY_WIDGET_X) && p.contains(KEY_WIDGET_Y)) WidgetPosition(p.getInt(KEY_WIDGET_X, 0), p.getInt(KEY_WIDGET_Y, 0))
        else null
    }

    fun setWidgetSize(context: Context, size: WidgetSize) {
        prefs(context).edit().putString(KEY_WIDGET_SIZE, size.name).apply()
    }

    fun setWidgetMode(context: Context, mode: WidgetMode) {
        prefs(context).edit().putString(KEY_WIDGET_MODE, mode.name).apply()
    }

    fun setWidgetPosition(context: Context, position: WidgetPosition) {
        prefs(context).edit().putInt(KEY_WIDGET_X, position.x).putInt(KEY_WIDGET_Y, position.y).apply()
    }
}
