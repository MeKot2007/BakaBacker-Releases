package com.myplayer.app

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class MessengerChatType(val wire: String) {
    GLOBAL("global"),
    DIRECT("direct"),
    GROUP("group"),
    SAVED("saved");

    companion object {
        fun fromWire(v: String?): MessengerChatType =
            entries.firstOrNull { it.wire.equals(v, ignoreCase = true) } ?: GLOBAL
    }
}

enum class MessengerMessageKind(val wire: String) {
    TEXT("text"),
    TRACK("track"),
    AUDIO_BATCH("audio_batch"),
    IMAGE("image"),
    GAME_INVITE("game_invite"),
    SYSTEM("system");

    companion object {
        fun fromWire(v: String?): MessengerMessageKind =
            entries.firstOrNull { it.wire.equals(v, ignoreCase = true) } ?: TEXT
    }
}

enum class MessageSendStatus {
    SENDING,
    SENT,
    READ,
    FAILED
}

enum class MessengerConnectionState {
    CONNECTING,
    UPDATING,
    CONNECTED,
    OFFLINE
}

enum class MessageGroupPosition {
    SINGLE,
    FIRST,
    MIDDLE,
    LAST
}

data class MessengerUser(
    val id: Int,
    val username: String,
    val role: String = "",
    val globalRole: String = "",
    val bio: String = "",
    val avatarHash: String = "",
    val avatarUrl: String = "",
    val avatarColor: String = "#39C5BB",
    val online: Boolean = false,
    val lastSeenAt: Long = 0L
)

data class MessengerTrackItem(
    val title: String,
    val artist: String = "",
    val album: String = "",
    val fileName: String = "",
    val artB64: String = "",
    val artMediaId: String = "",
    val artMediaUrl: String = "",
    val mediaId: String = "",
    val mediaUrl: String = "",
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val format: String = ""
)

data class MessengerImageAttachment(
    val mediaId: String,
    val mediaUrl: String,
    val width: Int = 0,
    val height: Int = 0
)

data class MessengerGameInvite(
    val game: String,
    val gameTitle: String,
    val roomCode: String
)

data class MessengerReaction(
    val emoji: String,
    val count: Int,
    val reactedByMe: Boolean
)

data class MessengerMessage(
    val id: Int,
    val chatId: Int,
    val senderId: Int,
    val senderUsername: String,
    val senderRole: String = "",
    val senderAvatarUrl: String = "",
    val senderAvatarColor: String = "#39C5BB",
    val titleText: String = "",
    val titleColor: String = "",
    val clientMsgId: String = "",
    val kind: MessengerMessageKind = MessengerMessageKind.TEXT,
    val text: String = "",
    val tracks: List<MessengerTrackItem> = emptyList(),
    val image: MessengerImageAttachment? = null,
    val gameInvite: MessengerGameInvite? = null,
    val replyToId: Int = 0,
    val replyUsername: String = "",
    val replyPreview: String = "",
    val forwardedFromUsername: String = "",
    val createdAt: Long = 0L,
    val editedAt: Long = 0L,
    val reactions: List<MessengerReaction> = emptyList(),
    val sendStatus: MessageSendStatus = MessageSendStatus.SENT
) {
    val stableKey: String
        get() = if (clientMsgId.isNotBlank()) "c:$clientMsgId" else "m:$id"

    val previewText: String
        get() {
            val clean = text.replace("\n", " ").trim()
            if (clean.isNotEmpty()) return clean.take(80)
            return when (kind) {
                MessengerMessageKind.TRACK -> "🎵 ${tracks.firstOrNull()?.title?.ifBlank { "Трек" } ?: "Трек"}"
                MessengerMessageKind.AUDIO_BATCH -> {
                    val first = tracks.firstOrNull()?.title?.ifBlank { "Трек" } ?: "Аудио"
                    if (tracks.size > 1) "🎵 $first (+${tracks.size - 1})" else "🎵 $first"
                }
                MessengerMessageKind.IMAGE -> "📷 Фото"
                MessengerMessageKind.GAME_INVITE -> "🎮 ${gameInvite?.gameTitle?.ifBlank { "Игра" } ?: "Приглашение"}"
                MessengerMessageKind.SYSTEM -> clean.ifEmpty { "Системное сообщение" }
                MessengerMessageKind.TEXT -> ""
            }
        }
}

