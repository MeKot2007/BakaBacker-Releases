package com.myplayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryMatchIndexTest {
    private val tracks = listOf(
        LocalTrackIndexEntry(1L, "Белая   Ночь", "A", "", "track.mp3", 120000),
        LocalTrackIndexEntry(2L, "Белая ночь", "B", "", "TRACK.MP3", 125000),
        LocalTrackIndexEntry(3L, "Белая ночь", "B", "", "new.mp3", 130000)
    )
    private val byId = tracks.associateBy { it.id }
    private val index = LibraryMatchIndex(tracks)

    private fun match(sig: CloudTrackSignature) =
        AccountCloudSyncLogic.matchTrackId(sig, tracks, byId, index)

    @Test fun matchingKeepsPriorityAndStableTieOrder() {
        val sig = CloudTrackSignature(title = " белая ночь ", artist = "b", fileName = " track.mp3 ", durationMs = 129000)
        assertEquals(2L, match(sig))
        assertEquals(1L, match(sig.copy(id = 1)))
        assertEquals(3L, match(sig.copy(fileName = "missing")))
        assertEquals(2L, match(sig.copy(fileName = "", durationMs = 127500)))
        assertEquals(1L, match(sig.copy(durationMs = 0)))
    }

    @Test fun unknownArtistHonorsDurationThreshold() {
        val sig = CloudTrackSignature(title = "Белая ночь", artist = "Unknown", durationMs = 133500)
        assertEquals(3L, match(sig))
        assertNull(match(sig.copy(durationMs = 133501)))
        assertNull(match(sig.copy(title = "Другая")))
    }
}
