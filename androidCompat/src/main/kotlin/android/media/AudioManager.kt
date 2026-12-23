package android.media

/**
 * Desktop-реализация android.media.AudioManager / AudioAttributes / AudioFormat.
 *
 * Константы повторяют Android; живое состояние аудиотракта (устройства, громкость, фокус)
 * подключает десктопный аудиодвижок через [AndroidCompatAudio].
 */
class AudioManager {
    val isMusicActive: Boolean
        get() = AndroidCompatAudio.isMusicActive

    val streamMusicVolume: Int
        get() = streamVolume

    fun getStreamVolume(streamType: Int): Int = streamVolume

    fun getStreamMaxVolume(streamType: Int): Int = STREAM_MAX_VOLUME

    fun setStreamVolume(streamType: Int, volume: Int, flags: Int) {
        streamVolume = volume.coerceIn(0, STREAM_MAX_VOLUME)
    }

    fun adjustStreamVolume(streamType: Int, direction: Int, flags: Int) {
        streamVolume = (streamVolume + direction).coerceIn(0, STREAM_MAX_VOLUME)
    }

    fun requestAudioFocus(listener: OnAudioFocusChangeListener?, streamType: Int, durationHint: Int): Int {
        focusListener = listener
        return AUDIOFOCUS_REQUEST_GRANTED
    }

    fun abandonAudioFocus(listener: OnAudioFocusChangeListener?): Int {
        if (focusListener === listener) focusListener = null
        return AUDIOFOCUS_REQUEST_GRANTED
    }

    fun requestAudioFocus(request: AudioFocusRequest?): Int {
        focusListener = request?.onAudioFocusChangeListener
        return AUDIOFOCUS_REQUEST_GRANTED
    }

    fun abandonAudioFocusRequest(request: AudioFocusRequest?): Int {
        if (focusListener === request?.onAudioFocusChangeListener) focusListener = null
        return AUDIOFOCUS_REQUEST_GRANTED
    }

    fun registerAudioDeviceCallback(callback: AudioDeviceCallback?, handler: Any?) {
        AndroidCompatAudio.deviceCallbacks.add(callback ?: return)
        // Сразу отдаём текущий список устройств — как делает Android при регистрации
        AndroidCompatAudio.outputDevices.let { callback?.onAudioDevicesAdded(it) }
    }

    fun unregisterAudioDeviceCallback(callback: AudioDeviceCallback) {
        AndroidCompatAudio.deviceCallbacks.remove(callback)
    }

    fun getDevices(flags: Int): Array<AudioDeviceInfo> = AndroidCompatAudio.outputDevices

    fun isBluetoothA2dpOn(): Boolean = false

    fun setParameters(keyValuePairs: String?) {}

    fun getParameters(keys: String?): String? = ""

    fun playSoundEffect(effectType: Int, volume: Float) {}

    @Volatile
    var streamVolume: Int = STREAM_MAX_VOLUME
        private set

    @Volatile
    private var focusListener: OnAudioFocusChangeListener? = null

    /** Потеря фокуса аудио (например, другой плеер начал играть) — вызывает слушателя фокуса. */
    fun dispatchAudioFocusLoss(loss: Int) {
        focusListener?.onAudioFocusChange(loss)
    }

    fun interface OnAudioFocusChangeListener {
        fun onAudioFocusChange(focusChange: Int)
    }

    companion object {
        const val STREAM_VOICE_CALL = 0
        const val STREAM_SYSTEM = 1
        const val STREAM_RING = 2
        const val STREAM_MUSIC = 3
        const val STREAM_ALARM = 4
        const val STREAM_NOTIFICATION = 5
        const val STREAM_BLUETOOTH_SCO = 6
        const val STREAM_DTMF = 8
        const val STREAM_ACCESSIBILITY = 10
        const val STREAM_MAX_VOLUME = 15
        const val ADJUST_RAISE = 1
        const val ADJUST_LOWER = -1
        const val ADJUST_SAME = 0
        const val ADJUST_MUTE = -100
        const val ADJUST_UNMUTE = 100
        const val AUDIOFOCUS_GAIN = 1
        const val AUDIOFOCUS_GAIN_TRANSIENT = 2
        const val AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK = 3
        const val AUDIOFOCUS_LOSS = -1
        const val AUDIOFOCUS_LOSS_TRANSIENT = -2
        const val AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK = -3
        const val AUDIOFOCUS_REQUEST_GRANTED = 1
        const val AUDIOFOCUS_REQUEST_FAILED = 0
        const val AUDIOFOCUS_FLAG_DELAY_OK = 1
        const val AUDIOFOCUS_FLAG_PAUSE_INSTEAD_OF_DUCK = 2
        const val GET_DEVICES_OUTPUTS = 2
        const val GET_DEVICES_INPUTS = 1
        const val GET_DEVICES_ALL = 3
        const val ACTION_AUDIO_BECOMING_NOISY = "android.media.AUDIO_BECOMING_NOISY"
        const val ACTION_HEADSET_PLUG = "android.intent.action.HEADSET_PLUG"
    }
}

class AudioFocusRequest private constructor(private val attributes: AudioAttributes) {
    var onAudioFocusChangeListener: AudioManager.OnAudioFocusChangeListener? = null
        private set
    var focusGain: Int = AudioManager.AUDIOFOCUS_GAIN
        private set

    class Builder(private val focusGain: Int) {
        private var attributes: AudioAttributes = AudioAttributes.Builder().build()
        private var listener: AudioManager.OnAudioFocusChangeListener? = null
        private var willPauseWhenDucked = false
        private var acceptsDelayedFocusGain = false

        fun setAudioAttributes(attributes: AudioAttributes?): Builder =
            apply { this.attributes = attributes ?: AudioAttributes.Builder().build() }

        fun setOnAudioFocusChangeListener(l: AudioManager.OnAudioFocusChangeListener): Builder = apply { listener = l }

        fun setOnAudioFocusChangeListener(
            l: AudioManager.OnAudioFocusChangeListener,
            handler: android.os.Handler?
        ): Builder = apply { listener = l }

        fun setWillPauseWhenDucked(b: Boolean): Builder = apply { willPauseWhenDucked = b }

        fun setAcceptsDelayedFocusGain(b: Boolean): Builder = apply { acceptsDelayedFocusGain = b }

        fun build(): AudioFocusRequest = AudioFocusRequest(attributes).also {
            it.focusGain = focusGain
            it.onAudioFocusChangeListener = listener
        }
    }
}
