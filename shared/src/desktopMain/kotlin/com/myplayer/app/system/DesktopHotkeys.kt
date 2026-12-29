package com.myplayer.app.system

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.myplayer.app.AppCommand
import com.myplayer.app.AppCommands
import com.myplayer.app.compat.AndroidCompatEnv

/** Действие настольной горячей клавиши. */
internal enum class HotkeyAction(val title: String) {
    PLAY_PAUSE("Пауза / воспроизведение"),
    NEXT("Следующий трек"),
    PREVIOUS("Предыдущий трек"),
    SEEK_FORWARD("Вперёд на 5 секунд"),
    SEEK_BACK("Назад на 5 секунд"),
    VOLUME_UP("Громче"),
    VOLUME_DOWN("Тише"),
    MUTE("Без звука"),
    SEARCH("Поиск"),
    LYRICS("Текст песни"),
    QUEUE("Очередь");
}

/** Сочетание клавиш: клавиша и модификаторы Ctrl/Shift. */
internal data class KeyShortcut(val key: Key, val ctrl: Boolean = false, val shift: Boolean = false) {
    /** Те же клавиша и модификаторы; Alt и Meta не входят — они заняты системой. */
    fun matches(key: Key, ctrl: Boolean, shift: Boolean, alt: Boolean, meta: Boolean): Boolean =
        key == this.key && ctrl == this.ctrl && shift == this.shift && !alt && !meta

    fun matches(event: KeyEvent): Boolean =
        matches(event.key, event.isCtrlPressed, event.isShiftPressed, event.isAltPressed, event.isMetaPressed)

    /** Название для экрана: «Ctrl + →», «Пробел», «Shift + M». */
    val label: String get() = listOfNotNull(if (ctrl) "Ctrl" else null, if (shift) "Shift" else null, RUSSIAN[key] ?: key.name() ?: key.toString()).joinToString(" + ")

    /** Запись в настройках: «ctrl+shift+Right». */
    val code: String get() = listOfNotNull(if (ctrl) "ctrl" else null, if (shift) "shift" else null, key.name() ?: key.toString()).joinToString("+")

    companion object {
        /** Имена клавиш для записи; Escape в таблицу не входит — он всегда «назад». */
        private val NAMED: Map<Key, String> = mapOf(
            Key.Spacebar to "Space", Key.Enter to "Enter", Key.Tab to "Tab",
            Key.DirectionUp to "Up", Key.DirectionDown to "Down", Key.DirectionLeft to "Left", Key.DirectionRight to "Right",
            Key.MoveHome to "Home", Key.MoveEnd to "End", Key.PageUp to "PageUp", Key.PageDown to "PageDown",
            Key.Insert to "Insert", Key.Delete to "Delete", Key.Backspace to "Backspace",
            Key.Minus to "Minus", Key.Equals to "Equals", Key.LeftBracket to "LeftBracket", Key.RightBracket to "RightBracket",
            Key.Backslash to "Backslash", Key.Semicolon to "Semicolon", Key.Apostrophe to "Apostrophe", Key.Grave to "Grave",
            Key.Comma to "Comma", Key.Period to "Period", Key.Slash to "Slash",
            Key.NumPad0 to "NumPad0", Key.NumPad1 to "NumPad1", Key.NumPad2 to "NumPad2", Key.NumPad3 to "NumPad3",
            Key.NumPad4 to "NumPad4", Key.NumPad5 to "NumPad5", Key.NumPad6 to "NumPad6", Key.NumPad7 to "NumPad7",
            Key.NumPad8 to "NumPad8", Key.NumPad9 to "NumPad9",
            Key.F1 to "F1", Key.F2 to "F2", Key.F3 to "F3", Key.F4 to "F4", Key.F5 to "F5", Key.F6 to "F6",
            Key.F7 to "F7", Key.F8 to "F8", Key.F9 to "F9", Key.F10 to "F10", Key.F11 to "F11", Key.F12 to "F12",
            Key.MediaPlayPause to "MediaPlayPause", Key.MediaPlay to "MediaPlay", Key.MediaPause to "MediaPause",
            Key.MediaNext to "MediaNext", Key.MediaPrevious to "MediaPrevious", Key.MediaStop to "MediaStop"
        )

        /** Русские названия там, где английское имя было бы непонятно. */
        private val RUSSIAN: Map<Key, String> = mapOf(
            Key.Spacebar to "Пробел", Key.DirectionUp to "↑", Key.DirectionDown to "↓",
            Key.DirectionLeft to "←", Key.DirectionRight to "→", Key.PageUp to "Page Up", Key.PageDown to "Page Down"
        )

        /** Модификаторы сами по себе ничего не значат: при назначении ждём основную клавишу. */
        private val MODIFIERS: Set<Key> = setOf(
            Key.ShiftLeft, Key.ShiftRight, Key.CtrlLeft, Key.CtrlRight, Key.MetaLeft, Key.MetaRight
        )

        private val LETTERS: List<Key> = listOf(
            Key.A, Key.B, Key.C, Key.D, Key.E, Key.F, Key.G, Key.H, Key.I, Key.J, Key.K, Key.L, Key.M,
            Key.N, Key.O, Key.P, Key.Q, Key.R, Key.S, Key.T, Key.U, Key.V, Key.W, Key.X, Key.Y, Key.Z
        )
        private val DIGITS: List<Key> = listOf(
            Key.Zero, Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine
        )

        /** Имя клавиши для записи; null — клавишу назначить нельзя. */
        private fun Key.name(): String? = when {
            this in LETTERS -> ('A' + LETTERS.indexOf(this)).toString()
            this in DIGITS -> DIGITS.indexOf(this).toString()
            else -> NAMED[this]
        }

        private val BY_NAME: Map<String, Key> =
            NAMED.entries.associate { (key, name) -> name to key } +
                LETTERS.mapIndexed { index, key -> ('A' + index).toString() to key } +
                DIGITS.mapIndexed { index, key -> index.toString() to key }

        fun isModifier(key: Key): Boolean = key in MODIFIERS

        /** Escape всегда «назад»; назначить можно буквы, цифры и клавиши из таблицы. */
        fun isAssignable(key: Key): Boolean = key.name() != null

        fun decode(code: String): KeyShortcut? {
            val parts = code.split('+')
            // всё, что стоит перед клавишей, — известные модификаторы
            if (parts.dropLast(1).any { it != "ctrl" && it != "shift" }) return null
            val key = BY_NAME[parts.last()] ?: return null
            return KeyShortcut(key, ctrl = "ctrl" in parts, shift = "shift" in parts)
        }
    }
}

