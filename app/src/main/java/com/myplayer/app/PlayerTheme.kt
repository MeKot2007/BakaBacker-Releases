package com.myplayer.app

import android.app.Activity
import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// Фирменные цвета хроматической аберрации (стиль TikTok / RGB-сдвиг)
internal val GlitchCyan = Color(0xFF00F2EA)
internal val GlitchMagenta = Color(0xFFFF0050)

/**
 * Актуальный флаг сочной палитры для общих хелперов тем (включая GameTheme.kt и мини-игры),
 * чтобы игры автоматически подхватывали сочные цвета без изменения их сигнатур.
 */
internal object VividThemeRuntime {
    @Volatile
    var isVivid: Boolean = false
}

val LocalIsGlitchTheme = staticCompositionLocalOf { false }
val LocalIsVividTheme = staticCompositionLocalOf { false }
val LocalBackgroundCoverActive = staticCompositionLocalOf { false }

enum class AppTheme(
    val title: String,
    val description: String,
    val previewBg: Color,
    val previewAccent: Color,
    val isLight: Boolean = false
) {
    MIKU("Hatsune Miku", "Бирюзовый неон и тёмный графит", Color(0xFF0E1416), Color(0xFF39C5BB)),
    TETO("Kasane Teto", "Алый химера-акцент на тёмной базе", Color(0xFF150E11), Color(0xFFE63956)),
    GUMI("GUMI", "Яркий лайм и тёплый оранжевый акцент", Color(0xFF101510), Color(0xFF69E050)),
    NERU("Akita Neru", "Золотисто-жёлтый на тёмном обсидиане", Color(0xFF14130E), Color(0xFFF5C518)),
    UTA("Uta Utane", "Фиолетовый неон и глубокий аметист (Defoko)", Color(0xFF120D18), Color(0xFFA855F7)),
    REI("Adachi Rei", "Оранжевый неон и тёмный кибер-графит", Color(0xFF16110D), Color(0xFFFF7A18)),
    DARK("Тёмная", "Спокойный графитовый минимализм", Color(0xFF121214), Color(0xFFE4E4E7)),
    LIGHT("Светлая", "Чистый белый минимализм", Color(0xFFFAFAFA), Color(0xFF18181B), isLight = true),
    SEPIA("Тёплая бумага", "Мягкий бежевый оттенок для глаз", Color(0xFFF6F1E7), Color(0xFF3E3125), isLight = true),
    GLITCH("G L I T C H // ▓░", "Чёрно-белая база с хроматической аберрацией", Color(0xFF050508), Color.White);

    val requiresSecretBossVictory: Boolean
        get() = this == GLITCH

    val gachaCardId: String?
        get() = when (this) {
            MIKU -> "card_digital_diva"
            TETO -> "card_crimson_chimera"
            GUMI -> "card_wave_keeper"
            NERU -> "card_light_lord"
            UTA -> "card_echo_defoko"
            REI -> "card_cyber_rei"
            else -> null
        }

    fun isUnlocked(ownedGachaCardIds: Set<String>, isGlitchUnlocked: Boolean): Boolean = when {
        requiresSecretBossVictory -> isGlitchUnlocked
        gachaCardId != null -> gachaCardId in ownedGachaCardIds
        else -> true
    }

    val supportsVivid: Boolean
        get() = this == MIKU || this == TETO || this == GUMI || this == NERU || this == UTA || this == REI

    val vividAccent: Color
        get() = when (this) {
            MIKU -> Color(0xFF00FFE5)
            TETO -> Color(0xFFFF0000)
            GUMI -> Color(0xFF00FF00)
            NERU -> Color(0xFFFFEA00)
            UTA -> Color(0xFF9D00FF)
            REI -> Color(0xFFFF5500)
            else -> previewAccent
        }

    fun previewAccentFor(amoledBlack: Boolean, vivid: Boolean = VividThemeRuntime.isVivid): Color = when {
        vivid && supportsVivid -> vividAccent
        amoledBlack && this == LIGHT -> Color.White
        amoledBlack && this == SEPIA -> Color(0xFFE8D5B5)
        else -> previewAccent
    }
}

enum class CoverStyle(val title: String, val description: String) {
    FULL_SQUARE("Квадрат", "Крупная квадратная обложка без рамок"),
    GRADIENT("Градиент", "Максимальный квадрат от верха с плавным переходом в фон"),
    VINYL("Винил", "Круглая пластинка с плавным вращением"),
    FRAMED("Карточка", "Обложка в аккуратной рамке с акцентом темы")
}

