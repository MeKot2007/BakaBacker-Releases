package com.myplayer.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.DashPathEffect
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Локальное хранилище пользовательской аватарки (работает и в боковом меню, и в паспорте меломана,
 * даже если пользователь офлайн или не вошёл в аккаунт).
 */
object LocalUserAvatarStore {
    var version by mutableIntStateOf(0)
        private set

    fun avatarFile(context: Context): File = File(context.applicationContext.filesDir, "user_avatar.jpg")

    fun hasLocalAvatar(context: Context): Boolean = avatarFile(context).let { it.exists() && it.length() > 0L }

    fun saveFromUri(context: Context, uri: Uri): Boolean {
        val bmp = decodeScaledBitmap(context, uri, 320) ?: return false
        val minSide = min(bmp.width, bmp.height).coerceAtLeast(1)
        val sq = Bitmap.createBitmap(bmp, (bmp.width - minSide) / 2, (bmp.height - minSide) / 2, minSide, minSide)
        val scaled = if (minSide == 256) sq else Bitmap.createScaledBitmap(sq, 256, 256, true)
        return runCatching {
            val out = avatarFile(context)
            FileOutputStream(out).use { fos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 88, fos)
            }
            version++
            true
        }.getOrDefault(false)
    }

    fun loadBitmap(context: Context): Bitmap? {
        val f = avatarFile(context)
        if (!f.exists() || f.length() <= 0L) return null
        return runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
    }
}

private fun decodeScaledBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? = runCatching {
    val scheme = uri.scheme?.lowercase().orEmpty()
    if (scheme == "http" || scheme == "https") {
        val conn = (URL(uri.toString()).openConnection() as HttpURLConnection).apply {
            connectTimeout = 4500
            readTimeout = 4500
            instanceFollowRedirects = true
        }
        try {
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { inp ->
                val bytes = inp.readBytes()
                decodeSampledBytes(bytes, maxDim)
            }
        } finally {
            conn.disconnect()
        }
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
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
            decodeSampledBytes(inp.readBytes(), maxDim)
        }
    }
}.getOrNull()

