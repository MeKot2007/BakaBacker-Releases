package com.myplayer.app.audio

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import com.myplayer.app.DacConnectionKind
import com.myplayer.app.HiFiDriverMode
import com.myplayer.app.HiFiEngineStateStore
import com.myplayer.app.PlayerTransport
import com.myplayer.app.TransportItem
import com.myplayer.app.compat.AndroidCompatEnv
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Hi-Fi движок на поддельном мосту: режимы, устройства, закрепление, горячее подключение. */
class HifiEngineTest {
    private companion object {
        const val ALL = FakeAudioOutputBridge.ALL_FORMATS
        val system = NativeAudioDevice("default", "Системный вывод", 0, ALL or NativeAudioBridge.FLAG_DEFAULT, 8000, 384000, 1, 8)
        val usb = NativeAudioDevice(
            "hw:CARD=USB,DEV=0", "USB-ЦАП", NativeAudioBridge.KIND_USB_DAC, ALL or NativeAudioBridge.FLAG_DIRECT,
            48000, 48000, 2, 2, intArrayOf(48000)
        )
        var counter = 0
    }

    private val engines = ArrayList<HifiEngine>()
    private val players = ArrayList<SeamlessDualDeckPlayer>()
    private val harnesses = ArrayList<PlayerTestHarness>()

    @BeforeTest
    fun redirectDataDir() {
        // настройки движка пишутся во временный каталог, а не в данные приложения
        AndroidCompatEnv.init(dataDir = Files.createTempDirectory("baka-hifi-test").toFile())
    }

    @AfterTest
    fun tearDown() {
        for (player in players) player.release()
        for (harness in harnesses) harness.release()
        for (engine in engines.reversed()) engine.release()
        DspBus.bypassed = false
    }

    private fun prefs(): SharedPreferences =
        Context().getSharedPreferences("hifi-test-${counter++}", Context.MODE_PRIVATE)

    private fun engine(vararg devices: NativeAudioDevice, preferences: SharedPreferences = prefs()): Pair<HifiEngine, FakeAudioOutputBridge> {
        val bridge = FakeAudioOutputBridge(deviceList = devices.toList())
        val engine = HifiEngine(bridge, preferences, pollDevices = false)
        engine.start()
        engines += engine
        return engine to bridge
    }

    private fun playOn(engine: HifiEngine, seconds: Int = 4): TestRecorder {
        val harness = PlayerTestHarness()
        harnesses += harness
        val track = harness.add("a", seconds)
        val player = engine.createPlayer({ uri -> FileLikeMemoryInput(harness.library[uri.toString()] ?: throw IOException("$uri")) })
        player.addListener(harness.recorder)
        players += player
        player.setMediaItems(listOf(track), 0, 0L)
        player.prepare()
        player.play()
        assertTrue(awaitPlayer { player.playbackState == PlayerTransport.STATE_READY }, "не готов")
        return harness.recorder
    }

    @Test
    fun `auto mode targets the system output with a float stream`() {
        val (engine, _) = engine(system, usb)
        val profile = engine.profileFor(primary = true)
        assertEquals(system.id, profile.deviceId)
        assertFalse(profile.direct)
        assertEquals(OutputFormat.FLOAT, profile.formatPolicy)
        assertTrue(profile.seamlessSeek)
        assertFalse(profile.dspBypass)
        assertEquals("", profile.fallbackDeviceId)
        val devices = engine.connectedDevices()
        assertEquals(2, devices.size)
        // USB-ЦАП стоит первым: общий UI сортирует по типу подключения
        assertEquals(DacConnectionKind.USB_DAC, devices[0].kind)
        assertTrue(devices[0].supportsBitPerfectMixer)
        assertFalse(devices[1].supportsBitPerfectMixer)
        val state = HiFiEngineStateStore.state.value
        assertEquals(HiFiDriverMode.AUTO_HIRES_DSP, state.driverMode)
        assertEquals("Системный вывод", state.activeDevice?.name)
    }

