package com.myplayer.app
import com.myplayer.app.shared.R
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
private object MessengerArtBitmapCache {
    private val cache = object : LruCache<String, ImageBitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            (value.width * value.height * 4).coerceAtLeast(1)
    }
    fun decode(key: String, b64: String): ImageBitmap? {
        if (b64.isBlank()) return null
        cache.get(key)?.let { return it }
        return runCatching {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            bmp.asImageBitmap().also { cache.put(key, it) }
        }.getOrNull()
    }
}
@Composable
fun MessengerConversationScreen(
    chatId: Int,
    state: MessengerUiState,
    currentTrack: AudioTrack?,
    isPlaying: Boolean,
    currentPositionMs: Long = 0L,
    currentDurationMs: Long = 0L,
    localLibraryTracks: List<AudioTrack>,
    useBgCover: Boolean,
    gachaState: GachaState,
    onBack: () -> Unit,
    // В двухпанельном режиме планшета стрелка «Назад» не нужна
    showBackButton: Boolean = true,
    onOpenLogin: () -> Unit,
    onTogglePlayPause: () -> Unit = {},
    onSeekTo: (Long) -> Unit = {},
    onPlayMessengerTracks: (List<MessengerTrackItem>, Int) -> Unit,
    onPlayMetadataTrack: (String, String) -> Unit,
    onOpenGameFromInvite: (gameCode: String, roomCode: String) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val primary = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val isDarkBg = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val chat = state.chats.firstOrNull { it.id == chatId }
    val messages = state.messagesByChat[chatId].orEmpty()
    val groupPositions = remember(messages) { MessengerLogic.computeGroupPositions(messages) }
    val typingNames = state.typingByChat[chatId].orEmpty().values.toList()
    val equippedTitle = remember(gachaState.equippedTitleId) { GachaCatalog.find(gachaState.equippedTitleId) }
    val titleTextValue = equippedTitle?.name.orEmpty()
    val titleHex = remember(equippedTitle) {
        equippedTitle?.primaryColor?.let { String.format("#%06X", 0xFFFFFF and it.toArgb()) }.orEmpty()
    }
    var inputText by remember(chatId) { mutableStateOf("") }
    var replyTarget by remember(chatId) { mutableStateOf<MessengerMessage?>(null) }
    var editingMessage by remember(chatId) { mutableStateOf<MessengerMessage?>(null) }
    var contextMenuMessage by remember { mutableStateOf<MessengerMessage?>(null) }
    // Сообщение, для которого выбран способ удаления (после «Удалить» в меню)
    var messagePendingDelete by remember { mutableStateOf<MessengerMessage?>(null) }
    var selectedMessageIds by remember(chatId) { mutableStateOf<Set<Int>>(emptySet()) }
    var forwardMessagesTarget by remember { mutableStateOf<List<MessengerMessage>>(emptyList()) }
    var showBulkDeleteDialog by remember { mutableStateOf(false) }
    var highlightedMessageId by remember { mutableIntStateOf(0) }
    var fullscreenPhotoState by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var avatarPreview by remember { mutableStateOf<AvatarPreviewData?>(null) }
    var showAttachDialog by remember { mutableStateOf(false) }
    var showTrackBatchPicker by remember { mutableStateOf(false) }
    var showGameInviteDialog by remember { mutableStateOf(false) }
    var showChatInfoSheet by remember { mutableStateOf(false) }
    var unseenBelowCount by remember(chatId) { mutableIntStateOf(0) }
    var lastSeenTopKey by remember(chatId) { mutableStateOf<String?>(null) }
    var wasNearBottomBeforeUpdate by remember(chatId) { mutableStateOf(true) }
    var isAutoScrolling by remember(chatId) { mutableStateOf(false) }
    val selectedMessages = remember(messages, selectedMessageIds) {
        if (selectedMessageIds.isEmpty()) emptyList()
        else messages.filter { it.id > 0 && it.id in selectedMessageIds }.sortedBy { it.createdAt }
    }
    val isSelectionMode = selectedMessages.isNotEmpty()
    LaunchedEffect(selectedMessageIds, selectedMessages.size) {
        if (selectedMessageIds.isNotEmpty() && selectedMessages.isEmpty()) {
            selectedMessageIds = emptySet()
        }
    }
    BackHandler(enabled = isSelectionMode) {
        selectedMessageIds = emptySet()
    }
    BackHandler(enabled = contextMenuMessage != null) {
        contextMenuMessage = null
    }
    fun toggleMessageSelection(msg: MessengerMessage) {
        if (msg.id <= 0 || msg.kind == MessengerMessageKind.SYSTEM) return
        selectedMessageIds = if (msg.id in selectedMessageIds) {
            selectedMessageIds - msg.id
        } else {
            selectedMessageIds + msg.id
        }
    }
    fun canDeleteMessageForEveryone(msg: MessengerMessage): Boolean {
        if (state.isGuest || msg.id <= 0) return false
        val isMine = msg.senderId == state.myUserId
        val isGlobalStaff = chat?.type == MessengerChatType.GLOBAL && (state.myRole == "owner" || state.myRole == "mod")
        val isGroupOwner = chat?.type == MessengerChatType.GROUP && chat.myRole == "owner"
        return isMine || isGroupOwner || (isGlobalStaff && (msg.senderRole != "owner" || state.myRole == "owner"))
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            MessengerViewModel.sendPhotoFromUri(
                chatId = chatId,
                uri = uri,
                caption = inputText,
                replyTo = replyTarget,
                titleText = titleTextValue,
                titleColor = titleHex
            )
            inputText = ""
            replyTarget = null
        }
    }
    val isScrolledUp by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 2 }
    }
    // Автоматическая подгрузка старых сообщений при прокрутке к верху ленты
    val shouldLoadOlder by remember(messages.size, state.hasMoreByChat[chatId]) {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 10 && lastVisible >= total - 5 && state.hasMoreByChat[chatId] == true
        }
    }
    LaunchedEffect(shouldLoadOlder) {
        if (shouldLoadOlder) {
            MessengerViewModel.loadOlderMessages(chatId)
        }
    }
    val newestTopKey = messages.firstOrNull()?.stableKey
    val newestServerId = messages.firstOrNull { it.id > 0 }?.id ?: 0
    // Фиксируем, находился ли пользователь у низа ленты ДО прихода нового сообщения
    LaunchedEffect(listState.firstVisibleItemIndex, newestTopKey, isAutoScrolling) {
        if (newestTopKey == lastSeenTopKey && !isAutoScrolling) {
            wasNearBottomBeforeUpdate = listState.firstVisibleItemIndex <= 2
        }
    }
    // Когда пользователь вернулся к низу ленты вручную — сбрасываем счётчик и отмечаем прочитанным
    LaunchedEffect(isScrolledUp, newestServerId) {
        if (!isScrolledUp) {
            unseenBelowCount = 0
            wasNearBottomBeforeUpdate = true
            if (newestServerId > 0 && !state.isGuest) {
                MessengerViewModel.markChatRead(chatId, newestServerId)
            }
        }
    }
    // Умный автоскролл как в Telegram: у низа ленты плавно прокручиваем к новому сообщению,
    // а если пользователь читает историю выше — не мешаем и наращиваем бейдж на кнопке «↓»
    LaunchedEffect(newestTopKey) {
        val topKey = newestTopKey ?: return@LaunchedEffect
        val prevKey = lastSeenTopKey
        if (prevKey == null) {
            lastSeenTopKey = topKey
            unseenBelowCount = 0
            if (!isScrolledUp && newestServerId > 0 && !state.isGuest) {
                MessengerViewModel.markChatRead(chatId, newestServerId)
            }
            return@LaunchedEffect
        }
        if (topKey == prevKey) return@LaunchedEffect

        val addedCount = messages.indexOfFirst { it.stableKey == prevKey }
        lastSeenTopKey = topKey
        if (addedCount <= 0) return@LaunchedEffect

        val isOwnSending = messages.firstOrNull()?.let {
            it.senderId == state.myUserId && !state.isGuest && it.sendStatus == MessageSendStatus.SENDING
        } == true
        val shouldAutoScroll = wasNearBottomBeforeUpdate || !isScrolledUp || isOwnSending
        if (shouldAutoScroll) {
            unseenBelowCount = 0
            if (newestServerId > 0 && !state.isGuest) {
                MessengerViewModel.markChatRead(chatId, newestServerId)
            }
            if (!listState.isScrollInProgress) {
                isAutoScrolling = true
                try {
                    // Ждём кадр, чтобы LazyColumn завершил сдвиг якоря после вставки новых элементов сверху
                    withFrameNanos { }
                    if (!listState.isScrollInProgress &&
                        (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0)
                    ) {
                        listState.animateScrollToItem(0)
                    }
                } finally {
                    isAutoScrolling = false
                }
            }
        } else {
            unseenBelowCount += addedCount
        }
    }
    // Автоснятие подсветки при переходе к цитате
    LaunchedEffect(highlightedMessageId) {
        if (highlightedMessageId > 0) {
            delay(1400L)
            highlightedMessageId = 0
        }
    }
    // Активный ввод @упоминания и кандидаты для выпадающего списка
    val activeMentionQuery = remember(inputText, state.isGuest, editingMessage) {
        if (state.isGuest || editingMessage != null) null
        else MessengerLogic.extractActiveMentionQuery(inputText)
    }
    LaunchedEffect(chatId, chat?.type) {
        if (!state.isGuest && (chat?.type == MessengerChatType.GLOBAL || chat?.type == MessengerChatType.GROUP)) {
            MessengerViewModel.loadChatMembers(chatId)
        }
    }
    LaunchedEffect(activeMentionQuery, chat?.type) {
        val q = activeMentionQuery ?: return@LaunchedEffect
        if (chat?.type == MessengerChatType.GLOBAL) {
            if (q.isNotEmpty()) delay(140L)
            MessengerViewModel.searchUsers(q)
        }
    }
    val mentionCandidates = remember(
        activeMentionQuery,
        chat,
        state.activeChatMembers,
        state.searchResults,
        messages,
        state.myUserId
    ) {
        val q = activeMentionQuery ?: return@remember emptyList<MessengerUser>()
        val pool = LinkedHashMap<Int, MessengerUser>()
        when (chat?.type) {
            MessengerChatType.DIRECT -> {
                if (chat.peerUserId > 0 && chat.title.isNotBlank()) {
                    pool[chat.peerUserId] = MessengerUser(
                        id = chat.peerUserId,
                        username = chat.title,
                        avatarUrl = chat.avatarUrl,
                        avatarColor = chat.avatarColor,
                        online = chat.peerOnline
                    )
                }
            }
            MessengerChatType.GROUP -> {
                state.activeChatMembers.forEach { pool[it.id] = it }
                messages.forEach { m ->
                    if (m.senderId > 0 && m.senderUsername.isNotBlank() && !pool.containsKey(m.senderId)) {
                        pool[m.senderId] = MessengerUser(
                            id = m.senderId,
                            username = m.senderUsername,
                            avatarUrl = m.senderAvatarUrl,
                            avatarColor = m.senderAvatarColor
                        )
                    }
                }
            }
            MessengerChatType.GLOBAL -> {
                state.activeChatMembers.forEach { pool[it.id] = it }
                state.searchResults.forEach { pool.putIfAbsent(it.id, it) }
                messages.forEach { m ->
                    if (m.senderId > 0 && m.senderUsername.isNotBlank() && !pool.containsKey(m.senderId)) {
                        pool[m.senderId] = MessengerUser(
                            id = m.senderId,
                            username = m.senderUsername,
                            avatarUrl = m.senderAvatarUrl,
                            avatarColor = m.senderAvatarColor
                        )
                    }
                }
            }
            else -> {}
        }
        pool.values
            .filter { u ->
                u.id != state.myUserId &&
                    u.username.isNotBlank() &&
                    (q.isEmpty() || u.username.contains(q, ignoreCase = true))
            }
            .sortedWith(
                compareByDescending<MessengerUser> { q.isNotEmpty() && it.username.startsWith(q, ignoreCase = true) }
                    .thenByDescending { it.online }
                    .thenBy { it.username.lowercase() }
            )
            .take(8)
    }
    val headerColor = if (useBgCover) surface.copy(alpha = 0.74f) else surface
    val inputBgColor = if (useBgCover) surface.copy(alpha = 0.78f) else surface
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
            // 1. Шапка диалога (Telegram style) / панель выделения сообщений
            Surface(
                color = headerColor,
                contentColor = onSurface,
                shadowElevation = if (useBgCover) 0.dp else 2.dp
            ) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    if (isSelectionMode) {
                        val copyable = selectedMessages.filter { it.text.isNotBlank() }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { selectedMessageIds = emptySet() }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Снять выделение", tint = onSurface)
                            }
                            Text(
                                text = "${selectedMessages.size}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = onSurface,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 6.dp)
                            )
                            if (selectedMessages.size == 1 && !state.isGuest) {
                                IconButton(
                                    onClick = {
                                        editingMessage = null
                                        replyTarget = selectedMessages.first()
                                        selectedMessageIds = emptySet()
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.Reply, contentDescription = "Ответить", tint = onSurface)
                                }
                            }
                            if (copyable.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        val multiAuthors = copyable.map { it.senderUsername }.distinct().size > 1
                                        val combined = if (copyable.size == 1) {
                                            copyable.first().text
                                        } else if (multiAuthors) {
                                            copyable.joinToString("\n") { "${it.senderUsername}: ${it.text}" }
                                        } else {
                                            copyable.joinToString("\n") { it.text }
                                        }
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("messages", combined))
                                        Toast.makeText(
                                            context,
                                            if (copyable.size > 1) "Скопировано сообщений: ${copyable.size}" else "Скопировано",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        selectedMessageIds = emptySet()
                                    }
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Скопировать", tint = onSurface)
                                }
                            }
                            if (!state.isGuest) {
                                IconButton(
                                    onClick = { forwardMessagesTarget = selectedMessages }
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.Forward, contentDescription = "Переслать", tint = onSurface)
                                }
                                IconButton(
                                    onClick = { showBulkDeleteDialog = true }
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Удалить", tint = onSurface)
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (showBackButton) {
                                IconButton(onClick = onBack) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад", tint = onSurface)
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        MessengerViewModel.loadChatMembers(chatId)
                                        showChatInfoSheet = true
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MessengerAvatar(
                                    title = chat?.title ?: "Чат",
                                    avatarUrl = chat?.avatarUrl.orEmpty(),
                                    avatarColorHex = chat?.avatarColor ?: "#39C5BB",
                                    chatType = chat?.type ?: MessengerChatType.GLOBAL,
                                    sizeDp = 40.dp,
                                    online = chat?.type == MessengerChatType.DIRECT && chat.peerOnline,
                                    modifier = if (chat != null && (chat.type == MessengerChatType.DIRECT || (chat.type == MessengerChatType.GROUP && chat.avatarUrl.isNotBlank()))) {
                                        Modifier
                                            .clip(CircleShape)
                                            .clickable {
                                                avatarPreview = AvatarPreviewData(
                                                    title = chat.title,
                                                    avatarUrl = chat.avatarUrl,
                                                    avatarColorHex = chat.avatarColor,
                                                    userId = if (chat.type == MessengerChatType.DIRECT) chat.peerUserId else 0,
                                                    subtitle = if (chat.type == MessengerChatType.DIRECT) {
                                                        if (chat.peerOnline) "в сети" else MessengerLogic.formatLastSeen(chat.peerLastSeenAt)
                                                    } else ""
                                                )
                                            }
                                    } else {
                                        Modifier
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = chat?.title ?: "Чат",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val subtitle = when {
                                        typingNames.isNotEmpty() -> {
                                            if (chat?.type == MessengerChatType.DIRECT) "печатает..."
                                            else "${typingNames.first()} печатает..."
                                        }
                                        chat?.type == MessengerChatType.DIRECT -> {
                                            if (chat.peerOnline) "в сети" else MessengerLogic.formatLastSeen(chat.peerLastSeenAt)
                                        }
                                        chat?.type == MessengerChatType.GROUP -> {
                                            "${chat.memberCount} участн., ${chat.onlineCount} в сети"
                                        }
                                        chat?.type == MessengerChatType.SAVED -> "личные заметки и треки"
                                        chat?.type == MessengerChatType.GLOBAL -> "${chat.onlineCount} в сети"
                                        else -> ""
                                    }
                                    if (subtitle.isNotBlank()) {
                                        Text(
                                            text = subtitle,
                                            fontSize = 12.sp,
                                            color = if (typingNames.isNotEmpty() || (chat?.type == MessengerChatType.DIRECT && chat.peerOnline)) {
                                                primary
                                            } else {
                                                onSurface.copy(alpha = 0.65f)
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = onSurface.copy(alpha = 0.08f))
                }
            }
            // Баннер ошибки, если есть
            state.errorBanner?.let { err ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(err, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = { MessengerViewModel.dismissError() },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Rounded.Close, null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            // 2. Лента сообщений (`LazyColumn(reverseLayout = true)`)
            // Ширина пузыря считается от реальной ширины колонки: не уже телефонной и не шире 500 dp,
            // чтобы сообщения не вытягивались в одну длинную строку поперёк планшета
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val bubbleMaxWidth = AdaptiveLayoutMath.chatBubbleMaxWidthDp(maxWidth.value).dp
                if (messages.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(horizontal = 24.dp)
                        ) {
                            Image(
                                painter = painterResource(R.drawable.art_teto_empty_chat),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(136.dp)
                            )
                            Surface(
                                color = surface.copy(alpha = if (useBgCover) 0.72f else 0.88f),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Text(
                                    text = "Пока нет сообщений — напишите первым!",
                                    fontSize = 13.5.sp,
                                    color = onSurface.copy(alpha = 0.78f),
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        reverseLayout = true,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                    ) {
                        itemsIndexed(
                            items = messages,
                            key = { _, m -> m.stableKey }
                        ) { index, msg ->
                            val groupPos = groupPositions.getOrElse(index) { MessageGroupPosition.SINGLE }
                            val olderMsg = messages.getOrNull(index + 1)
                            val showDateAbove = olderMsg == null || !MessengerLogic.isSameDay(msg.createdAt, olderMsg.createdAt)
                            val isMine = msg.senderId == state.myUserId && !state.isGuest
                            val showAvatarAndName = chat?.type == MessengerChatType.GLOBAL || chat?.type == MessengerChatType.GROUP
                            Column(modifier = Modifier.fillMaxWidth()) {
                                if (showDateAbove && msg.createdAt > 0L) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Surface(
                                            color = (if (isDarkBg) Color(0xFF0E141B) else surface).copy(alpha = 0.72f),
                                            shape = RoundedCornerShape(50)
                                        ) {
                                            Text(
                                                text = MessengerLogic.formatDateDivider(msg.createdAt),
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = onSurface.copy(alpha = 0.85f),
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                                if (msg.kind == MessengerMessageKind.SYSTEM) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Surface(
                                            color = surface.copy(alpha = 0.65f),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(
                                                text = msg.text,
                                                fontSize = 12.sp,
                                                color = onSurface.copy(alpha = 0.76f),
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                } else {
                                    val isSelected = msg.id > 0 && msg.id in selectedMessageIds
                                    SwipeToReplyBubbleContainer(
                                        enabled = !isSelectionMode && !state.isGuest && msg.id > 0,
                                        isHighlighted = highlightedMessageId == msg.id && msg.id > 0,
                                        isSelected = isSelected,
                                        onReply = {
                                            editingMessage = null
                                            replyTarget = msg
                                        }
                                    ) {
                                        TelegramMessageBubble(
                                            message = msg,
                                            bubbleMaxWidth = bubbleMaxWidth,
                                            isMine = isMine,
                                            myUsername = state.myUsername,
                                            showSenderMeta = showAvatarAndName && !isMine,
                                            groupPos = groupPos,
                                            useBgCover = useBgCover,
                                            isDarkBg = isDarkBg,
                                            isSelectionMode = isSelectionMode,
                                            isSelected = isSelected,
                                            currentTrack = currentTrack,
                                            isPlaying = isPlaying,
                                            currentPositionMs = currentPositionMs,
                                            currentDurationMs = currentDurationMs,
                                            onTogglePlayPause = onTogglePlayPause,
                                            onSeekTo = onSeekTo,
                                            onTapBubble = {
                                                if (isSelectionMode) {
                                                    toggleMessageSelection(msg)
                                                } else if (msg.sendStatus == MessageSendStatus.FAILED) {
                                                    MessengerViewModel.retryFailedMessage(msg)
                                                } else {
                                                    contextMenuMessage = msg
                                                }
                                            },
                                            onLongPressBubble = {
                                                if (msg.id > 0) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    toggleMessageSelection(msg)
                                                }
                                            },
                                            onClickReplyQuote = { targetId ->
                                                val targetIdx = messages.indexOfFirst { it.id == targetId }
                                                if (targetIdx >= 0) {
                                                    scope.launch {
                                                        listState.animateScrollToItem(targetIdx)
                                                        highlightedMessageId = targetId
                                                    }
                                                }
                                            },
                                            onClickMention = { uname ->
                                                if (state.isGuest) {
                                                    onOpenLogin()
                                                } else if (uname.equals(state.myUsername, ignoreCase = true)) {
                                                    Toast.makeText(context, "Это вы (@${state.myUsername})", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    MessengerViewModel.openDirectChatByUsername(uname) { ok ->
                                                        if (!ok) {
                                                            Toast.makeText(context, "Пользователь @$uname не найден", Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                }
                                            },
                                            onToggleReaction = { emoji ->
                                                if (state.isGuest) onOpenLogin()
                                                else if (msg.id > 0) MessengerViewModel.toggleReaction(msg.id, chatId, emoji)
                                            },
                                            onClickPhoto = { url -> fullscreenPhotoState = msg.id to url },
                                            onClickSenderAvatar = {
                                                avatarPreview = AvatarPreviewData(
                                                    title = msg.senderUsername,
                                                    avatarUrl = msg.senderAvatarUrl,
                                                    avatarColorHex = msg.senderAvatarColor,
                                                    userId = msg.senderId
                                                )
                                            },
                                            onPlayTracks = { trackList, startIdx ->
                                                val chosen = trackList.getOrNull(startIdx)
                                                if (chosen != null && (chosen.mediaUrl.isNotBlank() || chosen.mediaId.isNotBlank())) {
                                                    onPlayMessengerTracks(trackList, startIdx)
                                                } else if (chosen != null) {
                                                    onPlayMetadataTrack(chosen.title, chosen.artist)
                                                }
                                            },
                                            onClickGameInvite = { invite ->
                                                onOpenGameFromInvite(invite.game, invite.roomCode)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        if (state.loadingMoreChatId == chatId) {
                            item(key = "loading_more") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                }
                            }
                        }
                    }
                }
                // Плавающая кнопка прокрутки вниз с бейджем новых сообщений
                androidx.compose.animation.AnimatedVisibility(
                    visible = isScrolledUp,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(14.dp)
                ) {
                    Box {
                        FloatingActionButton(
                            onClick = {
                                scope.launch {
                                    listState.animateScrollToItem(0)
                                    unseenBelowCount = 0
                                }
                            },
                            containerColor = surface.copy(alpha = 0.94f),
                            contentColor = onSurface,
                            shape = CircleShape,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Вниз")
                        }
                        if (unseenBelowCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .clip(CircleShape)
                                    .background(primary)
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = "$unseenBelowCount",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                    }
                }
            }
            // 3. Панель прогресса загрузки (FLAC-треки / фото)
            state.uploadProgress?.let { up ->
                Surface(
                    color = inputBgColor,
                    contentColor = onSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (up.totalFiles > 1) "${up.label} (${up.currentFile}/${up.totalFiles})" else up.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${(up.fraction * 100).toInt()}%",
                                fontSize = 11.5.sp,
                                color = primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { up.fraction.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50))
                        )
                    }
                }
            }
            // 4. Панель ввода (или кнопка входа для гостей в Общем чате)
            Surface(
                color = inputBgColor,
                contentColor = onSurface
            ) {
                Column(modifier = Modifier.navigationBarsPadding()) {
                    HorizontalDivider(color = onSurface.copy(alpha = 0.08f))
                    // Выпадающий список @упоминаний
                    AnimatedVisibility(
                        visible = activeMentionQuery != null && mentionCandidates.isNotEmpty(),
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 190.dp)
                                .background(surface.copy(alpha = if (useBgCover) 0.88f else 0.98f))
                        ) {
                            items(mentionCandidates, key = { it.id }) { user ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            inputText = MessengerLogic.insertMention(inputText, user.username)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    MessengerAvatar(
                                        title = user.username,
                                        avatarUrl = user.avatarUrl,
                                        avatarColorHex = user.avatarColor,
                                        sizeDp = 32.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "@${user.username}",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (user.online) {
                                            Text(
                                                text = "в сети",
                                                fontSize = 11.sp,
                                                color = Color(0xFF4ADE80)
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider(color = onSurface.copy(alpha = 0.06f))
                            }
                        }
                    }
                    // Выезжающая полоса Reply / Edit
                    AnimatedVisibility(
                        visible = replyTarget != null || editingMessage != null,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        val isEditing = editingMessage != null
                        val barTitle = if (isEditing) "Редактирование" else "Ответ: ${replyTarget?.senderUsername.orEmpty()}"
                        val barPreview = if (isEditing) editingMessage?.text.orEmpty() else replyTarget?.previewText.orEmpty()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isEditing) Icons.Rounded.Edit else Icons.AutoMirrored.Rounded.Reply,
                                contentDescription = null,
                                tint = primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .width(2.5.dp)
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(primary)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(barTitle, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = primary, maxLines = 1)
                                Text(
                                    barPreview,
                                    fontSize = 12.sp,
                                    color = onSurface.copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = {
                                    replyTarget = null
                                    if (editingMessage != null) {
                                        editingMessage = null
                                        inputText = ""
                                    }
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Отмена", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    if (state.isGuest) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Войдите в аккаунт, чтобы отправлять сообщения",
                                fontSize = 13.sp,
                                color = onSurface.copy(alpha = 0.75f),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = onOpenLogin,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text("Войти", fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            IconButton(
                                onClick = { showAttachDialog = true },
                                enabled = state.uploadProgress == null && editingMessage == null
                            ) {
                                Icon(
                                    Icons.Rounded.AttachFile,
                                    contentDescription = "Прикрепить",
                                    tint = primary
                                )
                            }
                            OutlinedTextField(
                                value = inputText,
                                onValueChange = { next ->
                                    if (next.length <= 2000) {
                                        inputText = next
                                        if (next.isNotBlank() && editingMessage == null) {
                                            MessengerViewModel.notifyTyping(chatId)
                                        }
                                    }
                                },
                                placeholder = {
                                    Text(
                                        text = if (editingMessage != null) "Изменить сообщение..." else "Сообщение...",
                                        fontSize = 14.5.sp
                                    )
                                },
                                maxLines = 5,
                                shape = RoundedCornerShape(22.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = primary.copy(alpha = 0.65f),
                                    unfocusedBorderColor = onSurface.copy(alpha = 0.16f),
                                    focusedContainerColor = MaterialTheme.colorScheme.background.copy(alpha = if (useBgCover) 0.42f else 0.55f),
                                    unfocusedContainerColor = MaterialTheme.colorScheme.background.copy(alpha = if (useBgCover) 0.36f else 0.45f)
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(4.dp))
                            val canSend = inputText.trim().isNotEmpty()
                            IconButton(
                                onClick = {
                                    val clean = inputText.trim()
                                    if (clean.isEmpty()) return@IconButton
                                    val ed = editingMessage
                                    if (ed != null) {
                                        MessengerViewModel.editMessage(ed.id, chatId, clean)
                                        editingMessage = null
                                        inputText = ""
                                    } else {
                                        MessengerViewModel.sendTextMessage(
                                            chatId = chatId,
                                            text = clean,
                                            replyTo = replyTarget,
                                            titleText = titleTextValue,
                                            titleColor = titleHex
                                        )
                                        inputText = ""
                                        replyTarget = null
                                        scope.launch { listState.animateScrollToItem(0) }
                                    }
                                },
                                enabled = canSend
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(if (canSend) primary else onSurface.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (editingMessage != null) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.Send,
                                        contentDescription = "Отправить",
                                        tint = if (canSend) MaterialTheme.colorScheme.onPrimary else onSurface.copy(alpha = 0.4f),
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        // Контекстное меню сообщения по дизайну: реакции, карточка сообщения, действия и док-панель
        contextMenuMessage?.let { msg ->
            val isMine = msg.senderId == state.myUserId && !state.isGuest
            val isGlobalStaff = chat?.type == MessengerChatType.GLOBAL && (state.myRole == "owner" || state.myRole == "mod")
            val playableTracksInMsg = msg.tracks.filter { it.mediaUrl.isNotBlank() || it.mediaId.isNotBlank() }
            val extraActions = buildList {
                if (playableTracksInMsg.isNotEmpty()) {
                    val dlLabel = if (playableTracksInMsg.size > 1) {
                        "Скачать оригиналы (${playableTracksInMsg.size} шт.)"
                    } else {
                        "Скачать оригинал трека"
                    }
                    add(
                        MessageMenuAction(Icons.Rounded.Download, dlLabel) {
                            Toast.makeText(context, "Скачивание оригинала...", Toast.LENGTH_SHORT).show()
                            MessengerViewModel.downloadOriginalTracks(context, playableTracksInMsg) { saved, total ->
                                val txt = if (saved > 0) {
                                    if (total > 1) "Сохранено треков: $saved/$total (Music/BakaBacker)"
                                    else "Трек сохранён в Music/BakaBacker"
                                } else {
                                    "Не удалось скачать трек"
                                }
                                Toast.makeText(context, txt, Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
                msg.image?.let { img ->
                    val fullImgUrl = MessengerCodec.resolveMediaUrl(OnlineServerConfig.DEFAULT_SERVER_ADDRESS, img.mediaUrl)
                    if (fullImgUrl.isNotBlank()) {
                        add(
                            MessageMenuAction(Icons.Rounded.Download, "Сохранить фото в галерею") {
                                Toast.makeText(context, "Сохранение фото...", Toast.LENGTH_SHORT).show()
                                MessengerViewModel.saveOriginalPhotoToGallery(context, fullImgUrl) { ok ->
                                    Toast.makeText(
                                        context,
                                        if (ok) "Фото сохранено в Pictures/BakaBacker" else "Не удалось сохранить фото",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        )
                    }
                }
                if (isGlobalStaff && !isMine && msg.senderId > 1) {
                    add(
                        MessageMenuAction(Icons.Rounded.Block, "Замутить на 30 мин", isDanger = true) {
                            MessengerViewModel.muteUserInGlobal(msg.senderId, 30)
                            Toast.makeText(context, "Пользователь замучен на 30 мин", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
            MessageContextMenuOverlay(
                message = msg,
                isMine = isMine,
                canReact = !state.isGuest && msg.id > 0,
                canReply = !state.isGuest && msg.id > 0,
                canForward = !state.isGuest && msg.id > 0,
                canEdit = isMine && msg.id > 0 && msg.kind == MessengerMessageKind.TEXT,
                canDelete = !state.isGuest && msg.id > 0,
                extraActions = extraActions,
                onToggleReaction = { emoji ->
                    MessengerViewModel.toggleReaction(msg.id, chatId, emoji)
                    contextMenuMessage = null
                },
                onDismiss = { contextMenuMessage = null },
                onReply = {
                    editingMessage = null
                    replyTarget = msg
                    contextMenuMessage = null
                },
                onCopy = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("message", msg.text))
                    Toast.makeText(context, "Скопировано", Toast.LENGTH_SHORT).show()
                    contextMenuMessage = null
                },
                onForward = {
                    forwardMessagesTarget = listOf(msg)
                    contextMenuMessage = null
                },
                onEdit = {
                    replyTarget = null
                    editingMessage = msg
                    inputText = msg.text
                    contextMenuMessage = null
                },
                onDelete = {
                    contextMenuMessage = null
                    messagePendingDelete = msg
                }
            )
        }
    }
    // ==================== Диалоги и меню ====================
    // Способ удаления сообщения: «Удалить» в меню закрывает его и показывает выбор
    messagePendingDelete?.let { msg ->
        AlertDialog(
            onDismissRequest = { messagePendingDelete = null },
            title = { Text("Удалить сообщение?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    MenuActionRow(Icons.Rounded.DeleteOutline, "Удалить у себя", isDanger = true) {
                        MessengerViewModel.deleteMessage(msg.id, chatId, forEveryone = false)
                        messagePendingDelete = null
                    }
                    if (canDeleteMessageForEveryone(msg)) {
                        MenuActionRow(Icons.Rounded.DeleteOutline, "Удалить для всех", isDanger = true) {
                            MessengerViewModel.deleteMessage(msg.id, chatId, forEveryone = true)
                            messagePendingDelete = null
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { messagePendingDelete = null }) { Text("Отмена") }
            }
        )
    }
    // Диалог удаления выделенных сообщений
    if (showBulkDeleteDialog && selectedMessages.isNotEmpty()) {
        val count = selectedMessages.size
        val canDeleteAllForEveryone = selectedMessages.all { canDeleteMessageForEveryone(it) }
        AlertDialog(
            onDismissRequest = { showBulkDeleteDialog = false },
            title = {
                Text(
                    text = if (count == 1) "Удалить сообщение?" else "Удалить сообщения ($count)?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    MenuActionRow(Icons.Rounded.DeleteOutline, "Удалить у себя", isDanger = true) {
                        selectedMessages.forEach { m ->
                            MessengerViewModel.deleteMessage(m.id, chatId, forEveryone = false)
                        }
                        showBulkDeleteDialog = false
                        selectedMessageIds = emptySet()
                    }
                    if (canDeleteAllForEveryone) {
                        MenuActionRow(Icons.Rounded.DeleteOutline, "Удалить для всех", isDanger = true) {
                            selectedMessages.forEach { m ->
                                MessengerViewModel.deleteMessage(m.id, chatId, forEveryone = true)
                            }
                            showBulkDeleteDialog = false
                            selectedMessageIds = emptySet()
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBulkDeleteDialog = false }) { Text("Отмена") }
            }
        )
    }
    // Пикер чата для пересылки (одного или нескольких выделенных сообщений)
    if (forwardMessagesTarget.isNotEmpty()) {
        val batch = forwardMessagesTarget
        AlertDialog(
            onDismissRequest = { forwardMessagesTarget = emptyList() },
            title = {
                Text(
                    text = if (batch.size > 1) "Переслать (${batch.size}) в чат" else "Переслать в чат",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                    items(state.chats, key = { it.id }) { targetChat ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    batch.forEach { orig ->
                                        MessengerViewModel.forwardMessage(targetChat.id, orig)
                                    }
                                    forwardMessagesTarget = emptyList()
                                    selectedMessageIds = emptySet()
                                    Toast.makeText(
                                        context,
                                        if (batch.size > 1) "Переслано (${batch.size}) в «${targetChat.title}»"
                                        else "Переслано в «${targetChat.title}»",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MessengerAvatar(
                                title = targetChat.title,
                                avatarUrl = targetChat.avatarUrl,
                                avatarColorHex = targetChat.avatarColor,
                                chatType = targetChat.type,
                                sizeDp = 36.dp
                            )
                            Text(targetChat.title, fontWeight = FontWeight.Medium, fontSize = 14.5.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { forwardMessagesTarget = emptyList() }) { Text("Отмена") }
            }
        )
    }
    // Меню прикреплений (текущий трек, до 5 треков FLAC/MP3, фото, инвайт в игру)
    if (showAttachDialog) {
        AlertDialog(
            onDismissRequest = { showAttachDialog = false },
            title = { Text("Прикрепить", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (currentTrack != null) {
                        MenuActionRow(Icons.Rounded.MusicNote, "Текущий трек: ${currentTrack.title}") {
                            showAttachDialog = false
                            MessengerViewModel.sendCurrentTrackCard(
                                chatId = chatId,
                                track = currentTrack,
                                caption = inputText,
                                replyTo = replyTarget,
                                titleText = titleTextValue,
                                titleColor = titleHex
                            )
                            inputText = ""
                            replyTarget = null
                        }
                    }
                    MenuActionRow(Icons.Rounded.LibraryMusic, "Скинуть треки для прослушивания (до 5 шт.)") {
                        showAttachDialog = false
                        showTrackBatchPicker = true
                    }
                    MenuActionRow(Icons.Rounded.Image, "Фото из галереи (оригинал без сжатия)") {
                        showAttachDialog = false
                        photoPicker.launch("image/*")
                    }
                    MenuActionRow(Icons.Rounded.SportsEsports, "Пригласить в онлайн-игру") {
                        showAttachDialog = false
                        showGameInviteDialog = true
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAttachDialog = false }) { Text("Закрыть") }
            }
        )
    }
    // Выбор до 5 локальных треков для отправки и прослушивания
    if (showTrackBatchPicker) {
        TrackBatchPickerDialog(
            tracks = localLibraryTracks,
            onDismiss = { showTrackBatchPicker = false },
            onSend = { chosen ->
                showTrackBatchPicker = false
                MessengerViewModel.sendPlayableTracks(
                    chatId = chatId,
                    tracks = chosen,
                    caption = inputText,
                    replyTo = replyTarget,
                    titleText = titleTextValue,
                    titleColor = titleHex
                )
                inputText = ""
                replyTarget = null
            }
        )
    }
    // Инвайт в онлайн-игру
    if (showGameInviteDialog) {
        GameInviteCreatorDialog(
            onDismiss = { showGameInviteDialog = false },
            onSend = { gameCode, gameTitle, roomCode ->
                showGameInviteDialog = false
                MessengerViewModel.sendGameInvite(
                    chatId = chatId,
                    gameCode = gameCode,
                    gameTitle = gameTitle,
                    roomCode = roomCode,
                    titleText = titleTextValue,
                    titleColor = titleHex
                )
            }
        )
    }
    // Лист профиля / участников группы
    if (showChatInfoSheet && chat != null) {
        ChatInfoSheetDialog(
            chat = chat,
            members = state.activeChatMembers,
            myUserId = state.myUserId,
            searchResults = state.searchResults,
            onDismiss = { showChatInfoSheet = false },
            onStartDirect = { uid ->
                showChatInfoSheet = false
                MessengerViewModel.startDirectChat(uid)
            },
            onPreviewAvatar = { preview ->
                avatarPreview = preview
            },
            onRenameGroup = { newTitle ->
                MessengerViewModel.updateGroup(chat.id, "rename", title = newTitle)
            },
            onAddMember = { uid ->
                MessengerViewModel.updateGroup(chat.id, "add_member", targetUserId = uid)
            },
            onRemoveMember = { uid ->
                MessengerViewModel.updateGroup(chat.id, "remove_member", targetUserId = uid)
            },
            onLeaveGroup = {
                showChatInfoSheet = false
                MessengerViewModel.updateGroup(chat.id, "leave")
            }
        )
    }
    // Полноэкранный просмотр фото с быстрой полосой реакций внизу
    fullscreenPhotoState?.let { (photoMsgId, url) ->
        val livePhotoMsg = messages.firstOrNull { it.id == photoMsgId }
        Dialog(
            onDismissRequest = { fullscreenPhotoState = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.95f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { fullscreenPhotoState = null },
                contentAlignment = Alignment.Center
            ) {
                val fullscreenImageRequest = remember(context, url) {
                    ImageRequest.Builder(context).data(url).crossfade(180).build()
                }
                AsyncImage(
                    model = fullscreenImageRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(12.dp)
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            Toast.makeText(context, "Сохранение оригинала...", Toast.LENGTH_SHORT).show()
                            MessengerViewModel.saveOriginalPhotoToGallery(context, url) { ok ->
                                Toast.makeText(
                                    context,
                                    if (ok) "Фото сохранено в Pictures/BakaBacker" else "Не удалось сохранить фото",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = "Сохранить в галерею", tint = Color.White)
                    }
                    IconButton(onClick = { fullscreenPhotoState = null }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть", tint = Color.White)
                    }
                }
                if (!state.isGuest && livePhotoMsg != null && livePhotoMsg.id > 0) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (livePhotoMsg.text.isNotBlank()) {
                            Surface(
                                color = Color.Black.copy(alpha = 0.62f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = livePhotoMsg.text,
                                    color = Color.White.copy(alpha = 0.94f),
                                    fontSize = 13.5.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                        Surface(
                            color = Color.Black.copy(alpha = 0.72f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.18f)),
                            modifier = Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {}
                        ) {
                            Row(
                                modifier = Modifier
                                    .widthIn(max = 360.dp)
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MessengerLogic.QUICK_REACTIONS.forEach { emoji ->
                                    val existing = livePhotoMsg.reactions.firstOrNull { it.emoji == emoji }
                                    val reacted = existing?.reactedByMe == true
                                    val rCount = existing?.count ?: 0
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(if (reacted) primary.copy(alpha = 0.42f) else Color.Transparent)
                                            .border(
                                                width = if (reacted) 1.dp else 0.dp,
                                                color = if (reacted) primary.copy(alpha = 0.85f) else Color.Transparent,
                                                shape = RoundedCornerShape(50)
                                            )
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                MessengerViewModel.toggleReaction(livePhotoMsg.id, chatId, emoji)
                                            }
                                            .padding(horizontal = if (rCount > 0) 8.dp else 7.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        MessengerReactionIcon(emoji = emoji, size = 21.dp)
                                        if (rCount > 0) {
                                            Text(
                                                text = "$rCount",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    // Полноэкранный просмотр аватарки пользователя
    avatarPreview?.let { preview ->
        val canDm = !state.isGuest &&
            preview.userId > 0 &&
            preview.userId != state.myUserId &&
            !(chat?.type == MessengerChatType.DIRECT && chat.peerUserId == preview.userId)
        FullscreenAvatarViewerDialog(
            preview = preview,
            canMessage = canDm,
            onWriteDirect = if (canDm) {
                {
                    showChatInfoSheet = false
                    MessengerViewModel.startDirectChat(preview.userId)
                }
            } else null,
            onDismiss = { avatarPreview = null }
        )
    }
}
@Composable
private fun SwipeToReplyBubbleContainer(
    enabled: Boolean,
    isHighlighted: Boolean,
    isSelected: Boolean = false,
    onReply: () -> Unit,
    content: @Composable () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val thresholdPx = remember(density) { with(density) { 58.dp.toPx() } }
    val maxPullPx = remember(density) { with(density) { 78.dp.toPx() } }
    val offsetX = remember { Animatable(0f) }
    var triggered by remember { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primary
    val highlightBg by animateColorAsState(
        targetValue = when {
            isSelected -> primary.copy(alpha = 0.18f)
            isHighlighted -> primary.copy(alpha = 0.18f)
            else -> Color.Transparent
        },
        animationSpec = tween(160),
        label = "messageRowHighlight"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(highlightBg)
            .then(
                if (enabled) {
                    Modifier.pointerInput(enabled) {
                        detectHorizontalDragGestures(
                            onDragStart = { triggered = false },
                            onDragEnd = {
                                if (triggered) onReply()
                                scope.launch {
                                    offsetX.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium))
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    offsetX.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium))
                                }
                            },
                            onHorizontalDrag = { _, dragAmount ->
                                val next = (offsetX.value + dragAmount).coerceIn(-maxPullPx, 0f)
                                scope.launch { offsetX.snapTo(next) }
                                if (!triggered && next <= -thresholdPx) {
                                    triggered = true
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        )
                    }
                } else {
                    Modifier
                }
            )
    ) {
        // Иконка ответа справа (появляется при свайпе влево — строго через graphicsLayer)
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp)
                .size(30.dp)
                .graphicsLayer {
                    val progress = (-offsetX.value / thresholdPx).coerceIn(0f, 1f)
                    alpha = progress
                    scaleX = 0.6f + 0.4f * progress
                    scaleY = 0.6f + 0.4f * progress
                }
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.Reply,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
        // Сам пузырь смещается исключительно в draw-phase через graphicsLayer
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = offsetX.value }
        ) {
            content()
        }
    }
}
private fun telegramBubbleShape(
    isMine: Boolean,
    isFirstInGroup: Boolean,
    hasTail: Boolean,
    tailWidthPx: Float,
    bigRadiusPx: Float,
    smallRadiusPx: Float
): Shape {
    if (!hasTail) {
        return if (isMine) {
            RoundedCornerShape(
                topStart = bigRadiusPx,
                bottomStart = bigRadiusPx,
                topEnd = if (isFirstInGroup) bigRadiusPx else smallRadiusPx,
                bottomEnd = smallRadiusPx
            )
        } else {
            RoundedCornerShape(
                topStart = if (isFirstInGroup) bigRadiusPx else smallRadiusPx,
                bottomStart = smallRadiusPx,
                topEnd = bigRadiusPx,
                bottomEnd = bigRadiusPx
            )
        }
    }
    return GenericShape { size, _ ->
        val w = size.width
        val h = size.height
        val tw = tailWidthPx.coerceAtMost(w * 0.18f)
        val bodyW = (w - tw).coerceAtLeast(1f)
        val rBig = bigRadiusPx.coerceAtMost(minOf(bodyW, h) * 0.48f)
        val rTopInner = (if (isFirstInGroup) bigRadiusPx else smallRadiusPx).coerceAtMost(minOf(bodyW, h) * 0.48f)
        val tailH = (tw * 2.2f).coerceAtMost(h * 0.55f)
        if (!isMine) {
            // Входящий пузырь: тело от tw..w, хвостик в левом нижнем углу (0, h)
            moveTo(tw + rTopInner, 0f)
            lineTo(w - rBig, 0f)
            arcTo(Rect(w - 2f * rBig, 0f, w, 2f * rBig), -90f, 90f, false)
            lineTo(w, h - rBig)
            arcTo(Rect(w - 2f * rBig, h - 2f * rBig, w, h), 0f, 90f, false)
            lineTo(0f, h)
            cubicTo(
                tw * 0.62f, h,
                tw, h - tailH * 0.34f,
                tw, h - tailH
            )
            lineTo(tw, rTopInner)
            arcTo(Rect(tw, 0f, tw + 2f * rTopInner, 2f * rTopInner), 180f, 90f, false)
            close()
        } else {
            // Исходящий пузырь: тело от 0..(w - tw), хвостик в правом нижнем углу (w, h)
            val rEdge = w - tw
            moveTo(rBig, 0f)
            lineTo(rEdge - rTopInner, 0f)
            arcTo(Rect(rEdge - 2f * rTopInner, 0f, rEdge, 2f * rTopInner), -90f, 90f, false)
            lineTo(rEdge, h - tailH)
            cubicTo(
                rEdge, h - tailH * 0.34f,
                w - tw * 0.62f, h,
                w, h
            )
            lineTo(rBig, h)
            arcTo(Rect(0f, h - 2f * rBig, 2f * rBig, h), 90f, 90f, false)
            lineTo(0f, rBig)
            arcTo(Rect(0f, 0f, 2f * rBig, 2f * rBig), 180f, 90f, false)
            close()
        }
    }
}
@Composable
private fun MessageMetaStamp(
    message: MessengerMessage,
    isMine: Boolean,
    textColor: Color,
    checkColor: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (message.editedAt > 0L) {
            Text(
                text = "изм.",
                fontSize = 10.sp,
                lineHeight = 11.sp,
                fontStyle = FontStyle.Italic,
                color = textColor
            )
        }
        Text(
            text = MessengerLogic.formatMessageTime(message.createdAt),
            style = TextStyle(fontSize = 10.5.sp, lineHeight = 11.sp, fontFeatureSettings = "tnum"),
            color = textColor
        )
        if (isMine) {
            when (message.sendStatus) {
                MessageSendStatus.SENDING -> Icon(
                    Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(12.dp)
                )
                MessageSendStatus.SENT -> Icon(
                    Icons.Rounded.Done,
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(13.5.dp)
                )
                MessageSendStatus.READ -> Icon(
                    Icons.Rounded.DoneAll,
                    contentDescription = null,
                    tint = checkColor,
                    modifier = Modifier.size(14.5.dp)
                )
                MessageSendStatus.FAILED -> Icon(
                    Icons.Rounded.ErrorOutline,
                    contentDescription = "Повторить",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(13.5.dp)
                )
            }
        }
    }
}
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun TelegramMessageBubble(
    message: MessengerMessage,
    // Максимальная ширина пузыря (на телефоне — те же 290 dp, что и раньше)
    bubbleMaxWidth: Dp = 290.dp,
    isMine: Boolean,
    myUsername: String,
    showSenderMeta: Boolean,
    groupPos: MessageGroupPosition,
    useBgCover: Boolean,
    isDarkBg: Boolean,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    currentTrack: AudioTrack?,
    isPlaying: Boolean,
    currentPositionMs: Long,
    currentDurationMs: Long,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onTapBubble: () -> Unit,
    onLongPressBubble: () -> Unit,
    onClickReplyQuote: (Int) -> Unit,
    onClickMention: (String) -> Unit,
    onToggleReaction: (String) -> Unit,
    onClickPhoto: (String) -> Unit,
    onClickSenderAvatar: () -> Unit = {},
    onPlayTracks: (List<MessengerTrackItem>, Int) -> Unit,
    onClickGameInvite: (MessengerGameInvite) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val primary = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val mentionsMe = remember(message.text, myUsername, isMine) {
        !isMine && myUsername.isNotBlank() && MessengerLogic.containsMentionOf(message.text, myUsername)
    }
    val isFirstInGroup = groupPos == MessageGroupPosition.SINGLE || groupPos == MessageGroupPosition.FIRST
    val isLastInGroup = groupPos == MessageGroupPosition.SINGLE || groupPos == MessageGroupPosition.LAST
    val topPad = if (isFirstInGroup) 4.dp else 1.dp
    val bottomPad = if (isLastInGroup) 2.5.dp else 0.5.dp
    val tailWidthDp = 5.dp
    val bubbleShape = remember(isMine, isFirstInGroup, isLastInGroup, density) {
        with(density) {
            telegramBubbleShape(
                isMine = isMine,
                isFirstInGroup = isFirstInGroup,
                hasTail = isLastInGroup,
                tailWidthPx = tailWidthDp.toPx(),
                bigRadiusPx = 15.dp.toPx(),
                smallRadiusPx = 4.5.dp.toPx()
            )
        }
    }
    val bubbleBg = when {
        isMine -> {
            val base = lerp(surface, primary, if (isDarkBg) 0.34f else 0.20f)
            base.copy(alpha = if (useBgCover) 0.86f else 1f)
        }
        mentionsMe -> {
            val base = lerp(surface, primary, if (isDarkBg) 0.22f else 0.14f)
            base.copy(alpha = if (useBgCover) 0.90f else 0.98f)
        }
        else -> {
            val base = if (isDarkBg) lerp(surface, Color.White, 0.05f) else surface
            base.copy(alpha = if (useBgCover) 0.84f else 0.98f)
        }
    }
    val bubbleBorder = when {
        mentionsMe -> BorderStroke(1.2.dp, primary.copy(alpha = 0.72f))
        useBgCover -> BorderStroke(0.5.dp, onSurface.copy(alpha = 0.12f))
        else -> null
    }
    val hasReply = message.replyToId > 0 && (message.replyUsername.isNotBlank() || message.replyPreview.isNotBlank())
    val hasImage = message.image != null
    val hasTracks = message.tracks.isNotEmpty()
    val hasGameInvite = message.gameInvite != null
    val hasReactions = message.reactions.isNotEmpty()
    val hasText = message.text.isNotBlank()
    // Чистое фото без текста, треков, инвайта и реакций — накладываем время прямо в угол картинки!
    val isCompactPhotoOnly = hasImage && !hasText && !hasTracks && !hasGameInvite && !hasReactions &&
        !(showSenderMeta && isFirstInGroup) && message.forwardedFromUsername.isBlank() && !hasReply
    // Время в одну строку с текстом, если есть текст и нет реакций
    val inlineMetaInText = hasText && !hasReactions
    val tailSideOuterOffsetStart = if (!isMine && !isLastInGroup) tailWidthDp else 0.dp
    val tailSideOuterOffsetEnd = if (isMine && !isLastInGroup) tailWidthDp else 0.dp
    val innerStartPad = (if (isCompactPhotoOnly) 2.dp else 9.dp) + (if (!isMine && isLastInGroup) tailWidthDp else 0.dp)
    val innerEndPad = (if (isCompactPhotoOnly) 2.dp else 9.dp) + (if (isMine && isLastInGroup) tailWidthDp else 0.dp)
    val innerTopPad = if (isCompactPhotoOnly) 2.dp else 5.dp
    val innerBottomPad = if (isCompactPhotoOnly) 2.dp else 5.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTapBubble,
                onLongClick = onLongPressBubble
            )
            .padding(top = topPad, bottom = bottomPad),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedVisibility(
            visible = isSelectionMode,
            enter = fadeIn(tween(140)) + expandHorizontally(tween(160)),
            exit = fadeOut(tween(120)) + shrinkHorizontally(tween(150))
        ) {
            Box(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(21.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) primary else Color.Transparent)
                    .border(
                        width = if (isSelected) 0.dp else 1.5.dp,
                        color = if (isSelected) Color.Transparent else onSurface.copy(alpha = 0.45f),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Bottom
        ) {
            if (showSenderMeta) {
                if (isLastInGroup) {
                    MessengerAvatar(
                        title = message.senderUsername,
                        avatarUrl = message.senderAvatarUrl,
                        avatarColorHex = message.senderAvatarColor,
                        sizeDp = 30.dp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = {
                                    if (isSelectionMode) onTapBubble() else onClickSenderAvatar()
                                },
                                onLongClick = onLongPressBubble
                            )
                    )
                } else {
                    Spacer(Modifier.width(30.dp))
                }
                Spacer(Modifier.width(3.dp))
            }
            Box(
                modifier = Modifier
                    .padding(start = tailSideOuterOffsetStart, end = tailSideOuterOffsetEnd)
                    .widthIn(max = bubbleMaxWidth)
            ) {
            Surface(
                color = bubbleBg,
                contentColor = onSurface,
                shape = bubbleShape,
                border = bubbleBorder,
                modifier = Modifier
                    .clip(bubbleShape)
                    .combinedClickable(onClick = onTapBubble, onLongClick = onLongPressBubble)
            ) {
                Column(
                    modifier = Modifier
                        .width(IntrinsicSize.Max)
                        .padding(
                            start = innerStartPad,
                            end = innerEndPad,
                            top = innerTopPad,
                            bottom = innerBottomPad
                        )
                ) {
                    // Имя автора и титул (как в Telegram: ник слева, плашка титула справа)
                    if (showSenderMeta && isFirstInGroup) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f, fill = false),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = message.senderUsername,
                                    fontSize = 12.5.sp,
                                    lineHeight = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = parseHexColorSafe(message.senderAvatarColor, primary),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (message.senderRole == "owner" || message.senderRole == "mod") {
                                    Icon(
                                        Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = if (message.senderRole == "owner") Color(0xFFF59E0B) else primary,
                                        modifier = Modifier.size(12.5.dp)
                                    )
                                }
                            }
                            if (message.titleText.isNotBlank()) {
                                Spacer(Modifier.width(8.dp))
                                val tCol = parseHexColorSafe(message.titleColor, primary)
                                Text(
                                    text = message.titleText,
                                    fontSize = 10.sp,
                                    lineHeight = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = tCol,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(tCol.copy(alpha = 0.16f))
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                    }
                    // Переслано от...
                    if (message.forwardedFromUsername.isNotBlank()) {
                        Text(
                            text = "Переслано от ${message.forwardedFromUsername}",
                            fontSize = 11.sp,
                            lineHeight = 13.sp,
                            fontStyle = FontStyle.Italic,
                            color = primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                    }
                    // Компактный блок цитаты (Reply) — не раздувает короткие пузыри и тянется ровно по ширине контента!
                    if (hasReply) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(primary.copy(alpha = 0.14f))
                                .combinedClickable(
                                    onClick = {
                                        if (isSelectionMode) onTapBubble() else onClickReplyQuote(message.replyToId)
                                    },
                                    onLongClick = onLongPressBubble
                                )
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(2.5.dp)
                                    .height(25.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(primary)
                            )
                            Spacer(Modifier.width(6.dp))
                            Column {
                                Text(
                                    text = message.replyUsername.ifBlank { "Сообщение" },
                                    fontSize = 11.5.sp,
                                    lineHeight = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = message.replyPreview,
                                    fontSize = 11.5.sp,
                                    lineHeight = 13.5.sp,
                                    color = onSurface.copy(alpha = 0.80f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                    }
                    // Фото-вложение (с наложенным временем в правом нижнем углу, если без текста)
                    message.image?.let { img ->
                        val fullUrl = remember(img.mediaUrl) {
                            MessengerCodec.resolveMediaUrl(OnlineServerConfig.DEFAULT_SERVER_ADDRESS, img.mediaUrl)
                        }
                        val ratio = if (img.width > 0 && img.height > 0) {
                            (img.width.toFloat() / img.height.toFloat()).coerceIn(0.65f, 1.85f)
                        } else {
                            1.25f
                        }
                        val photoWidth = if (ratio < 0.85f) 216.dp else 256.dp
                        val overlayTimeOnPhoto = !hasText && !hasTracks && !hasGameInvite && !hasReactions
                        Box(
                            modifier = Modifier
                                .width(photoWidth)
                                .aspectRatio(ratio)
                                .clip(RoundedCornerShape(if (isCompactPhotoOnly) 13.dp else 10.dp))
                                .combinedClickable(
                                    onClick = {
                                        if (isSelectionMode) onTapBubble() else onClickPhoto(fullUrl)
                                    },
                                    onLongClick = onLongPressBubble
                                )
                        ) {
                            val photoRequest = remember(context, fullUrl) {
                                ImageRequest.Builder(context).data(fullUrl).crossfade(180).build()
                            }
                            AsyncImage(
                                model = photoRequest,
                                contentDescription = "Фото",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (overlayTimeOnPhoto) {
                                MessageMetaStamp(
                                    message = message,
                                    isMine = isMine,
                                    textColor = Color.White.copy(alpha = 0.94f),
                                    checkColor = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(6.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.Black.copy(alpha = 0.54f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (hasText || hasTracks || hasGameInvite || hasReactions) {
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                    // Карточки треков (1 или до 5 проигрываемых FLAC/MP3 треков)
                    if (hasTracks) {
                        Column(
                            modifier = Modifier.width(256.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            message.tracks.forEachIndexed { idx, track ->
                                TrackAttachmentCard(
                                    cacheKey = "${message.stableKey}:$idx",
                                    track = track,
                                    isSelectionMode = isSelectionMode,
                                    currentTrack = currentTrack,
                                    isPlaying = isPlaying,
                                    currentPositionMs = currentPositionMs,
                                    currentDurationMs = currentDurationMs,
                                    onPlay = { onPlayTracks(message.tracks, idx) },
                                    onTogglePlayPause = onTogglePlayPause,
                                    onSeekTo = onSeekTo,
                                    onSelectToggle = onTapBubble,
                                    onLongPress = onLongPressBubble
                                )
                            }
                        }
                        if (hasText) Spacer(Modifier.height(4.dp))
                    }
                    // Карточка инвайта в онлайн-игру
                    message.gameInvite?.let { invite ->
                        Surface(
                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, primary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .width(244.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .combinedClickable(
                                    onClick = {
                                        if (isSelectionMode) onTapBubble() else onClickGameInvite(invite)
                                    },
                                    onLongClick = onLongPressBubble
                                )
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(primary.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.SportsEsports, null, tint = primary, modifier = Modifier.size(20.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = invite.gameTitle,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = onSurface
                                    )
                                    Text(
                                        text = if (invite.roomCode.isNotBlank()) "Комната #${invite.roomCode} • Зайти" else "Нажмите, чтобы открыть",
                                        fontSize = 11.sp,
                                        color = primary
                                    )
                                }
                            }
                        }
                        if (hasText) Spacer(Modifier.height(4.dp))
                    }
                    // Основной текст сообщения — с инлайн-временем на той же строке (как в Telegram!)
                    if (hasText) {
                        val mentionRanges = remember(message.text) { MessengerLogic.findMentionRanges(message.text) }
                        val metaReserveSp = remember(isMine, message.editedAt) {
                            var sp = 40f
                            if (isMine) sp += 20f
                            if (message.editedAt > 0L) sp += 26f
                            sp.sp
                        }
                        val annotated = remember(message.text, primary, myUsername, inlineMetaInText, isSelectionMode) {
                            buildAnnotatedString {
                                var cursor = 0
                                for ((range, uname) in mentionRanges) {
                                    if (range.first > cursor) {
                                        append(message.text.substring(cursor, range.first))
                                    }
                                    val isMyMention = myUsername.isNotBlank() && uname.equals(myUsername, ignoreCase = true)
                                    val style = SpanStyle(
                                        color = primary,
                                        fontWeight = FontWeight.Bold,
                                        background = if (isMyMention) primary.copy(alpha = 0.22f) else Color.Transparent
                                    )
                                    if (isSelectionMode) {
                                        withStyle(style) {
                                            append(message.text.substring(range.first, range.last + 1))
                                        }
                                    } else {
                                        withLink(
                                            LinkAnnotation.Clickable(
                                                tag = "mention_$uname",
                                                styles = TextLinkStyles(style = style)
                                            ) {
                                                onClickMention(uname)
                                            }
                                        ) {
                                            append(message.text.substring(range.first, range.last + 1))
                                        }
                                    }
                                    cursor = range.last + 1
                                }
                                if (cursor < message.text.length) {
                                    append(message.text.substring(cursor))
                                }
                                if (inlineMetaInText) {
                                    appendInlineContent("meta_spacer", " ")
                                }
                            }
                        }
                        val inlineContentMap = remember(metaReserveSp) {
                            mapOf(
                                "meta_spacer" to InlineTextContent(
                                    Placeholder(
                                        width = metaReserveSp,
                                        height = 12.sp,
                                        placeholderVerticalAlign = PlaceholderVerticalAlign.TextBottom
                                    )
                                ) {}
                            )
                        }
                        if (inlineMetaInText) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = annotated,
                                    inlineContent = inlineContentMap,
                                    fontSize = 14.5.sp,
                                    lineHeight = 18.5.sp,
                                    color = onSurface
                                )
                                MessageMetaStamp(
                                    message = message,
                                    isMine = isMine,
                                    textColor = onSurface.copy(alpha = 0.56f),
                                    checkColor = primary,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(bottom = 1.dp)
                                )
                            }
                        } else {
                            Text(
                                text = annotated,
                                fontSize = 14.5.sp,
                                lineHeight = 18.5.sp,
                                color = onSurface
                            )
                        }
                    }
                    // Реакции + время в одной компактной нижней строке (как на скрине Telegram!)
                    if (hasReactions) {
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            FlowRow(
                                modifier = Modifier.weight(1f, fill = false),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                message.reactions.forEach { r ->
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(
                                                if (r.reactedByMe) primary.copy(alpha = 0.30f)
                                                else onSurface.copy(alpha = 0.11f)
                                            )
                                            .border(
                                                width = if (r.reactedByMe) 0.8.dp else 0.dp,
                                                color = if (r.reactedByMe) primary.copy(alpha = 0.65f) else Color.Transparent,
                                                shape = RoundedCornerShape(50)
                                            )
                                            .combinedClickable(
                                                onClick = {
                                                    if (isSelectionMode) onTapBubble() else onToggleReaction(r.emoji)
                                                },
                                                onLongClick = onLongPressBubble
                                            )
                                            .padding(horizontal = 6.dp, vertical = 1.5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        MessengerReactionIcon(emoji = r.emoji, size = 15.dp)
                                        Text(
                                            text = "${r.count}",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (r.reactedByMe) primary else onSurface.copy(alpha = 0.82f)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            MessageMetaStamp(
                                message = message,
                                isMine = isMine,
                                textColor = onSurface.copy(alpha = 0.56f),
                                checkColor = primary,
                                modifier = Modifier.padding(bottom = 2.dp)
                            )
                        }
                    } else if (!inlineMetaInText && !(hasImage && !hasTracks && !hasGameInvite)) {
                        // Для сообщений только с треками / инвайтом без текста и реакций
                        MessageMetaStamp(
                            message = message,
                            isMine = isMine,
                            textColor = onSurface.copy(alpha = 0.56f),
                            checkColor = primary,
                            modifier = Modifier
                                .align(Alignment.End)
                                .padding(top = 3.dp)
                        )
                    }
                }
            }
        }
        }
    }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackAttachmentCard(
    cacheKey: String,
    track: MessengerTrackItem,
    isSelectionMode: Boolean = false,
    currentTrack: AudioTrack?,
    isPlaying: Boolean,
    currentPositionMs: Long,
    currentDurationMs: Long,
    onPlay: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSelectToggle: () -> Unit = {},
    onLongPress: () -> Unit = {}
) {
    val context = LocalContext.current
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val artBmp = remember(cacheKey, track.artB64) {
        MessengerArtBitmapCache.decode(cacheKey, track.artB64)
    }
    val resolvedArtUrl = remember(track.artMediaUrl, track.artMediaId) {
        val raw = track.artMediaUrl.ifBlank {
            if (track.artMediaId.isNotBlank()) "/api/media/${track.artMediaId}" else ""
        }
        if (raw.isNotBlank()) MessengerCodec.resolveMediaUrl(OnlineServerConfig.DEFAULT_SERVER_ADDRESS, raw) else ""
    }
    val resolvedAudioUrl = remember(track.mediaUrl, track.mediaId) {
        val raw = track.mediaUrl.ifBlank {
            if (track.mediaId.isNotBlank()) "/api/media/${track.mediaId}" else ""
        }
        if (raw.isNotBlank()) MessengerCodec.resolveMediaUrl(OnlineServerConfig.DEFAULT_SERVER_ADDRESS, raw) else ""
    }
    val isPlayableStream = resolvedAudioUrl.isNotBlank()
    val isThisTrackCurrent = currentTrack != null && (
        (resolvedAudioUrl.isNotBlank() && currentTrack.uri.toString() == resolvedAudioUrl) ||
            (currentTrack.title.equals(track.title, ignoreCase = true) &&
                (track.artist.isBlank() || currentTrack.artist.equals(track.artist, ignoreCase = true)))
    )
    val effectiveDurationMs = remember(isThisTrackCurrent, currentDurationMs, track.durationMs) {
        when {
            isThisTrackCurrent && currentDurationMs > 0L -> currentDurationMs
            track.durationMs > 0L -> track.durationMs
            else -> 0L
        }
    }
    var isScrubbing by remember(cacheKey, isThisTrackCurrent) { mutableStateOf(false) }
    var scrubFraction by remember(cacheKey, isThisTrackCurrent) { mutableFloatStateOf(0f) }
    val progressFraction = if (isScrubbing) {
        scrubFraction
    } else if (isThisTrackCurrent && effectiveDurationMs > 0L) {
        (currentPositionMs.toFloat() / effectiveDurationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Surface(
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.52f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (isThisTrackCurrent) 1.2.dp else 0.8.dp,
            color = if (isThisTrackCurrent) primary.copy(alpha = 0.65f) else onSurface.copy(alpha = 0.12f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = {
                    if (isSelectionMode) onSelectToggle()
                    else if (isThisTrackCurrent) onTogglePlayPause()
                    else onPlay()
                },
                onLongClick = onLongPress
            )
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Квадратная оригинальная обложка + кнопка Play / Pause поверх
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(primary.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    val hasCover = resolvedArtUrl.isNotBlank() || artBmp != null
                    if (resolvedArtUrl.isNotBlank()) {
                        val trackCoverRequest = remember(context, resolvedArtUrl) {
                            ImageRequest.Builder(context).data(resolvedArtUrl).crossfade(140).build()
                        }
                        AsyncImage(
                            model = trackCoverRequest,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (artBmp != null) {
                        Image(
                            bitmap = artBmp,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    val iconVector = when {
                        isThisTrackCurrent && isPlaying -> Icons.Rounded.Pause
                        isThisTrackCurrent || isPlayableStream || hasCover -> Icons.Rounded.PlayArrow
                        else -> Icons.Rounded.MusicNote
                    }
                    if (hasCover) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = if (isThisTrackCurrent) 0.42f else 0.28f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = iconVector,
                                contentDescription = if (isThisTrackCurrent && isPlaying) "Пауза" else "Слушать",
                                tint = Color.White,
                                modifier = Modifier.size(25.dp)
                            )
                        }
                    } else {
                        Icon(
                            imageVector = iconVector,
                            contentDescription = if (isThisTrackCurrent && isPlaying) "Пауза" else "Слушать",
                            tint = primary,
                            modifier = Modifier.size(25.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = if (isThisTrackCurrent) primary else onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subLine = buildList {
                        if (track.artist.isNotBlank()) add(track.artist)
                        if (track.album.isNotBlank() && !track.album.equals("<unknown>", ignoreCase = true)) add(track.album)
                    }.joinToString(" • ")
                    if (subLine.isNotBlank()) {
                        Text(
                            text = subLine,
                            fontSize = 11.5.sp,
                            color = onSurface.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val metaParts = buildList {
                        if (track.format.isNotBlank()) add(track.format)
                        if (track.sizeBytes > 0L) add(MessengerLogic.formatBytes(track.sizeBytes))
                        if (track.durationMs > 0L && !isThisTrackCurrent) add(MessengerLogic.formatDuration(track.durationMs))
                        if (isPlayableStream && isEmpty()) add("Аудио")
                    }
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts.joinToString(" • "),
                            fontSize = 10.5.sp,
                            color = primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            // Встроенная полоса перемотки, когда этот трек сейчас активен в плеере
            if (isThisTrackCurrent && effectiveDurationMs > 0L) {
                Spacer(Modifier.height(4.dp))
                Slider(
                    value = progressFraction,
                    onValueChange = { frac ->
                        isScrubbing = true
                        scrubFraction = frac.coerceIn(0f, 1f)
                    },
                    onValueChangeFinished = {
                        val targetMs = (scrubFraction * effectiveDurationMs).toLong().coerceIn(0L, effectiveDurationMs)
                        onSeekTo(targetMs)
                        isScrubbing = false
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = primary,
                        activeTrackColor = primary,
                        inactiveTrackColor = onSurface.copy(alpha = 0.22f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                )
                val shownPosMs = if (isScrubbing) {
                    (scrubFraction * effectiveDurationMs).toLong()
                } else {
                    currentPositionMs.coerceIn(0L, effectiveDurationMs)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = MessengerLogic.formatDuration(shownPosMs),
                        style = TextStyle(fontSize = 10.sp, fontFeatureSettings = "tnum"),
                        color = onSurface.copy(alpha = 0.68f)
                    )
                    Text(
                        text = MessengerLogic.formatDuration(effectiveDurationMs),
                        style = TextStyle(fontSize = 10.sp, fontFeatureSettings = "tnum"),
                        color = onSurface.copy(alpha = 0.68f)
                    )
                }
            }
        }
    }
}
/** Действие в контекстном меню сообщения. */
private data class MessageMenuAction(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val label: String,
    val isDanger: Boolean = false,
    val onClick: () -> Unit
)
/**
 * Контекстное меню сообщения по дизайну (в стиле Telegram): затемнение с закрытием по тапу,
 * полоса быстрых реакций, карточка выбранного сообщения, карточка действий и нижняя
 * док-панель «Удалить • Копировать • Изменить».
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MessageContextMenuOverlay(
    message: MessengerMessage,
    isMine: Boolean,
    canReact: Boolean,
    canReply: Boolean,
    canForward: Boolean,
    canEdit: Boolean,
    canDelete: Boolean,
    extraActions: List<MessageMenuAction>,
    onToggleReaction: (String) -> Unit,
    onDismiss: () -> Unit,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onForward: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val secondary = MaterialTheme.colorScheme.secondary
    val error = MaterialTheme.colorScheme.error
    val containerLow = MaterialTheme.colorScheme.surfaceContainerLow
    val containerHigh = MaterialTheme.colorScheme.surfaceContainerHigh
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val menuShape = RoundedCornerShape(12.dp)
    val tetoCrimson = Color(0xFFE63956)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(20f)
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.70f))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. Плавающая полоса быстрых реакций (прокрутка + разворачивание всей сетки 4×4)
            if (canReact) {
                var reactionsExpanded by remember { mutableStateOf(false) }
                val barShape = RoundedCornerShape(if (reactionsExpanded) 18.dp else 50.dp)
                Column(
                    modifier = Modifier
                        .widthIn(max = if (reactionsExpanded) 320.dp else 336.dp)
                        .clip(barShape)
                        .background(containerHigh)
                        .border(1.dp, outlineVariant.copy(alpha = 0.35f), barShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (!reactionsExpanded) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MessengerLogic.QUICK_REACTIONS.forEach { emoji ->
                                    val reacted = message.reactions.any { it.emoji == emoji && it.reactedByMe }
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(if (reacted) primary.copy(alpha = 0.24f) else Color.Transparent)
                                            .clickable { onToggleReaction(emoji) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        MessengerReactionIcon(emoji = emoji, size = 21.dp)
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(onSurface.copy(alpha = 0.08f))
                                    .clickable { reactionsExpanded = true },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Все реакции",
                                    tint = onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 6.dp, end = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Реакции",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = onSurfaceVariant
                            )
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(onSurface.copy(alpha = 0.08f))
                                    .clickable { reactionsExpanded = false },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = "Свернуть реакции",
                                    tint = onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        FlowRow(
                            maxItemsInEachRow = 8,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            MessengerLogic.QUICK_REACTIONS.forEach { emoji ->
                                val reacted = message.reactions.any { it.emoji == emoji && it.reactedByMe }
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(if (reacted) primary.copy(alpha = 0.24f) else Color.Transparent)
                                        .clickable { onToggleReaction(emoji) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    MessengerReactionIcon(emoji = emoji, size = 21.dp)
                                }
                            }
                        }
                    }
                }
            }
            // 2. Выбранное сообщение как пузырь: цитата с каймой цвета Тето, текст, время и галочки
            val bubbleShape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomEnd = 4.dp, bottomStart = 8.dp)
            Column(
                modifier = Modifier
                    .widthIn(max = 340.dp)
                    .clip(bubbleShape)
                    .background(containerHigh)
                    .border(1.dp, primary.copy(alpha = 0.45f), bubbleShape)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (message.replyPreview.isNotBlank() || message.replyUsername.isNotBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .drawBehind {
                                // левая кайма цвета Тето у цитаты
                                drawRect(tetoCrimson, size = Size(2.dp.toPx(), size.height))
                            }
                            .padding(start = 8.dp)
                    ) {
                        Text(
                            text = message.replyUsername.ifBlank { "Ответ" },
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = message.replyPreview,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = message.previewText.ifBlank { message.text },
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = onSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = MessengerLogic.formatMessageTime(message.createdAt),
                            style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                            color = onSurfaceVariant
                        )
                        if (isMine) {
                            val read = message.sendStatus == MessageSendStatus.READ
                            val sent = message.sendStatus == MessageSendStatus.SENT
                            Icon(
                                imageVector = if (read) Icons.Rounded.DoneAll else Icons.Rounded.Done,
                                contentDescription = if (read) "Прочитано" else "Доставлено",
                                tint = if (read) secondary else onSurfaceVariant.copy(alpha = if (sent) 1f else 0.5f),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
            // 3. Карточка действий и 4. док-панель
            Column(modifier = Modifier.width(264.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(menuShape)
                        .background(containerLow)
                        .border(1.dp, outlineVariant.copy(alpha = 0.30f), menuShape)
                        .padding(vertical = 4.dp)
                ) {
                    if (canReply) {
                        MessageMenuActionRow(Icons.AutoMirrored.Rounded.Reply, "Ответить", onReply)
                    }
                    if (canForward) {
                        MessageMenuActionRow(Icons.AutoMirrored.Rounded.Forward, "Переслать", onForward)
                    }
                    extraActions.forEach { action ->
                        MessageMenuActionRow(action.icon, action.label, action.isDanger, action.onClick)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(menuShape)
                        .background(containerLow)
                        .border(1.dp, outlineVariant.copy(alpha = 0.30f), menuShape)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MessageDockButton(
                        icon = Icons.Rounded.DeleteOutline,
                        label = "Удалить",
                        tint = error,
                        enabled = canDelete,
                        onClick = onDelete,
                        modifier = Modifier.weight(1f)
                    )
                    MessageDockButton(
                        icon = Icons.Rounded.ContentCopy,
                        label = "Копировать",
                        tint = onSurface,
                        enabled = message.text.isNotBlank(),
                        onClick = onCopy,
                        modifier = Modifier.weight(1f)
                    )
                    MessageDockButton(
                        icon = Icons.Rounded.Edit,
                        label = "Изменить",
                        tint = onSurface,
                        enabled = canEdit,
                        onClick = onEdit,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
/** Строка действия в карточке меню: иконка и подпись, во всю ширину. */
@Composable
private fun MessageMenuActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    MessageMenuActionRow(icon, label, isDanger = false, onClick)
}
@Composable
private fun MessageMenuActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isDanger: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (isDanger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            color = if (isDanger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
/** Кнопка нижней док-панели меню: иконка 22 dp, высота 40 dp, недоступная — приглушена. */
@Composable
private fun MessageDockButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) tint else tint.copy(alpha = 0.38f),
            modifier = Modifier.size(22.dp)
        )
    }
}
@Composable
private fun MenuActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isDanger: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (isDanger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val textColor = if (isDanger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(label, fontSize = 14.sp, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
@Composable
private fun TrackBatchPickerDialog(
    tracks: List<AudioTrack>,
    onDismiss: () -> Unit,
    onSend: (List<AudioTrack>) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val selected = remember { mutableStateListOf<AudioTrack>() }
    val localOnly = remember(tracks) { tracks.filter { it.source == TrackSource.LOCAL } }
    val filtered = remember(localOnly, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) localOnly.take(80)
        else localOnly.filter {
            it.title.lowercase().contains(q) || it.artist.lowercase().contains(q)
        }.take(80)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Отправить треки (${selected.size}/${MessengerLogic.MAX_AUDIO_BATCH_SIZE})", fontWeight = FontWeight.Bold)
                Text(
                    "До 5 треков за раз (FLAC/MP3 до 100 МБ)",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Поиск по медиатеке...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                if (localOnly.isEmpty()) {
                    Text("На устройстве не найдено локальных аудиофайлов", fontSize = 13.sp)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                        items(filtered, key = { it.id }) { t ->
                            val isChecked = selected.any { it.id == t.id }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        if (isChecked) {
                                            selected.removeAll { it.id == t.id }
                                        } else if (selected.size < MessengerLogic.MAX_AUDIO_BATCH_SIZE) {
                                            selected.add(t)
                                        }
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = {
                                        if (isChecked) {
                                            selected.removeAll { it.id == t.id }
                                        } else if (selected.size < MessengerLogic.MAX_AUDIO_BATCH_SIZE) {
                                            selected.add(t)
                                        }
                                    }
                                )
                                Icon(Icons.Rounded.AudioFile, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(t.title, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${t.artist} • ${MessengerLogic.formatDuration(t.durationMs)}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSend(selected.toList()) },
                enabled = selected.isNotEmpty()
            ) {
                Text("Отправить (${selected.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}
@Composable
private fun GameInviteCreatorDialog(
    onDismiss: () -> Unit,
    onSend: (String, String, String) -> Unit
) {
    val games = remember {
        listOf(
            "DURAK" to "Дурак",
            "CHESS" to "Шахматы",
            "CHECKERS" to "Шашки",
            "BATTLESHIP" to "Морской бой"
        )
    }
    var selectedGame by remember { mutableStateOf(games.first()) }
    var roomCode by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Пригласить в игру", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                games.forEach { pair ->
                    val sel = pair.first == selectedGame.first
                    Surface(
                        color = if (sel) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedGame = pair }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.SportsEsports, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(pair.second, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
                OutlinedTextField(
                    value = roomCode,
                    onValueChange = { if (it.length <= 12) roomCode = it },
                    label = { Text("Код комнаты (необязательно)") },
                    placeholder = { Text("Например: 4821") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSend(selectedGame.first, selectedGame.second, roomCode) }) {
                Text("Отправить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}
@Composable
private fun ChatInfoSheetDialog(
    chat: MessengerChatSummary,
    members: List<MessengerUser>,
    myUserId: Int,
    searchResults: List<MessengerUser>,
    onDismiss: () -> Unit,
    onStartDirect: (Int) -> Unit,
    onPreviewAvatar: (AvatarPreviewData) -> Unit = {},
    onRenameGroup: (String) -> Unit,
    onAddMember: (Int) -> Unit,
    onRemoveMember: (Int) -> Unit,
    onLeaveGroup: () -> Unit
) {
    var renameText by remember(chat.title) { mutableStateOf(chat.title) }
    var showAddMember by remember { mutableStateOf(false) }
    var addQuery by remember { mutableStateOf("") }
    val isGroupOwner = chat.type == MessengerChatType.GROUP && chat.myRole == "owner"
    LaunchedEffect(showAddMember, addQuery) {
        if (showAddMember) MessengerViewModel.searchUsers(addQuery)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MessengerAvatar(
                    title = chat.title,
                    avatarUrl = chat.avatarUrl,
                    avatarColorHex = chat.avatarColor,
                    chatType = chat.type,
                    sizeDp = 44.dp,
                    online = chat.type == MessengerChatType.DIRECT && chat.peerOnline,
                    modifier = if (chat.type == MessengerChatType.DIRECT || (chat.type == MessengerChatType.GROUP && chat.avatarUrl.isNotBlank())) {
                        Modifier
                            .clip(CircleShape)
                            .clickable {
                                onPreviewAvatar(
                                    AvatarPreviewData(
                                        title = chat.title,
                                        avatarUrl = chat.avatarUrl,
                                        avatarColorHex = chat.avatarColor,
                                        userId = if (chat.type == MessengerChatType.DIRECT) chat.peerUserId else 0,
                                        subtitle = if (chat.type == MessengerChatType.DIRECT) {
                                            if (chat.peerOnline) "в сети" else MessengerLogic.formatLastSeen(chat.peerLastSeenAt)
                                        } else ""
                                    )
                                )
                            }
                    } else {
                        Modifier
                    }
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(chat.title, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (chat.type == MessengerChatType.DIRECT) {
                        Text(
                            if (chat.peerOnline) "в сети" else MessengerLogic.formatLastSeen(chat.peerLastSeenAt),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else if (chat.type == MessengerChatType.GROUP) {
                        Text("${chat.memberCount} участников", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                    }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (chat.type == MessengerChatType.DIRECT && chat.peerBio.isNotBlank()) {
                    Text(chat.peerBio, fontSize = 13.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f))
                }
                if (isGroupOwner) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = renameText,
                            onValueChange = { if (it.length <= 48) renameText = it },
                            label = { Text("Название группы") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        IconButton(
                            onClick = { if (renameText.isNotBlank()) onRenameGroup(renameText) }
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = "Переименовать", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    OutlinedButton(
                        onClick = { showAddMember = !showAddMember },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.PersonAdd, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (showAddMember) "Скрыть поиск" else "Добавить участника")
                    }
                    if (showAddMember) {
                        OutlinedTextField(
                            value = addQuery,
                            onValueChange = { addQuery = it },
                            placeholder = { Text("Ник пользователя...") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        )
                        val existingIds = members.mapTo(HashSet()) { it.id }
                        LazyColumn(modifier = Modifier.heightIn(max = 130.dp)) {
                            items(searchResults.filter { it.id !in existingIds }, key = { it.id }) { u ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onAddMember(u.id)
                                            showAddMember = false
                                        }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    MessengerAvatar(
                                        title = u.username,
                                        avatarUrl = u.avatarUrl,
                                        avatarColorHex = u.avatarColor,
                                        sizeDp = 30.dp,
                                        online = u.online,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable {
                                                onPreviewAvatar(
                                                    AvatarPreviewData(
                                                        title = u.username,
                                                        avatarUrl = u.avatarUrl,
                                                        avatarColorHex = u.avatarColor,
                                                        userId = u.id,
                                                        subtitle = if (u.online) "в сети" else MessengerLogic.formatLastSeen(u.lastSeenAt)
                                                    )
                                                )
                                            }
                                    )
                                    Text(u.username, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                                    Icon(Icons.Rounded.PersonAdd, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
                if (chat.type == MessengerChatType.GROUP || chat.type == MessengerChatType.GLOBAL) {
                    Text(
                        text = if (chat.type == MessengerChatType.GROUP) "Участники" else "Недавние участники",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 200.dp)) {
                        items(members, key = { it.id }) { m ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = m.id != myUserId) { onStartDirect(m.id) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MessengerAvatar(
                                    title = m.username,
                                    avatarUrl = m.avatarUrl,
                                    avatarColorHex = m.avatarColor,
                                    sizeDp = 32.dp,
                                    online = m.online,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            onPreviewAvatar(
                                                AvatarPreviewData(
                                                    title = m.username,
                                                    avatarUrl = m.avatarUrl,
                                                    avatarColorHex = m.avatarColor,
                                                    userId = m.id,
                                                    subtitle = if (m.online) "в сети" else MessengerLogic.formatLastSeen(m.lastSeenAt)
                                                )
                                            )
                                        }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(m.username, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Text(
                                        text = if (m.role == "owner") "создатель" else if (m.online) "в сети" else MessengerLogic.formatLastSeen(m.lastSeenAt),
                                        fontSize = 11.sp,
                                        color = if (m.online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )
                                }
                                if (isGroupOwner && m.id != myUserId) {
                                    IconButton(
                                        onClick = { onRemoveMember(m.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Rounded.PersonRemove, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                if (chat.type == MessengerChatType.GROUP) {
                    OutlinedButton(
                        onClick = onLeaveGroup,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ExitToApp, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Покинуть группу", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть") }
        }
    )
}