package android.app

import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.os.Bundle
import com.myplayer.app.compat.AndroidCompatEnv

/**
 * Desktop-реализация android.app.Notification / NotificationChannel / NotificationManager.
 *
 * Уведомления показывает десктопное приложение (трей/системные уведомления ОС) через
 * NotificationManager.sink; канал — только логическая группировка. Данные всех стилей
 * (MessagingStyle, BigText, Inbox, RemoteInput) переносятся в [Notification] целиком,
 * чтобы десктопный вид мог показать их так же, как шторка Android.
 */
class Notification internal constructor() {
    var icon: Int = 0
    var contentTitle: CharSequence? = null
    var contentText: CharSequence? = null
    var subText: CharSequence? = null
    var contentInfo: CharSequence? = null
    var ticker: CharSequence? = null
    var contentIntent: PendingIntent? = null
    var deleteIntent: PendingIntent? = null
    var fullScreenIntent: PendingIntent? = null
    var actions: Array<Action> = emptyArray()
    var whenMillis: Long = 0L
    var flags: Int = 0
    var extras: Bundle? = null
    var priority: Int = PRIORITY_DEFAULT
    var category: String? = null
    var largeIcon: Any? = null
    var isOngoing: Boolean = false
    var sound: android.net.Uri? = null
    var isSilent: Boolean = false
    var visibility: Int = VISIBILITY_PUBLIC
    var shortcutId: String? = null
    var color: Int = 0
    var style: Style? = null
    var contentBigText: CharSequence? = null
    var textLines: List<CharSequence?> = emptyList()
    var progress: Int = 0
    var progressMax: Int = 0
    var isProgressIndeterminate: Boolean = false
    var isProgressEnabled: Boolean = false
    var group: String? = null
    var sortKey: String? = null
    var isGroupSummary: Boolean = false
    var number: Int = 0
    var showWhen: Boolean = true
    var usesChronometer: Boolean = false
    var isChronometerCountDown: Boolean = false
    var vibrate: LongArray? = null
    var ledARGB: Int = 0
    var ledOnMS: Int = 0
    var ledOffMS: Int = 0
    var isOnlyAlertOnce: Boolean = false
    var isLocalOnly: Boolean = false
    var isAutoCancel: Boolean = false
    var isNoClear: Boolean = false
    var timeoutAfter: Long = 0L
    var foregroundServiceBehavior: Int = FOREGROUND_SERVICE_IMMEDIATE
    var colorized: Boolean = false

    /** Идентификатор канала, в который отправлено уведомление (заполняется Builder'ом). */
    var channelId: String? = null

    /** Действие по кнопке уведомления; RemoteInput делает его полем ввода («Ответить»). */
    class Action(
        val icon: Int,
        val title: CharSequence?,
        val intent: PendingIntent?,
        val remoteInputs: Array<RemoteInput> = emptyArray(),
        val allowGeneratedReplies: Boolean = false,
        val semanticAction: Int = SEMANTIC_ACTION_NONE,
        val showsUserInterface: Boolean = true,
        val isContextual: Boolean = false
    ) {
        companion object {
            const val SEMANTIC_ACTION_NONE = 0
            const val SEMANTIC_ACTION_REPLY = 1
            const val SEMANTIC_ACTION_MARK_AS_READ = 2
            const val SEMANTIC_ACTION_MARK_AS_UNREAD = 3
            const val SEMANTIC_ACTION_DELETE = 4
            const val SEMANTIC_ACTION_ARCHIVE = 5
            const val SEMANTIC_ACTION_MUTE = 6
            const val SEMANTIC_ACTION_UNMUTE = 7
            const val SEMANTIC_ACTION_THUMBS_UP = 8
            const val SEMANTIC_ACTION_THUMBS_DOWN = 9
            const val SEMANTIC_ACTION_CALL = 10
        }
    }

    /** Стиль развёрнутого уведомления; поля читает десктопный вид уведомления. */
    open class Style {
        internal var bigText: CharSequence? = null
        internal var lines: MutableList<CharSequence> = ArrayList()
        internal var summary: CharSequence? = null
        internal var bigContentTitle: CharSequence? = null

        /** Заголовок развёрнутого вида (если стиль его задаёт), иначе null. */
        val titleOverride: CharSequence?
            get() = bigContentTitle
        val summaryText: CharSequence?
            get() = summary
    }

    class BigTextStyle : Style() {
        fun bigText(text: CharSequence?): BigTextStyle = apply { bigText = text }
        fun setBigContentTitle(title: CharSequence?): BigTextStyle = apply { bigContentTitle = title }
        fun setSummaryText(summary: CharSequence?): BigTextStyle = apply { this.summary = summary }
    }

