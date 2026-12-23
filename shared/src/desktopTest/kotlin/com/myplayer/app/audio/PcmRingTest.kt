package com.myplayer.app.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PcmRingTest {
    @Test
    fun `lazy pages preserve multichannel samples over both page and ring boundaries`() {
        val ring = PcmRing()
        val frames = 23_003
        val channels = 3
        ring.configure(channels, frames)
        assertEquals(0L, ring.allocatedBytes())
        ring.reset(21_100)
        val source = DoubleArray(frames * channels + 5) { it * 0.125 }
        assertEquals(1, ring.write(source, 5, 1))
        assertTrue(ring.allocatedBytes() < frames * channels * 8L)
        assertEquals(frames - 1, ring.write(source, 8, frames - 1))
        val out = DoubleArray(source.size)
        assertEquals(frames, ring.read(21_100, out, 5, frames))
        assertEquals(frames, ring.readAdd(21_100, out, 5, frames))
        for (i in 5 until out.size) assertEquals(source[i] * 2, out[i])
        ring.release()
        assertEquals(0L, ring.allocatedBytes())
        assertEquals(0, ring.read(0, out, 0, 1))
    }

    @Test
    fun `normal rate releases high resolution capacity but neighbouring rates reuse pages`() {
        val ring = PcmRing()
        ring.configure(2, 192_000)
        ring.write(DoubleArray(4096), 0, 2048)
        ring.configure(2, 48_000)
        assertEquals(48_000, ring.capacityFrames)
        assertEquals(0L, ring.allocatedBytes())
        ring.write(DoubleArray(4096), 0, 2048)
        val allocated = ring.allocatedBytes()
        ring.configure(2, 44_100)
        assertEquals(allocated, ring.allocatedBytes())
        assertEquals(0L, ring.available())
    }

    private fun fill(values: DoubleArray, from: Int, count: Int, base: Double) {
        for (i in 0 until count) values[from + i] = base + i
    }

    @Test
    fun `write and read wrap around the buffer end`() {
        val ring = PcmRing()
        ring.configure(2, 8) // 8 кадров, 16 отсчётов
        ring.reset(0)
        val source = DoubleArray(20)
        fill(source, 0, 20, 1.0)
        assertEquals(6, ring.write(source, 0, 6)) // кадры 0..5, до конца буфера 2 кадра
        assertEquals(2, ring.write(source, 12, 6)) // кадры 6..7, буфер полон
        assertEquals(0, ring.write(source, 12, 6))
        assertEquals(8L, ring.available())

        val target = DoubleArray(20)
        assertEquals(4, ring.read(4, target, 0, 5)) // кадры 4..7 (переход через границу); пятого нет
        assertEquals(9.0, target[0])
        assertEquals(16.0, target[7])
        assertEquals(3, ring.read(5, target, 0, 8)) // кадры 5..7
        assertEquals(11.0, target[0])

        ring.discardBefore(6)
        assertFalse(ring.contains(5))
        assertTrue(ring.contains(6))
        assertEquals(6, ring.write(source, 0, 10)) // кадры 8..13, пока не заполнится
        assertEquals(14L, ring.endFrame)
        assertEquals(3, ring.read(8, target, 0, 3))
        assertEquals(1.0, target[0])
    }

    @Test
    fun `readAdd sums into the destination`() {
        val ring = PcmRing()
        ring.configure(1, 4)
        ring.reset(0)
        val source = DoubleArray(4) { 0.5 }
        assertEquals(4, ring.write(source, 0, 4))
        val target = DoubleArray(4) { 0.25 }
        assertEquals(4, ring.readAdd(0, target, 0, 4))
        for (value in target) assertEquals(0.75, value)
    }

    @Test
    fun `configure grows memory and keeps channels`() {
        val ring = PcmRing()
        ring.configure(2, 1000)
        assertEquals(1000, ring.capacityFrames)
        ring.configure(2, 500) // меньше не становится
        assertEquals(1000, ring.capacityFrames)
        ring.configure(1, 3000)
        assertEquals(3000, ring.capacityFrames)
        ring.reset(42)
        assertEquals(42L, ring.startFrame)
        assertEquals(0L, ring.framesAhead(100))
    }
}