enum class ControlsLayout(val title: String, val description: String) {
    EXPRESSIVE("Expressive (Капсулы)", "Крупные капсульные кнопки в стиле Material Expressive"),
    SPOTIFY("Spotify", "Классический ряд с большой круглой кнопкой Play"),
    YANDEX("Яндекс Музыка", "Крупные Play/Prev/Next в центре и нижняя панель режимов"),
    SALT_PLAYER("Salt Player", "Название сверху, мягкий фон под обложку и минималистичные кнопки"),
    STELLIO("Stellio Player", "Чёрная база, контурная кнопка паузы и волна-спектрограмма"),
    OTO_MUSIC("Oto Music", "Крупная обложка, бейдж качества и чистая нижняя панель"),
    AIMP("AIMP", "Симметричная волна, светящийся Play, альбом и быстрые кнопки")
}

enum class CoverSwipeDirection(val title: String, val description: String) {
    HORIZONTAL("Справа ↔ Слева", "Свайп влево — следующий трек, вправо — предыдущий"),
    VERTICAL("Снизу ↕ Сверху", "Свайп снизу вверх — следующий трек, сверху вниз — предыдущий")
}

enum class AlbumViewStyle(val title: String, val description: String) {
    GRID_2("Сетка 2 колонки", "Крупные квадратные обложки альбомов"),
    GRID_3("Сетка 3 колонки", "Компактная плитка — больше альбомов на экране"),
    LIST("Список", "Вертикальные строки с обложкой слева")
}

enum class TrackViewStyle(val title: String, val description: String) {
    LIST("Обычный список", "Классический список треков с обложками"),
    COMPACT_LIST("Компактный список", "Меньше отступы и обложка — больше треков на экране"),
    GRID_2("Сетка 2 колонки", "Крупные карточки треков с квадратными обложками")
}

data class AppearanceSettings(
    val appTheme: AppTheme = AppTheme.DARK,
    val amoledBlack: Boolean = false,
    val vividTheme: Boolean = false,
    val backgroundCoverEnabled: Boolean = false,
    val coverStyle: CoverStyle = CoverStyle.FULL_SQUARE,
    val controlsLayout: ControlsLayout = ControlsLayout.EXPRESSIVE,
    val coverSwipeDirection: CoverSwipeDirection = CoverSwipeDirection.HORIZONTAL,
    val albumViewStyle: AlbumViewStyle = AlbumViewStyle.GRID_2,
    val trackViewStyle: TrackViewStyle = TrackViewStyle.LIST,
    val gameTheme: GameTheme = GameTheme.NEON,
    val gameSecondaryTheme: AppTheme = AppTheme.TETO
)

private val Context.settingsDataStore by preferencesDataStore(name = "player_settings")

object ThemeStorage {
    private val THEME_KEY = stringPreferencesKey("selected_theme")
    private val AMOLED_BLACK_KEY = booleanPreferencesKey("amoled_black_background")
    private val VIVID_THEME_KEY = booleanPreferencesKey("vivid_theme_mode")
    private val BACKGROUND_COVER_KEY = booleanPreferencesKey("background_cover_enabled")
    private val COVER_STYLE_KEY = stringPreferencesKey("selected_cover_style")
    private val CONTROLS_LAYOUT_KEY = stringPreferencesKey("selected_controls_layout")
    private val COVER_SWIPE_KEY = stringPreferencesKey("selected_cover_swipe_direction")
    private val ALBUM_VIEW_STYLE_KEY = stringPreferencesKey("selected_album_view_style")
    private val TRACK_VIEW_STYLE_KEY = stringPreferencesKey("selected_track_view_style")
    private val GAME_THEME_KEY = stringPreferencesKey("selected_game_theme")
    private val GAME_SECONDARY_THEME_KEY = stringPreferencesKey("selected_game_secondary_theme")

