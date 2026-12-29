package androidx.core.content

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import java.io.File
import java.util.concurrent.Executor

/**
 * Desktop-реализация androidx.core.content.ContextCompat (функции, которыми пользуется общий код).
 *
 * Разрешения на ПК не запрашиваются и всегда считаются выданными.
 */
object ContextCompat {
    const val RECEIVER_EXPORTED = 0x2
    const val RECEIVER_NOT_EXPORTED = 0x4
    const val RECEIVER_VISIBLE_TO_INSTANT_APPS = 0x1

    fun checkSelfPermission(context: Context, permission: String): Int = context.checkSelfPermission(permission)

    fun startActivity(context: Context, intent: Intent, options: android.os.Bundle?) {
        context.startActivity(intent, options)
    }

    fun startForegroundService(context: Context, intent: Intent): ComponentName? = context.startForegroundService(intent)

    fun registerReceiver(
        context: Context,
        receiver: BroadcastReceiver?,
        filter: IntentFilter,
        flags: Int
    ): Intent? = context.registerReceiver(receiver, filter, flags)

    fun getMainExecutor(context: Context): Executor = context.mainExecutor

    fun getFileStreamPath(context: Context, name: String): File = context.getFileStreamPath(name)

    fun getCodeCacheDir(context: Context): File = context.codeCacheDir

    fun getExternalCacheDirs(context: Context): Array<File?> = arrayOf(context.externalCacheDir)

    fun getExternalFilesDirs(context: Context, type: String?): Array<File?> = arrayOf(context.getExternalFilesDir(type))

    fun getObbDirs(context: Context): Array<File?> = arrayOf(context.filesDir)

    fun getDataDir(context: Context): File = context.filesDir.parentFile ?: context.filesDir

    fun isDeviceProtectedStorage(context: Context): Boolean = false

    fun createDeviceProtectedStorageContext(context: Context): Context = context
}
