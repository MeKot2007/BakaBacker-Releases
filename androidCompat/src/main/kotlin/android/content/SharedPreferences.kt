package android.content

import com.myplayer.app.compat.AndroidCompatEnv
import org.w3c.dom.Element
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicReference
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Desktop-реализация android.content.SharedPreferences.
 *
 * Файл хранится в shared_prefs/<name>.xml в точно таком же формате, как на Android,
 * поэтому настройки можно перенести с телефона копированием файла.
 */
interface SharedPreferences {
    /** Все значения (Java-свойство all класса Android). */
    val all: Map<String, *>
    fun getString(key: String?, defValue: String?): String?
    fun getStringSet(key: String?, defValues: Set<String>?): Set<String>?
    fun getInt(key: String?, defValue: Int): Int
    fun getLong(key: String?, defValue: Long): Long
    fun getFloat(key: String?, defValue: Float): Float
    fun getBoolean(key: String?, defValue: Boolean): Boolean
    fun contains(key: String?): Boolean
    fun edit(): Editor
    fun registerOnSharedPreferenceChangeListener(listener: OnSharedPreferenceChangeListener?)
    fun unregisterOnSharedPreferenceChangeListener(listener: OnSharedPreferenceChangeListener?)

    interface Editor {
        fun putString(key: String?, value: String?): Editor
        fun putStringSet(key: String?, values: Set<String>?): Editor
        fun putInt(key: String?, value: Int): Editor
        fun putLong(key: String?, value: Long): Editor
        fun putFloat(key: String?, value: Float): Editor
        fun putBoolean(key: String?, value: Boolean): Editor
        fun remove(key: String?): Editor
        fun clear(): Editor
        fun commit(): Boolean
        fun apply()
    }

    fun interface OnSharedPreferenceChangeListener {
        fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?)
    }
}

internal class FileSharedPreferences(private val file: File) : SharedPreferences {

    /** Неизменяемый снимок: читатели никогда не видят «половину» правки. */
    private val state = AtomicReference<Map<String, Any?>>(emptyMap())
    private val lock = Any()
    private val listeners = ArrayList<SharedPreferences.OnSharedPreferenceChangeListener>()

    init {
        state.set(loadFromDisk(file))
    }

    private fun snapshot(): Map<String, Any?> = state.get()

    @get:JvmName("allProp")
    override val all: Map<String, *>
        get() = snapshot()

    override fun getString(key: String?, defValue: String?): String? = snapshot()[key] as? String ?: defValue

    override fun getStringSet(key: String?, defValues: Set<String>?): Set<String>? {
        val v = snapshot()[key] ?: return defValues
        // Android отдаёт копию множества — правки результата не влияют на хранилище
        @Suppress("UNCHECKED_CAST")
        return (v as? Set<String>)?.toMutableSet() ?: defValues
    }

    override fun getInt(key: String?, defValue: Int): Int = snapshot()[key] as? Int ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = snapshot()[key] as? Long ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = snapshot()[key] as? Float ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = snapshot()[key] as? Boolean ?: defValue
    override fun contains(key: String?): Boolean = snapshot().containsKey(key)

    override fun edit(): SharedPreferences.Editor = EditorImpl()

    private inner class EditorImpl : SharedPreferences.Editor {
        private val changes = LinkedHashMap<String, Any?>()
        private var clearPending = false

        override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply { changes[key!!] = value }
        override fun putStringSet(key: String?, values: Set<String>?): SharedPreferences.Editor =
            apply { changes[key!!] = values?.toSet() }

        override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply { changes[key!!] = value }
        override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply { changes[key!!] = value }
        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply { changes[key!!] = value }
        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply { changes[key!!] = value }
        override fun remove(key: String?): SharedPreferences.Editor = apply { changes[key!!] = REMOVE }

        override fun clear(): SharedPreferences.Editor = apply { clearPending = true }
        override fun commit(): Boolean {
            val (changed, keys) = applyChanges()
            writeToDisk(file, snapshot())
            notifyListeners(changed, keys)
            return true
        }

        override fun apply() {
            val (changed, keys) = applyChanges()
            AndroidCompatEnv.ioExecutor.execute {
                writeToDisk(file, snapshot())
                AndroidCompatEnv.runOnMain { notifyListeners(changed, keys) }
            }
        }

        /** Возвращает true, если что-то изменилось, и список изменённых ключей. */
        private fun applyChanges(): Pair<Boolean, List<String>> {
            synchronized(lock) {
                val old = snapshot()
                if (changes.isEmpty() && !clearPending) return false to emptyList()
                val next = LinkedHashMap<String, Any?>()
                if (!clearPending) next.putAll(old)
                val changedKeys = ArrayList<String>()
                for ((k, v) in changes) {
                    if (v === REMOVE) {
                        if (next.remove(k) != null || old.containsKey(k)) changedKeys.add(k)
                    } else {
                        next[k] = v
                        if (old[k] != v) changedKeys.add(k)
                    }
                }
                if (clearPending) {
                    for (k in old.keys) if (!next.containsKey(k) && k !in changedKeys) changedKeys.add(k)
                }
                state.set(next.toMap())
                return (changedKeys.isNotEmpty() || clearPending) to changedKeys
            }
        }
    }