    fun getAppearanceFlow(context: Context): Flow<AppearanceSettings> =
        context.settingsDataStore.data.map { p ->
            val rawTheme = p[THEME_KEY]
            val wasLegacyAmoled = rawTheme == "AMOLED"
            val resolvedTheme = if (wasLegacyAmoled) {
                AppTheme.DARK
            } else {
                AppTheme.entries.firstOrNull { it.name == rawTheme } ?: AppTheme.DARK
            }
            val resolvedAmoled = p[AMOLED_BLACK_KEY] ?: wasLegacyAmoled
            val resolvedVivid = (p[VIVID_THEME_KEY] ?: false) && resolvedTheme.supportsVivid
            VividThemeRuntime.isVivid = resolvedVivid

            AppearanceSettings(
                appTheme = resolvedTheme,
                amoledBlack = resolvedAmoled,
                vividTheme = resolvedVivid,
                backgroundCoverEnabled = p[BACKGROUND_COVER_KEY] ?: false,
                coverStyle = CoverStyle.entries.firstOrNull { it.name == p[COVER_STYLE_KEY] } ?: CoverStyle.FULL_SQUARE,
                controlsLayout = ControlsLayout.entries.firstOrNull { it.name == p[CONTROLS_LAYOUT_KEY] } ?: ControlsLayout.EXPRESSIVE,
                coverSwipeDirection = CoverSwipeDirection.entries.firstOrNull { it.name == p[COVER_SWIPE_KEY] } ?: CoverSwipeDirection.HORIZONTAL,
                albumViewStyle = AlbumViewStyle.entries.firstOrNull { it.name == p[ALBUM_VIEW_STYLE_KEY] } ?: AlbumViewStyle.GRID_2,
                trackViewStyle = TrackViewStyle.entries.firstOrNull { it.name == p[TRACK_VIEW_STYLE_KEY] } ?: TrackViewStyle.LIST,
                gameTheme = GameTheme.entries.firstOrNull { it.name == p[GAME_THEME_KEY] } ?: GameTheme.NEON,
                gameSecondaryTheme = AppTheme.entries.firstOrNull { it.name == p[GAME_SECONDARY_THEME_KEY] } ?: AppTheme.TETO
            )
        }

    suspend fun saveTheme(context: Context, theme: AppTheme) {
        VividThemeRuntime.isVivid = false
        context.settingsDataStore.edit {
            it[THEME_KEY] = theme.name
            it[VIVID_THEME_KEY] = false
        }
    }

    suspend fun saveVividTheme(context: Context, enabled: Boolean) {
        VividThemeRuntime.isVivid = enabled
        context.settingsDataStore.edit { it[VIVID_THEME_KEY] = enabled }
    }

    suspend fun saveAmoledBlack(context: Context, enabled: Boolean) {
        context.settingsDataStore.edit { it[AMOLED_BLACK_KEY] = enabled }
    }

    suspend fun saveBackgroundCoverEnabled(context: Context, enabled: Boolean) {
        context.settingsDataStore.edit { it[BACKGROUND_COVER_KEY] = enabled }
    }

    suspend fun saveCoverStyle(context: Context, style: CoverStyle) {
        context.settingsDataStore.edit { it[COVER_STYLE_KEY] = style.name }
    }

    suspend fun saveControlsLayout(context: Context, layout: ControlsLayout) {
        context.settingsDataStore.edit { it[CONTROLS_LAYOUT_KEY] = layout.name }
    }

    suspend fun saveCoverSwipeDirection(context: Context, direction: CoverSwipeDirection) {
        context.settingsDataStore.edit { it[COVER_SWIPE_KEY] = direction.name }
    }

    suspend fun saveAlbumViewStyle(context: Context, style: AlbumViewStyle) {
        context.settingsDataStore.edit { it[ALBUM_VIEW_STYLE_KEY] = style.name }
    }

    suspend fun saveTrackViewStyle(context: Context, style: TrackViewStyle) {
        context.settingsDataStore.edit { it[TRACK_VIEW_STYLE_KEY] = style.name }
    }

    suspend fun saveGameTheme(context: Context, theme: GameTheme) {
        context.settingsDataStore.edit { it[GAME_THEME_KEY] = theme.name }
    }

    suspend fun saveGameSecondaryTheme(context: Context, theme: AppTheme) {
        context.settingsDataStore.edit { it[GAME_SECONDARY_THEME_KEY] = theme.name }
    }
}

