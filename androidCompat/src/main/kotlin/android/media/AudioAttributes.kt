package android.media

import java.util.concurrent.CopyOnWriteArrayList

/** Desktop-реализация android.media.AudioAttributes. */
class AudioAttributes private constructor() {
    @Volatile
    var usage: Int = 0
        private set
    @Volatile
    var contentType: Int = 0
        private set
    @Volatile
    var flags: Int = 0
        private set

    class Builder {
        private var usage = 0
        private var contentType = 0
        private var flags = 0

        constructor()
        constructor(noAllocate: Boolean)

        constructor(attributes: AudioAttributes) {
            usage = attributes.usage
            contentType = attributes.contentType
            flags = attributes.flags
        }

        fun setUsage(usage: Int): Builder = apply { this.usage = usage }
        fun setContentType(contentType: Int): Builder = apply { this.contentType = contentType }
        fun setFlags(flags: Int): Builder = apply { this.flags = flags }
        fun build(): AudioAttributes = AudioAttributes().also {
            it.usage = usage
            it.contentType = contentType
            it.flags = flags
        }
    }

    companion object {
        const val USAGE_UNKNOWN = 0
        const val USAGE_MEDIA = 1
        const val USAGE_VOICE_COMMUNICATION = 2
        const val USAGE_VOICE_COMMUNICATION_SIGNALLING = 3
        const val USAGE_ALARM = 4
        const val USAGE_NOTIFICATION = 5
        const val USAGE_NOTIFICATION_RINGTONE = 6
        const val USAGE_NOTIFICATION_EVENT = 10
        const val USAGE_ASSISTANCE_ACCESSIBILITY = 11
        const val USAGE_ASSISTANCE_NAVIGATION_GUIDANCE = 12
        const val USAGE_ASSISTANCE_SONIFICATION = 13
        const val USAGE_GAME = 14
        const val CONTENT_TYPE_UNKNOWN = 0
        const val CONTENT_TYPE_SPEECH = 1
        const val CONTENT_TYPE_MUSIC = 2
        const val CONTENT_TYPE_MOVIE = 3
        const val CONTENT_TYPE_SONIFICATION = 4
        const val FLAG_AUDIBILITY_ENFORCED = 1
        const val FLAG_HW_AV_SYNC = 16
    }
}

/** Desktop-реализация android.media.AudioFormat. */
class AudioFormat private constructor() {
    var sampleRate: Int = 0
        private set
    var channelCount: Int = 0
        private set
    var encoding: Int = ENCODING_DEFAULT
        private set

    class Builder {
        private var sampleRate = 0
        private var channelMask = 0
        private var encoding = ENCODING_DEFAULT

        constructor()
        constructor(format: AudioFormat) {
            sampleRate = format.sampleRate
            channelMask = format.channelCount
            encoding = format.encoding
        }

        fun setSampleRate(sampleRate: Int): Builder = apply { this.sampleRate = sampleRate }
        fun setChannelMask(channelMask: Int): Builder = apply { this.channelMask = channelMask }
        fun setEncoding(encoding: Int): Builder = apply { this.encoding = encoding }
        fun build(): AudioFormat = AudioFormat().also {
            it.sampleRate = sampleRate
            it.channelCount = Integer.bitCount(channelMask)
            it.encoding = encoding
        }
    }

    companion object {
        const val ENCODING_INVALID = 0
        const val ENCODING_DEFAULT = 1
        const val ENCODING_PCM_16BIT = 2
        const val ENCODING_PCM_8BIT = 3
        const val ENCODING_PCM_FLOAT = 4
        const val ENCODING_PCM_24BIT_PACKED = 21
        const val ENCODING_PCM_32BIT = 22
        const val CHANNEL_INVALID = 0
        const val CHANNEL_OUT_DEFAULT = 1
        const val CHANNEL_OUT_MONO = 4
        const val CHANNEL_OUT_STEREO = 12
        const val CHANNEL_OUT_QUAD = 204
        const val CHANNEL_OUT_5POINT1 = 236
        const val CHANNEL_OUT_7POINT1 = 1020
        const val NOT_SET = 0
        const val CHANNEL_OUT_FRONT_LEFT = 4
        const val CHANNEL_OUT_FRONT_RIGHT = 8
    }
}

/**
 * Одно выходное аудиоустройство (для Android это AudioDeviceInfo с типом TYPE_*).
 * На Desktop список устройств заполняет десктопный аудиодвижок из реальных устройств вывода ОС.
 */
class AudioDeviceInfo(
    val id: Int,
    val type: Int,
    val productName: CharSequence,
    val isSink: Boolean = true,
    val sampleRates: IntArray = IntArray(0),
    val channelCounts: IntArray = IntArray(0),
    val encodings: IntArray = IntArray(0)
) {
    override fun toString(): String = "AudioDeviceInfo(id=$id, type=$type, name=$productName)"
}

abstract class AudioDeviceCallback {
    open fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {}
    open fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {}
}

/**
 * Состояние аудиотракта Desktop-совместимости: устройства вывода и признак «музыка играет».
 * Его наполняет десктопный аудиодвижок, а читает общий код (HiFiAudioEngine, AudioManager).
 */
object AndroidCompatAudio {
    val deviceCallbacks = CopyOnWriteArrayList<AudioDeviceCallback>()

    @Volatile
    var outputDevices: Array<AudioDeviceInfo> = emptyArray()
        private set

    @Volatile
    var isMusicActive: Boolean = false

    fun updateOutputDevices(devices: Array<AudioDeviceInfo>) {
        val previous = outputDevices
        outputDevices = devices
        for (callback in deviceCallbacks.toList()) {
            val added = devices.filter { d -> previous.none { it.id == d.id } }
            val removed = previous.filter { d -> devices.none { it.id == d.id } }
            if (added.isNotEmpty()) callback.onAudioDevicesAdded(added.toTypedArray())
            if (removed.isNotEmpty()) callback.onAudioDevicesRemoved(removed.toTypedArray())
        }
    }
}
