package com.myplayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountCloudSyncTest {

    @Test
    fun matchTrackId_restoresTracksAcrossReinstallAndNewDevice() {
        val libraryOnNewPhone = listOf(
            LocalTrackIndexEntry(9001L, "Kasane Territory", "OSTER project", "UTAU", "01_kasane.flac", 231_000L),
            LocalTrackIndexEntry(9002L, "Night of Nights", "BeatMARIO", "Touhou", "night_of_nights.mp3", 184_500L),
            LocalTrackIndexEntry(9003L, "Bad Apple!!", "Alstroemeria Records", "Lovelight", "bad_apple_remaster.mp3", 218_000L)
        )

        // 1. Другой MediaStore._ID, но точное имя файла
        val sigByFile = CloudTrackSignature(id = 42L, title = "Old Title", artist = "Old", fileName = "01_kasane.flac", durationMs = 231_200L)
        assertEquals(9001L, AccountCloudSyncLogic.matchTrackId(sigByFile, libraryOnNewPhone))

        // 2. Другой ID и другое имя файла, но те же title + artist
        val sigByTitleArtist = CloudTrackSignature(id = 77L, title = "Night of Nights", artist = "BeatMARIO", fileName = "different.mp3", durationMs = 184_000L)
        assertEquals(9002L, AccountCloudSyncLogic.matchTrackId(sigByTitleArtist, libraryOnNewPhone))

        // 3. Другой artist-тег, но совпадает title + длительность в пределах 3.5 сек
        val sigByTitleDur = CloudTrackSignature(id = 88L, title = "Bad Apple!!", artist = "Unknown", fileName = "x.ogg", durationMs = 219_500L)
        assertEquals(9003L, AccountCloudSyncLogic.matchTrackId(sigByTitleDur, libraryOnNewPhone))

        // 4. Несуществующий трек -> null
        val missing = CloudTrackSignature(id = 99L, title = "Missing Song", artist = "Nobody", fileName = "nope.mp3", durationMs = 100_000L)
        assertNull(AccountCloudSyncLogic.matchTrackId(missing, libraryOnNewPhone))
    }

    @Test
    fun reconcilePlaylist_relinksMatchedTracksAndPreservesMissingCloudTracks() {
        val libraryOnNewPhone = listOf(
            LocalTrackIndexEntry(5001L, "Song A", "Artist A", "Album A", "song_a.flac", 200_000L)
        )
        val cloudPlaylist = UserPlaylist(
            id = "pl_fav",
            name = "Любимые",
            trackIds = listOf(10L, 20L),
            createdAt = 1000L,
            updatedAt = 2000L,
            cloudTracks = listOf(
                CloudTrackSignature(id = 10L, title = "Song A", artist = "Artist A", album = "Album A", fileName = "song_a.flac", durationMs = 200_000L),
                CloudTrackSignature(id = 20L, title = "Not Copied Yet", artist = "Artist B", album = "Album B", fileName = "song_b.flac", durationMs = 180_000L)
            )
        )

        val reconciled = AccountCloudSyncLogic.reconcilePlaylistWithLibrary(cloudPlaylist, libraryOnNewPhone)
        // Song A перепривязалась к новому ID 5001L
        assertEquals(listOf(5001L), reconciled.trackIds)
        // Обе сигнатуры (включая ещё не скопированный трек B) бережно сохранены в cloudTracks!
        assertEquals(2, reconciled.cloudTracks.size)
        assertEquals(5001L, reconciled.cloudTracks[0].id)
        assertEquals("song_b.flac", reconciled.cloudTracks[1].fileName)
    }
}
