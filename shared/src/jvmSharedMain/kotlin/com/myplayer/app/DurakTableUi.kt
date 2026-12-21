package com.myplayer.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// ==================== Единая система координат overlay-слоя и геометрия стола ====================

private const val HAND_CARD_WIDTH_DP = 66
private const val HAND_CARD_HEIGHT_DP = 96
private const val TABLE_CARD_WIDTH_DP = 62
private const val TABLE_CARD_HEIGHT_DP = 90
private const val TABLE_SLOT_WIDTH_DP = 78
private const val TABLE_SLOT_HEIGHT_DP = 106
private const val TABLE_DEFENSE_OFFSET_DP = 13
private const val TABLE_ROW_GAP_DP = 8
private const val TABLE_COL_GAP_DP = 10
private const val HAND_CONTAINER_HEIGHT_DP = 124
private const val HAND_REST_TOP_DP = 22
private const val HAND_PEEK_LIFT_DP = -20
private const val DRAG_CARD_SCALE = 1.10f

/**
 * Плотность карт стола. Все размеры карт выше — телефонные (базовые): на планшете
 * вся система карт (рука, слоты, пары, перелёты, перетаскивание) масштабируется
 * на [scale] вместе со столом, но не выше потолка
 * ([AdaptiveLayoutMath.durakCardScale]). Значения в px считаются только через этот объект,
 * поэтому предсказанные и реальные координаты совпадают при любом масштабе.
 */
private class DurakCardMetrics(private val base: Density) : Density {
    var scale: Float = 1f

    override val density: Float
        get() = base.density * scale

    override val fontScale: Float
        get() = base.fontScale

    /** Базовой (телефонный) размер карты в dp с учётом масштаба. */
    fun dp(baseDp: Int): Dp = (baseDp * scale).dp

    /** Тот же размер в целых dp — для [PlayingCardView] и [CardBackView]. */
    fun dpRounded(baseDp: Int): Int = (baseDp * scale).roundToInt()
}

private data class DurakRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val center: Offset get() = Offset((left + right) * 0.5f, (top + bottom) * 0.5f)
    val topLeft: Offset get() = Offset(left, top)

    fun translate(delta: Offset): DurakRect = DurakRect(
        left = left + delta.x,
        top = top + delta.y,
        right = right + delta.x,
        bottom = bottom + delta.y
    )

    fun containsExpanded(pt: Offset, marginPx: Float): Boolean =
        pt.x >= left - marginPx && pt.x <= right + marginPx &&
            pt.y >= top - marginPx && pt.y <= bottom + marginPx
}

private data class HandSlotSpec(
    val xPx: Float,
    val yPx: Float,
    val tiltDeg: Float
)

private data class CardAnimSnapshot(
    val x: State<Float>,
    val y: State<Float>,
    val tilt: State<Float>,
    val scale: State<Float>
)

private fun computeTableCardTilt(card: DurakCard, isDefense: Boolean): Float {
    val attackTilt = ((card.rank * 7 + card.suit.ordinal * 3) % 7) - 3f
    return if (isDefense) 8f + attackTilt * 0.45f else attackTilt
}

private fun computeHandCardLayout(
    idx: Int,
    count: Int,
    containerWidthPx: Float,
    density: Density
): HandSlotSpec {
    val cardWPx = with(density) { HAND_CARD_WIDTH_DP.dp.toPx() }
    val horizPadPx = with(density) { 12.dp.toPx() }
    val availW = (containerWidthPx - horizPadPx).coerceAtLeast(cardWPx)
    val idealStepPx = with(density) { 46.dp.toPx() }
    val minStepPx = with(density) { 16.dp.toPx() }
    val stepPx = if (count <= 1) 0f else min(
        idealStepPx,
        (availW - cardWPx) / (count - 1).toFloat()
    ).coerceAtLeast(minStepPx)
    val totalSpanPx = cardWPx + stepPx * (count - 1).coerceAtLeast(0)
    val startXPx = (containerWidthPx - totalSpanPx) * 0.5f
    val centerFrac = if (count <= 1) 0f else (idx.toFloat() / (count - 1).toFloat()) - 0.5f
    val maxFanAngle = (count * 2.4f).coerceIn(6f, 22f)
    val fanTilt = centerFrac * maxFanAngle
    val baseTopPx = with(density) { HAND_REST_TOP_DP.dp.toPx() }
    val fanArcDropPx = with(density) { (centerFrac * centerFrac * 20f).dp.toPx() }
    return HandSlotSpec(
        xPx = startXPx + idx * stepPx,
        yPx = baseTopPx + fanArcDropPx,
        tiltDeg = fanTilt
    )
}

/**
 * Нерекомпозируемое хранилище всех координат стола, колоды, отбоя, игроков и руки.
 * Любой геттер возвращает координаты строго в системе корневого overlay-контейнера:
 * `positionInRoot() - rootOverlayPositionInRoot`.
 */
private class DurakLayoutGeometry(private val density: Density) {
    private var hasRoot = false
    private var rootOriginInRoot = Offset.Zero
    private var tableBoundsInRoot: DurakRect? = null
    private var playAreaBoundsInRoot: DurakRect? = null
    private var deckCenterInRoot: Offset? = null
    private var discardCenterInRoot: Offset? = null
    private var handBoundsInRoot: DurakRect? = null
    private val seatCentersInRoot = HashMap<Int, Offset>()
    private val measuredSlotBoundsInRoot = HashMap<Int, DurakRect>()

    val isReady: Boolean
        get() = hasRoot &&
            tableBoundsInRoot != null &&
            playAreaBoundsInRoot != null &&
            deckCenterInRoot != null &&
            handBoundsInRoot != null

    fun updateRoot(coords: LayoutCoordinates) {
        if (!coords.isAttached) return
        rootOriginInRoot = coords.positionInRoot()
        hasRoot = true
    }

    fun updateTable(coords: LayoutCoordinates) {
        if (!coords.isAttached) return
        val p = coords.positionInRoot()
        tableBoundsInRoot = DurakRect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
    }

    fun updatePlayArea(coords: LayoutCoordinates) {
        if (!coords.isAttached) return
        val p = coords.positionInRoot()
        playAreaBoundsInRoot = DurakRect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
    }

    fun updateDeck(coords: LayoutCoordinates) {
        if (!coords.isAttached) return
        val p = coords.positionInRoot()
        deckCenterInRoot = Offset(p.x + coords.size.width * 0.4f, p.y + coords.size.height * 0.5f)
    }

    fun updateDiscard(coords: LayoutCoordinates) {
        if (!coords.isAttached) return
        val p = coords.positionInRoot()
        discardCenterInRoot = Offset(p.x + coords.size.width * 0.5f, p.y + coords.size.height * 0.5f)
    }

    fun updateHand(coords: LayoutCoordinates) {
        if (!coords.isAttached) return
        val p = coords.positionInRoot()
        handBoundsInRoot = DurakRect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
    }

    fun updateSeat(playerId: Int, coords: LayoutCoordinates) {
        if (!coords.isAttached) return
        val p = coords.positionInRoot()
        seatCentersInRoot[playerId] = Offset(p.x + coords.size.width * 0.5f, p.y + coords.size.height * 0.6f)
    }

    fun updateTableSlot(slotIndex: Int, coords: LayoutCoordinates) {
        if (!coords.isAttached) return
        val p = coords.positionInRoot()
        measuredSlotBoundsInRoot[slotIndex] = DurakRect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
    }

    fun pruneTableSlotsAbove(activeCount: Int) {
        if (activeCount <= 0) return
        measuredSlotBoundsInRoot.keys.removeAll { it >= activeCount }
    }

    fun clearTableSlots() {
        measuredSlotBoundsInRoot.clear()
    }

    private fun toOverlay(rootPoint: Offset): Offset = rootPoint - rootOriginInRoot

    private fun toOverlay(rootRect: DurakRect): DurakRect = rootRect.translate(-rootOriginInRoot)

    fun tableBoundsOverlay(): DurakRect? = tableBoundsInRoot?.let { toOverlay(it) }

    fun playAreaOverlay(): DurakRect? = playAreaBoundsInRoot?.let { toOverlay(it) }

    fun handBoundsOverlay(): DurakRect? = handBoundsInRoot?.let { toOverlay(it) }

    fun handTopLeftOverlay(): Offset = handBoundsOverlay()?.topLeft ?: Offset.Zero

    /** Ширина контейнера руки в координатах overlay — по ней строится веер. */
    fun handWidthOverlay(): Float = handBoundsOverlay()?.width ?: 0f

    fun handCenterOverlay(): Offset? = handBoundsOverlay()?.let {
        Offset(it.center.x, it.top + it.height * 0.55f)
    }

    fun deckCenterOverlay(): Offset? =
        deckCenterInRoot?.let { toOverlay(it) }
            ?: tableBoundsOverlay()?.let { Offset(it.left + 38f, it.top + 34f) }

    fun discardCenterOverlay(): Offset? =
        discardCenterInRoot?.let { toOverlay(it) }
            ?: tableBoundsOverlay()?.let { Offset(it.right - 26f, it.top + 32f) }

    fun seatCenterOverlay(playerId: Int): Offset? =
        seatCentersInRoot[playerId]?.let { toOverlay(it) }
            ?: tableBoundsOverlay()?.let { Offset(it.center.x, it.top - 24f) }

