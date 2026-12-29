package com.myplayer.app.system.mpris

import com.myplayer.app.system.dbus.DBusArray
import com.myplayer.app.system.dbus.DBusDictEntry
import com.myplayer.app.system.dbus.DBusMessage
import com.myplayer.app.system.dbus.DBusVariant
import com.myplayer.app.system.dbus.PrivateBus
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** MPRIS-плеер: чистые свойства и настоящая шина (частный демон). */
class MprisPlayerTest {
    private val bus = PrivateBus()

    @AfterTest
    fun tearDown() = bus.close()

    /** Действия, записанные системой. */
    private class RecordingControls(var state: MediaSessionState) : MediaControls {
        val log = CopyOnWriteArrayList<String>()
        override fun play() { log += "play"; state = state.copy(playbackStatus = MediaPlaybackStatus.PLAYING) }
        override fun pause() { log += "pause"; state = state.copy(playbackStatus = MediaPlaybackStatus.PAUSED) }
        override fun playPause() {
            log += "playPause"
            state = state.copy(playbackStatus = if (state.playbackStatus == MediaPlaybackStatus.PLAYING) MediaPlaybackStatus.PAUSED else MediaPlaybackStatus.PLAYING)
        }
        override fun stop() { log += "stop" }
        override fun next() { log += "next" }
        override fun previous() { log += "previous" }
        override fun seekTo(positionUs: Long) { log += "seekTo:$positionUs"; state = state.copy(positionUs = positionUs) }
        override fun setLoop(status: MediaLoopStatus) { log += "loop:${status.mpris}"; state = state.copy(loopStatus = status) }
        override fun setShuffle(enabled: Boolean) { log += "shuffle:$enabled"; state = state.copy(shuffle = enabled) }
        override fun setVolume(volume: Double) { log += "volume:$volume"; state = state.copy(volume = volume) }
        override fun openUri(uri: String): Boolean { log += "openUri:$uri"; return uri.startsWith("file:") }
        override fun raise() { log += "raise" }
        override fun quit() { log += "quit" }
    }

    private val playing = MediaSessionState(
        playbackStatus = MediaPlaybackStatus.PLAYING, trackId = "/org/mpris/MediaPlayer2/TrackList/1",
        title = "Трек 1", artist = "Дымовой тест", album = "Альбом", artworkUrl = "file:///tmp/cover.png",
        lengthUs = 6_000_000L, positionUs = 1_000_000L, volume = 0.8, canGoNext = true, canPlay = true, canPause = true, canSeek = true
    )

    private fun variantMap(value: Any?): Map<String, Any?> =
        (value as DBusArray).items.map { it as DBusDictEntry }.associate { (it.key as String) to (it.value as DBusVariant).value }

    @Test
    fun `properties follow the state and metadata names the track`() {
        val properties = MprisSpec.playerProperties(playing)
        assertEquals("Playing", properties["PlaybackStatus"]?.value)
        assertEquals("None", properties["LoopStatus"]?.value)
        assertEquals(0.8, properties["Volume"]?.value)
        assertEquals(true, properties["CanSeek"]?.value)
        val metadata = variantMap(properties["Metadata"]?.value)
        assertEquals("/org/mpris/MediaPlayer2/TrackList/1", metadata["mpris:trackid"])
        assertEquals(6_000_000L, metadata["mpris:length"])
        assertEquals("file:///tmp/cover.png", metadata["mpris:artUrl"])
        assertEquals("Трек 1", metadata["xesam:title"])
        assertEquals(listOf("Дымовой тест"), (metadata["xesam:artist"] as DBusArray).items)
        assertEquals("Альбом", metadata["xesam:album"])

        // без трека — «Stopped», пустые метаданные и без громкости, если она неизвестна
        val idle = MprisSpec.playerProperties(MediaSessionState())
        assertEquals("Stopped", idle["PlaybackStatus"]?.value)
        assertTrue((idle["Metadata"]?.value as DBusArray).items.isEmpty())
        assertFalse(idle.containsKey("Volume"))
        assertFalse(MediaSessionState().hasTrack)
    }

