package androidx.core.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.StatusBarNotification
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.util.Log
import androidx.core.graphics.drawable.IconCompat

/**
 * Desktop-реализация androidx.core.app.NotificationCompat (функции, которыми пользуется общий код).
 *
 * Билдер собирает те же данные, что и на Android, в android.app.Notification — их показывает
 * десктопное приложение (см. NotificationManager.sink).
 */
class NotificationCompat private constructor() {

    open class Style

    class BigTextStyle : Style() {
        internal var bigText: CharSequence? = null
        internal var bigContentTitle: CharSequence? = null
        internal var summaryText: CharSequence? = null

        fun bigText(text: CharSequence?): BigTextStyle = apply { bigText = text }
        fun setBigContentTitle(title: CharSequence?): BigTextStyle = apply { bigContentTitle = title }
        fun setSummaryText(summary: CharSequence?): BigTextStyle = apply { summaryText = summary }
    }

    class InboxStyle : Style() {
        internal val lines = ArrayList<CharSequence>()
        internal var bigContentTitle: CharSequence? = null
        internal var summaryText: CharSequence? = null

        fun addLine(line: CharSequence?): InboxStyle = apply { line?.let { lines.add(it) } }
        fun setBigContentTitle(title: CharSequence?): InboxStyle = apply { bigContentTitle = title }
        fun setSummaryText(summary: CharSequence?): InboxStyle = apply { summaryText = summary }
    }

    class BigPictureStyle : Style() {
        internal var bigPicture: Bitmap? = null
        internal var bigLargeIcon: Bitmap? = null
        internal var bigContentTitle: CharSequence? = null
        internal var summaryText: CharSequence? = null

        fun bigPicture(bitmap: Bitmap?): BigPictureStyle = apply { bigPicture = bitmap }
        fun bigLargeIcon(bitmap: Bitmap?): BigPictureStyle = apply { bigLargeIcon = bitmap }
        fun setBigContentTitle(title: CharSequence?): BigPictureStyle = apply { bigContentTitle = title }
        fun setSummaryText(summary: CharSequence?): BigPictureStyle = apply { summaryText = summary }
    }

    class DecoratedCustomViewStyle : Style()

    /** Беседа: сообщения переносятся в framework-стиль android.app.Notification.MessagingStyle. */
    class MessagingStyle(private val user: Person?) : Style() {
        internal val framework = Notification.MessagingStyle(user?.toFrameworkPerson())

        fun addMessage(text: CharSequence?, timestamp: Long, person: Person?): MessagingStyle = apply {
            framework.addMessage(text, timestamp, person?.toFrameworkPerson())
        }

        fun addMessage(message: Message?): MessagingStyle = apply {
            message?.let { framework.addMessage(it.text, it.timestamp, it.person?.toFrameworkPerson()) }
        }

        fun setConversationTitle(conversationTitle: CharSequence?): MessagingStyle =
            apply { framework.setConversationTitle(conversationTitle) }

        fun setGroupConversation(isGroupConversation: Boolean): MessagingStyle =
            apply { framework.setGroupConversation(isGroupConversation) }

        fun setUser(user: Person?): MessagingStyle = apply { framework.setUser(user?.toFrameworkPerson()) }

        val messages: List<Message>
            get() = framework.messagesList.map { Message(it.text, it.timestamp, Person.fromPerson(it.person)) }

        class Message(var text: CharSequence?, var timestamp: Long, var person: Person?) {
            var mimeType: String? = null
                private set
            var data: android.net.Uri? = null
                private set

            fun setData(mimeType: String?, data: android.net.Uri?): Message = apply {
                this.mimeType = mimeType
                this.data = data
            }
        }
    }

