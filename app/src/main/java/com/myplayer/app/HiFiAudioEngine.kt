package com.myplayer.app

import android.content.Context
import android.media.AudioAttributes as PlatformAudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.AudioTrack as PlatformAudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.AudioAttributes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.lang.ref.WeakReference
import java.util.Locale

object HiFiAudioEngine : HiFiEngineControl {
    private const val PREFS_NAME = "baka_backer_hifi_prefs"
    private const val KEY_DRIVER_MODE = "hifi_driver_mode"
    private const val KEY_PINNED_DEVICE_ID = "hifi_pinned_device_id"

    override val state: StateFlow<HiFiEngineState> = HiFiEngineStateStore.state

    @Volatile
    private var initialized = false
    private var audioManagerRef: AudioManager? = null
    private var deviceCallback: AudioDeviceCallback? = null

    @Volatile
    private var activeTrackRef: WeakReference<PlatformAudioTrack>? = null

    @Volatile
    var onDriverReconfigureRequested: (() -> Unit)? = null

    @Synchronized
    override fun ensureInitialized(context: Context) {
        if (initialized) return
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedMode = HiFiDriverMode.entries.firstOrNull {
            it.name == prefs.getString(KEY_DRIVER_MODE, null)
        } ?: HiFiDriverMode.AUTO_HIRES_DSP
        val savedPin = prefs.getInt(KEY_PINNED_DEVICE_ID, -1).takeIf { it >= 0 }

        val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        audioManagerRef = am

        HiFiEngineStateStore.update {
            it.copy(
                driverMode = savedMode,
                pinnedDeviceId = savedPin
            )
        }
        syncDspBypass(savedMode)
        refreshDevicesInternal()

        if (am != null) {
            val cb = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    refreshDevicesInternal()
                    rebindActiveTrackDevice()
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    refreshDevicesInternal()
                    rebindActiveTrackDevice()
                }
            }
            deviceCallback = cb
            runCatching {
                am.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))
            }
        }
        initialized = true
    }

    override fun selectDriverMode(context: Context, mode: HiFiDriverMode) {
        ensureInitialized(context)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_DRIVER_MODE, mode.name)
            .apply()
        HiFiEngineStateStore.update { it.copy(driverMode = mode) }
        syncDspBypass(mode)
        refreshDevicesInternal()
        applyPlatformBitPerfectRouting()
        onDriverReconfigureRequested?.invoke()
    }

    override fun selectPinnedDevice(context: Context, deviceId: Int?) {
        ensureInitialized(context)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_PINNED_DEVICE_ID, deviceId ?: -1)
            .apply()
        HiFiEngineStateStore.update { it.copy(pinnedDeviceId = deviceId) }
        refreshDevicesInternal()
        rebindActiveTrackDevice()
    }

    private fun syncDspBypass(mode: HiFiDriverMode) {
        DspEngineConnector.processor.forceBitPerfectBypass = (mode == HiFiDriverMode.BIT_PERFECT_DAC)
    }

    private fun refreshDevicesInternal() {
        val am = audioManagerRef ?: return
        val rawDevices = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }
            .getOrNull()
            .orEmpty()

        val mapped = ArrayList<ConnectedAudioDevice>(rawDevices.size)
        for (info in rawDevices) {
            val kind = classifyDeviceType(info.type) ?: continue
            val rates = runCatching { info.sampleRates }.getOrNull() ?: IntArray(0)
            val maxRate = rates.maxOrNull() ?: if (kind == DacConnectionKind.USB_DAC) 384000 else 192000
            val encodings = runCatching { info.encodings }.getOrNull() ?: IntArray(0)
            val hasFloat = encodings.isEmpty() || encodings.contains(AudioFormat.ENCODING_PCM_FLOAT)
            val hasHighDepth = hasFloat ||
                    encodings.contains(AudioFormat.ENCODING_PCM_32BIT) ||
                    encodings.contains(AudioFormat.ENCODING_PCM_24BIT_PACKED)
            val supportsBitPerfect = checkDeviceBitPerfectSupport(am, info, kind)

            val rawProduct = runCatching { info.productName?.toString()?.trim() }.getOrNull().orEmpty()
            val cleanName = if (rawProduct.isNotBlank() && !rawProduct.equals(Build.MODEL, ignoreCase = true)) {
                "${kind.label} • $rawProduct"
            } else {
                kind.label
            }

            mapped.add(
                ConnectedAudioDevice(
                    id = info.id,
                    name = cleanName,
                    kind = kind,
                    maxSampleRateHz = maxRate,
                    supportsFloat32 = hasFloat,
                    supportsHighBitDepth = hasHighDepth,
                    supportsBitPerfectMixer = supportsBitPerfect
                )
            )
        }

        val sorted = mapped
            .distinctBy { "${it.kind}_${it.name}" }
            .sortedByDescending { it.kind.priority * 1_000_000 + it.maxSampleRateHz }

        val cur = HiFiEngineStateStore.state.value
        val resolvedActive = cur.pinnedDeviceId?.let { pinId ->
            sorted.firstOrNull { it.id == pinId }
        } ?: sorted.firstOrNull()

        HiFiEngineStateStore.update {
            it.copy(
                outputDevices = sorted,
                activeDevice = resolvedActive
            )
        }
        applyPlatformBitPerfectRouting()
    }

    private fun classifyDeviceType(type: Int): DacConnectionKind? = when (type) {
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> DacConnectionKind.USB_DAC

        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_LINE_ANALOG,
        AudioDeviceInfo.TYPE_LINE_DIGITAL,
        AudioDeviceInfo.TYPE_AUX_LINE -> DacConnectionKind.WIRED_HIFI

        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_HDMI_ARC,
        29 /* TYPE_HDMI_EARC (API 31+) */ -> DacConnectionKind.DIGITAL_HDMI

        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        26 /* TYPE_BLE_HEADSET */,
        27 /* TYPE_BLE_SPEAKER */,
        30 /* TYPE_BLE_BROADCAST */ -> DacConnectionKind.BLUETOOTH_HIRES

        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> DacConnectionKind.INTERNAL_SPEAKER
        else -> null
    }

    private fun checkDeviceBitPerfectSupport(
        am: AudioManager,
        info: AudioDeviceInfo,
        kind: DacConnectionKind
    ): Boolean {
        if (Build.VERSION.SDK_INT < 34 || kind != DacConnectionKind.USB_DAC) return false
        return runCatching {
            am.getSupportedMixerAttributes(info).any {
                it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
            }
        }.getOrDefault(false)
    }

    private fun resolveTargetPlatformDevice(am: AudioManager): AudioDeviceInfo? {
        val rawDevices = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }
            .getOrNull()
            .orEmpty()
        val st = HiFiEngineStateStore.state.value
        st.pinnedDeviceId?.let { pin ->
            rawDevices.firstOrNull { it.id == pin }?.let { return it }
        }
        return rawDevices.firstOrNull { classifyDeviceType(it.type) == DacConnectionKind.USB_DAC }
    }

    private fun applyPlatformBitPerfectRouting() {
        if (Build.VERSION.SDK_INT < 34) {
            HiFiEngineStateStore.update { it.copy(hardwareBitPerfectEngaged = false) }
            return
        }
        val am = audioManagerRef ?: return
        val platAttrs = PlatformAudioAttributes.Builder()
            .setUsage(PlatformAudioAttributes.USAGE_MEDIA)
            .setContentType(PlatformAudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val st = HiFiEngineStateStore.state.value
        val targetDevice = resolveTargetPlatformDevice(am)
        if (st.driverMode == HiFiDriverMode.BIT_PERFECT_DAC && targetDevice != null) {
            val engaged = runCatching {
                val bpAttr = am.getSupportedMixerAttributes(targetDevice).firstOrNull {
                    it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
                }
                if (bpAttr != null) {
                    am.setPreferredMixerAttributes(platAttrs, targetDevice, bpAttr)
                } else {
                    false
                }
            }.getOrDefault(false)
            HiFiEngineStateStore.update { it.copy(hardwareBitPerfectEngaged = engaged) }
        } else {
            if (targetDevice != null) {
                runCatching { am.clearPreferredMixerAttributes(platAttrs, targetDevice) }
            }
            HiFiEngineStateStore.update { it.copy(hardwareBitPerfectEngaged = false) }
        }
    }

    private fun rebindActiveTrackDevice() {
        val am = audioManagerRef ?: return
        val track = activeTrackRef?.get() ?: return
        val target = resolveTargetPlatformDevice(am)
        runCatching {
            track.setPreferredDevice(target)
        }
        applyPlatformBitPerfectRouting()
    }

    @OptIn(UnstableApi::class)
    val directAudioTrackProvider = object : DefaultAudioSink.AudioTrackProvider {
        override fun getAudioTrack(
            audioTrackConfig: AudioSink.AudioTrackConfig,
            audioAttributes: AudioAttributes,
            audioSessionId: Int,
            context: Context?
        ): PlatformAudioTrack {
            context?.let { ensureInitialized(it) }

            val track = DefaultAudioSink.AudioTrackProvider.DEFAULT.getAudioTrack(
                audioTrackConfig,
                audioAttributes,
                audioSessionId,
                context
            )

            audioManagerRef?.let { am ->
                val targetDevice = resolveTargetPlatformDevice(am)
                if (targetDevice != null) {
                    runCatching { track.setPreferredDevice(targetDevice) }
                }
            }
            activeTrackRef = WeakReference(track)
            applyPlatformBitPerfectRouting()

            val encLabel = when (audioTrackConfig.encoding) {
                AudioFormat.ENCODING_PCM_FLOAT -> "32-bit IEEE Float"
                AudioFormat.ENCODING_PCM_32BIT -> "32-bit Hi-Res PCM"
                AudioFormat.ENCODING_PCM_24BIT_PACKED -> "24-bit Packed PCM"
                AudioFormat.ENCODING_PCM_16BIT -> "16-bit Linear PCM"
                else -> if (audioTrackConfig.offload) "Direct Bitstream Offload" else "Direct PCM"
            }
            val bytesPerSample = when (audioTrackConfig.encoding) {
                AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4
                AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
                else -> 2
            }
            val channelCount = Integer.bitCount(audioTrackConfig.channelConfig).coerceAtLeast(1)
            val frameSize = (bytesPerSample * channelCount).coerceAtLeast(1)
            val bufferMs = if (audioTrackConfig.sampleRate > 0) {
                ((audioTrackConfig.bufferSize.toLong() * 1000L) / (audioTrackConfig.sampleRate.toLong() * frameSize)).toInt()
            } else 0

            HiFiEngineStateStore.update {
                it.copy(
                    activeStreamSampleRateHz = audioTrackConfig.sampleRate,
                    activeStreamEncoding = encLabel,
                    activeBufferMs = bufferMs,
                    hardwareOffloadEngaged = audioTrackConfig.offload
                )
            }

            return track
        }
    }
}
