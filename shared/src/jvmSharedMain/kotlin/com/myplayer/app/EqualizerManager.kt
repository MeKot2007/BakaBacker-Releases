package com.myplayer.app

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

enum class EqPreset(
    val title: String,
    val curveDb: List<Float>,
    val defaultBass: Int = 0,
    val defaultWidth: Int = 0,
    val defaultClarity: Int = 0
) {
    FLAT("Стандарт", listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), 0, 0, 0),
    VOCALOID("Vocaloid", listOf(1.5f, 2.0f, 0.5f, -0.5f, 0.5f, 2.0f, 3.2f, 4.0f, 3.5f, 2.5f), 160, 220, 340),
    BASS("Глубокий бас", listOf(5.8f, 5.0f, 3.0f, 0.8f, -0.8f, 0.0f, 0.8f, 1.5f, 2.0f, 1.5f), 620, 120, 140),
    VOCAL("Чистый вокал", listOf(-2.0f, -1.0f, 0.0f, 1.2f, 2.5f, 3.8f, 4.2f, 3.0f, 1.5f, 0.8f), 0, 180, 400),
    ROCK("Рок / Метал", listOf(3.5f, 2.8f, 1.5f, -0.8f, -1.5f, 0.5f, 2.2f, 3.5f, 4.2f, 3.2f), 260, 200, 280),
    POP("Поп / Попса", listOf(1.8f, 2.5f, 1.8f, 0.5f, -0.5f, 1.2f, 2.5f, 2.2f, 1.8f, 1.2f), 200, 180, 220),
    ELECTRONIC("Электро / EDM", listOf(5.0f, 4.5f, 2.0f, -0.5f, -1.5f, 0.8f, 2.0f, 3.8f, 4.8f, 4.2f), 480, 340, 360),
    CLASSICAL("Классика", listOf(2.2f, 1.8f, 1.0f, 0.5f, 0.0f, 0.5f, 1.5f, 2.5f, 3.2f, 3.5f), 80, 320, 280),
    WARM("Тёплый аналог", listOf(3.2f, 3.0f, 2.2f, 1.2f, 0.4f, -0.5f, -1.2f, -1.8f, -2.2f, -2.5f), 280, 150, 0),
    NIGHT("Ночной режим", listOf(2.4f, 2.0f, 1.2f, 0.5f, 0.8f, 1.5f, 1.8f, 1.2f, 0.5f, 0.0f), 180, 80, 140),
    STAGE_3D("Концерт 3D", listOf(2.8f, 2.2f, 1.0f, 0.0f, 0.5f, 1.5f, 2.4f, 3.2f, 3.6f, 3.0f), 240, 740, 380),
    CUSTOM("Свой", listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), 0, 0, 0)
}

data class EqBand(val index: Int, val centerFreqHz: Int, val levelMb: Int)

data class EqualizerState(
    val enabled: Boolean = false,
    val bypassPreview: Boolean = false,
    val preset: EqPreset = EqPreset.FLAT,
    val minLevelMb: Int = -1200,
    val maxLevelMb: Int = 1200,
    val bands: List<EqBand> = defaultBands(),
    val preampMb: Int = 0,
    val autoHeadroom: Boolean = true,
    val autoHeadroomDb: Float = 0f,
    val bassBoostStrength: Int = 0,
    val stereoWidthStrength: Int = 0,
    val clarityStrength: Int = 0,
    val balancePercent: Int = 0
) {
    fun toDspConfig(): StudioDspConfig = StudioDspConfig(
        enabled = enabled && !bypassPreview,
        bandGainsDb = FloatArray(STUDIO_EQ_FREQUENCIES_HZ.size) { i ->
            (bands.getOrNull(i)?.levelMb ?: 0) / 100f
        },
        preampDb = preampMb / 100f,
        autoHeadroom = autoHeadroom,
        bassBoostStrength = bassBoostStrength,
        stereoWidthStrength = stereoWidthStrength,
        clarityStrength = clarityStrength,
        balance = balancePercent / 100f
    )

    companion object {
        fun defaultBands(): List<EqBand> = STUDIO_EQ_FREQUENCIES_HZ.mapIndexed { idx, freq ->
            EqBand(index = idx, centerFreqHz = freq, levelMb = 0)
        }
    }
}

