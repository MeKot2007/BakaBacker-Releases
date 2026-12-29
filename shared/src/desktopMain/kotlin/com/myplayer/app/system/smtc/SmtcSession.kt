package com.myplayer.app.system.smtc

import android.content.Context
import android.util.Log
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.system.mpris.MediaControls
import com.myplayer.app.system.mpris.MediaSessionState
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.Closeable
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Системные кнопки Windows (SMTC): приложение не имеет прямого доступа к WinRT, поэтому
 * работает помощник — сценарий PowerShell с окном-владельцем. Ему по каналу передаются метаданные
 * и состояние, обратно приходят нажатия системных кнопок.
 */
internal class SmtcSession private constructor(
    private val process: Process,
    private val writer: BufferedWriter,
    private val controls: MediaControls
) : Closeable {

    /** Последнее отправленное состояние: помощнику уходят только изменения. */
    @Volatile
    private var sent: MediaSessionState? = null
    private var lastPositionUs = 0L

    fun update(state: MediaSessionState) {
        val commands = commands(sent, state, lastPositionUs)
        if (commands.isEmpty()) return
        write(commands)
        sent = state
        if (commands.any { it.startsWith(POSITION) }) lastPositionUs = state.positionUs
    }

    /** Позиция после перемотки уходит сразу, не дожидаясь очередного обновления. */
    fun position(positionUs: Long) {
        val length = sent?.lengthUs ?: 0L
        write(listOf("$POSITION\t$positionUs\t$length"))
        lastPositionUs = positionUs
    }

    override fun close() {
        runCatching {
            write(listOf("quit"))
            writer.flush()
        }
        runCatching { process.waitFor(2, java.util.concurrent.TimeUnit.SECONDS) }
        process.destroyForcibly()
    }

    @Synchronized
    private fun write(commands: List<String>) {
        runCatching {
            commands.forEach { writer.write(it); writer.newLine() }
            writer.flush()
        }.onFailure { Log.w(TAG, "Помощник SMTC не получил команду", it) }
    }

    private fun startReader() {
        Thread({
            try {
                BufferedReader(InputStreamReader(process.inputStream, StandardCharsets.UTF_8)).useLines { lines ->
                    for (line in lines) when (line.trim()) {
                        "play" -> controls.play()
                        "pause" -> controls.pause()
                        "stop" -> controls.stop()
                        "next" -> controls.next()
                        "prev" -> controls.previous()
                    }
                }
            } catch (t: Throwable) {
                Log.i(TAG, "Помощник SMTC закрыл канал", t)
            }
        }, "baka-smtc-reader").apply { isDaemon = true }.start()
    }

    companion object {
        private const val TAG = "SmtcSession"
        private const val RESOURCE = "/desktop/smtc-helper.ps1"
        private const val META = "meta"
        private const val STATE = "state"
        private const val CAPS = "caps"
        private const val POSITION = "position"

        /** Как часто позиция уходит помощнику без перемотки (мкс). */
        const val POSITION_TICK_US = 3_000_000L

        fun install(context: Context, controls: MediaControls): SmtcSession? {
            if (!AndroidCompatEnv.isWindows) return null
            val script = extractScript(context) ?: return null
            val process = try {
                ProcessBuilder(
                    "powershell.exe", "-NoProfile", "-NonInteractive", "-STA", "-ExecutionPolicy", "Bypass",
                    "-File", script.absolutePath
                ).start()
            } catch (e: java.io.IOException) {
                Log.w(TAG, "PowerShell не запущен: системные кнопки отключены", e)
                return null
            }
            val writer = BufferedWriter(OutputStreamWriter(process.outputStream, StandardCharsets.UTF_8))
            // ошибки помощника уходят в журнал, а не в канал команд
            threadErrors(process)
            return SmtcSession(process, writer, controls).also { it.startReader() }
        }

        /**
         * Команды помощнику по разнице состояний: метаданные — при смене трека или обложки,
         * состояние и кнопки — при изменении, позиция — после перемотки или раз в [POSITION_TICK_US].
         */
        fun commands(previous: MediaSessionState?, current: MediaSessionState, lastPositionUs: Long): List<String> {
            val commands = ArrayList<String>()
            if (previous == null || previous.trackId != current.trackId || previous.title != current.title ||
                previous.artist != current.artist || previous.album != current.album ||
                previous.artworkUrl != current.artworkUrl || previous.lengthUs != current.lengthUs
            ) {
                val art = current.artworkUrl?.takeIf { current.hasTrack } ?: "-"
                commands += listOf(
                    META, if (current.hasTrack) current.title ?: "-" else "-", if (current.hasTrack) current.artist ?: "-" else "-",
                    if (current.hasTrack) current.album ?: "-" else "-", art, current.lengthUs.coerceAtLeast(0L).toString()
                ).joinToString("\t")
            }
            if (previous == null || previous.playbackStatus != current.playbackStatus) commands += "$STATE\t${current.playbackStatus.mpris}"
            if (previous == null || previous.canPlay != current.canPlay || previous.canPause != current.canPause ||
                previous.canGoNext != current.canGoNext || previous.canGoPrevious != current.canGoPrevious
            ) {
                commands += "$CAPS\t${flag(current.canPlay)}\t${flag(current.canPause)}\t${flag(current.canGoNext)}\t${flag(current.canGoPrevious)}"
            }
            if (previous == null || previous.trackId != current.trackId ||
                kotlin.math.abs(current.positionUs - lastPositionUs) >= POSITION_TICK_US
            ) {
                commands += "$POSITION\t${current.positionUs.coerceAtLeast(0L)}\t${current.lengthUs.coerceAtLeast(0L)}"
            }
            return commands
        }

        /** Сценарий помощника извлекается из ресурсов приложения во временное место (запускается только файл). */
        private fun extractScript(context: Context): File? {
            val target = File(context.cacheDir, "smtc-helper.ps1")
            val stream = SmtcSession::class.java.getResourceAsStream(RESOURCE)
                ?: run { Log.w(TAG, "Сценарий помощника SMTC не найден: $RESOURCE"); return null }
            return try {
                stream.use { input ->
                    val temporary = File(context.cacheDir, "smtc-helper.ps1.tmp")
                    temporary.outputStream().use { input.copyTo(it) }
                    Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
                target
            } catch (e: java.io.IOException) {
                Log.w(TAG, "Сценарий помощника SMTC не сохранён", e)
                null
            }
        }

        private fun threadErrors(process: Process) {
            Thread({
                runCatching {
                    BufferedReader(InputStreamReader(process.errorStream, StandardCharsets.UTF_8)).useLines { lines ->
                        lines.forEach { Log.w(TAG, "SMTC: $it") }
                    }
                }
            }, "baka-smtc-errors").apply { isDaemon = true }.start()
        }

        private fun flag(value: Boolean) = if (value) "1" else "0"
    }
}
