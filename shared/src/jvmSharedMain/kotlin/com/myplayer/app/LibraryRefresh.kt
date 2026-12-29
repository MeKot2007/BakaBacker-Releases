package com.myplayer.app

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

internal class LibraryRefresh(val isRefreshing: Boolean, val target: Any? = null, val run: () -> Unit)

internal fun <P : Any> streamingRefresh(
    playlist: P?, loadingPlaylist: Boolean, openPlaylist: (P) -> Unit,
    query: String, searching: Boolean, search: () -> Unit,
    loadingLibrary: Boolean, reload: () -> Unit
): LibraryRefresh = when {
    playlist != null -> LibraryRefresh(loadingPlaylist, playlist) { openPlaylist(playlist) }
    query.isNotBlank() -> LibraryRefresh(searching, query, search)
    else -> LibraryRefresh(loadingLibrary, run = reload)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryRefreshBox(
    page: Any,
    refresh: LibraryRefresh,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    if (AppPlatform.current.platformName != "desktop") {
        PullToRefreshBox(isRefreshing = refresh.isRefreshing, onRefresh = refresh.run, modifier = modifier, content = content)
        return
    }

    // Колесо не завершает жест отпусканием пальца. Показываем кнопку, когда
    // список уже не может прокрутиться выше. Сама прокрутка запрос не запускает.
    var prompt by remember(page, refresh.target, refresh.isRefreshing) { mutableIntStateOf(0) }
    val connection = remember(page, refresh.target, refresh.isRefreshing) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && !refresh.isRefreshing) {
                    if (available.y > 0f) prompt++
                    else if (consumed.y < 0f || available.y < 0f) prompt = 0
                }
                return Offset.Zero
            }
        }
    }
    // У короткого списка без диапазона прокрутки Compose не вызывает onPostScroll.
    // Смотрим только на оставшиеся после обработки дочерними элементами события.
    val wheel = Modifier.pointerInput(page, refresh.target, refresh.isRefreshing) {
        if (refresh.isRefreshing) return@pointerInput
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                if (event.type != PointerEventType.Scroll) continue
                val change = event.changes.firstOrNull() ?: continue
                if (change.scrollDelta.y > 0f) prompt = 0
                else if (change.scrollDelta.y < 0f && !change.isConsumed) prompt++
            }
        }
    }
    Box(modifier.nestedScroll(connection).then(wheel)) {
        content()
        if (prompt != 0 || refresh.isRefreshing) {
            val interaction = remember { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            LaunchedEffect(prompt, hovered) {
                if (!hovered && prompt != 0) {
                    delay(4_000)
                    prompt = 0
                }
            }
            FilledTonalIconButton(
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
                interactionSource = interaction,
                enabled = !refresh.isRefreshing,
                onClick = {
                    prompt = 0
                    refresh.run()
                }
            ) {
                if (refresh.isRefreshing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Icon(Icons.Rounded.Refresh, contentDescription = "Обновить текущую страницу")
            }
        }
    }
}
