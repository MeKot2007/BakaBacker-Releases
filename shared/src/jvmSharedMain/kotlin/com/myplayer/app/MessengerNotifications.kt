package com.myplayer.app

import com.myplayer.app.shared.R
import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

enum class GlobalChatNotifyMode(val wire: String, val title: String, val subtitle: String) {
    ALL("all", "Все сообщения", "Уведомлять обо всех новых сообщениях в Общем чате"),
    MENTIONS_AND_REPLIES("mentions", "Только @упоминания и ответы", "Тихо, пока тебя не пинганут или не ответят"),
    OFF("off", "Выключено", "Без уведомлений из Общего чата");

    companion object {
        fun fromWire(raw: String?): GlobalChatNotifyMode =
            entries.firstOrNull { it.wire == raw } ?: ALL
    }
}

data class MessengerNotificationSettings(
    val globalChatMode: GlobalChatNotifyMode = GlobalChatNotifyMode.ALL,
    val systemNotificationsEnabled: Boolean = true,
    val inAppBannersEnabled: Boolean = true,
    val soundAndVibration: Boolean = true
)

data class MessengerInAppBanner(
    val nonce: Long,
    val chatId: Int,
    val chatTitle: String,
    val chatType: MessengerChatType,
    val senderName: String,
    val senderAvatarUrl: String,
    val senderAvatarColor: String,
    val previewText: String,
    val isMentionOrReply: Boolean
)

enum class NotificationDeliveryTarget {
    NONE,
    IN_APP_BANNER,
    SYSTEM_NOTIFICATION
}

/**
 * Чистая детерминированная политика уведомлений мессенджера (тестируется на JVM без Android).
 */
object MessengerNotificationPolicy {
    fun decideTarget(
        message: MessengerMessage,
        chat: MessengerChatSummary?,
        settings: MessengerNotificationSettings,
        myUserId: Int,
        myUsername: String,
        isAppInForeground: Boolean,
        isMessengerScreenOpen: Boolean,
        activeChatId: Int?
    ): NotificationDeliveryTarget {
        if (message.senderId == myUserId && myUserId > 0) return NotificationDeliveryTarget.NONE
        if (message.kind == MessengerMessageKind.SYSTEM) return NotificationDeliveryTarget.NONE
        if (chat?.type == MessengerChatType.SAVED) return NotificationDeliveryTarget.NONE

        // Пользователь прямо сейчас читает именно этот чат на экране
        if (isAppInForeground && isMessengerScreenOpen && activeChatId == message.chatId) {
            return NotificationDeliveryTarget.NONE
        }

        val mentionsMe = myUsername.isNotBlank() && MessengerLogic.containsMentionOf(message.text, myUsername)
        val repliesToMe = myUsername.isNotBlank() &&
            message.replyToId > 0 &&
            message.replyUsername.equals(myUsername, ignoreCase = true)
        val isDirectPing = mentionsMe || repliesToMe

        // Замьюченный чат молчит, кроме прямых @упоминаний и ответов тебе (как в Telegram)
        if (chat?.muted == true && !isDirectPing) {
            return NotificationDeliveryTarget.NONE
        }

        val chatType = chat?.type ?: if (message.chatId == 1) MessengerChatType.GLOBAL else MessengerChatType.DIRECT
        if (chatType == MessengerChatType.GLOBAL) {
            when (settings.globalChatMode) {
                GlobalChatNotifyMode.OFF -> return NotificationDeliveryTarget.NONE
                GlobalChatNotifyMode.MENTIONS_AND_REPLIES -> if (!isDirectPing) return NotificationDeliveryTarget.NONE
                GlobalChatNotifyMode.ALL -> {}
            }
        }

        return if (isAppInForeground) {
            if (settings.inAppBannersEnabled) NotificationDeliveryTarget.IN_APP_BANNER
            else NotificationDeliveryTarget.NONE
        } else {
            if (settings.systemNotificationsEnabled) NotificationDeliveryTarget.SYSTEM_NOTIFICATION
            else NotificationDeliveryTarget.NONE
        }
    }