data class MessengerChatSummary(
    val id: Int,
    val type: MessengerChatType,
    val title: String,
    val avatarColor: String = "#39C5BB",
    val avatarUrl: String = "",
    val pinned: Boolean = false,
    val muted: Boolean = false,
    val myRole: String = "member",
    val peerUserId: Int = 0,
    val peerOnline: Boolean = false,
    val peerLastSeenAt: Long = 0L,
    val peerBio: String = "",
    val memberCount: Int = 0,
    val onlineCount: Int = 0,
    val lastMessageId: Int = 0,
    val lastMessagePreview: String = "",
    val lastMessageSenderId: Int = 0,
    val lastMessageSenderName: String = "",
    val lastMessageKind: MessengerMessageKind = MessengerMessageKind.TEXT,
    val lastMessageTime: Long = 0L,
    val lastMessageIsRead: Boolean = false,
    val unreadCount: Int = 0,
    val unreadMentionCount: Int = 0,
    val createdAt: Long = 0L
)

data class MessengerUploadProgress(
    val label: String,
    val currentFile: Int,
    val totalFiles: Int,
    val fraction: Float
)

data class MessengerUiState(
    val connectionState: MessengerConnectionState = MessengerConnectionState.OFFLINE,
    val isGuest: Boolean = true,
    val myUserId: Int = 0,
    val myUsername: String = "",
    val myRole: String = "",
    val myProfile: MessengerUser? = null,
    val chats: List<MessengerChatSummary> = emptyList(),
    val activeChatId: Int? = null,
    val messagesByChat: Map<Int, List<MessengerMessage>> = emptyMap(),
    val hasMoreByChat: Map<Int, Boolean> = emptyMap(),
    val loadingMoreChatId: Int? = null,
    val typingByChat: Map<Int, Map<Int, String>> = emptyMap(),
    val searchResults: List<MessengerUser> = emptyList(),
    val isSearchingUsers: Boolean = false,
    val activeChatMembers: List<MessengerUser> = emptyList(),
    val uploadProgress: MessengerUploadProgress? = null,
    val errorBanner: String? = null
) {
    val totalUnreadCount: Int
        get() = chats.sumOf { if (it.muted || it.type == MessengerChatType.SAVED) 0 else it.unreadCount }

    val activeChat: MessengerChatSummary?
        get() = activeChatId?.let { id -> chats.firstOrNull { it.id == id } }

    val activeMessages: List<MessengerMessage>
        get() = activeChatId?.let { messagesByChat[it] }.orEmpty()
}

// ==================== Чистая логика и сериализация (покрывается unit-тестами) ====================

object MessengerLogic {
    const val GROUPING_WINDOW_MS = 3L * 60L * 1000L // 3 минуты (как в Telegram)
    const val MAX_AUDIO_BATCH_SIZE = 5
    val QUICK_REACTIONS = listOf("❤️", "👍", "🔥", "😂", "🎵", "😢")

    /**
     * Вычисляет позицию каждого сообщения в визуальной группе подряд идущих сообщений одного автора.
     * Входной список [messagesNewestFirst] упорядочен от новых к старым (как для `LazyColumn(reverseLayout = true)`).
     * В группе:
     * - FIRST — верхнее (самое старое в серии), показывает имя автора
     * - MIDDLE — среднее
     * - LAST — нижнее (самое новое в серии), показывает хвостик пузыря и аватарку
     * - SINGLE — одиночное сообщение
     */
    fun computeGroupPositions(messagesNewestFirst: List<MessengerMessage>): List<MessageGroupPosition> {
        if (messagesNewestFirst.isEmpty()) return emptyList()
        return List(messagesNewestFirst.size) { i ->
            val cur = messagesNewestFirst[i]
            if (cur.kind == MessengerMessageKind.SYSTEM) {
                MessageGroupPosition.SINGLE
            } else {
                // В reverseLayout: i + 1 — более старое (визуально ВЫШЕ), i - 1 — более новое (визуально НИЖЕ)
                val older = messagesNewestFirst.getOrNull(i + 1)
                val newer = messagesNewestFirst.getOrNull(i - 1)
                val sameAsOlder = older != null &&
                    older.kind != MessengerMessageKind.SYSTEM &&
                    older.senderId == cur.senderId &&
                    older.forwardedFromUsername.isEmpty() &&
                    cur.forwardedFromUsername.isEmpty() &&
                    (cur.createdAt - older.createdAt) in 0L..GROUPING_WINDOW_MS &&
                    isSameDay(cur.createdAt, older.createdAt)
                val sameAsNewer = newer != null &&
                    newer.kind != MessengerMessageKind.SYSTEM &&
                    newer.senderId == cur.senderId &&
                    newer.forwardedFromUsername.isEmpty() &&
                    cur.forwardedFromUsername.isEmpty() &&
                    (newer.createdAt - cur.createdAt) in 0L..GROUPING_WINDOW_MS &&
                    isSameDay(cur.createdAt, newer.createdAt)
                when {
                    !sameAsOlder && !sameAsNewer -> MessageGroupPosition.SINGLE
                    !sameAsOlder && sameAsNewer -> MessageGroupPosition.FIRST
                    sameAsOlder && sameAsNewer -> MessageGroupPosition.MIDDLE
                    else -> MessageGroupPosition.LAST
                }
            }
        }
    }

