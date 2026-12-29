package com.myplayer.app.audio

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.ConnectedAudioDevice
import com.myplayer.app.DacConnectionKind
import com.myplayer.app.EqualizerManager
import com.myplayer.app.HiFiDriverMode
import com.myplayer.app.HiFiEngineStateStore
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Hi-Fi движок Desktop: мост вывода, устройства, режимы драйвера и профили для плееров.
 * Общее состояние тракта публикуется в [HiFiEngineStateStore], конфигурация DSP — в [DspBus].
 *
 * Режимы драйвера на Desktop:
 * - AUTO_HIRES_DSP — float-тракт на частоте источника через системный микшер и 64-битный DSP;
 * - BIT_PERFECT_DAC — целые отсчёты без пересчёта напрямую в железное устройство, без микшера и DSP;
 * - LOW_LATENCY_DIRECT — короткие буферы, закреплённое железо открывается напрямую;
 * - HARDWARE_OFFLOAD — целочисленный выход и большие буферы, без бесшовной перемотки.
 * Если железо не принимает частоту источника, пересэмплирует сам движок (swresample), а не система.
 *
 * Экземпляр создаётся приложением один раз ([DesktopAudioEngine]); подмена моста вывода
 * позволяет проверить логику на поддельном устройстве.
 */
internal class HifiEngine(
    val bridge: AudioOutputBridge,
    private val prefs: SharedPreferences,
    /** Слежение за горячим подключением устройств (в тестах выключено). */
    private val pollDevices: Boolean = true
) {
    companion object {
        private const val TAG = "DesktopAudio"
        private const val KEY_DRIVER_MODE = "hifi_driver_mode"
        private const val KEY_PINNED_DEVICE_ID = "hifi_pinned_device_id"
        private const val POLL_SECONDS = 3L

        /** Стабильный числовой идентификатор устройства (для настроек и общего UI). */
        fun stableId(deviceId: String): Int = deviceId.hashCode() and 0x7FFFFFFF

        /** Настройки буферов (период и буфер, мс) по режимам драйвера. */
        fun buffersFor(mode: HiFiDriverMode): Pair<Int, Int> = when (mode) {
            HiFiDriverMode.LOW_LATENCY_DIRECT -> 5 to 10
            HiFiDriverMode.HARDWARE_OFFLOAD -> 20 to 80
            else -> AudioOutputLine.DEFAULT_PERIOD_MS to AudioOutputLine.DEFAULT_BUFFER_MS
        }

        /** Название формата потока для индикатора тракта. */
        fun encodingLabel(format: Int): String = when (format) {
            PcmSampleFormat.S16 -> "16-bit Linear PCM"
            PcmSampleFormat.S24 -> "24-bit PCM"
            PcmSampleFormat.S32 -> "32-bit Hi-Res PCM"
            PcmSampleFormat.F32 -> "32-bit IEEE Float"
            else -> "Direct PCM"
        }
    }

    private class Entry(val player: SeamlessDualDeckPlayer, val primary: Boolean)

    private class Devices(val native: List<NativeAudioDevice>, val ids: Map<String, Int>, val signature: String)

    /** true — нативный мост не загрузился, звук идёт через Java Sound. */
    val usingFallbackOutput: Boolean get() = bridge !is NativeAudioBridge

    @Volatile
    var mode: HiFiDriverMode = HiFiDriverMode.AUTO_HIRES_DSP
        private set

    @Volatile
    var pinnedDeviceId: Int? = null
        private set

    @Volatile
    private var devices = Devices(emptyList(), emptyMap(), "")

    /**
     * Железное устройство, которое основной плеер должен держать открытым напрямую (последний
     * применённый профиль с прямым режимом), и номер потока на момент этого требования.
     */
    @Volatile
    private var requestedDirectDeviceId: String? = null

    @Volatile
    private var requestedAtSequence: Long = 0L

    private val entries = CopyOnWriteArrayList<Entry>()
    private val poller = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "baka-hifi").apply { isDaemon = true }
    }
    private var pollTask: ScheduledFuture<*>? = null

    /** Инициализация движка: чтение настроек, перечень устройств, слежение за ними. */
    @Synchronized
    fun start() {
        mode = HiFiDriverMode.entries.firstOrNull { it.name == prefs.getString(KEY_DRIVER_MODE, null) }
            ?: HiFiDriverMode.AUTO_HIRES_DSP
        pinnedDeviceId = prefs.getInt(KEY_PINNED_DEVICE_ID, -1).takeIf { it >= 0 }
        EqualizerManager.addDspSink { config -> DspBus.update(config) }
        refreshDevices()
        publishState()
        if (pollDevices) {
            pollTask = poller.scheduleWithFixedDelay(
                { runCatching { pollDeviceChanges() }.onFailure { Log.w(TAG, "Слежение за устройствами вывода", it) } },
                POLL_SECONDS, POLL_SECONDS, TimeUnit.SECONDS
            )
        }
    }

    fun selectDriverMode(mode: HiFiDriverMode) {
        prefs.edit().putString(KEY_DRIVER_MODE, mode.name).apply()
        synchronized(this) {
            this.mode = mode
            apply()
        }
    }

    fun selectPinnedDevice(deviceId: Int?) {
        prefs.edit().putInt(KEY_PINNED_DEVICE_ID, deviceId ?: -1).apply()
        synchronized(this) {
            pinnedDeviceId = deviceId
            apply()
        }
    }

    fun release() {
        pollTask?.cancel(false)
        poller.shutdownNow()
        for (entry in entries.toList()) entry.player.release()
        entries.clear()
        requestedDirectDeviceId = null
    }

    /**
     * Создаёт плеер с текущим профилем тракта. Второстепенные плееры (игры, предпрослушивание)
     * не спорят за прямое железное устройство с основным и идут через системный микшер.
     */
    fun createPlayer(inputFactory: (android.net.Uri) -> MediaInput, primary: Boolean = true): SeamlessDualDeckPlayer {
        val profile = profileFor(primary)
        val player = SeamlessDualDeckPlayer(bridge, inputFactory, profile = profile)
        if (primary) noteDirectRequest(profile, player)
        // индикатор тракта описывает поток основного плеера: второстепенные играют через системный микшер
        player.addStreamListener(if (primary) primaryStreamListener else secondaryStreamListener)
        entries += Entry(player, primary)
        return player
    }

    /** Профиль тракта: устройство, прямые флаги, буферы и политика формата. */
    fun profileFor(primary: Boolean): OutputProfile {
        val target = synchronized(this) { targetDevice() }
            ?: return OutputProfile.DEFAULT
        val system = synchronized(this) { devices.native.firstOrNull { it.isDefault } }
        val wantsDirect = target.supportsDirect &&
            (mode == HiFiDriverMode.BIT_PERFECT_DAC || mode == HiFiDriverMode.LOW_LATENCY_DIRECT)
        val device = if (primary || !wantsDirect) target else system ?: target
        val direct = device.supportsDirect && primary &&
            (mode == HiFiDriverMode.BIT_PERFECT_DAC || mode == HiFiDriverMode.LOW_LATENCY_DIRECT)
        val (periodMs, bufferMs) = buffersFor(mode)
        return OutputProfile(
            deviceId = device.id,
            direct = direct,
            fallbackDeviceId = system?.id?.takeIf { it != device.id } ?: "",
            periodMs = periodMs,
            bufferMs = bufferMs,
            formatPolicy = if (mode == HiFiDriverMode.BIT_PERFECT_DAC || mode == HiFiDriverMode.HARDWARE_OFFLOAD) {
                OutputFormat.INTEGER
            } else {
                OutputFormat.FLOAT
            },
            deviceMask = formatMask(device),
            device = device,
            seamlessSeek = mode != HiFiDriverMode.HARDWARE_OFFLOAD,
            dspBypass = mode == HiFiDriverMode.BIT_PERFECT_DAC
        )
    }

    private fun formatMask(device: NativeAudioDevice): Int {
        var mask = 0
        if (device.supportsS16) mask = mask or NativeAudioBridge.FLAG_S16
        if (device.supportsS24) mask = mask or NativeAudioBridge.FLAG_S24
        if (device.supportsS32) mask = mask or NativeAudioBridge.FLAG_S32
        if (device.supportsFloat32) mask = mask or NativeAudioBridge.FLAG_F32
        return mask
    }

    /** Применяет режим и устройство ко всем живым плеерам. */
    private fun apply() {
        for (entry in entries.toList()) {
            if (entry.player.isReleased) {
                entries -= entry
            } else {
                val profile = profileFor(entry.primary)
                if (entry.primary) noteDirectRequest(profile, entry.player)
                entry.player.applyProfile(profile)
            }
        }
        publishState()
        publishDevices()
    }

    /** Запоминает, какое железо основной плеер теперь должен держать напрямую. */
    private fun noteDirectRequest(profile: OutputProfile, player: SeamlessDualDeckPlayer) {
        if (profile.direct) {
            requestedDirectDeviceId = profile.deviceId
            requestedAtSequence = player.openStream()?.sequence ?: 0L
        } else {
            requestedDirectDeviceId = null
        }
    }

    /** Поток основного плеера — то, куда звук идёт на самом деле; null — основной плеер не играет. */
    private fun primaryStream(): AudioOutputLine.StreamInfo? =
        entries.firstOrNull { it.primary && !it.player.isReleased }?.player?.openStream()

    /**
     * Железное устройство открывается эксклюзивно: пока движок сам держит его, проба перечисления
     * получает «занято». Для нас оно доступно, и его возможности берутся из прошлого перечня — иначе
     * каждый опрос принимал бы собственный ЦАП за занятый другим процессом и уводил с него звук.
     * Занятость настоящая, когда требование о прямом открытии уже выполнено и поток идёт другим путём.
     */
    private fun keepHeldDevice(fresh: List<NativeAudioDevice>): List<NativeAudioDevice> {
        val held = requestedDirectDeviceId ?: return fresh
        val stream = primaryStream()
        val onHeld = stream != null && stream.direct && stream.deviceId == held
        val pending = stream == null || stream.sequence <= requestedAtSequence
        if (!onHeld && !pending) return fresh
        val previous = devices.native.firstOrNull { it.id == held } ?: return fresh
        return fresh.map { device ->
            if (device.id == held && (device.isBusy || device.isUnplugged)) previous else device
        }
    }

    /** Перечисляет устройства заново; true — состав или состояние устройств изменились. */
    @Synchronized
    fun refreshDevices(): Boolean {
        val fresh = keepHeldDevice(runCatching { bridge.listDevices() }.getOrElse { e ->
            Log.w(TAG, "Не удалось перечислить устройства вывода", e)
            emptyList()
        })
        val signature = fresh.joinToString("|") { "${it.id}#${it.flags}" }
        if (signature == devices.signature) return false
        val ids = HashMap<String, Int>()
        val used = HashSet<Int>()
        for (device in fresh.sortedBy { it.id }) {
            var id = stableId(device.id)
            while (!used.add(id)) id++
            ids[device.id] = id
        }
        devices = Devices(fresh, ids, signature)
        publishDevices()
        return true
    }

    /** Слежение за горячим подключением: устройство появилось, исчезло или освободилось. */
    fun pollDeviceChanges() {
        if (refreshDevices()) apply()
    }

    /** Устройства в виде общей модели для UI драйвера. */
    fun connectedDevices(): List<ConnectedAudioDevice> {
        val current = devices
        return current.native
            .filter { !it.isUnplugged }
            .distinctBy { it.name }
            .map { device ->
                ConnectedAudioDevice(
                    id = current.ids[device.id] ?: stableId(device.id),
                    name = device.name,
                    kind = kindOf(device),
                    maxSampleRateHz = device.maxRate,
                    supportsFloat32 = device.supportsFloat32,
                    supportsHighBitDepth = device.supportsFloat32 || device.supportsHighBitDepth(),
                    supportsBitPerfectMixer = device.supportsDirect
                )
            }
            .sortedByDescending { it.kind.priority * 1_000_000 + it.maxSampleRateHz }
    }

    private fun NativeAudioDevice.supportsHighBitDepth(): Boolean = supportsS24 || supportsS32

    /** Тип подключения для общего UI: устройства-плагины считаются встроенным трактом. */
    fun kindOf(device: NativeAudioDevice): DacConnectionKind = when (device.kind) {
        NativeAudioBridge.KIND_USB_DAC -> DacConnectionKind.USB_DAC
        NativeAudioBridge.KIND_WIRED_HIFI -> DacConnectionKind.WIRED_HIFI
        NativeAudioBridge.KIND_DIGITAL -> DacConnectionKind.DIGITAL_HDMI
        NativeAudioBridge.KIND_BLUETOOTH -> DacConnectionKind.BLUETOOTH_HIRES
        else -> if (device.supportsDirect) DacConnectionKind.WIRED_HIFI else DacConnectionKind.INTERNAL_SPEAKER
    }

    /** Целевое устройство: закреплённое, иначе системное; в прямых режимах без закрепления — USB-ЦАП. */
    @Synchronized
    fun targetDevice(): NativeAudioDevice? {
        devices.native.firstOrNull { devices.ids[it.id] == pinnedDeviceId }?.let { return it }
        val directMode = mode == HiFiDriverMode.BIT_PERFECT_DAC || mode == HiFiDriverMode.LOW_LATENCY_DIRECT
        if (directMode) {
            devices.native.firstOrNull {
                it.kind == NativeAudioBridge.KIND_USB_DAC && it.supportsDirect && !it.isBusy && !it.isUnplugged
            }?.let { return it }
        }
        return systemDefault()
    }

    @Synchronized
    fun systemDefault(): NativeAudioDevice? =
        devices.native.firstOrNull { it.isDefault }
            ?: devices.native.firstOrNull { !it.supportsDirect && !it.isBusy }
            ?: devices.native.firstOrNull()

    private fun publishState() {
        HiFiEngineStateStore.update {
            val idle = primaryStream() == null
            it.copy(
                driverMode = mode,
                pinnedDeviceId = pinnedDeviceId,
                // без открытого потока прошлая сессия не выдаётся за текущую
                hardwareBitPerfectEngaged = !idle && it.hardwareBitPerfectEngaged,
                hardwareOffloadEngaged = !idle && it.hardwareOffloadEngaged
            )
        }
    }

    /**
     * Активное устройство — то, куда действительно идёт поток основного плеера (после отката
     * на запасное это будет уже не ЦАП, а системный выход); пока потока нет — целевое.
     */
    private fun publishDevices() {
        val list = connectedDevices()
        val current = devices
        val streaming = primaryStream()?.deviceId
        val targetId = targetDevice()?.let { current.ids[it.id] }
        val active = streaming?.let { id -> list.firstOrNull { it.id == current.ids[id] } }
            ?: list.firstOrNull { it.id == targetId } ?: list.firstOrNull()
        HiFiEngineStateStore.update { it.copy(outputDevices = list, activeDevice = active) }
    }

    /** Поток основного плеера: сведения для индикатора тракта и фактическое устройство. */
    private val primaryStreamListener = object : AudioOutputLine.Listener {
        override fun onSourceExhausted(source: DeckVoice, successor: DeckVoice?) {}

        override fun onOutputFailed(message: String) {}

        override fun onStreamOpened(stream: AudioOutputLine.StreamInfo) {
            val integer = stream.format != PcmSampleFormat.F32
            val current = devices
            val streamId = current.ids[stream.deviceId] ?: stableId(stream.deviceId)
            val active = connectedDevices().firstOrNull { it.id == streamId }
            HiFiEngineStateStore.update {
                it.copy(
                    activeDevice = active ?: it.activeDevice,
                    activeStreamSampleRateHz = stream.sampleRate,
                    activeStreamEncoding = encodingLabel(stream.format),
                    activeBufferMs = stream.bufferMs,
                    hardwareBitPerfectEngaged = integer && stream.direct && mode == HiFiDriverMode.BIT_PERFECT_DAC,
                    hardwareOffloadEngaged = integer && mode == HiFiDriverMode.HARDWARE_OFFLOAD
                )
            }
        }

        override fun onOutputDegraded(message: String) {
            Log.w(TAG, message)
            HiFiEngineStateStore.update { it.copy(hardwareBitPerfectEngaged = false, hardwareOffloadEngaged = false) }
        }
    }

    /** Поток второстепенного плеера на состояние тракта не влияет. */
    private val secondaryStreamListener = object : AudioOutputLine.Listener {
        override fun onSourceExhausted(source: DeckVoice, successor: DeckVoice?) {}

        override fun onOutputFailed(message: String) {}

        override fun onStreamOpened(stream: AudioOutputLine.StreamInfo) {}

        override fun onOutputDegraded(message: String) {
            Log.w(TAG, message)
        }
    }

}

