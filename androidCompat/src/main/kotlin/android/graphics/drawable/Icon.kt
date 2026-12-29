package android.graphics.drawable

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri

/** Desktop-реализация android.graphics.drawable.Icon: растр, ресурс либо данные — источник пиктограммы. */
class Icon private constructor(
    internal val type: Int,
    internal val bitmap: Bitmap?,
    internal val resId: Int,
    internal val data: ByteArray?,
    internal val uri: Uri?
) {
    fun getType(): Int = type

    fun getBitmap(): Bitmap? = bitmap

    fun getResId(): Int = resId

    fun getUri(): Uri? = uri

    override fun toString(): String = when (type) {
        TYPE_RESOURCE -> "Icon(typ=RESOURCE res=$resId)"
        TYPE_BITMAP -> "Icon(typ=BITMAP size=${bitmap?.width}x${bitmap?.height})"
        TYPE_DATA -> "Icon(typ=DATA len=${data?.size})"
        TYPE_URI -> "Icon(typ=URI uri=$uri)"
        else -> "Icon(typ=$type)"
    }

    companion object {
        const val TYPE_BITMAP = 1
        const val TYPE_RESOURCE = 2
        const val TYPE_DATA = 3
        const val TYPE_URI = 4
        const val TYPE_ADAPTIVE = 5

        fun createWithBitmap(bits: Bitmap?): Icon {
            if (bits == null) throw NullPointerException("Bitmap must not be null.")
            return Icon(TYPE_BITMAP, bits, 0, null, null)
        }

        fun createWithResource(context: Context, data: Int): Icon = Icon(TYPE_RESOURCE, null, data, null, null)

        fun createWithData(data: ByteArray?, offset: Int, length: Int): Icon {
            if (data == null) throw NullPointerException("Data must not be null.")
            return Icon(TYPE_DATA, null, 0, data.copyOfRange(offset, offset + length), null)
        }

        fun createWithContentUri(uri: Uri?): Icon {
            if (uri == null) throw NullPointerException("Uri must not be null.")
            return Icon(TYPE_URI, null, 0, null, uri)
        }

        fun createWithContentUri(uri: String?): Icon {
            if (uri == null) throw NullPointerException("Uri must not be null.")
            return createWithContentUri(Uri.parse(uri))
        }
    }
}
