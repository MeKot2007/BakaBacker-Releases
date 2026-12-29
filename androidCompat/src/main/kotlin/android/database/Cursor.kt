package android.database

import android.net.Uri

/** Desktop-реализация android.database.Cursor. */
interface Cursor : java.io.Closeable {
    fun getCount(): Int
    fun getPosition(): Int
    fun move(offset: Int): Boolean
    fun moveToPosition(position: Int): Boolean
    fun moveToFirst(): Boolean
    fun moveToLast(): Boolean
    fun moveToNext(): Boolean
    fun moveToPrevious(): Boolean
    val isAfterLast: Boolean
    val isBeforeFirst: Boolean
    val isClosed: Boolean
    fun getColumnIndex(columnName: String?): Int
    fun getColumnIndexOrThrow(columnName: String?): Int
    fun getColumnName(columnIndex: Int): String
    fun getColumnCount(): Int
    fun getString(columnIndex: Int): String?
    fun getBlob(columnIndex: Int): ByteArray?
    fun getShort(columnIndex: Int): Short
    fun getInt(columnIndex: Int): Int
    fun getLong(columnIndex: Int): Long
    fun getFloat(columnIndex: Int): Float
    fun getDouble(columnIndex: Int): Double
    fun getType(columnIndex: Int): Int
    fun isNull(columnIndex: Int): Boolean
    fun getExtras(): android.os.Bundle
    fun getNotificationUri(): Uri?
    fun requery(): Boolean
    fun setNotificationUri(cr: android.content.ContentResolver?, uri: Uri?)

    companion object {
        const val FIELD_TYPE_NULL = 0
        const val FIELD_TYPE_INTEGER = 1
        const val FIELD_TYPE_FLOAT = 2
        const val FIELD_TYPE_STRING = 3
        const val FIELD_TYPE_BLOB = 4
    }
}

/** Desktop-реализация android.database.MatrixCursor: курсор над набором строк в памяти. */
class MatrixCursor(private val columnNames: Array<String>, initialCapacity: Int = 16) : Cursor {
    private val rows = ArrayList<Array<Any?>>(initialCapacity)
    private var position = -1
    private var closed = false

    fun addRow(columnValues: Array<Any?>) {
        rows.add(columnValues.copyOf(columnNames.size))
    }

    fun addRow(columnValues: Iterable<*>) {
        addRow(columnValues.toList().toTypedArray())
    }

    override fun getCount(): Int = rows.size
    override fun getPosition(): Int = position
    override fun move(offset: Int): Boolean = moveToPosition(position + offset)

    override fun moveToPosition(position: Int): Boolean {
        if (position in rows.indices) {
            this.position = position
        } else {
            this.position = if (position < 0) -1 else rows.size
        }
        return position in rows.indices
    }

    override fun moveToFirst(): Boolean = moveToPosition(0)
    override fun moveToLast(): Boolean = moveToPosition(rows.size - 1)
    override fun moveToNext(): Boolean = moveToPosition(position + 1)
    override fun moveToPrevious(): Boolean = moveToPosition(position - 1)

    override val isAfterLast: Boolean get() = rows.isNotEmpty() && position >= rows.size
    override val isBeforeFirst: Boolean get() = rows.isNotEmpty() && position < 0
    override val isClosed: Boolean get() = closed

    override fun getColumnIndex(columnName: String?): Int = columnNames.indexOfFirst { it.equals(columnName, ignoreCase = true) }

    override fun getColumnIndexOrThrow(columnName: String?): Int {
        val index = getColumnIndex(columnName)
        if (index < 0) throw IllegalArgumentException("column '$columnName' does not exist")
        return index
    }

    override fun getColumnName(columnIndex: Int): String = columnNames[columnIndex]
    override fun getColumnCount(): Int = columnNames.size

    private fun value(columnIndex: Int): Any? {
        if (closed) throw IllegalStateException("Cursor is closed")
        if (position !in rows.indices) throw IllegalStateException("Cursor position out of range")
        return rows[position][columnIndex]
    }

    override fun getString(columnIndex: Int): String? = value(columnIndex)?.toString()
    override fun getBlob(columnIndex: Int): ByteArray? = value(columnIndex) as? ByteArray
    override fun getShort(columnIndex: Int): Short = (value(columnIndex) as? Number)?.toShort() ?: 0
    override fun getInt(columnIndex: Int): Int = (value(columnIndex) as? Number)?.toInt() ?: 0
    override fun getLong(columnIndex: Int): Long = (value(columnIndex) as? Number)?.toLong() ?: 0
    override fun getFloat(columnIndex: Int): Float = (value(columnIndex) as? Number)?.toFloat() ?: 0f
    override fun getDouble(columnIndex: Int): Double = (value(columnIndex) as? Number)?.toDouble() ?: 0.0

    override fun getType(columnIndex: Int): Int = when (value(columnIndex)) {
        null -> Cursor.FIELD_TYPE_NULL
        is String -> Cursor.FIELD_TYPE_STRING
        is ByteArray -> Cursor.FIELD_TYPE_BLOB
        is Float, is Double -> Cursor.FIELD_TYPE_FLOAT
        else -> Cursor.FIELD_TYPE_INTEGER
    }

    override fun isNull(columnIndex: Int): Boolean = value(columnIndex) == null
    override fun getExtras(): android.os.Bundle = android.os.Bundle()
    override fun getNotificationUri(): Uri? = null
    override fun requery(): Boolean = false
    override fun setNotificationUri(cr: android.content.ContentResolver?, uri: Uri?) {}
    override fun close() {
        closed = true
    }
}
