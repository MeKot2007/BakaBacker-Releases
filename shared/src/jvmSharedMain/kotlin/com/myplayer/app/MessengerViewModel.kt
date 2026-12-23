package com.myplayer.app

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.MimeTypeMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Единый центр состояния мессенджера (`StateFlow<MessengerUiState>`):
 * - Мгновенный старт из локального JSON-кэша `MessengerCache`
 * - Оптимистичная отправка сообщений с дедупликацией по `clientMsgId`
 * - Живой WebSocket push (новые сообщения, правки, удаления, реакции, `✓✓`, `typing`, `online`)
 * - Поддержка потоковой загрузки до 5 FLAC/аудиофайлов (до 100+ МБ каждый), сжатых фото и аватарок
 * - Живой счётчик непрочитанных для красного бейджа на кнопке Тето
 */
object MessengerViewModel {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val client = MessengerClient(OnlineServerConfig.DEFAULT_SERVER_ADDRESS)
    private val tempIdCounter = AtomicInteger(-1)

    private var appContext: Context? = null
    private var cache: MessengerCache? = null
    private var initialized = false
    private var lastSyncedToken: String = "__init__"

    private var lastTypingSentMs = 0L
    private var userSearchJob: Job? = null
    private val typingClearJobs = HashMap<Pair<Int, Int>, Job>()

    private val _state = MutableStateFlow(MessengerUiState())
    val state: StateFlow<MessengerUiState> = _state.asStateFlow()

    fun ensureStarted(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (cache == null) cache = MessengerCache(ctx)
        GlobalLeaderboardManager.ensureLoaded(ctx)
        val auth = GlobalLeaderboardManager.authState

        if (!initialized) {
            initialized = true
            client.onConnectionState = { conn ->
                scope.launch {
                    val prev = _state.value.connectionState
                    _state.update { it.copy(connectionState = conn) }
                    if (conn == MessengerConnectionState.CONNECTED && prev != MessengerConnectionState.CONNECTED) {
                        refreshChats(silent = true)
                        _state.value.activeChatId?.let { cid -> loadMessages(cid, silent = true) }
                    }
                }
            }
            client.onWsEvent = { ev ->
                scope.launch { handleWsEvent(ev) }
            }
        }

        val token = if (auth.isLoggedIn) auth.token else ""
        if (token != lastSyncedToken) {
            lastSyncedToken = token
            if (auth.isLoggedIn) {
                MessengerBackgroundCheckJobService.schedule(ctx)
            } else {
                MessengerBackgroundCheckJobService.cancel(ctx)
                MessengerNotificationManager.clearAllNotifications(ctx)
            }
            _state.update {
                it.copy(
                    isGuest = !auth.isLoggedIn,
                    myUserId = if (auth.isLoggedIn) auth.userId else 0,
                    myUsername = if (auth.isLoggedIn) auth.username else ""
                )
            }
            // Мгновенная гидратация из локального кэша на Dispatchers.IO
            scope.launch {
                val cachedChats = withContext(Dispatchers.IO) {
                    cache?.loadChats(if (auth.isLoggedIn) auth.userId else -1).orEmpty()
                }
                if (cachedChats.isNotEmpty() && _state.value.chats.isEmpty()) {
                    _state.update { it.copy(chats = MessengerLogic.sortChats(cachedChats)) }
                }
                refreshChats(silent = false)
            }
            client.startRealtime(token)
        }
    }

    fun onAuthChanged(context: Context) {
        lastSyncedToken = "__changed_${System.nanoTime()}"
        _state.update {
            it.copy(
                activeChatId = null,
                messagesByChat = emptyMap(),
                chats = emptyList(),
                typingByChat = emptyMap(),
                activeChatMembers = emptyList()
            )
        }
        ensureStarted(context)
    }

    private fun currentToken(): String {
        val auth = GlobalLeaderboardManager.authState
        return if (auth.isLoggedIn) auth.token else ""
    }

