package com.myplayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MessengerEngineTest {

    @Test
    fun messageGrouping_groupsConsecutiveSameAuthorWithin3Minutes() {
        val baseTs = 1_700_000_000_000L
        // Newest-first order (as in LazyColumn(reverseLayout = true))
        val msgs = listOf(
            // Newer message by user 1, 5 min later -> SINGLE (outside 3 min window)
            MessengerMessage(id = 5, chatId = 1, senderId = 1, senderUsername = "Alice", text = "Позже", createdAt = baseTs + 360_000L),
            // Group of 3 by user 1 within 2 min: id=4 (LAST), id=3 (MIDDLE), id=2 (FIRST)
            MessengerMessage(id = 4, chatId = 1, senderId = 1, senderUsername = "Alice", text = "Третье", createdAt = baseTs + 110_000L),
            MessengerMessage(id = 3, chatId = 1, senderId = 1, senderUsername = "Alice", text = "Второе", createdAt = baseTs + 60_000L),
            MessengerMessage(id = 2, chatId = 1, senderId = 1, senderUsername = "Alice", text = "Первое", createdAt = baseTs + 10_000L),
            // Different author -> SINGLE
            MessengerMessage(id = 1, chatId = 1, senderId = 2, senderUsername = "Bob", text = "Привет", createdAt = baseTs)
        )

        val pos = MessengerLogic.computeGroupPositions(msgs)
        assertEquals(
            listOf(
                MessageGroupPosition.SINGLE,
                MessageGroupPosition.LAST,
                MessageGroupPosition.MIDDLE,
                MessageGroupPosition.FIRST,
                MessageGroupPosition.SINGLE
            ),
            pos
        )
    }

    @Test
    fun optimisticSend_deduplicatesByClientMsgId_withoutDuplicates() {
        val existing = listOf(
            MessengerMessage(
                id = -1,
                chatId = 10,
                senderId = 7,
                senderUsername = "Alice",
                clientMsgId = "client_abc123",
                text = "Тест",
                createdAt = 5000L,
                sendStatus = MessageSendStatus.SENDING
            ),
            MessengerMessage(
                id = 41,
                chatId = 10,
                senderId = 8,
                senderUsername = "Bob",
                text = "Старое",
                createdAt = 4000L,
                sendStatus = MessageSendStatus.SENT
            )
        )

        val serverConfirmed = MessengerMessage(
            id = 42,
            chatId = 10,
            senderId = 7,
            senderUsername = "Alice",
            clientMsgId = "client_abc123",
            text = "Тест",
            createdAt = 5005L,
            sendStatus = MessageSendStatus.SENT
        )

        val afterConfirm = MessengerLogic.upsertMessage(existing, serverConfirmed)
        assertEquals(2, afterConfirm.size)
        assertEquals(42, afterConfirm[0].id)
        assertEquals(MessageSendStatus.SENT, afterConfirm[0].sendStatus)

        // Duplicate WS echo of the same server message must not create a 3rd entry
        val afterWsEcho = MessengerLogic.upsertMessage(afterConfirm, serverConfirmed)
        assertEquals(2, afterWsEcho.size)
        assertEquals(42, afterWsEcho[0].id)
    }

    @Test
    fun cacheAndCodec_roundTripsChatsTracksAudioBatchAndInvites() {
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "baka_msg_cache_test_${System.nanoTime()}")
        try {
            val cache = MessengerCache(tmpDir)
            val chats = listOf(
                MessengerChatSummary(
                    id = 1,
                    type = MessengerChatType.GLOBAL,
                    title = "Общий чат",
                    pinned = true,
                    lastMessagePreview = "🎵 Teto Territory",
                    lastMessageTime = 2000L,
                    unreadCount = 3
                ),
                MessengerChatSummary(
                    id = 5,
                    type = MessengerChatType.DIRECT,
                    title = "Bob",
                    peerUserId = 2,
                    peerOnline = true,
                    lastMessageSenderId = 1,
                    lastMessageIsRead = true,
                    lastMessageTime = 3000L
                )
            )
            cache.saveChats(userId = 1, chats = chats)
            val loadedChats = cache.loadChats(expectedUserId = 1)
            assertEquals(2, loadedChats.size)
            assertEquals("Общий чат", loadedChats[0].title)
            assertTrue(loadedChats[1].lastMessageIsRead)

            val msgs = listOf(
                MessengerMessage(
                    id = 101,
                    chatId = 5,
                    senderId = 1,
                    senderUsername = "Alice",
                    kind = MessengerMessageKind.AUDIO_BATCH,
                    tracks = listOf(
                        MessengerTrackItem(
                            title = "Lossless Track 1",
                            artist = "Artist A",
                            mediaId = "a_111",
                            mediaUrl = "/api/media/a_111",
                            durationMs = 215_000L,
                            sizeBytes = 42_000_000L,
                            format = "FLAC"
                        ),
                        MessengerTrackItem(
                            title = "Lossless Track 2",
                            artist = "Artist B",
                            mediaId = "a_222",
                            mediaUrl = "/api/media/a_222",
                            durationMs = 198_000L,
                            sizeBytes = 38_500_000L,
                            format = "FLAC"
                        )
                    ),
                    reactions = listOf(MessengerReaction("🔥", 2, true)),
                    createdAt = 10_000L,
                    sendStatus = MessageSendStatus.READ
                ),
                MessengerMessage(
                    id = 100,
                    chatId = 5,
                    senderId = 2,
                    senderUsername = "Bob",
                    kind = MessengerMessageKind.GAME_INVITE,
                    gameInvite = MessengerGameInvite("DURAK", "Дурак", "4821"),
                    createdAt = 9_000L
                )
            )
            cache.saveMessages(5, msgs)
            val loadedMsgs = cache.loadMessages(5)
            assertEquals(2, loadedMsgs.size)
            assertEquals(MessengerMessageKind.AUDIO_BATCH, loadedMsgs[0].kind)
            assertEquals(2, loadedMsgs[0].tracks.size)
            assertEquals("FLAC", loadedMsgs[0].tracks[0].format)
            assertEquals(42_000_000L, loadedMsgs[0].tracks[0].sizeBytes)
            assertEquals(MessageSendStatus.READ, loadedMsgs[0].sendStatus)
            assertEquals(1, loadedMsgs[0].reactions.size)
            assertNotNull(loadedMsgs[1].gameInvite)
            assertEquals("4821", loadedMsgs[1].gameInvite?.roomCode)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun reactionsToggle_and_readReceiptsAndUnreadCounters_workCorrectly() {
        // 1. Reaction toggle
        val r0 = emptyList<MessengerReaction>()
        val r1 = MessengerLogic.toggleReactionLocally(r0, "❤️")
        assertEquals(1, r1.size)
        assertEquals(1, r1[0].count)
        assertTrue(r1[0].reactedByMe)

        val r2 = MessengerLogic.toggleReactionLocally(r1, "❤️")
        assertTrue(r2.isEmpty())

        val rShared = listOf(MessengerReaction("🔥", 3, false))
        val rAdded = MessengerLogic.toggleReactionLocally(rShared, "🔥")
        assertEquals(4, rAdded[0].count)
        assertTrue(rAdded[0].reactedByMe)
        val rRemoved = MessengerLogic.toggleReactionLocally(rAdded, "🔥")
        assertEquals(3, rRemoved[0].count)
        assertFalse(rRemoved[0].reactedByMe)

        // Expanded unified SVG reaction pack
        assertEquals(16, MessengerLogic.QUICK_REACTIONS.size)
        assertEquals(16, MessengerLogic.QUICK_REACTIONS.toSet().size)
        MessengerLogic.QUICK_REACTIONS.forEach { emoji ->
            assertTrue("Reaction '$emoji' length must fit server limit", emoji.length in 1..8)
            val vector = MessengerReactionIcons.vectorFor(emoji)
            assertNotNull("Missing unified SVG vector for '$emoji'", vector)
            assertEquals(24f, vector!!.viewportWidth)
            assertEquals(24f, vector.viewportHeight)
        }
        assertNotNull(MessengerReactionIcons.vectorFor("❤"))
        val rHeadphones = MessengerLogic.toggleReactionLocally(emptyList(), "🎧")
        assertEquals("🎧", rHeadphones.single().emoji)

        // 2. Read receipts ✓ -> ✓✓
        val sentMsgs = listOf(
            MessengerMessage(id = 12, chatId = 3, senderId = 1, senderUsername = "Me", text = "b", sendStatus = MessageSendStatus.SENT),
            MessengerMessage(id = 11, chatId = 3, senderId = 1, senderUsername = "Me", text = "a", sendStatus = MessageSendStatus.SENT)
        )
        val afterRead11 = MessengerLogic.applyReadReceipt(sentMsgs, myUserId = 1, readerUserId = 2, upToMessageId = 11)
        assertEquals(MessageSendStatus.SENT, afterRead11[0].sendStatus)
        assertEquals(MessageSendStatus.READ, afterRead11[1].sendStatus)

        // 3. Unread counter updates and muted/saved exclusions
        val chats = listOf(
            MessengerChatSummary(id = 1, type = MessengerChatType.GLOBAL, title = "Общий", pinned = true, unreadCount = 0),
            MessengerChatSummary(id = 2, type = MessengerChatType.DIRECT, title = "Bob", muted = true, unreadCount = 4),
            MessengerChatSummary(id = 3, type = MessengerChatType.SAVED, title = "Избранное", pinned = true, unreadCount = 0)
        )
        val incoming = MessengerMessage(id = 55, chatId = 1, senderId = 9, senderUsername = "Other", text = "Привет", createdAt = 9999L)
        val updatedChats = MessengerLogic.applyChatMessageEvent(chats, incoming, myUserId = 1, activeChatId = null)
        val globalChat = updatedChats.first { it.id == 1 }
        assertEquals(1, globalChat.unreadCount)

        // Total unread excludes muted chat #2 (4) and includes unmuted chat #1 (1)
        val uiState = MessengerUiState(chats = updatedChats)
        assertEquals(1, uiState.totalUnreadCount)
    }

    @Test
    fun mentionsParsing_unreadMentionCount_and_losslessTrackMetadataCache() {
        // 1. Mention extraction while typing
        assertEquals("", MessengerLogic.extractActiveMentionQuery("@"))
        assertEquals("Me_K", MessengerLogic.extractActiveMentionQuery("Привет @Me_K"))
        assertEquals(null, MessengerLogic.extractActiveMentionQuery("mail@example.com"))
        assertEquals(null, MessengerLogic.extractActiveMentionQuery("@Me_Kot привет"))

        // 2. Mention insertion
        assertEquals("Привет @Me_Kot ", MessengerLogic.insertMention("Привет @Me_", "Me_Kot"))
        assertEquals("@Me_Kot ", MessengerLogic.insertMention("@", "Me_Kot"))

        // 3. Mention detection & ranges
        val text = "Эй @Me_Kot, зацени трек с @Friend_01!"
        val ranges = MessengerLogic.findMentionRanges(text)
        assertEquals(2, ranges.size)
        assertEquals("Me_Kot", ranges[0].second)
        assertEquals("Friend_01", ranges[1].second)
        assertTrue(MessengerLogic.containsMentionOf(text, "me_kot"))
        assertFalse(MessengerLogic.containsMentionOf(text, "OtherUser"))

        // 4. Unread mention counter in chat summary
        val chats = listOf(
            MessengerChatSummary(id = 1, type = MessengerChatType.GLOBAL, title = "Общий", unreadCount = 0, unreadMentionCount = 0)
        )
        val pingMsg = MessengerMessage(id = 88, chatId = 1, senderId = 5, senderUsername = "Friend", text = "Привет @Me_Kot!", createdAt = 12_000L)
        val updated = MessengerLogic.applyChatMessageEvent(chats, pingMsg, myUserId = 1, activeChatId = null, myUsername = "Me_Kot")
        assertEquals(1, updated[0].unreadCount)
        assertEquals(1, updated[0].unreadMentionCount)

        // 5. Lossless track cover + album + fileName cache round-trip
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "baka_lossless_cache_${System.nanoTime()}")
        try {
            val cache = MessengerCache(tmpDir)
            val m = MessengerMessage(
                id = 201,
                chatId = 1,
                senderId = 5,
                senderUsername = "Friend",
                kind = MessengerMessageKind.TRACK,
                tracks = listOf(
                    MessengerTrackItem(
                        title = "Kasane Territory",
                        artist = "OSTER",
                        album = "UTAU Lossless",
                        fileName = "01_kasane.flac",
                        artMediaId = "cover_abc",
                        artMediaUrl = "/api/media/cover_abc",
                        mediaId = "audio_xyz",
                        mediaUrl = "/api/media/audio_xyz",
                        durationMs = 240_000L,
                        sizeBytes = 55_000_000L,
                        format = "FLAC"
                    )
                ),
                createdAt = 15_000L
            )
            cache.saveMessages(1, listOf(m))
            val loaded = cache.loadMessages(1)
            assertEquals(1, loaded.size)
            val t = loaded[0].tracks[0]
            assertEquals("UTAU Lossless", t.album)
            assertEquals("01_kasane.flac", t.fileName)
            assertEquals("cover_abc", t.artMediaId)
            assertEquals("/api/media/cover_abc", t.artMediaUrl)
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
