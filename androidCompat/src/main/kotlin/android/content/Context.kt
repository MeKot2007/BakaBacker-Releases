package android.content

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.job.JobScheduler
import android.bluetooth.BluetoothManager
import android.content.pm.PackageManager
import android.content.res.Resources
import android.media.AudioManager
import android.net.ConnectivityManager
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.os.Vibrator
import android.os.VibratorManager
import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.Executor

/**
 * Desktop-реализация android.content.Context.
 *
 * На Desktop у всего приложения один контекст: те же каталоги, тот же реестр системных сервисов.
 * «Системные сервисы» (будильник, уведомления, аудио, сеть) — настольные классы совместимости.
 */
open class Context {
    companion object {
        const val MODE_PRIVATE = 0
        const val MODE_WORLD_READABLE = 1
        const val MODE_WORLD_WRITEABLE = 2
        const val MODE_APPEND = 32768

        const val BIND_AUTO_CREATE = 1
        const val BIND_ADJUST_WITH_ACTIVITY = 128
        const val BIND_NOT_FOREGROUND = 4
        const val BIND_ABOVE_CLIENT = 8

        const val RECEIVER_EXPORTED = 0x2
        const val RECEIVER_NOT_EXPORTED = 0x4
        const val RECEIVER_VISIBLE_TO_INSTANT_APPS = 0x1

        const val VIBRATOR_SERVICE = "vibrator"
        const val VIBRATOR_MANAGER_SERVICE = "vibrator_manager"
        const val CLIPBOARD_SERVICE = "clipboard"
        const val AUDIO_SERVICE = "audio"
        const val POWER_SERVICE = "power"
        const val NOTIFICATION_SERVICE = "notification"
        const val ALARM_SERVICE = "alarm"
        const val KEYGUARD_SERVICE = "keyguard"
        const val WINDOW_SERVICE = "window"
        const val CONNECTIVITY_SERVICE = "connectivity"
        const val JOB_SCHEDULER_SERVICE = "job_scheduler"
        const val BLUETOOTH_SERVICE = "bluetooth"
        const val DOWNLOAD_SERVICE = "download"
        const val USB_SERVICE = "usb"
        const val STORAGE_SERVICE = "storage"
        const val SEARCH_SERVICE = "search"
        const val ACCESSIBILITY_SERVICE = "accessibility"
        const val ACCOUNT_SERVICE = "account"
        const val LAYOUT_INFLATER_SERVICE = "layout_inflater"
        const val TELEPHONY_SERVICE = "phone"
        const val INPUT_METHOD_SERVICE = "input_method"
        const val UI_MODE_SERVICE = "uimode"
        const val DISPLAY_SERVICE = "display"
        const val MEDIA_SESSION_SERVICE = "media_session"
        const val APPWIDGET_SERVICE = "appwidget"
        const val HARDWARE_PROPERTIES_SERVICE = "hardware_properties"

        /** Контекст приложения, если приложение его создало (Application). */
        @Volatile
        private var appContext: Context? = null

        /** Контекст по умолчанию — используется, пока приложение не создало свой (и в unit-тестах). */
        private val defaultContext: Context by lazy { Context() }

        fun getApplication(): Context = appContext ?: defaultContext

        internal fun installAppContext(context: Context) {
            appContext = context
        }
    }

    open val applicationContext: Context
        get() = appContext ?: defaultContext

    open val filesDir: File
        get() = AndroidCompatEnv.filesDir

    open val cacheDir: File
        get() = AndroidCompatEnv.cacheDir

    open val noBackupFilesDir: File
        get() = AndroidCompatEnv.filesDir

    open val codeCacheDir: File
        get() = AndroidCompatEnv.cacheDir

    /** На ПК «внешней памяти» нет — это тот же каталог данных. */
    open val externalCacheDir: File?
        get() = AndroidCompatEnv.cacheDir

    open fun getExternalFilesDir(type: String?): File = AndroidCompatEnv.filesDir

    open val packageName: String
        get() = AndroidCompatEnv.packageName

    open val mainExecutor: Executor
        get() = AndroidCompatEnv.mainExecutor

    open val resources: Resources
        get() = Resources.instance

    val contentResolver: ContentResolver by lazy { ContentResolver(this) }

    val packageManager: PackageManager
        get() = PackageManager.instance

    open fun getSharedPreferences(name: String, mode: Int): SharedPreferences = FileSharedPreferences.get(name)

    open fun <T : Any> getSystemService(serviceName: String): T {
        @Suppress("UNCHECKED_CAST")
        return SystemServices.get(serviceName) as? T ?: error("System service not available: $serviceName")
    }

    /** Сервис по классу (AlarmManager::class.java): отсутствующий сервис — ошибка, как NPE на Android. */
    open fun <T : Any> getSystemService(serviceClass: Class<T>): T =
        SystemServices.getByClass(serviceClass) ?: error("System service not available: ${serviceClass.name}")