object EqualizerManager {
    private const val PREFS_NAME = "baka_backer_eq_prefs"
    private const val KEY_ENABLED = "eq_enabled"
    private const val KEY_PRESET = "eq_preset"
    private const val KEY_BANDS = "eq_bands"
    private const val KEY_BASS = "eq_bass"
    private const val KEY_PREAMP = "eq_preamp_mb"
    private const val KEY_AUTO_HEADROOM = "eq_auto_headroom"
    private const val KEY_STEREO_WIDTH = "eq_stereo_width"
    private const val KEY_CLARITY = "eq_clarity"
    private const val KEY_BALANCE = "eq_balance"

    // Приёмники DSP-конфигурации: на Android это media3-процессор эквалайзера (DspEngineConnector
    // в :app), на Desktop — аудиодвижок. Сам менеджер знает только StudioDspConfig.
    fun interface DspSink {
        fun onDspConfig(config: StudioDspConfig)
    }

    private val dspSinks = CopyOnWriteArrayList<DspSink>()

    fun addDspSink(sink: DspSink) {
        dspSinks += sink
        sink.onDspConfig(_state.value.toDspConfig())
    }

    fun removeDspSink(sink: DspSink) {
        dspSinks -= sink
    }

    private val _state = MutableStateFlow(EqualizerState())
    val state: StateFlow<EqualizerState> = _state.asStateFlow()

    private var prefsLoaded = false

    @Synchronized
    fun ensureInitialized(context: Context) {
        if (prefsLoaded) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean(KEY_ENABLED, false)
        val preset = EqPreset.entries.firstOrNull { it.name == prefs.getString(KEY_PRESET, null) } ?: EqPreset.FLAT
        val bass = prefs.getInt(KEY_BASS, 0).coerceIn(0, 1000)
        val preamp = prefs.getInt(KEY_PREAMP, 0).coerceIn(-1200, 600)
        val autoHeadroom = prefs.getBoolean(KEY_AUTO_HEADROOM, true)
        val stereoWidth = prefs.getInt(KEY_STEREO_WIDTH, 0).coerceIn(0, 1000)
        val clarity = prefs.getInt(KEY_CLARITY, 0).coerceIn(0, 1000)
        val balance = prefs.getInt(KEY_BALANCE, 0).coerceIn(-100, 100)

        val savedLevels = prefs.getString(KEY_BANDS, null)
            ?.split(",")?.mapNotNull { it.trim().toIntOrNull() } ?: emptyList()

        // Миграция: если сохранена старая 5-полосная конфигурация, применяем соответствующую новую 10-полосную кривую пресета
        val bands = if (savedLevels.size == STUDIO_EQ_FREQUENCIES_HZ.size) {
            EqualizerState.defaultBands().mapIndexed { idx, band ->
                band.copy(levelMb = savedLevels[idx].coerceIn(-1200, 1200))
            }
        } else if (preset != EqPreset.CUSTOM) {
            EqualizerState.defaultBands().mapIndexed { idx, band ->
                val db = preset.curveDb.getOrElse(idx) { 0f }
                band.copy(levelMb = (db * 100f).roundToInt().coerceIn(-1200, 1200))
            }
        } else {
            EqualizerState.defaultBands()
        }

        val initial = EqualizerState(
            enabled = enabled,
            bypassPreview = false,
            preset = preset,
            bands = bands,
            preampMb = preamp,
            autoHeadroom = autoHeadroom,
            bassBoostStrength = bass,
            stereoWidthStrength = stereoWidth,
            clarityStrength = clarity,
            balancePercent = balance
        )
        _state.value = initial.withUpdatedHeadroom()
        prefsLoaded = true
        pushToDsp()
    }

    @Synchronized
    fun setEnabled(context: Context, enabled: Boolean) {
        ensureInitialized(context)
        _state.update { it.copy(enabled = enabled, bypassPreview = false).withUpdatedHeadroom() }
        savePrefs(context)
        pushToDsp()
    }

