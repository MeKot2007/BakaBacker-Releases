package com.myplayer.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import kotlin.math.min

/**
 * Единая система адаптивной вёрстки BakaBacker.
 *
 * Брейкпоинты считаются от фактического размера корневого контейнера ([BoxWithConstraints]),
 * а не от физических размеров экрана — поэтому приложение корректно перестраивается
 * при повороте, в Split-Screen и в оконном режиме. Системный density не меняется:
 * на планшете интерфейс остаётся чётким, а свободное место используется
 * двухпанельной вёрсткой, адаптивными сетками и ограничениями максимальной ширины.
 *
 * Все расчёты вынесены в [AdaptiveLayoutMath] как чистые функции от чисел (dp),
 * чтобы их можно было проверять unit-тестами на JVM без Android.
 */

/** Класс ширины корневого контейнера. */
enum class AdaptiveWidthClass { COMPACT, MEDIUM, EXPANDED }

/** Класс высоты корневого контейнера. */
enum class AdaptiveHeightClass { COMPACT, MEDIUM, EXPANDED }

/** Навигационный каркас: шторка (телефон), компактная рейка или постоянная панель. */
enum class AdaptiveNavMode { MODAL_DRAWER, NAVIGATION_RAIL, PERMANENT_DRAWER }

/** Чистые расчёты адаптивной вёрстки (единицы — dp). */
object AdaptiveLayoutMath {
    /** Ширина ниже 600 dp — смартфоны. */
    const val WIDTH_MEDIUM_MIN_DP = 600f
    /** Ширина от 840 dp — планшеты в альбоме и крупные экраны. */
    const val WIDTH_EXPANDED_MIN_DP = 840f
    /** Высота ниже 480 dp — альбом на смартфоне / узкий Split-Screen. */
    const val HEIGHT_MEDIUM_MIN_DP = 480f
    const val HEIGHT_EXPANDED_MIN_DP = 900f

    const val DIALOG_MAX_WIDTH_DP = 560f
    const val SHEET_MAX_WIDTH_DP = 640f
    const val PLAYER_COVER_MAX_DP = 440f
    const val PLAYER_COVER_MIN_DP = 120f
    const val CHAT_BUBBLE_MIN_DP = 290f
    const val CHAT_BUBBLE_MAX_DP = 500f

    /** Дурак: базовые карты руки и потолок их физического размера на больших планшетах. */
    const val DURAK_HAND_CARD_WIDTH_DP = 66f
    const val DURAK_HAND_CARD_HEIGHT_DP = 96f
    const val DURAK_MAX_CARD_WIDTH_DP = 84f
    const val DURAK_MAX_CARD_HEIGHT_DP = 124f
    private const val DURAK_PHONE_TABLE_WIDTH_DP = 360f
    private const val DURAK_PHONE_TABLE_HEIGHT_DP = 640f

    /** «Базовый» телефон, когда размер контейнера неизвестен (NaN). */
    const val DEFAULT_WIDTH_DP = 360f
    const val DEFAULT_HEIGHT_DP = 800f

    private fun finiteOr(value: Float, fallback: Float): Float = if (value.isNaN()) fallback else value

    /** COMPACT < 600 ≤ MEDIUM < 840 ≤ EXPANDED. Неограниченная ширина считается EXPANDED. */
    fun widthClass(widthDp: Float): AdaptiveWidthClass {
        val w = finiteOr(widthDp, DEFAULT_WIDTH_DP)
        return when {
            w >= WIDTH_EXPANDED_MIN_DP -> AdaptiveWidthClass.EXPANDED
            w >= WIDTH_MEDIUM_MIN_DP -> AdaptiveWidthClass.MEDIUM
            else -> AdaptiveWidthClass.COMPACT
        }
    }

    /** COMPACT < 480 ≤ MEDIUM < 900 ≤ EXPANDED. */
    fun heightClass(heightDp: Float): AdaptiveHeightClass {
        val h = finiteOr(heightDp, DEFAULT_HEIGHT_DP)
        return when {
            h >= HEIGHT_EXPANDED_MIN_DP -> AdaptiveHeightClass.EXPANDED
            h >= HEIGHT_MEDIUM_MIN_DP -> AdaptiveHeightClass.MEDIUM
            else -> AdaptiveHeightClass.COMPACT
        }
    }

    fun isLandscape(widthDp: Float, heightDp: Float): Boolean = widthDp > heightDp

    /** Две колонки: планшет в альбоме или любой EXPANDED экран. */
    fun useTwoPane(widthClass: AdaptiveWidthClass, isLandscape: Boolean): Boolean =
        widthClass == AdaptiveWidthClass.EXPANDED ||
            (widthClass == AdaptiveWidthClass.MEDIUM && isLandscape)

