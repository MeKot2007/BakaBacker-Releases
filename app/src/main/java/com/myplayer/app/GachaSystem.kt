package com.myplayer.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FilterFrames
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

// ==================== Константы и модели гача-системы ====================

private const val GACHA_PREFS = "baka_backer_gacha_prefs"
private const val KEY_GACHA_STATE_JSON = "gacha_state_v1"

const val GACHA_SINGLE_COST = 100
const val GACHA_MULTI_COST = 900
const val GACHA_PITY_4_HARD = 10
const val GACHA_PITY_5_SOFT = 30
const val GACHA_PITY_5_HARD = 40

val GachaGoldCoinColor = Color(0xFFFFC107)
private val GachaGoldCoinLight = Color(0xFFFFF176)
private val GachaGoldCoinRim = Color(0xFFB45309)

enum class GachaRarity(
    val stars: Int,
    val title: String,
    val color: Color,
    val duplicateShards: Int,
    val shopShardPrice: Int
) {
    RARE_3(3, "Обычный", Color(0xFF38BDF8), duplicateShards = 15, shopShardPrice = 60),
    EPIC_4(4, "Эпический", Color(0xFFC084FC), duplicateShards = 50, shopShardPrice = 200),
    LEGENDARY_5(5, "Легендарный", Color(0xFFFFD700), duplicateShards = 200, shopShardPrice = 600)
}

enum class GachaCategory(val title: String, val pluralTitle: String) {
    TITLE("Титул", "Титулы"),
    BADGE("Значок", "Значки"),
    FRAME("Рамка", "Рамки"),
    PLAYER_EFFECT("Эффект", "Эффекты"),
    CARD("5★ Карта", "5★ Карты")
}

data class GachaItem(
    val id: String,
    val name: String,
    val subtitle: String,
    val rarity: GachaRarity,
    val category: GachaCategory,
    val icon: ImageVector,
    val primaryColor: Color,
    val secondaryColor: Color,
    val artResNames: List<String> = emptyList(),
    val unlocksTheme: AppTheme? = null
)

data class GachaDailyQuest(
    val id: String,
    val title: String,
    val description: String,
    val target: Int,
    val rewardCrystals: Int
)

data class GachaHistoryEntry(
    val itemId: String,
    val rarity: GachaRarity,
    val timestampMs: Long,
    val wasNew: Boolean
)

data class GachaPullResult(
    val item: GachaItem,
    val isNew: Boolean,
    val shardsAwarded: Int
)

data class GachaState(
    val crystals: Int = 300,
    val shards: Int = 0,
    val totalPulls: Int = 0,
    val pity4: Int = 0,
    val pity5: Int = 0,
    val ownedItemIds: Set<String> = emptySet(),
    val equippedTitleId: String? = null,
    val equippedBadgeId: String? = null,
    val equippedFrameId: String? = null,
    val equippedEffectId: String? = null,
    val equippedAuraCardId: String? = null,
    val checkInStreak: Int = 0,
    val lastCheckInDate: String = "",
    val questDate: String = "",
    val dailyTracksListened: Int = 0,
    val dailyGamesPlayed: Int = 0,
    val claimedQuestIds: Set<String> = emptySet(),
    val bossVictoryRewardClaimed: Boolean = false,
    val history: List<GachaHistoryEntry> = emptyList()
) {
    val canClaimDailyCheckIn: Boolean
        get() = lastCheckInDate != todayDateKey()

    fun questProgress(questId: String): Int = when (questId) {
        "q_tracks_3", "q_tracks_8" -> dailyTracksListened
        "q_game_1" -> dailyGamesPlayed
        else -> 0
    }

    val unclaimedRewardsCount: Int
        get() {
            val daily = if (canClaimDailyCheckIn) 1 else 0
            val quests = GachaCatalog.DAILY_QUESTS.count { q ->
                q.id !in claimedQuestIds && questProgress(q.id) >= q.target
            }
            return daily + quests
        }

    fun isEquipped(item: GachaItem): Boolean = when (item.category) {
        GachaCategory.TITLE -> equippedTitleId == item.id
        GachaCategory.BADGE -> equippedBadgeId == item.id
        GachaCategory.FRAME -> equippedFrameId == item.id
        GachaCategory.PLAYER_EFFECT -> equippedEffectId == item.id
        GachaCategory.CARD -> equippedAuraCardId == item.id
    }
}

object GachaCatalog {
    val ITEMS: List<GachaItem> = listOf(
        // 5★ Легендарные коллекционные карты — открывают глобальные темы плеера (6 шт.)
        GachaItem(
            id = "card_digital_diva",
            name = "Цифровая Дива",
            subtitle = "Глобальная тема Hatsune Miku • бирюзовый неон",
            rarity = GachaRarity.LEGENDARY_5,
            category = GachaCategory.CARD,
            icon = Icons.Rounded.MusicNote,
            primaryColor = Color(0xFF3CE6C8),
            secondaryColor = Color(0xFFFF8FAB),
            artResNames = listOf("card_digital_diva"),
            unlocksTheme = AppTheme.MIKU
        ),
        GachaItem(
            id = "card_crimson_chimera",
            name = "Алая Химера",
            subtitle = "Глобальная тема Kasane Teto • алый акцент",
            rarity = GachaRarity.LEGENDARY_5,
            category = GachaCategory.CARD,
            icon = Icons.Rounded.LocalFireDepartment,
            primaryColor = Color(0xFFE63956),
            secondaryColor = Color(0xFFFF758F),
            artResNames = listOf("card_crimson_chimera", "kieed23232"),
            unlocksTheme = AppTheme.TETO
        ),
        GachaItem(
            id = "card_cyber_rei",
            name = "Кибер-Рей",
            subtitle = "Глобальная тема Adachi Rei • оранжевый неон",
            rarity = GachaRarity.LEGENDARY_5,
            category = GachaCategory.CARD,
            icon = Icons.Rounded.Bolt,
            primaryColor = Color(0xFFFF6D00),
            secondaryColor = Color(0xFFC8E090),
            artResNames = listOf("card_cyber_rei"),
            unlocksTheme = AppTheme.REI
        ),
        GachaItem(
            id = "card_wave_keeper",
            name = "Изумрудная Звезда",
            subtitle = "Глобальная тема GUMI • изумрудно-лаймовая",
            rarity = GachaRarity.LEGENDARY_5,
            category = GachaCategory.CARD,
            icon = Icons.Rounded.Star,
            primaryColor = Color(0xFF22C55E),
            secondaryColor = Color(0xFFA3E635),
            artResNames = listOf("card_emerald_star", "card_wave_keeper"),
            unlocksTheme = AppTheme.GUMI
        ),
        GachaItem(
            id = "card_light_lord",
            name = "Владыка Света",
            subtitle = "Глобальная тема Akita Neru • золотой обсидиан",
            rarity = GachaRarity.LEGENDARY_5,
            category = GachaCategory.CARD,
            icon = Icons.Rounded.AutoAwesome,
            primaryColor = Color(0xFFFFD700),
            secondaryColor = Color(0xFFFF9F1C),
            artResNames = listOf("card_light_lord"),
            unlocksTheme = AppTheme.NERU
        ),
        GachaItem(
            id = "card_echo_defoko",
            name = "Эхо Дефоко",
            subtitle = "Глобальная тема Uta Utane • фиолетовый неон",
            rarity = GachaRarity.LEGENDARY_5,
            category = GachaCategory.CARD,
            icon = Icons.Rounded.GraphicEq,
            primaryColor = Color(0xFF9333EA),
            secondaryColor = Color(0xFFC084FC),
            artResNames = listOf("card_echo_defoko"),
            unlocksTheme = AppTheme.UTA
        )
    )

    private val itemsById: Map<String, GachaItem> = ITEMS.associateBy { it.id }

    val ITEMS_5: List<GachaItem> = ITEMS.filter { it.rarity == GachaRarity.LEGENDARY_5 }
    val ITEMS_4: List<GachaItem> = ITEMS.filter { it.rarity == GachaRarity.EPIC_4 }
    val ITEMS_3: List<GachaItem> = ITEMS.filter { it.rarity == GachaRarity.RARE_3 }

    val DAILY_QUESTS: List<GachaDailyQuest> = listOf(
        GachaDailyQuest("q_tracks_3", "Музыкальная разминка", "Дослушай 3 трека", target = 3, rewardCrystals = 60),
        GachaDailyQuest("q_tracks_8", "Меломан дня", "Дослушай 8 треков", target = 8, rewardCrystals = 90),
        GachaDailyQuest("q_game_1", "Игровой перерыв", "Запусти любую мини-игру", target = 1, rewardCrystals = 80)
    )

    fun find(id: String?): GachaItem? = if (id.isNullOrBlank()) null else itemsById[id]
}

fun gachaBadgeIcon(badgeId: String?): ImageVector =
    GachaCatalog.find(badgeId)?.icon ?: Icons.Rounded.MusicNote

private fun todayDateKey(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

private fun yesterdayDateKey(): String {
    val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
}

private fun formatGachaCount(value: Int): String =
    String.format(Locale.US, "%,d", value).replace(',', '\u00A0')

@SuppressLint("DiscouragedApi")
private fun resolveGachaArtResId(context: Context, item: GachaItem): Int {
    for (resName in item.artResNames) {
        val id = context.resources.getIdentifier(resName, "drawable", context.packageName)
        if (id != 0) return id
    }
    return 0
}

@Composable
private fun GachaItemArtImage(
    resId: Int,
    contentDescription: String?,
    decodeSizePx: Int = 512,
    colorFilter: ColorFilter? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val request = remember(resId, decodeSizePx) {
        ImageRequest.Builder(context)
            .data(resId)
            .size(decodeSizePx)
            .allowHardware(true)
            .crossfade(false)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        alignment = Alignment.TopCenter,
        filterQuality = FilterQuality.High,
        colorFilter = colorFilter,
        modifier = modifier
    )
}

private object CoinTextureCache {
    @Volatile
    private var loaded: Boolean = false

    @Volatile
    private var cachedBitmap: ImageBitmap? = null

    @SuppressLint("DiscouragedApi")
    fun getOrLoad(context: Context): ImageBitmap? {
        if (loaded) return cachedBitmap
        synchronized(this) {
            if (loaded) return cachedBitmap
            val appCtx = context.applicationContext
            val candidates = listOf("coin_texture", "cointexture", "coin_icon", "coin")
            var resId = 0
            for (name in candidates) {
                val id = appCtx.resources.getIdentifier(name, "drawable", appCtx.packageName)
                if (id != 0) {
                    resId = id
                    break
                }
            }
            if (resId != 0) {
                cachedBitmap = runCatching {
                    val opts = BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    val decoded = BitmapFactory.decodeResource(appCtx.resources, resId, opts)
                        ?: return@runCatching null
                    extractSingleCoinBitmap(decoded).asImageBitmap()
                }.getOrNull()
            }
            loaded = true
            return cachedBitmap
        }
    }

    /**
     * Поддерживает как одиночную иконку монеты, так и парную текстуру (две стороны рядом, как CoinTexture.webp):
     * автоматически вырезает левую сторону монеты по контуру без белых полей.
     */
    private fun extractSingleCoinBitmap(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= 2 || h <= 2) return src

        val scanRight = if (w > (h * 1.35f).toInt()) w / 2 else w
        var minX = scanRight
        var maxX = 0
        var minY = h
        var maxY = 0

        for (y in 0 until h) {
            for (x in 0 until scanRight) {
                val px = src.getPixel(x, y)
                val a = (px ushr 24) and 0xFF
                if (a < 24) continue
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                if (!(r > 240 && g > 240 && b > 240)) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        val cropX: Int
        val cropY: Int
        val cropSize: Int
        if (maxX > minX && maxY > minY) {
            val bw = maxX - minX + 1
            val bh = maxY - minY + 1
            val side = minOf(bw, bh).coerceAtLeast(1)
            val cx = (minX + maxX) / 2
            val cy = (minY + maxY) / 2
            cropSize = side.coerceAtMost(minOf(scanRight, h))
            cropX = (cx - cropSize / 2).coerceIn(0, (scanRight - cropSize).coerceAtLeast(0))
            cropY = (cy - cropSize / 2).coerceIn(0, (h - cropSize).coerceAtLeast(0))
        } else {
            cropSize = minOf(scanRight, h).coerceAtLeast(1)
            cropX = ((scanRight - cropSize) / 2).coerceAtLeast(0)
            cropY = ((h - cropSize) / 2).coerceAtLeast(0)
        }

        return Bitmap.createBitmap(src, cropX, cropY, cropSize, cropSize)
    }
}

@Composable
fun GoldCoinIcon(
    size: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coinBitmap = remember(context) { CoinTextureCache.getOrLoad(context) }
    if (coinBitmap != null) {
        Image(
            bitmap = coinBitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(CircleShape)
        )
        return
    }
    Canvas(modifier = modifier.size(size)) {
        val r = this.size.minDimension * 0.5f
        val c = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(GachaGoldCoinLight, GachaGoldCoinColor, GachaGoldCoinRim),
                center = Offset(c.x - r * 0.25f, c.y - r * 0.25f),
                radius = r * 1.25f
            ),
            radius = r,
            center = c
        )
        drawCircle(
            color = GachaGoldCoinRim,
            radius = r * 0.96f,
            center = c,
            style = Stroke(width = (r * 0.14f).coerceAtLeast(1f))
        )
        drawCircle(
            color = GachaGoldCoinLight.copy(alpha = 0.72f),
            radius = r * 0.70f,
            center = c,
            style = Stroke(width = (r * 0.10f).coerceAtLeast(0.8f))
        )
        val starR = r * 0.34f
        val star = Path().apply {
            moveTo(c.x, c.y - starR)
            lineTo(c.x + starR * 0.35f, c.y - starR * 0.35f)
            lineTo(c.x + starR, c.y)
            lineTo(c.x + starR * 0.35f, c.y + starR * 0.35f)
            lineTo(c.x, c.y + starR)
            lineTo(c.x - starR * 0.35f, c.y + starR * 0.35f)
            lineTo(c.x - starR, c.y)
            lineTo(c.x - starR * 0.35f, c.y - starR * 0.35f)
            close()
        }
        drawPath(star, color = GachaGoldCoinRim.copy(alpha = 0.85f))
    }
}

