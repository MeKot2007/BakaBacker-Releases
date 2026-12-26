package android.media

/**
 * Desktop-реализация android.media.MediaFormat: хранилище параметров медиа-трека
 * «ключ → значение» с типизированными геттерами и теми же строковыми ключами, что на Android.
 * Заполняется MediaExtractor (mime, sample-rate, channel-count, durationUs, bitrate и т.д.).
 */
class MediaFormat {
    private val map = HashMap<String, Any>()

    fun containsKey(name: String): Boolean = map.containsKey(name)

    fun getInteger(name: String): Int {
        val v = map[name] ?: throw NullPointerException("Нет значения «$name»")
        return when (v) {
            is Int -> v
            is Long -> v.toInt()
            else -> throw ClassCastException("«$name» не число: $v")
        }
    }

    fun getInteger(name: String, defaultValue: Int): Int =
        if (map.containsKey(name)) getInteger(name) else defaultValue

    fun getLong(name: String): Long {
        val v = map[name] ?: throw NullPointerException("Нет значения «$name»")
        return when (v) {
            is Long -> v
            is Int -> v.toLong()
            else -> throw ClassCastException("«$name» не число: $v")
        }
    }

    fun getLong(name: String, defaultValue: Long): Long =
        if (map.containsKey(name)) getLong(name) else defaultValue

    fun getFloat(name: String): Float {
        val v = map[name] ?: throw NullPointerException("Нет значения «$name»")
        return when (v) {
            is Float -> v
            else -> throw ClassCastException("«$name» не Float: $v")
        }
    }

    fun getString(name: String): String? = map[name] as? String

    fun getString(name: String, defaultValue: String): String =
        (map[name] as? String) ?: defaultValue

    fun setInteger(name: String, value: Int) {
        map[name] = value
    }

    fun setLong(name: String, value: Long) {
        map[name] = value
    }

    fun setFloat(name: String, value: Float) {
        map[name] = value
    }

    fun setString(name: String, value: String?) {
        if (value != null) map[name] = value
    }

    override fun toString(): String =
        map.entries.joinToString(prefix = "MediaFormat: {", postfix = "}") { (k, v) -> "$k=$v" }

    companion object {
        @JvmStatic
        fun create(): MediaFormat = MediaFormat()

        const val KEY_MIME = "mime"
        const val KEY_SAMPLE_RATE = "sample-rate"
        const val KEY_CHANNEL_COUNT = "channel-count"
        const val KEY_CHANNEL_MASK = "channel-mask"
        const val KEY_DURATION = "durationUs"
        const val KEY_PCM_ENCODING = "pcm-encoding"
        const val KEY_BIT_RATE = "bitrate"
        const val KEY_MAX_INPUT_SIZE = "max-input-size"
        const val KEY_WIDTH = "width"
        const val KEY_HEIGHT = "height"
        const val KEY_FRAME_RATE = "frame-rate"
        const val KEY_PROFILE = "profile"
        const val KEY_LEVEL = "level"
        const val KEY_COLOR_FORMAT = "color-format"
        const val KEY_IS_AUTOSELECT = "is-autoselect"
        const val KEY_IS_DEFAULT = "is-default"
        const val KEY_IS_FORCED_SUBTITLE = "is-forced-subtitle"
        const val KEY_LANGUAGE = "language"
    }
}