private val MikuColors = darkColorScheme(
    primary = Color(0xFF39C5BB), onPrimary = Color(0xFF051A19), secondary = Color(0xFFE12885), onSecondary = Color.White,
    background = Color(0xFF0E1416), onBackground = Color(0xFFECF7F6), surface = Color(0xFF141D20), onSurface = Color(0xFFECF7F6),
    surfaceVariant = Color(0xFF1E2C30), onSurfaceVariant = Color(0xFF8AA8A6)
)
private val MikuVividColors = darkColorScheme(
    primary = Color(0xFF00FFE5), onPrimary = Color(0xFF001A17), secondary = Color(0xFFFF0099), onSecondary = Color.White,
    background = Color(0xFF081415), onBackground = Color(0xFFE8FFFD), surface = Color(0xFF0E2022), onSurface = Color(0xFFE8FFFD),
    surfaceVariant = Color(0xFF153438), onSurfaceVariant = Color(0xFF7CEEE3)
)
private val TetoColors = darkColorScheme(
    primary = Color(0xFFE63956), onPrimary = Color.White, secondary = Color(0xFFFFB3C1), onSecondary = Color(0xFF2B0B13),
    background = Color(0xFF150E11), onBackground = Color(0xFFFAEDF0), surface = Color(0xFF1F1519), onSurface = Color(0xFFFAEDF0),
    surfaceVariant = Color(0xFF2E1E24), onSurfaceVariant = Color(0xFFB7929C)
)
private val TetoVividColors = darkColorScheme(
    primary = Color(0xFFFF0000), onPrimary = Color.White, secondary = Color(0xFFFF4D4D), onSecondary = Color(0xFF220000),
    background = Color(0xFF160808), onBackground = Color(0xFFFFF0F0), surface = Color(0xFF220C0C), onSurface = Color(0xFFFFF0F0),
    surfaceVariant = Color(0xFF381212), onSurfaceVariant = Color(0xFFE38A8A)
)
private val GumiColors = darkColorScheme(
    primary = Color(0xFF69E050), onPrimary = Color(0xFF091B06), secondary = Color(0xFFFF8C42), onSecondary = Color(0xFF241000),
    background = Color(0xFF101510), onBackground = Color(0xFFEFF7EE), surface = Color(0xFF172017), onSurface = Color(0xFFEFF7EE),
    surfaceVariant = Color(0xFF233023), onSurfaceVariant = Color(0xFF91AB8F)
)
private val GumiVividColors = darkColorScheme(
    primary = Color(0xFF00FF00), onPrimary = Color(0xFF001C00), secondary = Color(0xFFFF6A00), onSecondary = Color(0xFF1F0A00),
    background = Color(0xFF081608), onBackground = Color(0xFFECFFEC), surface = Color(0xFF0E230E), onSurface = Color(0xFFECFFEC),
    surfaceVariant = Color(0xFF163816), onSurfaceVariant = Color(0xFF82E682)
)
private val NeruColors = darkColorScheme(
    primary = Color(0xFFF5C518), onPrimary = Color(0xFF1C1602), secondary = Color(0xFFFFE074), onSecondary = Color(0xFF241C00),
    background = Color(0xFF14130E), onBackground = Color(0xFFF9F6EB), surface = Color(0xFF1E1C14), onSurface = Color(0xFFF9F6EB),
    surfaceVariant = Color(0xFF2C291D), onSurfaceVariant = Color(0xFFB5AC8D)
)
private val NeruVividColors = darkColorScheme(
    primary = Color(0xFFFFEA00), onPrimary = Color(0xFF1A1700), secondary = Color(0xFFFFF44F), onSecondary = Color(0xFF1F1C00),
    background = Color(0xFF161407), onBackground = Color(0xFFFFFDE6), surface = Color(0xFF221F0B), onSurface = Color(0xFFFFFDE6),
    surfaceVariant = Color(0xFF383211), onSurfaceVariant = Color(0xFFE5DA7A)
)
private val UtaColors = darkColorScheme(
    primary = Color(0xFFA855F7), onPrimary = Color.White, secondary = Color(0xFFD8B4FE), onSecondary = Color(0xFF230E3B),
    background = Color(0xFF120D18), onBackground = Color(0xFFF5EEFF), surface = Color(0xFF1B1424), onSurface = Color(0xFFF5EEFF),
    surfaceVariant = Color(0xFF291F36), onSurfaceVariant = Color(0xFFA794BD)
)
private val UtaVividColors = darkColorScheme(
    primary = Color(0xFF9D00FF), onPrimary = Color.White, secondary = Color(0xFFD500FF), onSecondary = Color.White,
    background = Color(0xFF11071A), onBackground = Color(0xFFF7ECFF), surface = Color(0xFF1B0C29), onSurface = Color(0xFFF7ECFF),
    surfaceVariant = Color(0xFF2E1447), onSurfaceVariant = Color(0xFFC88FFF)
)
private val ReiColors = darkColorScheme(
    primary = Color(0xFFFF7A18), onPrimary = Color(0xFF210E00), secondary = Color(0xFFFFB26B), onSecondary = Color(0xFF2A1200),
    background = Color(0xFF16110D), onBackground = Color(0xFFFFF4EC), surface = Color(0xFF211913), onSurface = Color(0xFFFFF4EC),
    surfaceVariant = Color(0xFF31241B), onSurfaceVariant = Color(0xFFC2A38C)
)
private val ReiVividColors = darkColorScheme(
    primary = Color(0xFFFF5500), onPrimary = Color.White, secondary = Color(0xFFFF9500), onSecondary = Color(0xFF210B00),
    background = Color(0xFF180C06), onBackground = Color(0xFFFFF3EC), surface = Color(0xFF26130A), onSurface = Color(0xFFFFF3EC),
    surfaceVariant = Color(0xFF3D1E0F), onSurfaceVariant = Color(0xFFF0A27A)
)
private val DarkMinimalColors = darkColorScheme(
    primary = Color(0xFFE4E4E7), onPrimary = Color(0xFF121214), background = Color(0xFF121214), onBackground = Color(0xFFF4F4F5),
    surface = Color(0xFF1B1B1F), onSurface = Color(0xFFF4F4F5), surfaceVariant = Color(0xFF27272C), onSurfaceVariant = Color(0xFFA1A1AA)
)
private val LightMinimalColors = lightColorScheme(
    primary = Color(0xFF18181B), onPrimary = Color.White, background = Color(0xFFFAFAFA), onBackground = Color(0xFF18181B),
    surface = Color.White, onSurface = Color(0xFF18181B), surfaceVariant = Color(0xFFECECEF), onSurfaceVariant = Color(0xFF71717A)
)
private val SepiaMinimalColors = lightColorScheme(
    primary = Color(0xFF3E3125), onPrimary = Color(0xFFF6F1E7), background = Color(0xFFF6F1E7), onBackground = Color(0xFF2C221A),
    surface = Color(0xFFEFE8DA), onSurface = Color(0xFF2C221A), surfaceVariant = Color(0xFFE3D8C5), onSurfaceVariant = Color(0xFF756553)
)

