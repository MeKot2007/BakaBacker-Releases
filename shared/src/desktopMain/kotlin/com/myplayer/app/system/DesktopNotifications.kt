package com.myplayer.app.system

import android.content.Context
import android.util.Log
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Уведомления операционной системы. На Linux — libnotify (`notify-send`): центры уведомлений
 * KDE, GNOME и других рабочих столов показывают их поверх всех окон. Значок приложения один раз
 * выгружается в PNG рядом с данными — команде нужен файл.
 */
internal object DesktopNotifications {
    private const val TAG = "DesktopNotifications"
    private const val ICON_FILE = "icons/bakabacker.png"

    /** Есть ли команда в PATH (кэшируется после первого поиска). */
    fun hasCommand(command: String): Boolean = findCommand(command) != null

    private val found = HashMap<String, String?>()

    @Synchronized
    private fun findCommand(command: String): String? {
        if (found.containsKey(command)) return found[command]
        val path = System.getenv("PATH").orEmpty().split(File.pathSeparator).firstOrNull { dir ->
            File(dir, command).canExecute()
        }?.let { File(it, command).absolutePath }
        found[command] = path
        return path
    }

    /** Отправляет уведомление через notify-send; false — команды нет или шина уведомлений недоступна. */
    fun sendViaNotifySend(context: Context, title: String, text: String): Boolean {
        val notifySend = findCommand("notify-send") ?: return false
        val icon = iconFile(context)
        return runCatching {
            val command = mutableListOf(
                notifySend, "--app-name=BakaBacker", "--expire-time=10000", "--icon=${icon?.absolutePath ?: "bakabacker"}"
            )
            if (title.isNotBlank()) command += title
            if (text.isNotBlank()) command += text
            val process = ProcessBuilder(command).redirectErrorStream(true).start()
            if (!process.waitFor(5, TimeUnit.SECONDS)) process.destroyForcibly()
            true
        }.onFailure { Log.w(TAG, "Уведомление не отправлено", it) }.getOrDefault(false)
    }

    /** PNG со значком приложения для уведомлений (создаётся при первом обращении). */
    @Synchronized
    fun iconFile(context: Context): File? {
        val file = File(context.filesDir, ICON_FILE)
        if (file.isFile) return file
        val png = com.myplayer.app.launcherIconResource(com.myplayer.app.currentLauncherIcon(context))
            .let { context.resources.iconPng(it) } ?: return null
        return runCatching {
            file.parentFile?.mkdirs()
            file.writeBytes(png)
            file
        }.onFailure { Log.w(TAG, "Значок для уведомлений не сохранён", it) }.getOrNull()
    }
}
