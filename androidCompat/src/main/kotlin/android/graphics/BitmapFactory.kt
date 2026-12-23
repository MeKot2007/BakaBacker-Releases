package android.graphics

import android.content.res.Resources
import android.content.res.TypedValue
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.renderComposeScene
import androidx.compose.ui.unit.Density
import org.jetbrains.skia.Image
import org.jetbrains.skia.SamplingMode
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import javax.imageio.ImageIO

/**
 * Декодирование изображений на Desktop.
 *
 * Основной декодер — Skia (PNG/JPEG/WebP/GIF/BMP/ICO); форматы, которых в ней нет, читает ImageIO
 * из JDK. VectorDrawable-ресурсы растеризуются, как это делает BitmapFactory.decodeResource на Android.
 */
internal object EncodedImageDecoder {
    private const val TAG = "BitmapFactory"

    /** Плотность, в которой растеризуются vector-ресурсы (типичный экран телефона — xxhdpi). */
    private const val VECTOR_DECODE_DENSITY = 3f

    /** Размеры закодированного изображения без полной раскодировки; null, если формат не поддерживается. */
    fun probeSize(bytes: ByteArray): Pair<Int, Int>? {
        val skia = runCatching {
            Image.makeFromEncoded(bytes).use { image ->
                if (image.width > 0 && image.height > 0) image.width to image.height else null
            }
        }.getOrNull()
        if (skia != null) return skia
        return runCatching {
            ImageIO.read(ByteArrayInputStream(bytes))?.let { image ->
                if (image.width > 0 && image.height > 0) image.width to image.height else null
            }
        }.getOrNull()
    }

    /** Полный декодинг в N32-растр; null, если формат не поддерживается. */
    fun decode(bytes: ByteArray, targetWidth: Int = 0, targetHeight: Int = 0): Bitmap? {
        val bitmap = runCatching { decodeWithSkia(bytes, targetWidth, targetHeight) }.getOrNull()
        if (bitmap != null) return bitmap
        val fallback = runCatching { decodeWithImageIo(bytes, targetWidth, targetHeight) }.getOrNull()
        if (fallback == null) Log.w(TAG, "Формат изображения не поддерживается (${bytes.size} байт)")
        return fallback
    }

    private fun decodeWithSkia(bytes: ByteArray, targetWidth: Int, targetHeight: Int): Bitmap? {
        return Image.makeFromEncoded(bytes).use { image ->
            val srcW = image.width
            val srcH = image.height
            if (srcW <= 0 || srcH <= 0) return null
            val w = if (targetWidth > 0) targetWidth else srcW
            val h = if (targetHeight > 0) targetHeight else srcH
            val target = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val sampling = if (w * 2 <= srcW || h * 2 <= srcH) SamplingMode.MITCHELL else SamplingMode.LINEAR
            org.jetbrains.skia.Canvas(target.skia).use { canvas ->
                canvas.drawImageRect(
                    image, org.jetbrains.skia.Rect.makeWH(srcW.toFloat(), srcH.toFloat()),
                    org.jetbrains.skia.Rect.makeWH(w.toFloat(), h.toFloat()), sampling, null, true
                )
            }
            target
        }
    }

    private fun decodeWithImageIo(bytes: ByteArray, targetWidth: Int, targetHeight: Int): Bitmap? {
        val image = ImageIO.read(ByteArrayInputStream(bytes)) ?: return null
        val srcW = image.width
        val srcH = image.height
        if (srcW <= 0 || srcH <= 0) return null
        val argb = image.getRGB(0, 0, srcW, srcH, null, 0, srcW)
        val source = Bitmap.createBitmap(srcW, srcH, Bitmap.Config.ARGB_8888)
        source.setPixels(argb, 0, srcW, 0, 0, srcW, srcH)
        val w = if (targetWidth > 0) targetWidth else srcW
        val h = if (targetHeight > 0) targetHeight else srcH
        if (w == srcW && h == srcH) return source
        val scaled = Bitmap.createScaledBitmap(source, w, h, true)
        source.recycle()
        return scaled
    }

    /**
     * VectorDrawable → растр размером dp × [VECTOR_DECODE_DENSITY]: вектор рисуется настоящим
     * композиционным конвейером (renderComposeScene + rememberVectorPainter), как на Android.
     */
    fun rasterizeVector(vector: ImageVector): Bitmap {
        val widthDp = vector.defaultWidth.value
        val heightDp = vector.defaultHeight.value
        val w = kotlin.math.ceil(widthDp * VECTOR_DECODE_DENSITY).toInt().coerceAtLeast(1)
        val h = kotlin.math.ceil(heightDp * VECTOR_DECODE_DENSITY).toInt().coerceAtLeast(1)
        val image = renderComposeScene(width = w, height = h, density = Density(VECTOR_DECODE_DENSITY)) {
            Image(painter = rememberVectorPainter(vector), contentDescription = null)
        }
        val target = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        org.jetbrains.skia.Canvas(target.skia).drawImage(image, 0f, 0f)
        return target
    }
}

