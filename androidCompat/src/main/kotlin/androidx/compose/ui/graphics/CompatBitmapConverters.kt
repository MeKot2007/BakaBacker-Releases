package androidx.compose.ui.graphics

import android.graphics.Bitmap
import androidx.compose.ui.graphics.toComposeImageBitmap

/**
 * Аналог androidx.compose.ui.graphics.asImageBitmap из Compose Android для растров модуля
 * совместимости: общий код вызывает bitmap.asImageBitmap() на обеих платформах без изменений.
 */
fun Bitmap.asImageBitmap(): ImageBitmap = org.jetbrains.skia.Image.makeFromBitmap(skia).toComposeImageBitmap()

/** Обратное преобразование (asAndroidBitmap()): Compose ImageBitmap → android.graphics.Bitmap. */
fun ImageBitmap.asAndroidBitmap(): Bitmap = Bitmap(asSkiaBitmap(), Bitmap.Config.ARGB_8888)
