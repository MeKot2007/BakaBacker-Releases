@file:OptIn(ExperimentalComposeUiApi::class)

package com.myplayer.app.compat

import androidx.compose.foundation.focusable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Корни горячего окна всех открытых окон. Когда окно получает фокус (показ, возврат к окну),
 * Compose отдаёт его первой кликабельной кнопке и пробел «нажимает» её; корень последнего окна
 * забирает фокус себе, если в этот момент в фокусе нет поля ввода.
 */
object Hotkeys {
    internal val roots = CopyOnWriteArrayList<HotkeyRootNode>()

    fun windowFocusGained() {
        roots.lastOrNull()?.takeRootFocus()
    }

    /** Корень закрылся: если фокус больше ни у кого в сцене, его забирает оставшийся корень. */
    internal fun sceneFocusLost(sceneHasFocus: () -> Boolean?) {
        roots.lastOrNull()?.abandonProof(sceneHasFocus)
    }
}

/** Есть ли в дереве интерфейса сфокусированное поле ввода. */
fun hasFocusedTextInput(root: SemanticsNode): Boolean = hasFocused(root, textInputOnly = true)

/** Есть ли в дереве интерфейса хоть что-нибудь в фокусе (попап, другой корень этой сцены). */
fun hasFocusedElement(root: SemanticsNode): Boolean = hasFocused(root, textInputOnly = false)

private fun isFocused(node: SemanticsNode): Boolean =
    node.config.contains(SemanticsProperties.Focused) && node.config[SemanticsProperties.Focused] == true

private fun hasFocused(root: SemanticsNode, textInputOnly: Boolean): Boolean {
    if (isFocused(root) && (!textInputOnly || root.config.contains(SemanticsActions.SetText))) return true
    return root.children.any { hasFocused(it, textInputOnly) }
}

/**
 * Корень горячих клавиш окна. Клавиши в Compose идут только по цепочке сфокусированного элемента,
 * поэтому корень держит фокус, когда его ни у кого нет. Обработчик [AndroidCompatEnv.keyEventHandler]
 * не получает клавиши, пока в фокусе поле ввода ([textInputFocused]); [sceneHasFocus] — есть ли
 * фокус у чего-то ещё в сцене (тогда корень его не отбирает).
 */
internal fun Modifier.hotkeyRoot(
    requester: FocusRequester,
    textInputFocused: () -> Boolean,
    sceneHasFocus: () -> Boolean?
): Modifier = this
    .focusRequester(requester)
    .then(HotkeyRootElement(requester, textInputFocused, sceneHasFocus))
    .focusable()

internal class HotkeyRootElement(
    internal val requester: FocusRequester,
    internal val textInputFocused: () -> Boolean,
    internal val sceneHasFocus: () -> Boolean?
) : ModifierNodeElement<HotkeyRootNode>() {
    override fun create() = HotkeyRootNode(requester, textInputFocused, sceneHasFocus)

    override fun update(node: HotkeyRootNode) {
        node.requester = requester
        node.textInputFocused = textInputFocused
        node.sceneHasFocus = sceneHasFocus
    }

    // функции-параметры каждый раз новые: узел обновляется при каждой компоновке
    override fun hashCode(): Int = requester.hashCode()

    override fun equals(other: Any?): Boolean = other is HotkeyRootElement && other.requester === requester
}

internal class HotkeyRootNode(
    @Volatile var requester: FocusRequester,
    @Volatile var textInputFocused: () -> Boolean,
    @Volatile var sceneHasFocus: () -> Boolean?
) : Modifier.Node(), KeyInputModifierNode, FocusEventModifierNode, CompositionLocalConsumerModifierNode {

    /** Сам корень в фокусе, а не элемент внутри него. */
    private var selfFocused = false

    /** Был ли фокус в поддереве до последнего события. */
    private var hadFocus = false

    /** Клавиша, нажатие которой поглощено первой фазой: её отпускание тоже не достанется кнопке. */
    private var swallowed: Key? = null

    override fun onAttach() {
        Hotkeys.roots += this
    }

    override fun onDetach() {
        Hotkeys.roots -= this
        Hotkeys.sceneFocusLost(sceneHasFocus)
    }

    override fun onFocusEvent(state: FocusState) {
        selfFocused = state.isFocused
        val focused = state.isFocused || state.hasFocus
        // сфокусированный элемент закрылся (поиск): фокус возвращается корню, иначе окно перестаёт
        // получать клавиши; но если его взял другой корень сцены (звонящий будильник), не отбираем
        if (!focused && hadFocus) requestRootFocus(onlyIfAbandoned = true)
        hadFocus = focused
    }

    /** Фокус корню, если поле ввода не в фокусе (в него продолжают печатать после возврата к окну). */
    fun takeRootFocus() {
        if (textInputFocused()) return
        requestRootFocus(onlyIfAbandoned = false)
    }

    /** Фокус держал закрывшийся корень: вернуть, только если он остался никому. */
    fun abandonProof(sceneHasFocus: () -> Boolean?) {
        requestRootFocus(onlyIfAbandoned = true, check = sceneHasFocus)
    }

    private fun requestRootFocus(onlyIfAbandoned: Boolean, check: () -> Boolean? = sceneHasFocus) {
        coroutineScope.launch {
            // кадр: семантика и другие корни успевают получить свои события фокуса
            if (onlyIfAbandoned) withFrameNanos { }
            if (onlyIfAbandoned && check() == true) return@launch
            runCatching { requester.requestFocus() }
        }
    }

    /**
     * Первая фаза (корень видит клавишу раньше всех): после работы мышью кнопка, сохранившая фокус
     * от клика, не должна перехватывать пробел и стрелки. При навигации клавиатурой (Tab) сфокусированный
     * элемент получает свои клавиши как обычно.
     */
    override fun onPreKeyEvent(event: KeyEvent): Boolean {
        if (event.type == KeyEventType.KeyUp) {
            if (event.key == swallowed) {
                swallowed = null
                return true
            }
            return false
        }
        val mode = currentValueOf(LocalInputModeManager).inputMode
        if (mode == InputMode.Keyboard) return false
        if (!dispatch(event)) return false
        swallowed = event.key
        // фокус возвращается корню: следующая клавиша тоже не достанется кнопке
        if (!selfFocused) requestRootFocus(onlyIfAbandoned = false)
        return true
    }

    /** Вторая фаза: клавиша, не поглощённая сфокусированным элементом. */
    override fun onKeyEvent(event: KeyEvent): Boolean = dispatch(event)

    private fun dispatch(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        val handler = AndroidCompatEnv.keyEventHandler ?: return false
        // поле ввода в фокусе: все клавиши уходят в него
        if (textInputFocused()) return false
        return handler(event)
    }
}