// Чёрно-белая база; циан и маджента используются именно как хроматический сдвиг вокруг элементов
private val GlitchBaseColors = darkColorScheme(
    primary = Color.White,
    onPrimary = Color(0xFF050508),
    secondary = GlitchCyan,
    onSecondary = Color(0xFF050508),
    tertiary = GlitchMagenta,
    onTertiary = Color.White,
    background = Color(0xFF050508),
    onBackground = Color(0xFFF7F8FA),
    surface = Color(0xFF0D0D12),
    onSurface = Color(0xFFF7F8FA),
    surfaceVariant = Color(0xFF181820),
    onSurfaceVariant = Color(0xFF9A9FA8)
)

private val LightOnAmoledColors = darkColorScheme(
    primary = Color.White, onPrimary = Color.Black, secondary = Color(0xFFD4D4D8), onSecondary = Color.Black,
    background = Color.Black, onBackground = Color.White, surface = Color(0xFF0C0C0E), onSurface = Color.White,
    surfaceVariant = Color(0xFF1A1A1F), onSurfaceVariant = Color(0xFFA1A1AA)
)
private val SepiaOnAmoledColors = darkColorScheme(
    primary = Color(0xFFE8D5B5), onPrimary = Color(0xFF1C150C), secondary = Color(0xFFCBB18B), onSecondary = Color(0xFF1C150C),
    background = Color.Black, onBackground = Color(0xFFF6F1E7), surface = Color(0xFF0D0B08), onSurface = Color(0xFFF6F1E7),
    surfaceVariant = Color(0xFF1D1812), onSurfaceVariant = Color(0xFFB5A48E)
)

fun appThemeColorScheme(
    appTheme: AppTheme,
    amoledBlack: Boolean = false,
    vividTheme: Boolean = VividThemeRuntime.isVivid
): ColorScheme {
    val useVivid = vividTheme && appTheme.supportsVivid
    val baseScheme = when (appTheme) {
        AppTheme.MIKU -> if (useVivid) MikuVividColors else MikuColors
        AppTheme.TETO -> if (useVivid) TetoVividColors else TetoColors
        AppTheme.GUMI -> if (useVivid) GumiVividColors else GumiColors
        AppTheme.NERU -> if (useVivid) NeruVividColors else NeruColors
        AppTheme.UTA -> if (useVivid) UtaVividColors else UtaColors
        AppTheme.REI -> if (useVivid) ReiVividColors else ReiColors
        AppTheme.DARK -> DarkMinimalColors
        AppTheme.LIGHT -> LightMinimalColors
        AppTheme.SEPIA -> SepiaMinimalColors
        AppTheme.GLITCH -> GlitchBaseColors
    }

    return if (!amoledBlack) {
        baseScheme
    } else {
        when (appTheme) {
            AppTheme.LIGHT -> LightOnAmoledColors
            AppTheme.SEPIA -> SepiaOnAmoledColors
            else -> baseScheme.copy(
                background = Color.Black,
                onBackground = Color.White,
                surface = Color(0xFF0A0A0C),
                onSurface = Color.White,
                surfaceVariant = lerp(Color.Black, baseScheme.surfaceVariant, 0.56f),
                onSurfaceVariant = lerp(baseScheme.onSurfaceVariant, Color.White, 0.16f)
            )
        }
    }
}

