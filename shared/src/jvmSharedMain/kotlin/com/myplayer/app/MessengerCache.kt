package com.myplayer.app

import android.content.Context
import java.io.File

/**
 * Быстрый локальный JSON-кэш чатов и последних сообщений в `filesDir/messenger_cache/`.
 * Использует собственный лёгкий pure-Kotlin JSON-кодек (без зависимостей и без привязки к android.jar),
 * благодаря чему работает и на Android, и в чистых JVM unit-тестах.
 */
class MessengerCache(private val cacheDir: File) {

    constructor(context: Context) : this(File(context.applicationContext.filesDir, "messenger_cache"))

    private val chatsFile: File get() = File(cacheDir, "chats.json")
    private fun messagesFile(chatId: Int): File = File(cacheDir, "chat_$chatId.json")

    private fun atomicWrite(target: File, content: String) {
        runCatching {
            if (!cacheDir.exists()) cacheDir.mkdirs()
            val tmp = File(cacheDir, "${target.name}.tmp")
            tmp.writeText(content, Charsets.UTF_8)
            if (target.exists()) target.delete()
            tmp.renameTo(target)
        }
    }

    fun saveChats(userId: Int, chats: List<MessengerChatSummary>) {
        val root = mapOf(
            "userId" to userId,
            "savedAt" to System.currentTimeMillis(),
            "chats" to chats.map(::chatToMap)
        )
        atomicWrite(chatsFile, MiniJson.encode(root))
    }

    fun loadChats(expectedUserId: Int): List<MessengerChatSummary> = runCatching {
        if (!chatsFile.exists()) return emptyList()
        val root = MiniJson.parseObject(chatsFile.readText(Charsets.UTF_8)) ?: return emptyList()
        val cachedUid = root.int("userId", -1)
        if (expectedUserId > 0 && cachedUid > 0 && cachedUid != expectedUserId) return emptyList()
        val list = root.list("chats")
        list.mapNotNull { item -> (item as? Map<*, *>)?.let(::mapToChat) }
    }.getOrDefault(emptyList())

    /** После вытеснения диалога из памяти новое сообщение не должно затирать историю на диске. */
    @Synchronized
    fun saveIncoming(message: MessengerMessage): List<MessengerMessage> {
        val merged = MessengerLogic.upsertMessage(loadMessages(message.chatId), message)
        saveMessages(message.chatId, merged)
        return merged.take(60)
    }

    @Synchronized
    fun saveMessages(chatId: Int, messagesNewestFirst: List<MessengerMessage>) {
        val capped = messagesNewestFirst.take(60)
        val root = mapOf(
            "chatId" to chatId,
            "savedAt" to System.currentTimeMillis(),
            "messages" to capped.map(::messageToMap)
        )
        atomicWrite(messagesFile(chatId), MiniJson.encode(root))
    }

    @Synchronized
    fun loadMessages(chatId: Int): List<MessengerMessage> = runCatching {
        val f = messagesFile(chatId)
        if (!f.exists()) return emptyList()
        val root = MiniJson.parseObject(f.readText(Charsets.UTF_8)) ?: return emptyList()
        val list = root.list("messages")
        list.mapNotNull { item -> (item as? Map<*, *>)?.let(::mapToMessage) }
    }.getOrDefault(emptyList())

    fun clearAll() {
        runCatching {
            cacheDir.listFiles()?.forEach { it.delete() }
        }
    }

    private fun chatToMap(c: MessengerChatSummary): Map<String, Any?> = linkedMapOf(
        "id" to c.id,
        "type" to c.type.wire,
        "title" to c.title,
        "avatarColor" to c.avatarColor,
        "avatarUrl" to c.avatarUrl,
        "pinned" to c.pinned,
        "muted" to c.muted,
        "myRole" to c.myRole,
        "peerUserId" to c.peerUserId,
        "peerOnline" to c.peerOnline,
        "peerLastSeenAt" to c.peerLastSeenAt,
        "peerBio" to c.peerBio,
        "memberCount" to c.memberCount,
        "onlineCount" to c.onlineCount,
        "lastMessageId" to c.lastMessageId,
        "lastMessagePreview" to c.lastMessagePreview,
        "lastMessageSenderId" to c.lastMessageSenderId,
        "lastMessageSenderName" to c.lastMessageSenderName,
        "lastMessageKind" to c.lastMessageKind.wire,
        "lastMessageTime" to c.lastMessageTime,
        "lastMessageIsRead" to c.lastMessageIsRead,
        "unreadCount" to c.unreadCount,
        "unreadMentionCount" to c.unreadMentionCount,
        "createdAt" to c.createdAt
    )

