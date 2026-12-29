package com.myplayer.app.audio

import com.myplayer.app.PlayerTransport
import com.myplayer.app.PcmChunks
import com.myplayer.app.StudioDspConfig
import com.myplayer.app.TransportItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Профиль тракта: политика формата, частота железа, смена устройства и откат на запасное. */
class OutputProfileTest {
    companion object {
        private const val ALL = FakeAudioOutputBridge.ALL_FORMATS
        private const val HARDWARE = ALL or NativeAudioBridge.FLAG_DIRECT

        private fun device(
            id: String,
            flags: Int = HARDWARE,
            kind: Int = NativeAudioBridge.KIND_USB_DAC,
            minRate: Int = 44100,
            maxRate: Int = 192000,
            rates: IntArray = IntArray(0)
        ) = NativeAudioDevice(id, id, kind, flags, minRate, maxRate, 1, 2, rates)

        private fun maskOf(device: NativeAudioDevice): Int =
            (if (device.supportsS16) NativeAudioBridge.FLAG_S16 else 0) or
                (if (device.supportsS24) NativeAudioBridge.FLAG_S24 else 0) or
                (if (device.supportsS32) NativeAudioBridge.FLAG_S32 else 0) or
                (if (device.supportsFloat32) NativeAudioBridge.FLAG_F32 else 0)

        private fun profile(
            device: NativeAudioDevice,
            policy: Int,
            direct: Boolean = false,
            fallback: String = "",
            seamless: Boolean = true,
            bypass: Boolean = false
        ) = OutputProfile(device.id, direct, fallback, 10, 40, policy, maskOf(device), device, seamless, bypass)

        private val system = NativeAudioDevice(
            "default", "Системный вывод", 0, ALL or NativeAudioBridge.FLAG_DEFAULT, 8000, 384000, 1, 8
        )
    }

    private fun play(harness: PlayerTestHarness, vararg items: TransportItem) {
        harness.player.setMediaItems(items.toList(), 0, 0L)
        harness.player.prepare()
        harness.player.play()
        assertTrue(awaitPlayer { harness.player.playbackState == PlayerTransport.STATE_READY }, "не готов")
        // READY приходит раньше, чем микшер откроет поток и примет первые кадры
        assertTrue(awaitPlayer { harness.bridge.writtenFrames() > 0L }, "поток не открылся")
    }

    @Test
    fun `float policy feeds integer sources as float`() {
        val harness = PlayerTestHarness(devices = listOf(system), profile = profile(system, OutputFormat.FLOAT))
        try {
            play(harness, harness.addFile("s16", "tone_s16.wav"))
            assertEquals(PcmSampleFormat.F32, harness.bridge.lastFormat)
        } finally {
            harness.release()
        }
    }

    @Test
    fun `integer policy keeps the source bit depth and passes samples untouched`() {
        val harness = PlayerTestHarness(devices = listOf(system), profile = profile(system, OutputFormat.INTEGER))
        try {
            val track = harness.addFile("s16", "tone_s16.wav")
            val source = harness.library.getValue("mem://s16")
            play(harness, track)
            assertEquals(PcmSampleFormat.S16, harness.bridge.lastFormat)
            // данные WAV начинаются не сразу за fmt-чанком (в файле есть LIST): позиция берётся из заголовка
            var dataOffset = 12
            while (source.size - dataOffset >= 8) {
                val chunkSize = PcmBytes.readInt32LE(source, dataOffset + 4)
                if (source[dataOffset].toInt() == 'd'.code && source[dataOffset + 1].toInt() == 'a'.code &&
                    source[dataOffset + 2].toInt() == 't'.code && source[dataOffset + 3].toInt() == 'a'.code
                ) {
                    dataOffset += 8
                    break
                }
                dataOffset += 8 + chunkSize + (chunkSize and 1)
            }
            // файл стереофонический: кадр — 4 байта, берётся первый канал
            fun expected(frame: Int) = PcmChunks.readShortLE(source, dataOffset + frame * 4) / 32768.0
            // READY приходит раньше, чем устройство примет первые секунды
            assertTrue(awaitPlayer { harness.bridge.writtenFrames() > 4100L }, "звук не пошёл")
            // нарастание старта: 3 мс от нуля до единицы, без перелёта
            assertEquals(0.0, harness.bridge.captured(0L), "кадр 0")
            val ramp = 44100 * 3 / 1000
            for (frame in 1 until ramp) {
                val expectedSample = Math.round(expected(frame) * 32768.0 * frame / ramp)
                val capturedSample = Math.round(harness.bridge.captured(frame.toLong()) * 32768.0)
                assertTrue(kotlin.math.abs(expectedSample - capturedSample) <= 1, "нарастание, кадр $frame: $capturedSample против $expectedSample")
            }
            // bit-perfect: после нарастания захваченные кадры совпадают с отсчётами файла бит в бит
            for (frame in ramp until 4000 step 7) {
                assertEquals(expected(frame), harness.bridge.captured(frame.toLong()), "кадр $frame")
            }
            var peak = 0.0
            for (frame in 0L until 88200L) peak = maxOf(peak, kotlin.math.abs(harness.bridge.captured(frame)))
            assertEquals(2896 / 32768.0, peak, "амплитуда не должна превышать источник")
            assertTrue(awaitPlayer { harness.player.playbackState == PlayerTransport.STATE_ENDED }, "не дошёл до конца")
        } finally {
            harness.release()
        }
    }

