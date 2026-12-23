package android.app

import android.content.Context
import android.content.Intent
import com.myplayer.app.compat.AndroidCompatEnv

/**
 * Desktop-реализация android.app.PendingIntent: сохранённый Intent, который можно «отправить» позже
 * (будильник, кнопки уведомлений/виджета).
 *
 * send() доставляет Intent текущим приёмникам внутри процесса (registerReceiver), а если
 * приложение подключило глобальный обработчик — сначала ему.
 */
class PendingIntent private constructor(val requestCode: Int, @get:JvmName("intentProp") val intent: Intent) {
    var isCanceled: Boolean = false
        private set

    fun send() {
        if (isCanceled) throw PendingIntent.CanceledException()
        val target = Intent(intent)
        val handledByApp = AndroidCompatEnv.pendingIntentHandler?.let { runCatching { it(target) }.getOrDefault(false) } == true
        if (!handledByApp) dispatch(target)
    }

    /** Исполнение по типу: активити, сервис либо широковещательный Intent. */
    private fun dispatch(target: Intent) {
        val context = android.content.Context.getApplication()
        val host = com.myplayer.app.compat.ComponentHost
        when {
            isActivity -> context.startActivity(target)
            isService -> if (host.startService(context, target) == null) context.startActivity(target)
            else -> host.sendBroadcast(target)
        }
    }

    fun send(context: Context?, code: Int, intent: Intent?, onFinished: OnFinished?, requiredPermission: String?) = send()

    fun send(intent: Intent?, onFinished: OnFinished?, requiredPermission: String?) = send()

    fun cancel() {
        isCanceled = true
        AlarmManager.instance?.cancel(this)
    }

    fun getIntent(): Intent = intent

    /** «Отправитель интента» — на Desktop хранит тот же Intent (как PendingIntent.getIntentSender()). */
    @get:JvmName("intentSenderProp") val intentSender: android.content.IntentSender
        get() = android.content.IntentSender(intent)
    fun getIntentSender(): android.content.IntentSender = intentSender

    fun isActivity(): Boolean = isActivity
    fun isBroadcast(): Boolean = !isActivity && !isService
    fun isService(): Boolean = isService

    private var isActivity = false
    private var isService = false

    fun interface OnFinished {
        fun onSendFinished(pendingIntent: PendingIntent?, intent: Intent?, resultCode: Int, resultData: String?, resultExtras: android.os.Bundle?)
    }

    class CanceledException : Exception("Trying to use a PendingIntent that has been canceled")

    companion object {
        const val FLAG_ONE_SHOT = 1073741824
        const val FLAG_NO_CREATE = 536870912
        const val FLAG_CANCEL_CURRENT = 268435456
        const val FLAG_UPDATE_CURRENT = 134217728
        const val FLAG_IMMUTABLE = 67108864
        const val FLAG_MUTABLE = 33554432
        const val FLAG_ALLOW_UNSAFE_IMPLICIT_INTENT = 16777216

        private val registry = java.util.concurrent.ConcurrentHashMap<String, PendingIntent>()

        private fun key(requestCode: Int, intent: Intent): String =
            "$requestCode|${intent.action}|${intent.data}|${intent.`package`}|${intent.component}|${intent.type}"

        private fun obtain(context: Context?, requestCode: Int, intent: Intent, flags: Int, kind: Int): PendingIntent {
            val key = key(requestCode, intent)
            val existing = registry[key]
            if (existing != null && flags and FLAG_ONE_SHOT != 0 && existing.isCanceled) return existing
            if (existing != null && flags and FLAG_NO_CREATE != 0) return existing
            if (existing != null && flags and FLAG_CANCEL_CURRENT != 0) existing.cancel()
            if (existing != null && flags and FLAG_UPDATE_CURRENT != 0 && !existing.isCanceled) return existing
            val created = PendingIntent(requestCode, Intent(intent)).also {
                it.isActivity = kind == KIND_ACTIVITY
                it.isService = kind == KIND_SERVICE
            }
            registry[key] = created
            return created
        }

        private const val KIND_ACTIVITY = 0
        private const val KIND_BROADCAST = 1
        private const val KIND_SERVICE = 2

        fun getActivity(context: Context?, requestCode: Int, intent: Intent, flags: Int): PendingIntent =
            obtain(context, requestCode, intent, flags, KIND_ACTIVITY)

        fun getActivity(context: Context?, requestCode: Int, intent: Intent, flags: Int, options: android.os.Bundle?): PendingIntent =
            getActivity(context, requestCode, intent, flags)

        fun getActivities(context: Context?, requestCode: Int, intents: Array<out Intent>, flags: Int): PendingIntent =
            getActivity(context, requestCode, intents.lastOrNull() ?: Intent(), flags)

        fun getBroadcast(context: Context?, requestCode: Int, intent: Intent, flags: Int): PendingIntent =
            obtain(context, requestCode, intent, flags, KIND_BROADCAST)

        fun getBroadcast(context: Context?, requestCode: Int, intent: Intent, flags: Int, options: android.os.Bundle?): PendingIntent =
            getBroadcast(context, requestCode, intent, flags)

        fun getService(context: Context?, requestCode: Int, intent: Intent, flags: Int): PendingIntent =
            obtain(context, requestCode, intent, flags, KIND_SERVICE)

        fun getForegroundService(context: Context?, requestCode: Int, intent: Intent, flags: Int): PendingIntent =
            getService(context, requestCode, intent, flags)
    }
}