/**
 * Строит геометрический путь 5-конечной звезды в стиле ар-деко с острыми лучами.
 */
private fun buildArtDecoStarPath(cx: Float, cy: Float, outerR: Float, innerR: Float): Path {
    val path = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) outerR else innerR
        val angleRad = (-90.0 + i * 36.0) * PI / 180.0
        val px = cx + (cos(angleRad) * r).toFloat()
        val py = cy + (sin(angleRad) * r).toFloat()
        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
    }
    path.close()
    return path
}

/**
 * Рисует тонкий 4-конечный звёздный блик (✦) на золотой рамке.
 */
private fun DrawScope.drawFrameSparkle(
    center: Offset,
    radius: Float,
    intensity: Float
) {
    if (intensity <= 0.04f || radius <= 0.5f) return
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFFBE0).copy(alpha = 0.72f * intensity),
                Color(0xFFFFD54F).copy(alpha = 0.30f * intensity),
                Color.Transparent
            ),
            center = center,
            radius = radius * 1.35f
        ),
        radius = radius * 1.35f,
        center = center
    )
    val arm = radius * (0.72f + 0.38f * intensity)
    val waist = (arm * 0.16f).coerceAtLeast(1f)
    val star = Path().apply {
        moveTo(center.x, center.y - arm)
        lineTo(center.x + waist, center.y - waist)
        lineTo(center.x + arm, center.y)
        lineTo(center.x + waist, center.y + waist)
        lineTo(center.x, center.y + arm)
        lineTo(center.x - waist, center.y + waist)
        lineTo(center.x - arm, center.y)
        lineTo(center.x - waist, center.y - waist)
        close()
    }
    drawPath(star, color = Color.White.copy(alpha = 0.95f * intensity))
}

/**
 * Рисует золотую геометрическую рамку в стиле ар-деко прямо по краям 5★-карты:
 * полые угловые квадраты, тройные ступенчатые планки с засечками,
 * внутренний угловой орнамент, встроенный верхний гребень из 5 ар-деко звёзд
 * и анимированный металлический блеск с искрами.
 */
private fun DrawScope.drawArtDeco5StarFrame(
    compact: Boolean = false,
    showTopStars: Boolean = !compact,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    shimmerPhase: Float = 0.5f,
    alpha: Float = 1f
) {
    val w = size.width
    val h = size.height
    if (w <= 4f || h <= 4f) return

    val minDim = minOf(w, h)
    // Рамка идёт вплотную по самым краям карты без внешнего зазора
    val inset = if (compact) 0.5.dp.toPx() else 0.75.dp.toPx()
    val u = if (compact) {
        (minDim * 0.021f).coerceIn(1.35.dp.toPx(), 2.3.dp.toPx())
    } else {
        (minDim * 0.0145f).coerceIn(2.4.dp.toPx(), 4.2.dp.toPx())
    }
    val gap = (u * 0.38f).coerceAtLeast(if (compact) 0.75.dp.toPx() else 1.15.dp.toPx())

    // Бесшовно-цикличный металлический золотой градиент (sin/cos без скачка на стыке 1.0 -> 0.0)
    val phaseNorm = ((shimmerPhase % 1f) + 1f) % 1f
    val orbitAngle = phaseNorm * (2f * PI.toFloat())
    val shiftX = sin(orbitAngle) * w * 0.34f + tiltX * w * 0.44f
    val shiftY = cos(orbitAngle) * h * 0.16f + tiltY * h * 0.44f
    val goldBrush = Brush.linearGradient(
        colorStops = arrayOf(
            0.00f to Color(0xFF946218).copy(alpha = alpha),
            0.22f to Color(0xFFDEAD45).copy(alpha = alpha),
            0.46f to Color(0xFFFFF3B0).copy(alpha = alpha),
            0.66f to Color(0xFFC88F2A).copy(alpha = alpha),
            0.86f to Color(0xFFF7DC84).copy(alpha = alpha),
            1.00f to Color(0xFF946218).copy(alpha = alpha)
        ),
        start = Offset(shiftX, shiftY),
        end = Offset(w + shiftX, h + shiftY)
    )

    // Бесшовный зеркальный блик строго по металлу рамки и звёзд (плавно входит и уходит за пределы карты)
    val tiltShift = tiltX * 0.24f + tiltY * 0.14f
    val glintTravel = -0.35f + phaseNorm * 1.70f + tiltShift
    val glintSin = sin(phaseNorm * PI.toFloat()).coerceIn(0f, 1f)
    val tiltBoost = (hypot(tiltX, tiltY) * 0.45f).coerceIn(0f, 0.45f)
    val glintAlpha = ((glintSin * glintSin * 0.78f) + tiltBoost).coerceIn(0f, 0.96f) * alpha
    val diagLen = w + h
    val bandCenterPx = glintTravel * diagLen
    val bandHalfPx = diagLen * 0.11f
    val glintBrush = Brush.linearGradient(
        colorStops = arrayOf(
            0.00f to Color.Transparent,
            0.35f to Color(0xFFFFF5C2).copy(alpha = glintAlpha * 0.62f),
            0.50f to Color.White.copy(alpha = glintAlpha * 0.95f),
            0.65f to Color(0xFFFFF5C2).copy(alpha = glintAlpha * 0.62f),
            1.00f to Color.Transparent
        ),
        start = Offset(bandCenterPx - bandHalfPx, 0f),
        end = Offset(bandCenterPx + bandHalfPx, h * 0.55f)
    )

    val backingColor = Color(0xCC050408).copy(alpha = alpha * 0.86f)
    val backPad = if (compact) 0.75.dp.toPx() else 1.25.dp.toPx()

    val boxS = u * 2.65f
    val boxT = u * 0.76f
    val t1 = u * 0.90f
    val t2 = u * 0.68f
    val t3 = u * 0.52f
    val lineT = (u * 0.44f).coerceAtLeast(if (compact) 0.9.dp.toPx() else 1.4.dp.toPx())

    val startOffset = boxS + gap
    val spanX = (w * if (showTopStars) 0.245f else 0.32f).coerceAtLeast(startOffset + u * 3.1f)
    val spanY = minOf(h * if (compact) 0.26f else 0.19f, spanX * 0.92f).coerceAtLeast(startOffset + u * 3.1f)

    val hLen2 = (spanX - startOffset).coerceAtLeast(u * 2f)
    val hLen1 = hLen2 * 0.72f
    val hLen3 = hLen2 * 0.46f

    val vLen2 = (spanY - startOffset).coerceAtLeast(u * 2f)
    val vLen1 = vLen2 * 0.72f
    val vLen3 = vLen2 * 0.46f

    // Геометрия верхнего центрального гребня из 5 ар-деко звёзд
    val cx = w * 0.5f
    val starCy = inset + u * 2.05f
    val starSpacing = u * 4.55f
    val starRadii = floatArrayOf(u * 1.55f, u * 1.85f, u * 2.25f, u * 1.85f, u * 1.55f)
    val crestHalfW = starSpacing * 2f + starRadii[0] + u * 1.85f

    // Тёмная кромочная подложка по краю карты, чтобы арт не просвечивал снаружи золотой рамки
    val edgeBackingW = inset + t1 * 0.65f
    drawRect(color = backingColor, topLeft = Offset(0f, 0f), size = Size(w, edgeBackingW))
    drawRect(color = backingColor, topLeft = Offset(0f, h - edgeBackingW), size = Size(w, edgeBackingW))
    drawRect(color = backingColor, topLeft = Offset(0f, 0f), size = Size(edgeBackingW, h))
    drawRect(color = backingColor, topLeft = Offset(w - edgeBackingW, 0f), size = Size(edgeBackingW, h))

    fun drawPass(passType: Int) { // 0 = dark backing, 1 = metallic gold, 2 = specular sheen glint
        val isBacking = passType == 0
        val pad = if (isBacking) backPad else 0f
        val activeBrush = if (passType == 2) glintBrush else goldBrush

        fun drawBar(left: Float, top: Float, width: Float, height: Float) {
            if (width <= 0.3f || height <= 0.3f) return
            if (isBacking) {
                val l = (left - pad).coerceAtLeast(0f)
                val t = (top - pad).coerceAtLeast(0f)
                val r = (left + width + pad).coerceAtMost(w)
                val b = (top + height + pad).coerceAtMost(h)
                drawRect(color = backingColor, topLeft = Offset(l, t), size = Size((r - l).coerceAtLeast(0f), (b - t).coerceAtLeast(0f)))
            } else {
                drawRect(
                    brush = activeBrush,
                    topLeft = Offset(left, top),
                    size = Size(width, height)
                )
            }
        }

        fun drawDiamond(dx: Float, dy: Float, r: Float) {
            val rr = if (isBacking) r + pad * 0.95f else r
            val p = Path().apply {
                moveTo(dx, dy - rr)
                lineTo(dx + rr, dy)
                lineTo(dx, dy + rr)
                lineTo(dx - rr, dy)
                close()
            }
            if (isBacking) drawPath(p, color = backingColor)
            else drawPath(p, brush = activeBrush)
        }

        // Тонкие соединительные грани между углами (верх, низ, лево, право)
        val edgeGap = gap * 1.45f
        val hStart = inset + startOffset + hLen1 + edgeGap
        val hEnd = w - hStart
        val topY = inset + (t1 - lineT) * 0.5f
        val botY = h - inset - t1 + (t1 - lineT) * 0.5f

        if (hEnd > hStart) {
            // Нижняя сплошная грань
            drawBar(hStart, botY, hEnd - hStart, lineT)

            if (showTopStars && (cx - crestHalfW) > (hStart + u * 1.5f)) {
                // Верхняя грань изящно обрамляет центральный гребень с 5 звёздами
                val leftLineEnd = cx - crestHalfW
                val rightLineStart = cx + crestHalfW
                drawBar(hStart, topY, leftLineEnd - hStart, lineT)
                drawBar(rightLineStart, topY, hEnd - rightLineStart, lineT)

                // Геометрические ромбы-завершения верхней линии по бокам от звёзд
                val capR = u * 0.85f
                drawDiamond(leftLineEnd + capR * 0.5f, topY + lineT * 0.5f, capR)
                drawDiamond(rightLineStart - capR * 0.5f, topY + lineT * 0.5f, capR)

                // 5 золотых звёзд ар-деко в центре сверху
                for (i in 0 until 5) {
                    val sxPos = cx + (i - 2) * starSpacing
                    val outerR = starRadii[i]
                    val syPos = starCy + if (i == 2) 0f else if (i == 1 || i == 3) -u * 0.12f else -u * 0.24f
                    val starOuter = if (isBacking) outerR + pad * 1.35f else outerR
                    val starInner = starOuter * 0.37f
                    val starPath = buildArtDecoStarPath(sxPos, syPos, starOuter, starInner)
                    if (isBacking) {
                        drawPath(starPath, color = backingColor)
                    } else {
                        drawPath(starPath, brush = activeBrush)
                        if (passType == 1) {
                            // Тонкая внутренняя грань в стиле ар-деко для объёма звезды
                            val innerStar = buildArtDecoStarPath(sxPos, syPos, outerR * 0.52f, outerR * 0.22f)
                            drawPath(
                                path = innerStar,
                                color = Color(0xFFFFF8D6).copy(alpha = 0.50f * alpha),
                                style = Stroke(width = (u * 0.22f).coerceAtLeast(0.8.dp.toPx()))
                            )
                            drawPath(
                                path = starPath,
                                color = Color(0xFF6B430C).copy(alpha = 0.52f * alpha),
                                style = Stroke(width = (u * 0.16f).coerceAtLeast(0.6.dp.toPx()))
                            )
                        }
                    }
                }
            } else {
                drawBar(hStart, topY, hEnd - hStart, lineT)
            }
        }

        val vStart = inset + startOffset + vLen1 + edgeGap
        val vEnd = h - vStart
        if (vEnd > vStart) {
            val leftX = inset + (t1 - lineT) * 0.5f
            val rightX = w - inset - t1 + (t1 - lineT) * 0.5f
            drawBar(leftX, vStart, lineT, vEnd - vStart)
            drawBar(rightX, vStart, lineT, vEnd - vStart)
        }

        // 4 зеркальных угла ар-деко
        val signs = arrayOf(1f to 1f, -1f to 1f, 1f to -1f, -1f to -1f)
        for ((sx, sy) in signs) {
            val ox = if (sx > 0f) inset else w - inset
            val oy = if (sy > 0f) inset else h - inset

            fun cornerRect(dx: Float, dy: Float, rw: Float, rh: Float) {
                if (rw <= 0.3f || rh <= 0.3f) return
                val l = if (sx > 0f) ox + dx else ox - dx - rw
                val t = if (sy > 0f) oy + dy else oy - dy - rh
                drawBar(l, t, rw, rh)
            }

            // Полый угловой квадрат
            if (isBacking) {
                cornerRect(0f, 0f, boxS, boxS)
            } else {
                cornerRect(0f, 0f, boxS, boxT)
                cornerRect(0f, boxS - boxT, boxS, boxT)
                cornerRect(0f, 0f, boxT, boxS)
                cornerRect(boxS - boxT, 0f, boxT, boxS)
            }

            // Горизонтальные ступенчатые планки (3 яруса с декоративными засечками)
            val h1a = hLen1 * 0.60f
            val h1b = (hLen1 - h1a - gap).coerceAtLeast(0f)
            cornerRect(startOffset, 0f, h1a, t1)
            cornerRect(startOffset + h1a + gap, 0f, h1b, t1)

            val yRow2 = t1 + gap
            val h2a = hLen2 * 0.42f
            val h2b = (hLen2 - h2a - gap).coerceAtLeast(0f)
            cornerRect(startOffset, yRow2, h2a, t2)
            cornerRect(startOffset + h2a + gap, yRow2, h2b, t2)

            val yRow3 = yRow2 + t2 + gap
            cornerRect(startOffset, yRow3, hLen3, t3)

            // Вертикальные ступенчатые планки (зеркальные 3 яруса)
            val v1a = vLen1 * 0.60f
            val v1b = (vLen1 - v1a - gap).coerceAtLeast(0f)
            cornerRect(0f, startOffset, t1, v1a)
            cornerRect(0f, startOffset + v1a + gap, t1, v1b)

            val xCol2 = t1 + gap
            val v2a = vLen2 * 0.42f
            val v2b = (vLen2 - v2a - gap).coerceAtLeast(0f)
            cornerRect(xCol2, startOffset, t2, v2a)
            cornerRect(xCol2, startOffset + v2a + gap, t2, v2b)

            val xCol3 = xCol2 + t2 + gap
            cornerRect(xCol3, startOffset, t3, vLen3)

            // Внутренний геометрический кластер из квадратиков в углу
            if (!compact || minDim >= 105.dp.toPx()) {
                val nook = xCol3 + t3 + gap * 1.15f
                val sqSmall = u * 0.68f
                val sqBig = u * 0.88f
                val sqGap = gap * 0.85f
                cornerRect(nook, nook, sqSmall, sqSmall)
                cornerRect(nook + sqSmall + sqGap, nook, sqSmall, sqSmall)
                cornerRect(nook, nook + sqSmall + sqGap, sqSmall, sqSmall)
                cornerRect(nook + sqSmall + sqGap, nook + sqSmall + sqGap, sqBig, sqBig)
            }
        }
    }

    drawPass(0) // тёмная подложка
    drawPass(1) // базовое металлическое золото
    drawPass(2) // бегущий световой блик по металлу

    // Изящные мерцающие искры на углах и звёздном гребне
    if (!compact) {
        val sparkleAnchors = arrayOf(
            Offset(inset + boxS * 0.5f, inset + boxS * 0.5f),
            Offset(w - inset - boxS * 0.5f, inset + boxS * 0.5f),
            Offset(cx, starCy),
            Offset(inset + boxS * 0.5f, h - inset - boxS * 0.5f),
            Offset(w - inset - boxS * 0.5f, h - inset - boxS * 0.5f)
        )
        val baseAngle = phaseNorm * (2f * PI.toFloat())
        for (idx in sparkleAnchors.indices) {
            val s = (sin(baseAngle + idx * 1.2566f + tiltX * 2.2f) + 1f) * 0.5f
            val intensity = s * s * s * s * s * s * alpha
            drawFrameSparkle(
                center = sparkleAnchors[idx],
                radius = u * (if (idx == 2) 2.9f else 2.4f),
                intensity = intensity
            )
        }
    }
}