    fun navMode(widthClass: AdaptiveWidthClass): AdaptiveNavMode = when (widthClass) {
        AdaptiveWidthClass.COMPACT -> AdaptiveNavMode.MODAL_DRAWER
        AdaptiveWidthClass.MEDIUM -> AdaptiveNavMode.NAVIGATION_RAIL
        AdaptiveWidthClass.EXPANDED -> AdaptiveNavMode.PERMANENT_DRAWER
    }

    /** Максимальная ширина одноколоночного контента (списки, настройки). */
    fun contentMaxWidthDp(widthClass: AdaptiveWidthClass): Float =
        if (widthClass == AdaptiveWidthClass.EXPANDED) 880f else 760f

    fun horizontalPaddingDp(widthClass: AdaptiveWidthClass): Float = when (widthClass) {
        AdaptiveWidthClass.EXPANDED -> 32f
        AdaptiveWidthClass.MEDIUM -> 24f
        AdaptiveWidthClass.COMPACT -> 16f
    }

    /**
     * Число колонок сетки: не меньше выбранной пользователем плотности телефона
     * и столько, сколько влезает карточек шириной не меньше [minItemWidthDp].
     */
    fun gridColumns(
        availableWidthDp: Float,
        preferredPhoneColumns: Int,
        minItemWidthDp: Float,
        maxColumns: Int = 8
    ): Int {
        val preferred = preferredPhoneColumns.coerceAtLeast(1)
        val usable = finiteOr(availableWidthDp, 0f).coerceAtLeast(0f)
        val fit = if (minItemWidthDp > 0f && usable.isFinite()) {
            floor(usable / minItemWidthDp).toInt()
        } else {
            preferred
        }
        val cap = maxOf(maxColumns, preferred, 1)
        return maxOf(preferred, fit).coerceIn(1, cap)
    }

    /**
     * Сторона обложки в двухпанельном плеере:
     * `min(доступнаяШирина * 0.85, доступнаяВысота * 0.72, 440 dp)`.
     * Обложка никогда не обрезается и не выталкивает кнопки за экран.
     */
    fun playerCoverSideDp(
        availableWidthDp: Float,
        availableHeightDp: Float,
        maxSideDp: Float = PLAYER_COVER_MAX_DP
    ): Float {
        val byWidth = if (availableWidthDp.isNaN()) Float.POSITIVE_INFINITY else availableWidthDp * 0.85f
        val byHeight = if (availableHeightDp.isNaN()) Float.POSITIVE_INFINITY else availableHeightDp * 0.72f
        val side = min(min(byWidth, byHeight), maxSideDp)
        return if (side.isNaN() || side <= 0f) PLAYER_COVER_MIN_DP else side.coerceAtLeast(PLAYER_COVER_MIN_DP)
    }

    /** Ширина пузыря сообщения: не уже телефонной (290 dp) и не шире 500 dp. */
    fun chatBubbleMaxWidthDp(paneWidthDp: Float): Float =
        (finiteOr(paneWidthDp, CHAT_BUBBLE_MIN_DP) * 0.80f).coerceIn(CHAT_BUBBLE_MIN_DP, CHAT_BUBBLE_MAX_DP)

    private fun unboundedIfNaN(value: Float): Float = if (value.isNaN()) Float.POSITIVE_INFINITY else value

    /**
     * Вписывает игровое поле с пропорцией [aspectRatio] (ширина / высота) в доступную область
     * без искажений: ширина = min(доступнаяШирина, доступнаяВысота * пропорция, [maxWidthDp]).
     */
    fun fitPlayfieldDp(
        availableWidthDp: Float,
        availableHeightDp: Float,
        aspectRatio: Float,
        maxWidthDp: Float = Float.POSITIVE_INFINITY
    ): Pair<Float, Float> {
        val ratio = if (aspectRatio.isNaN() || aspectRatio <= 0f) 1f else aspectRatio
        val byWidth = min(unboundedIfNaN(availableWidthDp), unboundedIfNaN(maxWidthDp))
        val byHeight = unboundedIfNaN(availableHeightDp) * ratio
        val width = min(byWidth, byHeight)
        return if (width.isNaN() || width <= 0f) 1f to (1f / ratio) else width to (width / ratio)
    }

    /** Квадратная доска ограничивается минимальной стороной. */
    fun squareBoardSideDp(availableWidthDp: Float, availableHeightDp: Float, maxSideDp: Float = Float.POSITIVE_INFINITY): Float =
        fitPlayfieldDp(availableWidthDp, availableHeightDp, 1f, maxSideDp).first