    @Test
    fun `integer policy gives 24-bit sources a 32-bit container`() {
        val harness = PlayerTestHarness(devices = listOf(system), profile = profile(system, OutputFormat.INTEGER))
        try {
            play(harness, harness.addFile("s24", "tone_s24.wav"))
            assertEquals(PcmSampleFormat.S32, harness.bridge.lastFormat)
        } finally {
            harness.release()
        }
    }

    @Test
    fun `float policy falls back to the best format the device accepts`() {
        val sixteenOnly = NativeAudioDevice(
            "old", "Только 16 бит", 0, NativeAudioBridge.FLAG_S16 or NativeAudioBridge.FLAG_DEFAULT, 44100, 48000, 2, 2
        )
        val harness = PlayerTestHarness(devices = listOf(sixteenOnly), profile = profile(sixteenOnly, OutputFormat.FLOAT))
        try {
            play(harness, harness.addFile("s24", "tone_s24.wav"))
            assertEquals(PcmSampleFormat.S16, harness.bridge.lastFormat)
        } finally {
            harness.release()
        }
    }

    @Test
    fun `hardware without the source rate gets a resampled direct stream`() {
        val usb = device("hw:CARD=USB,DEV=0", minRate = 48000, maxRate = 48000, rates = intArrayOf(48000))
        val harness = PlayerTestHarness(devices = listOf(system, usb), profile = profile(usb, OutputFormat.INTEGER, direct = true))
        try {
            play(harness, harness.addFile("s16", "tone_s16.wav"))
            assertEquals(48000, harness.bridge.openedRate)
            assertTrue(harness.bridge.lastDirect)
            assertEquals(PcmSampleFormat.S16, harness.bridge.lastFormat)
            assertTrue(awaitPlayer { harness.player.playbackState == PlayerTransport.STATE_ENDED }, "не дошёл до конца" )
        } finally {
            harness.release()
        }
    }

    @Test
    fun `profile change switches the device while playback continues`() {
        val usb = device("hw:CARD=X,DEV=0")
        val harness = PlayerTestHarness(devices = listOf(system, usb), profile = profile(system, OutputFormat.FLOAT))
        try {
            play(harness, harness.add("long", 20))
            val opened = java.util.concurrent.CopyOnWriteArrayList<AudioOutputLine.StreamInfo>()
            harness.player.addStreamListener(object : AudioOutputLine.Listener {
                override fun onSourceExhausted(source: DeckVoice, successor: DeckVoice?) {}
                override fun onOutputFailed(message: String) {}
                override fun onStreamOpened(stream: AudioOutputLine.StreamInfo) {
                    opened += stream
                }
            })
            val before = harness.bridge.openCount
            harness.player.applyProfile(profile(usb, OutputFormat.FLOAT, direct = true, fallback = system.id))
            assertTrue(awaitPlayer { harness.bridge.lastDeviceId == usb.id && harness.bridge.openCount > before }, "устройство не переключилось")
            assertTrue(harness.bridge.lastDirect)
            assertTrue(harness.player.isPlaying, "после переключения не играет")
            assertTrue(awaitPlayer { harness.player.currentPosition > 500L }, "позиция не идёт")
            assertTrue(opened.any { it.deviceId == usb.id && it.direct })
            assertEquals(44100, opened.last { it.deviceId == usb.id }.sampleRate)
            assertEquals(441, opened.last { it.deviceId == usb.id }.periodFrames)
            assertEquals(1764, opened.last { it.deviceId == usb.id }.bufferFrames)
        } finally {
            harness.release()
        }
    }

