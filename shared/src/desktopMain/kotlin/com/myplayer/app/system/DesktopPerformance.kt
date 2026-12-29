package com.myplayer.app.system

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil.trimDesktopImages
import com.myplayer.app.SettingsRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

internal enum class PerformanceMode(val title: String, val hint: String) {
    NORMAL("Обычный", "Анализ музыки приостанавливается на время игры в плеере"),
    ECONOMY("Экономный", "Анализ идёт реже и останавливается при сворачивании окна"),
    GAMING("Игровой", "Фоновый анализ музыки приостановлен до смены режима")
}

internal data class PerformanceState(
    val mode: PerformanceMode = PerformanceMode.NORMAL,
    val visible: Boolean = true,
    val playingGame: Boolean = false
) {
    val canAnalyze: Boolean get() = !playingGame && mode != PerformanceMode.GAMING &&
        (visible || mode != PerformanceMode.ECONOMY)
}

/** Режимы не меняют частоту, точность, громкость и политику аудиовывода. */
internal object DesktopPerformance {
    private const val KEY = "performance_mode"
    private val current = MutableStateFlow(PerformanceState())
    val state = current.asStateFlow()

    fun load(context: Context, visible: Boolean) {
        val key = DesktopSettings.prefs(context).getString(KEY, null)
        val mode = PerformanceMode.entries.firstOrNull { it.name == key } ?: PerformanceMode.NORMAL
        current.value = PerformanceState(mode, visible)
    }

    fun select(context: Context, mode: PerformanceMode) {
        DesktopSettings.prefs(context).edit().putString(KEY, mode.name).apply()
        current.update { it.copy(mode = mode) }
        trim()
    }

    fun window(visible: Boolean) {
        current.update { it.copy(visible = visible) }
        trim()
    }

    fun arcade(open: Boolean) {
        current.update { it.copy(playingGame = open) }
        trim()
    }

    private fun trim() {
        val value = current.value
        if (!value.visible || value.playingGame || value.mode != PerformanceMode.NORMAL) {
            trimDesktopImages(if (value.mode == PerformanceMode.ECONOMY) 8L shl 20 else 16L shl 20)
        }
    }

    suspend fun awaitAnalysisSlot() {
        if (state.first { it.canAnalyze }.mode == PerformanceMode.ECONOMY) {
            delay(650)
            state.first { it.canAnalyze }
        }
    }
}

@Composable
internal fun PerformanceSettingsEntry() {
    val context = LocalContext.current
    val current by DesktopPerformance.state.collectAsState()
    var expanded by remember { mutableStateOf(false) }
    SettingsRow(
        icon = Icons.Rounded.Speed,
        title = "Производительность",
        subtitle = "Режим «${current.mode.title}»",
        onClick = { expanded = true }
    )
    if (expanded) AlertDialog(
        onDismissRequest = { expanded = false },
        title = { Text("Производительность") },
        text = {
            Column {
                for (mode in PerformanceMode.entries) {
                    SettingsRow(
                        icon = if (current.mode == mode) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        title = mode.title,
                        subtitle = mode.hint,
                        onClick = {
                            DesktopPerformance.select(context, mode)
                            expanded = false
                        }
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { expanded = false }) { Text("Закрыть") } }
    )
}