    @Test
    fun `bit-perfect opens the usb dac directly with integer output and no dsp`() {
        val (engine, bridge) = engine(system, usb)
        engine.selectDriverMode(HiFiDriverMode.BIT_PERFECT_DAC)
        val profile = engine.profileFor(primary = true)
        assertEquals(usb.id, profile.deviceId)
        assertTrue(profile.direct)
        assertEquals(OutputFormat.INTEGER, profile.formatPolicy)
        assertTrue(profile.dspBypass)
        assertEquals(system.id, profile.fallbackDeviceId)

        playOn(engine)
        assertTrue(awaitPlayer { bridge.lastDeviceId == usb.id }, "ЦАП не открылся: ${bridge.lastDeviceId}")
        assertTrue(bridge.lastDirect)
        assertEquals(PcmSampleFormat.S16, bridge.lastFormat)
        // ЦАП умеет только 48 кГц: движок сам пересэмплирует 44.1 → 48
        assertEquals(48000, bridge.openedRate)
        val state = HiFiEngineStateStore.state.value
        assertTrue(state.hardwareBitPerfectEngaged)
        assertEquals(48000, state.activeStreamSampleRateHz)
        assertEquals("16-bit Linear PCM", state.activeStreamEncoding)
        assertEquals(40, state.activeBufferMs)
        assertTrue(DspBus.bypassed)
        assertEquals(HiFiDriverMode.BIT_PERFECT_DAC, state.driverMode)
    }

    @Test
    fun `a pinned device survives a restart and is used without direct mode in auto`() {
        val shared = prefs()
        val (first, _) = engine(system, usb, preferences = shared)
        val usbId = first.connectedDevices().first { it.name == "USB-ЦАП" }.id
        first.selectPinnedDevice(usbId)
        val (second, _) = engine(system, usb, preferences = shared)
        assertEquals(usbId, second.pinnedDeviceId)
        assertEquals(usb.id, second.targetDevice()?.id)
        val profile = second.profileFor(primary = true)
        assertEquals(usb.id, profile.deviceId)
        assertFalse(profile.direct, "в автоматическом режиме закреплённое железо не открывается напрямую")
    }

    @Test
    fun `unplugging the dac moves playback to the system output`() {
        val (engine, bridge) = engine(system, usb)
        engine.selectDriverMode(HiFiDriverMode.BIT_PERFECT_DAC)
        val recorder = playOn(engine, seconds = 20)
        assertTrue(awaitPlayer { bridge.lastDeviceId == usb.id }, "ЦАП не открылся: ${bridge.lastDeviceId}")
        assertTrue(HiFiEngineStateStore.state.value.hardwareBitPerfectEngaged)

        bridge.deviceList = listOf(system)
        engine.pollDeviceChanges()
        assertTrue(awaitPlayer { bridge.lastDeviceId == system.id }, "звук не перешёл на системный вывод")
        assertFalse(HiFiEngineStateStore.state.value.hardwareBitPerfectEngaged)
        assertTrue(recorder.errors.isEmpty())
        assertTrue(awaitPlayer { players.last().isPlaying }, "после извлечения ЦАП не играет")
        assertEquals(null, engine.targetDevice()?.takeIf { it.id == usb.id })
    }

    @Test
    fun `secondary players stay on the system output and buffers follow the mode`() {
        val (engine, bridge) = engine(system, usb)
        assertEquals(5 to 10, HifiEngine.buffersFor(HiFiDriverMode.LOW_LATENCY_DIRECT))
        assertEquals(20 to 80, HifiEngine.buffersFor(HiFiDriverMode.HARDWARE_OFFLOAD))

        engine.selectDriverMode(HiFiDriverMode.LOW_LATENCY_DIRECT)
        val secondary = engine.profileFor(primary = false)
        assertEquals(system.id, secondary.deviceId)
        assertFalse(secondary.direct)
        playOn(engine)
        // основной плеер идёт на ЦАП (у него только 48 кГц): 5 и 10 мс на этой частоте
        assertTrue(awaitPlayer { bridge.lastDeviceId == usb.id }, "ЦАП не открылся")
        assertEquals(240, bridge.lastPeriodFrames)
        assertEquals(480, bridge.lastBufferFrames)

        engine.selectDriverMode(HiFiDriverMode.HARDWARE_OFFLOAD)
        val offload = engine.profileFor(primary = true)
        assertFalse(offload.seamlessSeek, "offload не даёт двух дек, как на Android")
        assertEquals(OutputFormat.INTEGER, offload.formatPolicy)
        assertEquals("16-bit Linear PCM", HifiEngine.encodingLabel(PcmSampleFormat.S16))
    }