    @Test
    fun `an unavailable device falls back to the system output`() {
        val usb = device("hw:CARD=X,DEV=0")
        val harness = PlayerTestHarness(devices = listOf(system, usb), profile = profile(usb, OutputFormat.FLOAT, direct = true, fallback = system.id))
        try {
            harness.bridge.failFor = usb.id
            val degraded = java.util.concurrent.CopyOnWriteArrayList<String>()
            harness.player.addStreamListener(object : AudioOutputLine.Listener {
                override fun onSourceExhausted(source: DeckVoice, successor: DeckVoice?) {}
                override fun onOutputFailed(message: String) {}
                override fun onOutputDegraded(message: String) {
                    degraded += message
                }
            })
            play(harness, harness.add("long", 20))
            assertEquals(system.id, harness.bridge.lastDeviceId)
            assertFalse(harness.bridge.lastDirect)
            assertTrue(awaitPlayer { harness.bridge.writtenFrames() > 4410L }, "звук не пошёл через запасное устройство")
            // откат сообщается один раз, а не на каждом периоде
            Thread.sleep(60)
            assertEquals(1, degraded.size)
            assertTrue(harness.bridge.openCount <= 2, "поток переоткрывается: ${harness.bridge.openCount}")
            assertTrue(harness.player.isPlaying)
            assertTrue(harness.recorder.errors.isEmpty())
        } finally {
            harness.release()
        }
    }

    @Test
    fun `seamless seek is off when the profile disables it`() {
        val harness = PlayerTestHarness(devices = listOf(system), profile = profile(system, OutputFormat.FLOAT, seamless = false))
        try {
            play(harness, harness.add("long", 20))
            assertTrue(awaitPlayer { harness.player.currentPosition >= 3000L }, "позиция ${harness.player.currentPosition}")
            val mark = harness.recorder.states.size
            harness.player.seekTo(1500L)
            // место в буфере, но профиль запрещает две деки: обычная загрузка
            assertTrue(awaitPlayer { harness.recorder.discontinuities.any { kotlin.math.abs(it.second - 1500L) < 5L } }, "переход не состоялся")
            assertTrue(harness.recorder.statesAfter(mark).contains(PlayerTransport.STATE_BUFFERING), "загрузки не было")
        } finally {
            harness.release()
        }
    }

    @Test
    fun `bit-perfect profile bypasses the dsp even with an active equalizer`() {
        val harness = PlayerTestHarness(devices = listOf(system), profile = profile(system, OutputFormat.INTEGER, bypass = true))
        try {
            DspBus.update(StudioDspConfig(enabled = true, preampDb = 3f))
            assertTrue(DspBus.bypassed)
            assertFalse(DspBus.active)
            harness.player.applyProfile(profile(system, OutputFormat.FLOAT, bypass = false))
            assertFalse(DspBus.bypassed)
            assertTrue(DspBus.active)
        } finally {
            DspBus.update(StudioDspConfig())
            DspBus.bypassed = false
            harness.release()
        }
    }

    /** Слушатель, собирающий сведения об открытых потоках и сообщениях об откате. */
    private class StreamLog : AudioOutputLine.Listener {
        val opened = java.util.concurrent.CopyOnWriteArrayList<AudioOutputLine.StreamInfo>()
        val degraded = java.util.concurrent.CopyOnWriteArrayList<String>()

        override fun onSourceExhausted(source: DeckVoice, successor: DeckVoice?) {}

        override fun onOutputFailed(message: String) {}

        override fun onStreamOpened(stream: AudioOutputLine.StreamInfo) {
            opened += stream
        }

        override fun onOutputDegraded(message: String) {
            degraded += message
        }
    }

