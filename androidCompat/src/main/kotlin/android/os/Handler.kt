package android.os

import android.util.Log
import java.util.PriorityQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock
import javax.swing.SwingUtilities
import kotlin.concurrent.withLock

/** Задание очереди, которое можно отменить до его выполнения. */
internal class CancellableTask(val action: Runnable) : Runnable {
    @Volatile
    var future: ScheduledFuture<*>? = null

    @Volatile
    var cancelled = false
        private set

    @Volatile
    var completed = false
        private set

    fun cancel() {
        cancelled = true
        future?.cancel(false)
    }

    override fun run() {
        if (cancelled || completed) return
        completed = true
        action.run()
    }
}

/**
 * Desktop-реализация android.os.Looper.
 *
 * Главный Looper — это AWT Event Dispatch Thread (на нём же работает Compose Desktop), поэтому
 * Handler(Looper.getMainLooper()) выполняет код ровно там, где на Android.
 * Рабочие Looper'ы (Looper.prepare() + Looper.loop() в своём потоке) работают как на Android.
 */
class Looper private constructor(val isMainLooper: Boolean, private val looperThread: Thread) {
    private class WorkerQueue {
        private class Entry(val dueNanos: Long, val sequence: Long, val task: CancellableTask)

        private val lock = ReentrantLock()
        private val condition = lock.newCondition()
        private val queue = PriorityQueue<Entry>(compareBy<Entry> { it.dueNanos }.thenBy { it.sequence })
        private val sequence = AtomicLong()

        @Volatile
        var isQuit = false
            private set

        fun post(task: CancellableTask, delayMs: Long): CancellableTask {
            lock.withLock {
                if (isQuit) {
                    task.cancel()
                    return task
                }
                queue.add(Entry(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(delayMs.coerceAtLeast(0)), sequence.incrementAndGet(), task))
                condition.signalAll()
            }
            return task
        }

        /** Достаёт следующее задание (с ожиданием его времени) либо null после quit(). */
        fun take(): CancellableTask? {
            while (true) {
                lock.withLock {
                    if (isQuit) return null
                    val head = queue.peek()
                    if (head == null) {
                        condition.await()
                    } else {
                        val waitNanos = head.dueNanos - System.nanoTime()
                        if (waitNanos > 0) {
                            condition.awaitNanos(waitNanos)
                        } else {
                            queue.poll()
                            if (!head.task.cancelled) return head.task
                        }
                    }
                }
            }
        }

        fun quit() {
            lock.withLock {
                isQuit = true
                queue.clear()
                condition.signalAll()
            }
        }
    }

    private val workerQueue: WorkerQueue? = if (isMainLooper) null else WorkerQueue()

    val thread: Thread
        get() = if (isMainLooper) Thread.currentThread() else looperThread

    fun quit() {
        workerQueue?.quit()
    }

    fun quitSafely() {
        workerQueue?.quit()
    }

    fun isCurrentThread(): Boolean =
        if (isMainLooper) SwingUtilities.isEventDispatchThread() else Thread.currentThread() === looperThread

    internal fun post(action: Runnable, delayMs: Long): CancellableTask {
        val task = CancellableTask(action)
        if (isMainLooper) {
            if (delayMs <= 0) {
                SwingUtilities.invokeLater(task)
            } else {
                task.future = scheduler.schedule({ SwingUtilities.invokeLater(task) }, delayMs, TimeUnit.MILLISECONDS)
            }
        } else {
            return workerQueue!!.post(task, delayMs)
        }
        return task
    }

    fun getQueue(): MessageQueue = MessageQueue(this)