    @Test
    fun `kind mapping feeds the shared hifi model`() {
        val (engine, _) = engine(system, usb)
        assertEquals(DacConnectionKind.USB_DAC, engine.kindOf(usb))
        assertEquals(DacConnectionKind.INTERNAL_SPEAKER, engine.kindOf(system))
        val hdmi = NativeAudioDevice("hdmi:CARD=X,DEV=3", "HDMI", NativeAudioBridge.KIND_DIGITAL, NativeAudioBridge.FLAG_DIRECT, 32000, 192000, 2, 8)
        assertEquals(DacConnectionKind.DIGITAL_HDMI, engine.kindOf(hdmi))
        assertEquals("32-bit IEEE Float", HifiEngine.encodingLabel(PcmSampleFormat.F32))
        assertEquals(DesktopAudioEngine.stableId(usb.id), DesktopAudioEngine.stableId(usb.id))
    }

    @Test
    fun `switching the driver mode during playback retunes the sounding track`() {
        val (engine, bridge) = engine(system, usb)
        val recorder = playOn(engine, seconds = 20)
        val player = players.last()
        // READY приходит раньше, чем микшер откроет поток
        assertTrue(awaitPlayer { bridge.lastFormat == PcmSampleFormat.F32 && bridge.openedRate == 44100 }, "поток авто-режима: ${bridge.lastFormat} ${bridge.openedRate}")
        assertTrue(awaitPlayer { player.currentPosition >= 2000L }, "позиция ${player.currentPosition}")

        engine.selectDriverMode(HiFiDriverMode.BIT_PERFECT_DAC)
        // ЦАП умеет только 48 кГц: текущий трек перезагружается на своём месте и идёт напрямую
        assertTrue(
            awaitPlayer {
                player.isPlaying && bridge.lastDeviceId == usb.id && bridge.lastDirect &&
                    bridge.openedRate == 48000 && bridge.lastFormat == PcmSampleFormat.S16
            },
            "ЦАП не открылся: ${bridge.lastDeviceId} ${bridge.openedRate}/${bridge.lastFormat}"
        )
        assertTrue(awaitPlayer { HiFiEngineStateStore.state.value.activeDevice?.name == "USB-ЦАП" }, "индикатор не пришёл на ЦАП")
        val state = HiFiEngineStateStore.state.value
        assertTrue(state.hardwareBitPerfectEngaged)
        assertEquals(48000, state.activeStreamSampleRateHz)
        val position = player.currentPosition
        assertTrue(position in 2000L..8000L, "позиция $position: трек начался заново или убежал")
        // смена тракта — не смена трека
        assertEquals(1, recorder.transitions.count { it.first == "a" })

        engine.selectDriverMode(HiFiDriverMode.AUTO_HIRES_DSP)
        // прежний поток был сведён под ЦАП: в автоматическом режиме трек возвращается к родным 44.1 кГц
        assertTrue(
            awaitPlayer { bridge.lastDeviceId == system.id && !bridge.lastDirect && bridge.openedRate == 44100 },
            "не вернулся системный выход: ${bridge.lastDeviceId} ${bridge.openedRate}"
        )
        assertTrue(awaitPlayer { HiFiEngineStateStore.state.value.activeDevice?.name == "Системный вывод" }, "индикатор не вернулся на системный выход")
        val back = HiFiEngineStateStore.state.value
        assertEquals(HiFiDriverMode.AUTO_HIRES_DSP, back.driverMode)
        assertEquals("Системный вывод", back.activeDevice?.name)
        assertFalse(back.hardwareBitPerfectEngaged)
        assertTrue(recorder.errors.isEmpty())
    }

