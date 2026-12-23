package com.myplayer.app.system

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.myplayer.app.AppearanceSettings
import com.myplayer.app.PlayerTransport
import com.myplayer.app.ThemeStorage
import com.myplayer.app.WidgetColorExtractor
import com.myplayer.app.WidgetConfig
import com.myplayer.app.WidgetConfigStore
import com.myplayer.app.WidgetPalette
import com.myplayer.app.shared.R as SharedR
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext




/** Размеры окна-виджета в точках. */
internal fun widgetWindowSize(size: DesktopSettings.WidgetSize): IntSize = when (size) {
    DesktopSettings.WidgetSize.COMPACT -> IntSize(300, 96)
    DesktopSettings.WidgetSize.EXTENDED -> IntSize(320, 172)
}

/** Команда от виджета плееру или настройкам. */
internal enum class WidgetCommand { Previous, PlayPause, Next, Shuffle, Repeat, Close }

/** Режим повтора, как у Player: выкл → повтор очереди → повтор трека. */
internal fun nextRepeatMode(current: Int): Int = when (current) {
    PlayerTransport.REPEAT_MODE_OFF -> PlayerTransport.REPEAT_MODE_ALL
    PlayerTransport.REPEAT_MODE_ALL -> PlayerTransport.REPEAT_MODE_ONE
    else -> PlayerTransport.REPEAT_MODE_OFF
}

/**
 * Палитра виджета: два цвета обложки (если включена автопалитра и обложка дала цвета) либо
 * цвета темы. Текст дополнительно проверяется на контрастность WCAG AA (4.5:1) по фону карточки.
 */
internal fun widgetPalette(autoColor: Boolean, coverPalette: WidgetPalette?, appearance: AppearanceSettings): WidgetPalette {
    val base = if (autoColor) {
        coverPalette ?: WidgetColorExtractor.paletteFromTheme(appearance.appTheme, appearance.amoledBlack, appearance.vividTheme)
    } else {
        WidgetColorExtractor.paletteFromTheme(appearance.appTheme, appearance.amoledBlack, appearance.vividTheme)
    }
    val foreground = WidgetColorExtractor.ensureReadableForeground(base.cardBg, base.fgPrimary)
    // вторичный текст — тот же цвет с прозрачностью, поэтому под ним остаётся фон карточки
    return base.copy(fgPrimary = foreground, fgSecondary = WidgetColorExtractor.withAlpha(foreground, 0xD9))
}

/** Палитра по пикселям обложки; null — обложки нет или она одноцветная. */
internal fun coverPaletteFrom(pixels: IntArray): WidgetPalette? = WidgetColorExtractor.paletteFromArgbSamples(pixels)

/**
 * Окно-виджет на рабочем столе: лёгкое, без рамки, перетаскивается мышью, положение запоминается.
 * Режимы «поверх всех окон» и «закрепить на рабочем столе» (окно не забирает фокус), два размера;
 * кнопки, исполнитель и автопалитра — общие с виджетом Android настройки ([WidgetConfigStore]).
 */
