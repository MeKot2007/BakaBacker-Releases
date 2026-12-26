package android.content

import android.net.Uri
import android.os.Handler
import com.myplayer.app.compat.AndroidCompatEnv

/** Desktop-реализация android.database.ContentObserver. */
abstract class ContentObserver(private val handler: Handler?) {
    open fun onChange(selfChange: Boolean) {
        onChange(selfChange, null)
    }

    open fun onChange(selfChange: Boolean, uri: Uri?) {}

    open fun deliverSelfNotifications(): Boolean = false

    fun dispatchChange(selfChange: Boolean, uri: Uri?) {
        if (handler == null) {
            if (AndroidCompatEnv.isMainThread) onChange(selfChange, uri)
            else AndroidCompatEnv.runOnMain { onChange(selfChange, uri) }
        } else {
            handler.post { onChange(selfChange, uri) }
        }
    }
}

/** Desktop-реализация android.content.UriPermission. */
class UriPermission(val uri: Uri) {
    fun isReadPermission(): Boolean = true
    fun isWritePermission(): Boolean = true
    fun getPersistedTime(): Long = 0L
}

/** Desktop-реализация android.content.ContentValues. */
class ContentValues {
    private val values = LinkedHashMap<String, Any?>()

    constructor()
    constructor(from: ContentValues) {
        values.putAll(from.values)
    }

    constructor(size: Int)

    fun put(key: String, value: String?): ContentValues = apply { values[key] = value }
    fun put(key: String, value: Byte?): ContentValues = apply { values[key] = value }
    fun put(key: String, value: Short?): ContentValues = apply { values[key] = value }
    fun put(key: String, value: Int?): ContentValues = apply { values[key] = value }
    fun put(key: String, value: Long?): ContentValues = apply { values[key] = value }
    fun put(key: String, value: Float?): ContentValues = apply { values[key] = value }
    fun put(key: String, value: Double?): ContentValues = apply { values[key] = value }
    fun put(key: String, value: Boolean?): ContentValues = apply { values[key] = value }
    fun put(key: String, value: ByteArray?): ContentValues = apply { values[key] = value }
    fun putAll(other: ContentValues) {
        values.putAll(other.values)
    }
    fun remove(key: String) {
        values.remove(key)
    }
    fun size(): Int = values.size
    fun keySet(): MutableSet<String> = values.keys
    fun containsKey(key: String): Boolean = values.containsKey(key)
    fun clear() { values.clear() }
    fun getAsString(key: String): String? = values[key]?.toString()
    fun getAsInteger(key: String): Int? = (values[key] as? Number)?.toInt()
    fun getAsLong(key: String): Long? = (values[key] as? Number)?.toLong()
    fun getAsBoolean(key: String): Boolean? = values[key] as? Boolean
    fun valueSet(): MutableSet<MutableMap.MutableEntry<String, Any?>> = values.entries
    override fun toString(): String = values.toString()
}
