@file:OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)

package com.myplayer.app.system

import android.net.Uri
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import com.myplayer.app.PlayerTransport
import com.myplayer.app.TransportItem
import com.myplayer.app.system.mpris.MediaLoopStatus
import com.myplayer.app.system.mpris.MediaPlaybackStatus
import com.myplayer.app.system.mpris.MediaSessionState
import com.myplayer.app.system.smtc.SmtcSession
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Клавиши, громкость и то, что видит система: чистые функции без окна, микшера и звука. */
class DesktopKeysVolumeTest {
    private fun action(key: Key, ctrl: Boolean = false, meta: Boolean = false, alt: Boolean = false) =
        HotkeyMap.actionFor(key, isCtrl = ctrl, isMeta = meta, isAlt = alt)

    @Test
    fun `hotkey map follows the desktop shortcuts`() {
        assertEquals(HotkeyAction.PLAY_PAUSE, action(Key.Spacebar))
        assertEquals(HotkeyAction.NEXT, action(Key.DirectionRight, ctrl = true))
        assertEquals(HotkeyAction.PREVIOUS, action(Key.DirectionLeft, ctrl = true))
        assertEquals(HotkeyAction.SEEK_FORWARD, action(Key.DirectionRight))
        assertEquals(HotkeyAction.SEEK_BACK, action(Key.DirectionLeft))
        assertEquals(HotkeyAction.VOLUME_UP, action(Key.DirectionUp))
        assertEquals(HotkeyAction.VOLUME_DOWN, action(Key.DirectionDown))
        assertEquals(HotkeyAction.MUTE, action(Key.M))
        assertEquals(HotkeyAction.SEARCH, action(Key.F, ctrl = true))
        assertEquals(HotkeyAction.LYRICS, action(Key.L))
        assertEquals(HotkeyAction.QUEUE, action(Key.Q))
        assertEquals(5_000L, HotkeyMap.SEEK_STEP_MS, "стрелки перематывают на 5 секунд")
    }

    @Test
    fun `other keys and system combinations are not hotkeys`() {
        // посторонние буквы и Esc (он остаётся кнопкой «назад») проходят мимо
        assertNull(action(Key.F))
        assertNull(action(Key.A))
        assertNull(action(Key.Escape))
        assertNull(action(Key.Enter))
        // Ctrl превращает буквы в обычные сочетания: Ctrl+M, Ctrl+L, Ctrl+Q и Ctrl+Space — не наши
        assertNull(action(Key.Spacebar, ctrl = true))
        assertNull(action(Key.M, ctrl = true))
        assertNull(action(Key.L, ctrl = true))
        assertNull(action(Key.Q, ctrl = true))
        assertNull(action(Key.DirectionUp, ctrl = true))
        assertNull(action(Key.DirectionDown, ctrl = true))
        // Alt и Meta заняты системой и оконным менеджером
        assertNull(action(Key.Spacebar, alt = true))
        assertNull(action(Key.DirectionRight, alt = true))
        assertNull(action(Key.M, meta = true))
        assertNull(action(Key.F, ctrl = true, alt = true))
    }

    @Test
    fun `only a key press is handled`() {
        // отпускание клавиши не действие: иначе одно нажатие сработало бы дважды
        val release = KeyEvent(Key.Spacebar, KeyEventType.KeyUp)
        assertFalse(DesktopHotkeys.onKeyEvent(release))
        assertFalse(DesktopHotkeys.onKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown)))
        // по событию клавиша понимается так же, как по таблице
        assertEquals(HotkeyAction.NEXT, HotkeyMap.actionFor(KeyEvent(Key.DirectionRight, KeyEventType.KeyDown, isCtrlPressed = true)))
        assertEquals(HotkeyAction.SEEK_FORWARD, HotkeyMap.actionFor(KeyEvent(Key.DirectionRight, KeyEventType.KeyDown)))
    }

    @Test
    fun `mixer output is parsed`() {
        assertEquals(VolumeReading(90, muted = false), VolumeCommands.parse(VolumeBackend.PIPEWIRE, listOf("Volume: 0.90")))
        assertEquals(VolumeReading(45, muted = true), VolumeCommands.parse(VolumeBackend.PIPEWIRE, listOf("Volume: 0.45 [MUTED]")))
        val loud = "Volume: front-left: 45398 / 65536 = 69% / -9.29 dB,   front-right: 45398 / 65536 = 69% / -9.29 dB"
        assertEquals(VolumeReading(69, muted = false), VolumeCommands.parse(VolumeBackend.PULSEAUDIO, listOf(loud, "Mute: no")))
        assertEquals(VolumeReading(69, muted = true), VolumeCommands.parse(VolumeBackend.PULSEAUDIO, listOf("Volume: 0:  69%", "Mute: yes")))
        // инструмент не ответил или не установлен: громкость неизвестна
        val silent = VolumeCommands.parse(VolumeBackend.PIPEWIRE, emptyList())
        assertEquals(-1, silent.percent)
        assertFalse(silent.known)
        assertEquals(-1, VolumeCommands.parse(VolumeBackend.PULSEAUDIO, listOf("ля-ля")).percent)
    }

    @Test
    fun `mixer commands carry the level and the mute toggle`() {
        assertEquals(listOf("wpctl", "get-volume", "@DEFAULT_AUDIO_SINK@"), VolumeCommands.readCommands(VolumeBackend.PIPEWIRE).single())
        assertEquals(2, VolumeCommands.readCommands(VolumeBackend.PULSEAUDIO).size, "у pactl «без звука» спрашивается отдельно")
        assertEquals(
            listOf("wpctl", "set-volume", "--limit", "1.0", "@DEFAULT_AUDIO_SINK@", "37%"),
            VolumeCommands.setPercentCommand(VolumeBackend.PIPEWIRE, 37)
        )
        // выше 100 % и ниже нуля уровень не уходит
        assertEquals(listOf("wpctl", "set-volume", "--limit", "1.0", "@DEFAULT_AUDIO_SINK@", "100%"), VolumeCommands.setPercentCommand(VolumeBackend.PIPEWIRE, 140))
        assertEquals(listOf("pactl", "set-sink-volume", "@DEFAULT_SINK@", "0%"), VolumeCommands.setPercentCommand(VolumeBackend.PULSEAUDIO, -5))
        assertEquals(listOf("wpctl", "set-mute", "@DEFAULT_AUDIO_SINK@", "toggle"), VolumeCommands.toggleMuteCommand(VolumeBackend.PIPEWIRE))
        assertEquals(listOf("pactl", "set-sink-mute", "@DEFAULT_SINK@", "toggle"), VolumeCommands.toggleMuteCommand(VolumeBackend.PULSEAUDIO))
    }
}