@Composable
fun ApplicationScope.BakaBackerWidget() {
    val visible by DesktopShell.widgetVisible.collectAsState()
    if (!visible) return
    val context = LocalContext.current
    // настройки не наблюдаемы: после каждого изменения они перечитываются по счётчику
    var tick by remember { mutableIntStateOf(0) }
    val config = remember(tick) { WidgetConfigStore.load(context, DesktopSettings.WIDGET_ID) }
    val size = remember(tick) { DesktopSettings.widgetSize(context) }
    val mode = remember(tick) { DesktopSettings.widgetMode(context) }
    val savedPosition = remember { DesktopSettings.widgetPosition(context) }
    var settingsOpen by remember { mutableStateOf(false) }
    fun frame() = with(widgetFrameSize(size, settingsOpen)) { DpSize(width.dp, height.dp) }
    val windowState = rememberWindowState(
        position = savedPosition?.let { WindowPosition.Absolute(it.x.dp, it.y.dp) } ?: WindowPosition.Absolute(120.dp, 120.dp),
        size = frame()
    )
    LaunchedEffect(size, settingsOpen) { windowState.size = frame() }
    Window(
        onCloseRequest = { DesktopShell.hideWidget() },
        state = windowState,
        title = "BakaBacker",
        icon = painterResource(SharedR.mipmap.ic_launcher),
        undecorated = true,
        transparent = false,
        resizable = false,
        // «закреплён на рабочем столе»: окно не забирает фокус у приложения, с которым работает пользователь
        focusable = mode != DesktopSettings.WidgetMode.DESKTOP,
        alwaysOnTop = mode == DesktopSettings.WidgetMode.ALWAYS_ON_TOP,
        onPreviewKeyEvent = { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                DesktopShell.hideWidget()
                true
            } else {
                false
            }
        }
    ) {
        // положение запоминается после того, как окно отпустили, и при закрытии
        LaunchedEffect(window) {
            // новая позиция отменяет отложенную запись: сохраняется та, где окно остановилось
            snapshotFlow { window.location }.collectLatest { point ->
                kotlinx.coroutines.delay(400)
                DesktopSettings.setWidgetPosition(context, DesktopSettings.WidgetPosition(point.x, point.y))
            }
        }
        DisposableEffect(window) {
            onDispose {
                val point = window.location
                DesktopSettings.setWidgetPosition(context, DesktopSettings.WidgetPosition(point.x, point.y))
            }
        }
        val nowPlaying by DesktopShell.nowPlaying.collectAsState()
        val appearance by ThemeStorage.getAppearanceFlow(context).collectAsState(initial = AppearanceSettings())
        var coverPalette by remember(nowPlaying.artworkUri) { mutableStateOf<WidgetPalette?>(null) }
        LaunchedEffect(nowPlaying.artworkUri, config.autoColor) {
            coverPalette = if (config.autoColor) nowPlaying.artworkUri?.let { loadCoverPalette(context, it) } else null
        }
        WidgetBody(
            nowPlaying = nowPlaying,
            config = config,
            size = size,
            mode = mode,
            palette = widgetPalette(config.autoColor, coverPalette, appearance),
            shuffleEnabled = DesktopShell.transport()?.shuffleModeEnabled == true,
            repeatMode = DesktopShell.transport()?.repeatMode ?: PlayerTransport.REPEAT_MODE_OFF,
            settingsOpen = settingsOpen,
            dragModifier = Modifier.pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    val point = window.location
                    window.setLocation(point.x + dragAmount.x.toInt(), point.y + dragAmount.y.toInt())
                }
            },
            onCommand = { command ->
                val player = DesktopShell.transport()
                when (command) {
                    WidgetCommand.Previous -> player?.seekToPreviousMediaItem()
                    WidgetCommand.PlayPause -> player?.let { if (it.isPlaying) it.pause() else it.play() }
                    WidgetCommand.Next -> player?.seekToNextMediaItem()
                    WidgetCommand.Shuffle -> player?.shuffleModeEnabled = !player.shuffleModeEnabled
                    WidgetCommand.Repeat -> player?.repeatMode = nextRepeatMode(player.repeatMode)
                    WidgetCommand.Close -> DesktopShell.hideWidget()
                }
            },
            onToggleSettings = { settingsOpen = !settingsOpen },
            onConfigChange = { updated ->
                WidgetConfigStore.save(context, DesktopSettings.WIDGET_ID, updated)
                tick++
            },
            onSizeChange = {
                DesktopSettings.setWidgetSize(context, it)
                tick++
            },
            onModeChange = {
                DesktopSettings.setWidgetMode(context, it)
                tick++
            },
            onOpenApp = { DesktopShell.showMainWindow() }
        )
    }
}