    /**
     * Точный предсказуемый расчёт прямоугольника слота `78dp x 106dp` в системе координат overlay.
     * Математически совпадает с `Column(spacedBy(8.dp), CenterHorizontally)` + `Row(spacedBy(10.dp))`
     * внутри центрированной `playArea`, поэтому слот известен ДО его первого layout-прохода.
     */
    fun predictTableSlotBoundsOverlay(slotIndex: Int, totalSlots: Int): DurakRect? {
        val area = playAreaOverlay() ?: tableBoundsOverlay() ?: return null
        val safeTotal = totalSlots.coerceAtLeast(slotIndex + 1).coerceAtLeast(1)
        val slotW = with(density) { TABLE_SLOT_WIDTH_DP.dp.toPx() }
        val slotH = with(density) { TABLE_SLOT_HEIGHT_DP.dp.toPx() }
        val gapX = with(density) { TABLE_COL_GAP_DP.dp.toPx() }
        val gapY = with(density) { TABLE_ROW_GAP_DP.dp.toPx() }

        val totalRows = ((safeTotal - 1) / 3) + 1
        val rowIdx = slotIndex / 3
        val colIdx = slotIndex % 3
        val colsInRow = if (rowIdx == totalRows - 1) ((safeTotal - 1) % 3) + 1 else 3

        val gridH = totalRows * slotH + (totalRows - 1) * gapY
        val rowW = colsInRow * slotW + (colsInRow - 1) * gapX
        val slotLeft = area.center.x - rowW * 0.5f + colIdx * (slotW + gapX)
        val slotTop = area.center.y - gridH * 0.5f + rowIdx * (slotH + gapY)
        return DurakRect(slotLeft, slotTop, slotLeft + slotW, slotTop + slotH)
    }

    fun tableSlotBoundsOverlay(slotIndex: Int, totalSlots: Int): DurakRect? =
        measuredSlotBoundsInRoot[slotIndex]?.let { toOverlay(it) }
            ?: predictTableSlotBoundsOverlay(slotIndex, totalSlots)

    /**
     * Точный центр атакующей или защитной карты (`62dp x 90dp`) внутри слота `78dp x 106dp`:
     * - атака: `slotTopLeft + (31dp, 45dp)`
     * - защита: `slotTopLeft + (44dp, 58dp)`
     */
    fun cardCenterInSlot(slotBounds: DurakRect, isDefense: Boolean): Offset {
        val halfW = with(density) { (TABLE_CARD_WIDTH_DP * 0.5f).dp.toPx() }
        val halfH = with(density) { (TABLE_CARD_HEIGHT_DP * 0.5f).dp.toPx() }
        val defOff = if (isDefense) with(density) { TABLE_DEFENSE_OFFSET_DP.dp.toPx() } else 0f
        return Offset(
            x = slotBounds.left + defOff + halfW,
            y = slotBounds.top + defOff + halfH
        )
    }

    fun predictTableCardCenterOverlay(slotIndex: Int, totalSlots: Int, isDefense: Boolean): Offset? {
        val rect = predictTableSlotBoundsOverlay(slotIndex, totalSlots) ?: return null
        return cardCenterInSlot(rect, isDefense)
    }

    fun measuredOrPredictedTableCardCenterOverlay(
        slotIndex: Int,
        totalSlots: Int,
        isDefense: Boolean
    ): Offset? {
        val rect = measuredSlotBoundsInRoot[slotIndex]?.let { toOverlay(it) }
            ?: predictTableSlotBoundsOverlay(slotIndex, totalSlots)
            ?: return null
        return cardCenterInSlot(rect, isDefense)
    }

    fun predictHandCardCenterAndTiltOverlay(idx: Int, count: Int): Pair<Offset, Float>? {
        val hb = handBoundsOverlay() ?: return null
        val spec = computeHandCardLayout(idx, count, hb.width, density)
        val halfW = with(density) { (HAND_CARD_WIDTH_DP * 0.5f).dp.toPx() }
        val halfH = with(density) { (HAND_CARD_HEIGHT_DP * 0.5f).dp.toPx() }
        return Offset(hb.left + spec.xPx + halfW, hb.top + spec.yPx + halfH) to spec.tiltDeg
    }
}

private data class DragCommitSnapshot(
    val card: DurakCard,
    val overlayTopLeft: Offset,
    val originOverlayTopLeft: Offset,
    val widthPx: Float,
    val heightPx: Float
) {
    val centerOverlay: Offset
        get() = Offset(overlayTopLeft.x + widthPx * 0.5f, overlayTopLeft.y + heightPx * 0.5f)
    val delta: Offset
        get() = overlayTopLeft - originOverlayTopLeft
    val tiltDeg: Float
        get() = (delta.x * 0.035f).coerceIn(-12f, 12f)
}

/**
 * Изолированный контроллер перетаскивания.
 * `currentOverlayTopLeft` читается ТОЛЬКО внутри `graphicsLayer` в `DraggedCardOverlay`,
 * поэтому движение пальца 1-в-1 не вызывает ни одной рекомпозиции стола или руки.
 */
private class DurakDragController {
    var draggedCard by mutableStateOf<DurakCard?>(null)
        private set
    var currentOverlayTopLeft by mutableStateOf(Offset.Zero)
        private set
    var hoveredUnbeatenSlot by mutableStateOf<Int?>(null)
        private set
    var isDragOverTable by mutableStateOf(false)
        private set

    var originOverlayTopLeft: Offset = Offset.Zero
        private set
    private var grabOffset: Offset = Offset.Zero
    private var cardWidthPx: Float = 0f
    private var cardHeightPx: Float = 0f

    fun startDrag(
        card: DurakCard,
        cardStartOverlayTopLeft: Offset,
        initialFingerOverlay: Offset,
        currentFingerOverlay: Offset,
        widthPx: Float,
        heightPx: Float
    ) {
        originOverlayTopLeft = cardStartOverlayTopLeft
        grabOffset = initialFingerOverlay - cardStartOverlayTopLeft
        cardWidthPx = widthPx
        cardHeightPx = heightPx
        currentOverlayTopLeft = currentFingerOverlay - grabOffset
        hoveredUnbeatenSlot = null
        isDragOverTable = false
        draggedCard = card
    }

    fun updateDrag(
        fingerOverlay: Offset,
        view: DurakClientView,
        geometry: DurakLayoutGeometry,
        hitMarginPx: Float,
        flickUpPx: Float
    ) {
        if (draggedCard == null) return
        val topLeft = fingerOverlay - grabOffset
        currentOverlayTopLeft = topLeft

        val center = Offset(topLeft.x + cardWidthPx * 0.5f, topLeft.y + cardHeightPx * 0.5f)
        val tb = geometry.tableBoundsOverlay()
        val deltaY = topLeft.y - originOverlayTopLeft.y
        val overTable = (tb != null && tb.containsExpanded(center, 12f)) || deltaY < -flickUpPx
        if (isDragOverTable != overTable) {
            isDragOverTable = overTable
        }

        val bestSlot: Int? = if (view.isMyDefense && !view.defenderTaking) {
            var found: Int? = null
            var bestDist = Float.MAX_VALUE
            view.table.forEachIndexed { idx, pair ->
                if (pair.defense == null) {
                    val rect = geometry.tableSlotBoundsOverlay(idx, view.table.size)
                    if (rect != null && rect.containsExpanded(center, hitMarginPx)) {
                        val dx = center.x - rect.center.x
                        val dy = center.y - rect.center.y
                        val d2 = dx * dx + dy * dy
                        if (d2 < bestDist) {
                            bestDist = d2
                            found = idx
                        }
                    }
                }
            }
            found
        } else {
            null
        }
        if (hoveredUnbeatenSlot != bestSlot) {
            hoveredUnbeatenSlot = bestSlot
        }
    }

    fun snapshot(): DragCommitSnapshot? {
        val c = draggedCard ?: return null
        return DragCommitSnapshot(
            card = c,
            overlayTopLeft = currentOverlayTopLeft,
            originOverlayTopLeft = originOverlayTopLeft,
            widthPx = cardWidthPx,
            heightPx = cardHeightPx
        )
    }

    fun clearDrag() {
        draggedCard = null
        hoveredUnbeatenSlot = null
        isDragOverTable = false
    }
}

/**
 * Описание одной летящей карты на общем верхнем слое (overlay).
 * Все координаты `startCenter` и `endCenter` заданы строго в пространстве корневого overlay.
 */
private data class DurakFlightCard(
    val id: Long,
    val card: DurakCard?, // null = рубашка (добор соперника из колоды)
    val startCenter: Offset,
    val endCenter: Offset,
    val startRot: Float,
    val endRot: Float,
    val startScale: Float = 1f,
    val endScale: Float = 1f,
    val widthDp: Int = TABLE_CARD_WIDTH_DP,
    val heightDp: Int = TABLE_CARD_HEIGHT_DP,
    val delayMs: Int = 0,
    val durationMs: Int = 260,
    val arcLiftPx: Float = 20f,
    val zIndex: Float = 95f,
    val fadeOutTail: Boolean = false,
    val blocksTransitions: Boolean = false,
    val hideTableCardId: String? = null,
    val hideHandCardId: String? = null
)

// ==================== Игровой стол (единый overlay + draw-phase анимации без рывков) ====================

/** Клинч для проверок: центр карты руки в координатах окна — карты веера стоят в graphicsLayer. */
internal object DurakHandProbe {
    @Volatile
    var centreOf: ((String) -> Offset?)? = null
}

