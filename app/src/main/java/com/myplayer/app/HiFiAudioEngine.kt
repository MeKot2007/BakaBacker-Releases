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
import androidx.compose.material.icons.rounded.Headphones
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.lang.ref.WeakReference
import java.util.Locale

enum class HiFiDriverMode(
    val title: String,
    val shortBadge: String,
    val description: String
) {
    AUTO_HIRES_DSP(
        title = "Hi-Res 32-bit Float + 64-bit DSP",
        shortBadge = "HI-RES FLOAT32",
        description = "Прямой 32-bit IEEE Float тракт (до 384 кГц) в обход 16-битного лимита + студийный 64-bit DSP"
    ),
    BIT_PERFECT_DAC(
        title = "Bit-Perfect Direct (Обход микшера)",
        shortBadge = "BIT-PERFECT DAC",
        description = "Прямая побитовая передача PCM напрямую во внешний USB-ЦАП в обход системного микшера, ресемплера и DSP"
    ),
    LOW_LATENCY_DIRECT(
        title = "Direct Fast-Path (Low-Jitter)",
        shortBadge = "DIRECT FAST",
        description = "Низкоуровневый скоростной аудиотракт с уменьшенным буфером и прямым аппаратным роутингом на ЦАП"
    ),
    HARDWARE_OFFLOAD(
        title = "Hardware Audio Offload",
        shortBadge = "HW OFFLOAD",
        description = "Аппаратный вывод напрямую через выделенный аудиопроцессор устройства с минимальной нагрузкой на CPU"
    )
}

enum class DacConnectionKind(val label: String, val priority: Int) {
    USB_DAC("Внешний USB-ЦАП", 4),
    WIRED_HIFI("Проводной Hi-Fi / Линейный", 3),
    DIGITAL_HDMI("Цифровой HDMI / SPDIF", 2),
    BLUETOOTH_HIRES("Bluetooth Аудио", 1),
    INTERNAL_SPEAKER("Встроенный ЦАП", 0)
}

data class ConnectedAudioDevice(
    val id: Int,
    val name: String,
    val kind: DacConnectionKind,
    val maxSampleRateHz: Int,
    val supportsFloat32: Boolean,
    val supportsHighBitDepth: Boolean,
    val supportsBitPerfectMixer: Boolean
) {
    val capabilitySummary: String
        get() {
            val srText = when {
                maxSampleRateHz >= 1000 && maxSampleRateHz % 1000 == 0 -> "до ${maxSampleRateHz / 1000} kHz"
                maxSampleRateHz > 0 -> String.format(Locale.US, "до %.1f kHz", maxSampleRateHz / 1000.0)
                else -> "Native SR"
            }
            val depthText = when {
                supportsFloat32 -> "32-bit Float"
                supportsHighBitDepth -> "24/32-bit PCM"
                else -> "16/24-bit PCM"
            }
            val bpText = if (supportsBitPerfectMixer) " • Bit-Perfect USB" else ""
            return "$depthText • $srText$bpText"
        }
}

data class HiFiEngineState(
    val driverMode: HiFiDriverMode = HiFiDriverMode.AUTO_HIRES_DSP,
    val pinnedDeviceId: Int? = null,
    val outputDevices: List<ConnectedAudioDevice> = emptyList(),
    val activeDevice: ConnectedAudioDevice? = null,
    val activeStreamSampleRateHz: Int = 0,
    val activeStreamEncoding: String = "16-bit Linear PCM",
    val activeBufferMs: Int = 0,
    val hardwareBitPerfectEngaged: Boolean = false,
    val hardwareOffloadEngaged: Boolean = false
) {
    val hasExternalUsbDac: Boolean
        get() = outputDevices.any { it.kind == DacConnectionKind.USB_DAC }

    val hasHiFiHardware: Boolean
        get() = outputDevices.any {
            it.kind == DacConnectionKind.USB_DAC || it.kind == DacConnectionKind.WIRED_HIFI
        }

    fun buildBadgeSuffix(): String {
        return when {
            hardwareBitPerfectEngaged -> "BIT-PERFECT"
            driverMode == HiFiDriverMode.BIT_PERFECT_DAC -> "DIRECT DAC"
            activeDevice?.kind == DacConnectionKind.USB_DAC -> "USB-ЦАП"
            driverMode == HiFiDriverMode.HARDWARE_OFFLOAD && hardwareOffloadEngaged -> "HW OFFLOAD"
            driverMode == HiFiDriverMode.LOW_LATENCY_DIRECT -> "DIRECT"
            else -> "64-BIT DSP"
        }
    }
}