    @Test
    fun `only changed properties are announced and vanished ones invalidated`() {
        val first = MprisSpec.playerProperties(playing)
        val (all, none) = MprisSpec.changed(emptyMap(), first)
        assertEquals(first, all, "первое издание рассылает всё")
        assertTrue(none.isEmpty())

        val (nothing, noGone) = MprisSpec.changed(first, MprisSpec.playerProperties(playing.copy(positionUs = 2_000_000L)))
        assertTrue(nothing.isEmpty() && noGone.isEmpty(), "позиция не входит в свойства — сигнала нет")

        val paused = MprisSpec.playerProperties(playing.copy(playbackStatus = MediaPlaybackStatus.PAUSED, volume = -1.0))
        val (changed, invalidated) = MprisSpec.changed(first, paused)
        assertEquals(mapOf("PlaybackStatus" to DBusVariant("s", "Paused")), changed)
        assertEquals(listOf("Volume"), invalidated)
    }

    @Test
    fun `loop status names match the specification`() {
        assertEquals("Track", MediaLoopStatus.TRACK.mpris)
        assertEquals(MediaLoopStatus.PLAYLIST, MediaLoopStatus.fromMpris("Playlist"))
        assertNull(MediaLoopStatus.fromMpris("Repeat"))
        val xml = MprisSpec.introspectionXml()
        for (member in listOf(MprisSpec.ROOT_INTERFACE, MprisSpec.PLAYER_INTERFACE, "PlayPause", "SetPosition", "Seeked", "LoopStatus", "PlaybackStatus")) {
            assertTrue(xml.contains(member), "интроспекция упоминает $member")
        }
        assertEquals(11, Regex("<method").findAll(xml).count(), "методы: Raise и Quit у корня, девять у плеера")
    }

    // ---- настоящая шина ------------------------------------------------------------------------------------------

    private fun publish(controls: RecordingControls): MprisPlayer {
        val connection = bus.connect()
        val player = MprisPlayer(
            connection, "org.mpris.MediaPlayer2.bakabacker.test", "BakaBacker", "bakabacker", controls, { controls.state }
        )
        assertTrue(player.acquireName(), "имя на шине закреплено")
        player.update(controls.state)
        return player
    }

    @Test
    fun `the bus exposes introspection and properties to external clients`() {
        assertTrue(bus.start())
        val player = publish(RecordingControls(playing))
        val introspection = bus.gdbus("introspect", "--address", bus.address, "--dest", "org.mpris.MediaPlayer2.bakabacker.test", "--object-path", "/org/mpris/MediaPlayer2", "--xml")
        assertEquals(0, introspection.first)
        assertTrue(introspection.second.contains("org.mpris.MediaPlayer2.Player") && introspection.second.contains("PlayPause"), introspection.second)

        val root = bus.gdbus("call", "--address", bus.address, "--dest", "org.mpris.MediaPlayer2.bakabacker.test", "--object-path", "/org/mpris/MediaPlayer2", "--method", "org.freedesktop.DBus.Properties.GetAll", "org.mpris.MediaPlayer2")
        assertTrue(root.second.contains("'BakaBacker'") && root.second.contains("'bakabacker'"), root.second)

        val status = bus.gdbus("call", "--address", bus.address, "--dest", "org.mpris.MediaPlayer2.bakabacker.test", "--object-path", "/org/mpris/MediaPlayer2", "--method", "org.freedesktop.DBus.Properties.Get", "org.mpris.MediaPlayer2.Player", "PlaybackStatus")
        assertEquals("(<'Playing'>,)", status.second.trim())
        val all = bus.gdbus("call", "--address", bus.address, "--dest", "org.mpris.MediaPlayer2.bakabacker.test", "--object-path", "/org/mpris/MediaPlayer2", "--method", "org.freedesktop.DBus.Properties.GetAll", "org.mpris.MediaPlayer2.Player")
        for (text in listOf("'Трек 1'", "'Дымовой тест'", "{'mpris:trackid': <objectpath '/org/mpris/MediaPlayer2/TrackList/1'>", "0.8")) {
            assertTrue(all.second.contains(text), all.second)
        }
        assertTrue(all.second.contains("Position"), all.second)
        val missing = bus.gdbus("call", "--address", bus.address, "--dest", "org.mpris.MediaPlayer2.bakabacker.test", "--object-path", "/org/mpris/MediaPlayer2", "--method", "org.freedesktop.DBus.Properties.Get", "org.mpris.MediaPlayer2.Player", "Nope")
        assertTrue(missing.first != 0 && missing.second.contains("UnknownProperty"), missing.second)
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000L
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(10)
    }

    /** Аргументы gdbus до имени метода. */
    private val callPrefix: Array<String>
        get() = arrayOf("call", "--address", bus.address, "--dest", "org.mpris.MediaPlayer2.bakabacker.test", "--object-path", "/org/mpris/MediaPlayer2", "--method")