/** Цвета обложки для палитры виджета (загружается маленькая копия, 32×32). */
private suspend fun loadCoverPalette(context: Context, artworkUri: android.net.Uri): WidgetPalette? =
    withContext(Dispatchers.IO) {
        runCatching {
            val request = ImageRequest.Builder(context).data(artworkUri).size(32, 32).allowHardware(false).build()
            val bitmap = (context.imageLoader.execute(request) as? SuccessResult)?.imageBitmap ?: return@runCatching null
            val pixels = bitmap.toPixelMap()
            coverPaletteFrom(IntArray(pixels.width * pixels.height) { index -> pixels[index % pixels.width, index / pixels.width].toArgb() })
        }.getOrNull()
    }

/** Размер окна, пока открыты настройки виджета. */
internal val WIDGET_SETTINGS_SIZE = IntSize(320, 400)

/** Окно виджета для текущего состояния: настройки требуют большего окна. */
internal fun widgetFrameSize(size: DesktopSettings.WidgetSize, settingsOpen: Boolean): IntSize =
    if (settingsOpen) WIDGET_SETTINGS_SIZE else widgetWindowSize(size)

/** Доля воспроизведения 0..1; без известной длительности — 0. */
internal fun playbackProgress(nowPlaying: NowPlaying): Float =
    if (nowPlaying.durationMs > 0L) (nowPlaying.positionMs.toFloat() / nowPlaying.durationMs).coerceIn(0f, 1f) else 0f

/** Содержимое виджета: без собственного состояния — всё приходит параметрами, поэтому проверяется вне окна. */
@Composable
internal fun WidgetBody(
    nowPlaying: NowPlaying,
    config: WidgetConfig,
    size: DesktopSettings.WidgetSize,
    mode: DesktopSettings.WidgetMode,
    palette: WidgetPalette,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    settingsOpen: Boolean,
    dragModifier: Modifier,
    onCommand: (WidgetCommand) -> Unit,
    onToggleSettings: () -> Unit,
    onConfigChange: (WidgetConfig) -> Unit,
    onSizeChange: (DesktopSettings.WidgetSize) -> Unit,
    onModeChange: (DesktopSettings.WidgetMode) -> Unit,
    onOpenApp: () -> Unit
) {
    val primary = Color(palette.fgPrimary)
    val secondary = Color(palette.fgSecondary)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(palette.cardBg))
            .then(dragModifier)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        when {
            settingsOpen -> WidgetSettingsPanel(
                config = config, size = size, mode = mode, primary = primary, secondary = secondary,
                onConfigChange = onConfigChange, onSizeChange = onSizeChange, onModeChange = onModeChange, onClose = onToggleSettings
            )
            size == DesktopSettings.WidgetSize.COMPACT ->
                WidgetCompact(nowPlaying, config, palette, shuffleEnabled, onCommand, onOpenApp, onToggleSettings)
            else ->
                WidgetExtended(nowPlaying, config, palette, shuffleEnabled, repeatMode, onCommand, onOpenApp, onToggleSettings)
        }
    }
}

