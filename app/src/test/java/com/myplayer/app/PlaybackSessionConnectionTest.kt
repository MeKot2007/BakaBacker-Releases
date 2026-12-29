package com.myplayer.app

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class PlaybackSessionConnectionTest {

    @Test
    fun closeButtonAndSessionCommandAreValidAndSwipeableSlotsConfigured() {
        val closeCommand = PlaybackService.buildCloseCommand()
        val closeButton = PlaybackService.buildCloseButton(closeCommand, iconResId = 42)

        assertEquals(PlaybackService.CUSTOM_ACTION_CLOSE_PLAYER, closeCommand.customAction)
        assertEquals(PlaybackService.CUSTOM_ACTION_CLOSE_PLAYER, closeButton.sessionCommand?.customAction)
        assertEquals(42, closeButton.iconResId)
        assertEquals(CommandButton.ICON_UNDEFINED, closeButton.icon)
        assertTrue(closeButton.isEnabled)
        assertEquals(
            listOf(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW),
            closeButton.slots.toArray().toList()
        )

        val merged = SessionCommands.EMPTY.buildUpon().add(closeCommand).build()
        assertTrue(merged.commands.any { it.customAction == PlaybackService.CUSTOM_ACTION_CLOSE_PLAYER })
    }

    @Test
    fun playbackServiceCallbackUsesOnConnectAsyncInsteadOfDeprecatedOnConnect() {
        // В Media3 1.11.1 super.onConnect() возвращает заглушку CALLBACK_NOT_IMPLEMENTED с Player.Commands.EMPTY.
        // Проверяем, что PlaybackSessionCallback переопределяет именно onConnectAsync, а не onConnect.
        val cbClass = PlaybackService.PlaybackSessionCallback::class.java
        val declaresDeprecatedOnConnect = cbClass.declaredMethods.any {
            it.name == "onConnect" && it.parameterCount == 2
        }
        val declaresOnConnectAsync = cbClass.declaredMethods.any {
            it.name == "onConnectAsync" && it.parameterCount == 2
        }
        assertFalse("Callback must not override deprecated onConnect (Media3 1.11.1 trap)", declaresDeprecatedOnConnect)
        assertTrue("Callback must override onConnectAsync", declaresOnConnectAsync)
    }
}
