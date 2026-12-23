package com.myplayer.app.system

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max

/**
 * Единая полоса прокрутки: тонкий ползунок у правого края любой прокручиваемой области.
 * Полоса видна, только пока содержимое не помещается; её можно тащить, щелчок по дорожке
 * переносит ползунок к указателю.
 */

/** Насколько прокручена область: смещение от начала прокрутки, её предел и окно (пиксели). */
internal data class ScrollMetrics(
    val offset: Float,
    val maxOffset: Float,
    val viewport: Float,
    /** Список растёт снизу вверх (чат): начало прокрутки — самые новые, ползунок стоит внизу. */
    val reverse: Boolean
) {
    /** Доля прокрутки: 0 — в начале, 1 — в конце. */
    val fraction: Float get() = if (maxOffset <= 0f) 0f else (offset / maxOffset).coerceIn(0f, 1f)

    /** Где стоит ползунок на дорожке сверху вниз. */
    val thumbFraction: Float get() = if (reverse) 1f - fraction else fraction

    /** Начало и длина ползунка на дорожке длиной [trackLength] (не короче [minLength]). */
    fun thumb(trackLength: Float, minLength: Float): Pair<Float, Float> {
        val length = max(minLength, trackLength * viewport / (maxOffset + viewport)).coerceAtMost(trackLength)
        return (trackLength - length) * thumbFraction to length
    }
}

/** Возвращает null, пока прокручивать нечего. */
internal fun scrollMetrics(state: ScrollableState): ScrollMetrics? = when (state) {
    is ScrollState -> scrollMetrics(state)
    is LazyListState -> scrollMetrics(state.layoutInfo)
    else -> null
}

internal fun scrollMetrics(state: ScrollState): ScrollMetrics? {
    val max = state.maxValue
    if (max <= 0) return null
    return ScrollMetrics(state.value.toFloat(), max.toFloat(), state.viewportSize.toFloat(), reverse = false)
}

/**
 * Список: размер содержимого оценивается по видимым элементам — у невидимых размеры неизвестны.
 * У списка, растущего снизу вверх, отсчёт тот же: от нулевого элемента, только он внизу.
 */
internal fun scrollMetrics(info: LazyListLayoutInfo): ScrollMetrics? {
    val items = info.visibleItemsInfo
    val total = info.totalItemsCount
    if (items.isEmpty() || total == 0 || info.orientation != Orientation.Vertical) return null
    val viewport = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
    val first = items.first()
    val last = items.last()
    val count = last.index - first.index + 1
    val spacing = info.mainAxisItemSpacing
    val span = abs(last.offset + last.size - first.offset)
    // средний шаг элементов: размер + промежуток (после крайнего элемента промежутка нет)
    val pitch = (span - spacing * (count - 1)).toFloat() / count + spacing
    val maxOffset = total * pitch - spacing + info.beforeContentPadding + info.afterContentPadding - viewport
    if (maxOffset <= 0f) return null
    return ScrollMetrics(first.index * pitch - first.offset, maxOffset, viewport, info.reverseLayout)
}

internal object DesktopScrollbar {
    val Thickness = 8.dp
    private val ThumbWidth = 5.dp
    private val ThumbMin = 24.dp
    private val TrackPadding = 2.dp

