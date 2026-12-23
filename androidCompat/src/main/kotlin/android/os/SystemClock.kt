package android.os

import java.lang.management.ManagementFactory

/**
 * Desktop-реализация android.os.SystemClock.
 *
 * elapsedRealtime() — монотонные миллисекунды от произвольной точки (включая «сон» процесса),
 * как и на Android: подходит для таймингов игр и измерения интервалов.
 */
object SystemClock {
    private val bootNanos = System.nanoTime()

    fun elapsedRealtime(): Long = (System.nanoTime() - bootNanos) / 1_000_000L

    fun elapsedRealtimeNanos(): Long = System.nanoTime() - bootNanos

    fun uptimeMillis(): Long = elapsedRealtime()

    fun currentThreadTimeMillis(): Long = ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime() / 1_000_000L

    fun currentThreadTimeNanos(): Long = ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime()

    fun sleep(ms: Long) {
        if (ms <= 0) return
        val deadline = uptimeMillis() + ms
        var remaining = ms
        try {
            do {
                Thread.sleep(remaining)
                remaining = deadline - uptimeMillis()
            } while (remaining > 0)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }
}