@Composable
fun DurakTableScreen(
    view: DurakClientView,
    palette: DurakPalette,
    canRestart: Boolean,
    isInputLocked: Boolean,
    onTransitionBusyChange: (Boolean) -> Unit,
    onAttackCard: (DurakCard) -> Boolean,
    onDefendCard: (DurakCard, Int) -> Boolean,
    onTransferCard: (DurakCard) -> Boolean,
    onTake: () -> Unit,
    onPass: () -> Unit,
    onRestart: () -> Unit,
    onBackToLobby: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val latestOnBusyChange by rememberUpdatedState(onTransitionBusyChange)
    val latestView by rememberUpdatedState(view)
    val latestInputLocked by rememberUpdatedState(isInputLocked)

    val opponents = remember(view.players, view.localPlayerId) {
        val myIdx = view.players.indexOfFirst { it.id == view.localPlayerId }.coerceAtLeast(0)
        buildList {
            for (offset in 1 until view.players.size) {
                add(view.players[(myIdx + offset) % view.players.size])
            }
        }
    }

    // State<Float> передаётся без делегата `by`, чтобы 60fps пульсация не рекомпозировала весь стол
    val pulseTransition = rememberInfiniteTransition(label = "durak_pulse")
    val activePulseState = pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(820, easing = FastOutSlowInEasing),
            repeatMode = AnimRepeatMode.Reverse
        ),
        label = "active_border_pulse"
    )

    // Масштаб карт (1f на телефоне) обновляется на месте при изменении размера стола,
    // поэтому геометрия не пересоздаётся и измеренные координаты не теряются
    val cardMetrics = remember(density) { DurakCardMetrics(density) }

    // Нерекомпозируемая геометрия в координатах корневого overlay
    val geometry = remember(cardMetrics) { DurakLayoutGeometry(cardMetrics) }
    val dragController = remember { DurakDragController() }
    val handCardAnimRegistry = remember { HashMap<String, CardAnimSnapshot>() }

    // Приподнятая карта в плотном веере
    var peekedCardKey by remember { mutableStateOf<String?>(null) }

    // Единый верхний слой летящих карт и бесшовная передача слотов
    var activeFlights by remember { mutableStateOf<List<DurakFlightCard>>(emptyList()) }
    var flightIdGen by remember { mutableIntStateOf(1) }
    var processedEventKey by remember { mutableStateOf("") }
    // Карта, для которой перелёт уже запущен оптимистично в момент отпускания пальца
    val optimisticallyFlownCardIds = remember { HashSet<String>() }

    // Уникальный ключ события защищает и от повторов, и от мгновенного рестарта на seq == 1
    val currentEventKey = remember(view.lastEvent.seq, view.lastEvent.type, view.trumpCard?.id, view.roundNumber) {
        if (view.lastEvent.seq <= 0) ""
        else "${view.lastEvent.seq}:${view.lastEvent.type}:${view.trumpCard?.id.orEmpty()}:${view.roundNumber}"
    }

    // Пока событие ещё не обработано в LaunchedEffect (0-й кадр), сразу прячем прибывшие карты,
    // чтобы полностью исключить 1-кадровое мигание перед стартом полёта в overlay.
    val unprocessedEv = view.lastEvent.takeIf { currentEventKey.isNotEmpty() && currentEventKey != processedEventKey }
    val pendingHiddenTableId: String? = remember(unprocessedEv) {
        val ev = unprocessedEv ?: return@remember null
        if (ev.type == DurakAnimEventType.CARD_PLAYED) ev.card?.id else null
    }
    val pendingHiddenHandIds: Set<String> = remember(unprocessedEv, view.localPlayerId) {
        val ev = unprocessedEv ?: return@remember emptySet()
        val ids = HashSet<String>()
        when (ev.type) {
            DurakAnimEventType.DEAL, DurakAnimEventType.BOUT_DISCARD -> {
                ev.draws.forEach { d ->
                    if (d.playerId == view.localPlayerId) {
                        d.cardsForViewer.forEach { ids.add(it.id) }
                    }
                }
            }
            DurakAnimEventType.BOUT_TAKE -> {
                if (ev.actorId == view.localPlayerId) {
                    ev.boutCards.forEach { ids.add(it.card.id) }
                }
                ev.draws.forEach { d ->
                    if (d.playerId == view.localPlayerId) {
                        d.cardsForViewer.forEach { ids.add(it.id) }
                    }
                }
            }
            else -> Unit
        }
        ids
    }

    val hiddenTableCardIds: Set<String> = remember(activeFlights, pendingHiddenTableId) {
        buildSet {
            activeFlights.forEach { it.hideTableCardId?.let(::add) }
            pendingHiddenTableId?.let(::add)
        }
    }
    val hiddenHandCardIds: Set<String> = remember(activeFlights, pendingHiddenHandIds) {
        buildSet {
            activeFlights.forEach { it.hideHandCardId?.let(::add) }
            addAll(pendingHiddenHandIds)
        }
    }
    val latestHiddenHandIds by rememberUpdatedState(hiddenHandCardIds)
    val latestPeekedCardKey by rememberUpdatedState(peekedCardKey)

    // Карты веера расставлены в graphicsLayer: по их семантике не попасть, проверка спрашивает у стола
    DisposableEffect(Unit) {
        DurakHandProbe.centreOf = { cardId ->
            val hand = latestView.myHand
            val idx = hand.indexOfFirst { it.id == cardId }
            if (idx < 0) {
                null
            } else {
                val fallback = computeHandCardLayout(idx, hand.size, geometry.handWidthOverlay(), cardMetrics)
                val anim = handCardAnimRegistry[cardId]
                val x = anim?.x?.value ?: fallback.xPx
                val y = anim?.y?.value ?: fallback.yPx
                geometry.handTopLeftOverlay() + Offset(
                    x + with(cardMetrics) { HAND_CARD_WIDTH_DP.dp.toPx() } * 0.5f,
                    y + with(cardMetrics) { HAND_CARD_HEIGHT_DP.dp.toPx() } * 0.5f
                )
            }
        }
        onDispose { DurakHandProbe.centreOf = null }
    }

    val defenseOffsetPx = with(cardMetrics) { TABLE_DEFENSE_OFFSET_DP.dp.toPx() }
    val hitMarginPx = with(cardMetrics) { 20.dp.toPx() }
    val flickUpPx = with(cardMetrics) { 64.dp.toPx() }

    DisposableEffect(Unit) {
        onDispose {
            latestOnBusyChange(false)
        }
    }

    fun nextFlightId(): Long {
        flightIdGen++
        return flightIdGen.toLong()
    }

    fun addFlights(batch: List<DurakFlightCard>, lockTransitions: Boolean) {
        if (batch.isEmpty()) return
        if (lockTransitions) {
            latestOnBusyChange(true)
        }
        activeFlights = activeFlights + batch
    }

    fun onFlightFinished(flightId: Long) {
        val next = activeFlights.filterNot { it.id == flightId }
        activeFlights = next
        if (next.none { it.blocksTransitions }) {
            latestOnBusyChange(false)
        }
    }

    fun buildDrawFlights(
        draws: List<DurakDrawDelta>,
        currentHand: List<DurakCard>,
        baseDelayMs: Int
    ): List<DurakFlightCard> {
        val deckOrigin = geometry.deckCenterOverlay() ?: return emptyList()
        val fallbackHandCenter = geometry.handCenterOverlay() ?: deckOrigin
        val list = ArrayList<DurakFlightCard>()
        var staggerIdx = 0
        for (draw in draws) {
            if (draw.playerId == view.localPlayerId) {
                val cards = draw.cardsForViewer
                cards.forEach { card ->
                    val idxInHand = currentHand.indexOfFirst { it.id == card.id }
                    val targetPair = if (idxInHand >= 0) {
                        geometry.predictHandCardCenterAndTiltOverlay(idxInHand, currentHand.size)
                    } else {
                        null
                    }
                    val targetCenter = targetPair?.first ?: fallbackHandCenter
                    val targetRot = targetPair?.second ?: 0f
                    list.add(
                        DurakFlightCard(
                            id = nextFlightId(),
                            card = card,
                            startCenter = deckOrigin,
                            endCenter = targetCenter,
                            startRot = -18f,
                            endRot = targetRot,
                            startScale = 0.54f,
                            endScale = 1.0f,
                            widthDp = HAND_CARD_WIDTH_DP,
                            heightDp = HAND_CARD_HEIGHT_DP,
                            delayMs = baseDelayMs + staggerIdx * 58,
                            durationMs = 280,
                            arcLiftPx = 22f,
                            zIndex = 95f + staggerIdx * 0.1f,
                            fadeOutTail = false,
                            blocksTransitions = true,
                            hideHandCardId = card.id
                        )
                    )
                    staggerIdx++
                }
            } else {
                val oppCenter = geometry.seatCenterOverlay(draw.playerId) ?: continue
                val visualCount = min(draw.count, 6)
                repeat(visualCount) {
                    list.add(
                        DurakFlightCard(
                            id = nextFlightId(),
                            card = null,
                            startCenter = deckOrigin,
                            endCenter = oppCenter,
                            startRot = -12f,
                            endRot = 10f,
                            startScale = 0.72f,
                            endScale = 0.42f,
                            widthDp = 36,
                            heightDp = 50,
                            delayMs = baseDelayMs + staggerIdx * 44,
                            durationMs = 250,
                            arcLiftPx = 14f,
                            zIndex = 94f,
                            fadeOutTail = true,
                            blocksTransitions = true
                        )
                    )
                    staggerIdx++
                }
            }
        }
        return list
    }

    // Диспетчер событий движка: Колода → Рука, Рука/Соперник → Стол, Стол → Рука, Стол → Отбой
    LaunchedEffect(currentEventKey, view.phase) {
        val ev = view.lastEvent
        if (currentEventKey.isEmpty()) {
            processedEventKey = ""
            return@LaunchedEffect
        }
        if (currentEventKey == processedEventKey) return@LaunchedEffect

        // Ждём первого layout-прохода ТОЛЬКО при самом первом показе экрана (чтобы никогда не стартовать с (0, 0))
        if (!geometry.isReady) {
            var guard = 0
            while (!geometry.isReady && guard < 12) {
                withFrameNanos { }
                guard++
            }
        }

        when (ev.type) {
            DurakAnimEventType.DEAL -> {
                optimisticallyFlownCardIds.clear()
                geometry.clearTableSlots()
                activeFlights = emptyList()
                val flights = buildDrawFlights(ev.draws, view.myHand, baseDelayMs = 0)
                processedEventKey = currentEventKey
                addFlights(flights, lockTransitions = flights.isNotEmpty())
            }

            DurakAnimEventType.CARD_PLAYED -> {
                val card = ev.card
                if (card == null) {
                    processedEventKey = currentEventKey
                    return@LaunchedEffect
                }
                // Если карта уже плавно летит из-под пальца локального игрока — не дублируем полёт
                if (ev.actorId == view.localPlayerId && optimisticallyFlownCardIds.remove(card.id)) {
                    processedEventKey = currentEventKey
                    return@LaunchedEffect
                }
                val totalSlots = view.table.size.coerceAtLeast(ev.slotIndex + 1)
                val targetCenter = geometry.predictTableCardCenterOverlay(
                    slotIndex = ev.slotIndex,
                    totalSlots = totalSlots,
                    isDefense = ev.isDefense
                )
                val startCenter = if (ev.actorId == view.localPlayerId) {
                    geometry.handCenterOverlay()
                } else {
                    geometry.seatCenterOverlay(ev.actorId)
                }
                processedEventKey = currentEventKey
                if (startCenter != null && targetCenter != null) {
                    val targetRot = computeTableCardTilt(card, ev.isDefense)
                    val startRot = if (ev.actorId == view.localPlayerId) -6f else 12f
                    addFlights(
                        listOf(
                            DurakFlightCard(
                                id = nextFlightId(),
                                card = card,
                                startCenter = startCenter,
                                endCenter = targetCenter,
                                startRot = startRot,
                                endRot = targetRot,
                                startScale = 0.86f,
                                endScale = 1.0f,
                                widthDp = TABLE_CARD_WIDTH_DP,
                                heightDp = TABLE_CARD_HEIGHT_DP,
                                delayMs = 0,
                                durationMs = 230,
                                arcLiftPx = 18f,
                                zIndex = 96f,
                                fadeOutTail = false,
                                blocksTransitions = false,
                                hideTableCardId = card.id
                            )
                        ),
                        lockTransitions = false
                    )
                }
            }

            DurakAnimEventType.BOUT_DISCARD -> {
                optimisticallyFlownCardIds.clear()
                val target = geometry.discardCenterOverlay()
                val fallbackStart = geometry.playAreaOverlay()?.center
                val totalBoutSlots = (ev.boutCards.maxOfOrNull { it.slotIndex } ?: 0) + 1
                val sweepFlights = if (target != null) {
                    ev.boutCards.mapIndexedNotNull { idx, bc ->
                        val startPos = geometry.measuredOrPredictedTableCardCenterOverlay(
                            slotIndex = bc.slotIndex,
                            totalSlots = totalBoutSlots,
                            isDefense = bc.isDefense
                        ) ?: fallbackStart ?: return@mapIndexedNotNull null
                        DurakFlightCard(
                            id = nextFlightId(),
                            card = bc.card,
                            startCenter = startPos,
                            endCenter = target,
                            startRot = computeTableCardTilt(bc.card, bc.isDefense),
                            endRot = 24f + idx * 7f,
                            startScale = 1.0f,
                            endScale = 0.44f,
                            widthDp = TABLE_CARD_WIDTH_DP,
                            heightDp = TABLE_CARD_HEIGHT_DP,
                            delayMs = idx * 28,
                            durationMs = 310,
                            arcLiftPx = 16f,
                            zIndex = 95f + idx * 0.1f,
                            fadeOutTail = true,
                            blocksTransitions = true
                        )
                    }
                } else {
                    emptyList()
                }
                geometry.clearTableSlots()
                val drawStartDelay = (ev.boutCards.size * 28 + 200).coerceAtMost(420)
                val drawFlights = buildDrawFlights(ev.draws, view.myHand, baseDelayMs = drawStartDelay)
                processedEventKey = currentEventKey
                val all = sweepFlights + drawFlights
                addFlights(all, lockTransitions = all.isNotEmpty())
            }

            DurakAnimEventType.BOUT_TAKE -> {
                optimisticallyFlownCardIds.clear()
                val takerIsMe = ev.actorId == view.localPlayerId
                val fallbackTarget = if (takerIsMe) {
                    geometry.handCenterOverlay()
                } else {
                    geometry.seatCenterOverlay(ev.actorId)
                }
                val fallbackStart = geometry.playAreaOverlay()?.center
                val totalBoutSlots = (ev.boutCards.maxOfOrNull { it.slotIndex } ?: 0) + 1
                val takeFlights = if (fallbackTarget != null) {
                    ev.boutCards.mapIndexedNotNull { idx, bc ->
                        val startPos = geometry.measuredOrPredictedTableCardCenterOverlay(
                            slotIndex = bc.slotIndex,
                            totalSlots = totalBoutSlots,
                            isDefense = bc.isDefense
                        ) ?: fallbackStart ?: return@mapIndexedNotNull null
                        val handTarget = if (takerIsMe) {
                            val idxInHand = view.myHand.indexOfFirst { it.id == bc.card.id }
                            if (idxInHand >= 0) {
                                geometry.predictHandCardCenterAndTiltOverlay(idxInHand, view.myHand.size)
                            } else {
                                null
                            }
                        } else {
                            null
                        }
                        val targetPos = handTarget?.first ?: fallbackTarget
                        val targetRot = handTarget?.second ?: 0f
                        DurakFlightCard(
                            id = nextFlightId(),
                            card = bc.card,
                            startCenter = startPos,
                            endCenter = targetPos,
                            startRot = computeTableCardTilt(bc.card, bc.isDefense),
                            endRot = targetRot,
                            startScale = if (takerIsMe) 0.94f else 0.98f,
                            endScale = if (takerIsMe) 1.0f else 0.44f,
                            widthDp = if (takerIsMe) HAND_CARD_WIDTH_DP else TABLE_CARD_WIDTH_DP,
                            heightDp = if (takerIsMe) HAND_CARD_HEIGHT_DP else TABLE_CARD_HEIGHT_DP,
                            delayMs = idx * 30,
                            durationMs = 320,
                            arcLiftPx = 18f,
                            zIndex = 95f + idx * 0.1f,
                            fadeOutTail = !takerIsMe,
                            blocksTransitions = true,
                            hideHandCardId = if (takerIsMe) bc.card.id else null
                        )
                    }
                } else {
                    emptyList()
                }
                geometry.clearTableSlots()
                val drawStartDelay = (ev.boutCards.size * 30 + 220).coerceAtMost(440)
                val drawFlights = buildDrawFlights(ev.draws, view.myHand, baseDelayMs = drawStartDelay)
                processedEventKey = currentEventKey
                val all = takeFlights + drawFlights
                addFlights(all, lockTransitions = all.isNotEmpty())
            }

            DurakAnimEventType.NONE -> {
                processedEventKey = currentEventKey
            }
        }
    }

    // При обновлении стола удаляем устаревшие слоты выше нового размера (сохраняем при 0 для анимации ухода)
    LaunchedEffect(view.table.size) {
        if (view.table.isNotEmpty()) {
            geometry.pruneTableSlotsAbove(view.table.size)
        }
    }

    // Сброс peek-карты, если её больше нет в руке
    LaunchedEffect(view.myHand) {
        if (peekedCardKey != null && view.myHand.none { it.id == peekedCardKey }) {
            peekedCardKey = null
        }
    }

    fun snapBackDraggedCard(drag: DragCommitSnapshot) {
        val currentHand = latestView.myHand
        val idxInHand = currentHand.indexOfFirst { it.id == drag.card.id }
        val handTarget = if (idxInHand >= 0) {
            geometry.predictHandCardCenterAndTiltOverlay(idxInHand, currentHand.size)
        } else {
            null
        }
        val toCenter = handTarget?.first ?: (drag.originOverlayTopLeft + Offset(drag.widthPx * 0.5f, drag.heightPx * 0.5f))
        val toRot = handTarget?.second ?: 0f

        // В одном обновлении состояния: добавляем возвратный полёт с hideHandCardId и снимаем drag
        if (idxInHand >= 0) {
            addFlights(
                listOf(
                    DurakFlightCard(
                        id = nextFlightId(),
                        card = drag.card,
                        startCenter = drag.centerOverlay,
                        endCenter = toCenter,
                        startRot = drag.tiltDeg,
                        endRot = toRot,
                        startScale = DRAG_CARD_SCALE,
                        endScale = 1.0f,
                        widthDp = HAND_CARD_WIDTH_DP,
                        heightDp = HAND_CARD_HEIGHT_DP,
                        delayMs = 0,
                        durationMs = 190,
                        arcLiftPx = 8f,
                        zIndex = 108f,
                        fadeOutTail = false,
                        blocksTransitions = false,
                        hideHandCardId = drag.card.id
                    )
                ),
                lockTransitions = false
            )
        }
        dragController.clearDrag()
    }

    fun launchSeamlessDropToTableFlight(
        drag: DragCommitSnapshot,
        targetSlotIndex: Int,
        targetTotalSlots: Int,
        isDefense: Boolean
    ) {
        val targetCenter = geometry.predictTableCardCenterOverlay(
            slotIndex = targetSlotIndex,
            totalSlots = targetTotalSlots,
            isDefense = isDefense
        )
        val targetRot = computeTableCardTilt(drag.card, isDefense)
        if (targetCenter != null) {
            // Согласовываем визуальный размер 66dp * 1.10 = 72.6dp с 62dp * 1.17 = 72.54dp: 0px скачка!
            val matchedStartScale = (HAND_CARD_WIDTH_DP * DRAG_CARD_SCALE) / TABLE_CARD_WIDTH_DP.toFloat()
            optimisticallyFlownCardIds.add(drag.card.id)
            addFlights(
                listOf(
                    DurakFlightCard(
                        id = nextFlightId(),
                        card = drag.card,
                        startCenter = drag.centerOverlay,
                        endCenter = targetCenter,
                        startRot = drag.tiltDeg,
                        endRot = targetRot,
                        startScale = matchedStartScale,
                        endScale = 1.0f,
                        widthDp = TABLE_CARD_WIDTH_DP,
                        heightDp = TABLE_CARD_HEIGHT_DP,
                        delayMs = 0,
                        durationMs = 195,
                        arcLiftPx = 12f,
                        zIndex = 108f,
                        fadeOutTail = false,
                        blocksTransitions = false,
                        hideTableCardId = drag.card.id,
                        hideHandCardId = drag.card.id
                    )
                ),
                lockTransitions = false
            )
        }
        dragController.clearDrag()
    }

    fun commitDraggedCard(drag: DragCommitSnapshot) {
        val curView = latestView
        if (latestInputLocked || curView.phase != DurakPhase.PLAYING || drag.card.id in latestHiddenHandIds) {
            snapBackDraggedCard(drag)
            return
        }
        val pt = drag.centerOverlay
        val tb = geometry.tableBoundsOverlay()
        val overTable = (tb != null && tb.containsExpanded(pt, 12f)) || drag.delta.y < -flickUpPx
        if (!overTable) {
            snapBackDraggedCard(drag)
            return
        }

        val currentTableSize = curView.table.size

        if (curView.isMyDefense && !curView.defenderTaking) {
            // 1. Попали прямо в конкретную непобитую карту → отбиваем её
            var hitSlot: Int? = null
            var hitDist = Float.MAX_VALUE
            curView.table.forEachIndexed { idx, pair ->
                if (pair.defense == null) {
                    val rect = geometry.tableSlotBoundsOverlay(idx, currentTableSize)
                    if (rect != null && rect.containsExpanded(pt, hitMarginPx)) {
                        val dx = pt.x - rect.center.x
                        val dy = pt.y - rect.center.y
                        val dist = dx * dx + dy * dy
                        if (dist < hitDist) {
                            hitDist = dist
                            hitSlot = idx
                        }
                    }
                }
            }
            if (hitSlot != null) {
                if (onDefendCard(drag.card, hitSlot!!)) {
                    launchSeamlessDropToTableFlight(drag, hitSlot!!, currentTableSize, isDefense = true)
                    return
                }
            } else if (curView.canITransferCard(drag.card)) {
                // 2. Бросили в пустое поле стола в переводном режиме валидной картой → перевод!
                if (onTransferCard(drag.card)) {
                    launchSeamlessDropToTableFlight(drag, currentTableSize, currentTableSize + 1, isDefense = false)
                    return
                }
            } else {
                // 3. Ближайшая непобитая карта, которую эта карта способна побить
                var closestValidSlot = -1
                var closestDist = Float.MAX_VALUE
                curView.table.forEachIndexed { idx, pair ->
                    if (pair.defense == null && drag.card.beats(pair.attack, curView.trumpSuit)) {
                        val rect = geometry.tableSlotBoundsOverlay(idx, currentTableSize)
                        if (rect != null) {
                            val dx = pt.x - rect.center.x
                            val dy = pt.y - rect.center.y
                            val dist = dx * dx + dy * dy
                            if (dist < closestDist) {
                                closestDist = dist
                                closestValidSlot = idx
                            }
                        } else if (closestValidSlot < 0) {
                            closestValidSlot = idx
                        }
                    }
                }
                if (closestValidSlot >= 0 && onDefendCard(drag.card, closestValidSlot)) {
                    launchSeamlessDropToTableFlight(drag, closestValidSlot, currentTableSize, isDefense = true)
                    return
                }
            }
        } else if (curView.canIPlayAttackCard(drag.card)) {
            if (onAttackCard(drag.card)) {
                launchSeamlessDropToTableFlight(drag, currentTableSize, currentTableSize + 1, isDefense = false)
                return
            }
        }

        snapBackDraggedCard(drag)
    }

    /** Двойной клик по карте руки (Desktop): сразу ходит ею — отбивает, переводит или атакует. */
    fun playCardImmediately(card: DurakCard, cardTopLeftInHand: Offset) {
        val curView = latestView
        if (latestInputLocked || curView.phase != DurakPhase.PLAYING || card.id in latestHiddenHandIds) return
        val handTopLeft = geometry.handTopLeftOverlay()
        val corner = handTopLeft + cardTopLeftInHand
        val snap = DragCommitSnapshot(
            card = card,
            overlayTopLeft = corner,
            originOverlayTopLeft = corner,
            widthPx = with(cardMetrics) { HAND_CARD_WIDTH_DP.dp.toPx() },
            heightPx = with(cardMetrics) { HAND_CARD_HEIGHT_DP.dp.toPx() }
        )
        val tableSize = curView.table.size
        if (curView.isMyDefense && !curView.defenderTaking) {
            val slot = curView.table.indexOfFirst { it.defense == null && card.beats(it.attack, curView.trumpSuit) }
            if (slot >= 0 && onDefendCard(card, slot)) {
                launchSeamlessDropToTableFlight(snap, slot, tableSize, isDefense = true)
            } else if (curView.canITransferCard(card) && onTransferCard(card)) {
                launchSeamlessDropToTableFlight(snap, tableSize, tableSize + 1, isDefense = false)
            }
        } else if (curView.canIPlayAttackCard(card) && onAttackCard(card)) {
            launchSeamlessDropToTableFlight(snap, tableSize, tableSize + 1, isDefense = false)
        }
    }

    val latestPlayCard by rememberUpdatedState(::playCardImmediately)
    val latestCommitDragged by rememberUpdatedState(::commitDraggedCard)
    val latestSnapBackDragged by rememberUpdatedState(::snapBackDraggedCard)

    val hoveredUnbeatenSlot = dragController.hoveredUnbeatenSlot
    val isTransferDropPreview =
        dragController.isDragOverTable && hoveredUnbeatenSlot == null && view.canShowTransferZone()
    val draggedCardId = dragController.draggedCard?.id

    // Размер стола известен до первого кадра: масштаб карт не «прыгает» при повороте или Split-Screen
    BoxWithConstraints(
        modifier = modifier
            .onGloballyPositioned { coords ->
                geometry.updateRoot(coords)
            }
    ) {
        val cardScale = AdaptiveLayoutMath.durakCardScale(maxWidth.value, maxHeight.value)
        cardMetrics.scale = cardScale

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // 1. Компактный ряд ВСЕХ соперников сверху (1–5 игроков всегда помещаются без прокрутки)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(if (opponents.size >= 4) 4.dp else 7.dp),
                verticalAlignment = Alignment.Top
            ) {
                val ultraCompact = opponents.size >= 4
                opponents.forEach { opp ->
                    key(opp.id) {
                        val isAtt = opp.id == view.attackerId && view.phase == DurakPhase.PLAYING
                        val isDef = opp.id == view.defenderId && view.phase == DurakPhase.PLAYING
                        CompactOpponentSeat(
                            player = opp,
                            isAttacker = isAtt,
                            isDefender = isDef,
                            defenderTaking = isDef && view.defenderTaking,
                            activePulseState = activePulseState,
                            ultraCompact = ultraCompact,
                            palette = palette,
                            onPositioned = { coords -> geometry.updateSeat(opp.id, coords) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 2. Игровое сукно (3D-колода, отбой, полупрозрачный козырь в центре, пары карт, плавающие кнопки)
            val feltShape = RoundedCornerShape(22.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(feltShape)
                    .border(1.5.dp, palette.feltBorder, feltShape)
                    .onGloballyPositioned { coords ->
                        geometry.updateTable(coords)
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val r = maxOf(size.width, size.height) * 0.78f
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(palette.feltCenterBg, palette.feltBg),
                            center = Offset(size.width * 0.5f, size.height * 0.48f),
                            radius = r
                        )
                    )
                    val inset = 8.dp.toPx()
                    drawRoundRect(
                        color = palette.feltBorder.copy(alpha = if (palette.isNeon) 0.28f else 0.20f),
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - inset * 2f, size.height - inset * 2f),
                        cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx()),
                        style = Stroke(width = 1.dp.toPx())
                    )
                    val ovalW = size.width * 0.64f
                    val ovalH = size.height * 0.46f
                    val centerPt = Offset(size.width * 0.5f, size.height * 0.50f)
                    drawOval(
                        color = palette.feltBorder.copy(alpha = 0.10f),
                        topLeft = Offset((size.width - ovalW) * 0.5f, (size.height - ovalH) * 0.50f),
                        size = Size(ovalW, ovalH),
                        style = Stroke(width = 1.1.dp.toPx())
                    )
                    val trumpWatermarkColor = if (view.trumpSuit.isRed) {
                        palette.redSuit.copy(alpha = 0.17f)
                    } else {
                        palette.textPrimary.copy(alpha = 0.14f)
                    }
                    drawSuitSymbol(
                        suit = view.trumpSuit,
                        center = centerPt,
                        radius = min(ovalW, ovalH) * 0.34f,
                        color = trumpWatermarkColor
                    )
                }

                // Компактная 3D-колода с козырем слева сверху
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 10.dp, top = 10.dp)
                        .size(width = 58.dp, height = 44.dp)
                        .onGloballyPositioned { coords ->
                            geometry.updateDeck(coords)
                        },
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (view.trumpCard != null) {
                        Box(
                            modifier = Modifier
                                .offset(x = 18.dp, y = 1.dp)
                                .rotate(90f)
                        ) {
                            PlayingCardView(
                                card = view.trumpCard,
                                palette = palette,
                                widthDp = 30,
                                heightDp = 42,
                                isTrump = true,
                                compact = true
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(palette.screenBg.copy(alpha = 0.28f))
                                .border(1.4.dp, palette.feltBorder.copy(alpha = 0.65f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.size(18.dp)) {
                                drawSuitSymbol(
                                    suit = view.trumpSuit,
                                    center = Offset(size.width * 0.5f, size.height * 0.5f),
                                    radius = size.minDimension * 0.44f,
                                    color = if (view.trumpSuit.isRed) palette.redSuit else palette.textPrimary
                                )
                            }
                        }
                    }

                    if (view.deckCount > 1) {
                        val layers = when {
                            view.deckCount >= 22 -> 3
                            view.deckCount >= 9 -> 2
                            else -> 1
                        }
                        for (layer in (layers - 1) downTo 0) {
                            Box(modifier = Modifier.offset(x = (layer * 1.8f).dp, y = (layer * 1.8f).dp)) {
                                CardBackView(
                                    palette = palette,
                                    widthDp = 30,
                                    heightDp = 42,
                                    badgeText = if (layer == 0) "${view.deckCount}" else null
                                )
                            }
                        }
                    }
                }

                // Визуальная стопка отбоя справа сверху
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 10.dp, top = 10.dp)
                        .size(width = 40.dp, height = 44.dp)
                        .onGloballyPositioned { coords ->
                            geometry.updateDiscard(coords)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (view.discardCount > 0) {
                        val stackCount = min(3, (view.discardCount / 6) + 1)
                        for (i in 0 until stackCount) {
                            Box(
                                modifier = Modifier
                                    .offset(x = (i * 1.5f).dp, y = (-i * 1f).dp)
                                    .rotate(-12f + i * 7f)
                            ) {
                                CardBackView(
                                    palette = palette,
                                    widthDp = 28,
                                    heightDp = 38,
                                    badgeText = if (i == stackCount - 1) "${view.discardCount}" else null
                                )
                            }
                        }
                    }
                }

                // Центральные пары карт (до 6 пар: 2 ряда по 3)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 10.dp, end = 10.dp, top = 42.dp, bottom = 44.dp)
                        .onGloballyPositioned { coords ->
                            geometry.updatePlayArea(coords)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (view.table.isEmpty()) {
                        if (view.isMyPrimaryAttack && view.phase == DurakPhase.PLAYING && !isInputLocked) {
                            PulsingEmptySlotHint(
                                accentColor = palette.accent,
                                pulseState = activePulseState
                            )
                        }
                    } else {
                        val rows = view.table.chunked(3)
                        Column(
                            verticalArrangement = Arrangement.spacedBy(cardMetrics.dp(TABLE_ROW_GAP_DP)),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            rows.forEachIndexed { rowIdx, rowPairs ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(cardMetrics.dp(TABLE_COL_GAP_DP)),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    rowPairs.forEachIndexed { colIdx, pair ->
                                        val slotIndex = rowIdx * 3 + colIdx
                                        key(pair.attack.id) {
                                            val isHoveredTarget = hoveredUnbeatenSlot == slotIndex
                                            val attackTilt = remember(pair.attack.id) {
                                                computeTableCardTilt(pair.attack, isDefense = false)
                                            }
                                            val defenseTilt = remember(pair.defense?.id) {
                                                pair.defense?.let { computeTableCardTilt(it, isDefense = true) } ?: 8f
                                            }
                                            val hideAttack = pair.attack.id in hiddenTableCardIds
                                            val hideDefense = pair.defense?.id?.let { it in hiddenTableCardIds } ?: false

                                            Box(
                                                modifier = Modifier
                                                    .size(
                                                        width = cardMetrics.dp(TABLE_SLOT_WIDTH_DP),
                                                        height = cardMetrics.dp(TABLE_SLOT_HEIGHT_DP)
                                                    )
                                                    .onGloballyPositioned { coords ->
                                                        geometry.updateTableSlot(slotIndex, coords)
                                                    },
                                                contentAlignment = Alignment.TopStart
                                            ) {
                                                Box(
                                                    modifier = Modifier.graphicsLayer {
                                                        rotationZ = attackTilt
                                                        alpha = if (hideAttack) 0f else 1f
                                                    }
                                                ) {
                                                    PlayingCardView(
                                                        card = pair.attack,
                                                        palette = palette,
                                                widthDp = cardMetrics.dpRounded(TABLE_CARD_WIDTH_DP),
                                                heightDp = cardMetrics.dpRounded(TABLE_CARD_HEIGHT_DP),
                                                isTrump = pair.attack.suit == view.trumpSuit,
                                                        dropTargetGlow = isHoveredTarget
                                                    )
                                                }
                                                if (pair.defense != null) {
                                                    Box(
                                                        modifier = Modifier.graphicsLayer {
                                                            translationX = defenseOffsetPx
                                                            translationY = defenseOffsetPx
                                                            rotationZ = defenseTilt
                                                            alpha = if (hideDefense) 0f else 1f
                                                        }
                                                    ) {
                                                        PlayingCardView(
                                                            card = pair.defense,
                                                            palette = palette,
                                                            widthDp = cardMetrics.dpRounded(TABLE_CARD_WIDTH_DP),
                                                            heightDp = cardMetrics.dpRounded(TABLE_CARD_HEIGHT_DP),
                                                            isTrump = pair.defense.suit == view.trumpSuit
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

                    // Зона «ПЕРЕВОД» появляется только при перетаскивании над свободным полем в переводном режиме
                    if (isTransferDropPreview) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFF0EA5E9).copy(alpha = 0.88f))
                                .padding(horizontal = 14.dp, vertical = 5.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.SwapHoriz, null, tint = Color.White, modifier = Modifier.size(15.dp))
                                Text("ПЕРЕВОД", fontSize = 11.sp, fontWeight = FontWeight.Black, color = Color.White, letterSpacing = 0.8.sp)
                            }
                        }
                    }
                }

                // Облачко решений локального игрока
                view.me?.let { mePlayer ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 8.dp)
                    ) {
                        PlayerDecisionBubble(
                            text = mePlayer.bubbleText,
                            type = mePlayer.bubbleType,
                            seq = mePlayer.bubbleSeq
                        )
                    }
                }

                // Плавающие кнопки «Беру» / «Бито» / «Пас» справа внизу сукна
                val canTake = view.canIClickTake()
                val canPass = view.canIClickPass()
                if (canTake || canPass) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 10.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (canTake) {
                            Button(
                                onClick = onTake,
                                enabled = !isInputLocked,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFD93848),
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(50),
                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Беру", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                        if (canPass) {
                            Button(
                                onClick = onPass,
                                enabled = !isInputLocked,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accent,
                                    contentColor = palette.onAccent
                                ),
                                shape = RoundedCornerShape(50),
                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (view.defenderTaking) Icons.Rounded.Check else Icons.Rounded.DoneAll,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (view.defenderTaking) "Пас" else "Бито",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }

                // Компактный визуальный значок роли игрока слева внизу (щит / атака)
                if (view.phase == DurakPhase.PLAYING && view.me?.isOut == false) {
                    val isMyDef = view.isMyDefense
                    val isMyTurnGlow = isMyDef || view.isMyPrimaryAttack
                    if (isMyTurnGlow) {
                        PulsingRoleTurnBadge(
                            isDefense = isMyDef,
                            accentColor = palette.accent,
                            pulseState = activePulseState,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 10.dp, bottom = 10.dp)
                        )
                    }
                }

                // Анимированный оверлей финала партии
                if (view.phase == DurakPhase.GAME_OVER) {
                    val loser = view.players.firstOrNull { it.id == view.loserId }
                    val iLost = view.loserId == view.localPlayerId
                    val modalScale = remember { Animatable(0.84f) }
                    val modalAlpha = remember { Animatable(0f) }
                    LaunchedEffect(Unit) {
                        launch { modalAlpha.animateTo(1f, tween(220)) }
                        modalScale.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow))
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(feltShape)
                            .graphicsLayer { alpha = modalAlpha.value }
                            .background(palette.screenBg.copy(alpha = 0.86f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = palette.barBg,
                            contentColor = palette.textPrimary,
                            border = BorderStroke(
                                1.5.dp,
                                if (iLost) Color(0xFFFF5252).copy(alpha = 0.7f) else palette.accent.copy(alpha = 0.75f)
                            ),
                            modifier = Modifier
                                .padding(20.dp)
                                .graphicsLayer {
                                    scaleX = modalScale.value
                                    scaleY = modalScale.value
                                }
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 22.dp, vertical = 18.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.EmojiEvents,
                                    contentDescription = null,
                                    tint = if (iLost) Color(0xFFFF5252) else palette.accent,
                                    modifier = Modifier.size(42.dp)
                                )
                                Text(
                                    text = when {
                                        view.isDraw -> "НИЧЬЯ!"
                                        iLost -> "ВЫ — ДУРАК!"
                                        else -> "ПОБЕДА!"
                                    },
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Black,
                                    color = if (iLost) Color(0xFFFF5252) else palette.accent
                                )
                                Text(
                                    text = when {
                                        view.isDraw -> "Все вышли одновременно"
                                        loser != null -> "${loser.name} остался с картами"
                                        else -> ""
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textPrimary,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (canRestart) {
                                        Button(
                                            onClick = onRestart,
                                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent)
                                        ) {
                                            Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(5.dp))
                                            Text("Реванш", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    OutlinedButton(onClick = onBackToLobby) {
                                        Text("В лобби")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Изогнутый веер руки: жесты обрабатываются на статичном контейнере (без петли координат!)
            // На Desktop двойной клик по карте сразу ходит ею
            val doubleClickPlay = AppPlatform.current.handlesGameKeys
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(cardMetrics.dp(HAND_CONTAINER_HEIGHT_DP))
                    .onGloballyPositioned { coords ->
                        geometry.updateHand(coords)
                    }
                    // Ключ — масштаб карт: при повороте/изменении размера жесты пересчитывают px заново
                    .pointerInput(cardScale, doubleClickPlay) {
                        val cardWPx = with(cardMetrics) { HAND_CARD_WIDTH_DP.dp.toPx() }
                        val cardHPx = with(cardMetrics) { HAND_CARD_HEIGHT_DP.dp.toPx() }
                        val halfW = cardWPx * 0.5f
                        val halfH = cardHPx * 0.5f

                        fun hitTestCardInHand(
                            localPos: Offset,
                            hand: List<DurakCard>,
                            peekedId: String?,
                            hiddenIds: Set<String>,
                            containerWidthPx: Float
                        ): Pair<DurakCard, Offset>? {
                            if (hand.isEmpty()) return null
                            // Проверяем сначала приподнятую карту (верхний zIndex), затем справа налево
                            val orderedIndices = ArrayList<Int>(hand.size)
                            val peekIdx = if (peekedId != null) hand.indexOfFirst { it.id == peekedId } else -1
                            if (peekIdx >= 0) orderedIndices.add(peekIdx)
                            for (i in hand.lastIndex downTo 0) {
                                if (i != peekIdx) orderedIndices.add(i)
                            }
                            for (idx in orderedIndices) {
                                val card = hand[idx]
                                if (card.id in hiddenIds) continue
                                val anim = handCardAnimRegistry[card.id]
                                val fallback = computeHandCardLayout(idx, hand.size, containerWidthPx, cardMetrics)
                                val x = anim?.x?.value ?: fallback.xPx
                                val y = anim?.y?.value ?: fallback.yPx
                                val tilt = anim?.tilt?.value ?: fallback.tiltDeg
                                val scale = (anim?.scale?.value ?: 1f).coerceAtLeast(0.5f)
                                val cx = x + halfW
                                val cy = y + halfH
                                val dx = localPos.x - cx
                                val dy = localPos.y - cy
                                val rad = (-tilt * (PI / 180.0))
                                val cosR = cos(rad).toFloat()
                                val sinR = sin(rad).toFloat()
                                val unrotX = (dx * cosR - dy * sinR) / scale
                                val unrotY = (dx * sinR + dy * cosR) / scale
                                if (abs(unrotX) <= halfW && abs(unrotY) <= halfH) {
                                    return card to Offset(x, y)
                                }
                            }
                            return null
                        }

                        var lastTapCardId: String? = null
                        var lastTapTimeMs = 0L
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (latestInputLocked) return@awaitEachGesture
                            val curHand = latestView.myHand
                            val hidden = latestHiddenHandIds
                            val containerW = size.width.toFloat()
                            val hit = hitTestCardInHand(down.position, curHand, latestPeekedCardKey, hidden, containerW)
                            if (hit == null) {
                                // Тап в пустую область руки опускает приподнятую карту
                                peekedCardKey = null
                                return@awaitEachGesture
                            }

                            val (hitCard, cardTopLeftInHand) = hit
                            val pointerId = down.id
                            val touchSlop = viewConfiguration.touchSlop
                            var dragStarted = false
                            var cancelled = false
                            var dragCompleted = false
                            var releaseTimeMs = 0L

                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == pointerId }
                                    if (change == null) {
                                        cancelled = true
                                        break
                                    }
                                    if (change.isConsumed && !dragStarted) {
                                        cancelled = true
                                        break
                                    }
                                    if (!change.pressed) {
                                        if (dragStarted) change.consume()
                                        releaseTimeMs = change.uptimeMillis
                                        break
                                    }
                                    val pos = change.position
                                    if (!dragStarted) {
                                        val dist = (pos - down.position).getDistance()
                                        if (dist >= touchSlop) {
                                            if (latestInputLocked || hitCard.id in latestHiddenHandIds) {
                                                cancelled = true
                                                break
                                            }
                                            dragStarted = true
                                            change.consume()
                                            peekedCardKey = null
                                            val handTopLeftOverlay = geometry.handTopLeftOverlay()
                                            dragController.startDrag(
                                                card = hitCard,
                                                cardStartOverlayTopLeft = handTopLeftOverlay + cardTopLeftInHand,
                                                initialFingerOverlay = handTopLeftOverlay + down.position,
                                                currentFingerOverlay = handTopLeftOverlay + pos,
                                                widthPx = cardWPx,
                                                heightPx = cardHPx
                                            )
                                            dragController.updateDrag(
                                                fingerOverlay = handTopLeftOverlay + pos,
                                                view = latestView,
                                                geometry = geometry,
                                                hitMarginPx = hitMarginPx,
                                                flickUpPx = flickUpPx
                                            )
                                        }
                                    } else {
                                        change.consume()
                                        val handTopLeftOverlay = geometry.handTopLeftOverlay()
                                        dragController.updateDrag(
                                            fingerOverlay = handTopLeftOverlay + pos,
                                            view = latestView,
                                            geometry = geometry,
                                            hitMarginPx = hitMarginPx,
                                            flickUpPx = flickUpPx
                                        )
                                    }
                                }

                                if (dragStarted) {
                                    val snap = dragController.snapshot()
                                    dragCompleted = true
                                    if (snap != null) {
                                        if (cancelled) {
                                            latestSnapBackDragged(snap)
                                        } else {
                                            latestCommitDragged(snap)
                                        }
                                    } else {
                                        dragController.clearDrag()
                                    }
                                } else if (!cancelled && !latestInputLocked && hitCard.id !in latestHiddenHandIds) {
                                    val isDoubleClick = doubleClickPlay && lastTapCardId == hitCard.id &&
                                        releaseTimeMs - lastTapTimeMs <= viewConfiguration.doubleTapTimeoutMillis
                                    lastTapCardId = if (isDoubleClick) null else hitCard.id
                                    lastTapTimeMs = releaseTimeMs
                                    peekedCardKey = null
                                    if (isDoubleClick) {
                                        latestPlayCard?.invoke(hitCard, cardTopLeftInHand)
                                    } else {
                                        peekedCardKey = if (latestPeekedCardKey == hitCard.id) null else hitCard.id
                                    }
                                }
                            } finally {
                                if (dragStarted && !dragCompleted) {
                                    dragController.clearDrag()
                                }
                            }
                        }
                    }
            ) {
                val hand = view.myHand
                if (hand.isNotEmpty()) {
                    val containerWidthPx = with(density) { maxWidth.toPx() }
                    val peekLiftPx = with(cardMetrics) { HAND_PEEK_LIFT_DP.dp.toPx() }
                    Box(modifier = Modifier.fillMaxSize()) {
                        hand.forEachIndexed { idx, card ->
                            key(card.id) {
                                val isBeingDragged = draggedCardId == card.id
                                val isCardInFlight = card.id in hiddenHandCardIds
                                val isPeeked = peekedCardKey == card.id && !isBeingDragged && !isCardInFlight
                                val slotSpec = computeHandCardLayout(idx, hand.size, containerWidthPx, cardMetrics)
                                FanCardItem(
                                    card = card,
                                    cardMetrics = cardMetrics,
                                    cardScale = cardScale,
                                    palette = palette,
                                    isTrump = card.suit == view.trumpSuit,
                                    targetX = slotSpec.xPx,
                                    targetY = slotSpec.yPx + if (isPeeked) peekLiftPx else 0f,
                                    targetTilt = if (isPeeked) 0f else slotSpec.tiltDeg,
                                    targetScale = if (isPeeked) 1.06f else 1f,
                                    isHidden = isBeingDragged || isCardInFlight,
                                    zOrder = if (isPeeked) 30f else idx.toFloat(),
                                    registry = handCardAnimRegistry
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Общий верхний слой перелётов карт (overlay поверх всего — чистый graphicsLayer)
        activeFlights.forEach { flight ->
            key(flight.id) {
                DurakFlightOverlayItem(
                    flight = flight,
                    cardMetrics = cardMetrics,
                    cardScale = cardScale,
                    trumpSuit = view.trumpSuit,
                    palette = palette,
                    onFinished = { onFlightFinished(flight.id) }
                )
            }
        }

        // 5. Изолированный оверлей карты под пальцем (читает координаты только в graphicsLayer — 0 рекомпозиций!)
        DraggedCardOverlay(
            dragController = dragController,
            cardMetrics = cardMetrics,
            cardScale = cardScale,
            trumpSuit = view.trumpSuit,
            palette = palette
        )
    }
}

@Composable
private fun DraggedCardOverlay(
    dragController: DurakDragController,
    cardMetrics: DurakCardMetrics,
    // Участвует только как ключ рекомпозиции: масштаб карт меняется при повороте
    @Suppress("UNUSED_PARAMETER") cardScale: Float,
    trumpSuit: DurakSuit,
    palette: DurakPalette
) {
    val card = dragController.draggedCard ?: return
    val dragCardShape = remember { RoundedCornerShape(7.dp) }
    Box(
        modifier = Modifier
            .zIndex(110f)
            .graphicsLayer {
                val pos = dragController.currentOverlayTopLeft
                val dx = pos.x - dragController.originOverlayTopLeft.x
                translationX = pos.x
                translationY = pos.y
                scaleX = DRAG_CARD_SCALE
                scaleY = DRAG_CARD_SCALE
                rotationZ = (dx * 0.035f).coerceIn(-12f, 12f)
                shape = dragCardShape
                shadowElevation = 18f
            }
    ) {
        PlayingCardView(
            card = card,
            palette = palette,
            widthDp = cardMetrics.dpRounded(HAND_CARD_WIDTH_DP),
            heightDp = cardMetrics.dpRounded(HAND_CARD_HEIGHT_DP),
            isTrump = card.suit == trumpSuit
        )
    }
}

@Composable
private fun FanCardItem(
    card: DurakCard,
    cardMetrics: DurakCardMetrics,
    // Участвует только как ключ рекомпозиции: масштаб карт меняется при повороте
    @Suppress("UNUSED_PARAMETER") cardScale: Float,
    palette: DurakPalette,
    isTrump: Boolean,
    targetX: Float,
    targetY: Float,
    targetTilt: Float,
    targetScale: Float,
    isHidden: Boolean,
    zOrder: Float,
    registry: MutableMap<String, CardAnimSnapshot>
) {
    // Плавное перестроение веера применяется только к неактивным картам и читается строго в graphicsLayer
    val animX = animateFloatAsState(
        targetValue = targetX,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMedium),
        label = "fan_x"
    )
    val animY = animateFloatAsState(
        targetValue = targetY,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "fan_y"
    )
    val animTilt = animateFloatAsState(
        targetValue = targetTilt,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMedium),
        label = "fan_tilt"
    )
    val animScale = animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = Spring.StiffnessMedium),
        label = "fan_scale"
    )

    DisposableEffect(card.id) {
        registry[card.id] = CardAnimSnapshot(animX, animY, animTilt, animScale)
        onDispose {
            registry.remove(card.id)
        }
    }

    Box(
        modifier = Modifier
            .zIndex(zOrder)
            .graphicsLayer {
                translationX = animX.value
                translationY = animY.value
                rotationZ = animTilt.value
                scaleX = animScale.value
                scaleY = animScale.value
                alpha = if (isHidden) 0f else 1f
            }
    ) {
        PlayingCardView(
            card = card,
            palette = palette,
            widthDp = cardMetrics.dpRounded(HAND_CARD_WIDTH_DP),
            heightDp = cardMetrics.dpRounded(HAND_CARD_HEIGHT_DP),
            isTrump = isTrump
        )
    }
}

@Composable
private fun DurakFlightOverlayItem(
    flight: DurakFlightCard,
    cardMetrics: DurakCardMetrics,
    // Участвует только как ключ рекомпозиции: масштаб карт меняется при повороте
    @Suppress("UNUSED_PARAMETER") cardScale: Float,
    trumpSuit: DurakSuit,
    palette: DurakPalette,
    onFinished: () -> Unit
) {
    // Половины карты — в реальных px с текущим масштабом: центр перелёта совпадает со слотом
    val halfW = remember(cardMetrics, flight.widthDp, cardScale) { with(cardMetrics) { flight.widthDp.dp.toPx() * 0.5f } }
    val halfH = remember(cardMetrics, flight.heightDp, cardScale) { with(cardMetrics) { flight.heightDp.dp.toPx() * 0.5f } }
    val progress = remember(flight.id) { Animatable(0f) }
    val started = remember(flight.id) { mutableStateOf(flight.delayMs <= 0) }
    val latestOnFinished by rememberUpdatedState(onFinished)

    LaunchedEffect(flight.id) {
        if (flight.delayMs > 0) {
            delay(flight.delayMs.toLong())
        }
        started.value = true
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = flight.durationMs, easing = FastOutSlowInEasing)
        )
        latestOnFinished()
    }

    Box(
        modifier = Modifier
            .zIndex(flight.zIndex)
            .graphicsLayer {
                if (!started.value) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val p = progress.value
                val arcLift = sin(p * PI).toFloat() * flight.arcLiftPx
                val cx = flight.startCenter.x + (flight.endCenter.x - flight.startCenter.x) * p
                val cy = flight.startCenter.y + (flight.endCenter.y - flight.startCenter.y) * p - arcLift
                translationX = cx - halfW
                translationY = cy - halfH
                val s = flight.startScale + (flight.endScale - flight.startScale) * p
                scaleX = s
                scaleY = s
                rotationZ = flight.startRot + (flight.endRot - flight.startRot) * p
                alpha = if (flight.fadeOutTail && p > 0.74f) {
                    ((1f - p) / 0.26f).coerceIn(0f, 1f)
                } else {
                    1f
                }
            }
    ) {
        if (flight.card != null) {
            PlayingCardView(
                card = flight.card,
                palette = palette,
                widthDp = cardMetrics.dpRounded(flight.widthDp),
                heightDp = cardMetrics.dpRounded(flight.heightDp),
                isTrump = flight.card.suit == trumpSuit
            )
        } else {
            CardBackView(
                palette = palette,
                widthDp = cardMetrics.dpRounded(flight.widthDp),
                heightDp = cardMetrics.dpRounded(flight.heightDp)
            )
        }
    }
}

