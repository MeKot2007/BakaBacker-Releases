package com.myplayer.app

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
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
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

internal const val ACTION_WIDGET_PLAY_PAUSE = "com.myplayer.app.action.WIDGET_PLAY_PAUSE"
internal const val ACTION_WIDGET_NEXT = "com.myplayer.app.action.WIDGET_NEXT"
internal const val ACTION_WIDGET_PREV = "com.myplayer.app.action.WIDGET_PREV"
internal const val ACTION_WIDGET_SHUFFLE = "com.myplayer.app.action.WIDGET_SHUFFLE"
internal const val ACTION_WIDGET_REPEAT = "com.myplayer.app.action.WIDGET_REPEAT"

class PlayerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        PlayerWidgetUpdater.refreshWidgets(context, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        PlayerWidgetUpdater.refreshWidgets(context, intArrayOf(appWidgetId))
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

internal data class WidgetConfig(
    val autoColor: Boolean = true,
    val showArtist: Boolean = false,
    val showPrev: Boolean = true,
    val showPlayPause: Boolean = true,
    val showNext: Boolean = true,
    val showShuffle: Boolean = false,
    val showRepeat: Boolean = false
)

internal object WidgetConfigStore {
    private const val PREFS_NAME = "baka_backer_widget_prefs"

    fun load(context: Context, appWidgetId: Int): WidgetConfig {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prefix = keyPrefix(appWidgetId)
        return WidgetConfig(
            autoColor = prefs.getBoolean("${prefix}auto_color", true),
            showArtist = prefs.getBoolean("${prefix}show_artist", false),
            showPrev = prefs.getBoolean("${prefix}show_prev", true),
            showPlayPause = prefs.getBoolean("${prefix}show_play_pause", true),
            showNext = prefs.getBoolean("${prefix}show_next", true),
            showShuffle = prefs.getBoolean("${prefix}show_shuffle", false),
            showRepeat = prefs.getBoolean("${prefix}show_repeat", false)
        )
    }

    fun save(context: Context, appWidgetId: Int, config: WidgetConfig) {
        val prefix = keyPrefix(appWidgetId)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean("${prefix}auto_color", config.autoColor)
            .putBoolean("${prefix}show_artist", config.showArtist)
            .putBoolean("${prefix}show_prev", config.showPrev)
            .putBoolean("${prefix}show_play_pause", config.showPlayPause)
            .putBoolean("${prefix}show_next", config.showNext)
            .putBoolean("${prefix}show_shuffle", config.showShuffle)
            .putBoolean("${prefix}show_repeat", config.showRepeat)
            .apply()
    }

    fun delete(context: Context, appWidgetId: Int) {
        val prefix = keyPrefix(appWidgetId)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove("${prefix}auto_color")
            .remove("${prefix}show_artist")
            .remove("${prefix}show_prev")
            .remove("${prefix}show_play_pause")
            .remove("${prefix}show_next")
            .remove("${prefix}show_shuffle")
            .remove("${prefix}show_repeat")
            .apply()
    }

    private fun keyPrefix(appWidgetId: Int): String = "cfg_${appWidgetId}_"
}

internal data class WidgetPalette(
    val cardBg: Int,
    val fgPrimary: Int,
    val fgSecondary: Int,
    val fgInactive: Int,
    val coverPlaceholderBg: Int
)

internal object WidgetColorExtractor {

    private class ColorBucket(
        var count: Int = 0,
        var rSum: Long = 0L,
        var gSum: Long = 0L,
        var bSum: Long = 0L
    )

    private data class ColorCluster(
        val argb: Int,
        val r: Int,
        val g: Int,
        val b: Int,
        val count: Int
    )

    fun paletteFromTheme(theme: AppTheme, contrastBlack: Boolean, vividTheme: Boolean = false): WidgetPalette {
        val scheme = appThemeColorScheme(theme, amoledBlack = contrastBlack, vividTheme = vividTheme)
        val cardBg = if (contrastBlack) 0xFF000000.toInt() else scheme.surface.toArgb()
        val fgPrimary = ensureReadableForeground(cardBg, scheme.primary.toArgb())
        return WidgetPalette(
            cardBg = cardBg,
            fgPrimary = fgPrimary,
            fgSecondary = withAlpha(fgPrimary, 0xBF),
            fgInactive = withAlpha(fgPrimary, 0x6E),
            coverPlaceholderBg = scheme.surfaceVariant.toArgb()
        )
    }

    /**
     * Извлекает палитру виджета из 2 преобладающих цветов обложки (фон #1 и акцент/кнопки #2)
     * на чистом Kotlin (без android.graphics.Color, чтобы тестировалось на JVM).
     */
    fun paletteFromArgbSamples(pixels: IntArray): WidgetPalette? {
        if (pixels.isEmpty()) return null

        val bucketMap = HashMap<Int, ColorBucket>()
        var visibleCount = 0

        for (px in pixels) {
            val a = (px ushr 24) and 0xFF
            if (a < 128) continue
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            visibleCount++

            val qR = r ushr 4
            val qG = g ushr 4
            val qB = b ushr 4
            val key = (qR shl 8) or (qG shl 4) or qB

            val bucket = bucketMap.getOrPut(key) { ColorBucket() }
            bucket.count++
            bucket.rSum += r
            bucket.gSum += g
            bucket.bSum += b
        }

        if (visibleCount == 0 || bucketMap.isEmpty()) return null

        val sortedBuckets = bucketMap.values
            .map { b ->
                val avgR = (b.rSum / b.count).toInt().coerceIn(0, 255)
                val avgG = (b.gSum / b.count).toInt().coerceIn(0, 255)
                val avgB = (b.bSum / b.count).toInt().coerceIn(0, 255)
                ColorCluster(
                    argb = argb(0xFF, avgR, avgG, avgB),
                    r = avgR,
                    g = avgG,
                    b = avgB,
                    count = b.count
                )
            }
            .sortedByDescending { it.count }

        val mergedAcc = mutableListOf<ColorBucket>()
        for (item in sortedBuckets) {
            var target: ColorBucket? = null
            for (m in mergedAcc) {
                val mr = (m.rSum / m.count).toInt()
                val mg = (m.gSum / m.count).toInt()
                val mb = (m.bSum / m.count).toInt()
                if (rgbDistance(item.r, item.g, item.b, mr, mg, mb) <= 44f) {
                    target = m
                    break
                }
            }
            if (target != null) {
                target.count += item.count
                target.rSum += item.r.toLong() * item.count
                target.gSum += item.g.toLong() * item.count
                target.bSum += item.b.toLong() * item.count
            } else {
                mergedAcc += ColorBucket(
                    count = item.count,
                    rSum = item.r.toLong() * item.count,
                    gSum = item.g.toLong() * item.count,
                    bSum = item.b.toLong() * item.count
                )
            }
        }

        val clusters = mergedAcc
            .map { b ->
                val avgR = (b.rSum / b.count).toInt().coerceIn(0, 255)
                val avgG = (b.gSum / b.count).toInt().coerceIn(0, 255)
                val avgB = (b.bSum / b.count).toInt().coerceIn(0, 255)
                ColorCluster(
                    argb = argb(0xFF, avgR, avgG, avgB),
                    r = avgR,
                    g = avgG,
                    b = avgB,
                    count = b.count
                )
            }
            .sortedByDescending { it.count }

        val primaryCluster = clusters.first()
        val cardBg = primaryCluster.argb

        val secondaryClusters = clusters.drop(1)
        val distinctCandidates = secondaryClusters.filter {
            rgbDistance(it.r, it.g, it.b, primaryCluster.r, primaryCluster.g, primaryCluster.b) >= 55f &&
                    it.count.toFloat() / visibleCount.toFloat() >= 0.012f
        }.ifEmpty {
            secondaryClusters.filter {
                rgbDistance(it.r, it.g, it.b, primaryCluster.r, primaryCluster.g, primaryCluster.b) >= 30f
            }
        }

        val rawFg = if (distinctCandidates.isNotEmpty()) {
            distinctCandidates.maxBy { candidate ->
                val share = candidate.count.toFloat() / visibleCount.toFloat()
                val (_, sat, _) = rgbToHsv(candidate.r, candidate.g, candidate.b)
                val cr = contrastRatio(cardBg, candidate.argb)
                sqrt(share) * (0.55f + 0.85f * sat) * (0.45f + 0.55f * min(cr / 4.5f, 1.4f))
            }.argb
        } else {
            if (wcagLuminance(cardBg) >= 0.35f) 0xFF111318.toInt() else 0xFFFFFFFF.toInt()
        }

        val fgPrimary = ensureReadableForeground(cardBg, rawFg)
        return WidgetPalette(
            cardBg = cardBg,
            fgPrimary = fgPrimary,
            fgSecondary = withAlpha(fgPrimary, 0xBF),
            fgInactive = withAlpha(fgPrimary, 0x6E),
            coverPlaceholderBg = lerpArgb(cardBg, fgPrimary, 0.14f)
        )
    }

    fun extractFromBitmap(bitmap: Bitmap): WidgetPalette? {
        val sampleSize = 32
        val scaled = Bitmap.createScaledBitmap(bitmap, sampleSize, sampleSize, true)
        val pixels = IntArray(sampleSize * sampleSize)
        scaled.getPixels(pixels, 0, sampleSize, 0, 0, sampleSize, sampleSize)
        if (scaled != bitmap) scaled.recycle()
        return paletteFromArgbSamples(pixels)
    }

    internal fun contrastRatio(colorA: Int, colorB: Int): Float {
        val l1 = wcagLuminance(colorA)
        val l2 = wcagLuminance(colorB)
        val bright = max(l1, l2)
        val dark = min(l1, l2)
        return (bright + 0.05f) / (dark + 0.05f)
    }

    internal fun ensureReadableForeground(bg: Int, fg: Int): Int {
        if (contrastRatio(bg, fg) >= 4.5f) return fg

        val (h, s, v) = rgbToHsv((fg ushr 16) and 0xFF, (fg ushr 8) and 0xFF, fg and 0xFF)
        val preferDarker = wcagLuminance(bg) >= 0.35f

        fun tryDarker(): Int? {
            var curV = v
            while (curV >= 0.04f) {
                val cand = hsvToRgb(h, s, curV)
                if (contrastRatio(bg, cand) >= 4.5f) return cand
                curV -= 0.03f
            }
            return null
        }

        fun tryLighter(): Int? {
            var curV = v
            while (curV <= 1.0f) {
                val cand = hsvToRgb(h, s, min(curV, 1.0f))
                if (contrastRatio(bg, cand) >= 4.5f) return cand
                curV += 0.03f
            }
            var curS = s
            while (curS >= 0.08f) {
                val cand = hsvToRgb(h, curS, 1.0f)
                if (contrastRatio(bg, cand) >= 4.5f) return cand
                curS -= 0.04f
            }
            return null
        }

        val adjusted = if (preferDarker) {
            tryDarker() ?: tryLighter()
        } else {
            tryLighter() ?: tryDarker()
        }
        if (adjusted != null) return adjusted

        val darkFallback = 0xFF111318.toInt()
        val lightFallback = 0xFFFFFFFF.toInt()
        return if (contrastRatio(bg, darkFallback) >= contrastRatio(bg, lightFallback)) {
            darkFallback
        } else {
            lightFallback
        }
    }

    private fun wcagLuminance(color: Int): Float {
        fun linearize(channel: Int): Float {
            val c = channel / 255f
            return if (c <= 0.03928f) c / 12.92f else ((c + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
        }
        val r = linearize((color ushr 16) and 0xFF)
        val g = linearize((color ushr 8) and 0xFF)
        val b = linearize(color and 0xFF)
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    private fun rgbDistance(r1: Int, g1: Int, b1: Int, r2: Int, g2: Int, b2: Int): Float {
        val dr = (r1 - r2).toFloat()
        val dg = (g1 - g2).toFloat()
        val db = (b1 - b2).toFloat()
        return sqrt(dr * dr + dg * dg + db * db)
    }

    private fun rgbToHsv(r: Int, g: Int, b: Int): Triple<Float, Float, Float> {
        val rf = r / 255f
        val gf = g / 255f
        val bf = b / 255f
        val maxC = max(rf, max(gf, bf))
        val minC = min(rf, min(gf, bf))
        val delta = maxC - minC

        val h = when {
            delta <= 0.0001f -> 0f
            maxC == rf -> 60f * (((gf - bf) / delta) % 6f)
            maxC == gf -> 60f * (((bf - rf) / delta) + 2f)
            else -> 60f * (((rf - gf) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        val s = if (maxC <= 0.0001f) 0f else delta / maxC
        return Triple(h, s, maxC)
    }

    private fun hsvToRgb(h: Float, s: Float, v: Float): Int {
        val hue = ((h % 360f) + 360f) % 360f
        val sat = s.coerceIn(0f, 1f)
        val value = v.coerceIn(0f, 1f)
        val c = value * sat
        val x = c * (1f - abs((hue / 60f) % 2f - 1f))
        val m = value - c
        val (rf, gf, bf) = when {
            hue < 60f -> Triple(c, x, 0f)
            hue < 120f -> Triple(x, c, 0f)
            hue < 180f -> Triple(0f, c, x)
            hue < 240f -> Triple(0f, x, c)
            hue < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((rf + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((gf + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((bf + m) * 255f).roundToInt().coerceIn(0, 255)
        return argb(0xFF, r, g, b)
    }

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun withAlpha(color: Int, alphaByte: Int): Int =
        ((alphaByte and 0xFF) shl 24) or (color and 0x00FFFFFF)

    private fun lerpArgb(a: Int, b: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        val ar = (a ushr 16) and 0xFF
        val ag = (a ushr 8) and 0xFF
        val ab = a and 0xFF
        val br = (b ushr 16) and 0xFF
        val bg = (b ushr 8) and 0xFF
        val bb = b and 0xFF
        return argb(
            0xFF,
            (ar + (br - ar) * f).roundToInt().coerceIn(0, 255),
            (ag + (bg - ag) * f).roundToInt().coerceIn(0, 255),
            (ab + (bb - ab) * f).roundToInt().coerceIn(0, 255)
        )
    }
}

internal data class WidgetPreviewState(
    val title: String,
    val artist: String,
    val artUri: String,
    val isPlaying: Boolean,
    val shuffleEnabled: Boolean,
    val repeatMode: Int,
    val theme: AppTheme,
    val contrastBlack: Boolean,
    val vividTheme: Boolean = false
)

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
    private const val PLAYER_SYNC_DEBOUNCE_MS = 350L

    private data class PlayerSnapshot(
        val title: String,
        val artist: String,
        val artUri: String,
        val isPlaying: Boolean,
        val shuffleEnabled: Boolean,
        val repeatMode: Int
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

        val snapshot = PlayerSnapshot(
            title = title,
            artist = artist,
            artUri = artUri,
            isPlaying = player.isPlaying,
            shuffleEnabled = player.shuffleModeEnabled,
            repeatMode = player.repeatMode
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
        return WidgetPreviewState(
            title = title,
            artist = artist,
            artUri = artUri,
            isPlaying = isPlaying,
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
            theme = theme,
            contrastBlack = contrastBlack,
            vividTheme = vividTheme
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

    fun refreshWidgets(context: Context, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext
        val idsCopy = appWidgetIds.copyOf()
        workerScope.launch {
            runCatching {
                updateWidgetsBlocking(appContext, idsCopy)
            }
        }
    }

    /**
     * Выполняется исключительно на Dispatchers.IO.
     * Не вызывает AppWidgetManager на Main Thread и пропускает работу, если виджетов на рабочем столе нет.
     */
    private fun updateWidgetsBlocking(appContext: Context, explicitIds: IntArray?) {
        val manager = AppWidgetManager.getInstance(appContext)
        val ids = explicitIds ?: manager.getAppWidgetIds(
            ComponentName(appContext, PlayerWidgetProvider::class.java)
        )
        if (ids.isEmpty()) return

        val state = loadPreviewState(appContext)
        val coverData = loadCoverDataCached(appContext, state.artUri)
        val themePalette = WidgetColorExtractor.paletteFromTheme(state.theme, state.contrastBlack, state.vividTheme)

        for (widgetId in ids) {
            val config = WidgetConfigStore.load(appContext, widgetId)
            val palette = if (config.autoColor && coverData.autoPalette != null) {
                coverData.autoPalette
            } else {
                themePalette
            }
            val options = manager.getAppWidgetOptions(widgetId)
            val minHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
            val layoutId = if (minHeightDp >= 105) {
                R.layout.widget_player_pill_tall
            } else {
                R.layout.widget_player_pill
            }

            val views = buildRemoteViews(
                context = appContext,
                layoutId = layoutId,
                state = state,
                config = config,
                coverBitmap = coverData.roundedCover,
                palette = palette
            )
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
            if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
        )
        views.setImageViewResource(
            R.id.widget_btn_repeat,
            if (state.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_widget_repeat_one else R.drawable.ic_widget_repeat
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