    private fun call(method: String, vararg arguments: String): Pair<Int, String> = bus.gdbus(*callPrefix, method, *arguments)

    @Test
    fun `remote commands reach the player`() {
        assertTrue(bus.start())
        val controls = RecordingControls(playing)
        publish(controls)
        val player = "org.mpris.MediaPlayer2.Player."
        assertEquals(0, call(player + "PlayPause").first)
        assertEquals(0, call(player + "Next").first)
        assertEquals(0, call(player + "Previous").first)
        // Seek — на 5 секунд вперёд от позиции 1 с
        assertEquals(0, call(player + "Seek", "int64 5000000").first)
        assertEquals(0, call(player + "SetPosition", "objectpath '/org/mpris/MediaPlayer2/TrackList/1'", "int64 30000000").first)
        assertEquals(0, call(player + "SetPosition", "objectpath '/org/mpris/MediaPlayer2/TrackList/99'", "int64 9000000").first)
        assertEquals(0, call(player + "OpenUri", "'file:///music/a.mp3'").first)
        val refused = call(player + "OpenUri", "'ftp://x/a.mp3'")
        assertTrue(refused.first != 0 && refused.second.contains("OpenUriFailed"), refused.second)
        assertEquals(0, call("org.mpris.MediaPlayer2.Raise").first)
        assertEquals(0, call("org.mpris.MediaPlayer2.Quit").first)
        // позиция SetPosition чужого трека молча игнорируется
        assertEquals(
            // отказавшийся адрес тоже доходит до плеера — и отклоняется им
            listOf("playPause", "next", "previous", "seekTo:6000000", "seekTo:30000000", "openUri:file:///music/a.mp3", "openUri:ftp://x/a.mp3", "raise", "quit"),
            controls.log.toList()
        )
    }

    @Test
    fun `subscribers hear changes and the system can write loop shuffle and volume`() {
        assertTrue(bus.start())
        val controls = RecordingControls(playing)
        val player = publish(controls)
        val subscriber = bus.connect()
        val changes = CopyOnWriteArrayList<DBusMessage>()
        subscriber.addSignalListener { if (it.member == "PropertiesChanged") changes += it }
        subscriber.addMatch("type='signal',interface='org.freedesktop.DBus.Properties'")
        Thread.sleep(300)

        player.update(controls.state.copy(playbackStatus = MediaPlaybackStatus.PAUSED))
        await { changes.isNotEmpty() }
        assertEquals(listOf("PlaybackStatus"), changedNames(changes.last()))
        assertEquals(MprisSpec.PLAYER_INTERFACE, changes.last().body[0])

        changes.clear()
        val properties = "org.freedesktop.DBus.Properties.Set"
        // Shuffle приходит вариантом (как присылают настоящие клиенты), Volume — «голым» числом
        for ((name, value) in listOf("LoopStatus" to "<'Playlist'>", "Shuffle" to "<true>", "Volume" to "0.25")) {
            val written = call(properties, MprisSpec.PLAYER_INTERFACE, name, value)
            assertEquals(0, written.first, "запись $name: ${written.second}")
        }
        assertEquals(listOf("loop:Playlist", "shuffle:true", "volume:0.25"), controls.log.toList())
        val get = "org.freedesktop.DBus.Properties.Get"
        assertTrue(call(get, MprisSpec.PLAYER_INTERFACE, "LoopStatus").second.contains("'Playlist'"))
        assertTrue(call(get, MprisSpec.PLAYER_INTERFACE, "Volume").second.contains("0.25"))
        await { changes.count { "LoopStatus" in changedNames(it) } == 1 && "Volume" in changedNames(changes.last()) }

        // только для чтения, неверное значение и неизвестное свойство отвергаются
        val readOnly = call(properties, MprisSpec.PLAYER_INTERFACE, "PlaybackStatus", "<'Paused'>")
        assertTrue(readOnly.first != 0 && readOnly.second.contains("PropertyReadOnly"), readOnly.second)
        val invalid = call(properties, MprisSpec.PLAYER_INTERFACE, "LoopStatus", "<'Repeat'>")
        assertTrue(invalid.first != 0 && invalid.second.contains("InvalidArgs"), invalid.second)
        val unknown = call(get, MprisSpec.PLAYER_INTERFACE, "Nope")
        assertTrue(unknown.first != 0 && unknown.second.contains("UnknownProperty"), unknown.second)
    }

    private fun changedNames(message: DBusMessage): List<String> =
        (message.body[1] as DBusArray).items.map { (it as DBusDictEntry).key as String }
}