    /** Масштаб карт Дурака: растут вместе со столом, но не больше [DURAK_MAX_CARD_WIDTH_DP] × [DURAK_MAX_CARD_HEIGHT_DP]. */
    fun durakCardScale(tableWidthDp: Float, tableHeightDp: Float): Float {
        val byWidth = unboundedIfNaN(tableWidthDp) / DURAK_PHONE_TABLE_WIDTH_DP
        val byHeight = unboundedIfNaN(tableHeightDp) / DURAK_PHONE_TABLE_HEIGHT_DP
        val maxScale = min(DURAK_MAX_CARD_WIDTH_DP / DURAK_HAND_CARD_WIDTH_DP, DURAK_MAX_CARD_HEIGHT_DP / DURAK_HAND_CARD_HEIGHT_DP)
        return min(byWidth, byHeight).let { if (it.isNaN()) 1f else it.coerceIn(1f, maxScale) }
    }

    /** Размер карты руки в Дураке (ширина, высота) — на планшете крупнее, но не больше потолка. */
    fun durakHandCardSizeDp(tableWidthDp: Float, tableHeightDp: Float): Pair<Float, Float> {
        val scale = durakCardScale(tableWidthDp, tableHeightDp)
        return min(DURAK_HAND_CARD_WIDTH_DP * scale, DURAK_MAX_CARD_WIDTH_DP) to
            min(DURAK_HAND_CARD_HEIGHT_DP * scale, DURAK_MAX_CARD_HEIGHT_DP)
    }
}

/**
 * Снимок адаптивных параметров для текущего размера корневого контейнера.
 * Значения полей детерминированы размером, поэтому равные размеры не вызывают рекомпозиций читателей.
 */
@Immutable
data class AdaptiveLayoutInfo(
    val widthDp: Dp,
    val heightDp: Dp,
    val widthClass: AdaptiveWidthClass,
    val heightClass: AdaptiveHeightClass
) {
    constructor(widthDp: Dp, heightDp: Dp) : this(
        widthDp = widthDp,
        heightDp = heightDp,
        widthClass = AdaptiveLayoutMath.widthClass(widthDp.value),
        heightClass = AdaptiveLayoutMath.heightClass(heightDp.value)
    )

    val isLandscape: Boolean = AdaptiveLayoutMath.isLandscape(widthDp.value, heightDp.value)

    /** Планшетная вёрстка: любой класс ширины кроме COMPACT. */
    val isTabletLayout: Boolean get() = widthClass != AdaptiveWidthClass.COMPACT

    /** Двухпанельная вёрстка. */
    val useTwoPane: Boolean = AdaptiveLayoutMath.useTwoPane(widthClass, isLandscape)

    val navMode: AdaptiveNavMode = AdaptiveLayoutMath.navMode(widthClass)

    /** Для одноколоночных списков и настроек. */
    val contentMaxWidth: Dp = AdaptiveLayoutMath.contentMaxWidthDp(widthClass).dp
    val dialogMaxWidth: Dp = AdaptiveLayoutMath.DIALOG_MAX_WIDTH_DP.dp
    val sheetMaxWidth: Dp = AdaptiveLayoutMath.SHEET_MAX_WIDTH_DP.dp
    val horizontalPadding: Dp = AdaptiveLayoutMath.horizontalPaddingDp(widthClass).dp

    val navRailWidth: Dp = 76.dp
    val permanentDrawerWidth: Dp = 272.dp
    val miniPlayerMaxWidth: Dp = 760.dp
    val gameSidePanelWidth: Dp = 340.dp
    val chatListPaneWidth: Dp = 340.dp

    /** Ширина, занятая навигацией слева (на телефоне шторка её не занимает). */
    val navigationChromeWidth: Dp = when (navMode) {
        AdaptiveNavMode.MODAL_DRAWER -> 0.dp
        AdaptiveNavMode.NAVIGATION_RAIL -> navRailWidth
        AdaptiveNavMode.PERMANENT_DRAWER -> permanentDrawerWidth
    }

    /** Ширина области контента справа от навигации. */
    val contentWidth: Dp get() = (widthDp - navigationChromeWidth).coerceAtLeast(0.dp)

    /** Минимальная ширина окна, при которой плеер показывает тексты/очередь третьей колонкой. */
    val playerSidePanelMinWidth: Dp = 1040.dp

    /**
     * Плеер: тексты и очередь открываются боковой колонкой рядом с обложкой и управлением,
     * а не перекрывают весь плеер. Только на достаточно широких экранах.
     */
    val usePlayerSidePanel: Boolean get() = useTwoPane && widthDp >= playerSidePanelMinWidth

    /**
     * Число колонок сетки для доступной ширины (по умолчанию — всё окно за вычетом боковых отступов).
     * На телефоне результат всегда равен телефонной плотности [preferredPhoneColumns].
     */
    fun adaptiveGridColumns(
        preferredPhoneColumns: Int,
        minItemWidthDp: Float,
        availableWidth: Dp = widthDp,
        maxColumns: Int = 8
    ): Int = AdaptiveLayoutMath.gridColumns(
        availableWidthDp = availableWidth.value - horizontalPadding.value * 2f,
        preferredPhoneColumns = preferredPhoneColumns,
        minItemWidthDp = minItemWidthDp,
        maxColumns = maxColumns
    )

    companion object {
        /** Телефонная вёрстка по умолчанию для мест вне корневого провайдера. */
        val CompactDefault = AdaptiveLayoutInfo(AdaptiveLayoutMath.DEFAULT_WIDTH_DP.dp, AdaptiveLayoutMath.DEFAULT_HEIGHT_DP.dp)
    }
}

