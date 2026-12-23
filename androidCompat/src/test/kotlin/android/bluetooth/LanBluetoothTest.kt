package android.bluetooth

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.Collections
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Интеграционные тесты LAN-эмуляции android.bluetooth — только loopback (127.0.0.1), без сети наружу.
 *
 * Discovery проверяется между двумя адаптерами одного процесса: тестовые адаптеры создаются с
 * нестандартными UDP-портами и `probeLoopback = true` (broadcast на 255.255.255.255 в тестовой
 * среде может быть запрещён правами, поэтому DISCOVER уходит unicast на 127.0.0.1 responder'а).
 */
class LanBluetoothTest {
    companion object {
        // LocalBroadcasts доставляет интенты через EDT; headless-режим гарантирует headless Toolkit
        init {
            System.setProperty("java.awt.headless", "true")
        }

        private val DUEL_UUID: UUID = UUID.fromString("8a4d2b10-5c3e-4f9a-9e12-b4ca00000401")
        private const val SERVICE_PORT_BASE = 45618
    }

    /** Приёмник broadcast'ов эмуляции (DISCOVERY_*, ACTION_FOUND, ACTION_STATE_CHANGED). */
    private class CollectingReceiver(vararg actions: String) : BroadcastReceiver() {
        private val filterActions = actions.toList()

        val started = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val found = CountDownLatch(1)
        val stateEvents = CountDownLatch(4)

        val foundDevices = Collections.synchronizedList(ArrayList<BluetoothDevice>())
        val foundExtraNames = Collections.synchronizedList(ArrayList<String?>())
        val states = Collections.synchronizedList(ArrayList<Int>())

        fun register() {
            val filter = IntentFilter()
            for (action in filterActions) filter.addAction(action)
            Context.getApplication().registerReceiver(this, filter)
        }

        fun unregister() {
            runCatching { Context.getApplication().unregisterReceiver(this) }
        }

        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    synchronized(foundDevices) {
                        device?.let { foundDevices.add(it) }
                        foundExtraNames.add(intent.getStringExtra(BluetoothDevice.EXTRA_NAME))
                    }
                    found.countDown()
                }
                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> started.countDown()
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> finished.countDown()
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    states.add(intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR))
                    stateEvents.countDown()
                }
            }
        }
    }

    /** Тестовый адаптер: свой UDP-порт, короткое окно discovery, только loopback-пробы. */
    private fun testAdapter(
        name: String,
        peerId: String,
        discoveryPort: Int,
        discoveryWindowMs: Long = 4_000
    ): BluetoothAdapter = BluetoothAdapter(
        LanAdapterConfig(
            discoveryPort = discoveryPort,
            servicePortBase = SERVICE_PORT_BASE,
            discoveryWindowMs = discoveryWindowMs,
            discoverResendMs = 300,
            receivePollMs = 100,
            probeBroadcasts = false,
            probeLoopback = true
        ),
        name,
        peerId
    )

    @Test
    fun servicePortIsDeterministicAndInRange() {
        val port = LanBluetooth.servicePort(DUEL_UUID, 42618)
        assertEquals(port, LanBluetooth.servicePort(UUID.fromString("8a4d2b10-5c3e-4f9a-9e12-b4ca00000401"), 42618))
        assertTrue(port in 42618..44617, "порт службы вне диапазона: $port")
        assertTrue(LanBluetooth.servicePort(UUID.fromString("8f3d9a10-4c6b-4e21-9b5f-7a1c2e4d8b36"), 42618) in 42618..44617)
    }

    @Test
    fun defaultAdapterHasLanSemantics() {
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: return // машина без сети — эмуляция невозможна
        assertEquals(BluetoothAdapter.STATE_ON, adapter.state)
        assertTrue(adapter.isEnabled)
        assertTrue(adapter.getName().isNotBlank())
        assertEquals(adapter.name, adapter.getName())
        assertEquals(emptySet<BluetoothDevice>(), adapter.bondedDevices)
        assertEquals(adapter.bondedDevices, adapter.getBondedDevices())

        assertTrue(BluetoothAdapter.checkBluetoothAddress("LAN:192.168.1.10"))
        assertFalse(BluetoothAdapter.checkBluetoothAddress(null))
        assertFalse(BluetoothAdapter.checkBluetoothAddress("LAN:"))
        assertFalse(BluetoothAdapter.checkBluetoothAddress("мусор"))

        val remote = adapter.getRemoteDevice("LAN:127.0.0.1")
        assertEquals("LAN:127.0.0.1", remote.address)
        assertEquals(remote.address, remote.getAddress())
        assertNull(remote.name) // имя неизвестно, пока не было discovery
        assertFailsWith<IllegalArgumentException> { adapter.getRemoteDevice("мусор") }
    }

    @Test
    fun deviceRoundTripsThroughIntent() {
        val adapter = testAdapter("IntentHost", "peer-intent", discoveryPort = 46507)
        try {
            val device = adapter.getRemoteDevice("LAN:127.0.0.1")
            val intent = Intent("test.intent").putExtra(BluetoothDevice.EXTRA_DEVICE, device)

            val untyped: BluetoothDevice? = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            val typed = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)

            assertEquals(device, untyped)
            assertEquals(device, typed)
            assertEquals("LAN:127.0.0.1", typed?.address)
        } finally {
            adapter.shutdown()
        }
    }

    @Test
    fun socketEchoRoundTripOverTcp() {
        val server = testAdapter("EchoHost", "peer-echo-host", discoveryPort = 46517)
        val client = testAdapter("EchoGuest", "peer-echo-guest", discoveryPort = 46518)
        val pool = Executors.newSingleThreadExecutor()
        var listener: BluetoothServerSocket? = null
        var serverSide: BluetoothSocket? = null
        var clientSide: BluetoothSocket? = null
        try {
            listener = server.listenUsingRfcommWithServiceRecord("EchoDuel", DUEL_UUID)
            val connecting = pool.submit(Callable {
                val socket = client.getRemoteDevice("LAN:127.0.0.1").createRfcommSocketToServiceRecord(DUEL_UUID)
                socket.connect()
                socket
            })
            serverSide = listener.accept(8000)
            clientSide = connecting.get(10, TimeUnit.SECONDS)

            assertTrue(clientSide.isConnected)
            assertTrue(serverSide.isConnected)
            assertEquals("LAN:127.0.0.1", serverSide.remoteDevice.address)
            assertEquals("LAN:127.0.0.1", serverSide.getRemoteDevice().address)

            val clientOut = BufferedWriter(OutputStreamWriter(clientSide.outputStream, Charsets.UTF_8))
            clientOut.write("JOIN|CHECKERS")
            clientOut.newLine()
            clientOut.flush()
            val serverIn = BufferedReader(InputStreamReader(serverSide.inputStream, Charsets.UTF_8))
            assertEquals("JOIN|CHECKERS", serverIn.readLine())

            val serverOut = BufferedWriter(OutputStreamWriter(serverSide.outputStream, Charsets.UTF_8))
            serverOut.write("HELLO|CHECKERS|W|0")
            serverOut.newLine()
            serverOut.flush()
            val clientIn = BufferedReader(InputStreamReader(clientSide.inputStream, Charsets.UTF_8))
            assertEquals("HELLO|CHECKERS|W|0", clientIn.readLine())

            clientSide.close()
            assertFalse(clientSide.isConnected)
        } finally {
            runCatching { clientSide?.close() }
            runCatching { serverSide?.close() }
            runCatching { listener?.close() }
            server.shutdown()
            client.shutdown()
            pool.shutdownNow()
        }
    }

    @Test
    fun acceptTimesOutWithoutConnection() {
        val server = testAdapter("TimeoutHost", "peer-timeout", discoveryPort = 46527)
        try {
            val listener = server.listenUsingRfcommWithServiceRecord("TimeoutDuel", DUEL_UUID)
            assertFailsWith<IOException> { listener.accept(300) }
            listener.close()
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun acceptBlocksUntilClientConnects() {
        val server = testAdapter("BlockHost", "peer-block", discoveryPort = 46537)
        val pool = Executors.newSingleThreadExecutor()
        var listener: BluetoothServerSocket? = null
        try {
            listener = server.listenUsingRfcommWithServiceRecord("BlockDuel", DUEL_UUID)
            val waiting = pool.submit(Callable { listener!!.accept() })
            val client = server.getRemoteDevice("LAN:127.0.0.1").createRfcommSocketToServiceRecord(DUEL_UUID)
            client.connect()
            val serverSide = waiting.get(5, TimeUnit.SECONDS)
            assertTrue(serverSide.isConnected)
            // подключение забрал первый accept — больше ожидающих соединений нет
            assertFailsWith<IOException> { listener.accept(300) }
            client.close()
            serverSide.close()
        } finally {
            runCatching { listener?.close() }
            server.shutdown()
            pool.shutdownNow()
        }
    }

    @Test
    fun discoveryFindsLocalResponderAndDeliversActionFound() {
        val responder = testAdapter("DiscoHost", "peer-disco-host", discoveryPort = 46547)
        val seeker = testAdapter("DiscoSeeker", "peer-disco-seeker", discoveryPort = 46547)
        val receiver = CollectingReceiver(
            BluetoothDevice.ACTION_FOUND,
            BluetoothAdapter.ACTION_DISCOVERY_STARTED,
            BluetoothAdapter.ACTION_DISCOVERY_FINISHED
        )
        try {
            receiver.register()
            assertTrue(seeker.startDiscovery())
            assertTrue(seeker.isDiscovering)
            assertTrue(receiver.started.await(5, TimeUnit.SECONDS))
            assertTrue(receiver.found.await(10, TimeUnit.SECONDS), "responder не найден за 10 с")
            assertTrue(receiver.finished.await(10, TimeUnit.SECONDS))
            assertFalse(seeker.isDiscovering)

            synchronized(receiver.foundDevices) {
                assertTrue(receiver.foundDevices.isNotEmpty(), "ACTION_FOUND без устройства")
                val device = receiver.foundDevices[0]
                assertEquals("LAN:127.0.0.1", device.address)
                assertEquals("DiscoHost", device.name)
                assertEquals("DiscoHost", receiver.foundExtraNames[0])
                // оба способа чтения extra дают одно устройство
                assertTrue(receiver.foundDevices.all { it.address == "LAN:127.0.0.1" })
            }
        } finally {
            receiver.unregister()
            seeker.shutdown()
            responder.shutdown()
        }
    }

    @Test
    fun cancelDiscoveryFinishesEarly() {
        val responder = testAdapter("CancelHost", "peer-cancel-host", discoveryPort = 46557)
        val seeker = testAdapter("CancelSeeker", "peer-cancel-seeker", discoveryPort = 46557, discoveryWindowMs = 60_000)
        val receiver = CollectingReceiver(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        try {
            receiver.register()
            assertTrue(seeker.startDiscovery())
            seeker.cancelDiscovery()
            assertTrue(receiver.finished.await(5, TimeUnit.SECONDS), "ACTION_DISCOVERY_FINISHED не пришёл после cancelDiscovery")
            assertFalse(seeker.isDiscovering)
        } finally {
            receiver.unregister()
            seeker.shutdown()
            responder.shutdown()
        }
    }

    @Test
    fun responderAnswersForeignDiscoverAndSkipsOwn() {
        val adapter = testAdapter("RespHost", "peer-resp-own", discoveryPort = 46567)
        val loopback = InetAddress.getByName("127.0.0.1")
        try {
            // чужой DISCOVER — ответ-анонс
            DatagramSocket().use { probe ->
                probe.soTimeout = 5000
                val request = "${LanBluetooth.MSG_DISCOVER} foreign-peer".toByteArray(Charsets.UTF_8)
                probe.send(DatagramPacket(request, request.size, loopback, 46567))
                val buffer = ByteArray(512)
                val packet = DatagramPacket(buffer, buffer.size)
                probe.receive(packet)
                val answer = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                assertTrue(answer.startsWith(LanBluetooth.MSG_ANNOUNCE), "неожиданный ответ: $answer")
                val parts = answer.split(' ', limit = 3)
                assertEquals("RespHost", LanBluetooth.decodeName(parts[1]))
                assertEquals("peer-resp-own", parts[2])
                assertEquals("127.0.0.1", packet.address.hostAddress)
            }
            // DISCOVER со своим peerId — ответа нет
            DatagramSocket().use { probe ->
                probe.soTimeout = 700
                val request = "${LanBluetooth.MSG_DISCOVER} peer-resp-own".toByteArray(Charsets.UTF_8)
                probe.send(DatagramPacket(request, request.size, loopback, 46567))
                assertFailsWith<SocketTimeoutException> { probe.receive(DatagramPacket(ByteArray(512), 512)) }
            }
        } finally {
            adapter.shutdown()
        }
    }

    @Test
    fun enableDisableBroadcastsStateChanged() {
        val adapter = testAdapter("StateHost", "peer-state", discoveryPort = 46577)
        val receiver = CollectingReceiver(BluetoothAdapter.ACTION_STATE_CHANGED)
        try {
            receiver.register()
            assertTrue(adapter.disable())
            assertEquals(BluetoothAdapter.STATE_OFF, adapter.state)
            assertFalse(adapter.isEnabled)
            assertTrue(adapter.enable())
            assertEquals(BluetoothAdapter.STATE_ON, adapter.state)
            assertTrue(adapter.isEnabled)

            assertTrue(receiver.stateEvents.await(5, TimeUnit.SECONDS), "получено ${receiver.states.size} событий вместо 4")
            assertEquals(
                listOf(
                    BluetoothAdapter.STATE_TURNING_OFF,
                    BluetoothAdapter.STATE_OFF,
                    BluetoothAdapter.STATE_TURNING_ON,
                    BluetoothAdapter.STATE_ON
                ),
                receiver.states
            )
            assertEquals(BluetoothAdapter.STATE_ON, adapter.getState())
        } finally {
            receiver.unregister()
            adapter.shutdown()
        }
    }
}