    class InboxStyle : Style() {
        fun addLine(line: CharSequence?): InboxStyle = apply { line?.let { lines.add(it) } }
        fun setSummaryText(summary: CharSequence?): InboxStyle = apply { this.summary = summary }
        fun setBigContentTitle(title: CharSequence?): InboxStyle = apply { bigContentTitle = title }
    }

    class BigPictureStyle : Style() {
        var bigPicture: Bitmap? = null
            private set
        var bigLargeIcon: Bitmap? = null
            private set

        fun bigPicture(bitmap: Bitmap?): BigPictureStyle = apply { bigPicture = bitmap }
        fun bigLargeIcon(bitmap: Bitmap?): BigPictureStyle = apply { bigLargeIcon = bitmap }
        fun setBigContentTitle(title: CharSequence?): BigPictureStyle = apply { bigContentTitle = title }
        fun setSummaryText(summary: CharSequence?): BigPictureStyle = apply { this.summary = summary }
    }

    class DecoratedCustomViewStyle : Style()

    /** Беседа в уведомлении: сообщения с авторами, заголовок чата, признак группы. */
    class MessagingStyle(private var user: Person?) : Style() {
        var conversationTitle: CharSequence? = null
            private set
        var isGroupConversation: Boolean = false
            private set
        internal val messages = ArrayList<Message>()

        fun addMessage(text: CharSequence?, timestamp: Long, person: Person?): MessagingStyle = apply {
            messages.add(Message(text, timestamp, person))
        }

        fun addMessage(message: Message?): MessagingStyle = apply { message?.let { messages.add(it) } }

        fun setUser(user: Person?): MessagingStyle = apply { this.user = user }

        fun setConversationTitle(conversationTitle: CharSequence?): MessagingStyle = apply {
            this.conversationTitle = conversationTitle
            if (conversationTitle != null) isGroupConversation = true
        }

        fun setGroupConversation(isGroupConversation: Boolean): MessagingStyle = apply {
            this.isGroupConversation = isGroupConversation
        }

        val userPerson: Person?
            get() = user

        val messagesList: List<Message>
            get() = messages.toList()

        class Message(var text: CharSequence?, var timestamp: Long, var person: Person?) {
            var mimeType: String? = null
                private set
            var data: android.net.Uri? = null
                private set
            var isGroupMessage = false

            fun setData(mimeType: String?, data: android.net.Uri?): Message = apply {
                this.mimeType = mimeType
                this.data = data
            }

            fun setGroupMessage(isGroupMessage: Boolean): Message = apply { this.isGroupMessage = isGroupMessage }
        }
    }

    /** Поле ввода внутри уведомления («Ответить»); результат возвращается через Intent кнопки. */
    class RemoteInput private constructor(
        val resultKey: String,
        val label: CharSequence?,
        val choices: Array<CharSequence>,
        val allowFreeFormInput: Boolean,
        val extras: Bundle
    ) {
        class Builder(private val resultKey: String) {
            private var label: CharSequence? = null
            private var choices: Array<CharSequence> = emptyArray()
            private var allowFreeFormInput = true
            private var extras: Bundle = Bundle()

            fun setLabel(label: CharSequence?): Builder = apply { this.label = label }
            fun setChoices(choices: Array<CharSequence>?): Builder = apply { choices?.let { this.choices = it } }
            fun setAllowFreeFormInput(allowFreeFormInput: Boolean): Builder = apply { this.allowFreeFormInput = allowFreeFormInput }
            fun addExtras(extras: Bundle?): Builder = apply { extras?.let { this.extras.putAll(it) } }

            fun build(): RemoteInput = RemoteInput(resultKey, label, choices, allowFreeFormInput, extras)
        }

        companion object {
            const val RESULTS_CLIP_LABEL = "android.remoteinput.results"
            const val RESULT_KEY = "result"
            const val EXTRA_RESULTS_DATA = "android.remoteinput.resultsData"
            const val KEY_TEXT_REPLY = "key_text_reply"

            /** Значения, введённые пользователем в поля уведомления: Bundle «ключ поля → текст». */
            fun getResultsFromIntent(intent: Intent?): Bundle? {
                val resultsData = intent?.getBundleExtra(EXTRA_RESULTS_DATA) ?: return null
                val results = Bundle()
                for (key in resultsData.keySet()) {
                    resultsData.getBundle(key)?.let { results.putAll(it) }
                }
                return results
            }

            /** Подкладывает ответы в Intent кнопки — его затем отправляют через PendingIntent.send. */
            fun addResultsToIntent(remoteInputs: Array<RemoteInput>, intent: Intent, results: Bundle) {
                val resultsData = intent.getBundleExtra(EXTRA_RESULTS_DATA) ?: Bundle()
                for (remoteInput in remoteInputs) {
                    val inner = Bundle()
                    val list = results.getStringArrayList(remoteInput.resultKey)
                    if (list != null) {
                        inner.putStringArrayList(remoteInput.resultKey, list)
                    } else {
                        val text = results.getCharSequence(remoteInput.resultKey)
                        if (text != null) inner.putCharSequence(remoteInput.resultKey, text)
                    }
                    resultsData.putBundle(remoteInput.resultKey, inner)
                }
                intent.putExtra(EXTRA_RESULTS_DATA, resultsData)
            }
        }
    }