/**
 * Рисует аккуратное нижнее затемнение, фирменный внутренний кант персонажа,
 * интерактивный голографический перелив + белый блик строго при вращении пальцем,
 * и фирменную золотую рамку ар-деко 5★ карты.
 */
private fun DrawScope.drawTradingCardOrnament(
    primaryColor: Color,
    goldColor: Color,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    shimmerPhase: Float = 0.5f,
    isLegendary: Boolean = true
) {
    val w = size.width
    val h = size.height
    val tiltMag = hypot(tiltX, tiltY).coerceIn(0f, 1f)
    // В покое (когда карту не крутят) glareFactor == 0f -> 0% белого блика поверх арта!
    val glareFactor = ((tiltMag - 0.02f) / 0.98f).coerceIn(0f, 1f)

    // Лёгкое и максимально низкое затемнение у самого низа карты, чтобы >85% арта оставались открытыми и чистыми
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0.00f to Color(0x3805060C),
                0.10f to Color.Transparent,
                0.73f to Color.Transparent,
                0.87f to Color(0xA608050A),
                1.00f to Color(0xEB060308)
            )
        )
    )

    // Тонкий фирменный цветной кант персонажа по внутреннему краю рамки (без засвечивания центра арта)
    val rimInset = 5.dp.toPx()
    val rimPulse = 0.5f + 0.5f * sin(shimmerPhase * (2f * PI.toFloat()))
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(
                primaryColor.copy(alpha = 0.24f + rimPulse * 0.14f + glareFactor * 0.22f),
                goldColor.copy(alpha = 0.14f + glareFactor * 0.18f),
                primaryColor.copy(alpha = 0.28f + (1f - rimPulse) * 0.14f + glareFactor * 0.22f)
            ),
            start = Offset(0f, 0f),
            end = Offset(w, h)
        ),
        topLeft = Offset(rimInset, rimInset),
        size = Size((w - rimInset * 2f).coerceAtLeast(1f), (h - rimInset * 2f).coerceAtLeast(1f)),
        style = Stroke(width = 2.6.dp.toPx())
    )
    // Мягкий цветовой отсвет строго у самого нижнего края под названием
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(primaryColor.copy(alpha = 0.20f + glareFactor * 0.12f), Color.Transparent),
            center = Offset(w * 0.5f, h * 1.02f),
            radius = w * 0.72f
        )
    )

    // Интерактивный белый зеркальный блик + радужный голографический фойл + микро-искры — ТОЛЬКО при вращении карты!
    if (glareFactor > 0.005f) {
        val diagBand = (0.5f + tiltX * 0.58f + tiltY * 0.34f) * (w + h)
        val bandHalf = w * 0.36f
        // Призматическая фойловая полоса, плавно бегущая вслед за наклоном
        drawRect(
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.00f to Color.Transparent,
                    0.26f to primaryColor.copy(alpha = 0.18f * glareFactor),
                    0.46f to Color.White.copy(alpha = 0.28f * glareFactor),
                    0.58f to Color(0xFF7DD3FC).copy(alpha = 0.16f * glareFactor),
                    0.74f to goldColor.copy(alpha = 0.18f * glareFactor),
                    1.00f to Color.Transparent
                ),
                start = Offset(diagBand - bandHalf, 0f),
                end = Offset(diagBand + bandHalf, h * 0.72f)
            )
        )

        // Мягкий зеркальный белый блик в точке отражения света от наклона
        val shineX = w * (0.5f + tiltX * 0.48f)
        val shineY = h * (0.44f + tiltY * 0.44f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.28f * glareFactor),
                    primaryColor.copy(alpha = 0.14f * glareFactor),
                    Color.Transparent
                ),
                center = Offset(shineX, shineY),
                radius = w * 0.58f
            ),
            radius = w * 0.58f,
            center = Offset(shineX, shineY)
        )

        // Редкие голографические микро-искры, вспыхивающие под разными углами поворота карты
        val sparkCoords = arrayOf(
            0.16f to 0.20f, 0.84f to 0.18f, 0.14f to 0.46f, 0.86f to 0.44f,
            0.22f to 0.72f, 0.78f to 0.70f, 0.32f to 0.15f, 0.68f to 0.16f,
            0.12f to 0.64f, 0.88f to 0.62f
        )
        for (i in sparkCoords.indices) {
            val (fx, fy) = sparkCoords[i]
            val wave = (sin(tiltX * 6.5f + tiltY * 5.2f + i * 1.47f) + 1f) * 0.5f
            val sparkAlpha = wave * wave * wave * wave * glareFactor * 0.88f
            if (sparkAlpha > 0.08f) {
                drawFrameSparkle(
                    center = Offset(w * fx, h * fy),
                    radius = (3.4f + (i % 3) * 1.2f).dp.toPx(),
                    intensity = sparkAlpha
                )
            }
        }
    }

    if (isLegendary) {
        drawArtDeco5StarFrame(
            compact = false,
            showTopStars = true,
            tiltX = tiltX,
            tiltY = tiltY,
            shimmerPhase = shimmerPhase
        )
    } else {
        val inset = 7.dp.toPx()
        val cornerR = CornerRadius(14.dp.toPx(), 14.dp.toPx())
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    goldColor.copy(alpha = 0.78f),
                    primaryColor.copy(alpha = 0.62f),
                    goldColor.copy(alpha = 0.78f)
                )
            ),
            topLeft = Offset(inset, inset),
            size = Size((w - inset * 2f).coerceAtLeast(1f), (h - inset * 2f).coerceAtLeast(1f)),
            cornerRadius = cornerR,
            style = Stroke(width = 1.dp.toPx())
        )
    }
}

// ==================== Синглтон-менеджер экономики, круток и сохранений ====================

object GachaManager {
    private val lock = Any()
    private val rng = Random(System.nanoTime())
    private var initialized = false
    private val lastRewardedTrackTimeMs = HashMap<Long, Long>(64)

    private val _state = MutableStateFlow(GachaState())
    val state: StateFlow<GachaState> = _state.asStateFlow()

    fun ensureInitialized(context: Context) {
        synchronized(lock) {
            if (initialized) return
            initialized = true
            val loaded = loadFromPrefs(context.applicationContext)
            val normalized = normalizeDailyDate(loaded)
            _state.value = normalized
            if (normalized != loaded) {
                saveToPrefs(context.applicationContext, normalized)
            }
        }
    }

    private fun normalizeDailyDate(s: GachaState): GachaState {
        val today = todayDateKey()
        return if (s.questDate != today) {
            s.copy(
                questDate = today,
                dailyTracksListened = 0,
                dailyGamesPlayed = 0,
                claimedQuestIds = emptySet()
            )
        } else s
    }

    /**
     * Вызывается при полноценном прослушивании трека (+15 💎 с анти-спам защитой 90 сек на трек).
     */
    fun recordTrackListened(context: Context, trackId: Long): Int {
        ensureInitialized(context)
        val now = SystemClock.elapsedRealtime()
        synchronized(lock) {
            val prev = lastRewardedTrackTimeMs[trackId] ?: 0L
            if (now - prev < 90_000L) return 0
            lastRewardedTrackTimeMs[trackId] = now
            if (lastRewardedTrackTimeMs.size > 120) {
                lastRewardedTrackTimeMs.clear()
                lastRewardedTrackTimeMs[trackId] = now
            }

            val cur = normalizeDailyDate(_state.value)
            val reward = 15
            val next = cur.copy(
                crystals = cur.crystals + reward,
                dailyTracksListened = cur.dailyTracksListened + 1
            )
            _state.value = next
            saveToPrefs(context.applicationContext, next)
            return reward
        }
    }

    fun recordMiniGamePlayed(context: Context) {
        ensureInitialized(context)
        synchronized(lock) {
            val cur = normalizeDailyDate(_state.value)
            val next = cur.copy(dailyGamesPlayed = cur.dailyGamesPlayed + 1)
            _state.value = next
            saveToPrefs(context.applicationContext, next)
        }
    }

    fun recordBossVictory(context: Context): Int {
        ensureInitialized(context)
        synchronized(lock) {
            val cur = normalizeDailyDate(_state.value)
            val bonus = if (!cur.bossVictoryRewardClaimed) 500 else 100
            val next = cur.copy(
                crystals = cur.crystals + bonus,
                bossVictoryRewardClaimed = true
            )
            _state.value = next
            saveToPrefs(context.applicationContext, next)
            return bonus
        }
    }

    fun claimDailyCheckIn(context: Context): Int {
        ensureInitialized(context)
        synchronized(lock) {
            val cur = normalizeDailyDate(_state.value)
            val today = todayDateKey()
            if (cur.lastCheckInDate == today) return 0
            val nextStreak = if (cur.lastCheckInDate == yesterdayDateKey()) cur.checkInStreak + 1 else 1
            val reward = (50 + (nextStreak - 1) * 10).coerceAtMost(150)
            val next = cur.copy(
                crystals = cur.crystals + reward,
                checkInStreak = nextStreak,
                lastCheckInDate = today
            )
            _state.value = next
            saveToPrefs(context.applicationContext, next)
            return reward
        }
    }