    /** Кнопка уведомления с полями ввода (RemoteInput) — переносится в framework-действие. */
    class Action(
        val icon: Int,
        val title: CharSequence?,
        val intent: PendingIntent?,
        val remoteInputs: Array<RemoteInput> = emptyArray(),
        val allowGeneratedReplies: Boolean = false,
        val semanticAction: Int = Notification.Action.SEMANTIC_ACTION_NONE,
        val showsUserInterface: Boolean = true
    ) {
        internal fun toFramework(): Notification.Action = Notification.Action(
            icon, title, intent,
            remoteInputs.map { it.toFramework() }.toTypedArray(),
            allowGeneratedReplies, semanticAction, showsUserInterface
        )

        class Builder(private val icon: Int, private val title: CharSequence?, private val intent: PendingIntent?) {
            private val remoteInputs = ArrayList<RemoteInput>()
            private var allowGeneratedReplies = false
            private var showsUserInterface = true
            private var semanticAction = Notification.Action.SEMANTIC_ACTION_NONE
            private val extras = Bundle()

            fun addRemoteInput(remoteInput: RemoteInput?): Builder = apply { remoteInput?.let { remoteInputs.add(it) } }
            fun setAllowGeneratedReplies(allowGeneratedReplies: Boolean): Builder = apply { this.allowGeneratedReplies = allowGeneratedReplies }
            fun setShowsUserInterface(showsUserInterface: Boolean): Builder = apply { this.showsUserInterface = showsUserInterface }
            fun setSemanticAction(semanticAction: Int): Builder = apply { this.semanticAction = semanticAction }
            fun addExtras(extras: Bundle?): Builder = apply { extras?.let { this.extras.putAll(it) } }

            fun build(): Action = Action(
                icon, title, intent,
                remoteInputs.toTypedArray(), allowGeneratedReplies, semanticAction, showsUserInterface
            )
        }
    }

    class Builder(private val context: Context, private val channelId: String) {
        private var icon = 0
        private var title: CharSequence? = null
        private var text: CharSequence? = null
        private var subText: CharSequence? = null
        private var contentInfo: CharSequence? = null
        private var ticker: CharSequence? = null
        private var contentIntent: PendingIntent? = null
        private var deleteIntent: PendingIntent? = null
        private var fullScreenIntent: PendingIntent? = null
        private val actions = ArrayList<Action>()
        private var whenMillis: Long = 0L
        private var showWhen = true
        private var usesChronometer = false
        private var priority = PRIORITY_DEFAULT
        private var category: String? = null
        private var largeIcon: Any? = null
        private var style: Style? = null
        private var isOngoing = false
        private var isAutoCancel = false
        private var isSilent = false
        private var sound: android.net.Uri? = null
        private var vibrate: LongArray? = null
        private var visibility = Notification.VISIBILITY_PRIVATE
        private var color = 0
        private var colorized = false
        private var group: String? = null
        private var isGroupSummary = false
        private var sortKey: String? = null
        private var number = 0
        private var isOnlyAlertOnce = false
        private var isLocalOnly = false
        private var defaults = 0
        private var progressMax = 0
        private var progress = 0
        private var isProgressIndeterminate = false
        private var isProgressEnabled = false
        private var extras: Bundle? = null
        private var shortcutId: String? = null
        private var timeoutAfter: Long = 0L
        private var foregroundServiceBehavior = Notification.FOREGROUND_SERVICE_IMMEDIATE
        private var isChronometerCountDown = false