    fun shouldNotifyBackgroundSummary(
        chat: MessengerChatSummary,
        settings: MessengerNotificationSettings,
        myUserId: Int,
        lastNotifiedMessageId: Int
    ): Boolean {
        if (!settings.systemNotificationsEnabled) return false
        if (chat.type == MessengerChatType.SAVED) return false
        if (chat.unreadCount <= 0) return false
        if (chat.lastMessageId <= 0 || chat.lastMessageId <= lastNotifiedMessageId) return false
        if (chat.lastMessageSenderId == myUserId && myUserId > 0) return false
        if (chat.lastMessageKind == MessengerMessageKind.SYSTEM) return false

        val hasMention = chat.unreadMentionCount > 0
        if (chat.muted && !hasMention) return false

        if (chat.type == MessengerChatType.GLOBAL) {
            when (settings.globalChatMode) {
                GlobalChatNotifyMode.OFF -> return false
                GlobalChatNotifyMode.MENTIONS_AND_REPLIES -> if (!hasMention) return false
                GlobalChatNotifyMode.ALL -> {}
            }
        }
        return true
    }
}

private data class NotifMessageLine(
    val messageId: Int,
    val senderName: String,
    val senderId: Int,
    val senderColorHex: String,
    val senderAvatarUrl: String,
    val text: String,
    val timestampMs: Long
)

/**
 * Центральный менеджер уведомлений мессенджера BakaBacker:
 * - Системные уведомления Android (MessagingStyle, аватарка, группировка, «Ответить», «Прочитано», переход в чат)
 * - Всплывающий Telegram-баннер поверх плеера и игр, когда приложение открыто
 * - Персистентная дедупликация по chatId -> lastNotifiedMessageId (WebSocket + JobScheduler не дублируют друг друга)
 */
object MessengerNotificationManager {
    private const val PREFS_NAME = "baka_backer_messenger_notif_prefs"
    private const val KEY_GLOBAL_MODE = "global_chat_mode"
    private const val KEY_SYSTEM_ENABLED = "system_enabled"
    private const val KEY_BANNER_ENABLED = "banner_enabled"
    private const val KEY_SOUND_VIBRO = "sound_vibro"
    private const val KEY_LAST_NOTIFIED_PREFIX = "last_notified_msg_"

    const val CHANNEL_MESSAGES = "baka_messenger_messages"
    const val CHANNEL_MENTIONS = "baka_messenger_mentions"
    const val CHANNEL_SILENT = "baka_messenger_silent"

    const val EXTRA_OPEN_MESSENGER_CHAT_ID = "extra_open_messenger_chat_id"
    const val ACTION_QUICK_REPLY = "com.myplayer.app.action.MESSENGER_QUICK_REPLY"
    const val ACTION_MARK_READ = "com.myplayer.app.action.MESSENGER_MARK_READ"
    const val KEY_QUICK_REPLY_TEXT = "key_quick_reply_text"
    const val EXTRA_CHAT_ID = "extra_chat_id"
    const val EXTRA_LAST_MSG_ID = "extra_last_msg_id"

    private const val GROUP_KEY = "com.myplayer.app.MESSENGER_GROUP"
    private const val SUMMARY_NOTIF_ID = 42_000
    private const val CHAT_NOTIF_BASE_ID = 42_100

    private val bgExecutor = Executors.newSingleThreadExecutor()
    private val historyByChat = ConcurrentHashMap<Int, MutableList<NotifMessageLine>>()
    private val avatarCache = ConcurrentHashMap<String, Bitmap>()

    @Volatile
    var isAppInForeground: Boolean = false

    @Volatile
    var isMessengerScreenOpen: Boolean = false

    private val _settings = MutableStateFlow(MessengerNotificationSettings())
    val settings: StateFlow<MessengerNotificationSettings> = _settings.asStateFlow()

    private val _inAppBanner = MutableStateFlow<MessengerInAppBanner?>(null)
    val inAppBanner: StateFlow<MessengerInAppBanner?> = _inAppBanner.asStateFlow()

    private val _pendingOpenChatId = MutableStateFlow<Int?>(null)
    val pendingOpenChatId: StateFlow<Int?> = _pendingOpenChatId.asStateFlow()

    @Volatile
    private var channelsCreated = false

    @Volatile
    private var settingsLoaded = false

    fun ensureInitialized(context: Context) {
        val appCtx = context.applicationContext
        if (!settingsLoaded) {
            synchronized(this) {
                if (!settingsLoaded) {
                    val p = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    _settings.value = MessengerNotificationSettings(
                        globalChatMode = GlobalChatNotifyMode.fromWire(p.getString(KEY_GLOBAL_MODE, "all")),
                        systemNotificationsEnabled = p.getBoolean(KEY_SYSTEM_ENABLED, true),
                        inAppBannersEnabled = p.getBoolean(KEY_BANNER_ENABLED, true),
                        soundAndVibration = p.getBoolean(KEY_SOUND_VIBRO, true)
                    )
                    settingsLoaded = true
                }
            }
        }
        ensureChannels(appCtx)
    }