@Composable
fun MinimalPlayerTheme(
    appTheme: AppTheme,
    amoledBlack: Boolean = false,
    vividTheme: Boolean = false,
    isAnimationActive: Boolean = true,
    content: @Composable () -> Unit
) {
    // Статичная ColorScheme без покадровых рекомпозиций всего дерева Compose
    val effectiveVivid = vividTheme && appTheme.supportsVivid
    VividThemeRuntime.isVivid = effectiveVivid
    val colorScheme = remember(appTheme, amoledBlack, effectiveVivid) {
        appThemeColorScheme(appTheme, amoledBlack, effectiveVivid)
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val effectiveLightBars = appTheme.isLight && !amoledBlack
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = effectiveLightBars
                isAppearanceLightNavigationBars = effectiveLightBars
            }
        }
    }
    CompositionLocalProvider(
        LocalIsGlitchTheme provides (appTheme == AppTheme.GLITCH),
        LocalIsVividTheme provides effectiveVivid
    ) {
        MaterialTheme(colorScheme = colorScheme, content = content)
    }
}

/**
 * Рисует статичную хроматическую аберрацию (циан слева-сверху, маджента справа-снизу) позади фигуры.
 * Нулевая нагрузка на CPU/GPU (нет анимаций и лишних рекомпозиций).
 */
fun Modifier.chromaticSplitShape(
    enabled: Boolean,
    shape: Shape,
    offsetDp: Dp = 2.5.dp,
    alpha: Float = 0.92f
): Modifier {
    if (!enabled) return this
    return this.drawBehind {
        val shift = offsetDp.toPx()
        val outline = shape.createOutline(size, layoutDirection, this)
        translate(left = -shift, top = -shift * 0.35f) {
            drawOutline(outline = outline, color = GlitchCyan.copy(alpha = alpha))
        }
        translate(left = shift, top = shift * 0.35f) {
            drawOutline(outline = outline, color = GlitchMagenta.copy(alpha = alpha))
        }
    }
}

/**
 * Текст с эффектом хроматической аберрации (циан слева, маджента справа, белый центр) для темы GLITCH.
 */
@Composable
fun ChromaticGlitchText(
    text: String,
    style: TextStyle,
    color: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    offsetDp: Dp = 1.6.dp
) {
    if (!enabled) {
        Text(
            text = text,
            style = style,
            fontWeight = fontWeight,
            color = color,
            maxLines = maxLines,
            overflow = overflow,
            modifier = modifier
        )
        return
    }
    Box(modifier = modifier) {
        Text(
            text = text,
            style = style,
            fontWeight = fontWeight,
            color = GlitchCyan.copy(alpha = 0.88f),
            maxLines = maxLines,
            overflow = overflow,
            modifier = Modifier.offset(x = -offsetDp, y = (-0.4).dp)
        )
        Text(
            text = text,
            style = style,
            fontWeight = fontWeight,
            color = GlitchMagenta.copy(alpha = 0.88f),
            maxLines = maxLines,
            overflow = overflow,
            modifier = Modifier.offset(x = offsetDp, y = 0.4.dp)
        )
        Text(
            text = text,
            style = style,
            fontWeight = fontWeight,
            color = color,
            maxLines = maxLines,
            overflow = overflow
        )
    }
}

private data class ChromaticSlice(
    val yFrac: Float,
    val xFrac: Float,
    val wFrac: Float,
    val heightPx: Float,
    val shiftPx: Float,
    val alpha: Float
)

/**
 * Лёгкий оверлей хроматической аберрации (циан слева / маджента справа, стиль TikTok) для темы GLITCH.
 * Работает короткими редкими всплесками и 95% времени не потребляет CPU и не вызывает перерисовок.
 */