    /**
     * Дедуплицирует входящее серверное сообщение против оптимистичного локального по `clientMsgId` или `id`.
     * Возвращает обновлённый список (newest-first) без дублей.
     */
    fun upsertMessage(
        existingNewestFirst: List<MessengerMessage>,
        incoming: MessengerMessage
    ): List<MessengerMessage> {
        val list = existingNewestFirst.toMutableList()
        val matchIdx = list.indexOfFirst { old ->
            (incoming.id > 0 && old.id == incoming.id) ||
                (incoming.clientMsgId.isNotBlank() && old.clientMsgId == incoming.clientMsgId)
        }
        if (matchIdx >= 0) {
            list[matchIdx] = incoming
        } else {
            list.add(0, incoming)
        }
        // Сортируем: оптимистичные (id <= 0) сверху по createdAt DESC, серверные по id DESC
        return list.sortedWith(
            compareByDescending<MessengerMessage> { if (it.id <= 0) 1 else 0 }
                .thenByDescending { if (it.id <= 0) it.createdAt else it.id.toLong() }
        )
    }

    /**
     * Оптимистичное локальное переключение реакции для мгновенного отклика UI.
     */
    fun toggleReactionLocally(
        reactions: List<MessengerReaction>,
        emoji: String
    ): List<MessengerReaction> {
        val idx = reactions.indexOfFirst { it.emoji == emoji }
        val mutable = reactions.toMutableList()
        if (idx >= 0) {
            val cur = mutable[idx]
            if (cur.reactedByMe) {
                if (cur.count <= 1) mutable.removeAt(idx)
                else mutable[idx] = cur.copy(count = cur.count - 1, reactedByMe = false)
            } else {
                mutable[idx] = cur.copy(count = cur.count + 1, reactedByMe = true)
            }
        } else {
            mutable.add(MessengerReaction(emoji = emoji, count = 1, reactedByMe = true))
        }
        return mutable.sortedWith(compareByDescending<MessengerReaction> { it.count }.thenBy { it.emoji })
    }

    /**
     * Помечает свои сообщения до [upToMessageId] как прочитанные (`✓✓`).
     */
    fun applyReadReceipt(
        messages: List<MessengerMessage>,
        myUserId: Int,
        readerUserId: Int,
        upToMessageId: Int
    ): List<MessengerMessage> {
        if (readerUserId == myUserId || upToMessageId <= 0) return messages
        var changed = false
        val updated = messages.map { m ->
            if (m.senderId == myUserId && m.id in 1..upToMessageId && m.sendStatus == MessageSendStatus.SENT) {
                changed = true
                m.copy(sendStatus = MessageSendStatus.READ)
            } else {
                m
            }
        }
        return if (changed) updated else messages
    }

