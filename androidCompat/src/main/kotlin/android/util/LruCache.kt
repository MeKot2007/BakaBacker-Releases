package android.util

/**
 * Desktop-реализация android.util.LruCache: потокобезопасный LRU-кэш с «весом» элементов
 * и теми же колбэками (create / entryRemoved), что и на Android.
 *
 * @param maxSize максимальный суммарный вес (по умолчанию — количество элементов)
 */
open class LruCache<K, V>(private val maxSize: Int) {
    private val map = LinkedHashMap<K, V>(0, 0.75f, true)
    private var size = 0
    private var putCount = 0
    private var createCount = 0
    private var evictionCount = 0
    private var hitCount = 0
    private var missCount = 0

    init {
        require(maxSize > 0) { "maxSize <= 0" }
    }

    /** Вес элемента; по умолчанию 1 (тогда maxSize — это число элементов). Должен быть неотрицательным. */
    protected open fun sizeOf(key: K, value: V): Int = 1

    /** Вызывается после промаха по ключу, чтобы создать значение (может вернуть null). Выполняется под блокировкой. */
    protected open fun create(key: K): V? = null

    /** Вызывается при вытеснении, замене или удалении элемента. */
    protected open fun entryRemoved(evicted: Boolean, key: K, oldValue: V, newValue: V?) {}

    @Synchronized
    fun get(key: K): V? {
        val existing = map[key]
        if (existing != null) {
            hitCount++
            return existing
        }
        missCount++
        val created = create(key) ?: return null
        createCount++
        val previous = map.put(key, created)
        if (previous != null) {
            // Другой поток успел положить значение — откатываем создание
            entryRemoved(false, key, previous, created)
            return previous
        }
        size += safeSizeOf(key, created)
        trimToSize(maxSize)
        return created
    }

    @Synchronized
    fun put(key: K, value: V): V? {
        putCount++
        val previous = map.put(key, value)
        if (previous != null) {
            size -= safeSizeOf(key, previous)
            entryRemoved(false, key, previous, value)
        }
        size += safeSizeOf(key, value)
        trimToSize(maxSize)
        return previous
    }

    @Synchronized
    fun remove(key: K): V? {
        val previous = map.remove(key)
        if (previous != null) {
            size -= safeSizeOf(key, previous)
            entryRemoved(false, key, previous, null)
        }
        return previous
    }

    /** Копия текущего содержимого в порядке от самого давнего к самому новому. */
    @Synchronized
    fun snapshot(): Map<K, V> = LinkedHashMap(map)

    @Synchronized
    fun evictAll() {
        trimToSize(-1)
    }

    @Synchronized
    fun maxSize(): Int = maxSize

    @Synchronized
    fun size(): Int = size

    @Synchronized
    fun hitCount(): Int = hitCount

    @Synchronized
    fun missCount(): Int = missCount

    @Synchronized
    fun createCount(): Int = createCount

    @Synchronized
    fun putCount(): Int = putCount

    @Synchronized
    fun evictionCount(): Int = evictionCount

    /** Удаляет самые давние элементы, пока суммарный вес не станет <= size (как trimToSize на Android). */
    @Synchronized
    fun trimToSize(size: Int) {
        while (this.size > size && !map.isEmpty()) {
            val it = map.entries.iterator()
            val eldest = it.next()
            it.remove()
            this.size -= safeSizeOf(eldest.key, eldest.value)
            evictionCount++
            entryRemoved(true, eldest.key, eldest.value, null)
        }
        if (this.size < 0 || (map.isEmpty() && this.size != 0)) {
            this.size = 0
        }
    }

    private fun safeSizeOf(key: K, value: V): Int {
        val result = sizeOf(key, value)
        check(result >= 0) { "Negative size: $key=$result" }
        return result
    }

    @Synchronized
    override fun toString(): String {
        val accesses = hitCount + missCount
        val hitRate = if (accesses != 0) 100 * hitCount / accesses else 0
        return String.format(
            java.util.Locale.ROOT,
            "LruCache[maxSize=%d,hits=%d,misses=%d,hitRate=%d%%]", maxSize, hitCount, missCount, hitRate
        )
    }
}
