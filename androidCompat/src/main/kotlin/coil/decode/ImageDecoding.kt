package coil.decode

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import coil.size.Scale
import coil.size.Size
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import java.io.IOException

/** Результат декодирования: готовый к использованию результат + признак даунсэмплинга. */
internal class DecodedImage(val value: Any, val isSampled: Boolean)

/**
 * Декодирует байты изображения (PNG/JPEG/WebP/BMP/GIF) и при необходимости уменьшает
 * до целевого размера запроса, рисуя в N32-поверхность с качественной выборкой.
 */
internal fun decodeImageBytes(bytes: ByteArray, size: Size, scale: Scale): DecodedImage {
    val image = try {
        Image.makeFromEncoded(bytes)
    } catch (t: Throwable) {
        throw IOException("Не удалось декодировать изображение (${bytes.size} байт)", t)
    }
    return image.use {
        val target = computeTargetSize(image.width, image.height, size, scale)
        if (target.first == image.width && target.second == image.height) {
            DecodedImage(image.toComposeImageBitmap(), false)
        } else {
            DecodedImage(drawDownsampled(image, target.first, target.second), true)
        }
    }
}

/**
 * Вычисляет целевой размер: FIT/FILL с сохранением пропорций; уменьшение, но не увеличение.
 * Не заданные (<= 0) стороны вычисляются из пропорций источника.
 */
internal fun computeTargetSize(
    sourceWidth: Int,
    sourceHeight: Int,
    size: Size,
    scale: Scale
): Pair<Int, Int> {
    val targetWidth = size.width
    val targetHeight = size.height
    if (targetWidth <= 0 && targetHeight <= 0) return sourceWidth to sourceHeight

    val factor = when {
        targetWidth > 0 && targetHeight > 0 -> {
            val widthFactor = targetWidth.toFloat() / sourceWidth
            val heightFactor = targetHeight.toFloat() / sourceHeight
            if (scale == Scale.FIT) minOf(widthFactor, heightFactor) else maxOf(widthFactor, heightFactor)
        }
        targetWidth > 0 -> targetWidth.toFloat() / sourceWidth
        else -> targetHeight.toFloat() / sourceHeight
    }
    if (factor >= 1f) return sourceWidth to sourceHeight

    val width = (sourceWidth * factor).toInt().coerceAtLeast(1)
    val height = (sourceHeight * factor).toInt().coerceAtLeast(1)
    return width to height
}

/** Рисует изображение в поверхность целевого размера с качественной выборкой. */
private fun drawDownsampled(image: Image, targetWidth: Int, targetHeight: Int): ImageBitmap {
    return Surface.makeRasterN32Premul(targetWidth, targetHeight).use { surface ->
        val sampling = if (targetWidth * 2 <= image.width || targetHeight * 2 <= image.height) {
            SamplingMode.MITCHELL
        } else {
            SamplingMode.LINEAR
        }
        Paint().use { paint ->
            surface.canvas.drawImageRect(
                image,
                Rect.makeXYWH(0f, 0f, image.width.toFloat(), image.height.toFloat()),
                Rect.makeXYWH(0f, 0f, targetWidth.toFloat(), targetHeight.toFloat()),
                sampling,
                paint,
                false
            )
        }
        surface.makeImageSnapshot().use { it.toComposeImageBitmap() }
    }
}
