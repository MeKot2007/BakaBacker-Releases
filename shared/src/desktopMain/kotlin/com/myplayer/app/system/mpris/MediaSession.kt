package com.myplayer.app.system.mpris

import com.myplayer.app.system.dbus.DBusArray
import com.myplayer.app.system.dbus.DBusDictEntry
import com.myplayer.app.system.dbus.DBusVariant

/** Состояние воспроизведения для системной медиасессии (MPRIS в Linux, SMTC в Windows). */
internal data class MediaSessionState(
    val playbackStatus: MediaPlaybackStatus = MediaPlaybackStatus.STOPPED,
    /** Идентификатор трека для системы; без трека — `NoTrack`. */
    val trackId: String = NO_TRACK,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val artworkUrl: String? = null,
    /** Длительность и позиция в микросекундах. */
    val lengthUs: Long = 0L,
    val positionUs: Long = 0L,
    val loopStatus: MediaLoopStatus = MediaLoopStatus.NONE,
    val shuffle: Boolean = false,
    /** Громкость 0..1; отрицательное значение — неизвестна. */
    val volume: Double = -1.0,
    val canGoNext: Boolean = false,
    val canGoPrevious: Boolean = false,
    val canPlay: Boolean = false,
    val canPause: Boolean = false,
    val canSeek: Boolean = false
) {
    val hasTrack: Boolean get() = trackId != NO_TRACK

    companion object {
        /** Идентификатор «трека нет» по спецификации MPRIS. */
        const val NO_TRACK = "/org/mpris/MediaPlayer2/TrackList/NoTrack"
    }
}

internal enum class MediaPlaybackStatus(val mpris: String) { PLAYING("Playing"), PAUSED("Paused"), STOPPED("Stopped") }

internal enum class MediaLoopStatus(val mpris: String) {
    NONE("None"), TRACK("Track"), PLAYLIST("Playlist");

    companion object {
        fun fromMpris(value: String?): MediaLoopStatus? = entries.firstOrNull { it.mpris == value }
    }
}

/** Действия, которые система посылает плееру через медиасессию. */
internal interface MediaControls {
    fun play()
    fun pause()
    fun playPause()
    fun stop()
    fun next()
    fun previous()

    /** Перемотка на абсолютную позицию (мкс). */
    fun seekTo(positionUs: Long)
    fun setLoop(status: MediaLoopStatus)
    fun setShuffle(enabled: Boolean)

    /** Громкость 0..1. */
    fun setVolume(volume: Double)

    /** Открыть файл, папку или сетевой адрес; false — адрес не принят. */
    fun openUri(uri: String): Boolean

    /** Показать окно приложения. */
    fun raise()

    fun quit()
}

/**
 * Чистая часть MPRIS 2: свойства по состоянию, список изменившегося и интроспекция —
 * проверяются без шины.
 */
internal object MprisSpec {
    const val BUS_NAME = "org.mpris.MediaPlayer2.bakabacker"
    const val OBJECT_PATH = "/org/mpris/MediaPlayer2"
    const val ROOT_INTERFACE = "org.mpris.MediaPlayer2"
    const val PLAYER_INTERFACE = "org.mpris.MediaPlayer2.Player"
    const val PROPERTIES_INTERFACE = "org.freedesktop.DBus.Properties"

    /** Свойства корневого объекта: что умеет приложение. */
    fun rootProperties(identity: String, desktopEntry: String): Map<String, DBusVariant> = linkedMapOf(
        "CanQuit" to variant("b", true),
        "CanRaise" to variant("b", true),
        "CanSetFullscreen" to variant("b", false),
        "Fullscreen" to variant("b", false),
        "HasTrackList" to variant("b", false),
        "Identity" to variant("s", identity),
        "DesktopEntry" to variant("s", desktopEntry),
        "SupportedUriSchemes" to variant("as", DBusArray("s", listOf("file", "http", "https"))),
        "SupportedMimeTypes" to variant(
            "as",
            DBusArray("s", listOf("audio/mpeg", "audio/flac", "audio/x-flac", "audio/x-wav", "audio/ogg", "audio/x-m4a", "audio/aac"))
        )
    )

    /** Метаданные текущего трека (`a{sv}`); без трека — пустой словарь. */
    fun metadata(state: MediaSessionState): DBusVariant {
        val entries = ArrayList<DBusDictEntry>()
        if (state.hasTrack) {
            entries += DBusDictEntry("mpris:trackid", variant("o", state.trackId))
            if (state.lengthUs > 0L) entries += DBusDictEntry("mpris:length", variant("x", state.lengthUs))
            state.artworkUrl?.takeIf { it.isNotBlank() }?.let { entries += DBusDictEntry("mpris:artUrl", variant("s", it)) }
            entries += DBusDictEntry("xesam:title", variant("s", state.title?.takeIf { it.isNotBlank() } ?: "Без названия"))
            state.artist?.takeIf { it.isNotBlank() }?.let { entries += DBusDictEntry("xesam:artist", variant("as", DBusArray("s", listOf(it)))) }
            state.album?.takeIf { it.isNotBlank() }?.let { entries += DBusDictEntry("xesam:album", variant("s", it)) }
        }
        return variant("a{sv}", DBusArray("{sv}", entries))
    }