@Composable
private fun PulsingEmptySlotHint(
    accentColor: Color,
    pulseState: State<Float>
) {
    Canvas(
        modifier = Modifier.size(width = 74.dp, height = 102.dp)
    ) {
        val pulse = pulseState.value
        val radius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
        drawRoundRect(
            color = accentColor.copy(alpha = 0.05f * pulse),
            cornerRadius = radius
        )
        drawRoundRect(
            color = accentColor.copy(alpha = 0.25f + 0.35f * pulse),
            cornerRadius = radius,
            style = Stroke(width = 1.6.dp.toPx())
        )
    }
}

@Composable
private fun PulsingRoleTurnBadge(
    isDefense: Boolean,
    accentColor: Color,
    pulseState: State<Float>,
    modifier: Modifier = Modifier
) {
    val baseBg = if (isDefense) Color(0xFFFF4D5E) else accentColor
    val baseStroke = if (isDefense) Color(0xFFFF6B7A) else accentColor
    Box(
        modifier = modifier
            .size(28.dp)
            .drawWithContent {
                val p = pulseState.value
                drawCircle(color = baseBg.copy(alpha = 0.22f + 0.16f * p))
                drawCircle(
                    color = baseStroke.copy(alpha = p),
                    style = Stroke(width = 1.2.dp.toPx())
                )
                drawContent()
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isDefense) Icons.Rounded.Shield else Icons.Rounded.Style,
            contentDescription = null,
            tint = if (isDefense) Color(0xFFFF7A85) else accentColor,
            modifier = Modifier.size(15.dp)
        )
    }
}