        fun setSmallIcon(icon: Int): Builder = apply { this.icon = icon }
        fun setContentTitle(title: CharSequence?): Builder = apply { this.title = title }
        fun setContentText(text: CharSequence?): Builder = apply { this.text = text }
        fun setSubText(subText: CharSequence?): Builder = apply { this.subText = subText }
        fun setContentInfo(info: CharSequence?): Builder = apply { contentInfo = info }
        fun setTicker(ticker: CharSequence?): Builder = apply { this.ticker = ticker }
        fun setContentIntent(intent: PendingIntent?): Builder = apply { contentIntent = intent }
        fun setDeleteIntent(intent: PendingIntent?): Builder = apply { deleteIntent = intent }
        fun setFullScreenIntent(intent: PendingIntent?, highPriority: Boolean): Builder = apply {
            fullScreenIntent = intent
            if (highPriority) priority = PRIORITY_HIGH
        }
        fun setWhen(whenMillis: Long): Builder = apply { this.whenMillis = whenMillis }
        fun setShowWhen(showWhen: Boolean): Builder = apply { this.showWhen = showWhen }
        fun setUsesChronometer(usesChronometer: Boolean): Builder = apply { this.usesChronometer = usesChronometer }
        fun setChronometerCountDown(countDown: Boolean): Builder = apply { isChronometerCountDown = countDown }
        fun setPriority(priority: Int): Builder = apply { this.priority = priority }
        fun setCategory(category: String?): Builder = apply { this.category = category }
        fun setLargeIcon(icon: Bitmap?): Builder = apply { largeIcon = icon }
        fun setLargeIcon(icon: IconCompat?): Builder = apply { largeIcon = icon?.toIcon() }
        fun setStyle(style: Style?): Builder = apply { this.style = style }
        fun setOngoing(ongoing: Boolean): Builder = apply { isOngoing = ongoing }
        fun setAutoCancel(autoCancel: Boolean): Builder = apply { isAutoCancel = autoCancel }
        fun setSilent(silent: Boolean): Builder = apply { this.isSilent = silent }
        fun setSound(sound: android.net.Uri?): Builder = apply { this.sound = sound }
        fun setVibrate(vibrate: LongArray?): Builder = apply { this.vibrate = vibrate }
        fun setVisibility(visibility: Int): Builder = apply { this.visibility = visibility }
        fun setColor(color: Int): Builder = apply { this.color = color }
        fun setColorized(colorized: Boolean): Builder = apply { this.colorized = colorized }
        fun setGroup(group: String?): Builder = apply { this.group = group }
        fun setGroupSummary(isGroupSummary: Boolean): Builder = apply { this.isGroupSummary = isGroupSummary }
        fun setSortKey(sortKey: String?): Builder = apply { this.sortKey = sortKey }
        fun setNumber(number: Int): Builder = apply { this.number = number }
        fun setOnlyAlertOnce(onlyAlertOnce: Boolean): Builder = apply { isOnlyAlertOnce = onlyAlertOnce }
        fun setLocalOnly(localOnly: Boolean): Builder = apply { isLocalOnly = localOnly }
        fun setDefaults(defaults: Int): Builder = apply { this.defaults = defaults }
        fun setProgress(max: Int, progress: Int, indeterminate: Boolean): Builder = apply {
            progressMax = max
            this.progress = progress
            isProgressIndeterminate = indeterminate
            isProgressEnabled = true
        }
        fun setExtras(extras: Bundle?): Builder = apply { this.extras = extras }
        fun setShortcutId(shortcutId: String?): Builder = apply { this.shortcutId = shortcutId }
        fun setTimeoutAfter(timeoutAfter: Long): Builder = apply { this.timeoutAfter = timeoutAfter }
        fun setForegroundServiceBehavior(behavior: Int): Builder = apply { foregroundServiceBehavior = behavior }
        fun addAction(icon: Int, title: CharSequence?, intent: PendingIntent?): Builder = apply {
            actions.add(Action(icon, title, intent))
        }

        fun addAction(action: Action?): Builder = apply { action?.let { actions.add(it) } }

        fun addExtras(extras: Bundle?): Builder = apply { extras?.let { this.extras = this.extras?.also { b -> b.putAll(extras) } ?: Bundle(extras) } }

