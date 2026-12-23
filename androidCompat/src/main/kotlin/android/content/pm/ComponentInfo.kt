package android.content.pm

/** android.content.pm.PackageItemInfo: базовые сведения о компоненте манифеста. */
open class PackageItemInfo {
    var name: String? = null
    var packageName: String? = null
    var enabled: Boolean = true
    var exported: Boolean = false
    var metaData: android.os.Bundle? = null

    fun loadLabel(pm: PackageManager?): CharSequence = name ?: ""

    override fun toString(): String = "PackageItemInfo{$packageName/$name}"
}

/** android.content.pm.ComponentInfo: компонент, работающий в своём процессе. */
open class ComponentInfo : PackageItemInfo() {
    var processName: String? = null
}

/** android.content.pm.ActivityInfo: сведения об Activity (для resolveActivity). */
class ActivityInfo : ComponentInfo() {
    companion object {
        const val FLAG_EXCLUDE_FROM_RECENTS = 0x00800000
        const val FLAG_SHOW_ON_LOCK_SCREEN = 0x00000400
        const val FLAG_ALLOW_TASK_REPARENTING = 0x00000040
        const val LAUNCH_MULTIPLE = 0
        const val LAUNCH_SINGLE_TOP = 1
        const val LAUNCH_SINGLE_TASK = 2
        const val LAUNCH_SINGLE_INSTANCE = 3
        const val SCREEN_ORIENTATION_UNSPECIFIED = -1
        const val SCREEN_ORIENTATION_PORTRAIT = 1
        const val SCREEN_ORIENTATION_LANDSCAPE = 0
        const val SCREEN_ORIENTATION_SENSOR = 4
        const val PARENT_ACTIVITY = "android.support.PARENT_ACTIVITY"
    }

    var targetActivity: String? = null
    var launchMode: Int = LAUNCH_MULTIPLE
    var screenOrientation: Int = SCREEN_ORIENTATION_UNSPECIFIED
    var taskAffinity: String? = packageName
}

/** android.content.pm.ServiceInfo: сведения о Service, включая тип foreground-сервиса. */
class ServiceInfo : ComponentInfo() {
    companion object {
        const val FOREGROUND_SERVICE_TYPE_NONE = 0
        const val FOREGROUND_SERVICE_TYPE_MANIFEST = -1
        const val FOREGROUND_SERVICE_TYPE_DATA_SYNC = 1
        const val FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK = 2
        const val FOREGROUND_SERVICE_TYPE_PHONE_CALL = 4
        const val FOREGROUND_SERVICE_TYPE_LOCATION = 8
        const val FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE = 16
        const val FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION = 32
        const val FOREGROUND_SERVICE_TYPE_CAMERA = 64
        const val FOREGROUND_SERVICE_TYPE_MICROPHONE = 128
        const val FOREGROUND_SERVICE_TYPE_HEALTH = 256
        const val FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING = 512
        const val FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED = 1024
        const val FOREGROUND_SERVICE_TYPE_SHORT_SERVICE = 2048
        const val FOREGROUND_SERVICE_TYPE_SPECIAL_USE = 1073741824
    }

    var foregroundServiceType: Int = FOREGROUND_SERVICE_TYPE_MANIFEST
    var permission: String? = null
}
