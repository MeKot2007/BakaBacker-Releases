package com.myplayer.app.audio

import kotlin.test.Test
import kotlin.test.assertEquals

class OutputFormatTest {
    private fun mask(vararg flags: Int) = flags.fold(0) { acc, flag -> acc or flag }
    private val all = mask(1, 2, 4, 8)
    private val sixteenOnly = mask(1)

    @Test
    fun `resolve follows the policy and the device`() {
        assertEquals(PcmSampleFormat.F32, OutputFormat.resolve(PcmSampleFormat.S16, OutputFormat.FLOAT, all))
        assertEquals(PcmSampleFormat.F32, OutputFormat.resolve(PcmSampleFormat.S32, OutputFormat.FLOAT, all))
        assertEquals(PcmSampleFormat.S16, OutputFormat.resolve(PcmSampleFormat.S16, OutputFormat.FLOAT, sixteenOnly))
        assertEquals(PcmSampleFormat.S32, OutputFormat.resolve(PcmSampleFormat.S32, OutputFormat.FLOAT, mask(4)))

        assertEquals(PcmSampleFormat.S16, OutputFormat.resolve(PcmSampleFormat.S16, OutputFormat.INTEGER, all))
        assertEquals(PcmSampleFormat.S32, OutputFormat.resolve(PcmSampleFormat.S32, OutputFormat.INTEGER, all))
        assertEquals(PcmSampleFormat.S32, OutputFormat.resolve(PcmSampleFormat.F32, OutputFormat.INTEGER, all))
        assertEquals(PcmSampleFormat.S16, OutputFormat.resolve(PcmSampleFormat.F32, OutputFormat.INTEGER, sixteenOnly))
        assertEquals(PcmSampleFormat.S16, OutputFormat.resolve(PcmSampleFormat.S32, OutputFormat.INTEGER, sixteenOnly))
        assertEquals(PcmSampleFormat.S32, OutputFormat.resolve(PcmSampleFormat.S32, OutputFormat.INTEGER, mask(2)))
    }

    @Test
    fun `natural keeps the source format when the device accepts it`() {
        assertEquals(PcmSampleFormat.S16, OutputFormat.resolve(PcmSampleFormat.S16, OutputFormat.NATURAL, sixteenOnly))
        assertEquals(PcmSampleFormat.F32, OutputFormat.resolve(PcmSampleFormat.F32, OutputFormat.NATURAL, 0))
        assertEquals(PcmSampleFormat.S16, OutputFormat.resolve(PcmSampleFormat.F32, OutputFormat.NATURAL, sixteenOnly))
        assertEquals(NativeAudioBridge.FLAG_S24, OutputFormat.maskBit(PcmSampleFormat.S24))
        assertEquals(NativeAudioBridge.FLAG_F32, OutputFormat.maskBit(PcmSampleFormat.F32))
    }

    @Test
    fun `device rates are exact for hardware and continuous for plugins`() {
        fun device(direct: Boolean, rates: IntArray, min: Int = 8000, max: Int = 192000) = NativeAudioDevice(
            "x", "x", 0, FakeAudioOutputBridge.ALL_FORMATS or (if (direct) NativeAudioBridge.FLAG_DIRECT else 0), min, max, 1, 2, rates
        )
        val usb = device(direct = true, rates = intArrayOf(48000), min = 48000, max = 48000)
        assertEquals(false, usb.supportsRate(44100))
        assertEquals(48000, usb.nearestRate(44100))
        assertEquals(true, usb.nearestRate(384000) == 48000)
        val hda = device(direct = true, rates = intArrayOf(44100, 48000, 96000, 192000))
        assertEquals(true, hda.supportsRate(96000))
        assertEquals(96000, hda.nearestRate(88200))
        assertEquals(44100, hda.nearestRate(32000))
        val server = device(direct = false, rates = IntArray(0))
        assertEquals(true, server.supportsRate(44100))
        assertEquals(44100, server.nearestRate(44100))
    }

    @Test
    fun `float policy gives lossy sources an integer format where the device has no float`() {
        val s16Only = NativeAudioBridge.FLAG_S16
        val integers = NativeAudioBridge.FLAG_S16 or NativeAudioBridge.FLAG_S32
        // декодер отдал бы float, но устройство принимает только целые: поток будет целочисленным
        assertEquals(PcmSampleFormat.S16, OutputFormat.resolve(PcmSampleFormat.F32, OutputFormat.FLOAT, s16Only))
        assertEquals(PcmSampleFormat.S32, OutputFormat.resolve(PcmSampleFormat.F32, OutputFormat.FLOAT, integers))
        assertEquals(PcmSampleFormat.S16, OutputFormat.resolve(PcmSampleFormat.S32, OutputFormat.FLOAT, s16Only))
        // с float всё идёт в float, а при неизвестных возможностях источник не преобразуется
        assertEquals(PcmSampleFormat.F32, OutputFormat.resolve(PcmSampleFormat.F32, OutputFormat.FLOAT, FakeAudioOutputBridge.ALL_FORMATS))
        assertEquals(PcmSampleFormat.F32, OutputFormat.resolve(PcmSampleFormat.F32, OutputFormat.FLOAT, 0))
        assertEquals(PcmSampleFormat.S16, OutputFormat.resolve(PcmSampleFormat.S16, OutputFormat.FLOAT, 0))
    }
}
