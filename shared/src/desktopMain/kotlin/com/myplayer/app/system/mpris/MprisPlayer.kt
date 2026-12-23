package com.myplayer.app.system.mpris

import com.myplayer.app.system.dbus.DBusConnection
import com.myplayer.app.system.dbus.DBusDictEntry
import com.myplayer.app.system.dbus.DBusException
import com.myplayer.app.system.dbus.DBusMessage
import com.myplayer.app.system.dbus.DBusVariant
import com.myplayer.app.system.mpris.MprisSpec.OBJECT_PATH
import com.myplayer.app.system.mpris.MprisSpec.PLAYER_INTERFACE
import com.myplayer.app.system.mpris.MprisSpec.PROPERTIES_INTERFACE
import com.myplayer.app.system.mpris.MprisSpec.ROOT_INTERFACE
import java.io.Closeable

/**
 * Плеер на шине D-Bus по спецификации MPRIS 2: системные элементы управления (клавиши медиа,
 * апплеты рабочего стола) видят трек и управляют им. Публикует изменившиеся свойства сигналом
 * `PropertiesChanged`; позиция `Position` всегда читается у плеера.
 */
internal class MprisPlayer(
    private val bus: DBusConnection,
    private val busName: String,
    private val identity: String,
    private val desktopEntry: String,
    private val controls: MediaControls,
    private val stateProvider: () -> MediaSessionState,
    private val positionUs: () -> Long = { stateProvider().positionUs }
) : Closeable {

    private val rootProperties = MprisSpec.rootProperties(identity, desktopEntry)

    /** Последние опубликованные свойства плеера (пусто — ещё не публиковались). */
    @Volatile
    private var published: Map<String, DBusVariant> = emptyMap()

    init {
        bus.addObject(OBJECT_PATH, ::handle)
    }

    /** Завоёвывает имя на шине; false — имя занято другим процессом. */
    fun acquireName(): Boolean = bus.requestName(busName)

    /**
     * Публикует состояние: при первом вызове рассылает все свойства, дальше — только изменившиеся
     * (и имена исчезнувших). Ничего не делает, когда состояние не менялось.
     */
    fun update(state: MediaSessionState) {
        val properties = MprisSpec.playerProperties(state)
        val previous = published
        published = properties
        val (changed, invalidated) = MprisSpec.changed(previous, properties)
        if (changed.isEmpty() && invalidated.isEmpty()) return
        bus.emit(
            OBJECT_PATH, PROPERTIES_INTERFACE, "PropertiesChanged", "sa{sv}as",
            MprisSpec.propertiesChangedBody(PLAYER_INTERFACE, changed, invalidated)
        )
    }

    /** Перемотка состоялась: подписчики получают новую позицию. */
    fun seeked(positionUs: Long) {
        bus.emit(OBJECT_PATH, PLAYER_INTERFACE, "Seeked", "x", listOf(positionUs))
    }

    override fun close() {
        bus.removeObject(OBJECT_PATH)
        bus.releaseName(busName)
    }

    private fun handle(call: DBusMessage): DBusMessage? = when (call.interfaceName) {
        PROPERTIES_INTERFACE -> properties(call)
        "org.freedesktop.DBus.Introspectable" ->
            if (call.member == "Introspect") DBusMessage.returnOf(call, "s", listOf(MprisSpec.introspectionXml())) else null
        "org.freedesktop.DBus.Peer.Ping" -> DBusMessage.returnOf(call)
        ROOT_INTERFACE -> when (call.member) {
            "Raise" -> { controls.raise(); DBusMessage.returnOf(call) }
            "Quit" -> { controls.quit(); DBusMessage.returnOf(call) }
            else -> null
        }
        PLAYER_INTERFACE -> playerMethod(call)
        else -> null
    }

    private fun playerMethod(call: DBusMessage): DBusMessage? = when (call.member) {
        "Next" -> { controls.next(); DBusMessage.returnOf(call) }
        "Previous" -> { controls.previous(); DBusMessage.returnOf(call) }
        "Pause" -> { controls.pause(); DBusMessage.returnOf(call) }
        "Play" -> { controls.play(); DBusMessage.returnOf(call) }
        "PlayPause" -> { controls.playPause(); DBusMessage.returnOf(call) }
        "Stop" -> { controls.stop(); DBusMessage.returnOf(call) }
        // Seek — относительное смещение от текущей позиции; ответ — сигнал Seeked
        "Seek" -> seekTo(call, positionUs() + (call.argument<Long>(0) ?: 0L))
        // SetPosition для чужого трека по спецификации молча игнорируется
        "SetPosition" -> {
            val trackId = call.argument<String>(0)
            if (trackId != stateProvider().trackId) DBusMessage.returnOf(call) else seekTo(call, call.argument<Long>(1) ?: 0L)
        }
        "OpenUri" -> {
            val uri = call.argument<String>(0).orEmpty()
            if (controls.openUri(uri)) DBusMessage.returnOf(call)
            else DBusMessage.error(call, "org.mpris.MediaPlayer2.Error.OpenUriFailed", "Адрес не открыт: $uri")
        }
        else -> null
    }

    private fun seekTo(call: DBusMessage, targetUs: Long): DBusMessage {
        controls.seekTo(targetUs.coerceAtLeast(0L))
        val reached = positionUs()
        seeked(reached)
        return DBusMessage.returnOf(call)
    }

    private fun properties(call: DBusMessage): DBusMessage {
        val interfaceName = call.argument<String>(0)
            ?: throw DBusException("org.freedesktop.DBus.Error.InvalidArgs", "Не указан интерфейс")
        return when (call.member) {
            "Get" -> {
                val name = call.argument<String>(1) ?: throw DBusException("org.freedesktop.DBus.Error.InvalidArgs", "Не указано свойство")
                val value = property(interfaceName, name)
                    ?: throw DBusException("org.freedesktop.DBus.Error.UnknownProperty", "Нет свойства $interfaceName.$name")
                DBusMessage.returnOf(call, "v", listOf(value))
            }
            "GetAll" -> {
                val all = allProperties(interfaceName)
                    ?: throw DBusException("org.freedesktop.DBus.Error.InvalidArgs", "Нет интерфейса $interfaceName")
                DBusMessage.returnOf(call, "a{sv}", listOf(all.map { DBusDictEntry(it.key, it.value) }))
            }
            "Set" -> {
                val name = call.argument<String>(1) ?: throw DBusException("org.freedesktop.DBus.Error.InvalidArgs", "Не указано свойство")
                // по спецификации значение приходит вариантом; клиент, отправивший его «голым»
                // типом, тоже принимается
                val value = call.argument<DBusVariant>(2)
                    ?: call.body.getOrNull(2)?.let { DBusVariant(call.signature.substring(2), it) }
                    ?: throw DBusException("org.freedesktop.DBus.Error.InvalidArgs", "Нет значения")
                setProperty(interfaceName, name, value)
                DBusMessage.returnOf(call)
            }
            else -> throw DBusException("org.freedesktop.DBus.Error.UnknownMethod", "Нет метода ${call.member}")
        }
    }

    private fun property(interfaceName: String, name: String): DBusVariant? = when (interfaceName) {
        ROOT_INTERFACE -> rootProperties[name]
        PLAYER_INTERFACE -> if (name == "Position") DBusVariant("x", positionUs().coerceAtLeast(0L)) else current()[name]
        else -> null
    }

    private fun allProperties(interfaceName: String): Map<String, DBusVariant>? = when (interfaceName) {
        ROOT_INTERFACE -> rootProperties
        PLAYER_INTERFACE -> current() + ("Position" to DBusVariant("x", positionUs().coerceAtLeast(0L)))
        else -> null
    }

    /** Опубликованные свойства либо, пока ничего не опубликовано, текущее состояние. */
    private fun current(): Map<String, DBusVariant> = published.ifEmpty { MprisSpec.playerProperties(stateProvider()) }

    private fun setProperty(interfaceName: String, name: String, value: DBusVariant) {
        if (interfaceName != PLAYER_INTERFACE) throw DBusException("org.freedesktop.DBus.Error.UnknownProperty", "Нет свойства $interfaceName.$name")
        when (name) {
            "LoopStatus" -> {
                val status = MediaLoopStatus.fromMpris(value.value as? String)
                    ?: throw DBusException("org.freedesktop.DBus.Error.InvalidArgs", "Неизвестный повтор: ${value.value}")
                controls.setLoop(status)
            }
            "Shuffle" -> controls.setShuffle(value.value == true)
            "Volume" -> {
                val volume = (value.value as? Number)?.toDouble()
                    ?: throw DBusException("org.freedesktop.DBus.Error.InvalidArgs", "Громкость должна быть числом")
                controls.setVolume(volume.coerceIn(0.0, 1.0))
            }
            // скорость всегда 1.0: записать можно только её
            "Rate" -> if ((value.value as? Number)?.toDouble() != 1.0) throw DBusException("org.freedesktop.DBus.Error.InvalidArgs", "Поддерживается только скорость 1.0")
            "PlaybackStatus", "Metadata", "Position", "MinimumRate", "MaximumRate", "CanGoNext", "CanGoPrevious", "CanPlay", "CanPause", "CanSeek", "CanControl" ->
                throw DBusException("org.freedesktop.DBus.Error.PropertyReadOnly", "Свойство $name только для чтения")
            else -> throw DBusException("org.freedesktop.DBus.Error.UnknownProperty", "Нет свойства $name")
        }
        // записанное значение влияет на состояние — подписчики узнают об изменении
        update(stateProvider())
    }
}
