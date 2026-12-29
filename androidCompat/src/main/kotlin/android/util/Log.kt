package android.util

import com.myplayer.app.compat.AndroidCompatEnv

/**
 * Desktop-реализация android.util.Log: уровни те же, вывод — на консоль (stderr для W/E),
 * либо в приёмник, который подключило приложение (например, файл лога).
 */
object Log {
    const val VERBOSE = 2
    const val DEBUG = 3
    const val INFO = 4
    const val WARN = 5
    const val ERROR = 6
    const val ASSERT = 7

    /** Всё, что ниже этого уровня, отбрасывается. */
    @Volatile
    var minLevel: Int = DEBUG

    fun v(tag: String?, msg: String): Int = println(VERBOSE, tag, msg, null)
    fun v(tag: String?, msg: String?, tr: Throwable?): Int = println(VERBOSE, tag, msg, tr)
    fun d(tag: String?, msg: String): Int = println(DEBUG, tag, msg, null)
    fun d(tag: String?, msg: String?, tr: Throwable?): Int = println(DEBUG, tag, msg, tr)
    fun i(tag: String?, msg: String): Int = println(INFO, tag, msg, null)
    fun i(tag: String?, msg: String?, tr: Throwable?): Int = println(INFO, tag, msg, tr)
    fun w(tag: String?, msg: String): Int = println(WARN, tag, msg, null)
    fun w(tag: String?, msg: String?, tr: Throwable?): Int = println(WARN, tag, msg, tr)
    fun w(tag: String?, tr: Throwable?): Int = println(WARN, tag, "", tr)
    fun e(tag: String?, msg: String?): Int = println(ERROR, tag, msg, null)
    fun e(tag: String?, msg: String?, tr: Throwable?): Int = println(ERROR, tag, msg, tr)
    fun wtf(tag: String?, msg: String?): Int = println(ASSERT, tag, msg, null)
    fun wtf(tag: String?, msg: String?, tr: Throwable?): Int = println(ASSERT, tag, msg, tr)

    fun getStackTraceString(tr: Throwable?): String {
        if (tr == null) return ""
        val sw = java.io.StringWriter(256)
        tr.printStackTrace(java.io.PrintWriter(sw))
        return sw.toString()
    }

    fun isLoggable(tag: String?, level: Int): Boolean = level >= minLevel

    private fun println(priority: Int, tag: String?, msg: String?, tr: Throwable?): Int {
        if (priority < minLevel) return 0
        val label = when (priority) {
            VERBOSE -> "V"
            DEBUG -> "D"
            INFO -> "I"
            WARN -> "W"
            ERROR -> "E"
            else -> "A"
        }
        val text = buildString {
            if (msg != null) append(msg)
            if (tr != null) {
                if (isNotEmpty()) append('\n')
                append(getStackTraceString(tr))
            }
        }
        val sink = AndroidCompatEnv.logSink
        if (sink != null) {
            runCatching { sink(priority, tag ?: "", text) }
        } else {
            val line = "$label/${tag.orEmpty()}: $text"
            if (priority >= WARN) System.err.println(line) else System.out.println(line)
        }
        return 0
    }
}