    @Test
    fun `the indicator shows the device the stream really goes to`() {
        val (engine, bridge) = engine(system, usb)
        engine.selectDriverMode(HiFiDriverMode.BIT_PERFECT_DAC)
        // ЦАП выглядит свободным, но открыть его нельзя (его держит другой процесс)
        bridge.failFor = usb.id
        playOn(engine)
        assertTrue(awaitPlayer { bridge.lastDeviceId == system.id }, "звук не пошёл через запасное устройство")
        assertEquals(usb.id, engine.targetDevice()?.id)
        assertTrue(awaitPlayer { HiFiEngineStateStore.state.value.activeDevice?.name == "Системный вывод" }, "индикатор не ушёл на запасное устройство")
        val state = HiFiEngineStateStore.state.value
        assertFalse(state.hardwareBitPerfectEngaged)

        // ЦАП освободился: повторное применение режима возвращает звук на него, индикатор следует
        bridge.failFor = null
        engine.selectDriverMode(HiFiDriverMode.BIT_PERFECT_DAC)
        assertTrue(awaitPlayer { bridge.lastDeviceId == usb.id && bridge.lastDirect }, "ЦАП не открылся: ${bridge.lastDeviceId}")
        assertTrue(awaitPlayer { HiFiEngineStateStore.state.value.activeDevice?.name == "USB-ЦАП" }, "индикатор не вернулся на ЦАП")
        assertTrue(HiFiEngineStateStore.state.value.hardwareBitPerfectEngaged)
    }

    /** USB-ЦАП вроде ME6S: только 16 бит и только 48 кГц — прямым потоком примет лишь целые отсчёты. */
    private val me6s = NativeAudioDevice(
        "hw:CARD=ME6S,DEV=0", "ME6S • USB Audio", NativeAudioBridge.KIND_USB_DAC,
        NativeAudioBridge.FLAG_S16 or NativeAudioBridge.FLAG_DIRECT, 48000, 48000, 2, 2, intArrayOf(48000)
    )

    private fun playFileOn(engine: HifiEngine, name: String): TestRecorder {
        val harness = PlayerTestHarness()
        harnesses += harness
        val track = harness.addFile("lossy", name)
        val player = engine.createPlayer({ uri -> FileLikeMemoryInput(harness.library[uri.toString()] ?: throw IOException("$uri")) })
        player.addListener(harness.recorder)
        players += player
        player.setMediaItems(listOf(track), 0, 0L)
        player.prepare()
        player.play()
        assertTrue(awaitPlayer { player.playbackState == PlayerTransport.STATE_READY }, "не готов")
        return harness.recorder
    }

    @Test
    fun `low latency keeps a lossy track on a dac that has no float`() {
        val (engine, bridge) = engine(system, me6s)
        engine.selectDriverMode(HiFiDriverMode.BIT_PERFECT_DAC)
        val recorder = playFileOn(engine, "tone_cbr.mp3")
        assertTrue(awaitPlayer { bridge.lastDeviceId == me6s.id && bridge.lastDirect }, "ЦАП не открылся: ${bridge.lastDeviceId}")
        assertEquals(PcmSampleFormat.S16, bridge.lastFormat)

        engine.selectDriverMode(HiFiDriverMode.LOW_LATENCY_DIRECT)
        // float-политика не заставляет железо принимать float: lossy-трек остаётся на ЦАП целыми отсчётами
        assertTrue(
            awaitPlayer { bridge.lastDeviceId == me6s.id && bridge.lastDirect && bridge.lastPeriodFrames == 240 },
            "поток ушёл с ЦАП: ${bridge.lastDeviceId} ${bridge.lastFormat}/${bridge.lastPeriodFrames}"
        )
        assertEquals(48000, bridge.openedRate)
        assertEquals(PcmSampleFormat.S16, bridge.lastFormat)
        assertEquals(480, bridge.lastBufferFrames)
        assertFalse(HiFiEngineStateStore.state.value.hardwareBitPerfectEngaged)
        assertEquals("ME6S • USB Audio", HiFiEngineStateStore.state.value.activeDevice?.name)
        assertTrue(recorder.errors.isEmpty())
    }

