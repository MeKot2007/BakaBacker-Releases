package com.myplayer.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AudioProfileStoreTest {
    @get:Rule val dir = TemporaryFolder()
    private val first = TrackAudioProfile(1, 123, "Jazz", 2024, 0.75f, 90)
    private val second = TrackAudioProfile(2, 124, retryAfterMs = 1000)

    @Test fun oldSnapshotResumesWithoutRewritingIt() {
        val store = AudioProfileStore(dir.root)
        val file = File(dir.root, "wave_audio_profiles.json")
        val original = """{"1":{"da":123,"g":"Jazz","y":2024,"e":0.75,"b":90}}"""
        file.writeText(original)
        assertEquals(first, store.load()[1L])
        assertTrue(store.append(listOf(second)))
        assertEquals(original, file.readText())
        val restarted = AudioProfileStore(dir.root)
        assertEquals(mapOf(1L to first, 2L to second), restarted.load())
        assertTrue(restarted.compact(restarted.load()))
        assertEquals(2, JSONObject(file.readText()).length())
        assertEquals(second, restarted.load()[2L])
        assertFalse(File(dir.root, "wave_audio_profiles.jsonl").exists())
        restarted.clear()
        assertTrue(restarted.load().isEmpty())
    }

    @Test fun incompleteLastRecordIsSkippedAndNewestProfileWins() {
        val store = AudioProfileStore(dir.root)
        store.append(listOf(first, second))
        File(dir.root, "wave_audio_profiles.jsonl").appendText("{\"id\":1,")
        assertEquals(first, store.load()[1L])
        val updated = first.copy(genre = "Blues", bpm = 120)
        store.append(listOf(updated))
        assertEquals(mapOf(1L to updated, 2L to second), store.load())
    }

    @Test fun slowCodecStartupDoesNotConsumeTheSampleBudget() {
        val budget = AudioAnalysisBudget()
        budget.onPcm(5000L)
        assertTrue(budget.shouldContinue(1, 5005L))
        budget.onPcm(5600L)
        assertTrue(budget.shouldContinue(15, 5700L))
        assertFalse(budget.shouldContinue(16, 5700L))
        assertFalse(budget.shouldContinue(15, 6301L))
        assertFalse(budget.shouldContinue(240, 5123L))
    }

    @Test fun failedAnalysisIsRetriedAfterCooldownOrFileChange() {
        assertFalse(first.needsAnalysis(123, 12345))
        assertTrue(first.needsAnalysis(124, 0))
        assertFalse(second.needsAnalysis(124, 999))
        assertTrue(second.needsAnalysis(124, 1000))
        assertTrue(second.needsAnalysis(125, 0))
    }

    @Test fun manyBatchesRemainLinearInDiskUsage() {
        val store = AudioProfileStore(dir.root)
        repeat(125) { i ->
            assertTrue(store.append(List(8) { first.copy(trackId = i * 8L + it) }))
        }
        assertEquals(1000, store.load().size)
        assertTrue(File(dir.root, "wave_audio_profiles.jsonl").length() < 150000)
    }
}
