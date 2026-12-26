package androidx.core.graphics.drawable

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.net.Uri

/** Desktop-реализация androidx.core.graphics.drawable.IconCompat: обёртка над android.graphics.drawable.Icon. */
class IconCompat private constructor(private val icon: Icon) {
    fun toIcon(): Icon = icon

    override fun equals(other: Any?): Boolean = other is IconCompat && other.icon == icon
    override fun hashCode(): Int = icon.hashCode()
    override fun toString(): String = icon.toString()

    companion object {
        const val TYPE_BITMAP = 1
        const val TYPE_RESOURCE = 2
        const val TYPE_DATA = 3
        const val TYPE_URI = 4
        const val TYPE_ADAPTIVE = 5

        fun createWithBitmap(bitmap: Bitmap?): IconCompat = IconCompat(Icon.createWithBitmap(bitmap))

        fun createWithResource(context: Context, resource: Int): IconCompat = IconCompat(Icon.createWithResource(context, resource))

        fun createWithData(data: ByteArray?, offset: Int, length: Int): IconCompat =
            IconCompat(Icon.createWithData(data, offset, length))

        fun createWithContentUri(uri: Uri?): IconCompat = IconCompat(Icon.createWithContentUri(uri))

        fun createWithContentUri(uri: String?): IconCompat = IconCompat(Icon.createWithContentUri(uri))

        fun createFromIcon(icon: Icon?): IconCompat? = icon?.let { IconCompat(it) }
    }
}