        /** Собирает android.app.Notification с теми же полями. */
        fun build(): Notification {
            if (icon == 0 && largeIcon == null) {
                Log.w("NotificationCompat", "Уведомление без иконки: канал $channelId")
            }
            val notification = Notification()
            notification.icon = icon
            notification.contentTitle = title
            notification.contentText = text
            notification.subText = subText
            notification.contentInfo = contentInfo
            notification.ticker = ticker
            notification.contentIntent = contentIntent
            notification.deleteIntent = deleteIntent
            notification.fullScreenIntent = fullScreenIntent
            notification.actions = actions.map { it.toFramework() }.toTypedArray()
            notification.whenMillis = whenMillis
            notification.showWhen = showWhen
            notification.usesChronometer = usesChronometer
            notification.isChronometerCountDown = isChronometerCountDown
            notification.priority = priority
            notification.category = category
            notification.largeIcon = largeIcon
            notification.isOngoing = isOngoing
            notification.isAutoCancel = isAutoCancel
            notification.isSilent = isSilent
            notification.sound = sound
            notification.vibrate = vibrate
            notification.visibility = visibility
            notification.color = color
            notification.colorized = colorized
            notification.group = group
            notification.isGroupSummary = isGroupSummary
            notification.sortKey = sortKey
            notification.number = number
            notification.isOnlyAlertOnce = isOnlyAlertOnce
            notification.isLocalOnly = isLocalOnly
            notification.progressMax = progressMax
            notification.progress = progress
            notification.isProgressIndeterminate = isProgressIndeterminate
            notification.isProgressEnabled = isProgressEnabled
            notification.extras = extras
            notification.shortcutId = shortcutId
            notification.timeoutAfter = timeoutAfter
            notification.foregroundServiceBehavior = foregroundServiceBehavior
            notification.channelId = channelId
            notification.flags = notification.flags or (if (isOngoing) Notification.FLAG_ONGOING_EVENT else 0) or
                (if (isAutoCancel) Notification.FLAG_AUTO_CANCEL else 0) or
                (if (isOnlyAlertOnce) Notification.FLAG_ONLY_ALERT_ONCE else 0) or
                (if (isLocalOnly) Notification.FLAG_LOCAL_ONLY else 0) or
                (if (isGroupSummary) Notification.FLAG_GROUP_SUMMARY else 0)
            if (defaults and Notification.DEFAULT_SOUND != 0 && sound == null) notification.sound = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
            if (defaults and Notification.DEFAULT_VIBRATE != 0 && vibrate == null) notification.vibrate = DEFAULT_VIBRATE_PATTERN
            applyStyle(notification, style)
            return notification
        }

        private fun applyStyle(notification: Notification, style: Style?) {
            when (style) {
                is BigTextStyle -> notification.style = Notification.BigTextStyle()
                    .bigText(style.bigText ?: notification.contentText)
                    .setBigContentTitle(style.bigContentTitle)
                    .setSummaryText(style.summaryText)
                    .also { notification.contentBigText = style.bigText }
                is InboxStyle -> notification.style = Notification.InboxStyle()
                    .setBigContentTitle(style.bigContentTitle)
                    .setSummaryText(style.summaryText)
                    .also { framework -> style.lines.forEach { framework.addLine(it) } }
                    .also { notification.textLines = style.lines.toList() }
                is BigPictureStyle -> notification.style = Notification.BigPictureStyle()
                    .bigPicture(style.bigPicture)
                    .bigLargeIcon(style.bigLargeIcon)
                    .setBigContentTitle(style.bigContentTitle)
                    .setSummaryText(style.summaryText)
                is MessagingStyle -> notification.style = style.framework
                is DecoratedCustomViewStyle -> notification.style = Notification.DecoratedCustomViewStyle()
                null -> {}
            }
        }

        private companion object {
            /** Стандартный шаблон вибрации, как у Notification.DEFAULT_VIBRATE. */
            val DEFAULT_VIBRATE_PATTERN = longArrayOf(0, 250, 250, 250)
        }
    }