@Composable
fun GlitchThemeAmbientOverlay(
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    if (!enabled) return

    var activeSlices by remember { mutableStateOf<List<ChromaticSlice>>(emptyList()) }

    LaunchedEffect(Unit) {
        val rng = Random(System.nanoTime())
        while (isActive) {
            // Спокойная пауза — 0 перерисовок и 0% нагрузки на GPU/CPU
            delay(rng.nextLong(2200L, 4200L))

            // Короткий 2-шаговый хроматический глитч-сдвиг (~140 мс суммарно)
            val steps = if (rng.nextFloat() < 0.45f) 3 else 2
            repeat(steps) {
                val count = rng.nextInt(2, 5)
                activeSlices = List(count) {
                    val wFrac = 0.22f + rng.nextFloat() * 0.58f
                    ChromaticSlice(
                        yFrac = 0.06f + rng.nextFloat() * 0.88f,
                        xFrac = rng.nextFloat() * (1f - wFrac),
                        wFrac = wFrac,
                        heightPx = 2f + rng.nextFloat() * 7f,
                        shiftPx = 5f + rng.nextFloat() * 11f,
                        alpha = 0.14f + rng.nextFloat() * 0.14f
                    )
                }
                delay(rng.nextLong(42L, 72L))
            }
            activeSlices = emptyList()
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        // Статичная едва заметная хроматическая кромка по бокам экрана (циан слева, маджента справа)
        val edgeW = 6.dp.toPx()
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(GlitchCyan.copy(alpha = 0.14f), Color.Transparent),
                startX = 0f,
                endX = edgeW
            ),
            topLeft = Offset.Zero,
            size = Size(edgeW, h)
        )
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, GlitchMagenta.copy(alpha = 0.14f)),
                startX = w - edgeW,
                endX = w
            ),
            topLeft = Offset(w - edgeW, 0f),
            size = Size(edgeW, h)
        )

        // Всплески хроматической аберрации (раздвоение циан ← белый → маджента)
        if (activeSlices.isNotEmpty()) {
            for (s in activeSlices) {
                val barX = s.xFrac * w
                val barY = s.yFrac * h
                val barW = s.wFrac * w
                val barH = s.heightPx
                val shift = s.shiftPx

                // Левый циановый канал
                drawRect(
                    color = GlitchCyan.copy(alpha = s.alpha),
                    topLeft = Offset((barX - shift).coerceAtLeast(0f), barY),
                    size = Size(barW, barH)
                )
                // Правый маджентовый канал
                drawRect(
                    color = GlitchMagenta.copy(alpha = s.alpha),
                    topLeft = Offset((barX + shift).coerceAtMost((w - barW).coerceAtLeast(0f)), barY + 1.5f),
                    size = Size(barW, barH)
                )
                // Тонкая белая сердцевина на пересечении каналов
                drawRect(
                    color = Color.White.copy(alpha = s.alpha * 0.45f),
                    topLeft = Offset(barX, barY + barH * 0.35f),
                    size = Size(barW * 0.85f, (barH * 0.3f).coerceAtLeast(1f))
                )
            }
        }
    }
}

private data class PaintDropParticle(
    val angleRad: Float,
    val reachFrac: Float,
    val radiusDp: Float,
    val shadeType: Int,
    val hasStreak: Boolean,
    val dripDp: Float,
    val wobblePhase: Float
)

private data class PaintSplatMark(
    val angleRad: Float,
    val reachFrac: Float,
    val coreRadiusDp: Float,
    val dripDp: Float,
    val satAngles: List<Float>,
    val satDists: List<Float>,
    val satRadii: List<Float>
)

/**
 * Полноэкранный эффект взрыва разбрызгавшейся краски при активации сочной версии темы (5 тапов).
 */
