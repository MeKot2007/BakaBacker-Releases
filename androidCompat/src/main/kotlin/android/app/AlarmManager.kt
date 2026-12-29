package android.app

import com.myplayer.app.compat.AndroidCompatEnv
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Desktop-реализация android.app.AlarmManager.
 *
 * Будильники исполняются таймерами внутри процесса приложения: приложение должно быть запущено
 * (в том числе свёрнуто в трей). Для срабатывания по расписанию после перезапуска десктопный
 * планировщик будильников хранит их сам и регистрирует их заново при старте.
 */
class AlarmManager private constructor() {
    private class Scheduled(val future: ScheduledFuture<*>, val triggerAt: Long)

    private val byOperation = ConcurrentHashMap<PendingIntent, Scheduled>()

    fun set(type: Int, triggerAtTime: Long, operation: PendingIntent) = schedule(type, triggerAtTime, operation, 0L)

    fun setInexactRepeating(type: Int, triggerAtTime: Long, intervalMillis: Long, operation: PendingIntent) =
        schedule(type, triggerAtTime, operation, intervalMillis)

    fun setRepeating(type: Int, triggerAtTime: Long, intervalMillis: Long, operation: PendingIntent) =
        schedule(type, triggerAtTime, operation, intervalMillis)

    fun setAndAllowWhileIdle(type: Int, triggerAtTime: Long, operation: PendingIntent) = schedule(type, triggerAtTime, operation, 0L)

    fun setExact(type: Int, triggerAtTime: Long, operation: PendingIntent) = schedule(type, triggerAtTime, operation, 0L)

    fun setExactAndAllowWhileIdle(type: Int, triggerAtTime: Long, operation: PendingIntent) = schedule(type, triggerAtTime, operation, 0L)

    fun setAlarmClock(info: AlarmClockInfo, operation: PendingIntent) {
        nextAlarmClock = info
        schedule(RTC_WAKEUP, info.triggerTime, operation, 0L)
    }

    fun cancel(operation: PendingIntent) {
        byOperation.remove(operation)?.let { it.future.cancel(false) }
    }

    fun canScheduleExactAlarms(): Boolean = true

    var nextAlarmClock: AlarmClockInfo? = null
        private set

    private fun schedule(type: Int, triggerAtTime: Long, operation: PendingIntent, interval: Long) {
        cancel(operation)
        // RTC_WAKEUP/RTC задают время по «стенным часам», ELAPSED_REALTIME — монотонное
        val isElapsed = type == ELAPSED_REALTIME || type == ELAPSED_REALTIME_WAKEUP
        val base = if (isElapsed) android.os.SystemClock.elapsedRealtime() else System.currentTimeMillis()
        val delay = (triggerAtTime - base).coerceAtLeast(0L)
        val executor = timer
        val future = if (interval > 0L) {
            executor.scheduleAtFixedRate({ fire(operation, interval) }, delay, interval, TimeUnit.MILLISECONDS)
        } else {
            executor.schedule({ fire(operation, 0L) }, delay, TimeUnit.MILLISECONDS)
        }
        byOperation[operation] = Scheduled(future, triggerAtTime)
    }

    private fun fire(operation: PendingIntent, interval: Long) {
        if (interval <= 0L) byOperation.remove(operation)
        AndroidCompatEnv.runOnMain {
            try {
                operation.send()
            } catch (e: PendingIntent.CanceledException) {
                android.util.Log.i("AlarmManager", "Skipped canceled alarm: ${operation.intent}")
            } catch (t: Throwable) {
                android.util.Log.w("AlarmManager", "Alarm delivery failed: ${operation.intent}", t)
            }
        }
    }

    class AlarmClockInfo(val triggerTime: Long, val showIntent: PendingIntent?) {
        val tag: String? = null
    }

    companion object {
        const val RTC_WAKEUP = 0
        const val RTC = 1
        const val ELAPSED_REALTIME_WAKEUP = 2
        const val ELAPSED_REALTIME = 3
        const val WINDOW_EXACT = -1
        const val WINDOW_HEURISTIC = -1

        private val timer = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "compat-alarms").apply { isDaemon = true }
        }

        /** Ссылка на единственный экземпляр — по нему PendingIntent.cancel() снимает будильник. */
        @Volatile
        var instance: AlarmManager? = null
            private set

        val shared: AlarmManager by lazy { AlarmManager().also { instance = it } }
    }
}