    companion object {
        const val PRIORITY_MIN = -2
        const val PRIORITY_LOW = -1
        const val PRIORITY_DEFAULT = 0
        const val PRIORITY_HIGH = 1
        const val PRIORITY_MAX = 2

        const val VISIBILITY_PUBLIC = 1
        const val VISIBILITY_PRIVATE = 0
        const val VISIBILITY_SECRET = -1

        const val FLAG_SHOW_LIGHTS = 1
        const val FLAG_ONGOING_EVENT = 2
        const val FLAG_INSISTENT = 4
        const val FLAG_ONLY_ALERT_ONCE = 8
        const val FLAG_AUTO_CANCEL = 16
        const val FLAG_NO_CLEAR = 32
        const val FLAG_FOREGROUND_SERVICE = 64
        const val FLAG_HIGH_PRIORITY = 128
        const val FLAG_LOCAL_ONLY = 256
        const val FLAG_GROUP_SUMMARY = 512

        const val DEFAULT_ALL = -1
        const val DEFAULT_SOUND = 1
        const val DEFAULT_VIBRATE = 2
        const val DEFAULT_LIGHTS = 4

        const val FOREGROUND_SERVICE_IMMEDIATE = 1
        const val FOREGROUND_SERVICE_DEFERRED = 2

        const val CATEGORY_ALARM = "alarm"
        const val CATEGORY_CALL = "call"
        const val CATEGORY_EMAIL = "email"
        const val CATEGORY_ERROR = "err"
        const val CATEGORY_EVENT = "event"
        const val CATEGORY_MESSAGE = "msg"
        const val CATEGORY_NAVIGATION = "navigation"
        const val CATEGORY_PROGRESS = "progress"
        const val CATEGORY_PROMO = "promo"
        const val CATEGORY_RECOMMENDATION = "recommendation"
        const val CATEGORY_REMINDER = "reminder"
        const val CATEGORY_SERVICE = "service"
        const val CATEGORY_SOCIAL = "social"
        const val CATEGORY_STATUS = "status"
        const val CATEGORY_SYSTEM = "sys"
        const val CATEGORY_TRANSPORT = "transport"
        const val CATEGORY_WORKOUT = "workout"
        const val CATEGORY_LOCATION_SHARING = "location_sharing"
    }
}

/** Канал уведомлений: логическая группа с важностью; звук и вибрация задаются здесь же. */
class NotificationChannel(val id: String, val name: CharSequence?, val importance: Int) {
    var description: String? = null
    var groupId: String? = null
    var conversationId: String? = null
    var parentChannelId: String? = null
    var lockscreenVisibility: Int = Notification.VISIBILITY_PUBLIC
    var sound: android.net.Uri? = null
    var vibrationPattern: LongArray? = null
    var isBypassDnd: Boolean = false
        private set
    var audioAttributes: AudioAttributes? = null
        private set
    var isBlockable: Boolean = false
        private set

    fun setShowBadge(show: Boolean) {}
    fun enableVibration(value: Boolean) {
        if (!value) vibrationPattern = null
    }
    fun setBypassDnd(bypass: Boolean) { isBypassDnd = bypass }
    fun setBlockable(blockable: Boolean) { isBlockable = blockable }

    fun setSound(sound: android.net.Uri?, audioAttributes: AudioAttributes?) {
        this.sound = sound
        this.audioAttributes = audioAttributes
    }

    fun canBubble(): Boolean = false

    fun shouldVibrate(): Boolean = vibrationPattern?.isNotEmpty() == true
}

/** android.app.NotificationChannelGroup. */
class NotificationChannelGroup(val id: String, val name: CharSequence?) {
    var description: String? = null
}