    @Test
    fun `polling does not mistake the dac held by the engine for a busy one`() {
        val (engine, bridge) = engine(system, usb)
        engine.selectDriverMode(HiFiDriverMode.BIT_PERFECT_DAC)
        playOn(engine, seconds = 20)
        assertTrue(awaitPlayer { bridge.lastDeviceId == usb.id && bridge.lastDirect }, "ЦАП не открылся: ${bridge.lastDeviceId}")
        val opens = bridge.openCount
        assertTrue(awaitPlayer { HiFiEngineStateStore.state.value.hardwareBitPerfectEngaged }, "bit-perfect не зафиксирован")

        // железо открыто движком эксклюзивно: проба перечисления отвечает «занято» — это не чужой процесс
        assertTrue(bridge.listDevices().any { it.id == usb.id && it.isBusy }, "поддельный мост должен считать открытое железо занятым")
        repeat(3) {
            assertFalse(engine.refreshDevices(), "смена состояния устройства там, где её нет")
            engine.pollDeviceChanges()
            Thread.sleep(30)
        }
        assertEquals(usb.id, bridge.lastDeviceId, "звук ушёл с ЦАП, который держит сам движок")
        assertTrue(bridge.lastDirect)
        assertEquals(opens, bridge.openCount, "поток переоткрылся из-за опроса")
        assertEquals(usb.id, engine.targetDevice()?.id)
        assertEquals("USB-ЦАП", HiFiEngineStateStore.state.value.activeDevice?.name)
        assertTrue(HiFiEngineStateStore.state.value.hardwareBitPerfectEngaged)

        // а когда ЦАП действительно занят другим процессом (поток идёт через откат), перечень это видит
        val player = players.last()
        val opened = java.util.concurrent.CopyOnWriteArrayList<AudioOutputLine.StreamInfo>()
        player.addStreamListener(object : AudioOutputLine.Listener {
            override fun onSourceExhausted(source: DeckVoice, successor: DeckVoice?) {}
            override fun onOutputFailed(message: String) {}
            override fun onStreamOpened(stream: AudioOutputLine.StreamInfo) { opened += stream }
            override fun onOutputDegraded(message: String) {}
        })
        engine.selectDriverMode(HiFiDriverMode.AUTO_HIRES_DSP)
        assertTrue(
            awaitPlayer { player.isPlaying && bridge.lastDeviceId == system.id && bridge.openedRate == 44100 },
            "авто-режим не вернулся: ${bridge.lastDeviceId} ${bridge.openedRate}"
        )
        val seqBefore = player.openStream()?.sequence ?: 0L
        // повторное применение режима просит открыть ЦАП напрямую; оно закончится откатом на системный выход
        bridge.failFor = usb.id
        engine.selectDriverMode(HiFiDriverMode.BIT_PERFECT_DAC)
        assertTrue(
            awaitPlayer { opened.any { it.deviceId == system.id && !it.direct && it.sampleRate == 48000 && it.sequence > seqBefore } },
            "нет отката на системный выход: ${opened.map { "${it.deviceId}/${it.sampleRate}/direct=${it.direct}#${it.sequence}" }} " +
                "seqBefore=$seqBefore state=${player.playbackState} playing=${player.isPlaying} dev=${bridge.lastDeviceId} rate=${bridge.openedRate}"
        )
        assertTrue(awaitPlayer { player.isPlaying }, "после отката не играет")
        assertTrue(engine.refreshDevices(), "занятый ЦАП должен попасть в перечень как занятый")
        assertTrue(engine.connectedDevices().any { it.name == "USB-ЦАП" && it.supportsBitPerfectMixer })
        assertTrue(awaitPlayer { !HiFiEngineStateStore.state.value.hardwareBitPerfectEngaged }, "bit-perfect отмечен при откате")
    }
}
