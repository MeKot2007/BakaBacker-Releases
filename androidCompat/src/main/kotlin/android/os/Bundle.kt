package android.os

import java.io.Serializable
import java.util.ArrayList

/**
 * Desktop-реализация android.os.Bundle: типизированный словарь с теми же правилами
 * «нет значения или null → значение по умолчанию», что и на Android.
 */
open class Bundle() : Cloneable {
    private val map = LinkedHashMap<String, Any?>()

    constructor(other: Bundle) : this() {
        map.putAll(other.map)
    }

    fun size(): Int = map.size
    fun isEmpty(): Boolean = map.isEmpty()
    fun keySet(): MutableSet<String> = map.keys
    fun containsKey(key: String?): Boolean = map.containsKey(key)

    fun putInt(key: String?, value: Int) { map[key!!] = value }
    fun putLong(key: String?, value: Long) { map[key!!] = value }
    fun putFloat(key: String?, value: Float) { map[key!!] = value }
    fun putDouble(key: String?, value: Double) { map[key!!] = value }
    fun putBoolean(key: String?, value: Boolean) { map[key!!] = value }
    fun putString(key: String?, value: String?) { map[key!!] = value }
    fun putCharSequence(key: String?, value: CharSequence?) { map[key!!] = value }
    fun putBundle(key: String?, value: Bundle?) { map[key!!] = value }
    fun putParcelable(key: String?, value: Any?) { map[key!!] = value }
    fun putSerializable(key: String?, value: Serializable?) { map[key!!] = value }
    fun putIntArray(key: String?, value: IntArray?) { map[key!!] = value }
    fun putLongArray(key: String?, value: LongArray?) { map[key!!] = value }
    fun putStringArray(key: String?, value: Array<String>?) { map[key!!] = value }
    fun putStringArrayList(key: String?, value: ArrayList<String>?) { map[key!!] = value }
    fun putIntegerArrayList(key: String?, value: ArrayList<Int>?) { map[key!!] = value }
    fun putAll(other: Bundle) { map.putAll(other.map) }
    fun remove(key: String?) { map.remove(key) }
    fun clear() { map.clear() }

    fun getInt(key: String?, defaultValue: Int): Int = map[key] as? Int ?: defaultValue
    fun getLong(key: String?, defaultValue: Long): Long = map[key] as? Long ?: defaultValue
    fun getFloat(key: String?, defaultValue: Float): Float = map[key] as? Float ?: defaultValue
    fun getDouble(key: String?, defaultValue: Double): Double = map[key] as? Double ?: defaultValue
    fun getBoolean(key: String?, defaultValue: Boolean): Boolean = map[key] as? Boolean ?: defaultValue
    fun getString(key: String?): String? = map[key] as? String
    fun getCharSequence(key: String?): CharSequence? = map[key] as? CharSequence
    fun getBundle(key: String?): Bundle? = map[key] as? Bundle
    fun getParcelable(key: String?): Any? = map[key]
    fun getSerializable(key: String?): Serializable? = map[key] as? Serializable
    fun getIntArray(key: String?): IntArray? = map[key] as? IntArray
    fun getLongArray(key: String?): LongArray? = map[key] as? LongArray
    fun getStringArray(key: String?): Array<String>? = when (val value = map[key]) {
        is Array<*> -> value.filterIsInstance<String>().toTypedArray()
        else -> null
    }
    fun getStringArrayList(key: String?): ArrayList<String>? {
        @Suppress("UNCHECKED_CAST")
        return map[key] as? ArrayList<String>
    }

    fun getIntegerArrayList(key: String?): ArrayList<Int>? {
        @Suppress("UNCHECKED_CAST")
        return map[key] as? ArrayList<Int>
    }

    public override fun clone(): Bundle = Bundle(this)
    override fun toString(): String = "Bundle{$map}"
}