    companion object {
        const val PRIORITY_MIN = Notification.PRIORITY_MIN
        const val PRIORITY_LOW = Notification.PRIORITY_LOW
        const val PRIORITY_DEFAULT = Notification.PRIORITY_DEFAULT
        const val PRIORITY_HIGH = Notification.PRIORITY_HIGH
        const val PRIORITY_MAX = Notification.PRIORITY_MAX

        const val VISIBILITY_PUBLIC = Notification.VISIBILITY_PUBLIC
        const val VISIBILITY_PRIVATE = Notification.VISIBILITY_PRIVATE
        const val VISIBILITY_SECRET = Notification.VISIBILITY_SECRET

        const val DEFAULT_ALL = Notification.DEFAULT_ALL
        const val DEFAULT_SOUND = Notification.DEFAULT_SOUND
        const val DEFAULT_VIBRATE = Notification.DEFAULT_VIBRATE
        const val DEFAULT_LIGHTS = Notification.DEFAULT_LIGHTS

        const val CATEGORY_ALARM = Notification.CATEGORY_ALARM
        const val CATEGORY_CALL = Notification.CATEGORY_CALL
        const val CATEGORY_EMAIL = Notification.CATEGORY_EMAIL
        const val CATEGORY_ERROR = Notification.CATEGORY_ERROR
        const val CATEGORY_EVENT = Notification.CATEGORY_EVENT
        const val CATEGORY_MESSAGE = Notification.CATEGORY_MESSAGE
        const val CATEGORY_NAVIGATION = Notification.CATEGORY_NAVIGATION
        const val CATEGORY_PROGRESS = Notification.CATEGORY_PROGRESS
        const val CATEGORY_PROMO = Notification.CATEGORY_PROMO
        const val CATEGORY_RECOMMENDATION = Notification.CATEGORY_RECOMMENDATION
        const val CATEGORY_REMINDER = Notification.CATEGORY_REMINDER
        const val CATEGORY_SERVICE = Notification.CATEGORY_SERVICE
        const val CATEGORY_SOCIAL = Notification.CATEGORY_SOCIAL
        const val CATEGORY_STATUS = Notification.CATEGORY_STATUS
        const val CATEGORY_SYSTEM = Notification.CATEGORY_SYSTEM
        const val CATEGORY_TRANSPORT = Notification.CATEGORY_TRANSPORT
        const val CATEGORY_WORKOUT = Notification.CATEGORY_WORKOUT
        const val CATEGORY_LOCATION_SHARING = Notification.CATEGORY_LOCATION_SHARING

        const val FOREGROUND_SERVICE_IMMEDIATE = Notification.FOREGROUND_SERVICE_IMMEDIATE
        const val FOREGROUND_SERVICE_DEFERRED = Notification.FOREGROUND_SERVICE_DEFERRED

        const val GROUP_ALERT_ALL = 0
        const val GROUP_ALERT_SUMMARY = 1
        const val GROUP_ALERT_CHILDREN = 2

        const val FLAG_ONGOING_EVENT = Notification.FLAG_ONGOING_EVENT
        const val FLAG_ONLY_ALERT_ONCE = Notification.FLAG_ONLY_ALERT_ONCE
        const val FLAG_AUTO_CANCEL = Notification.FLAG_AUTO_CANCEL
        const val FLAG_LOCAL_ONLY = Notification.FLAG_LOCAL_ONLY
        const val FLAG_GROUP_SUMMARY = Notification.FLAG_GROUP_SUMMARY

        /** Восстанавливает билдер из готового уведомления (чтобы обновить его). */
        fun recoverBuilder(context: Context, notification: Notification): Builder {
            val builder = Builder(context, notification.channelId ?: "")
                .setSmallIcon(notification.icon)
                .setContentTitle(notification.contentTitle)
                .setContentText(notification.contentText)
                .setSubText(notification.subText)
                .setContentInfo(notification.contentInfo)
                .setWhen(notification.whenMillis)
                .setShowWhen(notification.showWhen)
                .setPriority(notification.priority)
                .setCategory(notification.category)
                .setOngoing(notification.isOngoing)
                .setAutoCancel(notification.isAutoCancel)
                .setSilent(notification.isSilent)
                .setVisibility(notification.visibility)
                .setColor(notification.color)
                .setGroup(notification.group)
                .setGroupSummary(notification.isGroupSummary)
                .setSortKey(notification.sortKey)
                .setNumber(notification.number)
                .setOnlyAlertOnce(notification.isOnlyAlertOnce)
                .setLocalOnly(notification.isLocalOnly)
                .setShortcutId(notification.shortcutId)
                .setTimeoutAfter(notification.timeoutAfter)
                .setForegroundServiceBehavior(notification.foregroundServiceBehavior)
            notification.contentIntent?.let { builder.setContentIntent(it) }
            notification.deleteIntent?.let { builder.setDeleteIntent(it) }
            notification.fullScreenIntent?.let { builder.setFullScreenIntent(it, false) }
            notification.extras?.let { builder.setExtras(it) }
            (notification.largeIcon as? Bitmap)?.let { builder.setLargeIcon(it) }
            for (action in notification.actions) {
                builder.addAction(Action(action.icon, action.title, action.intent))
            }
            return builder
        }
    }
}

