package com.myplayer.app

import java.util.Collections

/** Только для восстанавливаемых данных. Все чтения также меняют порядок вытеснения. */
fun <K, V> boundedPlayerCache(capacity: Int): MutableMap<K, V> {
    require(capacity > 0)
    return Collections.synchronizedMap(object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?) = size > capacity
    })
}

/** Активная переписка и неотправленные сообщения сохраняются независимо от лимита. */
fun MessengerUiState.trimInactiveChats(recentId: Int? = null): MessengerUiState {
    val recent = messagesByChat.keys.filter { it != activeChatId && it != recentId }.takeLast(
        if (recentId != null && recentId != activeChatId) 3 else 4
    )
    val retained = LinkedHashMap<Int, List<MessengerMessage>>()
    var more = hasMoreByChat
    for ((id, messages) in messagesByChat) {
        if (id == activeChatId || id == loadingMoreChatId) {
            retained[id] = messages
            continue
        }
        val keep = if (id == recentId || id in recent) 60 else 0
        if (messages.size <= keep) {
            retained[id] = messages
        } else {
            val trimmed = messages.filterIndexed { i, msg ->
                i < keep || msg.id <= 0 || msg.sendStatus == MessageSendStatus.SENDING ||
                    msg.sendStatus == MessageSendStatus.FAILED
            }
            if (trimmed.isNotEmpty()) retained[id] = trimmed
            if (trimmed.size < messages.size) more = more + (id to true)
        }
    }
    recentId?.let { id -> retained.remove(id)?.let { retained[id] = it } }
    return copy(messagesByChat = retained, hasMoreByChat = more)
}
