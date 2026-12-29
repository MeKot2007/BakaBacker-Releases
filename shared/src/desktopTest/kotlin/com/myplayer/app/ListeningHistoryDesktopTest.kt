package com.myplayer.app

import android.content.Context
import android.net.Uri
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ListeningHistoryDesktopTest {
    @Test fun legacyStreamingHistoryAndPageCursorSurviveRestart() {
        val dir = Files.createTempDirectory("baka-history").toFile()
        val context = object : Context() {
            override val applicationContext: Context get() = this
            override val filesDir: File get() = dir
        }
        try {
            File(dir, "wave_listening_events.json").writeText(
                """[{"id":-918,"ts":100000,"ms":60000,"dur":70000,"ar":"Тест","al":"Альбом","c":true}]"""
            )
            val event = WaveStatsStorage.loadEvents(context).single()
            assertEquals(-918L, event.trackId)
            assertEquals(event.key, WaveStatsStorage.loadEvents(context).single().key)
            val stored = event.copy(title = "Песня", owner = "test/1", pageCursor = 219, synced = true)
            WaveStatsStorage.saveEvents(context, listOf(stored))
            assertEquals(stored, WaveStatsStorage.loadEvents(context).single())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun sameSongOnTwoDevicesUsesLocalLibraryId() {
        val track = AudioTrack(42,"Название","Артист","Альбом",122000,0,
            Uri.parse("file:///example"),Uri.parse("file:///cover"),"example",null,"","")
        val event = ListeningEvent(0,200000,55000,120000,true,false,
            "артист","Альбом","НАЗВАНИЕ",remote = true)
        val stats = ListeningStatsAggregator.computeStats(StatsPeriod.ALL_TIME,listOf(event),listOf(track),emptyMap(),300000)
        assertEquals(42L,stats.topTracks.single().track?.id)
        val missing = ListeningStatsAggregator.computeStats(StatsPeriod.ALL_TIME,listOf(event),emptyList(),emptyMap(),300000)
        assertTrue(missing.topTracks.single().track == null)
        assertEquals("НАЗВАНИЕ",missing.topTracks.single().title)
    }
}
