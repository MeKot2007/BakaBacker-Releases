package android.bluetooth

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.myplayer.app.compat.AndroidCompatEnv
import java.io.IOException
import java.net.BindException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.util.Collections
import java.util.UUID

/**
 * Desktop-реализация android.bluetooth.BluetoothAdapter: «Bluetooth» поверх локальной сети
 * (UDP discovery на порту 42617 + TCP для RFCOMM-эмуляции).
 *
 * Каждое запущенное приложение Baka Backer — «устройство» с display name (имя машины либо
 * «Baka Backer (<host>)») и уникальным peerId. Пока адаптер включён ([STATE_ON]), экземпляр
 * отвечает на discovery-запросы responder'ом (если UDP-порт не занят другим экземпляром на
 * той же машине) и сам умеет находить пиров ([startDiscovery]).
 *
 * Тесты могут создавать дополнительные адаптеры с другими портами через internal-конструктор.
 */
class BluetoothAdapter internal constructor(
    internal val config: LanAdapterConfig,
    internal val ownName: String,
    internal val peerId: String
) {
    companion object {
        /** Значение состояния/extra, если операция не удалась (как на Android). */
        const val ERROR = Int.MIN_VALUE

        const val ACTION_STATE_CHANGED = "android.bluetooth.adapter.action.STATE_CHANGED"
        const val ACTION_DISCOVERY_STARTED = "android.bluetooth.adapter.action.DISCOVERY_STARTED"
        const val ACTION_DISCOVERY_FINISHED = "android.bluetooth.adapter.action.DISCOVERY_FINISHED"
        const val ACTION_REQUEST_ENABLE = "android.bluetooth.adapter.action.REQUEST_ENABLE"
        const val ACTION_REQUEST_DISCOVERABLE = "android.bluetooth.adapter.action.REQUEST_DISCOVERABLE"

        const val EXTRA_STATE = "android.bluetooth.adapter.extra.STATE"
        const val EXTRA_PREVIOUS_STATE = "android.bluetooth.adapter.extra.PREVIOUS_STATE"
        const val EXTRA_DISCOVERABLE_DURATION = "android.bluetooth.adapter.extra.DISCOVERABLE_DURATION"

        const val STATE_OFF = 10
        const val STATE_TURNING_ON = 11
        const val STATE_ON = 12
        const val STATE_TURNING_OFF = 13

        /** Адаптер по умолчанию: не-null, пока у машины есть не-loopback сетевой интерфейс. */
        @Volatile
        private var defaultInstance: BluetoothAdapter? = null

        @JvmStatic
        fun getDefaultAdapter(): BluetoothAdapter? {
            defaultInstance?.let { return it }
            synchronized(this) {
                if (defaultInstance == null && hasUsableNetworkInterface()) {
                    defaultInstance = BluetoothAdapter(LanAdapterConfig(), machineDisplayName(), newPeerId())
                }
                return defaultInstance
            }
        }

        /**
         * Проверка формата адреса. На Android ожидается `XX:XX:XX:XX:XX:XX`; в LAN-эмуляции
         * корректен адрес `LAN:<host>` (host — IP или имя хоста без пробелов).
         */
        @JvmStatic
        fun checkBluetoothAddress(address: String?): Boolean = BluetoothDevice.parseLanHost(address) != null

        private fun newPeerId(): String = "BB-" + UUID.randomUUID().toString().substring(0, 8)

        private fun hasUsableNetworkInterface(): Boolean =
            runCatching { Collections.list(NetworkInterface.getNetworkInterfaces()) }
                .getOrDefault(emptyList<NetworkInterface>())
                .any { nwi -> runCatching { !nwi.isLoopback && nwi.isUp }.getOrDefault(false) }

        private fun machineDisplayName(): String {
            val hostAddress = primaryHostAddress()?.hostAddress.orEmpty()
            val hostName = runCatching { InetAddress.getLocalHost().hostName }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: System.getenv("COMPUTERNAME")?.takeIf { it.isNotBlank() }
                ?: System.getenv("HOSTNAME")?.takeIf { it.isNotBlank() }
            return hostName ?: "Baka Backer (${hostAddress.ifEmpty { "localhost" }})"
        }

        private fun primaryHostAddress(): InetAddress? =
            runCatching { Collections.list(NetworkInterface.getNetworkInterfaces()) }
                .getOrDefault(emptyList<NetworkInterface>())
                .asSequence()
                .filter { nwi -> runCatching { !nwi.isLoopback && nwi.isUp }.getOrDefault(false) }
                .flatMap { Collections.list(it.inetAddresses).asSequence() }
                .firstOrNull { address -> !address.isLoopbackAddress && address.hostAddress?.contains(':') == false }
    }

    // ---- Состояние адаптера -------------------------------------------------------------

    private val stateLock = Any()

    @get:JvmName("stateProp")
    var state: Int
        get() = synchronized(stateLock) { stateValue }
        private set(value) {
            val previous = synchronized(stateLock) {
                val prev = stateValue
                stateValue = value
                prev
            }
            if (previous != value) broadcastStateChanged(previous, value)
        }

    private var stateValue: Int = STATE_ON

    fun getState(): Int = state

    /** Display name устройства: имя машины либо «Baka Backer (<host>)». */
    @get:JvmName("nameProp")
    val name: String
        get() = ownName

    fun getName(): String = name

    @get:JvmName("isEnabledProp")
    val isEnabled: Boolean
        get() = state == STATE_ON

    fun isEnabled(): Boolean = isEnabled

    /**
     * Включает адаптер: состояния TURNING_ON → ON с [ACTION_STATE_CHANGED], перезапускает
     * responder discovery. Возвращает true, если адаптер включён.
     */
    fun enable(): Boolean {
        if (state == STATE_ON || state == STATE_TURNING_ON) return true
        setState(STATE_TURNING_ON)
        startResponder()
        setState(STATE_ON)
        return true
    }

    /**
     * Выключает адаптер: состояния TURNING_OFF → OFF, закрывает все службы и responder,
     * отменяет discovery. Возвращает false, если адаптер уже выключен.
     */
    fun disable(): Boolean {
        if (state == STATE_OFF || state == STATE_TURNING_OFF) return false
        setState(STATE_TURNING_OFF)
        cancelDiscovery()
        closeAllServices()
        stopResponder()
        setState(STATE_OFF)
        return true
    }

    private fun broadcastStateChanged(previous: Int, current: Int) {
        val intent = Intent(ACTION_STATE_CHANGED)
            .putExtra(EXTRA_STATE, current)
            .putExtra(EXTRA_PREVIOUS_STATE, previous)
        Context.getApplication().sendBroadcast(intent)
    }

    /** Перевод состояния с рассылкой [ACTION_STATE_CHANGED] (и тесты, и enable/disable). */
    internal fun setState(newState: Int) {
        state = newState
    }

    // ---- Сопряжённые устройства ----------------------------------------------------------

    /** На LAN «сопряжения» нет — множество всегда пустое (как [getBondedDevices]). */
    @get:JvmName("bondedDevicesProp")
    val bondedDevices: Set<BluetoothDevice>
        get() = emptySet()

    fun getBondedDevices(): Set<BluetoothDevice> = bondedDevices

    // ---- Удалённые устройства -------------------------------------------------------------

    /** Создаёт [BluetoothDevice] по адресу `LAN:<host>`; некорректный адрес — [IllegalArgumentException]. */
    fun getRemoteDevice(address: String): BluetoothDevice {
        if (!checkBluetoothAddress(address)) throw IllegalArgumentException("Некорректный Bluetooth-адрес: $address")
        return BluetoothDevice(address, this)
    }

    // ---- Службы (RFCOMM-эмуляция) ----------------------------------------------------------

    private class Service(val uuid: UUID, val displayName: String?, val server: java.net.ServerSocket)

    private val services = LinkedHashMap<UUID, Service>()

    /**
     * Открывает службу (слушающий TCP-порт): порт вычисляется по UUID ([LanBluetooth.servicePort]);
     * если он занят другим экземпляром на той же машине — эфемерный порт. Служба регистрируется
     * в реестре адаптера до [BluetoothServerSocket.close].
     */
    @Throws(IOException::class)
    fun listenUsingRfcommWithServiceRecord(name: String?, uuid: UUID): BluetoothServerSocket = listen(name, uuid)

    /** Небезопасный вариант — в LAN-эмуляции идентичен [listenUsingRfcommWithServiceRecord] (TCP без шифрования). */
    @Throws(IOException::class)
    fun listenUsingInsecureRfcommWithServiceRecord(name: String?, uuid: UUID): BluetoothServerSocket = listen(name, uuid)

    private fun listen(name: String?, uuid: UUID): BluetoothServerSocket {
        if (state != STATE_ON) throw IOException("Bluetooth выключен")
        val server = BluetoothServerSocket.Opener.open(uuid, LanBluetooth.servicePort(uuid, config.servicePortBase))
        synchronized(services) { services[uuid] = Service(uuid, name, server) }
        return BluetoothServerSocket(this, uuid, server)
    }

    internal fun unregisterService(uuid: UUID, server: java.net.ServerSocket) {
        synchronized(services) {
            val registered = services[uuid]
            if (registered?.server === server) services.remove(uuid)
        }
    }

    private fun closeAllServices() {
        val snapshot = synchronized(services) { services.values.toList() }
        synchronized(services) { services.clear() }
        for (service in snapshot) runCatching { service.server.close() }
    }

    // ---- Responder discovery (UDP 42617) -----------------------------------------------------

    private val responderLock = Any()
    private var responderSocket: DatagramSocket? = null

    /**
     * Запускает responder discovery: слушает UDP [LanAdapterConfig.discoveryPort] и на каждый
     * `DISCOVER` от чужого peerId отвечает unicast-анонсом. Если порт занят другим экземпляром
     * на той же машине — responder не активен (этот экземпляр не виден, но сам может искать).
     */
    private fun startResponder() {
        synchronized(responderLock) {
            if (responderSocket != null) return
            val socket = try {
                DatagramSocket(config.discoveryPort).apply {
                    broadcast = true
                    soTimeout = config.receivePollMs
                }
            } catch (_: BindException) {
                null
            } ?: return
            responderSocket = socket
            AndroidCompatEnv.ioExecutor.execute {
                val buffer = ByteArray(2048)
                while (true) {
                    if (synchronized(responderLock) { responderSocket !== socket }) break
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        continue
                    } catch (_: IOException) {
                        break
                    }
                    handleDiscover(packet, socket)
                }
                runCatching { socket.close() }
            }
        }
    }

    private fun stopResponder() {
        synchronized(responderLock) {
            responderSocket?.close()
            responderSocket = null
        }
    }

    private fun handleDiscover(packet: DatagramPacket, socket: DatagramSocket) {
        val text = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
        if (!text.startsWith(LanBluetooth.MSG_DISCOVER)) return
        val senderPeerId = text.substringAfter(LanBluetooth.MSG_DISCOVER).trim()
        if (senderPeerId == peerId) return
        val payload = "${LanBluetooth.MSG_ANNOUNCE} ${LanBluetooth.encodeName(ownName)} $peerId"
            .toByteArray(Charsets.UTF_8)
        runCatching { socket.send(DatagramPacket(payload, payload.size, packet.address, packet.port)) }
    }

    // ---- Discovery -----------------------------------------------------------------------------

    private val discoveryLock = Any()

    @Volatile
    private var discovering = false

    @Volatile
    private var discoveryCancelled = false

    /** true, пока идёт активный discovery. */
    @get:JvmName("isDiscoveringProp")
    val isDiscovering: Boolean
        get() = discovering

    fun isDiscovering(): Boolean = isDiscovering

    /**
     * Запускает активный discovery: рассылает `DISCOVER` на broadcast-адреса всех не-loopback
     * интерфейсов (и на 127.0.0.1 в loopback-режиме), собирает уникальные ответы в течение
     * окна discovery. Для каждого найденного пира отправляется [BluetoothDevice.ACTION_FOUND]
     * (extra [BluetoothDevice.EXTRA_DEVICE] и [BluetoothDevice.EXTRA_NAME]), в начале —
     * [ACTION_DISCOVERY_STARTED], в конце (в том числе после [cancelDiscovery]) —
     * [ACTION_DISCOVERY_FINISHED]. Возвращает false, если адаптер выключен; если discovery
     * уже идёт — true без повторного запуска.
     */
    fun startDiscovery(): Boolean {
        if (state != STATE_ON) return false
        synchronized(discoveryLock) {
            if (discovering) return true
            discovering = true
        }
        discoveryCancelled = false
        Context.getApplication().sendBroadcast(Intent(ACTION_DISCOVERY_STARTED))
        AndroidCompatEnv.ioExecutor.execute { runDiscovery() }
        return true
    }

    /** Останавливает discovery; [ACTION_DISCOVERY_FINISHED] будет отправлен из потока discovery. */
    fun cancelDiscovery() {
        discoveryCancelled = true
    }

    private fun runDiscovery() {
        val deadline = SystemClock.elapsedRealtime() + config.discoveryWindowMs
        val seenPeers = LinkedHashMap<String, String>()
        val buffer = ByteArray(2048)
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply {
                broadcast = true
                soTimeout = config.receivePollMs
            }
            val targets = discoveryTargets()
            val probe = "${LanBluetooth.MSG_DISCOVER} $peerId".toByteArray(Charsets.UTF_8)
            var lastProbe = 0L
            while (!discoveryCancelled && SystemClock.elapsedRealtime() < deadline) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastProbe >= config.discoverResendMs) {
                    for (target in targets) {
                        runCatching { socket.send(DatagramPacket(probe, probe.size, target, config.discoveryPort)) }
                    }
                    lastProbe = now
                }
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                }
                handleAnnounce(packet, seenPeers)
            }
        } catch (e: IOException) {
            android.util.Log.w("BluetoothAdapter", "Discovery прерван с ошибкой", e)
        } finally {
            runCatching { socket?.close() }
            synchronized(discoveryLock) { discovering = false }
            Context.getApplication().sendBroadcast(Intent(ACTION_DISCOVERY_FINISHED))
        }
    }

    private fun handleAnnounce(packet: DatagramPacket, seenPeers: LinkedHashMap<String, String>) {
        val text = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
        if (!text.startsWith(LanBluetooth.MSG_ANNOUNCE)) return
        val parts = text.split(' ', limit = 3)
        if (parts.size < 3) return
        val peer = parts[2]
        if (peer == peerId) return
        val host = packet.address.hostAddress ?: return
        synchronized(seenPeers) {
            if (seenPeers.containsKey(peer)) return
            seenPeers[peer] = host
        }
        val displayName = LanBluetooth.decodeName(parts[1])
        val device = BluetoothDevice(BluetoothDevice.LAN_PREFIX + host, this).apply { name = displayName }
        val intent = Intent(BluetoothDevice.ACTION_FOUND)
            .putExtra(BluetoothDevice.EXTRA_DEVICE, device)
            .putExtra(BluetoothDevice.EXTRA_NAME, displayName)
        Context.getApplication().sendBroadcast(intent)
    }

    private fun discoveryTargets(): List<InetAddress> {
        val targets = LinkedHashSet<InetAddress>()
        if (config.probeLoopback) {
            runCatching { targets.add(InetAddress.getByName("127.0.0.1")) }
        }
        if (config.probeBroadcasts) {
            runCatching { targets.add(InetAddress.getByName("255.255.255.255")) }
            runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
                for (nwi in Collections.list(interfaces)) {
                    runCatching {
                        if (!nwi.isLoopback && nwi.isUp) {
                            for (address in nwi.interfaceAddresses) {
                                address.broadcast?.let { targets.add(it) }
                            }
                        }
                    }
                }
            }
        }
        return targets.toList()
    }

    /** Полная остановка адаптера (тесты): отменить discovery, закрыть службы и responder. */
    internal fun shutdown() {
        cancelDiscovery()
        closeAllServices()
        stopResponder()
    }

    /** Адаптер создаётся включённым — responder discovery стартует сразу. */
    init {
        startResponder()
    }
}