    fun updateSettings(context: Context, transform: (MessengerNotificationSettings) -> MessengerNotificationSettings) {
        ensureInitialized(context)
        val next = transform(_settings.value)
        _settings.value = next
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_GLOBAL_MODE, next.globalChatMode.wire)
            .putBoolean(KEY_SYSTEM_ENABLED, next.systemNotificationsEnabled)
            .putBoolean(KEY_BANNER_ENABLED, next.inAppBannersEnabled)
            .putBoolean(KEY_SOUND_VIBRO, next.soundAndVibration)
            .apply()
    }

    fun ensureChannels(context: Context) {
        if (channelsCreated || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        synchronized(this) {
            if (channelsCreated) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val msgChannel = NotificationChannel(
                CHANNEL_MESSAGES,
                "Сообщения мессенджера",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Личные сообщения, группы и Общий чат BakaBacker"
                enableVibration(true)
                setShowBadge(true)
            }
            val mentionChannel = NotificationChannel(
                CHANNEL_MENTIONS,
                "Упоминания @ и ответы",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Когда тебя упоминают через @ник или отвечают на твоё сообщение"
                enableVibration(true)
                setShowBadge(true)
            }
            val silentChannel = NotificationChannel(
                CHANNEL_SILENT,
                "Тихие уведомления чата",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Сообщения мессенджера без звука и вибрации"
                enableVibration(false)
                setSound(null, null)
                setShowBadge(true)
            }
            nm.createNotificationChannels(listOf(msgChannel, mentionChannel, silentChannel))
            channelsCreated = true
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun requestOpenChatFromNotification(chatId: Int) {
        if (chatId > 0) {
            _pendingOpenChatId.value = chatId
        }
    }

    fun consumePendingOpenChatId(): Int? {
        val cur = _pendingOpenChatId.value
        _pendingOpenChatId.value = null
        return cur
    }

    fun dismissInAppBanner() {
        _inAppBanner.value = null
    }

    fun getLastNotifiedMessageId(context: Context, chatId: Int): Int {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt("$KEY_LAST_NOTIFIED_PREFIX$chatId", 0)
    }

    fun markLastNotifiedMessageId(context: Context, chatId: Int, messageId: Int) {
        if (chatId <= 0 || messageId <= 0) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prev = prefs.getInt("$KEY_LAST_NOTIFIED_PREFIX$chatId", 0)
        if (messageId > prev) {
            prefs.edit().putInt("$KEY_LAST_NOTIFIED_PREFIX$chatId", messageId).apply()
        }
    }

    /**
     * Вызывается из MessengerViewModel при получении реального `msg_new` по WebSocket.
     */
    fun onIncomingRealtimeMessage(
        context: Context,
        message: MessengerMessage,
        chat: MessengerChatSummary?,
        myUserId: Int,
        myUsername: String,
        activeChatId: Int?
    ) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        if (message.id <= 0) return

        // Не дублируем уже показанное сообщение
        val lastNotified = getLastNotifiedMessageId(appCtx, message.chatId)
        if (message.id <= lastNotified) return

        val currentSettings = _settings.value
        val target = MessengerNotificationPolicy.decideTarget(
            message = message,
            chat = chat,
            settings = currentSettings,
            myUserId = myUserId,
            myUsername = myUsername,
            isAppInForeground = isAppInForeground,
            isMessengerScreenOpen = isMessengerScreenOpen,
            activeChatId = activeChatId
        )
        if (target == NotificationDeliveryTarget.NONE) {
            if (isAppInForeground && isMessengerScreenOpen && activeChatId == message.chatId) {
                markLastNotifiedMessageId(appCtx, message.chatId, message.id)
            }
            return
        }

        markLastNotifiedMessageId(appCtx, message.chatId, message.id)

        val mentionsMe = myUsername.isNotBlank() && MessengerLogic.containsMentionOf(message.text, myUsername)
        val repliesToMe = myUsername.isNotBlank() &&
            message.replyToId > 0 &&
            message.replyUsername.equals(myUsername, ignoreCase = true)
        val isDirectPing = mentionsMe || repliesToMe

        val chatType = chat?.type ?: if (message.chatId == 1) MessengerChatType.GLOBAL else MessengerChatType.DIRECT
        val chatTitle = chat?.title?.takeIf { it.isNotBlank() }
            ?: if (chatType == MessengerChatType.GLOBAL) "Общий чат" else message.senderUsername
        val preview = message.previewText.ifBlank { "Новое сообщение" }

        when (target) {
            NotificationDeliveryTarget.IN_APP_BANNER -> {
                _inAppBanner.value = MessengerInAppBanner(
                    nonce = System.nanoTime(),
                    chatId = message.chatId,
                    chatTitle = chatTitle,
                    chatType = chatType,
                    senderName = message.senderUsername.ifBlank { chatTitle },
                    senderAvatarUrl = message.senderAvatarUrl.ifBlank { chat?.avatarUrl.orEmpty() },
                    senderAvatarColor = message.senderAvatarColor.ifBlank { chat?.avatarColor ?: "#E63956" },
                    previewText = preview,
                    isMentionOrReply = isDirectPing
                )
            }
            NotificationDeliveryTarget.SYSTEM_NOTIFICATION -> {
                val line = NotifMessageLine(
                    messageId = message.id,
                    senderName = message.senderUsername.ifBlank { chatTitle },
                    senderId = message.senderId,
                    senderColorHex = message.senderAvatarColor.ifBlank { chat?.avatarColor ?: "#39C5BB" },
                    senderAvatarUrl = message.senderAvatarUrl.ifBlank { chat?.avatarUrl.orEmpty() },
                    text = if (isDirectPing && chatType != MessengerChatType.DIRECT) "@ $preview" else preview,
                    timestampMs = if (message.createdAt > 0L) message.createdAt else System.currentTimeMillis()
                )
                postSystemNotificationAsync(
                    context = appCtx,
                    chatId = message.chatId,
                    chatTitle = chatTitle,
                    chatType = chatType,
                    line = line,
                    isMentionOrReply = isDirectPing
                )
            }
            NotificationDeliveryTarget.NONE -> {}
        }
    }

    /**
     * Вызывается из фонового JobScheduler, когда плеер закрыт и не играет музыку.
     */
    fun onBackgroundChatsPoll(
        context: Context,
        chats: List<MessengerChatSummary>,
        myUserId: Int
    ) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        if (isAppInForeground) return
        val currentSettings = _settings.value
        if (!currentSettings.systemNotificationsEnabled) return
        if (!hasNotificationPermission(appCtx)) return

        for (chat in chats) {
            val lastNotified = getLastNotifiedMessageId(appCtx, chat.id)
            if (!MessengerNotificationPolicy.shouldNotifyBackgroundSummary(chat, currentSettings, myUserId, lastNotified)) {
                continue
            }
            markLastNotifiedMessageId(appCtx, chat.id, chat.lastMessageId)

            val sender = chat.lastMessageSenderName.ifBlank { chat.title }
            val preview = chat.lastMessagePreview.ifBlank {
                if (chat.unreadCount > 1) "Новых сообщений: ${chat.unreadCount}" else "Новое сообщение"
            }
            val line = NotifMessageLine(
                messageId = chat.lastMessageId,
                senderName = sender,
                senderId = chat.lastMessageSenderId,
                senderColorHex = chat.avatarColor,
                senderAvatarUrl = chat.avatarUrl,
                text = if (chat.unreadMentionCount > 0) "@ $preview" else preview,
                timestampMs = if (chat.lastMessageTime > 0L) chat.lastMessageTime else System.currentTimeMillis()
            )
            postSystemNotificationSync(
                context = appCtx,
                chatId = chat.id,
                chatTitle = chat.title,
                chatType = chat.type,
                line = line,
                isMentionOrReply = chat.unreadMentionCount > 0
            )
        }
    }

    fun clearChatNotification(context: Context, chatId: Int, upToMessageId: Int = 0) {
        if (chatId <= 0) return
        val appCtx = context.applicationContext
        historyByChat.remove(chatId)
        if (upToMessageId > 0) {
            markLastNotifiedMessageId(appCtx, chatId, upToMessageId)
        }
        val currentBanner = _inAppBanner.value
        if (currentBanner != null && currentBanner.chatId == chatId) {
            _inAppBanner.value = null
        }
        val nm = NotificationManagerCompat.from(appCtx)
        runCatching { nm.cancel(CHAT_NOTIF_BASE_ID + chatId) }
        if (historyByChat.isEmpty()) {
            runCatching { nm.cancel(SUMMARY_NOTIF_ID) }
        }
    }

    fun clearAllNotifications(context: Context) {
        val appCtx = context.applicationContext
        val keys = historyByChat.keys.toList()
        historyByChat.clear()
        _inAppBanner.value = null
        val nm = NotificationManagerCompat.from(appCtx)
        keys.forEach { cid -> runCatching { nm.cancel(CHAT_NOTIF_BASE_ID + cid) } }
        runCatching { nm.cancel(SUMMARY_NOTIF_ID) }
    }

    private fun postSystemNotificationAsync(
        context: Context,
        chatId: Int,
        chatTitle: String,
        chatType: MessengerChatType,
        line: NotifMessageLine,
        isMentionOrReply: Boolean
    ) {
        if (!hasNotificationPermission(context)) return
        bgExecutor.execute {
            postSystemNotificationSync(context, chatId, chatTitle, chatType, line, isMentionOrReply)
        }
    }

    private fun postSystemNotificationSync(
        context: Context,
        chatId: Int,
        chatTitle: String,
        chatType: MessengerChatType,
        line: NotifMessageLine,
        isMentionOrReply: Boolean
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val list = historyByChat.computeIfAbsent(chatId) { ArrayList() }
        synchronized(list) {
            if (list.none { it.messageId == line.messageId }) {
                list.add(line)
                while (list.size > 6) list.removeAt(0)
            }
        }
        val snapshot = synchronized(list) { list.toList() }

        val avatarBmp = resolveCircularAvatarBitmap(context, line.senderAvatarUrl, line.senderName, line.senderColorHex)

        val mePerson = Person.Builder().setName("Вы").build()
        val style = NotificationCompat.MessagingStyle(mePerson)
            .setGroupConversation(chatType != MessengerChatType.DIRECT)
        if (chatType != MessengerChatType.DIRECT) {
            style.setConversationTitle(chatTitle)
        }
        for (item in snapshot) {
            val itemBmp = if (item.senderAvatarUrl == line.senderAvatarUrl && item.senderName == line.senderName) {
                avatarBmp
            } else {
                resolveCircularAvatarBitmap(context, item.senderAvatarUrl, item.senderName, item.senderColorHex)
            }
            val person = Person.Builder()
                .setKey("u_${item.senderId}_${item.senderName}")
                .setName(item.senderName)
                .apply {
                    if (itemBmp != null) setIcon(IconCompat.createWithBitmap(itemBmp))
                }
                .build()
            style.addMessage(item.text, item.timestampMs, person)
        }

        val openIntent = AppPlatform.current.mainActivityIntent(context).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_MESSENGER_CHAT_ID, chatId)
        }
        val openPi = PendingIntent.getActivity(
            context,
            CHAT_NOTIF_BASE_ID + chatId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Быстрый ответ прямо из шторки (RemoteInput требует FLAG_MUTABLE на Android 12+)
        val replyFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val replyIntent = Intent(context, MessengerNotificationActionReceiver::class.java).apply {
            action = ACTION_QUICK_REPLY
            putExtra(EXTRA_CHAT_ID, chatId)
            putExtra(EXTRA_LAST_MSG_ID, line.messageId)
        }
        val replyPi = PendingIntent.getBroadcast(
            context,
            CHAT_NOTIF_BASE_ID + chatId * 2 + 1,
            replyIntent,
            replyFlags
        )
        val remoteInput = RemoteInput.Builder(KEY_QUICK_REPLY_TEXT)
            .setLabel("Ответить...")
            .build()
        val replyAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_send,
            "Ответить",
            replyPi
        ).addRemoteInput(remoteInput).setAllowGeneratedReplies(true).build()

        // Кнопка «Прочитано»
        val readIntent = Intent(context, MessengerNotificationActionReceiver::class.java).apply {
            action = ACTION_MARK_READ
            putExtra(EXTRA_CHAT_ID, chatId)
            putExtra(EXTRA_LAST_MSG_ID, line.messageId)
        }
        val readPi = PendingIntent.getBroadcast(
            context,
            CHAT_NOTIF_BASE_ID + chatId * 2 + 2,
            readIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val readAction = NotificationCompat.Action.Builder(
            android.R.drawable.checkbox_on_background,
            "Прочитано",
            readPi
        ).build()

        val channelId = when {
            !_settings.value.soundAndVibration -> CHANNEL_SILENT
            isMentionOrReply -> CHANNEL_MENTIONS
            else -> CHANNEL_MESSAGES
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(if (chatType == MessengerChatType.DIRECT) line.senderName else chatTitle)
            .setContentText(line.text)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(if (_settings.value.soundAndVibration) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .setGroup(GROUP_KEY)
            .setWhen(line.timestampMs)
            .setShowWhen(true)
            .addAction(replyAction)
            .addAction(readAction)
            .apply {
                if (avatarBmp != null) setLargeIcon(avatarBmp)
                if (!_settings.value.soundAndVibration) setSilent(true)
            }

        val nm = NotificationManagerCompat.from(context)
        runCatching {
            nm.notify(CHAT_NOTIF_BASE_ID + chatId, builder.build())
            if (historyByChat.size >= 2) {
                val summary = NotificationCompat.Builder(context, CHANNEL_SILENT)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("BakaBacker Чат")
                    .setContentText("Новые сообщения в ${historyByChat.size} чатах")
                    .setGroup(GROUP_KEY)
                    .setGroupSummary(true)
                    .setAutoCancel(true)
                    .setSilent(true)
                    .setContentIntent(openPi)
                    .build()
                nm.notify(SUMMARY_NOTIF_ID, summary)
            }
        }
    }

    private fun resolveCircularAvatarBitmap(
        context: Context,
        avatarUrl: String,
        name: String,
        colorHex: String
    ): Bitmap? {
        val resolvedUrl = MessengerCodec.resolveMediaUrl(OnlineServerConfig.DEFAULT_SERVER_ADDRESS, avatarUrl)
        val cacheKey = if (resolvedUrl.isNotBlank()) resolvedUrl else "init_${name}_${colorHex}"
        avatarCache[cacheKey]?.let { return it }

        val bmp: Bitmap? = if (resolvedUrl.isNotBlank()) {
            runCatching {
                val client = MessengerClient(OnlineServerConfig.DEFAULT_SERVER_ADDRESS)
                val out = ByteArrayOutputStream()
                val (ok, _) = kotlinx.coroutines.runBlocking {
                    client.downloadMediaToStream(resolvedUrl, out)
                }
                if (ok && out.size() > 0) {
                    val raw = BitmapFactory.decodeByteArray(out.toByteArray(), 0, out.size())
                    raw?.let { cropCircleBitmap(it, 128) }
                } else null
            }.getOrNull()
        } else null

        val finalBmp = bmp ?: createInitialsAvatarBitmap(name, colorHex, 128)
        if (avatarCache.size > 40) avatarCache.clear()
        avatarCache[cacheKey] = finalBmp
        return finalBmp
    }

    private fun cropCircleBitmap(source: Bitmap, sizePx: Int): Bitmap {
        val scaled = Bitmap.createScaledBitmap(source, sizePx, sizePx, true)
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = Rect(0, 0, sizePx, sizePx)
        canvas.drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(scaled, rect, rect, paint)
        return out
    }

    private fun createInitialsAvatarBitmap(name: String, colorHex: String, sizePx: Int): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val bgColor = runCatching {
            android.graphics.Color.parseColor(colorHex.ifBlank { "#E63956" })
        }.getOrDefault(0xFFE63956.toInt())
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        canvas.drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f, bgPaint)

        val initials = name.trim().split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "?" }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = sizePx * 0.42f
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        val fm = textPaint.fontMetrics
        val cy = sizePx / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(initials, sizePx / 2f, cy, textPaint)
        return out
    }
}

