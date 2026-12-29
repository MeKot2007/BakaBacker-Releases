package android.graphics

import android.content.ContentResolver
import android.content.res.Resources
import android.net.Uri
import android.util.Log
import android.util.Size
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.ByteBuffer

/**
 * Desktop-реализация android.graphics.ImageDecoder (API 28+).
 *
 * Декодирует PNG/JPEG/WebP/GIF/BMP через Skia (и ImageIO как резерв), уменьшая до целевого
 * размера ([setTargetSize]) качественной передискретизацией. «Аппаратные» растры на ПК те же, что программные.
 */
class ImageDecoder private constructor(private val source: Source) {

    /** Источник данных: байты уже прочитаны (файл, content-URI или ресурс). */
    class Source internal constructor(internal val bytes: ByteArray) : java.io.Closeable {
        override fun close() {}
    }

    /** Сведения о картинке, известные из заголовка. */
    class ImageInfo(val size: Size) {
        val mimeType: String? = null
        val colorSpace: Any? = null
    }

    /** Обратный вызов после чтения заголовка: здесь задаются целевой размер и аллокатор. */
    fun interface OnHeaderDecodedListener {
        fun onHeaderDecoded(decoder: ImageDecoder, info: ImageInfo, source: Source)
    }

    private var targetWidth = 0
    private var targetHeight = 0
    private var headerDecoded = false

    /** Тип памяти растра: [ALLOCATOR_SOFTWARE] или [ALLOCATOR_HARDWARE] — на Desktop без разницы. */
    var allocator: Int = ALLOCATOR_SOFTWARE

    fun setAllocator(allocator: Int): ImageDecoder = apply { this.allocator = allocator }

    var isMutableRequired: Boolean = false
        private set

    fun setMutableRequired(mutable: Boolean): ImageDecoder = apply { isMutableRequired = mutable }

    var isUnpremultipliedRequired: Boolean = false
        private set

    fun setUnpremultipliedRequired(required: Boolean): ImageDecoder = apply { isUnpremultipliedRequired = required }

    /** Целевой размер; после заголовка менять нельзя. */
    fun setTargetSize(width: Int, height: Int): ImageDecoder = apply {
        check(!headerDecoded) { "setTargetSize cannot be called after decoding the header" }
        targetWidth = width
        targetHeight = height
    }

    fun setTargetColorSpace(colorSpace: Any?): ImageDecoder = this

    fun setCrop(rect: Rect?): ImageDecoder = apply {
        rect?.let { setTargetSize(it.width(), it.height()) }
    }

    fun setOnPartialImageListener(listener: OnPartialImageListener?): ImageDecoder = this

    fun setPostProcessor(postProcessor: PostProcessor?): ImageDecoder = this

    /** Частично повреждённые данные: на Desktop декодирование либо удаётся целиком, либо нет. */
    fun interface OnPartialImageListener {
        fun onPartialImage(e: DecodeException): Boolean
    }

    fun interface PostProcessor {
        fun postProcess(canvas: Canvas): Int
    }

    class DecodeException internal constructor(message: String, cause: Throwable?) : Exception(message, cause)

    companion object {
        private const val TAG = "ImageDecoder"

        const val ALLOCATOR_SOFTWARE = 1
        const val ALLOCATOR_HARDWARE = 2

        fun createSource(res: Resources, id: Int): Source {
            val bytes = android.content.res.DesktopResources.openBytes(id)
                ?: throw FileNotFoundException("Resource $id not found")
            return Source(bytes)
        }

        @Throws(FileNotFoundException::class)
        fun createSource(cr: ContentResolver, uri: Uri): Source {
            val bytes = cr.openInputStream(uri)?.use { it.readBytes() }
                ?: throw FileNotFoundException("Cannot open $uri")
            return Source(bytes)
        }

        fun createSource(byteBuffer: ByteBuffer): Source {
            val bytes = ByteArray(byteBuffer.remaining())
            byteBuffer.get(bytes)
            return Source(bytes)
        }

        fun createSource(data: ByteArray, offset: Int, length: Int): Source = Source(data.copyOfRange(offset, offset + length))

        fun createSource(pathname: String): Source = Source(java.io.File(pathname).readBytes())

        /** Декодирует источник; слушатель вызывается после чтения заголовка (размер уже известен). */
        fun decodeBitmap(src: Source, listener: OnHeaderDecodedListener, params: Any?): Bitmap = decodeBitmap(src, listener)

        fun decodeBitmap(src: Source, listener: OnHeaderDecodedListener): Bitmap {
            val size = EncodedImageDecoder.probeSize(src.bytes)
                ?: throw DecodeException("Не удалось прочитать заголовок изображения (${src.bytes.size} байт)", null)
            val decoder = ImageDecoder(src)
            val info = ImageInfo(Size(size.first, size.second))
            listener.onHeaderDecoded(decoder, info, src)
            decoder.headerDecoded = true
            val bitmap = EncodedImageDecoder.decode(src.bytes, decoder.targetWidth, decoder.targetHeight)
            if (bitmap == null) {
                Log.w(TAG, "ImageDecoder: формат не поддерживается (${src.bytes.size} байт)")
                throw DecodeException("Не удалось декодировать изображение", null)
            }
            return bitmap
        }

        /** Одноразовый переходник для InputStream (аналог createSource(ContentResolver, InputStream)). */
        fun createSource(cr: ContentResolver?, inputStream: InputStream?): Source = Source(inputStream?.use { it.readBytes() } ?: ByteArray(0))
    }
}
