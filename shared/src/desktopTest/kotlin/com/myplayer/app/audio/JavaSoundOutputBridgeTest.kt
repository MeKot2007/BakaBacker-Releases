package com.myplayer.app.audio

import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Резервный вывод Java Sound на настоящей линии (тишина); пропускается без звуковой подсистемы. */
class JavaSoundOutputBridgeTest {
    @Test
    fun `default line accepts silence and reports latency`() {
        val bridge = JavaSoundOutputBridge()
        val devices = bridge.listDevices()
        assumeTrue("нет устройств вывода Java Sound", devices.isNotEmpty())
        assertTrue(devices.any { it.isDefault })

        val handle = bridge.open("", 48000, 2, PcmSampleFormat.S16, direct = false, periodFrames = 480, bufferFrames = 4800)
        assumeTrue("линия по умолчанию не открылась: ${bridge.lastError()}", handle != 0L)
        val silence = ByteArray(480 * 4)
        try {
            repeat(6) { assertEquals(480, bridge.write(handle, silence, 0, silence.size)) }
            assertTrue(bridge.delayFrames(handle) in 1..4800, "задержка ${bridge.delayFrames(handle)}")
            assertEquals(480, bridge.periodFrames(handle))
            bridge.pause(handle, false)
            assertEquals(0, bridge.delayFrames(handle))
            bridge.flush(handle)
        } finally {
            bridge.close(handle)
        }
    }

    @Test
    fun `direct mode is refused because java sound always goes through the system mixer`() {
        val bridge = JavaSoundOutputBridge()
        assumeTrue(bridge.listDevices().isNotEmpty())
        assertEquals(0L, bridge.open("", 48000, 2, PcmSampleFormat.S16, direct = true, periodFrames = 480, bufferFrames = 4800))
        assertTrue(bridge.lastError()?.contains("прямой режим") == true)
    }
}
