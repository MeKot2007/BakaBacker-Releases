package com.myplayer.app

import com.myplayer.app.shared.R as SharedR
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import java.util.Locale

internal const val ACTION_WIDGET_PLAY_PAUSE = "com.myplayer.app.action.WIDGET_PLAY_PAUSE"
internal const val ACTION_WIDGET_NEXT = "com.myplayer.app.action.WIDGET_NEXT"
internal const val ACTION_WIDGET_PREV = "com.myplayer.app.action.WIDGET_PREV"
internal const val ACTION_WIDGET_SHUFFLE = "com.myplayer.app.action.WIDGET_SHUFFLE"
internal const val ACTION_WIDGET_REPEAT = "com.myplayer.app.action.WIDGET_REPEAT"

// open: широкая и квадратная раскладки — подклассы этого провайдера (см. ниже)
open class PlayerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        PlayerWidgetUpdater.refreshWidgets(context, appWidgetIds, javaClass)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        PlayerWidgetUpdater.refreshWidgets(context, intArrayOf(appWidgetId), javaClass)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        appWidgetIds.forEach { WidgetConfigStore.delete(context, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (val action = intent.action) {
            ACTION_WIDGET_PLAY_PAUSE,
            ACTION_WIDGET_NEXT,
            ACTION_WIDGET_PREV,
            ACTION_WIDGET_SHUFFLE,
            ACTION_WIDGET_REPEAT -> PlaybackService.handleWidgetAction(context, action)
        }
    }
}

/**
 * Виджет 4×2 «Фоновая обложка» — наследует обработку апдейтов и кнопок у компактного виджета,
 * отличается только раскладкой (PlayerWidgetUpdater.WidgetStyle.WIDE, layout widget_player_wide).
 */
class PlayerWidgetWideProvider : PlayerWidgetProvider()

/**
 * Виджет 2×2 «Квадрат Тето» — то же самое для квадратной раскладки
 * (PlayerWidgetUpdater.WidgetStyle.SQUARE, layout widget_player_square).
 */
class PlayerWidgetSquareProvider : PlayerWidgetProvider()

internal object PlayerWidgetUpdater {
    private const val WIDGET_PREFS = "baka_backer_widget_prefs"
    private const val KEY_TITLE = "w_title"
    private const val KEY_ARTIST = "w_artist"
    private const val KEY_ART_URI = "w_art_uri"
    private const val KEY_IS_PLAYING = "w_is_playing"
    private const val KEY_SHUFFLE = "w_shuffle"
    private const val KEY_REPEAT = "w_repeat"
    private const val KEY_THEME = "w_theme"
    private const val KEY_CONTRAST = "w_contrast"
    private const val KEY_VIVID = "w_vivid"
    private const val KEY_POSITION = "w_position"
    private const val KEY_DURATION = "w_duration"
    private const val PLAYER_SYNC_DEBOUNCE_MS = 350L

    private data class PlayerSnapshot(
        val title: String,
        val artist: String,
        val artUri: String,
        val isPlaying: Boolean,
        val shuffleEnabled: Boolean,
        val repeatMode: Int,
        val positionMs: Long = 0L,
        val durationMs: Long = 0L
    )

    private data class CachedCoverData(
        val artUri: String,
        val rawBitmap: Bitmap?,
        val roundedCover: Bitmap?,
        val autoPalette: WidgetPalette?
    )

    private val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scheduleLock = Any()

    private var pendingPlayerSyncJob: Job? = null
    private var pendingThemeSyncJob: Job? = null

    @Volatile
    private var latestPlayerSnapshot: PlayerSnapshot? = null

    @Volatile
    private var lastAppliedSnapshot: PlayerSnapshot? = null

    @Volatile
    private var cachedCover: CachedCoverData? = null