/** androidx.core.app.Person: обёртка над android.app.Person. */
class Person private constructor(private val frameworkPerson: android.app.Person) {

    internal fun toFrameworkPerson(): android.app.Person = frameworkPerson

    override fun equals(other: Any?): Boolean = other is Person && other.frameworkPerson == frameworkPerson
    override fun hashCode(): Int = frameworkPerson.hashCode()
    override fun toString(): String = frameworkPerson.toString()

    class Builder {
        private val frameworkBuilder = android.app.Person.Builder()

        fun setName(name: CharSequence?): Builder = apply { frameworkBuilder.setName(name) }
        fun setIcon(icon: IconCompat?): Builder = apply { frameworkBuilder.setIcon(icon?.toIcon()) }
        fun setUri(uri: String?): Builder = apply { frameworkBuilder.setUri(uri) }
        fun setKey(key: String?): Builder = apply { frameworkBuilder.setKey(key) }
        fun setBot(isBot: Boolean): Builder = apply { frameworkBuilder.setBot(isBot) }
        fun setImportant(isImportant: Boolean): Builder = apply { frameworkBuilder.setImportant(isImportant) }

        fun build(): Person = Person(frameworkBuilder.build())
    }

    companion object {
        fun fromPerson(person: android.app.Person?): Person? = person?.let { Person(it) }
    }
}

/** androidx.core.app.RemoteInput: обёртка над android.app.Notification.RemoteInput. */
class RemoteInput private constructor(private val framework: Notification.RemoteInput) {

    val resultKey: String get() = framework.resultKey

    internal fun toFramework(): Notification.RemoteInput = framework

    class Builder(private val resultKey: String) {
        private var label: CharSequence? = null
        private var choices: Array<CharSequence> = emptyArray()
        private var allowFreeFormInput = true
        private val extras = Bundle()

        fun setLabel(label: CharSequence?): Builder = apply { this.label = label }
        fun setChoices(choices: Array<CharSequence>?): Builder = apply { choices?.let { this.choices = it } }
        fun setAllowFreeFormInput(allowFreeFormInput: Boolean): Builder = apply { this.allowFreeFormInput = allowFreeFormInput }
        fun addExtras(extras: Bundle?): Builder = apply { extras?.let { this.extras.putAll(it) } }

        fun build(): RemoteInput = RemoteInput(
            Notification.RemoteInput.Builder(resultKey)
                .setLabel(label)
                .setChoices(choices)
                .setAllowFreeFormInput(allowFreeFormInput)
                .addExtras(extras)
                .build()
        )
    }

