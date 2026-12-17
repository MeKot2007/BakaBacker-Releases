package com.myplayer.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.UUID
import kotlin.random.Random

private val BT_DUEL_UUID: UUID = UUID.fromString("8a4d2b10-5c3e-4f9a-9e12-b4ca00000401")
private const val BT_SERVICE_NAME = "BakaBackerDuel"

enum class BtGameType(val title: String) {
    CHECKERS("Шашки"),
    CHESS("Шахматы"),
    BATTLESHIP("Морской бой")
}

enum class BtColorChoice(val title: String) {
    WHITE("Белые"),
    BLACK("Чёрные"),
    RANDOM("Случайно")
}

enum class BtRole {
    NONE,
    HOST,
    GUEST
}

enum class BtConnectionState {
    IDLE,
    HOSTING,
    CONNECTING,
    CONNECTED,
    DISCONNECTED
}

data class BtDeviceItem(
    val name: String,
    val address: String,
    val isPaired: Boolean
)

sealed class BtPacket {
    data class Join(val game: BtGameType) : BtPacket()
    data class Hello(
        val game: BtGameType,
        val hostPlaysWhite: Boolean,
        val isReconnect: Boolean,
        val statePayload: String = ""
    ) : BtPacket()
    data class Mismatch(val expectedGame: BtGameType) : BtPacket()
    data class CheckersMovePacket(
        val fromRow: Int,
        val fromCol: Int,
        val steps: List<Pair<Int, Int>>
    ) : BtPacket()
    data class ChessMovePacket(
        val fromRow: Int,
        val fromCol: Int,
        val toRow: Int,
        val toCol: Int,
        val promo: String? = null
    ) : BtPacket()
    data class SyncState(val hostPlaysWhite: Boolean, val statePayload: String) : BtPacket()
    data object Resign : BtPacket()
    data object RematchRequest : BtPacket()
    data class RematchAccept(val newHostPlaysWhite: Boolean) : BtPacket()
    data object Bye : BtPacket()

    // Пакеты для «Морского боя» (поля 10×10 приватны, передаются только выстрелы)
    data object BsReady : BtPacket()
    data class BsShot(val row: Int, val col: Int) : BtPacket()
    data class BsShotResult(
        val row: Int,
        val col: Int,
        val outcome: String,
        val sunkCells: List<Pair<Int, Int>> = emptyList()
    ) : BtPacket()
    data class BsRevealFleet(val shipsPayload: String) : BtPacket()
}

fun flipBoardCoord(index: Int, flipped: Boolean): Int = if (flipped) 7 - index else index

object BtProtocol {
    fun encode(packet: BtPacket): String = when (packet) {
        is BtPacket.Join -> "JOIN|${packet.game.name}"
        is BtPacket.Hello -> {
            val side = if (packet.hostPlaysWhite) "W" else "B"
            val rec = if (packet.isReconnect) "1" else "0"
            val clean = packet.statePayload.replace("\r", "").replace("\n", "")
            "HELLO|${packet.game.name}|$side|$rec|$clean"
        }
        is BtPacket.Mismatch -> "MISMATCH|${packet.expectedGame.name}"
        is BtPacket.CheckersMovePacket -> {
            val stepsStr = packet.steps.joinToString(";") { "${it.first},${it.second}" }
            "CKMOVE|${packet.fromRow},${packet.fromCol}|$stepsStr"
        }
        is BtPacket.ChessMovePacket -> {
            "CHMOVE|${packet.fromRow},${packet.fromCol}|${packet.toRow},${packet.toCol}|${packet.promo.orEmpty()}"
        }
        is BtPacket.SyncState -> {
            val side = if (packet.hostPlaysWhite) "W" else "B"
            val clean = packet.statePayload.replace("\r", "").replace("\n", "")
            "SYNC|$side|$clean"
        }
        BtPacket.Resign -> "RESIGN"
        BtPacket.RematchRequest -> "REMATCH_REQ"
        is BtPacket.RematchAccept -> "REMATCH_ACK|${if (packet.newHostPlaysWhite) "W" else "B"}"
        BtPacket.Bye -> "BYE"
        BtPacket.BsReady -> "BSREADY"
        is BtPacket.BsShot -> "BSSHOT|${packet.row},${packet.col}"
        is BtPacket.BsShotResult -> {
            val sunkStr = packet.sunkCells.joinToString(";") { "${it.first},${it.second}" }
            "BSRES|${packet.row},${packet.col}|${packet.outcome}|$sunkStr"
        }
        is BtPacket.BsRevealFleet -> {
            val clean = packet.shipsPayload.replace("\r", "").replace("\n", "")
            "BSREVEAL|$clean"
        }
    }

    fun decode(rawLine: String): BtPacket? {
        val line = rawLine.trim()
        if (line.isEmpty()) return null
        val head = line.substringBefore('|')
        return when (head) {
            "JOIN" -> {
                val parts = line.split('|', limit = 2)
                val game = BtGameType.entries.firstOrNull { it.name == parts.getOrNull(1) } ?: return null
                BtPacket.Join(game)
            }
            "HELLO" -> {
                val parts = line.split('|', limit = 5)
                if (parts.size < 4) return null
                val game = BtGameType.entries.firstOrNull { it.name == parts[1] } ?: return null
                val hostWhite = when (parts[2]) {
                    "W" -> true
                    "B" -> false
                    else -> return null
                }
                val isReconnect = when (parts[3]) {
                    "1" -> true
                    "0" -> false
                    else -> return null
                }
                BtPacket.Hello(game, hostWhite, isReconnect, parts.getOrNull(4).orEmpty())
            }
            "MISMATCH" -> {
                val parts = line.split('|', limit = 2)
                val game = BtGameType.entries.firstOrNull { it.name == parts.getOrNull(1) } ?: return null
                BtPacket.Mismatch(game)
            }
            "CKMOVE" -> {
                val parts = line.split('|', limit = 3)
                if (parts.size != 3) return null
                val from = parseCoord(parts[1]) ?: return null
                val stepTokens = parts[2].split(';').filter { it.isNotBlank() }
                if (stepTokens.isEmpty()) return null
                val steps = stepTokens.map { parseCoord(it) ?: return null }
                BtPacket.CheckersMovePacket(from.first, from.second, steps)
            }
            "CHMOVE" -> {
                val parts = line.split('|', limit = 4)
                if (parts.size < 3) return null
                val from = parseCoord(parts[1]) ?: return null
                val to = parseCoord(parts[2]) ?: return null
                val promo = parts.getOrNull(3)?.takeIf { it.isNotBlank() }
                BtPacket.ChessMovePacket(from.first, from.second, to.first, to.second, promo)
            }
            "SYNC" -> {
                val parts = line.split('|', limit = 3)
                if (parts.size != 3) return null
                val hostWhite = when (parts[1]) {
                    "W" -> true
                    "B" -> false
                    else -> return null
                }
                BtPacket.SyncState(hostWhite, parts[2])
            }
            "RESIGN" -> BtPacket.Resign
            "REMATCH_REQ" -> BtPacket.RematchRequest
            "REMATCH_ACK" -> {
                val parts = line.split('|', limit = 2)
                val hostWhite = when (parts.getOrNull(1)) {
                    "W" -> true
                    "B" -> false
                    else -> return null
                }
                BtPacket.RematchAccept(hostWhite)
            }
            "BYE" -> BtPacket.Bye
            "BSREADY" -> BtPacket.BsReady
            "BSSHOT" -> {
                val parts = line.split('|', limit = 2)
                val pos = parts.getOrNull(1)?.let(::parseCoord10) ?: return null
                BtPacket.BsShot(pos.first, pos.second)
            }
            "BSRES" -> {
                val parts = line.split('|', limit = 4)
                if (parts.size < 3) return null
                val pos = parseCoord10(parts[1]) ?: return null
                val outcome = parts[2]
                if (outcome != "MISS" && outcome != "HIT" && outcome != "SUNK" && outcome != "WIN") return null
                val sunkTokens = parts.getOrNull(3).orEmpty().split(';').filter { it.isNotBlank() }
                val sunk = sunkTokens.map { parseCoord10(it) ?: return null }
                BtPacket.BsShotResult(pos.first, pos.second, outcome, sunk)
            }
            "BSREVEAL" -> {
                val parts = line.split('|', limit = 2)
                if (parts.size != 2) return null
                BtPacket.BsRevealFleet(parts[1])
            }
            else -> null
        }
    }