    /**
     * Вызывается на главном потоке из PlaybackService — считывает только лёгкие поля Player,
     * а запись настроек, IPC к AppWidgetManager и рендер виджета полностью уводит в Dispatchers.IO.
     */
    fun syncFromPlayer(context: Context, player: Player, immediate: Boolean = false) {
        val appContext = context.applicationContext
        val meta = player.currentMediaItem?.mediaMetadata
        val title = meta?.title?.toString()?.takeIf { it.isNotBlank() } ?: "Baka Backer"
        val artist = meta?.artist?.toString()?.takeIf { it.isNotBlank() }
            ?: if (player.mediaItemCount == 0) "Нажмите, чтобы открыть" else "Неизвестный исполнитель"
        val artUri = meta?.artworkUri?.toString().orEmpty()
        // Позиция/длительность нужны виджетам 4×2 и 2×2 для полосы прогресса; TIME_UNSET -> 0
        val durationMs = player.duration.coerceAtLeast(0L)
        val positionMs = player.currentPosition.coerceIn(0L, if (durationMs > 0L) durationMs else Long.MAX_VALUE)

        val snapshot = PlayerSnapshot(
            title = title,
            artist = artist,
            artUri = artUri,
            isPlaying = player.isPlaying,
            shuffleEnabled = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
            positionMs = positionMs,
            durationMs = durationMs
        )
        latestPlayerSnapshot = snapshot

        synchronized(scheduleLock) {
            pendingPlayerSyncJob?.cancel()
            pendingPlayerSyncJob = workerScope.launch {
                if (!immediate) delay(PLAYER_SYNC_DEBOUNCE_MS)
                val current = latestPlayerSnapshot ?: return@launch
                if (!immediate && current == lastAppliedSnapshot) return@launch

                runCatching {
                    appContext.getSharedPreferences(WIDGET_PREFS, Context.MODE_PRIVATE).edit()
                        .putString(KEY_TITLE, current.title)
                        .putString(KEY_ARTIST, current.artist)
                        .putString(KEY_ART_URI, current.artUri)
                        .putBoolean(KEY_IS_PLAYING, current.isPlaying)
                        .putBoolean(KEY_SHUFFLE, current.shuffleEnabled)
                        .putInt(KEY_REPEAT, current.repeatMode)
                        .putLong(KEY_POSITION, current.positionMs)
                        .putLong(KEY_DURATION, current.durationMs)
                        .apply()

                    lastAppliedSnapshot = current
                    updateWidgetsBlocking(appContext, null)
                }
            }
        }
    }

    fun syncTheme(context: Context, theme: AppTheme, contrastBlack: Boolean, vividTheme: Boolean = false) {
        val appContext = context.applicationContext
        synchronized(scheduleLock) {
            pendingThemeSyncJob?.cancel()
            pendingThemeSyncJob = workerScope.launch {
                runCatching {
                    val prefs = appContext.getSharedPreferences(WIDGET_PREFS, Context.MODE_PRIVATE)
                    val prevTheme = prefs.getString(KEY_THEME, null)
                    val prevContrast = prefs.getBoolean(KEY_CONTRAST, false)
                    val prevVivid = prefs.getBoolean(KEY_VIVID, false)
                    if (prevTheme == theme.name && prevContrast == contrastBlack && prevVivid == vividTheme) return@launch

                    prefs.edit()
                        .putString(KEY_THEME, theme.name)
                        .putBoolean(KEY_CONTRAST, contrastBlack)
                        .putBoolean(KEY_VIVID, vividTheme)
                        .apply()

                    updateWidgetsBlocking(appContext, null)
                }
            }
        }
    }

