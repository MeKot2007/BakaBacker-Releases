package com.myplayer.app

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlayerLibraryTest {
    private val tracks = List(300) { i ->
        AudioTrack(i.toLong(), "Трек " + i % 17, "Artist " + i % 5, "Album " + i % 9,
            100000L + i % 7, (i % 3).toLong(), Uri.EMPTY, Uri.parse("content://art/$i"), "", null, "", "")
    }

    @Test fun largeLibraryMatchesReferenceAndReportsAndroidCosts() {
        val data = List(5000) { i ->
            tracks[i % tracks.size].copy(id = i.toLong(), title = "Song $i",
                artist = "Artist ${i / 60}", album = "Album ${i / 12}")
        }.shuffled(kotlin.random.Random(31))
        val state = PlayerUiState(tracks = data, sortOption = TrackSortOption.ARTIST, sortAscending = false)
        val comparator = compareByDescending<AudioTrack> { it.artist.lowercase() }
            .thenBy { it.album.lowercase() }.thenBy { it.title.lowercase() }
        val expected = data.sortedWith(comparator)
        fun measure(label: String, sort: () -> List<AudioTrack>) {
            val timings = ArrayList<Long>()
            val allocations = ArrayList<Long>()
            repeat(8) { i ->
                val before = android.os.Debug.getRuntimeStat("art.gc.bytes-allocated").toLong()
                val start = System.nanoTime()
                val actual = sort()
                val elapsed = System.nanoTime() - start
                val allocated = android.os.Debug.getRuntimeStat("art.gc.bytes-allocated").toLong() - before
                assertEquals(expected, actual)
                if (i >= 3) {
                    timings.add(elapsed)
                    allocations.add(allocated)
                }
            }
            android.util.Log.i("BakaLibraryTest",
                "$label medianNs=${timings.sorted()[2]} allocatedBytes=${allocations.sorted()[2]}")
        }
        measure("reference") { data.sortedWith(comparator) }
        measure("optimized") { state.filteredTracks }
    }

    @Test fun optimizedOrderingMatchesOriginalInBothDirections() {
        for (sort in TrackSortOption.entries) for (ascending in listOf(true, false)) {
            val state = PlayerUiState(tracks = tracks, sortOption = sort, sortAscending = ascending)
            val primary = when (sort) {
                TrackSortOption.NAME -> compareBy<AudioTrack> { it.title.lowercase() }
                TrackSortOption.ARTIST -> compareBy { it.artist.lowercase() }
                TrackSortOption.ALBUM -> compareBy { it.album.lowercase() }
                TrackSortOption.DURATION -> compareBy { it.durationMs }
                TrackSortOption.RECENT -> compareBy { it.dateAdded }
            }
            var comparator = if (ascending) primary else primary.reversed()
            if (sort == TrackSortOption.ARTIST) comparator = comparator.thenBy { it.album.lowercase() }
            val expected = tracks.sortedWith(comparator.thenBy { it.title.lowercase() })
            assertEquals(expected, state.filteredTracks)
            assertEquals(expected.filter { it.title.contains("1") || it.artist.contains("1") || it.album.contains("1") },
                state.copy(searchQuery = " 1 ").filteredTracks)
            state.albums.forEach { assertEquals(state.tracksForAlbum(it.key), it.tracks) }
        }
    }
}