@Composable
private fun CompactOpponentSeat(
    player: DurakPublicPlayer,
    isAttacker: Boolean,
    isDefender: Boolean,
    defenderTaking: Boolean,
    activePulseState: State<Float>,
    ultraCompact: Boolean,
    palette: DurakPalette,
    onPositioned: (LayoutCoordinates) -> Unit,
    modifier: Modifier = Modifier
) {
    val scaleState = animateFloatAsState(
        targetValue = if (isAttacker || isDefender) 1.04f else 0.96f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "seat_scale"
    )
    val baseBorderColor = when {
        player.isOut -> palette.feltBorder.copy(alpha = 0.25f)
        isDefender -> Color(0xFFFF4D5E)
        isAttacker -> palette.accent
        else -> palette.feltBorder.copy(alpha = 0.35f)
    }
    val shouldPulseBorder = !player.isOut && (isAttacker || isDefender)
    val strokeWidthDp = if (shouldPulseBorder) 1.6.dp else 0.9.dp

    Box(
        modifier = modifier.onGloballyPositioned(onPositioned),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .graphicsLayer {
                    val s = scaleState.value
                    scaleX = s
                    scaleY = s
                    alpha = if (player.isOut) 0.58f else 1f
                }
                .clip(RoundedCornerShape(12.dp))
                .background(palette.barBg)
                .drawWithContent {
                    drawContent()
                    val borderColor = if (shouldPulseBorder) {
                        baseBorderColor.copy(alpha = activePulseState.value)
                    } else {
                        baseBorderColor
                    }
                    val radius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                    val sw = strokeWidthDp.toPx()
                    drawRoundRect(
                        color = borderColor,
                        topLeft = Offset(sw * 0.5f, sw * 0.5f),
                        size = Size(size.width - sw, size.height - sw),
                        cornerRadius = radius,
                        style = Stroke(width = sw)
                    )
                }
                .padding(horizontal = if (ultraCompact) 3.dp else 6.dp, vertical = if (ultraCompact) 4.dp else 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(if (ultraCompact) 14.dp else 16.dp)
                        .clip(CircleShape)
                        .background((if (isDefender) Color(0xFFFF4D5E) else palette.accent).copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when {
                            isDefender -> Icons.Rounded.Shield
                            player.isBot -> Icons.Rounded.SmartToy
                            else -> Icons.Rounded.Person
                        },
                        contentDescription = null,
                        tint = if (player.isOut) palette.textMuted else if (isDefender) Color(0xFFFF6B7A) else palette.accent,
                        modifier = Modifier.size(if (ultraCompact) 9.dp else 11.dp)
                    )
                }
                Spacer(Modifier.width(3.dp))
                Text(
                    text = player.name,
                    fontSize = if (ultraCompact) 9.5.sp else 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(3.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                val showBacks = min(player.cardCount, if (ultraCompact) 3 else 5)
                if (showBacks > 0) {
                    val step = if (ultraCompact) 4 else 5
                    Box(
                        modifier = Modifier.size(width = (8 + (showBacks - 1) * step).dp, height = 13.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        repeat(showBacks) { i ->
                            val angle = (i - (showBacks - 1) / 2f) * 7f
                            Box(
                                modifier = Modifier
                                    .offset(x = (i * step).dp)
                                    .rotate(angle)
                                    .size(width = 8.dp, height = 12.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(palette.cardBack)
                                    .border(0.6.dp, palette.cardBackAccent.copy(alpha = 0.7f), RoundedCornerShape(2.dp))
                            )
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = if (player.isOut) "#${player.finishPlace}" else "${player.cardCount}",
                    fontSize = if (ultraCompact) 10.sp else 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (player.isOut) palette.accent else palette.textPrimary
                )
            }
        }

        val persistentText = when {
            player.bubbleText.isNotEmpty() -> player.bubbleText
            defenderTaking -> "БЕРУ"
            player.hasPassed -> "ПАС"
            else -> ""
        }
        val persistentType = when {
            player.bubbleText.isNotEmpty() -> player.bubbleType
            defenderTaking -> "TAKE"
            player.hasPassed -> "PAS"
            else -> ""
        }
        val effectiveSeq = if (player.bubbleText.isNotEmpty()) player.bubbleSeq else if (defenderTaking || player.hasPassed) -1 else 0
        PlayerDecisionBubble(
            text = persistentText,
            type = persistentType,
            seq = effectiveSeq,
            keepVisible = (defenderTaking || player.hasPassed) && player.bubbleText.isEmpty()
        )
    }
}

@Composable
private fun PlayerDecisionBubble(
    text: String,
    type: String,
    seq: Int,
    keepVisible: Boolean = false
) {
    if (text.isBlank()) return
    var visible by remember(seq, text) { mutableStateOf(true) }
    val scale = remember(seq, text) { Animatable(0.55f) }
    val alpha = remember(seq, text) { Animatable(0f) }

    LaunchedEffect(seq, text, keepVisible) {
        visible = true
        scale.snapTo(0.55f)
        alpha.snapTo(0f)
        launch { scale.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessMedium)) }
        alpha.animateTo(1f, tween(120))
        if (!keepVisible) {
            val holdMs = if (type == "TRANSFER") 1900L else 1500L
            delay(holdMs)
            alpha.animateTo(0f, tween(240))
            visible = false
        }
    }

    if (!visible) return

    val (bgColor, fgColor) = when (type) {
        "TRANSFER" -> Color(0xFF0EA5E9) to Color.White
        "TAKE" -> Color(0xFFDC2626) to Color.White
        "BITO" -> Color(0xFF16A34A) to Color.White
        "PAS" -> Color(0xFF475569) to Color.White
        "OUT" -> Color(0xFFEAB308) to Color(0xFF1A1400)
        else -> Color(0xFF1E293B) to Color.White
    }

    Box(
        modifier = Modifier
            .zIndex(40f)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                this.alpha = alpha.value
            }
            .shadow(4.dp, RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .background(bgColor)
            .border(1.dp, Color.White.copy(alpha = 0.38f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.4.sp,
            color = fgColor,
            maxLines = 1
        )
    }
}