    @Synchronized
    fun setBypassPreview(context: Context, bypass: Boolean) {
        ensureInitialized(context)
        _state.update { it.copy(bypassPreview = bypass && it.enabled).withUpdatedHeadroom() }
        pushToDsp()
    }

    @Synchronized
    fun selectPreset(context: Context, preset: EqPreset) {
        ensureInitialized(context)
        if (preset == EqPreset.CUSTOM) {
            _state.update { it.copy(preset = EqPreset.CUSTOM, enabled = true, bypassPreview = false).withUpdatedHeadroom() }
            savePrefs(context)
            pushToDsp()
            return
        }
        val st = _state.value
        val newBands = st.bands.mapIndexed { idx, band ->
            val db = preset.curveDb.getOrElse(idx) { 0f }
            band.copy(levelMb = (db * 100f).roundToInt().coerceIn(st.minLevelMb, st.maxLevelMb))
        }
        _state.update {
            it.copy(
                enabled = true,
                bypassPreview = false,
                preset = preset,
                bands = newBands,
                bassBoostStrength = preset.defaultBass,
                stereoWidthStrength = preset.defaultWidth,
                clarityStrength = preset.defaultClarity
            ).withUpdatedHeadroom()
        }
        savePrefs(context)
        pushToDsp()
    }

    @Synchronized
    fun setBandLevel(context: Context, bandIndex: Int, levelMb: Int) {
        ensureInitialized(context)
        val st = _state.value
        val clamped = levelMb.coerceIn(st.minLevelMb, st.maxLevelMb)
        _state.update {
            it.copy(
                enabled = true,
                bypassPreview = false,
                preset = EqPreset.CUSTOM,
                bands = st.bands.map { b -> if (b.index == bandIndex) b.copy(levelMb = clamped) else b }
            ).withUpdatedHeadroom()
        }
        savePrefs(context)
        pushToDsp()
    }

    @Synchronized
    fun setPreampMb(context: Context, preampMb: Int) {
        ensureInitialized(context)
        _state.update {
            it.copy(
                enabled = true,
                bypassPreview = false,
                preampMb = preampMb.coerceIn(-1200, 600)
            ).withUpdatedHeadroom()
        }
        savePrefs(context)
        pushToDsp()
    }

    @Synchronized
    fun setAutoHeadroom(context: Context, autoHeadroom: Boolean) {
        ensureInitialized(context)
        _state.update {
            it.copy(autoHeadroom = autoHeadroom).withUpdatedHeadroom()
        }
        savePrefs(context)
        pushToDsp()
    }

    @Synchronized
    fun setBassBoost(context: Context, strength: Int) {
        ensureInitialized(context)
        _state.update {
            it.copy(
                enabled = true,
                bypassPreview = false,
                bassBoostStrength = strength.coerceIn(0, 1000)
            ).withUpdatedHeadroom()
        }
        savePrefs(context)
        pushToDsp()
    }

    @Synchronized
    fun setStereoWidth(context: Context, strength: Int) {
        ensureInitialized(context)
        _state.update {
            it.copy(
                enabled = true,
                bypassPreview = false,
                stereoWidthStrength = strength.coerceIn(0, 1000)
            ).withUpdatedHeadroom()
        }
        savePrefs(context)
        pushToDsp()
    }

    @Synchronized
    fun setClarity(context: Context, strength: Int) {
        ensureInitialized(context)
        _state.update {
            it.copy(
                enabled = true,
                bypassPreview = false,
                clarityStrength = strength.coerceIn(0, 1000)
            ).withUpdatedHeadroom()
        }
        savePrefs(context)
        pushToDsp()
    }

    @Synchronized
    fun setBalancePercent(context: Context, balancePercent: Int) {
        ensureInitialized(context)
        _state.update {
            it.copy(
                enabled = true,
                bypassPreview = false,
                balancePercent = balancePercent.coerceIn(-100, 100)
            ).withUpdatedHeadroom()
        }
        savePrefs(context)
        pushToDsp()
    }

