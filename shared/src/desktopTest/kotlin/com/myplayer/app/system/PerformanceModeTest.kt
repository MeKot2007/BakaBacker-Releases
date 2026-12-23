package com.myplayer.app.system

import android.content.Context
import com.myplayer.app.compat.AndroidCompatEnv
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield

class PerformanceModeTest {
    @Test
    fun modesRespectVisibilityAndResumeWithoutPolling() = runBlocking {
        val dir = Files.createTempDirectory("baka-modes").toFile()
        AndroidCompatEnv.init(dataDir = dir)
        val context = Context()
        try {
            DesktopPerformance.load(context, visible = false)
            assertTrue(DesktopPerformance.state.value.canAnalyze)
            DesktopPerformance.select(context, PerformanceMode.ECONOMY)
            assertFalse(DesktopPerformance.state.value.canAnalyze)
            DesktopPerformance.select(context, PerformanceMode.GAMING)
            DesktopPerformance.load(context, visible = true)
            assertEquals(PerformanceMode.GAMING, DesktopPerformance.state.value.mode)
            val waiting = async { DesktopPerformance.awaitAnalysisSlot() }
            yield()
            assertFalse(waiting.isCompleted)
            DesktopPerformance.arcade(true)
            DesktopPerformance.select(context, PerformanceMode.NORMAL)
            yield()
            assertFalse(waiting.isCompleted)
            DesktopPerformance.arcade(false)
            withTimeout(2000) { waiting.await() }
        } finally {
            DesktopPerformance.arcade(false)
            DesktopPerformance.select(context, PerformanceMode.NORMAL)
            dir.deleteRecursively()
        }
        Unit
    }
}
