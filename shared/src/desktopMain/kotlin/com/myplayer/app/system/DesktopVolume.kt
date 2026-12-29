package com.myplayer.app.system

import android.content.Context
import android.util.Log
import java.util.concurrent.TimeUnit

/** Способ менять системную громкость: PipeWire (`wpctl`) или PulseAudio (`pactl`). */
internal enum class VolumeBackend(val tool: String) {
    PIPEWIRE("wpctl"),
    PULSEAUDIO("pactl")
}

/** Считанная громкость: проценты 0..100 (-1 — неизвестны) и признак «без звука». */
internal data class VolumeReading(val percent: Int, val muted: Boolean) {
    val known: Boolean get() = percent >= 0
}

/**
 * Команды и разбор ответа микшеров системы — чистые функции, проверяются без запуска
 * инструментов (громкость владельца в проверках не трогается).
 */
internal object VolumeCommands {
    /** Что напечатать, чтобы узнать громкость: у pactl «без звука» спрашивается отдельно. */
    fun readCommands(backend: VolumeBackend): List<List<String>> = when (backend) {
        VolumeBackend.PIPEWIRE -> listOf(listOf("wpctl", "get-volume", "@DEFAULT_AUDIO_SINK@"))
        VolumeBackend.PULSEAUDIO -> listOf(
            listOf("pactl", "get-sink-volume", "@DEFAULT_SINK@"),
            listOf("pactl", "get-sink-mute", "@DEFAULT_SINK@")
        )
    }

    /** Разбор ответа команд [readCommands] (в том же порядке). */
    fun parse(backend: VolumeBackend, outputs: List<String>): VolumeReading {
        val volume = outputs.getOrNull(0).orEmpty()
        val percent = when (backend) {
            // Volume: 0.90 или Volume: 0.90 [MUTED]
            VolumeBackend.PIPEWIRE -> Regex("Volume:\\s*([0-9.]+)").find(volume)?.groupValues?.get(1)?.toDoubleOrNull()
                ?.let { Math.round(it * 100.0).toInt() }
            // Volume: front-left: 39322 /  60% / -9.29 dB,   front-right: …
            VolumeBackend.PULSEAUDIO -> Regex("(\\d+)%").find(volume)?.groupValues?.get(1)?.toIntOrNull()
        } ?: -1
        val muted = when (backend) {
            VolumeBackend.PIPEWIRE -> volume.contains("[MUTED]")
            VolumeBackend.PULSEAUDIO -> outputs.getOrNull(1)?.contains("yes") == true
        }
        return VolumeReading(if (percent < 0) -1 else percent.coerceIn(0, 100), muted)
    }

    fun setPercentCommand(backend: VolumeBackend, percent: Int): List<String> {
        val bounded = percent.coerceIn(0, 100)
        return when (backend) {
            // предел 1.0 не даёт подняться выше 100 %
            VolumeBackend.PIPEWIRE -> listOf("wpctl", "set-volume", "--limit", "1.0", "@DEFAULT_AUDIO_SINK@", "$bounded%")
            VolumeBackend.PULSEAUDIO -> listOf("pactl", "set-sink-volume", "@DEFAULT_SINK@", "$bounded%")
        }
    }

    fun toggleMuteCommand(backend: VolumeBackend): List<String> = when (backend) {
        VolumeBackend.PIPEWIRE -> listOf("wpctl", "set-mute", "@DEFAULT_AUDIO_SINK@", "toggle")
        VolumeBackend.PULSEAUDIO -> listOf("pactl", "set-sink-mute", "@DEFAULT_SINK@", "toggle")
    }
}

/** Системная громкость через инструмент микшера; вызовы инструментов кэшируются на короткое время. */
internal class SystemVolume(private val backend: VolumeBackend, private val run: (List<String>) -> String?) {
    private var cached: VolumeReading? = null
    private var cachedAt = 0L

    @Synchronized
    fun read(): VolumeReading {
        val now = System.nanoTime()
        cached?.let { if (now - cachedAt < CACHE_NS) return it }
        val outputs = VolumeCommands.readCommands(backend).map { run(it).orEmpty() }
        return VolumeCommands.parse(backend, outputs).also {
            if (it.known) {
                cached = it
                cachedAt = now
            }
        }
    }

    @Synchronized
    fun setPercent(percent: Int) {
        run(VolumeCommands.setPercentCommand(backend, percent))
        cached = null
    }

    /** Переключает «без звука»; возвращает новое состояние, если его удалось узнать. */
    @Synchronized
    fun toggleMute(): Boolean {
        run(VolumeCommands.toggleMuteCommand(backend))
        cached = null
        return read().muted
    }

    private companion object {
        val CACHE_NS = TimeUnit.MILLISECONDS.toNanos(250L)
    }
}

/**
 * Громкость приложения: как на Android, меняется громкость системы; без микшера системы
 * (wpctl/pactl) регулируется собственный уровень плеера. В тестовой среде инструменты системы
 * не запускаются — работает только собственный уровень.
 */