    /**
     * Обновляет список чатов (unreadCount, lastMessage, isRead, сортировка pinned DESC, lastMessageTime DESC).
     */
    fun applyChatMessageEvent(
        chats: List<MessengerChatSummary>,
        message: MessengerMessage,
        myUserId: Int,
        activeChatId: Int?,
        myUsername: String = ""
    ): List<MessengerChatSummary> {
        val idx = chats.indexOfFirst { it.id == message.chatId }
        if (idx < 0) return chats
        val cur = chats[idx]
        val isMine = message.senderId == myUserId
        val shouldIncrementUnread = !isMine &&
            cur.type != MessengerChatType.SAVED &&
            activeChatId != message.chatId &&
            message.id > cur.lastMessageId
        val mentionsMe = shouldIncrementUnread &&
            myUsername.isNotBlank() &&
            containsMentionOf(message.text, myUsername)
        val updated = cur.copy(
            lastMessageId = maxOf(cur.lastMessageId, message.id),
            lastMessagePreview = message.previewText,
            lastMessageSenderId = message.senderId,
            lastMessageSenderName = message.senderUsername,
            lastMessageKind = message.kind,
            lastMessageTime = maxOf(cur.lastMessageTime, message.createdAt),
            lastMessageIsRead = if (cur.type == MessengerChatType.SAVED) true else if (isMine) false else cur.lastMessageIsRead,
            unreadCount = if (shouldIncrementUnread) cur.unreadCount + 1 else cur.unreadCount,
            unreadMentionCount = if (mentionsMe) cur.unreadMentionCount + 1 else cur.unreadMentionCount
        )
        val out = chats.toMutableList()
        out[idx] = updated
        return sortChats(out)
    }

    private val MENTION_REGEX = Regex("""(?<=^|[\s,.;:!?(\["])@([A-Za-z0-9\u0400-\u04FF._-]{1,32})""")

    fun findMentionRanges(text: String): List<Pair<IntRange, String>> {
        if (!text.contains('@')) return emptyList()
        return MENTION_REGEX.findAll(text).map { m ->
            m.range to m.groupValues[1]
        }.toList()
    }

    fun containsMentionOf(text: String, username: String): Boolean {
        val clean = username.trim()
        if (clean.isEmpty() || !text.contains('@')) return false
        return findMentionRanges(text).any { (_, name) -> name.equals(clean, ignoreCase = true) }
    }

    /**
     * Если пользователь в конце строки набирает `@` или `@часть_ника`, возвращает запрос без `@`,
     * иначе `null`.
     */
    fun extractActiveMentionQuery(text: String): String? {
        val atIdx = text.lastIndexOf('@')
        if (atIdx < 0) return null
        if (atIdx > 0 && !text[atIdx - 1].isWhitespace()) return null
        val tail = text.substring(atIdx + 1)
        if (tail.any { it.isWhitespace() }) return null
        if (tail.length > 32) return null
        return tail
    }

    fun insertMention(text: String, username: String): String {
        val atIdx = text.lastIndexOf('@')
        if (atIdx < 0) return "$text@$username "
        return text.substring(0, atIdx) + "@$username "
    }

    fun sortChats(chats: List<MessengerChatSummary>): List<MessengerChatSummary> =
        chats.sortedWith(
            compareByDescending<MessengerChatSummary> { it.pinned }
                .thenByDescending { it.lastMessageTime }
                .thenBy { it.id }
        )

    fun isSameDay(tsA: Long, tsB: Long): Boolean {
        if (tsA <= 0L || tsB <= 0L) return true
        val a = Calendar.getInstance().apply { timeInMillis = tsA }
        val b = Calendar.getInstance().apply { timeInMillis = tsB }
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    }

    fun formatMessageTime(ts: Long): String {
        if (ts <= 0L) return ""
        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))
    }

    fun formatDateDivider(ts: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (ts <= 0L) return ""
        if (isSameDay(ts, nowMs)) return "Сегодня"
        val yesterday = nowMs - 24L * 3600L * 1000L
        if (isSameDay(ts, yesterday)) return "Вчера"
        return SimpleDateFormat("d MMMM", Locale.forLanguageTag("ru")).format(Date(ts))
    }

    fun formatLastSeen(lastSeenAt: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (lastSeenAt <= 0L) return "был(а) недавно"
        val diffMin = ((nowMs - lastSeenAt) / 60_000L).coerceAtLeast(0L)
        return when {
            diffMin < 1L -> "был(а) только что"
            diffMin < 60L -> "был(а) $diffMin мин. назад"
            isSameDay(lastSeenAt, nowMs) -> "был(а) сегодня в ${formatMessageTime(lastSeenAt)}"
            isSameDay(lastSeenAt, nowMs - 86_400_000L) -> "был(а) вчера в ${formatMessageTime(lastSeenAt)}"
            else -> "был(а) ${SimpleDateFormat("d MMM", Locale.forLanguageTag("ru")).format(Date(lastSeenAt))}"
        }
    }

    fun formatBytes(bytes: Long): String = when {
        bytes <= 0L -> ""
        bytes < 1024L -> "$bytes Б"
        bytes < 1024L * 1024L -> "${bytes / 1024L} КБ"
        else -> String.format(Locale.US, "%.1f МБ", bytes / (1024.0 * 1024.0))
    }

    fun formatDuration(ms: Long): String {
        if (ms <= 0L) return ""
        val sec = (ms / 1000L).coerceAtLeast(0L)
        return "${sec / 60}:${String.format(Locale.US, "%02d", sec % 60)}"
    }
}