object HiFiAudioEngine {
    private const val PREFS_NAME = "baka_backer_hifi_prefs"
    private const val KEY_DRIVER_MODE = "hifi_driver_mode"
    private const val KEY_PINNED_DEVICE_ID = "hifi_pinned_device_id"

    private val _state = MutableStateFlow(HiFiEngineState())
    val state: StateFlow<HiFiEngineState> = _state.asStateFlow()

    @Volatile
    private var initialized = false
    private var audioManagerRef: AudioManager? = null
    private var deviceCallback: AudioDeviceCallback? = null

    @Volatile
    private var activeTrackRef: WeakReference<PlatformAudioTrack>? = null

    @Volatile
    var onDriverReconfigureRequested: (() -> Unit)? = null

    @Synchronized
    fun ensureInitialized(context: Context) {
        if (initialized) return
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedMode = HiFiDriverMode.entries.firstOrNull {
            it.name == prefs.getString(KEY_DRIVER_MODE, null)
        } ?: HiFiDriverMode.AUTO_HIRES_DSP
        val savedPin = prefs.getInt(KEY_PINNED_DEVICE_ID, -1).takeIf { it >= 0 }

        val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        audioManagerRef = am

        _state.update {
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

    fun selectDriverMode(context: Context, mode: HiFiDriverMode) {
        ensureInitialized(context)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_DRIVER_MODE, mode.name)
            .apply()
        _state.update { it.copy(driverMode = mode) }
        syncDspBypass(mode)
        refreshDevicesInternal()
        applyPlatformBitPerfectRouting()
        onDriverReconfigureRequested?.invoke()
    }

    fun selectPinnedDevice(context: Context, deviceId: Int?) {
        ensureInitialized(context)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_PINNED_DEVICE_ID, deviceId ?: -1)
            .apply()
        _state.update { it.copy(pinnedDeviceId = deviceId) }
        refreshDevicesInternal()
        rebindActiveTrackDevice()
    }

