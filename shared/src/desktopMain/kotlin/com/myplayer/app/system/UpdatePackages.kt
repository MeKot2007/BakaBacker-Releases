package com.myplayer.app.system

import com.myplayer.app.ReleaseAsset
import com.myplayer.app.UpdatePackage

/**
 * Выбор пакета обновления под систему и архитектуру из файлов релиза — чистые функции.
 * Имена пакетов: `BakaBacker-<версия>-<система>-<архитектура>.<расширение>`, например
 * `BakaBacker-2.8.0-windows-x64.msi`, `BakaBacker-2.8.0-linux-x86_64.AppImage`,
 * `BakaBacker-2.8.0-linux-amd64.deb`.
 */
internal object UpdatePackages {
    /** Форматы по предпочтению: Windows — установщик MSI, Linux — AppImage, затем пакет дистрибутива. */
    val WINDOWS_FORMATS = listOf("msi", "exe")
    val LINUX_FORMATS = listOf("AppImage", "deb")

    private val TOKEN_SPLIT = Regex("[-_ ]+")

    /** `x86_64` до разбора приводится к одному слову: иначе подчёркивание разрезало бы его на «x86» и «64». */
    private val X86_64 = Regex("x86_64", RegexOption.IGNORE_CASE)
    private val X64 = setOf("x64", "x86_64", "amd64")
    private val ARM64 = setOf("arm64", "aarch64")
    private val HEX = Regex("[0-9a-fA-F]{64}")

    /** Подходящий файл релиза или null: не та система, архитектура неизвестна или файлов нет. */
    fun select(assets: List<ReleaseAsset>, windows: Boolean, osArch: String): ReleaseAsset? {
        val wanted = architecture(osArch) ?: return null
        val formats = if (windows) WINDOWS_FORMATS else LINUX_FORMATS
        for (format in formats) {
            val candidates = assets.filter { it.downloadUrl.isNotBlank() && extension(it.name).equals(format, true) }
                .filter { system(it.name) == windows }
            // сначала файл с нужной архитектурой в имени, затем файл вовсе без архитектуры
            val found = candidates.firstOrNull { architectures(it.name) == setOf(wanted) }
                ?: candidates.firstOrNull { architectures(it.name).isEmpty() }
            if (found != null) return found
        }
        return null
    }

    /** Архитектура машины в терминах имён пакетов; null — не x64 и не arm64. */
    fun architecture(osArch: String): String? {
        val name = osArch.lowercase()
        return when (name) {
            "amd64", "x86_64", "x64" -> "x64"
            "aarch64", "arm64" -> "arm64"
            else -> null
        }
    }

    /** Архитектуры, названные в имени файла (без расширения). */
    fun architectures(name: String): Set<String> {
        val stems = X86_64.replace(name.substringBeforeLast('.'), "x64").lowercase().split(TOKEN_SPLIT)
        val found = HashSet<String>()
        for (stem in stems) {
            when {
                stem in X64 -> found += "x64"
                stem in ARM64 -> found += "arm64"
                // другая архитектура в имени (x86, armv7) не подходит ни x64, ни arm64
                stem in setOf("x86", "i386", "i686", "armv7", "armhf", "arm", "riscv64") -> found += "other"
            }
        }
        return found
    }

    /** Система пакета: из имени (`windows`/`win` или `linux`), иначе по расширению. */
    fun system(name: String): Boolean {
        val stems = name.substringBeforeLast('.').lowercase().split(TOKEN_SPLIT)
        if (stems.any { it == "windows" || it == "win" }) return true
        if (stems.any { it == "linux" }) return false
        val ext = extension(name).lowercase()
        return ext == "msi" || ext == "exe"
    }

    private fun extension(name: String): String = name.substringAfterLast('.', "")

    /** Ожидаемая SHA-256 из поля `digest` файла (`sha256:<hex>`); null — его нет. */
    fun digestChecksum(asset: ReleaseAsset): String? =
        asset.digest.trim().substringAfter("sha256:", "").trim().takeIf { HEX.matches(it) }

    /** Файл релиза с контрольными суммами (`<пакет>.sha256` или общий `SHA256SUMS`). */
    fun checksumAsset(pkg: ReleaseAsset, assets: List<ReleaseAsset>): ReleaseAsset? {
        val usable = assets.filter { it.downloadUrl.isNotBlank() }
        return usable.firstOrNull {
            it.name.equals(pkg.name + ".sha256", true) || it.name.equals(pkg.name + ".sha256sum", true)
        } ?: usable.firstOrNull { it.name.equals("SHA256SUMS", true) || it.name.equals("SHA256SUMS.txt", true) || it.name.equals("sha256sums.txt", true) }
    }

    /** Сумма файла [fileName] из текста вида `<сумма>  <имя>` (формат `sha256sum`). */
    fun checksumFor(sumsText: String, fileName: String): String? =
        sumsText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line ->
                if (line.length < 66) return@mapNotNull null
                val sum = line.take(64)
                val name = line.substring(64).trimStart(' ', '*').substringAfterLast('/')
                if (HEX.matches(sum) && name == fileName) sum else null
            }
            .firstOrNull()

    fun toPackage(asset: ReleaseAsset, assets: List<ReleaseAsset>): UpdatePackage {
        val digest = digestChecksum(asset)
        return UpdatePackage(
            fileName = asset.name,
            downloadUrl = asset.downloadUrl,
            sizeBytes = asset.sizeBytes,
            // сумма из данных релиза; если её там нет — файл с суммами скачается перед запуском
            sha256 = digest?.lowercase(),
            checksumsUrl = if (digest == null) checksumAsset(asset, assets)?.downloadUrl else null
        )
    }
}
