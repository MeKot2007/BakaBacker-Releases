package com.myplayer.app.audio

import com.myplayer.app.PlayerTransport
import kotlin.random.Random

/**
 * Порядок воспроизведения очереди: последовательный либо перемешанный.
 *
 * `order[позиция]` — индекс элемента, стоящего на этой позиции воспроизведения;
 * `position[индекс]` — обратное соответствие. Правила переходов те же, что у Media3:
 * при включении перемешивания текущий элемент встаёт первым, без повтора за последним
 * элементом нет следующего, перед первым — предыдущего.
 */
internal class PlaybackOrder(count: Int, shuffled: Boolean, private val random: Random) {
    companion object {
        const val INDEX_UNSET = -1
    }

    private var order = IntArray(0)
    private var position = IntArray(0)

    @Volatile
    var shuffled: Boolean = shuffled
        private set

    val size: Int get() = order.size

    init {
        reset(count, shuffled)
    }

    /** Новая очередь: последовательный порядок либо случайная перестановка. */
    fun reset(count: Int, shuffled: Boolean) {
        this.shuffled = shuffled
        order = IntArray(count.coerceAtLeast(0)) { it }
        if (shuffled) shuffleAll()
        rebuildPositions()
    }

    /** Включает или выключает перемешивание; true — порядок изменился. */
    fun setShuffled(enabled: Boolean, currentItem: Int): Boolean {
        if (enabled == shuffled) return false
        shuffled = enabled
        if (enabled) {
            shuffleAll()
            moveToFirst(currentItem)
        } else {
            order.sort()
        }
        rebuildPositions()
        return true
    }

    fun itemAt(playbackPosition: Int): Int = order.getOrNull(playbackPosition) ?: INDEX_UNSET

    fun positionOf(item: Int): Int = position.getOrNull(item) ?: INDEX_UNSET

    fun firstItem(): Int = itemAt(0)

    /** Индексы всех элементов в порядке воспроизведения. */
    fun orderList(): List<Int> = order.toList()

    /** Следующий элемент после [current] (с учётом повтора) либо [INDEX_UNSET]. */
    fun nextItem(current: Int, repeatMode: Int): Int {
        if (order.isEmpty()) return INDEX_UNSET
        if (repeatMode == PlayerTransport.REPEAT_MODE_ONE) return current
        val at = positionOf(current)
        if (at == INDEX_UNSET) return INDEX_UNSET
        val next = at + 1
        return when {
            next < order.size -> order[next]
            repeatMode == PlayerTransport.REPEAT_MODE_ALL -> order[0]
            else -> INDEX_UNSET
        }
    }

    /** Элемент перед [current] (с учётом повтора) либо [INDEX_UNSET]. */
    fun previousItem(current: Int, repeatMode: Int): Int {
        if (order.isEmpty()) return INDEX_UNSET
        if (repeatMode == PlayerTransport.REPEAT_MODE_ONE) return current
        val at = positionOf(current)
        if (at == INDEX_UNSET) return INDEX_UNSET
        return when {
            at > 0 -> order[at - 1]
            repeatMode == PlayerTransport.REPEAT_MODE_ALL -> order[order.size - 1]
            else -> INDEX_UNSET
        }
    }

    /**
     * Вставляет [count] новых элементов с индексами `atIndex..atIndex + count - 1`.
     * [currentPosition] — позиция текущего элемента в порядке до вставки: при перемешивании
     * новые элементы не встают перед ним, а раскладываются по случайным местам после.
     */
    fun insert(atIndex: Int, count: Int, currentPosition: Int) {
        if (count <= 0) return
        val list = IntArray(order.size) { index ->
            val item = order[index]
            if (item >= atIndex) item + count else item
        }.toMutableList()
        val added = (atIndex until atIndex + count).toMutableList()
        if (shuffled) {
            val anchor = (currentPosition + 1).coerceIn(0, list.size)
            while (added.isNotEmpty()) {
                val at = anchor + random.nextInt(list.size - anchor + 1)
                list.add(at, added.removeAt(added.size - 1))
            }
        } else {
            list.addAll(atIndex, added)
        }
        order = list.toIntArray()
        rebuildPositions()
    }

    /** Убирает элемент [index]; индексы следующих за ним уменьшаются на единицу. */
    fun remove(index: Int) {
        order = IntArray(order.size - 1).also { result ->
            var out = 0
            for (item in order) {
                if (item == index) continue
                result[out] = if (item > index) item - 1 else item
                out++
            }
        }
        rebuildPositions()
    }

    private fun shuffleAll() {
        for (i in order.indices.reversed()) {
            val j = random.nextInt(i + 1)
            val swap = order[i]
            order[i] = order[j]
            order[j] = swap
        }
    }

    private fun moveToFirst(item: Int) {
        val at = order.indexOf(item)
        if (at <= 0) return
        order[at] = order[0]
        order[0] = item
    }

    private fun rebuildPositions() {
        position = IntArray(order.size)
        for (at in order.indices) position[order[at]] = at
    }
}
