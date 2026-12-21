package com.myplayer.app.system

import android.net.Uri
import com.myplayer.app.PlayerTransport
import com.myplayer.app.TransportItem
import com.myplayer.app.system.mpris.MediaLoopStatus
import com.myplayer.app.system.mpris.MediaPlaybackStatus
import com.myplayer.app.system.mpris.MediaSessionState
import com.myplayer.app.system.smtc.SmtcSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Что о плеере узнают система (MPRIS/SMTC): трек, режимы и какие кнопки показывать. */
class DesktopMediaStateTest {
    private val track = MediaSessionState(
        playbackStatus = MediaPlaybackStatus.PLAYING, trackId = "/track/1", title = "Песня", artist = "Артист", album = "Альбом",
        artworkUrl = "file:///cover.png", lengthUs = 180_000_000L, positionUs = 1_000_000L,
        canPlay = true, canPause = true, canGoNext = true
    )

    @Test
    fun `windows helper receives only what changed`() {
        // первое сообщение целиком: метаданные, состояние, кнопки, позиция
        assertEquals(
            listOf("meta\tПесня\tАртист\tАльбом\tfile:///cover.png\t180000000", "state\tPlaying", "caps\t1\t1\t1\t0", "position\t1000000\t180000000"),
            SmtcSession.commands(null, track, 0L)
        )
        // ничего не изменилось — помощнику отправлять нечего
        assertTrue(SmtcSession.commands(track, track, 1_000_000L).isEmpty())
        // позиция уходит, разница с отправленной достигла трёх секунд
        val drifted = track.copy(positionUs = 4_500_000L)
        assertTrue(SmtcSession.commands(track, drifted, 3_000_000L).isEmpty(), "меньше трёх секунд не пересылается")
        assertEquals(listOf("position\t4500000\t180000000"), SmtcSession.commands(track, drifted, 1_000_000L))
        // пауза — только состояние
        assertEquals(listOf("state\tPaused"), SmtcSession.commands(track, track.copy(playbackStatus = MediaPlaybackStatus.PAUSED), 1_000_000L))
    }

    @Test
    fun `windows helper gets new track and an empty player`() {
        val next = SmtcSession.commands(track, track.copy(trackId = "/track/2", title = "Вторая", positionUs = 0L), 1_000_000L)
        // новый трек: метаданные и позиция с нуля
        assertEquals(listOf("meta\tВторая\tАртист\tАльбом\tfile:///cover.png\t180000000", "position\t0\t180000000"), next)
        // без трека вместо текста и обложки — прочерк, трек ничего не может
        assertEquals(
            listOf("meta\t-\t-\t-\t-\t0", "state\tStopped", "caps\t0\t0\t0\t0", "position\t0\t0"),
            SmtcSession.commands(null, MediaSessionState(), 0L)
        )
        // кнопки пересылаются при изменении
        assertEquals(listOf("caps\t1\t0\t0\t0"), SmtcSession.commands(track, track.copy(canPause = false, canGoNext = false), 1_000_000L))
    }

    @Test
    fun `media state follows the player`() {
        val transport = ScriptedTransport().apply {
            item = TransportItem(mediaId = "lib:42", uri = Uri.parse("file:///a.wav"), title = "Песня", artist = "Артист", albumTitle = "Альбом")
            position = 30_000L
            repeatMode = PlayerTransport.REPEAT_MODE_ONE
            shuffleModeEnabled = true
        }
        val now = NowPlaying(
            title = "Песня", artist = "Артист", album = "Альбом", hasTrack = true, mediaId = "lib:42", durationMs = 200_000L, artworkUri = Uri.parse("file:///cover.png")
        )
        transport.playing = true
        val playing = DesktopShell.mediaState(transport, now, artworkDirectory = null, volume = null)
        assertEquals(MediaPlaybackStatus.PLAYING, playing.playbackStatus)
        assertEquals("Песня", playing.title)
        assertEquals("Альбом", playing.album)
        assertEquals("file:///cover.png", playing.artworkUrl)
        assertEquals(200_000_000L, playing.lengthUs)
        assertEquals(30_000_000L, playing.positionUs)
        assertEquals(MediaLoopStatus.TRACK, playing.loopStatus)
        assertTrue(playing.shuffle)
        assertTrue(playing.canGoNext && playing.canGoPrevious && playing.canSeek)
        // громкость — из окружения; когда она неизвестна (оболочка не запускалась), системе уходит -1
        assertEquals(-1.0, DesktopShell.mediaState(transport, now, artworkDirectory = null, volume = null).volume)
        assertEquals(0.4, DesktopShell.mediaState(transport, now, artworkDirectory = null, volume = 0.4).volume)
        // объектный путь трека годится для D-Bus и различает треки
        assertTrue(playing.trackId.matches(Regex("/org/mpris/MediaPlayer2/TrackList/lib_42_[0-9a-f]+")), playing.trackId)
        assertNotEquals(playing.trackId, DesktopShell.mediaState(transport, now.copy(mediaId = "lib:43")).trackId)

        // пауза, конец очереди и повтор всей очереди
        transport.playing = false
        assertEquals(MediaPlaybackStatus.PAUSED, DesktopShell.mediaState(transport, now).playbackStatus)
        assertEquals(MediaLoopStatus.PLAYLIST, DesktopShell.mediaState(transport.apply { repeatMode = PlayerTransport.REPEAT_MODE_ALL }, now).loopStatus)
        assertEquals(MediaLoopStatus.NONE, DesktopShell.mediaState(transport.apply { repeatMode = PlayerTransport.REPEAT_MODE_OFF }, now).loopStatus)
        transport.state = PlayerTransport.STATE_ENDED
        assertEquals(MediaPlaybackStatus.STOPPED, DesktopShell.mediaState(transport, now).playbackStatus)
        // очередь кончилась, но играть попросили: для системы это всё ещё «играет»
        transport.state = PlayerTransport.STATE_BUFFERING
        transport.playWhenReady = true
        assertEquals(MediaPlaybackStatus.PLAYING, DesktopShell.mediaState(transport, now).playbackStatus)
        // без трека система видит пустой остановленный плеер
        val empty = DesktopShell.mediaState(ScriptedTransport().apply { item = null }, NowPlaying())
        assertEquals(MediaPlaybackStatus.STOPPED, empty.playbackStatus)
        assertEquals(MediaSessionState.NO_TRACK, empty.trackId)
        assertNull(empty.title)
        assertNull(empty.artworkUrl)
    }
}