    @Test
    fun `changing only the sample format keeps the voice running`() {
        val harness = PlayerTestHarness(devices = listOf(system), profile = profile(system, OutputFormat.FLOAT))
        try {
            val source = chirpWav(20, PlayerTestHarness.RATE)
            harness.library["mem://long"] = source
            play(harness, TransportItem(mediaId = "long", uri = android.net.Uri.parse("mem://long"), title = "long"))
            assertTrue(awaitPlayer { harness.player.currentPosition >= 3000L }, "позиция ${harness.player.currentPosition}")
            assertEquals(PcmSampleFormat.F32, harness.bridge.lastFormat)
            fun expected(frame: Int) = PcmChunks.readShortLE(source, 44 + frame * 2) / 32768.0
            val mark = harness.recorder.states.size
            val seams = harness.recorder.discontinuities.size
            harness.player.applyProfile(profile(system, OutputFormat.INTEGER))
            assertTrue(
                awaitPlayer { harness.bridge.lastFormat == PcmSampleFormat.S16 && harness.bridge.writtenFrames() > 4000L },
                "поток не перешёл на целые отсчёты: ${harness.bridge.lastFormat}"
            )
            // звук не прерывался: без загрузки, смены элемента и скачка позиции
            assertTrue(harness.player.isPlaying, "после смены формата не играет")
            assertFalse(harness.recorder.statesAfter(mark).any { it == PlayerTransport.STATE_BUFFERING || it == PlayerTransport.STATE_IDLE })
            assertEquals(seams, harness.recorder.discontinuities.size)
            // новый поток продолжает тот же сигнал бит в бит с кадра, на котором закрылся прежний.
            // Считчик прежнего потока нельзя прочитать заранее: пока идёт проверка, поток дописывает
            val submitted = harness.bridge.closedFrames
            assertTrue(submitted > 0L, "прежний поток не был закрыт")
            var start = -1
            for (candidate in (submitted - 441).toInt() until (submitted + 441).toInt()) {
                if ((0 until 400).all { harness.bridge.captured(it.toLong()) == expected(candidate + it) }) {
                    start = candidate
                    break
                }
            }
            assertTrue(start >= 0, "продолжение сигнала не найдено около кадра $submitted")
            assertEquals(submitted, start.toLong(), "разрыв: продолжение с кадра $start после $submitted")
            for (frame in 0 until 3000 step 3) {
                assertEquals(expected(start + frame), harness.bridge.captured(frame.toLong()), "кадр $frame")
            }
        } finally {
            harness.release()
        }
    }

    @Test
    fun `the track prepared for the seam takes the new format too`() {
        val harness = PlayerTestHarness(devices = listOf(system), profile = profile(system, OutputFormat.FLOAT))
        try {
            // первый трек короткий: он читается до конца сразу, и сосед готовится с самого начала
            harness.player.setMediaItems(listOf(harness.add("a", 4), harness.add("b", 6)), 0, 0L)
            harness.player.prepare()
            harness.player.play()
            assertTrue(awaitPlayer { harness.player.voiceCount >= 2 }, "следующий трек не подготовлен")
            harness.player.applyProfile(profile(system, OutputFormat.INTEGER))
            assertTrue(awaitPlayer { harness.bridge.lastFormat == PcmSampleFormat.S16 }, "поток не перешёл на целые отсчёты")
            val opens = harness.bridge.openCount
            val mark = harness.recorder.states.size
            assertTrue(awaitPlayer { harness.recorder.transitions.any { it.first == "b" } }, "не дошёл до второго трека")
            // стык остался бесшовным: тот же поток, без переоткрытия и загрузки
            assertEquals(opens, harness.bridge.openCount)
            assertEquals(PcmSampleFormat.S16, harness.bridge.lastFormat)
            assertFalse(harness.recorder.statesAfter(mark).contains(PlayerTransport.STATE_BUFFERING), "на стыке была загрузка")
            assertTrue(awaitPlayer { harness.player.playbackState == PlayerTransport.STATE_ENDED }, "не дошёл до конца")
        } finally {
            harness.release()
        }
    }

