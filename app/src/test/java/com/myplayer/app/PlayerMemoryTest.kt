package com.myplayer.app

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlayerMemoryTest {
    @get:Rule val dir = TemporaryFolder()

    private fun msg(id: Int, chat: Int) = MessengerMessage(id, chat, 1, "Alice")

    @Test fun activeAndPendingSurviveEviction() {
        val history = (1..10).associateWith { chat -> (100 downTo 1).map { msg(it, chat) } }.toMutableMap()
        val pending = msg(-1, 1).copy(sendStatus = MessageSendStatus.FAILED)
        history[1] = history.getValue(1) + pending
        val state = MessengerUiState(activeChatId = 2, messagesByChat = history).trimInactiveChats(3)
        assertSame(history[2], state.activeMessages)
        assertEquals(listOf(pending), state.messagesByChat[1])
        assertEquals(60, state.messagesByChat.getValue(3).size)
        assertTrue(state.hasMoreByChat[3] == true)
        assertEquals(setOf(1, 2, 3, 8, 9, 10), state.messagesByChat.keys)
    }

    @Test fun incomingMessageMergesWithEvictedDiskHistory() {
        val cache = MessengerCache(dir.root)
        cache.saveMessages(3, (60 downTo 1).map { msg(it, 3) })
        cache.saveIncoming(msg(61, 3))
        cache.saveIncoming(msg(61, 3))
        assertEquals((61 downTo 2).toList(), cache.loadMessages(3).map { it.id })
    }

    @Test fun cacheEvictsLeastRecentlyReadAndRemembersNullResults() {
        val map = boundedPlayerCache<Int, String?>(2)
        map[1] = null
        map[2] = "test"
        assertNull(map[1])
        map[3] = "other"
        assertTrue(map.containsKey(1))
        assertFalse(map.containsKey(2))
    }
}