    fun claimQuest(context: Context, questId: String): Int {
        ensureInitialized(context)
        synchronized(lock) {
            val cur = normalizeDailyDate(_state.value)
            val quest = GachaCatalog.DAILY_QUESTS.firstOrNull { it.id == questId } ?: return 0
            if (quest.id in cur.claimedQuestIds) return 0
            if (cur.questProgress(quest.id) < quest.target) return 0
            val next = cur.copy(
                crystals = cur.crystals + quest.rewardCrystals,
                claimedQuestIds = cur.claimedQuestIds + quest.id
            )
            _state.value = next
            saveToPrefs(context.applicationContext, next)
            return quest.rewardCrystals
        }
    }

    /**
     * Выполняет одиночную (×1) или десятку (×10) круток с мягким и жёстким гарантом (Pity).
     */
    fun roll(context: Context, count: Int): List<GachaPullResult>? {
        ensureInitialized(context)
        val cost = if (count >= 10) GACHA_MULTI_COST else GACHA_SINGLE_COST * count
        synchronized(lock) {
            var cur = normalizeDailyDate(_state.value)
            if (cur.crystals < cost) return null

            var crystals = cur.crystals - cost
            var shards = cur.shards
            var totalPulls = cur.totalPulls
            var pity4 = cur.pity4
            var pity5 = cur.pity5
            val owned = cur.ownedItemIds.toMutableSet()
            val history = cur.history.toMutableList()
            val results = ArrayList<GachaPullResult>(count)
            val nowMs = System.currentTimeMillis()

            repeat(count) {
                totalPulls++
                pity4 = 0
                pity5 = 0

                val rarity = GachaRarity.LEGENDARY_5
                val pool = GachaCatalog.ITEMS_5

                // Небольшой анти-дубликат бонус: если в редкости есть ещё не открытые предметы,
                // даём 65% шанс вытянуть новый (приятнее для офлайн-плеера без доната)
                val unownedInPool = pool.filter { it.id !in owned }
                val picked = if (unownedInPool.isNotEmpty() && rng.nextFloat() < 0.65f) {
                    unownedInPool[rng.nextInt(unownedInPool.size)]
                } else {
                    pool[rng.nextInt(pool.size)]
                }

                val isNew = owned.add(picked.id)
                val shardsGiven = if (isNew) 0 else picked.rarity.duplicateShards
                shards += shardsGiven

                results.add(GachaPullResult(picked, isNew, shardsGiven))
                history.add(0, GachaHistoryEntry(picked.id, picked.rarity, nowMs, isNew))
            }

            if (history.size > 60) {
                while (history.size > 60) history.removeAt(history.lastIndex)
            }

            cur = cur.copy(
                crystals = crystals,
                shards = shards,
                totalPulls = totalPulls,
                pity4 = pity4,
                pity5 = pity5,
                ownedItemIds = owned,
                history = history
            )
            _state.value = cur
            saveToPrefs(context.applicationContext, cur)
            return results
        }
    }

    fun buyFromShop(context: Context, itemId: String): Boolean {
        ensureInitialized(context)
        val item = GachaCatalog.find(itemId) ?: return false
        synchronized(lock) {
            val cur = normalizeDailyDate(_state.value)
            if (item.id in cur.ownedItemIds) return false
            val price = item.rarity.shopShardPrice
            if (cur.shards < price) return false
            val next = cur.copy(
                shards = cur.shards - price,
                ownedItemIds = cur.ownedItemIds + item.id
            )
            _state.value = next
            saveToPrefs(context.applicationContext, next)
            return true
        }
    }

    fun toggleEquip(context: Context, itemId: String) {
        ensureInitialized(context)
        val item = GachaCatalog.find(itemId) ?: return
        synchronized(lock) {
            val cur = _state.value
            if (item.id !in cur.ownedItemIds) return
            val already = cur.isEquipped(item)
            val newId = if (already) null else item.id
            val next = when (item.category) {
                GachaCategory.TITLE -> cur.copy(equippedTitleId = newId)
                GachaCategory.BADGE -> cur.copy(equippedBadgeId = newId)
                GachaCategory.FRAME -> cur.copy(equippedFrameId = newId)
                GachaCategory.PLAYER_EFFECT -> cur.copy(equippedEffectId = newId)
                GachaCategory.CARD -> cur.copy(equippedAuraCardId = newId)
            }
            _state.value = next
            saveToPrefs(context.applicationContext, next)
        }
    }

    fun equipDirect(context: Context, itemId: String) {
        ensureInitialized(context)
        val item = GachaCatalog.find(itemId) ?: return
        synchronized(lock) {
            val cur = _state.value
            if (item.id !in cur.ownedItemIds) return
            val next = when (item.category) {
                GachaCategory.TITLE -> cur.copy(equippedTitleId = item.id)
                GachaCategory.BADGE -> cur.copy(equippedBadgeId = item.id)
                GachaCategory.FRAME -> cur.copy(equippedFrameId = item.id)
                GachaCategory.PLAYER_EFFECT -> cur.copy(equippedEffectId = item.id)
                GachaCategory.CARD -> cur.copy(equippedAuraCardId = item.id)
            }
            _state.value = next
            saveToPrefs(context.applicationContext, next)
        }
    }

    /**
     * Отладочная накрутка золотых монет и осколков для тестирования баннера и обменника.
     */
    fun debugAddCurrency(context: Context, coins: Int, shards: Int = 0) {
        ensureInitialized(context)
        synchronized(lock) {
            val cur = normalizeDailyDate(_state.value)
            val next = cur.copy(
                crystals = (cur.crystals + coins).coerceAtLeast(0),
                shards = (cur.shards + shards).coerceAtLeast(0)
            )
            _state.value = next
            saveToPrefs(context.applicationContext, next)
        }
    }

    fun exportStateToJson(): JSONObject = stateToJson(_state.value)

    fun importStateFromCloudJson(context: Context, o: JSONObject) {
        ensureInitialized(context)
        synchronized(lock) {
            val parsed = normalizeDailyDate(parseStateFromJson(o))
            _state.value = parsed
            saveToPrefs(context.applicationContext, parsed, notifyCloud = false)
        }
    }

    fun resetToDefaultState(context: Context) {
        ensureInitialized(context)
        synchronized(lock) {
            val fresh = GachaState(questDate = todayDateKey())
            _state.value = fresh
            saveToPrefs(context.applicationContext, fresh, notifyCloud = false)
        }
    }

    private fun loadFromPrefs(context: Context): GachaState {
        val raw = context.getSharedPreferences(GACHA_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_GACHA_STATE_JSON, null) ?: return GachaState(questDate = todayDateKey())
        return runCatching {
            parseStateFromJson(JSONObject(raw))
        }.getOrDefault(GachaState(questDate = todayDateKey()))
    }

    private fun parseStateFromJson(o: JSONObject): GachaState {
        val owned = HashSet<String>()
        o.optJSONArray("owned")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i)
                    .takeIf { it.isNotBlank() && GachaCatalog.find(it) != null }
                    ?.let { owned.add(it) }
            }
        }
        val claimed = HashSet<String>()
        o.optJSONArray("claimedQ")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let { claimed.add(it) }
            }
        }
        val hist = ArrayList<GachaHistoryEntry>()
        o.optJSONArray("hist")?.let { arr ->
            for (i in 0 until arr.length()) {
                val ho = arr.optJSONObject(i) ?: continue
                val id = ho.optString("id")
                if (GachaCatalog.find(id) == null) continue
                val rar = GachaRarity.entries.firstOrNull { it.name == ho.optString("r") } ?: continue
                hist.add(GachaHistoryEntry(id, rar, ho.optLong("t", 0L), ho.optBoolean("n", false)))
            }
        }
        fun optNullStr(key: String): String? =
            o.optString(key, "").takeIf { it.isNotBlank() && it in owned }
        return GachaState(
            crystals = o.optInt("crystals", 300).coerceAtLeast(0),
            shards = o.optInt("shards", 0).coerceAtLeast(0),
            totalPulls = o.optInt("pulls", 0).coerceAtLeast(0),
            pity4 = o.optInt("pity4", 0).coerceAtLeast(0),
            pity5 = o.optInt("pity5", 0).coerceAtLeast(0),
            ownedItemIds = owned,
            equippedTitleId = optNullStr("eqTitle"),
            equippedBadgeId = optNullStr("eqBadge"),
            equippedFrameId = optNullStr("eqFrame"),
            equippedEffectId = optNullStr("eqEffect"),
            equippedAuraCardId = optNullStr("eqAura"),
            checkInStreak = o.optInt("streak", 0).coerceAtLeast(0),
            lastCheckInDate = o.optString("lastCheckIn", ""),
            questDate = o.optString("qDate", todayDateKey()).ifBlank { todayDateKey() },
            dailyTracksListened = o.optInt("qTracks", 0).coerceAtLeast(0),
            dailyGamesPlayed = o.optInt("qGames", 0).coerceAtLeast(0),
            claimedQuestIds = claimed,
            bossVictoryRewardClaimed = o.optBoolean("bossDone", false),
            history = hist
        )
    }

    private fun stateToJson(s: GachaState): JSONObject = JSONObject().apply {
        put("crystals", s.crystals)
        put("shards", s.shards)
        put("pulls", s.totalPulls)
        put("pity4", s.pity4)
        put("pity5", s.pity5)
        put("owned", JSONArray().apply { s.ownedItemIds.forEach { put(it) } })
        put("eqTitle", s.equippedTitleId.orEmpty())
        put("eqBadge", s.equippedBadgeId.orEmpty())
        put("eqFrame", s.equippedFrameId.orEmpty())
        put("eqEffect", s.equippedEffectId.orEmpty())
        put("eqAura", s.equippedAuraCardId.orEmpty())
        put("streak", s.checkInStreak)
        put("lastCheckIn", s.lastCheckInDate)
        put("qDate", s.questDate)
        put("qTracks", s.dailyTracksListened)
        put("qGames", s.dailyGamesPlayed)
        put("claimedQ", JSONArray().apply { s.claimedQuestIds.forEach { put(it) } })
        put("bossDone", s.bossVictoryRewardClaimed)
        put("hist", JSONArray().apply {
            s.history.take(60).forEach { h ->
                put(JSONObject().apply {
                    put("id", h.itemId)
                    put("r", h.rarity.name)
                    put("t", h.timestampMs)
                    put("n", h.wasNew)
                })
            }
        })
    }

    private fun saveToPrefs(context: Context, s: GachaState, notifyCloud: Boolean = true) {
        runCatching {
            val o = stateToJson(s)
            context.getSharedPreferences(GACHA_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_GACHA_STATE_JSON, o.toString())
                .apply()
            if (notifyCloud) {
                AccountCloudSyncManager.markDirtyAndScheduleSync(context)
            }
        }
    }
}

// ==================== Живые визуальные эффекты в полноэкранном плеере ====================

private data class AmbientParticle(
    var x: Float,
    var y: Float,
    val vx: Float,
    val vy: Float,
    val size: Float,
    val phase: Float,
    val alpha: Float
)

/**
 * Лёгкий фоновый эффект частиц в полноэкранном плеере (4★ дроп из гачи).
 */
