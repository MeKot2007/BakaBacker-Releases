package com.myplayer.app.system

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.myplayer.app.SettingsRow
import com.myplayer.app.compat.AndroidCompatEnv

/** Пункт меню настроек: таблица действий и назначенных им клавиш. */
@Composable
internal fun HotkeySettingsEntry() {
    var open by remember { mutableStateOf(false) }
    SettingsRow(
        icon = Icons.Rounded.Keyboard,
        title = "Горячие клавиши",
        subtitle = "Клавиши плеера, поиска и очереди",
        onClick = { open = true }
    )
    if (open) HotkeySettingsDialog(onClose = { open = false })
}

/**
 * Щелчок по сочетанию ждёт новое нажатие: пока ждём, глобальные клавиши молчат ([DesktopHotkeys.capture]),
 * Esc отменяет. Сочетание, занятое другим действием, не назначается.
 */
@Composable
internal fun HotkeySettingsDialog(onClose: () -> Unit) {
    val context = AndroidCompatEnv.appContext ?: return
    val bindings = HotkeySettings.bindings.value
    var listening by remember { mutableStateOf<HotkeyAction?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    // пока ждём клавишу, фокус здесь: событие приходит и сюда, и в корень окна — обработает первый
    val waiter = remember { FocusRequester() }
    DisposableEffect(Unit) {
        onDispose { DesktopHotkeys.capture = null }
    }

    /** Больше не ждём клавишу: глобальные горячие клавиши снова работают. */
    fun stop() {
        listening = null
        DesktopHotkeys.capture = null
    }

    fun assign(event: KeyEvent, action: HotkeyAction): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        val shortcut = KeyShortcut(event.key, event.isCtrlPressed, event.isShiftPressed)
        when {
            // Esc — отмена назначения, а не «назад»: окно настроек остаётся открытым
            event.key == Key.Escape -> {
                error = null
                stop()
            }
            KeyShortcut.isModifier(event.key) -> return false
            event.isAltPressed || event.isMetaPressed -> error = "Alt и Super заняты системой — назначить нельзя"
            !KeyShortcut.isAssignable(event.key) -> error = "Эту клавишу нельзя назначить"
            else -> HotkeySettings.bindings.value.usedBy(shortcut)?.let { other ->
                error = "Уже используется: «${other.title}»"
            } ?: run {
                HotkeySettings.save(context, HotkeySettings.bindings.value.with(action, shortcut))
                error = null
                stop()
            }
        }
        return true
    }

    fun listen(action: HotkeyAction) {
        listening = action
        error = null
        runCatching { waiter.requestFocus() }
        DesktopHotkeys.capture = { event -> assign(event, action) }
    }

    AlertDialog(
        onDismissRequest = {
            stop()
            onClose()
        },
        title = { Text("Горячие клавиши") },
        text = {
            Column(Modifier.focusRequester(waiter).onKeyEvent { event -> DesktopHotkeys.capture?.invoke(event) == true }.focusable()) {
                Text(
                    if (listening != null) "Нажмите новое сочетание для «${listening!!.title}». Esc — отмена."
                    else "Щёлкните по сочетанию, чтобы заменить его.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(HotkeyAction.entries.size) { index ->
                        val action = HotkeyAction.entries[index]
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(action.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            OutlinedButton(onClick = { listen(action) }, enabled = listening == null || listening == action) {
                                Text(if (listening == action) "Нажмите клавишу…" else bindings.shortcuts[action]?.label ?: "—")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                HotkeySettings.save(context, HotkeyBindings.DEFAULT)
                stop()
            }) { Text("По умолчанию") }
        },
        dismissButton = { TextButton(onClick = { stop(); onClose() }) { Text("Готово") } }
    )
}