/**
 * Обработчик кнопок «Ответить» (RemoteInput) и «Прочитано» прямо из системной шторки Android.
 */
class MessengerNotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val chatId = intent.getIntExtra(MessengerNotificationManager.EXTRA_CHAT_ID, 0)
        val lastMsgId = intent.getIntExtra(MessengerNotificationManager.EXTRA_LAST_MSG_ID, 0)
        if (chatId <= 0) return

        val appCtx = context.applicationContext
        GlobalLeaderboardManager.ensureLoaded(appCtx)
        val auth = GlobalLeaderboardManager.authState
        val token = if (auth.isLoggedIn) auth.token else ""

        when (intent.action) {
            MessengerNotificationManager.ACTION_MARK_READ -> {
                val pending = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        if (token.isNotBlank() && lastMsgId > 0) {
                            MessengerClient(OnlineServerConfig.DEFAULT_SERVER_ADDRESS)
                                .markRead(token, chatId, lastMsgId)
                        }
                        MessengerNotificationManager.clearChatNotification(appCtx, chatId, lastMsgId)
                        MessengerViewModel.refreshChats(silent = true)
                    } finally {
                        pending.finish()
                    }
                }
            }

            MessengerNotificationManager.ACTION_QUICK_REPLY -> {
                val replyText = RemoteInput.getResultsFromIntent(intent)
                    ?.getCharSequence(MessengerNotificationManager.KEY_QUICK_REPLY_TEXT)
                    ?.toString()
                    ?.trim()
                    .orEmpty()
                if (replyText.isEmpty() || token.isBlank()) {
                    MessengerNotificationManager.clearChatNotification(appCtx, chatId, lastMsgId)
                    return
                }
                val pending = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val client = MessengerClient(OnlineServerConfig.DEFAULT_SERVER_ADDRESS)
                        val msg = MessengerMessage(
                            id = -1,
                            chatId = chatId,
                            senderId = auth.userId,
                            senderUsername = auth.username,
                            clientMsgId = "qr_${UUID.randomUUID().toString().take(12)}",
                            kind = MessengerMessageKind.TEXT,
                            text = replyText.take(2000),
                            createdAt = System.currentTimeMillis()
                        )
                        val res = client.sendMessage(token, msg)
                        val sentId = res.json?.optJSONObject("message")?.optInt("id", lastMsgId) ?: lastMsgId
                        if (sentId > 0) {
                            client.markRead(token, chatId, sentId)
                        }
                        MessengerNotificationManager.clearChatNotification(appCtx, chatId, maxOf(lastMsgId, sentId))
                        MessengerViewModel.refreshChats(silent = true)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }
}