    @Synchronized
    fun reset(context: Context) {
        ensureInitialized(context)
        val st = _state.value
        _state.update {
            it.copy(
                preset = EqPreset.FLAT,
                bypassPreview = false,
                bands = st.bands.map { b -> b.copy(levelMb = 0) },
                preampMb = 0,
                autoHeadroom = true,
                bassBoostStrength = 0,
                stereoWidthStrength = 0,
                clarityStrength = 0,
                balancePercent = 0
            ).withUpdatedHeadroom()
        }
        savePrefs(context)
        pushToDsp()
    }

    private fun EqualizerState.withUpdatedHeadroom(): EqualizerState {
        val h = StudioDspCore.computeAutoHeadroomDb(
            toDspConfig().copy(enabled = enabled)
        )
        return copy(autoHeadroomDb = h)
    }

    private fun pushToDsp() {
        val config = _state.value.toDspConfig()
        for (sink in dspSinks) sink.onDspConfig(config)
    }

    private fun savePrefs(context: Context) {
        val st = _state.value
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, st.enabled)
            .putString(KEY_PRESET, st.preset.name)
            .putString(KEY_BANDS, st.bands.joinToString(",") { it.levelMb.toString() })
            .putInt(KEY_BASS, st.bassBoostStrength)
            .putInt(KEY_PREAMP, st.preampMb)
            .putBoolean(KEY_AUTO_HEADROOM, st.autoHeadroom)
            .putInt(KEY_STEREO_WIDTH, st.stereoWidthStrength)
            .putInt(KEY_CLARITY, st.clarityStrength)
            .putInt(KEY_BALANCE, st.balancePercent)
            .apply()
    }
}