/** Обложка с подложкой на время загрузки; клик по ней открывает плеер. */
@Composable
private fun WidgetCover(nowPlaying: NowPlaying, palette: WidgetPalette, size: Dp, onOpenApp: () -> Unit) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(palette.coverPlaceholderBg))
            .clickable(onClick = onOpenApp)
    ) {
        nowPlaying.artworkUri?.let { uri ->
            AsyncImage(model = uri, contentDescription = "Обложка", modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun WidgetTitle(text: String, color: Color, fontSize: androidx.compose.ui.unit.TextUnit, maxLines: Int) {
    Text(
        text = text,
        color = color,
        fontSize = fontSize,
        fontWeight = FontWeight.SemiBold,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

/** Кнопка виджета; активные переключатели (перемешивание, повтор) подсвечены, неактивные — приглушены. */
@Composable
private fun WidgetButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    size: Dp,
    enabled: Boolean = true,
    active: Boolean = true,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(size)) {
        Icon(
            icon, label,
            tint = if (active) tint else tint.copy(alpha = 0.45f),
            modifier = Modifier.size(size - 8.dp)
        )
    }
}

/** Компактный виджет: обложка, название, исполнитель и кнопки в одну строку. */
@Composable
private fun WidgetCompact(
    nowPlaying: NowPlaying,
    config: WidgetConfig,
    palette: WidgetPalette,
    shuffleEnabled: Boolean,
    onCommand: (WidgetCommand) -> Unit,
    onOpenApp: () -> Unit,
    onSettings: () -> Unit
) {
    val primary = Color(palette.fgPrimary)
    val secondary = Color(palette.fgSecondary)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WidgetCover(nowPlaying, palette, 64.dp, onOpenApp)
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onOpenApp)
        ) {
            WidgetTitle(nowPlaying.title ?: "Baka Backer", primary, 14.sp, 1)
            if (config.showArtist) WidgetTitle(nowPlaying.artist ?: "Нажмите, чтобы открыть", secondary, 12.sp, 1)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (config.showShuffle) {
                    WidgetButton(Icons.Rounded.Shuffle, "Перемешать", primary, 30.dp, enabled = nowPlaying.hasTrack, active = shuffleEnabled) {
                        onCommand(WidgetCommand.Shuffle)
                    }
                }
                if (config.showPrev) {
                    WidgetButton(Icons.Rounded.SkipPrevious, "Предыдущий трек", primary, 34.dp, enabled = nowPlaying.hasTrack) {
                        onCommand(WidgetCommand.Previous)
                    }
                }
                if (config.showPlayPause) {
                    WidgetButton(
                        if (nowPlaying.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (nowPlaying.isPlaying) "Пауза" else "Воспроизвести",
                        primary, 36.dp, enabled = nowPlaying.hasTrack
                    ) { onCommand(WidgetCommand.PlayPause) }
                }
                if (config.showNext) {
                    WidgetButton(Icons.Rounded.SkipNext, "Следующий трек", primary, 34.dp, enabled = nowPlaying.hasTrack) {
                        onCommand(WidgetCommand.Next)
                    }
                }
                Spacer(Modifier.weight(1f))
                WidgetButton(Icons.Rounded.Settings, "Настройки виджета", secondary, 28.dp, onClick = onSettings)
            }
        }
    }
}

/** Расширенный виджет: крупная обложка, название и исполнитель, ряд кнопок и позиция воспроизведения. */
@Composable
private fun WidgetExtended(
    nowPlaying: NowPlaying,
    config: WidgetConfig,
    palette: WidgetPalette,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    onCommand: (WidgetCommand) -> Unit,
    onOpenApp: () -> Unit,
    onSettings: () -> Unit
) {
    val primary = Color(palette.fgPrimary)
    val secondary = Color(palette.fgSecondary)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            WidgetCover(nowPlaying, palette, 88.dp, onOpenApp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenApp)
            ) {
                WidgetTitle(nowPlaying.title ?: "Baka Backer", primary, 16.sp, 2)
                if (config.showArtist) WidgetTitle(nowPlaying.artist ?: "Нажмите, чтобы открыть", secondary, 13.sp, 1)
            }
            WidgetButton(Icons.Rounded.Settings, "Настройки виджета", secondary, 28.dp, onClick = onSettings)
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
        ) {
            if (config.showShuffle) {
                WidgetButton(Icons.Rounded.Shuffle, "Перемешать", primary, 34.dp, enabled = nowPlaying.hasTrack, active = shuffleEnabled) {
                    onCommand(WidgetCommand.Shuffle)
                }
            }
            if (config.showPrev) {
                WidgetButton(Icons.Rounded.SkipPrevious, "Предыдущий трек", primary, 40.dp, enabled = nowPlaying.hasTrack) {
                    onCommand(WidgetCommand.Previous)
                }
            }
            if (config.showPlayPause) {
                WidgetButton(
                    if (nowPlaying.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    if (nowPlaying.isPlaying) "Пауза" else "Воспроизвести",
                    primary, 46.dp, enabled = nowPlaying.hasTrack
                ) { onCommand(WidgetCommand.PlayPause) }
            }
            if (config.showNext) {
                WidgetButton(Icons.Rounded.SkipNext, "Следующий трек", primary, 40.dp, enabled = nowPlaying.hasTrack) {
                    onCommand(WidgetCommand.Next)
                }
            }
            if (config.showRepeat) {
                WidgetButton(
                    if (repeatMode == PlayerTransport.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    "Повтор",
                    primary, 34.dp, enabled = nowPlaying.hasTrack, active = repeatMode != PlayerTransport.REPEAT_MODE_OFF
                ) { onCommand(WidgetCommand.Repeat) }
            }
        }
        Spacer(Modifier.height(4.dp))
        WidgetProgress(playbackProgress(nowPlaying), primary, secondary.copy(alpha = 0.25f))
    }
}

