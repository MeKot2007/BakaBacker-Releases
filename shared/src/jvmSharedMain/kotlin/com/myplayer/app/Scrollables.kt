package com.myplayer.app

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.verticalScroll as foundationVerticalScroll
import androidx.compose.foundation.lazy.LazyColumn as foundationLazyColumn
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/**
 * Список и прокручиваемая колонка с единой полосой прокрутки: на Desktop у длинного списка
 * справа появляется полоса, на Android всё как раньше. Файлы пакета не импортируют
 * одноимённые функции библиотеки — тогда вызовы попадают сюда.
 */
@Composable
fun LazyColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    reverseLayout: Boolean = false,
    verticalArrangement: Arrangement.Vertical = if (!reverseLayout) Arrangement.Top else Arrangement.Bottom,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    flingBehavior: FlingBehavior = ScrollableDefaults.flingBehavior(),
    userScrollEnabled: Boolean = true,
    content: LazyListScope.() -> Unit
) {
    val platform = AppPlatform.current
    val direction = LocalLayoutDirection.current
    // место под полосу — отступ содержимого: колесо над полосой продолжает прокручивать список
    val strip = if (platform.scrollbarWidth > 0.dp && (state.canScrollForward || state.canScrollBackward)) platform.scrollbarWidth else 0.dp
    foundationLazyColumn(
        modifier = modifier.then(platform.verticalScrollbar(state, reserveSpace = false)),
        state = state,
        contentPadding = if (strip > 0.dp) PaddingValues(
            start = contentPadding.calculateStartPadding(direction),
            top = contentPadding.calculateTopPadding(),
            end = contentPadding.calculateEndPadding(direction) + strip,
            bottom = contentPadding.calculateBottomPadding()
        ) else contentPadding,
        reverseLayout = reverseLayout,
        verticalArrangement = verticalArrangement,
        horizontalAlignment = horizontalAlignment,
        flingBehavior = flingBehavior,
        userScrollEnabled = userScrollEnabled,
        content = content
    )
}

/** То же для обычной колонки: полоса занимает место у правого края, только когда есть что прокручивать. */
@Composable
fun Modifier.verticalScroll(
    state: ScrollState,
    enabled: Boolean = true,
    flingBehavior: FlingBehavior? = null,
    reverseScrolling: Boolean = false
): Modifier = foundationVerticalScroll(state = state, enabled = enabled, flingBehavior = flingBehavior, reverseScrolling = reverseScrolling)
    .then(AppPlatform.current.verticalScrollbar(state, reserveSpace = true))
