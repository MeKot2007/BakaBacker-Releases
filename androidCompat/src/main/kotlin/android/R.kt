package android

/**
 * Системные ресурсы Android, на которые ссылается общий код (иконки системных уведомлений).
 *
 * На ПК системной иконотеки Android нет: это условные id. Десктоп сопоставляет им собственные
 * рисунки через [drawableName]; иконки приложения (R.mipmap/ic_launcher) грузятся как обычные ресурсы.
 */
object R {
    object drawable {
        const val ic_lock_idle_alarm = 0x01080001
        const val ic_menu_send = 0x01080002
        const val checkbox_on_background = 0x01080003
        const val ic_dialog_alert = 0x01080004
        const val ic_menu_close_clear_cancel = 0x01080005
        const val ic_media_play = 0x01080006
        const val ic_media_pause = 0x01080007
        const val ic_media_next = 0x01080008
        const val ic_media_previous = 0x01080009
        const val stat_notify_chat = 0x0108000a
        const val stat_sys_warning = 0x0108000b
        const val ic_popup_reminder = 0x0108000c

        /** Имя иконки по id (для отрисовки на Desktop) либо null, если id не системный. */
        fun drawableName(id: Int): String? = SYSTEM_NAMES[id]
    }

    private val SYSTEM_NAMES: Map<Int, String> = mapOf(
        drawable.ic_lock_idle_alarm to "ic_lock_idle_alarm",
        drawable.ic_menu_send to "ic_menu_send",
        drawable.checkbox_on_background to "checkbox_on_background",
        drawable.ic_dialog_alert to "ic_dialog_alert",
        drawable.ic_menu_close_clear_cancel to "ic_menu_close_clear_cancel",
        drawable.ic_media_play to "ic_media_play",
        drawable.ic_media_pause to "ic_media_pause",
        drawable.ic_media_next to "ic_media_next",
        drawable.ic_media_previous to "ic_media_previous",
        drawable.stat_notify_chat to "stat_notify_chat",
        drawable.stat_sys_warning to "stat_sys_warning",
        drawable.ic_popup_reminder to "ic_popup_reminder"
    )
}