    companion object {
        private val scheduler = ScheduledThreadPoolExecutor(1) { r ->
            Thread(r, "compat-handler-timer").apply { isDaemon = true }
        }.apply {
            removeOnCancelPolicy = true
        }

        private val mainLooper = Looper(true, Thread.currentThread())
        private val perThread = ThreadLocal<Looper?>()

        @JvmStatic
        fun getMainLooper(): Looper = mainLooper

        @JvmStatic
        fun myLooper(): Looper? = if (SwingUtilities.isEventDispatchThread()) mainLooper else perThread.get()

        @JvmStatic
        fun prepare() {
            check(!SwingUtilities.isEventDispatchThread()) { "Main thread already has a looper" }
            check(perThread.get() == null) { "Only one Looper may be created per thread" }
            perThread.set(Looper(false, Thread.currentThread()))
        }

        /** Крутит Looper текущего (не главного) потока, пока не вызван quit(). */
        @JvmStatic
        fun loop() {
            val me = perThread.get() ?: throw RuntimeException("No Looper; Looper.prepare() wasn't called on this thread.")
            check(!me.isMainLooper) { "Main looper is driven by the UI toolkit" }
            while (true) {
                val task = me.workerQueue?.take() ?: break
                try {
                    task.run()
                } catch (t: Throwable) {
                    Log.w("Looper", "Unhandled exception in looper task", t)
                }
            }
        }

        @JvmStatic
        fun myQueue(): MessageQueue = MessageQueue(myLooper() ?: throw RuntimeException("No Looper"))
    }
}

/** android.os.MessageQueue: реальная очередь живёт в [Looper]. */
class MessageQueue(private val looper: Looper) {
    /** true, когда очередь потока Looper'а пуста и в потоке не выполняется чужое задание. */
    fun isIdle(): Boolean = looper.isCurrentThread() &&
        runCatching { java.awt.Toolkit.getDefaultToolkit().systemEventQueue.peekEvent() == null }.getOrDefault(false)
}

/** Desktop-реализация android.os.Message. */
class Message {
    var what: Int = 0
    var arg1: Int = 0
    var arg2: Int = 0
    var obj: Any? = null
    var replyTo: Messenger? = null
    var callback: Runnable? = null
    var target: Handler? = null
    private var data: Bundle? = null

    fun getData(): Bundle = data ?: Bundle().also { data = it }
    fun peekData(): Bundle? = data
    fun setData(bundle: Bundle?) {
        data = bundle
    }

    fun copyFrom(o: Message) {
        what = o.what
        arg1 = o.arg1
        arg2 = o.arg2
        obj = o.obj
        replyTo = o.replyTo
        data = o.data?.clone()
    }

    /** На Android возвращает сообщение в пул; здесь — no-op. */
    fun recycle() {}

    fun sendToTarget() {
        target?.sendMessage(this)
    }

    companion object {
        @JvmStatic
        fun obtain(): Message = Message()

        @JvmStatic
        fun obtain(orig: Message): Message = Message().also { it.copyFrom(orig) }

        @JvmStatic
        fun obtain(h: Handler?, what: Int): Message = Message().also { it.target = h; it.what = what }

        @JvmStatic
        fun obtain(h: Handler?, what: Int, obj: Any?): Message = Message().also { it.target = h; it.what = what; it.obj = obj }

        @JvmStatic
        fun obtain(h: Handler?, what: Int, arg1: Int, arg2: Int): Message =
            Message().also { it.target = h; it.what = what; it.arg1 = arg1; it.arg2 = arg2 }

        @JvmStatic
        fun obtain(h: Handler?, what: Int, arg1: Int, arg2: Int, obj: Any?): Message =
            Message().also { it.target = h; it.what = what; it.arg1 = arg1; it.arg2 = arg2; it.obj = obj }

        @JvmStatic
        fun obtain(h: Handler?, callback: Runnable?): Message = Message().also { it.target = h; it.callback = callback }
    }
}

/** android.os.Messenger: сообщения в Handler (межпроцессный обмен на Desktop не используется). */
class Messenger(private val handler: Handler) {
    fun getHandler(): Handler = handler
    fun send(message: Message) = handler.sendMessage(message)
}

/**
 * Desktop-реализация android.os.Handler: post/postDelayed/sendMessage с исполнением в потоке Looper'а.
 */
open class Handler(@get:JvmName("looperProp") val looper: Looper, private val callback: Callback?) {
    fun interface Callback {
        fun handleMessage(msg: Message): Boolean
    }

    private val pending = ConcurrentHashMap.newKeySet<CancellableTask>()

    private class PlainTask(val action: Runnable) : Runnable {
        override fun run() = action.run()
    }

    private inner class MessageTask(val message: Message) : Runnable {
        override fun run() = dispatchMessage(message)
    }

    constructor() : this(Looper.myLooper() ?: Looper.getMainLooper(), null)

    constructor(callback: Callback) : this(Looper.myLooper() ?: Looper.getMainLooper(), callback)

