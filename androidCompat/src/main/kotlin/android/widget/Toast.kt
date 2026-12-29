package android.widget

import android.content.Context
import com.myplayer.app.compat.AndroidCompatEnv

/**
 * Desktop-реализация android.widget.Toast.
 *
 * Показ подключается десктопным приложением через AndroidCompatEnv.toastSink (оверлей поверх окна);
 * если «синк» не установлен (unit-тесты, консольный запуск), сообщение уходит в лог.
 */
class Toast private constructor(private val text: CharSequence, private val long: Boolean) {
    fun show() {
        val sink = AndroidCompatEnv.toastSink
        if (sink == null) {
            android.util.Log.i("Toast", text.toString())
            return
        }
        AndroidCompatEnv.runOnMain {
            runCatching { sink(text, long) }.onFailure { android.util.Log.w("Toast", "Toast sink failed", it) }
        }
    }

    fun cancel() {}

    fun getDuration(): Int = if (long) LENGTH_LONG else LENGTH_SHORT

    companion object {
        const val LENGTH_SHORT = 0
        const val LENGTH_LONG = 1

        @JvmStatic
        fun makeText(context: Context?, text: CharSequence?, duration: Int): Toast =
            Toast(text ?: "", duration >= LENGTH_LONG)

        @JvmStatic
        fun makeText(context: Context?, resId: Int, duration: Int): Toast =
            Toast(context?.resources?.getText(resId) ?: "", duration >= LENGTH_LONG)
    }
}