/** Текущие адаптивные параметры корневого контейнера. */
val LocalAdaptiveLayout = staticCompositionLocalOf { AdaptiveLayoutInfo.CompactDefault }

@Composable
fun rememberAdaptiveLayoutInfo(width: Dp, height: Dp): AdaptiveLayoutInfo =
    remember(width, height) { AdaptiveLayoutInfo(width, height) }

/** Не даёт одноколоночному контенту растянуться шире [AdaptiveLayoutInfo.contentMaxWidth]. */
@Composable
fun Modifier.adaptiveContentWidth(maxWidth: Dp = LocalAdaptiveLayout.current.contentMaxWidth): Modifier =
    this.then(Modifier.widthIn(max = maxWidth))

/**
 * Считает брейкпоинты от фактического размера корневого контейнера ([BoxWithConstraints])
 * и прокидывает их через [LocalAdaptiveLayout]. Единственный провайдер — обёртка над корнем приложения.
 */
@Composable
fun ProvideAdaptiveLayout(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val info = rememberAdaptiveLayoutInfo(maxWidth, maxHeight)
        CompositionLocalProvider(LocalAdaptiveLayout provides info, content = content)
    }
}

/** Раздел компактной навигационной рейки (MEDIUM). */
class AdaptiveRailItem(
    val icon: ImageVector,
    val label: String,
    val highlighted: Boolean = false,
    val onClick: () -> Unit
)

/**
 * Компактная рейка слева для малых планшетов и раскрытых «книжек»: те же разделы,
 * что и в боковом меню, плюс кнопка раскрытия полного меню. Прокручивается по вертикали,
 * поэтому помещается и в низком альбоме.
 */
@Composable
fun AdaptiveNavigationRail(
    modifier: Modifier = Modifier,
    onOpenMenu: () -> Unit,
    items: List<AdaptiveRailItem>
) {
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val railWidth = LocalAdaptiveLayout.current.navRailWidth
    Surface(
        modifier = modifier.width(railWidth),
        color = MaterialTheme.colorScheme.surface,
        contentColor = onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            IconButton(onClick = onOpenMenu) {
                Icon(Icons.Rounded.Menu, contentDescription = "Меню")
            }
            items.forEach { item ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = item.onClick)
                        .padding(horizontal = 4.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (item.highlighted) primary.copy(alpha = 0.16f) else Color.Transparent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = if (item.highlighted) primary else onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = muted,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Контейнер одноколоночного контента (списки, «Моя волна», настройки): на планшете не даёт
 * строкам растянуться на весь экран и центрирует их по ширине; на телефоне ничего не меняет.
 */
@Composable
fun AdaptiveContentContainer(
    modifier: Modifier = Modifier,
    maxWidth: Dp = LocalAdaptiveLayout.current.contentMaxWidth,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(modifier = Modifier.fillMaxHeight().widthIn(max = maxWidth), content = content)
    }
}

/**
 * Широкий диалог для планшетов: собственное окно Dialog с ограничением ширины, центрированный
 * на экране. Для содержимого, которому нужно больше стандартных для AlertDialog 560 dp
 * (эквалайзер в две колонки и т.п.).
 */
@Composable
fun AdaptiveWideDialog(
    onDismissRequest: () -> Unit,
    maxWidth: Dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        // Scrim и содержимое — родные братья: нажатия по содержимому не доходят до scrim
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(onClick = onDismissRequest)
            )
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Surface(
                    modifier = Modifier.widthIn(max = maxWidth),
                    shape = AlertDialogDefaults.shape,
                    color = AlertDialogDefaults.containerColor,
                    contentColor = contentColorFor(AlertDialogDefaults.containerColor),
                    tonalElevation = AlertDialogDefaults.TonalElevation
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(24.dp), content = content)
                }
            }
        }
    }
}

/**
 * Полноширинное окно Dialog с центрированным содержимым — для диалогов, которым нужен
 * весь экран (авторизация через WebView, лидерборд). Без него Compose ставит содержимое
 * такого окна у левого края; ширину содержимое ограничивает само (widthIn).
 * Нажатие вне содержимого закрывает диалог, как и раньше.
 */
@Composable
fun AdaptiveFullScreenDialog(
    onDismissRequest: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = onDismissRequest
                    )
            )
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center, content = content)
        }
    }
}