@Composable
fun GachaPlayerAmbientEffect(
    effectId: String?,
    isPlaying: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    if (effectId.isNullOrBlank()) return
    val particles = remember(effectId) {
        val rng = Random(effectId.hashCode())
        val count = when (effectId) {
            "fx_matrix" -> 26
            "fx_stardust" -> 34
            else -> 24
        }
        List(count) {
            AmbientParticle(
                x = rng.nextFloat(),
                y = rng.nextFloat(),
                vx = (rng.nextFloat() - 0.5f) * 0.045f,
                vy = when (effectId) {
                    "fx_notes" -> -(0.04f + rng.nextFloat() * 0.06f)
                    "fx_matrix" -> 0.14f + rng.nextFloat() * 0.18f
                    "fx_stardust" -> -(0.01f + rng.nextFloat() * 0.025f)
                    else -> 0.045f + rng.nextFloat() * 0.065f
                },
                size = 0.55f + rng.nextFloat() * 0.9f,
                phase = rng.nextFloat() * 6.28f,
                alpha = 0.25f + rng.nextFloat() * 0.50f
            )
        }
    }

    var tick by remember(effectId) { mutableIntStateOf(0) }
    var elapsed by remember(effectId) { mutableFloatStateOf(0f) }

    LaunchedEffect(effectId, isPlaying) {
        var lastNanos = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (lastNanos == 0L) lastNanos = now
                val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = now
                val speedMul = if (isPlaying) 1.0f else 0.35f
                elapsed += dt * speedMul
                for (p in particles) {
                    p.x = (p.x + p.vx * dt * speedMul + 1f) % 1f
                    p.y = (p.y + p.vy * dt * speedMul + 1f) % 1f
                }
                tick++
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        @Suppress("UNUSED_EXPRESSION")
        tick
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        when (effectId) {
            "fx_sakura" -> {
                for (p in particles) {
                    val sway = sin(elapsed * 2.1f + p.phase) * 14.dp.toPx()
                    val cx = p.x * w + sway
                    val cy = p.y * h
                    val r = (5.5f * p.size).dp.toPx()
                    val rot = (elapsed * 42f + p.phase * 57f) % 360f
                    rotate(rot, pivot = Offset(cx, cy)) {
                        drawOval(
                            color = Color(0xFFFF9EBB).copy(alpha = p.alpha * 0.72f),
                            topLeft = Offset(cx - r, cy - r * 0.55f),
                            size = Size(r * 2f, r * 1.1f)
                        )
                        drawOval(
                            color = Color(0xFFFFD6E4).copy(alpha = p.alpha * 0.55f),
                            topLeft = Offset(cx - r * 0.55f, cy - r * 0.25f),
                            size = Size(r * 1.1f, r * 0.5f)
                        )
                    }
                }
            }

            "fx_stardust" -> {
                for (p in particles) {
                    val twinkle = 0.45f + 0.55f * sin(elapsed * 3.8f + p.phase)
                    val cx = p.x * w
                    val cy = p.y * h
                    val r = (3.4f * p.size).dp.toPx()
                    val col = if (p.phase > 3.14f) Color(0xFFC084FC) else Color(0xFF93C5FD)
                    drawCircle(col.copy(alpha = p.alpha * twinkle * 0.45f), r * 2.1f, Offset(cx, cy))
                    drawCircle(Color.White.copy(alpha = p.alpha * twinkle), r * 0.65f, Offset(cx, cy))
                }
            }

            "fx_snowfall" -> {
                for (p in particles) {
                    val sway = sin(elapsed * 1.5f + p.phase) * 10.dp.toPx()
                    val cx = p.x * w + sway
                    val cy = p.y * h
                    val r = (3.6f * p.size).dp.toPx()
                    drawCircle(Color(0xFFE0F2FE).copy(alpha = p.alpha * 0.65f), r, Offset(cx, cy))
                }
            }

            "fx_notes" -> {
                for (p in particles) {
                    val sway = sin(elapsed * 2.6f + p.phase) * 12.dp.toPx()
                    val cx = p.x * w + sway
                    val cy = p.y * h
                    val r = (4.8f * p.size).dp.toPx()
                    val col = lerp(accentColor, Color(0xFFC084FC), (sin(p.phase) * 0.5f + 0.5f))
                    drawCircle(col.copy(alpha = p.alpha * 0.68f), r, Offset(cx, cy))
                    drawLine(
                        color = col.copy(alpha = p.alpha * 0.72f),
                        start = Offset(cx + r * 0.85f, cy),
                        end = Offset(cx + r * 0.85f, cy - r * 2.5f),
                        strokeWidth = (1.8f * p.size).dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = col.copy(alpha = p.alpha * 0.72f),
                        start = Offset(cx + r * 0.85f, cy - r * 2.5f),
                        end = Offset(cx + r * 2.0f, cy - r * 1.9f),
                        strokeWidth = (2.0f * p.size).dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            "fx_matrix" -> {
                for (p in particles) {
                    val cx = p.x * w
                    val cy = p.y * h
                    val len = (24f * p.size).dp.toPx()
                    drawLine(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xFF4ADE80).copy(alpha = p.alpha * 0.68f)),
                            startY = cy - len,
                            endY = cy
                        ),
                        start = Offset(cx, cy - len),
                        end = Offset(cx, cy),
                        strokeWidth = (2.2f * p.size).dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(Color(0xFFBBF7D0).copy(alpha = p.alpha * 0.8f), (1.8f * p.size).dp.toPx(), Offset(cx, cy))
                }
            }
        }
    }
}

/**
 * Рамка (4★) и легендарная голографическая аура (5★) вокруг обложки трека или аватара.
 */
@Composable
fun GachaCoverFrameOverlay(
    frameId: String?,
    auraCardId: String?,
    shape: Shape,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val frameItem = GachaCatalog.find(frameId)
    val auraItem = GachaCatalog.find(auraCardId)
    if (frameItem == null && auraItem == null) return

    val infinite = rememberInfiniteTransition(label = "gacha_frame_anim")
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isPlaying) 2200 else 4400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "gacha_frame_pulse"
    )

    Canvas(modifier = modifier) {
        val outline = shape.createOutline(size, layoutDirection, this)

        if (auraItem != null) {
            val auraBrush = Brush.sweepGradient(
                colors = listOf(
                    auraItem.primaryColor.copy(alpha = 0.72f + pulse * 0.20f),
                    auraItem.secondaryColor.copy(alpha = 0.72f),
                    Color.White.copy(alpha = 0.55f + pulse * 0.25f),
                    auraItem.primaryColor.copy(alpha = 0.72f + pulse * 0.20f)
                ),
                center = Offset(size.width * 0.5f, size.height * 0.5f)
            )
            drawOutline(
                outline = outline,
                brush = auraBrush,
                style = Stroke(width = (5.5f + pulse * 2.5f).dp.toPx())
            )
        }

        if (frameItem != null) {
            val frameBrush = Brush.linearGradient(
                colors = listOf(
                    frameItem.primaryColor,
                    lerp(frameItem.primaryColor, frameItem.secondaryColor, 0.5f + pulse * 0.4f),
                    frameItem.secondaryColor
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            )
            drawOutline(
                outline = outline,
                brush = frameBrush,
                style = Stroke(width = 3.2.dp.toPx())
            )
        }
    }
}

// ==================== Главный полноэкранный экран Гачи ====================

@Composable
fun GachaScreen(
    currentTrack: AudioTrack?,
    isPlaying: Boolean,
    currentTheme: AppTheme = AppTheme.DARK,
    onApplyTheme: (AppTheme) -> Unit = {},
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val state by GachaManager.state.collectAsState()

    LaunchedEffect(Unit) {
        GachaManager.ensureInitialized(context)
    }

    val tabs = remember { listOf("Баннер", "Коллекция", "Задания и обмен") }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { tabs.size })

    var activeRollResults by remember { mutableStateOf<List<GachaPullResult>?>(null) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showEarnCoinsDialog by remember { mutableStateOf(false) }
    var inspectCardItem by remember { mutableStateOf<GachaItem?>(null) }
    var toastText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastText) {
        if (toastText != null) {
            delay(2000L)
            toastText = null
        }
    }

    fun startRoll(count: Int) {
        val results = GachaManager.roll(context, count)
        if (results != null) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            activeRollResults = results
        } else {
            val need = if (count >= 10) GACHA_MULTI_COST else GACHA_SINGLE_COST * count
            toastText = "Нужно $need монет — нажми на баланс, чтобы узнать где заработать!"
        }
    }

    val bg = MaterialTheme.colorScheme.background
    val surface = MaterialTheme.colorScheme.surface
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Box(modifier = Modifier.fillMaxSize()) {
        Surface(modifier = Modifier.fillMaxSize(), color = bg) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Верхняя панель: закрыть, название, мини-контроллер музыки, валюты
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть", tint = onSurface)
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(
                            text = "Гача Baka Backer",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (currentTrack != null) {
                            Text(
                                text = currentTrack.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (currentTrack != null) {
                        IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(34.dp)) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Музыка",
                                tint = primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(onClick = onSkipNext, modifier = Modifier.size(34.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Следующий трек",
                                tint = muted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    IconButton(onClick = { showHistoryDialog = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.History, contentDescription = "История и шансы", tint = muted)
                    }
                }

                // Баланс золотых монет и осколков (нажатие на монеты открывает способы заработка)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = surface,
                        border = BorderStroke(1.dp, GachaGoldCoinColor.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showEarnCoinsDialog = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            GoldCoinIcon(size = 17.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = formatGachaCount(state.crystals),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                softWrap = false,
                                color = onSurface
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("мон.", style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1)
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = surface,
                        border = BorderStroke(1.dp, Color(0xFFC084FC).copy(alpha = 0.4f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = Color(0xFFC084FC), modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = formatGachaCount(state.shards),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                softWrap = false,
                                color = onSurface
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("оск.", style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1)
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Компактная полоска вкладок (Баннер / Коллекция / Задания и обмен)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(surfaceVariant.copy(alpha = 0.55f))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    tabs.forEachIndexed { idx, title ->
                        val selected = pagerState.currentPage == idx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (selected) primary else Color.Transparent)
                                .clickable { scope.launch { pagerState.animateScrollToPage(idx) } }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = title,
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) onPrimary else muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) { page ->
                    when (page) {
                        0 -> GachaBannerTab(
                            state = state,
                            onRollSingle = { startRoll(1) },
                            onRollMulti = { startRoll(10) },
                            onClaimDaily = {
                                val reward = GachaManager.claimDailyCheckIn(context)
                                if (reward > 0) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    toastText = "+$reward монет за ежедневный вход!"
                                }
                            },
                            onOpenEarnGuide = { showEarnCoinsDialog = true },
                            onInspectItem = { inspectCardItem = it }
                        )

                        1 -> GachaCollectionTab(
                            state = state,
                            currentTheme = currentTheme,
                            onInspectItem = { inspectCardItem = it }
                        )

                        else -> GachaQuestsAndShopTab(
                            state = state,
                            onClaimDaily = {
                                val reward = GachaManager.claimDailyCheckIn(context)
                                if (reward > 0) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    toastText = "+$reward монет получено!"
                                }
                            },
                            onClaimQuest = { qId ->
                                val reward = GachaManager.claimQuest(context, qId)
                                if (reward > 0) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    toastText = "+$reward монет за задание!"
                                }
                            },
                            onBuyItem = { item ->
                                if (GachaManager.buyFromShop(context, item.id)) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    toastText = "Открыто: «${item.name}»!"
                                } else {
                                    toastText = "Не хватает осколков (нужно ${item.rarity.shopShardPrice})"
                                }
                            }
                        )
                    }
                }
            }
        }

        // Всплывающее уведомление снизу
        AnimatedVisibility(
            visible = toastText != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 18.dp, start = 20.dp, end = 20.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xEB101422),
                border = BorderStroke(1.dp, primary.copy(alpha = 0.7f))
            ) {
                Text(
                    text = toastText.orEmpty(),
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }

        // Кинематографичная анимация крутки (комета -> взрыв -> показ карточек)
        activeRollResults?.let { results ->
            GachaRollAnimationOverlay(
                results = results,
                onEquipItem = { item ->
                    val theme = item.unlocksTheme
                    if (theme != null) {
                        onApplyTheme(theme)
                        toastText = "Тема применена: «${theme.title}»"
                    } else {
                        GachaManager.equipDirect(context, item.id)
                        toastText = "Применено: «${item.name}»"
                    }
                },
                onDismiss = { activeRollResults = null }
            )
        }

        // Интерактивный голографический осмотр карточки
        inspectCardItem?.let { item ->
            val theme = item.unlocksTheme
            val isApplied = if (theme != null) currentTheme == theme else state.isEquipped(item)
            GachaCardInspectDialog(
                item = item,
                owned = item.id in state.ownedItemIds,
                equipped = isApplied,
                onToggleEquip = {
                    if (theme != null) {
                        val next = if (currentTheme == theme) AppTheme.DARK else theme
                        onApplyTheme(next)
                        toastText = if (next == AppTheme.DARK) "Возвращена Тёмная тема" else "Тема применена: «${theme.title}»"
                    } else {
                        GachaManager.toggleEquip(context, item.id)
                    }
                },
                onDismiss = { inspectCardItem = null }
            )
        }

        // Диалог шансов и истории круток
        if (showHistoryDialog) {
            GachaHistoryAndRatesDialog(
                state = state,
                onDismiss = { showHistoryDialog = false }
            )
        }

        // Окно «Где заработать золотые монеты»
        if (showEarnCoinsDialog) {
            GachaEarnCoinsDialog(
                state = state,
                onClaimDaily = {
                    val reward = GachaManager.claimDailyCheckIn(context)
                    if (reward > 0) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        toastText = "+$reward монет получено!"
                    }
                },
                onClaimQuest = { qId ->
                    val reward = GachaManager.claimQuest(context, qId)
                    if (reward > 0) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        toastText = "+$reward монет за задание!"
                    }
                },
                onOpenBanners = null,
                onDismiss = { showEarnCoinsDialog = false }
            )
        }
    }
}

// ==================== Окно «Где заработать золотые монеты» ====================

