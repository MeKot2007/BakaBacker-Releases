package android.provider

import android.content.ContentResolver
import android.content.Context
import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File
import java.io.FileOutputStream
import java.util.Properties
import java.util.concurrent.ThreadLocalRandom

/**
 * Desktop-реализация android.provider.Settings.
 *
 * Экраны «настроек системы» Android на ПК не существуют: константы ACTION_* хранят настоящие
 * имена действий (общий код собирает из них Intent'ы), а системные «настройки» лежат в собственном
 * файле приложения. Права, которые на Android выдаются в настройках (рисование поверх окон,
 * точные будильники, запись системных настроек), на ПК не нужны — соответствующие проверки дают true.
 */
object Settings {
    const val ACTION_ACCESSIBILITY_SETTINGS = "android.settings.ACCESSIBILITY_SETTINGS"
    const val ACTION_ACCESSIBILITY_DETAILS_SETTINGS = "android.settings.ACCESSIBILITY_DETAILS_SETTINGS"
    const val ACTION_ADD_ACCOUNT_SETTINGS = "android.settings.ADD_ACCOUNT_SETTINGS"
    const val ACTION_AIRPLANE_MODE_SETTINGS = "android.settings.AIRPLANE_MODE_SETTINGS"
    const val ACTION_APN_SETTINGS = "android.settings.APN_SETTINGS"
    const val ACTION_APPLICATION_DETAILS_SETTINGS = "android.settings.APPLICATION_DETAILS_SETTINGS"
    const val ACTION_APPLICATION_DEVELOPMENT_SETTINGS = "android.settings.APPLICATION_DEVELOPMENT_SETTINGS"
    const val ACTION_APPLICATION_SETTINGS = "android.settings.APPLICATION_SETTINGS"
    const val ACTION_BATTERY_SAVER_SETTINGS = "android.settings.BATTERY_SAVER_SETTINGS"
    const val ACTION_BLUETOOTH_SETTINGS = "android.settings.BLUETOOTH_SETTINGS"
    const val ACTION_CAPTIONING_SETTINGS = "android.settings.CAPTIONING_SETTINGS"
    const val ACTION_CAST_SETTINGS = "android.settings.CAST_SETTINGS"
    const val ACTION_DATA_ROAMING_SETTINGS = "android.settings.DATA_ROAMING_SETTINGS"
    const val ACTION_DATE_SETTINGS = "android.settings.DATE_SETTINGS"
    const val ACTION_DEVICE_INFO_SETTINGS = "android.settings.DEVICE_INFO_SETTINGS"
    const val ACTION_DISPLAY_SETTINGS = "android.settings.DISPLAY_SETTINGS"
    const val ACTION_DREAM_SETTINGS = "android.settings.DREAM_SETTINGS"
    const val ACTION_HARD_KEYBOARD_SETTINGS = "android.settings.HARD_KEYBOARD_SETTINGS"
    const val ACTION_HOME_SETTINGS = "android.settings.HOME_SETTINGS"
    const val ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS = "android.settings.IGNORE_BATTERY_OPTIMIZATION_SETTINGS"
    const val ACTION_INPUT_METHOD_SETTINGS = "android.settings.INPUT_METHOD_SETTINGS"
    const val ACTION_INPUT_METHOD_SUBTYPE_SETTINGS = "android.settings.INPUT_METHOD_SUBTYPE_SETTINGS"
    const val ACTION_INTERNAL_STORAGE_SETTINGS = "android.settings.INTERNAL_STORAGE_SETTINGS"
    const val ACTION_LOCALE_SETTINGS = "android.settings.LOCALE_SETTINGS"
    const val ACTION_LOCATION_SOURCE_SETTINGS = "android.settings.LOCATION_SOURCE_SETTINGS"
    const val ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS = "android.settings.MANAGE_ALL_APPLICATIONS_SETTINGS"
    const val ACTION_MANAGE_APPLICATIONS_SETTINGS = "android.settings.MANAGE_APPLICATIONS_SETTINGS"
    const val ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION = "android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION"
    const val ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT = "android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT"
    const val ACTION_MANAGE_DEFAULT_APPS_SETTINGS = "android.settings.MANAGE_DEFAULT_APPS_SETTINGS"
    const val ACTION_MANAGE_OVERLAY_PERMISSION = "android.settings.action.MANAGE_OVERLAY_PERMISSION"
    const val ACTION_MANAGE_UNKNOWN_APP_SOURCES = "android.settings.MANAGE_UNKNOWN_APP_SOURCES"
    const val ACTION_MANAGE_WRITE_SETTINGS = "android.settings.action.MANAGE_WRITE_SETTINGS"
    const val ACTION_MEMORY_CARD_SETTINGS = "android.settings.MEMORY_CARD_SETTINGS"
    const val ACTION_NETWORK_OPERATOR_SETTINGS = "android.settings.NETWORK_OPERATOR_SETTINGS"
    const val ACTION_NFCSHARING_SETTINGS = "android.settings.NFCSHARING_SETTINGS"
    const val ACTION_NFC_SETTINGS = "android.settings.NFC_SETTINGS"
    const val ACTION_NOTIFICATION_LISTENER_SETTINGS = "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"
    const val ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS = "android.settings.NOTIFICATION_POLICY_ACCESS_SETTINGS"
    const val ACTION_PRINT_SETTINGS = "android.settings.ACTION_PRINT_SETTINGS"
    const val ACTION_PRIVACY_SETTINGS = "android.settings.PRIVACY_SETTINGS"
    const val ACTION_QUICK_LAUNCH_SETTINGS = "android.settings.QUICK_LAUNCH_SETTINGS"
    const val ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS = "android.settings.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"
    const val ACTION_REQUEST_SCHEDULE_EXACT_ALARM = "android.settings.REQUEST_SCHEDULE_EXACT_ALARM"
    const val ACTION_SEARCH_SETTINGS = "android.search.action.SEARCH_SETTINGS"
    const val ACTION_SECURITY_SETTINGS = "android.settings.SECURITY_SETTINGS"
    const val ACTION_SETTINGS = "android.settings.SETTINGS"
    const val ACTION_SHOW_REGULATORY_INFO = "android.settings.SHOW_REGULATORY_INFO"
    const val ACTION_SOUND_SETTINGS = "com.android.SOUND_SETTINGS"
    const val ACTION_SYNC_SETTINGS = "android.settings.SYNC_SETTINGS"
    const val ACTION_USAGE_ACCESS_SETTINGS = "android.settings.USAGE_ACCESS_SETTINGS"
    const val ACTION_USER_DICTIONARY_SETTINGS = "android.settings.USER_DICTIONARY_SETTINGS"
    const val ACTION_VOICE_INPUT_SETTINGS = "android.settings.VOICE_INPUT_SETTINGS"
    const val ACTION_VPN_SETTINGS = "android.settings.VPN_SETTINGS"
    const val ACTION_WEBVIEW_SETTINGS = "android.settings.WEBVIEW_SETTINGS"
    const val ACTION_WIFI_IP_SETTINGS = "android.settings.WIFI_IP_SETTINGS"
    const val ACTION_WIFI_SETTINGS = "android.settings.WIFI_SETTINGS"
    const val ACTION_WIRELESS_SETTINGS = "android.settings.WIRELESS_SETTINGS"
    const val ACTION_ZEN_MODE_PRIORITY_SETTINGS = "android.settings.ZEN_MODE_PRIORITY_SETTINGS"
    const val EXTRA_AUTHORITIES = "authority"
    const val EXTRA_INPUT_METHOD_ID = "input_method_id"

