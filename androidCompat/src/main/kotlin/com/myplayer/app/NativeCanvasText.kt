package com.myplayer.app

import android.graphics.Paint
import androidx.compose.ui.graphics.NativeCanvas

/**
 * Отрисовка текста android.graphics.Paint прямо в холст Compose.
 *
 * На Android `drawContext.canvas.nativeCanvas` — это android.graphics.Canvas с методом drawText,
 * поэтому общий код вызывает его без импортов. На Desktop nativeCanvas — org.jetbrains.skia.Canvas,
 * у которого сигнатура другая; эти расширения объявлены в том же пакете, что и общий код,
 * поэтому вызов `nativeCanvas.drawText(текст, x, y, paint)` разрешается без правки общего кода.
 */
fun NativeCanvas.drawText(text: String, x: Float, y: Float, paint: Paint) =
    NativeCanvasText.canvas(this).drawText(text, x, y, paint)

fun NativeCanvas.drawText(text: CharSequence, start: Int, end: Int, x: Float, y: Float, paint: Paint) =
    NativeCanvasText.canvas(this).drawText(text.subSequence(start, end).toString(), x, y, paint)

fun NativeCanvas.drawText(text: CharArray, index: Int, count: Int, x: Float, y: Float, paint: Paint) =
    NativeCanvasText.canvas(this).drawText(String(text, index, count), x, y, paint)

/** Один объект-обёртка android.graphics.Canvas на Skia-холст: текст рисуется той же логикой, что и на Android. */
internal object NativeCanvasText {
    private val wrappers = java.util.IdentityHashMap<org.jetbrains.skia.Canvas, android.graphics.Canvas>()

    @Synchronized
    fun canvas(skia: androidx.compose.ui.graphics.NativeCanvas): android.graphics.Canvas =
        wrappers.getOrPut(skia) { android.graphics.Canvas(skia) }
}