/**
 * Полоса позиции воспроизведения — статичная: виджет перерисовывается только при смене позиции
 * (раз в секунду), без собственной анимации индикатора Material.
 */
@Composable
private fun WidgetProgress(progress: Float, color: Color, trackColor: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(trackColor)
    ) {
        if (progress > 0f) {
            Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(color))
        }
    }
}

/** Панель настроек виджета (шестерёнка): палитра, исполнитель, кнопки, режим окна и размер. */
@Composable
private fun WidgetSettingsPanel(
    config: WidgetConfig,
    size: DesktopSettings.WidgetSize,
    mode: DesktopSettings.WidgetMode,
    primary: Color,
    secondary: Color,
    onConfigChange: (WidgetConfig) -> Unit,
    onSizeChange: (DesktopSettings.WidgetSize) -> Unit,
    onModeChange: (DesktopSettings.WidgetMode) -> Unit,
    onClose: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Настройка виджета", color = primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Rounded.Close, "Закрыть настройки", tint = primary, modifier = Modifier.size(18.dp))
            }
        }
        SettingRow("2 цвета обложки", if (config.autoColor) "Автоподбор с проверкой контрастности WCAG" else "Цвета темы приложения", config.autoColor, primary, secondary) {
            onConfigChange(config.copy(autoColor = it))
        }
        SettingRow("Показывать исполнителя", null, config.showArtist, primary, secondary) { onConfigChange(config.copy(showArtist = it)) }
        SettingRow("Кнопка «Предыдущий»", null, config.showPrev, primary, secondary) { onConfigChange(config.copy(showPrev = it)) }
        SettingRow("Кнопка «Воспроизведение»", null, config.showPlayPause, primary, secondary) { onConfigChange(config.copy(showPlayPause = it)) }
        SettingRow("Кнопка «Следующий»", null, config.showNext, primary, secondary) { onConfigChange(config.copy(showNext = it)) }
        SettingRow("Кнопка «Перемешать»", null, config.showShuffle, primary, secondary) { onConfigChange(config.copy(showShuffle = it)) }
        SettingRow("Кнопка «Повтор»", null, config.showRepeat, primary, secondary) { onConfigChange(config.copy(showRepeat = it)) }
        SettingRow(
            "Поверх всех окон",
            if (mode == DesktopSettings.WidgetMode.ALWAYS_ON_TOP) "Виден поверх остальных окон" else "Прикреплён к рабочему столу, не забирает фокус",
            mode == DesktopSettings.WidgetMode.ALWAYS_ON_TOP, primary, secondary
        ) { onModeChange(if (it) DesktopSettings.WidgetMode.ALWAYS_ON_TOP else DesktopSettings.WidgetMode.DESKTOP) }
        SettingRow(
            "Расширенный размер",
            if (size == DesktopSettings.WidgetSize.EXTENDED) "Обложка, текст, кнопки и позиция" else "Одна строка",
            size == DesktopSettings.WidgetSize.EXTENDED, primary, secondary
        ) { onSizeChange(if (it) DesktopSettings.WidgetSize.EXTENDED else DesktopSettings.WidgetSize.COMPACT) }
    }
}

/** Строка настройки: название, пояснение и переключатель. */
@Composable
private fun SettingRow(
    title: String,
    note: String?,
    checked: Boolean,
    primary: Color,
    secondary: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(modifier = Modifier.height(32.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = primary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (note != null) Text(note, color = secondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