    open fun getSystemServiceName(serviceClass: Class<*>): String? = SystemServices.nameFor(serviceClass)

    open fun checkPermission(permission: String, pid: Int, uid: Int): Int = PackageManager.PERMISSION_GRANTED
    open fun checkSelfPermission(permission: String): Int = PackageManager.PERMISSION_GRANTED
    open fun checkCallingPermission(permission: String): Int = PackageManager.PERMISSION_GRANTED
    open fun checkCallingOrSelfPermission(permission: String): Int = PackageManager.PERMISSION_GRANTED
    open fun checkUriPermission(uri: android.net.Uri, pid: Int, uid: Int, mode: Int): Int = PackageManager.PERMISSION_GRANTED
    open fun enforceCallingOrSelfPermission(permission: String, message: String?) {}
    open fun grantUriPermission(packageName: String?, uri: android.net.Uri?, modeFlags: Int) {}
    open fun revokeUriPermission(uri: android.net.Uri?, modeFlags: Int) {}

    open fun startActivity(intent: Intent) {
        // Activity общего кода (явный component) открывает ComponentHost, прочие Intent'ы — Intents
        if (!com.myplayer.app.compat.ComponentHost.tryLaunchActivity(intent)) {
            Intents.startActivity(applicationContext, intent, null)
        }
    }

    open fun startActivity(intent: Intent, options: Bundle?) {
        startActivity(intent)
    }

    /** Запуск Service общего кода в процессе приложения; null, если component — не Service. */
    open fun startService(intent: Intent): ComponentName? = com.myplayer.app.compat.ComponentHost.startService(this, intent)

    open fun stopService(intent: Intent): Boolean = com.myplayer.app.compat.ComponentHost.stopService(intent)

    open fun startForegroundService(intent: Intent): ComponentName? = startService(intent)
    open fun <T> bindService(intent: Intent, conn: ServiceConnection, flags: Int): Boolean = false
    open fun unbindService(conn: ServiceConnection) {}

    open fun startIntentSender(intent: IntentSender?, fillIn: Intent?, flagsMask: Int, flagsValues: Int, extraFlags: Int) {
        // На Desktop «отправители интентов» (SystemUI-диалоги Android) не существуют — выполняем резервный вариант
        if (fillIn != null) startActivity(fillIn)
    }

    open fun startIntentSenderForResult(
        intent: IntentSender?, requestCode: Int, fillIn: Intent?, flagsMask: Int, flagsValues: Int, extraFlags: Int
    ) {
        if (fillIn != null) startActivity(fillIn)
    }

    /** Файловые операции каталога files/. */
    open fun getDir(name: String, mode: Int): File = File(filesDir, name).apply { mkdirs() }
    open fun getDatabasePath(name: String): File = File(filesDir, "$name.db")
    open fun deleteDatabase(name: String): Boolean = File(filesDir, "$name.db").takeIf { it.exists() }?.delete() == true
    open fun openOrCreateDatabase(name: String, mode: Int, factory: Any?): File = getDatabasePath(name)

    @Throws(java.io.FileNotFoundException::class)
    open fun openFileOutput(name: String, mode: Int): FileOutputStream {
        val f = getFileStreamPath(name)
        f.parentFile?.mkdirs()
        return FileOutputStream(f, mode and MODE_APPEND != 0)
    }

    @Throws(java.io.FileNotFoundException::class)
    open fun openFileInput(name: String): FileInputStream {
        val f = getFileStreamPath(name)
        if (!f.isFile) throw java.io.FileNotFoundException(name)
        return FileInputStream(f)
    }

    open fun deleteFile(name: String): Boolean = getFileStreamPath(name).delete()
    open fun getFileStreamPath(name: String): File = File(filesDir, name)