    /** Наложение окон поверх других приложений на ПК не ограничено. */
    fun canDrawOverlays(context: Context): Boolean = true

    private const val STORE_FILE = "system_settings.properties"

    /** Общий файл «системных настроек» (System/Secure/Global именуются с префиксом пространства). */
    private val store by lazy { SettingsStore(File(AndroidCompatEnv.filesDir, STORE_FILE)) }

    private fun table(namespace: String): SettingTable = SettingTable(store, namespace)

    object System {
        const val ACCELEROMETER_ROTATE = "accelerometer_rotate"
        const val ALARM_ALERT = "alarm_alert"
        const val ALARM_ALERT_DEFAULT = "__default_alarm__"
        const val END_BUTTON_BEHAVIOR = "end_button_behavior"
        const val FONT_SCALE = "font_scale"
        const val HAPTIC_FEEDBACK_ENABLED = "haptic_feedback_enabled"
        const val NOTIFICATION_LIGHT_PULSE = "notification_light_pulse"
        const val NOTIFICATION_SOUND = "notification_sound"
        const val RINGTONE = "ringtone"
        const val SCREEN_BRIGHTNESS = "screen_brightness"
        const val SCREEN_BRIGHTNESS_MODE = "screen_brightness_mode"
        const val SCREEN_OFF_TIMEOUT = "screen_off_timeout"
        const val SCREEN_AUTO_BRIGHTNESS_ADJ = "screen_auto_brightness_adj"
        const val SOUND_EFFECTS_ENABLED = "sound_effects_enabled"
        const val TEXT_AUTO_REPLACE = "text_auto_replace"
        const val TEXT_AUTO_PUNCTUATE = "text_auto_punctuate"
        const val TEXT_AUTO_CAPS = "text_auto_caps"
        const val TEXT_SHOW_PASSWORD = "text_show_password"
        const val TIME_12_24 = "time_12_24"
        const val TRANSITION_ANIMATION_SCALE = "transition_animation_scale"
        const val VIBRATE_ON = "vibrate_on"
        const val VIBRATE_WHEN_RINGING = "vibrate_when_ringing"
        const val VOLUME_ALARM = "volume_alarm"
        const val VOLUME_MUSIC = "volume_music"
        const val VOLUME_NOTIFICATION = "volume_notification"
        const val VOLUME_RING = "volume_ring"
        const val VOLUME_SYSTEM = "volume_system"
        const val VOLUME_VOICE = "volume_voice"
        const val WINDOW_ANIMATION_SCALE = "window_animation_scale"

