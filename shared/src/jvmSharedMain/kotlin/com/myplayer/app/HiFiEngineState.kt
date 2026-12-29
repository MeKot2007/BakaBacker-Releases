package com.myplayer.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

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

/**
 * Состояние Hi-Fi тракта, общее для обеих платформ. Пишет его платформенный движок
 * (на Android — HiFiAudioEngine в :app, на Desktop — десктопный аудиодвижок), читает — UI.
 */
object HiFiEngineStateStore {
    private val _state = MutableStateFlow(HiFiEngineState())
    val state: StateFlow<HiFiEngineState> = _state.asStateFlow()

    fun update(transform: (HiFiEngineState) -> HiFiEngineState) {
        _state.update(transform)
    }
}

@Composable
fun HiFiCompactStatusCard(
    onOpenDriverDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hifiState by HiFiEngineStateStore.state.collectAsState()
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
