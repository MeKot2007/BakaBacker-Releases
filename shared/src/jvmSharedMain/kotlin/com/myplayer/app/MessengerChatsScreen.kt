package com.myplayer.app

import com.myplayer.app.shared.R
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest

fun parseHexColorSafe(hex: String, fallback: Color = Color(0xFF39C5BB)): Color {
    val clean = hex.trim().removePrefix("#")
    if (clean.length != 6 && clean.length != 8) return fallback
    return runCatching {
        val raw = clean.toLong(16)
        if (clean.length == 6) Color((0xFF000000L or raw).toInt()) else Color(raw.toInt())
    }.getOrDefault(fallback)
}

@Composable
fun MessengerAvatar(
    title: String,
    avatarUrl: String,
    avatarColorHex: String,
    chatType: MessengerChatType = MessengerChatType.DIRECT,
    sizeDp: Dp = 48.dp,
    online: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val baseColor = remember(avatarColorHex, chatType) {
        when (chatType) {
            MessengerChatType.SAVED -> Color(0xFF3B82F6)
            MessengerChatType.GLOBAL -> Color(0xFFE63956)
            else -> parseHexColorSafe(avatarColorHex, Color(0xFF39C5BB))
        }
    }
    val resolvedUrl = remember(avatarUrl) {
        MessengerCodec.resolveMediaUrl(OnlineServerConfig.DEFAULT_SERVER_ADDRESS, avatarUrl)
    }

    // Точка онлайна лежит в углу контейнера и выходит за круг аватара, поэтому clip/click
    // из modifier применяются только к кругу. Раньше клип стоял на контейнере и срезал точку.
    Box(modifier = Modifier.size(sizeDp)) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            baseColor,
                            baseColor.copy(
                                red = (baseColor.red * 0.72f).coerceIn(0f, 1f),
                                green = (baseColor.green * 0.72f).coerceIn(0f, 1f),
                                blue = (baseColor.blue * 0.72f).coerceIn(0f, 1f)
                            )
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            when {
                chatType == MessengerChatType.SAVED -> {
                    Icon(
                        Icons.Rounded.Bookmark,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(sizeDp * 0.48f)
                    )
                }
                chatType == MessengerChatType.GLOBAL -> {
                    Icon(
                        Icons.Rounded.Forum,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(sizeDp * 0.48f)
                    )
                }
                resolvedUrl.isNotBlank() -> {
                    // Смена статуса и новые сообщения не должны сбрасывать уже загруженный аватар.
                    val sidePx = with(LocalDensity.current) { sizeDp.roundToPx().coerceAtLeast(1) }
                    val request = remember(context, resolvedUrl, sidePx) {
                        ImageRequest.Builder(context)
                            .data(resolvedUrl)
                            .size(sidePx)
                            .crossfade(180)
                            .build()
                    }
                    AsyncImage(
                        model = request,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                chatType == MessengerChatType.GROUP -> {
                    Icon(
                        Icons.Rounded.Groups,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(sizeDp * 0.50f)
                    )
                }
                else -> {
                    val initials = title.trim().split(" ")
                        .filter { it.isNotBlank() }
                        .take(2)
                        .joinToString("") { it.first().uppercase() }
                        .ifBlank { "?" }
                    Text(
                        text = initials,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = (sizeDp.value * 0.36f).sp,
                        maxLines = 1
                    )
                }
            }
        }

        if (online) {
            // Индикатор онлайна: 14 dp с двухпиксельной каймой цвета фона (как в дизайне списка чатов)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size((sizeDp * 0.29f).coerceAtLeast(10.dp))
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.background)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(MessengerOnlineColor)
            )
        }
    }
}

/** Цвет индикатора и статуса «в сети». */
val MessengerOnlineColor = Color(0xFF22C55E)

data class AvatarPreviewData(
    val title: String,
    val avatarUrl: String,
    val avatarColorHex: String,
    val userId: Int = 0,
    val subtitle: String = ""
)