object MessengerCodec {
    fun resolveMediaUrl(serverAddress: String, relativeOrFull: String): String {
        val raw = relativeOrFull.trim()
        if (raw.isEmpty()) return ""
        if (raw.startsWith("http://") || raw.startsWith("https://")) return raw
        val (host, port) = OnlineServerConfig.parseHostPort(serverAddress)
        val path = if (raw.startsWith("/")) raw else "/$raw"
        return "http://$host:$port$path"
    }

    fun parseUser(obj: JSONObject): MessengerUser = MessengerUser(
        id = obj.optInt("id", 0),
        username = obj.optString("username", "Игрок"),
        role = obj.optString("role", ""),
        globalRole = obj.optString("globalRole", ""),
        bio = obj.optString("bio", ""),
        avatarHash = obj.optString("avatarHash", ""),
        avatarUrl = obj.optString("avatarUrl", ""),
        avatarColor = obj.optString("avatarColor", "#39C5BB").ifBlank { "#39C5BB" },
        online = obj.optBoolean("online", false),
        lastSeenAt = obj.optLong("lastSeenAt", 0L)
    )

    fun userToJson(u: MessengerUser): JSONObject = JSONObject().apply {
        put("id", u.id)
        put("username", u.username)
        put("role", u.role)
        put("globalRole", u.globalRole)
        put("bio", u.bio)
        put("avatarHash", u.avatarHash)
        put("avatarUrl", u.avatarUrl)
        put("avatarColor", u.avatarColor)
        put("online", u.online)
        put("lastSeenAt", u.lastSeenAt)
    }

    fun parseChatSummary(obj: JSONObject): MessengerChatSummary = MessengerChatSummary(
        id = obj.optInt("id", 0),
        type = MessengerChatType.fromWire(obj.optString("type")),
        title = obj.optString("title", "Чат"),
        avatarColor = obj.optString("avatarColor", "#39C5BB").ifBlank { "#39C5BB" },
        avatarUrl = obj.optString("avatarUrl", ""),
        pinned = obj.optBoolean("pinned", false),
        muted = obj.optBoolean("muted", false),
        myRole = obj.optString("myRole", "member"),
        peerUserId = obj.optInt("peerUserId", 0),
        peerOnline = obj.optBoolean("peerOnline", false),
        peerLastSeenAt = obj.optLong("peerLastSeenAt", 0L),
        peerBio = obj.optString("peerBio", ""),
        memberCount = obj.optInt("memberCount", 0),
        onlineCount = obj.optInt("onlineCount", 0),
        lastMessageId = obj.optInt("lastMessageId", 0),
        lastMessagePreview = obj.optString("lastMessagePreview", ""),
        lastMessageSenderId = obj.optInt("lastMessageSenderId", 0),
        lastMessageSenderName = obj.optString("lastMessageSenderName", ""),
        lastMessageKind = MessengerMessageKind.fromWire(obj.optString("lastMessageKind")),
        lastMessageTime = obj.optLong("lastMessageTime", 0L),
        lastMessageIsRead = obj.optBoolean("lastMessageIsRead", false),
        unreadCount = obj.optInt("unreadCount", 0),
        unreadMentionCount = obj.optInt("unreadMentionCount", 0),
        createdAt = obj.optLong("createdAt", 0L)
    )

    fun chatSummaryToJson(c: MessengerChatSummary): JSONObject = JSONObject().apply {
        put("id", c.id)
        put("type", c.type.wire)
        put("title", c.title)
        put("avatarColor", c.avatarColor)
        put("avatarUrl", c.avatarUrl)
        put("pinned", c.pinned)
        put("muted", c.muted)
        put("myRole", c.myRole)
        put("peerUserId", c.peerUserId)
        put("peerOnline", c.peerOnline)
        put("peerLastSeenAt", c.peerLastSeenAt)
        put("peerBio", c.peerBio)
        put("memberCount", c.memberCount)
        put("onlineCount", c.onlineCount)
        put("lastMessageId", c.lastMessageId)
        put("lastMessagePreview", c.lastMessagePreview)
        put("lastMessageSenderId", c.lastMessageSenderId)
        put("lastMessageSenderName", c.lastMessageSenderName)
        put("lastMessageKind", c.lastMessageKind.wire)
        put("lastMessageTime", c.lastMessageTime)
        put("lastMessageIsRead", c.lastMessageIsRead)
        put("unreadCount", c.unreadCount)
        put("unreadMentionCount", c.unreadMentionCount)
        put("createdAt", c.createdAt)
    }