@Composable
fun GachaEarnCoinsDialog(
    state: GachaState,
    onClaimDaily: () -> Unit,
    onClaimQuest: (String) -> Unit,
    onOpenBanners: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GoldCoinIcon(size = 24.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Золотые монеты",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(10.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = GachaGoldCoinColor.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, GachaGoldCoinColor.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = formatGachaCount(state.crystals),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        softWrap = false,
                        color = GachaGoldCoinColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Где можно заработать монеты",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = GachaGoldCoinColor
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = surfaceVariant.copy(alpha = 0.48f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EarnSourceRow(
                            icon = Icons.Rounded.MusicNote,
                            title = "Слушай любимую музыку",
                            detail = "Начисляется за каждый дослушанный трек",
                            reward = "+15"
                        )
                        HorizontalDivider(color = surfaceVariant.copy(alpha = 0.7f))
                        EarnSourceRow(
                            icon = Icons.Rounded.CardGiftcard,
                            title = "Ежедневный вход (стрик)",
                            detail = "+50 в 1-й день, +10 за каждый день подряд",
                            reward = "+50..150"
                        )
                        HorizontalDivider(color = surfaceVariant.copy(alpha = 0.7f))
                        EarnSourceRow(
                            icon = Icons.Rounded.Check,
                            title = "Ежедневные задания",
                            detail = "3 простых задания обновляются каждые сутки",
                            reward = "+230"
                        )
                        HorizontalDivider(color = surfaceVariant.copy(alpha = 0.7f))
                        EarnSourceRow(
                            icon = Icons.Rounded.EmojiEvents,
                            title = "Победа над секретным боссом",
                            detail = "Первая победа +500, повторные +100",
                            reward = "+500"
                        )
                    }
                }

                // Быстрый сбор ежедневного подарка прямо из окна монет
                if (state.canClaimDailyCheckIn) {
                    val nextStreak = if (state.lastCheckInDate == yesterdayDateKey()) state.checkInStreak + 1 else 1
                    val bonus = (50 + (nextStreak - 1) * 10).coerceAtMost(150)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = GachaGoldCoinColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.2.dp, GachaGoldCoinColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onClaimDaily)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GoldCoinIcon(size = 22.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Ежедневный бонус (день $nextStreak)",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = onSurface
                                )
                                Text(
                                    text = "Нажми, чтобы забрать +$bonus монет",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GachaGoldCoinColor
                                )
                            }
                            Text("ЗАБРАТЬ", fontSize = 11.sp, fontWeight = FontWeight.Black, color = GachaGoldCoinColor)
                        }
                    }
                }

                // Ежедневные задания с текущим прогрессом и кнопками сбора
                Text(
                    text = "Задания на сегодня",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = primary
                )
                GachaCatalog.DAILY_QUESTS.forEach { q ->
                    val progress = state.questProgress(q.id).coerceAtMost(q.target)
                    val claimed = q.id in state.claimedQuestIds
                    val ready = !claimed && progress >= q.target
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = surfaceVariant.copy(alpha = 0.42f),
                        border = if (ready) BorderStroke(1.dp, GachaGoldCoinColor) else null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(q.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = onSurface)
                                    Text("${q.description} ($progress/${q.target})", fontSize = 10.5.sp, color = muted)
                                }
                                Spacer(Modifier.width(6.dp))
                                when {
                                    claimed -> Text("Готово ✓", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = primary)
                                    ready -> Button(
                                        onClick = { onClaimQuest(q.id) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                        shape = RoundedCornerShape(9.dp),
                                        modifier = Modifier.height(30.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("+${q.rewardCrystals}", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            Spacer(Modifier.width(3.dp))
                                            GoldCoinIcon(size = 12.dp)
                                        }
                                    }
                                    else -> Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("+${q.rewardCrystals}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = GachaGoldCoinColor)
                                        Spacer(Modifier.width(3.dp))
                                        GoldCoinIcon(size = 12.dp)
                                    }
                                }
                            }
                            LinearProgressIndicator(
                                progress = { (progress.toFloat() / q.target.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(3.5.dp).clip(RoundedCornerShape(50)),
                                color = if (claimed || ready) GachaGoldCoinColor else primary,
                                trackColor = MaterialTheme.colorScheme.surface
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (onOpenBanners != null) {
                Button(onClick = onOpenBanners) {
                    Text("К баннерам")
                }
            } else {
                TextButton(onClick = onDismiss) { Text("Понятно") }
            }
        },
        dismissButton = {
            if (onOpenBanners != null) {
                TextButton(onClick = onDismiss) { Text("Закрыть") }
            }
        }
    )
}

@Composable
private fun EarnSourceRow(
    icon: ImageVector,
    title: String,
    detail: String,
    reward: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            Text(detail, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = reward,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                softWrap = false,
                color = GachaGoldCoinColor
            )
            Spacer(Modifier.width(3.dp))
            GoldCoinIcon(size = 13.dp)
        }
    }
}

// ==================== Вкладка 1: Баннер и крутки ====================

@Composable
private fun GachaBannerTab(
    state: GachaState,
    onRollSingle: () -> Unit,
    onRollMulti: () -> Unit,
    onClaimDaily: () -> Unit,
    onOpenEarnGuide: () -> Unit,
    onInspectItem: (GachaItem) -> Unit
) {
    val context = LocalContext.current
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    val infinite = rememberInfiniteTransition(label = "banner_shimmer")
    val shimmer by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Reverse),
        label = "banner_shimmer_val"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Главная анимированная карточка-баннер
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .border(1.5.dp, Color(0xFFFFD700).copy(alpha = 0.65f), RoundedCornerShape(22.dp))
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF0E1329),
                            Color(0xFF21133A),
                            Color(0xFF0E2433)
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height)
                    )
                )
                // Плавающее золотое и неоновое свечение
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFFFD700).copy(alpha = 0.22f + shimmer * 0.12f), Color.Transparent),
                        center = Offset(size.width * (0.25f + shimmer * 0.5f), size.height * 0.25f),
                        radius = size.width * 0.65f
                    ),
                    radius = size.width * 0.65f,
                    center = Offset(size.width * (0.25f + shimmer * 0.5f), size.height * 0.25f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(primary.copy(alpha = 0.24f), Color.Transparent),
                        center = Offset(size.width * (0.8f - shimmer * 0.4f), size.height * 0.8f),
                        radius = size.width * 0.6f
                    ),
                    radius = size.width * 0.6f,
                    center = Offset(size.width * (0.8f - shimmer * 0.4f), size.height * 0.8f)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0x33FFD700),
                        border = BorderStroke(1.dp, Color(0x99FFD700))
                    ) {
                        Text(
                            text = "★ ПОСТОЯННЫЙ БАННЕР ★",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            color = Color(0xFFFFD700),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = "Круток: ${state.totalPulls}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Звуки Вселенной",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        color = Color.White
                    )
                    Text(
                        text = "Коллекционные 5★ голографические карты-ауры",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFCBD5E1)
                    )
                }

                // Превью легендарных 5★ карт баннера (нажатие открывает голографический осмотр)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GachaCatalog.ITEMS_5.forEach { item ->
                        val owned = item.id in state.ownedItemIds
                        val artResId = remember(item.id) { resolveGachaArtResId(context, item) }
                        val cardShape = RectangleShape
                        Surface(
                            shape = cardShape,
                            color = Color(0xFF0A0B12),
                            border = null,
                            modifier = Modifier
                                .size(width = 92.dp, height = 122.dp)
                                .clip(cardShape)
                                .clickable { onInspectItem(item) }
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (artResId != 0) {
                                    GachaItemArtImage(
                                        resId = artResId,
                                        contentDescription = item.name,
                                        decodeSizePx = 280,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.verticalGradient(
                                                    colorStops = arrayOf(
                                                        0.0f to Color(0x55000000),
                                                        0.35f to Color.Transparent,
                                                        0.65f to Color.Transparent,
                                                        1.0f to Color(0xEB090408)
                                                    )
                                                )
                                            )
                                    )
                                    Text(
                                        text = "5★",
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color(0xFFFFD700),
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(start = 10.dp, top = 9.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(Color(0xAA0A060C))
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                    Text(
                                        text = item.name,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .padding(horizontal = 9.dp, vertical = 9.dp)
                                    )
                                } else {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 10.dp, vertical = 10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "5★",
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Black,
                                            color = Color(0xFFFFD700),
                                            modifier = Modifier.align(Alignment.Start)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(Brush.linearGradient(listOf(item.primaryColor, item.secondaryColor))),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(item.icon, null, tint = Color.White, modifier = Modifier.size(21.dp))
                                        }
                                        Text(
                                            text = item.name,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    drawArtDeco5StarFrame(
                                        compact = true,
                                        shimmerPhase = shimmer,
                                        alpha = if (owned) 1f else 0.85f
                                    )
                                }
                            }
                        }
                    }
                }

                // Прогресс коллекции 5★ карт
                val totalFiveStar = GachaCatalog.ITEMS_5.size.coerceAtLeast(1)
                val ownedFiveStar = GachaCatalog.ITEMS_5.count { it.id in state.ownedItemIds }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Собрано 5★ карт: $ownedFiveStar / $totalFiveStar",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFFD700)
                        )
                        Text(
                            text = "Только 5★ дроп",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFFFE58F)
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (ownedFiveStar.toFloat() / totalFiveStar.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(50)),
                        color = Color(0xFFFFD700),
                        trackColor = Color.White.copy(alpha = 0.16f)
                    )
                }
            }
        }

        // Быстрый сбор ежедневного бонуса прямо на баннере
        if (state.canClaimDailyCheckIn) {
            val nextStreak = if (state.lastCheckInDate == yesterdayDateKey()) state.checkInStreak + 1 else 1
            val bonus = (50 + (nextStreak - 1) * 10).coerceAtMost(150)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = GachaGoldCoinColor.copy(alpha = 0.14f),
                border = BorderStroke(1.2.dp, GachaGoldCoinColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onClaimDaily)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GoldCoinIcon(size = 24.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Ежедневный подарок (день $nextStreak)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = onSurface
                        )
                        Text(
                            text = "Нажми, чтобы забрать +$bonus монет",
                            style = MaterialTheme.typography.labelSmall,
                            color = GachaGoldCoinColor
                        )
                    }
                    Text("ЗАБРАТЬ", fontSize = 11.sp, fontWeight = FontWeight.Black, color = GachaGoldCoinColor)
                }
            }
        }

        // Главные кнопки круток ×1 и ×10
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onRollSingle,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.4.dp, if (state.crystals >= GACHA_SINGLE_COST) primary else muted.copy(alpha = 0.4f)),
                modifier = Modifier
                    .weight(1f)
                    .height(60.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Крутить ×1",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                        color = onSurface
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GoldCoinIcon(size = 13.dp)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "$GACHA_SINGLE_COST",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (state.crystals >= GACHA_SINGLE_COST) GachaGoldCoinColor else MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Button(
                onClick = onRollMulti,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = primary,
                    contentColor = onPrimary
                ),
                modifier = Modifier
                    .weight(1.25f)
                    .height(60.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Крутить ×10 (-10%)",
                        fontWeight = FontWeight.Black,
                        fontSize = 14.sp
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GoldCoinIcon(size = 13.dp)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "$GACHA_MULTI_COST • 10 карт 5★",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Подсказка о способах фарма (кликабельна — открывает подробный список заработка)
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = surface.copy(alpha = 0.72f),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenEarnGuide)
        ) {
            Text(
                text = "Где заработать золотые монеты 🪙: +15 за каждый дослушанный трек • до +150 за ежедневный стрик • +230 за 3 задания • +500 за победу над секретным боссом!",
                style = MaterialTheme.typography.labelSmall,
                color = muted,
                modifier = Modifier.padding(12.dp)
            )
        }

        Spacer(Modifier.height(8.dp))
    }
}

// ==================== Вкладка 2: Коллекция и экипировка ====================