/** android.app.Person: участник беседы в MessagingStyle. */
class Person private constructor() {
    var name: CharSequence? = null
        private set
    var icon: android.graphics.drawable.Icon? = null
        private set
    var uri: String? = null
        private set
    var key: String? = null
        private set
    var isBot: Boolean = false
        private set
    var isImportant: Boolean = false
        private set

    class Builder {
        private var name: CharSequence? = null
        private var icon: android.graphics.drawable.Icon? = null
        private var uri: String? = null
        private var key: String? = null
        private var isBot = false
        private var isImportant = false

        fun setName(name: CharSequence?): Builder = apply { this.name = name }
        fun setIcon(icon: android.graphics.drawable.Icon?): Builder = apply { this.icon = icon }
        fun setUri(uri: String?): Builder = apply { this.uri = uri }
        fun setKey(key: String?): Builder = apply { this.key = key }
        fun setBot(isBot: Boolean): Builder = apply { this.isBot = isBot }
        fun setImportant(isImportant: Boolean): Builder = apply { this.isImportant = isImportant }

        fun build(): Person = Person().also {
            it.name = name
            it.icon = icon
            it.uri = uri
            it.key = key
            it.isBot = isBot
            it.isImportant = isImportant
        }
    }

    override fun toString(): String = "Person{$name/$key}"
}

class NotificationManager private constructor() {
    private val channels = LinkedHashMap<String, NotificationChannel>()
    private val shown = LinkedHashMap<Int, Notification>()

    @Volatile
    var channelSink: ((channel: NotificationChannel) -> Unit)? = null

    @Volatile
    var deletedActionSink: ((notification: Notification) -> Unit)? = null

    /** Показывает или обновляет уведомление; notification = null убирает его. */
    fun notify(id: Int, notification: Notification?) {
        if (notification == null) {
            cancel(id)
            return
        }
        shown[id] = notification
        AndroidCompatEnv.runOnMain {
            sink?.let { runCatching { it(id, notification) } }
        }
    }

    fun notify(tag: String?, id: Int, notification: Notification?) = notify(id, notification)

    fun cancel(id: Int) {
        val removed = shown.remove(id)
        if (removed != null) {
            removed.deleteIntent?.send()
            AndroidCompatEnv.runOnMain { sink?.let { runCatching { it(id, null) } } }
        }
    }

    fun cancel(tag: String?, id: Int) = cancel(id)

    fun cancelAll() {
        val ids = shown.keys.toList()
        ids.forEach { cancel(it) }
    }

    fun createNotificationChannel(channel: NotificationChannel) {
        channels[channel.id] = channel
        channelSink?.invoke(channel)
    }

    fun createNotificationChannelGroup(group: NotificationChannelGroup) {}

    fun createNotificationChannels(channels: List<NotificationChannel?>) {
        channels.filterNotNull().forEach { createNotificationChannel(it) }
    }

    fun createNotificationChannelGroups(groups: List<NotificationChannelGroup?>) {}

    fun deleteNotificationChannel(channelId: String) {
        channels.remove(channelId)
    }

    fun getNotificationChannel(channelId: String): NotificationChannel? = channels[channelId]

    fun getNotificationChannels(): List<NotificationChannel> = channels.values.toList()

    fun getActiveNotifications(): Array<StatusBarNotification> =
        shown.map { (id, n) -> StatusBarNotification(id, n) }.toTypedArray()

    fun areNotificationsEnabled(): Boolean = true

    fun areNotificationsEnabledForPackage(pkg: String?): Boolean = true

    fun getImportance(): Int = IMPORTANCE_HIGH

    /** На ПК полноэкранный показ ничем не ограничен. */
    fun canUseFullScreenIntent(): Boolean = true

    /** Уведомление, которое приложение передало в notify(): его читает десктопный виджет/трей. */
    fun peek(id: Int): Notification? = shown[id]

    companion object {
        const val IMPORTANCE_NONE = 0
        const val IMPORTANCE_MIN = 1
        const val IMPORTANCE_LOW = 2
        const val IMPORTANCE_DEFAULT = 3
        const val IMPORTANCE_HIGH = 4
        const val IMPORTANCE_MAX = 5

        /** Вызывается десктопным приложением, чтобы показать/убрать системное уведомление: (id, notification|null). */
        @Volatile
        var sink: ((id: Int, notification: Notification?) -> Unit)? = null

        val instance: NotificationManager by lazy { NotificationManager() }
    }
}

/** android.service.notification.StatusBarNotification (только то, что читает общий код). */
class StatusBarNotification(val id: Int, val notification: Notification) {
    val key: String get() = id.toString()
    val packageName: String get() = com.myplayer.app.compat.AndroidCompatEnv.packageName
}
