package com.myplayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessengerNotificationsTest {

    @Test
    fun decideTarget_respectsForegroundBannerVsSystemNotificationAndActiveChat() {
        val settings = MessengerNotificationSettings()
        val dmChat = MessengerChatSummary(id = 10, type = MessengerChatType.DIRECT, title = "Friend")
        val msg = MessengerMessage(id = 50, chatId = 10, senderId = 2, senderUsername = "Friend", text = "Привет!")

        // Внутри плеера (не в чате) -> всплывающий баннер
        assertEquals(
            NotificationDeliveryTarget.IN_APP_BANNER,
            MessengerNotificationPolicy.decideTarget(
                message = msg, chat = dmChat, settings = settings,
                myUserId = 1, myUsername = "Me_Kot",
                isAppInForeground = true, isMessengerScreenOpen = false, activeChatId = null
            )
        )

        // Прямо сейчас открыт именно этот чат -> не спамим
        assertEquals(
            NotificationDeliveryTarget.NONE,
            MessengerNotificationPolicy.decideTarget(
                message = msg, chat = dmChat, settings = settings,
                myUserId = 1, myUsername = "Me_Kot",
                isAppInForeground = true, isMessengerScreenOpen = true, activeChatId = 10
            )
        )

        // Приложение свёрнуто (даже если activeChatId == 10!) -> системный пуш в шторку
        assertEquals(
            NotificationDeliveryTarget.SYSTEM_NOTIFICATION,
            MessengerNotificationPolicy.decideTarget(
                message = msg, chat = dmChat, settings = settings,
                myUserId = 1, myUsername = "Me_Kot",
                isAppInForeground = false, isMessengerScreenOpen = true, activeChatId = 10
            )
        )

        // Собственное сообщение -> никогда не уведомляем
        val ownMsg = msg.copy(senderId = 1, senderUsername = "Me_Kot")
        assertEquals(
            NotificationDeliveryTarget.NONE,
            MessengerNotificationPolicy.decideTarget(
                message = ownMsg, chat = dmChat, settings = settings,
                myUserId = 1, myUsername = "Me_Kot",
                isAppInForeground = false, isMessengerScreenOpen = false, activeChatId = null
            )
        )
    }

    @Test
    fun decideTarget_globalChatModesAndMutedMentionOverride() {
        val globalChat = MessengerChatSummary(id = 1, type = MessengerChatType.GLOBAL, title = "Общий чат")
        val plainMsg = MessengerMessage(id = 101, chatId = 1, senderId = 5, senderUsername = "Bob", text = "Всем привет")
        val pingMsg = MessengerMessage(id = 102, chatId = 1, senderId = 5, senderUsername = "Bob", text = "Эй @Me_Kot заходи!")

        // По умолчанию ALL -> уведомляем обо всех сообщениях
        assertEquals(
            NotificationDeliveryTarget.SYSTEM_NOTIFICATION,
            MessengerNotificationPolicy.decideTarget(
                plainMsg, globalChat, MessengerNotificationSettings(globalChatMode = GlobalChatNotifyMode.ALL),
                myUserId = 1, myUsername = "Me_Kot", isAppInForeground = false, isMessengerScreenOpen = false, activeChatId = null
            )
        )

        // Режим MENTIONS_AND_REPLIES -> обычное сообщение тихо, а @Me_Kot пробивает
        val mentionSettings = MessengerNotificationSettings(globalChatMode = GlobalChatNotifyMode.MENTIONS_AND_REPLIES)
        assertEquals(
            NotificationDeliveryTarget.NONE,
            MessengerNotificationPolicy.decideTarget(
                plainMsg, globalChat, mentionSettings,
                myUserId = 1, myUsername = "Me_Kot", isAppInForeground = false, isMessengerScreenOpen = false, activeChatId = null
            )
        )
        assertEquals(
            NotificationDeliveryTarget.SYSTEM_NOTIFICATION,
            MessengerNotificationPolicy.decideTarget(
                pingMsg, globalChat, mentionSettings,
                myUserId = 1, myUsername = "Me_Kot", isAppInForeground = false, isMessengerScreenOpen = false, activeChatId = null
            )
        )

        // Замьюченный чат: обычное сообщение тихо, но @упоминание пробивает мут
        val mutedGroup = MessengerChatSummary(id = 7, type = MessengerChatType.GROUP, title = "Кенты", muted = true)
        assertEquals(
            NotificationDeliveryTarget.NONE,
            MessengerNotificationPolicy.decideTarget(
                plainMsg.copy(chatId = 7), mutedGroup, MessengerNotificationSettings(),
                myUserId = 1, myUsername = "Me_Kot", isAppInForeground = false, isMessengerScreenOpen = false, activeChatId = null
            )
        )
        assertEquals(
            NotificationDeliveryTarget.SYSTEM_NOTIFICATION,
            MessengerNotificationPolicy.decideTarget(
                pingMsg.copy(chatId = 7), mutedGroup, MessengerNotificationSettings(),
                myUserId = 1, myUsername = "Me_Kot", isAppInForeground = false, isMessengerScreenOpen = false, activeChatId = null
            )
        )
    }

    @Test
    fun backgroundPoll_deduplicatesByLastNotifiedMessageId() {
        val settings = MessengerNotificationSettings()
        val chat = MessengerChatSummary(
            id = 1,
            type = MessengerChatType.GLOBAL,
            title = "Общий чат",
            unreadCount = 2,
            lastMessageId = 300,
            lastMessageSenderId = 9
        )
        assertTrue(MessengerNotificationPolicy.shouldNotifyBackgroundSummary(chat, settings, myUserId = 1, lastNotifiedMessageId = 299))
        assertFalse(MessengerNotificationPolicy.shouldNotifyBackgroundSummary(chat, settings, myUserId = 1, lastNotifiedMessageId = 300))
    }
}
