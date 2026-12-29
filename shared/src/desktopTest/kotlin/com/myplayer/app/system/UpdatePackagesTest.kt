package com.myplayer.app.system

import com.myplayer.app.ReleaseAsset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Какой файл релиза подходит машине с её системой и архитектурой и откуда берётся сумма пакета. */
class UpdatePackagesTest {
    private fun asset(name: String, digest: String = "") =
        ReleaseAsset(name = name, downloadUrl = "https://x.test/$name", sizeBytes = 10L, digest = digest)

    private val release = listOf(
        asset("BakaBacker-2.8.0-release.apk"),
        asset("BakaBacker-2.8.0-windows-x64.msi"),
        asset("BakaBacker-2.8.0-windows-arm64.exe"),
        asset("BakaBacker-2.8.0-linux-x86_64.AppImage"),
        asset("BakaBacker-2.8.0-linux-aarch64.AppImage"),
        asset("BakaBacker-2.8.0-linux-amd64.deb"),
        asset("SHA256SUMS")
    )

    @Test
    fun `package is chosen for the system and architecture`() {
        fun pick(windows: Boolean, arch: String) = UpdatePackages.select(release, windows, arch)?.name
        // Windows: сначала MSI, Linux: сначала AppImage — под свою архитектуру
        assertEquals("BakaBacker-2.8.0-windows-x64.msi", pick(windows = true, arch = "amd64"))
        assertEquals("BakaBacker-2.8.0-windows-arm64.exe", pick(windows = true, arch = "aarch64"))
        assertEquals("BakaBacker-2.8.0-linux-x86_64.AppImage", pick(windows = false, arch = "amd64"))
        assertEquals("BakaBacker-2.8.0-linux-x86_64.AppImage", pick(windows = false, arch = "x86_64"))
        assertEquals("BakaBacker-2.8.0-linux-aarch64.AppImage", pick(windows = false, arch = "arm64"))
        // неизвестная архитектура не даёт пакета
        assertNull(pick(windows = true, arch = "riscv64"))
    }

    @Test
    fun `fallbacks and mismatches`() {
        fun pick(assets: List<ReleaseAsset>, windows: Boolean, arch: String) = UpdatePackages.select(assets, windows, arch)?.name
        // AppImage нет — берётся пакет дистрибутива
        val debs = listOf(asset("BakaBacker-2.8.0-linux-amd64.deb"), asset("BakaBacker-2.8.0-linux-arm64.deb"))
        assertEquals("BakaBacker-2.8.0-linux-amd64.deb", pick(debs, false, "x86_64"))
        assertEquals("BakaBacker-2.8.0-linux-arm64.deb", pick(debs, false, "aarch64"))
        // файл без архитектуры в имени подходит любой машине
        assertEquals("bakabacker.deb", pick(listOf(asset("bakabacker.deb")), false, "arm64"))
        // другая архитектура в имени не подходит; архив — не пакет; без адреса файл не подходит
        assertNull(pick(listOf(asset("BakaBacker-2.8.0-linux-i686.deb")), false, "amd64"))
        assertNull(pick(listOf(asset("BakaBacker-2.8.0-linux-amd64.zip")), false, "amd64"))
        assertNull(pick(listOf(asset("BakaBacker-2.8.0-linux-amd64.deb").copy(downloadUrl = "")), false, "amd64"))
        // система в имени важнее расширения
        assertNull(pick(listOf(asset("BakaBacker-2.8.0-linux-amd64.deb")), true, "amd64"))
        assertNull(pick(listOf(asset("BakaBacker-2.8.0-windows-x64.msi")), false, "amd64"))
        assertTrue(UpdatePackages.system("setup.msi"))
        assertFalse(UpdatePackages.system("BakaBacker-linux.deb"))
        assertEquals(setOf("x64"), UpdatePackages.architectures("BakaBacker-2.8.0-x64.AppImage"))
        assertEquals(setOf("other"), UpdatePackages.architectures("BakaBacker-linux-i686.deb"))
    }

    @Test
    fun `checksum comes from the release or from the sums file`() {
        val sums = "${"a".repeat(64)}  BakaBacker-2.8.0-linux-amd64.deb\n#${"b".repeat(64)}  other\n"
        assertEquals("a".repeat(64), UpdatePackages.checksumFor(sums, "BakaBacker-2.8.0-linux-amd64.deb"))
        assertNull(UpdatePackages.checksumFor(sums, "missing.deb"))
        // sha256sum помечает двоичные файлы звёздочкой и относительным путём
        assertEquals("c".repeat(64), UpdatePackages.checksumFor(" ${"c".repeat(64)} *./sub/x.AppImage", "x.AppImage"))
        val hex = "d".repeat(64)
        assertEquals(hex, UpdatePackages.digestChecksum(asset("a.msi", "sha256:$hex")))
        assertNull(UpdatePackages.digestChecksum(asset("a.msi", "md5:abc")))
        // сумма есть в данных релиза — файл с суммами не нужен
        val pkg = UpdatePackages.toPackage(asset("a.msi", "sha256:$hex"), release)
        assertEquals(hex, pkg.sha256)
        assertNull(pkg.checksumsUrl)
        assertEquals("a.msi", pkg.fileName)
        // иначе берётся файл с суммами рядом с пакетом или общий
        val sidecar = UpdatePackages.toPackage(asset("a.msi"), listOf(asset("a.msi.sha256"), asset("SHA256SUMS")))
        assertNull(sidecar.sha256)
        assertEquals("https://x.test/a.msi.sha256", sidecar.checksumsUrl)
        assertEquals("https://x.test/SHA256SUMS", UpdatePackages.toPackage(asset("a.msi"), release).checksumsUrl)
    }
}