    private fun parseCoord(raw: String): Pair<Int, Int>? {
        val comma = raw.indexOf(',')
        if (comma <= 0 || comma >= raw.lastIndex) return null
        val r = raw.substring(0, comma).toIntOrNull() ?: return null
        val c = raw.substring(comma + 1).toIntOrNull() ?: return null
        if (r !in 0..7 || c !in 0..7) return null
        return r to c
    }

    private fun parseCoord10(raw: String): Pair<Int, Int>? {
        val comma = raw.indexOf(',')
        if (comma <= 0 || comma >= raw.lastIndex) return null
        val r = raw.substring(0, comma).toIntOrNull() ?: return null
        val c = raw.substring(comma + 1).toIntOrNull() ?: return null
        if (r !in 0..9 || c !in 0..9) return null
        return r to c
    }
}

fun btRuntimePermissions(): Array<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    arrayOf(
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_ADVERTISE
    )
} else {
    emptyArray()
}

fun btScanExtraPermissions(): Array<String> = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
} else {
    emptyArray()
}

fun hasBtRuntimePermissions(context: Context): Boolean = btRuntimePermissions().all {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
}

fun hasBtScanExtraPermissions(context: Context): Boolean = btScanExtraPermissions().all {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
}

class BluetoothDuelManager(
    private val appContext: Context,
    val gameType: BtGameType
) {
    var connectionState by mutableStateOf(BtConnectionState.IDLE)
        private set
    var role by mutableStateOf(BtRole.NONE)
        private set
    var peerName by mutableStateOf<String?>(null)
        private set
    var peerAddress by mutableStateOf<String?>(null)
        private set
    var statusMessage by mutableStateOf<String?>(null)
    var pairedDevices by mutableStateOf<List<BtDeviceItem>>(emptyList())
        private set
    var discoveredDevices by mutableStateOf<List<BtDeviceItem>>(emptyList())
        private set
    var isScanning by mutableStateOf(false)
        private set
    var hasActiveMatch by mutableStateOf(false)
        private set
    var hostPlaysWhite by mutableStateOf(true)

    // Онлайн-режим через BakaBacker Online Relay (WebSocket)
    var isOnlineSession by mutableStateOf(false)
        private set
    var onlineRoomCode by mutableStateOf<String?>(null)
        private set
    var onlineRooms by mutableStateOf<List<OnlineRoomInfo>>(emptyList())
        private set
    var isLoadingOnlineRooms by mutableStateOf(false)
        private set
    var onlineServerAddress by mutableStateOf(OnlineServerConfig.getServerAddress(appContext))
        private set

    var onPacketReceived: ((BtPacket) -> Unit)? = null
    var onHostStateRequested: (() -> String)? = null
    var onConnectedFresh: ((hostPlaysWhite: Boolean) -> Unit)? = null
    var onConnectedReconnect: ((hostPlaysWhite: Boolean, statePayload: String) -> Unit)? = null

    private val bluetoothAdapter: BluetoothAdapter?
        get() = (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var transportJob: Job? = null
    private var serverSocket: BluetoothServerSocket? = null
    private var activeSocket: BluetoothSocket? = null
    private var activeWriter: BufferedWriter? = null
    private var activeRelay: OnlineRelayClient? = null
    private var roomListClient: OnlineRelayClient? = null
    @Volatile private var onlinePeerId: String? = null
    @Volatile private var onlineHandshakeDone: Boolean = false
    private var lastOnlineHostName: String = "Хост"
    private var lastOnlineIsPublic: Boolean = true
    private var lastOnlineRoomCode: String? = null
    private var lastOnlineGuestName: String = "Игрок"
    private val writeLock = Any()

    @Volatile
    private var intentionalClose = false

    private var scanReceiverRegistered = false
    private val scanReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    if (!hasBtRuntimePermissions(appContext)) return
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val addr = device?.address ?: return
                    val paired = pairedDevices.any { it.address == addr }
                    if (paired) return
                    val devName = runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Устройство $addr"
                    if (discoveredDevices.none { it.address == addr }) {
                        discoveredDevices = discoveredDevices + BtDeviceItem(devName, addr, isPaired = false)
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    isScanning = false
                    unregisterScanReceiver()
                }
            }
        }
    }

    fun isBluetoothSupported(): Boolean = bluetoothAdapter != null

    fun isBluetoothEnabled(): Boolean = runCatching { bluetoothAdapter?.isEnabled == true }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    fun refreshPairedDevices() {
        val adapter = bluetoothAdapter ?: run {
            pairedDevices = emptyList()
            return
        }
        if (!hasBtRuntimePermissions(appContext) || !isBluetoothEnabled()) {
            pairedDevices = emptyList()
            return
        }
        val bonded = runCatching { adapter.bondedDevices }.getOrNull().orEmpty()
        pairedDevices = bonded.map { dev ->
            val name = runCatching { dev.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Bluetooth (${dev.address})"
            BtDeviceItem(name = name, address = dev.address, isPaired = true)
        }.sortedBy { it.name.lowercase() }
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        val adapter = bluetoothAdapter ?: return
        if (!hasBtRuntimePermissions(appContext) || !hasBtScanExtraPermissions(appContext) || !isBluetoothEnabled()) {
            statusMessage = "Недостаточно разрешений или выключен Bluetooth"
            return
        }
        stopScan()
        discoveredDevices = emptyList()
        registerScanReceiver()
        val started = runCatching { adapter.startDiscovery() }.getOrDefault(false)
        isScanning = started
        if (!started) {
            unregisterScanReceiver()
            statusMessage = "Не удалось запустить поиск устройств"
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        val adapter = bluetoothAdapter
        if (adapter != null && hasBtRuntimePermissions(appContext)) {
            runCatching {
                if (adapter.isDiscovering) adapter.cancelDiscovery()
            }
        }
        isScanning = false
        unregisterScanReceiver()
    }

    private fun registerScanReceiver() {
        if (scanReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        ContextCompat.registerReceiver(appContext, scanReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        scanReceiverRegistered = true
    }

    private fun unregisterScanReceiver() {
        if (!scanReceiverRegistered) return
        runCatching { appContext.unregisterReceiver(scanReceiver) }
        scanReceiverRegistered = false
    }

    @SuppressLint("MissingPermission")
    fun startHosting(colorChoice: BtColorChoice, isReconnect: Boolean = false) {
        val adapter = bluetoothAdapter ?: return
        if (!hasBtRuntimePermissions(appContext) || !isBluetoothEnabled()) {
            statusMessage = "Включите Bluetooth и выдайте разрешения"
            return
        }
        stopScan()
        closeSocketsQuietly(markIntentional = true)
        transportJob?.cancel()
        isOnlineSession = false
        onlineRoomCode = null

        if (!isReconnect) {
            hostPlaysWhite = when (colorChoice) {
                BtColorChoice.WHITE -> true
                BtColorChoice.BLACK -> false
                BtColorChoice.RANDOM -> Random.nextBoolean()
            }
            hasActiveMatch = false
        }
        role = BtRole.HOST
        connectionState = BtConnectionState.HOSTING
        statusMessage = if (isReconnect) "Ожидание переподключения соперника..." else "Комната создана. Ждём подключения..."

        transportJob = ioScope.launch {
            var srv: BluetoothServerSocket? = null
            try {
                srv = runCatching {
                    adapter.listenUsingRfcommWithServiceRecord(BT_SERVICE_NAME, BT_DUEL_UUID)
                }.getOrElse {
                    adapter.listenUsingInsecureRfcommWithServiceRecord(BT_SERVICE_NAME, BT_DUEL_UUID)
                }
                serverSocket = srv

                while (true) {
                    val client = srv?.accept() ?: break
                    val ok = handleIncomingClient(client, isReconnect)
                    if (ok) {
                        runCatching { srv.close() }
                        if (serverSocket === srv) serverSocket = null
                        break
                    }
                }
            } catch (e: IOException) {
                if (!intentionalClose) {
                    withContext(Dispatchers.Main) {
                        connectionState = if (hasActiveMatch) BtConnectionState.DISCONNECTED else BtConnectionState.IDLE
                        if (!hasActiveMatch) role = BtRole.NONE
                        statusMessage = "Не удалось открыть комнату Bluetooth"
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun handleIncomingClient(client: BluetoothSocket, isReconnect: Boolean): Boolean {
        val reader = BufferedReader(InputStreamReader(client.inputStream, Charsets.UTF_8))
        val writer = BufferedWriter(OutputStreamWriter(client.outputStream, Charsets.UTF_8))
        val firstLine = runCatching { reader.readLine() }.getOrNull()
        val packet = firstLine?.let { BtProtocol.decode(it) }
        if (packet !is BtPacket.Join) {
            runCatching { client.close() }
            return false
        }
        if (packet.game != gameType) {
            runCatching {
                writer.write(BtProtocol.encode(BtPacket.Mismatch(gameType)))
                writer.newLine()
                writer.flush()
            }
            runCatching { client.close() }
            withContext(Dispatchers.Main) {
                statusMessage = "Соперник пытался войти из игры «${packet.game.title}»"
            }
            return false
        }

        val statePayload = if (isReconnect) {
            withContext(Dispatchers.Main) { onHostStateRequested?.invoke().orEmpty() }
        } else {
            ""
        }

        writer.write(BtProtocol.encode(BtPacket.Hello(gameType, hostPlaysWhite, isReconnect, statePayload)))
        writer.newLine()
        writer.flush()

        val remoteName = runCatching { client.remoteDevice.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Соперник"
        val remoteAddr = runCatching { client.remoteDevice.address }.getOrNull()

        activeSocket = client
        synchronized(writeLock) { activeWriter = writer }
        intentionalClose = false

        withContext(Dispatchers.Main) {
            peerName = remoteName
            peerAddress = remoteAddr
            connectionState = BtConnectionState.CONNECTED
            hasActiveMatch = true
            statusMessage = null
            if (isReconnect) {
                onConnectedReconnect?.invoke(hostPlaysWhite, statePayload)
            } else {
                onConnectedFresh?.invoke(hostPlaysWhite)
            }
        }

        readLoop(reader)
        return true
    }

    @SuppressLint("MissingPermission")
    fun connectToDevice(address: String, displayName: String, isReconnect: Boolean = false) {
        val adapter = bluetoothAdapter ?: return
        if (!hasBtRuntimePermissions(appContext) || !isBluetoothEnabled()) {
            statusMessage = "Включите Bluetooth и выдайте разрешения"
            return
        }
        stopScan()
        closeSocketsQuietly(markIntentional = true)
        transportJob?.cancel()
        isOnlineSession = false
        onlineRoomCode = null

        role = BtRole.GUEST
        peerAddress = address
        peerName = displayName
        if (!isReconnect) hasActiveMatch = false
        connectionState = BtConnectionState.CONNECTING
        statusMessage = "Подключение к $displayName..."

        transportJob = ioScope.launch {
            var socket: BluetoothSocket? = null
            try {
                runCatching { if (adapter.isDiscovering) adapter.cancelDiscovery() }
                val device = adapter.getRemoteDevice(address)
                val secure = device.createRfcommSocketToServiceRecord(BT_DUEL_UUID)
                socket = try {
                    secure.connect()
                    secure
                } catch (_: IOException) {
                    runCatching { secure.close() }
                    device.createInsecureRfcommSocketToServiceRecord(BT_DUEL_UUID).also {
                        it.connect()
                    }
                }

                val writer = BufferedWriter(OutputStreamWriter(socket.outputStream, Charsets.UTF_8))
                val reader = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))

                writer.write(BtProtocol.encode(BtPacket.Join(gameType)))
                writer.newLine()
                writer.flush()

                val responseLine = reader.readLine()
                    ?: throw IOException("Соединение закрыто до рукопожатия")
                val response = BtProtocol.decode(responseLine)
                    ?: throw IOException("Неверный ответ от хоста")

                if (response is BtPacket.Mismatch) {
                    runCatching { socket.close() }
                    withContext(Dispatchers.Main) {
                        connectionState = if (hasActiveMatch) BtConnectionState.DISCONNECTED else BtConnectionState.IDLE
                        if (!hasActiveMatch) role = BtRole.NONE
                        statusMessage = "На другом телефоне открыта игра «${response.expectedGame.title}»"
                    }
                    return@launch
                }

                if (response !is BtPacket.Hello) {
                    throw IOException("Ожидалось приветствие хоста")
                }

                activeSocket = socket
                synchronized(writeLock) { activeWriter = writer }
                intentionalClose = false

                withContext(Dispatchers.Main) {
                    hostPlaysWhite = response.hostPlaysWhite
                    connectionState = BtConnectionState.CONNECTED
                    hasActiveMatch = true
                    statusMessage = null
                    if (response.isReconnect) {
                        onConnectedReconnect?.invoke(response.hostPlaysWhite, response.statePayload)
                    } else {
                        onConnectedFresh?.invoke(response.hostPlaysWhite)
                    }
                }

                readLoop(reader)
            } catch (_: IOException) {
                runCatching { socket?.close() }
                if (!intentionalClose) {
                    withContext(Dispatchers.Main) {
                        connectionState = if (hasActiveMatch) BtConnectionState.DISCONNECTED else BtConnectionState.IDLE
                        if (!hasActiveMatch) role = BtRole.NONE
                        statusMessage = if (hasActiveMatch) {
                            "Не удалось переподключиться к $displayName"
                        } else {
                            "Не удалось подключиться. Убедитесь, что соперник создал комнату"
                        }
                    }
                }
            }
        }
    }

    private suspend fun readLoop(reader: BufferedReader) {
        try {
            while (true) {
                val line = reader.readLine() ?: break
                val packet = BtProtocol.decode(line) ?: continue
                if (packet is BtPacket.Bye) {
                    intentionalClose = true
                    closeSocketsQuietly(markIntentional = true)
                    withContext(Dispatchers.Main) {
                        connectionState = if (hasActiveMatch) BtConnectionState.DISCONNECTED else BtConnectionState.IDLE
                        statusMessage = "Соперник отключился"
                    }
                    return
                }
                withContext(Dispatchers.Main) {
                    onPacketReceived?.invoke(packet)
                }
            }
            if (!intentionalClose) {
                withContext(Dispatchers.Main) {
                    connectionState = if (hasActiveMatch) BtConnectionState.DISCONNECTED else BtConnectionState.IDLE
                    statusMessage = "Соединение разорвано"
                }
            }
        } catch (_: IOException) {
            if (!intentionalClose) {
                withContext(Dispatchers.Main) {
                    connectionState = if (hasActiveMatch) BtConnectionState.DISCONNECTED else BtConnectionState.IDLE
                    statusMessage = "Соединение разорвано"
                }
            }
        } finally {
            closeSocketsQuietly(markIntentional = intentionalClose)
        }
    }

    fun updateOnlineServerAddress(raw: String) {
        onlineServerAddress = OnlineServerConfig.saveServerAddress(appContext, raw)
        refreshOnlineRooms()
    }

    fun resetOnlineServerAddress() {
        onlineServerAddress = OnlineServerConfig.resetServerAddress(appContext)
        refreshOnlineRooms()
    }

    fun refreshOnlineRooms() {
        runCatching { roomListClient?.close(sendLeave = false) }
        roomListClient = null
        isLoadingOnlineRooms = true
        val addr = onlineServerAddress
        roomListClient = OnlineRelayClient.fetchRoomsOnce(
            serverAddress = addr,
            game = gameType.name,
            onResult = { list ->
                ioScope.launch(Dispatchers.Main) {
                    onlineRooms = list
                    isLoadingOnlineRooms = false
                    roomListClient = null
                }
            },
            onFailure = { reason ->
                ioScope.launch(Dispatchers.Main) {
                    isLoadingOnlineRooms = false
                    roomListClient = null
                    if (connectionState == BtConnectionState.IDLE) {
                        statusMessage = reason
                    }
                }
            }
        )
    }

    fun startOnlineHosting(
        colorChoice: BtColorChoice,
        playerName: String,
        isPublic: Boolean = true,
        isReconnect: Boolean = false
    ) {
        stopScan()
        closeSocketsQuietly(markIntentional = true)
        transportJob?.cancel()

        GlobalLeaderboardManager.ensureLoaded(appContext)
        val auth = GlobalLeaderboardManager.authState
        val cleanName = if (auth.isLoggedIn) {
            auth.username
        } else {
            playerName.trim().take(20).ifEmpty { OnlineServerConfig.getPlayerName(appContext) }
        }
        val authToken = if (auth.isLoggedIn) auth.token else ""
        if (!auth.isLoggedIn) OnlineServerConfig.savePlayerName(appContext, cleanName)
        lastOnlineHostName = cleanName
        lastOnlineIsPublic = isPublic

        if (!isReconnect) {
            hostPlaysWhite = when (colorChoice) {
                BtColorChoice.WHITE -> true
                BtColorChoice.BLACK -> false
                BtColorChoice.RANDOM -> Random.nextBoolean()
            }
            hasActiveMatch = false
        }

        isOnlineSession = true
        onlineRoomCode = null
        onlinePeerId = null
        onlineHandshakeDone = false
        role = BtRole.HOST
        connectionState = BtConnectionState.HOSTING
        statusMessage = "Подключаемся к серверу Baka Backer..."

        val relay = OnlineRelayClient(onlineServerAddress)
        activeRelay = relay
        intentionalClose = false

        relay.onConnected = {
            relay.createRoom(gameType.name, cleanName, maxPlayers = 2, isPublic = isPublic, authToken = authToken)
        }

        relay.onRoomCreated = { code, _, _, _ ->
            ioScope.launch(Dispatchers.Main) {
                if (activeRelay !== relay) return@launch
                onlineRoomCode = code
                lastOnlineRoomCode = code
                statusMessage = if (isReconnect) {
                    "Комната #$code открыта. Сообщите код сопернику для возврата в партию."
                } else {
                    "Комната #$code создана. Передайте код другу или ждите входа из списка."
                }
            }
        }

        relay.onPeerJoined = { peerId, name, _, _ ->
            ioScope.launch(Dispatchers.Main) {
                if (activeRelay !== relay) return@launch
                onlinePeerId = peerId
                peerName = name.ifBlank { "Соперник" }
                peerAddress = onlineRoomCode
                statusMessage = "Вошёл $name, синхронизация..."
            }
        }

        relay.onMessage = { from, dataLine ->
            val packet = BtProtocol.decode(dataLine)
            if (packet != null) {
                if (!onlineHandshakeDone) {
                    if (packet is BtPacket.Join) {
                        if (packet.game != gameType) {
                            relay.sendPayload(from, BtProtocol.encode(BtPacket.Mismatch(gameType)))
                            ioScope.launch(Dispatchers.Main) {
                                if (activeRelay === relay) {
                                    statusMessage = "Соперник пытался войти из игры «${packet.game.title}»"
                                }
                            }
                        } else {
                            onlineHandshakeDone = true
                            onlinePeerId = from
                            ioScope.launch(Dispatchers.Main) {
                                if (activeRelay !== relay) return@launch
                                val statePayload = if (isReconnect) onHostStateRequested?.invoke().orEmpty() else ""
                                relay.sendPayload(
                                    from,
                                    BtProtocol.encode(BtPacket.Hello(gameType, hostPlaysWhite, isReconnect, statePayload))
                                )
                                connectionState = BtConnectionState.CONNECTED
                                hasActiveMatch = true
                                statusMessage = null
                                if (isReconnect) {
                                    onConnectedReconnect?.invoke(hostPlaysWhite, statePayload)
                                } else {
                                    onConnectedFresh?.invoke(hostPlaysWhite)
                                }
                            }
                        }
                    }
                } else if (packet is BtPacket.Bye) {
                    intentionalClose = true
                    closeSocketsQuietly(markIntentional = true)
                    ioScope.launch(Dispatchers.Main) {
                        connectionState = if (hasActiveMatch) BtConnectionState.DISCONNECTED else BtConnectionState.IDLE
                        if (!hasActiveMatch) role = BtRole.NONE
                        onlineRoomCode = null
                        statusMessage = "Соперник отключился"
                    }
                } else {
                    ioScope.launch(Dispatchers.Main) {
                        if (activeRelay === relay) onPacketReceived?.invoke(packet)
                    }
                }
            }
        }

        relay.onPeerLeft = { _, name, _ ->
            ioScope.launch(Dispatchers.Main) {
                if (activeRelay !== relay || intentionalClose) return@launch
                val wasInGame = onlineHandshakeDone
                onlineHandshakeDone = false
                onlinePeerId = null
                if (wasInGame && hasActiveMatch) {
                    connectionState = BtConnectionState.DISCONNECTED
                    statusMessage = "$name вышел из комнаты"
                } else {
                    connectionState = BtConnectionState.HOSTING
                    statusMessage = "Комната #${onlineRoomCode.orEmpty()} открыта. Ждём соперника..."
                }
            }
        }

        relay.onError = { code, expected ->
            val msg = OnlineServerConfig.localizedError(code, expected)
            closeSocketsQuietly(markIntentional = true)
            ioScope.launch(Dispatchers.Main) {
                connectionState = if (hasActiveMatch) BtConnectionState.DISCONNECTED else BtConnectionState.IDLE
                if (!hasActiveMatch) role = BtRole.NONE
                onlineRoomCode = null
                statusMessage = msg
            }
        }

        relay.onDisconnected = { reason ->
            ioScope.launch(Dispatchers.Main) {
                if (activeRelay !== relay) return@launch
                activeRelay = null
                onlinePeerId = null
                onlineHandshakeDone = false
                if (!intentionalClose) {
                    connectionState = if (hasActiveMatch) BtConnectionState.DISCONNECTED else BtConnectionState.IDLE
                    if (!hasActiveMatch) {
                        role = BtRole.NONE
                        onlineRoomCode = null
                    }
                    statusMessage = reason
                }
            }
        }

        relay.connectAsync()
    }

    fun joinOnlineRoom(code: String, playerName: String, isReconnect: Boolean = false) {
        val cleanCode = code.filter { it.isDigit() }
        if (cleanCode.length != 4) {
            statusMessage = "Введите 4-значный код комнаты"
            return
        }
        stopScan()
        closeSocketsQuietly(markIntentional = true)
        transportJob?.cancel()

        GlobalLeaderboardManager.ensureLoaded(appContext)
        val auth = GlobalLeaderboardManager.authState
        val cleanName = if (auth.isLoggedIn) {
            auth.username
        } else {
            playerName.trim().take(20).ifEmpty { OnlineServerConfig.getPlayerName(appContext) }
        }
        val authToken = if (auth.isLoggedIn) auth.token else ""
        if (!auth.isLoggedIn) OnlineServerConfig.savePlayerName(appContext, cleanName)
        lastOnlineRoomCode = cleanCode
        lastOnlineGuestName = cleanName

        isOnlineSession = true
        onlineRoomCode = cleanCode
        onlinePeerId = "host"
        onlineHandshakeDone = false
        role = BtRole.GUEST
        peerAddress = cleanCode
        peerName = "Комната #$cleanCode"
        if (!isReconnect) hasActiveMatch = false
        connectionState = BtConnectionState.CONNECTING
        statusMessage = "Подключение к комнате #$cleanCode..."

        val relay = OnlineRelayClient(onlineServerAddress)
        activeRelay = relay
        intentionalClose = false

        relay.onConnected = {
            relay.joinRoom(cleanCode, gameType.name, cleanName, authToken = authToken)
        }

        relay.onRoomJoined = { roomCode, _, hostName, _, _ ->
            ioScope.launch(Dispatchers.Main) {
                if (activeRelay !== relay) return@launch
                onlineRoomCode = roomCode
                peerName = hostName.ifBlank { "Хост" }
                peerAddress = roomCode
                statusMessage = "Вошли к $hostName, рукопожатие..."
            }
            relay.sendPayload("host", BtProtocol.encode(BtPacket.Join(gameType)))
        }

        relay.onMessage = { _, dataLine ->
            val packet = BtProtocol.decode(dataLine)
            if (packet != null) {
                if (!onlineHandshakeDone) {
                    when (packet) {
                        is BtPacket.Mismatch -> {
                            closeSocketsQuietly(markIntentional = true)
                            ioScope.launch(Dispatchers.Main) {
                                connectionState = if (hasActiveMatch) BtConnectionState.DISCONNECTED else BtConnectionState.IDLE
                                if (!hasActiveMatch) role = BtRole.NONE
                                onlineRoomCode = null
                                statusMessage = "В комнате открыта другая игра: «${packet.expectedGame.title}»"
                            }
                        }
                        is BtPacket.Hello -> {
                            onlineHandshakeDone = true
                            ioScope.launch(Dispatchers.Main) {
                                if (activeRelay !== relay) return@launch
                                hostPlaysWhite = packet.hostPlaysWhite
                                connectionState = BtConnectionState.CONNECTED
                                hasActiveMatch = true
                                statusMessage = null
                                if (packet.isReconnect) {
                                    onConnectedReconnect?.invoke(packet.hostPlaysWhite, packet.statePayload)
                                } else {
                                    onConnectedFresh?.invoke(packet.hostPlaysWhite)
                                }
                            }
                        }
                        else -> Unit
                    }
                } else if (packet is BtPacket.Bye) {
                    intentionalClose = true
                    closeSocketsQuietly(markIntentional = true)
                    ioScope.launch(Dispatchers.Main) {
                        connectionState = if (hasActiveMatch) BtConnectionState.DISCONNECTED else BtConnectionState.IDLE
                        if (!hasActiveMatch) role = BtRole.NONE
                        onlineRoomCode = null
                        statusMessage = "Соперник отключился"
                    }
                } else {
                    ioScope.launch(Dispatchers.Main) {
                        if (activeRelay === relay) onPacketReceived?.invoke(packet)
                    }
                }
            }
        }

        relay.onRoomClosed = { _ ->
            closeSocketsQuietly(markIntentional = true)
            ioScope.launch(Dispatchers.Main) {
                connectionState = if (hasActiveMatch) BtConnectionState.DISCONNECTED else BtConnectionState.IDLE
                if (!hasActiveMatch) {
                    role = BtRole.NONE
                    onlineRoomCode = null
                }
                statusMessage = "Хост закрыл комнату"
            }
        }

        relay.onError = { codeErr, expected ->
            val msg = OnlineServerConfig.localizedError(codeErr, expected)
            closeSocketsQuietly(markIntentional = true)
            ioScope.launch(Dispatchers.Main) {
                connectionState = if (hasActiveMatch) BtConnectionState.DISCONNECTED else BtConnectionState.IDLE
                if (!hasActiveMatch) {
                    role = BtRole.NONE
                    onlineRoomCode = null
                }
                statusMessage = msg
            }
        }

        relay.onDisconnected = { reason ->
            ioScope.launch(Dispatchers.Main) {
                if (activeRelay !== relay) return@launch
                activeRelay = null
                onlinePeerId = null
                onlineHandshakeDone = false
                if (!intentionalClose) {
                    connectionState = if (hasActiveMatch) BtConnectionState.DISCONNECTED else BtConnectionState.IDLE
                    if (!hasActiveMatch) {
                        role = BtRole.NONE
                        onlineRoomCode = null
                    }
                    statusMessage = reason
                }
            }
        }

        relay.connectAsync()
    }

    fun reconnectLastOnlineSession() {
        if (role == BtRole.HOST) {
            startOnlineHosting(BtColorChoice.WHITE, lastOnlineHostName, lastOnlineIsPublic, isReconnect = true)
        } else {
            val code = lastOnlineRoomCode ?: peerAddress ?: return
            joinOnlineRoom(code, lastOnlineGuestName, isReconnect = true)
        }
    }

    fun sendPacket(packet: BtPacket) {
        val encoded = BtProtocol.encode(packet)
        val relay = activeRelay
        if (relay != null) {
            val target = if (role == BtRole.HOST) (onlinePeerId ?: "all") else "host"
            relay.sendPayload(target, encoded)
            return
        }
        ioScope.launch {
            synchronized(writeLock) {
                val w = activeWriter ?: return@launch
                runCatching {
                    w.write(encoded)
                    w.newLine()
                    w.flush()
                }
            }
        }
    }

    fun disconnect(sendBye: Boolean = true, resetMatch: Boolean = true) {
        stopScan()
        intentionalClose = true
        val prevRelay = activeRelay
        val prevPeer = onlinePeerId
        val prevRole = role
        activeRelay = null
        onlinePeerId = null
        onlineHandshakeDone = false
        runCatching { roomListClient?.close(sendLeave = false) }
        roomListClient = null

        val prevWriter = synchronized(writeLock) {
            val w = activeWriter
            activeWriter = null
            w
        }
        val prevSock = activeSocket
        val prevServer = serverSocket
        activeSocket = null
        serverSocket = null
        transportJob?.cancel()
        transportJob = null

        if (prevRelay != null) {
            if (sendBye) {
                val target = if (prevRole == BtRole.HOST) (prevPeer ?: "all") else "host"
                runCatching { prevRelay.sendPayload(target, BtProtocol.encode(BtPacket.Bye)) }
            }
            prevRelay.close(sendLeave = true)
        }

        ioScope.launch {
            if (sendBye && prevWriter != null) {
                runCatching {
                    prevWriter.write(BtProtocol.encode(BtPacket.Bye))
                    prevWriter.newLine()
                    prevWriter.flush()
                }
            }
            runCatching { prevSock?.close() }
            runCatching { prevServer?.close() }
        }

        connectionState = BtConnectionState.IDLE
        onlineRoomCode = null
        if (resetMatch) {
            hasActiveMatch = false
            isOnlineSession = false
            role = BtRole.NONE
            peerName = null
            peerAddress = null
            statusMessage = null
        }
    }

    fun dispose() {
        stopScan()
        runCatching { roomListClient?.close(sendLeave = false) }
        roomListClient = null
        closeSocketsQuietly(markIntentional = true)
        ioScope.cancel()
    }

    private fun closeSocketsQuietly(markIntentional: Boolean) {
        if (markIntentional) intentionalClose = true
        val prevRelay = activeRelay
        activeRelay = null
        onlinePeerId = null
        onlineHandshakeDone = false
        prevRelay?.close(sendLeave = markIntentional)
        synchronized(writeLock) { activeWriter = null }
        runCatching { activeSocket?.close() }
        runCatching { serverSocket?.close() }
        activeSocket = null
        serverSocket = null
    }
}

@Composable
fun BluetoothLobbyPanel(
    manager: BluetoothDuelManager,
    accent: Color,
    onAccent: Color,
    cardBg: Color,
    frameBg: Color,
    textPrimary: Color,
    textMuted: Color,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedTabOnline by remember { mutableStateOf(true) } // 0 = Онлайн (по умолчанию), 1 = Bluetooth
    var hasPermissions by remember { mutableStateOf(hasBtRuntimePermissions(context)) }
    var btEnabled by remember { mutableStateOf(manager.isBluetoothEnabled()) }
    var selectedColorChoice by remember { mutableStateOf(BtColorChoice.RANDOM) }
    var pendingActionAfterPerm by remember { mutableStateOf<String?>(null) }

    val accountAuth = GlobalLeaderboardManager.authState
    LaunchedEffect(Unit) { GlobalLeaderboardManager.ensureLoaded(context) }
    var playerName by remember { mutableStateOf(OnlineServerConfig.getPlayerName(context)) }
    val effectivePlayerName = if (accountAuth.isLoggedIn) accountAuth.username else playerName
    var roomCodeInput by remember { mutableStateOf("") }
    var isPublicRoom by remember { mutableStateOf(true) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasPermissions = hasBtRuntimePermissions(context)
        btEnabled = manager.isBluetoothEnabled()
        if (hasPermissions && btEnabled) {
            manager.refreshPairedDevices()
            if (pendingActionAfterPerm == "SCAN" && hasBtScanExtraPermissions(context)) {
                manager.startScan()
            }
        }
        pendingActionAfterPerm = null
    }

    val scanPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (hasBtRuntimePermissions(context) && hasBtScanExtraPermissions(context)) {
            manager.startScan()
        }
    }

    val enableBtLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        btEnabled = res.resultCode == Activity.RESULT_OK || manager.isBluetoothEnabled()
        if (btEnabled && hasPermissions) {
            manager.refreshPairedDevices()
        }
    }

    LaunchedEffect(selectedTabOnline, hasPermissions, btEnabled) {
        if (selectedTabOnline) {
            if (manager.connectionState == BtConnectionState.IDLE) {
                manager.refreshOnlineRooms()
            }
        } else if (hasPermissions && btEnabled) {
            manager.refreshPairedDevices()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Переключатель «Онлайн / Bluetooth»
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(cardBg)
                .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                Triple(true, "Онлайн", Icons.Rounded.Public),
                Triple(false, "Bluetooth", Icons.Rounded.Bluetooth)
            ).forEach { (isOnlineTab, title, icon) ->
                val sel = selectedTabOnline == isOnlineTab
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (sel) accent else Color.Transparent)
                        .clickable {
                            if (selectedTabOnline != isOnlineTab) {
                                if (manager.connectionState != BtConnectionState.IDLE) {
                                    manager.disconnect(sendBye = false, resetMatch = true)
                                }
                                selectedTabOnline = isOnlineTab
                            }
                        }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (sel) onAccent else textMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = title,
                        fontSize = 13.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        color = if (sel) onAccent else textMuted
                    )
                }
            }
        }

        if (selectedTabOnline) {
            // Статус сервера (проверка по клику) и ник игрока
            Surface(shape = RoundedCornerShape(14.dp), color = cardBg, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ServerStatusBar(
                        accent = accent,
                        textPrimary = textPrimary,
                        textMuted = textMuted,
                        onChecked = { online ->
                            if (online && manager.connectionState == BtConnectionState.IDLE) {
                                manager.refreshOnlineRooms()
                            }
                        }
                    )
                    if (accountAuth.isLoggedIn) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(accent.copy(alpha = 0.12f))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Verified, null, tint = accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(accountAuth.username, color = textPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                Text("Ник аккаунта • управление в левой панели", color = textMuted, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = playerName,
                            onValueChange = {
                                playerName = it.take(20)
                                OnlineServerConfig.savePlayerName(context, playerName)
                            },
                            label = { Text("Гостевой ник") },
                            supportingText = { Text("Ники зарегистрированных аккаунтов недоступны гостям") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            manager.statusMessage?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = msg,
                        color = textPrimary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }

            // Карточка Хоста (Онлайн)
            Surface(shape = RoundedCornerShape(16.dp), color = cardBg, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.MeetingRoom, null, tint = accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Создать комнату (Хост)", color = textPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    }

                    if (manager.connectionState == BtConnectionState.HOSTING && manager.isOnlineSession) {
                        val roomCode = manager.onlineRoomCode
                        if (roomCode != null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = accent.copy(alpha = 0.16f),
                                border = BorderStroke(1.5.dp, accent.copy(alpha = 0.6f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Код комнаты", color = textMuted, style = MaterialTheme.typography.labelSmall)
                                        Text(
                                            text = roomCode.toCharArray().joinToString(" "),
                                            color = textPrimary,
                                            fontSize = 28.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = 2.sp
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText("room_code", roomCode))
                                            Toast.makeText(context, "Код $roomCode скопирован", Toast.LENGTH_SHORT).show()
                                        }
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Копир.", fontSize = 12.sp)
                                    }
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.2.dp, color = accent)
                            Spacer(Modifier.width(10.dp))
                            val chosenLabel = if (manager.gameType == BtGameType.BATTLESHIP) {
                                if (manager.hostPlaysWhite) "Первым: Вы" else "Первым: Соперник"
                            } else {
                                if (manager.hostPlaysWhite) "Вы: Белые" else "Вы: Чёрные"
                            }
                            Text(
                                text = "Ждём соперника ($chosenLabel)...",
                                color = textPrimary,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        OutlinedButton(
                            onClick = { manager.disconnect(sendBye = false, resetMatch = true) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Закрыть комнату")
                        }
                    } else {
                        Text(
                            text = if (manager.gameType == BtGameType.BATTLESHIP) "Кто ходит первым" else "Ваш цвет в партии",
                            color = textMuted,
                            style = MaterialTheme.typography.labelSmall
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(frameBg.copy(alpha = 0.5f))
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            BtColorChoice.entries.forEach { choice ->
                                val sel = choice == selectedColorChoice
                                val chipTitle = if (manager.gameType == BtGameType.BATTLESHIP) {
                                    when (choice) {
                                        BtColorChoice.WHITE -> "Я (Хост)"
                                        BtColorChoice.BLACK -> "Соперник"
                                        BtColorChoice.RANDOM -> "Случайно"
                                    }
                                } else choice.title
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (sel) accent else Color.Transparent)
                                        .clickable { selectedColorChoice = choice }
                                        .padding(vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = chipTitle,
                                        fontSize = 12.sp,
                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                        color = if (sel) onAccent else textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Открытая комната", color = textPrimary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                Text(
                                    text = if (isPublicRoom) "Видна всем в списке комнат" else "Вход только по 4-значному коду",
                                    color = textMuted,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            Switch(checked = isPublicRoom, onCheckedChange = { isPublicRoom = it })
                        }

                        Button(
                            onClick = {
                                manager.startOnlineHosting(
                                    colorChoice = selectedColorChoice,
                                    playerName = effectivePlayerName,
                                    isPublic = isPublicRoom,
                                    isReconnect = false
                                )
                            },
                            enabled = manager.connectionState == BtConnectionState.IDLE,
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Public, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Создать онлайн-комнату", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Карточка Гостя (Войти по коду + Открытые комнаты)
            Surface(shape = RoundedCornerShape(16.dp), color = cardBg, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Public, null, tint = accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Войти в комнату", color = textPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = { manager.refreshOnlineRooms() },
                            enabled = !manager.isLoadingOnlineRooms,
                            modifier = Modifier.size(32.dp)
                        ) {
                            if (manager.isLoadingOnlineRooms) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                            } else {
                                Icon(Icons.Rounded.Refresh, "Обновить список", tint = accent, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    if (manager.connectionState == BtConnectionState.CONNECTING && manager.isOnlineSession) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Подключение к #${manager.onlineRoomCode.orEmpty()}...",
                                color = textPrimary,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { manager.disconnect(sendBye = false, resetMatch = true) }) {
                                Text("Отмена")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = roomCodeInput,
                            onValueChange = { raw -> roomCodeInput = raw.filter { it.isDigit() }.take(4) },
                            label = { Text("Код (4 цифры)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { manager.joinOnlineRoom(roomCodeInput, effectivePlayerName) },
                            enabled = roomCodeInput.length == 4 && manager.connectionState == BtConnectionState.IDLE,
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent)
                        ) {
                            Text("Войти")
                        }
                    }

                    HorizontalDivider(color = textMuted.copy(alpha = 0.2f))

                    Text("Открытые комнаты (${manager.gameType.title})", color = textMuted, style = MaterialTheme.typography.labelSmall)

                    if (manager.onlineRooms.isEmpty()) {
                        Text(
                            text = if (manager.isLoadingOnlineRooms) {
                                "Загружаем список комнат..."
                            } else {
                                "Открытых комнат пока нет. Создайте свою или введите 4-значный код друга."
                            },
                            color = textMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        manager.onlineRooms.forEachIndexed { idx, room ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = manager.connectionState == BtConnectionState.IDLE) {
                                        manager.joinOnlineRoom(room.code, effectivePlayerName)
                                    }
                                    .padding(vertical = 8.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.15f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Person, null, tint = accent, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = room.hostName,
                                        color = textPrimary,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Код #${room.code} • ${room.players}/${room.maxPlayers}",
                                        color = textMuted,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                Text(
                                    text = "Войти",
                                    color = accent,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (idx < manager.onlineRooms.lastIndex) {
                                HorizontalDivider(color = textMuted.copy(alpha = 0.18f))
                            }
                        }
                    }
                }
            }
            return@Column
        }

        if (!manager.isBluetoothSupported()) {
            Surface(shape = RoundedCornerShape(16.dp), color = cardBg, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.BluetoothDisabled, null, tint = textMuted, modifier = Modifier.size(40.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("Bluetooth не поддерживается на этом устройстве", color = textPrimary, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                }
            }
            return@Column
        }

        if (!hasPermissions) {
            Surface(shape = RoundedCornerShape(16.dp), color = cardBg, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Bluetooth, null, tint = accent, modifier = Modifier.size(40.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("Нужен доступ к Bluetooth", color = textPrimary, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text("Чтобы создать комнату или подключиться к другу рядом, разрешите доступ к устройствам поблизости.", color = textMuted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = { permLauncher.launch(btRuntimePermissions()) },
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent)
                    ) {
                        Text("Разрешить Bluetooth")
                    }
                }
            }
            return@Column
        }

        if (!btEnabled) {
            Surface(shape = RoundedCornerShape(16.dp), color = cardBg, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.BluetoothDisabled, null, tint = accent, modifier = Modifier.size(40.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("Bluetooth выключен", color = textPrimary, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text("Включите Bluetooth на обоих телефонах для игры в «${manager.gameType.title}».", color = textMuted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = {
                            enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent)
                    ) {
                        Text("Включить Bluetooth")
                    }
                }
            }
            return@Column
        }

        manager.statusMessage?.let { msg ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = accent.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = msg,
                    color = textPrimary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                )
            }
        }

        // Карточка Хоста (Создать игру)
        Surface(shape = RoundedCornerShape(16.dp), color = cardBg, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.BluetoothConnected, null, tint = accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Создать игру (Хост)", color = textPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                }

                if (manager.connectionState == BtConnectionState.HOSTING) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.2.dp, color = accent)
                        Spacer(Modifier.width(10.dp))
                        val chosenLabel = if (manager.gameType == BtGameType.BATTLESHIP) {
                            if (manager.hostPlaysWhite) "Первым: Вы" else "Первым: Соперник"
                        } else {
                            if (manager.hostPlaysWhite) "Вы: Белые" else "Вы: Чёрные"
                        }
                        Text("Ждём соперника ($chosenLabel)...", color = textPrimary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FilledTonalButton(
                            onClick = {
                                val discIntent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                                    putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 180)
                                }
                                runCatching { context.startActivity(discIntent) }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Visibility, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Видимость", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { manager.disconnect(sendBye = false, resetMatch = true) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Отмена", maxLines = 1)
                        }
                    }
                } else {
                    Text(
                        text = if (manager.gameType == BtGameType.BATTLESHIP) "Кто ходит первым" else "Ваш цвет в партии",
                        color = textMuted,
                        style = MaterialTheme.typography.labelSmall
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(frameBg.copy(alpha = 0.5f))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        BtColorChoice.entries.forEach { choice ->
                            val sel = choice == selectedColorChoice
                            val chipTitle = if (manager.gameType == BtGameType.BATTLESHIP) {
                                when (choice) {
                                    BtColorChoice.WHITE -> "Я (Хост)"
                                    BtColorChoice.BLACK -> "Соперник"
                                    BtColorChoice.RANDOM -> "Случайно"
                                }
                            } else choice.title
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (sel) accent else Color.Transparent)
                                    .clickable { selectedColorChoice = choice }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = chipTitle,
                                    fontSize = 12.sp,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                    color = if (sel) onAccent else textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { manager.startHosting(selectedColorChoice, isReconnect = false) },
                            enabled = manager.connectionState == BtConnectionState.IDLE,
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Создать комнату", maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = {
                                val discIntent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                                    putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 180)
                                }
                                runCatching { context.startActivity(discIntent) }
                            }
                        ) {
                            Icon(Icons.Rounded.Visibility, null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // Карточка Гостя (Подключиться)
        Surface(shape = RoundedCornerShape(16.dp), color = cardBg, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.AutoMirrored.Rounded.BluetoothSearching, null, tint = accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Подключиться (Гость)", color = textPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    IconButton(onClick = { manager.refreshPairedDevices() }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Refresh, "Обновить", tint = textMuted, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    FilledTonalButton(
                        onClick = {
                            if (manager.isScanning) {
                                manager.stopScan()
                            } else if (!hasBtScanExtraPermissions(context)) {
                                scanPermLauncher.launch(btScanExtraPermissions())
                            } else {
                                manager.startScan()
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Search, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (manager.isScanning) "Стоп" else "Поиск рядом", fontSize = 12.sp, maxLines = 1)
                    }
                }

                if (manager.connectionState == BtConnectionState.CONNECTING) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                        Spacer(Modifier.width(10.dp))
                        Text("Подключение к ${manager.peerName ?: "устройству"}...", color = textPrimary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { manager.disconnect(sendBye = false, resetMatch = true) }) {
                            Text("Отмена")
                        }
                    }
                }

                if (manager.isScanning) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 1.8.dp, color = accent)
                        Spacer(Modifier.width(8.dp))
                        Text("Ищем устройства поблизости...", color = textMuted, style = MaterialTheme.typography.labelSmall)
                    }
                }

                Text("Сопряжённые устройства", color = textMuted, style = MaterialTheme.typography.labelSmall)
                if (manager.pairedDevices.isEmpty()) {
                    Text(
                        text = "Нет сопряжённых устройств. Нажмите «Поиск рядом» или выполните сопряжение в настройках Bluetooth.",
                        color = textMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    manager.pairedDevices.forEachIndexed { idx, dev ->
                        BtDeviceRow(
                            device = dev,
                            accent = accent,
                            textPrimary = textPrimary,
                            textMuted = textMuted,
                            enabled = manager.connectionState == BtConnectionState.IDLE || manager.connectionState == BtConnectionState.HOSTING,
                            onClick = { manager.connectToDevice(dev.address, dev.name, isReconnect = false) }
                        )
                        if (idx < manager.pairedDevices.lastIndex) {
                            HorizontalDivider(color = textMuted.copy(alpha = 0.18f))
                        }
                    }
                }

                if (manager.discoveredDevices.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text("Найденные рядом", color = accent, style = MaterialTheme.typography.labelSmall)
                    manager.discoveredDevices.forEachIndexed { idx, dev ->
                        BtDeviceRow(
                            device = dev,
                            accent = accent,
                            textPrimary = textPrimary,
                            textMuted = textMuted,
                            enabled = manager.connectionState == BtConnectionState.IDLE || manager.connectionState == BtConnectionState.HOSTING,
                            onClick = { manager.connectToDevice(dev.address, dev.name, isReconnect = false) }
                        )
                        if (idx < manager.discoveredDevices.lastIndex) {
                            HorizontalDivider(color = textMuted.copy(alpha = 0.18f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BtDeviceRow(
    device: BtDeviceItem,
    accent: Color,
    textPrimary: Color,
    textMuted: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Person, null, tint = accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(device.name, color = textPrimary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(device.address, color = textMuted, style = MaterialTheme.typography.labelSmall)
        }
        Text(
            text = if (device.isPaired) "Подкл." else "Войти",
            color = accent,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun BluetoothDisconnectOverlay(
    manager: BluetoothDuelManager,
    accent: Color,
    onAccent: Color,
    cardBg: Color,
    screenBg: Color,
    textPrimary: Color,
    textMuted: Color,
    onExitToLobby: () -> Unit
) {
    val isWaiting = (manager.role == BtRole.HOST && manager.connectionState == BtConnectionState.HOSTING) ||
        (manager.role == BtRole.GUEST && manager.connectionState == BtConnectionState.CONNECTING)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(8.dp))
            .background(screenBg.copy(alpha = 0.88f))
            .clickable(enabled = false) { },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cardBg,
            border = BorderStroke(1.5.dp, accent.copy(alpha = 0.65f)),
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .padding(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isWaiting) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp, color = accent)
                } else {
                    Icon(
                        imageVector = if (manager.isOnlineSession) Icons.Rounded.CloudOff else Icons.Rounded.BluetoothDisabled,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(36.dp)
                    )
                }
                Text(
                    text = if (isWaiting) {
                        if (manager.role == BtRole.HOST) {
                            val codeSuffix = manager.onlineRoomCode?.let { " (#$it)" }.orEmpty()
                            "Ждём переподключения$codeSuffix..."
                        } else {
                            "Переподключение..."
                        }
                    } else {
                        "Соединение разорвано"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = textPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = manager.statusMessage
                        ?: "Позиция на доске сохранена. После восстановления связи партия продолжится.",
                    style = MaterialTheme.typography.bodySmall,
                    color = textMuted,
                    textAlign = TextAlign.Center
                )

                if (!isWaiting) {
                    val canGuestReconnect = manager.role == BtRole.GUEST && manager.peerAddress != null
                    if (manager.role == BtRole.HOST || canGuestReconnect) {
                        Button(
                            onClick = {
                                if (manager.isOnlineSession) {
                                    manager.reconnectLastOnlineSession()
                                } else if (manager.role == BtRole.HOST) {
                                    manager.startHosting(BtColorChoice.WHITE, isReconnect = true)
                                } else {
                                    val addr = manager.peerAddress
                                    if (addr != null) {
                                        manager.connectToDevice(addr, manager.peerName ?: "Соперник", isReconnect = true)
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (manager.role == BtRole.HOST) "Ждать переподключения" else "Переподключиться")
                        }
                    }
                }

                OutlinedButton(
                    onClick = onExitToLobby,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Выйти в лобби")
                }
            }
        }
    }
}