        /** На ПК специальное право на запись системных настроек не нужно. */
        fun canWrite(context: Context?): Boolean = true

        /** Наложение поверх других окон на ПК не ограничено. */
        fun canDrawOverlays(context: Context): Boolean = true

        fun getInt(cr: ContentResolver?, name: String): Int = getInt(cr, name, 0)
        fun getInt(cr: ContentResolver?, name: String, def: Int): Int = table("system").getInt(name, def)
        fun getLong(cr: ContentResolver?, name: String): Long = getLong(cr, name, 0L)
        fun getLong(cr: ContentResolver?, name: String, def: Long): Long = table("system").getLong(name, def)
        fun getFloat(cr: ContentResolver?, name: String): Float = getFloat(cr, name, 0f)
        fun getFloat(cr: ContentResolver?, name: String, def: Float): Float = table("system").getFloat(name, def)
        fun getString(cr: ContentResolver?, name: String): String? = table("system").getString(name)
        fun putInt(cr: ContentResolver?, name: String, value: Int): Boolean = table("system").put(name, value)
        fun putLong(cr: ContentResolver?, name: String, value: Long): Boolean = table("system").put(name, value)
        fun putFloat(cr: ContentResolver?, name: String, value: Float): Boolean = table("system").put(name, value)
        fun putString(cr: ContentResolver?, name: String, value: String?): Boolean = table("system").put(name, value)
    }

    object Secure {
        const val ACCESSIBILITY_ENABLED = "accessibility_enabled"
        const val ACCESSIBILITY_SHORTCUT_ENABLED = "accessibility_shortcut_enabled"
        const val ANDROID_ID = "android_id"
        const val DEFAULT_INPUT_METHOD = "default_input_method"
        const val ENABLED_ACCESSIBILITY_SERVICES = "enabled_accessibility_services"
        const val ENABLED_INPUT_METHODS = "enabled_input_methods"
        const val INSTALL_NON_MARKET_APPS = "install_non_market_apps"
        const val LOCATION_MODE = "location_mode"
        const val LOCATION_MODE_OFF = 0
        const val LOCATION_MODE_HIGH_ACCURACY = 3
        const val LOCATION_MODE_BATTERY_SAVING = 2
        const val LOCATION_MODE_SENSORS_ONLY = 1
        const val LOCK_SCREEN_SHOW_NOTIFICATIONS = "lock_screen_show_notifications"
        const val LONG_PRESS_TIMEOUT = "long_press_timeout"
        const val SHOW_IME_WITH_HARD_KEYBOARD = "show_ime_with_hard_keyboard"
        const val TOUCH_EXPLORATION_ENABLED = "touch_exploration_enabled"
        const val TTS_DEFAULT_RATE = "tts_default_rate"
        const val USER_SETUP_COMPLETE = "user_setup_complete"
        const val VOICE_RECOGNITION_SERVICE = "voice_recognition_service"

        fun getInt(cr: ContentResolver?, name: String): Int = getInt(cr, name, 0)
        fun getInt(cr: ContentResolver?, name: String, def: Int): Int = table("secure").getInt(name, def)
        fun getLong(cr: ContentResolver?, name: String): Long = getLong(cr, name, 0L)
        fun getLong(cr: ContentResolver?, name: String, def: Long): Long = table("secure").getLong(name, def)
        fun getFloat(cr: ContentResolver?, name: String): Float = getFloat(cr, name, 0f)
        fun getFloat(cr: ContentResolver?, name: String, def: Float): Float = table("secure").getFloat(name, def)
        fun getString(cr: ContentResolver?, name: String): String? = table("secure").getString(name)
        fun putInt(cr: ContentResolver?, name: String, value: Int): Boolean = table("secure").put(name, value)
        fun putLong(cr: ContentResolver?, name: String, value: Long): Boolean = table("secure").put(name, value)
        fun putFloat(cr: ContentResolver?, name: String, value: Float): Boolean = table("secure").put(name, value)
        fun putString(cr: ContentResolver?, name: String, value: String?): Boolean = table("secure").put(name, value)

