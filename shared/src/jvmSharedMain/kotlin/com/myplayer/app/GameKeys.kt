package com.myplayer.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Клавиатура игры. На Desktop корень игры берёт фокус, пока игра открыта: клавиши достаются игре,
 * а не глобальным медиа-хоткеям и кнопкам под ней. Клик по полю возвращает фокус игре, даже если его
 * забрала экранная кнопка. Esc не перехватывается — «назад» работает как всегда.
 * На Android модификатор ничего не делает: там управление жестами и экранными кнопками.
 *
 * [onKey] получает и нажатия, и отпускания (см. [pressed] и [released]); удерживаемая клавиша
 * присылает повторные нажатия — доходит одно, пока клавишу не отпустят. При [enabled] = false
 * (пауза, чужой диалог) клавиши всё равно не уходят дальше — игра открыта, и «пробел» не должен
 * ставить плеер на паузу. Когда игра теряет фокус или [enabled] гаснет, зажатые клавиши считаются
 * отпущенными и игра узнаёт об этом через [onReleaseAll].
 */
@Composable
fun Modifier.gameKeys(
    enabled: Boolean = true,
    focusKey: Any? = null,
    onReleaseAll: () -> Unit = {},
    onKey: (KeyEvent) -> Boolean
): Modifier {
    if (!AppPlatform.current.handlesGameKeys) return this
    val requester = remember { FocusRequester() }
    val heldKeys = remember { HashSet<Key>() }
    fun releaseAll() {
        heldKeys.clear()
        onReleaseAll()
    }
    val windowFocused = focusKey == null || LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(enabled, focusKey, windowFocused) {
        if (enabled && windowFocused) {
            // После смены экрана исчезнувшая кнопка может вернуть фокус корню окна.
            runCatching { requester.requestFocus() }
            if (focusKey != null) {
                androidx.compose.runtime.withFrameNanos { }
                runCatching { requester.requestFocus() }
            }
        } else releaseAll()
    }
    return this
        .focusRequester(requester)
        .onFocusChanged { if (!it.isFocused) releaseAll() }
        .onPreviewKeyEvent { event ->
            when {
                event.type == KeyEventType.KeyDown && event.key == Key.Escape -> false
                event.type == KeyEventType.KeyUp -> {
                    heldKeys.remove(event.key)
                    onKey(event) || true
                }
                event.type == KeyEventType.KeyDown -> {
                    // удерживаемая клавиша шлёт повторные нажатия: игра получает одно
                    if (!heldKeys.add(event.key)) true else onKey(event) || true
                }
                else -> onKey(event) || true
            }
        }
        .pointerInput(enabled) {
            // в режиме клавиатуры клик переносит фокус на кнопку: игре он нужнее
            awaitEachGesture {
                awaitFirstDown(pass = PointerEventPass.Initial)
                if (enabled) runCatching { requester.requestFocus() }
            }
        }
        .focusable()
}

/**
 * Ловец клавиши (Desktop): пока [active] горит, узел держит фокус и отдаёт [onKey] каждое нажатие —
 * вместе с Esc, если игра сама решает, что Esc значит (переназначение клавиш). Как только [active]
 * гаснет, узел перестаёт быть фокусируемым и фокус отпускается — горячие клавиши снова работают.
 * На Android модификатор ничего не делает.
 */
@Composable
fun Modifier.keyCapture(active: Boolean, onKey: (KeyEvent) -> Unit): Modifier {
    if (!AppPlatform.current.handlesGameKeys) return this
    val requester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(active) {
        if (active) runCatching { requester.requestFocus() } else focusManager.clearFocus(force = true)
    }
    return this
        .focusRequester(requester)
        .onPreviewKeyEvent { event ->
            if (!active) {
                false
            } else {
                if (event.type == KeyEventType.KeyDown) onKey(event)
                true
            }
        }
        .focusable(enabled = active)
}

/**
 * Аккорд мышью (Desktop): средняя кнопка или левая вместе с правой на элементе вызывают [onChord] —
 * так в «Сапёре» открываются соседи цифры. На Android модификатор ничего не делает.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.mouseChord(enabled: Boolean = true, onChord: () -> Unit): Modifier {
    if (!AppPlatform.current.handlesGameKeys) return this
    return pointerInput(enabled) {
        awaitEachGesture {
            var left = false
            var right = false
            var fired = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type == PointerEventType.Press) {
                    val button = event.gameButton()
                    when (button) {
                        GameMouseButton.PRIMARY -> left = true
                        GameMouseButton.SECONDARY -> right = true
                        else -> Unit
                    }
                    val chord = button == GameMouseButton.TERTIARY || (left && right)
                    if (enabled && !fired && chord) {
                        fired = true
                        event.changes.forEach { it.consume() }
                        onChord()
                    }
                }
                if (event.changes.any { it.changedToUpIgnoreConsumed() }) break
            }
        }
    }
}

/** Курсор над ареной: где стоит и жата ли левая кнопка. Заполняет [mouseAim], читает игра. */
internal class MouseAim {
    var position: Offset? = null
    var size: IntSize = IntSize.Zero
    var firing: Boolean = false