    @Test
    fun `a dac without the source rate gets the playing track reloaded on the spot`() {
        val usb = device("hw:CARD=USB,DEV=0", minRate = 48000, maxRate = 48000, rates = intArrayOf(48000))
        val harness = PlayerTestHarness(devices = listOf(system, usb), profile = profile(system, OutputFormat.FLOAT))
        try {
            harness.player.setMediaItems(listOf(harness.add("hi", 4, rate = 96_000), harness.add("lo", 10)), 0, 0L)
            harness.player.prepare()
            harness.player.play()
            assertTrue(awaitPlayer { harness.player.currentPosition >= 1000L }, "позиция ${harness.player.currentPosition}")
            assertEquals(96_000, harness.bridge.openedRate)
            assertTrue(awaitPlayer { harness.player.voiceCount >= 2 }, "следующий трек не подготовлен")
            val log = StreamLog()
            harness.player.addStreamListener(log)
            val mark = harness.recorder.states.size
            val before = harness.player.currentPosition
            val opensBefore = harness.opens.get()
            harness.player.applyProfile(profile(usb, OutputFormat.INTEGER, direct = true, fallback = system.id, bypass = true))
            assertTrue(
                awaitPlayer { harness.player.isPlaying && harness.bridge.lastDeviceId == usb.id },
                "ЦАП не открылся: ${harness.bridge.lastDeviceId}"
            )
            val resumed = harness.player.currentPosition
            assertTrue(resumed in before..(before + 1500L), "позиция $resumed после $before: трек начался заново или убежал")
            // короткая загрузка на месте, как у обычной перемотки, но без смены трека
            assertTrue(harness.recorder.statesAfter(mark).contains(PlayerTransport.STATE_BUFFERING), "загрузки не было")
            assertEquals(1, harness.recorder.transitions.count { it.first == "hi" }, "перезагрузка выдана за смену трека")
            assertTrue(
                harness.recorder.discontinuities.any {
                    it.third == PlayerTransport.DISCONTINUITY_REASON_INTERNAL && kotlin.math.abs(it.second - before) < 300L
                },
                "${harness.recorder.discontinuities}"
            )
            assertTrue(awaitPlayer { harness.recorder.transitions.any { it.first == "lo" } }, "не дошёл до второго трека")
            assertTrue(awaitPlayer { harness.player.playbackState == PlayerTransport.STATE_ENDED }, "не дошёл до конца")
            // всё после смены режима идёт на ЦАП напрямую в его единственной частоте: и перезагруженный
            // текущий трек, и сосед, который был подготовлен ещё по прежнему профилю
            assertTrue(log.opened.isNotEmpty())
            for (stream in log.opened) {
                assertEquals(usb.id, stream.deviceId)
                assertTrue(stream.direct)
                assertEquals(48000, stream.sampleRate)
                assertEquals(PcmSampleFormat.S16, stream.format)
            }
            assertTrue(log.degraded.isEmpty(), "${log.degraded}")
            assertTrue(harness.recorder.errors.isEmpty())
            // и перезагруженный трек, и заново подготовленный сосед читаются уже открытыми декодерами
            assertEquals(opensBefore, harness.opens.get(), "источники открылись заново")
        } finally {
            DspBus.bypassed = false
            harness.release()
        }
    }

    @Test
    fun `a load that began under the previous profile is restarted for the new one`() {
        val usb = device("hw:CARD=USB,DEV=0", minRate = 48000, maxRate = 48000, rates = intArrayOf(48000))
        val harness = PlayerTestHarness(devices = listOf(system, usb), profile = profile(system, OutputFormat.FLOAT))
        try {
            harness.player.setMediaItems(listOf(harness.add("a", 6)), 0, 0L)
            harness.player.prepare()
            harness.player.play()
            // режим сменился, пока дека ещё открывалась по прежнему профилю
            harness.player.applyProfile(profile(usb, OutputFormat.INTEGER, direct = true, fallback = system.id))
            assertTrue(
                awaitPlayer { harness.player.isPlaying && harness.bridge.lastDeviceId == usb.id },
                "ЦАП не открылся: ${harness.bridge.lastDeviceId}"
            )
            assertTrue(harness.bridge.lastDirect)
            assertEquals(48000, harness.bridge.openedRate)
            assertEquals(PcmSampleFormat.S16, harness.bridge.lastFormat)
            assertTrue(awaitPlayer { harness.player.playbackState == PlayerTransport.STATE_ENDED }, "не дошёл до конца")
            assertTrue(harness.recorder.errors.isEmpty())
        } finally {
            harness.release()
        }
    }
}
