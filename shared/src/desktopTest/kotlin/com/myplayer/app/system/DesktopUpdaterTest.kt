package com.myplayer.app.system

import android.content.Context
import com.myplayer.app.AppReleaseInfo
import com.myplayer.app.DesktopPlatformBridge
import com.myplayer.app.ReleaseAsset
import com.myplayer.app.UpdateLaunch
import com.myplayer.app.UpdatePackage
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.library.MusicLibrary
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Запуск обновления на Desktop. Действия системы подменены: ни один процесс не запускается,
 * приложение не завершается, на машине ничего не меняется.
 */
class DesktopUpdaterTest {
    private lateinit var dir: File
    private val launched = ArrayList<List<String>>()
    private var exited = 0

    private val hello = "hello".toByteArray()
    private val helloSum = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("baka-updater-test").toFile()
    }

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun asset(name: String) = ReleaseAsset(name = name, downloadUrl = "https://x.test/$name", sizeBytes = 10L)

    private fun assets() = listOf(
        asset("BakaBacker-2.8.0-release.apk"),
        asset("BakaBacker-2.8.0-windows-x64.msi"),
        asset("BakaBacker-2.8.0-linux-x86_64.AppImage")
    )

    private fun packageFile(name: String, bytes: ByteArray = hello): File = File(dir, name).apply {
        parentFile?.mkdirs()
        writeBytes(bytes)
    }

    private fun pkg(file: File, sha256: String?, checksumsUrl: String? = null) =
        UpdatePackage(file.name, "https://x.test/${file.name}", file.length(), sha256, checksumsUrl)

    private fun launch(file: File, pkg: UpdatePackage, runningAppImage: String? = null, sums: String? = null): UpdateLaunch =
        DesktopUpdater.launch(
            file = file,
            pkg = pkg,
            runningAppImage = runningAppImage,
            fetchChecksums = { sums },
            start = { command ->
                launched += command
                true
            },
            exit = { exited++ }
        )

    @Test
    fun `sha256 of a file`() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", DesktopUpdater.sha256(packageFile("abc", "abc".toByteArray())))
        assertEquals(helloSum, DesktopUpdater.sha256(packageFile("hello")))
    }

    @Test
    fun `installer command per format`() {
        fun command(name: String) = DesktopUpdater.command(File(dir, name))
        assertEquals(listOf("msiexec", "/i", File(dir, "a.msi").absolutePath), command("a.msi"))
        assertEquals(listOf(File(dir, "setup.exe").absolutePath), command("setup.exe"))
        assertEquals(listOf(File(dir, "b.AppImage").absolutePath), command("b.AppImage"))
        assertEquals(listOf("xdg-open", File(dir, "c.deb").absolutePath), command("c.deb"))
        // архив или неизвестный формат сами не запускаются
        assertNull(command("d.zip"))
    }

    @Test
    fun `only a verified package is launched`() {
        val deb = packageFile("BakaBacker-2.8.0-linux-amd64.deb")
        // сумма совпала (регистр не важен): установщик запущен, приложение завершено
        assertEquals(UpdateLaunch.LAUNCHED, launch(deb, pkg(deb, helloSum.uppercase())))
        assertEquals(listOf(listOf("xdg-open", deb.absolutePath)), launched)
        assertEquals(1, exited)
        // битый файл не запускается, приложение продолжает работать
        assertEquals(UpdateLaunch.CHECKSUM_MISMATCH, launch(deb, pkg(deb, "0".repeat(64))))
        // без контрольной суммы пакет не проверен — тоже не запускается
        assertEquals(UpdateLaunch.NO_CHECKSUM, launch(deb, pkg(deb, sha256 = null)))
        assertEquals(
            UpdateLaunch.NO_CHECKSUM,
            launch(deb, pkg(deb, sha256 = null, checksumsUrl = "https://x.test/SHA256SUMS"), sums = "no entry here")
        )
        assertEquals(1, launched.size, "не проверенный пакет не запускается")
        assertEquals(1, exited, "после неудачи приложение не завершается")
        // сумма из файла с суммами релиза
        val fromSums = launch(deb, pkg(deb, sha256 = null, checksumsUrl = "https://x.test/a.deb.sha256"), sums = "$helloSum  ${deb.name}\n")
        assertEquals(UpdateLaunch.LAUNCHED, fromSums)
        assertEquals(2, exited)
        // отсутствующий файл
        assertEquals(UpdateLaunch.FAILED, launch(File(dir, "missing.deb"), pkg(deb, helloSum)))
    }

    @Test
    fun `appimage replaces the running image`() {
        val running = packageFile("apps/BakaBacker.AppImage", "old image".toByteArray())
        val fresh = packageFile("cache/BakaBacker-2.8.0-linux-x86_64.AppImage")
        assertEquals(UpdateLaunch.LAUNCHED, launch(fresh, pkg(fresh, helloSum), runningAppImage = running.absolutePath))
        // новый образ записан на место запущенного, старый — рядом с суффиксом .old
        assertEquals("hello", String(running.readBytes()))
        assertEquals("old image", String(File(dir, "apps/BakaBacker.AppImage.old").readBytes()))
        assertTrue(running.canExecute())
        assertEquals(listOf(listOf(running.absolutePath)), launched)
    }

    @Test
    fun `appimage without a running image is launched from the download folder`() {
        val alone = packageFile("alone.AppImage")
        // признак исполняемости есть только на POSIX-системах
        val executableBit = !AndroidCompatEnv.isWindows
        if (executableBit) assertFalse(alone.canExecute())
        assertEquals(UpdateLaunch.LAUNCHED, launch(alone, pkg(alone, helloSum)))
        // скачанный файл получает право на исполнение и запускается сам
        if (executableBit) assertTrue(alone.canExecute())
        assertEquals(listOf(listOf(alone.absolutePath)), launched)
        assertEquals(1, exited)
    }

    @Test
    fun `platform bridge picks the package for this machine`() {
        AndroidCompatEnv.init(dataDir = dir)
        val context = Context()
        val library = MusicLibrary(context, "baka-updater-bridge")
        val sent = ArrayList<File>()
        val bridge = DesktopPlatformBridge(
            appContext = context, library = library,
            transport = { error("движок не нужен") }, previewTransport = { error("движок не нужен") },
            launchUpdatePackage = { file, _ ->
                sent += file
                UpdateLaunch.LAUNCHED
            }
        )
        try {
            val release = AppReleaseInfo(
                versionName = "2.8.0", releaseTitle = "v2.8.0", changelog = "", apkDownloadUrl = "", apkFileName = "",
                apkSizeBytes = 0L, releasePageUrl = "https://x.test/releases", assets = assets()
            )
            val windows = AndroidCompatEnv.isWindows
            val pkg = bridge.updatePackageFor(release) ?: error("пакет для машины не выбран")
            val expected = if (windows) "BakaBacker-2.8.0-windows-x64.msi" else "BakaBacker-2.8.0-linux-x86_64.AppImage"
            assertEquals(expected, pkg.fileName)
            assertEquals("https://x.test/$expected", pkg.downloadUrl)
            assertTrue(bridge.missingUpdatePackageMessage(release).contains("пакет"))
            // запуск уходит заданному запускальщику
            val file = packageFile("BakaBacker-2.8.0-linux-x86_64.AppImage")
            assertEquals(UpdateLaunch.LAUNCHED, bridge.launchUpdate(context, file, pkg))
            assertEquals(listOf(file), sent)
            // в релизе только APK: для этой машины пакета нет
            assertNull(bridge.updatePackageFor(release.copy(assets = listOf(asset("a.apk")))))
        } finally {
            library.close()
        }
    }
}