    companion object {
        const val RESULTS_CLIP_LABEL = Notification.RemoteInput.RESULTS_CLIP_LABEL
        const val RESULT_KEY = Notification.RemoteInput.RESULT_KEY
        const val EXTRA_RESULTS_DATA = Notification.RemoteInput.EXTRA_RESULTS_DATA
        const val KEY_TEXT_REPLY = Notification.RemoteInput.KEY_TEXT_REPLY
        const val EDIT_CHOICES_BEFORE_SEND = "android.remoteinput.editChoicesBeforeSending"
        const val TAG_FREE_FORM_INPUT = "free_form_html"

        fun getResultsFromIntent(intent: android.content.Intent?): Bundle? =
            Notification.RemoteInput.getResultsFromIntent(intent)

        fun addResultsToIntent(remoteInputs: Array<RemoteInput>, intent: android.content.Intent, results: Bundle) {
            Notification.RemoteInput.addResultsToIntent(remoteInputs.map { it.toFramework() }.toTypedArray(), intent, results)
        }
    }
}

/** androidx.core.app.NotificationManagerCompat: те же notify/cancel/каналы через android.app.NotificationManager. */
class NotificationManagerCompat private constructor(private val manager: NotificationManager) {

    fun notify(id: Int, notification: Notification) = manager.notify(id, notification)

    fun notify(tag: String?, id: Int, notification: Notification) = manager.notify(tag, id, notification)

    fun cancel(id: Int) = manager.cancel(id)

    fun cancel(tag: String?, id: Int) = manager.cancel(tag, id)

    fun cancelAll() = manager.cancelAll()

    fun areNotificationsEnabled(): Boolean = manager.areNotificationsEnabled()

    fun getImportance(): Int = manager.getImportance()

    fun createNotificationChannel(channel: NotificationChannel) = manager.createNotificationChannel(channel)

    fun createNotificationChannels(channels: List<NotificationChannel?>) = manager.createNotificationChannels(channels)

    fun createNotificationChannelGroup(group: NotificationChannelGroup) = manager.createNotificationChannelGroup(group)

    fun createNotificationChannelGroups(groups: List<NotificationChannelGroup?>) = manager.createNotificationChannelGroups(groups)

    fun deleteNotificationChannel(channelId: String) = manager.deleteNotificationChannel(channelId)

    fun deleteNotificationChannelGroup(groupId: String) {}

    fun getNotificationChannel(channelId: String): NotificationChannel? = manager.getNotificationChannel(channelId)

    fun getNotificationChannels(): List<NotificationChannel> = manager.getNotificationChannels()

    fun getActiveNotifications(): Array<StatusBarNotification> = manager.getActiveNotifications()

    fun getNotificationChannelGroups(): List<NotificationChannelGroup> = emptyList()

    companion object {
        const val IMPORTANCE_NONE = NotificationManager.IMPORTANCE_NONE
        const val IMPORTANCE_MIN = NotificationManager.IMPORTANCE_MIN
        const val IMPORTANCE_LOW = NotificationManager.IMPORTANCE_LOW
        const val IMPORTANCE_DEFAULT = NotificationManager.IMPORTANCE_DEFAULT
        const val IMPORTANCE_HIGH = NotificationManager.IMPORTANCE_HIGH
        const val IMPORTANCE_MAX = NotificationManager.IMPORTANCE_MAX

        /** Биты видимости на экране блокировки — те же, что у Notification.VISIBILITY_*. */
        const val VISIBILITY_PUBLIC = Notification.VISIBILITY_PUBLIC
        const val VISIBILITY_PRIVATE = Notification.VISIBILITY_PRIVATE
        const val VISIBILITY_SECRET = Notification.VISIBILITY_SECRET

        fun from(context: Context): NotificationManagerCompat = NotificationManagerCompat(NotificationManager.instance)
    }
}