    fun loadPreviewState(context: Context): WidgetPreviewState {
        val prefs = context.applicationContext.getSharedPreferences(WIDGET_PREFS, Context.MODE_PRIVATE)
        val live = latestPlayerSnapshot
        val title = live?.title ?: prefs.getString(KEY_TITLE, null)?.takeIf { it.isNotBlank() } ?: "Baka Backer"
        val artist = live?.artist ?: prefs.getString(KEY_ARTIST, null)?.takeIf { it.isNotBlank() } ?: "Нажмите, чтобы открыть"
        val artUri = live?.artUri ?: prefs.getString(KEY_ART_URI, null).orEmpty()
        val isPlaying = live?.isPlaying ?: prefs.getBoolean(KEY_IS_PLAYING, false)
        val shuffleEnabled = live?.shuffleEnabled ?: prefs.getBoolean(KEY_SHUFFLE, false)
        val repeatMode = live?.repeatMode ?: prefs.getInt(KEY_REPEAT, Player.REPEAT_MODE_OFF)
        val theme = AppTheme.entries.firstOrNull { it.name == prefs.getString(KEY_THEME, null) } ?: AppTheme.DARK
        val contrastBlack = prefs.getBoolean(KEY_CONTRAST, false)
        val vividTheme = prefs.getBoolean(KEY_VIVID, false)
        val positionMs = live?.positionMs ?: prefs.getLong(KEY_POSITION, 0L)
        val durationMs = live?.durationMs ?: prefs.getLong(KEY_DURATION, 0L)
        return WidgetPreviewState(
            title = title,
            artist = artist,
            artUri = artUri,
            isPlaying = isPlaying,
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
            theme = theme,
            contrastBlack = contrastBlack,
            vividTheme = vividTheme,
            positionMs = positionMs,
            durationMs = durationMs
        )
    }

    fun loadCoverForPreview(context: Context, artUri: String): Pair<Bitmap?, Bitmap?> {
        val cached = loadCoverDataCached(context.applicationContext, artUri)
        return cached.rawBitmap to cached.roundedCover
    }

    fun refreshAll(context: Context) {
        val appContext = context.applicationContext
        workerScope.launch {
            runCatching {
                updateWidgetsBlocking(appContext, null)
            }
        }
    }