/** Desktop-реализация android.graphics.BitmapFactory. */
object BitmapFactory {
    private const val TAG = "BitmapFactory"

    /** Опции декодирования (поля, которые читает и пишет общий код). */
    class Options {
        var inJustDecodeBounds: Boolean = false
        var inSampleSize: Int = 0
        var inPreferredConfig: Bitmap.Config? = null
        var inMutable: Boolean = false
        var inDither: Boolean = false
        var inScaled: Boolean = true
        var inDensity: Int = 0
        var inTargetDensity: Int = 0
        var inScreenDensity: Int = 0
        var inPremultiplied: Boolean = true
        var outWidth: Int = -1
        var outHeight: Int = -1
        var outMimeType: String? = null
        val outConfig: Bitmap.Config? get() = null
    }

    fun decodeFile(pathName: String?): Bitmap? = decodeFile(pathName, null)

    fun decodeFile(pathName: String?, opts: Options?): Bitmap? {
        if (pathName == null) return null
        val bytes = runCatching { File(pathName).readBytes() }.getOrNull() ?: return null
        return decodeBytes(bytes, opts)
    }

    fun decodeResource(res: Resources, id: Int): Bitmap? = decodeResource(res, id, null)

    fun decodeResource(res: Resources, id: Int, opts: Options?): Bitmap? {
        val entry = android.content.res.DesktopResources.entry(id)
        if (entry == null) {
            Log.w(TAG, "Drawable-ресурс $id не найден")
            return null
        }
        if (entry.isXml) {
            // VectorDrawable: растр размером dp × 3 (как на телефоне); опции размера не применяются
            if (opts?.inJustDecodeBounds == true) return null
            val vector = android.content.res.DesktopResources.imageVector(id) ?: return null
            val bitmap = EncodedImageDecoder.rasterizeVector(vector)
            opts?.let { it.outWidth = bitmap.width; it.outHeight = bitmap.height }
            return bitmap
        }
        val bytes = android.content.res.DesktopResources.openBytes(id) ?: return null
        return decodeBytes(bytes, opts)
    }

    fun decodeResourceStream(
        res: Resources?,
        value: TypedValue?,
        stream: InputStream?,
        pad: Rect?,
        opts: Options?
    ): Bitmap? = decodeStream(stream, pad, opts)

    fun decodeByteArray(data: ByteArray, offset: Int, length: Int): Bitmap? = decodeByteArray(data, offset, length, null)

    fun decodeByteArray(data: ByteArray, offset: Int, length: Int, opts: Options?): Bitmap? {
        if (offset < 0 || length < 0 || offset + length > data.size) {
            throw ArrayIndexOutOfBoundsException("offset=$offset length=$length size=${data.size}")
        }
        val slice = if (offset == 0 && length == data.size) data else data.copyOfRange(offset, offset + length)
        return decodeBytes(slice, opts)
    }

    fun decodeStream(stream: InputStream?): Bitmap? = decodeStream(stream, null, null)

    fun decodeStream(stream: InputStream?, outPadding: Rect?, opts: Options?): Bitmap? {
        if (stream == null) return null
        val bytes = runCatching { stream.use { it.readBytes() } }.getOrNull() ?: return null
        return decodeBytes(bytes, opts)
    }

    private fun decodeBytes(bytes: ByteArray, opts: Options?): Bitmap? {
        if (bytes.isEmpty()) return null
        val size = EncodedImageDecoder.probeSize(bytes)
        if (size == null) {
            Log.w(TAG, "Не удалось определить размер изображения (${bytes.size} байт)")
            return null
        }
        // inSampleSize <= 1 на Android означает «без даунсэмплинга»
        val sample = (opts?.inSampleSize ?: 0).coerceAtLeast(1)
        val w = (size.first / sample).coerceAtLeast(1)
        val h = (size.second / sample).coerceAtLeast(1)
        if (opts != null) {
            opts.outWidth = w
            opts.outHeight = h
        }
        if (opts?.inJustDecodeBounds == true) return null
        return EncodedImageDecoder.decode(bytes, w, h)
    }
}