private fun decodeSampledBytes(bytes: ByteArray, maxDim: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    var sample = 1
    while (longest / sample > maxDim * 2) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

data class MusicPassportData(
    val username: String,
    val avatarUrl: String,
    val avatarColorHex: String,
    val equippedTitleName: String,
    val equippedTitleColorInt: Int,
    val appTheme: AppTheme,
    val amoledBlack: Boolean,
    val vividTheme: Boolean,
    val listeningStats: ListeningStatsSnapshot,
    val ownedFiveStarCards: List<GachaItem>,
    val totalFiveStarCount: Int,
    val topArcadeRecords: List<Triple<String, Int, String>> // (shortTitle, score, unit)
)

/**
 * Генератор компактной PNG-визитки «Паспорт меломана» 1080×1350 (4:5) для шаринга в @BakaBacker0401.
 */
object MusicPassportRenderer {
    const val WIDTH = 1080
    const val HEIGHT = 1350

    suspend fun collectData(
        context: Context,
        tracks: List<AudioTrack>,
        gachaState: GachaState,
        appTheme: AppTheme,
        amoledBlack: Boolean,
        vividTheme: Boolean
    ): MusicPassportData {
        GlobalLeaderboardManager.ensureLoaded(context)
        val auth = GlobalLeaderboardManager.authState
        val msgProfile = MessengerViewModel.state.value.myProfile
        val username = when {
            auth.isLoggedIn && auth.username.isNotBlank() -> auth.username
            else -> "Меломан BakaBacker"
        }

        val owner = ListeningHistory.owner(context)
        val events = WaveStatsStorage.loadEvents(context).filter { it.owner == owner || it.owner.isEmpty() }
        val listeningStats = ListeningStatsAggregator.computeStats(
            period = StatsPeriod.ALL_TIME,
            events = events,
            tracks = tracks,
            audioProfiles = emptyMap()
        )

        val equippedTitle = GachaCatalog.find(gachaState.equippedTitleId)
        val all5 = GachaCatalog.ITEMS_5.filter { it.category == GachaCategory.CARD }
        val owned5 = all5.filter { it.id in gachaState.ownedItemIds }

        // Объединяем локальные рекорды и облачные рекорды аккаунта с сервера (`GET /api/auth/me` → `bestScores`)
        val mergedScores = GlobalLeaderboardManager.collectLocalBestScores(context).toMutableMap()
        if (auth.isLoggedIn && auth.token.isNotBlank()) {
            runCatching {
                val meRes = MessengerClient(OnlineServerConfig.DEFAULT_SERVER_ADDRESS)
                    .getJson("/api/auth/me", auth.token)
                val serverScores = meRes.json?.optJSONObject("bestScores")
                if (serverScores != null) {
                    val keys = serverScores.keys()
                    while (keys.hasNext()) {
                        val gameId = keys.next()
                        val sc = serverScores.optInt(gameId, 0)
                        if (sc > (mergedScores[gameId] ?: 0)) {
                            mergedScores[gameId] = sc
                        }
                    }
                }
            }
        }

        val topRecords = mergedScores.entries
            .filter { it.value > 0 }
            .sortedByDescending { it.value }
            .mapNotNull { (gameId, score) ->
                val game = LeaderboardGame.fromId(gameId) ?: return@mapNotNull null
                Triple(game.title, score, game.unit)
            }
            .take(3)

        return MusicPassportData(
            username = username,
            avatarUrl = msgProfile?.avatarUrl.orEmpty(),
            avatarColorHex = msgProfile?.avatarColor ?: "#E63956",
            equippedTitleName = equippedTitle?.name.orEmpty(),
            equippedTitleColorInt = equippedTitle?.primaryColor?.toArgb() ?: appTheme.previewAccentFor(amoledBlack, vividTheme).toArgb(),
            appTheme = appTheme,
            amoledBlack = amoledBlack,
            vividTheme = vividTheme,
            listeningStats = listeningStats,
            ownedFiveStarCards = owned5,
            totalFiveStarCount = all5.size.coerceAtLeast(6),
            topArcadeRecords = topRecords
        )
    }

    fun renderPngBitmap(context: Context, data: MusicPassportData): Bitmap {
        val bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val isLight = data.appTheme.isLight && !data.amoledBlack
        val isGlitch = data.appTheme == AppTheme.GLITCH
        val accentColor = data.appTheme.previewAccentFor(data.amoledBlack, data.vividTheme).toArgb()
        val bgTop = when {
            data.amoledBlack -> AndroidColor.parseColor("#040406")
            isGlitch -> AndroidColor.parseColor("#050508")
            isLight -> data.appTheme.previewBg.toArgb()
            else -> data.appTheme.previewBg.toArgb()
        }
        val bgBottom = when {
            data.amoledBlack -> AndroidColor.parseColor("#000000")
            isLight -> AndroidColor.parseColor("#ECEAE4")
            else -> darkenColor(bgTop, 0.58f)
        }
        val cardFill = if (isLight) AndroidColor.argb(230, 255, 255, 255) else AndroidColor.argb(185, 22, 24, 32)
        val cardStroke = if (isLight) withAlpha(accentColor, 85) else withAlpha(accentColor, 115)
        val textPrimary = if (isLight) AndroidColor.parseColor("#18181B") else AndroidColor.parseColor("#F5F7FA")
        val textMuted = if (isLight) AndroidColor.parseColor("#52525B") else AndroidColor.parseColor("#A1A8B8")

        // 1. Фон + мягкое радиальное свечение темы
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, HEIGHT.toFloat(), bgTop, bgBottom, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bgPaint)

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                WIDTH * 0.22f, 180f, 760f,
                withAlpha(if (isGlitch) 0xFF00F2EA.toInt() else accentColor, if (isLight) 48 else 72),
                AndroidColor.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), glowPaint)

        if (isGlitch) {
            val glowMagenta = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    WIDTH * 0.85f, HEIGHT * 0.82f, 620f,
                    withAlpha(0xFFFF0050.toInt(), 64),
                    AndroidColor.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), glowMagenta)
        }

        // Внешняя рамка карточки
        val frameRect = RectF(26f, 26f, WIDTH - 26f, HEIGHT - 26f)
        if (isGlitch) {
            val cyanStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f
                color = withAlpha(0xFF00F2EA.toInt(), 160)
            }
            val magStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f
                color = withAlpha(0xFFFF0050.toInt(), 160)
            }
            canvas.drawRoundRect(RectF(frameRect.left - 3f, frameRect.top - 2f, frameRect.right - 3f, frameRect.bottom - 2f), 42f, 42f, cyanStroke)
            canvas.drawRoundRect(RectF(frameRect.left + 3f, frameRect.top + 2f, frameRect.right + 3f, frameRect.bottom + 2f), 42f, 42f, magStroke)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = cardStroke
        }
        canvas.drawRoundRect(frameRect, 42f, 42f, borderPaint)

        // 2. Шапка: аватар + ник + титул + бейдж темы
        val avatarRect = RectF(64f, 76f, 224f, 236f)
        val avatarBmp = loadUserAvatarBitmap(context, data.avatarUrl)
        drawCircularAvatar(canvas, avatarRect, avatarBmp, data.username, accentColor)

        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isGlitch) 0xFF00F2EA.toInt() else accentColor
            textSize = 23f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        canvas.drawText("BAKA BACKER • ПАСПОРТ МЕЛОМАНА", 254f, 114f, tagPaint)

        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 54f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cleanName = ellipsizeText(data.username, namePaint, WIDTH - 320f)
        if (isGlitch) {
            val gp1 = Paint(namePaint).apply { color = withAlpha(0xFF00F2EA.toInt(), 190) }
            val gp2 = Paint(namePaint).apply { color = withAlpha(0xFFFF0050.toInt(), 190) }
            canvas.drawText(cleanName, 251f, 178f, gp1)
            canvas.drawText(cleanName, 257f, 178f, gp2)
        }
        canvas.drawText(cleanName, 254f, 178f, namePaint)

        // Титул или название активной темы
        val badgeLabel = if (data.equippedTitleName.isNotBlank()) "★ ${data.equippedTitleName}" else "Тема: ${data.appTheme.title}"
        val badgeColor = if (data.equippedTitleName.isNotBlank()) data.equippedTitleColorInt else accentColor
        drawPill(canvas, 254f, 196f, badgeLabel, badgeColor, textPrimary, isLight)

        // 3. Блок «Музыкальная статистика» (Топ-артист + Часы прослушивания)
        val statsRect = RectF(60f, 276f, WIDTH - 60f, 560f)
        drawGlassCard(canvas, statsRect, 30f, cardFill, cardStroke)

        val secLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textMuted
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.06f
        }
        canvas.drawText("ТОП-АРТИСТ И ПРОСЛУШИВАНИЯ", statsRect.left + 32f, statsRect.top + 46f, secLabelPaint)

        // Обложка топ-артиста
        val artBox = RectF(statsRect.left + 32f, statsRect.top + 68f, statsRect.left + 156f, statsRect.top + 192f)
        val topArtistBmp = data.listeningStats.topArtist?.coverUri?.let { decodeScaledBitmap(context, it, 240) }
        drawRoundedBitmapOrPlaceholder(canvas, artBox, 24f, topArtistBmp, accentColor, "♪")

        val artistName = data.listeningStats.topArtist?.name?.takeIf { it.isNotBlank() } ?: "Пока собираем статистику"
        val artistPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 40f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(
            ellipsizeText(artistName, artistPaint, statsRect.right - artBox.right - 54f),
            artBox.right + 26f,
            artBox.top + 56f,
            artistPaint
        )
        val playsCount = data.listeningStats.topArtist?.plays ?: 0
        val subArtistPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = 25f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val playsText = if (playsCount > 0) "$playsCount прослушиваний в топе" else "Послушай любимые треки в BakaBacker"
        canvas.drawText(playsText, artBox.right + 26f, artBox.top + 98f, subArtistPaint)

        // 3 нижних показателя (Часы / Треки / Артисты)
        val totalMs = data.listeningStats.totalListenedMs
        val hoursLabel = formatListeningTime(totalMs)
        val statItems = listOf(
            hoursLabel to "Прослушано",
            "${data.listeningStats.uniqueTracks}" to "Треков",
            "${data.listeningStats.uniqueArtists}" to "Артистов"
        )
        val miniW = (statsRect.width() - 64f - 28f) / 3f
        val miniTop = statsRect.bottom - 78f
        statItems.forEachIndexed { idx, (value, caption) ->
            val left = statsRect.left + 32f + idx * (miniW + 14f)
            val r = RectF(left, miniTop, left + miniW, statsRect.bottom - 18f)
            val mp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isLight) AndroidColor.argb(18, 0, 0, 0) else AndroidColor.argb(46, 255, 255, 255)
            }
            canvas.drawRoundRect(r, 16f, 16f, mp)
            val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textPrimary
                textSize = 27f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textMuted
                textSize = 18f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(value, r.centerX(), r.top + 31f, valPaint)
            canvas.drawText(caption, r.centerX(), r.bottom - 10f, capPaint)
        }

        // 4. Блок «Витрина выбитых 5★ карт»
        val gachaRect = RectF(60f, 588f, WIDTH - 60f, 944f)
        drawGlassCard(canvas, gachaRect, 30f, cardFill, cardStroke)

        canvas.drawText("ВИТРИНА 5★ КАРТ", gachaRect.left + 32f, gachaRect.top + 48f, secLabelPaint)
        val countBadgeText = "${data.ownedFiveStarCards.size} / ${data.totalFiveStarCount}"
        val countPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#FFD700")
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("★★★★★  $countBadgeText", gachaRect.right - 32f, gachaRect.top + 48f, countPaint)

        val slots = 6
        val slotGap = 14f
        val innerW = gachaRect.width() - 64f
        val slotW = (innerW - slotGap * (slots - 1)) / slots
        val slotTop = gachaRect.top + 72f
        val slotBottom = gachaRect.bottom - 26f
        val displayedCards = data.ownedFiveStarCards.take(slots)

        for (i in 0 until slots) {
            val left = gachaRect.left + 32f + i * (slotW + slotGap)
            val sr = RectF(left, slotTop, left + slotW, slotBottom)
            val item = displayedCards.getOrNull(i)
            if (item != null) {
                val resId = resolveCardDrawableId(context, item)
                val cardBmp = if (resId != 0) runCatching { BitmapFactory.decodeResource(context.resources, resId) }.getOrNull() else null
                drawRoundedBitmapOrPlaceholder(canvas, sr, 18f, cardBmp, item.primaryColor.toArgb(), "★")

                // Градиент снизу под название карты
                val scrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, sr.bottom - 76f, 0f, sr.bottom,
                        AndroidColor.TRANSPARENT, AndroidColor.argb(215, 0, 0, 0),
                        Shader.TileMode.CLAMP
                    )
                }
                val clipPath = Path().apply { addRoundRect(sr, 18f, 18f, Path.Direction.CW) }
                canvas.save()
                canvas.clipPath(clipPath)
                canvas.drawRect(sr.left, sr.bottom - 76f, sr.right, sr.bottom, scrim)
                canvas.restore()

                val goldBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 3.2f
                    color = AndroidColor.parseColor("#FFD700")
                }
                canvas.drawRoundRect(sr, 18f, 18f, goldBorder)

                val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = AndroidColor.parseColor("#FFD700")
                    textSize = 15f
                    textAlign = Paint.Align.CENTER
                    setShadowLayer(4f, 0f, 1f, AndroidColor.BLACK)
                }
                canvas.drawText("★★★★★", sr.centerX(), sr.top + 22f, starPaint)

                val cNamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = AndroidColor.WHITE
                    textSize = 16.5f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText(ellipsizeText(item.name, cNamePaint, sr.width() - 12f), sr.centerX(), sr.bottom - 14f, cNamePaint)
            } else {
                val emptyFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (isLight) AndroidColor.argb(14, 0, 0, 0) else AndroidColor.argb(28, 255, 255, 255)
                }
                val dashedStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                    color = withAlpha(textMuted, 110)
                    pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
                }
                canvas.drawRoundRect(sr, 18f, 18f, emptyFill)
                canvas.drawRoundRect(sr, 18f, 18f, dashedStroke)
                val qPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(textMuted, 140)
                    textSize = 40f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText("?", sr.centerX(), sr.centerY() + 14f, qPaint)
            }
        }

        // 5. Блок «Рекорды в аркаде» (Топ-3)
        val arcadeRect = RectF(60f, 972f, WIDTH - 60f, 1214f)
        drawGlassCard(canvas, arcadeRect, 30f, cardFill, cardStroke)
        canvas.drawText("РЕКОРДЫ В АРКАДЕ", arcadeRect.left + 32f, arcadeRect.top + 48f, secLabelPaint)

        val numFmt = NumberFormat.getIntegerInstance(Locale.forLanguageTag("ru"))
        val medalColors = listOf(
            AndroidColor.parseColor("#FFD700"),
            AndroidColor.parseColor("#C7D2E0"),
            AndroidColor.parseColor("#E09155")
        )
        val recGap = 16f
        val recW = (arcadeRect.width() - 64f - recGap * 2f) / 3f
        val recTop = arcadeRect.top + 72f
        val recBottom = arcadeRect.bottom - 26f

        for (i in 0 until 3) {
            val left = arcadeRect.left + 32f + i * (recW + recGap)
            val rr = RectF(left, recTop, left + recW, recBottom)
            val recFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isLight) AndroidColor.argb(18, 0, 0, 0) else AndroidColor.argb(40, 255, 255, 255)
            }
            canvas.drawRoundRect(rr, 20f, 20f, recFill)
            val rec = data.topArcadeRecords.getOrNull(i)
            if (rec != null) {
                val mStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.4f
                    color = withAlpha(medalColors[i], 145)
                }
                canvas.drawRoundRect(rr, 20f, 20f, mStroke)

                val rankPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = medalColors[i]
                    textSize = 21f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                canvas.drawText("#${i + 1}", rr.left + 18f, rr.top + 34f, rankPaint)

                val gPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = textMuted
                    textSize = 21f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                canvas.drawText(ellipsizeText(rec.first, gPaint, rr.width() - 36f), rr.left + 18f, rr.top + 68f, gPaint)

                val sPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = textPrimary
                    textSize = 34f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val scoreStr = "${numFmt.format(rec.second)} ${rec.third}"
                canvas.drawText(ellipsizeText(scoreStr, sPaint, rr.width() - 36f), rr.left + 18f, rr.bottom - 24f, sPaint)
            } else {
                val emptyP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(textMuted, 140)
                    textSize = 21f
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText("Нет рекорда", rr.centerX(), rr.centerY() + 7f, emptyP)
            }
        }

        // 6. Нижний колонтитул с брендингом @BakaBacker0401
        val tgPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(accentColor, if (isLight) 36 else 52)
        }
        val tgRect = RectF(60f, 1244f, 442f, 1304f)
        canvas.drawRoundRect(tgRect, 30f, 30f, tgPillPaint)
        val tgTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isGlitch) 0xFF00F2EA.toInt() else accentColor
            textSize = 27f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("t.me / @BakaBacker0401", tgRect.left + 26f, tgRect.top + 40f, tgTextPaint)

        val verPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textMuted
            textSize = 23f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("BakaBacker v2.6 • ${data.appTheme.title}", WIDTH - 60f, 1284f, verPaint)

        return bmp
    }

    fun saveToSharedCacheFile(context: Context, bitmap: Bitmap): File {
        val dir = File(context.applicationContext.cacheDir, "shared").apply { if (!exists()) mkdirs() }
        val file = File(dir, "baka_passport.png")
        FileOutputStream(file).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        return file
    }

    fun saveToGallery(context: Context, bitmap: Bitmap): Boolean = runCatching {
        val filename = "BakaBacker_Passport_${System.currentTimeMillis()}.png"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/BakaBacker")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "BakaBacker")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, filename)
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            true
        }
    }.getOrDefault(false)

    private fun loadUserAvatarBitmap(context: Context, avatarUrl: String): Bitmap? {
        LocalUserAvatarStore.loadBitmap(context)?.let { return it }
        if (avatarUrl.isNotBlank()) {
            val full = MessengerCodec.resolveMediaUrl(OnlineServerConfig.DEFAULT_SERVER_ADDRESS, avatarUrl)
            decodeScaledBitmap(context, Uri.parse(full), 256)?.let { return it }
        }
        return null
    }

    private fun resolveCardDrawableId(context: Context, item: GachaItem): Int {
        for (resName in item.artResNames) {
            val id = context.resources.getIdentifier(resName, "drawable", context.packageName)
            if (id != 0) return id
        }
        return 0
    }

    private fun drawGlassCard(canvas: Canvas, rect: RectF, radius: Float, fillColor: Int, strokeColor: Int) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.2f
            color = strokeColor
        }
        canvas.drawRoundRect(rect, radius, radius, fill)
        canvas.drawRoundRect(rect, radius, radius, stroke)
    }

    private fun drawCircularAvatar(
        canvas: Canvas,
        rect: RectF,
        bmp: Bitmap?,
        username: String,
        accentColor: Int
    ) {
        val path = Path().apply { addOval(rect, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(path)
        if (bmp != null) {
            drawBitmapCenterCrop(canvas, bmp, rect)
        } else {
            val grad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    rect.left, rect.top, rect.right, rect.bottom,
                    accentColor, darkenColor(accentColor, 0.55f), Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(rect, grad)
            val init = username.trim().take(2).uppercase().ifBlank { "BB" }
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.WHITE
                textSize = 54f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(init, rect.centerX(), rect.centerY() + 18f, tp)
        }
        canvas.restore()

        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            color = accentColor
        }
        canvas.drawOval(rect, ring)
    }

    private fun drawRoundedBitmapOrPlaceholder(
        canvas: Canvas,
        rect: RectF,
        radius: Float,
        bmp: Bitmap?,
        accentColor: Int,
        fallbackGlyph: String
    ) {
        val path = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(path)
        if (bmp != null) {
            drawBitmapCenterCrop(canvas, bmp, rect)
        } else {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    rect.left, rect.top, rect.right, rect.bottom,
                    withAlpha(accentColor, 180), darkenColor(accentColor, 0.45f), Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(rect, p)
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.WHITE
                textSize = rect.width() * 0.38f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(fallbackGlyph, rect.centerX(), rect.centerY() + tp.textSize * 0.34f, tp)
        }
        canvas.restore()
    }

    private fun drawBitmapCenterCrop(canvas: Canvas, bmp: Bitmap, dst: RectF) {
        val bw = bmp.width.toFloat().coerceAtLeast(1f)
        val bh = bmp.height.toFloat().coerceAtLeast(1f)
        val dstRatio = dst.width() / dst.height()
        val srcRatio = bw / bh
        val srcRect = if (srcRatio > dstRatio) {
            val cropW = bh * dstRatio
            val left = ((bw - cropW) * 0.5f).roundToInt()
            Rect(left, 0, (left + cropW).roundToInt(), bmp.height)
        } else {
            val cropH = bw / dstRatio
            val top = ((bh - cropH) * 0.5f).roundToInt()
            Rect(0, top, bmp.width, (top + cropH).roundToInt())
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(bmp, srcRect, dst, paint)
    }

    private fun drawPill(
        canvas: Canvas,
        left: Float,
        top: Float,
        text: String,
        colorInt: Int,
        textPrimary: Int,
        isLight: Boolean
    ) {
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLight) textPrimary else colorInt
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val w = tp.measureText(text).coerceAtMost(WIDTH - left - 70f)
        val r = RectF(left, top, left + w + 36f, top + 44f)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(colorInt, if (isLight) 42 else 55) }
        val st = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = withAlpha(colorInt, 140)
        }
        canvas.drawRoundRect(r, 22f, 22f, bg)
        canvas.drawRoundRect(r, 22f, 22f, st)
        canvas.drawText(ellipsizeText(text, tp, w), left + 18f, top + 30f, tp)
    }

    private fun ellipsizeText(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end.coerceAtLeast(1)) + "…"
    }

    private fun formatListeningTime(ms: Long): String {
        val totalMin = (ms / 60_000L).coerceAtLeast(0L)
        return when {
            totalMin < 60L -> "$totalMin мин"
            else -> String.format(Locale.US, "%.1f ч", totalMin / 60.0)
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        AndroidColor.argb(alpha.coerceIn(0, 255), AndroidColor.red(color), AndroidColor.green(color), AndroidColor.blue(color))

    private fun darkenColor(color: Int, factor: Float): Int =
        AndroidColor.rgb(
            (AndroidColor.red(color) * factor).roundToInt().coerceIn(0, 255),
            (AndroidColor.green(color) * factor).roundToInt().coerceIn(0, 255),
            (AndroidColor.blue(color) * factor).roundToInt().coerceIn(0, 255)
        )
}

/**
 * Диалог предпросмотра «Паспорта меломана» с 3 кнопками:
 * «Поделиться» (Telegram и др.), «В галерею» и «В Общий чат BakaBacker».
 */
@Composable
fun MusicPassportDialog(
    tracks: List<AudioTrack>,
    gachaState: GachaState,
    appTheme: AppTheme,
    amoledBlack: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vividTheme = LocalIsVividTheme.current
    val avatarVersion = LocalUserAvatarStore.version

    var generatedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewImage by remember { mutableStateOf<ImageBitmap?>(null) }
    var isWorking by remember { mutableStateOf(true) }
    var isSendingToChat by remember { mutableStateOf(false) }

    LaunchedEffect(tracks.size, gachaState.ownedItemIds, appTheme, amoledBlack, vividTheme, avatarVersion) {
        isWorking = true
        val bmp = withContext(Dispatchers.IO) {
            val data = MusicPassportRenderer.collectData(context, tracks, gachaState, appTheme, amoledBlack, vividTheme)
            MusicPassportRenderer.renderPngBitmap(context, data)
        }
        generatedBitmap = bmp
        previewImage = bmp.asImageBitmap()
        isWorking = false
    }

    AdaptiveFullScreenDialog(onDismissRequest = onDismiss) {
        // «Визитка» 4:5 не растягивается на весь планшет: ограничена по ширине и вписывается по высоте
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val passportWidth = minOf(LocalAdaptiveLayout.current.sheetMaxWidth, (maxHeight - 96.dp) * 4f / 5f)
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .widthIn(max = passportWidth)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Badge, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Паспорт меломана", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(
                            "Поделись карточкой в @BakaBacker0401",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть")
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(4f / 5f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (isWorking || previewImage == null) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(30.dp), strokeWidth = 3.dp)
                            Text("Генерация PNG-визитки...", fontSize = 12.5.sp)
                        }
                    } else {
                        Image(
                            bitmap = previewImage!!,
                            contentDescription = "Паспорт меломана",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Кнопки: Поделиться + В галерею
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val bmp = generatedBitmap ?: return@Button
                            scope.launch {
                                val uri = withContext(Dispatchers.IO) {
                                    val file = MusicPassportRenderer.saveToSharedCacheFile(context, bmp)
                                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                }
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "image/png"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    putExtra(Intent.EXTRA_TEXT, "Мой паспорт меломана BakaBacker! @BakaBacker0401")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(intent, "Поделиться паспортом"))
                                }
                            }
                        },
                        enabled = !isWorking && generatedBitmap != null,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(vertical = 10.dp, horizontal = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Share, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Поделиться", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }

                    FilledTonalButton(
                        onClick = {
                            val bmp = generatedBitmap ?: return@FilledTonalButton
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) {
                                    MusicPassportRenderer.saveToGallery(context, bmp)
                                }
                                Toast.makeText(
                                    context,
                                    if (ok) "Сохранено в Галерею (Pictures/BakaBacker)" else "Не удалось сохранить PNG",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        enabled = !isWorking && generatedBitmap != null,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(vertical = 10.dp, horizontal = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("В галерею", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }

                // Кнопка: Отправить в Общий чат BakaBacker
                OutlinedButton(
                    onClick = {
                        val bmp = generatedBitmap ?: return@OutlinedButton
                        val auth = GlobalLeaderboardManager.authState
                        if (!auth.isLoggedIn) {
                            Toast.makeText(context, "Войдите в аккаунт, чтобы отправить в Общий чат", Toast.LENGTH_SHORT).show()
                            return@OutlinedButton
                        }
                        isSendingToChat = true
                        scope.launch {
                            val file = withContext(Dispatchers.IO) {
                                MusicPassportRenderer.saveToSharedCacheFile(context, bmp)
                            }
                            MessengerViewModel.ensureStarted(context)
                            val globalChatId = MessengerViewModel.state.value.chats
                                .firstOrNull { it.type == MessengerChatType.GLOBAL }?.id ?: 1
                            MessengerViewModel.sendPhotoFromUri(
                                chatId = globalChatId,
                                uri = Uri.fromFile(file),
                                caption = "Мой паспорт меломана 🎧"
                            )
                            isSendingToChat = false
                            Toast.makeText(context, "Отправлено в Общий чат BakaBacker!", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }
                    },
                    enabled = !isWorking && !isSendingToChat && generatedBitmap != null,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Forum, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (isSendingToChat) "Отправка..." else "В Общий чат BakaBacker",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp
                    )
                }
            }
        }
    }
    }
}
