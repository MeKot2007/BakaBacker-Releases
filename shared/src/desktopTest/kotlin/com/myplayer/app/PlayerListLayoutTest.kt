package com.myplayer.app

import android.net.Uri
import kotlin.test.Test
import kotlin.test.assertEquals

class PlayerListLayoutTest {
    @Test
    fun rowsCoverAllTracksAcrossResizes() {
        for (columns in 1..12) for (size in listOf(0, 1, 2, 15, 477, 10_000)) {
            val rows = gridRowCount(size, columns)
            assertEquals(size, (0 until rows).sumOf { minOf(columns, size - it * columns) })
        }
    }

    @Test
    fun selectionUsesVisibleOrderEvenAfterFiltering() {
        val tracks = listOf(7L, 3L, 9L, 4L).map {
            AudioTrack(it, "Song", "Artist", "Album", 100000L, it, Uri.EMPTY, Uri.EMPTY, "", null, "", "")
        }
        assertEquals(setOf(7L, 3L, 9L), extendTrackSelection(setOf(9L), 7L, tracks))
        assertEquals(setOf(7L, 3L, 9L), extendTrackSelection(setOf(7L), 9L, tracks))
        assertEquals(setOf(7L, 4L), extendTrackSelection(setOf(7L), 4L, tracks.drop(1)))
    }

    @Test
    fun shortClipsStaySmoothAndLongTracksAvoidSubpixelRefreshes() {
        assertEquals(0L, miniProgressStepMs(12_000, 1400))
        assertEquals(75L, miniProgressStepMs(180_000, 1200))
        assertEquals(125L, miniProgressStepMs(3_600_000, 560))
    }
}