@Composable
fun EqualizerDialog(
    eqState: EqualizerState,
    onToggleEnabled: (Boolean) -> Unit,
    onBypassPreviewChange: (Boolean) -> Unit,
    onSelectPreset: (EqPreset) -> Unit,
    onBandChange: (Int, Int) -> Unit,
    onPreampChange: (Int) -> Unit,
    onAutoHeadroomChange: (Boolean) -> Unit,
    onBassBoostChange: (Int) -> Unit,
    onStereoWidthChange: (Int) -> Unit,
    onClarityChange: (Int) -> Unit,
    onBalanceChange: (Int) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    onOpenHiFiDriver: (() -> Unit)? = null
) {
    val activeAudio = eqState.enabled && !eqState.bypassPreview
    val adaptive = LocalAdaptiveLayout.current
    // На планшете эквалайзер раскладывается в две колонки: АЧХ и полосы частот слева,
    // пресеты и крутилки DSP справа. На телефоне вёрстка не меняется.
    val twoPane = adaptive.useTwoPane

    val handleDismiss = {
        if (eqState.bypassPreview) onBypassPreviewChange(false)
        onDismiss()
    }

    val titleContent: @Composable () -> Unit = {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Rounded.Equalizer, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Column {
                Text(
                    text = "Эквалайзер",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (activeAudio) "64-bit DSP активен" else if (eqState.enabled) "Режим A: Оригинал" else "64-bit DSP • выкл",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (activeAudio) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (eqState.enabled) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (eqState.bypassPreview) MaterialTheme.colorScheme.errorContainer
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .clickable { onBypassPreviewChange(!eqState.bypassPreview) }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (eqState.bypassPreview) "A: Сток" else "A/B",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (eqState.bypassPreview) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(Modifier.width(6.dp))
            }
            Switch(checked = eqState.enabled, onCheckedChange = onToggleEnabled)
        }
    }
    }
    val hifiContent: @Composable () -> Unit = {
        if (onOpenHiFiDriver != null) {
            HiFiCompactStatusCard(onOpenDriverDialog = onOpenHiFiDriver)
            Spacer(Modifier.height(10.dp))
        }
    }
    val presetsContent: @Composable () -> Unit = {
        // Пресеты (12 студийных профилей)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            EqPreset.entries.forEach { preset ->
                val selected = eqState.preset == preset && eqState.enabled
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .clickable { onSelectPreset(preset) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = preset.title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

    }
    val graphContent: @Composable () -> Unit = {
        // Интерактивный график АЧХ в реальном времени (20 Hz .. 20 kHz)
        FrequencyResponseGraph(
            eqState = eqState,
            activeAudio = activeAudio
        )

    }
    val bandsContent: @Composable () -> Unit = {
        // 10 вертикальных ползунков полос EQ (31 Гц .. 16 кГц)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            eqState.bands.forEach { band ->
                VerticalBandFader(
                    band = band,
                    minLevelMb = eqState.minLevelMb,
                    maxLevelMb = eqState.maxLevelMb,
                    enabled = eqState.enabled,
                    activeAudio = activeAudio,
                    onChange = { level -> onBandChange(band.index, level) }
                )
            }
        }

    }
    val dspContent: @Composable () -> Unit = {
        // Блок студийного мастеринга: Preamp, Auto-Headroom, Bass, Stereo, Air, Balance
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                val preampDb = eqState.preampMb / 100f
                val preampText = formatDbSigned(preampDb)
                StudioSliderRow(
                    title = "Предусиление (Preamp)",
                    valueText = preampText,
                    value = eqState.preampMb.toFloat(),
                    valueRange = -1200f..600f,
                    enabled = eqState.enabled,
                    activeAudio = activeAudio,
                    onValueChange = { onPreampChange((it / 50f).roundToInt() * 50) },
                    onResetLabelClick = { onPreampChange(0) }
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = if (eqState.autoHeadroom) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Column {
                            Text(
                                text = "Защита от перегруза",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            val hrText = if (eqState.autoHeadroom) {
                                if (eqState.autoHeadroomDb < -0.05f) {
                                    String.format(Locale.US, "Авто-запас %.1f dB + лимитер", eqState.autoHeadroomDb)
                                } else {
                                    "Лимитер -0.3 dBFS активен"
                                }
                            } else {
                                "Авто-запас выкл • лимитер активен"
                            }
                            Text(
                                text = hrText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = eqState.autoHeadroom,
                        onCheckedChange = onAutoHeadroomChange
                    )
                }

                StudioSliderRow(
                    title = "Чистый саб-бас (82 Гц)",
                    valueText = "${eqState.bassBoostStrength / 10}%",
                    value = eqState.bassBoostStrength.toFloat(),
                    valueRange = 0f..1000f,
                    enabled = eqState.enabled,
                    activeAudio = activeAudio,
                    onValueChange = { onBassBoostChange(it.roundToInt()) },
                    onResetLabelClick = { onBassBoostChange(0) }
                )

                StudioSliderRow(
                    title = "Стерео-сцена (>180 Гц)",
                    valueText = "${eqState.stereoWidthStrength / 10}%",
                    value = eqState.stereoWidthStrength.toFloat(),
                    valueRange = 0f..1000f,
                    enabled = eqState.enabled,
                    activeAudio = activeAudio,
                    onValueChange = { onStereoWidthChange(it.roundToInt()) },
                    onResetLabelClick = { onStereoWidthChange(0) }
                )

                StudioSliderRow(
                    title = "Воздух и детальность",
                    valueText = "${eqState.clarityStrength / 10}%",
                    value = eqState.clarityStrength.toFloat(),
                    valueRange = 0f..1000f,
                    enabled = eqState.enabled,
                    activeAudio = activeAudio,
                    onValueChange = { onClarityChange(it.roundToInt()) },
                    onResetLabelClick = { onClarityChange(0) }
                )

                val balText = when {
                    eqState.balancePercent < 0 -> "L ${-eqState.balancePercent}%"
                    eqState.balancePercent > 0 -> "R ${eqState.balancePercent}%"
                    else -> "Центр"
                }
                StudioSliderRow(
                    title = "Баланс L / R",
                    valueText = balText,
                    value = eqState.balancePercent.toFloat(),
                    valueRange = -100f..100f,
                    enabled = eqState.enabled,
                    activeAudio = activeAudio,
                    onValueChange = {
                        val r = it.roundToInt()
                        onBalanceChange(if (abs(r) <= 3) 0 else r)
                    },
                    onResetLabelClick = { onBalanceChange(0) }
                )
            }
        }
    }
    val dismissButtonContent: @Composable () -> Unit = {
        TextButton(onClick = onReset) { Text("Сбросить") }
    }
    val confirmButtonContent: @Composable () -> Unit = {
        Button(
            onClick = {
                if (eqState.bypassPreview) onBypassPreviewChange(false)
                onDismiss()
            }
        ) {
            Text("Готово")
        }
    }

    if (twoPane) {
        AdaptiveWideDialog(onDismissRequest = handleDismiss, maxWidth = 880.dp) {
            titleContent()
            Spacer(Modifier.height(16.dp))
            // Прокрутка на всякий случай: на низком альбоме колонки могут не поместиться по высоте
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Левая колонка: график АЧХ и 10 вертикальных ползунков полос EQ
                    Column(modifier = Modifier.weight(1f)) {
                        graphContent()
                        Spacer(Modifier.height(10.dp))
                        bandsContent()
                    }
                    // Правая колонка: Hi-Fi драйвер, пресеты и блок студийного мастеринга
                    Column(modifier = Modifier.weight(1f)) {
                        hifiContent()
                        presetsContent()
                        Spacer(Modifier.height(10.dp))
                        dspContent()
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                dismissButtonContent()
                confirmButtonContent()
            }
        }
    } else {
        AlertDialog(
            onDismissRequest = handleDismiss,
            title = { titleContent() },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    hifiContent()
                    presetsContent()

                    Spacer(Modifier.height(10.dp))

                    graphContent()

                    Spacer(Modifier.height(10.dp))

                    bandsContent()

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    dspContent()
                }
            },
            dismissButton = { dismissButtonContent() },
            confirmButton = { confirmButtonContent() }
        )
    }
}

