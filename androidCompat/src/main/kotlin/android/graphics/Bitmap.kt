package android.graphics

import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.SamplingMode
import java.io.OutputStream

/**
 * Desktop-реализация android.graphics.Bitmap поверх org.jetbrains.skia.Bitmap.
 *
 * Память всегда выделяется как N32 premultiplied (ARGB_8888); геттеры пикселей
 * возвращают непремультиплированные ARGB-значения, как у Android.
 */
class Bitmap internal constructor(
    internal val skia: org.jetbrains.skia.Bitmap,
    private val reportedConfig: Config
) {

    /** Формат пикселей (на Desktop хранение всегда ARGB_8888; значение сообщается как у Android). */
    enum class Config {
        ALPHA_8,
        RGB_565,
        ARGB_8888
    }

    /** Форматы сжатия (PNG игнорирует качество, JPEG/WEBP — качество 0..100). */
    enum class CompressFormat {
        JPEG,
        PNG,
        WEBP
    }

    private var recycled = false
    private var generation = 1L

    /** Ширина в пикселях. */
    @get:JvmName("widthProp") val width: Int
        get() = skia.width

    /** Высота в пикселях. */
    @get:JvmName("heightProp") val height: Int
        get() = skia.height

    fun getWidth(): Int = width
    fun getHeight(): Int = height

    @get:JvmName("configProp") val config: Config
        get() = reportedConfig

    fun getConfig(): Config = config

    @get:JvmName("isRecycledProp") val isRecycled: Boolean
        get() = recycled

    fun isRecycled(): Boolean = recycled

    /** Все битмапы Desktop изменяемы: их можно передавать в Canvas(bitmap). */
    @get:JvmName("isMutableProp") val isMutable: Boolean
        get() = !recycled

    fun isMutable(): Boolean = isMutable

    val hasAlpha: Boolean
        get() = reportedConfig != Config.RGB_565

    fun hasAlpha(): Boolean = hasAlpha

    /** Размер пиксельного буфера (у Desktop-хранения равен [allocationByteCount]). */
    @get:JvmName("byteCountProp") val byteCount: Int
        get() = skia.rowBytes * skia.height

    @get:JvmName("allocationByteCountProp") val allocationByteCount: Int
        get() = byteCount

    fun getByteCount(): Int = byteCount
    fun getAllocationByteCount(): Int = allocationByteCount

    /** Плотность битмапа (Desktop — [android.content.res.DisplayMetrics.DENSITY_NONE]-подобное значение 0 по умолчанию). */
    @get:JvmName("densityProp") @set:JvmName("densityProp") var density: Int = 0

    fun getDensity(): Int = density
    fun setDensity(density: Int) {
        this.density = density
    }

    /** Идентификатор поколения: растёт при мутациях через этот API (eraseColor/setPixel/setPixels). */
    @get:JvmName("generationIdProp") val generationId: Int
        get() = generation.toInt()

    fun getGenerationId(): Int = generationId

    internal fun bumpGeneration() {
        generation++
    }

    // ---- Пиксели ----

    /** Цвет пикселя (x, y) как непремультиплированный ARGB; 0, если координаты вне битмапа (как Android). */
    fun getPixel(x: Int, y: Int): Int {
        if (x < 0 || y < 0 || x >= width || y >= height) return 0
        return premulToArgb(skia.getColor(x, y))
    }

    fun setPixel(x: Int, y: Int, color: Int) {
        require(x >= 0 && y >= 0 && x < width && y < height) {
            "Pixel ($x, $y) is out of ${width}x$height bitmap"
        }
        val pixels = intArrayOf(color)
        setPixels(pixels, 0, 1, x, y, 1, 1)
    }

    /**
     * Читает прямоугольник пикселей в [pixels] как непремультиплированные ARGB int
     * со шагом [stride] (0 или < width — плотный шаг).
     */
    fun getPixels(pixels: IntArray, offset: Int, stride: Int, x: Int, y: Int, width: Int, height: Int) {
        require(width > 0 && height > 0) { "width/height must be positive" }
        require(x >= 0 && y >= 0 && x + width <= this.width && y + height <= this.height) {
            "Requested rect is out of bitmap bounds"
        }
        val step = if (stride <= 0) width else stride
        require(offset + (height - 1) * step + width <= pixels.size) { "pixels array is too small" }
        val bytes = readN32Bytes(width, height, x, y)
        var index = 0
        for (row in 0 until height) {
            var base = offset + row * step
            for (col in 0 until width) {
                pixels[base++] = premulToArgb(
                    (bytes[index++].toInt() and 0xFF) or
                        ((bytes[index++].toInt() and 0xFF) shl 8) or
                        ((bytes[index++].toInt() and 0xFF) shl 16) or
                        ((bytes[index++].toInt() and 0xFF) shl 24)
                )
            }
        }
    }

    /** Записывает прямоугольник непремультиплированных ARGB пикселей (замещает содержимое области). */
    fun setPixels(pixels: IntArray, offset: Int, stride: Int, x: Int, y: Int, width: Int, height: Int) {
        require(width > 0 && height > 0) { "width/height must be positive" }
        val step = if (stride <= 0) width else stride
        require(offset + (height - 1) * step + width <= pixels.size) { "pixels array is too small" }
        val bytes = ByteArray(width * height * 4)
        var index = 0
        for (row in 0 until height) {
            var base = offset + row * step
            for (col in 0 until width) {
                val premul = argbToPremul(pixels[base++])
                bytes[index++] = (premul and 0xFF).toByte()
                bytes[index++] = ((premul shr 8) and 0xFF).toByte()
                bytes[index++] = ((premul shr 16) and 0xFF).toByte()
                bytes[index++] = ((premul shr 24) and 0xFF).toByte()
            }
        }
        val image = Image.makeRaster(imageInfo(width, height), bytes, width * 4)
        org.jetbrains.skia.Canvas(skia).drawImageRect(
            image,
            org.jetbrains.skia.Rect.makeWH(width.toFloat(), height.toFloat()),
            org.jetbrains.skia.Rect.makeLTRB(x.toFloat(), y.toFloat(), (x + width).toFloat(), (y + height).toFloat()),
            SamplingMode.DEFAULT,
            org.jetbrains.skia.Paint().apply { blendMode = org.jetbrains.skia.BlendMode.SRC },
            true
        )
        bumpGeneration()
    }

    /** Заливает весь битмап цветом [color]. */
    fun eraseColor(color: Int) {
        skia.erase(color)
        bumpGeneration()
    }

    /** Заливает битмап прозрачным. */
    fun erase() {
        eraseColor(0)
    }

    // ---- Копии и производные ----

    /** Копия битмапа (хранение всегда ARGB_8888; [config] влияет только на сообщаемый формат). */
    fun copy(config: Config?, isMutable: Boolean): Bitmap {
        val w = skia.width
        val h = skia.height
        val bytes = readN32Bytes(w, h, 0, 0)
        val dst = org.jetbrains.skia.Bitmap()
        dst.allocN32Pixels(w, h, opaque = false)
        check(dst.installPixels(imageInfo(w, h), bytes, w * 4)) { "Cannot copy bitmap" }
        return Bitmap(dst, config ?: Config.ARGB_8888)
    }

    fun copy(): Bitmap = copy(reportedConfig, true)

    /** Новый битмап только с альфа-каналом источника (rgb = 0). */
    fun extractAlpha(): Bitmap = extractAlpha(null, null)

    fun extractAlpha(options: IntArray?): Bitmap = extractAlpha(options, null)

    fun extractAlpha(options: IntArray?, offset: IntArray?): Bitmap {
        require(options == null) { "extractAlpha with options is not supported" }
        val w = skia.width
        val h = skia.height
        val bytes = readN32Bytes(w, h, 0, 0)
        for (i in 0 until w * h) {
            val a = bytes[i * 4 + 3].toInt() and 0xFF
            bytes[i * 4] = 0
            bytes[i * 4 + 1] = 0
            bytes[i * 4 + 2] = 0
            bytes[i * 4 + 3] = a.toByte()
        }
        val dst = org.jetbrains.skia.Bitmap()
        dst.allocN32Pixels(w, h, opaque = false)
        dst.installPixels(imageInfo(w, h), bytes, w * 4)
        if (offset != null && offset.size >= 2) {
            offset[0] = 0
            offset[1] = 0
        }
        return Bitmap(dst, Config.ALPHA_8)
    }

    // ---- Сохранение ----

    /** Кодирует битмап в PNG/JPEG/WEBP и пишет в [stream]. */
    fun compress(format: CompressFormat, quality: Int, stream: OutputStream): Boolean {
        val img = Image.makeFromBitmap(skia)
        val encodedFormat = when (format) {
            CompressFormat.PNG -> EncodedImageFormat.PNG
            CompressFormat.JPEG -> EncodedImageFormat.JPEG
            CompressFormat.WEBP -> EncodedImageFormat.WEBP
        }
        val data = img.encodeToData(encodedFormat, quality.coerceIn(0, 100)) ?: return false
        stream.write(data.bytes)
        return true
    }

    // ---- Сравнение ----

    /** Побайтовое сравнение пикселей (как Android sameAs). */
    fun sameAs(other: Bitmap?): Boolean {
        if (other == null) return false
        if (width != other.width || height != other.height) return false
        val w = width
        val h = height
        val a = readN32Bytes(w, h, 0, 0)
        val b = other.readN32Bytes(w, h, 0, 0)
        return a.contentEquals(b)
    }

    /** Освобождает нативные пиксели; битмап не использовать после recycle(). */
    fun recycle() {
        if (!recycled) {
            recycled = true
            skia.close()
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Bitmap) return false
        return skia == other.skia
    }

    override fun hashCode(): Int = skia.hashCode()

    override fun toString(): String =
        "Bitmap(${width}x${height}, $reportedConfig, ${if (recycled) "recycled" else "alive"})"

    private fun imageInfo(w: Int, h: Int): ImageInfo =
        ImageInfo.makeN32Premul(w, h)

    /** Пиксели области (N32, premultiplied) построчно; шаг строки — w * 4 байта. */
    private fun readN32Bytes(w: Int, h: Int, x: Int, y: Int): ByteArray =
        skia.readPixels(imageInfo(w, h), x, y, w * 4)
            ?: throw IllegalStateException("Cannot read pixels from ${width}x$height bitmap at ($x, $y) ${w}x$h")

    companion object {
        private fun premulToArgb(premul: Int): Int {
            val a = premul ushr 24
            if (a == 255) return premul
            if (a == 0) return 0
            val r = unpremulComponent((premul shr 16) and 0xFF, a)
            val g = unpremulComponent((premul shr 8) and 0xFF, a)
            val b = unpremulComponent(premul and 0xFF, a)
            return (a shl 24) or (r shl 16) or (g shl 8) or b
        }

        private fun unpremulComponent(component: Int, alpha: Int): Int =
            ((component * 255) / alpha).coerceAtMost(255)

        private fun argbToPremul(argb: Int): Int {
            val a = argb ushr 24
            if (a == 255) return argb
            if (a == 0) return 0
            val r = premulComponent((argb shr 16) and 0xFF, a)
            val g = premulComponent((argb shr 8) and 0xFF, a)
            val b = premulComponent(argb and 0xFF, a)
            return (a shl 24) or (r shl 16) or (g shl 8) or b
        }

        private fun premulComponent(component: Int, alpha: Int): Int =
            ((component * alpha + 127) / 255).coerceAtMost(255)

        // ---- Создание ----

        /** Новый прозрачный (изменяемый) битмап [width]×[height]. */
        fun createBitmap(width: Int, height: Int, config: Config): Bitmap =
            createBitmap(width, height, config, config != Config.RGB_565)

        fun createBitmap(width: Int, height: Int, config: Config, hasAlpha: Boolean): Bitmap {
            require(width > 0 && height > 0) { "Bitmap size must be positive: ${width}x$height" }
            val skiaBitmap = org.jetbrains.skia.Bitmap()
            skiaBitmap.allocN32Pixels(width, height, opaque = !hasAlpha)
            return Bitmap(skiaBitmap, config)
        }

        fun createBitmap(width: Int, height: Int): Bitmap = createBitmap(width, height, Config.ARGB_8888)

        /** Копия всего битмапа через масштаб/матрицу (упрощённо: только Identity и масштаб). */
        fun createBitmap(source: Bitmap, x: Int, y: Int, width: Int, height: Int): Bitmap {
            require(x >= 0 && y >= 0) { "x/y must be non-negative" }
            require(x + width <= source.width && y + height <= source.height) {
                "Requested rect ($x, $y, ${x + width}, ${y + height}) is out of ${source.width}x${source.height}"
            }
            if (x == 0 && y == 0 && width == source.width && height == source.height) {
                return source
            }
            val result = createBitmap(width, height, Config.ARGB_8888)
            val paint = org.jetbrains.skia.Paint().apply { blendMode = org.jetbrains.skia.BlendMode.SRC }
            org.jetbrains.skia.Canvas(result.skia).drawImageRect(
                Image.makeFromBitmap(source.skia),
                org.jetbrains.skia.Rect.makeLTRB(x.toFloat(), y.toFloat(), (x + width).toFloat(), (y + height).toFloat()),
                org.jetbrains.skia.Rect.makeWH(width.toFloat(), height.toFloat()),
                SamplingMode.LINEAR,
                paint,
                true
            )
            return result
        }

        fun createBitmap(source: Bitmap, x: Int, y: Int, width: Int, height: Int, matrix: Matrix?, filter: Boolean): Bitmap {
            val cropped = createBitmap(source, x, y, width, height)
            if (matrix == null || matrix.isIdentity) return cropped
            val result = createBitmap(width, height, Config.ARGB_8888)
            val canvas = org.jetbrains.skia.Canvas(result.skia)
            canvas.concat(matrix.toSkiaMatrix33())
            canvas.drawImageRect(
                Image.makeFromBitmap(cropped.skia),
                org.jetbrains.skia.Rect.makeWH(width.toFloat(), height.toFloat()),
                org.jetbrains.skia.Rect.makeWH(width.toFloat(), height.toFloat()),
                if (filter) SamplingMode.LINEAR else SamplingMode.DEFAULT,
                org.jetbrains.skia.Paint().apply { blendMode = org.jetbrains.skia.BlendMode.SRC },
                true
            )
            return result
        }

        /**
         * Масштабирует битмап в [dstWidth]×[dstHeight]; [filter] — билинейная интерполяция,
         * иначе nearest-neighbor.
         */
        fun createScaledBitmap(src: Bitmap, dstWidth: Int, dstHeight: Int, filter: Boolean): Bitmap {
            require(dstWidth > 0 && dstHeight > 0) { "Scaled size must be positive" }
            if (src.width == dstWidth && src.height == dstHeight) return src
            val result = createBitmap(dstWidth, dstHeight, Config.ARGB_8888)
            org.jetbrains.skia.Canvas(result.skia).drawImageRect(
                Image.makeFromBitmap(src.skia),
                org.jetbrains.skia.Rect.makeWH(src.width.toFloat(), src.height.toFloat()),
                org.jetbrains.skia.Rect.makeWH(dstWidth.toFloat(), dstHeight.toFloat()),
                if (filter) SamplingMode.LINEAR else SamplingMode.DEFAULT,
                org.jetbrains.skia.Paint().apply { blendMode = org.jetbrains.skia.BlendMode.SRC },
                true
            )
            return result
        }

        internal fun createFromSkia(skiaBitmap: org.jetbrains.skia.Bitmap, config: Config): Bitmap =
            Bitmap(skiaBitmap, config)
    }
}
