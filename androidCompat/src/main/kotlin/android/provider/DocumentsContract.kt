package android.provider

import android.content.Context
import android.content.SharedPreferences
import android.database.MatrixCursor
import android.net.Uri
import android.util.Base64
import java.io.File

/**
 * Desktop-реализация android.provider.DocumentsContract — «SAF» для папок, выбранных пользователем.
 *
 * Идентификатор документа — base64url абсолютного пути, поэтому общий код, работающий с деревьями
 * папок (LyricsManager, импорт .lrc), исполняется на Desktop без изменений.
 */
object DocumentsContract {
    const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
    const val PROVIDER_INTERFACE = "android.content.DocumentsProvider"
    const val ACTION_DOCUMENTS_SETTINGS = "android.provider.action.DOCUMENTS_SETTINGS"

    const val EXTRA_PACKAGE_NAME = "content:com.android.shell.extra.packageName"
    const val EXTRA_TARGET_PACKAGE = "content:com.android.shell.extra.targetPackage"
    const val EXTRA_PROMPT = "prompt"

    object Document {
        const val COLUMN_DOCUMENT_ID = "document_id"
        const val COLUMN_DISPLAY_NAME = "_display_name"
        const val COLUMN_MIME_TYPE = "mime_type"
        const val COLUMN_FLAGS = "flags"
        const val COLUMN_SIZE = "_size"
        const val COLUMN_LAST_MODIFIED = "last_modified"
        const val COLUMN_ICON = "icon"
        const val COLUMN_SUMMARY = "summary"

        const val FLAG_DIR_SUPPORTS_CREATE = 1
        const val FLAG_SUPPORTS_WRITE = 1 shl 1
        const val FLAG_SUPPORTS_DELETE = 1 shl 2
        const val FLAG_SUPPORTS_THUMBNAIL = 1 shl 3
        const val FLAG_SUPPORTS_COPY = 1 shl 4
        const val FLAG_SUPPORTS_MOVE = 1 shl 5
        const val FLAG_SUPPORTS_REMOVE = 1 shl 6
        const val FLAG_VIRTUAL_DOCUMENT = 1 shl 7
        const val FLAG_SUPPORTS_RENAME = 1 shl 8
        const val FLAG_DIR_PREFERS_GRID = 1 shl 10
        const val FLAG_DIR_PREFERS_LAST_MODIFIED = 1 shl 11
        const val FLAG_PARTIAL = 1 shl 13

        const val MIME_TYPE_DIR = "vnd.android.document/directory"
    }

    object Root {
        const val COLUMN_ROOT_ID = "root_id"
        const val COLUMN_ICON = "icon"
        const val COLUMN_TITLE = "title"
        const val COLUMN_SUMMARY = "summary"
        const val COLUMN_DOCUMENT_ID = "document_id"
        const val COLUMN_AVAILABLE_BYTES = "available_bytes"
        const val COLUMN_MIME_TYPES = "mime_types"
        const val COLUMN_FLAGS = "flags"

        const val FLAG_SUPPORTS_CREATE = 1
        const val FLAG_LOCAL_ONLY = 1 shl 1
        const val FLAG_SUPPORTS_IS_CHILD = 1 shl 3
        const val FLAG_SUPPORTS_SEARCH = 1 shl 5
    }

    private const val PREFS_NAME = "desktop_persisted_uri_permissions"

    // ---- построение URI ----

    fun buildRootsUri(authority: String): Uri =
        Uri.Builder().scheme("content").authority(authority).appendPath("root").build()

    fun buildRootUri(authority: String, rootId: String?): Uri =
        Uri.Builder().scheme("content").authority(authority).appendPath("root").appendPath(rootId).build()

    fun buildDocumentUri(authority: String, documentId: String?): Uri =
        Uri.Builder().scheme("content").authority(authority).appendPath("document").appendPath(documentId).build()