@Composable
private fun FrequencyResponseGraph(
    eqState: EqualizerState,
    activeAudio: Boolean
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val outlineColor = MaterialTheme.colorScheme.onSurfaceVariant

    val minFreq = 20.0
    val maxFreq = 20000.0
    val logRange = remember { ln(maxFreq / minFreq) }
    val probeFreqs = remember {
        DoubleArray(64) { i ->
            minFreq * (maxFreq / minFreq).pow(i.toDouble() / 63.0)
        }
    }
    val dspConfigForCurve = remember(eqState) {
        eqState.toDspConfig().copy(enabled = true)
    }
    val responseDb = remember(dspConfigForCurve) {
        StudioDspCore.computeResponseCurveDb(dspConfigForCurve, probeFreqs)
    }
    val bandDotsDb = remember(dspConfigForCurve) {
        val bandFreqs = DoubleArray(STUDIO_EQ_FREQUENCIES_HZ.size) { STUDIO_EQ_FREQUENCIES_HZ[it].toDouble() }
        StudioDspCore.computeResponseCurveDb(dspConfigForCurve, bandFreqs)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(114.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(surfaceVariant.copy(alpha = 0.45f))
            .border(1.dp, outlineColor.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(98.dp)) {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val topPad = 6f
            val bottomPad = 14f
            val plotH = (h - topPad - bottomPad).coerceAtLeast(10f)

            fun dbToY(db: Float): Float {
                val clamped = db.coerceIn(-14f, 14f)
                val norm = (14f - clamped) / 28f
                return topPad + norm * plotH
            }

            fun freqToX(freqHz: Double): Float {
                val norm = (ln(freqHz.coerceIn(minFreq, maxFreq) / minFreq) / logRange).toFloat()
                return norm.coerceIn(0f, 1f) * w
            }

            // Горизонтальная сетка дБ
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
            for (dbTick in intArrayOf(12, 6, 0, -6, -12)) {
                val y = dbToY(dbTick.toFloat())
                drawLine(
                    color = outlineColor.copy(alpha = if (dbTick == 0) 0.38f else 0.16f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = if (dbTick == 0) 1.5f else 1f,
                    pathEffect = if (dbTick == 0) null else dashEffect
                )
            }

            // Вертикальная логарифмическая сетка частот
            for (fTick in doubleArrayOf(31.0, 125.0, 500.0, 2000.0, 8000.0, 16000.0)) {
                val x = freqToX(fTick)
                drawLine(
                    color = outlineColor.copy(alpha = 0.14f),
                    start = Offset(x, topPad),
                    end = Offset(x, topPad + plotH),
                    strokeWidth = 1f
                )
            }

            val lineCol = if (activeAudio) primaryColor else outlineColor.copy(alpha = 0.55f)
            val curvePath = Path()
            val fillPath = Path()
            val zeroY = dbToY(0f)

            for (i in probeFreqs.indices) {
                val px = freqToX(probeFreqs[i])
                val py = if (eqState.enabled) dbToY(responseDb[i]) else zeroY
                if (i == 0) {
                    curvePath.moveTo(px, py)
                    fillPath.moveTo(px, zeroY)
                    fillPath.lineTo(px, py)
                } else {
                    curvePath.lineTo(px, py)
                    fillPath.lineTo(px, py)
                }
            }
            fillPath.lineTo(w, zeroY)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(lineCol.copy(alpha = 0.34f), lineCol.copy(alpha = 0.04f)),
                    startY = topPad,
                    endY = topPad + plotH
                )
            )
            drawPath(
                path = curvePath,
                color = lineCol,
                style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Точки 10 опорных частот EQ
            if (eqState.enabled) {
                for (b in STUDIO_EQ_FREQUENCIES_HZ.indices) {
                    val bx = freqToX(STUDIO_EQ_FREQUENCIES_HZ[b].toDouble())
                    val by = dbToY(bandDotsDb[b])
                    drawCircle(color = lineCol, radius = 4.2f, center = Offset(bx, by))
                    drawCircle(color = Color.White.copy(alpha = if (activeAudio) 0.9f else 0.4f), radius = 1.9f, center = Offset(bx, by))
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("31 Гц", "125 Гц", "500 Гц", "2 кГц", "8 кГц", "16 кГц").forEach { lbl ->
                Text(
                    text = lbl,
                    fontSize = 9.sp,
                    color = outlineColor.copy(alpha = 0.78f)
                )
            }
        }
    }
}

@Composable
private fun VerticalBandFader(
    band: EqBand,
    minLevelMb: Int,
    maxLevelMb: Int,
    enabled: Boolean,
    activeAudio: Boolean,
    onChange: (Int) -> Unit
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackBg = MaterialTheme.colorScheme.surfaceVariant
    val thumbBorder = MaterialTheme.colorScheme.surface
    val textMuted = MaterialTheme.colorScheme.onSurfaceVariant

    val db = band.levelMb / 100f
    val dbText = when {
        abs(db) < 0.05f -> "0.0"
        db > 0f -> String.format(Locale.US, "+%.1f", db)
        else -> String.format(Locale.US, "%.1f", db)
    }
    val freqLabel = when {
        band.centerFreqHz >= 1000 -> "${band.centerFreqHz / 1000}k"
        else -> "${band.centerFreqHz}"
    }

    val latestOnChange by rememberUpdatedState(onChange)
    val latestEnabled by rememberUpdatedState(enabled)

    fun yToLevelMb(y: Float, heightPx: Float): Int {
        val pad = 12f
        val usable = (heightPx - pad * 2f).coerceAtLeast(1f)
        val fracFromTop = ((y - pad) / usable).coerceIn(0f, 1f)
        val raw = maxLevelMb - fracFromTop * (maxLevelMb - minLevelMb)
        // Шаг 0.5 дБ (50 mB) и мягкое прилипание к 0 dB
        val stepped = ((raw / 50f).roundToInt() * 50).coerceIn(minLevelMb, maxLevelMb)
        return if (abs(stepped) <= 35) 0 else stepped
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(46.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(trackBg.copy(alpha = 0.28f))
            .padding(vertical = 6.dp)
    ) {
        Text(
            text = dbText,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = if (abs(db) >= 0.05f && enabled) FontWeight.Bold else FontWeight.Normal,
            color = if (activeAudio && abs(db) >= 0.05f) primaryColor else textMuted
        )

        Box(
            modifier = Modifier
                .width(40.dp)
                .height(142.dp)
                .pointerInput(band.index, minLevelMb, maxLevelMb) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (!latestEnabled) return@detectTapGestures
                            latestOnChange(0)
                        },
                        onTap = { pos ->
                            if (!latestEnabled) return@detectTapGestures
                            latestOnChange(yToLevelMb(pos.y, size.height.toFloat()))
                        }
                    )
                }
                .pointerInput(band.index, minLevelMb, maxLevelMb) {
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            if (!latestEnabled) return@detectVerticalDragGestures
                            latestOnChange(yToLevelMb(startOffset.y, size.height.toFloat()))
                        },
                        onVerticalDrag = { change, _ ->
                            if (!latestEnabled) return@detectVerticalDragGestures
                            change.consume()
                            latestOnChange(yToLevelMb(change.position.y, size.height.toFloat()))
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(142.dp)) {
                val pad = 12f
                val usable = (size.height - pad * 2f).coerceAtLeast(1f)
                val cx = size.width * 0.5f
                val zeroNorm = (maxLevelMb.toFloat() / (maxLevelMb - minLevelMb).toFloat()).coerceIn(0f, 1f)
                val zeroY = pad + zeroNorm * usable

                val valNorm = ((maxLevelMb - band.levelMb).toFloat() / (maxLevelMb - minLevelMb).toFloat()).coerceIn(0f, 1f)
                val thumbY = pad + valNorm * usable

                val activeCol = if (activeAudio) primaryColor else textMuted.copy(alpha = 0.5f)
                val railW = 5.dp.toPx()

                // Базовая дорожка
                drawRoundRect(
                    color = trackBg.copy(alpha = 0.9f),
                    topLeft = Offset(cx - railW * 0.5f, pad),
                    size = Size(railW, usable),
                    cornerRadius = CornerRadius(railW, railW)
                )

                // Риска 0 дБ
                drawLine(
                    color = textMuted.copy(alpha = 0.45f),
                    start = Offset(cx - 8.dp.toPx(), zeroY),
                    end = Offset(cx + 8.dp.toPx(), zeroY),
                    strokeWidth = 1.5f
                )

                // Активная шкала от центра 0 dB до ползунка
                val fillTop = minOf(zeroY, thumbY)
                val fillH = abs(thumbY - zeroY)
                if (fillH > 1f) {
                    drawRoundRect(
                        color = activeCol.copy(alpha = if (enabled) 0.92f else 0.4f),
                        topLeft = Offset(cx - railW * 0.5f, fillTop),
                        size = Size(railW, fillH),
                        cornerRadius = CornerRadius(railW, railW)
                    )
                }

                // Ползунок
                val thumbR = 7.dp.toPx()
                if (activeAudio) {
                    drawCircle(color = activeCol.copy(alpha = 0.25f), radius = thumbR * 1.45f, center = Offset(cx, thumbY))
                }
                drawCircle(color = thumbBorder, radius = thumbR, center = Offset(cx, thumbY))
                drawCircle(color = activeCol, radius = thumbR * 0.78f, center = Offset(cx, thumbY))
            }
        }

        Text(
            text = freqLabel,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun StudioSliderRow(
    title: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    activeAudio: Boolean,
    onValueChange: (Float) -> Unit,
    onResetLabelClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            color = if (activeAudio) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(enabled = enabled, onClick = onResetLabelClick)
                .padding(horizontal = 4.dp, vertical = 2.dp)
        )
    }
    Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = valueRange,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth()
    )
}

private fun formatDbSigned(db: Float): String = when {
    abs(db) < 0.05f -> "0.0 dB"
    db > 0f -> String.format(Locale.US, "+%.1f dB", db)
    else -> String.format(Locale.US, "%.1f dB", db)
}
