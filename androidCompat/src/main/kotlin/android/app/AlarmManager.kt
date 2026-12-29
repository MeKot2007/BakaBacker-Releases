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
 * (в том числе свёрнуто в трей); после перезапуска приложение регистрирует их заново при старте.
 * Ожидание сверяется с «стенными часами», поэтому сон системы и перевод времени не отодвигают
 * срабатывание: пришедшее время срабатывает при первой же сверке.
 */
class AlarmManager private constructor() {
    private class Scheduled(
        /** Момент следующего срабатывания в единицах типа будильника. */
        @Volatile var triggerAt: Long,
        /** Период повторения; 0 — разовый. */
        val interval: Long,
        val type: Int
    ) {
        @Volatile
        var future: ScheduledFuture<*>? = null
    }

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
        byOperation.remove(operation)?.future?.cancel(false)
    }

    fun canScheduleExactAlarms(): Boolean = true

    var nextAlarmClock: AlarmClockInfo? = null
        private set

    private fun schedule(type: Int, triggerAtTime: Long, operation: PendingIntent, interval: Long) {
        cancel(operation)
        val scheduled = Scheduled(triggerAtTime, interval, type)
        byOperation[operation] = scheduled
        arm(scheduled, operation)
    }

    /**
     * Ожидание до срабатывания — со сверкой по «стенным часам». Таймер JVM идёт по монотонным часам
     * и стоит, пока система спит; поэтому ожидание никогда не длиннее [recheckMs], а в момент
     * срабатывания сверяется реальное время: будильник, время которого пришло во время сна
     * или перевода часов, срабатывает сразу же, а не когда «дозреет» монотонная задержка.
     */
    private fun arm(scheduled: Scheduled, operation: PendingIntent) {
        // меньше интервала сверки — чтобы ожидание закончилось ровно на цели
        val delay = minOf(remainingMs(scheduled), recheckMs - 1L)
        scheduled.future = timer.schedule({
            // будильник могли снять или перенести, пока ожидание стояло в очереди
            if (byOperation[operation] !== scheduled) return@schedule
            if (remainingMs(scheduled) > 0L) {
                arm(scheduled, operation)
            } else {
                fire(scheduled, operation)
            }
        }, delay, TimeUnit.MILLISECONDS)
    }

    /** Мс до срабатывания по часам данного типа будильника (RTC — «стенные», ELAPSED — монотонные). */
    private fun remainingMs(scheduled: Scheduled): Long {
        val isElapsed = scheduled.type == ELAPSED_REALTIME || scheduled.type == ELAPSED_REALTIME_WAKEUP
        val base = if (isElapsed) android.os.SystemClock.elapsedRealtime() else clock()
        return (scheduled.triggerAt - base).coerceAtLeast(0L)
    }

    private fun fire(scheduled: Scheduled, operation: PendingIntent) {
        if (scheduled.interval > 0L) {
            // повторяющийся: следующее срабатывание — ровно через период от прошлого
            // пропущенные за время сна периоды не навёрстываются
            var steps = 0
            do { scheduled.triggerAt += scheduled.interval } while (remainingMs(scheduled) <= 0L && ++steps < 100_000)
            arm(scheduled, operation)
        } else {
            byOperation.remove(operation, scheduled)
        }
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

        /** Интервал сверки с «стенными часами»; в проверках укорачивается, чтобы не ждать полминуты. */
        @Volatile
        internal var recheckMs: Long = 30_000L

        internal val timer = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "compat-alarms").apply { isDaemon = true }
        }

        /** «Стенные часы»; в проверках подменяется, чтобы моделировать сон и перевод времени. */
        @Volatile
        internal var clock: () -> Long = System::currentTimeMillis

        /** Ссылка на единственный экземпляр — по нему PendingIntent.cancel() снимает будильник. */
        @Volatile
        var instance: AlarmManager? = null
            private set

        val shared: AlarmManager by lazy { AlarmManager().also { instance = it } }
    }
}