    fun refreshWidgets(
        context: Context,
        appWidgetIds: IntArray,
        providerClass: Class<out AppWidgetProvider> = PlayerWidgetProvider::class.java
    ) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext
        val idsCopy = appWidgetIds.copyOf()
        workerScope.launch {
            runCatching {
                updateWidgetsBlocking(appContext, idsCopy, providerClass)
            }
        }
    }

    /**
     * Выполняется исключительно на Dispatchers.IO.
     * Не вызывает AppWidgetManager на Main Thread и пропускает работу, если виджетов на рабочем столе нет.
     * При explicitIds == null обновляет все три провайдера (4×1, 4×2, 2×2).
     */
    private fun updateWidgetsBlocking(
        appContext: Context,
        explicitIds: IntArray?,
        explicitProviderClass: Class<out AppWidgetProvider>? = null
    ) {
        val manager = AppWidgetManager.getInstance(appContext)
        val targets = ArrayList<Pair<Int, WidgetStyle>>()
        if (explicitIds != null) {
            val style = styleForProvider(explicitProviderClass ?: PlayerWidgetProvider::class.java)
            for (widgetId in explicitIds) {
                targets.add(widgetId to style)
            }
        } else {
            val providers = listOf(
                Pair(PlayerWidgetProvider::class.java, WidgetStyle.PILL),
                Pair(PlayerWidgetWideProvider::class.java, WidgetStyle.WIDE),
                Pair(PlayerWidgetSquareProvider::class.java, WidgetStyle.SQUARE)
            )
            for ((provider, style) in providers) {
                for (widgetId in manager.getAppWidgetIds(ComponentName(appContext, provider))) {
                    targets.add(widgetId to style)
                }
            }
        }
        if (targets.isEmpty()) return

        val state = loadPreviewState(appContext)
        val coverData = loadCoverDataCached(appContext, state.artUri)
        val themePalette = WidgetColorExtractor.paletteFromTheme(state.theme, state.contrastBlack, state.vividTheme)
        val rawCover = coverData.rawBitmap

        for ((widgetId, style) in targets) {
            val config = WidgetConfigStore.load(appContext, widgetId)
            val palette = if (config.autoColor && coverData.autoPalette != null) {
                coverData.autoPalette
            } else {
                themePalette
            }
            val options = manager.getAppWidgetOptions(widgetId)
            val views = when (style) {
                WidgetStyle.PILL -> {
                    val minHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
                    val layoutId = if (minHeightDp >= 105) {
                        R.layout.widget_player_pill_tall
                    } else {
                        R.layout.widget_player_pill
                    }
                    buildRemoteViews(
                        context = appContext,
                        layoutId = layoutId,
                        state = state,
                        config = config,
                        // радиус 18f при 192px = 6dp у обложки 64dp (по макету w4_1)
                        coverBitmap = rawCover?.let { createRoundedCenterSquare(it, 192, 18f) },
                        palette = palette
                    )
                }
                WidgetStyle.WIDE -> buildWideViews(appContext, state, rawCover, palette)
                WidgetStyle.SQUARE -> buildSquareViews(appContext, state, rawCover, palette)
            }
            manager.updateAppWidget(widgetId, views)
        }
    }

    private fun buildRemoteViews(
        context: Context,
        layoutId: Int,
        state: WidgetPreviewState,
        config: WidgetConfig,
        coverBitmap: Bitmap?,
        palette: WidgetPalette
    ): RemoteViews {
        val views = RemoteViews(context.packageName, layoutId)

        views.setInt(R.id.widget_bg_image, "setColorFilter", palette.cardBg)
        views.setInt(R.id.widget_cover_bg, "setColorFilter", palette.coverPlaceholderBg)
        views.setInt(R.id.widget_cover_placeholder, "setColorFilter", palette.fgPrimary)

        views.setTextViewText(R.id.widget_title, state.title)
        views.setTextColor(R.id.widget_title, palette.fgPrimary)
        views.setTextViewText(R.id.widget_artist, state.artist)
        views.setTextColor(R.id.widget_artist, palette.fgSecondary)
        views.setViewVisibility(R.id.widget_artist, if (config.showArtist) View.VISIBLE else View.GONE)

        if (coverBitmap != null) {
            views.setImageViewBitmap(R.id.widget_cover_image, coverBitmap)
            views.setViewVisibility(R.id.widget_cover_image, View.VISIBLE)
            views.setViewVisibility(R.id.widget_cover_placeholder, View.GONE)
        } else {
            views.setViewVisibility(R.id.widget_cover_image, View.GONE)
            views.setViewVisibility(R.id.widget_cover_placeholder, View.VISIBLE)
        }

        views.setImageViewResource(
            R.id.widget_btn_play_pause,
            if (state.isPlaying) SharedR.drawable.ic_widget_pause else SharedR.drawable.ic_widget_play
        )
        views.setImageViewResource(
            R.id.widget_btn_repeat,
            if (state.repeatMode == Player.REPEAT_MODE_ONE) SharedR.drawable.ic_widget_repeat_one else SharedR.drawable.ic_widget_repeat
        )

        views.setInt(R.id.widget_btn_prev, "setColorFilter", palette.fgPrimary)
        views.setInt(R.id.widget_btn_play_pause, "setColorFilter", palette.fgPrimary)
        views.setInt(R.id.widget_btn_next, "setColorFilter", palette.fgPrimary)
        views.setInt(
            R.id.widget_btn_shuffle,
            "setColorFilter",
            if (state.shuffleEnabled) palette.fgPrimary else palette.fgInactive
        )
        views.setInt(
            R.id.widget_btn_repeat,
            "setColorFilter",
            if (state.repeatMode != Player.REPEAT_MODE_OFF) palette.fgPrimary else palette.fgInactive
        )

        views.setViewVisibility(R.id.widget_btn_shuffle, if (config.showShuffle) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_btn_prev, if (config.showPrev) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_btn_play_pause, if (config.showPlayPause) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_btn_next, if (config.showNext) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_btn_repeat, if (config.showRepeat) View.VISIBLE else View.GONE)

        val anyControlsVisible = config.showShuffle || config.showPrev || config.showPlayPause ||
                config.showNext || config.showRepeat
        views.setViewVisibility(R.id.widget_controls_row, if (anyControlsVisible) View.VISIBLE else View.GONE)

        val openAppPi = createOpenAppPendingIntent(context)
        views.setOnClickPendingIntent(R.id.widget_root_content, openAppPi)
        views.setOnClickPendingIntent(R.id.widget_cover_container, openAppPi)
        views.setOnClickPendingIntent(R.id.widget_track_info, openAppPi)

        views.setOnClickPendingIntent(
            R.id.widget_btn_prev,
            createActionPendingIntent(context, ACTION_WIDGET_PREV, 101)
        )
        views.setOnClickPendingIntent(
            R.id.widget_btn_play_pause,
            createActionPendingIntent(context, ACTION_WIDGET_PLAY_PAUSE, 102)
        )
        views.setOnClickPendingIntent(
            R.id.widget_btn_next,
            createActionPendingIntent(context, ACTION_WIDGET_NEXT, 103)
        )
        views.setOnClickPendingIntent(
            R.id.widget_btn_shuffle,
            createActionPendingIntent(context, ACTION_WIDGET_SHUFFLE, 104)
        )
        views.setOnClickPendingIntent(
            R.id.widget_btn_repeat,
            createActionPendingIntent(context, ACTION_WIDGET_REPEAT, 105)
        )

        return views
    }

    /** Раскладки трёх виджетов: компактная пилюля 4×1, «Фоновая обложка» 4×2, «Квадрат Тето» 2×2. */
    private enum class WidgetStyle { PILL, WIDE, SQUARE }

    private fun styleForProvider(providerClass: Class<out AppWidgetProvider>): WidgetStyle = when (providerClass) {
        PlayerWidgetWideProvider::class.java -> WidgetStyle.WIDE
        PlayerWidgetSquareProvider::class.java -> WidgetStyle.SQUARE
        else -> WidgetStyle.PILL
    }

    /**
     * Виджет 4×2 «Фоновая обложка»: обложка на фоне с шторкой, шапка с бейджем-эквалайзером,
     * прогресс с таймингами и полный ряд кнопок. Кнопки фиксированы, конфиг 4×1 не применяется.
     */
    private fun buildWideViews(
        context: Context,
        state: WidgetPreviewState,
        rawCover: Bitmap?,
        palette: WidgetPalette
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_player_wide)
        val accent = palette.fgPrimary
        // Цвет иконки на акцентной кнопке (в макете — белый на teto-crimson)
        val onAccent = WidgetColorExtractor.ensureReadableForeground(accent, 0xFFFFFFFF.toInt())

        views.setInt(R.id.widget_wide_bg_image, "setColorFilter", palette.cardBg)
        views.setInt(R.id.widget_wide_border, "setColorFilter", palette.fgInactive)
        views.setInt(R.id.widget_wide_cover_bg, "setColorFilter", palette.coverPlaceholderBg)
        views.setInt(R.id.widget_wide_cover_border, "setColorFilter", palette.fgInactive)
        views.setInt(R.id.widget_wide_cover_placeholder, "setColorFilter", palette.fgPrimary)

        // Фон: обложка 45 % + вертикальная шторка 70/85/95 % цвета подложки
        if (rawCover != null) {
            views.setImageViewBitmap(
                R.id.widget_wide_cover_backdrop,
                createScrimmedCoverBitmap(
                    raw = rawCover,
                    bgColor = palette.cardBg,
                    outWidth = 480,
                    outHeight = 244,
                    coverAlpha = 115,
                    scrimTop = 0xB3,
                    scrimMid = 0xD9,
                    scrimBottom = 0xF2,
                    alignTop = false
                )
            )
            views.setViewVisibility(R.id.widget_wide_cover_backdrop, View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.widget_wide_cover_backdrop, View.GONE)
        }

        // Малая обложка 56dp, радиус 12dp -> 41f при 192px
        if (rawCover != null) {
            views.setImageViewBitmap(R.id.widget_wide_cover_image, createRoundedCenterSquare(rawCover, 192, 41f))
            views.setViewVisibility(R.id.widget_wide_cover_image, View.VISIBLE)
            views.setViewVisibility(R.id.widget_wide_cover_placeholder, View.GONE)
        } else {
            views.setViewVisibility(R.id.widget_wide_cover_image, View.GONE)
            views.setViewVisibility(R.id.widget_wide_cover_placeholder, View.VISIBLE)
        }

        views.setTextViewText(R.id.widget_wide_title, state.title)
        views.setTextColor(R.id.widget_wide_title, accent)
        views.setTextViewText(R.id.widget_wide_artist, state.artist)
        views.setTextColor(R.id.widget_wide_artist, palette.fgSecondary)

        // Бейдж эквалайзера: фон 20 %, рамка 40 %, полоски — акцент
        views.setInt(R.id.widget_wide_eq_bg, "setColorFilter", WidgetColorExtractor.withAlpha(accent, 0x33))
        views.setInt(R.id.widget_wide_eq_border, "setColorFilter", WidgetColorExtractor.withAlpha(accent, 0x66))
        views.setInt(R.id.widget_wide_eq_bar1, "setColorFilter", accent)
        views.setInt(R.id.widget_wide_eq_bar2, "setColorFilter", accent)
        views.setInt(R.id.widget_wide_eq_bar3, "setColorFilter", accent)

        // Прогресс и тайминги (уровень clip-дровер 0..10000)
        if (state.durationMs > 0L) {
            views.setViewVisibility(R.id.widget_wide_progress_group, View.VISIBLE)
            views.setInt(R.id.widget_wide_progress_track, "setColorFilter", palette.coverPlaceholderBg)
            views.setInt(R.id.widget_wide_progress_fill, "setColorFilter", accent)
            val level = ((state.positionMs.toDouble() / state.durationMs.toDouble()) * 10000.0)
                .roundToInt()
                .coerceIn(0, 10000)
            views.setInt(R.id.widget_wide_progress_fill, "setImageLevel", level)
            views.setTextViewText(R.id.widget_wide_time_elapsed, formatTrackTime(state.positionMs))
            views.setTextViewText(R.id.widget_wide_time_total, formatTrackTime(state.durationMs))
        } else {
            views.setViewVisibility(R.id.widget_wide_progress_group, View.GONE)
        }

        views.setImageViewResource(
            R.id.widget_wide_btn_play_pause,
            if (state.isPlaying) SharedR.drawable.ic_widget_pause else SharedR.drawable.ic_widget_play
        )
        views.setImageViewResource(
            R.id.widget_wide_btn_repeat,
            if (state.repeatMode == Player.REPEAT_MODE_ONE) SharedR.drawable.ic_widget_repeat_one else SharedR.drawable.ic_widget_repeat
        )
        views.setInt(R.id.widget_wide_btn_shuffle, "setColorFilter", if (state.shuffleEnabled) accent else palette.fgInactive)
        views.setInt(R.id.widget_wide_btn_prev, "setColorFilter", accent)
        views.setInt(R.id.widget_wide_btn_next, "setColorFilter", accent)
        views.setInt(R.id.widget_wide_btn_repeat, "setColorFilter", accent)
        views.setInt(R.id.widget_wide_play_bg, "setColorFilter", accent)
        views.setInt(R.id.widget_wide_btn_play_pause, "setColorFilter", onAccent)

        val openAppPi = createOpenAppPendingIntent(context)
        views.setOnClickPendingIntent(R.id.widget_wide_root, openAppPi)
        views.setOnClickPendingIntent(R.id.widget_wide_cover_container, openAppPi)
        views.setOnClickPendingIntent(R.id.widget_wide_track_info, openAppPi)
        views.setOnClickPendingIntent(
            R.id.widget_wide_btn_shuffle,
            createActionPendingIntent(context, ACTION_WIDGET_SHUFFLE, 111)
        )
        views.setOnClickPendingIntent(
            R.id.widget_wide_btn_prev,
            createActionPendingIntent(context, ACTION_WIDGET_PREV, 112)
        )
        views.setOnClickPendingIntent(
            R.id.widget_wide_btn_play_pause,
            createActionPendingIntent(context, ACTION_WIDGET_PLAY_PAUSE, 113)
        )
        views.setOnClickPendingIntent(
            R.id.widget_wide_btn_next,
            createActionPendingIntent(context, ACTION_WIDGET_NEXT, 114)
        )
        // Слот «избранного»: тогла лайка, доступного из сервиса по интенту, нет (лайки живут в
        // PlayerViewModel), поэтому здесь кнопка повтора с соответствующей подписью доступности.
        views.setOnClickPendingIntent(
            R.id.widget_wide_btn_repeat,
            createActionPendingIntent(context, ACTION_WIDGET_REPEAT, 115)
        )

        return views
    }

    /**
     * Виджет 2×2 «Квадрат Тето»: обложка во всю площадь (кроп по верху) со шторкой,
     * бейдж Тето, круглая кнопка «Далее», название/play снизу и линия прогресса.
     */
    private fun buildSquareViews(
        context: Context,
        state: WidgetPreviewState,
        rawCover: Bitmap?,
        palette: WidgetPalette
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_player_square)
        val accent = palette.fgPrimary
        val onAccent = WidgetColorExtractor.ensureReadableForeground(accent, 0xFFFFFFFF.toInt())

        views.setInt(R.id.widget_square_border, "setColorFilter", palette.fgInactive)

        // Фон: обложка целиком + шторка 35/60/95 % цвета подложки, кроп по верхнему краю
        if (rawCover != null) {
            views.setImageViewBitmap(
                R.id.widget_square_cover_backdrop,
                createScrimmedCoverBitmap(
                    raw = rawCover,
                    bgColor = palette.cardBg,
                    outWidth = 320,
                    outHeight = 320,
                    coverAlpha = 255,
                    scrimTop = 0x59,
                    scrimMid = 0x99,
                    scrimBottom = 0xF2,
                    alignTop = true
                )
            )
            views.setViewVisibility(R.id.widget_square_cover_backdrop, View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.widget_square_cover_backdrop, View.GONE)
        }

        // Бейдж Тето: акцентная подложка + светлый силуэт
        views.setInt(R.id.widget_square_badge_bg, "setColorFilter", accent)
        views.setInt(R.id.widget_square_badge_icon, "setColorFilter", onAccent)
        views.setInt(
            R.id.widget_square_btn_next_bg,
            "setColorFilter",
            WidgetColorExtractor.withAlpha(palette.coverPlaceholderBg, 0xCC)
        )
        views.setInt(R.id.widget_square_btn_next_border, "setColorFilter", palette.fgInactive)
        views.setInt(R.id.widget_square_btn_next, "setColorFilter", accent)

        views.setTextViewText(R.id.widget_square_title, state.title)
        views.setTextColor(R.id.widget_square_title, accent)
        views.setTextViewText(R.id.widget_square_artist, state.artist)
        views.setTextColor(R.id.widget_square_artist, palette.fgSecondary)

        views.setImageViewResource(
            R.id.widget_square_btn_play_pause,
            if (state.isPlaying) SharedR.drawable.ic_widget_pause else SharedR.drawable.ic_widget_play
        )
        views.setInt(R.id.widget_square_play_bg, "setColorFilter", accent)
        views.setInt(R.id.widget_square_btn_play_pause, "setColorFilter", onAccent)

        // Линия прогресса 3dp во всю ширину
        views.setInt(R.id.widget_square_progress_track, "setColorFilter", palette.coverPlaceholderBg)
        views.setInt(R.id.widget_square_progress_fill, "setColorFilter", accent)
        val level = if (state.durationMs > 0L) {
            ((state.positionMs.toDouble() / state.durationMs.toDouble()) * 10000.0)
                .roundToInt()
                .coerceIn(0, 10000)
        } else {
            0
        }
        views.setInt(R.id.widget_square_progress_fill, "setImageLevel", level)

        val openAppPi = createOpenAppPendingIntent(context)
        views.setOnClickPendingIntent(R.id.widget_square_root, openAppPi)
        views.setOnClickPendingIntent(R.id.widget_square_badge, openAppPi)
        views.setOnClickPendingIntent(R.id.widget_square_track_info, openAppPi)
        views.setOnClickPendingIntent(
            R.id.widget_square_btn_next,
            createActionPendingIntent(context, ACTION_WIDGET_NEXT, 121)
        )
        views.setOnClickPendingIntent(
            R.id.widget_square_btn_play_pause,
            createActionPendingIntent(context, ACTION_WIDGET_PLAY_PAUSE, 122)
        )

        return views
    }

    /**
     * Фоновый битмап для виджетов 4×2 и 2×2: подложка цвета cardBg, поверх — центр-кроп обложки
     * с прозрачностью (для 2×2 — с привязкой к верхнему краю), сверху — вертикальная шторка
     * тем же цветом (альфы на стопах 0 / 50 / 100 %).
     */
    private fun createScrimmedCoverBitmap(
        raw: Bitmap,
        bgColor: Int,
        outWidth: Int,
        outHeight: Int,
        coverAlpha: Int,
        scrimTop: Int,
        scrimMid: Int,
        scrimBottom: Int,
        alignTop: Boolean
    ): Bitmap {
        val out = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(bgColor)

        val scale = max(outWidth / raw.width.toFloat(), outHeight / raw.height.toFloat())
        val drawWidth = (raw.width * scale).roundToInt().coerceAtLeast(1)
        val drawHeight = (raw.height * scale).roundToInt().coerceAtLeast(1)
        val left = (outWidth - drawWidth) / 2
        val top = if (alignTop) 0 else (outHeight - drawHeight) / 2
        val coverPaint = Paint(Paint.FILTER_BITMAP_FLAG)
        coverPaint.alpha = coverAlpha.coerceIn(0, 255)
        canvas.drawBitmap(raw, null, Rect(left, top, left + drawWidth, top + drawHeight), coverPaint)

        val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        scrimPaint.shader = LinearGradient(
            0f, 0f, 0f, outHeight.toFloat(),
            intArrayOf(
                WidgetColorExtractor.withAlpha(bgColor, scrimTop),
                WidgetColorExtractor.withAlpha(bgColor, scrimMid),
                WidgetColorExtractor.withAlpha(bgColor, scrimBottom)
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, outWidth.toFloat(), outHeight.toFloat(), scrimPaint)
        return out
    }

    /** «1:23» / «1:02:03» для таймингов виджета 4×2. */
    private fun formatTrackTime(ms: Long): String {
        if (ms <= 0L) return "0:00"
        val totalSeconds = ms / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    private fun createOpenAppPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            100,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun createActionPendingIntent(
        context: Context,
        action: String,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, PlayerWidgetProvider::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    @Synchronized
    private fun loadCoverDataCached(context: Context, artUriString: String): CachedCoverData {
        if (artUriString.isBlank()) {
            val empty = CachedCoverData("", null, null, null)
            cachedCover = empty
            return empty
        }
        val existing = cachedCover
        if (existing != null && existing.artUri == artUriString) {
            return existing
        }

        val raw = decodeSmallBitmap(context, Uri.parse(artUriString))
        val rounded = raw?.let { createRoundedCenterSquare(it, 192, 26f) }
        val autoPalette = raw?.let { WidgetColorExtractor.extractFromBitmap(it) }
        return CachedCoverData(
            artUri = artUriString,
            rawBitmap = raw,
            roundedCover = rounded,
            autoPalette = autoPalette
        ).also { cachedCover = it }
    }

    private fun decodeSmallBitmap(context: Context, uri: Uri): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val maxSide = maxOf(w, h)
                if (maxSide > 256) {
                    val scale = 256f / maxSide.toFloat()
                    decoder.setTargetSize(
                        (w * scale).roundToInt().coerceAtLeast(1),
                        (h * scale).roundToInt().coerceAtLeast(1)
                    )
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            var sample = 1
            while (maxDim / sample > 512) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }
    }.getOrNull()

    private fun createRoundedCenterSquare(src: Bitmap, sizePx: Int, radiusPx: Float): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = Rect(0, 0, sizePx, sizePx)
        val rectF = RectF(rect)

        canvas.drawRoundRect(rectF, radiusPx, radiusPx, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)

        val srcMin = minOf(src.width, src.height)
        val srcLeft = (src.width - srcMin) / 2
        val srcTop = (src.height - srcMin) / 2
        val srcRect = Rect(srcLeft, srcTop, srcLeft + srcMin, srcTop + srcMin)
        canvas.drawBitmap(src, srcRect, rect, paint)
        return out
    }
}