    fun buildDocumentUriMaybeUsingTree(`in`: Uri?, documentId: String?): Uri =
        if (`in` != null && isTreeUri(`in`)) buildDocumentUriUsingTree(`in`, documentId)
        else buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, documentId)

    fun buildChildDocumentsUri(authority: String, parentDocumentId: String?): Uri =
        Uri.Builder().scheme("content").authority(authority).appendPath("document").appendPath(parentDocumentId)
            .appendPath("children").build()

    fun buildChildDocumentsUriUsingTree(`in`: Uri?, parentDocumentId: String?): Uri =
        Uri.Builder().encodedString(buildDocumentUriUsingTree(`in`, parentDocumentId).toString()).appendPath("children").build()

    fun buildDocumentUriUsingTree(`in`: Uri?, documentId: String?): Uri {
        if (`in` == null) return buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, documentId)
        return Uri.Builder().scheme("content").authority(`in`.authority ?: EXTERNAL_STORAGE_AUTHORITY)
            .appendPath("tree").appendPath(getTreeDocumentId(`in`))
            .appendPath("document").appendPath(documentId).build()
    }

    /** URI дерева для каталога на диске (на Desktop «корень дерева» — выбранная пользователем папка). */
    fun buildTreeUri(directory: File): Uri =
        Uri.Builder().scheme("content").authority(EXTERNAL_STORAGE_AUTHORITY)
            .appendPath("tree").appendPath(encodeDocumentId(directory)).build()

    // ---- разбор URI ----

    fun getTreeDocumentId(uri: Uri): String = segmentAfter(uri, "tree")

    fun getDocumentId(uri: Uri): String = segmentAfter(uri, "document")

    private fun segmentAfter(uri: Uri, marker: String): String {
        val segments = uri.pathSegments
        val index = segments.indexOf(marker)
        if (index < 0 || index + 1 >= segments.size) throw IllegalArgumentException("Invalid URI: $uri")
        return segments[index + 1]
    }

    fun isTreeUri(uri: Uri): Boolean = uri.pathSegments.contains("tree")

    fun isDocumentUri(context: Context?, uri: Uri?): Boolean {
        return fileFor(uri ?: return false) != null
    }

    /** documents-URI общего вида (дерево, документ, список детей). */
    fun isDocumentsUri(uri: Uri?): Boolean =
        uri != null && uri.scheme == "content" && uri.authority == EXTERNAL_STORAGE_AUTHORITY &&
            (uri.pathSegments.contains("document") || uri.pathSegments.contains("tree"))

    /** content://…/document/<id>/children — запрос списка дочерних документов. */
    fun isChildDocumentsUri(uri: Uri): Boolean = uri.lastPathSegment == "children"

    fun isChildDocument(context: Context, parentDocId: String, docId: String): Boolean =
        decodeDocumentId(docId).toPath().startsWith(decodeDocumentId(parentDocId).toPath())

    // ---- файлы за document id ----

    internal fun encodeDocumentId(file: File): String =
        Base64.encodeToString(file.absolutePath.encodeToByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    internal fun decodeDocumentId(documentId: String): File {
        val decoded = String(Base64.decode(documentId, Base64.URL_SAFE), Charsets.UTF_8)
        return File(decoded)
    }

    /** Файл, которому соответствует documents-URI (дерево, документ или список детей). */
    fun fileFor(uri: Uri): File? {
        if (uri.scheme != "content" || uri.authority != EXTERNAL_STORAGE_AUTHORITY) return null
        val segments = uri.pathSegments
        val documentIndex = segments.indexOf("document")
        if (documentIndex >= 0 && documentIndex + 1 < segments.size) return decodeDocumentId(segments[documentIndex + 1])
        val treeIndex = segments.indexOf("tree")
        if (treeIndex >= 0 && treeIndex + 1 < segments.size) return decodeDocumentId(segments[treeIndex + 1])
        return null
    }

    /** Список дочерних документов каталога (как query() у DocumentsProvider). */
    fun listChildren(directory: File, projection: Array<out String>?): MatrixCursor {
        val columns: Array<String> = projection?.takeIf { it.isNotEmpty() }?.map { it }?.toTypedArray()
            ?: arrayOf(
                Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
                Document.COLUMN_FLAGS, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE
            )
        val cursor = MatrixCursor(columns)
        val children = directory.listFiles() ?: return cursor
        for (file in children.filter { !it.name.startsWith(".") }.sortedBy { it.name.lowercase() }) {
            cursor.addRow(columns.map { column -> valueFor(column, file) }.toTypedArray())
        }
        return cursor
    }

    private fun valueFor(column: String, file: File): Any? = when (column) {
        Document.COLUMN_DOCUMENT_ID -> encodeDocumentId(file)
        Document.COLUMN_DISPLAY_NAME -> file.name
        Document.COLUMN_MIME_TYPE -> if (file.isDirectory) Document.MIME_TYPE_DIR else columnMime(file)
        Document.COLUMN_FLAGS -> fileFlags(file)
        Document.COLUMN_LAST_MODIFIED -> file.lastModified()
        Document.COLUMN_SIZE -> if (file.isFile) file.length() else null
        else -> null
    }

    private fun columnMime(file: File): String? =
        file.extension.lowercase().let { ext ->
            when (ext) {
                "lrc", "txt" -> "text/plain"
                "mp3" -> "audio/mpeg"
                "flac" -> "audio/flac"
                else -> null
            }
        }

    private fun fileFlags(file: File): Int {
        var flags = Document.FLAG_SUPPORTS_WRITE or Document.FLAG_SUPPORTS_DELETE or
            Document.FLAG_SUPPORTS_RENAME or Document.FLAG_SUPPORTS_REMOVE or Document.FLAG_SUPPORTS_COPY or Document.FLAG_SUPPORTS_MOVE
        if (file.isDirectory) flags = flags or Document.FLAG_DIR_SUPPORTS_CREATE or Document.FLAG_DIR_PREFERS_LAST_MODIFIED
        return flags
    }

    // ---- сохранённые разрешения ----

    private fun prefs(): SharedPreferences = Context.getApplication().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun persist(uri: Uri) {
        val set = prefs().getStringSet("trees", null)?.toMutableSet() ?: LinkedHashSet()
        set.add(uri.toString())
        prefs().edit().putStringSet("trees", set).apply()
    }

    fun forget(uri: Uri) {
        val set = prefs().getStringSet("trees", null)?.toMutableSet() ?: return
        set.remove(uri.toString())
        prefs().edit().putStringSet("trees", set).apply()
    }

    fun persistedTrees(): List<Uri> = prefs().getStringSet("trees", null)?.toMutableSet()?.map { Uri.parse(it) } ?: emptyList()
}
