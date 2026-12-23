package android.content

import android.content.res.DesktopResources
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.content.res.AssetFileDescriptor
import android.os.ParcelFileDescriptor
import java.io.File
import android.provider.DocumentsContract
import android.provider.MediaStoreColumns
import com.myplayer.app.compat.media.DesktopMediaStore
import android.provider.OpenableColumns
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Desktop-реализация android.content.ContentResolver.
 *
 * Файлы адресуются URI'ями общего кода: file:///… , абсолютный путь либо документы
 * «com.android.externalstorage.documents» (аналог SAF для папок, выбранных пользователем).
 */
class ContentResolver(private val context: Context) {

    private class ObserverEntry(val observer: ContentObserver, val uri: Uri?, val notifyForDescendants: Boolean)

    private val observers = CopyOnWriteArrayList<ObserverEntry>()

    private fun resourceStream(uri: Uri): InputStream? {
        // android.resource://<package>/<id | type/name>
        val segment = uri.lastPathSegment ?: return null
        val id = segment.toIntOrNull() ?: return null
        return runCatching { DesktopResources.open(id) }.getOrNull()
    }

    fun openInputStream(uri: Uri): InputStream? {
        val scheme = uri.scheme
        if (scheme == "android.resource") return resourceStream(uri)
        if (DesktopMediaStore.isMediaUri(uri)) return DesktopMediaStore.openInputStream(uri)
        val file = Uris.toFileOrNull(uri)
        if (file != null && file.isFile) return FileInputStream(file)
        if (scheme == "content" && DocumentsContract.isDocumentsUri(uri)) {
            throw FileNotFoundException("No document for $uri")
        }
        return null
    }

    @Throws(FileNotFoundException::class)
    fun openOutputStream(uri: Uri): OutputStream? = openOutputStream(uri, "w")

    @Throws(FileNotFoundException::class)
    fun openOutputStream(uri: Uri, mode: String): OutputStream? {
        if (DesktopMediaStore.isMediaUri(uri)) return DesktopMediaStore.openOutputStream(uri, mode)
        val file = Uris.toFileOrNull(uri) ?: return null
        file.parentFile?.mkdirs()
        return FileOutputStream(file, mode.contains('a'))
    }

    @Throws(FileNotFoundException::class)
    fun openFileDescriptor(uri: Uri, mode: String): ParcelFileDescriptor? = openFileDescriptor(uri, mode, null)

    @Throws(FileNotFoundException::class)
    fun openFileDescriptor(uri: Uri, mode: String, signal: CancellationSignal?): ParcelFileDescriptor? {
        val file = Uris.toFileOrNull(uri) ?: return null
        file.parentFile?.mkdirs()
        if (mode.contains('w') || mode.contains('r')) {
            return ParcelFileDescriptor.of(file, mode)
        }
        if (!file.isFile) throw FileNotFoundException("No such file: $uri")
        return ParcelFileDescriptor.of(file, mode)
    }

    fun openAssetFileDescriptor(uri: Uri, mode: String): AssetFileDescriptor? = openAssetFileDescriptor(uri, mode, null)

    fun openAssetFileDescriptor(uri: Uri, mode: String, signal: CancellationSignal?): AssetFileDescriptor? {
        val pfd = openFileDescriptor(uri, mode, signal) ?: return null
        return AssetFileDescriptor(pfd, 0, pfd.statSize, AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    fun openTypedAssetFileDescriptor(uri: Uri, mimeTypeFilter: String, opts: android.os.Bundle?): AssetFileDescriptor? =
        openAssetFileDescriptor(uri, "r", null)

    fun query(
        uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?
    ): Cursor? = query(uri, projection, selection, selectionArgs, sortOrder, null)

    fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
        cancellationSignal: CancellationSignal?
    ): Cursor? {
        cancellationSignal?.throwIfCanceled()
        if (DesktopMediaStore.isMediaUri(uri)) return DesktopMediaStore.query(uri, projection)
        val file = Uris.toFileOrNull(uri)
        if (file == null) return null
        return when {
            // children of a documents tree: content://…/tree/<id>/document/<id>/children
            DocumentsContract.isChildDocumentsUri(uri) && file.isDirectory -> DocumentsContract.listChildren(file, projection)
            file.isFile -> openableCursor(file, projection)
            else -> null
        }
    }

    private fun openableCursor(file: File, projection: Array<out String>?): Cursor {
        val columns = projection?.toList()?.takeIf { it.isNotEmpty() }
            ?: listOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE, "mime_type")
        val cursor = MatrixCursor(columns.toTypedArray())
        cursor.addRow(columns.map { columnForFile(it, file) }.toTypedArray())
        return cursor
    }