/**
 * Лёгкий фоновый JobService (каждые ~15 минут, только при наличии сети),
 * который проверяет новые сообщения в мессенджере, когда плеер закрыт и музыка не играет.
 */
class MessengerBackgroundCheckJobService : JobService() {
    private val jobScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters?): Boolean {
        val appCtx = applicationContext
        MessengerNotificationManager.ensureInitialized(appCtx)
        GlobalLeaderboardManager.ensureLoaded(appCtx)
        val auth = GlobalLeaderboardManager.authState

        if (!auth.isLoggedIn || auth.token.isBlank() || MessengerNotificationManager.isAppInForeground) {
            return false
        }

        jobScope.launch {
            try {
                val client = MessengerClient(OnlineServerConfig.DEFAULT_SERVER_ADDRESS)
                val res = client.fetchChats(auth.token)
                if (res.isOk && res.json != null) {
                    val arr = res.json.optJSONArray("chats")
                    val chats = buildList {
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                arr.optJSONObject(i)?.let { add(MessengerCodec.parseChatSummary(it)) }
                            }
                        }
                    }
                    MessengerNotificationManager.onBackgroundChatsPoll(appCtx, chats, auth.userId)
                }
            } catch (_: Exception) {
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = false

    companion object {
        private const val JOB_ID = 42_777

        fun schedule(context: Context) {
            runCatching {
                val appCtx = context.applicationContext
                val scheduler = appCtx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
                val existing = scheduler.getPendingJob(JOB_ID)
                if (existing != null) return
                val info = JobInfo.Builder(
                    JOB_ID,
                    ComponentName(appCtx, MessengerBackgroundCheckJobService::class.java)
                )
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(15L * 60L * 1000L)
                    .setPersisted(true)
                    .build()
                scheduler.schedule(info)
            }
        }

        fun cancel(context: Context) {
            runCatching {
                val scheduler = context.applicationContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
                scheduler?.cancel(JOB_ID)
            }
        }
    }
}