    /**
     * Полоса поверх правого края области. Место под неё либо занимает сам модификатор
     * ([reserveSpace] — для простой прокрутки), либо его оставляет список в отступе содержимого.
     */
    @Composable
    fun modifier(state: ScrollableState, reserveSpace: Boolean): Modifier {
        val idle = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        val active = MaterialTheme.colorScheme.onSurface
        val hovered = remember(state) { mutableStateOf(false) }
        val overlay = Modifier
            .pointerHoverIcon(if (hovered.value) PointerIcon.Hand else PointerIcon.Default)
            .pointerInput(state) { input(state, hovered) }
            .drawWithContent {
                drawContent()
                val metrics = scrollMetrics(state) ?: return@drawWithContent
                val (start, length) = metrics.thumb(trackLength, ThumbMin.toPx())
                val width = ThumbWidth.toPx()
                drawRoundRect(
                    color = if (hovered.value) active else idle,
                    topLeft = Offset(size.width - Thickness.roundToPx() / 2f - width / 2f, TrackPadding.toPx() + start),
                    size = Size(width, length),
                    cornerRadius = CornerRadius(width / 2f)
                )
            }
        return if (!reserveSpace) overlay else overlay.layout { measurable, constraints ->
            // место под полосу резервируется, только когда есть что прокручивать
            val strip = if (state.canScrollForward || state.canScrollBackward) Thickness.roundToPx() else 0
            val child = measurable.measure(
                constraints.copy(
                    minWidth = (constraints.minWidth - strip).coerceAtLeast(0),
                    maxWidth = if (constraints.hasBoundedWidth) (constraints.maxWidth - strip).coerceAtLeast(0) else constraints.maxWidth
                )
            )
            layout(child.width + strip, child.height) { child.placeRelative(0, 0) }
        }
    }

    /** Дорожка — высота области без отступов сверху и снизу. */
    private val DrawScope.trackLength: Float
        get() = size.height - TrackPadding.toPx() * 2

    private fun AwaitPointerEventScope.trackLength(): Float = size.height - TrackPadding.toPx() * 2

    private fun AwaitPointerEventScope.inStrip(position: Offset): Boolean = position.x >= size.width - Thickness.roundToPx()

    /**
     * События берутся в первой фазе, раньше прокрутки самой области: нажатие на полосе поглощается,
     * и перетаскивание не прокручивает содержимое.
     */
    private suspend fun PointerInputScope.input(state: ScrollableState, hovered: MutableState<Boolean>) =
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pointer = event.changes.firstOrNull()
                when (event.type) {
                    PointerEventType.Exit -> hovered.value = false
                    PointerEventType.Enter, PointerEventType.Move -> pointer?.let { hovered.value = inStrip(it.position) }
                    PointerEventType.Press -> pointer?.takeIf { inStrip(it.position) }?.let {
                        event.changes.forEach { change -> change.consume() }
                        drag(state, event)
                    }
                    else -> {}
                }
            }
        }

    /** Смещение, которое получится, когда ползунок уйдёт вниз по дорожке на [thumbDelta]. */
    private fun ScrollMetrics.target(thumbDelta: Float, scale: Float): Float =
        // у обратного списка вниз по дорожке — назад по содержимому
        (offset + (if (reverse) -thumbDelta else thumbDelta) * scale).coerceIn(0f, maxOffset)

    /** Перетаскивание ползунка; щелчок по дорожке переносит ползунок к указателю. */
    private suspend fun AwaitPointerEventScope.drag(state: ScrollableState, down: PointerEvent) {
        val metrics = scrollMetrics(state) ?: return
        val press = down.changes.first()
        val length = metrics.thumb(trackLength(), ThumbMin.toPx()).second
        val travel = (trackLength() - length).coerceAtLeast(1f)
        // сколько пикселей содержимого приходится на пиксель дорожки
        val scale = metrics.maxOffset / travel
        // верх ползунка — с учётом отступа дорожки, как при рисовании
        val start = TrackPadding.toPx() + travel * metrics.thumbFraction
        // щелчок по дорожке вне ползунка: тот перескакивает так, чтобы указатель попал на его середину
        val jump = if (press.position.y in start..(start + length)) 0f else press.position.y - start - length / 2
        fun follow(thumbDelta: Float) {
            // перетаскивание прокручивает сразу, без анимации
            val now = scrollMetrics(state) ?: return
            val delta = metrics.target(thumbDelta, scale) - now.offset
            if (abs(delta) >= 1f) state.dispatchRawDelta(delta)
        }
        follow(jump)
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val move = event.changes.firstOrNull { it.id == press.id } ?: break
            if (!move.pressed) break
            move.consume()
            follow(jump + move.position.y - press.position.y)
        }
    }
}