    fun refreshChats(silent: Boolean = false) {
        scope.launch {
            if (!silent && _state.value.connectionState == MessengerConnectionState.CONNECTED) {
                _state.update { it.copy(connectionState = MessengerConnectionState.UPDATING) }
            }
            val token = currentToken()
            val res = client.fetchChats(token)
            if (res.isOk && res.json != null) {
                val arr = res.json.optJSONArray("chats")
                val parsed = buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { add(MessengerCodec.parseChatSummary(it)) }
                        }
                    }
                }
                val sorted = MessengerLogic.sortChats(parsed)
                val meObj = res.json.optJSONObject("me")
                val meUser = meObj?.let { MessengerCodec.parseUser(it) }
                val role = res.json.optString("myRole", "")
                val isGuest = res.json.optBoolean("guest", token.isBlank())
                _state.update {
                    it.copy(
                        isGuest = isGuest,
                        myRole = role,
                        myProfile = meUser ?: it.myProfile,
                        chats = sorted,
                        connectionState = if (it.connectionState == MessengerConnectionState.UPDATING) {
                            MessengerConnectionState.CONNECTED
                        } else {
                            it.connectionState
                        },
                        errorBanner = null
                    )
                }
                val uid = _state.value.myUserId
                scope.launch(Dispatchers.IO) { cache?.saveChats(uid, sorted) }
            } else {
                val errText = when (res.statusCode) {
                    0 -> "Нет связи с сервером — проверьте интернет"
                    404 -> "На сервере ещё старая версия — обновите server.py на ноутбуке"
                    else -> "Ошибка сервера (${res.statusCode}): ${res.errorCode}"
                }
                _state.update {
                    it.copy(
                        connectionState = when {
                            res.statusCode == 0 -> MessengerConnectionState.OFFLINE
                            it.connectionState == MessengerConnectionState.UPDATING -> MessengerConnectionState.CONNECTED
                            else -> it.connectionState
                        },
                        errorBanner = if (!silent || res.statusCode == 404) errText else it.errorBanner
                    )
                }
            }
        }
    }

    fun openChat(chatId: Int) {
        _state.update { it.copy(activeChatId = chatId, activeChatMembers = emptyList(), errorBanner = null).trimInactiveChats(chatId) }
        appContext?.let { ctx ->
            val lastKnown = _state.value.chats.firstOrNull { it.id == chatId }?.lastMessageId ?: 0
            MessengerNotificationManager.clearChatNotification(ctx, chatId, lastKnown)
        }
        scope.launch {
            // Сначала мгновенно показываем кэшированные сообщения
            if (_state.value.messagesByChat[chatId].orEmpty().none { it.id > 0 }) {
                val cached = withContext(Dispatchers.IO) { cache?.loadMessages(chatId).orEmpty() }
                if (cached.isNotEmpty()) {
                    _state.update { st ->
                        val pending = st.messagesByChat[chatId].orEmpty()
                        val merged = pending.fold(cached, MessengerLogic::upsertMessage)
                        st.copy(messagesByChat = st.messagesByChat + (chatId to merged)).trimInactiveChats(chatId)
                    }
                }
            }
            loadMessages(chatId, silent = false)
            loadChatMembers(chatId)
        }
    }

    fun closeActiveChat() {
        _state.update { it.copy(activeChatId = null, activeChatMembers = emptyList()).trimInactiveChats(it.activeChatId) }
    }

    fun loadMessages(chatId: Int, silent: Boolean = false) {
        scope.launch {
            val res = client.fetchMessages(currentToken(), chatId, beforeId = 0, limit = 50)
            if (res.isOk && res.json != null) {
                val arr = res.json.optJSONArray("messages")
                val serverMsgs = buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { add(MessengerCodec.parseMessage(it)) }
                        }
                    }
                }
                val hasMore = res.json.optBoolean("hasMore", false)
                _state.update { st ->
                    // Сохраняем ещё не отправленные локальные оптимистичные сообщения
                    val pendingLocal = st.messagesByChat[chatId].orEmpty()
                        .filter { it.id <= 0 && (it.sendStatus == MessageSendStatus.SENDING || it.sendStatus == MessageSendStatus.FAILED) }
                    var merged = serverMsgs
                    for (p in pendingLocal) {
                        merged = MessengerLogic.upsertMessage(merged, p)
                    }
                    st.copy(
                        messagesByChat = st.messagesByChat + (chatId to merged),
                        hasMoreByChat = st.hasMoreByChat + (chatId to hasMore)
                    ).trimInactiveChats(chatId)
                }
                scope.launch(Dispatchers.IO) { cache?.saveMessages(chatId, serverMsgs) }
                val newestId = serverMsgs.firstOrNull { it.id > 0 }?.id ?: 0
                if (newestId > 0 && _state.value.activeChatId == chatId && !_state.value.isGuest) {
                    markChatRead(chatId, newestId)
                }
            } else if (!silent && res.statusCode == 0) {
                _state.update { it.copy(errorBanner = "Нет связи с сервером — показан локальный кэш") }
            }
        }
    }

    fun loadOlderMessages(chatId: Int) {
        val st = _state.value
        if (st.loadingMoreChatId == chatId) return
        if (st.hasMoreByChat[chatId] != true) return
        val oldestId = st.messagesByChat[chatId].orEmpty().lastOrNull { it.id > 0 }?.id ?: return
        _state.update { it.copy(loadingMoreChatId = chatId) }
        scope.launch {
            val res = client.fetchMessages(currentToken(), chatId, beforeId = oldestId, limit = 50)
            if (res.isOk && res.json != null) {
                val arr = res.json.optJSONArray("messages")
                val older = buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { add(MessengerCodec.parseMessage(it)) }
                        }
                    }
                }
                val hasMore = res.json.optBoolean("hasMore", false)
                _state.update { cur ->
                    val existing = cur.messagesByChat[chatId].orEmpty()
                    val existingIds = existing.mapTo(HashSet()) { it.id }
                    val combined = existing + older.filter { it.id !in existingIds }
                    cur.copy(
                        messagesByChat = cur.messagesByChat + (chatId to combined),
                        hasMoreByChat = cur.hasMoreByChat + (chatId to hasMore),
                        loadingMoreChatId = null
                    ).trimInactiveChats(chatId)
                }
            } else {
                _state.update { it.copy(loadingMoreChatId = null).trimInactiveChats(chatId) }
            }
        }
    }

    fun markChatRead(chatId: Int, upToMessageId: Int) {
        val token = currentToken()
        if (token.isBlank() || upToMessageId <= 0) return
        appContext?.let { ctx ->
            MessengerNotificationManager.clearChatNotification(ctx, chatId, upToMessageId)
        }
        _state.update { st ->
            st.copy(
                chats = st.chats.map { c ->
                    if (c.id == chatId && (c.unreadCount > 0 || c.unreadMentionCount > 0)) {
                        c.copy(unreadCount = 0, unreadMentionCount = 0)
                    } else {
                        c
                    }
                }
            )
        }
        scope.launch {
            client.markRead(token, chatId, upToMessageId)
        }
    }

    fun notifyTyping(chatId: Int) {
        if (_state.value.isGuest) return
        val now = System.currentTimeMillis()
        if (now - lastTypingSentMs < 2400L) return
        lastTypingSentMs = now
        client.sendTyping(chatId, true)
    }

    fun searchUsers(query: String) {
        userSearchJob?.cancel()
        userSearchJob = scope.launch {
            delay(220L)
            _state.update { it.copy(isSearchingUsers = true) }
            val res = client.searchUsers(currentToken(), query)
            if (res.isOk && res.json != null) {
                val arr = res.json.optJSONArray("users")
                val list = buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { add(MessengerCodec.parseUser(it)) }
                        }
                    }
                }
                _state.update { it.copy(searchResults = list, isSearchingUsers = false) }
            } else {
                _state.update { it.copy(isSearchingUsers = false) }
            }
        }
    }

    fun openDirectChatByUsername(username: String, onResult: (Boolean) -> Unit = {}) {
        val clean = username.trim().removePrefix("@")
        if (clean.isEmpty()) {
            onResult(false)
            return
        }
        val st = _state.value
        if (st.isGuest) {
            onResult(false)
            return
        }
        val cachedMember = st.activeChatMembers.firstOrNull { it.username.equals(clean, ignoreCase = true) }
        if (cachedMember != null) {
            startDirectChat(cachedMember.id) { onResult(true) }
            return
        }
        scope.launch {
            val res = client.searchUsers(currentToken(), clean)
            val arr = res.json?.optJSONArray("users")
            var matchId = 0
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    if (o.optString("username", "").equals(clean, ignoreCase = true)) {
                        matchId = o.optInt("id", 0)
                        break
                    }
                }
            }
            if (matchId > 0) {
                startDirectChat(matchId) { onResult(true) }
            } else {
                onResult(false)
            }
        }
    }

    fun startDirectChat(targetUserId: Int, onOpened: (Int) -> Unit = {}) {
        val token = currentToken()
        if (token.isBlank()) return
        scope.launch {
            val res = client.openDirectChat(token, targetUserId)
            val chatObj = res.json?.optJSONObject("chat")
            if (res.isOk && chatObj != null) {
                val chat = MessengerCodec.parseChatSummary(chatObj)
                _state.update { st ->
                    val filtered = st.chats.filterNot { it.id == chat.id }
                    st.copy(chats = MessengerLogic.sortChats(filtered + chat))
                }
                openChat(chat.id)
                onOpened(chat.id)
            }
        }
    }

    fun createGroupChat(title: String, memberIds: List<Int>, onCreated: (Int) -> Unit = {}) {
        val token = currentToken()
        if (token.isBlank() || title.isBlank()) return
        scope.launch {
            val res = client.createGroupChat(token, title.trim(), memberIds)
            val chatObj = res.json?.optJSONObject("chat")
            if (res.isOk && chatObj != null) {
                val chat = MessengerCodec.parseChatSummary(chatObj)
                _state.update { st ->
                    val filtered = st.chats.filterNot { it.id == chat.id }
                    st.copy(chats = MessengerLogic.sortChats(filtered + chat))
                }
                openChat(chat.id)
                onCreated(chat.id)
            }
        }
    }

    fun loadChatMembers(chatId: Int) {
        scope.launch {
            val res = client.fetchChatMembers(currentToken(), chatId)
            if (res.isOk && res.json != null) {
                val arr = res.json.optJSONArray("members")
                val list = buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { add(MessengerCodec.parseUser(it)) }
                        }
                    }
                }
                if (_state.value.activeChatId == chatId) {
                    _state.update { it.copy(activeChatMembers = list) }
                }
            }
        }
    }

    fun updateGroup(chatId: Int, action: String, title: String? = null, targetUserId: Int? = null) {
        val token = currentToken()
        if (token.isBlank()) return
        scope.launch {
            val res = client.updateGroupChat(token, chatId, action, title, targetUserId)
            if (res.isOk) {
                if (action == "leave") {
                    _state.update { st ->
                        st.copy(
                            activeChatId = if (st.activeChatId == chatId) null else st.activeChatId,
                            chats = st.chats.filterNot { it.id == chatId }
                        )
                    }
                } else {
                    refreshChats(silent = true)
                    loadChatMembers(chatId)
                    loadMessages(chatId, silent = true)
                }
            }
        }
    }

    fun updateChatPrefs(chatId: Int, pinned: Boolean? = null, muted: Boolean? = null, leaveOrClear: Boolean = false) {
        val token = currentToken()
        if (token.isBlank()) return
        scope.launch {
            val res = client.updateChatPrefs(token, chatId, pinned, muted, leaveOrClear)
            if (res.isOk) {
                if (leaveOrClear && res.json?.optBoolean("removed", false) == true) {
                    _state.update { st ->
                        st.copy(
                            activeChatId = if (st.activeChatId == chatId) null else st.activeChatId,
                            chats = st.chats.filterNot { it.id == chatId }
                        )
                    }
                } else {
                    refreshChats(silent = true)
                    if (leaveOrClear) loadMessages(chatId, silent = true)
                }
            }
        }
    }

    // ==================== Отправка сообщений (текст, треки, до 5 аудио FLAC, фото, инвайт) ====================

    fun sendTextMessage(
        chatId: Int,
        text: String,
        replyTo: MessengerMessage? = null,
        forwardedFrom: String = "",
        titleText: String = "",
        titleColor: String = ""
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        sendOptimistic(
            chatId = chatId,
            kind = MessengerMessageKind.TEXT,
            text = clean,
            replyTo = replyTo,
            forwardedFrom = forwardedFrom,
            titleText = titleText,
            titleColor = titleColor
        )
    }

    fun sendCurrentTrackCard(
        chatId: Int,
        track: AudioTrack,
        caption: String = "",
        replyTo: MessengerMessage? = null,
        titleText: String = "",
        titleColor: String = ""
    ) {
        val ctx = appContext ?: return
        // Если это локальный аудиофайл — загружаем его на сервер, чтобы собеседник мог сразу слушать!
        if (track.source == TrackSource.LOCAL) {
            sendPlayableTracks(chatId, listOf(track), caption, replyTo, titleText, titleColor)
            return
        }
        // Стриминг-трек: отправляем карточку с оригинальной URL-обложкой (без шакаливания) и полными метаданными
        scope.launch {
            val remoteArtUrl = track.albumArtUri.toString().takeIf {
                it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
            }.orEmpty()
            val artB64 = if (remoteArtUrl.isBlank()) {
                withContext(Dispatchers.IO) { encodeSquareArtBase64(ctx, track.albumArtUri, 256) }
            } else ""
            sendOptimistic(
                chatId = chatId,
                kind = MessengerMessageKind.TRACK,
                text = caption.trim(),
                tracks = listOf(
                    MessengerTrackItem(
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        fileName = track.fileName,
                        artB64 = artB64,
                        artMediaUrl = remoteArtUrl,
                        durationMs = track.durationMs
                    )
                ),
                replyTo = replyTo,
                titleText = titleText,
                titleColor = titleColor
            )
        }
    }

    /**
     * Загружает от 1 до 5 аудиофайлов (включая FLAC до 100+ МБ) на сервер потоком чанками по 64 КБ
     * и отправляет единым проигрываемым сообщением в чат.
     */
    fun sendPlayableTracks(
        chatId: Int,
        tracks: List<AudioTrack>,
        caption: String = "",
        replyTo: MessengerMessage? = null,
        titleText: String = "",
        titleColor: String = ""
    ) {
        val ctx = appContext ?: return
        val token = currentToken()
        if (token.isBlank()) return
        val batch = tracks.take(MessengerLogic.MAX_AUDIO_BATCH_SIZE)
        if (batch.isEmpty()) return

        scope.launch {
            val uploaded = mutableListOf<MessengerTrackItem>()
            try {
                batch.forEachIndexed { idx, track ->
                    _state.update {
                        it.copy(
                            uploadProgress = MessengerUploadProgress(
                                label = "Загрузка: ${track.title}",
                                currentFile = idx + 1,
                                totalFiles = batch.size,
                                fraction = 0f
                            )
                        )
                    }
                    // 1. Извлекаем ОРИГИНАЛЬНУЮ обложку без сжатия и искажений (из самого аудиофайла или оригинала URI)
                    val coverPayload = withContext(Dispatchers.IO) { extractOriginalCoverBytes(ctx, track) }
                    var artMediaId = ""
                    var artMediaUrl = ""
                    if (coverPayload != null) {
                        val (covBytes, covExt, covMime) = coverPayload
                        val covUp = client.uploadMediaStream(
                            token = token,
                            kind = "cover",
                            filename = "cover_${idx}.$covExt",
                            mime = covMime,
                            contentLength = covBytes.size.toLong(),
                            streamProvider = { ByteArrayInputStream(covBytes) },
                            chatId = chatId
                        )
                        if (covUp.ok && covUp.mediaId.isNotBlank()) {
                            artMediaId = covUp.mediaId
                            artMediaUrl = covUp.url
                        }
                    }

                    val sizeAndName = withContext(Dispatchers.IO) { queryUriSizeAndName(ctx, track) }
                    val fileSize = sizeAndName.first
                    val fileName = sizeAndName.second
                    val ext = fileName.substringAfterLast('.', "").uppercase().take(8)
                    val mime = when (ext.lowercase()) {
                        "flac" -> "audio/flac"
                        "mp3" -> "audio/mpeg"
                        "m4a", "aac" -> "audio/mp4"
                        "ogg" -> "audio/ogg"
                        "opus" -> "audio/opus"
                        "wav" -> "audio/wav"
                        else -> "audio/flac"
                    }

                    if (track.source == TrackSource.LOCAL && fileSize > 0L) {
                        val up = client.uploadMediaStream(
                            token = token,
                            kind = "audio",
                            filename = fileName,
                            mime = mime,
                            contentLength = fileSize,
                            streamProvider = { openTrackInputStream(ctx, track) },
                            chatId = chatId,
                            onProgress = { frac ->
                                scope.launch {
                                    _state.update { st ->
                                        st.copy(
                                            uploadProgress = st.uploadProgress?.copy(fraction = frac)
                                        )
                                    }
                                }
                            }
                        )
                        if (up.ok && up.mediaId.isNotBlank()) {
                            uploaded.add(
                                MessengerTrackItem(
                                    title = track.title,
                                    artist = track.artist,
                                    album = track.album,
                                    fileName = fileName,
                                    artB64 = "",
                                    artMediaId = artMediaId,
                                    artMediaUrl = artMediaUrl,
                                    mediaId = up.mediaId,
                                    mediaUrl = up.url,
                                    durationMs = track.durationMs,
                                    sizeBytes = up.sizeBytes,
                                    format = ext
                                )
                            )
                        } else {
                            _state.update { it.copy(errorBanner = "Не удалось загрузить «${track.title}»: ${up.error}") }
                        }
                    } else {
                        // Нелокальный трек — отправляем метаданные + оригинальную обложку
                        val fallbackArt = if (artMediaId.isBlank()) {
                            withContext(Dispatchers.IO) { encodeSquareArtBase64(ctx, track.albumArtUri, 128) }
                        } else {
                            ""
                        }
                        uploaded.add(
                            MessengerTrackItem(
                                title = track.title,
                                artist = track.artist,
                                album = track.album,
                                fileName = fileName,
                                artB64 = fallbackArt,
                                artMediaId = artMediaId,
                                artMediaUrl = artMediaUrl,
                                durationMs = track.durationMs,
                                format = ext
                            )
                        )
                    }
                }
            } finally {
                _state.update { it.copy(uploadProgress = null) }
            }

            if (uploaded.isNotEmpty()) {
                val kind = if (uploaded.size == 1) MessengerMessageKind.TRACK else MessengerMessageKind.AUDIO_BATCH
                sendOptimistic(
                    chatId = chatId,
                    kind = kind,
                    text = caption.trim(),
                    tracks = uploaded,
                    replyTo = replyTo,
                    titleText = titleText,
                    titleColor = titleColor
                )
            }
        }
    }

    /**
     * Отправляет оригинальное фото без сжатия и ограничений по разрешению (потоком чанками по 64 КБ).
     */
    fun sendPhotoFromUri(
        chatId: Int,
        uri: Uri,
        caption: String = "",
        replyTo: MessengerMessage? = null,
        titleText: String = "",
        titleColor: String = ""
    ) {
        val ctx = appContext ?: return
        val token = currentToken()
        if (token.isBlank()) return
        scope.launch {
            _state.update {
                it.copy(uploadProgress = MessengerUploadProgress("Отправка фото (оригинал)...", 1, 1, 0f))
            }
            val meta = withContext(Dispatchers.IO) { inspectOriginalImageUri(ctx, uri) }
            if (meta == null) {
                _state.update { it.copy(uploadProgress = null, errorBanner = "Не удалось прочитать фото") }
                return@launch
            }
            val (fileSize, fileName, mime, w, h) = meta
            val up = client.uploadMediaStream(
                token = token,
                kind = "image",
                filename = fileName,
                mime = mime,
                contentLength = fileSize,
                streamProvider = {
                    if (uri.scheme == "file" && uri.path != null) File(uri.path!!).inputStream()
                    else runCatching { ctx.contentResolver.openInputStream(uri) }.getOrNull()
                },
                chatId = chatId,
                onProgress = { frac ->
                    scope.launch {
                        _state.update { st -> st.copy(uploadProgress = st.uploadProgress?.copy(fraction = frac)) }
                    }
                }
            )
            _state.update { it.copy(uploadProgress = null) }
            if (up.ok && up.mediaId.isNotBlank()) {
                sendOptimistic(
                    chatId = chatId,
                    kind = MessengerMessageKind.IMAGE,
                    text = caption.trim(),
                    image = MessengerImageAttachment(up.mediaId, up.url, w, h),
                    replyTo = replyTo,
                    titleText = titleText,
                    titleColor = titleColor
                )
            } else {
                _state.update { it.copy(errorBanner = "Ошибка загрузки фото: ${up.error}") }
            }
        }
    }

    /**
     * Скачивает оригинальные аудиофайлы треков (1-в-1 без искажений) в `Music/BakaBacker/`.
     */
    fun downloadOriginalTracks(context: Context, tracks: List<MessengerTrackItem>, onDone: (Int, Int) -> Unit) {
        val playable = tracks.filter { it.mediaUrl.isNotBlank() || it.mediaId.isNotBlank() }
        if (playable.isEmpty()) {
            onDone(0, 0)
            return
        }
        scope.launch {
            var saved = 0
            val appCtx = context.applicationContext
            for (item in playable) {
                val url = item.mediaUrl.ifBlank { "/api/media/${item.mediaId}" }
                val ext = item.format.lowercase().ifBlank {
                    item.fileName.substringAfterLast('.', "flac").lowercase()
                }.take(8)
                val baseName = item.fileName.ifBlank {
                    val artistPart = if (item.artist.isNotBlank()) "${item.artist} - " else ""
                    "$artistPart${item.title.ifBlank { "track" }}.$ext"
                }.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(140)
                val mime = when (ext) {
                    "flac" -> "audio/flac"
                    "mp3" -> "audio/mpeg"
                    "m4a", "aac" -> "audio/mp4"
                    "ogg" -> "audio/ogg"
                    "opus" -> "audio/opus"
                    "wav" -> "audio/wav"
                    else -> "audio/flac"
                }
                val ok = withContext(Dispatchers.IO) {
                    saveStreamToMediaStoreAudio(appCtx, url, baseName, mime)
                }
                if (ok) saved++
            }
            onDone(saved, playable.size)
        }
    }

    /**
     * Сохраняет оригинальную картинку из чата (без сжатия) в `Pictures/BakaBacker/`.
     */
    fun saveOriginalPhotoToGallery(context: Context, mediaUrl: String, onDone: (Boolean) -> Unit) {
        scope.launch {
            val appCtx = context.applicationContext
            val ok = withContext(Dispatchers.IO) {
                saveStreamToMediaStoreImage(appCtx, mediaUrl)
            }
            onDone(ok)
        }
    }

    fun sendGameInvite(
        chatId: Int,
        gameCode: String,
        gameTitle: String,
        roomCode: String,
        caption: String = "",
        titleText: String = "",
        titleColor: String = ""
    ) {
        sendOptimistic(
            chatId = chatId,
            kind = MessengerMessageKind.GAME_INVITE,
            text = caption.trim(),
            gameInvite = MessengerGameInvite(game = gameCode, gameTitle = gameTitle, roomCode = roomCode.trim()),
            titleText = titleText,
            titleColor = titleColor
        )
    }

    fun forwardMessage(targetChatId: Int, original: MessengerMessage) {
        sendOptimistic(
            chatId = targetChatId,
            kind = original.kind,
            text = original.text,
            tracks = original.tracks,
            image = original.image,
            gameInvite = original.gameInvite,
            forwardedFrom = original.senderUsername
        )
    }

    fun retryFailedMessage(failed: MessengerMessage) {
        val token = currentToken()
        if (token.isBlank()) return
        val retrying = failed.copy(sendStatus = MessageSendStatus.SENDING)
        _state.update { st ->
            val cur = st.messagesByChat[failed.chatId].orEmpty()
            st.copy(messagesByChat = st.messagesByChat + (failed.chatId to MessengerLogic.upsertMessage(cur, retrying)))
        }
        dispatchSend(token, retrying)
    }

    private fun sendOptimistic(
        chatId: Int,
        kind: MessengerMessageKind,
        text: String = "",
        tracks: List<MessengerTrackItem> = emptyList(),
        image: MessengerImageAttachment? = null,
        gameInvite: MessengerGameInvite? = null,
        replyTo: MessengerMessage? = null,
        forwardedFrom: String = "",
        titleText: String = "",
        titleColor: String = ""
    ) {
        val token = currentToken()
        if (token.isBlank()) {
            _state.update { it.copy(errorBanner = "Войдите в аккаунт, чтобы отправлять сообщения") }
            return
        }
        val st = _state.value
        val clientId = UUID.randomUUID().toString().replace("-", "").take(20)
        val optimistic = MessengerMessage(
            id = tempIdCounter.getAndDecrement(),
            chatId = chatId,
            senderId = st.myUserId,
            senderUsername = st.myUsername.ifBlank { "Вы" },
            senderRole = st.myRole,
            senderAvatarUrl = st.myProfile?.avatarUrl.orEmpty(),
            senderAvatarColor = st.myProfile?.avatarColor ?: "#39C5BB",
            titleText = titleText,
            titleColor = titleColor,
            clientMsgId = clientId,
            kind = kind,
            text = text,
            tracks = tracks,
            image = image,
            gameInvite = gameInvite,
            replyToId = replyTo?.id ?: 0,
            replyUsername = replyTo?.senderUsername.orEmpty(),
            replyPreview = replyTo?.previewText.orEmpty(),
            forwardedFromUsername = forwardedFrom,
            createdAt = System.currentTimeMillis(),
            sendStatus = MessageSendStatus.SENDING
        )

        _state.update { cur ->
            val list = cur.messagesByChat[chatId].orEmpty()
            cur.copy(
                messagesByChat = cur.messagesByChat + (chatId to MessengerLogic.upsertMessage(list, optimistic)),
                errorBanner = null
            )
        }
        dispatchSend(token, optimistic)
    }

    private fun dispatchSend(token: String, optimistic: MessengerMessage) {
        scope.launch {
            val res = client.sendMessage(token, optimistic)
            val msgObj = res.json?.optJSONObject("message")
            if (res.isOk && msgObj != null) {
                val confirmed = MessengerCodec.parseMessage(msgObj)
                _state.update { st ->
                    val list = st.messagesByChat[confirmed.chatId].orEmpty()
                    val merged = MessengerLogic.upsertMessage(list, confirmed)
                    st.copy(
                        messagesByChat = st.messagesByChat + (confirmed.chatId to merged),
                        chats = MessengerLogic.applyChatMessageEvent(st.chats, confirmed, st.myUserId, st.activeChatId)
                    )
                }
                val toCache = _state.value.messagesByChat[confirmed.chatId].orEmpty()
                scope.launch(Dispatchers.IO) { cache?.saveMessages(confirmed.chatId, toCache) }
            } else {
                val failed = optimistic.copy(sendStatus = MessageSendStatus.FAILED)
                val errMsg = when (res.errorCode) {
                    "muted" -> "Вы временно в муте в Общем чате"
                    "slowmode" -> "Слишком быстро — подождите секунду"
                    else -> "Не удалось отправить сообщение"
                }
                _state.update { st ->
                    val list = st.messagesByChat[optimistic.chatId].orEmpty()
                    st.copy(
                        messagesByChat = st.messagesByChat + (optimistic.chatId to MessengerLogic.upsertMessage(list, failed)),
                        errorBanner = errMsg
                    )
                }
            }
        }
    }

    fun editMessage(messageId: Int, chatId: Int, newText: String) {
        val clean = newText.trim()
        if (clean.isEmpty()) return
        val token = currentToken()
        if (token.isBlank()) return
        scope.launch {
            val res = client.editMessage(token, messageId, clean)
            if (res.isOk) {
                val editedAt = res.json?.optLong("editedAt", System.currentTimeMillis()) ?: System.currentTimeMillis()
                applyEditedEvent(chatId, messageId, clean, editedAt)
            }
        }
    }

    fun deleteMessage(messageId: Int, chatId: Int, forEveryone: Boolean) {
        val token = currentToken()
        if (token.isBlank()) return
        scope.launch {
            val res = client.deleteMessage(token, messageId, forEveryone)
            if (res.isOk) {
                applyDeletedEvent(chatId, messageId)
                refreshChats(silent = true)
            }
        }
    }

    fun toggleReaction(messageId: Int, chatId: Int, emoji: String) {
        val token = currentToken()
        if (token.isBlank()) return
        // Оптимистичное обновление
        _state.update { st ->
            val list = st.messagesByChat[chatId].orEmpty().map { m ->
                if (m.id == messageId) m.copy(reactions = MessengerLogic.toggleReactionLocally(m.reactions, emoji)) else m
            }
            st.copy(messagesByChat = st.messagesByChat + (chatId to list))
        }
        scope.launch {
            client.toggleReaction(token, messageId, emoji)
        }
    }

    fun muteUserInGlobal(targetUserId: Int, minutes: Int = 30) {
        val token = currentToken()
        if (token.isBlank()) return
        scope.launch {
            val res = client.muteGlobalChatUser(token, targetUserId, minutes)
            if (!res.isOk) {
                _state.update { it.copy(errorBanner = "Нет прав для мута") }
            }
        }
    }

    fun updateMyBio(bio: String) {
        val token = currentToken()
        if (token.isBlank()) return
        scope.launch {
            val res = client.updateProfile(token, bio.trim(), null)
            res.json?.optJSONObject("user")?.let { uo ->
                _state.update { it.copy(myProfile = MessengerCodec.parseUser(uo)) }
            }
        }
    }

    fun uploadMyAvatar(uri: Uri) {
        val ctx = appContext ?: return
        scope.launch {
            withContext(Dispatchers.IO) { LocalUserAvatarStore.saveFromUri(ctx, uri) }
            val token = currentToken()
            if (token.isBlank()) return@launch
            _state.update { it.copy(uploadProgress = MessengerUploadProgress("Обновление аватарки...", 1, 1, 0.25f)) }
            val compressed = withContext(Dispatchers.IO) {
                compressSquareAvatarToJpeg(ctx, uri, sidePx = 256, maxBytes = 120_000)
            }
            if (compressed == null) {
                _state.update { it.copy(uploadProgress = null, errorBanner = "Не удалось прочитать изображение") }
                return@launch
            }
            val up = client.uploadMediaStream(
                token = token,
                kind = "avatar",
                filename = "avatar.jpg",
                mime = "image/jpeg",
                contentLength = compressed.size.toLong(),
                streamProvider = { ByteArrayInputStream(compressed) }
            )
            if (up.ok && up.mediaId.isNotBlank()) {
                val profRes = client.updateProfile(token, null, up.mediaId)
                profRes.json?.optJSONObject("user")?.let { uo ->
                    _state.update { it.copy(myProfile = MessengerCodec.parseUser(uo)) }
                }
                refreshChats(silent = true)
            } else {
                _state.update { it.copy(errorBanner = "Ошибка загрузки аватарки") }
            }
            _state.update { it.copy(uploadProgress = null) }
        }
    }

    fun dismissError() {
        _state.update { it.copy(errorBanner = null) }
    }

    /**
     * Преобразует список проигрываемых треков из сообщения мессенджера в очередь `AudioTrack` для ExoPlayer.
     */
    fun buildPlayableAudioTracks(context: Context, tracks: List<MessengerTrackItem>): List<AudioTrack> {
        val artDir = File(context.applicationContext.cacheDir, "messenger_track_art").apply {
            if (!exists()) mkdirs()
        }
        return tracks.mapIndexedNotNull { idx, item ->
            val rawUrl = item.mediaUrl.ifBlank { if (item.mediaId.isNotBlank()) "/api/media/${item.mediaId}" else "" }
            if (rawUrl.isBlank()) return@mapIndexedNotNull null
            val fullUrl = MessengerCodec.resolveMediaUrl(OnlineServerConfig.DEFAULT_SERVER_ADDRESS, rawUrl)
            var artUri = Uri.EMPTY
            val rawArtUrl = item.artMediaUrl.ifBlank {
                if (item.artMediaId.isNotBlank()) "/api/media/${item.artMediaId}" else ""
            }
            if (rawArtUrl.isNotBlank()) {
                artUri = Uri.parse(MessengerCodec.resolveMediaUrl(OnlineServerConfig.DEFAULT_SERVER_ADDRESS, rawArtUrl))
            } else if (item.artB64.isNotBlank()) {
                runCatching {
                    val key = (item.mediaId.ifBlank { "${item.title.hashCode()}_$idx" }).replace(Regex("[^A-Za-z0-9_-]"), "_")
                    val artFile = File(artDir, "$key.jpg")
                    if (!artFile.exists()) {
                        artFile.writeBytes(Base64.decode(item.artB64, Base64.DEFAULT))
                    }
                    artUri = Uri.fromFile(artFile)
                }
            }
            val syntheticId = -900_000_000L - ((item.mediaId.hashCode().toLong() and 0x0FFFFFFFL) + idx)
            AudioTrack(
                id = syntheticId,
                title = item.title.ifBlank { "Аудио из чата" },
                artist = item.artist.ifBlank { "Чат BakaBacker" },
                album = item.album.ifBlank { "BakaBacker Чат" },
                durationMs = item.durationMs.coerceAtLeast(0L),
                dateAdded = System.currentTimeMillis() / 1000L,
                uri = Uri.parse(fullUrl),
                albumArtUri = artUri,
                fileName = item.fileName.ifBlank { "${item.title}.${item.format.lowercase().ifBlank { "flac" }}" },
                filePath = null,
                folderName = "Чат",
                folderPath = "",
                source = TrackSource.LOCAL
            )
        }
    }

    // ==================== WebSocket Event Handler ====================

    private fun handleWsEvent(ev: JSONObject) {
        when (ev.optString("t")) {
            "msg_new" -> {
                val msgObj = ev.optJSONObject("message") ?: return
                val msg = MessengerCodec.parseMessage(msgObj)
                val curSt = _state.value
                val chatKnown = curSt.chats.any { it.id == msg.chatId }
                val isViewingThisChat = MessengerNotificationManager.isAppInForeground &&
                    MessengerNotificationManager.isMessengerScreenOpen &&
                    curSt.activeChatId == msg.chatId
                _state.update { st ->
                    val list = st.messagesByChat[msg.chatId].orEmpty()
                    val merged = MessengerLogic.upsertMessage(list, msg)
                    // Убираем typing от отправителя
                    val chatTyping = st.typingByChat[msg.chatId].orEmpty() - msg.senderId
                    st.copy(
                        messagesByChat = st.messagesByChat + (msg.chatId to merged),
                        chats = MessengerLogic.applyChatMessageEvent(
                            st.chats,
                            msg,
                            st.myUserId,
                            if (isViewingThisChat) st.activeChatId else null,
                            st.myUsername
                        ),
                        typingByChat = st.typingByChat + (msg.chatId to chatTyping)
                    ).trimInactiveChats(msg.chatId)
                }
                if (!chatKnown) {
                    refreshChats(silent = true)
                }
                val afterSt = _state.value
                if (isViewingThisChat && msg.senderId != afterSt.myUserId && !afterSt.isGuest) {
                    markChatRead(msg.chatId, msg.id)
                } else {
                    appContext?.let { ctx ->
                        val targetChat = afterSt.chats.firstOrNull { it.id == msg.chatId }
                        MessengerNotificationManager.onIncomingRealtimeMessage(
                            context = ctx,
                            message = msg,
                            chat = targetChat,
                            myUserId = afterSt.myUserId,
                            myUsername = afterSt.myUsername,
                            activeChatId = afterSt.activeChatId
                        )
                    }
                }
                val toCache = afterSt.messagesByChat[msg.chatId].orEmpty()
                if (curSt.messagesByChat[msg.chatId].isNullOrEmpty()) {
                    scope.launch {
                        val cached = withContext(Dispatchers.IO) { cache?.saveIncoming(msg).orEmpty() }
                        _state.update { st ->
                            if (st.messagesByChat[msg.chatId] !== toCache || cached.size <= toCache.size) st
                            else st.copy(messagesByChat = st.messagesByChat + (msg.chatId to cached))
                        }
                    }
                } else {
                    scope.launch(Dispatchers.IO) { cache?.saveMessages(msg.chatId, toCache) }
                }
            }

            "msg_edited" -> {
                applyEditedEvent(
                    chatId = ev.optInt("chatId", 0),
                    messageId = ev.optInt("messageId", 0),
                    newText = ev.optString("text", ""),
                    editedAt = ev.optLong("editedAt", System.currentTimeMillis())
                )
            }

            "msg_deleted" -> {
                applyDeletedEvent(
                    chatId = ev.optInt("chatId", 0),
                    messageId = ev.optInt("messageId", 0)
                )
            }

            "msg_reaction" -> {
                val chatId = ev.optInt("chatId", 0)
                val msgId = ev.optInt("messageId", 0)
                val arr = ev.optJSONArray("reactions") ?: return
                val myUid = _state.value.myUserId
                val updatedReactions = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val uids = o.optJSONArray("userIds")
                        var reacted = false
                        if (uids != null) {
                            for (j in 0 until uids.length()) {
                                if (uids.optInt(j) == myUid) reacted = true
                            }
                        }
                        add(
                            MessengerReaction(
                                emoji = o.optString("emoji", ""),
                                count = o.optInt("count", 0),
                                reactedByMe = reacted
                            )
                        )
                    }
                }
                _state.update { st ->
                    val list = st.messagesByChat[chatId].orEmpty().map { m ->
                        if (m.id == msgId) m.copy(reactions = updatedReactions) else m
                    }
                    st.copy(messagesByChat = st.messagesByChat + (chatId to list))
                }
            }

            "msg_read" -> {
                val chatId = ev.optInt("chatId", 0)
                val readerId = ev.optInt("userId", 0)
                val upTo = ev.optInt("lastReadMessageId", 0)
                _state.update { st ->
                    val msgs = st.messagesByChat[chatId].orEmpty()
                    val updatedMsgs = MessengerLogic.applyReadReceipt(msgs, st.myUserId, readerId, upTo)
                    val updatedChats = st.chats.map { c ->
                        if (c.id == chatId && readerId != st.myUserId && c.lastMessageSenderId == st.myUserId && upTo >= c.lastMessageId) {
                            c.copy(lastMessageIsRead = true)
                        } else {
                            c
                        }
                    }
                    st.copy(
                        messagesByChat = st.messagesByChat + (chatId to updatedMsgs),
                        chats = updatedChats
                    )
                }
            }

            "msg_typing" -> {
                val chatId = ev.optInt("chatId", 0)
                val uid = ev.optInt("userId", 0)
                val uname = ev.optString("username", "")
                val isTyping = ev.optBoolean("isTyping", true)
                if (chatId <= 0 || uid == _state.value.myUserId) return
                val key = chatId to uid
                typingClearJobs[key]?.cancel()
                if (isTyping && uname.isNotBlank()) {
                    _state.update { st ->
                        val cur = st.typingByChat[chatId].orEmpty() + (uid to uname)
                        st.copy(typingByChat = st.typingByChat + (chatId to cur))
                    }
                    typingClearJobs[key] = scope.launch {
                        delay(4500L)
                        _state.update { st ->
                            val cur = st.typingByChat[chatId].orEmpty() - uid
                            st.copy(typingByChat = st.typingByChat + (chatId to cur))
                        }
                    }
                } else {
                    _state.update { st ->
                        val cur = st.typingByChat[chatId].orEmpty() - uid
                        st.copy(typingByChat = st.typingByChat + (chatId to cur))
                    }
                }
            }

            "msg_presence" -> {
                val uid = ev.optInt("userId", 0)
                val online = ev.optBoolean("online", false)
                val lastSeen = ev.optLong("lastSeenAt", System.currentTimeMillis())
                if (uid <= 0) return
                _state.update { st ->
                    st.copy(
                        chats = st.chats.map { c ->
                            if (c.type == MessengerChatType.DIRECT && c.peerUserId == uid) {
                                c.copy(peerOnline = online, peerLastSeenAt = lastSeen)
                            } else {
                                c
                            }
                        },
                        activeChatMembers = st.activeChatMembers.map { m ->
                            if (m.id == uid) m.copy(online = online, lastSeenAt = lastSeen) else m
                        }
                    )
                }
            }

            "msg_chat_updated" -> {
                refreshChats(silent = true)
                val cid = ev.optInt("chatId", 0)
                if (cid > 0 && _state.value.activeChatId == cid) {
                    loadChatMembers(cid)
                    loadMessages(cid, silent = true)
                }
            }
        }
    }

    private fun applyEditedEvent(chatId: Int, messageId: Int, newText: String, editedAt: Long) {
        _state.update { st ->
            val list = st.messagesByChat[chatId].orEmpty().map { m ->
                if (m.id == messageId) m.copy(text = newText, editedAt = editedAt) else m
            }
            val chats = st.chats.map { c ->
                if (c.id == chatId && c.lastMessageId == messageId) c.copy(lastMessagePreview = newText.take(80)) else c
            }
            st.copy(messagesByChat = st.messagesByChat + (chatId to list), chats = chats)
        }
    }

    private fun applyDeletedEvent(chatId: Int, messageId: Int) {
        _state.update { st ->
            val list = st.messagesByChat[chatId].orEmpty().filterNot { it.id == messageId }
            st.copy(messagesByChat = st.messagesByChat + (chatId to list))
        }
    }

    // ==================== Медиа-хелперы (IO) ====================

    private fun queryUriSizeAndName(context: Context, track: AudioTrack): Pair<Long, String> {
        val fallbackName = track.fileName.ifBlank { "${track.title}.flac" }
        track.filePath?.let { fp ->
            val f = File(fp)
            if (f.exists() && f.length() > 0L) return f.length() to f.name
        }
        runCatching {
            context.contentResolver.query(track.uri, arrayOf(OpenableColumns.SIZE, OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val sz = c.getLong(0)
                    val nm = c.getString(1)?.takeIf { it.isNotBlank() } ?: fallbackName
                    if (sz > 0L) return sz to nm
                }
            }
        }
        runCatching {
            context.contentResolver.openAssetFileDescriptor(track.uri, "r")?.use { afd ->
                if (afd.length > 0L) return afd.length to fallbackName
            }
        }
        return 0L to fallbackName
    }

    private fun openTrackInputStream(context: Context, track: AudioTrack) =
        track.filePath?.let { fp ->
            val f = File(fp)
            if (f.exists() && f.canRead()) f.inputStream() else null
        } ?: runCatching { context.contentResolver.openInputStream(track.uri) }.getOrNull()

    private fun decodeSampledBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val src = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > maxDim) {
                    val s = maxDim.toFloat() / longest.toFloat()
                    decoder.setTargetSize(
                        (info.size.width * s).roundToInt().coerceAtLeast(1),
                        (info.size.height * s).roundToInt().coerceAtLeast(1)
                    )
                }
            }
        } else {
            context.contentResolver.openInputStream(uri)?.use { inp ->
                val bytes = inp.readBytes()
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                val longest = maxOf(opts.outWidth, opts.outHeight)
                var sample = 1
                while (longest / sample > maxDim * 2) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }
    }.getOrNull()

    private fun encodeSquareArtBase64(context: Context, artUri: Uri?, sidePx: Int): String {
        if (artUri == null) return ""
        val bmp = decodeSampledBitmap(context, artUri, maxDim = sidePx * 2) ?: return ""
        val minSide = min(bmp.width, bmp.height).coerceAtLeast(1)
        val sq = Bitmap.createBitmap(bmp, (bmp.width - minSide) / 2, (bmp.height - minSide) / 2, minSide, minSide)
        val scaled = if (minSide == sidePx) sq else Bitmap.createScaledBitmap(sq, sidePx, sidePx, true)
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 72, baos)
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    private fun compressImageToJpeg(context: Context, uri: Uri, maxDim: Int, maxBytes: Int): Triple<ByteArray, Int, Int>? {
        val bmp = decodeSampledBitmap(context, uri, maxDim) ?: return null
        val baos = ByteArrayOutputStream()
        var quality = 84
        var bytes: ByteArray
        do {
            baos.reset()
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            bytes = baos.toByteArray()
            quality -= 12
        } while (bytes.size > maxBytes && quality >= 30)
        return Triple(bytes, bmp.width, bmp.height)
    }

    private fun compressSquareAvatarToJpeg(context: Context, uri: Uri, sidePx: Int, maxBytes: Int): ByteArray? {
        val bmp = decodeSampledBitmap(context, uri, sidePx * 2) ?: return null
        val minSide = min(bmp.width, bmp.height).coerceAtLeast(1)
        val sq = Bitmap.createBitmap(bmp, (bmp.width - minSide) / 2, (bmp.height - minSide) / 2, minSide, minSide)
        val scaled = if (minSide == sidePx) sq else Bitmap.createScaledBitmap(sq, sidePx, sidePx, true)
        val baos = ByteArrayOutputStream()
        var q = 84
        var bytes: ByteArray
        do {
            baos.reset()
            scaled.compress(Bitmap.CompressFormat.JPEG, q, baos)
            bytes = baos.toByteArray()
            q -= 12
        } while (bytes.size > maxBytes && q >= 36)
        return bytes
    }

    private data class OriginalImageMeta(
        val size: Long,
        val fileName: String,
        val mime: String,
        val width: Int,
        val height: Int
    )

    /**
     * Извлекает оригинальные байты обложки трека БЕЗ ресайза и пересжатия:
     * 1) Приоритетно — встроенная обложка прямо из аудиофайла (MediaMetadataRetriever.embeddedPicture),
     * 2) Запасной вариант — сырые байты из track.albumArtUri.
     */
    private fun extractOriginalCoverBytes(context: Context, track: AudioTrack): Triple<ByteArray, String, String>? {
        var bytes: ByteArray? = null
        if (track.source == TrackSource.LOCAL) {
            val mmr = MediaMetadataRetriever()
            try {
                if (!track.filePath.isNullOrBlank() && File(track.filePath).exists()) {
                    mmr.setDataSource(track.filePath)
                } else {
                    mmr.setDataSource(context, track.uri)
                }
                bytes = mmr.embeddedPicture
            } catch (_: Exception) {
            } finally {
                runCatching { mmr.release() }
            }
        }
        if (bytes == null || bytes.size < 32) {
            val artUri = track.albumArtUri
            if (artUri != Uri.EMPTY) {
                bytes = runCatching {
                    when (artUri.scheme?.lowercase()) {
                        "file" -> artUri.path?.let { File(it).takeIf { f -> f.exists() }?.readBytes() }
                        "http", "https" -> java.net.URL(artUri.toString()).openStream().use { it.readBytes() }
                        else -> context.contentResolver.openInputStream(artUri)?.use { it.readBytes() }
                    }
                }.getOrNull()
            }
        }
        val raw = bytes?.takeIf { it.size >= 32 } ?: return null
        val (ext, mime) = detectImageMagic(raw)
        return Triple(raw, ext, mime)
    }

    private fun detectImageMagic(bytes: ByteArray): Pair<String, String> = when {
        bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() ->
            "png" to "image/png"
        bytes.size >= 12 && bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() ->
            "webp" to "image/webp"
        bytes.size >= 6 && bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() ->
            "gif" to "image/gif"
        else -> "jpg" to "image/jpeg"
    }

    /**
     * Читает размер, имя, MIME и оригинальные width/height фото БЕЗ декодирования пикселей и БЕЗ сжатия.
     */
    private fun inspectOriginalImageUri(context: Context, uri: Uri): OriginalImageMeta? {
        var size = 0L
        var name = "photo_${System.currentTimeMillis()}.png"
        var mime = context.contentResolver.getType(uri).orEmpty()

        if (uri.scheme == "file" && uri.path != null) {
            val f = File(uri.path!!)
            if (!f.exists() || f.length() <= 0L) return null
            size = f.length()
            name = f.name
            if (mime.isBlank()) {
                val ext = f.extension.lowercase()
                mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "image/png"
            }
        } else {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE, OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        size = c.getLong(0)
                        c.getString(1)?.takeIf { it.isNotBlank() }?.let { name = it }
                    }
                }
            }
            if (size <= 0L) {
                runCatching {
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                        if (afd.length > 0L) size = afd.length
                    }
                }
            }
            if (size <= 0L) {
                // Фоллбэк: подсчитываем размер потоком, не держа в ОЗУ
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { inp ->
                        val buf = ByteArray(16_384)
                        var total = 0L
                        while (true) {
                            val n = inp.read(buf)
                            if (n <= 0) break
                            total += n
                        }
                        size = total
                    }
                }
            }
        }
        if (size <= 0L) return null
        if (mime.isBlank()) {
            val ext = name.substringAfterLast('.', "png").lowercase()
            mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "image/jpeg"
        }

        // Читаем только width/height без выделения памяти под пиксели
        var w = 0
        var h = 0
        runCatching {
            val stream = if (uri.scheme == "file" && uri.path != null) File(uri.path!!).inputStream()
            else context.contentResolver.openInputStream(uri)
            stream?.use { inp ->
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(inp, null, opts)
                w = opts.outWidth.coerceAtLeast(0)
                h = opts.outHeight.coerceAtLeast(0)
            }
        }
        return OriginalImageMeta(size = size, fileName = name, mime = mime, width = w, height = h)
    }

    private suspend fun saveStreamToMediaStoreAudio(
        context: Context,
        mediaUrl: String,
        fileName: String,
        mime: String
    ): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/BakaBacker")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            val ok = resolver.openOutputStream(uri)?.use { out ->
                client.downloadMediaToStream(mediaUrl, out).first
            } ?: false
            if (ok) {
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } else {
                resolver.delete(uri, null, null)
            }
            ok
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "BakaBacker")
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, fileName)
            val ok = outFile.outputStream().use { out ->
                client.downloadMediaToStream(mediaUrl, out).first
            }
            if (!ok) outFile.delete()
            ok
        }
    }.getOrDefault(false)

    private suspend fun saveStreamToMediaStoreImage(context: Context, mediaUrl: String): Boolean = runCatching {
        val rawName = "BakaBacker_${System.currentTimeMillis()}"
        // Скачиваем во временный файл, чтобы точно определить расширение по Content-Type / magic bytes
        val tmpFile = File(context.cacheDir, "dl_img_${System.nanoTime()}.tmp")
        try {
            val (ok, ct) = tmpFile.outputStream().use { out ->
                client.downloadMediaToStream(mediaUrl, out)
            }
            if (!ok || !tmpFile.exists() || tmpFile.length() <= 0L) return false
            val head = ByteArray(16)
            val readN = tmpFile.inputStream().use { it.read(head) }
            val (magicExt, magicMime) = if (readN >= 8) detectImageMagic(head) else ("jpg" to "image/jpeg")
            val finalMime = if (ct.startsWith("image/")) ct else magicMime
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(finalMime)?.takeIf { it.isNotBlank() } ?: magicExt
            val displayName = "$rawName.$ext"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Images.Media.MIME_TYPE, finalMime)
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/BakaBacker")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
                resolver.openOutputStream(uri)?.use { out ->
                    tmpFile.inputStream().use { inp -> inp.copyTo(out, 65_536) }
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                true
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "BakaBacker")
                if (!dir.exists()) dir.mkdirs()
                tmpFile.copyTo(File(dir, displayName), overwrite = true)
                true
            }
        } finally {
            tmpFile.delete()
        }
    }.getOrDefault(false)
}
