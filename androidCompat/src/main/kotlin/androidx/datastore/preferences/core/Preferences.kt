package androidx.datastore.preferences.core

import androidx.datastore.DataStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.Flow

/**
 * Desktop-реализация androidx.datastore.preferences: типизированный набор настроек
 * (Preferences DataStore), хранящийся в files/datastore/<name>.preferences_pb.
 *
 * Формат файла — тот же protobuf, что у Android (см. [PreferencesProto]).
 */
class Key<T> internal constructor(val name: String, internal val kind: PreferenceKind) {
    override fun equals(other: Any?): Boolean = other is Key<*> && other.name == name && other.kind == kind
    override fun hashCode(): Int = name.hashCode() * 31 + kind.hashCode()
    override fun toString(): String = kind.name + "(" + name + ")"
}

internal enum class PreferenceKind { BOOLEAN, FLOAT, INTEGER, LONG, STRING, STRING_SET, DOUBLE, BYTES }

/** Неизменяемый снимок настроек; чтение — operator get по ключу. */
open class Preferences internal constructor(internal val values: Map<Key<*>, Any>) {

    /** Значение по ключу либо null; набор строк отдаётся защищённой от изменения копией. */
    open operator fun <T> get(key: Key<T>): T? {
        @Suppress("UNCHECKED_CAST")
        val value = values[key] as T?
        return if (value is Set<*>) {
            @Suppress("UNCHECKED_CAST")
            java.util.Collections.unmodifiableSet(LinkedHashSet(value)) as T
        } else {
            value
        }
    }

    operator fun contains(key: Key<*>): Boolean = values.containsKey(key)

    fun <T> getOrDefault(key: Key<T>, default: T): T = this[key] ?: default

    /** Снимок «ключ → значение» (защищённая от изменения копия). */
    val asMap: Map<Key<*>, Any>
        get() = java.util.Collections.unmodifiableMap(LinkedHashMap(values))

    /** Копия с возможностью изменения. */
    open fun toMutablePreferences(): MutablePreferences = MutablePreferences(LinkedHashMap(values))

    /** Неизменяемая копия. */
    open fun toPreferences(): Preferences = Preferences(LinkedHashMap(values))

    override fun equals(other: Any?): Boolean = other is Preferences && other.values == values
    override fun hashCode(): Int = values.hashCode()
    override fun toString(): String = values.entries.joinToString(prefix = "{", postfix = "}") { "${it.key.name}=${it.value}" }

    companion object {
        fun emptyPreferences(): Preferences = Preferences(emptyMap())
    }
}

/** Изменяемый набор настроек: правки вносятся в transform функции edit / updateData. */
class MutablePreferences internal constructor(internal val mutable: MutableMap<Key<*>, Any>) : Preferences(mutable) {

    /** В изменяемом наборе значение можно править на месте (набор строк отдаётся как есть). */
    override operator fun <T> get(key: Key<T>): T? {
        @Suppress("UNCHECKED_CAST")
        return mutable[key] as T?
    }

    /** Оператор индексации MutablePreferences — это изменяемое представление (как в androidx). */
    operator fun <T> set(key: Key<T>, value: T) {
        val stored: Any = if (value is Set<*>) LinkedHashSet(value) else value as Any
        mutable[key] = stored
    }

    fun minusAssign(key: Key<*>) {
        mutable.remove(key)
    }

    /** Удаляет ключ и возвращает прежнее значение. */
    fun <T> remove(key: Key<T>): T? {
        @Suppress("UNCHECKED_CAST")
        return mutable.remove(key) as T?
    }

    fun clear() {
        mutable.clear()
    }

    /** Неизменяемый снимок текущего состояния. */
    override fun toPreferences(): Preferences = Preferences(LinkedHashMap(mutable))

    /** Возвращает сам объект: изменяемость сохраняется. */
    override fun toMutablePreferences(): MutablePreferences = this
}

fun booleanPreferencesKey(name: String): Key<Boolean> = Key(name, PreferenceKind.BOOLEAN)
fun floatPreferencesKey(name: String): Key<Float> = Key(name, PreferenceKind.FLOAT)
fun intPreferencesKey(name: String): Key<Int> = Key(name, PreferenceKind.INTEGER)
fun longPreferencesKey(name: String): Key<Long> = Key(name, PreferenceKind.LONG)
fun stringPreferencesKey(name: String): Key<String> = Key(name, PreferenceKind.STRING)
fun stringSetPreferencesKey(name: String): Key<Set<String>> = Key(name, PreferenceKind.STRING_SET)
fun doublePreferencesKey(name: String): Key<Double> = Key(name, PreferenceKind.DOUBLE)
fun bytesPreferencesKey(name: String): Key<ByteArray> = Key(name, PreferenceKind.BYTES)

/** Атомарно меняет набор настроек: transform вызывается с изменяемой копией текущего значения. */
suspend fun DataStore<Preferences>.edit(transform: suspend (MutablePreferences) -> Unit): Preferences =
    updateData { prefs ->
        val mutable = prefs.toMutablePreferences()
        transform(mutable)
        mutable.toPreferences()
    }

/** Хранилище Preferences DataStore на файле protobuf. */
internal class PreferenceDataStore(private val file: java.io.File) : DataStore<Preferences> {
    /** Обновления сериализуются, как в androidx (по одному transform за раз). */
    private val mutex = kotlinx.coroutines.sync.Mutex()

    /** Текущий снимок: читается с диска при создании и обновляется после каждой записи. */
    private val state = kotlinx.coroutines.flow.MutableStateFlow(readFromDisk())

    override val data: Flow<Preferences>
        get() = state

    /** Повреждённый файл не теряет приложение: читается как пустой набор и будет перезаписан. */
    private fun readFromDisk(): Preferences = runCatching {
        if (file.isFile) Preferences(PreferencesProto.decode(file.readBytes())) else Preferences.emptyPreferences()
    }.getOrElse {
        android.util.Log.w("DataStore", "Не удалось прочитать ${file.name}: файл будет перезаписан", it)
        Preferences.emptyPreferences()
    }

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences = mutex.withLock {
        val updated = transform(state.value)
        writeAtomically(updated)
        state.value = updated
        updated
    }

    private fun writeAtomically(prefs: Preferences) {
        file.parentFile?.mkdirs()
        val tmp = java.io.File(file.parentFile, file.name + ".tmp")
        try {
            tmp.writeBytes(PreferencesProto.encode(prefs.values))
            if (!tmp.renameTo(file)) {
                file.writeBytes(tmp.readBytes())
                tmp.delete()
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }
}
