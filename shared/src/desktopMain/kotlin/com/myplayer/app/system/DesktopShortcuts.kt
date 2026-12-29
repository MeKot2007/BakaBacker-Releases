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

    @Synchronized
    private fun apply(context: Context, iconKey: String, appPath: String) {
        // При быстром переключении несколько запросов могут попасть в очередь в другом порядке.
        if (com.myplayer.app.currentLauncherIcon(context) != iconKey) return
        val dataHome = dataHome()
        val png = if (AndroidCompatEnv.isWindows) File(context.filesDir, "icons/$iconKey.png")
            else iconFile(dataHome, iconKey)
        val bytes = context.resources.iconPng(launcherIconResource(iconKey)) ?: return
        png.parentFile?.mkdirs()
        png.writeBytes(bytes)
        if (AndroidCompatEnv.isWindows) {
            val programs = "Microsoft/Windows/Start Menu/Programs"
            val userMenu = System.getenv("APPDATA")?.let { File(it, programs) } ?: return
            val commonMenu = System.getenv("ProgramData")?.let { File(it, programs) }
            updateWindowsShortcut(userMenu, commonMenu, png, appPath)
        } else updateDesktopEntry(dataHome, iconKey, appPath)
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

    // MSI устанавливает ярлык для всех пользователей. Меняем только личный ярлык
    // того же приложения. Общий ярлык служит образцом и остаётся нетронутым.
    internal fun updateWindowsShortcut(userMenu: File, commonMenu: File?, png: File, appPath: String) {
        val relative = "Baka Backer/BakaBacker.lnk"
        val target = File(userMenu, relative)
        val source = listOfNotNull(target, File(userMenu, "BakaBacker.lnk"),
            commonMenu?.let { File(it, relative) }).firstOrNull { it.isFile } ?: return
        val destination = if (source.parentFile == userMenu) source else target
        val ico = File(png.parentFile, "${png.nameWithoutExtension}.ico")
        val bytes = icoWithPng(png.readBytes())
        if (!ico.isFile || !ico.readBytes().contentEquals(bytes)) ico.writeBytes(bytes)
        val script = """
            ${'$'}ErrorActionPreference = 'Stop'
            ${'$'}shell = New-Object -ComObject WScript.Shell
            ${'$'}src = ${'$'}shell.CreateShortcut(${'$'}env:BAKA_SOURCE_LINK)
            if (${'$'}src.TargetPath -ne ${'$'}env:BAKA_LAUNCHER) { exit 0 }
            ${'$'}dst = ${'$'}shell.CreateShortcut(${'$'}env:BAKA_USER_LINK)
            if (${'$'}env:BAKA_SOURCE_LINK -ne ${'$'}env:BAKA_USER_LINK) {
                ${'$'}dst.TargetPath = ${'$'}src.TargetPath
                ${'$'}dst.Arguments = ${'$'}src.Arguments
                ${'$'}dst.WorkingDirectory = ${'$'}src.WorkingDirectory
                ${'$'}dst.Description = ${'$'}src.Description
            }
            ${'$'}dst.IconLocation = ${'$'}env:BAKA_ICO + ',0'
            ${'$'}dst.Save()
        """.trimIndent()
        destination.parentFile.mkdirs()
        val process = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", script)
            .apply {
                environment()["BAKA_SOURCE_LINK"] = source.absolutePath
                environment()["BAKA_USER_LINK"] = destination.absolutePath
                environment()["BAKA_LAUNCHER"] = appPath
                environment()["BAKA_ICO"] = ico.absolutePath
            }.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        if (!process.waitFor(20, java.util.concurrent.TimeUnit.SECONDS)) {
            process.destroyForcibly()
            error("Истекло время смены значка")
        }
        check(process.exitValue() == 0) { "Не удалось обновить ярлык приложения" }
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