/**
 * Экземпляр Hi-Fi движка приложения: нативный мост (ALSA/WASAPI), а если он не собран или не
 * загрузился — резервный вывод Java Sound.
 */
internal object DesktopAudioEngine {
    const val PREFS_NAME = "baka_backer_hifi_prefs"
    private const val TAG = "DesktopAudio"

    @Volatile
    private var instance: HifiEngine? = null

    /** Вывод, подменённый проверками ([useTestBridge]); null — настоящие устройства системы. */
    @Volatile
    private var testBridge: AudioOutputBridge? = null

    val bridge: AudioOutputBridge get() = engine().bridge
    val usingFallbackOutput: Boolean get() = engine().usingFallbackOutput

    /**
     * Подмена вывода для проверок, которые могут запустить воспроизведение (интерфейс, пасхалки,
     * будильник): движок и короткие звуки приложения пишут в [bridge], а не на устройства системы.
     * Уже созданный экземпляр движка освобождается вместе с его плеерами (созданные из него плееры
     * нужно пересоздать). null возвращает настоящий вывод при следующей инициализации.
     *
     * @return true — вывод сменился (экземпляр движка пересоздаётся при следующем обращении).
     */
    @Synchronized
    fun useTestBridge(bridge: AudioOutputBridge?): Boolean {
        if (testBridge === bridge) return false
        testBridge = bridge
        instance?.release()
        instance = null
        return true
    }