    private fun columnForFile(column: String, file: File): Any? = when (column) {
        OpenableColumns.DISPLAY_NAME, "_display_name" -> file.name
        OpenableColumns.SIZE, "_size" -> file.length()
        "mime_type" -> Uris.mimeTypeOf(file.name)
        MediaStoreColumns._ID, "_id" -> Uris.idForFile(file)
        MediaStoreColumns.DATA, "_data" -> file.absolutePath
        else -> null
    }

    fun getType(uri: Uri): String? {
        if (DesktopMediaStore.isMediaUri(uri)) {
            return DesktopMediaStore.query(uri, arrayOf(MediaStoreColumns.MIME_TYPE))?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }
        val file = Uris.toFileOrNull(uri)
        if (file != null) {
            if (file.isDirectory) return DocumentsContract.Document.MIME_TYPE_DIR
            return Uris.mimeTypeOf(file.name)
        }
        return uri.getQueryParameter("mime") ?: Uris.mimeTypeOf(uri.lastPathSegment ?: "")
    }

    fun registerContentObserver(uri: Uri, notifyForDescendants: Boolean, observer: ContentObserver) {
        observers.add(ObserverEntry(observer, uri, notifyForDescendants))
    }

    fun unregisterContentObserver(observer: ContentObserver) {
        observers.removeAll { it.observer === observer }
    }

    fun notifyChange(uri: Uri, observer: ContentObserver?) = notifyChange(uri, observer, false)

    fun notifyChange(uri: Uri, observer: ContentObserver?, syncToNetwork: Boolean) {
        for (entry in observers) {
            if (entry.observer === observer) continue
            val matches = entry.uri == null || entry.uri == uri ||
                (entry.notifyForDescendants && uri.toString().startsWith(entry.uri.toString().trimEnd('/') + "/"))
            if (matches) entry.observer.dispatchChange(false, uri)
        }
    }

    fun takePersistableUriPermission(uri: Uri, modeFlags: Int) {
        DocumentsContract.persist(uri)
    }

    fun releasePersistableUriPermission(uri: Uri, modeFlags: Int) {
        DocumentsContract.forget(uri)
    }

    fun getPersistedUriPermissions(): List<UriPermission> =
        DocumentsContract.persistedTrees().map { UriPermission(it) }

    /** Вставка в медиастор: создаёт файл в общедоступной папке и возвращает content://media/…/<id>. */
    fun insert(uri: Uri, values: android.content.ContentValues?): Uri? =
        if (DesktopMediaStore.isMediaUri(uri)) DesktopMediaStore.insert(uri, values) else null

    fun update(uri: Uri, values: android.content.ContentValues?, where: String?, selectionArgs: Array<out String>?): Int =
        if (DesktopMediaStore.isMediaUri(uri)) DesktopMediaStore.update(uri, values) else 0

    fun delete(uri: Uri, where: String?, selectionArgs: Array<out String>?): Int =
        if (DesktopMediaStore.isMediaUri(uri)) DesktopMediaStore.delete(uri) else 0

    fun bulkInsert(uri: Uri, values: Array<android.content.ContentValues>): Int {
        var inserted = 0
        for (row in values) {
            if (insert(uri, row) != null) inserted++
        }
        return inserted
    }
    fun acquireUnstableContentProviderClient(authority: String): Any? = null
    fun acquireContentProviderClient(authority: String): Any? = null
    fun acquireUnstableContentProviderClient(uri: Uri): Any? = null
    fun refresh(uri: Uri, extras: android.os.Bundle?): Boolean = false
}
