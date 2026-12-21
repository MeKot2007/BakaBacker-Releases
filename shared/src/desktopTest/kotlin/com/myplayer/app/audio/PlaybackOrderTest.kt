package com.myplayer.app.audio

import com.myplayer.app.PlayerTransport
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackOrderTest {
    private val random = Random(7)

    @Test
    fun `sequential order follows item indices`() {
        val order = PlaybackOrder(4, false, random)
        assertEquals(listOf(0, 1, 2, 3), order.orderList())
        assertEquals(2, order.positionOf(2))
        assertEquals(3, order.nextItem(2, PlayerTransport.REPEAT_MODE_OFF))
        assertEquals(1, order.previousItem(2, PlayerTransport.REPEAT_MODE_OFF))
        assertEquals(PlaybackOrder.INDEX_UNSET, order.nextItem(3, PlayerTransport.REPEAT_MODE_OFF))
        assertEquals(PlaybackOrder.INDEX_UNSET, order.previousItem(0, PlayerTransport.REPEAT_MODE_OFF))
        assertEquals(0, order.nextItem(3, PlayerTransport.REPEAT_MODE_ALL))
        assertEquals(3, order.previousItem(0, PlayerTransport.REPEAT_MODE_ALL))
        assertEquals(3, order.nextItem(3, PlayerTransport.REPEAT_MODE_ONE))
        assertEquals(3, order.previousItem(3, PlayerTransport.REPEAT_MODE_ONE))
    }

    @Test
    fun `shuffle is a permutation with the current item first`() {
        val order = PlaybackOrder(50, false, random)
        assertTrue(order.setShuffled(true, 5), "порядок должен измениться")
        val list = order.orderList()
        assertEquals((0 until 50).toList(), list.sorted())
        assertEquals(5, order.firstItem())
        assertEquals((0 until 50).toList(), order.orderList().sorted())
        // следующий за текущым — не сам текущий
        assertTrue(order.nextItem(5, PlayerTransport.REPEAT_MODE_OFF) != 5)
        assertTrue(order.setShuffled(false, 5))
        assertEquals((0 until 50).toList(), order.orderList())
        assertFalse(order.setShuffled(false, 5))
    }

    @Test
    fun `insert and remove keep indices consistent`() {
        val order = PlaybackOrder(3, false, random) // [0,1,2], текущий 1
        order.insert(3, 2, order.positionOf(1))
        assertEquals(listOf(0, 1, 2, 3, 4), order.orderList())
        assertEquals(4, order.positionOf(4))
        order.remove(1)
        assertEquals(listOf(0, 1, 2, 3), order.orderList())
        assertEquals(3, order.positionOf(3))
        assertEquals(1, order.positionOf(1))

        val shuffled = PlaybackOrder(5, true, Random(3))
        val before = shuffled.orderList()
        val current = before[2]
        shuffled.insert(5, 3, 2)
        val after = shuffled.orderList()
        assertEquals((0 until 8).toList(), after.sorted())
        // прежние элементы сохранили относительный порядок, новые не встали перед текущим
        val kept = after.filter { it < 5 }
        assertEquals(before, kept)
        assertTrue(after.indexOfFirst { it >= 5 } > after.indexOf(current))
        assertEquals(before.indexOf(current), after.indexOf(current))
    }
}