        /** ANDROID_ID: устойчивый 64-битный hex, сгенерированный при первом обращении (как на Android). */
        fun getAndroidId(cr: ContentResolver?): String {
            val existing = table("secure").getString(ANDROID_ID)
            if (existing != null) return existing
            var id = ThreadLocalRandom.current().nextLong()
            if (id == 0L) id = 1L
            val generated = java.lang.Long.toHexString(id)
            table("secure").put(ANDROID_ID, generated)
            return generated
        }
    }

    object Global {
        const val ADB_ENABLED = "adb_enabled"
        const val AIRPLANE_MODE_ON = "airplane_mode_on"
        const val AUTO_TIME = "auto_time"
        const val AUTO_TIME_ZONE = "auto_time_zone"
        const val BLUETOOTH_ON = "bluetooth_on"
        const val BOOT_COUNT = "boot_count"
        const val DATA_ROAMING = "data_roaming"
        const val DEVELOPMENT_SETTINGS_ENABLED = "development_settings_enabled"
        const val DEVICE_NAME = "device_name"
        const val HTTP_PROXY = "http_proxy"
        const val MODE_NIGHT = "ui_night_mode"
        const val WIFI_ON = "wifi_on"
        const val WIFI_SLEEP_POLICY = "wifi_sleep_policy"
        const val ZEN_MODE = "zen_mode"

        fun getInt(cr: ContentResolver?, name: String): Int = getInt(cr, name, 0)
        fun getInt(cr: ContentResolver?, name: String, def: Int): Int = table("global").getInt(name, def)
        fun getLong(cr: ContentResolver?, name: String): Long = getLong(cr, name, 0L)
        fun getLong(cr: ContentResolver?, name: String, def: Long): Long = table("global").getLong(name, def)
        fun getFloat(cr: ContentResolver?, name: String): Float = getFloat(cr, name, 0f)
        fun getFloat(cr: ContentResolver?, name: String, def: Float): Float = table("global").getFloat(name, def)
        fun getString(cr: ContentResolver?, name: String): String? = table("global").getString(name)
        fun putInt(cr: ContentResolver?, name: String, value: Int): Boolean = table("global").put(name, value)
        fun putLong(cr: ContentResolver?, name: String, value: Long): Boolean = table("global").put(name, value)
        fun putFloat(cr: ContentResolver?, name: String, value: Float): Boolean = table("global").put(name, value)
        fun putString(cr: ContentResolver?, name: String, value: String?): Boolean = table("global").put(name, value)
    }

    /** Одно пространство имён (system/secure/global) поверх общего файла. */
    private class SettingTable(private val store: SettingsStore, private val namespace: String) {
        private fun key(name: String) = "$namespace.$name"

        fun getString(name: String): String? = store.get(key(name))
        fun getInt(name: String, def: Int): Int = store.get(key(name))?.toIntOrNull() ?: def
        fun getLong(name: String, def: Long): Long = store.get(key(name))?.toLongOrNull() ?: def
        fun getFloat(name: String, def: Float): Float = store.get(key(name))?.toFloatOrNull() ?: def
        fun put(name: String, value: Any?): Boolean = store.put(key(name), value?.toString())
    }

    /** Потокобезопасное чтение/запись файла настроек (atomic write через временный файл). */
    private class SettingsStore(private val file: File) {
        private val lock = Any()
        private val props = Properties()

        init {
            synchronized(lock) {
                if (file.isFile) runCatching { file.inputStream().use { props.load(it) } }
            }
        }

        fun get(key: String): String? = synchronized(lock) { props.getProperty(key) }
        fun put(key: String, value: String?): Boolean = synchronized(lock) {
            if (value == null) props.remove(key) else props.setProperty(key, value)
            runCatching {
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, file.name + ".tmp")
                FileOutputStream(tmp).use { props.store(it, null) }
                if (!tmp.renameTo(file)) {
                    tmp.copyTo(file, overwrite = true)
                    tmp.delete()
                }
            }.isSuccess
        }
    }
}