@Composable
fun FullscreenAvatarViewerDialog(
    preview: AvatarPreviewData,
    canMessage: Boolean = false,
    onWriteDirect: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val primary = MaterialTheme.colorScheme.primary
    val resolvedUrl = remember(preview.avatarUrl) {
        MessengerCodec.resolveMediaUrl(OnlineServerConfig.DEFAULT_SERVER_ADDRESS, preview.avatarUrl)
    }
    var scale by remember(resolvedUrl) { mutableFloatStateOf(1f) }
    var offset by remember(resolvedUrl) { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.96f))
                .pointerInput(resolvedUrl) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (resolvedUrl.isNotBlank()) {
                                if (scale > 1.05f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.4f
                                }
                            }
                        },
                        onTap = {
                            if (scale <= 1.05f) onDismiss()
                            else {
                                scale = 1f
                                offset = Offset.Zero
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            if (resolvedUrl.isNotBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(resolvedUrl)
                        .crossfade(180)
                        .build(),
                    contentDescription = preview.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(resolvedUrl) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 4f)
                                scale = nextScale
                                offset = if (nextScale > 1.01f) {
                                    val maxOffset = (nextScale - 1f) * 420f
                                    Offset(
                                        (offset.x + pan.x).coerceIn(-maxOffset, maxOffset),
                                        (offset.y + pan.y).coerceIn(-maxOffset, maxOffset)
                                    )
                                } else {
                                    Offset.Zero
                                }
                            }
                        }
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                        .padding(16.dp)
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    MessengerAvatar(
                        title = preview.title,
                        avatarUrl = "",
                        avatarColorHex = preview.avatarColorHex,
                        sizeDp = 210.dp
                    )
                    Text(
                        text = "Аватар не установлен",
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 13.5.sp
                    )
                }
            }

            // Верхняя панель: имя пользователя + скачать + закрыть
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = preview.title,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (preview.subtitle.isNotBlank()) {
                        Text(
                            text = preview.subtitle,
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (resolvedUrl.isNotBlank()) {
                    IconButton(
                        onClick = {
                            Toast.makeText(context, "Сохранение аватара...", Toast.LENGTH_SHORT).show()
                            MessengerViewModel.saveOriginalPhotoToGallery(context, resolvedUrl) { ok ->
                                Toast.makeText(
                                    context,
                                    if (ok) "Аватар сохранён в Pictures/BakaBacker" else "Не удалось сохранить аватар",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = "Сохранить в галерею", tint = Color.White)
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Закрыть", tint = Color.White)
                }
            }

            // Кнопка быстрого перехода в ЛС внизу (если открыта чужая аватарка)
            if (canMessage && onWriteDirect != null) {
                Surface(
                    color = primary.copy(alpha = 0.90f),
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 22.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            onDismiss()
                            onWriteDirect()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Forum, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Написать в ЛС", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

/**
 * Бесшовный Telegram-стиль паттерн фона мессенджера (тайл 240×240dp из Stitch:
 * ноты, геймпад, наушники, эквалайзер, звезда, игральная карта, винил и волна).
 * Подстраивается под любую тему и отображается, когда выключена фоновая обложка.
 */
@Composable
fun MessengerChatWallpaperPattern(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val tilePx = 220.dp.toPx()
        val s = tilePx / 240f
        val stroke = Stroke(width = 2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val cols = (size.width / tilePx).toInt() + 2
        val rows = (size.height / tilePx).toInt() + 2

        val noteStem = Path().apply {
            moveTo(38f * s, 56f * s)
            lineTo(38f * s, 26f * s)
            lineTo(60f * s, 21f * s)
            lineTo(60f * s, 51f * s)
        }
        val sparklePath = Path().apply {
            moveTo(36f * s, 140f * s)
            lineTo(39f * s, 148f * s)
            lineTo(47f * s, 151f * s)
            lineTo(39f * s, 154f * s)
            lineTo(36f * s, 162f * s)
            lineTo(33f * s, 154f * s)
            lineTo(25f * s, 151f * s)
            lineTo(33f * s, 148f * s)
            close()
        }
        val diamondPath = Path().apply {
            moveTo(144f * s, 156f * s)
            lineTo(147f * s, 161f * s)
            lineTo(144f * s, 166f * s)
            lineTo(141f * s, 161f * s)
            close()
        }
        val wavePath = Path().apply {
            moveTo(174f * s, 202f * s)
            cubicTo(180f * s, 192f * s, 186f * s, 212f * s, 192f * s, 202f * s)
            cubicTo(198f * s, 192f * s, 204f * s, 212f * s, 210f * s, 202f * s)
        }

        for (r in 0 until rows) {
            val rowOffsetX = if (r % 2 == 1) -tilePx * 0.35f else 0f
            for (c in 0 until cols) {
                translate(left = c * tilePx + rowOffsetX, top = r * tilePx) {
                    // Восьмая нота
                    drawPath(noteStem, color = tint, style = stroke)
                    drawCircle(tint, radius = 6f * s, center = Offset(32f * s, 56f * s), style = stroke)
                    drawCircle(tint, radius = 6f * s, center = Offset(54f * s, 51f * s), style = stroke)

                    // Геймпад
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(128f * s, 24f * s),
                        size = Size(44f * s, 26f * s),
                        cornerRadius = CornerRadius(13f * s, 13f * s),
                        style = stroke
                    )
                    drawLine(tint, Offset(140f * s, 37f * s), Offset(148f * s, 37f * s), strokeWidth = 2f * s, cap = StrokeCap.Round)
                    drawLine(tint, Offset(144f * s, 33f * s), Offset(144f * s, 41f * s), strokeWidth = 2f * s, cap = StrokeCap.Round)
                    drawCircle(tint, radius = 1.8f * s, center = Offset(160f * s, 34f * s))
                    drawCircle(tint, radius = 1.8f * s, center = Offset(164f * s, 40f * s))

                    // Наушники
                    drawArc(
                        color = tint,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(198f * s, 84f * s),
                        size = Size(36f * s, 36f * s),
                        style = stroke
                    )
                    drawRoundRect(tint, Offset(194f * s, 106f * s), Size(8f * s, 14f * s), CornerRadius(4f * s, 4f * s), style = stroke)
                    drawRoundRect(tint, Offset(230f * s, 106f * s), Size(8f * s, 14f * s), CornerRadius(4f * s, 4f * s), style = stroke)

                    // Эквалайзер
                    drawLine(tint, Offset(88f * s, 118f * s), Offset(88f * s, 104f * s), strokeWidth = 2f * s, cap = StrokeCap.Round)
                    drawLine(tint, Offset(96f * s, 118f * s), Offset(96f * s, 94f * s), strokeWidth = 2f * s, cap = StrokeCap.Round)
                    drawLine(tint, Offset(104f * s, 118f * s), Offset(104f * s, 108f * s), strokeWidth = 2f * s, cap = StrokeCap.Round)
                    drawLine(tint, Offset(112f * s, 118f * s), Offset(112f * s, 100f * s), strokeWidth = 2f * s, cap = StrokeCap.Round)

                    // Звезда 5★
                    drawPath(sparklePath, color = tint, style = stroke)

                    // Игральная карта (Дурак)
                    rotate(degrees = -10f, pivot = Offset(132f * s, 144f * s)) {
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(132f * s, 144f * s),
                            size = Size(24f * s, 34f * s),
                            cornerRadius = CornerRadius(4f * s, 4f * s),
                            style = stroke
                        )
                    }
                    drawPath(diamondPath, color = tint, style = stroke)

                    // Винил
                    drawCircle(tint, radius = 16f * s, center = Offset(56f * s, 204f * s), style = stroke)
                    drawCircle(tint, radius = 4f * s, center = Offset(56f * s, 204f * s), style = stroke)

                    // Звуковая волна
                    drawPath(wavePath, color = tint, style = stroke)
                }
            }
        }
    }
}

/**
 * Корневой экран мессенджера BakaBacker (открывается по кнопке «Чат» из кнопки Тето).
 * Переключается между списком чатов и открытым диалогом с плавной Telegram-анимацией.
 */
@Composable
fun MessengerRootScreen(
    currentTrack: AudioTrack?,
    isPlaying: Boolean,
    currentPositionMs: Long = 0L,
    currentDurationMs: Long = 0L,
    localLibraryTracks: List<AudioTrack>,
    backgroundCoverEnabled: Boolean,
    gachaState: GachaState,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekTo: (Long) -> Unit = {},
    onPlayMessengerTracks: (List<MessengerTrackItem>, Int) -> Unit,
    onPlayMetadataTrack: (String, String) -> Unit,
    onOpenGameFromInvite: (gameCode: String, roomCode: String) -> Unit,
    onOpenPassport: () -> Unit = {},
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val state by MessengerViewModel.state.collectAsState()
    var showAccountDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        MessengerViewModel.ensureStarted(context)
        MessengerViewModel.refreshChats(silent = false)
    }

    // При изменении авторизации (вход/выход) автоматически пересинхронизируем мессенджер
    val auth = GlobalLeaderboardManager.authState
    LaunchedEffect(auth.isLoggedIn, auth.token) {
        MessengerViewModel.ensureStarted(context)
    }

    BackHandler(enabled = state.activeChatId != null) {
        MessengerViewModel.closeActiveChat()
    }

    val useBgCover = backgroundCoverEnabled && currentTrack?.albumArtUri != null
    val isDarkBg = MaterialTheme.colorScheme.background.luminance() < 0.5f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (useBgCover) {
            CrispTrackBackgroundCover(
                artUri = currentTrack?.albumArtUri,
                veilBaseColor = if (isDarkBg) Color(0xFF0A0D12) else MaterialTheme.colorScheme.background,
                centerAlpha = if (isDarkBg) 0.56f else 0.72f,
                edgeAlpha = if (isDarkBg) 0.78f else 0.88f,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            MessengerChatWallpaperPattern(
                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = if (isDarkBg) 0.085f else 0.065f),
                modifier = Modifier.fillMaxSize()
            )
        }

        val adaptive = LocalAdaptiveLayout.current
        if (adaptive.widthClass == AdaptiveWidthClass.EXPANDED) {
            // Двухпанельный режим как в планшетном Telegram: список чатов слева,
            // активный диалог справа за разделителем
            // (statusBarsPadding обе панели применяют сами в своих шапках)
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .width(adaptive.chatListPaneWidth)
                        .fillMaxHeight()
                ) {
                    MessengerChatsScreen(
                        state = state,
                        useBgCover = useBgCover,
                        onOpenChat = { MessengerViewModel.openChat(it) },
                        onOpenLogin = { showAccountDialog = true },
                        onOpenPassport = onOpenPassport,
                        onClose = onClose
                    )
                }
                VerticalDivider(
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxHeight()
                )
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    val activeId = state.activeChatId
                    if (activeId == null) {
                        EmptyTwoPaneChatPlaceholder()
                    } else {
                        MessengerConversationScreen(
                            chatId = activeId,
                            state = state,
                            currentTrack = currentTrack,
                            isPlaying = isPlaying,
                            currentPositionMs = currentPositionMs,
                            currentDurationMs = currentDurationMs,
                            localLibraryTracks = localLibraryTracks,
                            useBgCover = useBgCover,
                            gachaState = gachaState,
                            onBack = { MessengerViewModel.closeActiveChat() },
                            showBackButton = false,
                            onOpenLogin = { showAccountDialog = true },
                            onTogglePlayPause = onTogglePlayPause,
                            onSeekTo = onSeekTo,
                            onPlayMessengerTracks = onPlayMessengerTracks,
                            onPlayMetadataTrack = onPlayMetadataTrack,
                            onOpenGameFromInvite = onOpenGameFromInvite
                        )
                    }
                }
            }
        } else {
        AnimatedContent(
            targetState = state.activeChatId,
            transitionSpec = {
                if (targetState != null) {
                    (slideInHorizontally(tween(240)) { it / 2 } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(tween(240)) { -it / 4 } + fadeOut(tween(160)))
                } else {
                    (slideInHorizontally(tween(240)) { -it / 3 } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(tween(240)) { it / 2 } + fadeOut(tween(160)))
                }
            },
            label = "messenger_nav"
        ) { activeId ->
            if (activeId == null) {
                MessengerChatsScreen(
                    state = state,
                    useBgCover = useBgCover,
                    onOpenChat = { MessengerViewModel.openChat(it) },
                    onOpenLogin = { showAccountDialog = true },
                    onOpenPassport = onOpenPassport,
                    onClose = onClose
                )
            } else {
                MessengerConversationScreen(
                    chatId = activeId,
                    state = state,
                    currentTrack = currentTrack,
                    isPlaying = isPlaying,
                    currentPositionMs = currentPositionMs,
                    currentDurationMs = currentDurationMs,
                    localLibraryTracks = localLibraryTracks,
                    useBgCover = useBgCover,
                    gachaState = gachaState,
                    onBack = { MessengerViewModel.closeActiveChat() },
                    onOpenLogin = { showAccountDialog = true },
                    onTogglePlayPause = onTogglePlayPause,
                    onSeekTo = onSeekTo,
                    onPlayMessengerTracks = onPlayMessengerTracks,
                    onPlayMetadataTrack = onPlayMetadataTrack,
                    onOpenGameFromInvite = onOpenGameFromInvite
                )
            }
        }
        }
    }

    if (showAccountDialog) {
        BakaAccountDialog(
            allowFullManagement = true,
            onDismiss = { showAccountDialog = false },
            onAuthChanged = { MessengerViewModel.onAuthChanged(context) }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessengerChatsScreen(
    state: MessengerUiState,
    useBgCover: Boolean,
    onOpenChat: (Int) -> Unit,
    onOpenLogin: () -> Unit,
    onOpenPassport: () -> Unit = {},
    onClose: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surface

    var isSearchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var chatForMenu by remember { mutableStateOf<MessengerChatSummary?>(null) }
    var showNewChatSheet by remember { mutableStateOf(false) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showMyProfileDialog by remember { mutableStateOf(false) }
    var avatarPreview by remember { mutableStateOf<AvatarPreviewData?>(null) }
    var showNotifSettingsDialog by remember { mutableStateOf(false) }
    var selectedFolder by remember { mutableStateOf(ChatFolder.ALL) }
    val notifSettings by MessengerNotificationManager.settings.collectAsState()
    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LaunchedEffect(isSearchOpen, searchQuery) {
        if (isSearchOpen) {
            MessengerViewModel.searchUsers(searchQuery)
        }
    }

    val filteredChats = remember(state.chats, searchQuery, isSearchOpen, selectedFolder) {
        val q = searchQuery.trim().lowercase()
        val byFolder = selectedFolder.types?.let { types -> state.chats.filter { it.type in types } } ?: state.chats
        if (!isSearchOpen || q.isEmpty()) byFolder
        else byFolder.filter {
            it.title.lowercase().contains(q) || it.lastMessagePreview.lowercase().contains(q)
        }
    }

    val headerColor = if (useBgCover) surface.copy(alpha = 0.72f) else surface
    val cardBg = if (useBgCover) surface.copy(alpha = 0.62f) else surface.copy(alpha = 0.92f)

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Шапка списка чатов по дизайну: назад, «Чаты» + строка статуса, поиск, уведомления, аватар
            val unreadTotal = remember(state.chats) { state.chats.sumOf { it.unreadCount } }
            val connectionLabel = when (state.connectionState) {
                MessengerConnectionState.CONNECTING -> "соединение..."
                MessengerConnectionState.UPDATING -> "обновление..."
                MessengerConnectionState.OFFLINE -> "нет сети"
                MessengerConnectionState.CONNECTED -> "в сети"
            }
            Surface(
                color = headerColor,
                contentColor = onSurface,
                shadowElevation = if (useBgCover) 0.dp else 2.dp
            ) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = {
                            if (isSearchOpen) {
                                isSearchOpen = false
                                searchQuery = ""
                            } else {
                                onClose()
                            }
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад", tint = onSurface)
                        }

                        if (isSearchOpen) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Поиск чатов и ников...", fontSize = 14.sp) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 6.dp),
                                shape = RoundedCornerShape(24.dp),
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Очистить", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            )
                        } else {
                            Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                                Text(
                                    text = "Чаты",
                                    fontSize = 20.sp,
                                    lineHeight = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = onSurface,
                                    maxLines = 1
                                )
                                Text(
                                    // «14 непрочитанных • в сети»
                                    text = if (unreadTotal > 0) "${unreadLabel(unreadTotal)} • $connectionLabel" else connectionLabel,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = onSurface.copy(alpha = 0.62f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // В дизайне в шапке три действия: поиск, уведомления, аватар. Обновление списка
                            // остаётся в состоянии «нет сети» и выполняется автоматически при открытии мессенджера
                            IconButton(onClick = { isSearchOpen = true }) {
                                Icon(Icons.Rounded.Search, contentDescription = "Поиск", tint = onSurface)
                            }
                            IconButton(onClick = { showNotifSettingsDialog = true }) {
                                val notifOn = notifSettings.systemNotificationsEnabled || notifSettings.inAppBannersEnabled
                                Icon(
                                    imageVector = if (notifOn) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                                    contentDescription = "Настройки уведомлений",
                                    tint = if (notifOn) primary else onSurface.copy(alpha = 0.55f)
                                )
                            }
                            if (!state.isGuest) {
                                // Аватар профиля 36 dp с тонкой каймой акцентного цвета
                                MessengerAvatar(
                                    title = state.myUsername,
                                    avatarUrl = state.myProfile?.avatarUrl.orEmpty(),
                                    avatarColorHex = state.myProfile?.avatarColor ?: "#39C5BB",
                                    sizeDp = 36.dp,
                                    online = false,
                                    modifier = Modifier
                                        .border(1.dp, primary.copy(alpha = 0.5f), CircleShape)
                                        .clip(CircleShape)
                                        .clickable { showMyProfileDialog = true }
                                )
                            } else {
                                IconButton(onClick = onOpenLogin) {
                                    Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = "Войти", tint = primary)
                                }
                            }
                        }
                    }

                    // Папки-фильтры чатов
                    if (!isSearchOpen) {
                        ChatFolderTabs(
                            selected = selectedFolder,
                            onSelect = { selectedFolder = it },
                            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
                }
            }

            // Баннер ошибки / статуса (например, нет сети или старая версия сервера)
            state.errorBanner?.let { err ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(err, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = { MessengerViewModel.dismissError() },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Закрыть", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Баннер входа для гостей
            if (state.isGuest) {
                Surface(
                    color = primary.copy(alpha = if (useBgCover) 0.24f else 0.14f),
                    contentColor = onSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, primary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Гостевой режим",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = onSurface
                            )
                            Text(
                                text = "Войдите в аккаунт, чтобы писать, создавать ЛС и группы",
                                fontSize = 12.sp,
                                color = onSurface.copy(alpha = 0.78f)
                            )
                        }
                        Button(
                            onClick = onOpenLogin,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Войти", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }

            // Список по дизайну: боковые отступы 8 dp, зазор 4 dp между строками, без разделителей
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Пустой список чатов или сервер недоступен (чиби-арты Тето)
                if (filteredChats.isEmpty() && !isSearchOpen) {
                    item(key = "chats_empty_state") {
                        val isOffline = state.connectionState == MessengerConnectionState.OFFLINE && state.chats.isEmpty()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 28.dp, vertical = 52.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Image(
                                painter = painterResource(
                                    if (isOffline) R.drawable.art_teto_server_offline
                                    else R.drawable.art_teto_empty_chat
                                ),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(134.dp)
                            )
                            Text(
                                text = if (isOffline) "Сервер спит или нет сети" else "Пока нет чатов",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.5.sp,
                                color = onSurface
                            )
                            Text(
                                text = if (isOffline) "Проверьте интернет или обновите список" else "Нажмите на карандаш, чтобы написать другу",
                                fontSize = 12.5.sp,
                                color = onSurface.copy(alpha = 0.68f)
                            )
                            if (isOffline) {
                                OutlinedButton(
                                    onClick = { MessengerViewModel.refreshChats(silent = false) },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Обновить")
                                }
                            }
                        }
                    }
                }

                // Список чатов
                items(filteredChats, key = { "chat:${it.id}" }) { chat ->
                    val typingNames = state.typingByChat[chat.id].orEmpty().values.toList()
                    ChatListRow(
                        chat = chat,
                        myUserId = state.myUserId,
                        typingNames = typingNames,
                        rowBg = if (useBgCover) cardBg else Color.Transparent,
                        onClick = { onOpenChat(chat.id) },
                        onLongClick = { if (!state.isGuest) chatForMenu = chat },
                        onAvatarClick = if (chat.type == MessengerChatType.DIRECT && chat.avatarUrl.isNotBlank()) {
                            {
                                avatarPreview = AvatarPreviewData(
                                    title = chat.title,
                                    avatarUrl = chat.avatarUrl,
                                    avatarColorHex = chat.avatarColor,
                                    userId = chat.peerUserId,
                                    subtitle = if (chat.peerOnline) "в сети" else MessengerLogic.formatLastSeen(chat.peerLastSeenAt)
                                )
                            }
                        } else null
                    )
                }

                // Глобальный поиск пользователей по нику
                if (isSearchOpen) {
                    item(key = "users_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Пользователи BakaBacker",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = primary
                            )
                            if (state.isSearchingUsers) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            }
                        }
                    }

                    if (state.searchResults.isEmpty() && !state.isSearchingUsers) {
                        item(key = "users_empty") {
                            Text(
                                text = "Пользователи не найдены",
                                fontSize = 13.sp,
                                color = onSurface.copy(alpha = 0.6f),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    } else {
                        items(state.searchResults, key = { "user:${it.id}" }) { user ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (useBgCover) cardBg else Color.Transparent)
                                    .clickable {
                                        if (state.isGuest) {
                                            onOpenLogin()
                                        } else {
                                            isSearchOpen = false
                                            searchQuery = ""
                                            MessengerViewModel.startDirectChat(user.id)
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                MessengerAvatar(
                                    title = user.username,
                                    avatarUrl = user.avatarUrl,
                                    avatarColorHex = user.avatarColor,
                                    sizeDp = 44.dp,
                                    online = user.online,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            avatarPreview = AvatarPreviewData(
                                                title = user.username,
                                                avatarUrl = user.avatarUrl,
                                                avatarColorHex = user.avatarColor,
                                                userId = user.id,
                                                subtitle = if (user.online) "в сети" else MessengerLogic.formatLastSeen(user.lastSeenAt)
                                            )
                                        }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = user.username,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (user.online) "в сети" else if (user.bio.isNotBlank()) user.bio else MessengerLogic.formatLastSeen(user.lastSeenAt),
                                        fontSize = 12.sp,
                                        color = if (user.online) MessengerOnlineColor else onSurface.copy(alpha = 0.62f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // FAB «карандаш» внизу справа для нового ЛС или группы
        if (!state.isGuest && !isSearchOpen) {
            // Кнопка нового сообщения по дизайну: 56 dp, скругление 12 dp
            FloatingActionButton(
                onClick = { showNewChatSheet = true },
                containerColor = primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 24.dp)
            ) {
                Icon(Icons.Rounded.Edit, contentDescription = "Новый чат")
            }
        }
    }

    // Меню действий по долгому нажатию на чат
    chatForMenu?.let { chat ->
        AlertDialog(
            onDismissRequest = { chatForMenu = null },
            title = { Text(chat.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                MessengerViewModel.updateChatPrefs(chat.id, pinned = !chat.pinned)
                                chatForMenu = null
                            }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.PushPin, null, tint = primary)
                        Text(if (chat.pinned) "Открепить" else "Закрепить сверху")
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                MessengerViewModel.updateChatPrefs(chat.id, muted = !chat.muted)
                                chatForMenu = null
                            }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            if (chat.muted) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                            null,
                            tint = primary
                        )
                        Text(if (chat.muted) "Включить уведомления" else "Отключить уведомления")
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                MessengerViewModel.updateChatPrefs(chat.id, leaveOrClear = true)
                                chatForMenu = null
                            }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error)
                        Text(
                            text = when (chat.type) {
                                MessengerChatType.GROUP -> "Покинуть группу"
                                MessengerChatType.DIRECT -> "Удалить диалог"
                                else -> "Очистить историю у себя"
                            },
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { chatForMenu = null }) { Text("Закрыть") }
            }
        )
    }

    // Диалог нового чата (ЛС или Группа)
    if (showNewChatSheet) {
        NewChatPickerDialog(
            state = state,
            onDismiss = { showNewChatSheet = false },
            onSelectUser = { uid ->
                showNewChatSheet = false
                MessengerViewModel.startDirectChat(uid)
            },
            onPreviewAvatar = { user ->
                avatarPreview = AvatarPreviewData(
                    title = user.username,
                    avatarUrl = user.avatarUrl,
                    avatarColorHex = user.avatarColor,
                    userId = user.id,
                    subtitle = if (user.online) "в сети" else MessengerLogic.formatLastSeen(user.lastSeenAt)
                )
            },
            onCreateGroup = {
                showNewChatSheet = false
                showCreateGroupDialog = true
            }
        )
    }

    if (showCreateGroupDialog) {
        CreateGroupDialog(
            state = state,
            onDismiss = { showCreateGroupDialog = false },
            onCreate = { title, ids ->
                showCreateGroupDialog = false
                MessengerViewModel.createGroupChat(title, ids)
            }
        )
    }

    if (showMyProfileDialog) {
        MyProfileEditorDialog(
            state = state,
            onOpenAccountSettings = {
                showMyProfileDialog = false
                onOpenLogin()
            },
            onOpenPassport = {
                showMyProfileDialog = false
                onOpenPassport()
            },
            onDismiss = { showMyProfileDialog = false }
        )
    }

    if (showNotifSettingsDialog) {
        MessengerNotificationSettingsDialog(
            onRequestSystemPermission = {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onDismiss = { showNotifSettingsDialog = false }
        )
    }

    avatarPreview?.let { preview ->
        val canDm = !state.isGuest && preview.userId > 0 && preview.userId != state.myUserId
        FullscreenAvatarViewerDialog(
            preview = preview,
            canMessage = canDm,
            onWriteDirect = if (canDm) {
                {
                    showNewChatSheet = false
                    isSearchOpen = false
                    searchQuery = ""
                    MessengerViewModel.startDirectChat(preview.userId)
                }
            } else null,
            onDismiss = { avatarPreview = null }
        )
    }
}

/** Папки-фильтры над списком чатов (как в дизайне: «Все», «Общий чат», «ЛС», «Группы», «Избранное»). */
private enum class ChatFolder(val title: String, val types: Set<MessengerChatType>?) {
    ALL("Все", null),
    GENERAL("Общий чат", setOf(MessengerChatType.GLOBAL)),
    DIRECT("ЛС", setOf(MessengerChatType.DIRECT)),
    GROUPS("Группы", setOf(MessengerChatType.GROUP)),
    SAVED("Избранное", setOf(MessengerChatType.SAVED)),
}

@Composable
private fun ChatFolderTabs(
    selected: ChatFolder,
    onSelect: (ChatFolder) -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        ChatFolder.entries.forEach { folder ->
            val isSelected = folder == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (isSelected) primary else Color.Transparent)
                    .clickable { onSelect(folder) }
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = folder.title,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/** «1 непрочитанное», «2 непрочитанных», «5 непрочитанных», «21 непрочитанное». */
private fun unreadLabel(count: Int): String {
    val lastTwo = count % 100
    val singular = lastTwo == 1 || (lastTwo !in 11..14 && count % 10 == 1)
    return "$count " + if (singular) "непрочитанное" else "непрочитанных"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatListRow(
    chat: MessengerChatSummary,
    myUserId: Int,
    typingNames: List<String>,
    rowBg: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onAvatarClick: (() -> Unit)? = null
) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val secondary = MaterialTheme.colorScheme.secondary

    // Строка списка по дизайну: отступы 8 dp, скругление 12 dp, аватар 48 dp, зазор 12 dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(rowBg)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MessengerAvatar(
            title = chat.title,
            avatarUrl = chat.avatarUrl,
            avatarColorHex = chat.avatarColor,
            chatType = chat.type,
            sizeDp = 48.dp,
            online = chat.type == MessengerChatType.DIRECT && chat.peerOnline,
            modifier = if (onAvatarClick != null) {
                Modifier.clip(CircleShape).clickable(onClick = onAvatarClick)
            } else {
                Modifier
            }
        )

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // Название + значки закрепа / без звука, справа отметки о прочтении и время
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = chat.title,
                    fontWeight = FontWeight.Medium,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    color = onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (chat.pinned) {
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Icons.Rounded.PushPin,
                        contentDescription = "Закреплён",
                        tint = onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                }
                if (chat.muted) {
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Icons.Rounded.VolumeOff,
                        contentDescription = "Без звука",
                        tint = onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                if (chat.lastMessageId > 0 && chat.lastMessageSenderId == myUserId) {
                    Icon(
                        imageVector = if (chat.lastMessageIsRead) Icons.Rounded.DoneAll else Icons.Rounded.Done,
                        contentDescription = if (chat.lastMessageIsRead) "Прочитано" else "Доставлено",
                        tint = if (chat.lastMessageIsRead) secondary else onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                if (chat.lastMessageTime > 0L) {
                    Text(
                        text = MessengerLogic.formatMessageTime(chat.lastMessageTime),
                        style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                        color = onSurfaceVariant
                    )
                }
            }

            // Последнее сообщение + счётчики: «@» и непрочитанные
            Row(verticalAlignment = Alignment.CenterVertically) {
                val preview = when {
                    typingNames.isNotEmpty() -> {
                        if (chat.type == MessengerChatType.DIRECT) "печатает..."
                        else "${typingNames.first()} печатает..."
                    }
                    chat.lastMessagePreview.isNotBlank() -> {
                        if ((chat.type == MessengerChatType.GLOBAL || chat.type == MessengerChatType.GROUP) &&
                            chat.lastMessageSenderName.isNotBlank() &&
                            chat.lastMessageKind != MessengerMessageKind.SYSTEM
                        ) {
                            "${chat.lastMessageSenderName}: ${chat.lastMessagePreview}"
                        } else {
                            chat.lastMessagePreview
                        }
                    }
                    chat.type == MessengerChatType.SAVED -> "Сохраняйте заметки и треки"
                    else -> "Нет сообщений"
                }

                Text(
                    text = preview,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = if (typingNames.isNotEmpty()) primary else onSurfaceVariant,
                    fontWeight = if (typingNames.isNotEmpty()) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Spacer(Modifier.width(6.dp))

                if (chat.unreadMentionCount > 0) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "@",
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = onPrimary
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                }

                if (chat.unreadCount > 0) {
                    Box(
                        modifier = Modifier
                            .height(20.dp)
                            .widthIn(min = 20.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (chat.muted) MaterialTheme.colorScheme.surfaceContainerHigh else primary)
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (chat.unreadCount > 99) "99+" else "${chat.unreadCount}",
                            style = TextStyle(
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum"
                            ),
                            color = if (chat.muted) onSurface else onPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NewChatPickerDialog(
    state: MessengerUiState,
    onDismiss: () -> Unit,
    onSelectUser: (Int) -> Unit,
    onPreviewAvatar: (MessengerUser) -> Unit,
    onCreateGroup: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    LaunchedEffect(query) { MessengerViewModel.searchUsers(query) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новое сообщение", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onCreateGroup,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.GroupAdd, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Создать группу")
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Поиск по нику...") },
                    leadingIcon = { Icon(Icons.Rounded.PersonSearch, null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )

                LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                    items(state.searchResults, key = { it.id }) { u ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectUser(u.id) }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MessengerAvatar(
                                title = u.username,
                                avatarUrl = u.avatarUrl,
                                avatarColorHex = u.avatarColor,
                                sizeDp = 38.dp,
                                online = u.online,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onPreviewAvatar(u) }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(u.username, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(
                                    text = if (u.online) "в сети" else MessengerLogic.formatLastSeen(u.lastSeenAt),
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть") }
        }
    )
}

@Composable
private fun CreateGroupDialog(
    state: MessengerUiState,
    onDismiss: () -> Unit,
    onCreate: (String, List<Int>) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    val selectedIds = remember { mutableStateListOf<Int>() }

    LaunchedEffect(query) { MessengerViewModel.searchUsers(query) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новая группа", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= 48) title = it },
                    label = { Text("Название группы") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Добавить участников по нику...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                LazyColumn(modifier = Modifier.heightIn(max = 210.dp)) {
                    items(state.searchResults.filter { it.id != state.myUserId }, key = { it.id }) { u ->
                        val checked = u.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    if (checked) selectedIds.remove(u.id) else selectedIds.add(u.id)
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    if (checked) selectedIds.remove(u.id) else selectedIds.add(u.id)
                                }
                            )
                            MessengerAvatar(
                                title = u.username,
                                avatarUrl = u.avatarUrl,
                                avatarColorHex = u.avatarColor,
                                sizeDp = 32.dp,
                                online = u.online
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(u.username, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(title, selectedIds.toList()) },
                enabled = title.trim().isNotEmpty()
            ) {
                Text("Создать")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}

@Composable
private fun MyProfileEditorDialog(
    state: MessengerUiState,
    onOpenAccountSettings: () -> Unit,
    onOpenPassport: () -> Unit = {},
    onDismiss: () -> Unit
) {
    var bio by remember(state.myProfile?.bio) { mutableStateOf(state.myProfile?.bio.orEmpty()) }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            MessengerViewModel.uploadMyAvatar(uri)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Мой профиль", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier.clickable { avatarPicker.launch("image/*") }
                ) {
                    MessengerAvatar(
                        title = state.myUsername,
                        avatarUrl = state.myProfile?.avatarUrl.orEmpty(),
                        avatarColorHex = state.myProfile?.avatarColor ?: "#39C5BB",
                        sizeDp = 76.dp
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.PhotoCamera,
                            contentDescription = "Сменить аватар",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                Text(
                    text = state.myUsername,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )

                OutlinedTextField(
                    value = bio,
                    onValueChange = { if (it.length <= 140) bio = it },
                    label = { Text("О себе") },
                    placeholder = { Text("Любимые жанры, исполнители...") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedButton(
                    onClick = onOpenPassport,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Badge, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Паспорт меломана (PNG)")
                }

                OutlinedButton(
                    onClick = onOpenAccountSettings,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Person, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Настройки аккаунта и сессий")
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                MessengerViewModel.updateMyBio(bio)
                onDismiss()
            }) {
                Icon(Icons.Rounded.Check, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть") }
        }
    )
}

/** Заглушка правой колонки мессенджера на планшете, пока не выбран чат. */
@Composable
private fun EmptyTwoPaneChatPlaceholder() {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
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
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(
                    text = "Выберите чат в списке слева",
                    fontSize = 13.5.sp,
                    color = muted,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                )
            }
        }
    }
}
