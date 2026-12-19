package android.app.job

import android.content.ComponentName
import android.os.Bundle
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Desktop-реализация android.app.job.JobInfo: описание фоновой работы общего кода.
 * Ограничения Android (сеть, заряд, Doze) на ПК не применяются — важны только задержки.
 */
class JobInfo private constructor(
    private val jobId: Int,
    private val jobService: ComponentName,
    internal val minLatencyMillis: Long,
    internal val overrideDeadlineMillis: Long,
    internal val jobExtras: Bundle,
    internal val isPeriodic: Boolean,
    internal val intervalMillis: Long
) {
    fun getId(): Int = jobId
    fun getService(): ComponentName = jobService
    fun getExtras(): Bundle = jobExtras
    fun getMinLatencyMillis(): Long = minLatencyMillis
    fun getOverrideDeadlineMillis(): Long = overrideDeadlineMillis
    fun getIntervalMillis(): Long = intervalMillis
    fun isPersisted(): Boolean = false
    fun getRequiredNetworkType(): Int = NETWORK_TYPE_NONE

    class Builder(private val jobId: Int, private val service: ComponentName) {
        private var minLatency = -1L
        private var deadline = -1L
        private var extras = Bundle()
        private var periodic = false
        private var interval = 0L

        fun setMinimumLatency(minLatencyMillis: Long): Builder = apply { minLatency = minLatencyMillis }
        fun setOverrideDeadline(deadlineMillis: Long): Builder = apply { deadline = deadlineMillis }
        fun setExtras(extras: Bundle): Builder = apply { this.extras = Bundle(extras) }
        fun setPersisted(isPersisted: Boolean): Builder = this
        fun setRequiredNetworkType(networkType: Int): Builder = this
        fun setPeriodic(intervalMillis: Long): Builder = apply { periodic = true; interval = intervalMillis }
        fun setRequiresCharging(requiresCharging: Boolean): Builder = this
        fun setRequiresBatteryNotLow(requiresBatteryNotLow: Boolean): Builder = this
        fun setRequiresDeviceIdle(requiresDeviceIdle: Boolean): Builder = this
        fun setBackoffCriteria(backoffPolicy: Int, backoffDelayMillis: Long): Builder = this
        fun setRequiresStorageNotLow(requiresStorageNotLow: Boolean): Builder = this
        fun setImportantWhileForeground(importantWhileForeground: Boolean): Builder = this

        fun build(): JobInfo = JobInfo(jobId, service, minLatency, deadline, extras, periodic, interval)
    }

    companion object {
        const val NETWORK_TYPE_NONE = 0
        const val NETWORK_TYPE_ANY = 1
        const val NETWORK_TYPE_UNMETERED = 2
        const val NETWORK_TYPE_NOT_ROAMING = 3
        const val BACKOFF_POLICY_LINEAR = 0
        const val BACKOFF_POLICY_EXPONENTIAL = 1
    }
}

/** Параметры запущенного задания. */
class JobParameters internal constructor(val jobId: Int, val extras: Bundle) {
    @Volatile
    internal var finished = false
        private set

    fun isOverrideDeadlineExpired(): Boolean = false
    fun getNetwork(): Any? = null
    fun isStopped(): Boolean = false

    internal fun markFinished() {
        finished = true
    }
}

/** android.app.job.JobService: реализуется общим кодом (отложенная фоновая работа). */
abstract class JobService : android.app.Service() {
    /** true — работа продолжается асинхронно и код сам вызовет jobFinished(). */
    abstract fun onStartJob(params: JobParameters?): Boolean
    abstract fun onStopJob(params: JobParameters?): Boolean

    private val running = ConcurrentHashMap.newKeySet<JobParameters>()

    fun jobFinished(params: JobParameters?, needsReschedule: Boolean) {
        if (params != null) {
            params.markFinished()
            running.remove(params)
        }
    }

    internal fun stopAll() {
        for (params in running.toList()) {
            if (!params.finished) onStopJob(params)
        }
        running.clear()
    }
}

/**
 * Desktop-реализация android.app.job.JobScheduler.
 *
 * Задание стартует, когда истечёт минимальная задержка (или дедлайн), и исполняется
 * в фоновом потоке приложения; периодические задания перезапускаются с заданным интервалом.
 */
class JobScheduler private constructor() {
    private class Entry(val info: JobInfo, val service: JobService, val future: ScheduledFuture<*>)

    private val jobs = ConcurrentHashMap<Int, Entry>()

    fun schedule(job: JobInfo): Int {
        val jobId = job.getId()
        cancel(jobId)
        val component = job.getService() ?: return RESULT_FAILURE
        val service = instantiate(component) ?: return RESULT_FAILURE
        val future = executor.schedule({ runJob(job, service) }, startupDelay(job), TimeUnit.MILLISECONDS)
        jobs[jobId] = Entry(job, service, future)
        return RESULT_SUCCESS
    }

    private fun startupDelay(job: JobInfo): Long = when {
        job.minLatencyMillis >= 0L -> job.minLatencyMillis
        job.overrideDeadlineMillis >= 0L -> job.overrideDeadlineMillis
        else -> 0L
    }

    private fun runJob(job: JobInfo, service: JobService) {
        val params = JobParameters(job.getId(), job.jobExtras)
        val keepsRunning = try {
            service.onStartJob(params)
        } catch (t: Throwable) {
            Log.w("JobScheduler", "Job ${job.getId()} failed", t)
            false
        }
        if (!keepsRunning) service.jobFinished(params, false)
        if (job.isPeriodic && jobs[job.getId()] != null) {
            val interval = job.intervalMillis.coerceAtLeast(1L)
            jobs[job.getId()] = Entry(job, service, executor.schedule({ runJob(job, service) }, interval, TimeUnit.MILLISECONDS))
        }
    }

    fun cancel(jobId: Int) {
        val entry = jobs.remove(jobId) ?: return
        entry.future.cancel(false)
        entry.service.stopAll()
    }

    fun cancelAll() {
        jobs.keys.toList().forEach { cancel(it) }
    }

    fun getPendingJob(jobId: Int): JobInfo? = jobs[jobId]?.info

    fun getAllPendingJobs(): List<JobInfo> = jobs.values.map { it.info }

    private fun instantiate(component: ComponentName): JobService? = try {
        val clazz = Class.forName(component.className)
        clazz.getDeclaredConstructor().apply { isAccessible = true }.newInstance() as? JobService
    } catch (e: Exception) {
        Log.w("JobScheduler", "Cannot create job service ${component.className}", e)
        null
    }

    companion object {
        const val RESULT_SUCCESS = 1
        const val RESULT_FAILURE = 0

        private val executor = Executors.newScheduledThreadPool(2) { r ->
            Thread(r, "compat-jobs").apply { isDaemon = true }
        }

        val instance: JobScheduler by lazy { JobScheduler() }
    }
}
