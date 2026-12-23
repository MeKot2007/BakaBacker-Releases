package coil.memory

import android.content.Context
import androidx.compose.ui.graphics.ImageBitmap

/**
 * LRU-кэш декодированных изображений в памяти (аналог coil.memory.MemoryCache из Coil 2).
 *
 * Вес элемента — размер растра в байтах (ширина × высота × 4); векторы и прочие значения
 * оцениваются фиксированной константой, так как их реальный объём на порядок меньше.
 * Кэш потокобезопасен: чтение, запись и вытеснение выполняются под одной блокировкой.
 */
class MemoryCache private constructor(private val maxSizeBytes: Long) {

    /** Ключ кэша (аналог MemoryCache.Key). */
    class Key(val key: String) {

        override fun equals(other: Any?): Boolean = other is Key && other.key == key

        override fun hashCode(): Int = key.hashCode()

        override fun toString(): String = key
    }

    /** Значение кэша: результат загрузки ([ImageBitmap], ImageVector или Painter) и признак даунсэмплинга. */
    class Value(val value: Any, val isSampled: Boolean) {

        /** Вес элемента в байтах. */
        val sizeBytes: Long = when (value) {
            is ImageBitmap -> value.width.toLong() * value.height * 4L
            else -> NON_BITMAP_BYTES
        }

        companion object {
            /** Оценка веса значения без растра (вектор, painter). */
            private const val NON_BITMAP_BYTES = 16L * 1024L
        }
    }

    private val lock = Any()
    private val map = LinkedHashMap<Key, Value>(16, 0.75f, true)
    private var totalBytes = 0L

    /** Максимальный суммарный вес кэша в байтах. */
    val maxSize: Long
        get() = maxSizeBytes

    /** Текущий суммарный вес элементов. */
    val size: Long
        get() = synchronized(lock) { totalBytes }

    /** Возвращает значение или null при промахе. */
    fun get(key: Key): Value? = synchronized(lock) { map[key] }

    internal fun getValue(key: String): Value? = get(Key(key))

    /** Кладёт значение в кэш, при необходимости вытесняя самые давние. */
    fun set(key: Key, value: Value) = synchronized(lock) {
        if (value.sizeBytes > maxSizeBytes) {
            map.remove(key)?.let { totalBytes -= it.sizeBytes }
            return@synchronized
        }
        val old = map.put(key, value)
        totalBytes += value.sizeBytes - (old?.sizeBytes ?: 0L)
        trimLocked()
    }

    internal fun setValue(key: String, value: Value) = set(Key(key), value)

    /** Удаляет значение; true, если оно было. */
    fun remove(key: Key): Boolean = synchronized(lock) {
        val old = map.remove(key) ?: return false
        totalBytes -= old.sizeBytes
        true
    }

    /** Полностью очищает кэш. */
    fun clear() = synchronized(lock) {
        map.clear()
        totalBytes = 0L
    }

    /** Вытесняет самые давние элементы, пока суммарный вес превышает лимит (под блокировкой). */
    fun trimToSize(bytes: Long) = synchronized(lock) { trimLocked(bytes.coerceIn(0L, maxSizeBytes)) }

    private fun trimLocked(limit: Long = maxSizeBytes) {
        val iterator = map.entries.iterator()
        while (totalBytes > limit && iterator.hasNext()) {
            val entry = iterator.next()
            totalBytes -= entry.value.sizeBytes
            iterator.remove()
        }
    }

    /**
     * Построитель кэша (аналог MemoryCache.Builder): размер задаётся либо в байтах,
     * либо в процентах от максимальной кучи JVM.
     */
    class Builder(context: Context) {

        private var maxSizeBytes: Long = DEFAULT_MAX_SIZE_BYTES

        /** Задаёт лимит в байтах. */
        fun maxSizeBytes(bytes: Long): Builder {
            require(bytes > 0) { "maxSizeBytes должен быть положительным" }
            maxSizeBytes = bytes
            return this
        }

        /** Задаёт лимит как долю от Runtime.maxMemory() (как MemoryCache.Builder.maxSizePercent на Android). */
        fun maxSizePercent(percent: Double): Builder {
            require(percent > 0.0 && percent <= 1.0) { "maxSizePercent должен быть в (0, 1]" }
            maxSizeBytes = (Runtime.getRuntime().maxMemory() * percent).toLong().coerceAtLeast(1L)
            return this
        }

        fun build(): MemoryCache = MemoryCache(maxSizeBytes)

        companion object {
            /** Лимит по умолчанию, если maxSizeBytes/maxSizePercent не вызывались. */
            private const val DEFAULT_MAX_SIZE_BYTES = 192L * 1024L * 1024L
        }
    }
}
