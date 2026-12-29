package android.content

import android.net.Uri

/** Desktop-реализация android.content.ContentUris. */
object ContentUris {
    fun appendId(builder: Uri.Builder, id: Long): Uri.Builder = builder.appendPath(id.toString())

    fun buildContentUri(authority: String, path: String): Uri =
        Uri.Builder().scheme("content").authority(authority).encodedPath(path).build()

    fun parseId(uri: Uri): Long {
        val segment = uri.lastPathSegment ?: throw UnsupportedOperationException("No path: $uri")
        return try {
            segment.toLong()
        } catch (e: NumberFormatException) {
            throw UnsupportedOperationException("Invalid id: $uri")
        }
    }

    fun withAppendedId(uri: Uri, id: Long): Uri = appendId(uri.buildUpon(), id).build()
}