    open fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter): Intent? =
        LocalBroadcasts.register(receiver, filter)

    open fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter, flags: Int): Intent? =
        LocalBroadcasts.register(receiver, filter)

    open fun registerReceiver(
        receiver: BroadcastReceiver?, filter: IntentFilter, broadcastPermission: String?, scheduler: Any?
    ): Intent? = LocalBroadcasts.register(receiver, filter)

    open fun registerReceiver(
        receiver: BroadcastReceiver?, filter: IntentFilter, broadcastPermission: String?, scheduler: Any?, flags: Int
    ): Intent? = LocalBroadcasts.register(receiver, filter)

    open fun unregisterReceiver(receiver: BroadcastReceiver) {
        LocalBroadcasts.unregister(receiver)
    }

    open fun sendBroadcast(intent: Intent) {
        LocalBroadcasts.send(intent)
    }

    open fun sendBroadcast(intent: Intent, receiverPermission: String?) {
        LocalBroadcasts.send(intent)
    }

    open fun sendBroadcastMultiplePermissions(intent: Intent, receiverPermissions: Array<String>?) {
        LocalBroadcasts.send(intent)
    }

    open fun sendOrderedBroadcast(intent: Intent, receiverPermission: String?) {
        LocalBroadcasts.send(intent)
    }

    open fun sendOrderedBroadcast(
        intent: Intent, receiverPermission: String?, resultReceiver: BroadcastReceiver?, scheduler: Any?,
        initialCode: Int, initialData: String?, initialExtras: Bundle?
    ) {
        LocalBroadcasts.send(intent)
    }

    open fun sendStickyBroadcast(intent: Intent) {
        LocalBroadcasts.send(intent)
    }

    open fun removeStickyBroadcast(intent: Intent) {}

    open fun getString(resId: Int): String = resources.getString(resId)
    open fun getText(resId: Int): CharSequence = resources.getText(resId)
    open fun getColor(resId: Int): Int = resources.getColor(resId)

    open val isDeviceProtectedStorage: Boolean
        get() = false

    open fun createDeviceProtectedStorageContext(): Context = this
    open fun createConfigurationContext(overrideConfiguration: Any?): Context = this
    open fun createDisplayContext(display: Any?): Context = this
    open fun createPackageContext(packageName: String?, flags: Int): Context = this
    open fun createWindowContext(type: Int, options: Bundle?): Context = this
    open fun setTheme(styleResId: Int) {}
    open fun getTheme(): Any? = null

    /** Файл из URI (file://, путь без схемы, documents-tree) либо null. */
    open fun fileFor(uri: android.net.Uri): File? = Uris.toFileOrNull(uri)

    override fun toString(): String = "Context(${AndroidCompatEnv.packageName})"
}

/** Заглушка интерфейса привязки к сервису (на Desktop сервисов нет — фоновая работа идёт в процессе приложения). */
interface ServiceConnection {
    fun onServiceConnected(name: ComponentName?, service: IBinder?)
    fun onServiceDisconnected(name: ComponentName?)
}

/** android.content.IntentSender — на Desktop представляем хранимым Intent'ом. */
class IntentSender(val intent: Intent)

/** Внутрипроцессная доставка широковещательных сообщений: реестр приёмников + фильтры. */
internal object LocalBroadcasts {
    private class Entry(val receiver: BroadcastReceiver?, val filter: IntentFilter)

    private val entries = ArrayList<Entry>()

    @Synchronized
    fun register(receiver: BroadcastReceiver?, filter: IntentFilter): Intent? {
        if (entries.none { it.receiver === receiver && it.filter === filter }) entries.add(Entry(receiver, filter))
        return null
    }

    @Synchronized
    fun unregister(receiver: BroadcastReceiver?) {
        entries.removeAll { it.receiver === receiver }
    }

    fun send(intent: Intent?) {
        if (intent == null) return
        val targets: List<Entry> = synchronized(this) { entries.filter { it.filter.matches(intent) } }
        if (targets.isEmpty()) return
        val context = Context.getApplication()
        for (e in targets) {
            if (e.receiver == null) continue
            if (AndroidCompatEnv.isMainThread) {
                runCatching { e.receiver.onReceive(context, Intent(intent)) }
                    .onFailure { android.util.Log.w("BroadcastReceiver", "Failed delivering broadcast ${intent.action}", it) }
            } else {
                AndroidCompatEnv.runOnMain {
                    runCatching { e.receiver.onReceive(context, Intent(intent)) }
                        .onFailure { android.util.Log.w("BroadcastReceiver", "Failed delivering broadcast ${intent.action}", it) }
                }
            }
        }
    }
}

/** Реестр «системных сервисов» Desktop-совместимости. */
internal object SystemServices {
    private val clipboard = ClipboardManager()
    private val audio = AudioManager()
    private val power = PowerManager()
    private val notifications = NotificationManager.instance
    private val alarms = AlarmManager.shared
    private val connectivity = ConnectivityManager()
    private val jobs = JobScheduler.instance
    private val bluetooth = BluetoothManager()

    private val byName: Map<String, Any> = mapOf(
        Context.VIBRATOR_SERVICE to Vibrator(),
        Context.VIBRATOR_MANAGER_SERVICE to VibratorManager(),
        Context.CLIPBOARD_SERVICE to clipboard,
        Context.AUDIO_SERVICE to audio,
        Context.POWER_SERVICE to power,
        Context.NOTIFICATION_SERVICE to notifications,
        Context.ALARM_SERVICE to alarms,
        Context.CONNECTIVITY_SERVICE to connectivity,
        Context.JOB_SCHEDULER_SERVICE to jobs,
        Context.BLUETOOTH_SERVICE to bluetooth
    )

    fun get(serviceName: String): Any? = byName[serviceName]

    fun nameFor(serviceClass: Class<*>): String? = byName.entries.firstOrNull { serviceClass.isInstance(it.value) }?.key

    fun <T : Any> getByClass(serviceClass: Class<T>): T? =
        byName.values.firstOrNull { serviceClass.isInstance(it) }?.let { serviceClass.cast(it) }
}