/**
 * Telegram-стиль всплывающий баннер нового сообщения поверх плеера / игр.
 * Тап открывает нужный чат, свайп вверх смахивает, через 4.2 сек исчезает сам.
 */
@Composable
fun MessengerInAppBannerOverlay(
    onOpenChat: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val banner by MessengerNotificationManager.inAppBanner.collectAsState()
    val primary = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface

    LaunchedEffect(banner?.nonce) {
        if (banner != null) {
            delay(4200L)
            MessengerNotificationManager.dismissInAppBanner()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedVisibility(
            visible = banner != null,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut()
        ) {
            banner?.let { b ->
                var dragAccum by remember(b.nonce) { mutableFloatStateOf(0f) }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = surface.copy(alpha = 0.96f),
                    contentColor = onSurface,
                    shadowElevation = 10.dp,
                    border = BorderStroke(
                        width = if (b.isMentionOrReply) 1.5.dp else 1.dp,
                        color = if (b.isMentionOrReply) primary else onSurface.copy(alpha = 0.14f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(b.nonce) {
                            detectVerticalDragGestures(
                                onDragEnd = { dragAccum = 0f },
                                onVerticalDrag = { _, dy ->
                                    dragAccum += dy
                                    if (dragAccum < -28f) {
                                        MessengerNotificationManager.dismissInAppBanner()
                                    }
                                }
                            )
                        }
                        .clickable {
                            MessengerNotificationManager.dismissInAppBanner()
                            onOpenChat(b.chatId)
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MessengerAvatar(
                            title = b.senderName,
                            avatarUrl = b.senderAvatarUrl,
                            avatarColorHex = b.senderAvatarColor,
                            chatType = if (b.chatType == MessengerChatType.GLOBAL && b.senderAvatarUrl.isBlank()) {
                                MessengerChatType.DIRECT
                            } else b.chatType,
                            sizeDp = 42.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (b.chatType == MessengerChatType.DIRECT) {
                                        b.senderName
                                    } else {
                                        "${b.senderName} • ${b.chatTitle}"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (b.isMentionOrReply) {
                                    Text(
                                        text = "@",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Black,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(primary)
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Text(
                                text = b.previewText,
                                fontSize = 12.5.sp,
                                color = onSurface.copy(alpha = 0.78f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { MessengerNotificationManager.dismissInAppBanner() },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Скрыть",
                                tint = onSurface.copy(alpha = 0.55f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Диалог настройки уведомлений мессенджера (вызывается по колокольчику в шапке списка чатов).
 */
@Composable
fun MessengerNotificationSettingsDialog(
    onRequestSystemPermission: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val settings by MessengerNotificationManager.settings.collectAsState()
    val hasPerm = remember(settings) { MessengerNotificationManager.hasNotificationPermission(context) }
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (settings.systemNotificationsEnabled || settings.inAppBannersEnabled) {
                    Icons.Rounded.Notifications
                } else {
                    Icons.Rounded.NotificationsOff
                },
                contentDescription = null,
                tint = primary
            )
        },
        title = { Text("Уведомления чата", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!hasPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Android заблокировал показ уведомлений. Разрешите их, чтобы видеть сообщения в шторке.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            OutlinedButton(
                                onClick = onRequestSystemPermission,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Разрешить уведомления")
                            }
                        }
                    }
                }

                Text(
                    text = "Общий чат",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = primary
                )
                GlobalChatNotifyMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                MessengerNotificationManager.updateSettings(context) { it.copy(globalChatMode = mode) }
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = settings.globalChatMode == mode,
                            onClick = {
                                MessengerNotificationManager.updateSettings(context) { it.copy(globalChatMode = mode) }
                            }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(mode.title, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = onSurface)
                            Text(mode.subtitle, fontSize = 11.5.sp, color = onSurface.copy(alpha = 0.65f))
                        }
                    }
                }

                HorizontalDivider(color = onSurface.copy(alpha = 0.10f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Уведомления в шторке", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        Text("Пуши Android + быстрый ответ", fontSize = 11.5.sp, color = onSurface.copy(alpha = 0.65f))
                    }
                    Switch(
                        checked = settings.systemNotificationsEnabled,
                        onCheckedChange = { enabled ->
                            MessengerNotificationManager.updateSettings(context) { it.copy(systemNotificationsEnabled = enabled) }
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Всплывающий баннер", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        Text("Показывать сверху поверх плеера и игр", fontSize = 11.5.sp, color = onSurface.copy(alpha = 0.65f))
                    }
                    Switch(
                        checked = settings.inAppBannersEnabled,
                        onCheckedChange = { enabled ->
                            MessengerNotificationManager.updateSettings(context) { it.copy(inAppBannersEnabled = enabled) }
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Звук и вибрация", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        Text("Для системных пушей в шторке", fontSize = 11.5.sp, color = onSurface.copy(alpha = 0.65f))
                    }
                    Switch(
                        checked = settings.soundAndVibration,
                        onCheckedChange = { enabled ->
                            MessengerNotificationManager.updateSettings(context) { it.copy(soundAndVibration = enabled) }
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Готово") }
        }
    )
}