/**
 * Назначенные клавиши: у каждого действия одно сочетание. Это чистые данные — подбор и замена
 * проверяются без окна.
 */
internal data class HotkeyBindings(val shortcuts: Map<HotkeyAction, KeyShortcut>) {

    fun actionFor(event: KeyEvent): HotkeyAction? = shortcuts.entries.firstOrNull { it.value.matches(event) }?.key

    /** Чьё уже это сочетание. */
    fun usedBy(shortcut: KeyShortcut): HotkeyAction? = shortcuts.entries.firstOrNull { it.value == shortcut }?.key

    fun with(action: HotkeyAction, shortcut: KeyShortcut): HotkeyBindings = copy(shortcuts = shortcuts + (action to shortcut))

    /** Запись в настройках: «PLAY_PAUSE=Space;NEXT=ctrl+Right;…». */
    fun encode(): String =
        HotkeyAction.entries.mapNotNull { action -> shortcuts[action]?.let { "${action.name}=${it.code}" } }.joinToString(";")

    companion object {
        /**
         * Клавиши физические (позиция на клавиатуре), поэтому работают в любой раскладке.
         * Пробел — Play/Pause, Ctrl+→/← — следующий/предыдущий трек, →/← — перемотка на ±5 с,
         * ↑/↓ — громкость, M — без звука, Ctrl+F — поиск, L — текст песни, Q — очередь.
         */
        val DEFAULT: HotkeyBindings = HotkeyBindings(
            mapOf(
                HotkeyAction.PLAY_PAUSE to KeyShortcut(Key.Spacebar),
                HotkeyAction.NEXT to KeyShortcut(Key.DirectionRight, ctrl = true),
                HotkeyAction.PREVIOUS to KeyShortcut(Key.DirectionLeft, ctrl = true),
                HotkeyAction.SEEK_FORWARD to KeyShortcut(Key.DirectionRight),
                HotkeyAction.SEEK_BACK to KeyShortcut(Key.DirectionLeft),
                HotkeyAction.VOLUME_UP to KeyShortcut(Key.DirectionUp),
                HotkeyAction.VOLUME_DOWN to KeyShortcut(Key.DirectionDown),
                HotkeyAction.MUTE to KeyShortcut(Key.M),
                HotkeyAction.SEARCH to KeyShortcut(Key.F, ctrl = true),
                HotkeyAction.LYRICS to KeyShortcut(Key.L),
                HotkeyAction.QUEUE to KeyShortcut(Key.Q)
            )
        )

        /** Читает запись; у неизвестных действий и клавиш остаются сочетания по умолчанию. */
        fun decode(text: String?): HotkeyBindings {
            val parsed = text.orEmpty().split(';').mapNotNull { entry ->
                val action = HotkeyAction.entries.firstOrNull { it.name == entry.substringBefore('=') }
                action?.let { it to KeyShortcut.decode(entry.substringAfter('=', "")) }
            }.mapNotNull { (action, shortcut) -> shortcut?.let { action to it } }.toMap()
            return HotkeyBindings(HotkeyAction.entries.associateWith { parsed[it] ?: DEFAULT.shortcuts.getValue(it) })
        }
    }
}