@Composable
fun PaintSplatterExplosionOverlay(
    color: Color,
    triggerId: Int,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progress = remember(triggerId) { Animatable(0f) }

    val (drops, splats) = remember(triggerId) {
        val rng = Random(triggerId * 7919 + 1337)
        val generatedDrops = List(46) { idx ->
            val baseAngle = (idx.toFloat() / 46f) * (2f * PI.toFloat())
            PaintDropParticle(
                angleRad = baseAngle + (rng.nextFloat() - 0.5f) * 0.24f,
                reachFrac = 0.22f + rng.nextFloat() * 0.86f,
                radiusDp = 3.5f + rng.nextFloat() * 14f,
                shadeType = rng.nextInt(3),
                hasStreak = rng.nextFloat() < 0.62f,
                dripDp = 8f + rng.nextFloat() * 34f,
                wobblePhase = rng.nextFloat() * 6.28f
            )
        }
        val generatedSplats = List(11) { idx ->
            val a = (idx.toFloat() / 11f) * (2f * PI.toFloat()) + (rng.nextFloat() - 0.5f) * 0.32f
            val coreR = 11f + rng.nextFloat() * 17f
            val satCount = rng.nextInt(4, 7)
            PaintSplatMark(
                angleRad = a,
                reachFrac = 0.16f + rng.nextFloat() * 0.62f,
                coreRadiusDp = coreR,
                dripDp = 16f + rng.nextFloat() * 44f,
                satAngles = List(satCount) { rng.nextFloat() * 2f * PI.toFloat() },
                satDists = List(satCount) { coreR * (0.85f + rng.nextFloat() * 0.95f) },
                satRadii = List(satCount) { coreR * (0.22f + rng.nextFloat() * 0.34f) }
            )
        }
        generatedDrops to generatedSplats
    }

    LaunchedEffect(triggerId) {
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 980, easing = LinearEasing)
        )
        onFinished()
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val p = progress.value
        if (p <= 0f || p >= 1f) return@Canvas

        val cx = size.width * 0.5f
        val cy = size.height * 0.48f
        val maxReach = maxOf(size.width, size.height) * 0.58f

        val brightColor = lerp(color, Color.White, 0.36f)
        val deepColor = lerp(color, Color.Black, 0.22f)

        // 1) Мгновенная вспышка и ударная волна краски
        if (p < 0.34f) {
            val flashT = (p / 0.34f).coerceIn(0f, 1f)
            val flashAlpha = (1f - flashT) * (1f - flashT) * 0.42f
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(brightColor.copy(alpha = flashAlpha), color.copy(alpha = flashAlpha * 0.5f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = maxReach * (0.35f + flashT * 1.15f)
                )
            )
            val ringEase = 1f - (1f - flashT) * (1f - flashT) * (1f - flashT)
            drawCircle(
                color = color.copy(alpha = (1f - flashT) * 0.72f),
                radius = 18.dp.toPx() + maxReach * 0.78f * ringEase,
                center = Offset(cx, cy),
                style = Stroke(width = (10f * (1f - flashT) + 2f).dp.toPx())
            )
        }

        val flyT = (p / 0.38f).coerceIn(0f, 1f)
        val flyEase = 1f - (1f - flyT) * (1f - flyT) * (1f - flyT)
        val dripT = ((p - 0.26f) / 0.74f).coerceIn(0f, 1f)
        val fadeAlpha = when {
            p < 0.06f -> (p / 0.06f).coerceIn(0f, 1f)
            p < 0.62f -> 1f
            else -> (1f - (p - 0.62f) / 0.38f).coerceIn(0f, 1f)
        }

        // 2) Крупные кляксы краски на «стекле» с потёками вниз
        for (sp in splats) {
            val dist = maxReach * sp.reachFrac * flyEase
            val x = cx + cos(sp.angleRad) * dist
            val y = cy + sin(sp.angleRad) * dist
            val coreR = sp.coreRadiusDp.dp.toPx() * (0.45f + 0.55f * flyEase)
            val dripLen = sp.dripDp.dp.toPx() * dripT * dripT

            if (dripLen > 2f) {
                drawLine(
                    color = color.copy(alpha = fadeAlpha * 0.90f),
                    start = Offset(x, y + coreR * 0.35f),
                    end = Offset(x, y + coreR * 0.35f + dripLen),
                    strokeWidth = (coreR * 0.42f).coerceAtLeast(3f),
                    cap = StrokeCap.Round
                )
            }

            drawCircle(
                color = color.copy(alpha = fadeAlpha * 0.94f),
                radius = coreR,
                center = Offset(x, y)
            )
            // Блики внутри кляксы
            drawCircle(
                color = brightColor.copy(alpha = fadeAlpha * 0.52f),
                radius = coreR * 0.38f,
                center = Offset(x - coreR * 0.24f, y - coreR * 0.24f)
            )
            // Боковые брызги вокруг кляксы
            for (k in sp.satAngles.indices) {
                val sa = sp.satAngles[k]
                val sd = sp.satDists[k].dp.toPx() * flyEase
                val sr = sp.satRadii[k].dp.toPx()
                drawCircle(
                    color = color.copy(alpha = fadeAlpha * 0.88f),
                    radius = sr,
                    center = Offset(x + cos(sa) * sd, y + sin(sa) * sd + dripLen * 0.22f)
                )
            }
        }

        // 3) Разлетающиеся струи и мелкие капли краски
        for (d in drops) {
            val dist = maxReach * d.reachFrac * flyEase
            val dripY = d.dripDp.dp.toPx() * dripT * dripT
            val x = cx + cos(d.angleRad) * dist
            val y = cy + sin(d.angleRad) * dist + dripY
            val r = d.radiusDp.dp.toPx() * (0.55f + 0.45f * flyEase)
            val col = when (d.shadeType) {
                1 -> brightColor
                2 -> deepColor
                else -> color
            }

            if (d.hasStreak && flyT < 0.95f) {
                val tailEase = (flyEase - 0.18f).coerceAtLeast(0f)
                val tailDist = maxReach * d.reachFrac * tailEase
                val tx = cx + cos(d.angleRad) * tailDist
                val ty = cy + sin(d.angleRad) * tailDist + dripY * 0.3f
                drawLine(
                    color = col.copy(alpha = fadeAlpha * (1f - flyT * 0.55f) * 0.82f),
                    start = Offset(tx, ty),
                    end = Offset(x, y),
                    strokeWidth = (r * 0.95f).coerceAtLeast(2.5f),
                    cap = StrokeCap.Round
                )
            }

            drawCircle(
                color = col.copy(alpha = fadeAlpha * 0.95f),
                radius = r,
                center = Offset(x, y)
            )
        }
    }
}