@Composable
private fun GachaCollectionTab(
    state: GachaState,
    currentTheme: AppTheme,
    onInspectItem: (GachaItem) -> Unit
) {
    val context = LocalContext.current
    val lockedColorFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.10f) })
    }
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val surface = MaterialTheme.colorScheme.surface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    val filtered = remember(state.ownedItemIds) {
        GachaCatalog.ITEMS_5.sortedByDescending { it.id in state.ownedItemIds }
    }

    val infinite = rememberInfiniteTransition(label = "collection_frame_shimmer")
    val shimmer by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4600, easing = LinearEasing), RepeatMode.Restart),
        label = "collection_frame_shimmer_val"
    )

    Column(modifier = Modifier.fillMaxSize()) {
        // Счётчик коллекции 5★ карт-тем
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val ownedCardsCount = GachaCatalog.ITEMS_5.count { it.id in state.ownedItemIds }
            FilterChipPill(
                label = "5★ Карты-темы ($ownedCardsCount/${GachaCatalog.ITEMS_5.size})",
                selected = true,
                primary = primary,
                onPrimary = onPrimary,
                surface = surface,
                muted = muted,
                onClick = {}
            )
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            items(filtered, key = { it.id }) { item ->
                val owned = item.id in state.ownedItemIds
                val isApplied = item.unlocksTheme != null && item.unlocksTheme == currentTheme
                val artResId = remember(item.id) { resolveGachaArtResId(context, item) }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.72f)
                        .clip(RectangleShape)
                        .background(Color(0xFF07080F))
                        .then(
                            if (isApplied) Modifier.border(2.dp, primary, RectangleShape) else Modifier
                        )
                        .clickable { onInspectItem(item) }
                ) {
                    if (artResId != 0) {
                        GachaItemArtImage(
                            resId = artResId,
                            contentDescription = item.name,
                            decodeSizePx = 560,
                            colorFilter = if (owned) null else lockedColorFilter,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = if (owned) 1f else 0.42f }
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xFF0A0D18), item.primaryColor.copy(alpha = 0.25f), Color(0xFF06070C))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(item.icon, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(44.dp))
                        }
                    }

                    // Чистое оформление коллекционной 5★ карты: в покое 0% белого блика, рамка ар-деко + 5 звёзд сверху
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawTradingCardOrnament(
                            primaryColor = if (owned) item.primaryColor else Color(0xFF64748B),
                            goldColor = if (owned) item.rarity.color else Color(0xFF94A3B8),
                            tiltX = 0f,
                            tiltY = 0f,
                            shimmerPhase = if (owned) shimmer else 0.25f,
                            isLegendary = true
                        )
                    }

                    if (!owned) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .clip(CircleShape)
                                .background(Color(0xB806070C))
                                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                .padding(10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Закрыто",
                                tint = Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    if (isApplied) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = primary,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 24.dp, end = 12.dp)
                        ) {
                            Text(
                                text = "Активна",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = onPrimary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = item.name,
                            color = if (owned) Color.White else Color.White.copy(alpha = 0.72f),
                            fontSize = 13.5.sp,
                            lineHeight = 15.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = (-0.2).sp,
                            style = MaterialTheme.typography.titleSmall.copy(
                                shadow = Shadow(Color.Black.copy(alpha = 0.95f), Offset(0f, 1.5f), 6f)
                            ),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (owned) (item.unlocksTheme?.title ?: item.category.title) else "${item.rarity.shopShardPrice} ✨ или в баннере",
                            color = if (owned) Color(0xFFE5C878) else Color(0xFFCBD5E1).copy(alpha = 0.78f),
                            fontSize = 9.5.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChipPill(
    label: String,
    selected: Boolean,
    primary: Color,
    onPrimary: Color,
    surface: Color,
    muted: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) primary else surface,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) onPrimary else muted,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

// ==================== Вкладка 3: Задания и Обменник осколков ====================

@Composable
private fun GachaQuestsAndShopTab(
    state: GachaState,
    onClaimDaily: () -> Unit,
    onClaimQuest: (String) -> Unit,
    onBuyItem: (GachaItem) -> Unit
) {
    val context = LocalContext.current
    val primary = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    val shopItems = remember(state.ownedItemIds) {
        GachaCatalog.ITEMS
            .filter { it.id !in state.ownedItemIds }
            .sortedByDescending { it.rarity.stars }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Ежедневный вход со стриком
        item("daily_checkin") {
            val canClaim = state.canClaimDailyCheckIn
            val nextStreak = if (state.lastCheckInDate == yesterdayDateKey()) state.checkInStreak + 1 else 1
            val reward = (50 + (nextStreak - 1) * 10).coerceAtMost(150)

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = surface,
                border = BorderStroke(
                    width = if (canClaim) 1.4.dp else 1.dp,
                    color = if (canClaim) GachaGoldCoinColor else MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(GachaGoldCoinColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        GoldCoinIcon(size = 22.dp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (canClaim) "Ежедневный вход (день $nextStreak)" else "Стрик входа: ${state.checkInStreak} дн.",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = onSurface
                        )
                        Text(
                            text = if (canClaim) "Доступно: +$reward монет" else "Сегодня уже получено — заходи завтра!",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (canClaim) GachaGoldCoinColor else muted
                        )
                    }
                    if (canClaim) {
                        Button(
                            onClick = onClaimDaily,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("+$reward", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(4.dp))
                                GoldCoinIcon(size = 13.dp)
                            }
                        }
                    } else {
                        Icon(Icons.Rounded.Check, null, tint = primary, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        // 3 ежедневных задания
        items(GachaCatalog.DAILY_QUESTS, key = { it.id }) { q ->
            val progress = state.questProgress(q.id).coerceAtMost(q.target)
            val claimed = q.id in state.claimedQuestIds
            val ready = !claimed && progress >= q.target

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = surface,
                border = if (ready) BorderStroke(1.2.dp, primary) else null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(q.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = onSurface)
                            Text("${q.description} ($progress/${q.target})", style = MaterialTheme.typography.labelSmall, color = muted)
                        }
                        Spacer(Modifier.width(8.dp))
                        when {
                            claimed -> Text("Выполнено ✓", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = primary)
                            ready -> Button(
                                onClick = { onClaimQuest(q.id) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("+${q.rewardCrystals}", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.width(4.dp))
                                    GoldCoinIcon(size = 13.dp)
                                }
                            }
                            else -> Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "+${q.rewardCrystals}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = GachaGoldCoinColor
                                )
                                Spacer(Modifier.width(4.dp))
                                GoldCoinIcon(size = 13.dp)
                            }
                        }
                    }
                    LinearProgressIndicator(
                        progress = { (progress.toFloat() / q.target.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)),
                        color = if (claimed || ready) primary else GachaGoldCoinColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }
        }

        item("hdr_shop") {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Обменник осколков ✨",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFC084FC)
                )
                Text(
                    text = "У тебя: ${state.shards} ✨",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = onSurface
                )
            }
        }

        if (shopItems.isEmpty()) {
            item("all_owned") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Поздравляем! Собрана вся коллекция Baka Backer!",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFFD700),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        } else {
            items(shopItems, key = { "shop_${it.id}" }) { item ->
                val price = item.rarity.shopShardPrice
                val canAfford = state.shards >= price
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = surface,
                    border = BorderStroke(1.dp, item.rarity.color.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val artResId = remember(item.id) { resolveGachaArtResId(context, item) }
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(item.primaryColor.copy(alpha = 0.22f))
                                .border(
                                    width = if (artResId != 0) 1.dp else 0.dp,
                                    color = if (artResId != 0) item.primaryColor.copy(alpha = 0.7f) else Color.Transparent,
                                    shape = RoundedCornerShape(10.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (artResId != 0) {
                                GachaItemArtImage(
                                    resId = artResId,
                                    contentDescription = item.name,
                                    decodeSizePx = 160,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(item.icon, null, tint = item.primaryColor, modifier = Modifier.size(22.dp))
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${item.rarity.stars}★",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    color = item.rarity.color
                                )
                            }
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = { onBuyItem(item) },
                            enabled = canAfford,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = "$price ✨",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (canAfford) primary else muted
                            )
                        }
                    }
                }
            }
        }
    }
}

// ==================== Кинематографичная анимация крутки (Комета -> Фейкаут -> Взрыв -> Карточки) ====================