    private fun mapToChat(m: Map<*, *>): MessengerChatSummary = MessengerChatSummary(
        id = m.int("id"),
        type = MessengerChatType.fromWire(m.str("type")),
        title = m.str("title", "Чат"),
        avatarColor = m.str("avatarColor", "#39C5BB").ifBlank { "#39C5BB" },
        avatarUrl = m.str("avatarUrl"),
        pinned = m.bool("pinned"),
        muted = m.bool("muted"),
        myRole = m.str("myRole", "member"),
        peerUserId = m.int("peerUserId"),
        peerOnline = m.bool("peerOnline"),
        peerLastSeenAt = m.long("peerLastSeenAt"),
        peerBio = m.str("peerBio"),
        memberCount = m.int("memberCount"),
        onlineCount = m.int("onlineCount"),
        lastMessageId = m.int("lastMessageId"),
        lastMessagePreview = m.str("lastMessagePreview"),
        lastMessageSenderId = m.int("lastMessageSenderId"),
        lastMessageSenderName = m.str("lastMessageSenderName"),
        lastMessageKind = MessengerMessageKind.fromWire(m.str("lastMessageKind")),
        lastMessageTime = m.long("lastMessageTime"),
        lastMessageIsRead = m.bool("lastMessageIsRead"),
        unreadCount = m.int("unreadCount"),
        unreadMentionCount = m.int("unreadMentionCount"),
        createdAt = m.long("createdAt")
    )

    private fun messageToMap(m: MessengerMessage): Map<String, Any?> = linkedMapOf(
        "id" to m.id,
        "chatId" to m.chatId,
        "senderId" to m.senderId,
        "senderUsername" to m.senderUsername,
        "senderRole" to m.senderRole,
        "senderAvatarUrl" to m.senderAvatarUrl,
        "senderAvatarColor" to m.senderAvatarColor,
        "titleText" to m.titleText,
        "titleColor" to m.titleColor,
        "clientMsgId" to m.clientMsgId,
        "kind" to m.kind.wire,
        "text" to m.text,
        "tracks" to m.tracks.map { t ->
            linkedMapOf(
                "title" to t.title,
                "artist" to t.artist,
                "album" to t.album,
                "fileName" to t.fileName,
                "artB64" to t.artB64,
                "artMediaId" to t.artMediaId,
                "artMediaUrl" to t.artMediaUrl,
                "mediaId" to t.mediaId,
                "mediaUrl" to t.mediaUrl,
                "durationMs" to t.durationMs,
                "sizeBytes" to t.sizeBytes,
                "format" to t.format
            )
        },
        "image" to m.image?.let { img ->
            linkedMapOf("mediaId" to img.mediaId, "mediaUrl" to img.mediaUrl, "width" to img.width, "height" to img.height)
        },
        "gameInvite" to m.gameInvite?.let { gi ->
            linkedMapOf("game" to gi.game, "gameTitle" to gi.gameTitle, "roomCode" to gi.roomCode)
        },
        "replyToId" to m.replyToId,
        "replyUsername" to m.replyUsername,
        "replyPreview" to m.replyPreview,
        "forwardedFromUsername" to m.forwardedFromUsername,
        "createdAt" to m.createdAt,
        "editedAt" to m.editedAt,
        "sendStatus" to m.sendStatus.name,
        "reactions" to m.reactions.map { r ->
            linkedMapOf("emoji" to r.emoji, "count" to r.count, "reactedByMe" to r.reactedByMe)
        }
    )

    private fun mapToMessage(m: Map<*, *>): MessengerMessage {
        val tracks = m.list("tracks").mapNotNull { it as? Map<*, *> }.map { tm ->
            MessengerTrackItem(
                title = tm.str("title"),
                artist = tm.str("artist"),
                album = tm.str("album"),
                fileName = tm.str("fileName"),
                artB64 = tm.str("artB64"),
                artMediaId = tm.str("artMediaId"),
                artMediaUrl = tm.str("artMediaUrl"),
                mediaId = tm.str("mediaId"),
                mediaUrl = tm.str("mediaUrl"),
                durationMs = tm.long("durationMs"),
                sizeBytes = tm.long("sizeBytes"),
                format = tm.str("format")
            )
        }
        val image = (m["image"] as? Map<*, *>)?.let { im ->
            MessengerImageAttachment(
                mediaId = im.str("mediaId"),
                mediaUrl = im.str("mediaUrl"),
                width = im.int("width"),
                height = im.int("height")
            )
        }
        val invite = (m["gameInvite"] as? Map<*, *>)?.let { gm ->
            MessengerGameInvite(
                game = gm.str("game", "DURAK"),
                gameTitle = gm.str("gameTitle", "Дурак"),
                roomCode = gm.str("roomCode")
            )
        }
        val reactions = m.list("reactions").mapNotNull { it as? Map<*, *> }.map { rm ->
            MessengerReaction(
                emoji = rm.str("emoji"),
                count = rm.int("count"),
                reactedByMe = rm.bool("reactedByMe")
            )
        }
        val statusName = m.str("sendStatus", MessageSendStatus.SENT.name)
        val status = MessageSendStatus.entries.firstOrNull { it.name == statusName } ?: MessageSendStatus.SENT
        return MessengerMessage(
            id = m.int("id"),
            chatId = m.int("chatId"),
            senderId = m.int("senderId"),
            senderUsername = m.str("senderUsername", "Игрок"),
            senderRole = m.str("senderRole"),
            senderAvatarUrl = m.str("senderAvatarUrl"),
            senderAvatarColor = m.str("senderAvatarColor", "#39C5BB").ifBlank { "#39C5BB" },
            titleText = m.str("titleText"),
            titleColor = m.str("titleColor"),
            clientMsgId = m.str("clientMsgId"),
            kind = MessengerMessageKind.fromWire(m.str("kind")),
            text = m.str("text"),
            tracks = tracks,
            image = image,
            gameInvite = invite,
            replyToId = m.int("replyToId"),
            replyUsername = m.str("replyUsername"),
            replyPreview = m.str("replyPreview"),
            forwardedFromUsername = m.str("forwardedFromUsername"),
            createdAt = m.long("createdAt"),
            editedAt = m.long("editedAt"),
            reactions = reactions,
            sendStatus = status
        )
    }