internal object DesktopVolume {
    private const val TAG = "DesktopVolume"
    private const val KEY_APP_VOLUME = "app_volume"
    private const val KEY_APP_MUTED = "app_muted"

    /** Шаг клавишами ↑/↓, проценты. */
    const val STEP = 5

    /** Применяет собственный уровень (0..1) к плееру; задаётся оболочкой приложения. */
    @Volatile
    var appLevelSink: ((Double) -> Unit)? = null

    @Volatile
    private var system: SystemVolume? = null
    private var systemResolved = false

    /** Системный микшер или null (нет инструментов или тестовая среда). */
    internal fun systemVolume(): SystemVolume? {
        if (!DesktopAutostart.systemChangesAllowed) return null
        if (!systemResolved) {
            systemResolved = true
            system = VolumeBackend.entries.firstOrNull { DesktopNotifications.hasCommand(it.tool) }
                ?.let { SystemVolume(it, ::runTool) }
                .also { Log.i(TAG, if (it == null) "Системный микшер не найден, регулируется уровень приложения" else "Громкость регулируется системным микшером") }
        }
        return system
    }

    /** Громкость в процентах 0..100; -1 — неизвестна. */
    fun percent(context: Context): Int {
        systemVolume()?.let { volume ->
            val reading = volume.read()
            if (reading.known) return reading.percent
        }
        return appLevel(context)
    }

    fun muted(context: Context): Boolean = systemVolume()?.let { it.read().muted } ?: appMuted(context)

    fun setPercent(context: Context, percent: Int) {
        val bounded = percent.coerceIn(0, 100)
        val mixer = systemVolume()
        if (mixer != null) {
            mixer.setPercent(bounded)
        } else {
            // собственный уровень: смена громкости снимает «без звука», как у системного миксера
            setAppLevel(context, bounded)
            if (appMuted(context)) setAppMuted(context, false)
        }
    }

    /** Переключает «без звука» и возвращает новое состояние. */
    fun toggleMute(context: Context): Boolean =
        systemVolume()?.toggleMute() ?: setAppMuted(context, !appMuted(context))

    /** Громче на шаг; возвращает новое значение. */
    fun raise(context: Context): Int = step(context, +STEP)

    /** Тише на шаг; возвращает новое значение. */
    fun lower(context: Context): Int = step(context, -STEP)

    private fun step(context: Context, delta: Int): Int {
        val current = percent(context)
        val target = (if (current < 0) (if (delta > 0) 100 else 0) else current + delta).coerceIn(0, 100)
        setPercent(context, target)
        return target
    }

    /** Уровень для системной медиасессии: 0..1 или -1. */
    fun level(context: Context): Double = percent(context).let { if (it < 0) -1.0 else it / 100.0 }

    fun setLevel(context: Context, level: Double) = setPercent(context, Math.round(level * 100.0).toInt())

    private fun prefs(context: Context) = DesktopSettings.prefs(context)

    private fun appLevel(context: Context): Int = prefs(context).getInt(KEY_APP_VOLUME, 100)
    private fun appMuted(context: Context): Boolean = prefs(context).getBoolean(KEY_APP_MUTED, false)

    private val appState = kotlinx.coroutines.flow.MutableStateFlow(VolumeReading(100, false))
    val appVolume: kotlinx.coroutines.flow.StateFlow<VolumeReading> = appState

    fun restoreAppVolume(context: Context) = applyAppLevel(context)

    fun preview(percent: Int) = publish(VolumeReading(percent.coerceIn(0, 100), false))

    fun savePreview(context: Context) {
        val value = appState.value
        prefs(context).edit().putInt(KEY_APP_VOLUME, value.percent).putBoolean(KEY_APP_MUTED, value.muted).apply()
    }

    fun toggleAppMute(context: Context) {
        val value = appState.value
        publish(if (value.percent == 0) VolumeReading(25, false) else value.copy(muted = !value.muted))
        savePreview(context)
    }

    private fun applyAppLevel(context: Context) {
        publish(VolumeReading(appLevel(context).coerceIn(0, 100), appMuted(context)))
    }

    private fun publish(value: VolumeReading) {
        appState.value = value
        val level = if (value.muted) 0.0 else value.percent / 100.0
        runCatching { appLevelSink?.invoke(level) }.onFailure { Log.w(TAG, "Собственный уровень не применён", it) }
    }

    private fun setAppLevel(context: Context, percent: Int) {
        prefs(context).edit().putInt(KEY_APP_VOLUME, percent).apply()
        applyAppLevel(context)
    }

    private fun setAppMuted(context: Context, muted: Boolean): Boolean {
        prefs(context).edit().putBoolean(KEY_APP_MUTED, muted).apply()
        applyAppLevel(context)
        return muted
    }

    private fun runTool(arguments: List<String>): String? = runCatching {
        val process = ProcessBuilder(arguments).redirectErrorStream(true).start()
        try {
            val output = process.inputStream.bufferedReader().use { it.readText() }
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                null
            } else if (process.exitValue() == 0) output else null
        } finally {
            process.outputStream.close()
        }
    }.onFailure { Log.w(TAG, "${arguments.first()} не выполнен", it) }.getOrNull()
}
