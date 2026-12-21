package android.content.pm

import android.content.ComponentName
import android.content.Intent
import android.content.VersionedPackage
import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File

/** Desktop-реализация android.content.pm.PackageInfo. */
class PackageInfo {
    var packageName: String? = null
    var versionName: String? = null
    var versionCode: Long = 0L
    var firstInstallTime: Long = 0L
    var lastUpdateTime: Long = 0L
}

/** Desktop-реализация android.content.pm.ApplicationInfo. */
class ApplicationInfo {
    var packageName: String? = null
    var name: String? = null
    var dataDir: String? = null
    var sourceDir: String? = null
    var enabled: Boolean = true
    var flags: Int = 0
}

/** Desktop-реализация android.content.pm.ResolveInfo (сервис не может разрешить Intent — только сам себе). */
class ResolveInfo {
    var activityInfo: Any? = null
    fun loadLabel(): CharSequence = ""
}

/**
 * Desktop-реализация android.content.pm.PackageManager.
 *
 * «Пакет» на Desktop — само приложение; разрешения всегда предоставлены (системы разрешений нет),
 * установка из неизвестных источников возможна всегда (обновление через AppUpdater).
 */
class PackageManager private constructor() {
    companion object {
        const val PERMISSION_GRANTED = 0
        const val PERMISSION_DENIED = -1
        const val GET_META_DATA = 128
        const val GET_ACTIVITIES = 1
        const val GET_SIGNATURES = 64
        const val MATCH_DEFAULT_ONLY = 0x00010000

        /** Версия приложения, которую выставляет десктопный запуск (аналог versionName/versionCode). */
        @Volatile
        var appVersionName: String = "2.9"

        @Volatile
        var appVersionCode: Long = 29L

        val instance: PackageManager by lazy { PackageManager() }
    }

    private fun packageInfo(): PackageInfo = PackageInfo().apply {
        packageName = AndroidCompatEnv.packageName
        versionName = appVersionName
        versionCode = appVersionCode
        firstInstallTime = firstInstallTime()
        lastUpdateTime = appUpdateTime()
    }

    @Volatile
    private var cachedInstallTime: Long = 0L

    /**
     * Время «установки» приложения, мс. На Android его выдаёт система, и общий код по нему
     * узнаёт повторную установку (после сброса данных снова показывается онбординг). На Desktop
     * это время создания метки в каталоге данных: она не меняется при обновлении приложения
     * и исчезает вместе с данными.
     */
    private fun firstInstallTime(): Long = synchronized(this) {
        cachedInstallTime.takeIf { it > 0L }?.let { return@synchronized it }
        val marker = File(AndroidCompatEnv.appDir, INSTALL_MARKER)
        val stored = runCatching { if (marker.isFile) marker.readText().trim().toLong() else 0L }.getOrDefault(0L)
        val value = stored.takeIf { it > 0L } ?: System.currentTimeMillis().also { now ->
            runCatching {
                marker.parentFile?.mkdirs()
                marker.writeText(now.toString())
            }
        }
        cachedInstallTime = value
        value
    }

    /** Время последнего обновления — время сборки кода приложения (файла с этим классом). */
    private fun appUpdateTime(): Long = runCatching {
        File(PackageManager::class.java.protectionDomain.codeSource.location.toURI()).lastModified()
    }.getOrDefault(0L).takeIf { it > 0L } ?: cachedInstallTime

    private val INSTALL_MARKER = ".installed"

    fun getPackageInfo(packageName: String?, flags: Int): PackageInfo = packageInfo()

    fun getPackageInfo(versionedPackage: VersionedPackage?, flags: Int): PackageInfo = packageInfo()

    fun getPackageInfo(packageName: String?, flags: PackageInfoFlags): PackageInfo = packageInfo()

    fun getApplicationInfo(packageName: String?, flags: Int): ApplicationInfo = ApplicationInfo().apply {
        this.packageName = AndroidCompatEnv.packageName
        name = AndroidCompatEnv.appName
        dataDir = AndroidCompatEnv.appDir.absolutePath
    }

    fun canRequestPackageInstalls(): Boolean = true

    fun canRequestPackageInstalls(packageName: String?): Boolean = true

    fun checkPermission(permName: String?, pkgName: String?): Int = PERMISSION_GRANTED

    fun hasSystemFeature(name: String?): Boolean = false

    fun getLaunchIntentForPackage(packageName: String?): Intent? = null

    fun resolveActivity(intent: Intent?, flags: Int): ResolveInfo? = null

    fun queryIntentActivities(intent: Intent?, flags: Int): List<ResolveInfo> = emptyList()

    fun resolveService(intent: Intent?, flags: Int): ResolveInfo? = null

    fun queryBroadcastReceivers(intent: Intent?, flags: Int): List<ResolveInfo> = emptyList()

    fun getInstalledPackages(flags: Int): List<PackageInfo> = listOf(packageInfo())

    fun setInstallerPackage(targetPackage: String?, installerPackageName: String?) {}

    /** android.content.pm.PackageInfoFlags (API 33+): обёртка над битовой маской флагов. */
    class PackageInfoFlags private constructor(val value: Long) {
        companion object {
            fun of(flags: Long): PackageInfoFlags = PackageInfoFlags(flags)
        }

        override fun equals(other: Any?): Boolean = other is PackageInfoFlags && other.value == value
        override fun hashCode(): Int = value.hashCode()
        override fun toString(): String = "PackageInfoFlags($value)"
    }
}