    /** Все свойства плеера, кроме живой позиции `Position`. */
    fun playerProperties(state: MediaSessionState): Map<String, DBusVariant> {
        val properties = linkedMapOf(
            "PlaybackStatus" to variant("s", state.playbackStatus.mpris),
            "LoopStatus" to variant("s", state.loopStatus.mpris),
            "Rate" to variant("d", 1.0),
            "Shuffle" to variant("b", state.shuffle),
            "Metadata" to metadata(state),
            "CanGoNext" to variant("b", state.canGoNext),
            "CanGoPrevious" to variant("b", state.canGoPrevious),
            "CanPlay" to variant("b", state.canPlay),
            "CanPause" to variant("b", state.canPause),
            "CanSeek" to variant("b", state.canSeek),
            "CanControl" to variant("b", true),
            "MinimumRate" to variant("d", 1.0),
            "MaximumRate" to variant("d", 1.0)
        )
        if (state.volume >= 0.0) properties["Volume"] = variant("d", state.volume.coerceIn(0.0, 1.0))
        return properties
    }

    /**
     * Что изменилось между двумя наборами свойств: новые значения изменившихся и имена
     * исчезнувших (их подписчики получают как недействительные). Пустой [previous] — первое
     * издание, меняется всё.
     */
    fun changed(previous: Map<String, DBusVariant>, current: Map<String, DBusVariant>): Pair<Map<String, DBusVariant>, List<String>> {
        if (previous.isEmpty()) return current to emptyList()
        val changed = current.filter { (name, value) -> previous[name] != value }
        val gone = previous.keys.filter { it !in current }
        return changed to gone
    }

    /** Тело сигнала `PropertiesChanged`. */
    fun propertiesChangedBody(interfaceName: String, changed: Map<String, DBusVariant>, invalidated: List<String>): List<Any?> =
        listOf(interfaceName, changed.map { DBusDictEntry(it.key, it.value) }, invalidated)

    /** Описание объекта для интроспекции: оба интерфейса MPRIS с их членами. */
    fun introspectionXml(): String = buildString {
        appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
        appendLine("<node>")
        appendLine("  <interface name=\"$ROOT_INTERFACE\">")
        appendLine("    <method name=\"Raise\"/>")
        appendLine("    <method name=\"Quit\"/>")
        for ((name, type) in ROOT_PROPERTY_TYPES) appendLine("    <property name=\"$name\" type=\"$type\" access=\"read\"/>")
        appendLine("  </interface>")
        appendLine("  <interface name=\"$PLAYER_INTERFACE\">")
        for (method in listOf("Next", "Previous", "Pause", "PlayPause", "Stop", "Play")) appendLine("    <method name=\"$method\"/>")
        appendLine("    <method name=\"Seek\"><arg type=\"x\" name=\"Offset\" direction=\"in\"/></method>")
        appendLine("    <method name=\"SetPosition\"><arg type=\"o\" name=\"TrackId\" direction=\"in\"/><arg type=\"x\" name=\"Position\" direction=\"in\"/></method>")
        appendLine("    <method name=\"OpenUri\"><arg type=\"s\" name=\"Uri\" direction=\"in\"/></method>")
        appendLine("    <signal name=\"Seeked\"><arg type=\"x\" name=\"Position\"/></signal>")
        for (property in PLAYER_PROPERTY_TYPES) appendLine("    <property name=\"${property.first}\" type=\"${property.second}\" access=\"${property.third}\"/>")
        appendLine("  </interface>")
        appendLine("</node>")
    }

    val ROOT_PROPERTY_TYPES = linkedMapOf(
        "CanQuit" to "b", "CanRaise" to "b", "CanSetFullscreen" to "b", "Fullscreen" to "b", "HasTrackList" to "b",
        "Identity" to "s", "DesktopEntry" to "s", "SupportedUriSchemes" to "as", "SupportedMimeTypes" to "as"
    )

    /** Имя, тип и доступ свойств плеера. */
    val PLAYER_PROPERTY_TYPES = listOf(
        Triple("PlaybackStatus", "s", "read"), Triple("LoopStatus", "s", "readwrite"), Triple("Rate", "d", "readwrite"),
        Triple("Shuffle", "b", "readwrite"), Triple("Metadata", "a{sv}", "read"), Triple("Volume", "d", "readwrite"),
        Triple("Position", "x", "read"), Triple("MinimumRate", "d", "read"), Triple("MaximumRate", "d", "read"),
        Triple("CanGoNext", "b", "read"), Triple("CanGoPrevious", "b", "read"), Triple("CanPlay", "b", "read"),
        Triple("CanPause", "b", "read"), Triple("CanSeek", "b", "read"), Triple("CanControl", "b", "read")
    )

    private fun variant(signature: String, value: Any?) = DBusVariant(signature, value)
}
