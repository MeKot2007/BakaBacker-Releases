package com.myplayer.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ListeningHistoryTest {
    private val acct = "test/1"
    private val event = ListeningEvent(-1234, 2_000_000L, 30_000L, 120_000L,
        true, false, "Артист", "Альбом", "Песня", owner = acct)

    @Test fun replayKeepsLocalIdAndSeparatesRepeatedPlays() {
        val json = ListeningHistory.encode(event)
        assertFalse(json.has("id"))
        assertFalse(json.has("owner"))
        val remote = ListeningHistory.decode(json, acct)
        val again = remote.copy(key = ListeningHistory.key(), timestampMs = 2_120_000)
        val page = listOf(remote, again, remote)
        val merged = ListeningHistory.merge(listOf(event), page, setOf(event.key), acct, 0)
        assertEquals(2, merged.size)
        assertTrue(merged.all { it.synced })
        assertEquals(event.trackId, merged.first().trackId)
        assertEquals(merged, ListeningHistory.merge(merged, page, emptySet(), acct, 0))
        val stats = ListeningStatsAggregator.computeStats(StatsPeriod.ALL_TIME, merged, emptyList(), emptyMap(), 3_000_000)
        assertEquals(60_000L, stats.totalListenedMs)
        assertEquals(1, stats.uniqueTracks)
        assertEquals(2, stats.topArtist?.plays)
        assertEquals(60_000L, stats.avgSessionMs)
    }

    @Test fun staleDeviceCannotUndoResetOrRemoveOtherAccount() {
        val other = event.copy(owner = "test/2")
        val merged = ListeningHistory.merge(listOf(event, other), listOf(event), emptySet(), acct, event.timestampMs)
        assertEquals(listOf(other), merged)
    }

    @Test fun sessionUsesEndTimestampAndOnlyAudibleTime() {
        val next = event.copy(key = ListeningHistory.key(), timestampMs = 4_000_000, listenedMs = 600_000)
        val stats = ListeningStatsAggregator.computeStats(StatsPeriod.ALL_TIME, listOf(next,event), emptyList(), emptyMap(), 5_000_000)
        assertEquals(1, stats.sessionsCount)
        assertEquals(630_000L, stats.longestSessionMs)
    }

    @Test fun windowDropsShortAndFuturePlays() {
        val stats = ListeningStatsAggregator.computeStats(StatsPeriod.WEEK,
            listOf(event, event.copy(listenedMs = 2999), event.copy(timestampMs = 4_000_000)),
            emptyList(), emptyMap(), 3_000_000)
        assertEquals(30_000L, stats.totalListenedMs)
    }

    @Test fun cutoffKeepsNewestPerAccount() {
        val events = List(8001) { event.copy(key = it.toString(), timestampMs = it + 1L) }
        val merged = ListeningHistory.merge(events, emptyList(), emptySet(), acct, 0L)
        assertEquals(8000, merged.size)
        assertEquals(2L, merged.first().timestampMs)
    }
}
