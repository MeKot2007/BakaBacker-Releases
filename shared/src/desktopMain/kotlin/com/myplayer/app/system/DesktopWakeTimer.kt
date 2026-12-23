package com.myplayer.app.system

import android.util.Log
import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * Системный таймер, который будит компьютер к будильнику (Linux — таймер `systemd --user`).
 *
 * Пока приложение запущено, его собственный планировщик срабатывает сам; системный таймер
 * нужен, когда компьютер спит: `WakeSystem=true` выводит систему из сна, а по срабатыванию
 * запускается приложение с `--alarm` (уже запущенное — получает команду и звонит).
 *
 * Юниты лежат в `~/.config/systemd/user/bakabacker-alarm.{timer,service}`. В тестовой среде
 * и без systemd в системе таймер не заводится — будильник работает, пока компьютер не спит.
 */
internal object DesktopWakeTimer {
    private const val TAG = "DesktopWakeTimer"
    const val UNIT = "bakabacker-alarm"
    private val CALENDAR = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    /** Каталог юнитов пользователя. */
    fun unitDirectory(configHome: File): File = File(configHome, "systemd/user")

    /** Момент срабатывания в записи `OnCalendar` — по местному времени. */
    fun onCalendar(triggerMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        CALENDAR.format(LocalDateTime.ofInstant(Instant.ofEpochMilli(triggerMs), zone))

    /** Текст юнита таймера: одно срабатывание в указанный момент, с пробуждением системы. */
    fun timerUnit(onCalendar: String): String = buildString {
        appendLine("[Unit]")
        appendLine("Description=BakaBacker — wake up for the alarm")
        appendLine()
        appendLine("[Timer]")
        appendLine("OnCalendar=$onCalendar")
        appendLine("WakeSystem=true")
        appendLine("AccuracySec=1s")
        appendLine("Persistent=false")
        appendLine()
        appendLine("[Install]")
        appendLine("WantedBy=timers.target")
    }

    /** Текст юнита службы: запустить приложение с аргументом будильника. */
    fun serviceUnit(exec: String): String = buildString {
        appendLine("[Unit]")
        appendLine("Description=BakaBacker — alarm")
        appendLine()
        appendLine("[Service]")
        appendLine("Type=oneshot")
        appendLine("ExecStart=$exec --alarm")
    }

    /** Таймер заводится только на Linux с systemd и когда известен путь установленного приложения. */
    fun available(): Boolean = !AndroidCompatEnv.isWindows && DesktopAutostart.systemChangesAllowed &&
        File("/run/systemd/system").exists() && DesktopAutostart.trayCommand() != null

    /** Зарегистрирован ли таймер сейчас. */
    fun isEnabled(configHome: File = DesktopAutostart.configHome()): Boolean =
        File(unitDirectory(configHome), "$UNIT.timer").isFile

    /**
     * Заводит таймер на [triggerMs]: Linux — юнит systemd, Windows — таймер пробуждения.
     * false — система не предоставляет способа (нет systemd, путь приложения неизвестен).
     */
    fun schedule(triggerMs: Long): Boolean {
        if (AndroidCompatEnv.isWindows) return scheduleWindowsWake(triggerMs)
        val appPath = DesktopAutostart.appPath()
        if (!available() || appPath == null) return false
        return runCatching {
            val directory = unitDirectory(DesktopAutostart.configHome())
            directory.mkdirs()
            File(directory, "$UNIT.timer").writeText(timerUnit(onCalendar(triggerMs)))
            File(directory, "$UNIT.service").writeText(serviceUnit("\"$appPath\""))
            // графическому приложению из службы нужны переменные экрана и шины пользователя
            runSystemctl("import-environment", "DISPLAY", "WAYLAND_DISPLAY", "XDG_RUNTIME_DIR", "DBUS_SESSION_BUS_ADDRESS", "XAUTHORITY")
            runSystemctl("daemon-reload")
            runSystemctl("restart", "$UNIT.timer")
            true
        }.onFailure { Log.w(TAG, "Таймер systemd не заведён", it) }.getOrDefault(false)
    }

    /** Снимает таймер и удаляет юниты. */
    fun cancel() {
        if (AndroidCompatEnv.isWindows) {
            cancelWindowsWake()
            return
        }
        if (!available()) return
        runCatching {
            runSystemctl("stop", "$UNIT.timer")
            val directory = unitDirectory(DesktopAutostart.configHome())
            File(directory, "$UNIT.timer").delete()
            File(directory, "$UNIT.service").delete()
            runSystemctl("daemon-reload")
        }.onFailure { Log.w(TAG, "Таймер systemd не снят", it) }
    }

    // ---- Windows: таймер пробуждения ------------------------------------------------------------------------------

    /** Функции kernel32, которых нет в готовой привязке JNA. */
    private interface WakeTimerApi : com.sun.jna.Library {
        fun CreateWaitableTimerW(attributes: com.sun.jna.Pointer?, manualReset: Boolean, name: String?): com.sun.jna.platform.win32.WinNT.HANDLE?

        fun SetWaitableTimer(
            timer: com.sun.jna.platform.win32.WinNT.HANDLE,
            dueTime: com.sun.jna.platform.win32.WinNT.LARGE_INTEGER,
            period: Long,
            completionRoutine: com.sun.jna.Pointer?,
            argument: com.sun.jna.Pointer?,
            resume: Boolean
        ): Boolean

        fun CancelWaitableTimer(timer: com.sun.jna.platform.win32.WinNT.HANDLE): Boolean
    }

    private var kernel: WakeTimerApi? = null
    private var wakeTimer: com.sun.jna.platform.win32.WinNT.HANDLE? = null

    /**
     * Таймер пробуждения Windows: к моменту срабатывания система выходит из сна (если таймеры
     * пробуждения разрешены в схеме электропитания), после чего планировщик приложения звонит.
     */
    private fun scheduleWindowsWake(triggerMs: Long): Boolean {
        if (!DesktopAutostart.systemChangesAllowed) return false
        return runCatching {
            cancelWindowsWake()
            val api = kernel ?: com.sun.jna.Native.load("kernel32", WakeTimerApi::class.java).also { kernel = it }
            val timer = api.CreateWaitableTimerW(null, true, null) ?: return false
            // относительный срок: отрицательное число интервалов по 100 нс от текущего момента
            val remaining = (triggerMs - System.currentTimeMillis()).coerceAtLeast(0L)
            val due = com.sun.jna.platform.win32.WinNT.LARGE_INTEGER(-remaining * 10_000L)
            if (!api.SetWaitableTimer(timer, due, 0L, null, null, true)) {
                com.sun.jna.platform.win32.Kernel32.INSTANCE.CloseHandle(timer)
                return false
            }
            wakeTimer = timer
            true
        }.onFailure { Log.w(TAG, "Таймер пробуждения Windows не заведён", it) }.getOrDefault(false)
    }

    private fun cancelWindowsWake() {
        val timer = wakeTimer ?: return
        wakeTimer = null
        runCatching {
            kernel?.CancelWaitableTimer(timer)
            com.sun.jna.platform.win32.Kernel32.INSTANCE.CloseHandle(timer)
        }
    }

    private fun runSystemctl(vararg args: String) {
        val process = ProcessBuilder("systemctl", "--user", *args)
            .redirectErrorStream(true)
            .start()
        try {
            if (!process.waitFor(20, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                throw IllegalStateException("systemctl ${args.first()} не ответил")
            }
        } finally {
            process.outputStream.close()
            process.inputStream.close()
            process.errorStream.close()
        }
    }
}