    /** Инициализация движка: мост вывода, настройки и устройства. */
    @Synchronized
    fun ensureInitialized(context: Context): HifiEngine = engine(context)

    @Synchronized
    private fun engine(context: Context? = null): HifiEngine {
        instance?.let { return it }
        val prefs = (context ?: AndroidCompatEnv.appContext ?: android.content.Context())
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val engine = HifiEngine(chooseBridge(), prefs)
        engine.start()
        instance = engine
        return engine
    }

    private fun chooseBridge(): AudioOutputBridge {
        testBridge?.let { return it }
        val native = try {
            NativeAudioBridge.version()
            NativeAudioBridge
        } catch (e: Throwable) {
            Log.w(TAG, "Нативный аудиомост недоступен, используется резервный вывод Java Sound", e)
            null
        }
        return native ?: JavaSoundOutputBridge()
    }

    fun selectDriverMode(context: Context, mode: HiFiDriverMode) = engine(context).selectDriverMode(mode)

    fun selectPinnedDevice(context: Context, deviceId: Int?) = engine(context).selectPinnedDevice(deviceId)

    fun createPlayer(inputFactory: (android.net.Uri) -> MediaInput, primary: Boolean = true): SeamlessDualDeckPlayer =
        engine().createPlayer(inputFactory, primary)

    fun profileFor(primary: Boolean): OutputProfile = engine().profileFor(primary)

    fun connectedDevices(): List<ConnectedAudioDevice> = engine().connectedDevices()

    @Synchronized
    fun targetDevice(): NativeAudioDevice? = engine().targetDevice()

    @Synchronized
    fun systemDefault(): NativeAudioDevice? = engine().systemDefault()

    fun refreshDevices(): Boolean = engine().refreshDevices()

    fun pollDevices() = engine().pollDeviceChanges()

    fun encodingLabel(format: Int): String = HifiEngine.encodingLabel(format)

    fun stableId(deviceId: String): Int = HifiEngine.stableId(deviceId)

    fun kindOf(device: NativeAudioDevice): DacConnectionKind = engine().kindOf(device)

    /** Заменяет мост вывода (переключение между проверками и настоящим устройством). */
    @Synchronized
    fun installForTests(bridge: AudioOutputBridge, prefs: SharedPreferences) {
        instance?.release()
        val engine = HifiEngine(bridge, prefs, pollDevices = false)
        engine.start()
        instance = engine
    }
}
