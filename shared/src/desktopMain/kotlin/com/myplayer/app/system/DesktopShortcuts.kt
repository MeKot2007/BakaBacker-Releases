package com.myplayer.app.system

import android.content.Context
import android.util.Log
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.launcherIconResource
import java.io.File

/**
 * Сменный значок приложения (окно, трей, значок в меню/на рабочем столе).
 *
 * Linux: запись меню пользователя `~/.local/share/applications/bakabacker.desktop` перекрывает
 * системную запись пакета и указывает на PNG выбранного значка; при возврате к стандартному
 * значку запись-перекрытие снимается. Windows: у ярлыка в меню «Пуск» меняется значок.
 * Записи меняются только у установленного приложения и вне тестовой среды.
 */
internal object DesktopShortcuts {
    private const val TAG = "DesktopShortcuts"
    private const val DESKTOP_FILE = "bakabacker.desktop"
    private const val DEFAULT_ICON = "bakabacker"

    /** Каталог данных пользователя: `$XDG_DATA_HOME` либо `~/.local/share`. */
    fun dataHome(env: Map<String, String> = System.getenv(), userHome: File = File(System.getProperty("user.home"))): File =
        env["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() }?.let { File(it) } ?: File(userHome, ".local/share")

    fun userDesktopEntryFile(dataHome: File): File = File(dataHome, "applications/$DESKTOP_FILE")

    /** PNG выбранного значка в данных приложения. */
    fun iconFile(dataHome: File, iconKey: String): File = File(dataHome, "bakabacker/icons/$iconKey.png")

    /**
     * Текст записи меню с новым значком: берётся системная запись [systemEntry] (чтобы не потерять
     * категории и прочие поля) и в ней заменяется `Icon=`; без системной записи создаётся новая.
     */
    fun desktopEntry(systemEntry: String?, icon: String, exec: String): String {
        if (systemEntry.isNullOrBlank()) {
            return buildString {
                appendLine("[Desktop Entry]")
                appendLine("Type=Application")
                appendLine("Name=BakaBacker")
                appendLine("Comment=Baka Backer — музыкальный плеер")
                appendLine("Exec=$exec")
                appendLine("Icon=$icon")
                appendLine("Terminal=false")
                appendLine("Categories=AudioVideo;Audio;Player;")
            }
        }
        return systemEntry.lineSequence().map { line ->
            if (line.startsWith("Icon=")) "Icon=$icon" else line
        }.joinToString("\n")
    }

    /** Применяет выбор значка к записям запуска (окно и трей следуют за ним сами). */
    fun applyLauncherIcon(context: Context, iconKey: String) {
        if (!DesktopAutostart.systemChangesAllowed) return
        val appPath = DesktopAutostart.appPath() ?: return
        AndroidCompatEnv.ioExecutor.execute {
            runCatching { apply(context, iconKey, appPath) }
                .onFailure { Log.w(TAG, "Значок ярлыка не применён", it) }
        }
    }

    private fun apply(context: Context, iconKey: String, appPath: String) {
        val dataHome = dataHome()
        val png = iconFile(dataHome, iconKey)
        val bytes = context.resources.iconPng(launcherIconResource(iconKey)) ?: return
        png.parentFile?.mkdirs()
        png.writeBytes(bytes)
        if (AndroidCompatEnv.isWindows) updateWindowsShortcut(png, iconKey) else updateDesktopEntry(dataHome, iconKey, appPath)
        // записи автозапуска и значка в ней — те же, что у установленного приложения
        if (DesktopAutostart.isEnabled(context)) DesktopAutostart.setEnabled(context, true)
    }

    private fun updateDesktopEntry(dataHome: File, iconKey: String, appPath: String) {
        val systemEntry = File("/usr/share/applications/$DESKTOP_FILE").takeIf { it.isFile }?.readText()
        val userEntry = userDesktopEntryFile(dataHome)
        if (iconKey == "DEFAULT" && systemEntry != null) {
            // стандартный значок пакета: перекрытие не нужно
            userEntry.delete()
            return
        }
        val icon = if (iconKey == "DEFAULT") DEFAULT_ICON else iconFile(dataHome, iconKey).absolutePath
        userEntry.parentFile?.mkdirs()
        userEntry.writeText(desktopEntry(systemEntry, icon, "\"$appPath\""))
    }

    /** Ярлык в меню «Пуск»: значок меняется через WScript.Shell (готовой привязки в JNA нет). */
    private fun updateWindowsShortcut(png: File, iconKey: String) {
        val ico = File(png.parentFile, "$iconKey.ico")
        if (!ico.isFile) ico.writeBytes(icoWithPng(png.readBytes()))
        val programs = System.getenv("APPDATA")?.let { File(it, "Microsoft/Windows/Start Menu/Programs") } ?: return
        val shortcut = programs.walkTopDown().firstOrNull { it.isFile && it.name.equals("BakaBacker.lnk", ignoreCase = true) } ?: return
        val script = "\$s=(New-Object -ComObject WScript.Shell).CreateShortcut('${shortcut.absolutePath.replace("'", "''")}');" +
            "\$s.IconLocation='${ico.absolutePath.replace("'", "''")},0';\$s.Save()"
        val process = ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-Command", script)
            .redirectErrorStream(true).start()
        if (!process.waitFor(20, java.util.concurrent.TimeUnit.SECONDS)) process.destroyForcibly()
    }

    /** Четырёхбайтовое целое из заголовка PNG (порядок байтов — сетевой). */
    private fun pngInt(png: ByteArray, offset: Int): Int =
        ((png[offset].toInt() and 0xFF) shl 24) or ((png[offset + 1].toInt() and 0xFF) shl 16) or
            ((png[offset + 2].toInt() and 0xFF) shl 8) or (png[offset + 3].toInt() and 0xFF)

    /** Файл .ico с одним вложенным PNG (так значок хранят Windows Vista и новее). */
    fun icoWithPng(png: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val data = java.nio.ByteBuffer.allocate(22).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        data.putShort(0)          // зарезервировано
        data.putShort(1)          // тип: значок
        data.putShort(1)          // один образ
        // размеры берутся из заголовка PNG; 0 означает 256
        val width = pngInt(png, 16)
        val height = pngInt(png, 20)
        data.put((if (width >= 256) 0 else width).toByte())
        data.put((if (height >= 256) 0 else height).toByte())
        data.put(0)               // без палитры
        data.put(0)               // зарезервировано
        data.putShort(1)          // цветовые плоскости
        data.putShort(32)         // бит на пиксель
        data.putInt(png.size)
        data.putInt(22)           // смещение образа
        out.write(data.array())
        out.write(png)
        return out.toByteArray()
    }
}