    private fun Map<*, *>.str(k: String, def: String = ""): String = this[k]?.toString() ?: def
    private fun Map<*, *>.int(k: String, def: Int = 0): Int = (this[k] as? Number)?.toInt() ?: def
    private fun Map<*, *>.long(k: String, def: Long = 0L): Long = (this[k] as? Number)?.toLong() ?: def
    private fun Map<*, *>.bool(k: String, def: Boolean = false): Boolean = (this[k] as? Boolean) ?: def
    private fun Map<*, *>.list(k: String): List<*> = (this[k] as? List<*>) ?: emptyList<Any>()
}

private object MiniJson {
    fun encode(value: Any?): String {
        val sb = StringBuilder(256)
        writeValue(sb, value)
        return sb.toString()
    }

    private fun writeValue(sb: StringBuilder, value: Any?) {
        when (value) {
            null -> sb.append("null")
            is Boolean -> sb.append(if (value) "true" else "false")
            is Number -> sb.append(value.toString())
            is String -> writeString(sb, value)
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, v) in value) {
                    if (!first) sb.append(',')
                    first = false
                    writeString(sb, k.toString())
                    sb.append(':')
                    writeValue(sb, v)
                }
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                var first = true
                for (item in value) {
                    if (!first) sb.append(',')
                    first = false
                    writeValue(sb, item)
                }
                sb.append(']')
            }
            else -> writeString(sb, value.toString())
        }
    }

    private fun writeString(sb: StringBuilder, s: String) {
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append(String.format("\\u%04x", ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    fun parseObject(json: String): Map<String, Any?>? {
        val p = Parser(json)
        val v = p.parseValue()
        @Suppress("UNCHECKED_CAST")
        return v as? Map<String, Any?>
    }

    private class Parser(private val s: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWs()
            if (pos >= s.length) return null
            return when (s[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> { pos += 4; true }
                'f' -> { pos += 5; false }
                'n' -> { pos += 4; null }
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < s.length && s[pos] == '}') {
                pos++
                return map
            }
            while (pos < s.length) {
                skipWs()
                val key = parseString()
                skipWs()
                if (pos < s.length && s[pos] == ':') pos++
                val value = parseValue()
                map[key] = value
                skipWs()
                if (pos < s.length && s[pos] == ',') {
                    pos++
                } else if (pos < s.length && s[pos] == '}') {
                    pos++
                    break
                } else {
                    break
                }
            }
            return map
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWs()
            if (pos < s.length && s[pos] == ']') {
                pos++
                return list
            }
            while (pos < s.length) {
                list.add(parseValue())
                skipWs()
                if (pos < s.length && s[pos] == ',') {
                    pos++
                } else if (pos < s.length && s[pos] == ']') {
                    pos++
                    break
                } else {
                    break
                }
            }
            return list
        }

        private fun parseString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < s.length) {
                val c = s[pos++]
                if (c == '"') break
                if (c == '\\' && pos < s.length) {
                    when (val e = s[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 <= s.length) {
                                val code = s.substring(pos, pos + 4).toIntOrNull(16) ?: 0
                                sb.append(code.toChar())
                                pos += 4
                            }
                        }
                        else -> sb.append(e)
                    }
                } else {
                    sb.append(c)
                }
            }
            return sb.toString()
        }

        private fun parseNumber(): Number {
            val start = pos
            var isFloat = false
            while (pos < s.length) {
                val c = s[pos]
                if (c in '0'..'9' || c == '-' || c == '+') {
                    pos++
                } else if (c == '.' || c == 'e' || c == 'E') {
                    isFloat = true
                    pos++
                } else {
                    break
                }
            }
            val token = s.substring(start, pos)
            return if (isFloat) token.toDoubleOrNull() ?: 0.0 else token.toLongOrNull() ?: 0L
        }

        private fun skipWs() {
            while (pos < s.length && s[pos] <= ' ') pos++
        }
    }
}