/** Клавиши общего назначения по умолчанию: какая комбинация что делает — чистая функция, проверяется без окна. */
internal object HotkeyMap {
    /** На сколько секунд ←/→ двигают позицию. */
    const val SEEK_STEP_MS = 5_000L

    fun actionFor(key: Key, isCtrl: Boolean, isMeta: Boolean, isAlt: Boolean, isShift: Boolean = false): HotkeyAction? =
        HotkeyBindings.DEFAULT.shortcuts.entries.firstOrNull { it.value.matches(key, isCtrl, isShift, isAlt, isMeta) }?.key

    fun actionFor(event: KeyEvent): HotkeyAction? = HotkeyBindings.DEFAULT.actionFor(event)
}

/** Назначенные клавиши: хранятся в настройках Desktop, экран настроек читает их как состояние. */
internal object HotkeySettings {
    private const val KEY = "hotkeys"

    val bindings = mutableStateOf(HotkeyBindings.DEFAULT)

    fun load(context: Context) {
        bindings.value = HotkeyBindings.decode(DesktopSettings.prefs(context).getString(KEY, null))
    }

    fun save(context: Context, value: HotkeyBindings) {
        DesktopSettings.prefs(context).edit().putString(KEY, value.encode()).apply()
        bindings.value = value
    }
}

/**
 * Горячие клавиши окна: transport-действия идут прямо к плееру (работают и без главного экрана),
 * громкость — в систему с индикатором, команды интерфейса — через [AppCommands].
 */
internal object DesktopHotkeys {
    /**
     * Пока задан, глобальные клавиши не действуют: экран настроек ждёт нажатие, чтобы назначить
     * его действию. Событие приходит сюда от корня окна, какой бы ни был фокус.
     */
    @Volatile
    var capture: ((KeyEvent) -> Boolean)? = null

    /** Событие клавиши от корня интерфейса; true — обработано здесь. */
    fun onKeyEvent(event: KeyEvent): Boolean {
        capture?.let { return it(event) }
        if (event.type != KeyEventType.KeyDown) return false
        if (com.myplayer.app.VnWindowInput.handler?.invoke(event) == true) return true
        // В режиме мыши корень получает пробел и стрелки до арены и может отнять фокус.
        if (com.myplayer.app.ZombieSession.combatKeysActive && !event.isCtrlPressed &&
            !event.isAltPressed && !event.isMetaPressed) {
            when (event.key) {
                Key.Spacebar, Key.ShiftLeft, Key.ShiftRight, Key.Escape,
                Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown,
                Key.W, Key.A, Key.S, Key.D, Key.Q, Key.E, Key.R, Key.F, Key.P, Key.Tab,
                Key.One, Key.Two, Key.Three, Key.Enter -> return false
            }
        }
        val action = HotkeySettings.bindings.value.actionFor(event) ?: return false
        perform(action)
        return true
    }

    fun perform(action: HotkeyAction) {
        val context = AndroidCompatEnv.appContext ?: return
        when (action) {
            HotkeyAction.PLAY_PAUSE -> DesktopShell.togglePlayback()
            HotkeyAction.NEXT -> DesktopShell.skipNext()
            HotkeyAction.PREVIOUS -> DesktopShell.skipPrevious()
            HotkeyAction.SEEK_FORWARD -> DesktopShell.seekRelative(HotkeyMap.SEEK_STEP_MS)
            HotkeyAction.SEEK_BACK -> DesktopShell.seekRelative(-HotkeyMap.SEEK_STEP_MS)
            HotkeyAction.VOLUME_UP -> DesktopShell.showVolumeHud(DesktopVolume.raise(context), DesktopVolume.muted(context))
            HotkeyAction.VOLUME_DOWN -> DesktopShell.showVolumeHud(DesktopVolume.lower(context), DesktopVolume.muted(context))
            HotkeyAction.MUTE -> DesktopShell.showVolumeHud(DesktopVolume.percent(context), DesktopVolume.toggleMute(context))
            // команды экрана: окно могло быть спрятано в трей
            HotkeyAction.SEARCH -> sendToScreen(AppCommand.ToggleSearch)
            HotkeyAction.LYRICS -> sendToScreen(AppCommand.ToggleLyrics)
            HotkeyAction.QUEUE -> sendToScreen(AppCommand.ToggleQueue)
        }
    }

    private fun sendToScreen(command: AppCommand) {
        DesktopShell.showMainWindow()
        AppCommands.send(command)
    }
}