    /** Положение курсора в долях ширины и высоты арены; null — курсор над ареной ещё не появлялся. */
    val normalized: Offset?
        get() = position?.takeIf { size.width > 0 && size.height > 0 }?.let {
            Offset(it.x / size.width, it.y / size.height)
        }
}

/**
 * Прицел мышью (Desktop): [onAim] получает положение курсора и размер арены при каждом движении,
 * [onFire] — нажали или отпустили левую кнопку. Левый клик по элементу поглощается — стрелять и
 * «нажимать» одновременно нельзя. На Android модификатор ничего не делает.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.mouseAim(enabled: Boolean = true, onExit: (() -> Unit)? = null, onAim: (Offset, IntSize) -> Unit, onFire: (Boolean) -> Unit): Modifier {
    if (!enabled || !AppPlatform.current.handlesGameKeys) return this
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                when (event.type) {
                    PointerEventType.Enter, PointerEventType.Move -> event.changes.firstOrNull()?.let { onAim(it.position, size) }
                    PointerEventType.Press -> if (event.gameButton() == GameMouseButton.PRIMARY) {
                        event.changes.forEach { it.consume() }
                        event.changes.firstOrNull()?.let { onAim(it.position, size) }
                        onFire(true)
                    }
                    PointerEventType.Release -> if (event.gameButton() == GameMouseButton.PRIMARY) onFire(false)
                    PointerEventType.Exit -> { onFire(false); onExit?.invoke() }
                    else -> Unit
                }
            }
        }
    }
}

/** Колесо мыши над элементом (Desktop): [onScroll] получает шаг колеса (вниз — положительный). */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.mouseWheel(enabled: Boolean = true, onScroll: (Float) -> Unit): Modifier {
    if (!enabled || !AppPlatform.current.handlesGameKeys) return this
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Scroll) continue
                event.changes.forEach { it.consume() }
                onScroll(event.changes.firstOrNull()?.scrollDelta?.y ?: 0f)
            }
        }
    }
}

/**
 * Колесо мыши над элементом (Desktop) с выборочным перехватом: [onScroll] получает шаг колеса
 * (вниз — положительный, вверх — отрицательный) и возвращает `true`, если событие обработано
 * и его нужно поглотить (иначе колесо продолжит прокручивать список).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.mouseWheelIf(enabled: Boolean = true, onScroll: (Float) -> Boolean): Modifier {
    if (!enabled || !AppPlatform.current.handlesGameKeys) return this
    val currentOnScroll by rememberUpdatedState(onScroll)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Scroll) continue
                val delta = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                if (currentOnScroll(delta)) {
                    event.changes.forEach { it.consume() }
                }
            }
        }
    }
}

/**
 * Подсказка клавиш (Desktop): [hints] — пары «клавиши» к «действию». На Android ничего не рисует,
 * там подсказки про жесты.
 */
@Composable
fun GameKeyHints(
    hints: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
    capColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    textColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    if (!AppPlatform.current.handlesGameKeys) return
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        hints.forEach { (keys, action) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = keys,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(capColor)
                        .border(0.75.dp, borderColor, RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
                Text(text = action, fontSize = 9.5.sp, color = textColor, maxLines = 1)
            }
        }
    }
}

/** Нажата одна из клавиш [first]…[fourth] (Key — value-класс, списком его не собрать). */
fun KeyEvent.pressed(first: Key, second: Key? = null, third: Key? = null, fourth: Key? = null): Boolean =
    type == KeyEventType.KeyDown && key.isOneOf(first, second, third, fourth)

/** Отпущена одна из клавиш [first]…[fourth]. */
fun KeyEvent.released(first: Key, second: Key? = null, third: Key? = null, fourth: Key? = null): Boolean =
    type == KeyEventType.KeyUp && key.isOneOf(first, second, third, fourth)

/** Как клавиша называется в подсказке («D», «Пробел», «←»); платформа не назвала — прочерк. */
fun keyLabel(key: Key): String = AppPlatform.bridge?.keyLabel(key.keyCode) ?: "?"

private fun Key.isOneOf(first: Key, second: Key?, third: Key?, fourth: Key?): Boolean =
    this == first || second == this || third == this || fourth == this

/**
 * Клавиши движения (WASD и стрелки): помнит, что зажато. [x] и [y] — −1…1 по каждой оси
 * (вправо и вниз — плюс); ни одна не зажата — оба нули.
 */
internal class MoveKeys {
    var up = false
    var down = false
    var left = false
    var right = false

    val x: Float get() = (if (right) 1f else 0f) - (if (left) 1f else 0f)
    val y: Float get() = (if (down) 1f else 0f) - (if (up) 1f else 0f)
    val active: Boolean get() = x != 0f || y != 0f

    /** Запоминает нажатие или отпускание; false — клавиша не из этого набора. */
    fun onKey(event: KeyEvent): Boolean {
        val isDown = event.type == KeyEventType.KeyDown
        when (event.key) {
            Key.W, Key.DirectionUp -> up = isDown
            Key.A, Key.DirectionLeft -> left = isDown
            Key.S, Key.DirectionDown -> down = isDown
            Key.D, Key.DirectionRight -> right = isDown
            else -> return false
        }
        return true
    }

