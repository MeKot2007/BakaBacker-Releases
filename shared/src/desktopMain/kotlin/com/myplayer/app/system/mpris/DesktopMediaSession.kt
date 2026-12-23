package com.myplayer.app.system.mpris

import android.content.Context
import android.util.Log
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.system.DesktopAutostart
import com.myplayer.app.system.dbus.DBusConnection
import com.myplayer.app.system.smtc.SmtcSession
import java.io.Closeable

/**
 * Медиасессия приложения для системы: в Linux — MPRIS 2 на сессионной шине D-Bus, в Windows —
 * SMTC через помощника. null — система не даёт способа или тестовая среда (системные шины
 * владельца в проверках не трогаются).
 */
internal class DesktopMediaSession private constructor(private val handle: Closeable) : Closeable by handle {
    fun update(state: MediaSessionState) = when (val owner = handle) {
        is MprisPlayer -> owner.update(state)
        is SmtcSession -> owner.update(state)
        else -> Unit
    }

    /** Перемотка состоялась: позиция опубликована немедленно. */
    fun seeked(positionUs: Long) = when (val owner = handle) {
        is MprisPlayer -> owner.seeked(positionUs)
        is SmtcSession -> owner.position(positionUs)
        else -> Unit
    }

    companion object {
        private const val TAG = "DesktopMediaSession"
        const val IDENTITY = "BakaBacker"
        const val DESKTOP_ENTRY = "bakabacker"

        fun install(
            context: Context,
            controls: MediaControls,
            stateProvider: () -> MediaSessionState,
            positionUs: () -> Long
        ): DesktopMediaSession? {
            // тестовая среда не регистрируется на настоящих системных шинах
            if (!DesktopAutostart.systemChangesAllowed) return null
            if (AndroidCompatEnv.isWindows) {
                return SmtcSession.install(context, controls)?.let { DesktopMediaSession(it) }
                    .also { if (it == null) Log.w(TAG, "SMTC недоступен: системные кнопки не подключены") }
            }
            val bus = DBusConnection.open()
            if (bus == null) {
                Log.i(TAG, "Сессионная шина D-Bus недоступна (${DBusConnection.lastFailure}): MPRIS выключен")
                return null
            }
            val player = MprisPlayer(bus, MprisSpec.BUS_NAME, IDENTITY, DESKTOP_ENTRY, controls, stateProvider, positionUs)
            if (!player.acquireName()) {
                Log.w(TAG, "Имя ${MprisSpec.BUS_NAME} на шине занято: MPRIS выключен")
                player.close()
                bus.close()
                return null
            }
            player.update(stateProvider())
            return DesktopMediaSession(player)
        }
    }
}
