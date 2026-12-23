package com.myplayer.app.system

import android.content.Context
import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File

/**
 * Автозапуск приложения вместе с системой — чтобы будильник звонил и после перезагрузки:
 * приложение стартует скрытым в трей и регистрирует расписание заново.
 *
 * Linux — `~/.config/autostart/bakabacker.desktop` (XDG Autostart), Windows — параметр
 * `HKCU\Software\Microsoft\Windows\CurrentVersion\Run`. Запускается установленное приложение
 * (jpackage задаёт `jpackage.app-path`); при запуске из сборки или IDE путь неизвестен, и
 * автозапуск недоступен.
 */
internal object DesktopAutostart {
    private const val APP_NAME = "BakaBacker"
    private const val WINDOWS_RUN_KEY = "Software\\Microsoft\\Windows\\CurrentVersion\\Run"

    /**
     * Разрешено ли менять системные настройки (файлы автозапуска, реестр, юниты systemd, inhibition).
     * В тестах JVM (`baka.desktopTest=true`) запрещено: проверки не трогают машину владельца.
     */
    val systemChangesAllowed: Boolean = System.getProperty("baka.desktopTest") != "true"

    /** Каталог конфигурации пользователя: `$XDG_CONFIG_HOME` либо `~/.config`. */
    fun configHome(env: Map<String, String> = System.getenv(), userHome: File = File(System.getProperty("user.home"))): File =
        env["XDG_CONFIG_HOME"]?.takeIf { it.isNotBlank() }?.let { File(it) } ?: File(userHome, ".config")

    /** Путь установленного приложения (его задаёт jpackage); null — запущено из сборки или IDE. */
    fun appPath(): String? =
        System.getProperty("jpackage.app-path")?.trim()?.takeIf { it.isNotEmpty() }

    /** Команда запуска приложения в трее: путь в кавычках и аргумент `--tray`. */
    fun trayCommand(appPath: String? = appPath()): String? =
        appPath?.trim()?.takeIf { it.isNotEmpty() }?.let { "\"$it\" --tray" }

    /** Файл записи автозапуска XDG. */
    fun linuxEntryFile(configHome: File): File = File(configHome, "autostart/bakabacker.desktop")

    /** Текст записи XDG Autostart для команды [exec]. */
    fun linuxDesktopEntry(exec: String): String = buildString {
        appendLine("[Desktop Entry]")
        appendLine("Type=Application")
        appendLine("Name=$APP_NAME")
        appendLine("Comment=Baka Backer — музыкальный плеер и будильник")
        appendLine("Exec=$exec")
        appendLine("Icon=bakabacker")
        appendLine("Terminal=false")
        appendLine("StartupNotify=false")
        appendLine("X-GNOME-Autostart-enabled=true")
    }

    /** Зарегистрирован ли автозапуск. */
    fun isEnabled(context: Context): Boolean = if (AndroidCompatEnv.isWindows) {
        runCatching { windowsEntry() != null }.getOrDefault(false)
    } else {
        linuxEntryFile(configHome()).let { it.isFile && linuxEntryExec(it.readText()) != null }
    }

    /**
     * Регистрирует или снимает автозапуск; true — сделано. False — путь приложения неизвестен,
     * система не разрешила изменение либо это тестовая среда.
     */
    fun setEnabled(context: Context, enabled: Boolean): Boolean {
        if (!systemChangesAllowed) return false
        val command = trayCommand() ?: return false
        return runCatching {
            if (AndroidCompatEnv.isWindows) setWindowsEntry(if (enabled) command else null)
            else setLinuxEntry(configHome(), if (enabled) command else null)
            true
        }.getOrDefault(false)
    }

    /** Команда из файла автозапуска XDG; null — файла нет или запись скрыта. */
    fun linuxEntryExec(text: String): String? {
        if (text.lineSequence().any { it.trim() == "Hidden=true" }) return null
        return text.lineSequence().firstOrNull { it.startsWith("Exec=") }?.removePrefix("Exec=")?.trim()
    }

    /** Записывает (command != null) или удаляет запись автозапуска XDG. */
    fun setLinuxEntry(configHome: File, command: String?) {
        val file = linuxEntryFile(configHome)
        if (command == null) {
            file.delete()
            return
        }
        file.parentFile?.mkdirs()
        file.writeText(linuxDesktopEntry(command))
    }

    private fun windowsEntry(): String? = com.sun.jna.platform.win32.Advapi32Util.registryGetStringValue(
        com.sun.jna.platform.win32.WinReg.HKEY_CURRENT_USER, WINDOWS_RUN_KEY, APP_NAME
    )

    private fun setWindowsEntry(command: String?) {
        if (command == null) {
            if (com.sun.jna.platform.win32.Advapi32Util.registryValueExists(
                    com.sun.jna.platform.win32.WinReg.HKEY_CURRENT_USER, WINDOWS_RUN_KEY, APP_NAME
                )
            ) {
                com.sun.jna.platform.win32.Advapi32Util.registryDeleteValue(
                    com.sun.jna.platform.win32.WinReg.HKEY_CURRENT_USER, WINDOWS_RUN_KEY, APP_NAME
                )
            }
            return
        }
        com.sun.jna.platform.win32.Advapi32Util.registrySetStringValue(
            com.sun.jna.platform.win32.WinReg.HKEY_CURRENT_USER, WINDOWS_RUN_KEY, APP_NAME, command
        )
    }
}