    fun clear() {
        up = false
        down = false
        left = false
        right = false
    }
}

/**
 * Клавиши игры, где удобнее мышью (настольные): корень держит фокус и первым видит нажатия, но
 * забирает только те, что [onKey] вернул true, — остальные идут дальше, и медиа-хоткеи работают.
 * Когда [enabled] гаснет, фокус отпускается. На Android модификатор ничего не делает.
 */
@Composable
fun Modifier.gameShortcuts(enabled: Boolean = true, onKey: (KeyEvent) -> Boolean): Modifier {
    if (!AppPlatform.current.handlesGameKeys) return this
    val requester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val heldKeys = remember { HashSet<Key>() }
    LaunchedEffect(enabled) {
        if (enabled) runCatching { requester.requestFocus() } else focusManager.clearFocus()
    }
    return this
        .focusRequester(requester)
        .onFocusChanged { if (!it.isFocused) heldKeys.clear() }
        .onPreviewKeyEvent { event ->
            when {
                event.type == KeyEventType.KeyUp -> {
                    heldKeys.remove(event.key)
                    false
                }
                // повтор удерживаемой клавиши игре не нужен
                event.type == KeyEventType.KeyDown && !heldKeys.add(event.key) -> false
                else -> onKey(event)
            }
        }
        .pointerInput(enabled) {
            awaitEachGesture {
                awaitFirstDown(pass = PointerEventPass.Initial)
                if (enabled) runCatching { requester.requestFocus() }
            }
        }
        .focusable()
}

/**
 * Доска под пальцем и мышью: короткое нажатие на клетку — [onTap]; на Desktop фигуру можно
 * и перетащить — [onDrop] получает клетки, откуда и куда. Перетаскивание начинается только там,
 * где [canPickUp] разрешает; [onDrag] сообщает, какую фигуру несут и где курсор (null — ничего).
 */
@Composable
fun Modifier.boardDrag(
    cellAt: (Offset) -> Pair<Int, Int>?,
    canPickUp: (Int, Int) -> Boolean,
    onTap: (Int, Int) -> Unit,
    onDrop: (Int, Int, Int, Int) -> Unit,
    onDrag: (Pair<Int, Int>?, Offset) -> Unit
): Modifier {
    val currentCellAt by rememberUpdatedState(cellAt)
    val currentCanPickUp by rememberUpdatedState(canPickUp)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnDrop by rememberUpdatedState(onDrop)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val mouseDrag = AppPlatform.current.handlesGameKeys
    return pointerInput(mouseDrag) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = currentCellAt(down.position) ?: return@awaitEachGesture
            var dragging = false
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    val inside = change.position.x >= 0f && change.position.y >= 0f &&
                        change.position.x < size.width && change.position.y < size.height
                    if (!dragging && mouseDrag && inside &&
                        (change.position - down.position).getDistance() > viewConfiguration.touchSlop &&
                        currentCanPickUp(start.first, start.second)
                    ) {
                        dragging = true
                    }
                    if (dragging) {
                        change.consume()
                        currentOnDrag(start, change.position)
                    }
                    if (!change.pressed) {
                        if (dragging) {
                            currentOnDrag(null, change.position)
                            val target = if (inside) currentCellAt(change.position) else null
                            if (target != null && target != start) {
                                currentOnDrop(start.first, start.second, target.first, target.second)
                            }
                        } else if (inside) {
                            currentOnTap(start.first, start.second)
                        }
                        break
                    }
                }
            } finally {
                if (dragging) currentOnDrag(null, Offset.Zero)
            }
        }
    }
}


/**
 * Автопауза игры при потере фокуса окна (Desktop). На Android игру ставит на паузу жизненный цикл
 * Activity (ON_PAUSE при уходе в фон). На Desktop Activity остаётся RESUMED, пока пользователь
 * переключается на другое окно, поэтому игры получают здесь собственного владельца цикла:
 * без фокуса окна он рассылает ON_PAUSE, с фокусом — ON_RESUME. На Android владелец не меняется.
 */
@Composable
fun GameAutoPause(
    focused: Boolean = LocalWindowInfo.current.isWindowFocused,
    content: @Composable () -> Unit
) {
    if (!AppPlatform.current.handlesGameKeys) {
        content()
        return
    }
    val owner = remember { GameWindowLifecycle() }
    LaunchedEffect(focused) { owner.setFocused(focused) }
    CompositionLocalProvider(LocalLifecycleOwner provides owner, content = content)
}

/** Владелец жизненного цикла игры: RESUMED, пока окно в фокусе, и STARTED (ON_PAUSE) — когда фокус ушёл. */
private class GameWindowLifecycle : LifecycleOwner {
    private val registry = LifecycleRegistry.createUnsafe(this)
    override val lifecycle: Lifecycle get() = registry

    fun setFocused(focused: Boolean) {
        registry.currentState = if (focused) Lifecycle.State.RESUMED else Lifecycle.State.STARTED
    }
}
