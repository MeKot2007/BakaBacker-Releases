package com.myplayer.app

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Дефолты повторяют вид 4×1 из макета w4_1: строка исполнителя и шафл показаны
data class WidgetConfig(
    val autoColor: Boolean = true,
    val showArtist: Boolean = true,
    val showPrev: Boolean = true,
    val showPlayPause: Boolean = true,
    val showNext: Boolean = true,
    val showShuffle: Boolean = true,
    val showRepeat: Boolean = false
)

object WidgetConfigStore {
    private const val PREFS_NAME = "baka_backer_widget_prefs"

    fun load(context: Context, appWidgetId: Int): WidgetConfig {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prefix = keyPrefix(appWidgetId)
        return WidgetConfig(
            autoColor = prefs.getBoolean("${prefix}auto_color", true),
            showArtist = prefs.getBoolean("${prefix}show_artist", true),
            showPrev = prefs.getBoolean("${prefix}show_prev", true),
            showPlayPause = prefs.getBoolean("${prefix}show_play_pause", true),
            showNext = prefs.getBoolean("${prefix}show_next", true),
            showShuffle = prefs.getBoolean("${prefix}show_shuffle", true),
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

data class WidgetPalette(
    val cardBg: Int,
    val fgPrimary: Int,
    val fgSecondary: Int,
    val fgInactive: Int,
    val coverPlaceholderBg: Int
)

object WidgetColorExtractor {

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

    fun contrastRatio(colorA: Int, colorB: Int): Float {
        val l1 = wcagLuminance(colorA)
        val l2 = wcagLuminance(colorB)
        val bright = max(l1, l2)
        val dark = min(l1, l2)
        return (bright + 0.05f) / (dark + 0.05f)
    }

    fun ensureReadableForeground(bg: Int, fg: Int): Int {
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

    fun withAlpha(color: Int, alphaByte: Int): Int =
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

data class WidgetPreviewState(
    val title: String,
    val artist: String,
    val artUri: String,
    val isPlaying: Boolean,
    val shuffleEnabled: Boolean,
    val repeatMode: Int,
    val theme: AppTheme,
    val contrastBlack: Boolean,
    val vividTheme: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
)