    fun parseMessage(obj: JSONObject): MessengerMessage {
        val kind = MessengerMessageKind.fromWire(obj.optString("kind"))
        val payload = obj.optJSONObject("payload") ?: JSONObject()
        val tracks = mutableListOf<MessengerTrackItem>()
        var image: MessengerImageAttachment? = null
        var gameInvite: MessengerGameInvite? = null

        when (kind) {
            MessengerMessageKind.TRACK -> {
                val tt = payload.optString("trackTitle", "")
                if (tt.isNotBlank()) {
                    tracks.add(
                        MessengerTrackItem(
                            title = tt,
                            artist = payload.optString("trackArtist", ""),
                            album = payload.optString("album", ""),
                            fileName = payload.optString("fileName", ""),
                            artB64 = payload.optString("trackArt", ""),
                            artMediaId = payload.optString("artMediaId", ""),
                            artMediaUrl = payload.optString("artMediaUrl", ""),
                            mediaId = payload.optString("mediaId", ""),
                            mediaUrl = payload.optString("mediaUrl", ""),
                            durationMs = payload.optLong("durationMs", 0L),
                            sizeBytes = payload.optLong("sizeBytes", 0L),
                            format = payload.optString("format", "")
                        )
                    )
                }
            }
            MessengerMessageKind.AUDIO_BATCH -> {
                val arr = payload.optJSONArray("tracks")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val t = arr.optJSONObject(i) ?: continue
                        tracks.add(
                            MessengerTrackItem(
                                title = t.optString("title", "Аудио"),
                                artist = t.optString("artist", ""),
                                album = t.optString("album", ""),
                                fileName = t.optString("fileName", ""),
                                artB64 = t.optString("artB64", ""),
                                artMediaId = t.optString("artMediaId", ""),
                                artMediaUrl = t.optString("artMediaUrl", ""),
                                mediaId = t.optString("mediaId", ""),
                                mediaUrl = t.optString("mediaUrl", ""),
                                durationMs = t.optLong("durationMs", 0L),
                                sizeBytes = t.optLong("sizeBytes", 0L),
                                format = t.optString("format", "")
                            )
                        )
                    }
                }
            }
            MessengerMessageKind.IMAGE -> {
                val mid = payload.optString("mediaId", "")
                val murl = payload.optString("mediaUrl", "")
                if (mid.isNotBlank() || murl.isNotBlank()) {
                    image = MessengerImageAttachment(
                        mediaId = mid,
                        mediaUrl = murl.ifBlank { "/api/media/$mid" },
                        width = payload.optInt("width", 0),
                        height = payload.optInt("height", 0)
                    )
                }
            }
            MessengerMessageKind.GAME_INVITE -> {
                gameInvite = MessengerGameInvite(
                    game = payload.optString("game", "DURAK"),
                    gameTitle = payload.optString("gameTitle", "Дурак"),
                    roomCode = payload.optString("roomCode", "")
                )
            }
            else -> Unit
        }

        val reactArr = obj.optJSONArray("reactions")
        val reactions = mutableListOf<MessengerReaction>()
        if (reactArr != null) {
            for (i in 0 until reactArr.length()) {
                val ro = reactArr.optJSONObject(i) ?: continue
                reactions.add(
                    MessengerReaction(
                        emoji = ro.optString("emoji", ""),
                        count = ro.optInt("count", 0),
                        reactedByMe = ro.optBoolean("reactedByMe", false)
                    )
                )
            }
        }

        val statusStr = obj.optString("sendStatus", "")
        val sendStatus = when {
            statusStr.isNotBlank() -> MessageSendStatus.entries.firstOrNull { it.name == statusStr } ?: MessageSendStatus.SENT
            obj.optBoolean("isRead", false) -> MessageSendStatus.READ
            else -> MessageSendStatus.SENT
        }

        return MessengerMessage(
            id = obj.optInt("id", 0),
            chatId = obj.optInt("chatId", 0),
            senderId = obj.optInt("senderId", 0),
            senderUsername = obj.optString("senderUsername", "Игрок"),
            senderRole = obj.optString("senderRole", ""),
            senderAvatarUrl = obj.optString("senderAvatarUrl", ""),
            senderAvatarColor = obj.optString("senderAvatarColor", "#39C5BB").ifBlank { "#39C5BB" },
            titleText = obj.optString("titleText", ""),
            titleColor = obj.optString("titleColor", ""),
            clientMsgId = obj.optString("clientMsgId", ""),
            kind = kind,
            text = obj.optString("text", ""),
            tracks = tracks,
            image = image,
            gameInvite = gameInvite,
            replyToId = obj.optInt("replyToId", 0),
            replyUsername = obj.optString("replyUsername", ""),
            replyPreview = obj.optString("replyPreview", ""),
            forwardedFromUsername = obj.optString("forwardedFromUsername", ""),
            createdAt = obj.optLong("createdAt", 0L),
            editedAt = obj.optLong("editedAt", 0L),
            reactions = reactions,
            sendStatus = sendStatus
        )
    }

    fun messageToJson(m: MessengerMessage): JSONObject = JSONObject().apply {
        put("id", m.id)
        put("chatId", m.chatId)
        put("senderId", m.senderId)
        put("senderUsername", m.senderUsername)
        put("senderRole", m.senderRole)
        put("senderAvatarUrl", m.senderAvatarUrl)
        put("senderAvatarColor", m.senderAvatarColor)
        put("titleText", m.titleText)
        put("titleColor", m.titleColor)
        put("clientMsgId", m.clientMsgId)
        put("kind", m.kind.wire)
        put("text", m.text)
        put("payload", buildPayloadJson(m))
        put("replyToId", m.replyToId)
        put("replyUsername", m.replyUsername)
        put("replyPreview", m.replyPreview)
        put("forwardedFromUsername", m.forwardedFromUsername)
        put("createdAt", m.createdAt)
        put("editedAt", m.editedAt)
        put("isRead", m.sendStatus == MessageSendStatus.READ)
        put("sendStatus", m.sendStatus.name)
        put("reactions", JSONArray().apply {
            m.reactions.forEach { r ->
                put(JSONObject().apply {
                    put("emoji", r.emoji)
                    put("count", r.count)
                    put("reactedByMe", r.reactedByMe)
                })
            }
        })
    }

    fun buildPayloadJson(m: MessengerMessage): JSONObject = JSONObject().apply {
        when (m.kind) {
            MessengerMessageKind.TRACK -> {
                m.tracks.firstOrNull()?.let { t ->
                    put("trackTitle", t.title)
                    put("trackArtist", t.artist)
                    put("album", t.album)
                    put("fileName", t.fileName)
                    put("trackArt", t.artB64)
                    put("artMediaId", t.artMediaId)
                    put("artMediaUrl", t.artMediaUrl)
                    put("mediaId", t.mediaId)
                    put("mediaUrl", t.mediaUrl)
                    put("durationMs", t.durationMs)
                    put("sizeBytes", t.sizeBytes)
                    put("format", t.format)
                }
            }
            MessengerMessageKind.AUDIO_BATCH -> {
                put("tracks", JSONArray().apply {
                    m.tracks.forEach { t ->
                        put(JSONObject().apply {
                            put("title", t.title)
                            put("artist", t.artist)
                            put("album", t.album)
                            put("fileName", t.fileName)
                            put("artB64", t.artB64)
                            put("artMediaId", t.artMediaId)
                            put("artMediaUrl", t.artMediaUrl)
                            put("mediaId", t.mediaId)
                            put("mediaUrl", t.mediaUrl)
                            put("durationMs", t.durationMs)
                            put("sizeBytes", t.sizeBytes)
                            put("format", t.format)
                        })
                    }
                })
            }
            MessengerMessageKind.IMAGE -> {
                m.image?.let { img ->
                    put("mediaId", img.mediaId)
                    put("mediaUrl", img.mediaUrl)
                    put("width", img.width)
                    put("height", img.height)
                }
            }
            MessengerMessageKind.GAME_INVITE -> {
                m.gameInvite?.let { gi ->
                    put("game", gi.game)
                    put("gameTitle", gi.gameTitle)
                    put("roomCode", gi.roomCode)
                }
            }
            else -> Unit
        }
    }
}