    private fun syncDspBypass(mode: HiFiDriverMode) {
        EqualizerManager.dspProcessor.forceBitPerfectBypass = (mode == HiFiDriverMode.BIT_PERFECT_DAC)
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

        val cur = _state.value
        val resolvedActive = cur.pinnedDeviceId?.let { pinId ->
            sorted.firstOrNull { it.id == pinId }
        } ?: sorted.firstOrNull()

        _state.update {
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
        val st = _state.value
        st.pinnedDeviceId?.let { pin ->
            rawDevices.firstOrNull { it.id == pin }?.let { return it }
        }
        return rawDevices.firstOrNull { classifyDeviceType(it.type) == DacConnectionKind.USB_DAC }
    }

    private fun applyPlatformBitPerfectRouting() {
        if (Build.VERSION.SDK_INT < 34) {
            _state.update { it.copy(hardwareBitPerfectEngaged = false) }
            return
        }
        val am = audioManagerRef ?: return
        val platAttrs = PlatformAudioAttributes.Builder()
            .setUsage(PlatformAudioAttributes.USAGE_MEDIA)
            .setContentType(PlatformAudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val st = _state.value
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
            _state.update { it.copy(hardwareBitPerfectEngaged = engaged) }
        } else {
            if (targetDevice != null) {
                runCatching { am.clearPreferredMixerAttributes(platAttrs, targetDevice) }
            }
            _state.update { it.copy(hardwareBitPerfectEngaged = false) }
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

            _state.update {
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

@Composable
fun HiFiCompactStatusCard(
    onOpenDriverDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hifiState by HiFiAudioEngine.state.collectAsState()
    val activeDev = hifiState.activeDevice
    val isUsb = activeDev?.kind == DacConnectionKind.USB_DAC
    val accent = MaterialTheme.colorScheme.primary

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
            width = 1.dp,
            color = if (isUsb || hifiState.driverMode == HiFiDriverMode.BIT_PERFECT_DAC) {
                accent.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpenDriverDialog)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = when (activeDev?.kind) {
                    DacConnectionKind.USB_DAC -> Icons.Rounded.Usb
                    DacConnectionKind.WIRED_HIFI -> Icons.Rounded.Headphones
                    else -> Icons.Rounded.Memory
                },
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeDev?.name ?: "Hi-Fi Direct Драйвер",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val srPart = if (hifiState.activeStreamSampleRateHz > 0) {
                    val sr = hifiState.activeStreamSampleRateHz
                    val srTxt = if (sr % 1000 == 0) "${sr / 1000} kHz" else String.format(Locale.US, "%.1f kHz", sr / 1000.0)
                    "${hifiState.activeStreamEncoding} • $srTxt"
                } else {
                    hifiState.driverMode.title
                }
                Text(
                    text = srPart,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = hifiState.buildBadgeSuffix(),
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@Composable
fun HiFiAudioDriverDialog(
    context: Context,
    trackQualityLabel: String?,
    onDismiss: () -> Unit
) {
    val hifiState by HiFiAudioEngine.state.collectAsState()
    val accent = MaterialTheme.colorScheme.primary
    val activeDev = hifiState.activeDevice

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (hifiState.hasExternalUsbDac) Icons.Rounded.Usb else Icons.Rounded.Memory,
                    contentDescription = null,
                    tint = accent
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("Hi-Fi Тракт и Внешний ЦАП", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(
                        text = if (hifiState.hardwareBitPerfectEngaged) {
                            "Аппаратный Bit-Perfect USB активен"
                        } else {
                            "Прямой аудиодрайвер и 64-bit DSP"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = accent
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF35E08E))
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = activeDev?.name ?: "Встроенный аудиочип",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Text(
                            text = activeDev?.capabilitySummary ?: "32-bit IEEE Float • до 192 kHz",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                        val sourceInfo = trackQualityLabel ?: "Локальный поток"
                        val srInfo = if (hifiState.activeStreamSampleRateHz > 0) {
                            val sr = hifiState.activeStreamSampleRateHz
                            if (sr % 1000 == 0) "${sr / 1000} kHz" else String.format(Locale.US, "%.1f kHz", sr / 1000.0)
                        } else "Native kHz"
                        val dspStage = if (hifiState.driverMode == HiFiDriverMode.BIT_PERFECT_DAC) {
                            "Zero-Copy Bit-Perfect Bypass (DSP отключён)"
                        } else {
                            "64-bit Double Studio DSP → ${hifiState.activeStreamEncoding}"
                        }

                        Text(
                            text = "Источник: $sourceInfo\nТракт: $dspStage\nВыход драйвера: $srInfo" +
                                    (if (hifiState.activeBufferMs > 0) " • буфер ${hifiState.activeBufferMs} мс" else ""),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f)
                        )
                    }
                }

                if (hifiState.outputDevices.isNotEmpty()) {
                    Text(
                        text = "Устройство вывода",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = accent
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val autoSelected = hifiState.pinnedDeviceId == null
                        DeviceChip(
                            label = "Авто (Приоритет ЦАП)",
                            selected = autoSelected,
                            isUsb = false,
                            onClick = { HiFiAudioEngine.selectPinnedDevice(context, null) }
                        )
                        hifiState.outputDevices.forEach { dev ->
                            DeviceChip(
                                label = dev.name,
                                selected = hifiState.pinnedDeviceId == dev.id,
                                isUsb = dev.kind == DacConnectionKind.USB_DAC,
                                onClick = { HiFiAudioEngine.selectPinnedDevice(context, dev.id) }
                            )
                        }
                    }
                }

                Text(
                    text = "Режим аудиодрайвера",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = accent
                )

                HiFiDriverMode.entries.forEach { mode ->
                    val selected = hifiState.driverMode == mode
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) {
                            accent.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)
                        },
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { HiFiAudioEngine.selectDriverMode(context, mode) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) accent else MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = mode.description,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (selected) {
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Готово", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun DeviceChip(
    label: String,
    selected: Boolean,
    isUsb: Boolean,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) accent else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .border(
                width = 1.dp,
                color = if (selected) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                shape = RoundedCornerShape(50)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = when {
                isUsb -> Icons.Rounded.Usb
                label.contains("Проводной") -> Icons.Rounded.Cable
                label.contains("Встроенный") -> Icons.Rounded.Speaker
                else -> Icons.Rounded.GraphicEq
            },
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}