    private fun notifyListeners(changed: Boolean, keys: List<String>) {
        if (!changed || keys.isEmpty()) return
        val toNotify = synchronized(lock) { listeners.toList() }
        for (key in keys) toNotify.forEach { it.onSharedPreferenceChanged(this, key) }
    }

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
        synchronized(lock) { if (listener != null && listener !in listeners) listeners.add(listener) }
    }

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
        synchronized(lock) { listeners.remove(listener) }
    }

    companion object {
        private val REMOVE = Any()

        // Один экземпляр на файл (как на Android): правки через любой Context видны всем читателям.
        // Ключ — путь файла, а не имя: при смене каталога данных (проверки) то же имя открывает другой файл.
        private val instances = java.util.concurrent.ConcurrentHashMap<String, FileSharedPreferences>()
        private val writers = HashMap<String, Any>()

        fun get(name: String): SharedPreferences {
            val file = File(AndroidCompatEnv.sharedPrefsDir, "$name.xml")
            return instances.getOrPut(file.path) { FileSharedPreferences(file) }
        }

        private fun writeToDisk(file: File, current: Map<String, Any?>) {
            val lockForFile = synchronized(writers) { writers.getOrPut(file.path) { Any() } }
            synchronized(lockForFile) {
                val tmp = File(file.parentFile, file.name + ".tmp")
                val sb = StringBuilder()
                sb.append("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n")
                sb.append("<map>\n")
                for ((k, v) in current.toSortedMap()) {
                    val name = escapeAttr(k)
                    when (v) {
                        is Int -> sb.append("    <int name=\"$name\" value=\"$v\" />\n")
                        is Long -> sb.append("    <long name=\"$name\" value=\"$v\" />\n")
                        is Float -> sb.append("    <float name=\"$name\" value=\"$v\" />\n")
                        is Boolean -> sb.append("    <boolean name=\"$name\" value=\"$v\" />\n")
                        is String -> sb.append("    <string name=\"$name\">").append(escapeText(v)).append("</string>\n")
                        is Set<*> -> {
                            sb.append("    <set name=\"$name\">\n")
                            for (item in v) sb.append("        <string>").append(escapeText(item.toString())).append("</string>\n")
                            sb.append("    </set>\n")
                        }
                        null -> {}
                    }
                }
                sb.append("</map>\n")
                try {
                    FileOutputStream(tmp).use { it.write(sb.toString().toByteArray(Charsets.UTF_8)) }
                    if (!tmp.renameTo(file)) {
                        // rename через копирование (например, при открытом файле в Windows)
                        file.writeBytes(tmp.readBytes())
                        tmp.delete()
                    }
                } catch (e: java.io.IOException) {
                    android.util.Log.w("SharedPreferences", "Cannot write ${file.path}", e)
                }
            }
        }

        private fun loadFromDisk(file: File): Map<String, Any?> {
            if (!file.isFile) return emptyMap()
            return try {
                val dbf = DocumentBuilderFactory.newInstance()
                dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                dbf.isNamespaceAware = false
                dbf.isValidating = false
                val doc = dbf.newDocumentBuilder().parse(file)
                val map = LinkedHashMap<String, Any?>()
                val nodes = doc.documentElement.childNodes
                for (i in 0 until nodes.length) {
                    val el = nodes.item(i) as? Element ?: continue
                    val name = el.getAttribute("name")
                    when (el.tagName) {
                        "int" -> map[name] = el.getAttribute("value").toIntOrNull() ?: 0
                        "long" -> map[name] = el.getAttribute("value").toLongOrNull() ?: 0L
                        "float" -> map[name] = el.getAttribute("value").toFloatOrNull() ?: 0f
                        "boolean" -> map[name] = el.getAttribute("value") == "true"
                        "string" -> map[name] = el.textContent
                        "set" -> {
                            val set = LinkedHashSet<String>()
                            val items = el.childNodes
                            for (j in 0 until items.length) {
                                val item = items.item(j) as? Element ?: continue
                                if (item.tagName == "string") set.add(item.textContent)
                            }
                            map[name] = set
                        }
                    }
                }
                map
            } catch (e: Exception) {
                android.util.Log.w("SharedPreferences", "Cannot read ${file.path}", e)
                emptyMap()
            }
        }

        private fun escapeAttr(s: String): String = s.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;")
        private fun escapeText(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    }
}
