package com.myplayer.app
import com.myplayer.app.shared.R as SharedR
import android.Manifest
import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack as AndroidAudioTrack
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.MediaStore
import android.provider.Settings
import android.util.LruCache
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AlarmOn
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Castle
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.DirectionsBoat
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FilterFrames
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.HeartBroken
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TableRows
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.ViewStream
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.Stable
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.system.exitProcess

private const val SCREAMER_TRIGGER_CLICKS = 30

private enum class LibraryTab(val title: String) {
    YANDEX_MUSIC("Яндекс Музыка"),
    SPOTIFY("Spotify"),
    SOUNDCLOUD("SoundCloud"),
    YOUTUBE_MUSIC("YouTube Music"),
    SERVER("Сервер"),
    MY_WAVE("Моя волна"),
    TRACKS("Треки"),
    ALBUMS("Альбомы"),
    PLAYLISTS("Плейлисты")
}

private class SmoothPlaybackClock(initialMs: Double) {
    val positionMs = mutableDoubleStateOf(initialMs)
    private var pendingSeekOriginNonce: Int = -1
    private var pendingSeekDeadlineMs: Long = 0L

    fun snapTo(ms: Double) {
        positionMs.doubleValue = ms
    }

    fun lockLocalSeek(ms: Double, currentSyncNonce: Int, holdMs: Long = 600L) {
        positionMs.doubleValue = ms
        pendingSeekOriginNonce = currentSyncNonce
        pendingSeekDeadlineMs = SystemClock.elapsedRealtime() + holdMs
    }

    fun isAwaitingLocalSeek(currentSyncNonce: Int, nowRealtimeMs: Long): Boolean {
        return pendingSeekDeadlineMs > 0L &&
                nowRealtimeMs < pendingSeekDeadlineMs &&
                currentSyncNonce == pendingSeekOriginNonce
    }

    fun clearLocalSeekLock() {
        pendingSeekOriginNonce = -1
        pendingSeekDeadlineMs = 0L
    }
}

@Composable
private fun rememberSmoothPlaybackClock(
    sync: PlaybackSyncState,
    fallbackDurationMs: Long,
    isActive: Boolean = true
): SmoothPlaybackClock {
    val safeDuration = (sync.durationMs.takeIf { it > 0L } ?: fallbackDurationMs).coerceAtLeast(1L).toDouble()
    val clock = remember(sync.trackId) { SmoothPlaybackClock(sync.anchorPositionMs.toDouble()) }
    val latestSync by rememberUpdatedState(sync)
    val latestDuration by rememberUpdatedState(safeDuration)

    LaunchedEffect(sync.trackId, sync.seekNonce, sync.isPlaying, isActive) {
        val now = SystemClock.elapsedRealtime()
        if (clock.isAwaitingLocalSeek(sync.seekNonce, now)) return@LaunchedEffect
        clock.clearLocalSeekLock()
        val expected = if (sync.isPlaying) {
            (sync.anchorPositionMs + (now - sync.anchorRealtimeMs).coerceAtLeast(0L)).toDouble()
        } else sync.anchorPositionMs.toDouble()
        clock.snapTo(expected.coerceIn(0.0, latestDuration))
    }

    LaunchedEffect(sync.trackId, sync.isPlaying, isActive) {
        if (!sync.isPlaying || !isActive) return@LaunchedEffect
        var lastNanos = 0L
        while (isActive) {
            withFrameNanos { nowNanos ->
                val dtMs = if (lastNanos == 0L) 0.0 else ((nowNanos - lastNanos) / 1_000_000.0).coerceIn(0.0, 40.0)
                lastNanos = nowNanos
                val prev = clock.positionMs.doubleValue
                var next = prev + dtMs
                val s = latestSync
                val now = SystemClock.elapsedRealtime()
                if (!clock.isAwaitingLocalSeek(s.seekNonce, now)) {
                    val expected = (s.anchorPositionMs + (now - s.anchorRealtimeMs).coerceAtLeast(0L)).toDouble()
                    val drift = expected - next
                    if (abs(drift) > 220.0) next = expected
                    else if (abs(drift) > 16.0) next += (drift * 0.045).coerceIn(-dtMs * 0.35, dtMs * 0.55)
                    if (next < prev && abs(drift) <= 220.0) next = prev
                }
                clock.positionMs.doubleValue = next.coerceIn(0.0, latestDuration)
            }
        }
    }
    return clock
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingOAuthIntent(intent)
        setContent {
            val playerViewModel: PlayerViewModel = viewModel()
            val uiState by playerViewModel.uiState.collectAsStateWithLifecycle()
            val appearance by remember(playerViewModel) {
                derivedStateOf(structuralEqualityPolicy()) {
                    Triple(uiState.appTheme, uiState.amoledBlack, uiState.vividTheme)
                }
            }
            MinimalPlayerTheme(
                appTheme = appearance.first,
                amoledBlack = appearance.second,
                vividTheme = appearance.third
            ) {
                // Брейкпоинты считаются от фактического размера корневого контейнера
                ProvideAdaptiveLayout {
                    PlayerRootScreen(viewModel = playerViewModel, uiState = uiState)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingOAuthIntent(intent)
    }

    private fun handleIncomingOAuthIntent(incoming: Intent?) {
        val notifChatId = incoming?.getIntExtra(MessengerNotificationManager.EXTRA_OPEN_MESSENGER_CHAT_ID, 0) ?: 0
        if (notifChatId > 0) {
            incoming?.removeExtra(MessengerNotificationManager.EXTRA_OPEN_MESSENGER_CHAT_ID)
            MessengerNotificationManager.requestOpenChatFromNotification(notifChatId)
        }
        val data = incoming?.data ?: return
        if (data.scheme == "bakabacker" && data.host == "spotify-callback") {
            SpotifyManager.ensureInitialized(this)
            SpotifyManager.handleAuthCallback(this, data)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun PlayerRootScreen(viewModel: PlayerViewModel, uiState: PlayerUiState) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val uiScope = rememberCoroutineScope()
    val titleScale = remember { Animatable(1f) }
    val isGlitchTheme = LocalIsGlitchTheme.current
    // Адаптивные параметры от фактического размера корневого контейнера (см. AdaptiveLayout.kt)
    val adaptive = LocalAdaptiveLayout.current

    val audioPermission = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var onboardingCompleted by remember { mutableStateOf(OnboardingPrefs.isCompleted(context)) }
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED)
    }
    var showSettingsHint by remember { mutableStateOf(false) }
    var askedNotificationPermission by remember { mutableStateOf(false) }

    // Счётчик нажатий на «Baka Backer» (хранится только в памяти и сбрасывается при перезаходе)
    var titleClickCount by remember { mutableIntStateOf(0) }
    var isScreamerActive by remember { mutableStateOf(false) }

    val latestScreamerActive by rememberUpdatedState(isScreamerActive)

    DisposableEffect(context, audioPermission) {
        val owner = context as? LifecycleOwner
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                hasPermission = ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
            } else if (e == Lifecycle.Event.ON_STOP && !latestScreamerActive) {
                // Сбрасываем счётчик кликов при выходе/перезаходе в плеер
                titleClickCount = 0
            }
        }
        owner?.lifecycle?.addObserver(obs)
        onDispose { owner?.lifecycle?.removeObserver(obs) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted; if (!granted) showSettingsHint = true
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val lrcFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) viewModel.importLyricsFile(uri) }
    val lrcFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) viewModel.setLyricsFolder(uri) }
    val memeSoundPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            if (MemeSoundPlayer.saveCustomSound(context, uri)) {
                Toast.makeText(context, "Мемный звук обновлён!", Toast.LENGTH_SHORT).show()
                MemeSoundPlayer.play(context)
            } else Toast.makeText(context, "Не удалось загрузить звук", Toast.LENGTH_SHORT).show()
        }
    }

    // Состояние мультивыделения и удаления файлов
    var selectedTrackIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val isSelectionMode = selectedTrackIds.isNotEmpty()
    var pendingSystemDeleteTracks by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }
    var remainingLegacyQueue by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }
    var legacyDeleteConfirmTracks by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }

    lateinit var runLegacyDeleteQueue: (List<AudioTrack>) -> Unit

    val systemDeleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val tracksToFinish = pendingSystemDeleteTracks
        val restQueue = remainingLegacyQueue
        pendingSystemDeleteTracks = emptyList()
        remainingLegacyQueue = emptyList()

        if (result.resultCode == Activity.RESULT_OK && tracksToFinish.isNotEmpty()) {
            if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                uiScope.launch {
                    val deletedIds = withContext(Dispatchers.IO) {
                        val done = mutableSetOf<Long>()
                        for (t in tracksToFinish) {
                            runCatching { if (context.contentResolver.delete(t.uri, null, null) > 0) done.add(t.id) }
                        }
                        done
                    }
                    if (deletedIds.isNotEmpty()) {
                        viewModel.onTracksDeleted(deletedIds)
                        selectedTrackIds = selectedTrackIds - deletedIds
                        Toast.makeText(context, "Удалено: ${formatTrackCount(deletedIds.size)}", Toast.LENGTH_SHORT).show()
                    }
                    if (restQueue.isNotEmpty()) runLegacyDeleteQueue(restQueue)
                }
            } else {
                val ids = tracksToFinish.mapTo(HashSet()) { it.id }
                viewModel.onTracksDeleted(ids)
                selectedTrackIds = selectedTrackIds - ids
                Toast.makeText(context, "Удалено: ${formatTrackCount(ids.size)}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    runLegacyDeleteQueue = { targets ->
        uiScope.launch {
            val deletedIds = mutableSetOf<Long>()
            var recoverableSender: IntentSender? = null
            var recoverableTrack: AudioTrack? = null
            var tailTracks: List<AudioTrack> = emptyList()

            withContext(Dispatchers.IO) {
                for (index in targets.indices) {
                    val track = targets[index]
                    try {
                        if (context.contentResolver.delete(track.uri, null, null) > 0) deletedIds.add(track.id)
                    } catch (e: SecurityException) {
                        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                            recoverableSender = e.userAction.actionIntent.intentSender
                            recoverableTrack = track
                            tailTracks = if (index + 1 < targets.size) targets.subList(index + 1, targets.size) else emptyList()
                            break
                        }
                    } catch (_: Exception) { }
                }
            }

            if (deletedIds.isNotEmpty()) {
                viewModel.onTracksDeleted(deletedIds)
                selectedTrackIds = selectedTrackIds - deletedIds
                Toast.makeText(context, "Удалено: ${formatTrackCount(deletedIds.size)}", Toast.LENGTH_SHORT).show()
            }
            val sender = recoverableSender
            val recTrack = recoverableTrack
            if (sender != null && recTrack != null) {
                pendingSystemDeleteTracks = listOf(recTrack)
                remainingLegacyQueue = tailTracks
                systemDeleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
            }
        }
    }

    fun requestDeleteTracks(targets: List<AudioTrack>) {
        if (targets.isEmpty()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val pi = MediaStore.createDeleteRequest(context.contentResolver, targets.map { it.uri })
                pendingSystemDeleteTracks = targets
                systemDeleteLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
            }.onFailure {
                pendingSystemDeleteTracks = emptyList()
                Toast.makeText(context, "Не удалось запросить удаление", Toast.LENGTH_SHORT).show()
            }
        } else {
            legacyDeleteConfirmTracks = targets
        }
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            showSettingsHint = false
            viewModel.loadLocalMusic()
        }
    }
    LaunchedEffect(hasPermission, onboardingCompleted) {
        if (hasPermission) {
            if (onboardingCompleted &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !askedNotificationPermission
            ) {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    askedNotificationPermission = true
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }

    val yandexAccountState by YandexMusicManager.state.collectAsStateWithLifecycle()
    val spotifyAccountState by SpotifyManager.state.collectAsStateWithLifecycle()
    val soundCloudAccountState by SoundCloudManager.state.collectAsStateWithLifecycle()
    val youTubeAccountState by YouTubeMusicManager.state.collectAsStateWithLifecycle()
    val yandexNav by remember {
        derivedStateOf(structuralEqualityPolicy()) {
            yandexAccountState.isLoggedIn to (yandexAccountState.openedPlaylist != null)
        }
    }
    val spotifyNav by remember {
        derivedStateOf(structuralEqualityPolicy()) {
            spotifyAccountState.isLoggedIn to (spotifyAccountState.openedPlaylist != null)
        }
    }
    val soundCloudNav by remember {
        derivedStateOf(structuralEqualityPolicy()) {
            soundCloudAccountState.isLoggedIn to (soundCloudAccountState.openedPlaylist != null)
        }
    }
    val youTubeNav by remember {
        derivedStateOf(structuralEqualityPolicy()) {
            youTubeAccountState.isLoggedIn to (youTubeAccountState.openedPlaylist != null)
        }
    }
    val visibleLibraryTabs = remember(
        yandexNav.first,
        spotifyNav.first,
        soundCloudNav.first,
        youTubeNav.first
    ) {
        LibraryTab.entries.filter { tab ->
            when (tab) {
                LibraryTab.YANDEX_MUSIC -> yandexNav.first
                LibraryTab.SPOTIFY -> spotifyNav.first
                LibraryTab.SOUNDCLOUD -> soundCloudNav.first
                LibraryTab.YOUTUBE_MUSIC -> youTubeNav.first
                else -> true
            }
        }
    }
    var serverRefresh by remember { mutableStateOf(0) }
    val libraryPagerState = rememberPagerState(
        initialPage = visibleLibraryTabs.indexOf(if (hasPermission) LibraryTab.TRACKS else LibraryTab.SERVER).coerceAtLeast(0),
        pageCount = { visibleLibraryTabs.size }
    )
    val selectedTab = visibleLibraryTabs.getOrElse(libraryPagerState.currentPage) { LibraryTab.TRACKS }
    var prevYandexLoggedIn by remember { mutableStateOf(yandexNav.first) }
    var prevSpotifyLoggedIn by remember { mutableStateOf(spotifyNav.first) }
    var prevSoundCloudLoggedIn by remember { mutableStateOf(soundCloudNav.first) }
    var prevYouTubeLoggedIn by remember { mutableStateOf(youTubeNav.first) }
    LaunchedEffect(yandexNav.first) {
        if (prevYandexLoggedIn != yandexNav.first) {
            val wasLoggedIn = prevYandexLoggedIn
            prevYandexLoggedIn = yandexNav.first
            if (yandexNav.first && !wasLoggedIn) {
                val ymIdx = visibleLibraryTabs.indexOf(LibraryTab.YANDEX_MUSIC)
                if (ymIdx >= 0) libraryPagerState.scrollToPage(ymIdx)
            } else if (!yandexNav.first && wasLoggedIn) {
                val tracksIdx = visibleLibraryTabs.indexOf(LibraryTab.TRACKS).coerceAtLeast(0)
                libraryPagerState.scrollToPage(tracksIdx)
            }
        }
    }
    LaunchedEffect(spotifyNav.first) {
        if (prevSpotifyLoggedIn != spotifyNav.first) {
            val wasLoggedIn = prevSpotifyLoggedIn
            prevSpotifyLoggedIn = spotifyNav.first
            if (spotifyNav.first && !wasLoggedIn) {
                val spIdx = visibleLibraryTabs.indexOf(LibraryTab.SPOTIFY)
                if (spIdx >= 0) libraryPagerState.scrollToPage(spIdx)
            } else if (!spotifyNav.first && wasLoggedIn) {
                val tracksIdx = visibleLibraryTabs.indexOf(LibraryTab.TRACKS).coerceAtLeast(0)
                libraryPagerState.scrollToPage(tracksIdx)
            }
        }
    }
    LaunchedEffect(soundCloudNav.first) {
        if (prevSoundCloudLoggedIn != soundCloudNav.first) {
            val wasLoggedIn = prevSoundCloudLoggedIn
            prevSoundCloudLoggedIn = soundCloudNav.first
            if (soundCloudNav.first && !wasLoggedIn) {
                val scIdx = visibleLibraryTabs.indexOf(LibraryTab.SOUNDCLOUD)
                if (scIdx >= 0) libraryPagerState.scrollToPage(scIdx)
            } else if (!soundCloudNav.first && wasLoggedIn) {
                val tracksIdx = visibleLibraryTabs.indexOf(LibraryTab.TRACKS).coerceAtLeast(0)
                libraryPagerState.scrollToPage(tracksIdx)
            }
        }
    }
    LaunchedEffect(youTubeNav.first) {
        if (prevYouTubeLoggedIn != youTubeNav.first) {
            val wasLoggedIn = prevYouTubeLoggedIn
            prevYouTubeLoggedIn = youTubeNav.first
            if (youTubeNav.first && !wasLoggedIn) {
                val ytIdx = visibleLibraryTabs.indexOf(LibraryTab.YOUTUBE_MUSIC)
                if (ytIdx >= 0) libraryPagerState.scrollToPage(ytIdx)
            } else if (!youTubeNav.first && wasLoggedIn) {
                val tracksIdx = visibleLibraryTabs.indexOf(LibraryTab.TRACKS).coerceAtLeast(0)
                libraryPagerState.scrollToPage(tracksIdx)
            }
        }
    }
    var openedAlbumKey by remember { mutableStateOf<String?>(null) }
    var openedPlaylistId by remember { mutableStateOf<String?>(null) }

    var isSearchOpen by remember { mutableStateOf(false) }
    var isSortMenuOpen by remember { mutableStateOf(false) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    var isUpdateDialogOpen by remember { mutableStateOf(false) }
    var isAboutDialogOpen by remember { mutableStateOf(false) }
    var isStreamingsDialogOpen by remember { mutableStateOf(false) }
    var isYandexAuthDialogOpen by remember { mutableStateOf(false) }
    var isSpotifyAuthDialogOpen by remember { mutableStateOf(false) }
    var isSoundCloudAuthDialogOpen by remember { mutableStateOf(false) }
    var isYouTubeAuthDialogOpen by remember { mutableStateOf(false) }
    var isYouTubeDiagnosticsOpen by remember { mutableStateOf(false) }
    var pendingReactionConfirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var isThemeDialogOpen by remember { mutableStateOf(false) }
    var isAppIconDialogOpen by remember { mutableStateOf(false) }
    var currentAppIcon by remember { mutableStateOf(AppIconManager.getCurrentIcon(context)) }
    var isEqualizerDialogOpen by remember { mutableStateOf(false) }
    var isHiFiDriverDialogOpen by remember { mutableStateOf(false) }
    var isAlarmDialogOpen by remember { mutableStateOf(false) }
    var isMemeSoundDialogOpen by remember { mutableStateOf(false) }
    var isArcadeDialogOpen by remember { mutableStateOf(false) }
    var isGameThemeDialogOpen by remember { mutableStateOf(false) }
    var isGlobalLeaderboardOpen by remember { mutableStateOf(false) }
    var isAccountManagementDialogOpen by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        GlobalLeaderboardManager.ensureLoaded(context)
        GlobalLeaderboardManager.verifySession(context)
    }
    var isWaveSettingsDialogOpen by remember { mutableStateOf(false) }
    var isTasteProfileDialogOpen by remember { mutableStateOf(false) }
    val localPlayerSheet = rememberExpandablePlayerSheetState()
    val isFullPlayerOpen = localPlayerSheet.isOpen
    var rootHeightPx by remember { mutableFloatStateOf(2000f) }
    var isTetrisOpen by remember { mutableStateOf(false) }
    var isSekaiOpen by remember { mutableStateOf(false) }
    var isMinesweeperOpen by remember { mutableStateOf(false) }
    var isCheckersOpen by remember { mutableStateOf(false) }
    var isChessOpen by remember { mutableStateOf(false) }
    var isBattleshipOpen by remember { mutableStateOf(false) }
    var isDinoOpen by remember { mutableStateOf(false) }
    var isSnakeOpen by remember { mutableStateOf(false) }
    var isDurakOpen by remember { mutableStateOf(false) }
    var isZombieOpen by remember { mutableStateOf(false) }
    var zombieInitialTab by remember { mutableStateOf(ZombieScreenTab.LOBBY) }
    var isNamelessDeityOpen by remember { mutableStateOf(false) }
    var isVisualNovelOpen by remember { mutableStateOf(false) }
    var isGachaOpen by remember { mutableStateOf(false) }
    var isGlobalChatOpen by remember { mutableStateOf(false) }
    var isTetoFabExpanded by remember { mutableStateOf(false) }
    var activeCommunityGameId by remember { mutableStateOf<String?>(null) }
    var isEarnCoinsDialogOpen by remember { mutableStateOf(false) }
    var isMusicPassportOpen by remember { mutableStateOf(false) }
    var isLyricsEditorOpen by remember { mutableStateOf(false) }
    // Запрос от планшетного мини-плеера: развернуть плеер сразу с открытой очередью
    var queueOpenRequest by remember { mutableStateOf(false) }
    val isAnyGameOpen = isTetrisOpen || isSekaiOpen || isMinesweeperOpen || isCheckersOpen || isChessOpen || isBattleshipOpen || isDinoOpen || isSnakeOpen || isDurakOpen || isZombieOpen || isNamelessDeityOpen || isVisualNovelOpen || isGachaOpen || isGlobalChatOpen || activeCommunityGameId != null
    LaunchedEffect(uiState.currentTrack == null) {
        if (uiState.currentTrack == null && localPlayerSheet.isVisible) {
            localPlayerSheet.snapCollapsed()
        }
    }
    val gachaState by GachaManager.state.collectAsStateWithLifecycle()
    val messengerBadge by remember {
        MessengerViewModel.state.map { it.totalUnreadCount }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = remember { MessengerViewModel.state.value.totalUnreadCount })
    val messengerAvatar by remember {
        MessengerViewModel.state.map { it.myProfile?.avatarUrl to it.myProfile?.avatarColor }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = remember {
        MessengerViewModel.state.value.myProfile.let { it?.avatarUrl to it?.avatarColor }
    })
    val ownedItemIds by remember { derivedStateOf(structuralEqualityPolicy()) { gachaState.ownedItemIds } }
    var isGlitchThemeUnlocked by remember { mutableStateOf(NamelessDeityStatsStore.load(context).victories > 0) }
    var isGachaInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        GachaManager.ensureInitialized(context)
        AccountCloudSyncManager.ensureInitialized(context)
        MessengerNotificationManager.ensureInitialized(context)
        MessengerViewModel.ensureStarted(context)
        isGachaInitialized = true
    }
    LaunchedEffect(isGlobalChatOpen) {
        MessengerNotificationManager.isMessengerScreenOpen = isGlobalChatOpen
        if (isGlobalChatOpen) {
            val activeCid = MessengerViewModel.state.value.activeChatId
            if (activeCid != null) {
                val lastId = MessengerViewModel.state.value.chats.firstOrNull { it.id == activeCid }?.lastMessageId ?: 0
                MessengerNotificationManager.clearChatNotification(context, activeCid, lastId)
                if (lastId > 0) MessengerViewModel.markChatRead(activeCid, lastId)
            }
        }
    }
    val pendingNotificationChatId by MessengerNotificationManager.pendingOpenChatId.collectAsStateWithLifecycle()
    fun openMessengerChatFromBannerOrNotification(targetChatId: Int) {
        localPlayerSheet.snapCollapsed()
        isTetrisOpen = false; isSekaiOpen = false; isMinesweeperOpen = false
        isCheckersOpen = false; isChessOpen = false; isBattleshipOpen = false
        isDinoOpen = false; isSnakeOpen = false; isDurakOpen = false
        isZombieOpen = false; isNamelessDeityOpen = false; isVisualNovelOpen = false; isGachaOpen = false
        activeCommunityGameId = null
        isGlobalChatOpen = true
        MessengerViewModel.ensureStarted(context)
        MessengerViewModel.openChat(targetChatId)
    }
    LaunchedEffect(pendingNotificationChatId) {
        val cid = pendingNotificationChatId ?: return@LaunchedEffect
        MessengerNotificationManager.consumePendingOpenChatId()
        openMessengerChatFromBannerOrNotification(cid)
    }
    DisposableEffect(context) {
        AccountCloudSyncManager.onBossStatsUpdated = {
            isGlitchThemeUnlocked = NamelessDeityStatsStore.load(context).victories > 0
        }
        onDispose {
            AccountCloudSyncManager.onBossStatsUpdated = null
        }
    }
    LaunchedEffect(isGachaInitialized, uiState.appTheme, ownedItemIds, isGlitchThemeUnlocked) {
        if (isGachaInitialized && !uiState.appTheme.isUnlocked(ownedItemIds, isGlitchThemeUnlocked)) {
            viewModel.selectTheme(AppTheme.DARK)
        }
    }
    LaunchedEffect(Unit) {
        HiFiAudioEngine.ensureInitialized(context)
        GachaManager.ensureInitialized(context)
        YandexMusicManager.ensureInitialized(context)
        SpotifyManager.ensureInitialized(context)
        SoundCloudManager.ensureInitialized(context)
        YouTubeMusicManager.ensureInitialized(context)
    }
    LaunchedEffect(spotifyNav.first) {
        if (spotifyNav.first) {
            isSpotifyAuthDialogOpen = false
        }
    }
    LaunchedEffect(isNamelessDeityOpen, isThemeDialogOpen) {
        isGlitchThemeUnlocked = NamelessDeityStatsStore.load(context).victories > 0
    }

    // Пасхалка Касане Тето при попытке уйти с её темы
    var pendingThemeAfterTeto by remember { mutableStateOf<AppTheme?>(null) }
    var isTetoShutdownPrankActive by remember { mutableStateOf(false) }

    var tracksForPlaylistDialog by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }
    var isCreatePlaylistDialogOpen by remember { mutableStateOf(false) }
    var pendingTracksForNewPlaylist by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }
    var playlistToRename by remember { mutableStateOf<UserPlaylist?>(null) }
    var playlistToDelete by remember { mutableStateOf<UserPlaylist?>(null) }
    var playlistForTrackPicker by remember { mutableStateOf<UserPlaylist?>(null) }

    val mainTracksListState = rememberLazyListState()
    val albumTracksListState = rememberLazyListState()
    val playlistTracksListState = rememberLazyListState()
    // Состояния прокрутки сетки альбомов и «Моей волны» живут в корне,
    // чтобы переживать смену режима навигации (шторка ↔ рейка ↔ постоянная панель) при изменении ширины окна
    val albumGridListState = rememberLazyGridState()
    val waveScrollState = rememberScrollState()
    var locateRequestNonce by remember { mutableIntStateOf(0) }
    var highlightedTrackId by remember { mutableStateOf<Long?>(null) }

    // Сортировка не зависит от поисковой строки. Отмена эффекта исключает публикацию старого результата.
    var sortedTracks by remember(uiState.tracks, uiState.sortOption, uiState.sortAscending) {
        mutableStateOf<List<AudioTrack>?>(null)
    }
    LaunchedEffect(uiState.tracks, uiState.sortOption, uiState.sortAscending) {
        sortedTracks = withContext(Dispatchers.Default) { uiState.copy(searchQuery = "").filteredTracks }
    }
    val query = uiState.searchQuery.trim()
    val searchResult = remember(sortedTracks, query) {
        mutableStateOf(if (query.isEmpty()) sortedTracks else null)
    }
    LaunchedEffect(searchResult) {
        val sorted = sortedTracks ?: return@LaunchedEffect
        if (query.isNotEmpty()) {
            searchResult.value = withContext(Dispatchers.Default) {
                sorted.filter { track ->
                    track.title.contains(query, true) || track.artist.contains(query, true) ||
                        track.album.contains(query, true)
                }
            }
        }
    }
    val filteredTracks = searchResult.value.orEmpty()
    // Колонки сетки треков: 2 на телефоне, адаптивное число на планшете (по ширине области контента)
    val trackGridColumns = if (adaptive.isTabletLayout) {
        adaptive.adaptiveGridColumns(preferredPhoneColumns = 2, minItemWidthDp = 180f, availableWidth = adaptive.contentWidth)
    } else 2
    val filteredTrackRows = remember(filteredTracks, trackGridColumns, uiState.trackViewStyle) {
        if (uiState.trackViewStyle == TrackViewStyle.GRID_2) filteredTracks.chunked(trackGridColumns) else emptyList()
    }
    val albumState = remember(
        uiState.tracks, uiState.sortOption, uiState.sortAscending,
        uiState.albumSortOption, uiState.albumSortAscending, uiState.hideAlbumSingles
    ) { mutableStateOf<List<MusicAlbum>?>(null) }
    val needAlbums = openedAlbumKey != null || selectedTab == LibraryTab.ALBUMS ||
        visibleLibraryTabs.getOrNull(libraryPagerState.targetPage) == LibraryTab.ALBUMS ||
        drawerState.isOpen || drawerState.targetValue == DrawerValue.Open ||
        adaptive.navMode == AdaptiveNavMode.PERMANENT_DRAWER
    LaunchedEffect(albumState, needAlbums) {
        if (needAlbums && albumState.value == null) {
            albumState.value = withContext(Dispatchers.Default) { uiState.albums }
        }
    }
    val albums = albumState.value.orEmpty()
    val filteredAlbums = remember(albums, uiState.searchQuery) {
        val q = uiState.searchQuery.trim()
        if (q.isBlank()) albums else albums.filter { it.name.contains(q, true) || it.artistSummary.contains(q, true) }
    }
    val filteredPlaylists = remember(uiState.playlists, uiState.searchQuery) { uiState.filteredPlaylists }

    val openedAlbum = remember(albums, openedAlbumKey) { openedAlbumKey?.let { k -> albums.firstOrNull { it.key == k } } }
    val openedPlaylist = remember(uiState.playlists, openedPlaylistId) { openedPlaylistId?.let { id -> uiState.playlists.firstOrNull { it.id == id } } }

    val activeAlbumTracks = remember(openedAlbum, uiState.tracks, uiState.searchQuery, uiState.sortOption, uiState.sortAscending) {
        val q = uiState.searchQuery.trim()
        val tracks = openedAlbum?.tracks.orEmpty()
        if (q.isEmpty()) tracks else tracks.filter {
            it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true)
        }
    }
    val activePlaylistTracks = remember(openedPlaylist, uiState.tracks, uiState.searchQuery) {
        openedPlaylist?.let { uiState.tracksForPlaylist(it, applySearch = true) } ?: emptyList()
    }

    val currentVisibleTracks: List<AudioTrack> = when {
        openedAlbum != null -> activeAlbumTracks
        openedPlaylist != null -> activePlaylistTracks
        selectedTab == LibraryTab.TRACKS -> filteredTracks
        else -> emptyList()
    }

    val latestTracksReady by rememberUpdatedState(searchResult.value != null)
    val latestFilteredTracks by rememberUpdatedState(filteredTracks)
    val latestAlbumTracks by rememberUpdatedState(activeAlbumTracks)
    val latestPlaylistTracks by rememberUpdatedState(activePlaylistTracks)
    val latestOpenedAlbum by rememberUpdatedState(openedAlbum)
    val latestOpenedPlaylist by rememberUpdatedState(openedPlaylist)
    val latestTrackViewStyle by rememberUpdatedState(uiState.trackViewStyle)
    val latestTrackGridColumns by rememberUpdatedState(trackGridColumns)

    LaunchedEffect(openedAlbumKey, openedAlbum, albumState.value != null) {
        if (albumState.value != null && openedAlbumKey != null && openedAlbum == null) openedAlbumKey = null
    }
    LaunchedEffect(openedPlaylistId, openedPlaylist) { if (openedPlaylistId != null && openedPlaylist == null) openedPlaylistId = null }
    LaunchedEffect(selectedTab, openedAlbumKey, openedPlaylistId) { selectedTrackIds = emptySet() }

    LaunchedEffect(locateRequestNonce) {
        if (locateRequestNonce == 0) return@LaunchedEffect
        val targetId = uiState.currentTrack?.id ?: return@LaunchedEffect
        snapshotFlow { latestTracksReady }.first { it }
        delay(80L)
        when {
            latestOpenedAlbum != null -> {
                val idx = latestAlbumTracks.indexOfFirst { it.id == targetId }
                if (idx >= 0) albumTracksListState.animateScrollToItem(idx + 1, -200)
            }
            latestOpenedPlaylist != null -> {
                val idx = latestPlaylistTracks.indexOfFirst { it.id == targetId }
                if (idx >= 0) playlistTracksListState.animateScrollToItem(idx + 1, -200)
            }
            else -> {
                val idx = latestFilteredTracks.indexOfFirst { it.id == targetId }
                if (idx >= 0) {
                    val itemIdx = if (latestTrackViewStyle == TrackViewStyle.GRID_2) (idx / latestTrackGridColumns) else idx
                    mainTracksListState.animateScrollToItem(itemIdx, -200)
                }
            }
        }
        highlightedTrackId = targetId
        delay(1400L)
        if (highlightedTrackId == targetId) highlightedTrackId = null
    }

    fun locateCurrentlyPlayingTrack() {
        val current = uiState.currentTrack ?: return
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        selectedTrackIds = emptySet()

        val inCurrentAlbum = openedAlbum != null && activeAlbumTracks.any { it.id == current.id }
        val inCurrentPlaylist = openedPlaylist != null && activePlaylistTracks.any { it.id == current.id }
        val inMainFiltered = selectedTab == LibraryTab.TRACKS && openedAlbum == null && openedPlaylist == null &&
                filteredTracks.any { it.id == current.id }

        if (!inCurrentAlbum && !inCurrentPlaylist && !inMainFiltered) {
            openedAlbumKey = null
            openedPlaylistId = null
            val tracksTabIdx = visibleLibraryTabs.indexOf(LibraryTab.TRACKS).coerceAtLeast(0)
            if (libraryPagerState.currentPage != tracksTabIdx) {
                uiScope.launch { libraryPagerState.scrollToPage(tracksTabIdx) }
            }
            if (isSearchOpen || uiState.searchQuery.isNotBlank()) {
                viewModel.onSearchQueryChange("")
                isSearchOpen = false
            }
        }
        locateRequestNonce++
    }

    fun toggleTrackSelection(trackId: Long) {
        selectedTrackIds = if (trackId in selectedTrackIds) selectedTrackIds - trackId else selectedTrackIds + trackId
    }

    val isBlockingPrankActive = isTetoShutdownPrankActive || isScreamerActive
    BackHandler(enabled = isBlockingPrankActive) { /* Блокируем выход во время пасхалки */ }
    BackHandler(enabled = drawerState.isOpen && !isBlockingPrankActive && !isFullPlayerOpen && !isAnyGameOpen) {
        uiScope.launch { drawerState.close() }
    }
    BackHandler(enabled = isSelectionMode && !isBlockingPrankActive) { selectedTrackIds = emptySet() }
    BackHandler(enabled = (openedAlbum != null || openedPlaylist != null) && !isSelectionMode && !isBlockingPrankActive) {
        openedAlbumKey = null; openedPlaylistId = null
        if (isSearchOpen) { viewModel.onSearchQueryChange(""); isSearchOpen = false }
    }
    BackHandler(enabled = isSearchOpen && !isFullPlayerOpen && !isAnyGameOpen && !isSelectionMode && !isBlockingPrankActive) {
        viewModel.onSearchQueryChange(""); isSearchOpen = false
    }
    BackHandler(enabled = isFullPlayerOpen && !isBlockingPrankActive) { localPlayerSheet.collapse() }
    BackHandler(enabled = isTetoFabExpanded && !isFullPlayerOpen && !isAnyGameOpen && !isBlockingPrankActive) { isTetoFabExpanded = false }
    BackHandler(enabled = isGlobalChatOpen && !isBlockingPrankActive) { isGlobalChatOpen = false }
    BackHandler(enabled = isTetrisOpen && !isBlockingPrankActive) { isTetrisOpen = false }
    BackHandler(enabled = isMinesweeperOpen && !isBlockingPrankActive) { isMinesweeperOpen = false }
    BackHandler(enabled = isCheckersOpen && !isBlockingPrankActive) { isCheckersOpen = false }
    BackHandler(enabled = isChessOpen && !isBlockingPrankActive) { isChessOpen = false }
    BackHandler(enabled = isBattleshipOpen && !isBlockingPrankActive) { isBattleshipOpen = false }
    BackHandler(enabled = isDinoOpen && !isBlockingPrankActive) { isDinoOpen = false }
    BackHandler(enabled = isSnakeOpen && !isBlockingPrankActive) { isSnakeOpen = false }
    BackHandler(enabled = isDurakOpen && !isBlockingPrankActive) { isDurakOpen = false }
    BackHandler(enabled = isZombieOpen && !isBlockingPrankActive) { isZombieOpen = false }
    BackHandler(enabled = isNamelessDeityOpen && !isBlockingPrankActive) { isNamelessDeityOpen = false }
    BackHandler(enabled = isVisualNovelOpen && !isBlockingPrankActive) { isVisualNovelOpen = false }
    BackHandler(enabled = selectedTab == LibraryTab.YANDEX_MUSIC && yandexNav.second && !isFullPlayerOpen && !isAnyGameOpen && !isBlockingPrankActive) {
        YandexMusicManager.closePlaylist()
    }
    BackHandler(enabled = selectedTab == LibraryTab.SPOTIFY && spotifyNav.second && !isFullPlayerOpen && !isAnyGameOpen && !isBlockingPrankActive) {
        SpotifyManager.closePlaylist()
    }
    BackHandler(enabled = selectedTab == LibraryTab.SOUNDCLOUD && soundCloudNav.second && !isFullPlayerOpen && !isAnyGameOpen && !isBlockingPrankActive) {
        SoundCloudManager.closePlaylist()
    }
    BackHandler(enabled = selectedTab == LibraryTab.YOUTUBE_MUSIC && youTubeNav.second && !isFullPlayerOpen && !isAnyGameOpen && !isBlockingPrankActive) {
        YouTubeMusicManager.closePlaylist()
    }
    BackHandler(enabled = isGachaOpen && !isBlockingPrankActive) { isGachaOpen = false }
    BackHandler(enabled = activeCommunityGameId != null && !isBlockingPrankActive) { activeCommunityGameId = null }

    val isInsideSubScreen = openedAlbum != null || openedPlaylist != null
    val isAlbumListSortMode = selectedTab == LibraryTab.ALBUMS && !isInsideSubScreen
    val showSortButton = ((selectedTab == LibraryTab.TRACKS || selectedTab == LibraryTab.ALBUMS) && !isInsideSubScreen) || openedAlbum != null
    val appVersion = remember(context) {
        runCatching {
            val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            packageInfo.versionName?.takeIf { it.isNotBlank() } ?: "2.1"
        }.getOrDefault("2.1")
    }

    fun isTrackLiked(t: AudioTrack): Boolean = when (t.source) {
        TrackSource.LOCAL, TrackSource.SERVER -> t.id in uiState.likedLocalTrackIds
        TrackSource.YANDEX_MUSIC -> t.remoteTrackId != null && t.remoteTrackId in yandexAccountState.likedTrackIds
        TrackSource.SOUNDCLOUD -> t.remoteTrackId != null && t.remoteTrackId in soundCloudAccountState.likedTrackIds
        TrackSource.YOUTUBE_MUSIC -> t.remoteTrackId != null && t.remoteTrackId in youTubeAccountState.likedVideoIds
    }

    // Общая логика лайка с подтверждением — для полного плеера и планшетного мини-плеера
    fun toggleTrackLikeWithConfirm(t: AudioTrack) {
        val label = if (isTrackLiked(t)) "Убрать лайк «${t.title}»" else "Поставить лайк «${t.title}»"
        pendingReactionConfirm = label to {
            when (t.source) {
                TrackSource.LOCAL, TrackSource.SERVER -> {
                    val liked = viewModel.toggleTrackWaveLike(t)
                    Toast.makeText(context, if (liked) "Добавлено в любимые (Моя волна)" else "Убрано из любимых", Toast.LENGTH_SHORT).show()
                }
                TrackSource.YANDEX_MUSIC -> {
                    val liked = YandexMusicManager.toggleLike(t)
                    Toast.makeText(context, if (liked) "Добавлено в «Мне нравится» ЯМ" else "Убрано из «Мне нравится» ЯМ", Toast.LENGTH_SHORT).show()
                }
                TrackSource.SOUNDCLOUD -> {
                    val liked = SoundCloudManager.toggleLike(t)
                    Toast.makeText(context, if (liked) "Добавлено в лайки SoundCloud" else "Убрано из лайков SoundCloud", Toast.LENGTH_SHORT).show()
                }
                TrackSource.YOUTUBE_MUSIC -> {
                    val liked = YouTubeMusicManager.toggleLike(t)
                    Toast.makeText(context, if (liked) "Добавлено в понравившиеся YouTube Music" else "Убрано из понравившихся YouTube Music", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { sz ->
                if (sz.height > 0) {
                    val h = sz.height.toFloat()
                    rootHeightPx = h
                    localPlayerSheet.containerHeightPx = h
                }
            }
    ) {
        if (!onboardingCompleted) {
            OnboardingScreen(
                onAudioPermissionChanged = { granted -> hasPermission = granted },
                onFinished = {
                    hasPermission = ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
                    onboardingCompleted = true
                }
            )
        } else {
            val drawerGesturesAllowed = drawerState.isOpen ||
                    (libraryPagerState.currentPage == 0 && !isInsideSubScreen && !isSelectionMode && !isFullPlayerOpen && !isAnyGameOpen)

            // Боковое меню: одно и то же содержимое для шторки/рейки (телефон, малый планшет)
            // и для постоянной панели (планшет). Все колбэки закрывают шторку — для постоянной панели это no-op.
            val isPermanentDrawer = adaptive.navMode == AdaptiveNavMode.PERMANENT_DRAWER
            val settingsDrawer: @Composable () -> Unit = {
                TelegramStyleSettingsDrawer(
                    permanent = isPermanentDrawer,
                    currentTheme = uiState.appTheme,
                    amoledBlack = uiState.amoledBlack,
                    currentCoverStyle = uiState.coverStyle,
                    currentControlsLayout = uiState.controlsLayout,
                    equalizerState = uiState.equalizerState,
                    gachaState = gachaState,
                    yandexAccountState = yandexAccountState,
                    spotifyAccountState = spotifyAccountState,
                    soundCloudAccountState = soundCloudAccountState,
                    youTubeAccountState = youTubeAccountState,
                    tracksCount = uiState.tracks.size,
                    albumsCount = albums.size,
                    playlistsCount = uiState.playlists.size,
                    appVersion = appVersion,
                    currentAppIcon = currentAppIcon,
                    accountAuth = GlobalLeaderboardManager.authState,
                    messengerAvatarUrl = messengerAvatar.first.orEmpty(),
                    messengerAvatarColor = messengerAvatar.second ?: "#E63956",
                    onOpenAccount = {
                        uiScope.launch { drawerState.close() }
                        isAccountManagementDialogOpen = true
                    },
                    onOpenAppIconPicker = {
                        uiScope.launch { drawerState.close() }
                        isAppIconDialogOpen = true
                    },
                    onOpenPassport = {
                        uiScope.launch { drawerState.close() }
                        isMusicPassportOpen = true
                    },
                    onOpenEarnCoins = {
                        uiScope.launch { drawerState.close() }
                        isEarnCoinsDialogOpen = true
                    },
                    onOpenStreamings = {
                        uiScope.launch { drawerState.close() }
                        isStreamingsDialogOpen = true
                    },
                    onOpenEqualizer = {
                        uiScope.launch { drawerState.close() }
                        isEqualizerDialogOpen = true
                    },
                    onOpenGacha = {
                        uiScope.launch { drawerState.close() }
                        isGachaOpen = true
                    },
                    onOpenThemes = {
                        uiScope.launch { drawerState.close() }
                        isThemeDialogOpen = true
                    },
                    onOpenUpdatesAndInfo = {
                        uiScope.launch { drawerState.close() }
                        isAboutDialogOpen = true
                    },
                    onOpenTelegram = {
                        uiScope.launch { drawerState.close() }
                        runCatching {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(UPDATES_TELEGRAM_URL))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                        }.onFailure {
                            Toast.makeText(context, "Не удалось открыть ссылку", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }

            // Медиатека: одна и та же композиция для всех режимов навигации,
            // поэтому переключение шторка ↔ рейка ↔ панель при изменении ширины окна её не пересоздаёт заново вручную.
            val libraryContent: @Composable () -> Unit = {
                val showMainBgCover = uiState.backgroundCoverEnabled && uiState.currentTrack != null
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    if (showMainBgCover) {
                        CrispTrackBackgroundCover(
                            artUri = uiState.currentTrack?.albumArtUri,
                            veilBaseColor = MaterialTheme.colorScheme.background,
                            centerAlpha = 0.54f,
                            edgeAlpha = 0.72f,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    CompositionLocalProvider(LocalBackgroundCoverActive provides showMainBgCover) {
                Scaffold(
                    containerColor = if (showMainBgCover) Color.Transparent else MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    topBar = {
                        if (isSelectionMode) {
                            val selectedTracksList = remember(selectedTrackIds, uiState.tracks) {
                                uiState.tracks.filter { it.id in selectedTrackIds }
                            }
                            TopAppBar(
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = if (showMainBgCover) MaterialTheme.colorScheme.surface.copy(alpha = 0.82f) else MaterialTheme.colorScheme.surface,
                                    titleContentColor = MaterialTheme.colorScheme.onSurface
                                ),
                                navigationIcon = {
                                    IconButton(onClick = { selectedTrackIds = emptySet() }) {
                                        Icon(Icons.Rounded.Close, "Отменить выделение")
                                    }
                                },
                                title = {
                                    Text(
                                        text = "Выбрано: ${selectedTrackIds.size}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                },
                                actions = {
                                    if (currentVisibleTracks.isNotEmpty()) {
                                        val allSelected = currentVisibleTracks.all { it.id in selectedTrackIds }
                                        IconButton(onClick = {
                                            selectedTrackIds = if (allSelected) emptySet()
                                            else currentVisibleTracks.mapTo(HashSet()) { it.id }
                                        }) {
                                            Icon(
                                                Icons.Rounded.SelectAll, "Выбрать все",
                                                tint = if (allSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { shareAudioTracks(context, selectedTracksList) },
                                        enabled = selectedTracksList.isNotEmpty()
                                    ) {
                                        Icon(Icons.Rounded.Share, "Поделиться выбранными", tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(
                                        onClick = { tracksForPlaylistDialog = selectedTracksList },
                                        enabled = selectedTracksList.isNotEmpty()
                                    ) {
                                        Icon(Icons.Rounded.PlaylistAdd, "Добавить в плейлист")
                                    }
                                    IconButton(
                                        onClick = { requestDeleteTracks(selectedTracksList) },
                                        enabled = selectedTracksList.isNotEmpty()
                                    ) {
                                        Icon(Icons.Rounded.Delete, "Удалить выбранные", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            )
                        } else {
                            TopAppBar(
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = if (showMainBgCover) Color.Transparent else MaterialTheme.colorScheme.background,
                                    titleContentColor = MaterialTheme.colorScheme.onBackground
                                ),
                                navigationIcon = {
                                    if (isInsideSubScreen) {
                                        IconButton(onClick = {
                                            openedAlbumKey = null; openedPlaylistId = null
                                            if (isSearchOpen) { viewModel.onSearchQueryChange(""); isSearchOpen = false }
                                        }) { Icon(Icons.Rounded.ChevronLeft, "Назад", modifier = Modifier.size(30.dp)) }
                                    } else if (!isPermanentDrawer) {
                                        // На планшете с постоянной панелью кнопка меню не нужна
                                        IconButton(onClick = { uiScope.launch { drawerState.open() } }) {
                                            Icon(Icons.Rounded.Menu, "Меню")
                                        }
                                    }
                                },
                                title = {
                                    if (isSearchOpen) {
                                        OutlinedTextField(
                                            value = uiState.searchQuery, onValueChange = viewModel::onSearchQueryChange,
                                            placeholder = {
                                                Text(when {
                                                    openedAlbum != null -> "Поиск в альбоме..."
                                                    openedPlaylist != null -> "Поиск в плейлисте..."
                                                    selectedTab == LibraryTab.ALBUMS -> "Поиск альбома..."
                                                    selectedTab == LibraryTab.PLAYLISTS -> "Поиск плейлиста..."
                                                    else -> "Поиск трека или артиста..."
                                                })
                                            },
                                            singleLine = true, modifier = Modifier.fillMaxWidth().padding(end = 8.dp)
                                        )
                                    } else if (!isInsideSubScreen) {
                                        Column(
                                            modifier = Modifier
                                                .graphicsLayer {
                                                    scaleX = titleScale.value
                                                    scaleY = titleScale.value
                                                }
                                                .clip(RoundedCornerShape(10.dp))
                                                .combinedClickable(
                                                    onClick = {
                                                        if (isScreamerActive) return@combinedClickable
                                                        val nextCount = titleClickCount + 1
                                                        titleClickCount = nextCount

                                                        if (nextCount >= SCREAMER_TRIGGER_CLICKS) {
                                                            titleClickCount = 0
                                                            MemeSoundPlayer.stopAll()
                                                            if (uiState.isPlaying) viewModel.togglePlayPause()
                                                            isMemeSoundDialogOpen = false
                                                            uiScope.launch { drawerState.close() }
                                                            isThemeDialogOpen = false
                                                            localPlayerSheet.snapCollapsed()
                                                            isScreamerActive = true
                                                        } else {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            MemeSoundPlayer.play(context)

                                                            uiScope.launch {
                                                                titleScale.snapTo(1.16f)
                                                                titleScale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
                                                            }
                                                        }
                                                    },
                                                    onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); isMemeSoundDialogOpen = true }
                                                )
                                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                        ) {
                                            ChromaticGlitchText(
                                                text = "Baka Backer",
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onBackground,
                                                enabled = isGlitchTheme,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val subtitle = when (selectedTab) {
                                                LibraryTab.YANDEX_MUSIC -> yandexAccountState.account?.let { acc ->
                                                    if (acc.hasPlus) "${acc.displayName} • Яндекс Плюс" else "${acc.displayName} • без Плюса"
                                                } ?: "Яндекс Музыка"
                                                LibraryTab.SPOTIFY -> spotifyAccountState.account?.let { acc ->
                                                    if (acc.isPremium) "${acc.displayName} • Spotify Premium" else "${acc.displayName} • Spotify Free"
                                                } ?: "Spotify"
                                                LibraryTab.SOUNDCLOUD -> soundCloudAccountState.account?.let { acc ->
                                                    "${acc.username} • SoundCloud"
                                                } ?: "SoundCloud"
                                                LibraryTab.YOUTUBE_MUSIC -> youTubeAccountState.account?.let { acc ->
                                                    "${acc.name} • YouTube Music"
                                                } ?: "YouTube Music"
                                                LibraryTab.SERVER -> "Музыка сообщества"
                                                LibraryTab.MY_WAVE -> if (uiState.isWaveActive) "Волна активна • ${formatTrackCount(uiState.tracks.size)}" else "Персональный поток • ${formatTrackCount(uiState.tracks.size)}"
                                                LibraryTab.TRACKS -> "${formatTrackCount(uiState.tracks.size)} • ${uiState.sortOption.title}"
                                                LibraryTab.ALBUMS -> buildString {
                                                    append(formatAlbumCount(albums.size))
                                                    append(" • ")
                                                    append(uiState.albumSortOption.title)
                                                    if (uiState.hideAlbumSingles) append(" • без синглов")
                                                }
                                                LibraryTab.PLAYLISTS -> "${uiState.playlists.size} плейлистов"
                                            }
                                            Text(
                                                text = subtitle,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (isGlitchTheme) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    } else {
                                        Column {
                                            Text(openedAlbum?.name ?: openedPlaylist?.name ?: "Baka Backer", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            val subtitle = when {
                                                openedAlbum != null -> "${openedAlbum.artistSummary} • ${formatTrackCount(openedAlbum.tracks.size)}"
                                                openedPlaylist != null -> formatTrackCount(uiState.trackCountForPlaylist(openedPlaylist))
                                                else -> ""
                                            }
                                            Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                },
                                actions = {
                                    if (!isInsideSubScreen && !isSearchOpen) {
                                        IconButton(onClick = { isAlarmDialogOpen = true }) {
                                            Icon(
                                                if (uiState.alarmConfig.enabled) Icons.Rounded.AlarmOn else Icons.Rounded.Alarm, "Будильник",
                                                tint = if (uiState.alarmConfig.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
                                            )
                                        }
                                    }
                                    IconButton(onClick = { if (isSearchOpen) viewModel.onSearchQueryChange(""); isSearchOpen = !isSearchOpen }) {
                                        Icon(if (isSearchOpen) Icons.Rounded.Close else Icons.Rounded.Search, "Поиск")
                                    }
                                    if (showSortButton) {
                                        Box {
                                            IconButton(onClick = { isSortMenuOpen = true }) { Icon(Icons.Rounded.SwapVert, "Сортировка") }
                                            DropdownMenu(expanded = isSortMenuOpen, onDismissRequest = { isSortMenuOpen = false }) {
                                                if (isAlbumListSortMode) {
                                                    AlbumSortOption.entries.forEach { option ->
                                                        val sel = option == uiState.albumSortOption
                                                        val icon = when (option) {
                                                            AlbumSortOption.NAME -> Icons.Rounded.SortByAlpha
                                                            AlbumSortOption.ARTIST -> Icons.Rounded.Person
                                                            AlbumSortOption.RECENT -> Icons.Rounded.Schedule
                                                            AlbumSortOption.TRACK_COUNT -> Icons.Rounded.Album
                                                            AlbumSortOption.DURATION -> Icons.Rounded.Timer
                                                        }
                                                        val hint = when (option) {
                                                            AlbumSortOption.NAME, AlbumSortOption.ARTIST ->
                                                                if (uiState.albumSortAscending) "А → Я" else "Я → А"
                                                            AlbumSortOption.RECENT ->
                                                                if (uiState.albumSortAscending) "сначала старые" else "сначала новые"
                                                            AlbumSortOption.TRACK_COUNT ->
                                                                if (uiState.albumSortAscending) "меньше треков" else "больше треков"
                                                            AlbumSortOption.DURATION ->
                                                                if (uiState.albumSortAscending) "короткие" else "длинные"
                                                        }
                                                        DropdownMenuItem(
                                                            text = {
                                                                Column {
                                                                    Text(
                                                                        option.title,
                                                                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                                                        color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                                    )
                                                                    if (sel) Text(hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                                }
                                                            },
                                                            leadingIcon = { Icon(icon, null, tint = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) },
                                                            trailingIcon = {
                                                                if (sel) Icon(
                                                                    if (uiState.albumSortAscending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                                                                    null,
                                                                    modifier = Modifier.size(18.dp),
                                                                    tint = MaterialTheme.colorScheme.primary
                                                                )
                                                            },
                                                            onClick = { viewModel.selectAlbumSortOption(option); isSortMenuOpen = false }
                                                        )
                                                    }
                                                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                                    DropdownMenuItem(
                                                        text = {
                                                            Column {
                                                                Text(
                                                                    "Скрыть синглы",
                                                                    fontWeight = if (uiState.hideAlbumSingles) FontWeight.SemiBold else FontWeight.Normal,
                                                                    color = if (uiState.hideAlbumSingles) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                                )
                                                                Text(
                                                                    "Убрать альбомы из 1 трека",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                )
                                                            }
                                                        },
                                                        trailingIcon = {
                                                            Switch(
                                                                checked = uiState.hideAlbumSingles,
                                                                onCheckedChange = null,
                                                                modifier = Modifier.scale(0.8f)
                                                            )
                                                        },
                                                        onClick = { viewModel.toggleHideAlbumSingles() }
                                                    )
                                                } else {
                                                    TrackSortOption.entries.forEach { option ->
                                                        val sel = option == uiState.sortOption
                                                        val icon = when (option) {
                                                            TrackSortOption.RECENT -> Icons.Rounded.Schedule
                                                            TrackSortOption.NAME -> Icons.Rounded.SortByAlpha
                                                            TrackSortOption.ARTIST -> Icons.Rounded.Person
                                                            TrackSortOption.ALBUM -> Icons.Rounded.Album
                                                            TrackSortOption.DURATION -> Icons.Rounded.Timer
                                                        }
                                                        val hint = when (option) {
                                                            TrackSortOption.RECENT -> if (uiState.sortAscending) "сначала старые" else "сначала новые"
                                                            TrackSortOption.NAME, TrackSortOption.ARTIST, TrackSortOption.ALBUM ->
                                                                if (uiState.sortAscending) "А → Я" else "Я → А"
                                                            TrackSortOption.DURATION -> if (uiState.sortAscending) "короткие" else "длинные"
                                                        }
                                                        DropdownMenuItem(
                                                            text = {
                                                                Column {
                                                                    Text(option.title, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                                                        color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                                                                    if (sel) Text(hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                                }
                                                            },
                                                            leadingIcon = { Icon(icon, null, tint = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) },
                                                            trailingIcon = {
                                                                if (sel) Icon(if (uiState.sortAscending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                                            },
                                                            onClick = { viewModel.selectSortOption(option); isSortMenuOpen = false }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            )
                        }
                    },
                    floatingActionButton = {
                        if (!isSelectionMode) {
                            TetoSpeedDialFab(
                                expanded = isTetoFabExpanded,
                                isGlitchTheme = isGlitchTheme,
                                unreadChatCount = messengerBadge,
                                onToggleExpanded = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    isTetoFabExpanded = !isTetoFabExpanded
                                },
                                onOpenGames = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    isTetoFabExpanded = false
                                    isArcadeDialogOpen = true
                                },
                                onOpenChat = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    isTetoFabExpanded = false
                                    isGlobalChatOpen = true
                                }
                            )
                        }
                    },
                    bottomBar = {
                        uiState.currentTrack?.let { track ->
                            if (adaptive.isTabletLayout) {
                                // Планшет: сбалансированная плавающая панель вместо растянутой на весь экран полосы
                                TabletMiniPlayerBar(
                                    track = track, isPlaying = uiState.isPlaying, isLiked = isTrackLiked(track),
                                    playbackSyncFlow = viewModel.playbackSync,
                                    isClockActive = !isFullPlayerOpen && !isAnyGameOpen,
                                    expandDragModifier = Modifier.playerSheetExpandDrag(localPlayerSheet, rootHeightPx),
                                    onClick = { localPlayerSheet.expand() },
                                    onLongClick = ::locateCurrentlyPlayingTrack,
                                    onTogglePlayPause = viewModel::togglePlayPause,
                                    onSkipPrevious = viewModel::skipPrevious,
                                    onSkipNext = viewModel::skipNext,
                                    onToggleLike = { toggleTrackLikeWithConfirm(track) },
                                    onOpenQueue = { queueOpenRequest = true; localPlayerSheet.expand() }
                                )
                            } else {
                                MiniPlayerBar(
                                    track = track, isPlaying = uiState.isPlaying, playbackSyncFlow = viewModel.playbackSync,
                                    isClockActive = !isFullPlayerOpen && !isAnyGameOpen,
                                    expandDragModifier = Modifier.playerSheetExpandDrag(localPlayerSheet, rootHeightPx),
                                    onClick = { localPlayerSheet.expand() },
                                    onLongClick = ::locateCurrentlyPlayingTrack,
                                    onTogglePlayPause = viewModel::togglePlayPause, onSkipNext = viewModel::skipNext
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        if (!isInsideSubScreen && !isSelectionMode) {
                            CenteredSwipeTabBar(
                                titles = remember(visibleLibraryTabs) { visibleLibraryTabs.map { it.title } },
                                pagerState = libraryPagerState,
                                fadeColor = if (showMainBgCover) Color.Transparent else MaterialTheme.colorScheme.background,
                                activeFontSize = 15.sp,
                                inactiveScale = 0.86f,
                                itemSpacing = 14.dp,
                                barHeight = 28.dp,
                                onSelectTab = { idx ->
                                    if (isSearchOpen) viewModel.onSearchQueryChange("")
                                    uiScope.launch { libraryPagerState.animateScrollToPage(idx) }
                                }
                            )
                        }

                        PullToRefreshBox(
                            isRefreshing = uiState.isRefreshing,
                            onRefresh = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (selectedTab == LibraryTab.SERVER) serverRefresh++
                                else if (hasPermission) viewModel.refreshLocalMusic { count ->
                                    Toast.makeText(context, "Медиатека обновлена ($count)", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        ) {
                            when {
                                uiState.isLoading || (openedAlbumKey != null && albumState.value == null) ->
                                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))

                                openedAlbum != null -> {
                                    if (activeAlbumTracks.isEmpty()) EmptyLibraryView(uiState.searchQuery.isNotBlank(), viewModel::loadLocalMusic)
                                    else AdaptiveContentContainer {
                                    LazyColumn(state = albumTracksListState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 76.dp)) {
                                        item(key = "album_header", contentType = "action") {
                                            AlbumDetailHeader(
                                                album = openedAlbum,
                                                visibleTracksCount = activeAlbumTracks.size,
                                                onPlayAll = { activeAlbumTracks.firstOrNull()?.let { viewModel.playTrack(it, activeAlbumTracks) } },
                                                onPlayRandom = { viewModel.playRandomMusic(activeAlbumTracks) }
                                            )
                                        }
                                        items(activeAlbumTracks, key = { "a_${it.id}" }, contentType = { "track" }) { track ->
                                            TrackListItem(
                                                track = track, isSelected = track.id == uiState.currentTrack?.id,
                                                isSelectionMode = isSelectionMode, isMultiSelected = track.id in selectedTrackIds,
                                                isHighlighted = track.id == highlightedTrackId,
                                                onClick = { if (isSelectionMode) toggleTrackSelection(track.id) else viewModel.playTrack(track, activeAlbumTracks) },
                                                onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); toggleTrackSelection(track.id) },
                                                onStartMultiSelect = { selectedTrackIds = selectedTrackIds + track.id },
                                                onAddToPlaylist = { tracksForPlaylistDialog = listOf(track) },
                                                onShare = { shareAudioTracks(context, listOf(track)) },
                                                onDelete = { requestDeleteTracks(listOf(track)) }
                                            )
                                        }
                                    }
                                    }
                                }

                                openedPlaylist != null -> {
                                    PlaylistDetailView(
                                        listState = playlistTracksListState, playlist = openedPlaylist, tracks = activePlaylistTracks,
                                        hasSearchQuery = uiState.searchQuery.isNotBlank(), currentTrackId = uiState.currentTrack?.id,
                                        highlightedTrackId = highlightedTrackId, isSelectionMode = isSelectionMode, selectedTrackIds = selectedTrackIds,
                                        onPlayTrack = { track -> if (isSelectionMode) toggleTrackSelection(track.id) else viewModel.playTrack(track, activePlaylistTracks) },
                                        onLongClickTrack = { track -> haptic.performHapticFeedback(HapticFeedbackType.LongPress); toggleTrackSelection(track.id) },
                                        onStartMultiSelect = { track -> selectedTrackIds = selectedTrackIds + track.id },
                                        onPlayRandom = { viewModel.playRandomMusic(activePlaylistTracks) },
                                        onAddTracksClick = { playlistForTrackPicker = openedPlaylist },
                                        onAddTrackToAnotherPlaylist = { tracksForPlaylistDialog = listOf(it) },
                                        onShareTrack = { shareAudioTracks(context, listOf(it)) },
                                        onDeleteTrack = { requestDeleteTracks(listOf(it)) },
                                        onRemoveTrack = { viewModel.removeTrackFromPlaylist(openedPlaylist.id, it.id) }
                                    )
                                }

                                else -> {
                                    HorizontalPager(
                                        state = libraryPagerState,
                                        userScrollEnabled = !isSelectionMode,
                                        beyondViewportPageCount = 1,
                                        modifier = Modifier.fillMaxSize()
                                    ) { page ->
                                        val pageTab = visibleLibraryTabs.getOrElse(page) { LibraryTab.TRACKS }
                                        if (!hasPermission && pageTab in listOf(LibraryTab.TRACKS, LibraryTab.ALBUMS, LibraryTab.PLAYLISTS)) {
                                            PermissionScreen(
                                                showSettingsHint = showSettingsHint,
                                                onRequestPermission = { permissionLauncher.launch(audioPermission) },
                                                onOpenSettings = { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }
                                            )
                                        } else when (pageTab) {
                                            LibraryTab.SERVER -> PublicMusicTab(
                                                query = uiState.searchQuery,
                                                current = uiState.currentTrack?.id,
                                                playing = uiState.isPlaying,
                                                revision = serverRefresh,
                                                onPlay = { track, queue -> viewModel.playTrack(track, queue) },
                                                toggle = viewModel::togglePlayPause
                                            )
                                            LibraryTab.YANDEX_MUSIC -> {
                                                YandexMusicTabContent(
                                                    state = yandexAccountState,
                                                    currentTrackId = uiState.currentTrack?.id,
                                                    isPlaying = uiState.isPlaying,
                                                    isYandexWaveActive = uiState.isYandexWaveActive,
                                                    onStartYandexWave = viewModel::toggleYandexMyWave,
                                                    onPlayTracks = { list, idx -> viewModel.playYandexTracks(list, idx, isYandexWave = false) },
                                                    onToggleLike = { track ->
                                                        val alreadyLiked = track.remoteTrackId != null && track.remoteTrackId in yandexAccountState.likedTrackIds
                                                        val label = if (alreadyLiked) "Убрать лайк «${track.title}»" else "Поставить лайк «${track.title}»"
                                                        pendingReactionConfirm = label to {
                                                            val liked = YandexMusicManager.toggleLike(track)
                                                            Toast.makeText(
                                                                context,
                                                                if (liked) "Добавлено в «Мне нравится» ЯМ" else "Убрано из «Мне нравится» ЯМ",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                        }
                                                    },
                                                    onRefreshLibrary = YandexMusicManager::refreshLibrary,
                                                    onSearchQueryChange = YandexMusicManager::onSearchQueryChange,
                                                    onSubmitSearch = YandexMusicManager::submitSearchNow,
                                                    onOpenPlaylist = YandexMusicManager::openPlaylist,
                                                    onClosePlaylist = YandexMusicManager::closePlaylist
                                                )
                                            }

                                            LibraryTab.SPOTIFY -> {
                                                SpotifyTabContent(
                                                    state = spotifyAccountState,
                                                    onPauseLocalPlayback = { if (uiState.isPlaying) viewModel.togglePlayPause() },
                                                    onPlayTracks = { list, idx ->
                                                        SpotifyManager.playTracksViaConnect(
                                                            context = context,
                                                            tracks = list,
                                                            startIndex = idx,
                                                            onPauseLocal = { if (uiState.isPlaying) viewModel.togglePlayPause() }
                                                        )
                                                    },
                                                    onToggleSaveTrack = { track ->
                                                        val alreadySaved = track.id in spotifyAccountState.savedTrackIds
                                                        val label = if (alreadySaved) "Убрать лайк «${track.title}»" else "Поставить лайк «${track.title}»"
                                                        pendingReactionConfirm = label to {
                                                            val saved = SpotifyManager.toggleSaveTrack(track)
                                                            Toast.makeText(
                                                                context,
                                                                if (saved) "Добавлено в Любимые Spotify" else "Убрано из Любимых Spotify",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                        }
                                                    },
                                                    onRefreshLibrary = SpotifyManager::refreshLibrary,
                                                    onRefreshPlayback = SpotifyManager::refreshPlaybackState,
                                                    onSearchQueryChange = SpotifyManager::onSearchQueryChange,
                                                    onSubmitSearch = SpotifyManager::submitSearchNow,
                                                    onOpenPlaylist = SpotifyManager::openPlaylist,
                                                    onClosePlaylist = SpotifyManager::closePlaylist,
                                                    onConnectTogglePlayPause = {
                                                        SpotifyManager.toggleConnectPlayPause {
                                                            if (uiState.isPlaying) viewModel.togglePlayPause()
                                                        }
                                                    },
                                                    onConnectNext = SpotifyManager::connectSkipNext,
                                                    onConnectPrev = SpotifyManager::connectSkipPrevious
                                                )
                                            }

                                            LibraryTab.SOUNDCLOUD -> {
                                                SoundCloudTabContent(
                                                    state = soundCloudAccountState,
                                                    currentTrackId = uiState.currentTrack?.id,
                                                    isPlaying = uiState.isPlaying,
                                                    onPlayTracks = { list, idx -> viewModel.playSoundCloudTracks(list, idx) },
                                                    onToggleLike = { track ->
                                                        val alreadyLiked = track.remoteTrackId != null && track.remoteTrackId in soundCloudAccountState.likedTrackIds
                                                        val label = if (alreadyLiked) "Убрать лайк «${track.title}»" else "Поставить лайк «${track.title}»"
                                                        pendingReactionConfirm = label to {
                                                            val liked = SoundCloudManager.toggleLike(track)
                                                            Toast.makeText(
                                                                context,
                                                                if (liked) "Добавлено в лайки SoundCloud" else "Убрано из лайков SoundCloud",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                        }
                                                    },
                                                    onRefreshLibrary = SoundCloudManager::refreshLibrary,
                                                    onSearchQueryChange = SoundCloudManager::onSearchQueryChange,
                                                    onSubmitSearch = SoundCloudManager::submitSearchNow,
                                                    onOpenPlaylist = SoundCloudManager::openPlaylist,
                                                    onClosePlaylist = SoundCloudManager::closePlaylist,
                                                    onRelogin = { isSoundCloudAuthDialogOpen = true }
                                                )
                                            }

                                            LibraryTab.YOUTUBE_MUSIC -> {
                                                YouTubeMusicTabContent(
                                                    state = youTubeAccountState,
                                                    currentTrackId = uiState.currentTrack?.id,
                                                    isPlaying = uiState.isPlaying,
                                                    onPlayTracks = { list, idx -> viewModel.playYouTubeMusicTracks(list, idx) },
                                                    onToggleLike = { track ->
                                                        val alreadyLiked = track.remoteTrackId != null && track.remoteTrackId in youTubeAccountState.likedVideoIds
                                                        val label = if (alreadyLiked) "Убрать лайк «${track.title}»" else "Поставить лайк «${track.title}»"
                                                        pendingReactionConfirm = label to {
                                                            val liked = YouTubeMusicManager.toggleLike(track)
                                                            Toast.makeText(
                                                                context,
                                                                if (liked) "Добавлено в понравившиеся YouTube Music" else "Убрано из понравившихся YouTube Music",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                        }
                                                    },
                                                    onRefreshLibrary = YouTubeMusicManager::refreshLibrary,
                                                    onSearchQueryChange = YouTubeMusicManager::onSearchQueryChange,
                                                    onSubmitSearch = YouTubeMusicManager::submitSearchNow,
                                                    onOpenPlaylist = YouTubeMusicManager::openPlaylist,
                                                    onClosePlaylist = YouTubeMusicManager::closePlaylist,
                                                    onRelogin = { isYouTubeAuthDialogOpen = true },
                                                    onRunDiagnostics = { isYouTubeDiagnosticsOpen = true }
                                                )
                                            }

                                            LibraryTab.MY_WAVE -> {
                                                if (hasPermission && uiState.tracks.isEmpty() && !uiState.listeningStats.hasData &&
                                                    !GlobalLeaderboardManager.authState.isLoggedIn) {
                                                    EmptyLibraryView(hasSearchQuery = false, onRefresh = viewModel::loadLocalMusic)
                                                } else {
                                                    AdaptiveContentContainer {
                                                    Column(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .verticalScroll(waveScrollState)
                                                            .padding(top = 4.dp, bottom = 84.dp),
                                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        if (uiState.tracks.isEmpty()) {
                                                            if (hasPermission) androidx.compose.material3.TextButton(onClick = viewModel::loadLocalMusic) {
                                                                Text("Обновить локальную медиатеку")
                                                            }
                                                        } else MyWaveCard(
                                                            waveSettings = uiState.waveSettings,
                                                            isWaveActive = uiState.isWaveActive,
                                                            isPlaying = uiState.isPlaying,
                                                            currentTrackTitle = uiState.currentTrack?.title,
                                                            currentTrackLiked = uiState.currentTrackWaveLiked,
                                                            currentTrackDownvoted = uiState.currentTrackWaveDownvoted,
                                                            hasCurrentTrack = uiState.currentTrack != null,
                                                            onToggleWave = viewModel::toggleMyWave,
                                                            onSelectMode = { mode -> viewModel.selectWaveMode(mode, startImmediately = true) },
                                                            onOpenWaveSettings = { isWaveSettingsDialogOpen = true },
                                                            onOpenTasteProfile = { isTasteProfileDialogOpen = true },
                                                            onToggleLikeCurrent = {
                                                                val title = uiState.currentTrack?.title ?: "текущий трек"
                                                                val label = if (uiState.currentTrackWaveLiked) "Убрать лайк «$title»" else "Поставить лайк «$title»"
                                                                pendingReactionConfirm = label to {
                                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                    viewModel.toggleCurrentTrackWaveLike()
                                                                }
                                                            },
                                                            onDownvoteCurrent = {
                                                                val title = uiState.currentTrack?.title ?: "текущий трек"
                                                                pendingReactionConfirm = "Поставить дизлайк «$title»" to {
                                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                    if (viewModel.downvoteCurrentTrackInWave()) {
                                                                        Toast.makeText(context, "Приоритет снижен (вернётся через ${DOWNVOTE_RECOVERY_DAYS.toInt()} дн.)", Toast.LENGTH_SHORT).show()
                                                                    }
                                                                }
                                                            },
                                                            isAnimationActive = !isFullPlayerOpen && !isAnyGameOpen && selectedTab == LibraryTab.MY_WAVE
                                                        )

                                                        CompactListeningStatsSection(
                                                            stats = uiState.listeningStats,
                                                            selectedPeriod = uiState.statsPeriod,
                                                            analyzedCount = uiState.audioAnalyzedCount,
                                                            totalTracksCount = uiState.tracks.size,
                                                            isAnalyzing = uiState.isAnalyzingAudio,
                                                            onSelectPeriod = viewModel::selectStatsPeriod,
                                                            onPlayTrack = { t -> viewModel.playTrack(t, uiState.tracks) },
                                                            onPlayAlbum = { key -> viewModel.playAlbumByKey(key) },
                                                            onOpenTasteProfile = { isTasteProfileDialogOpen = true }
                                                        )
                                                    }
                                                    }
                                                }
                                            }

                                            LibraryTab.TRACKS -> {
                                                if (searchResult.value == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                                                else if (filteredTracks.isEmpty()) EmptyLibraryView(uiState.searchQuery.isNotBlank(), viewModel::loadLocalMusic)
                                                else AdaptiveContentContainer {
                                                LazyColumn(state = mainTracksListState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 76.dp)) {
                                                    when (uiState.trackViewStyle) {
                                                        TrackViewStyle.LIST, TrackViewStyle.COMPACT_LIST -> {
                                                            val isCompact = uiState.trackViewStyle == TrackViewStyle.COMPACT_LIST
                                                            items(filteredTracks, key = { it.id }, contentType = { if (isCompact) "track_compact" else "track" }) { track ->
                                                                TrackListItem(
                                                                    track = track, isSelected = track.id == uiState.currentTrack?.id,
                                                                    isSelectionMode = isSelectionMode, isMultiSelected = track.id in selectedTrackIds,
                                                                    isHighlighted = track.id == highlightedTrackId,
                                                                    compact = isCompact,
                                                                    onClick = { if (isSelectionMode) toggleTrackSelection(track.id) else viewModel.playTrack(track, filteredTracks) },
                                                                    onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); toggleTrackSelection(track.id) },
                                                                    onStartMultiSelect = { selectedTrackIds = selectedTrackIds + track.id },
                                                                    onAddToPlaylist = { tracksForPlaylistDialog = listOf(track) },
                                                                    onShare = { shareAudioTracks(context, listOf(track)) },
                                                                    onDelete = { requestDeleteTracks(listOf(track)) }
                                                                )
                                                            }
                                                        }

                                                        TrackViewStyle.GRID_2 -> {
                                                            items(filteredTrackRows, key = { row -> "tr_${row.first().id}" }, contentType = { "track_grid_row" }) { rowTracks ->
                                                                Row(
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                                ) {
                                                                    rowTracks.forEach { track ->
                                                                        TrackGridCard(
                                                                            track = track,
                                                                            isSelected = track.id == uiState.currentTrack?.id,
                                                                            isSelectionMode = isSelectionMode,
                                                                            isMultiSelected = track.id in selectedTrackIds,
                                                                            isHighlighted = track.id == highlightedTrackId,
                                                                            modifier = Modifier.weight(1f),
                                                                            onClick = { if (isSelectionMode) toggleTrackSelection(track.id) else viewModel.playTrack(track, filteredTracks) },
                                                                            onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); toggleTrackSelection(track.id) },
                                                                            onStartMultiSelect = { selectedTrackIds = selectedTrackIds + track.id },
                                                                            onAddToPlaylist = { tracksForPlaylistDialog = listOf(track) },
                                                                            onShare = { shareAudioTracks(context, listOf(track)) },
                                                                            onDelete = { requestDeleteTracks(listOf(track)) }
                                                                        )
                                                                    }
                                                                    if (rowTracks.size == 1) {
                                                                        Spacer(Modifier.weight(1f))
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                    }
                                                }
                                            }

                                            LibraryTab.ALBUMS -> {
                                                if (albumState.value == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                                                else if (filteredAlbums.isEmpty()) EmptyLibraryView(uiState.searchQuery.isNotBlank(), viewModel::loadLocalMusic)
                                                else when (uiState.albumViewStyle) {
                                                    AlbumViewStyle.GRID_2, AlbumViewStyle.GRID_3 -> {
                                                        val isCompact = uiState.albumViewStyle == AlbumViewStyle.GRID_3
                                                        // Сетка альбомов: 2/3 колонки на телефоне, адаптивное число на планшете
                                                        val preferredAlbumColumns = if (isCompact) 3 else 2
                                                        val albumGridColumns = if (adaptive.isTabletLayout) {
                                                            adaptive.adaptiveGridColumns(
                                                                preferredPhoneColumns = preferredAlbumColumns,
                                                                minItemWidthDp = if (isCompact) 140f else 180f,
                                                                availableWidth = adaptive.contentWidth
                                                            )
                                                        } else preferredAlbumColumns
                                                        AdaptiveContentContainer {
                                                        LazyVerticalGrid(
                                                            columns = GridCells.Fixed(albumGridColumns),
                                                            state = albumGridListState,
                                                            modifier = Modifier.fillMaxSize(),
                                                            contentPadding = PaddingValues(
                                                                start = if (isCompact) 10.dp else 12.dp,
                                                                end = if (isCompact) 10.dp else 12.dp,
                                                                top = 4.dp,
                                                                bottom = 76.dp
                                                            ),
                                                            horizontalArrangement = Arrangement.spacedBy(if (isCompact) 8.dp else 10.dp),
                                                            verticalArrangement = Arrangement.spacedBy(if (isCompact) 8.dp else 10.dp)
                                                        ) {
                                                            items(filteredAlbums, key = { it.key }, contentType = { "album_grid" }) { album ->
                                                                AlbumGridCard(album = album, compact = isCompact) {
                                                                    if (isSearchOpen) { viewModel.onSearchQueryChange(""); isSearchOpen = false }
                                                                    openedAlbumKey = album.key
                                                                }
                                                            }
                                                        }
                                                        }
                                                    }

                                                    AlbumViewStyle.LIST -> {
                                                        AdaptiveContentContainer {
                                                        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 76.dp)) {
                                                            items(filteredAlbums, key = { it.key }, contentType = { "album_list" }) { album ->
                                                                AlbumListItem(album = album) {
                                                                    if (isSearchOpen) { viewModel.onSearchQueryChange(""); isSearchOpen = false }
                                                                    openedAlbumKey = album.key
                                                                }
                                                            }
                                                        }
                                                        }
                                                    }
                                                }
                                            }

                                            LibraryTab.PLAYLISTS -> {
                                                PlaylistsTabView(
                                                    filteredPlaylists, uiState.searchQuery.isNotBlank(),
                                                    resolvePreviewCover = { uiState.previewCover(it) },
                                                    resolveCount = { uiState.trackCountForPlaylist(it) },
                                                    onCreatePlaylist = { pendingTracksForNewPlaylist = emptyList(); isCreatePlaylistDialogOpen = true },
                                                    onOpenPlaylist = { pl ->
                                                        if (isSearchOpen) { viewModel.onSearchQueryChange(""); isSearchOpen = false }
                                                        openedPlaylistId = pl.id
                                                    },
                                                    onRenamePlaylist = { playlistToRename = it },
                                                    onDeletePlaylist = { playlistToDelete = it }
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
            }

            if (isPermanentDrawer) {
                // Планшет в альбоме: постоянная боковая панель слева, разделы всегда под рукой
                Row(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(adaptive.permanentDrawerWidth)
                            .background(MaterialTheme.colorScheme.surface)
                    ) {
                        settingsDrawer()
                    }
                    VerticalDivider(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxHeight()
                    )
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) { libraryContent() }
                }
            } else {
                ModalNavigationDrawer(
                    drawerState = drawerState,
                    gesturesEnabled = drawerGesturesAllowed,
                    drawerContent = settingsDrawer
                ) {
                    if (adaptive.navMode == AdaptiveNavMode.NAVIGATION_RAIL) {
                        // Малый планшет / раскрытая «книжка»: компактная рейка слева, полное меню — по кнопке сверху
                        Row(modifier = Modifier.fillMaxSize()) {
                            AdaptiveNavigationRail(
                                modifier = Modifier.fillMaxHeight(),
                                onOpenMenu = { uiScope.launch { drawerState.open() } },
                                items = listOf(
                                    AdaptiveRailItem(Icons.Rounded.Person, "Аккаунт") { isAccountManagementDialogOpen = true },
                                    AdaptiveRailItem(Icons.Rounded.GraphicEq, "Стриминги") { isStreamingsDialogOpen = true },
                                    AdaptiveRailItem(Icons.Rounded.Equalizer, "Эквалайзер", highlighted = uiState.equalizerState.enabled) { isEqualizerDialogOpen = true },
                                    AdaptiveRailItem(Icons.Rounded.AutoAwesome, "Гача") { isGachaOpen = true },
                                    AdaptiveRailItem(Icons.Rounded.Palette, "Темы") { isThemeDialogOpen = true },
                                    AdaptiveRailItem(Icons.Rounded.Info, "Инфо") { isAboutDialogOpen = true }
                                )
                            )
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) { libraryContent() }
                        }
                    } else {
                        libraryContent()
                    }
                }
            }
        }

        GlitchThemeAmbientOverlay(
            enabled = uiState.appTheme == AppTheme.GLITCH && !isAnyGameOpen && !isFullPlayerOpen
        )

        val immutableQueue = remember(uiState.playbackQueue) { ImmutableQueue(uiState.playbackQueue) }
        if (localPlayerSheet.isVisible && uiState.currentTrack != null) {
            ExpandablePlayerOverlay(
                sheetState = localPlayerSheet,
                containerHeightPx = rootHeightPx
            ) {
                uiState.currentTrack?.let { currentTrack ->
                    FullScreenPlayer(
                        track = currentTrack, isPlaying = uiState.isPlaying, repeatMode = uiState.repeatMode,
                        isShuffleEnabled = uiState.isShuffleEnabled, coverStyle = uiState.coverStyle,
                        controlsLayout = uiState.controlsLayout, coverSwipeDirection = uiState.coverSwipeDirection,
                        isEqualizerEnabled = uiState.equalizerState.enabled, audioQualityLabel = uiState.audioQualityLabel,
                        amoledBlack = uiState.amoledBlack,
                        isGlitchTheme = uiState.appTheme == AppTheme.GLITCH,
                        sleepTimerRemainingMs = uiState.sleepTimerRemainingMs,
                        sleepTimerEndOfTrack = uiState.sleepTimerEndOfTrack,
                        onSetSleepTimerMinutes = { mins ->
                            viewModel.setSleepTimerMinutes(mins)
                            Toast.makeText(
                                context,
                                if (mins > 0) "Таймер сна: $mins мин" else "Таймер сна выключен",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onSetSleepTimerEndOfTrack = {
                            viewModel.setSleepTimerEndOfTrack()
                            Toast.makeText(context, "Пауза после текущего трека", Toast.LENGTH_SHORT).show()
                        },
                        onCancelSleepTimer = {
                            viewModel.cancelSleepTimer()
                            Toast.makeText(context, "Таймер сна выключен", Toast.LENGTH_SHORT).show()
                        },
                        openQueueOnStart = queueOpenRequest,
                        onQueueOpenRequestConsumed = { queueOpenRequest = false },
                        gachaEffectId = gachaState.equippedEffectId,
                        gachaFrameId = gachaState.equippedFrameId,
                        gachaAuraCardId = null,
                        playbackSyncFlow = viewModel.playbackSync, lyrics = uiState.lyrics,
                        isLyricsLoading = uiState.isLyricsLoading, hasLyricsFolder = uiState.hasLyricsFolder,
                        playbackQueue = immutableQueue, currentQueuePosition = uiState.currentQueuePosition,
                        isWaveActive = uiState.isWaveActive || uiState.isYandexWaveActive,
                        localLikedTrackIds = uiState.likedLocalTrackIds,
                        yandexLikedTrackIds = yandexAccountState.likedTrackIds,
                        soundCloudLikedTrackIds = soundCloudAccountState.likedTrackIds,
                        youTubeLikedVideoIds = youTubeAccountState.likedVideoIds,
                        collapseDragModifier = Modifier.playerSheetCollapseDrag(localPlayerSheet, rootHeightPx),
                        onCollapse = { localPlayerSheet.collapse() },
                        onAddToPlaylist = { tracksForPlaylistDialog = listOf(currentTrack) },
                        onToggleTrackLike = ::toggleTrackLikeWithConfirm,
                        onDislikeTrack = { t ->
                            pendingReactionConfirm = "Поставить дизлайк «${t.title}»" to {
                                when (t.source) {
                                    TrackSource.LOCAL, TrackSource.SERVER -> {
                                        viewModel.downvoteTrackAndSkip(t)
                                        Toast.makeText(context, "Дизлайк • трек реже в «Моей волне»", Toast.LENGTH_SHORT).show()
                                    }
                                    TrackSource.YANDEX_MUSIC -> {
                                        YandexMusicManager.dislikeTrack(t)
                                        viewModel.skipNext()
                                        Toast.makeText(context, "Не нравится • переключаю дальше", Toast.LENGTH_SHORT).show()
                                    }
                                    TrackSource.SOUNDCLOUD -> {
                                        SoundCloudManager.unlikeIfLiked(t)
                                        viewModel.skipNext()
                                        Toast.makeText(context, "Пропущено", Toast.LENGTH_SHORT).show()
                                    }
                                    TrackSource.YOUTUBE_MUSIC -> {
                                        YouTubeMusicManager.dislikeTrack(t)
                                        viewModel.skipNext()
                                        Toast.makeText(context, "Не нравится • переключаю дальше", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        },
                        onStartWaveByTrack = { t ->
                            viewModel.startWaveByTrack(t) { msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onOpenAudioOutput = { openSystemAudioOutputSwitcher(context) },
                        onShareTrack = { t -> shareAudioTrack(context, t) },
                        onOpenEqualizer = { isEqualizerDialogOpen = true },
                        onOpenAppearance = { isThemeDialogOpen = true },
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onSkipPrevious = viewModel::skipPrevious,
                        onSwipePrevious = viewModel::skipPreviousImmediate,
                        onSkipNext = viewModel::skipNext,
                        onCycleRepeat = viewModel::cycleRepeatMode,
                        onToggleShuffle = viewModel::toggleShuffle,
                        onSeek = viewModel::seekTo,
                        onPlayQueueItem = viewModel::playQueueItem,
                        onSelectQueueItemPreservingPlayState = viewModel::selectQueueItemPreservingPlayState,
                        onPickLrcFile = { lrcFilePicker.launch(arrayOf("*/*")) },
                        onPickLyricsFolder = { lrcFolderPicker.launch(null) },
                        onOpenLyricsEditor = { isLyricsEditorOpen = true }
                    )
                }
            }
        }

        AnimatedVisibility(visible = isTetrisOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            TetrisScreen(
                currentTrack = uiState.currentTrack,
                isPlaying = uiState.isPlaying,
                appTheme = uiState.appTheme,
                amoledBlack = uiState.amoledBlack,
                gameTheme = uiState.gameTheme,
                gameSecondaryTheme = uiState.gameSecondaryTheme,
                onSelectGameTheme = viewModel::selectGameTheme,
                onSelectGameSecondaryTheme = viewModel::selectGameSecondaryTheme,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext
            ) { isTetrisOpen = false }
        }

        AnimatedVisibility(visible = isSekaiOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            BakaSekaiScreen(
                tracks = uiState.tracks,
                initialTrack = uiState.currentTrack,
                appTheme = uiState.appTheme,
                amoledBlack = uiState.amoledBlack,
                gameTheme = uiState.gameTheme,
                gameSecondaryTheme = uiState.gameSecondaryTheme,
                onSelectGameTheme = viewModel::selectGameTheme,
                onSelectGameSecondaryTheme = viewModel::selectGameSecondaryTheme,
                onPauseMainMusic = { if (uiState.isPlaying) viewModel.togglePlayPause() }
            ) { isSekaiOpen = false }
        }

        AnimatedVisibility(visible = isMinesweeperOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            MinesweeperScreen(
                currentTrack = uiState.currentTrack,
                isPlaying = uiState.isPlaying,
                appTheme = uiState.appTheme,
                amoledBlack = uiState.amoledBlack,
                gameTheme = uiState.gameTheme,
                gameSecondaryTheme = uiState.gameSecondaryTheme,
                onSelectGameTheme = viewModel::selectGameTheme,
                onSelectGameSecondaryTheme = viewModel::selectGameSecondaryTheme,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext
            ) { isMinesweeperOpen = false }
        }

        AnimatedVisibility(visible = isCheckersOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            CheckersScreen(
                currentTrack = uiState.currentTrack,
                isPlaying = uiState.isPlaying,
                appTheme = uiState.appTheme,
                amoledBlack = uiState.amoledBlack,
                gameTheme = uiState.gameTheme,
                gameSecondaryTheme = uiState.gameSecondaryTheme,
                onSelectGameTheme = viewModel::selectGameTheme,
                onSelectGameSecondaryTheme = viewModel::selectGameSecondaryTheme,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext
            ) { isCheckersOpen = false }
        }

        AnimatedVisibility(visible = isChessOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            ChessScreen(
                currentTrack = uiState.currentTrack,
                isPlaying = uiState.isPlaying,
                appTheme = uiState.appTheme,
                amoledBlack = uiState.amoledBlack,
                gameTheme = uiState.gameTheme,
                gameSecondaryTheme = uiState.gameSecondaryTheme,
                onSelectGameTheme = viewModel::selectGameTheme,
                onSelectGameSecondaryTheme = viewModel::selectGameSecondaryTheme,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext
            ) { isChessOpen = false }
        }

        AnimatedVisibility(visible = isBattleshipOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            BattleshipScreen(
                currentTrack = uiState.currentTrack,
                isPlaying = uiState.isPlaying,
                appTheme = uiState.appTheme,
                amoledBlack = uiState.amoledBlack,
                gameTheme = uiState.gameTheme,
                gameSecondaryTheme = uiState.gameSecondaryTheme,
                onSelectGameTheme = viewModel::selectGameTheme,
                onSelectGameSecondaryTheme = viewModel::selectGameSecondaryTheme,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext
            ) { isBattleshipOpen = false }
        }

        AnimatedVisibility(visible = isDinoOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            DinoScreen(
                currentTrack = uiState.currentTrack,
                isPlaying = uiState.isPlaying,
                appTheme = uiState.appTheme,
                amoledBlack = uiState.amoledBlack,
                gameTheme = uiState.gameTheme,
                gameSecondaryTheme = uiState.gameSecondaryTheme,
                onSelectGameTheme = viewModel::selectGameTheme,
                onSelectGameSecondaryTheme = viewModel::selectGameSecondaryTheme,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext
            ) { isDinoOpen = false }
        }

        AnimatedVisibility(visible = isSnakeOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            SnakeScreen(
                currentTrack = uiState.currentTrack,
                isPlaying = uiState.isPlaying,
                appTheme = uiState.appTheme,
                amoledBlack = uiState.amoledBlack,
                gameTheme = uiState.gameTheme,
                gameSecondaryTheme = uiState.gameSecondaryTheme,
                onSelectGameTheme = viewModel::selectGameTheme,
                onSelectGameSecondaryTheme = viewModel::selectGameSecondaryTheme,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext
            ) { isSnakeOpen = false }
        }

        AnimatedVisibility(visible = isDurakOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            DurakScreen(
                currentTrack = uiState.currentTrack,
                isPlaying = uiState.isPlaying,
                appTheme = uiState.appTheme,
                amoledBlack = uiState.amoledBlack,
                gameTheme = uiState.gameTheme,
                gameSecondaryTheme = uiState.gameSecondaryTheme,
                onSelectGameTheme = viewModel::selectGameTheme,
                onSelectGameSecondaryTheme = viewModel::selectGameSecondaryTheme,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext
            ) { isDurakOpen = false }
        }

        AnimatedVisibility(visible = isZombieOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            ZombieShooterScreen(
                currentTrack = uiState.currentTrack,
                isPlaying = uiState.isPlaying,
                appTheme = uiState.appTheme,
                amoledBlack = uiState.amoledBlack,
                gameTheme = uiState.gameTheme,
                gameSecondaryTheme = uiState.gameSecondaryTheme,
                onSelectGameTheme = viewModel::selectGameTheme,
                onSelectGameSecondaryTheme = viewModel::selectGameSecondaryTheme,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext,
                initialTab = zombieInitialTab,
                onSkipPrevious = viewModel::skipPrevious
            ) { isZombieOpen = false }
        }

        AnimatedVisibility(visible = isNamelessDeityOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            // Планшет: арена босса вписывается в «телефонную» пропорцию и центрируется —
            // относительное управление пальцем и расчёты движка остаются исходными
            AdaptiveGameStage(
                aspectRatio = 0.625f,
                modifier = Modifier.fillMaxSize().background(Color(0xFF04050B))
            ) {
                NamelessDeityScreen(
                    appTheme = uiState.appTheme,
                    amoledBlack = uiState.amoledBlack,
                    onPauseMainMusic = { if (uiState.isPlaying) viewModel.togglePlayPause() },
                    onUnlockGlitchTheme = {
                        val bonus = GachaManager.recordBossVictory(context)
                        if (!isGlitchThemeUnlocked) {
                            isGlitchThemeUnlocked = true
                            Toast.makeText(context, "Разблокирована тема GLITCH + $bonus монет!", Toast.LENGTH_LONG).show()
                        } else if (bonus > 0) {
                            Toast.makeText(context, "Награда за босса: +$bonus монет!", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onActivateGlitchTheme = {
                        isGlitchThemeUnlocked = true
                        viewModel.selectTheme(AppTheme.GLITCH)
                        Toast.makeText(context, "Активирована тема G L I T C H // ▓░", Toast.LENGTH_SHORT).show()
                    },
                    onClose = { isNamelessDeityOpen = false }
                )
            }
        }

        AnimatedVisibility(visible = isVisualNovelOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            val batteryPct = remember(isVisualNovelOpen, uiState.currentTrack?.id) {
                runCatching {
                    val bm = context.getSystemService(Context.BATTERY_SERVICE) as? android.os.BatteryManager
                    val lvl = bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
                    if (lvl in 1..100) "$lvl%" else "78%"
                }.getOrDefault("78%")
            }
            val nowTime = remember(isVisualNovelOpen, uiState.currentTrack?.id) {
                java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
            }
            val vnTelemetry = remember(
                nowTime,
                batteryPct,
                uiState.tracks.size,
                uiState.currentTrack?.title,
                uiState.appTheme,
                gachaState.crystals,
                gachaState.ownedItemIds
            ) {
                VnTelemetry(
                    timeText = nowTime,
                    batteryText = batteryPct,
                    tracksCount = uiState.tracks.size,
                    currentTrackTitle = uiState.currentTrack?.title?.takeIf { it.isNotBlank() } ?: "тишина",
                    themeTitle = uiState.appTheme.title,
                    gachaCoins = gachaState.crystals,
                    gachaFiveStarCount = GachaCatalog.ITEMS_5.count { it.id in gachaState.ownedItemIds }
                )
            }
            VisualNovelScreen(
                telemetry = vnTelemetry,
                currentTrackTitle = uiState.currentTrack?.title,
                isPlaying = uiState.isPlaying,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext,
                onClose = { isVisualNovelOpen = false }
            )
        }

        AnimatedVisibility(visible = isGachaOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            GachaScreen(
                currentTrack = uiState.currentTrack,
                isPlaying = uiState.isPlaying,
                currentTheme = uiState.appTheme,
                onApplyTheme = { theme -> viewModel.selectTheme(theme) },
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext,
                onClose = { isGachaOpen = false }
            )
        }

        AnimatedVisibility(visible = isGlobalChatOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            val chatPlaybackSync by viewModel.playbackSync.collectAsStateWithLifecycle()
            var chatLivePosMs by remember { mutableStateOf(0L) }
            val chatLiveDurMs = if (chatPlaybackSync.durationMs > 0L) chatPlaybackSync.durationMs else (uiState.currentTrack?.durationMs ?: 0L)
            LaunchedEffect(chatPlaybackSync, chatLiveDurMs) {
                while (true) {
                    val elapsed = if (chatPlaybackSync.isPlaying) {
                        (android.os.SystemClock.elapsedRealtime() - chatPlaybackSync.anchorRealtimeMs).coerceAtLeast(0L)
                    } else 0L
                    val raw = chatPlaybackSync.anchorPositionMs + elapsed
                    chatLivePosMs = if (chatLiveDurMs > 0L) raw.coerceIn(0L, chatLiveDurMs) else raw.coerceAtLeast(0L)
                    if (!chatPlaybackSync.isPlaying) break
                    kotlinx.coroutines.delay(250L)
                }
            }
            MessengerRootScreen(
                currentTrack = uiState.currentTrack,
                isPlaying = uiState.isPlaying,
                currentPositionMs = chatLivePosMs,
                currentDurationMs = chatLiveDurMs,
                localLibraryTracks = uiState.tracks,
                backgroundCoverEnabled = uiState.backgroundCoverEnabled,
                gachaState = gachaState,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext,
                onSeekTo = viewModel::seekTo,
                onPlayMessengerTracks = { tracks, startIdx ->
                    val playable = MessengerViewModel.buildPlayableAudioTracks(context, tracks)
                    if (playable.isNotEmpty()) {
                        val safeIdx = startIdx.coerceIn(0, playable.lastIndex)
                        viewModel.playTrack(playable[safeIdx], playable)
                        Toast.makeText(context, "Воспроизведение: ${playable[safeIdx].title}", Toast.LENGTH_SHORT).show()
                    }
                },
                onPlayMetadataTrack = { title, artist ->
                    val qTitle = title.trim().lowercase()
                    val qArtist = artist.trim().lowercase()
                    val match = uiState.tracks.firstOrNull {
                        it.title.lowercase() == qTitle && (qArtist.isEmpty() || it.artist.lowercase().contains(qArtist))
                    } ?: uiState.tracks.firstOrNull { it.title.lowercase().contains(qTitle) }
                    if (match != null) {
                        viewModel.playTrack(match)
                        Toast.makeText(context, "Включён трек: ${match.title}", Toast.LENGTH_SHORT).show()
                    } else {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("track", "$artist — $title"))
                        Toast.makeText(context, "Трек не найден на устройстве — название скопировано", Toast.LENGTH_SHORT).show()
                    }
                },
                onOpenGameFromInvite = { gameCode, roomCode ->
                    if (roomCode.isNotBlank()) {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("room_code", roomCode))
                        Toast.makeText(context, "Код комнаты #$roomCode скопирован — вставьте во вкладке Онлайн", Toast.LENGTH_LONG).show()
                    }
                    isGlobalChatOpen = false
                    when (gameCode.uppercase()) {
                        "CHESS" -> isChessOpen = true
                        "CHECKERS" -> isCheckersOpen = true
                        "BATTLESHIP" -> isBattleshipOpen = true
                        else -> isDurakOpen = true
                    }
                },
                onOpenPassport = { isMusicPassportOpen = true },
                onClose = { isGlobalChatOpen = false }
            )
        }

        val activeCommunityMod = remember(activeCommunityGameId) {
            CommunityGamesRegistry.findById(activeCommunityGameId)
        }
        AnimatedVisibility(visible = activeCommunityMod != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            activeCommunityMod?.let { mod ->
                mod.content(
                    CommunityGameLaunchParams(
                        currentTrack = uiState.currentTrack,
                        isPlaying = uiState.isPlaying,
                        appTheme = uiState.appTheme,
                        amoledBlack = uiState.amoledBlack,
                        gameTheme = uiState.gameTheme,
                        gameSecondaryTheme = uiState.gameSecondaryTheme,
                        onSelectGameTheme = viewModel::selectGameTheme,
                        onSelectGameSecondaryTheme = viewModel::selectGameSecondaryTheme,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onSkipNext = viewModel::skipNext,
                        onClose = { activeCommunityGameId = null }
                    )
                )
            }
        }

        if (isEarnCoinsDialogOpen) {
            GachaEarnCoinsDialog(
                state = gachaState,
                onClaimDaily = {
                    val reward = GachaManager.claimDailyCheckIn(context)
                    if (reward > 0) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        Toast.makeText(context, "+$reward монет получено!", Toast.LENGTH_SHORT).show()
                    }
                },
                onClaimQuest = { qId ->
                    val reward = GachaManager.claimQuest(context, qId)
                    if (reward > 0) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        Toast.makeText(context, "+$reward монет за задание!", Toast.LENGTH_SHORT).show()
                    }
                },
                onOpenBanners = {
                    isEarnCoinsDialogOpen = false
                    isGachaOpen = true
                },
                onDismiss = { isEarnCoinsDialogOpen = false }
            )
        }

        if (isWaveSettingsDialogOpen) {
            val foldersList = remember(uiState.tracks) { uiState.folders }
            WaveSettingsDialog(
                settings = uiState.waveSettings,
                folders = foldersList,
                playlists = uiState.playlists,
                onUpdateSettings = { newSettings ->
                    viewModel.updateWaveSettings(newSettings, restartImmediately = true)
                },
                onRefreshWave = {
                    viewModel.startMyWave(uiState.waveSettings.mode)
                    isWaveSettingsDialogOpen = false
                },
                onDismiss = { isWaveSettingsDialogOpen = false }
            )
        }

        if (isTasteProfileDialogOpen) {
            TasteProfileDialog(
                profile = uiState.tasteProfile,
                analyzedCount = uiState.audioAnalyzedCount,
                totalTracksCount = uiState.tracks.size,
                isAnalyzing = uiState.isAnalyzingAudio,
                onRestoreDownvoted = { trackId ->
                    viewModel.restoreDownvotedTrack(trackId)
                    Toast.makeText(context, "Вес трека восстановлен", Toast.LENGTH_SHORT).show()
                },
                onRemoveLiked = viewModel::removeLikedTrack,
                onRescanAudioProfiles = {
                    viewModel.rescanAudioProfiles()
                    Toast.makeText(context, "Запущено фоновое DSP-сканирование", Toast.LENGTH_SHORT).show()
                },
                onResetStats = {
                    viewModel.resetWaveStats()
                    Toast.makeText(context, "История и статистика вкусов очищены", Toast.LENGTH_SHORT).show()
                },
                onOpenMusicPassport = {
                    isTasteProfileDialogOpen = false
                    isMusicPassportOpen = true
                },
                onDismiss = { isTasteProfileDialogOpen = false }
            )
        }

        if (isMusicPassportOpen) {
            MusicPassportDialog(
                tracks = uiState.tracks,
                gachaState = gachaState,
                appTheme = uiState.appTheme,
                amoledBlack = uiState.amoledBlack,
                onDismiss = { isMusicPassportOpen = false }
            )
        }

        if (legacyDeleteConfirmTracks.isNotEmpty()) {
            val count = legacyDeleteConfirmTracks.size
            AlertDialog(
                onDismissRequest = { legacyDeleteConfirmTracks = emptyList() },
                title = { Text(if (count == 1) "Удалить трек?" else "Удалить треки ($count)?") },
                text = {
                    Text(
                        if (count == 1) "Файл «${legacyDeleteConfirmTracks.first().title}» будет безвозвратно удалён с устройства."
                        else "Выбранные аудиофайлы ($count шт.) будут безвозвратно удалены с устройства."
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val list = legacyDeleteConfirmTracks
                            legacyDeleteConfirmTracks = emptyList()
                            runLegacyDeleteQueue(list)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) { Text("Удалить") }
                },
                dismissButton = { TextButton(onClick = { legacyDeleteConfirmTracks = emptyList() }) { Text("Отмена") } }
            )
        }

        if (isArcadeDialogOpen) {
            val arcadeTabs = remember { listOf("Одиночные", "Мультиплеер", "От сообщества") }
            val arcadePagerState = rememberPagerState(initialPage = 0, pageCount = { arcadeTabs.size })
            val soloScrollState = rememberScrollState()
            val multiScrollState = rememberScrollState()
            val communityScrollState = rememberScrollState()
            val bossSwipeTracker = remember(isArcadeDialogOpen) { ArcadeSecretSwipeTracker() }
            val novelSwipeTracker = remember(isArcadeDialogOpen) { ArcadeSecretSwipeTracker() }
            var secretBossSwipeCount by remember(isArcadeDialogOpen) { mutableIntStateOf(0) }
            var secretNovelSwipeCount by remember(isArcadeDialogOpen) { mutableIntStateOf(0) }
            val arcadeScope = rememberCoroutineScope()
            val density = LocalDensity.current
            val arcadeHaptic = LocalHapticFeedback.current
            var playersByGame by remember(isArcadeDialogOpen) { mutableStateOf<Map<String, Int>?>(null) }
            var onlineLoadedOnce by remember(isArcadeDialogOpen) { mutableStateOf(false) }

            LaunchedEffect(isArcadeDialogOpen) {
                while (isArcadeDialogOpen) {
                    val fetched = withContext(Dispatchers.IO) {
                        OnlineServerConfig.fetchPlayersByGame(OnlineServerConfig.DEFAULT_SERVER_ADDRESS)
                    }
                    playersByGame = fetched
                    onlineLoadedOnce = true
                    delay(5_000L)
                }
            }

            fun multiplayerOnlineCount(gameKey: String): Int = playersByGame?.get(gameKey) ?: 0
            val totalOnlineGamesPlayers = remember(playersByGame) {
                val m = playersByGame ?: return@remember 0
                (m["DURAK"] ?: 0) + (m["CHESS"] ?: 0) + (m["CHECKERS"] ?: 0) + (m["BATTLESHIP"] ?: 0) + (m["ZOMBIE"] ?: 0)
            }
            val swipeThresholdPx = with(density) { 42.dp.toPx() }
            val arcadeDialogBg = AlertDialogDefaults.containerColor

            fun registerBottomUpwardSwipe(deltaUpPx: Float) {
                if (bossSwipeTracker.onUpwardOverscroll(deltaUpPx, swipeThresholdPx)) {
                    secretBossSwipeCount = bossSwipeTracker.swipeCount
                    arcadeHaptic.performHapticFeedback(
                        if (bossSwipeTracker.isUnlocked) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
                    )
                    if (bossSwipeTracker.isUnlocked) {
                        arcadeScope.launch {
                            delay(90)
                            soloScrollState.animateScrollTo(soloScrollState.maxValue)
                        }
                    }
                }
            }

            fun registerTopDownwardSwipe(deltaDownPx: Float) {
                if (novelSwipeTracker.onDownwardOverscroll(deltaDownPx, swipeThresholdPx)) {
                    secretNovelSwipeCount = novelSwipeTracker.swipeCount
                    arcadeHaptic.performHapticFeedback(
                        if (novelSwipeTracker.isUnlocked) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
                    )
                    if (novelSwipeTracker.isUnlocked) {
                        arcadeScope.launch {
                            delay(90)
                            soloScrollState.animateScrollTo(0)
                        }
                    }
                }
            }

            val arcadeNestedScroll = remember(bossSwipeTracker, novelSwipeTracker, swipeThresholdPx, soloScrollState) {
                object : NestedScrollConnection {
                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource
                    ): Offset {
                        if (source == NestedScrollSource.UserInput) {
                            if (available.y < 0f &&
                                soloScrollState.value >= (soloScrollState.maxValue - 8).coerceAtLeast(0)
                            ) {
                                registerBottomUpwardSwipe(-available.y)
                            } else if (available.y > 0f && soloScrollState.value <= 8) {
                                registerTopDownwardSwipe(available.y)
                            }
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        bossSwipeTracker.onGestureEnd()
                        novelSwipeTracker.onGestureEnd()
                        return Velocity.Zero
                    }
                }
            }

            AlertDialog(
                onDismissRequest = { isArcadeDialogOpen = false },
                containerColor = arcadeDialogBg,
                title = {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Игры",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { isGlobalLeaderboardOpen = true }, modifier = Modifier.size(34.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.EmojiEvents,
                                contentDescription = "Рейтинг",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                text = {
                    @Composable
                    fun CompactGameItem(
                        icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
                        iconRes: Int? = null,
                        title: String,
                        subtitle: String,
                        onClick: () -> Unit
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onClick)
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (iconRes != null) {
                                    // Однотонный вектор: цвет задаёт текущая тема
                                    Icon(
                                        painter = painterResource(iconRes),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                } else if (icon != null) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    @Composable
                    fun OnlineGameGridCard(
                        iconRes: Int,
                        title: String,
                        gameKey: String,
                        modifier: Modifier = Modifier,
                        onClick: () -> Unit
                    ) {
                        val isOffline = onlineLoadedOnce && playersByGame == null
                        val count = multiplayerOnlineCount(gameKey)
                        val statusColor = when {
                            count > 0 -> Color(0xFF6CDBAA)
                            isOffline -> MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        val statusLabel = when {
                            !onlineLoadedOnce -> "Загрузка..."
                            isOffline -> "Нет связи"
                            count > 0 -> "$count играют"
                            else -> "Свободно"
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (count > 0) Color(0xFF6CDBAA).copy(alpha = 0.35f)
                                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
                            ),
                            modifier = modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onClick)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 11.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    // Однотонный вектор: цвет задаёт текущая тема
                                    Icon(
                                        painter = painterResource(iconRes),
                                        contentDescription = title,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (count > 0) Color(0xFF6CDBAA)
                                                    else statusColor.copy(alpha = 0.45f)
                                                )
                                        )
                                        Text(
                                            text = statusLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = statusColor,
                                            fontWeight = if (count > 0) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val dividerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)

                    Column(modifier = Modifier.fillMaxWidth()) {
                        CenteredSwipeTabBar(
                            titles = arcadeTabs,
                            pagerState = arcadePagerState,
                            fadeColor = arcadeDialogBg,
                            activeFontSize = 13.sp,
                            inactiveScale = 0.86f,
                            itemSpacing = 12.dp,
                            barHeight = 24.dp,
                            onSelectTab = { idx ->
                                arcadeScope.launch { arcadePagerState.animateScrollToPage(idx) }
                            }
                        )
                        Spacer(Modifier.height(6.dp))

                        HorizontalPager(
                            state = arcadePagerState,
                            beyondViewportPageCount = 1,
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.fillMaxWidth()
                        ) { page ->
                            when (page) {
                                0 -> Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 290.dp)
                                        .nestedScroll(arcadeNestedScroll)
                                        .pointerInput(isArcadeDialogOpen) {
                                            awaitEachGesture {
                                                var prevPos: Offset? = null
                                                while (true) {
                                                    val event = awaitPointerEvent(PointerEventPass.Final)
                                                    val pressed = event.changes.firstOrNull { it.pressed }
                                                    if (pressed == null) {
                                                        bossSwipeTracker.onGestureEnd()
                                                        novelSwipeTracker.onGestureEnd()
                                                        break
                                                    }
                                                    val curPos = pressed.position
                                                    val last = prevPos
                                                    if (last != null && soloScrollState.maxValue == 0) {
                                                        val dx = curPos.x - last.x
                                                        val dyUp = last.y - curPos.y
                                                        if (abs(dyUp) >= abs(dx)) {
                                                            if (dyUp > 0f) {
                                                                registerBottomUpwardSwipe(dyUp)
                                                            } else if (dyUp < 0f) {
                                                                registerTopDownwardSwipe(-dyUp)
                                                            }
                                                        }
                                                    }
                                                    prevPos = curPos
                                                }
                                            }
                                        }
                                        .verticalScroll(soloScrollState)
                                ) {
                                    if (secretNovelSwipeCount >= ArcadeSecretSwipeTracker.REQUIRED_SWIPES) {
                                        CompactGameItem(icon = Icons.Rounded.MenuBook, title = "Визуальная новелла", subtitle = "Baka Backer • 5 дней • 7 концовок") {
                                            GachaManager.recordMiniGamePlayed(context)
                                            isArcadeDialogOpen = false; isVisualNovelOpen = true
                                        }
                                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                                    }
                                    CompactGameItem(icon = Icons.Rounded.Piano, title = "Baka Sekai (4K)", subtitle = "Ритм-игра • 4 клавиши • 4 сложности") {
                                        GachaManager.recordMiniGamePlayed(context)
                                        isArcadeDialogOpen = false; isSekaiOpen = true
                                    }
                                    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                                    CompactGameItem(icon = Icons.Rounded.GridView, title = "Тетрис", subtitle = "Классический тетрис • Автосохранение") {
                                        GachaManager.recordMiniGamePlayed(context)
                                        isArcadeDialogOpen = false; isTetrisOpen = true
                                    }
                                    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                                    CompactGameItem(icon = Icons.Rounded.Flag, title = "Сапёр", subtitle = "3 сложности • Безопасный первый ход") {
                                        GachaManager.recordMiniGamePlayed(context)
                                        isArcadeDialogOpen = false; isMinesweeperOpen = true
                                    }
                                    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                                    CompactGameItem(icon = Icons.Rounded.DirectionsRun, title = "Гугл Динозаврик", subtitle = "Классика и Турбо • День и ночь") {
                                        GachaManager.recordMiniGamePlayed(context)
                                        isArcadeDialogOpen = false; isDinoOpen = true
                                    }
                                    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                                    CompactGameItem(icon = Icons.Rounded.Gesture, title = "Змейка", subtitle = "Классика, Без стен и Турбо") {
                                        GachaManager.recordMiniGamePlayed(context)
                                        isArcadeDialogOpen = false; isSnakeOpen = true
                                    }
                                    if (secretBossSwipeCount >= ArcadeSecretSwipeTracker.REQUIRED_SWIPES) {
                                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                                        CompactGameItem(icon = Icons.Rounded.QuestionMark, title = "Безымянное Б▓ж░ство", subtitle = "Секретный босс • Награда: тема GLITCH") {
                                            isArcadeDialogOpen = false; isNamelessDeityOpen = true
                                        }
                                    }
                                }

                                1 -> Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = if (adaptive.isTabletLayout && adaptive.heightDp >= 600.dp) 344.dp else 290.dp)
                                        .verticalScroll(multiScrollState),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 2.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Онлайн-игры",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        val summaryText = when {
                                            !onlineLoadedOnce -> "Проверка..."
                                            playersByGame == null -> "Сервер оффлайн"
                                            totalOnlineGamesPlayers > 0 -> "$totalOnlineGamesPlayers в сети"
                                            else -> "Комнаты свободны"
                                        }
                                        Text(
                                            text = summaryText,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = if (totalOnlineGamesPlayers > 0) Color(0xFF6CDBAA) else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = if (totalOnlineGamesPlayers > 0) FontWeight.Bold else FontWeight.Normal
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OnlineGameGridCard(
                                            iconRes = SharedR.drawable.ic_game_durak,
                                            title = "Дурак",
                                            gameKey = "DURAK",
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            GachaManager.recordMiniGamePlayed(context)
                                            isArcadeDialogOpen = false; isDurakOpen = true
                                        }
                                        OnlineGameGridCard(
                                            iconRes = SharedR.drawable.ic_game_chess,
                                            title = "Шахматы",
                                            gameKey = "CHESS",
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            GachaManager.recordMiniGamePlayed(context)
                                            isArcadeDialogOpen = false; isChessOpen = true
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OnlineGameGridCard(
                                            iconRes = SharedR.drawable.ic_game_checkers,
                                            title = "Шашки",
                                            gameKey = "CHECKERS",
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            GachaManager.recordMiniGamePlayed(context)
                                            isArcadeDialogOpen = false; isCheckersOpen = true
                                        }
                                        OnlineGameGridCard(
                                            iconRes = SharedR.drawable.ic_game_battleship,
                                            title = "Морской бой",
                                            gameKey = "BATTLESHIP",
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            GachaManager.recordMiniGamePlayed(context)
                                            isArcadeDialogOpen = false; isBattleshipOpen = true
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OnlineGameGridCard(
                                            iconRes = SharedR.drawable.ic_game_arcade,
                                            title = "Зомби-шутер",
                                            gameKey = "ZOMBIE",
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            GachaManager.recordMiniGamePlayed(context)
                                            zombieInitialTab = ZombieScreenTab.LOBBY
                                            isArcadeDialogOpen = false; isZombieOpen = true
                                        }
                                        Spacer(Modifier.weight(1f))
                                    }
                                }

                                else -> Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 290.dp)
                                        .verticalScroll(communityScrollState)
                                ) {
                                    if (CommunityGamesRegistry.ALL.isEmpty()) {
                                        CommunityGamesEmptyCard(
                                            onOpenTelegram = {
                                                isArcadeDialogOpen = false
                                                runCatching {
                                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(UPDATES_TELEGRAM_URL))
                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    context.startActivity(intent)
                                                }.onFailure {
                                                    Toast.makeText(context, "Не удалось открыть ссылку", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        )
                                    } else {
                                        CommunityGamesRegistry.ALL.forEachIndexed { idx, mod ->
                                            if (idx > 0) {
                                                HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                                            }
                                            CompactGameItem(icon = mod.icon, title = mod.title, subtitle = mod.listSubtitle) {
                                                GachaManager.recordMiniGamePlayed(context)
                                                isArcadeDialogOpen = false
                                                activeCommunityGameId = mod.id
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { isArcadeDialogOpen = false }) { Text("Закрыть") } }
            )
        }

        if (isGlobalLeaderboardOpen) {
            GlobalLeaderboardDialog(
                onDismiss = { isGlobalLeaderboardOpen = false }
            )
        }

        if (isAccountManagementDialogOpen) {
            BakaAccountDialog(
                allowFullManagement = true,
                onDismiss = { isAccountManagementDialogOpen = false }
            )
        }

        if (isGameThemeDialogOpen) {
            GameThemeSettingsDialog(
                currentStyle = uiState.gameTheme,
                currentSecondaryTheme = uiState.gameSecondaryTheme,
                amoledBlack = uiState.amoledBlack,
                onSelectStyle = viewModel::selectGameTheme,
                onSelectSecondaryTheme = viewModel::selectGameSecondaryTheme,
                onDismiss = { isGameThemeDialogOpen = false }
            )
        }

        if (isMemeSoundDialogOpen) {
            val hasCustom = remember(isMemeSoundDialogOpen) { MemeSoundPlayer.hasCustomSound(context) }
            AlertDialog(
                onDismissRequest = { isMemeSoundDialogOpen = false },
                title = { Text("Мемный звук логотипа") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (hasCustom) "Сейчас установлен ваш собственный звук."
                            else "Сейчас играет встроенный звук (или meme_sound из res/raw). Можно выбрать любой .mp3 / .wav / .ogg с телефона!",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = { isMemeSoundDialogOpen = false; memeSoundPicker.launch(arrayOf("audio/*")) }, modifier = Modifier.fillMaxWidth()) { Text("Выбрать свой мемный звук") }
                        FilledTonalButton(onClick = { MemeSoundPlayer.play(context) }, modifier = Modifier.fillMaxWidth()) { Text("Проверить звук") }
                        if (hasCustom) {
                            OutlinedButton(
                                onClick = {
                                    MemeSoundPlayer.clearCustomSound(context)
                                    Toast.makeText(context, "Сброшено на звук по умолчанию", Toast.LENGTH_SHORT).show()
                                    isMemeSoundDialogOpen = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Вернуть звук по умолчанию") }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { isMemeSoundDialogOpen = false }) { Text("Закрыть") } }
            )
        }

        if (isStreamingsDialogOpen) {
            StreamingsDialog(
                onOpenServer = {
                    isStreamingsDialogOpen = false
                    openedAlbumKey = null
                    openedPlaylistId = null
                    isSearchOpen = false
                    viewModel.onSearchQueryChange("")
                    uiScope.launch { libraryPagerState.animateScrollToPage(visibleLibraryTabs.indexOf(LibraryTab.SERVER)) }
                },
                yandexAccountState = yandexAccountState,
                spotifyAccountState = spotifyAccountState,
                soundCloudAccountState = soundCloudAccountState,
                onLoginYandexMusic = {
                    isStreamingsDialogOpen = false
                    isYandexAuthDialogOpen = true
                },
                onOpenYandexTab = {
                    isStreamingsDialogOpen = false
                    val idx = visibleLibraryTabs.indexOf(LibraryTab.YANDEX_MUSIC)
                    if (idx >= 0) {
                        openedAlbumKey = null
                        openedPlaylistId = null
                        uiScope.launch { libraryPagerState.animateScrollToPage(idx) }
                    }
                },
                onLogoutYandexMusic = {
                    YandexMusicManager.logout(context)
                    Toast.makeText(context, "Вы вышли из Яндекс Музыки (аккаунт запомнен)", Toast.LENGTH_SHORT).show()
                },
                onReconnectYandexMusic = {
                    YandexMusicManager.reconnectLastAccount(
                        context = context,
                        onSuccess = {
                            isStreamingsDialogOpen = false
                            Toast.makeText(context, "С возвращением в Яндекс Музыку!", Toast.LENGTH_SHORT).show()
                        },
                        onNeedInteractiveAuth = {
                            isStreamingsDialogOpen = false
                            isYandexAuthDialogOpen = true
                        }
                    )
                },
                onSwitchYandexMusic = {
                    YandexMusicManager.switchAccount(context)
                    isStreamingsDialogOpen = false
                    isYandexAuthDialogOpen = true
                },
                onLoginSpotify = {
                    isStreamingsDialogOpen = false
                    isSpotifyAuthDialogOpen = true
                },
                onOpenSpotifyTab = {
                    isStreamingsDialogOpen = false
                    val idx = visibleLibraryTabs.indexOf(LibraryTab.SPOTIFY)
                    if (idx >= 0) {
                        openedAlbumKey = null
                        openedPlaylistId = null
                        uiScope.launch { libraryPagerState.animateScrollToPage(idx) }
                    }
                },
                onLogoutSpotify = {
                    SpotifyManager.logout(context)
                    Toast.makeText(context, "Вы вышли из Spotify (аккаунт запомнен)", Toast.LENGTH_SHORT).show()
                },
                onReconnectSpotify = {
                    SpotifyManager.reconnectLastAccount(
                        context = context,
                        onSuccess = {
                            isStreamingsDialogOpen = false
                            Toast.makeText(context, "С возвращением в Spotify!", Toast.LENGTH_SHORT).show()
                        },
                        onNeedInteractiveAuth = {
                            isStreamingsDialogOpen = false
                            isSpotifyAuthDialogOpen = true
                        }
                    )
                },
                onSwitchSpotify = {
                    SpotifyManager.switchAccount(context)
                    isStreamingsDialogOpen = false
                    isSpotifyAuthDialogOpen = true
                },
                onLoginSoundCloud = {
                    isStreamingsDialogOpen = false
                    isSoundCloudAuthDialogOpen = true
                },
                onOpenSoundCloudTab = {
                    isStreamingsDialogOpen = false
                    val idx = visibleLibraryTabs.indexOf(LibraryTab.SOUNDCLOUD)
                    if (idx >= 0) {
                        openedAlbumKey = null
                        openedPlaylistId = null
                        uiScope.launch { libraryPagerState.animateScrollToPage(idx) }
                    }
                },
                onLogoutSoundCloud = {
                    SoundCloudManager.logout(context)
                    Toast.makeText(context, "Вы вышли из SoundCloud (аккаунт запомнен)", Toast.LENGTH_SHORT).show()
                },
                onReconnectSoundCloud = {
                    SoundCloudManager.reconnectLastAccount(
                        context = context,
                        onSuccess = {
                            isStreamingsDialogOpen = false
                            Toast.makeText(context, "С возвращением в SoundCloud!", Toast.LENGTH_SHORT).show()
                        },
                        onNeedInteractiveAuth = {
                            isStreamingsDialogOpen = false
                            isSoundCloudAuthDialogOpen = true
                        }
                    )
                },
                onSwitchSoundCloud = {
                    SoundCloudManager.switchAccount(context)
                    isStreamingsDialogOpen = false
                    isSoundCloudAuthDialogOpen = true
                },
                youTubeAccountState = youTubeAccountState,
                onLoginYouTubeMusic = {
                    isStreamingsDialogOpen = false
                    isYouTubeAuthDialogOpen = true
                },
                onOpenYouTubeTab = {
                    isStreamingsDialogOpen = false
                    val idx = visibleLibraryTabs.indexOf(LibraryTab.YOUTUBE_MUSIC)
                    if (idx >= 0) {
                        openedAlbumKey = null
                        openedPlaylistId = null
                        uiScope.launch { libraryPagerState.animateScrollToPage(idx) }
                    }
                },
                onLogoutYouTubeMusic = {
                    YouTubeMusicManager.logout(context)
                    Toast.makeText(context, "Вы вышли из YouTube Music (аккаунт запомнен)", Toast.LENGTH_SHORT).show()
                },
                onReconnectYouTubeMusic = {
                    YouTubeMusicManager.reconnectLastAccount(
                        context = context,
                        onSuccess = {
                            isStreamingsDialogOpen = false
                            Toast.makeText(context, "С возвращением в YouTube Music!", Toast.LENGTH_SHORT).show()
                        },
                        onNeedInteractiveAuth = {
                            isStreamingsDialogOpen = false
                            isYouTubeAuthDialogOpen = true
                        }
                    )
                },
                onSwitchYouTubeMusic = {
                    YouTubeMusicManager.switchAccount(context)
                    isStreamingsDialogOpen = false
                    isYouTubeAuthDialogOpen = true
                },
                onDiagnoseYouTubeMusic = {
                    isStreamingsDialogOpen = false
                    isYouTubeDiagnosticsOpen = true
                },
                onDismiss = { isStreamingsDialogOpen = false }
            )
        }

        if (isSpotifyAuthDialogOpen) {
            SpotifyAuthDialog(
                state = spotifyAccountState,
                onStartOAuth = { clientId ->
                    SpotifyManager.startOAuthLogin(context, clientId)
                },
                onDismiss = { isSpotifyAuthDialogOpen = false }
            )
        }

        if (isSoundCloudAuthDialogOpen) {
            SoundCloudAuthDialog(
                isLoading = soundCloudAccountState.isLoadingAuth,
                errorText = soundCloudAccountState.authError,
                onTokenCaptured = { token ->
                    SoundCloudManager.loginWithToken(context, token) {
                        isSoundCloudAuthDialogOpen = false
                        Toast.makeText(context, "SoundCloud подключён! Вкладка добавлена слева от «Моей волны»", Toast.LENGTH_LONG).show()
                    }
                },
                onDismiss = { isSoundCloudAuthDialogOpen = false }
            )
        }

        if (isYouTubeAuthDialogOpen) {
            YouTubeMusicAuthDialog(
                isLoading = youTubeAccountState.isLoadingAuth,
                errorText = youTubeAccountState.authError,
                onCookiesCaptured = { cookieHeader ->
                    YouTubeMusicManager.loginWithCookies(context, cookieHeader) {
                        isYouTubeAuthDialogOpen = false
                        Toast.makeText(context, "YouTube Music подключён! Вкладка добавлена слева от «Моей волны»", Toast.LENGTH_LONG).show()
                    }
                },
                onDismiss = { isYouTubeAuthDialogOpen = false }
            )
        }

        if (isYouTubeDiagnosticsOpen) {
            YouTubeDiagnosticsDialog(onDismiss = { isYouTubeDiagnosticsOpen = false })
        }

        pendingReactionConfirm?.let { (description, action) ->
            AlertDialog(
                onDismissRequest = { pendingReactionConfirm = null },
                title = { Text("Уверены?", fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            pendingReactionConfirm = null
                            action()
                        }
                    ) {
                        Text("Да")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingReactionConfirm = null }) {
                        Text("Отмена")
                    }
                }
            )
        }

        if (isYandexAuthDialogOpen) {
            YandexAuthDialog(
                isLoading = yandexAccountState.isLoadingAuth,
                errorText = yandexAccountState.authError,
                onTokenCaptured = { token ->
                    YandexMusicManager.loginWithToken(context, token) {
                        isYandexAuthDialogOpen = false
                        Toast.makeText(context, "Яндекс Музыка подключена! Вкладка добавлена слева от «Моей волны»", Toast.LENGTH_LONG).show()
                    }
                },
                onDismiss = { isYandexAuthDialogOpen = false }
            )
        }

        if (isAboutDialogOpen) {
            AboutAppDialog(
                appVersion = appVersion,
                onCheckUpdates = {
                    isAboutDialogOpen = false
                    isUpdateDialogOpen = true
                },
                onOpenTelegram = {
                    runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(UPDATES_TELEGRAM_URL))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                    }.onFailure {
                        Toast.makeText(context, "Не удалось открыть ссылку", Toast.LENGTH_SHORT).show()
                    }
                },
                onDismiss = { isAboutDialogOpen = false }
            )
        }

        if (isUpdateDialogOpen) {
            AppUpdateDialog(
                currentVersion = appVersion,
                onOpenTelegram = {
                    runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(UPDATES_TELEGRAM_URL))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                    }.onFailure {
                        Toast.makeText(context, "Не удалось открыть ссылку", Toast.LENGTH_SHORT).show()
                    }
                },
                onDismiss = { isUpdateDialogOpen = false }
            )
        }

        if (isThemeDialogOpen) {
            AppearancePickerDialog(
                currentTheme = uiState.appTheme,
                amoledBlack = uiState.amoledBlack,
                vividTheme = uiState.vividTheme,
                isGlitchUnlocked = isGlitchThemeUnlocked,
                ownedGachaCardIds = gachaState.ownedItemIds,
                currentCoverStyle = uiState.coverStyle,
                currentControlsLayout = uiState.controlsLayout,
                currentSwipeDirection = uiState.coverSwipeDirection,
                currentAlbumViewStyle = uiState.albumViewStyle,
                currentTrackViewStyle = uiState.trackViewStyle,
                onSelectTheme = { newTheme ->
                    if (newTheme.requiresSecretBossVictory && !isGlitchThemeUnlocked) {
                        Toast.makeText(context, "Победите Безымянное Б▓ж░ство, чтобы открыть тему GLITCH!", Toast.LENGTH_SHORT).show()
                        false
                    } else if (uiState.appTheme == AppTheme.TETO && newTheme != AppTheme.TETO) {
                        pendingThemeAfterTeto = newTheme
                        false
                    } else {
                        viewModel.selectTheme(newTheme)
                        true
                    }
                },
                onToggleVividTheme = { enabled ->
                    viewModel.setVividTheme(enabled)
                    Toast.makeText(
                        context,
                        if (enabled) "Сочная версия активирована!" else "Обычные цвета возвращены",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onToggleAmoledBlack = viewModel::setAmoledBlack,
                backgroundCoverEnabled = uiState.backgroundCoverEnabled,
                onToggleBackgroundCover = viewModel::setBackgroundCoverEnabled,
                onSelectCoverStyle = viewModel::selectCoverStyle,
                onSelectControlsLayout = viewModel::selectControlsLayout,
                onSelectSwipeDirection = viewModel::selectCoverSwipeDirection,
                onSelectAlbumViewStyle = viewModel::selectAlbumViewStyle,
                onSelectTrackViewStyle = viewModel::selectTrackViewStyle,
                onDismiss = { isThemeDialogOpen = false }
            )
        }

        if (isAppIconDialogOpen) {
            AppIconPickerDialog(
                currentAppIcon = currentAppIcon,
                onSelectIcon = { iconOption ->
                    if (AppIconManager.applyIcon(context, iconOption)) {
                        currentAppIcon = iconOption
                        Toast.makeText(
                            context,
                            "Иконка «${iconOption.title}» применена!",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onDismiss = { isAppIconDialogOpen = false }
            )
        }

        // Пасхалка: вопрос при попытке уйти с темы Касане Тето
        pendingThemeAfterTeto?.let { targetTheme ->
            AlertDialog(
                onDismissRequest = { pendingThemeAfterTeto = null },
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = Color(0xFFE63956),
                        modifier = Modifier.size(30.dp)
                    )
                },
                title = {
                    Text(
                        text = "Вы любите Касане Тето?",
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = "Ты правда хочешь сменить её тему прямо сейчас? Подумай хорошо...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            pendingThemeAfterTeto = null
                            viewModel.selectTheme(targetTheme)
                            Toast.makeText(context, "На этот раз прощаю...", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFE63956),
                            contentColor = Color.White
                        )
                    ) {
                        Text("Да")
                    }
                },
                dismissButton = {
                    OutlinedButton(
                        onClick = {
                            pendingThemeAfterTeto = null
                            isThemeDialogOpen = false
                            localPlayerSheet.snapCollapsed()
                            if (uiState.isPlaying) viewModel.togglePlayPause()
                            isTetoShutdownPrankActive = true
                        }
                    ) {
                        Text("Нет")
                    }
                }
            )
        }

        if (isEqualizerDialogOpen) {
            EqualizerDialog(
                eqState = uiState.equalizerState,
                onToggleEnabled = viewModel::setEqualizerEnabled,
                onBypassPreviewChange = viewModel::setEqualizerBypassPreview,
                onSelectPreset = viewModel::selectEqualizerPreset,
                onBandChange = viewModel::setEqualizerBandLevel,
                onPreampChange = viewModel::setEqualizerPreampMb,
                onAutoHeadroomChange = viewModel::setEqualizerAutoHeadroom,
                onBassBoostChange = viewModel::setBassBoostStrength,
                onStereoWidthChange = viewModel::setEqualizerStereoWidth,
                onClarityChange = viewModel::setEqualizerClarity,
                onBalanceChange = viewModel::setEqualizerBalance,
                onReset = viewModel::resetEqualizer,
                onDismiss = { isEqualizerDialogOpen = false },
                onOpenHiFiDriver = { isHiFiDriverDialogOpen = true }
            )
        }

        if (isHiFiDriverDialogOpen) {
            HiFiAudioDriverDialog(
                context = context,
                trackQualityLabel = uiState.audioQualityLabel,
                onDismiss = { isHiFiDriverDialogOpen = false }
            )
        }

        if (isAlarmDialogOpen) {
            AlarmConfigDialog(
                uiState.alarmConfig, uiState.tracks,
                onSave = { viewModel.saveAlarmConfig(it); isAlarmDialogOpen = false },
                onTestNow = { viewModel.testAlarmNow(it); isAlarmDialogOpen = false },
                onDismiss = { isAlarmDialogOpen = false }
            )
        }

        val lyricsTrack = uiState.currentTrack
        if (isLyricsEditorOpen && lyricsTrack != null) {
            LyricsEditorDialog(
                lyricsTrack.title, uiState.lyrics?.rawText.orEmpty(),
                onSave = { viewModel.saveManualLyrics(it); isLyricsEditorOpen = false },
                onDismiss = { isLyricsEditorOpen = false }
            )
        }

        if (tracksForPlaylistDialog.isNotEmpty()) {
            AddToPlaylistDialog(
                tracks = tracksForPlaylistDialog, playlists = uiState.playlists, resolveCount = { uiState.trackCountForPlaylist(it) },
                onSelectPlaylist = { pl ->
                    if (tracksForPlaylistDialog.size == 1) {
                        viewModel.toggleTrackInPlaylist(pl.id, tracksForPlaylistDialog.first().id)
                    } else {
                        viewModel.addTracksToPlaylist(pl.id, tracksForPlaylistDialog.map { it.id })
                        Toast.makeText(context, "Добавлено в «${pl.name}»", Toast.LENGTH_SHORT).show()
                        tracksForPlaylistDialog = emptyList()
                        selectedTrackIds = emptySet()
                    }
                },
                onCreateNewPlaylist = {
                    pendingTracksForNewPlaylist = tracksForPlaylistDialog
                    tracksForPlaylistDialog = emptyList()
                    isCreatePlaylistDialogOpen = true
                },
                onDismiss = { tracksForPlaylistDialog = emptyList() }
            )
        }

        if (isCreatePlaylistDialogOpen) {
            PlaylistNameDialog("Новый плейлист", "Создать", "",
                onConfirm = { name ->
                    viewModel.createPlaylist(name, pendingTracksForNewPlaylist.map { it.id })
                    if (pendingTracksForNewPlaylist.size > 1) selectedTrackIds = emptySet()
                    pendingTracksForNewPlaylist = emptyList()
                    isCreatePlaylistDialogOpen = false
                },
                onDismiss = { pendingTracksForNewPlaylist = emptyList(); isCreatePlaylistDialogOpen = false }
            )
        }

        playlistToRename?.let { pl ->
            PlaylistNameDialog("Переименовать плейлист", "Сохранить", pl.name,
                onConfirm = { viewModel.renamePlaylist(pl.id, it); playlistToRename = null },
                onDismiss = { playlistToRename = null }
            )
        }

        playlistToDelete?.let { pl ->
            AlertDialog(
                onDismissRequest = { playlistToDelete = null },
                title = { Text("Удалить плейлист?") },
                text = { Text("Плейлист «${pl.name}» будет удалён. Аудиофайлы на телефоне останутся нетронутыми.") },
                confirmButton = { Button(onClick = { viewModel.deletePlaylist(pl.id); playlistToDelete = null }) { Text("Удалить") } },
                dismissButton = { TextButton(onClick = { playlistToDelete = null }) { Text("Отмена") } }
            )
        }

        playlistForTrackPicker?.let { pl ->
            SelectTracksForPlaylistDialog(pl, uiState.tracks, onSave = { viewModel.setPlaylistTracks(pl.id, it); playlistForTrackPicker = null }, onDismiss = { playlistForTrackPicker = null })
        }

        // Всплывающий Telegram-баннер нового сообщения в чате поверх плеера и игр
        MessengerInAppBannerOverlay(
            onOpenChat = ::openMessengerChatFromBannerOrNotification,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        if (isTetoShutdownPrankActive) {
            TetoFakeShutdownOverlay()
        }

        // Видео-скример на 30-м нажатии по «Baka Backer»
        if (isScreamerActive) {
            ScreamerVideoOverlay()
        }
    }
}

// ==================== Видео-скример на 30-м нажатии (res/raw/screamer.mp4) ====================

@Suppress("DEPRECATION")
@Composable
private fun ScreamerVideoOverlay() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val savedVolume = remember {
        runCatching { audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: -1 }.getOrDefault(-1)
    }
    val rawResId = SharedR.raw.screamer
    var closingStarted by remember { mutableStateOf(false) }
    var fallbackFlash by remember { mutableStateOf(true) }

    fun restoreVolumeAndCloseApp() {
        if (closingStarted) return
        closingStarted = true
        scope.launch {
            runCatching {
                if (savedVolume >= 0) {
                    audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, savedVolume, 0)
                }
            }
            delay(100L)
            (context as? Activity)?.finishAndRemoveTask()
            delay(120L)
            exitProcess(0)
        }
    }

    LaunchedEffect(Unit) {
        // Крутим громкость медиа на максимум
        runCatching {
            audioManager?.let { am ->
                val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol, 0)
            }
        }
        // Мощная вибрация при старте скримера
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0L, 450L, 60L, 450L, 60L, 600L), -1)
            )
        }

        if (rawResId == 0) {
            // Запасной режим, пока файл screamer.mp4 ещё не закинули в res/raw/
            MemeSoundPlayer.play(context)
            repeat(10) {
                fallbackFlash = !fallbackFlash
                delay(160L)
            }
            restoreVolumeAndCloseApp()
        } else {
            // Защитный таймер на случай, если видео вдруг не выдаст callback завершения
            delay(15_000L)
            restoreVolumeAndCloseApp()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (rawResId == 0 && fallbackFlash) Color(0xFFE63956) else Color.Black)
            .clickable(enabled = false) { },
        contentAlignment = Alignment.Center
    ) {
        if (rawResId != 0) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val container = FrameLayout(ctx).apply {
                        setBackgroundColor(android.graphics.Color.BLACK)
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                    val videoView = VideoView(ctx).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            Gravity.CENTER
                        )
                        setVideoURI(Uri.parse("android.resource://${ctx.packageName}/$rawResId"))
                        setOnPreparedListener { mp ->
                            mp.setVolume(1f, 1f)
                            mp.isLooping = false
                            start()
                        }
                        setOnCompletionListener {
                            restoreVolumeAndCloseApp()
                        }
                        setOnErrorListener { _, _, _ ->
                            restoreVolumeAndCloseApp()
                            true
                        }
                    }
                    container.addView(videoView)
                    container
                }
            )
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                Text(
                    text = "BAKA!!",
                    fontSize = 64.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.White
                )
                Text(
                    text = "Добавь screamer.mp4 в app/src/main/res/raw/",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun TetoFakeShutdownOverlay() {
    val context = LocalContext.current
    var isScreenBlackedOut by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0L, 140L, 90L, 260L), -1))
        }
        delay(2300L)
        isScreenBlackedOut = true
        delay(1100L)
        (context as? Activity)?.finishAndRemoveTask()
        delay(150L)
        exitProcess(0)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(enabled = false) { },
        contentAlignment = Alignment.Center
    ) {
        if (!isScreenBlackedOut) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.padding(32.dp)
            ) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = "Выключение...",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Касане Тето запомнит это.",
                    color = Color(0xFFE63956).copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

// ==================== Мемный звук (с наслоением до 16 потоков одновременно) ====================

private object MemeSoundPlayer {
    private const val CUSTOM_FILE_NAME = "custom_meme_sound"
    private const val MAX_CONCURRENT_SOUNDS = 16

    private val activePlayers = ArrayDeque<MediaPlayer>()
    private val activeTracks = ArrayDeque<AndroidAudioTrack>()
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var cachedBoomPcm: ShortArray? = null

    fun hasCustomSound(context: Context): Boolean = File(context.filesDir, CUSTOM_FILE_NAME).exists()

    fun saveCustomSound(context: Context, uri: Uri): Boolean = runCatching {
        stopAll()
        val target = File(context.filesDir, CUSTOM_FILE_NAME)
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: return false
        true
    }.getOrDefault(false)

    fun clearCustomSound(context: Context) {
        stopAll()
        runCatching { File(context.filesDir, CUSTOM_FILE_NAME).delete() }
    }

    fun play(context: Context) {
        val appCtx = context.applicationContext
        val customFile = File(appCtx.filesDir, CUSTOM_FILE_NAME)
        if (customFile.exists() && customFile.length() > 0L &&
            playWithMediaPlayer { setDataSource(customFile.absolutePath) }
        ) return

        val rawResId = SharedR.raw.meme_sound
        if (rawResId != 0) {
            val played = runCatching {
                appCtx.resources.openRawResourceFd(rawResId)?.use { afd ->
                    playWithMediaPlayer { setDataSource(afd.fileDescriptor, afd.startOffset, afd.length) }
                } ?: false
            }.getOrDefault(false)
            if (played) return
        }
        playSynthVineBoom()
    }

    private fun playWithMediaPlayer(configure: MediaPlayer.() -> Unit): Boolean {
        synchronized(activePlayers) {
            while (activePlayers.size >= MAX_CONCURRENT_SOUNDS) {
                releaseMediaPlayer(activePlayers.removeFirst())
            }
        }
        val mp = MediaPlayer()
        return runCatching {
            mp.apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                configure()
                setOnCompletionListener { p ->
                    synchronized(activePlayers) { activePlayers.remove(p) }
                    releaseMediaPlayer(p)
                }
                setOnErrorListener { p, _, _ ->
                    synchronized(activePlayers) { activePlayers.remove(p) }
                    releaseMediaPlayer(p)
                    true
                }
                prepare()
                start()
            }
            synchronized(activePlayers) { activePlayers.addLast(mp) }
            true
        }.onFailure {
            releaseMediaPlayer(mp)
        }.getOrDefault(false)
    }

    private fun playSynthVineBoom() {
        val sampleRate = 44100
        val pcm = cachedBoomPcm ?: generateVineBoomPcm(sampleRate).also { cachedBoomPcm = it }
        runCatching {
            synchronized(activeTracks) {
                while (activeTracks.size >= MAX_CONCURRENT_SOUNDS) {
                    releaseAudioTrack(activeTracks.removeFirst())
                }
            }
            val track = AndroidAudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AndroidAudioTrack.MODE_STATIC)
                .build()
            track.write(pcm, 0, pcm.size)
            synchronized(activeTracks) { activeTracks.addLast(track) }
            track.play()

            mainHandler.postDelayed({
                val removed = synchronized(activeTracks) { activeTracks.remove(track) }
                if (removed) releaseAudioTrack(track)
            }, 1300L)
        }
    }

    private fun generateVineBoomPcm(sampleRate: Int): ShortArray {
        val totalSamples = (sampleRate * 1.15).toInt()
        val pcm = ShortArray(totalSamples)
        var phase = 0.0; var overtonePhase = 0.0; var noiseState = 123456789
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sampleRate.toDouble()
            val freq = 34.0 + 145.0 * exp(-t * 19.0)
            phase += 2.0 * PI * freq / sampleRate
            overtonePhase += 2.0 * PI * (freq * 2.0) / sampleRate
            noiseState = noiseState * 1664525 + 1013904223
            val white = ((noiseState ushr 16) and 0x7FFF) / 16384.0 - 1.0
            val punch = white * exp(-t * 65.0) * 0.45
            val sample = tanh((sin(phase) * 0.85 + sin(overtonePhase) * 0.40 + punch) * 2.1) *
                    (t / 0.004).coerceIn(0.0, 1.0) * exp(-t * 3.4)
            pcm[i] = (sample * 31000.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return pcm
    }

    private fun releaseMediaPlayer(mp: MediaPlayer) {
        runCatching { if (mp.isPlaying) mp.stop() }
        runCatching { mp.release() }
    }

    private fun releaseAudioTrack(track: AndroidAudioTrack) {
        runCatching { track.stop() }
        runCatching { track.release() }
    }

    fun stopAll() {
        synchronized(activePlayers) {
            while (activePlayers.isNotEmpty()) releaseMediaPlayer(activePlayers.removeFirst())
        }
        synchronized(activeTracks) {
            while (activeTracks.isNotEmpty()) releaseAudioTrack(activeTracks.removeFirst())
        }
    }
}

// ==================== Вкладки, альбомы и плейлисты ====================

@Composable
private fun CenteredSwipeTabBar(
    titles: List<String>,
    pagerState: PagerState,
    fadeColor: Color,
    activeFontSize: androidx.compose.ui.unit.TextUnit = 15.sp,
    inactiveScale: Float = 0.86f,
    itemSpacing: Dp = 14.dp,
    barHeight: Dp = 28.dp,
    onSelectTab: (Int) -> Unit
) {
    if (titles.isEmpty()) return
    val activeColor = MaterialTheme.colorScheme.onBackground
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.68f)
    val density = LocalDensity.current
    val spacingPx = with(density) { itemSpacing.roundToPx() }
    val scope = rememberCoroutineScope()
    val dragState = rememberDraggableState { delta ->
        // Плавная прокрутка связанного HorizontalPager прямо при свайпе по верхней строке вкладок
        pagerState.dispatchRawDelta(-delta * 2.4f)
    }
    val fractionalPage = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
        .coerceIn(0f, titles.lastIndex.toFloat())

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(barHeight)
            .clipToBounds()
            .draggable(
                state = dragState,
                orientation = Orientation.Horizontal,
                onDragStopped = { velocity ->
                    val target = when {
                        velocity < -450f -> (pagerState.currentPage + 1).coerceAtMost(titles.lastIndex)
                        velocity > 450f -> (pagerState.currentPage - 1).coerceAtLeast(0)
                        else -> (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                            .roundToInt()
                            .coerceIn(0, titles.lastIndex)
                    }
                    scope.launch { pagerState.animateScrollToPage(target) }
                }
            )
    ) {
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                titles.forEachIndexed { idx, title ->
                    val dist = abs(fractionalPage - idx)
                    val focus = (1f - dist).coerceIn(0f, 1f)
                    val scale = inactiveScale + (1f - inactiveScale) * focus
                    val textColor = lerp(inactiveColor, activeColor, focus)
                    val textAlpha = 0.58f + 0.42f * focus

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelectTab(idx) }
                            .padding(horizontal = 3.dp, vertical = 0.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            fontSize = activeFontSize,
                            fontWeight = if (focus > 0.5f) FontWeight.SemiBold else FontWeight.Normal,
                            color = textColor,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                alpha = textAlpha
                            }
                        )
                    }
                }
            }
        ) { measurables, constraints ->
            val childConstraints = constraints.copy(minWidth = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity)
            val placeables = measurables.map { it.measure(childConstraints) }

            val lefts = IntArray(placeables.size)
            val centers = FloatArray(placeables.size)
            var cursorX = 0
            for (i in placeables.indices) {
                lefts[i] = cursorX
                centers[i] = cursorX + placeables[i].width * 0.5f
                cursorX += placeables[i].width + spacingPx
            }

            val lower = floor(fractionalPage).toInt().coerceIn(0, placeables.lastIndex)
            val upper = ceil(fractionalPage).toInt().coerceIn(0, placeables.lastIndex)
            val frac = fractionalPage - lower
            val activeCenterX = centers[lower] + (centers[upper] - centers[lower]) * frac
            val shiftX = (constraints.maxWidth * 0.5f - activeCenterX).roundToInt()

            layout(constraints.maxWidth, constraints.maxHeight) {
                for (i in placeables.indices) {
                    val p = placeables[i]
                    val y = (constraints.maxHeight - p.height) / 2
                    p.placeRelative(lefts[i] + shiftX, y)
                }
            }
        }

        // Мягкое затухание текста по левому и правому краям
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(24.dp)
                .background(Brush.horizontalGradient(listOf(fadeColor, Color.Transparent)))
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(24.dp)
                .background(Brush.horizontalGradient(listOf(Color.Transparent, fadeColor)))
        )
    }
}

@Composable
private fun AlbumGridCard(album: MusicAlbum, compact: Boolean, onClick: () -> Unit) {
    val bgCoverActive = LocalBackgroundCoverActive.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(if (compact) 12.dp else 16.dp))
            .background(if (bgCoverActive) MaterialTheme.colorScheme.surface.copy(alpha = 0.42f) else MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(if (compact) 6.dp else 10.dp)
    ) {
        AlbumCover(
            uri = album.coverUri,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            cornerRadius = if (compact) 10.dp else 12.dp,
            iconSize = if (compact) 28.dp else 38.dp,
            decodeSizePx = if (compact) 220 else 320
        )
        Spacer(Modifier.height(if (compact) 6.dp else 8.dp))
        Text(
            text = album.name,
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = album.artistSummary,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = formatTrackCount(album.tracks.size),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AlbumListItem(album: MusicAlbum, onClick: () -> Unit) {
    val bgCoverActive = LocalBackgroundCoverActive.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (bgCoverActive) Color.Transparent else MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AlbumCover(album.coverUri, Modifier.size(50.dp), 10.dp, decodeSizePx = 160)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(album.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text("${album.artistSummary} • ${formatTrackCount(album.tracks.size)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AlbumDetailHeader(
    album: MusicAlbum,
    visibleTracksCount: Int,
    onPlayAll: () -> Unit,
    onPlayRandom: () -> Unit
) {
    val bgCoverActive = LocalBackgroundCoverActive.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (bgCoverActive) MaterialTheme.colorScheme.surface.copy(alpha = 0.48f) else MaterialTheme.colorScheme.surface)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AlbumCover(album.coverUri, Modifier.size(72.dp), 12.dp, iconSize = 32.dp, decodeSizePx = 220)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(album.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(album.artistSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(formatTrackCount(album.tracks.size), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onPlayAll, enabled = visibleTracksCount > 0, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Играть", maxLines = 1)
            }
            FilledTonalButton(onClick = onPlayRandom, enabled = visibleTracksCount > 0, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Перемешать", maxLines = 1)
            }
        }
    }
}

@Composable
private fun PlaylistsTabView(
    playlists: List<UserPlaylist>, hasSearchQuery: Boolean,
    resolvePreviewCover: (UserPlaylist) -> Uri?, resolveCount: (UserPlaylist) -> Int,
    onCreatePlaylist: () -> Unit, onOpenPlaylist: (UserPlaylist) -> Unit,
    onRenamePlaylist: (UserPlaylist) -> Unit, onDeletePlaylist: (UserPlaylist) -> Unit
) {
    val bgCoverActive = LocalBackgroundCoverActive.current
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 76.dp)) {
        item("create_pl") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (bgCoverActive) MaterialTheme.colorScheme.surface.copy(alpha = 0.42f) else MaterialTheme.colorScheme.surface)
                    .clickable(onClick = onCreatePlaylist).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(38.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Создать плейлист", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text("Соберите любимые треки в подборку", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        if (playlists.isEmpty()) {
            item("empty_pl") {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.QueueMusic, null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
                    Spacer(Modifier.height(12.dp))
                    Text(if (hasSearchQuery) "Плейлисты не найдены" else "Пока нет плейлистов", style = MaterialTheme.typography.titleMedium)
                    if (!hasSearchQuery) {
                        Spacer(Modifier.height(6.dp))
                        Text("Нажмите «Создать плейлист» сверху или добавьте любой трек через меню ⋮.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                }
            }
        } else {
            items(playlists, key = { it.id }, contentType = { "playlist" }) { pl ->
                var menu by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (bgCoverActive) Color.Transparent else MaterialTheme.colorScheme.surface)
                        .clickable { onOpenPlaylist(pl) }.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val cover = resolvePreviewCover(pl)
                    if (cover != null) AlbumCover(cover, Modifier.size(48.dp), 10.dp, decodeSizePx = 160)
                    else Box(modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.QueueMusic, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(pl.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(formatTrackCount(resolveCount(pl)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Действия", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Переименовать") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; onRenamePlaylist(pl) })
                            DropdownMenuItem(text = { Text("Удалить") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { menu = false; onDeletePlaylist(pl) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistDetailView(
    listState: LazyListState, playlist: UserPlaylist, tracks: List<AudioTrack>, hasSearchQuery: Boolean,
    currentTrackId: Long?, highlightedTrackId: Long?, isSelectionMode: Boolean, selectedTrackIds: Set<Long>,
    onPlayTrack: (AudioTrack) -> Unit, onLongClickTrack: (AudioTrack) -> Unit, onStartMultiSelect: (AudioTrack) -> Unit,
    onPlayRandom: () -> Unit, onAddTracksClick: () -> Unit, onAddTrackToAnotherPlaylist: (AudioTrack) -> Unit,
    onShareTrack: (AudioTrack) -> Unit, onDeleteTrack: (AudioTrack) -> Unit, onRemoveTrack: (AudioTrack) -> Unit
) {
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 76.dp)) {
        item("pl_actions") {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onPlayRandom, enabled = tracks.isNotEmpty(), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Случайная", maxLines = 1)
                }
                Button(onClick = onAddTracksClick, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Добавить", maxLines = 1)
                }
            }
        }
        if (tracks.isEmpty()) {
            item("pl_empty") {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        painter = painterResource(SharedR.drawable.art_teto_empty_library),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(124.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(if (hasSearchQuery) "В плейлисте ничего не найдено" else "В «${playlist.name}» пока пусто", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                }
            }
        } else {
            items(tracks, key = { "pl_${playlist.id}_${it.id}" }, contentType = { "track" }) { track ->
                TrackListItem(
                    track = track, isSelected = track.id == currentTrackId,
                    isSelectionMode = isSelectionMode, isMultiSelected = track.id in selectedTrackIds,
                    isHighlighted = track.id == highlightedTrackId,
                    onClick = { onPlayTrack(track) }, onLongClick = { onLongClickTrack(track) },
                    onStartMultiSelect = { onStartMultiSelect(track) },
                    onAddToPlaylist = { onAddTrackToAnotherPlaylist(track) },
                    onShare = { onShareTrack(track) }, onDelete = { onDeleteTrack(track) },
                    onRemoveFromCurrentPlaylist = { onRemoveTrack(track) }
                )
            }
        }
    }
}

@Composable
private fun AddToPlaylistDialog(
    tracks: List<AudioTrack>, playlists: List<UserPlaylist>, resolveCount: (UserPlaylist) -> Int,
    onSelectPlaylist: (UserPlaylist) -> Unit, onCreateNewPlaylist: () -> Unit, onDismiss: () -> Unit
) {
    val isSingle = tracks.size == 1
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("В плейлист")
                Text(
                    text = if (isSingle) tracks.first().title else "Выбрано треков: ${tracks.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                        .clickable(onClick = onCreateNewPlaylist).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text("Создать новый плейлист", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(10.dp))
                if (playlists.isEmpty()) {
                    Text("Плейлистов пока нет — создайте первый прямо сейчас.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Column(modifier = Modifier.height(minOf(260.dp, (playlists.size * 58).dp)).verticalScroll(rememberScrollState())) {
                        playlists.forEach { pl ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onSelectPlaylist(pl) }.padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isSingle) {
                                    Checkbox(checked = tracks.first().id in pl.trackIds, onCheckedChange = { onSelectPlaylist(pl) })
                                    Spacer(Modifier.width(6.dp))
                                } else {
                                    Icon(Icons.Rounded.QueueMusic, null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(12.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(formatTrackCount(resolveCount(pl)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } }
    )
}

@Composable
private fun PlaylistNameDialog(dialogTitle: String, confirmLabel: String, initialName: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(dialogTitle) },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, placeholder = { Text("Например: Vocaloid Хиты") }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { Button(onClick = { onConfirm(name) }, enabled = name.trim().isNotEmpty()) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
private fun SelectTracksForPlaylistDialog(playlist: UserPlaylist, allTracks: List<AudioTrack>, onSave: (List<Long>) -> Unit, onDismiss: () -> Unit) {
    var filter by remember { mutableStateOf("") }
    var selectedIds by remember(playlist.id) { mutableStateOf(playlist.trackIds) }
    val visible = remember(allTracks, filter) {
        val q = filter.trim()
        if (q.isEmpty()) allTracks else allTracks.filter { it.title.contains(q, true) || it.artist.contains(q, true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Треки для «${playlist.name}»", maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Выбрано: ${selectedIds.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        },
        text = {
            Column {
                OutlinedTextField(value = filter, onValueChange = { filter = it }, placeholder = { Text("Поиск трека...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth().height(300.dp)) {
                    items(visible, key = { "pk_${it.id}" }) { t ->
                        val checked = t.id in selectedIds
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable { selectedIds = if (checked) selectedIds.filterNot { it == t.id } else selectedIds + t.id }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { c -> selectedIds = if (c) selectedIds + t.id else selectedIds.filterNot { it == t.id } })
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(t.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(t.artist, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onSave(selectedIds) }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

private const val UPDATES_TELEGRAM_URL = "https://t.me/BakaBacker0401"

@Composable
private fun TelegramStyleSettingsDrawer(
    permanent: Boolean = false,
    currentTheme: AppTheme,
    amoledBlack: Boolean,
    currentCoverStyle: CoverStyle,
    currentControlsLayout: ControlsLayout,
    equalizerState: EqualizerState,
    gachaState: GachaState,
    yandexAccountState: YandexAccountState,
    spotifyAccountState: SpotifyAccountState,
    soundCloudAccountState: SoundCloudAccountState,
    youTubeAccountState: YouTubeAccountState,
    tracksCount: Int,
    albumsCount: Int,
    playlistsCount: Int,
    appVersion: String,
    currentAppIcon: AppLauncherIcon,
    accountAuth: LeaderboardAuthState,
    messengerAvatarUrl: String = "",
    messengerAvatarColor: String = "#E63956",
    onOpenAccount: () -> Unit,
    onOpenAppIconPicker: () -> Unit,
    onOpenPassport: () -> Unit = {},
    onOpenEarnCoins: () -> Unit,
    onOpenStreamings: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenGacha: () -> Unit,
    onOpenThemes: () -> Unit,
    onOpenUpdatesAndInfo: () -> Unit,
    onOpenTelegram: () -> Unit
) {
    val isGlitch = LocalIsGlitchTheme.current
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val surface = MaterialTheme.colorScheme.surface
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val equippedTitle = GachaCatalog.find(gachaState.equippedTitleId)

    val themeSummary = buildString {
        append(currentTheme.title)
        if (amoledBlack) append(" (Контраст)")
        append(" • ")
        append(currentCoverStyle.title)
        append(" • ")
        append(currentControlsLayout.title)
    }

    // На планшете меню становится постоянной панелью: без скруглённого «листа» и уже телефонной шторки
    val drawerWidth = if (permanent) LocalAdaptiveLayout.current.permanentDrawerWidth else 304.dp
    ModalDrawerSheet(
        modifier = Modifier.width(drawerWidth),
        drawerContainerColor = surface,
        drawerContentColor = onSurface,
        drawerShape = if (permanent) RectangleShape else RoundedCornerShape(topEnd = 22.dp, bottomEnd = 22.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            // Шапка боковой панели в стиле Telegram (с валютой в правом верхнем углу вместо кнопки AMOLED)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                primary.copy(alpha = if (isGlitch) 0.14f else 0.24f),
                                surfaceVariant.copy(alpha = 0.45f),
                                surface
                            )
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 16.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val drawerContext = LocalContext.current
                        val drawerDensity = LocalDensity.current
                        val drawerHaptic = LocalHapticFeedback.current
                        val localAvatarVer = LocalUserAvatarStore.version
                        val localAvatarFile = remember(localAvatarVer) {
                            LocalUserAvatarStore.avatarFile(drawerContext).takeIf { it.exists() && it.length() > 0L }
                        }
                        val resolvedRemoteAvatar = remember(messengerAvatarUrl) {
                            MessengerCodec.resolveMediaUrl(OnlineServerConfig.DEFAULT_SERVER_ADDRESS, messengerAvatarUrl)
                        }
                        val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
                            if (uri != null) {
                                MessengerViewModel.ensureStarted(drawerContext)
                                MessengerViewModel.uploadMyAvatar(uri)
                                Toast.makeText(drawerContext, "Аватарка обновлена", Toast.LENGTH_SHORT).show()
                            }
                        }
                        val swipeThresholdPx = remember(drawerDensity) { with(drawerDensity) { 26.dp.toPx() } }

                        Column(horizontalAlignment = Alignment.Start) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .pointerInput(Unit) {
                                        var totalDx = 0f
                                        var fired = false
                                        detectHorizontalDragGestures(
                                            onDragStart = {
                                                totalDx = 0f
                                                fired = false
                                            },
                                            onHorizontalDrag = { change, dragAmount ->
                                                totalDx += dragAmount
                                                if (!fired && kotlin.math.abs(totalDx) >= swipeThresholdPx) {
                                                    fired = true
                                                    change.consume()
                                                    drawerHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onOpenAppIconPicker()
                                                }
                                            }
                                        )
                                    }
                                    .clickable { avatarPicker.launch("image/*") },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .chromaticSplitShape(isGlitch, CircleShape, offsetDp = 2.4.dp)
                                        .clip(CircleShape)
                                        .background(surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    when {
                                        localAvatarFile != null -> {
                                            AsyncImage(
                                                model = ImageRequest.Builder(drawerContext)
                                                    .data(localAvatarFile)
                                                    .memoryCacheKey("local_av_$localAvatarVer")
                                                    .crossfade(160)
                                                    .build(),
                                                contentDescription = "Аватарка",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        resolvedRemoteAvatar.isNotBlank() -> {
                                            AsyncImage(
                                                model = ImageRequest.Builder(drawerContext)
                                                    .data(resolvedRemoteAvatar)
                                                    .crossfade(160)
                                                    .build(),
                                                contentDescription = "Аватарка",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        accountAuth.isLoggedIn -> {
                                            MessengerAvatar(
                                                title = accountAuth.username,
                                                avatarUrl = "",
                                                avatarColorHex = messengerAvatarColor,
                                                sizeDp = 56.dp
                                            )
                                        }
                                        else -> {
                                            AppLauncherIconPreview(
                                                icon = currentAppIcon,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    }
                                }
                                GachaCoverFrameOverlay(
                                    frameId = gachaState.equippedFrameId,
                                    auraCardId = null,
                                    shape = CircleShape,
                                    isPlaying = true,
                                    modifier = Modifier.size(60.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(21.dp)
                                        .clip(CircleShape)
                                        .background(primary)
                                        .border(1.5.dp, surface, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PhotoCamera,
                                        contentDescription = "Загрузить аватарку",
                                        tint = onPrimary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Тап: фото • Свайп: иконка",
                                fontSize = 9.5.sp,
                                color = muted.copy(alpha = 0.78f),
                                maxLines = 1
                            )
                        }

                        // Баланс золотых монет на месте прежней кнопки луны — открывает окно «Где заработать монеты»
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = surfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable(onClick = onOpenEarnCoins)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                GoldCoinIcon(size = 18.dp)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${gachaState.crystals}",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = onSurface
                                )
                                if (gachaState.unclaimedRewardsCount > 0) {
                                    Spacer(Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFFF3B5C))
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenAccount)
                            .padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ChromaticGlitchText(
                            text = if (accountAuth.isLoggedIn) accountAuth.username else "Войти в аккаунт",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (accountAuth.isLoggedIn) onSurface else primary,
                            enabled = isGlitch,
                            offsetDp = 1.5.dp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (accountAuth.isLoggedIn) {
                            Icon(
                                imageVector = Icons.Rounded.Verified,
                                contentDescription = "Аккаунт подтверждён",
                                tint = primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Управление аккаунтом",
                            tint = if (accountAuth.isLoggedIn) muted else primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (equippedTitle != null) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "★ ${equippedTitle.name}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = equippedTitle.primaryColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${formatTrackCount(tracksCount)} • ${formatAlbumCount(albumsCount)} • $playlistsCount плейл.",
                        style = MaterialTheme.typography.labelSmall,
                        color = muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = primary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, primary.copy(alpha = 0.38f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenPassport)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Badge,
                                contentDescription = null,
                                tint = primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Паспорт меломана",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = onSurface
                                )
                                Text(
                                    text = "PNG-визитка для @BakaBacker0401",
                                    fontSize = 10.5.sp,
                                    color = muted
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = surfaceVariant.copy(alpha = 0.65f))

            // 5 вкладок бокового меню в заданном порядке
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val connectedNames = buildList {
                    if (yandexAccountState.isLoggedIn) add("Яндекс")
                    if (spotifyAccountState.isLoggedIn) add("Spotify")
                    if (soundCloudAccountState.isLoggedIn) add("SoundCloud")
                    if (youTubeAccountState.isLoggedIn) add("YouTube")
                }
                val streamingsSubtitle = if (connectedNames.isNotEmpty()) {
                    "Подключено: ${connectedNames.joinToString(" • ")}"
                } else {
                    "Сервер • Яндекс • Spotify • SoundCloud • YouTube"
                }
                SettingsRow(
                    icon = Icons.Rounded.GraphicEq,
                    title = "Стриминги",
                    subtitle = streamingsSubtitle,
                    onClick = onOpenStreamings
                )
                SettingsRow(
                    icon = Icons.Rounded.Equalizer,
                    title = "Эквалайзер",
                    subtitle = if (equalizerState.enabled) "64-bit DSP • ${equalizerState.preset.title}" else "Выключен",
                    onClick = onOpenEqualizer
                )
                val ownedCards = GachaCatalog.ITEMS_5.count { it.id in gachaState.ownedItemIds }
                SettingsRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "Гача и коллекция",
                    subtitle = "$ownedCards/${GachaCatalog.ITEMS_5.size} карт-тем",
                    onClick = onOpenGacha
                )
                SettingsRow(
                    icon = Icons.Rounded.Palette,
                    title = "Темы и оформление",
                    subtitle = themeSummary,
                    onClick = onOpenThemes
                )

                HorizontalDivider(
                    color = surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                )

                SettingsRow(
                    icon = Icons.Rounded.Info,
                    title = "Обновления и информация",
                    subtitle = "v$appVersion • Проверка обновлений и о проекте",
                    onClick = onOpenUpdatesAndInfo
                )
            }

            HorizontalDivider(color = surfaceVariant.copy(alpha = 0.55f))

            // Нижний футер в стиле Telegram
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenTelegram)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Baka Backer v$appVersion • Me_Kot",
                    style = MaterialTheme.typography.labelSmall,
                    color = muted
                )
                Text(
                    text = "@BakaBacker0401",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = primary
                )
            }
        }
    }
}

@Composable
private fun StreamingsDialog(
    onOpenServer: () -> Unit,
    yandexAccountState: YandexAccountState,
    spotifyAccountState: SpotifyAccountState,
    soundCloudAccountState: SoundCloudAccountState,
    youTubeAccountState: YouTubeAccountState,
    onLoginYandexMusic: () -> Unit,
    onOpenYandexTab: () -> Unit,
    onLogoutYandexMusic: () -> Unit,
    onReconnectYandexMusic: () -> Unit,
    onSwitchYandexMusic: () -> Unit,
    onLoginSpotify: () -> Unit,
    onOpenSpotifyTab: () -> Unit,
    onLogoutSpotify: () -> Unit,
    onReconnectSpotify: () -> Unit,
    onSwitchSpotify: () -> Unit,
    onLoginSoundCloud: () -> Unit,
    onOpenSoundCloudTab: () -> Unit,
    onLogoutSoundCloud: () -> Unit,
    onReconnectSoundCloud: () -> Unit,
    onSwitchSoundCloud: () -> Unit,
    onLoginYouTubeMusic: () -> Unit,
    onOpenYouTubeTab: () -> Unit,
    onLogoutYouTubeMusic: () -> Unit,
    onReconnectYouTubeMusic: () -> Unit,
    onSwitchYouTubeMusic: () -> Unit,
    onDiagnoseYouTubeMusic: () -> Unit,
    onDismiss: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val ymGold = Color(0xFFFFCC00)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.GraphicEq, null, tint = primary)
                Spacer(Modifier.width(10.dp))
                Text("Стриминги")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = onOpenServer,
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.GraphicEq, null)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Сервер", fontWeight = FontWeight.Bold)
                            Text("Музыка сообщества без входа", style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Rounded.PlayArrow, "Слушать")
                    }
                }
                // Яндекс Музыка (прямой вход в свой аккаунт + вкладка слева от «Моей волны»)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = surfaceVariant.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, ymGold.copy(alpha = if (yandexAccountState.isLoggedIn) 0.72f else 0.42f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painter = painterResource(id = SharedR.drawable.ic_streaming_yandex),
                                contentDescription = "Яндекс Музыка",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Яндекс Музыка",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = onSurface
                                    )
                                    if (yandexAccountState.isLoggedIn) {
                                        val hasPlus = yandexAccountState.account?.hasPlus == true
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = (if (hasPlus) Color(0xFF22C55E) else Color(0xFFF59E0B)).copy(alpha = 0.2f)
                                        ) {
                                            Text(
                                                text = if (hasPlus) "Плюс" else "Без Плюса",
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (hasPlus) Color(0xFF22C55E) else Color(0xFFF59E0B),
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = if (yandexAccountState.isLoggedIn) {
                                        val acc = yandexAccountState.account
                                        if (acc != null) "${acc.displayName} (@${acc.login}) • вкладка слева от «Моей волны»"
                                        else "Аккаунт подключён • вкладка слева от «Моей волны»"
                                    } else if (yandexAccountState.lastAccount != null) {
                                        val last = checkNotNull(yandexAccountState.lastAccount)
                                        "Последний аккаунт: ${last.displayName} (@${last.login})"
                                    } else {
                                        "Войдите в свой аккаунт — музыка, плейлисты и Моя волна ЯМ прямо в плеере"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = muted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (yandexAccountState.isLoggedIn) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onOpenYandexTab,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ymGold,
                                        contentColor = Color(0xFF14120A)
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Открыть вкладку", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = onLogoutYandexMusic,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Выйти", fontSize = 12.sp)
                                }
                            }
                        } else if (yandexAccountState.lastAccount != null) {
                            val lastYm = checkNotNull(yandexAccountState.lastAccount)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onReconnectYandexMusic,
                                    enabled = !yandexAccountState.isLoadingAuth,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ymGold,
                                        contentColor = Color(0xFF14120A)
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (yandexAccountState.isLoadingAuth) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF14120A))
                                    } else {
                                        Text(
                                            text = "Войти как ${lastYm.displayName}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = onSwitchYandexMusic,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Сменить", fontSize = 12.sp)
                                }
                            }
                        } else {
                            Button(
                                onClick = onLoginYandexMusic,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ymGold,
                                    contentColor = Color(0xFF14120A)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Войти в Яндекс", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Spotify (официальный OAuth 2.0 PKCE + Spotify Connect)
                val spGreen = Color(0xFF1DB954)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, spGreen.copy(alpha = if (spotifyAccountState.isLoggedIn) 0.72f else 0.38f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painter = painterResource(id = SharedR.drawable.ic_streaming_spotify),
                                contentDescription = "Spotify",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Spotify",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = onSurface
                                    )
                                    if (spotifyAccountState.isLoggedIn) {
                                        val isPrem = spotifyAccountState.account?.isPremium == true
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = (if (isPrem) spGreen else Color(0xFFF59E0B)).copy(alpha = 0.2f)
                                        ) {
                                            Text(
                                                text = if (isPrem) "Premium" else "Free",
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isPrem) spGreen else Color(0xFFF59E0B),
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = if (spotifyAccountState.isLoggedIn) {
                                        val acc = spotifyAccountState.account
                                        if (acc != null) "${acc.displayName} • вкладка слева от «Моей волны»"
                                        else "Аккаунт подключён • вкладка слева от «Моей волны»"
                                    } else if (spotifyAccountState.lastAccount != null) {
                                        val last = checkNotNull(spotifyAccountState.lastAccount)
                                        "Последний аккаунт: ${last.displayName}"
                                    } else {
                                        "Официальный вход OAuth PKCE • плейлисты, любимые и Spotify Connect"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = muted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (spotifyAccountState.isLoggedIn) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onOpenSpotifyTab,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = spGreen,
                                        contentColor = Color(0xFF07160C)
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Открыть вкладку", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = onLogoutSpotify,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Выйти", fontSize = 12.sp)
                                }
                            }
                        } else if (spotifyAccountState.lastAccount != null) {
                            val lastSp = checkNotNull(spotifyAccountState.lastAccount)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onReconnectSpotify,
                                    enabled = !spotifyAccountState.isLoadingAuth,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = spGreen,
                                        contentColor = Color(0xFF07160C)
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (spotifyAccountState.isLoadingAuth) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF07160C))
                                    } else {
                                        Text(
                                            text = "Войти как ${lastSp.displayName}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = onSwitchSpotify,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Сменить", fontSize = 12.sp)
                                }
                            }
                        } else {
                            Button(
                                onClick = onLoginSpotify,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = spGreen,
                                    contentColor = Color(0xFF07160C)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Войти в Spotify", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // SoundCloud (прямой вход + нативное воспроизведение через 64-bit DSP)
                val scOrange = Color(0xFFFF5500)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, scOrange.copy(alpha = if (soundCloudAccountState.isLoggedIn) 0.72f else 0.38f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painter = painterResource(id = SharedR.drawable.ic_streaming_soundcloud),
                                contentDescription = "SoundCloud",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "SoundCloud",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = onSurface
                                    )
                                    if (soundCloudAccountState.isLoggedIn && soundCloudAccountState.isSessionExpired) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = Color(0xFFF59E0B).copy(alpha = 0.22f)
                                        ) {
                                            Text(
                                                text = "Обновите вход",
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFFF59E0B),
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = if (soundCloudAccountState.isLoggedIn) {
                                        val acc = soundCloudAccountState.account
                                        if (soundCloudAccountState.isSessionExpired) {
                                            "Сессия истекла • поиск работает, обновите вход для лайков"
                                        } else if (acc != null) {
                                            "${acc.username} • вкладка слева от «Моей волны»"
                                        } else {
                                            "Аккаунт подключён • вкладка слева от «Моей волны»"
                                        }
                                    } else if (soundCloudAccountState.lastAccount != null) {
                                        val last = checkNotNull(soundCloudAccountState.lastAccount)
                                        "Последний аккаунт: ${last.username}"
                                    } else {
                                        "Лайки, плейлисты, лента и поиск напрямую через 64-bit DSP"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = muted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (soundCloudAccountState.isLoggedIn) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = if (soundCloudAccountState.isSessionExpired) onLoginSoundCloud else onOpenSoundCloudTab,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = scOrange,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = if (soundCloudAccountState.isSessionExpired) "Обновить вход" else "Открыть вкладку",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                OutlinedButton(
                                    onClick = onLogoutSoundCloud,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Выйти", fontSize = 12.sp)
                                }
                            }
                        } else if (soundCloudAccountState.lastAccount != null) {
                            val lastSc = checkNotNull(soundCloudAccountState.lastAccount)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onReconnectSoundCloud,
                                    enabled = !soundCloudAccountState.isLoadingAuth,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = scOrange,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (soundCloudAccountState.isLoadingAuth) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                                    } else {
                                        Text(
                                            text = "Войти как ${lastSc.username}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = onSwitchSoundCloud,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Сменить", fontSize = 12.sp)
                                }
                            }
                        } else {
                            Button(
                                onClick = onLoginSoundCloud,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = scOrange,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Войти в SoundCloud", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // YouTube Music (вход в Google + InnerTube API + воспроизведение через 64-bit DSP)
                val ytRed = Color(0xFFFF0033)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, ytRed.copy(alpha = if (youTubeAccountState.isLoggedIn) 0.72f else 0.38f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painter = painterResource(id = SharedR.drawable.ic_streaming_youtube),
                                contentDescription = "YouTube Music",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "YouTube Music",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = onSurface
                                    )
                                    if (youTubeAccountState.isLoggedIn && youTubeAccountState.isSessionExpired) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = Color(0xFFF59E0B).copy(alpha = 0.22f)
                                        ) {
                                            Text(
                                                text = "Обновите вход",
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFFF59E0B),
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = if (youTubeAccountState.isLoggedIn) {
                                        val acc = youTubeAccountState.account
                                        if (youTubeAccountState.isSessionExpired) {
                                            "Сессия истекла • обновите вход для лайков и плейлистов"
                                        } else if (acc != null) {
                                            "${acc.name} • вкладка слева от «Моей волны»"
                                        } else {
                                            "Аккаунт подключён • вкладка слева от «Моей волны»"
                                        }
                                    } else if (youTubeAccountState.lastAccount != null) {
                                        val last = checkNotNull(youTubeAccountState.lastAccount)
                                        "Последний аккаунт: ${last.name}"
                                    } else {
                                        "Лайки, плейлисты, рекомендации, поиск и тексты через 64-bit DSP"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = muted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (youTubeAccountState.isLoggedIn) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = if (youTubeAccountState.isSessionExpired) onLoginYouTubeMusic else onOpenYouTubeTab,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ytRed,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = if (youTubeAccountState.isSessionExpired) "Обновить вход" else "Открыть вкладку",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                OutlinedButton(
                                    onClick = onLogoutYouTubeMusic,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Выйти", fontSize = 12.sp)
                                }
                            }
                        } else if (youTubeAccountState.lastAccount != null) {
                            val lastYt = checkNotNull(youTubeAccountState.lastAccount)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onReconnectYouTubeMusic,
                                    enabled = !youTubeAccountState.isLoadingAuth,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ytRed,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (youTubeAccountState.isLoadingAuth) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                                    } else {
                                        Text(
                                            text = "Войти как ${lastYt.name}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = onSwitchYouTubeMusic,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Сменить", fontSize = 12.sp)
                                }
                            }
                        } else {
                            Button(
                                onClick = onLoginYouTubeMusic,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ytRed,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Войти в YouTube Music", fontWeight = FontWeight.Bold)
                            }
                        }
                        TextButton(
                            onClick = onDiagnoseYouTubeMusic,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) {
                            Text("Не играет? Диагностика YouTube Music", fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } }
    )
}

@Composable
private fun AboutAppDialog(
    appVersion: String,
    onCheckUpdates: () -> Unit,
    onOpenTelegram: () -> Unit,
    onDismiss: () -> Unit
) {
    val isGlitch = LocalIsGlitchTheme.current
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .chromaticSplitShape(isGlitch, CircleShape, offsetDp = 2.dp)
                        .clip(CircleShape)
                        .background(primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = onPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    ChromaticGlitchText(
                        text = "Baka Backer",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = onSurface,
                        enabled = isGlitch,
                        offsetDp = 1.4.dp
                    )
                    Text(
                        text = "Версия $appVersion",
                        style = MaterialTheme.typography.labelSmall,
                        color = primary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Локальный музыкальный плеер для Android без рекламы и лишнего мусора. Создан с упором на скорость, чистый звук и удовольствие от прослушивания своей медиатеки.",
                    style = MaterialTheme.typography.bodySmall,
                    color = onSurface
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Что внутри",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = primary
                        )
                        Text(
                            text = "• 64-bit DSP эквалайзер и Hi-Fi режим\n" +
                                    "• Умная «Моя волна» с локальным DSP-анализом и статистикой\n" +
                                    "• Синхронные тексты песен (.lrc и вшитые теги)\n" +
                                    "• Сменные темы оформления, виджеты и будильник\n" +
                                    "• Встроенные мини-игры и спрятанные пасхалки",
                            style = MaterialTheme.typography.bodySmall,
                            color = muted
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Об авторе",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = primary
                            )
                        }
                        Text(
                            text = "Разработчики: Me_Kot и Fergerdeter.\nПроект создаётся и развивается с душой — все свежие сборки, новости и обратная связь в Telegram-канале @BakaBacker0401.",
                            style = MaterialTheme.typography.bodySmall,
                            color = muted
                        )
                    }
                }

                Button(
                    onClick = onCheckUpdates,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Проверить обновления", fontWeight = FontWeight.Bold)
                }

                FilledTonalButton(
                    onClick = onOpenTelegram,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Telegram-канал автора")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } }
    )
}

@Composable
private fun SettingsRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    trailingIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Rounded.ChevronRight,
    onClick: () -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(trailingIcon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PermissionScreen(showSettingsHint: Boolean, onRequestPermission: () -> Unit, onOpenSettings: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(modifier = Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.MusicNote, null, modifier = Modifier.size(34.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(24.dp))
            Text("Доступ к музыке", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text("Разрешите Baka Backer читать локальные аудиофайлы на телефоне.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            if (showSettingsHint) {
                Spacer(Modifier.height(14.dp))
                Text("Если окно не появилось, откройте настройки и включите «Музыка и аудио».", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(24.dp))
            Button(onClick = onRequestPermission) { Text("Разрешить доступ") }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = onOpenSettings) { Text("Открыть настройки") }
        }
    }
}

@Composable
private fun EmptyLibraryView(hasSearchQuery: Boolean, onRefresh: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Image(
            painter = painterResource(SharedR.drawable.art_teto_empty_library),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(142.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text(if (hasSearchQuery) "Ничего не найдено" else "На телефоне пока нет музыки", style = MaterialTheme.typography.titleMedium)
        if (!hasSearchQuery) {
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = onRefresh) { Icon(Icons.Rounded.Refresh, null); Spacer(Modifier.width(6.dp)); Text("Обновить список") }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackListItem(
    track: AudioTrack, isSelected: Boolean, isSelectionMode: Boolean, isMultiSelected: Boolean, isHighlighted: Boolean,
    compact: Boolean = false,
    onClick: () -> Unit, onLongClick: () -> Unit, onStartMultiSelect: () -> Unit,
    onAddToPlaylist: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit,
    onRemoveFromCurrentPlaylist: (() -> Unit)? = null
) {
    var menu by remember { mutableStateOf(false) }
    val bgCoverActive = LocalBackgroundCoverActive.current

    val targetBg = when {
        isHighlighted -> MaterialTheme.colorScheme.primary.copy(alpha = if (bgCoverActive) 0.32f else 0.28f)
        isMultiSelected -> MaterialTheme.colorScheme.primary.copy(alpha = if (bgCoverActive) 0.22f else 0.18f)
        isSelected -> if (bgCoverActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
        else -> if (bgCoverActive) Color.Transparent else MaterialTheme.colorScheme.background
    }
    val secondaryTextColor = if (bgCoverActive) {
        MaterialTheme.colorScheme.onBackground.copy(alpha = 0.76f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val animatedBg by animateColorAsState(targetBg, tween(320), label = "TrackRowBg")
    val borderMod = if (isHighlighted || isMultiSelected) {
        Modifier.border(
            width = if (isHighlighted) 1.5.dp else 1.dp,
            color = MaterialTheme.colorScheme.primary.copy(alpha = if (isHighlighted) 0.85f else 0.55f),
            shape = RoundedCornerShape(14.dp)
        )
    } else Modifier

    val formattedDuration = remember(track.durationMs) { formatTime(track.durationMs) }

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (compact) 1.5.dp else 3.dp)
            .clip(RoundedCornerShape(14.dp)).background(animatedBg).then(borderMod)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(
                start = if (compact) 10.dp else 12.dp,
                end = if (isSelectionMode) 12.dp else 4.dp,
                top = if (compact) 5.dp else 8.dp,
                bottom = if (compact) 5.dp else 8.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSelectionMode) {
            Checkbox(checked = isMultiSelected, onCheckedChange = { onClick() }, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(10.dp))
        }
        AlbumCover(
            uri = track.albumArtUri,
            modifier = Modifier.size(if (compact) 38.dp else 48.dp),
            cornerRadius = if (compact) 8.dp else 10.dp,
            iconSize = if (compact) 18.dp else 24.dp,
            decodeSizePx = if (compact) 112 else 160
        )
        Spacer(Modifier.width(if (compact) 10.dp else 14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                track.title, style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                fontWeight = if (isSelected || isMultiSelected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (!compact) Spacer(Modifier.height(2.dp))
            Text(
                track.artist,
                style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
                color = secondaryTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(
            formattedDuration,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = secondaryTextColor
        )

        if (!isSelectionMode) {
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(if (compact) 32.dp else 36.dp)) {
                    Icon(Icons.Rounded.MoreVert, "Меню", modifier = Modifier.size(20.dp), tint = secondaryTextColor)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Добавить в плейлист") }, leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) }, onClick = { menu = false; onAddToPlaylist() })
                    DropdownMenuItem(text = { Text("Поделиться") }, leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = { menu = false; onShare() })
                    DropdownMenuItem(text = { Text("Выбрать несколько") }, leadingIcon = { Icon(Icons.Rounded.CheckBox, null) }, onClick = { menu = false; onStartMultiSelect() })
                    if (onRemoveFromCurrentPlaylist != null) {
                        DropdownMenuItem(text = { Text("Убрать из плейлиста") }, leadingIcon = { Icon(Icons.Rounded.PlaylistRemove, null) }, onClick = { menu = false; onRemoveFromCurrentPlaylist() })
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    DropdownMenuItem(
                        text = { Text("Удалить", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menu = false; onDelete() }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackGridCard(
    track: AudioTrack,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    isMultiSelected: Boolean,
    isHighlighted: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onStartMultiSelect: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val bgCoverActive = LocalBackgroundCoverActive.current
    val targetBg = when {
        isHighlighted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
        isMultiSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
        isSelected -> if (bgCoverActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.24f) else MaterialTheme.colorScheme.surfaceVariant
        else -> if (bgCoverActive) MaterialTheme.colorScheme.surface.copy(alpha = 0.42f) else MaterialTheme.colorScheme.surface
    }
    val animatedBg by animateColorAsState(targetBg, tween(320), label = "TrackGridBg")
    val borderMod = if (isHighlighted || isMultiSelected || isSelected) {
        Modifier.border(
            width = if (isHighlighted) 1.5.dp else 1.dp,
            color = MaterialTheme.colorScheme.primary.copy(alpha = if (isHighlighted) 0.85f else 0.50f),
            shape = RoundedCornerShape(16.dp)
        )
    } else Modifier
    val formattedDuration = remember(track.durationMs) { formatTime(track.durationMs) }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(animatedBg)
            .then(borderMod)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(8.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            AlbumCover(
                uri = track.albumArtUri,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                cornerRadius = 12.dp,
                iconSize = 32.dp,
                decodeSizePx = 300
            )
            if (isSelectionMode) {
                Checkbox(
                    checked = isMultiSelected,
                    onCheckedChange = { onClick() },
                    modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).size(26.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isSelected || isMultiSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${track.artist} • $formattedDuration",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!isSelectionMode) {
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.MoreVert, "Меню", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Добавить в плейлист") }, leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) }, onClick = { menu = false; onAddToPlaylist() })
                        DropdownMenuItem(text = { Text("Поделиться") }, leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = { menu = false; onShare() })
                        DropdownMenuItem(text = { Text("Выбрать несколько") }, leadingIcon = { Icon(Icons.Rounded.CheckBox, null) }, onClick = { menu = false; onStartMultiSelect() })
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        DropdownMenuItem(
                            text = { Text("Удалить", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { menu = false; onDelete() }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Stable
private class ExpandablePlayerSheetState(
    private val scope: CoroutineScope
) {
    // 0f = свёрнут (мини-плеер), 1f = полностью раскрыт на весь экран
    var progress by mutableFloatStateOf(0f)
        private set
    var isDragging by mutableStateOf(false)
        private set
    var isOpen by mutableStateOf(false)
        private set
    var containerHeightPx: Float = 2000f

    private var animJob: Job? = null

    val isVisible: Boolean
        get() = isOpen || isDragging || progress > 0.002f

    fun beginDrag() {
        animJob?.cancel()
        animJob = null
        isDragging = true
    }

    fun updateDragProgress(value: Float) {
        progress = value.coerceIn(0f, 1f)
    }

    private fun animateTo(target: Float, damping: Float, stiffness: Float) {
        animJob?.cancel()
        val start = progress.coerceIn(0f, 1f)
        if (abs(target - start) < 0.0005f) {
            progress = target
            animJob = null
            return
        }
        animJob = scope.launch {
            animate(
                initialValue = start,
                targetValue = target,
                animationSpec = spring(dampingRatio = damping, stiffness = stiffness)
            ) { value, _ ->
                progress = value.coerceIn(0f, 1f)
            }
            progress = target
        }
    }

    fun expand() {
        isOpen = true
        isDragging = false
        animateTo(target = 1f, damping = 0.88f, stiffness = 460f)
    }

    fun collapse() {
        isOpen = false
        isDragging = false
        animateTo(target = 0f, damping = 0.90f, stiffness = 500f)
    }

    fun snapCollapsed() {
        animJob?.cancel()
        animJob = null
        isOpen = false
        isDragging = false
        progress = 0f
    }

    fun settleAfterDrag(
        velocityYPxPerSec: Float,
        startedExpanded: Boolean,
        minExpandFraction: Float = 0.06f
    ) {
        isDragging = false
        val cur = progress
        val shouldExpand = if (!startedExpanded) {
            when {
                velocityYPxPerSec < -220f -> true
                velocityYPxPerSec > 320f -> false
                else -> cur >= minExpandFraction
            }
        } else {
            when {
                velocityYPxPerSec > 280f -> false
                velocityYPxPerSec < -280f -> true
                else -> cur > 0.82f
            }
        }
        isOpen = shouldExpand
        animateTo(
            target = if (shouldExpand) 1f else 0f,
            damping = if (shouldExpand) 0.88f else 0.90f,
            stiffness = if (shouldExpand) 460f else 500f
        )
    }
}

@Composable
private fun rememberExpandablePlayerSheetState(): ExpandablePlayerSheetState {
    val scope = rememberCoroutineScope()
    return remember(scope) { ExpandablePlayerSheetState(scope) }
}

@Composable
private fun ExpandablePlayerOverlay(
    sheetState: ExpandablePlayerSheetState,
    containerHeightPx: Float,
    content: @Composable () -> Unit
) {
    val safeHeight = containerHeightPx.coerceAtLeast(1f)
    Box(modifier = Modifier.fillMaxSize()) {
        // Затемнение рисуем напрямую в drawBehind без отдельного graphicsLayer/RenderNode
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val scrimAlpha = (sheetState.progress * 0.52f).coerceIn(0f, 0.52f)
                    if (scrimAlpha > 0.001f) {
                        drawRect(Color.Black.copy(alpha = scrimAlpha))
                    }
                }
        )
        // Смещаем плеер в placement-фазе через Modifier.offset (как slideInVertically):
        // без рекомпозиций, без offscreen alpha-слоя и без багующего на Mali-G57/XOS graphicsLayer + clip
        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset {
                    val p = sheetState.progress.coerceIn(0f, 1f)
                    val offsetY = if (p >= 0.999f) 0 else ((1f - p) * safeHeight).roundToInt()
                    IntOffset(0, offsetY)
                }
        ) {
            content()
        }
    }
}

private fun Modifier.playerSheetExpandDrag(
    sheetState: ExpandablePlayerSheetState,
    containerHeightPx: Float
): Modifier = pointerInput(sheetState) {
    val dragStartSlop = (viewConfiguration.touchSlop * 0.55f).coerceAtLeast(8.dp.toPx())
    val minExpandDistancePx = 42.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val height = sheetState.containerHeightPx.coerceAtLeast(containerHeightPx).coerceAtLeast(1f)
        val velocityTracker = VelocityTracker()
        velocityTracker.addPosition(down.uptimeMillis, down.position)
        var totalDx = 0f
        var totalDy = 0f
        var dragging = false

        while (true) {
            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed || change.changedToUpIgnoreConsumed()) {
                if (dragging) {
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    change.consume()
                }
                break
            }
            val dx = change.position.x - change.previousPosition.x
            val dy = change.position.y - change.previousPosition.y
            totalDx += dx
            totalDy += dy

            if (!dragging) {
                // Мини-плеер не имеет горизонтальных свайпов, поэтому разрешаем естественную диагональную дугу большого пальца
                if (abs(totalDx) > dragStartSlop * 3.5f && abs(totalDx) > abs(totalDy) * 2.2f) break
                if (totalDy < -dragStartSlop && abs(totalDy) >= abs(totalDx) * 0.60f) {
                    dragging = true
                    sheetState.beginDrag()
                    change.consume()
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    sheetState.updateDragProgress((-totalDy / height).coerceIn(0f, 1f))
                }
            } else {
                change.consume()
                velocityTracker.addPosition(change.uptimeMillis, change.position)
                val next = (sheetState.progress - dy / height).coerceIn(0f, 1f)
                sheetState.updateDragProgress(next)
            }
        }

        if (dragging) {
            val velocityY = runCatching { velocityTracker.calculateVelocity().y }.getOrDefault(0f)
            val minFrac = (minExpandDistancePx / height).coerceIn(0.035f, 0.10f)
            sheetState.settleAfterDrag(
                velocityYPxPerSec = velocityY,
                startedExpanded = false,
                minExpandFraction = minFrac
            )
        }
    }
}

private fun Modifier.playerSheetCollapseDrag(
    sheetState: ExpandablePlayerSheetState,
    containerHeightPx: Float
): Modifier = pointerInput(sheetState) {
    val touchSlop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val height = sheetState.containerHeightPx.coerceAtLeast(containerHeightPx).coerceAtLeast(1f)
        val velocityTracker = VelocityTracker()
        var lastScreenY = down.position.y + (1f - sheetState.progress) * height
        velocityTracker.addPosition(down.uptimeMillis, Offset(down.position.x, lastScreenY))
        var totalDx = 0f
        var totalDy = 0f
        var dragging = false

        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed || change.changedToUpIgnoreConsumed()) {
                if (dragging) {
                    val curTransY = (1f - sheetState.progress) * height
                    velocityTracker.addPosition(change.uptimeMillis, Offset(change.position.x, change.position.y + curTransY))
                    change.consume()
                }
                break
            }
            val currentTranslationY = (1f - sheetState.progress) * height
            val screenY = change.position.y + currentTranslationY
            val dx = change.position.x - change.previousPosition.x
            val dy = screenY - lastScreenY
            lastScreenY = screenY
            totalDx += dx
            totalDy += dy

            if (!dragging) {
                if (change.isConsumed) break
                if (abs(totalDx) > touchSlop && abs(totalDx) > abs(totalDy)) break
                if (totalDy > touchSlop && abs(totalDy) > abs(totalDx) * 1.25f) {
                    dragging = true
                    sheetState.beginDrag()
                    change.consume()
                    velocityTracker.addPosition(change.uptimeMillis, Offset(change.position.x, screenY))
                    sheetState.updateDragProgress((1f - totalDy / height).coerceIn(0f, 1f))
                }
            } else {
                change.consume()
                velocityTracker.addPosition(change.uptimeMillis, Offset(change.position.x, screenY))
                val next = (sheetState.progress - dy / height).coerceIn(0f, 1f)
                sheetState.updateDragProgress(next)
            }
        }

        if (dragging) {
            val velocityY = runCatching { velocityTracker.calculateVelocity().y }.getOrDefault(0f)
            sheetState.settleAfterDrag(velocityYPxPerSec = velocityY, startedExpanded = true)
        }
    }
}

@Composable
private fun MiniPlayerBar(
    track: AudioTrack, isPlaying: Boolean, playbackSyncFlow: StateFlow<PlaybackSyncState>,
    isClockActive: Boolean,
    expandDragModifier: Modifier = Modifier,
    onClick: () -> Unit, onLongClick: () -> Unit, onTogglePlayPause: () -> Unit, onSkipNext: () -> Unit
) {
    val bgCoverActive = LocalBackgroundCoverActive.current
    Surface(
        modifier = expandDragModifier,
        color = if (bgCoverActive) MaterialTheme.colorScheme.surface.copy(alpha = 0.78f) else MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = if (bgCoverActive) 0.dp else 2.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            SmoothMiniProgressBar(track.durationMs, playbackSyncFlow, isClockActive)
            Row(
                modifier = Modifier.fillMaxWidth()
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AlbumCover(track.albumArtUri, Modifier.size(44.dp), 8.dp, decodeSizePx = 160)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        track.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        track.artist,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onTogglePlayPause) { Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = MaterialTheme.colorScheme.primary) }
                IconButton(onClick = onSkipNext) { Icon(Icons.Rounded.SkipNext, null, tint = MaterialTheme.colorScheme.onSurface) }
            }
        }
    }
}

/**
 * Мини-плеер для планшетов: плавающая панель с ограниченной шириной вместо растянутой
 * на весь экран полосы — обложка и информация слева, управление и лайк/очередь справа.
 */
@Composable
private fun TabletMiniPlayerBar(
    track: AudioTrack, isPlaying: Boolean, isLiked: Boolean, playbackSyncFlow: StateFlow<PlaybackSyncState>,
    isClockActive: Boolean,
    expandDragModifier: Modifier = Modifier,
    onClick: () -> Unit, onLongClick: () -> Unit, onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit, onSkipNext: () -> Unit, onToggleLike: () -> Unit, onOpenQueue: () -> Unit
) {
    val bgCoverActive = LocalBackgroundCoverActive.current
    val maxWidth = LocalAdaptiveLayout.current.miniPlayerMaxWidth
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        Surface(
            modifier = expandDragModifier
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .widthIn(max = maxWidth),
            shape = RoundedCornerShape(20.dp),
            color = if (bgCoverActive) MaterialTheme.colorScheme.surface.copy(alpha = 0.86f) else MaterialTheme.colorScheme.surface,
            contentColor = onSurface,
            tonalElevation = if (bgCoverActive) 0.dp else 3.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(66.dp)
                        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                        .padding(start = 10.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AlbumCover(track.albumArtUri, Modifier.size(46.dp), 10.dp, decodeSizePx = 160)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            track.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            track.artist,
                            style = MaterialTheme.typography.labelMedium,
                            color = muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onToggleLike) {
                        Icon(
                            if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (isLiked) "Убрать лайк" else "Нравится",
                            tint = if (isLiked) primary else muted
                        )
                    }
                    IconButton(onClick = onSkipPrevious) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Предыдущий трек", tint = onSurface)
                    }
                    IconButton(onClick = onTogglePlayPause) {
                        Icon(
                            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Пауза" else "Воспроизвести",
                            tint = primary
                        )
                    }
                    IconButton(onClick = onSkipNext) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Следующий трек", tint = onSurface)
                    }
                    IconButton(onClick = onOpenQueue) {
                        Icon(Icons.Rounded.QueueMusic, contentDescription = "Очередь воспроизведения", tint = muted)
                    }
                }
                SmoothMiniProgressBar(track.durationMs, playbackSyncFlow, isClockActive)
            }
        }
    }
}

@Composable
private fun SmoothMiniProgressBar(
    fallbackDurationMs: Long,
    playbackSyncFlow: StateFlow<PlaybackSyncState>,
    isClockActive: Boolean
) {
    val sync by playbackSyncFlow.collectAsStateWithLifecycle()
    val safeDuration = (sync.durationMs.takeIf { it > 0L } ?: fallbackDurationMs).coerceAtLeast(1L)
    val clock = rememberSmoothPlaybackClock(sync, safeDuration, isActive = isClockActive)
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val isGlitch = LocalIsGlitchTheme.current

    Canvas(modifier = Modifier.fillMaxWidth().height(if (isGlitch) 3.dp else 2.5.dp)) {
        val frac = (clock.positionMs.doubleValue / safeDuration.toDouble()).toFloat().coerceIn(0f, 1f)
        drawRect(color = trackColor)
        if (frac > 0f) {
            val fillW = size.width * frac
            if (isGlitch) {
                val shift = 2.dp.toPx()
                drawRect(color = GlitchCyan.copy(alpha = 0.85f), topLeft = Offset(0f, 0f), size = Size((fillW - shift).coerceAtLeast(0f), size.height))
                drawRect(color = GlitchMagenta.copy(alpha = 0.85f), topLeft = Offset(shift, 0f), size = Size((fillW).coerceAtMost(size.width - shift).coerceAtLeast(0f), size.height))
                drawRect(color = Color.White, topLeft = Offset(0f, size.height * 0.2f), size = Size(fillW, size.height * 0.6f))
            } else {
                drawRect(color = primaryColor, size = Size(fillW, size.height))
            }
        }
    }
}

// ==================== Полноэкранный плеер ====================

private fun openSystemAudioOutputSwitcher(context: Context) {
    // 1) Нативный системный переключатель вывода звука Android (Bluetooth / динамик / наушники / ЦАП)
    val mediaOutputIntent = Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG").apply {
        setPackage("com.android.systemui")
        putExtra("package_name", context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val openedMediaDialog = runCatching {
        context.startActivity(mediaOutputIntent)
        true
    }.getOrDefault(false)
    if (openedMediaDialog) return

    // 2) Запасной вариант — системная панель громкости/вывода Android 10+
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val openedPanel = runCatching {
            val panel = Intent(Settings.Panel.ACTION_VOLUME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(panel)
            true
        }.getOrDefault(false)
        if (openedPanel) return
    }

    // 3) Финальный запасной вариант — настройки Bluetooth
    runCatching {
        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        Toast.makeText(context, "Не удалось открыть переключатель устройств", Toast.LENGTH_SHORT).show()
    }
}

private fun shareAudioTrack(context: Context, track: AudioTrack) {
    runCatching {
        val shareText = when (track.source) {
            TrackSource.YANDEX_MUSIC -> {
                val id = track.remoteTrackId
                if (!id.isNullOrBlank()) "${track.artist} — ${track.title}\nhttps://music.yandex.ru/track/$id"
                else "${track.artist} — ${track.title}"
            }
            TrackSource.SOUNDCLOUD -> "${track.artist} — ${track.title} (SoundCloud)"
            TrackSource.YOUTUBE_MUSIC -> {
                val vid = track.remoteTrackId
                if (!vid.isNullOrBlank()) "${track.artist} — ${track.title}\nhttps://music.youtube.com/watch?v=$vid"
                else "${track.artist} — ${track.title} (YouTube Music)"
            }
            TrackSource.LOCAL, TrackSource.SERVER -> "${track.artist} — ${track.title}"
        }
        val intent = if (track.source == TrackSource.LOCAL && track.uri != Uri.EMPTY) {
            Intent(Intent.ACTION_SEND).apply {
                type = "audio/*"
                putExtra(Intent.EXTRA_STREAM, track.uri)
                putExtra(Intent.EXTRA_TEXT, shareText)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
        }
        context.startActivity(Intent.createChooser(intent, "Поделиться треком"))
    }.onFailure {
        Toast.makeText(context, "Не удалось поделиться треком", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun FullScreenPlayer(
    track: AudioTrack, isPlaying: Boolean, repeatMode: RepeatMode, isShuffleEnabled: Boolean,
    coverStyle: CoverStyle, controlsLayout: ControlsLayout, coverSwipeDirection: CoverSwipeDirection,
    isEqualizerEnabled: Boolean, audioQualityLabel: String?, amoledBlack: Boolean, isGlitchTheme: Boolean,
    sleepTimerRemainingMs: Long? = null,
    sleepTimerEndOfTrack: Boolean = false,
    onSetSleepTimerMinutes: (Int) -> Unit = {},
    onSetSleepTimerEndOfTrack: () -> Unit = {},
    onCancelSleepTimer: () -> Unit = {},
    gachaEffectId: String? = null,
    gachaFrameId: String? = null,
    gachaAuraCardId: String? = null,
    playbackSyncFlow: StateFlow<PlaybackSyncState>,
    lyrics: LyricsData?, isLyricsLoading: Boolean, hasLyricsFolder: Boolean,
    playbackQueue: ImmutableQueue, currentQueuePosition: Int, isWaveActive: Boolean,
    localLikedTrackIds: Set<Long> = emptySet(),
    yandexLikedTrackIds: Set<String> = emptySet(),
    soundCloudLikedTrackIds: Set<String> = emptySet(),
    youTubeLikedVideoIds: Set<String> = emptySet(),
    collapseDragModifier: Modifier = Modifier,
    onCollapse: () -> Unit, onAddToPlaylist: () -> Unit,
    onToggleTrackLike: (AudioTrack) -> Unit = {},
    onDislikeTrack: (AudioTrack) -> Unit = {},
    onStartWaveByTrack: (AudioTrack) -> Unit = {},
    onOpenAudioOutput: () -> Unit = {},
    onShareTrack: (AudioTrack) -> Unit = {},
    onOpenEqualizer: () -> Unit,
    onOpenAppearance: () -> Unit,
    onTogglePlayPause: () -> Unit, onSkipPrevious: () -> Unit, onSwipePrevious: () -> Unit, onSkipNext: () -> Unit,
    onCycleRepeat: () -> Unit, onToggleShuffle: () -> Unit, onSeek: (Long) -> Unit,
    onPlayQueueItem: (Int) -> Unit,
    onSelectQueueItemPreservingPlayState: (Int) -> Unit,
    onPickLrcFile: () -> Unit, onPickLyricsFolder: () -> Unit, onOpenLyricsEditor: () -> Unit,
    // Планшетный мини-плеер может запросить открытие плеера сразу с очередью
    openQueueOnStart: Boolean = false,
    onQueueOpenRequestConsumed: () -> Unit = {}
) {
    val queueItems = playbackQueue.items
    val sync by playbackSyncFlow.collectAsStateWithLifecycle()

    var showLyrics by remember { mutableStateOf(false) }
    var isQueueOpen by remember { mutableStateOf(openQueueOnStart) }
    var isMoreMenuOpen by remember { mutableStateOf(false) }
    var isSleepTimerDialogOpen by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (openQueueOnStart) onQueueOpenRequestConsumed() }

    val adaptive = LocalAdaptiveLayout.current
    // Планшет и альбом: обложка и управление в двух колонках
    val useTwoPane = adaptive.useTwoPane
    // На широком экране тексты и очередь открываются боковой колонкой и не перекрывают плеер
    val lyricsInSidePanel = adaptive.usePlayerSidePanel && showLyrics
    val queueInSidePanel = adaptive.usePlayerSidePanel && isQueueOpen
    // Тексты заменяют обложку только когда для них нет боковой колонки
    val lyricsReplaceCover = showLyrics && !lyricsInSidePanel

    BackHandler(enabled = isSleepTimerDialogOpen) { isSleepTimerDialogOpen = false }
    BackHandler(enabled = !isSleepTimerDialogOpen && isMoreMenuOpen) { isMoreMenuOpen = false }
    BackHandler(enabled = !isSleepTimerDialogOpen && !isMoreMenuOpen && isQueueOpen) { isQueueOpen = false }

    val isSleepTimerActive = sleepTimerRemainingMs != null || sleepTimerEndOfTrack
    val bgColor = MaterialTheme.colorScheme.background
    val isGradientCoverMode = coverStyle == CoverStyle.GRADIENT && !lyricsReplaceCover &&
        controlsLayout != ControlsLayout.SALT_PLAYER && controlsLayout != ControlsLayout.STELLIO

    val hasQueue = queueItems.isNotEmpty()
    val pageCount = if (hasQueue) queueItems.size else 1
    val initialPage = if (hasQueue && currentQueuePosition in queueItems.indices) {
        currentQueuePosition
    } else {
        0
    }
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { pageCount })

    // Живая синхронизация названия, артиста и длительности прямо с текущей страницей обложки.
    // Если очередь только что перестроилась (например, нажали Shuffle) и Pager ещё не успел
    // прыгнуть на новый индекс текущего трека, не мигаем чужим треком на 1 кадр!
    val displayedTrack by remember(playbackQueue, track, pagerState, lyricsReplaceCover, currentQueuePosition) {
        derivedStateOf {
            val usePagerTrack = !lyricsReplaceCover &&
                queueItems.isNotEmpty() &&
                pagerState.currentPage in queueItems.indices &&
                (pagerState.isScrollInProgress || pagerState.currentPage == currentQueuePosition)
            if (usePagerTrack) {
                queueItems[pagerState.currentPage].track
            } else {
                track
            }
        }
    }
    val isPreviewingOtherPage by remember(track.id, displayedTrack.id) {
        derivedStateOf { displayedTrack.id != track.id }
    }
    val safeDuration = if (isPreviewingOtherPage) {
        displayedTrack.durationMs.coerceAtLeast(1L)
    } else {
        (sync.durationMs.takeIf { it > 0L } ?: track.durationMs).coerceAtLeast(1L)
    }
    val clock = rememberSmoothPlaybackClock(sync, safeDuration, isActive = true)
    val draggingPosState = remember(displayedTrack.id) { mutableStateOf<Long?>(null) }

    val positionProvider: () -> Double = {
        when {
            draggingPosState.value != null -> draggingPosState.value!!.toDouble()
            isPreviewingOtherPage -> 0.0
            else -> clock.positionMs.doubleValue
        }
    }
    val handleSeekCommit: (Long) -> Unit = { targetMs ->
        clock.lockLocalSeek(targetMs.toDouble(), sync.seekNonce)
        draggingPosState.value = null
        onSeek(targetMs)
    }

    // Предзагружаем соседние обложки только после остановки свайпа, чтобы не забивать декодер в момент жеста
    PreloadAdjacentCovers(
        queue = playbackQueue,
        pagerState = pagerState,
        isGradientMode = isGradientCoverMode,
        coverStyle = coverStyle
    )

    // Анти-дребезг: запоминаем последнюю страницу, выбранную пользователем свайпом, чтобы запоздалые IPC-события не откатывали Pager
    var lastPagerCommittedPage by remember { mutableIntStateOf(-1) }
    var lastPagerCommitMs by remember { mutableLongStateOf(0L) }
    var suppressPagerCommitUntilMs by remember { mutableLongStateOf(0L) }
    val curQueuePosState by rememberUpdatedState(currentQueuePosition)
    val curOnSelectQueueItem by rememberUpdatedState(onSelectQueueItemPreservingPlayState)
    val isLyricsOpenState by rememberUpdatedState(lyricsReplaceCover)

    // При переключении режима текста кратковременно подавляем обратный коммит Pager,
    // чтобы при возврате к обложкам старый settledPage не откатил трек назад.
    LaunchedEffect(lyricsReplaceCover) {
        suppressPagerCommitUntilMs = SystemClock.elapsedRealtime() + 450L
    }

    // Синхронизируем Pager при переключении трека кнопками, очередью, Shuffle или автопереходом
    var lastSyncedQueueRef by remember { mutableStateOf(playbackQueue) }
    LaunchedEffect(playbackQueue, currentQueuePosition, lyricsReplaceCover) {
        val queueRebuilt = lastSyncedQueueRef !== playbackQueue
        lastSyncedQueueRef = playbackQueue
        if (lyricsReplaceCover) return@LaunchedEffect
        if (hasQueue && currentQueuePosition in queueItems.indices) {
            val nowMs = SystemClock.elapsedRealtime()
            val isStaleBounceBack = !queueRebuilt &&
                    lastPagerCommittedPage >= 0 &&
                    currentQueuePosition != lastPagerCommittedPage &&
                    (nowMs - lastPagerCommitMs) < 650L
            if (isStaleBounceBack) return@LaunchedEffect
            if (currentQueuePosition == lastPagerCommittedPage) {
                lastPagerCommittedPage = -1
            }
            if (!pagerState.isScrollInProgress && pagerState.currentPage != currentQueuePosition) {
                if (queueRebuilt) {
                    // Очередь перестроилась (Shuffle / новый плейлист) — мгновенно ставим Pager на текущий трек без скролла и отката
                    suppressPagerCommitUntilMs = nowMs + 350L
                    pagerState.scrollToPage(currentQueuePosition)
                } else {
                    val justClosedLyrics = nowMs < suppressPagerCommitUntilMs
                    val delta = abs(currentQueuePosition - pagerState.currentPage)
                    when {
                        justClosedLyrics -> pagerState.scrollToPage(currentQueuePosition)
                        delta == 1 -> pagerState.animateScrollToPage(
                            page = currentQueuePosition,
                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 520f)
                        )
                        delta == 2 -> pagerState.animateScrollToPage(
                            page = currentQueuePosition,
                            animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)
                        )
                        else -> pagerState.scrollToPage(currentQueuePosition)
                    }
                }
            }
        }
    }

    // При завершении свайпа / прокрутки Pager переключаем трек (через оптимистичную склейку в ViewModel)
    LaunchedEffect(pagerState, playbackQueue) {
        snapshotFlow { Triple(pagerState.settledPage, pagerState.isScrollInProgress, queueItems.size) }
            .distinctUntilChanged()
            .collect { (settled, scrolling, size) ->
                if (isLyricsOpenState || SystemClock.elapsedRealtime() < suppressPagerCommitUntilMs) return@collect
                if (!scrolling && size > 0 && settled in queueItems.indices && settled != curQueuePosState) {
                    lastPagerCommittedPage = settled
                    lastPagerCommitMs = SystemClock.elapsedRealtime()
                    curOnSelectQueueItem(queueItems[settled].mediaItemIndex)
                }
            }
    }

    val allowRootCollapseDrag = coverSwipeDirection == CoverSwipeDirection.HORIZONTAL && !lyricsReplaceCover &&
        !(isQueueOpen && !queueInSidePanel) && !isMoreMenuOpen
    val rootGestureMod = if (allowRootCollapseDrag) collapseDragModifier else Modifier
    val headerGestureMod = if (!allowRootCollapseDrag && !isQueueOpen && !isMoreMenuOpen) collapseDragModifier else Modifier

    val isDisplayedTrackLiked = when (displayedTrack.source) {
        TrackSource.LOCAL, TrackSource.SERVER -> displayedTrack.id in localLikedTrackIds
        TrackSource.YANDEX_MUSIC -> displayedTrack.remoteTrackId != null && displayedTrack.remoteTrackId in yandexLikedTrackIds
        TrackSource.SOUNDCLOUD -> displayedTrack.remoteTrackId != null && displayedTrack.remoteTrackId in soundCloudLikedTrackIds
        TrackSource.YOUTUBE_MUSIC -> displayedTrack.remoteTrackId != null && displayedTrack.remoteTrackId in youTubeLikedVideoIds
    }
    val topContextTitle = when {
        showLyrics -> "Текст песни"
        isWaveActive -> "Моя волна"
        displayedTrack.source == TrackSource.YANDEX_MUSIC -> "Яндекс Музыка"
        displayedTrack.source == TrackSource.SOUNDCLOUD -> "SoundCloud"
        displayedTrack.source == TrackSource.SERVER -> "Сервер"
        displayedTrack.source == TrackSource.YOUTUBE_MUSIC -> "YouTube Music"
        else -> "Сейчас играет"
    }
    val displayedQuality = if (isPreviewingOtherPage) null else audioQualityLabel
    val needsAmbientColor = controlsLayout == ControlsLayout.SALT_PLAYER || controlsLayout == ControlsLayout.STELLIO
    val ambientCoverColor = if (needsAmbientColor) {
        rememberAmbientCoverColor(displayedTrack.albumArtUri, fallback = MaterialTheme.colorScheme.primary)
    } else {
        MaterialTheme.colorScheme.primary
    }
    val effectiveSurfaceBg = when (controlsLayout) {
        ControlsLayout.STELLIO -> Color.Black
        ControlsLayout.SALT_PLAYER -> if (amoledBlack) Color.Black else lerp(ambientCoverColor, Color.Black, 0.48f)
        else -> bgColor
    }
    val effectiveQueueIndex = if (queueItems.isNotEmpty() && pagerState.currentPage in queueItems.indices) {
        pagerState.currentPage + 1
    } else if (currentQueuePosition >= 0) {
        currentQueuePosition + 1
    } else 1
    val effectiveQueueTotal = queueItems.size.coerceAtLeast(1)

    Surface(modifier = Modifier.fillMaxSize().then(rootGestureMod), color = effectiveSurfaceBg) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val heroHeight = maxHeight * 0.64f

            // Мягкий динамический градиент под цвет обложки для Salt Player
            if (controlsLayout == ControlsLayout.SALT_PLAYER) {
                val topTint = if (amoledBlack) lerp(ambientCoverColor, Color.Black, 0.80f) else lerp(ambientCoverColor, Color.Black, 0.24f)
                val midTint = if (amoledBlack) Color.Black else lerp(ambientCoverColor, Color.Black, 0.44f)
                val botTint = if (amoledBlack) Color.Black else lerp(ambientCoverColor, Color.Black, 0.62f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(topTint, midTint, botTint)))
                )
            } else if (controlsLayout == ControlsLayout.STELLIO && !lyricsReplaceCover) {
                // Мягкое свечение обложки на чисто чёрной базе Stellio Player
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(maxHeight * 0.56f)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    ambientCoverColor.copy(alpha = 0.24f),
                                    Color.Transparent
                                ),
                                radius = 780f
                            )
                        )
                )
            }

            // Градиентный hero: на телефоне — во всю ширину под интерфейсом, на планшете — заполняет левую колонку
            val gradientHero: @Composable BoxScope.(Modifier) -> Unit = { heroModifier ->
                Box(modifier = heroModifier.clipToBounds()) {
                    QueueCoverPager(
                        pagerState = pagerState,
                        queue = playbackQueue,
                        swipeDirection = coverSwipeDirection,
                        fallbackTrack = track,
                        fallbackCoverStyle = coverStyle,
                        isPlaying = isPlaying,
                        isGradientHero = true,
                        bgColor = bgColor,
                        gachaFrameId = gachaFrameId,
                        gachaAuraCardId = gachaAuraCardId,
                        onSingleTrackNext = onSkipNext,
                        onSingleTrackPrev = onSwipePrevious
                    )

                    // Стационарный верхний градиент для читаемости кнопок верхней панели
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(116.dp)
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Black.copy(alpha = 0.50f),
                                    0.55f to Color.Black.copy(alpha = 0.20f),
                                    1.0f to Color.Transparent
                                )
                            )
                    )

                    // Плавное бесшовное растворение нижней части обложки в фон плеера
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.58f)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.22f to bgColor.copy(alpha = 0.12f),
                                    0.46f to bgColor.copy(alpha = 0.38f),
                                    0.70f to bgColor.copy(alpha = 0.74f),
                                    0.88f to bgColor.copy(alpha = 0.95f),
                                    1.0f to bgColor
                                )
                            )
                    )
                }
            }

            if (isGradientCoverMode && !useTwoPane) {
                gradientHero(
                    Modifier
                        .fillMaxWidth()
                        .height(heroHeight)
                        .align(Alignment.TopCenter)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val topActionTint = if (isGradientCoverMode || controlsLayout == ControlsLayout.SALT_PLAYER || controlsLayout == ControlsLayout.STELLIO) {
                    Color.White
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }

                // Шапка плеера — общая для одноколоночного и двухпанельного режимов
                val headerContent: @Composable () -> Unit = {
                if (controlsLayout == ControlsLayout.SALT_PLAYER && !lyricsReplaceCover) {
                    // Фирменная шапка Salt Player: название и артист сверху слева + иконка устройств вывода справа
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(headerGestureMod)
                            .padding(start = 24.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(onClick = onCollapse)
                        ) {
                            Text(
                                text = displayedTrack.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = displayedTrack.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onOpenAudioOutput, modifier = Modifier.size(40.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Podcasts,
                                contentDescription = "Устройства вывода",
                                tint = Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.size(23.dp)
                            )
                        }
                    }
                } else if (controlsLayout == ControlsLayout.AIMP && !lyricsReplaceCover) {
                    // Фирменная шапка AIMP: очередь слева, контекст + счётчик 10/1107 по центру, ⋮ справа
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(headerGestureMod)
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { isQueueOpen = true }, modifier = Modifier.size(40.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.QueueMusic,
                                contentDescription = "Очередь",
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f),
                                modifier = Modifier.size(23.dp)
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(onClick = onCollapse),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = topContextTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$effectiveQueueIndex/$effectiveQueueTotal",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { isMoreMenuOpen = true }, modifier = Modifier.size(40.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Ещё",
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                } else if ((controlsLayout == ControlsLayout.STELLIO || controlsLayout == ControlsLayout.OTO_MUSIC) && !lyricsReplaceCover) {
                    // Чистый минимализм Stellio и Oto Music: сверху без лишних кнопок (свайп вниз сворачивает)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .then(headerGestureMod)
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().then(headerGestureMod).padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = if (showLyrics) ({ showLyrics = false }) else onCollapse,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowDown, "Свернуть", modifier = Modifier.size(30.dp), tint = topActionTint)
                        }
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = topContextTitle,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (controlsLayout != ControlsLayout.EXPRESSIVE) FontWeight.SemiBold else FontWeight.Medium,
                                    shadow = if (isGradientCoverMode) Shadow(Color.Black.copy(alpha = 0.65f), Offset.Zero, 8f) else null
                                ),
                                color = if (isGradientCoverMode || controlsLayout == ControlsLayout.SALT_PLAYER || controlsLayout == ControlsLayout.STELLIO) Color.White else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            if (showLyrics && lyrics != null) {
                                val suffix = when { lyrics.hasWordSync -> " • дословно"; lyrics.isSynced -> " • синхр."; else -> "" }
                                Text("${lyrics.sourceLabel}$suffix", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        when (controlsLayout) {
                            ControlsLayout.YANDEX -> {
                                IconButton(
                                    onClick = onOpenAudioOutput,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(Icons.Rounded.Devices, "Устройства вывода", tint = topActionTint)
                                }
                                IconButton(
                                    onClick = { isQueueOpen = true },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(Icons.Rounded.QueueMusic, "Очередь", tint = topActionTint)
                                }
                            }

                            ControlsLayout.SPOTIFY -> {
                                IconButton(
                                    onClick = { isMoreMenuOpen = true },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(Icons.Rounded.MoreHoriz, "Ещё", tint = topActionTint)
                                }
                            }

                            ControlsLayout.SALT_PLAYER, ControlsLayout.STELLIO, ControlsLayout.OTO_MUSIC, ControlsLayout.AIMP -> {
                                IconButton(
                                    onClick = { showLyrics = false },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(Icons.Rounded.Close, "Скрыть текст", tint = topActionTint)
                                }
                            }

                            ControlsLayout.EXPRESSIVE -> {
                                if (displayedTrack.source == TrackSource.LOCAL) {
                                    IconButton(
                                        onClick = onAddToPlaylist,
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(Icons.Rounded.PlaylistAdd, "В плейлист", tint = topActionTint)
                                    }
                                }
                                IconButton(
                                    onClick = onOpenEqualizer,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(Icons.Rounded.Equalizer, "Эквалайзер", tint = if (isEqualizerEnabled) MaterialTheme.colorScheme.primary else topActionTint)
                                }
                                IconButton(
                                    onClick = onOpenAppearance,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(Icons.Rounded.Tune, "Оформление", tint = topActionTint)
                                }
                                IconButton(
                                    onClick = { showLyrics = !showLyrics },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(Icons.Rounded.Lyrics, "Текст", tint = if (showLyrics || lyrics != null) MaterialTheme.colorScheme.primary else topActionTint)
                                }
                            }
                        }
                    }
                }

                }

                // Обложка или тексты (когда тексты заменяют обложку)
                val coverContent: @Composable () -> Unit = {
                    Crossfade(targetState = lyricsReplaceCover, animationSpec = tween(360, easing = FastOutSlowInEasing), label = "CoverOrLyrics") { isLyricsMode ->
                        if (isLyricsMode) {
                            Box(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 6.dp)) {
                                LyricsPanel(track.id, lyrics, isLyricsLoading, clock.positionMs, hasLyricsFolder, handleSeekCommit, onPickLrcFile, onPickLyricsFolder, onOpenLyricsEditor)
                            }
                        } else if (!isGradientCoverMode) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                QueueCoverPager(
                                    pagerState = pagerState,
                                    queue = playbackQueue,
                                    swipeDirection = coverSwipeDirection,
                                    fallbackTrack = track,
                                    fallbackCoverStyle = coverStyle,
                                    isPlaying = isPlaying,
                                    isGradientHero = false,
                                    bgColor = bgColor,
                                    gachaFrameId = gachaFrameId,
                                    gachaAuraCardId = gachaAuraCardId,
                                    onSingleTrackNext = onSkipNext,
                                    onSingleTrackPrev = onSwipePrevious
                                )
                            }
                        } else {
                            Spacer(Modifier.fillMaxSize())
                        }
                    }
                }


                // Блок управления — все 7 раскладок
                val controlsContent: @Composable () -> Unit = {
                    when (controlsLayout) {
                        ControlsLayout.EXPRESSIVE -> ExpressiveControlsBlock(
                            track = displayedTrack,
                            isPlaying = isPlaying,
                            repeatMode = repeatMode,
                            isShuffleEnabled = isShuffleEnabled,
                            isLiked = isDisplayedTrackLiked,
                            positionProvider = positionProvider,
                            durationMs = safeDuration,
                            audioQualityLabel = displayedQuality,
                            onToggleLike = { onToggleTrackLike(displayedTrack) },
                            onDislike = { onDislikeTrack(displayedTrack) },
                            onSeekPreview = { draggingPosState.value = it },
                            onSeekCommit = handleSeekCommit,
                            onTogglePlayPause = onTogglePlayPause,
                            onOpenQueue = { isQueueOpen = true },
                            onSkipPrevious = onSkipPrevious,
                            onSkipNext = onSkipNext,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat
                        )
                        ControlsLayout.SPOTIFY -> SpotifyControlsBlock(
                            track = displayedTrack,
                            isPlaying = isPlaying,
                            repeatMode = repeatMode,
                            isShuffleEnabled = isShuffleEnabled,
                            isLiked = isDisplayedTrackLiked,
                            positionProvider = positionProvider,
                            durationMs = safeDuration,
                            audioQualityLabel = displayedQuality,
                            showLyrics = showLyrics,
                            hasLyrics = lyrics != null,
                            onToggleLike = { onToggleTrackLike(displayedTrack) },
                            onDislike = { onDislikeTrack(displayedTrack) },
                            onToggleLyrics = { showLyrics = !showLyrics },
                            onOpenAudioOutput = onOpenAudioOutput,
                            onShare = { onShareTrack(displayedTrack) },
                            onSeekPreview = { draggingPosState.value = it },
                            onSeekCommit = handleSeekCommit,
                            onTogglePlayPause = onTogglePlayPause,
                            onOpenQueue = { isQueueOpen = true },
                            onSkipPrevious = onSkipPrevious,
                            onSkipNext = onSkipNext,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat
                        )
                        ControlsLayout.YANDEX -> YandexControlsBlock(
                            track = displayedTrack,
                            isPlaying = isPlaying,
                            repeatMode = repeatMode,
                            isShuffleEnabled = isShuffleEnabled,
                            isLiked = isDisplayedTrackLiked,
                            positionProvider = positionProvider,
                            durationMs = safeDuration,
                            audioQualityLabel = displayedQuality,
                            showLyrics = showLyrics,
                            hasLyrics = lyrics != null,
                            onToggleLike = { onToggleTrackLike(displayedTrack) },
                            onDislike = { onDislikeTrack(displayedTrack) },
                            onShare = { onShareTrack(displayedTrack) },
                            onOpenMore = { isMoreMenuOpen = true },
                            onStartWaveByTrack = { onStartWaveByTrack(displayedTrack) },
                            onToggleLyrics = { showLyrics = !showLyrics },
                            onSeekPreview = { draggingPosState.value = it },
                            onSeekCommit = handleSeekCommit,
                            onTogglePlayPause = onTogglePlayPause,
                            onOpenQueue = { isQueueOpen = true },
                            onSkipPrevious = onSkipPrevious,
                            onSkipNext = onSkipNext,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat
                        )
                        ControlsLayout.SALT_PLAYER -> SaltPlayerControlsBlock(
                            isPlaying = isPlaying,
                            repeatMode = repeatMode,
                            isEqualizerEnabled = isEqualizerEnabled,
                            isSleepTimerActive = isSleepTimerActive,
                            positionProvider = positionProvider,
                            durationMs = safeDuration,
                            onSeekPreview = { draggingPosState.value = it },
                            onSeekCommit = handleSeekCommit,
                            onTogglePlayPause = onTogglePlayPause,
                            onSkipPrevious = onSkipPrevious,
                            onSkipNext = onSkipNext,
                            onCycleRepeat = onCycleRepeat,
                            onOpenSleepTimer = { isSleepTimerDialogOpen = true },
                            onOpenEqualizer = onOpenEqualizer,
                            onOpenQueue = { isQueueOpen = true },
                            onOpenMore = { isMoreMenuOpen = true }
                        )
                        ControlsLayout.STELLIO -> StellioControlsBlock(
                            track = displayedTrack,
                            isPlaying = isPlaying,
                            repeatMode = repeatMode,
                            isShuffleEnabled = isShuffleEnabled,
                            queueIndex = effectiveQueueIndex,
                            queueTotal = effectiveQueueTotal,
                            ambientAccent = lerp(ambientCoverColor, Color.White, 0.45f),
                            positionProvider = positionProvider,
                            durationMs = safeDuration,
                            audioQualityLabel = displayedQuality,
                            onSeekPreview = { draggingPosState.value = it },
                            onSeekCommit = handleSeekCommit,
                            onTogglePlayPause = onTogglePlayPause,
                            onSkipPrevious = onSkipPrevious,
                            onSkipNext = onSkipNext,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat,
                            onOpenMore = { isMoreMenuOpen = true }
                        )
                        ControlsLayout.OTO_MUSIC -> OtoMusicControlsBlock(
                            track = displayedTrack,
                            isPlaying = isPlaying,
                            repeatMode = repeatMode,
                            isShuffleEnabled = isShuffleEnabled,
                            isLiked = isDisplayedTrackLiked,
                            showLyrics = showLyrics,
                            hasLyrics = lyrics != null,
                            isSleepTimerActive = isSleepTimerActive,
                            positionProvider = positionProvider,
                            durationMs = safeDuration,
                            audioQualityLabel = displayedQuality,
                            onSeekPreview = { draggingPosState.value = it },
                            onSeekCommit = handleSeekCommit,
                            onTogglePlayPause = onTogglePlayPause,
                            onSkipPrevious = onSkipPrevious,
                            onSkipNext = onSkipNext,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat,
                            onToggleLyrics = { showLyrics = !showLyrics },
                            onToggleLike = { onToggleTrackLike(displayedTrack) },
                            onOpenSleepTimer = { isSleepTimerDialogOpen = true },
                            onOpenQueue = { isQueueOpen = true },
                            onOpenMore = { isMoreMenuOpen = true }
                        )
                        ControlsLayout.AIMP -> AimpControlsBlock(
                            track = displayedTrack,
                            isPlaying = isPlaying,
                            repeatMode = repeatMode,
                            isShuffleEnabled = isShuffleEnabled,
                            isLiked = isDisplayedTrackLiked,
                            isEqualizerEnabled = isEqualizerEnabled,
                            isSleepTimerActive = isSleepTimerActive,
                            positionProvider = positionProvider,
                            durationMs = safeDuration,
                            audioQualityLabel = displayedQuality,
                            onSeekPreview = { draggingPosState.value = it },
                            onSeekCommit = handleSeekCommit,
                            onTogglePlayPause = onTogglePlayPause,
                            onSkipPrevious = onSkipPrevious,
                            onSkipNext = onSkipNext,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat,
                            onOpenEqualizer = onOpenEqualizer,
                            onOpenSleepTimer = { isSleepTimerDialogOpen = true },
                            onAddToPlaylist = onAddToPlaylist,
                            onToggleLike = { onToggleTrackLike(displayedTrack) }
                        )
                    }
                }

                if (!useTwoPane) {
                    headerContent()
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { coverContent() }
                    Spacer(Modifier.height(10.dp))
                    Box(modifier = Modifier.fillMaxWidth().then(headerGestureMod)) { controlsContent() }
                } else {
                    // Двухпанельный плеер: обложка слева, управление справа; на широком экране
                    // тексты/очередь занимают третью колонку, не перекрывая плеер
                    val showSidePanel = lyricsInSidePanel || queueInSidePanel
                    val coverPaneFraction = if (showSidePanel) 0.42f else 0.47f
                    val controlsPaneFraction = if (showSidePanel) 0.33f else 0.53f
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .weight(coverPaneFraction)
                                .fillMaxHeight()
                        ) {
                            // Обложка никогда не обрезается и не выталкивает кнопки за экран
                            val coverSide = AdaptiveLayoutMath.playerCoverSideDp(maxWidth.value, maxHeight.value).dp
                            if (isGradientCoverMode) {
                                gradientHero(Modifier.fillMaxSize())
                            } else {
                                QueueCoverPager(
                                    pagerState = pagerState,
                                    queue = playbackQueue,
                                    swipeDirection = coverSwipeDirection,
                                    fallbackTrack = track,
                                    fallbackCoverStyle = coverStyle,
                                    isPlaying = isPlaying,
                                    isGradientHero = false,
                                    bgColor = bgColor,
                                    gachaFrameId = gachaFrameId,
                                    gachaAuraCardId = gachaAuraCardId,
                                    maxCoverSize = coverSide,
                                    onSingleTrackNext = onSkipNext,
                                    onSingleTrackPrev = onSwipePrevious
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(controlsPaneFraction)
                                .fillMaxHeight()
                        ) {
                            headerContent()
                            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                // Управление отцентрировано по ширине колонки и не растягивается
                                Box(modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()) { controlsContent() }
                            }
                        }

                        if (showSidePanel) {
                            Box(
                                modifier = Modifier
                                    .weight(1f - coverPaneFraction - controlsPaneFraction)
                                    .fillMaxHeight()
                            ) {
                                if (queueInSidePanel) {
                                    PlaybackQueueOverlay(
                                        queue = queueItems,
                                        currentQueuePosition = currentQueuePosition,
                                        isShuffleEnabled = isShuffleEnabled,
                                        isWaveActive = isWaveActive,
                                        embedded = true,
                                        onSelectQueueItem = { mediaIdx ->
                                            onPlayQueueItem(mediaIdx)
                                            isQueueOpen = false
                                        },
                                        onDismiss = { isQueueOpen = false }
                                    )
                                } else {
                                    Box(modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp)) {
                                        LyricsPanel(track.id, lyrics, isLyricsLoading, clock.positionMs, hasLyricsFolder, handleSeekCommit, onPickLrcFile, onPickLyricsFolder, onOpenLyricsEditor)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Живой эффект частиц из Гачи (сакура, звёздная пыль, снег, ноты, цифровой дождь)
            GachaPlayerAmbientEffect(
                effectId = gachaEffectId,
                isPlaying = isPlaying,
                accentColor = MaterialTheme.colorScheme.primary
            )

            GlitchThemeAmbientOverlay(enabled = isGlitchTheme)

            AnimatedVisibility(
                visible = isMoreMenuOpen,
                enter = fadeIn(tween(170)) + slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { it }
            ) {
                PlayerMoreOptionsOverlay(
                    track = displayedTrack,
                    audioQualityLabel = displayedQuality,
                    isLiked = isDisplayedTrackLiked,
                    isEqualizerEnabled = isEqualizerEnabled,
                    isSleepTimerActive = isSleepTimerActive,
                    sleepTimerRemainingMs = sleepTimerRemainingMs,
                    sleepTimerEndOfTrack = sleepTimerEndOfTrack,
                    showLyrics = showLyrics,
                    hasLyrics = lyrics != null,
                    onToggleLike = {
                        isMoreMenuOpen = false
                        onToggleTrackLike(displayedTrack)
                    },
                    onDislike = {
                        isMoreMenuOpen = false
                        onDislikeTrack(displayedTrack)
                    },
                    onOpenSleepTimer = {
                        isMoreMenuOpen = false
                        isSleepTimerDialogOpen = true
                    },
                    onOpenEqualizer = {
                        isMoreMenuOpen = false
                        onOpenEqualizer()
                    },
                    onOpenAppearance = {
                        isMoreMenuOpen = false
                        onOpenAppearance()
                    },
                    onToggleLyrics = {
                        isMoreMenuOpen = false
                        showLyrics = !showLyrics
                    },
                    onAddToPlaylist = {
                        isMoreMenuOpen = false
                        onAddToPlaylist()
                    },
                    onOpenAudioOutput = {
                        isMoreMenuOpen = false
                        onOpenAudioOutput()
                    },
                    onShare = {
                        isMoreMenuOpen = false
                        onShareTrack(displayedTrack)
                    },
                    onOpenQueue = {
                        isMoreMenuOpen = false
                        isQueueOpen = true
                    },
                    onDismiss = { isMoreMenuOpen = false }
                )
            }

            if (isSleepTimerDialogOpen) {
                SleepTimerDialog(
                    remainingMs = sleepTimerRemainingMs,
                    endOfTrack = sleepTimerEndOfTrack,
                    onSelectMinutes = { mins ->
                        onSetSleepTimerMinutes(mins)
                        isSleepTimerDialogOpen = false
                    },
                    onSelectEndOfTrack = {
                        onSetSleepTimerEndOfTrack()
                        isSleepTimerDialogOpen = false
                    },
                    onCancelTimer = {
                        onCancelSleepTimer()
                        isSleepTimerDialogOpen = false
                    },
                    onDismiss = { isSleepTimerDialogOpen = false }
                )
            }

            AnimatedVisibility(
                visible = isQueueOpen && !queueInSidePanel,
                enter = fadeIn(tween(180)) + slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it },
                exit = fadeOut(tween(160)) + slideOutVertically(tween(220, easing = FastOutSlowInEasing)) { it }
            ) {
                PlaybackQueueOverlay(
                    queue = queueItems,
                    currentQueuePosition = currentQueuePosition,
                    isShuffleEnabled = isShuffleEnabled,
                    isWaveActive = isWaveActive,
                    onSelectQueueItem = { mediaIdx ->
                        onPlayQueueItem(mediaIdx)
                        isQueueOpen = false
                    },
                    onDismiss = { isQueueOpen = false }
                )
            }
        }
    }
}

@Composable
private fun QueueCoverPager(
    pagerState: PagerState,
    queue: ImmutableQueue,
    swipeDirection: CoverSwipeDirection,
    fallbackTrack: AudioTrack,
    fallbackCoverStyle: CoverStyle,
    isPlaying: Boolean,
    isGradientHero: Boolean,
    bgColor: Color,
    gachaFrameId: String? = null,
    gachaAuraCardId: String? = null,
    // Жёсткое ограничение размера обложки (двухпанельный плеер); по умолчанию не ограничивает
    maxCoverSize: Dp = Dp.Infinity,
    onSingleTrackNext: () -> Unit,
    onSingleTrackPrev: () -> Unit
) {
    val items = queue.items
    val flingBehavior = PagerDefaults.flingBehavior(
        state = pagerState,
        pagerSnapDistance = PagerSnapDistance.atMost(1),
        snapPositionalThreshold = 0.28f,
        snapAnimationSpec = spring(dampingRatio = 0.88f, stiffness = 540f)
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val availableCoverSize = minOf(
            (maxWidth - 20.dp).coerceAtLeast(120.dp),
            (maxHeight - 8.dp).coerceAtLeast(120.dp),
            maxCoverSize.coerceAtLeast(120.dp)
        )

        if (items.size > 1) {
            if (swipeDirection == CoverSwipeDirection.HORIZONTAL) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    flingBehavior = flingBehavior,
                    key = { idx -> items.getOrNull(idx)?.track?.id ?: idx },
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val pageTrack = items.getOrNull(page)?.track ?: fallbackTrack
                    val isActivePage by remember(page, pagerState) {
                        derivedStateOf { !pagerState.isScrollInProgress && page == pagerState.settledPage }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
                                val absOff = abs(pageOffset)
                                val s = 1f - absOff * 0.045f
                                scaleX = s
                                scaleY = s
                                alpha = (1f - absOff * 0.22f).coerceIn(0.72f, 1f)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isGradientHero) {
                            GradientTopAlbumCoverArtwork(albumArtUri = pageTrack.albumArtUri, bgColor = bgColor)
                        } else {
                            StyledAlbumCover(
                                trackId = pageTrack.id,
                                albumArtUri = pageTrack.albumArtUri,
                                coverStyle = fallbackCoverStyle,
                                availableSize = availableCoverSize,
                                isPlaying = isPlaying && isActivePage,
                                isActivePage = isActivePage,
                                gachaFrameId = gachaFrameId,
                                gachaAuraCardId = gachaAuraCardId
                            )
                        }
                    }
                }
            } else {
                VerticalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    flingBehavior = flingBehavior,
                    key = { idx -> items.getOrNull(idx)?.track?.id ?: idx },
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val pageTrack = items.getOrNull(page)?.track ?: fallbackTrack
                    val isActivePage by remember(page, pagerState) {
                        derivedStateOf { !pagerState.isScrollInProgress && page == pagerState.settledPage }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
                                val absOff = abs(pageOffset)
                                val s = 1f - absOff * 0.045f
                                scaleX = s
                                scaleY = s
                                alpha = (1f - absOff * 0.22f).coerceIn(0.72f, 1f)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isGradientHero) {
                            GradientTopAlbumCoverArtwork(albumArtUri = pageTrack.albumArtUri, bgColor = bgColor)
                        } else {
                            StyledAlbumCover(
                                trackId = pageTrack.id,
                                albumArtUri = pageTrack.albumArtUri,
                                coverStyle = fallbackCoverStyle,
                                availableSize = availableCoverSize,
                                isPlaying = isPlaying && isActivePage,
                                isActivePage = isActivePage,
                                gachaFrameId = gachaFrameId,
                                gachaAuraCardId = gachaAuraCardId
                            )
                        }
                    }
                }
            }
        } else {
            SwipeableCoverContainer(
                swipeDirection = swipeDirection,
                onSwipeNext = onSingleTrackNext,
                onSwipePrevious = onSingleTrackPrev,
                contentAlignment = Alignment.Center
            ) {
                if (isGradientHero) {
                    GradientTopAlbumCoverArtwork(albumArtUri = fallbackTrack.albumArtUri, bgColor = bgColor)
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        StyledAlbumCover(
                            trackId = fallbackTrack.id,
                            albumArtUri = fallbackTrack.albumArtUri,
                            coverStyle = fallbackCoverStyle,
                            availableSize = availableCoverSize,
                            isPlaying = isPlaying,
                            isActivePage = true,
                            gachaFrameId = gachaFrameId,
                            gachaAuraCardId = gachaAuraCardId
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreloadAdjacentCovers(
    queue: ImmutableQueue,
    pagerState: PagerState,
    isGradientMode: Boolean,
    coverStyle: CoverStyle
) {
    val context = LocalContext.current
    val decodeSize = if (coverStyle == CoverStyle.VINYL && !isGradientMode) 480 else 640
    val items = queue.items
    val policy = (context.applicationContext as BakaBackerApp).coverCachePolicy
    LaunchedEffect(pagerState, items, decodeSize) {
        if (items.isEmpty()) return@LaunchedEffect
        snapshotFlow { pagerState.settledPage to pagerState.isScrollInProgress }
            .distinctUntilChanged()
            .collectLatest { (centerIndex, scrolling) ->
                if (scrolling) return@collectLatest
                delay(80L)
                val loader = context.imageLoader
                val covers = policy.adjacent(centerIndex, items.size) { items[it].track.albumArtUri }
                coroutineScope {
                    for (uri in covers) launch {
                        val req = ImageRequest.Builder(context)
                            .data(uri)
                            .size(decodeSize)
                            .memoryCacheKey("art_${uri}_$decodeSize")
                            .allowHardware(true)
                            .allowRgb565(true)
                            .build()
                        loader.execute(req)
                    }
                }
            }
    }
}

@Composable
private fun GradientTopAlbumCoverArtwork(albumArtUri: Uri, bgColor: Color) {
    val context = LocalContext.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val onBgColor = MaterialTheme.colorScheme.onBackground
    val request = remember(albumArtUri) {
        ImageRequest.Builder(context)
            .data(albumArtUri)
            .size(640)
            .memoryCacheKey("art_${albumArtUri}_640")
            .placeholderMemoryCacheKey("art_${albumArtUri}_160")
            .allowHardware(true)
            .allowRgb565(true)
            .crossfade(false)
            .build()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        lerp(bgColor, primaryColor, 0.24f),
                        lerp(bgColor, primaryColor, 0.08f),
                        bgColor
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            modifier = Modifier.size(112.dp),
            tint = onBgColor.copy(alpha = 0.14f)
        )

        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun LiveElapsedTimeText(
    positionProvider: () -> Double,
    durationMs: Long,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    padMinutes: Boolean = false
) {
    val currentProvider by rememberUpdatedState(positionProvider)
    val elapsedSec by remember(durationMs) { derivedStateOf { currentProvider().toLong().coerceIn(0L, durationMs) / 1000L } }
    val formatted = if (padMinutes) {
        "%02d:%02d".format(elapsedSec / 60L, elapsedSec % 60L)
    } else {
        "%d:%02d".format(elapsedSec / 60L, elapsedSec % 60L)
    }
    Text(formatted, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = color)
}

@Composable
private fun SwipeableCoverContainer(
    swipeDirection: CoverSwipeDirection,
    onSwipeNext: () -> Unit,
    onSwipePrevious: () -> Unit,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val offsetPx = remember { Animatable(0f) }
    var widthPx by remember { mutableFloatStateOf(900f) }
    var heightPx by remember { mutableFloatStateOf(900f) }
    var lastDelta by remember { mutableFloatStateOf(0f) }

    val curNext by rememberUpdatedState(onSwipeNext)
    val curPrev by rememberUpdatedState(onSwipePrevious)
    LaunchedEffect(swipeDirection) { offsetPx.snapTo(0f) }

    val axisSize = (if (swipeDirection == CoverSwipeDirection.HORIZONTAL) widthPx else heightPx).coerceAtLeast(1f)
    val settleSwipe: () -> Unit = {
        val cur = offsetPx.value; val threshold = axisSize * 0.20f
        val fastNext = lastDelta < -18f && cur < -axisSize * 0.06f
        val fastPrev = lastDelta > 18f && cur > axisSize * 0.06f
        scope.launch {
            when {
                cur < -threshold || fastNext -> {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    offsetPx.animateTo(-axisSize * 0.95f, tween(175, easing = FastOutSlowInEasing))
                    curNext(); offsetPx.snapTo(axisSize * 0.72f)
                    offsetPx.animateTo(0f, spring(0.82f, Spring.StiffnessMediumLow))
                }
                cur > threshold || fastPrev -> {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    offsetPx.animateTo(axisSize * 0.95f, tween(175, easing = FastOutSlowInEasing))
                    curPrev(); offsetPx.snapTo(-axisSize * 0.72f)
                    offsetPx.animateTo(0f, spring(0.82f, Spring.StiffnessMediumLow))
                }
                else -> offsetPx.animateTo(0f, spring(0.78f, Spring.StiffnessMedium))
            }
            lastDelta = 0f
        }
    }

    val dragMod = if (swipeDirection == CoverSwipeDirection.HORIZONTAL) {
        Modifier.pointerInput(CoverSwipeDirection.HORIZONTAL) {
            detectHorizontalDragGestures(onDragStart = { lastDelta = 0f }, onDragCancel = settleSwipe, onDragEnd = settleSwipe) { change, delta ->
                change.consume(); lastDelta = delta
                scope.launch { offsetPx.snapTo((offsetPx.value + delta).coerceIn(-axisSize, axisSize)) }
            }
        }
    } else {
        Modifier.pointerInput(CoverSwipeDirection.VERTICAL) {
            detectVerticalDragGestures(onDragStart = { lastDelta = 0f }, onDragCancel = settleSwipe, onDragEnd = settleSwipe) { change, delta ->
                change.consume(); lastDelta = delta
                scope.launch { offsetPx.snapTo((offsetPx.value + delta).coerceIn(-axisSize, axisSize)) }
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f); heightPx = it.height.toFloat().coerceAtLeast(1f) }.then(dragMod),
        contentAlignment = contentAlignment
    ) {
        Box(
            modifier = Modifier.fillMaxSize().graphicsLayer {
                val curOff = offsetPx.value; val progress = (abs(curOff) / axisSize).coerceIn(0f, 1f)
                if (swipeDirection == CoverSwipeDirection.HORIZONTAL) { translationX = curOff; rotationZ = (curOff / axisSize) * 4.5f }
                else translationY = curOff
                val s = 1f - progress * 0.10f; scaleX = s; scaleY = s
                alpha = (1f - progress * 0.85f).coerceIn(0.12f, 1f)
            },
            contentAlignment = contentAlignment
        ) { content() }
    }
}

@Composable
private fun StyledAlbumCover(
    trackId: Long,
    albumArtUri: Uri,
    coverStyle: CoverStyle,
    availableSize: Dp,
    isPlaying: Boolean,
    isActivePage: Boolean = true,
    gachaFrameId: String? = null,
    gachaAuraCardId: String? = null
) {
    val isGlitch = LocalIsGlitchTheme.current
    Box(modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
        val available = availableSize
        when (coverStyle) {
            CoverStyle.FULL_SQUARE -> Box(modifier = Modifier.size(available), contentAlignment = Alignment.Center) {
                AlbumCover(
                    uri = albumArtUri,
                    modifier = Modifier
                        .fillMaxSize()
                        .chromaticSplitShape(isGlitch, RoundedCornerShape(18.dp), offsetDp = 3.2.dp, alpha = 0.82f),
                    cornerRadius = 18.dp,
                    iconSize = 84.dp,
                    decodeSizePx = 640,
                    crossfade = false
                )
                if (isActivePage) {
                    GachaCoverFrameOverlay(
                        frameId = gachaFrameId,
                        auraCardId = gachaAuraCardId,
                        shape = RoundedCornerShape(18.dp),
                        isPlaying = isPlaying,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            CoverStyle.GRADIENT -> Box(modifier = Modifier.size(available).clip(RoundedCornerShape(18.dp))) {
                GradientTopAlbumCoverArtwork(albumArtUri, MaterialTheme.colorScheme.background)
            }

            CoverStyle.VINYL -> {
                val context = LocalContext.current
                val vinylRequest = remember(albumArtUri) {
                    ImageRequest.Builder(context)
                        .data(albumArtUri)
                        .size(480)
                        .memoryCacheKey("art_${albumArtUri}_480")
                        .placeholderMemoryCacheKey("art_${albumArtUri}_160")
                        .allowHardware(true)
                        .allowRgb565(true)
                        .crossfade(false)
                        .build()
                }
                val rotState = remember(trackId) { mutableFloatStateOf(0f) }
                LaunchedEffect(trackId, isPlaying, isActivePage) {
                    if (!isPlaying || !isActivePage) return@LaunchedEffect
                    var last = 0L
                    while (isActive) {
                        withFrameNanos { now ->
                            if (last != 0L) rotState.floatValue = (rotState.floatValue + ((now - last) / 1e9f) * 22f) % 360f
                            last = now
                        }
                    }
                }
                val disc = available * 0.92f; val accent = MaterialTheme.colorScheme.primary; val bg = MaterialTheme.colorScheme.background
                Box(modifier = Modifier.size(disc), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .chromaticSplitShape(isGlitch, CircleShape, offsetDp = 3.dp, alpha = 0.8f)
                            .graphicsLayer { rotationZ = rotState.floatValue }
                            .clip(CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(Modifier.fillMaxSize()) {
                            val r = size.minDimension * 0.5f
                            drawCircle(Brush.radialGradient(listOf(Color(0xFF232327), Color(0xFF0E0E10), Color(0xFF19191D), Color(0xFF0A0A0C))), r)
                            listOf(0.95f, 0.89f, 0.83f, 0.77f, 0.71f).forEach { drawCircle(Color.White.copy(alpha = 0.08f), r * it, style = Stroke(1.dp.toPx())) }
                            drawCircle(accent.copy(alpha = 0.45f), r * 0.985f, style = Stroke(2.dp.toPx()))
                        }
                        Box(modifier = Modifier.size(disc * 0.64f).clip(CircleShape).border(2.dp, accent.copy(alpha = 0.75f), CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.MusicNote, null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            AsyncImage(vinylRequest, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                        Box(modifier = Modifier.size(disc * 0.11f).clip(CircleShape).background(bg).border(2.dp, accent, CircleShape))
                    }
                    if (isActivePage) {
                        GachaCoverFrameOverlay(
                            frameId = gachaFrameId,
                            auraCardId = gachaAuraCardId,
                            shape = CircleShape,
                            isPlaying = isPlaying,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            CoverStyle.FRAMED -> {
                Box(modifier = Modifier.size(available * 0.94f), contentAlignment = Alignment.Center) {
                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            .chromaticSplitShape(isGlitch, RoundedCornerShape(26.dp), offsetDp = 3.dp, alpha = 0.82f),
                        shape = RoundedCornerShape(26.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        tonalElevation = 4.dp
                    ) { Box(modifier = Modifier.fillMaxSize().padding(12.dp)) { AlbumCover(albumArtUri, Modifier.fillMaxSize(), 18.dp, 72.dp, decodeSizePx = 640, crossfade = false) } }
                    if (isActivePage) {
                        GachaCoverFrameOverlay(
                            frameId = gachaFrameId,
                            auraCardId = gachaAuraCardId,
                            shape = RoundedCornerShape(26.dp),
                            isPlaying = isPlaying,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MinuteMarkersSeekBar(
    positionProvider: () -> Double, durationMs: Long, isExpressiveThumb: Boolean,
    onSeekPreview: (Long) -> Unit, onSeekCommit: (Long) -> Unit, modifier: Modifier = Modifier
) {
    val safeDur = durationMs.coerceAtLeast(1L)
    var isDragging by remember { mutableStateOf(false) }
    val curDur by rememberUpdatedState(safeDur)
    val curProvider by rememberUpdatedState(positionProvider)
    val curPreview by rememberUpdatedState(onSeekPreview)
    val curCommit by rememberUpdatedState(onSeekCommit)

    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val trackBg = MaterialTheme.colorScheme.surfaceVariant
    val isGlitch = LocalIsGlitchTheme.current

    Box(
        modifier = modifier.fillMaxWidth().height(36.dp).pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val pad = 10.dp.toPx(); val usable = (size.width.toFloat() - pad * 2f).coerceAtLeast(1f)
                fun calc(x: Float) = (((x - pad) / usable).coerceIn(0f, 1f) * curDur).toLong()
                isDragging = true; var last = calc(down.position.x); curPreview(last)
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: ev.changes.firstOrNull() ?: break
                    if (ch.changedToUpIgnoreConsumed() || !ch.pressed) { ch.consume(); break }
                    if (ch.position != ch.previousPosition) { ch.consume(); last = calc(ch.position.x); curPreview(last) }
                }
                isDragging = false; curCommit(last)
            }
        },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val frac = (curProvider() / safeDur.toDouble()).toFloat().coerceIn(0f, 1f)
            val pad = 10.dp.toPx(); val start = pad; val end = size.width - pad
            val w = (end - start).coerceAtLeast(1f); val cy = size.height * 0.5f; val tx = start + frac * w
            val th = (if (isExpressiveThumb) 4.dp else 3.5.dp).toPx()
            val gap = if (isExpressiveThumb) 6.dp.toPx() else 0f
            val chromaticShift = 1.6.dp.toPx()

            if (isExpressiveThumb) {
                if (tx - gap > start) {
                    if (isGlitch) {
                        drawLine(GlitchCyan.copy(alpha = 0.85f), Offset(start, cy - chromaticShift * 0.7f), Offset(tx - gap, cy - chromaticShift * 0.7f), th, StrokeCap.Round)
                        drawLine(GlitchMagenta.copy(alpha = 0.85f), Offset(start, cy + chromaticShift * 0.7f), Offset(tx - gap, cy + chromaticShift * 0.7f), th, StrokeCap.Round)
                    }
                    drawLine(primary, Offset(start, cy), Offset(tx - gap, cy), th, StrokeCap.Round)
                }
                if (tx + gap < end) drawLine(trackBg, Offset(tx + gap, cy), Offset(end, cy), th, StrokeCap.Round)
            } else {
                drawLine(trackBg, Offset(start, cy), Offset(end, cy), th, StrokeCap.Round)
                if (tx > start) {
                    if (isGlitch) {
                        drawLine(GlitchCyan.copy(alpha = 0.85f), Offset(start, cy - chromaticShift * 0.7f), Offset(tx, cy - chromaticShift * 0.7f), th, StrokeCap.Round)
                        drawLine(GlitchMagenta.copy(alpha = 0.85f), Offset(start, cy + chromaticShift * 0.7f), Offset(tx, cy + chromaticShift * 0.7f), th, StrokeCap.Round)
                    }
                    drawLine(primary, Offset(start, cy), Offset(tx, cy), th, StrokeCap.Round)
                }
            }

            val endMargin = 1_500L
            if (safeDur > 60_000L + endMargin) {
                val totalMarks = ((safeDur - endMargin) / 60_000L).toInt()
                val step = when { totalMarks <= 25 -> 1; totalMarks <= 60 -> 5; else -> 10 }
                val hideZone = if (isExpressiveThumb) gap + 4.dp.toPx() else 8.dp.toPx()
                val r = 2.8.dp.toPx(); var min = step
                while (min * 60_000L < safeDur - endMargin) {
                    val df = (min * 60_000L).toFloat() / safeDur.toFloat(); val dx = start + df * w
                    if (abs(dx - tx) > hideZone) drawCircle(if (df <= frac) onPrimary.copy(alpha = 0.9f) else primary.copy(alpha = 0.9f), r, Offset(dx, cy))
                    min += step
                }
            }

            if (isExpressiveThumb) {
                val thumbW = (if (isDragging) 6.dp else 4.5.dp).toPx()
                val thumbH = (if (isDragging) 24.dp else 18.dp).toPx()
                val cr = CornerRadius(thumbW * 0.5f, thumbW * 0.5f)
                if (isGlitch) {
                    drawRoundRect(GlitchCyan.copy(alpha = 0.85f), Offset(tx - thumbW * 0.5f - chromaticShift, cy - thumbH * 0.5f), Size(thumbW, thumbH), cr)
                    drawRoundRect(GlitchMagenta.copy(alpha = 0.85f), Offset(tx - thumbW * 0.5f + chromaticShift, cy - thumbH * 0.5f), Size(thumbW, thumbH), cr)
                }
                drawRoundRect(primary, Offset(tx - thumbW * 0.5f, cy - thumbH * 0.5f), Size(thumbW, thumbH), cr)
            } else {
                val thumbR = (if (isDragging) 8.5.dp else 6.5.dp).toPx()
                if (isGlitch) {
                    drawCircle(GlitchCyan.copy(alpha = 0.85f), thumbR, Offset(tx - chromaticShift, cy))
                    drawCircle(GlitchMagenta.copy(alpha = 0.85f), thumbR, Offset(tx + chromaticShift, cy))
                }
                drawCircle(primary, thumbR, Offset(tx, cy))
            }
        }
    }
}

@Composable
private fun SwipeUpPlayPauseButton(
    isPlaying: Boolean,
    shape: Shape,
    containerColor: Color,
    contentColor: Color,
    iconSize: Dp,
    onTogglePlayPause: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val isGlitch = LocalIsGlitchTheme.current
    val curToggle by rememberUpdatedState(onTogglePlayPause)
    val curOpenQueue by rememberUpdatedState(onOpenQueue)
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (isPressed) 0.94f else 1f, tween(90), label = "play_btn_scale")

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .chromaticSplitShape(isGlitch, shape, offsetDp = 2.4.dp)
            .clip(shape)
            .background(containerColor)
            .pointerInput(Unit) {
                val swipeUpThresholdPx = 28.dp.toPx()
                val tapSlopPx = 20.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startY = down.position.y
                    var lastY = startY
                    var openedQueue = false
                    isPressed = true
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: ev.changes.firstOrNull() ?: break
                        if (ch.changedToUpIgnoreConsumed() || !ch.pressed) {
                            ch.consume()
                            break
                        }
                        lastY = ch.position.y
                        if (!openedQueue && (startY - lastY) >= swipeUpThresholdPx) {
                            openedQueue = true
                            ch.consume()
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            curOpenQueue()
                            break
                        }
                    }
                    isPressed = false
                    if (!openedQueue && abs(lastY - startY) <= tapSlopPx) {
                        curToggle()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = if (isPlaying) "Пауза" else "Воспроизвести",
            modifier = Modifier.size(iconSize),
            tint = contentColor
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 5.dp)
                .width(16.dp)
                .height(2.5.dp)
                .clip(RoundedCornerShape(50))
                .background(contentColor.copy(alpha = 0.42f))
        )
    }
}

@Composable
private fun PlaybackQueueOverlay(
    queue: List<QueueEntry>,
    currentQueuePosition: Int,
    isShuffleEnabled: Boolean,
    isWaveActive: Boolean,
    // true — панель встроена в колонку плеера (планшет), без scrim и жеста закрытия
    embedded: Boolean = false,
    onSelectQueueItem: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(queue.size, currentQueuePosition) {
        if (currentQueuePosition in queue.indices) {
            listState.scrollToItem((currentQueuePosition - 2).coerceAtLeast(0))
        }
    }

    Box(
        modifier = if (embedded) {
            Modifier.fillMaxSize()
        } else {
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f))
                .clickable(onClick = onDismiss)
        },
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .then(if (embedded) Modifier.fillMaxSize() else Modifier.widthIn(max = LocalAdaptiveLayout.current.sheetMaxWidth).fillMaxWidth().fillMaxHeight(0.76f))
                .clickable(enabled = false) { },
            shape = if (embedded) RoundedCornerShape(18.dp) else RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                // Встроенной колонке нижний отступ даёт сам плеер
            ) {
                if (!embedded) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            var dragSum = 0f
                            detectVerticalDragGestures(
                                onDragStart = { dragSum = 0f },
                                onDragEnd = { if (dragSum > 70.dp.toPx()) onDismiss() },
                                onDragCancel = { }
                            ) { change, dy ->
                                dragSum += dy
                                if (dy > 0f) change.consume()
                            }
                        }
                        .padding(top = 10.dp, bottom = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(42.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                    )
                }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Список воспроизведения",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        val modeTag = buildString {
                            if (queue.isNotEmpty()) {
                                val pos = (currentQueuePosition + 1).coerceIn(1, queue.size)
                                append("$pos из ${queue.size}")
                            } else {
                                append("Очередь пуста")
                            }
                            if (isWaveActive) append(" • Моя волна")
                            else if (isShuffleEnabled) append(" • Перемешано")
                        }
                        Text(
                            text = modeTag,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть очередь")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))

                if (queue.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Очередь воспроизведения пуста",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(
                            items = queue,
                            key = { idx, entry -> "${idx}_${entry.mediaItemIndex}_${entry.track.id}" },
                            contentType = { _, _ -> "queue_track" }
                        ) { index, entry ->
                            val isCurrent = index == currentQueuePosition
                            val isPast = currentQueuePosition >= 0 && index < currentQueuePosition
                            val rowAlpha = if (isPast) 0.56f else 1f
                            val rowBg = if (isCurrent) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.background.copy(alpha = 0.45f)
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(rowBg)
                                    .then(
                                        if (isCurrent) Modifier.border(
                                            1.dp,
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                            RoundedCornerShape(14.dp)
                                        ) else Modifier
                                    )
                                    .clickable { onSelectQueueItem(entry.mediaItemIndex) }
                                    .graphicsLayer { alpha = rowAlpha }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.width(30.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isCurrent) {
                                        Icon(
                                            imageVector = Icons.Rounded.GraphicEq,
                                            contentDescription = "Играет",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    } else {
                                        Text(
                                            text = "${index + 1}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(Modifier.width(6.dp))
                                AlbumCover(entry.track.albumArtUri, Modifier.size(42.dp), 8.dp, decodeSizePx = 144)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.track.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (isCurrent) "Сейчас • ${entry.track.artist}" else entry.track.artist,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = formatTime(entry.track.durationMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioQualityLabel(
    audioQualityLabel: String?,
    modifier: Modifier = Modifier
) {
    val label = audioQualityLabel?.takeIf { it.isNotBlank() }
    if (label != null) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier.padding(horizontal = 8.dp)
        )
    } else {
        Spacer(modifier)
    }
}

@Composable
private fun PlayerMoreOptionsOverlay(
    track: AudioTrack,
    audioQualityLabel: String?,
    isLiked: Boolean,
    isEqualizerEnabled: Boolean,
    isSleepTimerActive: Boolean,
    sleepTimerRemainingMs: Long?,
    sleepTimerEndOfTrack: Boolean,
    showLyrics: Boolean,
    hasLyrics: Boolean,
    onToggleLike: () -> Unit,
    onDislike: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenAppearance: () -> Unit,
    onToggleLyrics: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onOpenAudioOutput: () -> Unit,
    onShare: () -> Unit,
    onOpenQueue: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter
    ) {
        // На планшете лист не растягивается на весь экран, а центрируется
        Surface(
            modifier = Modifier
                .widthIn(max = LocalAdaptiveLayout.current.sheetMaxWidth)
                .fillMaxWidth()
                .clickable(enabled = false) { },
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(42.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AlbumCover(
                        uri = track.albumArtUri,
                        modifier = Modifier.size(46.dp),
                        cornerRadius = 10.dp,
                        iconSize = 22.dp,
                        decodeSizePx = 160
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(track.artist)
                                if (!audioQualityLabel.isNullOrBlank()) append(" • $audioQualityLabel")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                Spacer(Modifier.height(4.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    SettingsRow(
                        icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        title = if (isLiked) "Убрать лайк" else "Нравится",
                        subtitle = if (isLiked) "Трек в избранном" else "Отметить любимым",
                        onClick = onToggleLike
                    )
                    SettingsRow(
                        icon = Icons.Rounded.HeartBroken,
                        title = "Не нравится",
                        subtitle = "Поставить дизлайк и пропустить",
                        onClick = onDislike
                    )
                    val sleepSubtitle = when {
                        sleepTimerEndOfTrack -> "Включён • пауза в конце трека"
                        sleepTimerRemainingMs != null -> "Включён • осталось ${formatTime(sleepTimerRemainingMs)}"
                        else -> "Выключен"
                    }
                    SettingsRow(
                        icon = Icons.Rounded.Timer,
                        title = "Таймер сна",
                        subtitle = sleepSubtitle,
                        onClick = onOpenSleepTimer
                    )
                    SettingsRow(
                        icon = Icons.Rounded.Equalizer,
                        title = "Эквалайзер",
                        subtitle = if (isEqualizerEnabled) "64-bit DSP • включён" else "64-bit DSP • выключен",
                        onClick = onOpenEqualizer
                    )
                    SettingsRow(
                        icon = Icons.Rounded.Tune,
                        title = "Темы и оформление плеера",
                        subtitle = "Обложка, раскладка кнопок, темы",
                        onClick = onOpenAppearance
                    )
                    SettingsRow(
                        icon = Icons.Rounded.Lyrics,
                        title = if (showLyrics) "Скрыть текст песни" else "Текст песни",
                        subtitle = if (hasLyrics) "Текст найден" else "Открыть панель текста / LRC",
                        onClick = onToggleLyrics
                    )
                    if (track.source == TrackSource.LOCAL) {
                        SettingsRow(
                            icon = Icons.Rounded.PlaylistAdd,
                            title = "Добавить в плейлист",
                            subtitle = "Сохранить в локальный плейлист",
                            onClick = onAddToPlaylist
                        )
                    }
                    SettingsRow(
                        icon = Icons.Rounded.Devices,
                        title = "Устройства вывода звука",
                        subtitle = "Bluetooth, наушники, динамик",
                        onClick = onOpenAudioOutput
                    )
                    SettingsRow(
                        icon = Icons.Rounded.IosShare,
                        title = "Поделиться треком",
                        subtitle = "Отправить название или файл",
                        onClick = onShare
                    )
                    SettingsRow(
                        icon = Icons.Rounded.QueueMusic,
                        title = "Очередь воспроизведения",
                        subtitle = "Открыть список следующих треков",
                        onClick = onOpenQueue
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpressiveControlsBlock(
    track: AudioTrack, isPlaying: Boolean, repeatMode: RepeatMode, isShuffleEnabled: Boolean,
    isLiked: Boolean,
    positionProvider: () -> Double, durationMs: Long, audioQualityLabel: String?,
    onToggleLike: () -> Unit, onDislike: () -> Unit,
    onSeekPreview: (Long) -> Unit, onSeekCommit: (Long) -> Unit,
    onTogglePlayPause: () -> Unit, onOpenQueue: () -> Unit, onSkipPrevious: () -> Unit, onSkipNext: () -> Unit,
    onToggleShuffle: () -> Unit, onCycleRepeat: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onDislike, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.HeartBroken, "Не нравится", modifier = Modifier.size(22.dp), tint = muted)
            }
            IconButton(onClick = onToggleLike, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Нравится",
                    modifier = Modifier.size(24.dp),
                    tint = if (isLiked) primary else muted
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        MinuteMarkersSeekBar(positionProvider, durationMs, true, onSeekPreview, onSeekCommit)
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            LiveElapsedTimeText(positionProvider, durationMs)
            AudioQualityLabel(audioQualityLabel, modifier = Modifier.weight(1f))
            Text(formatTime(durationMs), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = muted)
        }
        Spacer(Modifier.height(14.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShuffleModeButton(isShuffleEnabled, onToggleShuffle)
            Box(modifier = Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onSkipPrevious), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.SkipPrevious, "Предыдущий", modifier = Modifier.size(30.dp), tint = MaterialTheme.colorScheme.onSurface)
            }
            SwipeUpPlayPauseButton(
                isPlaying = isPlaying,
                shape = RoundedCornerShape(30.dp),
                containerColor = primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                iconSize = 34.dp,
                onTogglePlayPause = onTogglePlayPause,
                onOpenQueue = onOpenQueue,
                modifier = Modifier.weight(1.38f).height(60.dp)
            )
            Box(modifier = Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onSkipNext), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.SkipNext, "Следующий", modifier = Modifier.size(30.dp), tint = MaterialTheme.colorScheme.onSurface)
            }
            RepeatModeButton(repeatMode, onCycleRepeat)
        }
    }
}

@Composable
private fun SpotifyControlsBlock(
    track: AudioTrack, isPlaying: Boolean, repeatMode: RepeatMode, isShuffleEnabled: Boolean,
    isLiked: Boolean,
    positionProvider: () -> Double, durationMs: Long, audioQualityLabel: String?,
    showLyrics: Boolean, hasLyrics: Boolean,
    onToggleLike: () -> Unit, onDislike: () -> Unit,
    onToggleLyrics: () -> Unit, onOpenAudioOutput: () -> Unit, onShare: () -> Unit,
    onSeekPreview: (Long) -> Unit, onSeekCommit: (Long) -> Unit,
    onTogglePlayPause: () -> Unit, onOpenQueue: () -> Unit, onSkipPrevious: () -> Unit, onSkipNext: () -> Unit,
    onToggleShuffle: () -> Unit, onCycleRepeat: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, style = MaterialTheme.typography.bodyLarge, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onDislike, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Rounded.HeartBroken, "Не нравится", modifier = Modifier.size(21.dp), tint = muted)
            }
            IconButton(onClick = onToggleLike, modifier = Modifier.size(42.dp)) {
                Icon(
                    imageVector = if (isLiked) Icons.Rounded.CheckCircle else Icons.Rounded.AddCircleOutline,
                    contentDescription = if (isLiked) "В любимых" else "Добавить в любимые",
                    modifier = Modifier.size(28.dp),
                    tint = if (isLiked) primary else MaterialTheme.colorScheme.onSurface
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        MinuteMarkersSeekBar(positionProvider, durationMs, false, onSeekPreview, onSeekCommit)
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            LiveElapsedTimeText(positionProvider, durationMs)
            AudioQualityLabel(audioQualityLabel, modifier = Modifier.weight(1f))
            Text(formatTime(durationMs), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = muted)
        }
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            ShuffleModeButton(isShuffleEnabled, onToggleShuffle)
            IconButton(onClick = onSkipPrevious, modifier = Modifier.size(54.dp)) {
                Icon(Icons.Rounded.SkipPrevious, "Предыдущий", modifier = Modifier.size(38.dp))
            }
            SwipeUpPlayPauseButton(
                isPlaying = isPlaying,
                shape = CircleShape,
                containerColor = primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                iconSize = 38.dp,
                onTogglePlayPause = onTogglePlayPause,
                onOpenQueue = onOpenQueue,
                modifier = Modifier.size(66.dp)
            )
            IconButton(onClick = onSkipNext, modifier = Modifier.size(54.dp)) {
                Icon(Icons.Rounded.SkipNext, "Следующий", modifier = Modifier.size(38.dp))
            }
            RepeatModeButton(repeatMode, onCycleRepeat)
        }
        Spacer(Modifier.height(12.dp))
        // Нижняя утилитарная строка в стиле Spotify: Устройства слева, Текст + Поделиться + Очередь справа
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onOpenAudioOutput, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.SpeakerGroup, "Устройства вывода", modifier = Modifier.size(21.dp), tint = muted)
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onToggleLyrics, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Lyrics,
                    contentDescription = "Текст песни",
                    modifier = Modifier.size(21.dp),
                    tint = if (showLyrics || hasLyrics) primary else muted
                )
            }
            IconButton(onClick = onShare, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.IosShare, "Поделиться", modifier = Modifier.size(20.dp), tint = muted)
            }
            IconButton(onClick = onOpenQueue, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.QueueMusic, "Очередь", modifier = Modifier.size(22.dp), tint = muted)
            }
        }
    }
}

@Composable
private fun YandexControlsBlock(
    track: AudioTrack, isPlaying: Boolean, repeatMode: RepeatMode, isShuffleEnabled: Boolean,
    isLiked: Boolean,
    positionProvider: () -> Double, durationMs: Long, audioQualityLabel: String?,
    showLyrics: Boolean, hasLyrics: Boolean,
    onToggleLike: () -> Unit, onDislike: () -> Unit,
    onShare: () -> Unit, onOpenMore: () -> Unit, onStartWaveByTrack: () -> Unit,
    onToggleLyrics: () -> Unit,
    onSeekPreview: (Long) -> Unit, onSeekCommit: (Long) -> Unit,
    onTogglePlayPause: () -> Unit, onOpenQueue: () -> Unit, onSkipPrevious: () -> Unit, onSkipNext: () -> Unit,
    onToggleShuffle: () -> Unit, onCycleRepeat: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val pillBase = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    val pillActive = primary.copy(alpha = 0.22f)

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        // Строка трека в стиле Яндекс Музыки: круглая мини-обложка + название/артист + Поделиться + ⋮
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AlbumCover(
                uri = track.albumArtUri,
                modifier = Modifier.size(40.dp),
                cornerRadius = 20.dp,
                iconSize = 18.dp,
                decodeSizePx = 160
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onShare, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Rounded.IosShare, "Поделиться", modifier = Modifier.size(21.dp), tint = muted)
            }
            IconButton(onClick = onOpenMore, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Rounded.MoreVert, "Ещё", modifier = Modifier.size(22.dp), tint = muted)
            }
        }

        Spacer(Modifier.height(8.dp))
        MinuteMarkersSeekBar(positionProvider, durationMs, false, onSeekPreview, onSeekCommit)
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            LiveElapsedTimeText(positionProvider, durationMs)
            AudioQualityLabel(audioQualityLabel, modifier = Modifier.weight(1f))
            Text(formatTime(durationMs), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = muted)
        }

        Spacer(Modifier.height(10.dp))
        // Основной ряд управления: Дизлайк | Назад | Play/Pause | Вперёд | Лайк
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDislike, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Rounded.HeartBroken, "Не нравится", modifier = Modifier.size(24.dp), tint = muted)
            }
            IconButton(onClick = onSkipPrevious, modifier = Modifier.size(54.dp)) {
                Icon(Icons.Rounded.SkipPrevious, "Предыдущий", modifier = Modifier.size(36.dp), tint = onSurface)
            }
            SwipeUpPlayPauseButton(
                isPlaying = isPlaying,
                shape = CircleShape,
                containerColor = primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                iconSize = 36.dp,
                onTogglePlayPause = onTogglePlayPause,
                onOpenQueue = onOpenQueue,
                modifier = Modifier.size(66.dp)
            )
            IconButton(onClick = onSkipNext, modifier = Modifier.size(54.dp)) {
                Icon(Icons.Rounded.SkipNext, "Следующий", modifier = Modifier.size(36.dp), tint = onSurface)
            }
            IconButton(onClick = onToggleLike, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Нравится",
                    modifier = Modifier.size(25.dp),
                    tint = if (isLiked) primary else muted
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        // 3 капсулы как на скрине Яндекса: [Повтор] • [Текст песни] • [Перемешать]
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val repeatActive = repeatMode != RepeatMode.OFF
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(21.dp))
                    .background(if (repeatActive) pillActive else pillBase)
                    .clickable(onClick = onCycleRepeat),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = "Повтор",
                    modifier = Modifier.size(21.dp),
                    tint = if (repeatActive) primary else onSurface.copy(alpha = 0.85f)
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(21.dp))
                    .background(if (showLyrics) pillActive else pillBase)
                    .clickable(onClick = onToggleLyrics),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lyrics,
                    contentDescription = "Текст песни",
                    modifier = Modifier.size(21.dp),
                    tint = if (showLyrics || hasLyrics) primary else onSurface.copy(alpha = 0.85f)
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(21.dp))
                    .background(if (isShuffleEnabled) pillActive else pillBase)
                    .clickable(onClick = onToggleShuffle),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = "Перемешать",
                    modifier = Modifier.size(21.dp),
                    tint = if (isShuffleEnabled) primary else onSurface.copy(alpha = 0.85f)
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        // Нижний баннер «Моя волна по треку ▶ <название>»
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                            primary.copy(alpha = 0.24f),
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f)
                        )
                    )
                )
                .border(1.dp, primary.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                .clickable(onClick = onStartWaveByTrack)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Моя волна по треку",
                    style = MaterialTheme.typography.labelSmall,
                    color = onSurface.copy(alpha = 0.78f),
                    maxLines = 1
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = onSurface
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ShuffleModeButton(isEnabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Shuffle, "Перемешать", modifier = Modifier.size(23.dp), tint = if (isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(3.dp))
            Box(modifier = Modifier.size(4.dp).clip(CircleShape).background(if (isEnabled) MaterialTheme.colorScheme.primary else Color.Transparent))
        }
    }
}

@Composable
private fun RepeatModeButton(repeatMode: RepeatMode, onClick: () -> Unit) {
    val active = repeatMode != RepeatMode.OFF
    IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(if (repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Повтор", modifier = Modifier.size(23.dp), tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(3.dp))
            Box(modifier = Modifier.size(4.dp).clip(CircleShape).background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent))
        }
    }
}

// ==================== Salt Player / Stellio Player / Oto Music + Таймер сна ====================

private val ambientCoverColorCache = LruCache<String, Int>(64)

@Composable
private fun rememberAmbientCoverColor(albumArtUri: Uri, fallback: Color): Color {
    val context = LocalContext.current
    val key = albumArtUri.toString()
    var target by remember(key) {
        val cached = ambientCoverColorCache.get(key)
        mutableStateOf(if (cached != null) Color(cached) else fallback)
    }

    LaunchedEffect(key) {
        if (ambientCoverColorCache.get(key) != null) return@LaunchedEffect
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val req = ImageRequest.Builder(context)
                    .data(albumArtUri)
                    .size(48, 48)
                    .allowHardware(false)
                    .build()
                val res = context.imageLoader.execute(req)
                val bmp = res.drawable?.toBitmap(width = 48, height = 48) ?: return@runCatching null
                var rSum = 0L; var gSum = 0L; var bSum = 0L; var weightSum = 0L
                val hsv = FloatArray(3)
                for (y in 0 until bmp.height step 2) {
                    for (x in 0 until bmp.width step 2) {
                        val px = bmp.getPixel(x, y)
                        if (android.graphics.Color.alpha(px) < 160) continue
                        android.graphics.Color.colorToHSV(px, hsv)
                        val sat = hsv[1]
                        val v = hsv[2]
                        if (v < 0.08f) continue
                        val w = if (sat > 0.22f && v in 0.16f..0.94f) (1 + (sat * 8f).toInt()) else 1
                        rSum += android.graphics.Color.red(px).toLong() * w
                        gSum += android.graphics.Color.green(px).toLong() * w
                        bSum += android.graphics.Color.blue(px).toLong() * w
                        weightSum += w
                    }
                }
                if (weightSum <= 0L) null else android.graphics.Color.rgb(
                    (rSum / weightSum).toInt().coerceIn(0, 255),
                    (gSum / weightSum).toInt().coerceIn(0, 255),
                    (bSum / weightSum).toInt().coerceIn(0, 255)
                )
            }.getOrNull()
        }
        if (extracted != null) {
            ambientCoverColorCache.put(key, extracted)
            target = Color(extracted)
        }
    }

    val animated by animateColorAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 420),
        label = "AmbientCoverColor"
    )
    return animated
}

private fun formatTimePadded(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    return "%02d:%02d".format(s / 60L, s % 60L)
}

@Composable
private fun SaltThinSeekBar(
    positionProvider: () -> Double,
    durationMs: Long,
    onSeekPreview: (Long) -> Unit,
    onSeekCommit: (Long) -> Unit
) {
    val curProvider by rememberUpdatedState(positionProvider)
    val curDuration by rememberUpdatedState(durationMs.coerceAtLeast(1L))
    var draggingFraction by remember { mutableStateOf<Float?>(null) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                    onSeekCommit((frac * curDuration).toLong())
                }
            }
            .pointerInput(durationMs) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val frac = (offset.x / size.width.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                        draggingFraction = frac
                        onSeekPreview((frac * curDuration).toLong())
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val frac = (change.position.x / size.width.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                        draggingFraction = frac
                        onSeekPreview((frac * curDuration).toLong())
                    },
                    onDragEnd = {
                        val f = draggingFraction
                        draggingFraction = null
                        if (f != null) onSeekCommit((f * curDuration).toLong())
                    },
                    onDragCancel = { draggingFraction = null }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(12.dp)) {
            val frac = draggingFraction ?: (curProvider().toFloat() / curDuration.toFloat()).coerceIn(0f, 1f)
            val cy = size.height * 0.5f
            val trackH = 2.dp.toPx()
            drawLine(
                color = Color.White.copy(alpha = 0.28f),
                start = Offset(0f, cy),
                end = Offset(size.width, cy),
                strokeWidth = trackH,
                cap = StrokeCap.Round
            )
            val activeX = (size.width * frac).coerceIn(0f, size.width)
            drawLine(
                color = Color.White,
                start = Offset(0f, cy),
                end = Offset(activeX, cy),
                strokeWidth = 3.2.dp.toPx(),
                cap = StrokeCap.Round
            )
            // Фирменная маленькая белая чёрточка-индикатор Salt Player
            val pillHalf = 5.dp.toPx()
            drawLine(
                color = Color.White,
                start = Offset((activeX - pillHalf).coerceAtLeast(0f), cy),
                end = Offset((activeX + pillHalf).coerceAtMost(size.width), cy),
                strokeWidth = 4.2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun SaltPlayerControlsBlock(
    isPlaying: Boolean,
    repeatMode: RepeatMode,
    isEqualizerEnabled: Boolean,
    isSleepTimerActive: Boolean,
    positionProvider: () -> Double,
    durationMs: Long,
    onSeekPreview: (Long) -> Unit,
    onSeekCommit: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenMore: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        SaltThinSeekBar(positionProvider, durationMs, onSeekPreview, onSeekCommit)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiveElapsedTimeText(positionProvider, durationMs, color = Color.White.copy(alpha = 0.72f), padMinutes = true)
            Text(formatTimePadded(durationMs), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = Color.White.copy(alpha = 0.72f))
        }

        Spacer(Modifier.height(14.dp))

        // Чистый ряд транспорта Salt Player без круга вокруг Play/Pause
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onSkipPrevious, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Rounded.SkipPrevious, "Предыдущий", modifier = Modifier.size(34.dp), tint = Color.White)
            }
            Spacer(Modifier.width(34.dp))
            IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(68.dp)) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Пауза / Воспроизведение",
                    modifier = Modifier.size(52.dp),
                    tint = Color.White
                )
            }
            Spacer(Modifier.width(34.dp))
            IconButton(onClick = onSkipNext, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Rounded.SkipNext, "Следующий", modifier = Modifier.size(34.dp), tint = Color.White)
            }
        }

        Spacer(Modifier.height(18.dp))

        // Нижний ряд из 5 иконок (Повтор / Таймер сна / Эквалайзер / Очередь / Ещё)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onCycleRepeat, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = if (repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = "Повтор",
                    modifier = Modifier.size(22.dp),
                    tint = if (repeatMode != RepeatMode.OFF) Color.White else Color.White.copy(alpha = 0.65f)
                )
            }
            IconButton(onClick = onOpenSleepTimer, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Timer,
                    contentDescription = "Таймер сна",
                    modifier = Modifier.size(22.dp),
                    tint = if (isSleepTimerActive) Color.White else Color.White.copy(alpha = 0.65f)
                )
            }
            IconButton(onClick = onOpenEqualizer, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = "Эквалайзер",
                    modifier = Modifier.size(22.dp),
                    tint = if (isEqualizerEnabled) Color.White else Color.White.copy(alpha = 0.65f)
                )
            }
            IconButton(onClick = onOpenQueue, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Rounded.QueueMusic,
                    contentDescription = "Очередь",
                    modifier = Modifier.size(22.dp),
                    tint = Color.White.copy(alpha = 0.78f)
                )
            }
            IconButton(onClick = onOpenMore, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Rounded.MoreHoriz,
                    contentDescription = "Ещё",
                    modifier = Modifier.size(22.dp),
                    tint = Color.White.copy(alpha = 0.78f)
                )
            }
        }
    }
}

@Composable
private fun StellioWaveformSeekBar(
    trackId: Long,
    positionProvider: () -> Double,
    durationMs: Long,
    playedAccent: Color,
    onSeekPreview: (Long) -> Unit,
    onSeekCommit: (Long) -> Unit
) {
    val curProvider by rememberUpdatedState(positionProvider)
    val curDuration by rememberUpdatedState(durationMs.coerceAtLeast(1L))
    var draggingFraction by remember { mutableStateOf<Float?>(null) }

    // Детерминированный профиль волны для каждого трека (112 столбиков)
    val bars = remember(trackId) {
        val count = 112
        var seed = (trackId xor 0x5DEECE66DL).coerceAtLeast(1L)
        FloatArray(count) { i ->
            seed = (seed * 1103515245L + 12345L) and 0x7FFFFFFFL
            val rnd = (seed % 1000L) / 1000f
            val env = 0.35f + 0.65f * sin((i.toFloat() / count) * PI.toFloat()).toFloat()
            val rhythm = 0.55f + 0.45f * abs(sin(i * 0.42f + (trackId % 7))).toFloat()
            (0.14f + 0.86f * rnd * env * rhythm).coerceIn(0.12f, 1f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    val curFrac = (curProvider().toFloat() / curDuration.toFloat()).coerceIn(0f, 1f)
                    val deltaFrac = ((offset.x - size.width * 0.5f) / size.width.coerceAtLeast(1).toFloat()) * 0.55f
                    val targetFrac = (curFrac + deltaFrac).coerceIn(0f, 1f)
                    onSeekCommit((targetFrac * curDuration).toLong())
                }
            }
            .pointerInput(durationMs) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        draggingFraction = (curProvider().toFloat() / curDuration.toFloat()).coerceIn(0f, 1f)
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val base = draggingFraction ?: (curProvider().toFloat() / curDuration.toFloat()).coerceIn(0f, 1f)
                        // Перетаскивание волны влево продвигает трек вперёд (как в Stellio / SoundCloud)
                        val next = (base - dragAmount / (size.width.coerceAtLeast(1).toFloat() * 1.15f)).coerceIn(0f, 1f)
                        draggingFraction = next
                        onSeekPreview((next * curDuration).toLong())
                    },
                    onDragEnd = {
                        val f = draggingFraction
                        draggingFraction = null
                        if (f != null) onSeekCommit((f * curDuration).toLong())
                    },
                    onDragCancel = { draggingFraction = null }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val frac = draggingFraction ?: (curProvider().toFloat() / curDuration.toFloat()).coerceIn(0f, 1f)
            val centerX = size.width * 0.5f
            val baseY = size.height * 0.72f
            val maxUpH = size.height * 0.66f
            val maxRefH = size.height * 0.24f
            val barSpacing = 4.6.dp.toPx()
            val barW = 2.2.dp.toPx()
            val totalSpanPx = bars.size * barSpacing
            val playOffsetPx = frac * totalSpanPx

            for (i in bars.indices) {
                val x = centerX + (i * barSpacing - playOffsetPx)
                if (x < -barW || x > size.width + barW) continue
                val h = bars[i] * maxUpH
                val refH = bars[i] * maxRefH
                val isPlayed = x <= centerX
                val mainCol = if (isPlayed) playedAccent.copy(alpha = 0.88f) else Color.White.copy(alpha = 0.56f)
                val refCol = if (isPlayed) playedAccent.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.16f)

                drawLine(
                    color = mainCol,
                    start = Offset(x, baseY),
                    end = Offset(x, baseY - h),
                    strokeWidth = barW,
                    cap = StrokeCap.Butt
                )
                drawLine(
                    color = refCol,
                    start = Offset(x, baseY + 1.5.dp.toPx()),
                    end = Offset(x, baseY + 1.5.dp.toPx() + refH),
                    strokeWidth = barW,
                    cap = StrokeCap.Butt
                )
            }
        }
    }
}

@Composable
private fun StellioControlsBlock(
    track: AudioTrack,
    isPlaying: Boolean,
    repeatMode: RepeatMode,
    isShuffleEnabled: Boolean,
    queueIndex: Int,
    queueTotal: Int,
    ambientAccent: Color,
    positionProvider: () -> Double,
    durationMs: Long,
    audioQualityLabel: String?,
    onSeekPreview: (Long) -> Unit,
    onSeekCommit: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenMore: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Заголовок по центру: артист в цвете обложки, название трека, «20 из 1106» + кнопка ⋮ справа
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 36.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Medium,
                    color = ambientAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.90f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "$queueIndex из $queueTotal",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.45f)
                )
            }
            IconButton(
                onClick = onOpenMore,
                modifier = Modifier.align(Alignment.CenterEnd).size(38.dp)
            ) {
                Icon(Icons.Rounded.MoreVert, "Ещё", tint = Color.White.copy(alpha = 0.86f))
            }
        }

        Spacer(Modifier.height(22.dp))

        // Транспорт Stellio: Repeat / ⏪ / большая контурная круглая кнопка Pause / ⏩ / Shuffle
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onCycleRepeat, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = if (repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = "Повтор",
                    modifier = Modifier.size(23.dp),
                    tint = if (repeatMode != RepeatMode.OFF) ambientAccent else Color.White.copy(alpha = 0.72f)
                )
            }
            IconButton(onClick = onSkipPrevious, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.FastRewind, "Предыдущий", modifier = Modifier.size(30.dp), tint = Color.White)
            }
            Box(
                modifier = Modifier
                    .size(74.dp)
                    .clip(CircleShape)
                    .border(2.2.dp, Color.White, CircleShape)
                    .clickable(onClick = onTogglePlayPause),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Пауза / Воспроизведение",
                    modifier = Modifier.size(34.dp),
                    tint = Color.White
                )
            }
            IconButton(onClick = onSkipNext, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.FastForward, "Следующий", modifier = Modifier.size(30.dp), tint = Color.White)
            }
            IconButton(onClick = onToggleShuffle, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = "Перемешать",
                    modifier = Modifier.size(23.dp),
                    tint = if (isShuffleEnabled) ambientAccent else Color.White.copy(alpha = 0.72f)
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            LiveElapsedTimeText(positionProvider, durationMs, color = Color.White.copy(alpha = 0.42f), padMinutes = true)
            Text(formatTimePadded(durationMs), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = Color.White.copy(alpha = 0.42f))
        }

        Spacer(Modifier.height(4.dp))

        StellioWaveformSeekBar(
            trackId = track.id,
            positionProvider = positionProvider,
            durationMs = durationMs,
            playedAccent = ambientAccent,
            onSeekPreview = onSeekPreview,
            onSeekCommit = onSeekCommit
        )

        Spacer(Modifier.height(8.dp))
        Text(
            text = audioQualityLabel ?: "44.1 kHz, 16 bit",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.40f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun OtoMusicControlsBlock(
    track: AudioTrack,
    isPlaying: Boolean,
    repeatMode: RepeatMode,
    isShuffleEnabled: Boolean,
    isLiked: Boolean,
    showLyrics: Boolean,
    hasLyrics: Boolean,
    isSleepTimerActive: Boolean,
    positionProvider: () -> Double,
    durationMs: Long,
    audioQualityLabel: String?,
    onSeekPreview: (Long) -> Unit,
    onSeekCommit: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLyrics: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenMore: () -> Unit
) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val primary = MaterialTheme.colorScheme.primary
    val surfaceBg = MaterialTheme.colorScheme.background

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = track.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = track.artist,
            style = MaterialTheme.typography.bodyMedium,
            color = muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(Modifier.height(22.dp))

        // Транспорт Oto Music: Repeat / Prev / большой белый круг Play / Next / Shuffle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onCycleRepeat, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = if (repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = "Повтор",
                    modifier = Modifier.size(22.dp),
                    tint = if (repeatMode != RepeatMode.OFF) primary else muted
                )
            }
            IconButton(onClick = onSkipPrevious, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.SkipPrevious, "Предыдущий", modifier = Modifier.size(28.dp), tint = onSurface)
            }
            Box(
                modifier = Modifier
                    .size(66.dp)
                    .clip(CircleShape)
                    .background(onSurface)
                    .clickable(onClick = onTogglePlayPause),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Пауза / Воспроизведение",
                    modifier = Modifier.size(32.dp),
                    tint = surfaceBg
                )
            }
            IconButton(onClick = onSkipNext, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.SkipNext, "Следующий", modifier = Modifier.size(28.dp), tint = onSurface)
            }
            IconButton(onClick = onToggleShuffle, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = "Перемешать",
                    modifier = Modifier.size(22.dp),
                    tint = if (isShuffleEnabled) primary else muted
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        // Полоса прогресса НИЖЕ кнопок (как в Oto Music!)
        MinuteMarkersSeekBar(positionProvider, durationMs, false, onSeekPreview, onSeekCommit)
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            LiveElapsedTimeText(positionProvider, durationMs, color = muted, padMinutes = true)
            Text(formatTimePadded(durationMs), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = muted)
        }

        Spacer(Modifier.height(14.dp))

        // Техническая строка качества (FLAC · 761 kb/s · 44.1 kHz)
        if (!audioQualityLabel.isNullOrBlank()) {
            Text(
                text = audioQualityLabel,
                style = MaterialTheme.typography.labelMedium,
                color = muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(14.dp))
        } else {
            Spacer(Modifier.height(8.dp))
        }

        // Нижние 5 иконок Oto Music: Текст / Лайк / Таймер сна (луна) / Очередь / Ещё
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onToggleLyrics, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Rounded.ChatBubbleOutline,
                    contentDescription = "Текст песни",
                    modifier = Modifier.size(22.dp),
                    tint = if (showLyrics || hasLyrics) primary else muted
                )
            }
            IconButton(onClick = onToggleLike, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Нравится",
                    modifier = Modifier.size(23.dp),
                    tint = if (isLiked) primary else muted
                )
            }
            IconButton(onClick = onOpenSleepTimer, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Rounded.DarkMode,
                    contentDescription = "Таймер сна",
                    modifier = Modifier.size(22.dp),
                    tint = if (isSleepTimerActive) primary else muted
                )
            }
            IconButton(onClick = onOpenQueue, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Rounded.QueueMusic,
                    contentDescription = "Очередь",
                    modifier = Modifier.size(23.dp),
                    tint = muted
                )
            }
            IconButton(onClick = onOpenMore, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Rounded.MoreHoriz,
                    contentDescription = "Ещё",
                    modifier = Modifier.size(23.dp),
                    tint = muted
                )
            }
        }
    }
}

@Composable
private fun AimpWaveformSeekBar(
    trackId: Long,
    positionProvider: () -> Double,
    durationMs: Long,
    accentStart: Color,
    accentEnd: Color,
    unplayedColor: Color,
    onSeekPreview: (Long) -> Unit,
    onSeekCommit: (Long) -> Unit
) {
    val curProvider by rememberUpdatedState(positionProvider)
    val curDuration by rememberUpdatedState(durationMs.coerceAtLeast(1L))
    var draggingFraction by remember { mutableStateOf<Float?>(null) }

    val bars = remember(trackId) {
        val count = 64
        var seed = (trackId xor 0x3A9C1E4BL).coerceAtLeast(1L)
        FloatArray(count) { i ->
            seed = (seed * 1103515245L + 12345L) and 0x7FFFFFFFL
            val rnd = (seed % 1000L) / 1000f
            val env = 0.25f + 0.75f * sin((i.toFloat() / (count - 1)) * PI.toFloat()).toFloat()
            val groove = 0.52f + 0.48f * abs(sin(i * 0.55f + (trackId % 9))).toFloat()
            (0.14f + 0.86f * rnd * env * groove).coerceIn(0.12f, 1f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                    onSeekCommit((frac * curDuration).toLong())
                }
            }
            .pointerInput(durationMs) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val frac = (offset.x / size.width.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                        draggingFraction = frac
                        onSeekPreview((frac * curDuration).toLong())
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val frac = (change.position.x / size.width.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                        draggingFraction = frac
                        onSeekPreview((frac * curDuration).toLong())
                    },
                    onDragEnd = {
                        val f = draggingFraction
                        draggingFraction = null
                        if (f != null) onSeekCommit((f * curDuration).toLong())
                    },
                    onDragCancel = { draggingFraction = null }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val frac = draggingFraction ?: (curProvider().toFloat() / curDuration.toFloat()).coerceIn(0f, 1f)
            val cy = size.height * 0.5f
            val maxHalfH = size.height * 0.44f
            val count = bars.size
            val step = size.width / count.toFloat()
            val barW = (step * 0.46f).coerceIn(2.dp.toPx(), 4.dp.toPx())
            val playedX = frac * size.width

            for (i in 0 until count) {
                val x = (i + 0.5f) * step
                val halfH = bars[i] * maxHalfH
                val t = i.toFloat() / (count - 1).coerceAtLeast(1).toFloat()
                val col = if (x <= playedX) {
                    lerp(accentStart, accentEnd, t)
                } else {
                    unplayedColor
                }
                drawLine(
                    color = col,
                    start = Offset(x, cy - halfH),
                    end = Offset(x, cy + halfH),
                    strokeWidth = barW,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

@Composable
private fun AimpControlsBlock(
    track: AudioTrack,
    isPlaying: Boolean,
    repeatMode: RepeatMode,
    isShuffleEnabled: Boolean,
    isLiked: Boolean,
    isEqualizerEnabled: Boolean,
    isSleepTimerActive: Boolean,
    positionProvider: () -> Double,
    durationMs: Long,
    audioQualityLabel: String?,
    onSeekPreview: (Long) -> Unit,
    onSeekCommit: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleLike: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val accentEnd = remember(primary, secondary) {
        if (secondary == primary) lerp(primary, Color(0xFF9B7BFF), 0.45f) else secondary
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Три фирменные центрированные строки AIMP: Название / Артист / Альбом
        Text(
            text = track.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = track.artist,
            style = MaterialTheme.typography.bodyMedium,
            color = muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (track.album.isNotBlank() && !track.album.equals(track.artist, ignoreCase = true)) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = track.album,
                style = MaterialTheme.typography.bodySmall,
                color = muted.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.height(14.dp))

        // Быстрый ряд AIMP Pink: Перемешать / Эквалайзер / Таймер сна / Повтор
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onToggleShuffle, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = "Перемешать",
                    modifier = Modifier.size(22.dp),
                    tint = if (isShuffleEnabled) primary else muted
                )
            }
            IconButton(onClick = onOpenEqualizer, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Equalizer,
                    contentDescription = "Эквалайзер",
                    modifier = Modifier.size(22.dp),
                    tint = if (isEqualizerEnabled) primary else muted
                )
            }
            IconButton(onClick = onOpenSleepTimer, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Rounded.HourglassEmpty,
                    contentDescription = "Таймер сна",
                    modifier = Modifier.size(21.dp),
                    tint = if (isSleepTimerActive) primary else muted
                )
            }
            IconButton(onClick = onCycleRepeat, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = if (repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = "Повтор",
                    modifier = Modifier.size(22.dp),
                    tint = if (repeatMode != RepeatMode.OFF) primary else muted
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // Полноширинная симметричная волна-спектрограмма AIMP
        AimpWaveformSeekBar(
            trackId = track.id,
            positionProvider = positionProvider,
            durationMs = durationMs,
            accentStart = primary,
            accentEnd = accentEnd,
            unplayedColor = onSurface.copy(alpha = 0.22f),
            onSeekPreview = onSeekPreview,
            onSeekCommit = onSeekCommit
        )

        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiveElapsedTimeText(positionProvider, durationMs, color = muted)
            Text(
                text = audioQualityLabel ?: "x1,00",
                style = MaterialTheme.typography.labelSmall,
                color = muted.copy(alpha = 0.80f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            Text(formatTime(durationMs), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = muted)
        }

        Spacer(Modifier.height(14.dp))

        // Нижний ряд транспорта AIMP: Закладка (плейлист) / Назад / Светящийся градиентный Play / Вперёд / Лайк
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onAddToPlaylist, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Rounded.BookmarkBorder,
                    contentDescription = "В плейлист",
                    modifier = Modifier.size(23.dp),
                    tint = onSurface.copy(alpha = 0.85f)
                )
            }
            IconButton(onClick = onSkipPrevious, modifier = Modifier.size(50.dp)) {
                Icon(Icons.Rounded.SkipPrevious, "Предыдущий", modifier = Modifier.size(30.dp), tint = onSurface)
            }
            // Фирменная светящаяся градиентная круглая кнопка Play/Pause (AIMP Pink)
            Box(
                modifier = Modifier.size(76.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(74.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(primary.copy(alpha = 0.42f), Color.Transparent)
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(primary, accentEnd)))
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = "Пауза / Воспроизведение",
                        modifier = Modifier.size(31.dp),
                        tint = onPrimary
                    )
                }
            }
            IconButton(onClick = onSkipNext, modifier = Modifier.size(50.dp)) {
                Icon(Icons.Rounded.SkipNext, "Следующий", modifier = Modifier.size(30.dp), tint = onSurface)
            }
            IconButton(onClick = onToggleLike, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Нравится",
                    modifier = Modifier.size(23.dp),
                    tint = if (isLiked) primary else onSurface.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
private fun SleepTimerDialog(
    remainingMs: Long?,
    endOfTrack: Boolean,
    onSelectMinutes: (Int) -> Unit,
    onSelectEndOfTrack: () -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit
) {
    val isActive = remainingMs != null || endOfTrack
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Timer, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text("Таймер сна")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isActive) {
                    val statusText = if (endOfTrack) {
                        "Активен: пауза после текущего трека"
                    } else {
                        "Осталось: ${formatTime(remainingMs ?: 0L)}"
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
                val presets = listOf(5, 15, 30, 45, 60)
                presets.forEach { mins ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectMinutes(mins) }
                    ) {
                        Text(
                            text = "$mins минут",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (endOfTrack) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onSelectEndOfTrack)
                ) {
                    Text(
                        text = "В конце текущего трека",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                    )
                }
            }
        },
        confirmButton = {
            if (isActive) {
                TextButton(onClick = onCancelTimer) { Text("Выключить") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть") }
        }
    )
}

// ==================== Панель текстов ====================

@Composable
private fun LyricsPanel(
    trackId: Long,
    lyrics: LyricsData?,
    isLoading: Boolean,
    positionState: State<Double>,
    hasLyricsFolder: Boolean,
    onSeek: (Long) -> Unit,
    onPickLrcFile: () -> Unit,
    onPickLyricsFolder: () -> Unit,
    onOpenLyricsEditor: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxSize()
    ) {
        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (lyrics == null || lyrics.lines.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Rounded.Lyrics, null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                Text("Текст песни не найден", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Импортируйте .lrc файл, укажите папку с текстами или введите текст вручную.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = onPickLrcFile, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.UploadFile, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Импортировать .lrc")
                }
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(onClick = onPickLyricsFolder, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (hasLyricsFolder) "Сменить папку с .lrc" else "Указать папку с .lrc")
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onOpenLyricsEditor, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Ввести вручную")
                }
            }
        } else {
            val listState = rememberLazyListState()
            val isUserDragging by listState.interactionSource.collectIsDraggedAsState()
            val activeIndex by remember(lyrics, trackId) {
                derivedStateOf {
                    if (!lyrics.isSynced) -1
                    else {
                        val posMs = positionState.value.toLong()
                        var idx = -1
                        for (i in lyrics.lines.indices) {
                            val t = lyrics.lines[i].timeMs
                            if (t != null && t <= posMs + 120L) idx = i
                        }
                        idx
                    }
                }
            }

            LaunchedEffect(activeIndex, trackId) {
                if (activeIndex >= 0 && !isUserDragging) {
                    val layoutInfo = listState.layoutInfo
                    val visibleItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIndex }
                    val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                    if (visibleItem != null) {
                        val itemCenter = visibleItem.offset + visibleItem.size / 2
                        listState.animateScrollBy((itemCenter - viewportCenter).toFloat(), tween(420, easing = FastOutSlowInEasing))
                    } else {
                        listState.animateScrollToItem(activeIndex, -viewportCenter / 2)
                    }
                }
            }

            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onPickLrcFile, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.UploadFile, "Импорт .lrc", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onPickLyricsFolder, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.FolderOpen, "Папка .lrc", modifier = Modifier.size(18.dp), tint = if (hasLyricsFolder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onOpenLyricsEditor, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Edit, "Редактировать", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 48.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(lyrics.lines, key = { i, line -> "${trackId}_${i}_${line.timeMs}" }) { idx, line ->
                        SmoothLyricLineItem(
                            line = line,
                            isSyncedTrack = lyrics.isSynced,
                            isActive = idx == activeIndex,
                            isPast = activeIndex >= 0 && idx < activeIndex,
                            positionState = if (idx == activeIndex && line.words.isNotEmpty()) positionState else null,
                            onClick = { line.timeMs?.let(onSeek) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SmoothLyricLineItem(
    line: LyricLine, isSyncedTrack: Boolean, isActive: Boolean, isPast: Boolean,
    positionState: State<Double>?, onClick: () -> Unit
) {
    val floatSpec = remember { tween<Float>(460, easing = FastOutSlowInEasing) }
    val colorSpec = remember { tween<Color>(460, easing = FastOutSlowInEasing) }
    val scale by animateFloatAsState(when { !isSyncedTrack -> 0.96f; isActive -> 1.0f; else -> 0.90f }, floatSpec, label = "S")
    val alpha by animateFloatAsState(when { !isSyncedTrack -> 0.92f; isActive -> 1f; isPast -> 0.30f; else -> 0.52f }, floatSpec, label = "A")
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val lineColor by animateColorAsState(when { isActive -> primary; !isSyncedTrack -> onSurface; else -> muted }, colorSpec, label = "C")

    val style = MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold)
    val mod = Modifier.fillMaxWidth().graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha }
        .clip(RoundedCornerShape(12.dp)).clickable(enabled = line.timeMs != null, onClick = onClick).padding(horizontal = 8.dp, vertical = 4.dp)

    if (isActive && line.words.isNotEmpty() && positionState != null) {
        val currentPosMs = positionState.value.toLong()
        val upcoming = onSurface.copy(alpha = 0.32f)
        val styled = buildAnnotatedString {
            for (w in line.words) {
                val dur = (w.endTimeMs - w.startTimeMs).coerceAtLeast(100L)
                val eased = FastOutSlowInEasing.transform(((currentPosMs - w.startTimeMs).toFloat() / dur.coerceIn(130L, 260L).toFloat()).coerceIn(0f, 1f))
                val glowEnd = w.startTimeMs + minOf(dur, 1400L)
                val fadeOut = if (currentPosMs > glowEnd) (1f - (currentPosMs - glowEnd) / 220f).coerceIn(0f, 1f) else 1f
                val glowAlpha = eased * fadeOut * 0.45f
                withStyle(SpanStyle(color = lerp(upcoming, primary, eased), shadow = if (glowAlpha > 0.02f) Shadow(primary.copy(alpha = glowAlpha), Offset.Zero, 16f) else null)) {
                    append(w.text)
                }
            }
        }
        Text(styled, style = style, textAlign = TextAlign.Center, modifier = mod)
    } else Text(line.text, style = style, color = lineColor, textAlign = TextAlign.Center, modifier = mod)
}

@Composable
private fun LyricsEditorDialog(trackTitle: String, initialText: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember(initialText) { mutableStateOf(initialText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Текст песни")
                Text(trackTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column {
                Text("Поддерживаются обычные и дословные тайминги:\n[00:10.00] <00:10.00>Слово <00:10.50>за <00:11.00>словом", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(value = text, onValueChange = { text = it }, placeholder = { Text("Оставьте пустым, чтобы сбросить на вшитый...") }, modifier = Modifier.fillMaxWidth().height(240.dp))
            }
        },
        confirmButton = { Button(onClick = { onSave(text) }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
private fun AlbumCover(
    uri: Uri,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    iconSize: Dp = 24.dp,
    decodeSizePx: Int = 256,
    crossfade: Boolean = true
) {
    val context = LocalContext.current
    val request = remember(uri, decodeSizePx, crossfade) {
        ImageRequest.Builder(context)
            .data(uri)
            .size(decodeSizePx)
            .memoryCacheKey("art_${uri}_$decodeSizePx")
            .apply {
                if (decodeSizePx > 160) placeholderMemoryCacheKey("art_${uri}_160")
            }
            .allowHardware(true)
            .allowRgb565(true)
            .crossfade(crossfade)
            .build()
    }
    Box(modifier = modifier.clip(RoundedCornerShape(cornerRadius)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        Image(
            painter = painterResource(SharedR.drawable.art_cover_vinyl_placeholder),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        AsyncImage(request, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

// ==================== Смена иконки приложения ====================

private enum class AppLauncherIcon(
    val aliasClassName: String,
    val title: String,
    val subtitle: String,
    val mipmapRes: Int
) {
    DEFAULT(
        aliasClassName = "com.myplayer.app.LauncherDefault",
        title = "Стандартная",
        subtitle = "Классическая иконка Baka Backer",
        mipmapRes = SharedR.mipmap.ic_launcher
    ),
    DJ_TETO(
        aliasClassName = "com.myplayer.app.LauncherDjTeto",
        title = "DJ Тето",
        subtitle = "Это она создатель хайпа!",
        mipmapRes = SharedR.mipmap.ic_launcher_dj_teto
    ),
    CHIBI_TETO(
        aliasClassName = "com.myplayer.app.LauncherChibiTeto",
        title = "Чиби-Тето",
        subtitle = "",
        mipmapRes = SharedR.mipmap.ic_launcher_chibi_teto
    )
}

private object AppIconManager {
    fun getCurrentIcon(context: Context): AppLauncherIcon {
        val pm = context.applicationContext.packageManager
        val pkg = context.packageName
        for (icon in AppLauncherIcon.entries) {
            val state = runCatching {
                pm.getComponentEnabledSetting(ComponentName(pkg, icon.aliasClassName))
            }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                return icon
            }
        }
        return AppLauncherIcon.DEFAULT
    }

    fun applyIcon(context: Context, target: AppLauncherIcon): Boolean {
        if (getCurrentIcon(context) == target) return false
        return runCatching {
            val pm = context.applicationContext.packageManager
            val pkg = context.packageName
            // Сначала включаем новый alias, чтобы лаунчер не терял ярлык даже на мгновение
            pm.setComponentEnabledSetting(
                ComponentName(pkg, target.aliasClassName),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            AppLauncherIcon.entries.forEach { entry ->
                if (entry != target) {
                    pm.setComponentEnabledSetting(
                        ComponentName(pkg, entry.aliasClassName),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
            true
        }.getOrDefault(false)
    }
}

@Composable
private fun AppLauncherIconPreview(
    icon: AppLauncherIcon,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val iconBitmap = remember(context, icon.mipmapRes) {
        runCatching {
            val drawable = ContextCompat.getDrawable(context, icon.mipmapRes)?.mutate()
            if (drawable is android.graphics.drawable.AdaptiveIconDrawable) {
                val size = 192
                val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bmp)
                val full = (size * 108f / 72f).roundToInt()
                val inset = (full - size) / 2
                val layerBounds = android.graphics.Rect(-inset, -inset, size + inset, size + inset)
                drawable.background?.let { bg ->
                    bg.bounds = layerBounds
                    bg.draw(canvas)
                }
                drawable.foreground?.let { fg ->
                    fg.bounds = layerBounds
                    fg.draw(canvas)
                }
                bmp.asImageBitmap()
            } else {
                drawable?.toBitmap(width = 192, height = 192)?.asImageBitmap()
            }
        }.getOrNull()
    }
    if (iconBitmap != null) {
        Image(
            bitmap = iconBitmap,
            contentDescription = icon.title,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = icon.title,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(26.dp)
        )
    }
}

@Composable
private fun AppIconPickerDialog(
    currentAppIcon: AppLauncherIcon,
    onSelectIcon: (AppLauncherIcon) -> Unit,
    onDismiss: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val dialogBg = AlertDialogDefaults.containerColor

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = dialogBg,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Apps, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text("Иконка приложения")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppLauncherIcon.entries.forEach { iconOption ->
                    val isSelected = iconOption == currentAppIcon
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            )
                            .border(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                if (iconOption != currentAppIcon) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onSelectIcon(iconOption)
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                    shape = RoundedCornerShape(14.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            AppLauncherIconPreview(
                                icon = iconOption,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = iconOption.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (iconOption.subtitle.isNotBlank()) {
                                Text(
                                    text = iconOption.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (isSelected) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp).padding(top = 1.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Лаунчер обновит значок на рабочем столе за пару секунд. Иногда система может кратко свернуть приложение.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } }
    )
}

// ==================== Темы, обложка, кнопки и направление свайпа ====================

@Composable
private fun AppearancePickerDialog(
    currentTheme: AppTheme,
    amoledBlack: Boolean,
    vividTheme: Boolean,
    isGlitchUnlocked: Boolean,
    ownedGachaCardIds: Set<String>,
    currentCoverStyle: CoverStyle,
    currentControlsLayout: ControlsLayout,
    currentSwipeDirection: CoverSwipeDirection,
    currentAlbumViewStyle: AlbumViewStyle,
    currentTrackViewStyle: TrackViewStyle,
    onSelectTheme: (AppTheme) -> Boolean,
    onToggleVividTheme: (Boolean) -> Unit,
    onToggleAmoledBlack: (Boolean) -> Unit,
    backgroundCoverEnabled: Boolean,
    onToggleBackgroundCover: (Boolean) -> Unit,
    onSelectCoverStyle: (CoverStyle) -> Unit,
    onSelectControlsLayout: (ControlsLayout) -> Unit,
    onSelectSwipeDirection: (CoverSwipeDirection) -> Unit,
    onSelectAlbumViewStyle: (AlbumViewStyle) -> Unit,
    onSelectTrackViewStyle: (TrackViewStyle) -> Unit,
    onDismiss: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val tabs = remember { listOf("Цвета", "Обложка", "Кнопки", "Свайп", "Сетка") }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { tabs.size })
    val dialogBg = AlertDialogDefaults.containerColor

    var vividTapTheme by remember { mutableStateOf<AppTheme?>(null) }
    var vividTapCount by remember { mutableIntStateOf(0) }
    var lastVividTapMs by remember { mutableLongStateOf(0L) }
    var splatterTriggerId by remember { mutableIntStateOf(0) }
    var splatterColor by remember { mutableStateOf<Color?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = dialogBg,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Palette, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text("Темы и оформление")
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                CenteredSwipeTabBar(
                    titles = tabs,
                    pagerState = pagerState,
                    fadeColor = dialogBg,
                    activeFontSize = 14.sp,
                    inactiveScale = 0.86f,
                    itemSpacing = 12.dp,
                    barHeight = 26.dp,
                    onSelectTab = { idx ->
                        scope.launch { pagerState.animateScrollToPage(idx) }
                    }
                )
                Spacer(Modifier.height(8.dp))

                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.fillMaxWidth()
                ) { page ->
                    when (page) {
                        0 -> Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 350.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                    .clickable { onToggleAmoledBlack(!amoledBlack) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.DarkMode, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Контрастность (AMOLED)", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text("Чистый чёрный фон поверх любой темы", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = amoledBlack, onCheckedChange = onToggleAmoledBlack)
                            }

                            Spacer(Modifier.height(2.dp))

                            val visibleThemes = remember(ownedGachaCardIds, isGlitchUnlocked) {
                                AppTheme.entries.filter { it.isUnlocked(ownedGachaCardIds, isGlitchUnlocked) }
                            }

                            visibleThemes.forEach { theme ->
                                val selected = theme == currentTheme
                                val locked = false
                                val useVividPreview = selected && vividTheme && theme.supportsVivid
                                val swatchAccent = theme.previewAccentFor(amoledBlack, useVividPreview)
                                val swatchBg = if (amoledBlack) Color.Black else theme.previewBg

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                                        .clickable {
                                            val now = SystemClock.elapsedRealtime()
                                            if (selected && theme.supportsVivid) {
                                                if (vividTapTheme == theme && now - lastVividTapMs <= 2200L) {
                                                    vividTapCount++
                                                } else {
                                                    vividTapTheme = theme
                                                    vividTapCount = 1
                                                }
                                                lastVividTapMs = now
                                                if (vividTapCount >= 5) {
                                                    vividTapCount = 0
                                                    val nextVivid = !vividTheme
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    onToggleVividTheme(nextVivid)
                                                    if (nextVivid) {
                                                        splatterColor = theme.vividAccent
                                                        splatterTriggerId++
                                                    }
                                                }
                                            } else {
                                                if (onSelectTheme(theme) && theme.supportsVivid) {
                                                    vividTapTheme = theme
                                                    vividTapCount = 1
                                                    lastVividTapMs = now
                                                } else {
                                                    vividTapCount = 0
                                                }
                                            }
                                        }
                                        .padding(vertical = 7.dp, horizontal = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(swatchBg)
                                            .border(2.5.dp, swatchAccent, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (locked) {
                                            Icon(Icons.Rounded.Lock, null, tint = Color.White, modifier = Modifier.size(15.dp))
                                        } else {
                                            Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(swatchAccent))
                                        }
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (useVividPreview) "${theme.title} • Сочная" else theme.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (locked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (locked) "Откроется после победы над секретным боссом" else theme.description,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (selected) {
                                        Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }

                        1 -> Column(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 350.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                    .clickable { onToggleBackgroundCover(!backgroundCoverEnabled) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Wallpaper, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Фоновая обложка", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text("Чёткая обложка трека на фоне плеера и чата", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = backgroundCoverEnabled, onCheckedChange = onToggleBackgroundCover)
                            }

                            Spacer(Modifier.height(2.dp))

                            CoverStyle.entries.forEach { st ->
                                val icon = when (st) {
                                    CoverStyle.FULL_SQUARE -> Icons.Rounded.CropSquare
                                    CoverStyle.GRADIENT -> Icons.Rounded.Gradient
                                    CoverStyle.VINYL -> Icons.Rounded.Album
                                    CoverStyle.FRAMED -> Icons.Rounded.FilterFrames
                                }
                                AppearanceOptionRow(icon, st.title, st.description, st == currentCoverStyle) {
                                    onSelectCoverStyle(st)
                                }
                            }
                        }

                        2 -> Column(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 350.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            ControlsLayout.entries.forEach { layout ->
                                AppearanceOptionRow(Icons.Rounded.Tune, layout.title, layout.description, layout == currentControlsLayout) {
                                    onSelectControlsLayout(layout)
                                }
                            }
                        }

                        3 -> Column(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 350.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            CoverSwipeDirection.entries.forEach { dir ->
                                val icon = if (dir == CoverSwipeDirection.HORIZONTAL) Icons.Rounded.SwapHoriz else Icons.Rounded.SwapVert
                                AppearanceOptionRow(icon, dir.title, dir.description, dir == currentSwipeDirection) {
                                    onSelectSwipeDirection(dir)
                                }
                            }
                        }

                        else -> Column(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 350.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Список треков", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            TrackViewStyle.entries.forEach { st ->
                                val icon = when (st) {
                                    TrackViewStyle.LIST -> Icons.Rounded.ViewStream
                                    TrackViewStyle.COMPACT_LIST -> Icons.Rounded.TableRows
                                    TrackViewStyle.GRID_2 -> Icons.Rounded.GridView
                                }
                                AppearanceOptionRow(icon, st.title, st.description, st == currentTrackViewStyle) {
                                    onSelectTrackViewStyle(st)
                                }
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                            Text("Вкладка альбомов", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            AlbumViewStyle.entries.forEach { st ->
                                val icon = when (st) {
                                    AlbumViewStyle.GRID_2 -> Icons.Rounded.GridView
                                    AlbumViewStyle.GRID_3 -> Icons.Rounded.Apps
                                    AlbumViewStyle.LIST -> Icons.Rounded.ViewStream
                                }
                                AppearanceOptionRow(icon, st.title, st.description, st == currentAlbumViewStyle) {
                                    onSelectAlbumViewStyle(st)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } }
    )

    splatterColor?.let { col ->
        Popup(properties = PopupProperties(focusable = false, clippingEnabled = false)) {
            PaintSplatterExplosionOverlay(
                color = col,
                triggerId = splatterTriggerId,
                onFinished = { splatterColor = null }
            )
        }
    }
}

@Composable
private fun AppearanceOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    title: String, description: String, selected: Boolean, onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 7.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (selected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
    }
}

private fun shareAudioTracks(context: Context, tracks: List<AudioTrack>) {
    if (tracks.isEmpty()) return
    if (tracks.size == 1) {
        val track = tracks.first()
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = context.contentResolver.getType(track.uri) ?: "audio/*"
            putExtra(Intent.EXTRA_STREAM, track.uri)
            putExtra(Intent.EXTRA_SUBJECT, "${track.artist} — ${track.title}")
            clipData = ClipData.newUri(context.contentResolver, track.title, track.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(
                Intent.createChooser(shareIntent, "Поделиться треком").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        }
        return
    }

    val uris = ArrayList(tracks.map { it.uri })
    val clip = ClipData.newUri(context.contentResolver, tracks.first().title, tracks.first().uri).apply {
        for (i in 1 until tracks.size) addItem(ClipData.Item(tracks[i].uri))
    }
    val multiIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "audio/*"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        clipData = clip
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(
            Intent.createChooser(multiIntent, "Поделиться треками (${tracks.size})").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    }
}

private fun formatTime(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(s / 60L, s % 60L)
}

private fun formatTrackCount(count: Int): String {
    val m100 = count % 100; val m10 = count % 10
    val word = when { m100 in 11..14 -> "треков"; m10 == 1 -> "трек"; m10 in 2..4 -> "трека"; else -> "треков" }
    return "$count $word"
}

private fun formatAlbumCount(count: Int): String {
    val m100 = count % 100; val m10 = count % 10
    val word = when { m100 in 11..14 -> "альбомов"; m10 == 1 -> "альбом"; m10 in 2..4 -> "альбома"; else -> "альбомов" }
    return "$count $word"
}