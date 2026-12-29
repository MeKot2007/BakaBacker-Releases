package com.myplayer.app

import org.junit.Assert.assertEquals
import org.junit.Test

class CoverCachePolicyTest {
    @Test fun smallDevicesOnlyPreloadImmediateNeighbors() {
        val small = CoverCachePolicy(true, 256)
        assertEquals(0.16, small.memoryFraction, 0.001)
        assertEquals(listOf(3, 1), small.adjacent(2, 5) { it }.toList())
        assertEquals(0.20, CoverCachePolicy(false, 256).memoryFraction, 0.001)
    }

    @Test fun ignoresCurrentArtworkDuplicatesAndStalePages() {
        val normal = CoverCachePolicy(false, 512)
        val covers = listOf("B", "A", "A", "B", "C")
        assertEquals(listOf("B", "C"), normal.adjacent(2, covers.size, covers::get).toList())
        assertEquals(setOf("A"), normal.adjacent(0, covers.size, covers::get))
        assertEquals(emptySet<String>(), normal.adjacent(5, covers.size, covers::get))
    }
}