@Composable
private fun GachaRollAnimationOverlay(
    results: List<GachaPullResult>,
    onEquipItem: (GachaItem) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val highestRarity = remember(results) {
        results.maxByOrNull { it.item.rarity.stars }?.item?.rarity ?: GachaRarity.LEGENDARY_5
    }
    val isFakeout = false

    var phase by remember(results) { mutableIntStateOf(0) } // 0 = комета, 1 = раскрытие карточек
    val cometProgress = remember(results) { Animatable(0f) }

    val stars = remember(results) {
        val rng = Random(4242)
        List(70) { Triple(rng.nextFloat(), rng.nextFloat(), 1f + rng.nextFloat() * 2.2f) }
    }

    LaunchedEffect(results) {
        cometProgress.snapTo(0f)
        cometProgress.animateTo(1f, animationSpec = tween(durationMillis = 1550, easing = LinearEasing))
        triggerGachaVibe(context, highestRarity)
        phase = 1
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF04060E))
            .clickable(enabled = phase == 0) {
                phase = 1
            }
    ) {
        if (phase == 0) {
            val p = cometProgress.value
            val cometColor = when {
                isFakeout && p < 0.72f -> GachaRarity.EPIC_4.color
                else -> highestRarity.color
            }

            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                // Звёздное небо
                for ((sx, sy, sr) in stars) {
                    drawCircle(Color.White.copy(alpha = 0.55f), sr, Offset(sx * w, sy * h))
                }

                // Дуговой полёт кометы из правого верхнего угла в центр
                val flyT = (p / 0.76f).coerceIn(0f, 1f)
                val eased = flyT * flyT * (3f - 2f * flyT)
                val startX = w * 1.08f
                val startY = h * 0.08f
                val ctrlX = w * 0.25f
                val ctrlY = h * 0.18f
                val endX = w * 0.50f
                val endY = h * 0.50f

                fun quadPt(t: Float): Offset {
                    val u = 1f - t
                    val x = u * u * startX + 2f * u * t * ctrlX + t * t * endX
                    val y = u * u * startY + 2f * u * t * ctrlY + t * t * endY
                    return Offset(x, y)
                }

                val head = quadPt(eased)
                if (flyT < 0.99f) {
                    val trailSteps = 16
                    for (i in 1..trailSteps) {
                        val t0 = (eased - i * 0.028f).coerceAtLeast(0f)
                        val t1 = (eased - (i - 1) * 0.028f).coerceAtLeast(0f)
                        val frac = 1f - i.toFloat() / trailSteps.toFloat()
                        drawLine(
                            color = cometColor.copy(alpha = frac * frac * 0.85f),
                            start = quadPt(t0),
                            end = quadPt(t1),
                            strokeWidth = (18f * frac + 2f).dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                    // Голова кометы
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White, cometColor, Color.Transparent),
                            center = head,
                            radius = 58.dp.toPx()
                        ),
                        radius = 58.dp.toPx(),
                        center = head
                    )
                    drawCircle(Color.White, 11.dp.toPx(), head)
                }

                // Взрыв и ударная волна (0.72 .. 1.0)
                if (p >= 0.72f) {
                    val boomT = ((p - 0.72f) / 0.28f).coerceIn(0f, 1f)
                    val maxR = maxOf(w, h) * 0.85f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = (1f - boomT * 0.35f).coerceIn(0f, 1f)),
                                cometColor.copy(alpha = (1f - boomT * 0.55f).coerceIn(0f, 1f)),
                                Color.Transparent
                            ),
                            center = Offset(endX, endY),
                            radius = (40f + maxR * boomT).coerceAtLeast(4f)
                        ),
                        radius = (40f + maxR * boomT).coerceAtLeast(4f),
                        center = Offset(endX, endY)
                    )
                    drawCircle(
                        color = cometColor.copy(alpha = (1f - boomT).coerceIn(0f, 1f)),
                        radius = 24.dp.toPx() + maxR * boomT,
                        center = Offset(endX, endY),
                        style = Stroke(width = (12f * (1f - boomT) + 2f).dp.toPx())
                    )
                }
            }

            // Кнопка пропуска анимации
            Surface(
                shape = RoundedCornerShape(50),
                color = Color(0x66000000),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable { phase = 1 }
            ) {
                Text(
                    text = "Пропустить",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        } else {
            // Экран результатов крутки
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (results.size == 1) "ПОЛУЧЕНО!" else "РЕЗУЛЬТАТ ×${results.size}",
                    color = highestRarity.color,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.4.sp
                )
                if (isFakeout) {
                    Text(
                        text = "★ КРИТИЧЕСКИЙ ПРОРЫВ ГАРАНТА! ★",
                        color = Color(0xFFFFE58F),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Spacer(Modifier.height(14.dp))

                if (results.size == 1) {
                    val res = results.first()
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        SinglePullResultCard(res, onEquip = { onEquipItem(res.item) })
                    }
                } else {
                    val sorted = remember(results) {
                        results.sortedByDescending { it.item.rarity.stars }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) {
                        items(sorted.indices.toList()) { idx ->
                            val res = sorted[idx]
                            MultiPullMiniCard(res, delayMs = idx * 45L, onEquip = { onEquipItem(res.item) })
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Text("Продолжить", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable
private fun SinglePullResultCard(
    result: GachaPullResult,
    onEquip: () -> Unit
) {
    val context = LocalContext.current
    val item = result.item
    val isFiveStar = item.rarity == GachaRarity.LEGENDARY_5
    val artResId = remember(item.id) { resolveGachaArtResId(context, item) }
    val scale = remember(result) { Animatable(0.72f) }
    LaunchedEffect(result) {
        scale.animateTo(1f, spring(dampingRatio = 0.56f, stiffness = Spring.StiffnessMediumLow))
    }

    val infinite = rememberInfiniteTransition(label = "single_card_shimmer")
    val shimmer by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "single_card_shimmer_val"
    )

    if (artResId != 0) {
        val cardShape = if (isFiveStar) RectangleShape else RoundedCornerShape(24.dp)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.73f)
                    .clip(cardShape)
                    .background(Color(0xFF06060A))
                    .then(
                        if (isFiveStar) Modifier
                        else Modifier.border(2.4.dp, item.rarity.color, cardShape)
                    )
            ) {
                GachaItemArtImage(
                    resId = artResId,
                    contentDescription = item.name,
                    decodeSizePx = 768,
                    modifier = Modifier.fillMaxSize()
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawTradingCardOrnament(
                        primaryColor = item.primaryColor,
                        goldColor = item.rarity.color,
                        shimmerPhase = shimmer,
                        isLegendary = isFiveStar
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = if (isFiveStar) 24.dp else 16.dp,
                            end = if (isFiveStar) 24.dp else 16.dp,
                            top = if (isFiveStar) 26.dp else 16.dp,
                            bottom = if (isFiveStar) 12.dp else 16.dp
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    if (isFiveStar) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (result.isNew) Color(0xFF22C55E) else Color(0xFF9333EA)
                        ) {
                            Text(
                                text = if (result.isNew) "NEW!" else "+${result.shardsAwarded} ✨",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "★".repeat(item.rarity.stars),
                                color = item.rarity.color,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Black,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    shadow = Shadow(Color.Black.copy(alpha = 0.9f), Offset(0f, 2f), 8f)
                                )
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (result.isNew) Color(0xFF22C55E) else Color(0xFF9333EA)
                            ) {
                                Text(
                                    text = if (result.isNew) "NEW!" else "+${result.shardsAwarded} ✨",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = item.name,
                            color = Color.White,
                            fontSize = 18.sp,
                            lineHeight = 20.sp,
                            letterSpacing = (-0.3).sp,
                            style = MaterialTheme.typography.titleMedium.copy(
                                shadow = Shadow(Color.Black.copy(alpha = 0.95f), Offset(0f, 2f), 8f)
                            ),
                            fontWeight = FontWeight.Black,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = item.subtitle,
                            color = Color(0xFFE2E8F0).copy(alpha = 0.90f),
                            fontSize = 10.5.sp,
                            lineHeight = 13.sp,
                            letterSpacing = (-0.1).sp,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            FilledTonalButton(
                onClick = onEquip,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Применить в плеере", fontWeight = FontWeight.Bold)
            }
        }
        return
    }

    val fallbackShape = if (isFiveStar) RectangleShape else RoundedCornerShape(24.dp)
    Surface(
        shape = fallbackShape,
        color = if (isFiveStar) Color(0xFF07080F) else Color(0xFF101526),
        border = if (isFiveStar) null else BorderStroke(2.2.dp, item.rarity.color),
        modifier = Modifier
            .fillMaxWidth(0.86f)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(
                    start = if (isFiveStar) 24.dp else 22.dp,
                    end = if (isFiveStar) 24.dp else 22.dp,
                    top = if (isFiveStar) 30.dp else 22.dp,
                    bottom = if (isFiveStar) 18.dp else 22.dp
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isFiveStar) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (result.isNew) Color(0xFF22C55E) else Color(0xFF9333EA)
                    ) {
                        Text(
                            text = if (result.isNew) "NEW!" else "+${result.shardsAwarded} ✨",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "★".repeat(item.rarity.stars),
                            color = item.rarity.color,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (result.isNew) Color(0xFF22C55E) else Color(0xFF9333EA)
                        ) {
                            Text(
                                text = if (result.isNew) "NEW!" else "+${result.shardsAwarded} ✨",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .size(100.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(item.primaryColor, item.secondaryColor))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(item.icon, null, tint = Color.White, modifier = Modifier.size(52.dp))
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = item.name,
                        color = Color.White,
                        fontSize = 19.sp,
                        lineHeight = 21.sp,
                        letterSpacing = (-0.3).sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.subtitle,
                        color = Color(0xFFCBD5E1),
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(4.dp))
                FilledTonalButton(
                    onClick = onEquip,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Применить в плеере", fontWeight = FontWeight.Bold)
                }
            }
            if (isFiveStar) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    drawArtDeco5StarFrame(
                        compact = false,
                        showTopStars = true,
                        shimmerPhase = shimmer
                    )
                }
            }
        }
    }
}

@Composable
private fun MultiPullMiniCard(
    result: GachaPullResult,
    delayMs: Long,
    onEquip: () -> Unit
) {
    val context = LocalContext.current
    val item = result.item
    val isFiveStar = item.rarity == GachaRarity.LEGENDARY_5
    val artResId = remember(item.id) { resolveGachaArtResId(context, item) }
    val alphaAnim = remember(result) { Animatable(0f) }
    val scaleAnim = remember(result) { Animatable(0.82f) }
    LaunchedEffect(result) {
        delay(delayMs)
        launch { alphaAnim.animateTo(1f, tween(180)) }
        scaleAnim.animateTo(1f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium))
    }

    val cardShape = if (isFiveStar) RectangleShape else RoundedCornerShape(16.dp)
    Surface(
        shape = cardShape,
        color = if (isFiveStar) Color(0xFF080910) else Color(0xFF101526),
        border = if (isFiveStar) null else BorderStroke(1.2.dp, item.rarity.color),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = alphaAnim.value
                scaleX = scaleAnim.value
                scaleY = scaleAnim.value
            }
            .clip(cardShape)
            .clickable(onClick = onEquip)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(if (isFiveStar) 12.dp else 10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("★".repeat(item.rarity.stars), fontSize = 11.sp, fontWeight = FontWeight.Black, color = item.rarity.color)
                    Text(
                        text = if (result.isNew) "NEW!" else "+${result.shardsAwarded}✨",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (result.isNew) Color(0xFF4ADE80) else Color(0xFFC084FC)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val thumbShape = if (isFiveStar) RectangleShape else RoundedCornerShape(8.dp)
                    Box(
                        modifier = Modifier
                            .size(width = if (artResId != 0) 38.dp else 34.dp, height = if (artResId != 0) 46.dp else 34.dp)
                            .clip(thumbShape)
                            .background(Brush.linearGradient(listOf(item.primaryColor, item.secondaryColor)))
                            .border(
                                width = if (artResId != 0) 1.dp else 0.dp,
                                color = if (artResId != 0) item.rarity.color.copy(alpha = 0.8f) else Color.Transparent,
                                shape = thumbShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (artResId != 0) {
                            GachaItemArtImage(
                                resId = artResId,
                                contentDescription = item.name,
                                decodeSizePx = 180,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(item.icon, null, tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.category.title,
                            color = Color(0xFF94A3B8),
                            fontSize = 10.sp,
                            maxLines = 1
                        )
                    }
                }
            }
            if (isFiveStar) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    drawArtDeco5StarFrame(compact = true)
                }
            }
        }
    }
}

// ==================== Интерактивный голографический просмотр карточки ====================

@Composable
private fun GachaCardInspectDialog(
    item: GachaItem,
    owned: Boolean,
    equipped: Boolean,
    onToggleEquip: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isFiveStar = item.rarity == GachaRarity.LEGENDARY_5
    val artResId = remember(item.id) { resolveGachaArtResId(context, item) }
    var targetTiltX by remember { mutableFloatStateOf(0f) }
    var targetTiltY by remember { mutableFloatStateOf(0f) }
    var isDraggingCard by remember { mutableStateOf(false) }

    val smoothTiltX by animateFloatAsState(
        targetValue = targetTiltX,
        animationSpec = if (isDraggingCard) {
            spring(dampingRatio = 0.95f, stiffness = 1200f)
        } else {
            spring(dampingRatio = 0.68f, stiffness = 340f)
        },
        label = "inspect_tilt_x"
    )
    val smoothTiltY by animateFloatAsState(
        targetValue = targetTiltY,
        animationSpec = if (isDraggingCard) {
            spring(dampingRatio = 0.95f, stiffness = 1200f)
        } else {
            spring(dampingRatio = 0.68f, stiffness = 340f)
        },
        label = "inspect_tilt_y"
    )

    val infinite = rememberInfiniteTransition(label = "inspect_foil")
    val shimmer by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "inspect_foil_val"
    )

    val cardShape = if (isFiveStar) RectangleShape else RoundedCornerShape(22.dp)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = null,
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(if (artResId != 0 || isFiveStar) 0.72f else 0.82f)
                        .graphicsLayer {
                            rotationY = smoothTiltX * 18f
                            rotationX = -smoothTiltY * 15f
                            cameraDistance = 14f * density
                        }
                        .clip(cardShape)
                        .background(Color(0xFF06060A))
                        .then(
                            if (isFiveStar) Modifier
                            else Modifier.border(2.2.dp, item.rarity.color, cardShape)
                        )
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { isDraggingCard = true },
                                onDragEnd = {
                                    isDraggingCard = false
                                    targetTiltX = 0f
                                    targetTiltY = 0f
                                },
                                onDragCancel = {
                                    isDraggingCard = false
                                    targetTiltX = 0f
                                    targetTiltY = 0f
                                }
                            ) { change, drag ->
                                change.consume()
                                targetTiltX = (targetTiltX + drag.x / 170f).coerceIn(-1f, 1f)
                                targetTiltY = (targetTiltY + drag.y / 170f).coerceIn(-1f, 1f)
                            }
                        }
                ) {
                    if (artResId != 0) {
                        // В покое — 1:1 кристально чёткий HD-арт; 3D-параллакс включается мягко только при вращении
                        GachaItemArtImage(
                            resId = artResId,
                            contentDescription = item.name,
                            decodeSizePx = 1440,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val mag = hypot(smoothTiltX, smoothTiltY).coerceIn(0f, 1f)
                                    val s = 1f + mag * 0.08f
                                    scaleX = s
                                    scaleY = s
                                    translationX = -smoothTiltX * 13.dp.toPx() * mag
                                    translationY = -smoothTiltY * 13.dp.toPx() * mag
                                }
                        )
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawTradingCardOrnament(
                                primaryColor = item.primaryColor,
                                goldColor = item.rarity.color,
                                tiltX = smoothTiltX,
                                tiltY = smoothTiltY,
                                shimmerPhase = shimmer,
                                isLegendary = isFiveStar
                            )
                        }
                    } else {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val tiltMag = hypot(smoothTiltX, smoothTiltY).coerceIn(0f, 1f)
                            val glareFactor = ((tiltMag - 0.02f) / 0.98f).coerceIn(0f, 1f)
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = if (isFiveStar) {
                                        listOf(Color(0xFF06070C), item.secondaryColor.copy(alpha = 0.28f), Color(0xFF05060A))
                                    } else {
                                        listOf(Color(0xFF0A0F1F), item.secondaryColor.copy(alpha = 0.55f), Color(0xFF0B1020))
                                    },
                                    start = Offset(0f, 0f),
                                    end = Offset(size.width, size.height)
                                )
                            )
                            if (glareFactor > 0.005f) {
                                val shineX = size.width * (0.5f + smoothTiltX * 0.45f)
                                val shineY = size.height * (0.45f + smoothTiltY * 0.45f)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = 0.30f * glareFactor),
                                            item.primaryColor.copy(alpha = 0.24f * glareFactor),
                                            Color.Transparent
                                        ),
                                        center = Offset(shineX, shineY),
                                        radius = size.width * 0.72f
                                    ),
                                    radius = size.width * 0.72f,
                                    center = Offset(shineX, shineY)
                                )
                            }
                            if (isFiveStar) {
                                drawArtDeco5StarFrame(
                                    compact = false,
                                    showTopStars = true,
                                    tiltX = smoothTiltX,
                                    tiltY = smoothTiltY,
                                    shimmerPhase = shimmer
                                )
                            }
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = if (isFiveStar) 22.dp else 16.dp,
                                end = if (isFiveStar) 22.dp else 16.dp,
                                top = if (isFiveStar) 18.dp else 14.dp,
                                bottom = if (isFiveStar) 9.dp else 14.dp
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (!isFiveStar) {
                            Text(
                                text = "★".repeat(item.rarity.stars),
                                color = item.rarity.color,
                                fontWeight = FontWeight.Black,
                                fontSize = 15.sp,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    shadow = Shadow(Color.Black.copy(alpha = 0.9f), Offset(0f, 2f), 8f)
                                )
                            )
                        } else {
                            Spacer(Modifier.height(1.dp))
                        }
                        if (artResId == 0) {
                            Box(
                                modifier = Modifier
                                    .size(92.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(item.primaryColor, item.secondaryColor))),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(item.icon, null, tint = Color.White, modifier = Modifier.size(48.dp))
                            }
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = item.name,
                                color = Color.White,
                                fontSize = 18.sp,
                                lineHeight = 20.sp,
                                letterSpacing = (-0.3).sp,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    shadow = Shadow(Color.Black.copy(alpha = 0.95f), Offset(0f, 2f), 8f)
                                ),
                                fontWeight = FontWeight.Black,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(1.dp))
                            Text(
                                text = item.subtitle,
                                color = Color(0xFFE2E8F0).copy(alpha = 0.90f),
                                fontSize = 10.5.sp,
                                lineHeight = 13.sp,
                                letterSpacing = (-0.1).sp,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (owned) {
                    Button(
                        onClick = onToggleEquip,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (equipped) "Вернуть Тёмную тему" else "Применить в плеере",
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    Text(
                        text = "Выбей в баннере или выкупи в Обменнике за ${item.rarity.shopShardPrice} ✨",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } }
    )
}

@Composable
private fun GachaHistoryAndRatesDialog(
    state: GachaState,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Шансы и история круток") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "• 5★ Легендарные карты: 100%\n" +
                            "• Дубликат 5★ карты → +200 ✨ для Обменника",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider()
                if (state.history.isEmpty()) {
                    Text("История пока пуста — сделай первую крутку!", style = MaterialTheme.typography.bodySmall)
                } else {
                    state.history.take(25).forEach { h ->
                        val item = GachaCatalog.find(h.itemId)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item?.name ?: h.itemId,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (h.rarity.stars >= 4) FontWeight.Bold else FontWeight.Normal,
                                color = h.rarity.color,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${h.rarity.stars}★" + if (h.wasNew) " NEW" else "",
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } }
    )
}

private fun triggerGachaVibe(context: Context, rarity: GachaRarity) {
    runCatching {
        val effect = when (rarity) {
            GachaRarity.RARE_3 -> VibrationEffect.createOneShot(24L, 110)
            GachaRarity.EPIC_4 -> VibrationEffect.createWaveform(longArrayOf(0L, 35L, 35L, 55L), intArrayOf(0, 150, 0, 210), -1)
            GachaRarity.LEGENDARY_5 -> VibrationEffect.createWaveform(longArrayOf(0L, 45L, 30L, 65L, 30L, 110L), intArrayOf(0, 180, 0, 220, 0, 255), -1)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator?.vibrate(effect)
        } else {
            @Suppress("DEPRECATION")
            val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            v?.vibrate(effect)
        }
    }
}