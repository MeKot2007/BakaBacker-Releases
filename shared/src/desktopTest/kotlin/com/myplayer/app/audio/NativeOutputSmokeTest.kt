package com.myplayer.app.audio

import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/** Только по запросу на машине со звуковым устройством. Общий режим, только нулевые отсчёты. */
class NativeOutputSmokeTest {
    @Test
    fun sharedOutputAcceptsSilence() {
        assumeTrue(System.getenv("BAKA_NATIVE_SMOKE") == "true")
        val dir = File("build/native-smoke-data")
        AndroidCompatEnv.init(dataDir = dir)
        val bridge = NativeAudioBridge
        assertTrue(bridge.version() > 0)
        assertTrue(bridge.listDevices().isNotEmpty(), "Нет устройств вывода")
        val handle = bridge.open("", 48_000, 2, PcmSampleFormat.F32, false, 480, 4800)
        assertTrue(handle != 0L, bridge.lastError())
        try {
            assertTrue(bridge.periodFrames(handle) > 0)
            assertTrue(bridge.bufferFrames(handle) > 0)
            val silence = ByteArray(480 * 2 * 4)
            repeat(6) {
                assertTrue(bridge.write(handle, silence, 0, silence.size) > 0, bridge.lastError())
            }
            assertTrue(bridge.delayFrames(handle) >= 0)
            bridge.pause(handle, false)
            bridge.flush(handle)
        } finally {
            bridge.close(handle)
        }
    }
}