    constructor(looper: Looper) : this(looper, null)

    constructor(callback: Callback?, async: Boolean) : this(Looper.myLooper() ?: Looper.getMainLooper(), callback)

    fun getLooper(): Looper = looper

    /** Ставит задание в очередь Looper'а и запоминает для последующей отмены. */
    private fun submit(task: Runnable, delayMs: Long): Boolean {
        val queued = looper.post(task, delayMs)
        if (pending.size > 64) pending.removeAll { it.completed || it.cancelled }
        pending.add(queued)
        return !queued.cancelled
    }

    fun post(r: Runnable): Boolean = submit(PlainTask(r), 0)

    fun postDelayed(r: Runnable, delayMillis: Long): Boolean {
        if (delayMillis < 0) throw IllegalArgumentException("delayMillis < 0")
        return submit(PlainTask(r), delayMillis)
    }

    /** uptimeMillis — монотонная шкала SystemClock.uptimeMillis(). */
    fun postAtTime(r: Runnable, uptimeMillis: Long): Boolean = submit(PlainTask(r), uptimeMillis - SystemClock.uptimeMillis())

    fun postAtFrontOfQueue(r: Runnable): Boolean = post(r)

    /** Выполняет задание в потоке Looper'а синхронно (аналог runWithScissors). */
    fun runWithScissors(r: Runnable, timeout: Long): Boolean {
        if (looper.isCurrentThread()) {
            r.run()
            return true
        }
        val latch = java.util.concurrent.CountDownLatch(1)
        val accepted = post {
            try {
                r.run()
            } finally {
                latch.countDown()
            }
        }
        if (!accepted) return false
        return try {
            latch.await(timeout, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }

    fun sendMessage(msg: Message): Boolean = sendMessageDelayed(msg, 0)

    fun sendMessageDelayed(msg: Message, delayMillis: Long): Boolean {
        if (delayMillis < 0) throw IllegalArgumentException("delayMillis < 0")
        msg.target = this
        return submit(MessageTask(msg), delayMillis)
    }

    fun sendMessageAtTime(msg: Message, uptimeMillis: Long): Boolean {
        msg.target = this
        return submit(MessageTask(msg), uptimeMillis - SystemClock.uptimeMillis())
    }

    fun sendEmptyMessage(what: Int): Boolean = sendEmptyMessageDelayed(what, 0)

    fun sendEmptyMessageDelayed(what: Int, delayMillis: Long): Boolean = sendMessageDelayed(Message.obtain(this, what), delayMillis)

    fun sendEmptyMessageAtTime(what: Int, uptimeMillis: Long): Boolean = sendMessageAtTime(Message.obtain(this, what), uptimeMillis)

    fun dispatchMessage(msg: Message) {
        val cb = msg.callback
        if (cb != null) {
            cb.run()
            return
        }
        if (callback?.handleMessage(msg) == true) return
        handleMessage(msg)
    }

    open fun handleMessage(msg: Message) {}

    fun obtainMessage(what: Int): Message = Message.obtain(this, what)
    fun obtainMessage(what: Int, obj: Any?): Message = Message.obtain(this, what, obj)
    fun obtainMessage(what: Int, arg1: Int, arg2: Int): Message = Message.obtain(this, what, arg1, arg2)
    fun obtainMessage(what: Int, arg1: Int, arg2: Int, obj: Any?): Message = Message.obtain(this, what, arg1, arg2, obj)

    fun removeCallbacks(r: Runnable) {
        for (task in pending) {
            val run = task.action
            if (isActive(task) && run is PlainTask && run.action === r) task.cancel()
        }
    }

    fun hasCallbacks(r: Runnable): Boolean = pending.any { isActive(it) && (it.action as? PlainTask)?.action === r }

    fun removeCallbacksAndMessages(token: Any?) {
        for (task in pending) task.cancel()
        pending.clear()
    }

    fun removeMessages(what: Int) {
        for (task in pending) {
            if (isActive(task) && (task.action as? MessageTask)?.message?.what == what) task.cancel()
        }
    }

    fun hasMessages(what: Int): Boolean = pending.any { isActive(it) && (it.action as? MessageTask)?.message?.what == what }

    private fun isActive(task: CancellableTask): Boolean = !task.cancelled && !task.completed
}
