package com.myplayer.app

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SettingsBluetooth
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.SwapHoriz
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate as drawRotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

// Уникальный SDP UUID специально для многопользовательской комнаты Дурака
private val DURAK_BT_UUID: UUID = UUID.fromString("8f3d9a10-4c6b-4e21-9b5f-7a1c2e4d8b36")
private const val DURAK_BT_SERVICE_NAME = "BakaBackerDurakRoom"
private const val DURAK_PREFS = "baka_backer_durak_prefs"

// ==================== Сериализация сообщений для Онлайн / Bluetooth комнаты ====================

private object DurakWireCodec {
    fun encodeLobby(members: List<DurakLobbyMember>, targetPlayerId: Int): String {
        val arr = JSONArray()
        for (m in members) {
            arr.put(JSONObject().apply {
                put("id", m.id)
                put("name", m.name)
                put("bot", m.isBot)
                put("host", m.isHost)
                put("conn", m.connected)
            })
        }
        return JSONObject().apply {
            put("t", "LOBBY")
            put("you", targetPlayerId)
            put("members", arr)
        }.toString()
    }

    fun decodeLobby(obj: JSONObject): Pair<Int, List<DurakLobbyMember>> {
        val you = obj.optInt("you", 1)
        val arr = obj.optJSONArray("members") ?: JSONArray()
        val list = ArrayList<DurakLobbyMember>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list.add(
                DurakLobbyMember(
                    id = o.optInt("id", i),
                    name = o.optString("name", "Игрок"),
                    isBot = o.optBoolean("bot", false),
                    isHost = o.optBoolean("host", false),
                    connected = o.optBoolean("conn", true)
                )
            )
        }
        return you to list
    }

    fun encodeState(view: DurakClientView): String {
        val playersArr = JSONArray()
        for (p in view.players) {
            playersArr.put(JSONObject().apply {
                put("id", p.id)
                put("n", p.name)
                put("c", p.cardCount)
                put("b", p.isBot)
                put("o", p.isOut)
                put("fp", p.finishPlace)
                put("ps", p.hasPassed)
                put("cn", p.connected)
                if (p.bubbleText.isNotEmpty()) put("bt", p.bubbleText)
                if (p.bubbleType.isNotEmpty()) put("by", p.bubbleType)
                if (p.bubbleSeq > 0) put("bs", p.bubbleSeq)
            })
        }
        val handArr = JSONArray().apply { view.myHand.forEach { put(it.encode()) } }
        val tableArr = JSONArray()
        for (pair in view.table) {
            tableArr.put(JSONObject().apply {
                put("a", pair.attack.encode())
                pair.defense?.let { put("d", it.encode()) }
                put("ab", pair.attackById)
                if (pair.defenseById >= 0) put("db", pair.defenseById)
                if (pair.isTransfer) put("tr", true)
            })
        }
        val ev = view.lastEvent
        val evObj = JSONObject().apply {
            put("sq", ev.seq)
            put("tp", ev.type.name)
            put("ac", ev.actorId)
            ev.card?.let { put("cd", it.encode()) }
            put("sl", ev.slotIndex)
            if (ev.isDefense) put("df", true)
            if (ev.isTransfer) put("tr", true)
            if (ev.boutCards.isNotEmpty()) {
                put("bc", JSONArray().apply {
                    for (bc in ev.boutCards) {
                        put(JSONObject().apply {
                            put("c", bc.card.encode())
                            put("s", bc.slotIndex)
                            if (bc.isDefense) put("d", true)
                        })
                    }
                })
            }
            if (ev.draws.isNotEmpty()) {
                put("dw", JSONArray().apply {
                    for (d in ev.draws) {
                        put(JSONObject().apply {
                            put("p", d.playerId)
                            put("n", d.count)
                            if (d.cardsForViewer.isNotEmpty()) {
                                put("cs", JSONArray().apply { d.cardsForViewer.forEach { put(it.encode()) } })
                            }
                        })
                    }
                })
            }
        }
        return JSONObject().apply {
            put("t", "STATE")
            put("ph", view.phase.name)
            put("sv", view.stateVersion)
            put("you", view.localPlayerId)
            put("pl", playersArr)
            put("hd", handArr)
            put("tb", tableArr)
            put("ts", view.trumpSuit.code)
            view.trumpCard?.let { put("tc", it.encode()) }
            put("dk", view.deckCount)
            put("ds", view.discardCount)
            put("att", view.attackerId)
            put("def", view.defenderId)
            put("tk", view.defenderTaking)
            put("mb", view.maxBoutCards)
            if (view.loserId != null) put("ls", view.loserId)
            put("dr", view.isDraw)
            put("rn", view.roundNumber)
            put("rd", view.rules.deckSize.count)
            put("rv", view.rules.variant.name)
            put("rt", view.rules.throwInRule.name)
            put("ev", evObj)
        }.toString()
    }

    fun decodeState(obj: JSONObject): DurakClientView {
        val pArr = obj.optJSONArray("pl") ?: JSONArray()
        val players = ArrayList<DurakPublicPlayer>(pArr.length())
        for (i in 0 until pArr.length()) {
            val o = pArr.optJSONObject(i) ?: continue
            players.add(
                DurakPublicPlayer(
                    id = o.optInt("id", i),
                    name = o.optString("n", "Игрок"),
                    cardCount = o.optInt("c", 0),
                    isBot = o.optBoolean("b", false),
                    isOut = o.optBoolean("o", false),
                    finishPlace = o.optInt("fp", 0),
                    hasPassed = o.optBoolean("ps", false),
                    connected = o.optBoolean("cn", true),
                    bubbleText = o.optString("bt", ""),
                    bubbleType = o.optString("by", ""),
                    bubbleSeq = o.optInt("bs", 0)
                )
            )
        }
        val hArr = obj.optJSONArray("hd") ?: JSONArray()
        val hand = ArrayList<DurakCard>(hArr.length())
        for (i in 0 until hArr.length()) {
            DurakCard.decode(hArr.optString(i))?.let { hand.add(it) }
        }
        val tArr = obj.optJSONArray("tb") ?: JSONArray()
        val table = ArrayList<DurakTablePair>(tArr.length())
        for (i in 0 until tArr.length()) {
            val o = tArr.optJSONObject(i) ?: continue
            val att = DurakCard.decode(o.optString("a")) ?: continue
            val def = o.optString("d", "").takeIf { it.isNotBlank() }?.let { DurakCard.decode(it) }
            table.add(
                DurakTablePair(
                    attack = att,
                    defense = def,
                    attackById = o.optInt("ab", -1),
                    defenseById = o.optInt("db", -1),
                    isTransfer = o.optBoolean("tr", false)
                )
            )
        }
        val rules = DurakRulesConfig(
            deckSize = DurakDeckSize.fromCount(obj.optInt("rd", 36)),
            variant = DurakGameVariant.fromName(obj.optString("rv", "PODKIDNOY")),
            throwInRule = DurakThrowInRule.fromName(obj.optString("rt", "ALL"))
        )
        val evObj = obj.optJSONObject("ev")
        val lastEvent = if (evObj != null) {
            val bcArr = evObj.optJSONArray("bc") ?: JSONArray()
            val boutCards = ArrayList<DurakTableCardSnapshot>(bcArr.length())
            for (i in 0 until bcArr.length()) {
                val bo = bcArr.optJSONObject(i) ?: continue
                val c = DurakCard.decode(bo.optString("c")) ?: continue
                boutCards.add(DurakTableCardSnapshot(c, bo.optInt("s", 0), bo.optBoolean("d", false)))
            }
            val dwArr = evObj.optJSONArray("dw") ?: JSONArray()
            val draws = ArrayList<DurakDrawDelta>(dwArr.length())
            for (i in 0 until dwArr.length()) {
                val dwObj = dwArr.optJSONObject(i) ?: continue
                val csArr = dwObj.optJSONArray("cs") ?: JSONArray()
                val viewerCards = ArrayList<DurakCard>(csArr.length())
                for (j in 0 until csArr.length()) {
                    DurakCard.decode(csArr.optString(j))?.let { viewerCards.add(it) }
                }
                draws.add(DurakDrawDelta(dwObj.optInt("p", -1), dwObj.optInt("n", 0), viewerCards))
            }
            DurakAnimEvent(
                seq = evObj.optInt("sq", 0),
                type = DurakAnimEventType.entries.firstOrNull { it.name == evObj.optString("tp") } ?: DurakAnimEventType.NONE,
                actorId = evObj.optInt("ac", -1),
                card = evObj.optString("cd", "").takeIf { it.isNotBlank() }?.let { DurakCard.decode(it) },
                slotIndex = evObj.optInt("sl", -1),
                isDefense = evObj.optBoolean("df", false),
                isTransfer = evObj.optBoolean("tr", false),
                boutCards = boutCards,
                draws = draws
            )
        } else {
            DurakAnimEvent()
        }
        return DurakClientView(
            phase = DurakPhase.entries.firstOrNull { it.name == obj.optString("ph") } ?: DurakPhase.PLAYING,
            stateVersion = obj.optInt("sv", 0),
            localPlayerId = obj.optInt("you", 0),
            players = players,
            myHand = hand,
            table = table,
            trumpSuit = DurakSuit.fromCode(obj.optString("ts", "H")) ?: DurakSuit.HEARTS,
            trumpCard = obj.optString("tc", "").takeIf { it.isNotBlank() }?.let { DurakCard.decode(it) },
            deckCount = obj.optInt("dk", 0),
            discardCount = obj.optInt("ds", 0),
            attackerId = obj.optInt("att", 0),
            defenderId = obj.optInt("def", 1),
            defenderTaking = obj.optBoolean("tk", false),
            maxBoutCards = obj.optInt("mb", 6),
            loserId = if (obj.has("ls")) obj.optInt("ls") else null,
            isDraw = obj.optBoolean("dr", false),
            roundNumber = obj.optInt("rn", 1),
            rules = rules,
            lastEvent = lastEvent
        )
    }

    fun encodeAction(
        type: String,
        card: DurakCard? = null,
        slot: Int = -1,
        name: String? = null,
        expectedVersion: Int = -1
    ): String {
        return JSONObject().apply {
            put("t", type)
            card?.let { put("c", it.encode()) }
            if (slot >= 0) put("slot", slot)
            name?.let { put("name", it) }
            if (expectedVersion >= 0) put("v", expectedVersion)
        }.toString()
    }
}

// ==================== Многоклиентский Bluetooth-хаб (1 Хост + до 5 Гостей) ====================

class DurakBtMultiHub(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val btManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? get() = btManager?.adapter
    private val ioExecutor = Executors.newCachedThreadPool()

    private class ClientLink(
        val playerId: Int,
        var name: String,
        val socket: BluetoothSocket? = null,
        val writer: BufferedWriter? = null,
        val onlinePeerId: String? = null
    ) {
        val sendLock = Any()
        @Volatile var alive: Boolean = true
    }

    var role by mutableStateOf(DurakBtRole.NONE)
        private set
    var statusMessage by mutableStateOf("Выберите роль: создать стол или войти")
        private set
    var isConnectedToHost by mutableStateOf(false)
        private set
    var lobbyMembers by mutableStateOf<List<DurakLobbyMember>>(emptyList())
        private set
    var bondedDevices by mutableStateOf<List<Pair<String, String>>>(emptyList()) // (name, address)
        private set
    var localPlayerId by mutableIntStateOf(0)
        private set

    // Онлайн-режим через BakaBacker Online Relay (2–6 игроков + боты)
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

    // Коллбэки в контроллер экрана (всегда вызываются на Main Thread)
    var onHostReceivedAction: ((playerId: Int, json: JSONObject) -> Unit)? = null
    var onHostClientDisconnected: ((playerId: Int) -> Unit)? = null
    var onGuestReceivedState: ((DurakClientView) -> Unit)? = null

    private var serverSocket: BluetoothServerSocket? = null
    private val hostClients = ConcurrentHashMap<Int, ClientLink>()
    private val onlinePeerToPlayerId = ConcurrentHashMap<String, Int>()
    private var nextPlayerId = 1
    private var hostName = "Хост"
    private var hostBotCount = 0
    private var hostMatchStarted = false

    private var guestSocket: BluetoothSocket? = null
    private var guestWriter: BufferedWriter? = null
    private val guestSendLock = Any()
    private var onlineRelay: OnlineRelayClient? = null
    private var roomListClient: OnlineRelayClient? = null
    @Volatile private var closed = false

    fun hasBtPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun isBluetoothEnabled(): Boolean = runCatching { adapter?.isEnabled == true }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    fun refreshBondedDevices() {
        if (!hasBtPermissions()) {
            bondedDevices = emptyList()
            return
        }
        val list = runCatching {
            adapter?.bondedDevices
                ?.map { dev -> (dev.name?.takeIf { it.isNotBlank() } ?: dev.address) to dev.address }
                ?.sortedBy { it.first.lowercase() }
                ?: emptyList()
        }.getOrDefault(emptyList())
        bondedDevices = list
    }

    @SuppressLint("MissingPermission")
    fun startHosting(playerName: String) {
        stopAll()
        val bt = adapter
        if (bt == null || !bt.isEnabled) {
            statusMessage = "Включите Bluetooth на устройстве"
            return
        }
        if (!hasBtPermissions()) {
            statusMessage = "Нужны разрешения Bluetooth"
            return
        }

        closed = false
        role = DurakBtRole.HOST
        localPlayerId = 0
        hostName = playerName.trim().ifEmpty { "Хост" }
        hostBotCount = 0
        hostMatchStarted = false
        nextPlayerId = 1
        rebuildAndBroadcastLobby()
        statusMessage = "Стол открыт! Ждём друзей по Bluetooth..."

        ioExecutor.execute {
            try {
                val ss = bt.listenUsingRfcommWithServiceRecord(DURAK_BT_SERVICE_NAME, DURAK_BT_UUID)
                serverSocket = ss
                while (!closed && role == DurakBtRole.HOST) {
                    val socket = try {
                        ss.accept()
                    } catch (_: Exception) {
                        break
                    }
                    if (closed || hostMatchStarted || (1 + hostClients.size + hostBotCount) >= DURAK_MAX_PLAYERS) {
                        runCatching { socket.close() }
                        continue
                    }
                    val assignedId = nextPlayerId++
                    val fallbackName = runCatching { socket.remoteDevice?.name }.getOrNull()
                        ?.takeIf { it.isNotBlank() } ?: "Игрок ${assignedId + 1}"
                    val writer = BufferedWriter(OutputStreamWriter(socket.outputStream, Charsets.UTF_8))
                    val link = ClientLink(assignedId, fallbackName, socket, writer)
                    hostClients[assignedId] = link

                    mainHandler.post {
                        statusMessage = "Подключился: $fallbackName (всего ${1 + hostClients.size + hostBotCount})"
                        rebuildAndBroadcastLobby()
                    }
                    startHostReaderFor(link)
                }
            } catch (e: Exception) {
                mainHandler.post {
                    if (role == DurakBtRole.HOST) {
                        statusMessage = "Ошибка Bluetooth-сервера: ${e.message ?: "недоступен"}"
                    }
                }
            }
        }
    }

    private fun startHostReaderFor(link: ClientLink) {
        val sock = link.socket ?: return
        ioExecutor.execute {
            try {
                val reader = BufferedReader(InputStreamReader(sock.inputStream, Charsets.UTF_8))
                while (link.alive && !closed) {
                    val line = reader.readLine() ?: break
                    val json = runCatching { JSONObject(line) }.getOrNull() ?: continue
                    val type = json.optString("t")
                    if (type == "HELLO") {
                        val clean = json.optString("name").trim().take(18)
                        if (clean.isNotBlank()) link.name = clean
                        mainHandler.post { rebuildAndBroadcastLobby() }
                    } else {
                        mainHandler.post { onHostReceivedAction?.invoke(link.playerId, json) }
                    }
                }
            } catch (_: Exception) {
            } finally {
                link.alive = false
                runCatching { sock.close() }
                hostClients.remove(link.playerId)
                mainHandler.post {
                    if (hostMatchStarted) {
                        onHostClientDisconnected?.invoke(link.playerId)
                    } else if (role == DurakBtRole.HOST) {
                        statusMessage = "${link.name} покинул лобби"
                        rebuildAndBroadcastLobby()
                    }
                }
            }
        }
    }

    fun setHostBotCount(newCount: Int) {
        if (role != DurakBtRole.HOST || hostMatchStarted) return
        val maxBots = (DURAK_MAX_PLAYERS - 1 - hostClients.size).coerceAtLeast(0)
        hostBotCount = newCount.coerceIn(0, maxBots)
        rebuildAndBroadcastLobby()
    }

    fun markHostMatchStarted(started: Boolean) {
        hostMatchStarted = started
    }

    private fun rebuildAndBroadcastLobby() {
        val list = buildList {
            add(DurakLobbyMember(id = 0, name = hostName, isBot = false, isHost = true, connected = true))
            hostClients.values.sortedBy { it.playerId }.forEach { link ->
                add(DurakLobbyMember(id = link.playerId, name = link.name, isBot = false, isHost = false, connected = link.alive))
            }
            repeat(hostBotCount) { idx ->
                add(DurakLobbyMember(id = 100 + idx, name = "Бот ${idx + 1}", isBot = true, isHost = false, connected = true))
            }
        }
        lobbyMembers = list
        for (link in hostClients.values) {
            val payload = DurakWireCodec.encodeLobby(list, link.playerId)
            sendToClientLink(link, payload)
        }
    }

    fun broadcastMatchState(engine: DurakMatchEngine) {
        if (role != DurakBtRole.HOST) return
        for (link in hostClients.values) {
            val view = engine.buildClientViewFor(link.playerId)
            val payload = DurakWireCodec.encodeState(view)
            sendToClientLink(link, payload)
        }
    }

    private fun sendToClientLink(link: ClientLink, line: String) {
        if (!link.alive) return
        val peerId = link.onlinePeerId
        if (peerId != null) {
            onlineRelay?.sendPayload(peerId, line)
            return
        }
        val writer = link.writer ?: return
        ioExecutor.execute {
            synchronized(link.sendLock) {
                runCatching {
                    writer.write(line)
                    writer.newLine()
                    writer.flush()
                }.onFailure {
                    link.alive = false
                    runCatching { link.socket?.close() }
                }
            }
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
        roomListClient = OnlineRelayClient.fetchRoomsOnce(
            serverAddress = onlineServerAddress,
            game = "DURAK",
            onResult = { list ->
                mainHandler.post {
                    onlineRooms = list
                    isLoadingOnlineRooms = false
                    roomListClient = null
                }
            },
            onFailure = { reason ->
                mainHandler.post {
                    isLoadingOnlineRooms = false
                    roomListClient = null
                    if (role == DurakBtRole.NONE) {
                        statusMessage = reason
                    }
                }
            }
        )
    }

    fun startOnlineHosting(playerName: String, isPublic: Boolean = true) {
        stopAll()
        GlobalLeaderboardManager.ensureLoaded(appContext)
        val auth = GlobalLeaderboardManager.authState
        val authToken = if (auth.isLoggedIn) auth.token else ""

        closed = false
        isOnlineSession = true
        onlineRoomCode = null
        role = DurakBtRole.HOST
        localPlayerId = 0
        hostName = if (auth.isLoggedIn) auth.username else playerName.trim().take(18).ifEmpty { "Хост" }
        if (!auth.isLoggedIn) OnlineServerConfig.savePlayerName(appContext, hostName)
        hostBotCount = 0
        hostMatchStarted = false
        nextPlayerId = 1
        rebuildAndBroadcastLobby()
        statusMessage = "Подключаемся к серверу Baka Backer..."

        val relay = OnlineRelayClient(onlineServerAddress)
        onlineRelay = relay

        relay.onConnected = {
            relay.createRoom("DURAK", hostName, maxPlayers = DURAK_MAX_PLAYERS, isPublic = isPublic, authToken = authToken)
        }

        relay.onRoomCreated = { code, _, _, _ ->
            mainHandler.post {
                if (onlineRelay !== relay) return@post
                onlineRoomCode = code
                statusMessage = "Онлайн-стол #$code открыт! Ждём друзей (2–6)..."
            }
        }

        relay.onPeerJoined = { peerId, name, _, _ ->
            if (!closed && role == DurakBtRole.HOST && !hostMatchStarted &&
                (1 + hostClients.size + hostBotCount) < DURAK_MAX_PLAYERS
            ) {
                val assignedId = nextPlayerId++
                val cleanPeerName = name.trim().take(18).ifBlank { "Игрок ${assignedId + 1}" }
                val link = ClientLink(
                    playerId = assignedId,
                    name = cleanPeerName,
                    onlinePeerId = peerId
                )
                hostClients[assignedId] = link
                onlinePeerToPlayerId[peerId] = assignedId
                mainHandler.post {
                    if (onlineRelay !== relay) return@post
                    statusMessage = "Подключился: $cleanPeerName (всего ${1 + hostClients.size + hostBotCount})"
                    rebuildAndBroadcastLobby()
                }
            }
        }

        relay.onMessage = { from, line ->
            val pid = onlinePeerToPlayerId[from]
            val link = if (pid != null) hostClients[pid] else null
            val json = runCatching { JSONObject(line) }.getOrNull()
            if (link != null && json != null) {
                val type = json.optString("t")
                if (type == "HELLO") {
                    val clean = json.optString("name").trim().take(18)
                    if (clean.isNotBlank()) link.name = clean
                    mainHandler.post {
                        if (onlineRelay === relay) rebuildAndBroadcastLobby()
                    }
                } else {
                    mainHandler.post {
                        if (onlineRelay === relay) onHostReceivedAction?.invoke(link.playerId, json)
                    }
                }
            }
        }

        relay.onPeerLeft = { peerId, _, _ ->
            val pid = onlinePeerToPlayerId.remove(peerId)
            val link = if (pid != null) hostClients.remove(pid) else null
            if (link != null) {
                link.alive = false
                mainHandler.post {
                    if (onlineRelay !== relay) return@post
                    if (hostMatchStarted) {
                        onHostClientDisconnected?.invoke(link.playerId)
                    } else if (role == DurakBtRole.HOST) {
                        statusMessage = "${link.name} покинул лобби"
                        rebuildAndBroadcastLobby()
                    }
                }
            }
        }

        relay.onError = { code, expected ->
            val msg = OnlineServerConfig.localizedError(code, expected)
            mainHandler.post {
                if (onlineRelay === relay) {
                    stopAll()
                    statusMessage = msg
                }
            }
        }

        relay.onDisconnected = { reason ->
            mainHandler.post {
                if (onlineRelay !== relay) return@post
                onlineRelay = null
                if (!closed) {
                    onlineRoomCode = null
                    role = DurakBtRole.NONE
                    isOnlineSession = false
                    lobbyMembers = emptyList()
                    hostClients.clear()
                    onlinePeerToPlayerId.clear()
                    statusMessage = reason
                }
            }
        }

        relay.connectAsync()
    }

    fun connectOnlineAsGuest(roomCode: String, myName: String) {
        val cleanCode = roomCode.filter { it.isDigit() }
        if (cleanCode.length != 4) {
            statusMessage = "Введите 4-значный код комнаты"
            return
        }
        stopAll()
        GlobalLeaderboardManager.ensureLoaded(appContext)
        val auth = GlobalLeaderboardManager.authState
        val authToken = if (auth.isLoggedIn) auth.token else ""

        closed = false
        isOnlineSession = true
        onlineRoomCode = cleanCode
        role = DurakBtRole.GUEST
        isConnectedToHost = false
        val cleanName = if (auth.isLoggedIn) auth.username else myName.trim().take(18).ifEmpty { "Гость" }
        if (!auth.isLoggedIn) OnlineServerConfig.savePlayerName(appContext, cleanName)
        statusMessage = "Подключаемся к столу #$cleanCode..."

        val relay = OnlineRelayClient(onlineServerAddress)
        onlineRelay = relay

        relay.onConnected = {
            relay.joinRoom(cleanCode, "DURAK", cleanName, authToken = authToken)
        }

        relay.onRoomJoined = { code, _, hostDisplayName, _, _ ->
            relay.sendPayload("host", DurakWireCodec.encodeAction("HELLO", name = cleanName))
            mainHandler.post {
                if (onlineRelay !== relay) return@post
                onlineRoomCode = code
                isConnectedToHost = true
                statusMessage = "За столом #$code ($hostDisplayName)! Ждём старт хоста..."
            }
        }

        relay.onMessage = { _, line ->
            val json = runCatching { JSONObject(line) }.getOrNull()
            if (json != null) {
                when (json.optString("t")) {
                    "LOBBY" -> {
                        val (you, members) = DurakWireCodec.decodeLobby(json)
                        mainHandler.post {
                            if (onlineRelay !== relay) return@post
                            localPlayerId = you
                            lobbyMembers = members
                            statusMessage = "В комнате #${onlineRoomCode.orEmpty()}: ${members.size} игроков. Ждём раздачу..."
                        }
                    }
                    "STATE" -> {
                        val view = DurakWireCodec.decodeState(json)
                        mainHandler.post {
                            if (onlineRelay !== relay) return@post
                            localPlayerId = view.localPlayerId
                            onGuestReceivedState?.invoke(view)
                        }
                    }
                }
            }
        }

        relay.onRoomClosed = { _ ->
            mainHandler.post {
                if (onlineRelay === relay) {
                    stopAll()
                    statusMessage = "Хост закрыл стол"
                }
            }
        }

        relay.onError = { code, expected ->
            val msg = OnlineServerConfig.localizedError(code, expected)
            mainHandler.post {
                if (onlineRelay === relay) {
                    stopAll()
                    statusMessage = msg
                }
            }
        }

        relay.onDisconnected = { reason ->
            mainHandler.post {
                if (onlineRelay !== relay) return@post
                onlineRelay = null
                isConnectedToHost = false
                if (!closed && role == DurakBtRole.GUEST) {
                    role = DurakBtRole.NONE
                    onlineRoomCode = null
                    isOnlineSession = false
                    statusMessage = reason
                }
            }
        }

        relay.connectAsync()
    }

    @SuppressLint("MissingPermission")
    fun connectAsGuest(deviceAddress: String, deviceName: String, myName: String) {
        stopAll()
        val bt = adapter
        if (bt == null || !bt.isEnabled) {
            statusMessage = "Включите Bluetooth"
            return
        }
        if (!hasBtPermissions()) {
            statusMessage = "Нужны разрешения Bluetooth"
            return
        }

        closed = false
        role = DurakBtRole.GUEST
        isConnectedToHost = false
        statusMessage = "Подключаемся к $deviceName..."

        ioExecutor.execute {
            try {
                runCatching { bt.cancelDiscovery() }
                val device: BluetoothDevice = bt.getRemoteDevice(deviceAddress)
                val socket = device.createRfcommSocketToServiceRecord(DURAK_BT_UUID)
                socket.connect()
                guestSocket = socket
                val writer = BufferedWriter(OutputStreamWriter(socket.outputStream, Charsets.UTF_8))
                guestWriter = writer

                val cleanName = myName.trim().ifEmpty { "Гость" }.take(18)
                sendGuestLine(DurakWireCodec.encodeAction("HELLO", name = cleanName))

                mainHandler.post {
                    isConnectedToHost = true
                    statusMessage = "Подключено к $deviceName! Ждём старт хоста..."
                }

                val reader = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))
                while (!closed && role == DurakBtRole.GUEST) {
                    val line = reader.readLine() ?: break
                    val json = runCatching { JSONObject(line) }.getOrNull() ?: continue
                    when (json.optString("t")) {
                        "LOBBY" -> {
                            val (you, members) = DurakWireCodec.decodeLobby(json)
                            mainHandler.post {
                                localPlayerId = you
                                lobbyMembers = members
                                statusMessage = "В комнате: ${members.size} игроков. Ждём раздачу..."
                            }
                        }
                        "STATE" -> {
                            val view = DurakWireCodec.decodeState(json)
                            mainHandler.post {
                                localPlayerId = view.localPlayerId
                                onGuestReceivedState?.invoke(view)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                mainHandler.post {
                    statusMessage = "Не удалось подключиться к $deviceName (${e.message ?: "хост не открыл стол"})"
                }
            } finally {
                runCatching { guestSocket?.close() }
                guestSocket = null
                guestWriter = null
                mainHandler.post {
                    if (role == DurakBtRole.GUEST) {
                        isConnectedToHost = false
                        if (!closed) {
                            statusMessage = "Соединение с хостом разорвано"
                        }
                    }
                }
            }
        }
    }

    fun sendGuestAction(type: String, card: DurakCard? = null, slot: Int = -1, expectedVersion: Int = -1) {
        if (role != DurakBtRole.GUEST || !isConnectedToHost) return
        sendGuestLine(DurakWireCodec.encodeAction(type, card, slot, expectedVersion = expectedVersion))
    }

    private fun sendGuestLine(line: String) {
        if (isOnlineSession) {
            onlineRelay?.sendPayload("host", line)
            return
        }
        val w = guestWriter ?: return
        ioExecutor.execute {
            synchronized(guestSendLock) {
                runCatching {
                    w.write(line)
                    w.newLine()
                    w.flush()
                }
            }
        }
    }

    fun stopAll() {
        closed = true
        hostMatchStarted = false
        val prevRelay = onlineRelay
        onlineRelay = null
        prevRelay?.close(sendLeave = true)
        runCatching { roomListClient?.close(sendLeave = false) }
        roomListClient = null
        onlinePeerToPlayerId.clear()

        runCatching { serverSocket?.close() }
        serverSocket = null
        hostClients.values.forEach { link ->
            link.alive = false
            runCatching { link.socket?.close() }
        }
        hostClients.clear()
        runCatching { guestSocket?.close() }
        guestSocket = null
        guestWriter = null
        role = DurakBtRole.NONE
        isConnectedToHost = false
        isOnlineSession = false
        onlineRoomCode = null
        lobbyMembers = emptyList()
    }

    fun dispose() {
        stopAll()
        runCatching { ioExecutor.shutdownNow() }
    }
}

// ==================== Палитра игрового стола ====================

data class DurakPalette(
    val screenBg: Color,
    val feltBg: Color,
    val feltCenterBg: Color,
    val feltBorder: Color,
    val barBg: Color,
    val cardFace: Color,
    val cardBorder: Color,
    val cardBack: Color,
    val cardBackAccent: Color,
    val redSuit: Color,
    val blackSuit: Color,
    val accent: Color,
    val onAccent: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val isNeon: Boolean
)

private fun buildDurakPalette(
    gameTheme: GameTheme,
    appTheme: AppTheme,
    amoledBlack: Boolean,
    secondaryTheme: AppTheme,
    vividTheme: Boolean
): DurakPalette {
    val scheme = appThemeColorScheme(appTheme, amoledBlack, vividTheme)
    val sec = secondaryTheme.previewAccentFor(amoledBlack, vividTheme)
    return when (gameTheme) {
        GameTheme.CLASSIC -> DurakPalette(
            screenBg = if (amoledBlack) Color.Black else Color(0xFF0A1610),
            feltBg = if (vividTheme) Color(0xFF09311B) else Color(0xFF0F3220),
            feltCenterBg = if (vividTheme) Color(0xFF135430) else Color(0xFF1A4F34),
            feltBorder = if (vividTheme) Color(0xFFFFD54F) else Color(0xFF478B64),
            barBg = if (amoledBlack) Color(0xFF0D1410) else Color(0xFF13261C),
            cardFace = Color(0xFFFDFBF7),
            cardBorder = Color(0xFFD5CCB8),
            cardBack = if (vividTheme) Color(0xFFC62828) else Color(0xFF9B2226),
            cardBackAccent = if (vividTheme) Color(0xFFFFD54F) else Color(0xFFE9C46A),
            redSuit = Color(0xFFD92638),
            blackSuit = Color(0xFF181A20),
            accent = if (vividTheme) Color(0xFFFFD54F) else Color(0xFFE9C46A),
            onAccent = Color(0xFF1B1506),
            textPrimary = Color(0xFFF1F7F3),
            textMuted = Color(0xFF9CB8A6),
            isNeon = false
        )
        GameTheme.NEON -> DurakPalette(
            screenBg = if (amoledBlack) Color.Black else Color(0xFF070912),
            feltBg = Color(0xFF0B0F1F),
            feltCenterBg = lerp(Color(0xFF131A33), scheme.primary, if (vividTheme) 0.14f else 0.09f),
            feltBorder = scheme.primary.copy(alpha = if (vividTheme) 0.82f else 0.55f),
            barBg = Color(0xFF12172A),
            cardFace = Color(0xFF161C32),
            cardBorder = scheme.primary.copy(alpha = 0.55f),
            cardBack = lerp(Color(0xFF181D36), sec, 0.36f),
            cardBackAccent = scheme.primary,
            redSuit = if (vividTheme) Color(0xFFFF2A55) else Color(0xFFFF4D6D),
            blackSuit = Color(0xFFEAF2FF),
            accent = scheme.primary,
            onAccent = scheme.onPrimary,
            textPrimary = Color(0xFFEAF0FF),
            textMuted = Color(0xFF909DBB),
            isNeon = true
        )
        GameTheme.SIMPLE -> DurakPalette(
            screenBg = if (amoledBlack) Color.Black else scheme.background,
            feltBg = scheme.surface,
            feltCenterBg = lerp(scheme.surface, scheme.primary, if (vividTheme) 0.10f else 0.05f),
            feltBorder = scheme.primary.copy(alpha = if (vividTheme) 0.62f else 0.32f),
            barBg = scheme.surfaceVariant.copy(alpha = 0.78f),
            cardFace = Color(0xFFFCFCFD),
            cardBorder = Color(0xFFD0D4DC),
            cardBack = lerp(scheme.surfaceVariant, scheme.primary, 0.48f),
            cardBackAccent = Color.White.copy(alpha = 0.75f),
            redSuit = Color(0xFFD92638),
            blackSuit = Color(0xFF18181B),
            accent = scheme.primary,
            onAccent = scheme.onPrimary,
            textPrimary = scheme.onBackground,
            textMuted = scheme.onSurfaceVariant,
            isNeon = false
        )
    }
}

// ==================== Экран игры «Дурак» ====================

@Composable
fun DurakScreen(
    currentTrack: AudioTrack?,
    isPlaying: Boolean,
    appTheme: AppTheme,
    amoledBlack: Boolean,
    gameTheme: GameTheme,
    gameSecondaryTheme: AppTheme,
    onSelectGameTheme: (GameTheme) -> Unit,
    onSelectGameSecondaryTheme: (AppTheme) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val vividTheme = LocalIsVividTheme.current
    val prefs = remember(context) { context.getSharedPreferences(DURAK_PREFS, Context.MODE_PRIVATE) }

    val palette = remember(gameTheme, appTheme, amoledBlack, gameSecondaryTheme, vividTheme) {
        buildDurakPalette(gameTheme, appTheme, amoledBlack, gameSecondaryTheme, vividTheme)
    }

    val engine = remember { DurakMatchEngine() }
    val btHub = remember { DurakBtMultiHub(context.applicationContext) }

    var playMode by remember { mutableStateOf(DurakPlayMode.SOLO_BOTS) }
    var soloBotCount by remember { mutableIntStateOf(2) } // 1..5 ботов (итого 2..6 игроков)
    var rulesConfig by remember {
        mutableStateOf(
            DurakRulesConfig(
                deckSize = DurakDeckSize.fromCount(prefs.getInt("durak_deck_size", 36)),
                variant = DurakGameVariant.fromName(prefs.getString("durak_variant", "PODKIDNOY") ?: "PODKIDNOY"),
                throwInRule = DurakThrowInRule.fromName(prefs.getString("durak_throw_rule", "ALL") ?: "ALL")
            )
        )
    }
    fun updateRules(newRules: DurakRulesConfig) {
        rulesConfig = newRules
        prefs.edit()
            .putInt("durak_deck_size", newRules.deckSize.count)
            .putString("durak_variant", newRules.variant.name)
            .putString("durak_throw_rule", newRules.throwInRule.name)
            .apply()
    }
    var playerName by remember {
        mutableStateOf(
            prefs.getString("durak_player_name", null)?.takeIf { it.isNotBlank() }
                ?: Build.MODEL.take(14).ifBlank { "Игрок" }
        )
    }
    var hasBtPerm by remember { mutableStateOf(btHub.hasBtPermissions()) }
    var viewState by remember { mutableStateOf(DurakClientView(phase = DurakPhase.LOBBY)) }
    var stateNonce by remember { mutableIntStateOf(0) }
    // Защита от двойной отправки хода в сетевом режиме и блокировка ходов бота во время полёта карт
    var pendingGuestActionVersion by remember { mutableIntStateOf(-1) }
    var isBoardTransitionBusy by remember { mutableStateOf(false) }

    val btPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    val btPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasBtPerm = btHub.hasBtPermissions()
        if (hasBtPerm) btHub.refreshBondedDevices()
    }

    fun syncFromAuthoritativeEngine() {
        viewState = engine.buildClientViewFor(0)
        if (playMode == DurakPlayMode.BLUETOOTH && btHub.role == DurakBtRole.HOST) {
            btHub.broadcastMatchState(engine)
        }
        stateNonce++
    }

    fun startSoloGame(bots: Int = soloBotCount) {
        btHub.stopAll()
        val cleanName = playerName.trim().ifEmpty { "Вы" }
        val members = buildList {
            add(DurakLobbyMember(id = 0, name = cleanName, isBot = false, isHost = true))
            repeat(bots.coerceIn(1, 5)) { i ->
                add(DurakLobbyMember(id = i + 1, name = "Бот ${i + 1}", isBot = true, isHost = false))
            }
        }
        pendingGuestActionVersion = -1
        engine.startNewMatch(members, rulesConfig)
        syncFromAuthoritativeEngine()
    }

    fun startBtHostMatch() {
        if (btHub.role != DurakBtRole.HOST || btHub.lobbyMembers.size < 2) return
        btHub.markHostMatchStarted(true)
        pendingGuestActionVersion = -1
        engine.startNewMatch(btHub.lobbyMembers, rulesConfig)
        syncFromAuthoritativeEngine()
    }

    fun canDispatchNow(): Boolean {
        if (isBoardTransitionBusy) return false
        if (playMode == DurakPlayMode.BLUETOOTH && btHub.role == DurakBtRole.GUEST) {
            if (pendingGuestActionVersion == viewState.stateVersion) return false
        }
        return true
    }

    fun dispatchAttackCard(card: DurakCard): Boolean {
        if (!canDispatchNow()) return false
        if (!viewState.canIPlayAttackCard(card)) return false
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (playMode == DurakPlayMode.BLUETOOTH && btHub.role == DurakBtRole.GUEST) {
            pendingGuestActionVersion = viewState.stateVersion
            btHub.sendGuestAction("PLAY", card = card, expectedVersion = viewState.stateVersion)
            return true
        }
        val res = engine.applyAction(DurakAction.Attack(viewState.localPlayerId, card))
        if (res is DurakMoveResult.Accepted) {
            syncFromAuthoritativeEngine()
            return true
        }
        return false
    }

    fun dispatchDefendCard(card: DurakCard, slotIndex: Int): Boolean {
        if (!canDispatchNow()) return false
        val targetSlot = if (slotIndex in viewState.table.indices && viewState.canIDefendSlot(card, slotIndex)) {
            slotIndex
        } else {
            viewState.table.indexOfFirst { it.defense == null && card.beats(it.attack, viewState.trumpSuit) }
        }
        if (targetSlot < 0) return false
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (playMode == DurakPlayMode.BLUETOOTH && btHub.role == DurakBtRole.GUEST) {
            pendingGuestActionVersion = viewState.stateVersion
            btHub.sendGuestAction("DEFEND", card = card, slot = targetSlot, expectedVersion = viewState.stateVersion)
            return true
        }
        val res = engine.applyAction(DurakAction.Defend(viewState.localPlayerId, card, targetSlot))
        if (res is DurakMoveResult.Accepted) {
            syncFromAuthoritativeEngine()
            return true
        }
        return false
    }

    fun dispatchTransferCard(card: DurakCard): Boolean {
        if (!canDispatchNow()) return false
        if (!viewState.canITransferCard(card)) return false
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (playMode == DurakPlayMode.BLUETOOTH && btHub.role == DurakBtRole.GUEST) {
            pendingGuestActionVersion = viewState.stateVersion
            btHub.sendGuestAction("TRANSFER", card = card, expectedVersion = viewState.stateVersion)
            return true
        }
        val res = engine.applyAction(DurakAction.Transfer(viewState.localPlayerId, card))
        if (res is DurakMoveResult.Accepted) {
            syncFromAuthoritativeEngine()
            return true
        }
        return false
    }

    fun dispatchTake() {
        if (!canDispatchNow() || !viewState.canIClickTake()) return
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (playMode == DurakPlayMode.BLUETOOTH && btHub.role == DurakBtRole.GUEST) {
            pendingGuestActionVersion = viewState.stateVersion
            btHub.sendGuestAction("TAKE", expectedVersion = viewState.stateVersion)
            return
        }
        if (engine.applyAction(DurakAction.Take(viewState.localPlayerId)) is DurakMoveResult.Accepted) {
            syncFromAuthoritativeEngine()
        }
    }

    fun dispatchPass() {
        if (!canDispatchNow() || !viewState.canIClickPass()) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (playMode == DurakPlayMode.BLUETOOTH && btHub.role == DurakBtRole.GUEST) {
            pendingGuestActionVersion = viewState.stateVersion
            btHub.sendGuestAction("PASS", expectedVersion = viewState.stateVersion)
            return
        }
        if (engine.applyAction(DurakAction.Pass(viewState.localPlayerId)) is DurakMoveResult.Accepted) {
            syncFromAuthoritativeEngine()
        }
    }

    // Привязываем колбэки хаба (Онлайн / Bluetooth) — все ходы идут через единый валидатор engine.applyAction
    DisposableEffect(btHub) {
        btHub.onHostReceivedAction = { playerId, json ->
            val expectedVer = json.optInt("v", -1)
            if (expectedVer >= 0 && expectedVer != engine.stateVersion) {
                // Игнорируем устаревший/дублированный пакет, но синхронизируем клиента при рассинхроне
                btHub.broadcastMatchState(engine)
            } else {
                val action: DurakAction? = when (json.optString("t")) {
                    "PLAY" -> DurakCard.decode(json.optString("c"))?.let { DurakAction.Attack(playerId, it) }
                    "DEFEND" -> DurakCard.decode(json.optString("c"))?.let {
                        DurakAction.Defend(playerId, it, json.optInt("slot", -1))
                    }
                    "TRANSFER" -> DurakCard.decode(json.optString("c"))?.let { DurakAction.Transfer(playerId, it) }
                    "TAKE" -> DurakAction.Take(playerId)
                    "PASS" -> DurakAction.Pass(playerId)
                    else -> null
                }
                if (action != null && engine.applyAction(action) is DurakMoveResult.Accepted) {
                    syncFromAuthoritativeEngine()
                }
            }
        }
        btHub.onHostClientDisconnected = { playerId ->
            engine.markPlayerDisconnectedAsBot(playerId)
            syncFromAuthoritativeEngine()
        }
        btHub.onGuestReceivedState = { incomingView ->
            pendingGuestActionVersion = -1
            viewState = incomingView
            stateNonce++
        }
        onDispose {
            btHub.dispose()
        }
    }

    // Сброс сетевого замка, если пакет потерялся (таймаут 2.5с)
    LaunchedEffect(pendingGuestActionVersion) {
        if (pendingGuestActionVersion >= 0) {
            delay(2500L)
            pendingGuestActionVersion = -1
        }
    }

    // Цикл ходов ботов (ждёт окончания активной фазы полёта/раздачи, чтобы не создавать race conditions!)
    LaunchedEffect(viewState.phase, stateNonce, playMode, btHub.role, isBoardTransitionBusy) {
        val isAuthoritative = playMode == DurakPlayMode.SOLO_BOTS || btHub.role == DurakBtRole.HOST
        if (!isAuthoritative || viewState.phase != DurakPhase.PLAYING || isBoardTransitionBusy) return@LaunchedEffect
        delay(560L)
        if (!isBoardTransitionBusy && engine.performSingleBotStep()) {
            syncFromAuthoritativeEngine()
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = palette.screenBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Верхняя панель
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        btHub.stopAll()
                        onClose()
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Закрыть", tint = palette.textPrimary)
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                    Text(
                        text = "Дурак",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    if (currentTrack != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = palette.accent
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = currentTrack.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (currentTrack != null) {
                    IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Музыка",
                            tint = palette.accent
                        )
                    }
                    IconButton(onClick = onSkipNext, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Следующий трек",
                            tint = palette.textMuted
                        )
                    }
                }
                if (playMode == DurakPlayMode.BLUETOOTH && btHub.role != DurakBtRole.NONE) {
                    IconButton(
                        onClick = {
                            btHub.stopAll()
                            viewState = DurakClientView(phase = DurakPhase.LOBBY)
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(Icons.Rounded.BluetoothDisabled, contentDescription = "Выйти из комнаты", tint = palette.textPrimary)
                    }
                }
                GameMenuIconButton(
                    currentTheme = gameTheme,
                    currentSecondaryTheme = gameSecondaryTheme,
                    amoledBlack = amoledBlack,
                    onSelectTheme = onSelectGameTheme,
                    onSelectSecondaryTheme = onSelectGameSecondaryTheme,
                    tint = palette.accent,
                    onRestart = {
                        if (playMode == DurakPlayMode.SOLO_BOTS) startSoloGame()
                        else startBtHostMatch()
                    },
                    restartLabel = "Раздать заново",
                    restartEnabled = viewState.phase != DurakPhase.LOBBY &&
                        (playMode == DurakPlayMode.SOLO_BOTS || btHub.role == DurakBtRole.HOST)
                )
            }

            // Переключатель режима (только в лобби, чтобы за столом было максимум места!)
            if (viewState.phase == DurakPhase.LOBBY) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .adaptiveContentWidth()
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.barBg)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DurakPlayMode.entries.forEach { m ->
                        val selected = m == playMode
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (selected) palette.accent else Color.Transparent)
                                .clickable {
                                    if (playMode != m) {
                                        playMode = m
                                        btHub.stopAll()
                                        viewState = DurakClientView(phase = DurakPhase.LOBBY)
                                        if (m == DurakPlayMode.BLUETOOTH && hasBtPerm) {
                                            btHub.refreshBondedDevices()
                                        }
                                    }
                                }
                                .padding(vertical = 7.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (m == DurakPlayMode.SOLO_BOTS) Icons.Rounded.SmartToy else Icons.Rounded.Bluetooth,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = if (selected) palette.onAccent else palette.textMuted
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = m.title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) palette.onAccent else palette.textMuted
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            } else {
                Spacer(Modifier.height(4.dp))
            }

            if (viewState.phase == DurakPhase.LOBBY) {
                if (playMode == DurakPlayMode.SOLO_BOTS) {
                    DurakSoloLobby(
                        playerName = playerName,
                        onNameChange = {
                            playerName = it.take(16)
                            prefs.edit().putString("durak_player_name", playerName).apply()
                        },
                        botCount = soloBotCount,
                        onSelectBotCount = { soloBotCount = it },
                        rules = rulesConfig,
                        onRulesChange = ::updateRules,
                        palette = palette,
                        onStart = { startSoloGame(soloBotCount) },
                        // На планшете лобби не растягивается на весь экран
                        modifier = Modifier.weight(1f).adaptiveContentWidth().fillMaxWidth()
                    )
                } else {
                    DurakBluetoothLobby(
                        btHub = btHub,
                        hasBtPerm = hasBtPerm,
                        playerName = playerName,
                        onNameChange = {
                            playerName = it.take(16)
                            prefs.edit().putString("durak_player_name", playerName).apply()
                        },
                        rules = rulesConfig,
                        onRulesChange = ::updateRules,
                        palette = palette,
                        onRequestPermissions = { btPermLauncher.launch(btPermissions) },
                        onMakeDiscoverable = {
                            runCatching {
                                val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                                    putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 180)
                                }
                                context.startActivity(intent)
                            }
                        },
                        onOpenBtSettings = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                            }
                        },
                        onStartHostMatch = ::startBtHostMatch,
                        modifier = Modifier.weight(1f).adaptiveContentWidth().fillMaxWidth()
                    )
                }
            } else {
                // Игровой стол Дурака
                DurakTableScreen(
                    view = viewState,
                    palette = palette,
                    canRestart = playMode == DurakPlayMode.SOLO_BOTS || btHub.role == DurakBtRole.HOST,
                    isInputLocked = isBoardTransitionBusy ||
                        (playMode == DurakPlayMode.BLUETOOTH && btHub.role == DurakBtRole.GUEST && pendingGuestActionVersion == viewState.stateVersion),
                    onTransitionBusyChange = { busy -> isBoardTransitionBusy = busy },
                    onAttackCard = ::dispatchAttackCard,
                    onDefendCard = ::dispatchDefendCard,
                    onTransferCard = ::dispatchTransferCard,
                    onTake = ::dispatchTake,
                    onPass = ::dispatchPass,
                    onRestart = {
                        if (playMode == DurakPlayMode.SOLO_BOTS) startSoloGame()
                        else startBtHostMatch()
                    },
                    onBackToLobby = {
                        if (playMode == DurakPlayMode.BLUETOOTH && btHub.role == DurakBtRole.HOST) {
                            btHub.markHostMatchStarted(false)
                        }
                        isBoardTransitionBusy = false
                        pendingGuestActionVersion = -1
                        viewState = DurakClientView(phase = DurakPhase.LOBBY)
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
        }
    }
}

// ==================== Лобби: Одиночная с ботами ====================

@Composable
private fun DurakRulesSelector(
    rules: DurakRulesConfig,
    onRulesChange: (DurakRulesConfig) -> Unit,
    palette: DurakPalette
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.barBg)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Колода: 36 / 52
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Колода",
                style = MaterialTheme.typography.labelMedium,
                color = palette.textMuted,
                modifier = Modifier.width(84.dp)
            )
            DurakDeckSize.entries.forEach { ds ->
                val sel = rules.deckSize == ds
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (sel) palette.accent else palette.screenBg.copy(alpha = 0.45f))
                        .clickable { onRulesChange(rules.copy(deckSize = ds)) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = ds.label,
                        fontSize = 12.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        color = if (sel) palette.onAccent else palette.textPrimary
                    )
                }
            }
        }
        // Режим: Подкидной / Переводной
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Режим",
                style = MaterialTheme.typography.labelMedium,
                color = palette.textMuted,
                modifier = Modifier.width(84.dp)
            )
            DurakGameVariant.entries.forEach { v ->
                val sel = rules.variant == v
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (sel) palette.accent else palette.screenBg.copy(alpha = 0.45f))
                        .clickable { onRulesChange(rules.copy(variant = v)) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = v.label,
                        fontSize = 12.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        color = if (sel) palette.onAccent else palette.textPrimary
                    )
                }
            }
        }
        // Подкидывают: Все / Соседи
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Подкидывают",
                style = MaterialTheme.typography.labelMedium,
                color = palette.textMuted,
                modifier = Modifier.width(84.dp)
            )
            DurakThrowInRule.entries.forEach { tr ->
                val sel = rules.throwInRule == tr
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (sel) palette.accent else palette.screenBg.copy(alpha = 0.45f))
                        .clickable { onRulesChange(rules.copy(throwInRule = tr)) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tr.label,
                        fontSize = 12.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        color = if (sel) palette.onAccent else palette.textPrimary
                    )
                }
            }
        }
        Text(
            text = "До 6 карт за кон • Первый ход с младшего козыря • Добор: атакующий → подкидывавшие → защищающийся последним",
            fontSize = 10.sp,
            lineHeight = 13.sp,
            color = palette.textMuted
        )
    }
}

@Composable
private fun DurakSoloLobby(
    playerName: String,
    onNameChange: (String) -> Unit,
    botCount: Int,
    onSelectBotCount: (Int) -> Unit,
    rules: DurakRulesConfig,
    onRulesChange: (DurakRulesConfig) -> Unit,
    palette: DurakPalette,
    onStart: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(palette.feltBg)
            .border(1.5.dp, palette.feltBorder, RoundedCornerShape(20.dp))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(palette.accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Style, null, tint = palette.accent, modifier = Modifier.size(24.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Дурак • ${rules.variant.label}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    Text(
                        text = "${rules.deckSize.label} • ${botCount + 1} игроков",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted
                    )
                }
            }

            OutlinedTextField(
                value = playerName,
                onValueChange = onNameChange,
                label = { Text("Ваше имя") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = "Игроков за столом",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textMuted
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(1, 2, 3, 4, 5).forEach { count ->
                        val sel = botCount == count
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) palette.accent else palette.barBg)
                                .clickable { onSelectBotCount(count) }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${count + 1}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (sel) palette.onAccent else palette.textPrimary
                            )
                        }
                    }
                }
            }

            DurakRulesSelector(rules = rules, onRulesChange = onRulesChange, palette = palette)
        }

        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onStart,
            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Icon(Icons.Rounded.PlayArrow, null)
            Spacer(Modifier.width(6.dp))
            Text("Раздать карты", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
}

// ==================== Лобби: Онлайн / Bluetooth комната на 2–6 игроков ====================

@Composable
private fun DurakBluetoothLobby(
    btHub: DurakBtMultiHub,
    hasBtPerm: Boolean,
    playerName: String,
    onNameChange: (String) -> Unit,
    rules: DurakRulesConfig,
    onRulesChange: (DurakRulesConfig) -> Unit,
    palette: DurakPalette,
    onRequestPermissions: () -> Unit,
    onMakeDiscoverable: () -> Unit,
    onOpenBtSettings: () -> Unit,
    onStartHostMatch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val accountAuth = GlobalLeaderboardManager.authState
    LaunchedEffect(Unit) { GlobalLeaderboardManager.ensureLoaded(context) }
    val effectiveOnlineName = if (accountAuth.isLoggedIn) accountAuth.username else playerName
    var selectedOnlineTab by remember { mutableStateOf(true) }
    var roomCodeInput by remember { mutableStateOf("") }
    var isPublicRoom by remember { mutableStateOf(true) }

    LaunchedEffect(selectedOnlineTab, hasBtPerm, btHub.role) {
        if (selectedOnlineTab) {
            if (btHub.role == DurakBtRole.NONE) {
                btHub.refreshOnlineRooms()
            }
        } else if (hasBtPerm) {
            btHub.refreshBondedDevices()
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(palette.feltBg)
            .border(1.5.dp, palette.feltBorder, RoundedCornerShape(20.dp))
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Переключатель «Онлайн / Bluetooth»
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(palette.barBg)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                Triple(true, "Онлайн", Icons.Rounded.Public),
                Triple(false, "Bluetooth", Icons.Rounded.Bluetooth)
            ).forEach { (isOnline, title, icon) ->
                val sel = selectedOnlineTab == isOnline
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (sel) palette.accent else Color.Transparent)
                        .clickable {
                            if (selectedOnlineTab != isOnline) {
                                if (btHub.role != DurakBtRole.NONE) {
                                    btHub.stopAll()
                                }
                                selectedOnlineTab = isOnline
                            }
                        }
                        .padding(vertical = 7.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (sel) palette.onAccent else palette.textMuted,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        color = if (sel) palette.onAccent else palette.textMuted
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Groups, null, tint = palette.accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (selectedOnlineTab) "Онлайн-комната (2–6 игроков)" else "Bluetooth-комната (2–6 игроков)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
                Text(
                    text = btHub.statusMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.accent
                )
            }
        }

        if (selectedOnlineTab) {
            // Плашка проверки состояния сервера (зелёный/красный, проверка по нажатию)
            ServerStatusBar(
                accent = palette.accent,
                textPrimary = palette.textPrimary,
                textMuted = palette.textMuted,
                containerBg = palette.barBg,
                onChecked = { online ->
                    if (online && btHub.role == DurakBtRole.NONE) {
                        btHub.refreshOnlineRooms()
                    }
                }
            )
        } else if (!hasBtPerm) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.barBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Для игры с друзьями рядом нужен доступ к Bluetooth.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textPrimary
                    )
                    Button(
                        onClick = onRequestPermissions,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Разрешить Bluetooth", fontWeight = FontWeight.Bold)
                    }
                }
            }
            return@Column
        }

        when (btHub.role) {
            DurakBtRole.NONE -> {
                if (selectedOnlineTab && accountAuth.isLoggedIn) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.accent.copy(alpha = 0.14f))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Verified, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(accountAuth.username, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                            Text("Ник аккаунта • управление в левой панели", style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = playerName,
                        onValueChange = onNameChange,
                        label = { Text(if (selectedOnlineTab) "Гостевой ник за столом" else "Ваше имя за столом") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (selectedOnlineTab) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Открытый стол", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = palette.textPrimary)
                            Text(
                                text = if (isPublicRoom) "Виден в списке столов" else "Вход только по 4-значному коду",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textMuted
                            )
                        }
                        Switch(checked = isPublicRoom, onCheckedChange = { isPublicRoom = it })
                    }

                    Button(
                        onClick = { btHub.startOnlineHosting(effectiveOnlineName, isPublic = isPublicRoom) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Rounded.Public, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Создать онлайн-стол (Хост)", fontWeight = FontWeight.Bold)
                    }

                    HorizontalDivider(color = palette.feltBorder.copy(alpha = 0.45f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = roomCodeInput,
                            onValueChange = { raw -> roomCodeInput = raw.filter { it.isDigit() }.take(4) },
                            label = { Text("Код стола (4 цифры)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { btHub.connectOnlineAsGuest(roomCodeInput, effectiveOnlineName) },
                            enabled = roomCodeInput.length == 4,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent)
                        ) {
                            Text("Войти", fontWeight = FontWeight.Bold)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Открытые столы (Дурак):",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textMuted
                        )
                        IconButton(
                            onClick = { btHub.refreshOnlineRooms() },
                            enabled = !btHub.isLoadingOnlineRooms,
                            modifier = Modifier.size(32.dp)
                        ) {
                            if (btHub.isLoadingOnlineRooms) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.accent)
                            } else {
                                Icon(Icons.Rounded.Refresh, "Обновить", tint = palette.accent, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    if (btHub.onlineRooms.isEmpty()) {
                        Text(
                            text = if (btHub.isLoadingOnlineRooms) {
                                "Загружаем список столов..."
                            } else {
                                "Открытых столов пока нет. Создайте свой или введите 4-значный код друга."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textMuted
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            btHub.onlineRooms.forEach { room ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(palette.barBg)
                                        .clickable { btHub.connectOnlineAsGuest(room.code, effectiveOnlineName) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Public, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(room.hostName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("Код #${room.code} • ${room.players}/${room.maxPlayers} игр.", fontSize = 11.sp, color = palette.textMuted)
                                    }
                                    Text("Войти", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = palette.accent)
                                }
                            }
                        }
                    }
                } else {
                    Button(
                        onClick = { btHub.startHosting(playerName) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Rounded.Bluetooth, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Создать стол (Хост)", fontWeight = FontWeight.Bold)
                    }

                    HorizontalDivider(color = palette.feltBorder.copy(alpha = 0.45f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Или войти к хосту (сопряжённые):",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textMuted
                        )
                        Row {
                            IconButton(onClick = { btHub.refreshBondedDevices() }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.Refresh, "Обновить", tint = palette.accent, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = onOpenBtSettings, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.SettingsBluetooth, "Настройки BT", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    if (btHub.bondedDevices.isEmpty()) {
                        Text(
                            text = "Нет сопряжённых устройств. Сначала сопрягите телефоны в настройках Bluetooth, затем нажмите обновить.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textMuted
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            btHub.bondedDevices.forEach { (devName, devAddr) ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(palette.barBg)
                                        .clickable { btHub.connectAsGuest(devAddr, devName, playerName) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Bluetooth, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(devName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(devAddr, fontSize = 10.sp, color = palette.textMuted)
                                    }
                                    Text("Войти", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = palette.accent)
                                }
                            }
                        }
                    }
                }
            }

            DurakBtRole.HOST -> {
                if (btHub.isOnlineSession) {
                    val roomCode = btHub.onlineRoomCode
                    if (roomCode != null) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = palette.accent.copy(alpha = 0.16f),
                            border = BorderStroke(1.5.dp, palette.accent.copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Код онлайн-стола", style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                                    Text(
                                        text = roomCode.toCharArray().joinToString(" "),
                                        fontSize = 26.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 2.sp,
                                        color = palette.textPrimary
                                    )
                                }
                                FilledTonalButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("durak_room_code", roomCode))
                                        Toast.makeText(context, "Код $roomCode скопирован", Toast.LENGTH_SHORT).show()
                                    }
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Копир.", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = { btHub.stopAll() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Закрыть стол", fontSize = 12.sp)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onMakeDiscoverable,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Visibility, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Видимость", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { btHub.stopAll() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Закрыть стол", fontSize = 12.sp)
                        }
                    }
                }

                // Настройки правил стола (Хост выбирает 36/52, Подкидной/Переводной, Все/Соседи)
                DurakRulesSelector(rules = rules, onRulesChange = onRulesChange, palette = palette)

                // Управление дополнительными ботами в комнате
                val currentBots = btHub.lobbyMembers.count { it.isBot }
                val humanCount = btHub.lobbyMembers.count { !it.isBot }
                val canAddBot = btHub.lobbyMembers.size < DURAK_MAX_PLAYERS
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.barBg)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Добавить ботов к друзьям", style = MaterialTheme.typography.labelMedium, color = palette.textPrimary)
                        Text("Людей: $humanCount • Ботов: $currentBots (макс. $DURAK_MAX_PLAYERS)", fontSize = 10.sp, color = palette.textMuted)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { btHub.setHostBotCount(currentBots - 1) },
                            enabled = currentBots > 0,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Rounded.Remove, "Убрать бота", tint = palette.textPrimary)
                        }
                        Text("$currentBots", fontWeight = FontWeight.Bold, color = palette.accent, modifier = Modifier.padding(horizontal = 6.dp))
                        IconButton(
                            onClick = { btHub.setHostBotCount(currentBots + 1) },
                            enabled = canAddBot,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Rounded.Add, "Добавить бота", tint = palette.accent)
                        }
                    }
                }

                // Список игроков за столом
                Text(
                    text = "За столом (${btHub.lobbyMembers.size}/$DURAK_MAX_PLAYERS):",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textMuted
                )
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    btHub.lobbyMembers.forEach { member ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.barBg)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = when {
                                    member.isBot -> Icons.Rounded.SmartToy
                                    member.isHost -> Icons.Rounded.Person
                                    btHub.isOnlineSession -> Icons.Rounded.Public
                                    else -> Icons.Rounded.BluetoothConnected
                                },
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = member.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = palette.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = when {
                                    member.isHost -> "Хост"
                                    member.isBot -> "Бот"
                                    else -> "Готов"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accent
                            )
                        }
                    }
                }

                Button(
                    onClick = onStartHostMatch,
                    enabled = btHub.lobbyMembers.size >= 2,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (btHub.lobbyMembers.size >= 2) "Раздать карты (${btHub.lobbyMembers.size} игр.)" else "Ждём хотя бы ещё 1 игрока",
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            DurakBtRole.GUEST -> {
                if (btHub.isOnlineSession && btHub.onlineRoomCode != null) {
                    Text(
                        text = "Онлайн-стол #${btHub.onlineRoomCode}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.accent
                    )
                }
                if (btHub.lobbyMembers.isNotEmpty()) {
                    Text("Участники комнаты (${btHub.lobbyMembers.size}):", style = MaterialTheme.typography.labelMedium, color = palette.textMuted)
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        btHub.lobbyMembers.forEach { member ->
                            val isMe = member.id == btHub.localPlayerId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isMe) palette.accent.copy(alpha = 0.20f) else palette.barBg)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (member.isBot) Icons.Rounded.SmartToy else Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (isMe) "${member.name} (Вы)" else member.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                if (member.isHost) {
                                    Text("Хост", style = MaterialTheme.typography.labelSmall, color = palette.accent)
                                }
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = { btHub.stopAll() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Отключиться")
                }
            }
        }
    }
}

@Composable
fun CardBackView(
    palette: DurakPalette,
    widthDp: Int,
    heightDp: Int,
    badgeText: String? = null
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .size(width = widthDp.dp, height = heightDp.dp)
            .shadow(4.dp, shape)
            .clip(shape)
            .background(palette.cardBack)
            .border(1.2.dp, Color.White.copy(alpha = 0.82f), shape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val inset = 3.5.dp.toPx()
            drawRoundRect(
                color = palette.cardBackAccent.copy(alpha = 0.55f),
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2f, size.height - inset * 2f),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                style = Stroke(width = 1.dp.toPx())
            )
            // Диагональная ромбовидная сетка на рубашке
            val step = 7.dp.toPx()
            var x = -size.height
            while (x < size.width + size.height) {
                drawLine(
                    color = palette.cardBackAccent.copy(alpha = 0.22f),
                    start = Offset(x, 0f),
                    end = Offset(x + size.height, size.height),
                    strokeWidth = 0.9.dp.toPx()
                )
                drawLine(
                    color = palette.cardBackAccent.copy(alpha = 0.22f),
                    start = Offset(x + size.height, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 0.9.dp.toPx()
                )
                x += step
            }
        }
        if (badgeText != null) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
fun PlayingCardView(
    card: DurakCard,
    palette: DurakPalette,
    widthDp: Int,
    heightDp: Int,
    isTrump: Boolean = false,
    dropTargetGlow: Boolean = false,
    compact: Boolean = false
) {
    val suitColor = if (card.suit.isRed) palette.redSuit else palette.blackSuit
    val borderColor = if (dropTargetGlow) palette.accent else palette.cardBorder
    val shape = RoundedCornerShape(if (compact) 5.dp else 7.dp)

    Box(
        modifier = Modifier
            .size(width = widthDp.dp, height = heightDp.dp)
            .shadow(elevation = if (dropTargetGlow) 10.dp else 4.dp, shape = shape)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        palette.cardFace,
                        lerp(palette.cardFace, Color(0xFFEBEFF5), 0.14f)
                    )
                )
            )
            .border(width = if (dropTargetGlow) 2.2.dp else 0.9.dp, color = borderColor, shape = shape)
    ) {
        // Классическая Атласная графика: раскладки 2–10, Туз с узором, двусторонние портреты В/Д/К
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (compact) {
                drawSuitSymbol(
                    suit = card.suit,
                    center = Offset(size.width * 0.54f, size.height * 0.58f),
                    radius = size.width * 0.25f,
                    color = suitColor
                )
            } else {
                when (card.rank) {
                    in 2..10 -> drawClassicNumberPips(card.rank, card.suit, suitColor)
                    11, 12, 13 -> drawClassicCourtPortrait(
                        rank = card.rank,
                        suit = card.suit,
                        suitColor = suitColor,
                        isNeon = palette.isNeon
                    )
                    14 -> drawClassicAceCenter(card.suit, suitColor, palette.cardFace, palette.accent)
                }
            }
        }

        // Верхний левый индекс
        ClassicCornerIndex(
            card = card,
            suitColor = suitColor,
            widthDp = widthDp,
            compact = compact,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = if (compact) 2.dp else 3.dp, top = if (compact) 1.5.dp else 2.5.dp)
        )

        // Нижний правый перевёрнутый индекс
        if (!compact) {
            ClassicCornerIndex(
                card = card,
                suitColor = suitColor,
                widthDp = widthDp,
                compact = false,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 3.dp, bottom = 2.5.dp)
                    .rotate(180f)
            )
        }
    }
}

@Composable
private fun ClassicCornerIndex(
    card: DurakCard,
    suitColor: Color,
    widthDp: Int,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val rankFontSp = when {
        compact && card.rank == 10 -> (widthDp * 0.22f).sp
        compact -> (widthDp * 0.26f).sp
        card.rank == 10 -> (widthDp * 0.165f).sp
        else -> (widthDp * 0.20f).sp
    }
    val miniSuitDp = if (compact) (widthDp * 0.18f).dp else (widthDp * 0.135f).dp

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = card.rankLabel,
            fontSize = rankFontSp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = if (card.rank == 10) (-1.0).sp else 0.sp,
            color = suitColor,
            lineHeight = rankFontSp,
            maxLines = 1,
            softWrap = false
        )
        Spacer(Modifier.height(0.5.dp))
        Canvas(modifier = Modifier.size(miniSuitDp)) {
            drawSuitSymbol(
                suit = card.suit,
                center = Offset(size.width * 0.5f, size.height * 0.5f),
                radius = size.minDimension * 0.46f,
                color = suitColor
            )
        }
    }
}

// ==================== Классическая Атласная отрисовка 52 карт (2–10, Туз, В/Д/К) ====================

private data class PipSpec(val x: Float, val y: Float, val inverted: Boolean = false)

private fun classicPipsForRank(rank: Int): List<PipSpec> = when (rank) {
    2 -> listOf(
        PipSpec(0.50f, 0.20f, false),
        PipSpec(0.50f, 0.80f, true)
    )
    3 -> listOf(
        PipSpec(0.50f, 0.19f, false),
        PipSpec(0.50f, 0.50f, false),
        PipSpec(0.50f, 0.81f, true)
    )
    4 -> listOf(
        PipSpec(0.33f, 0.20f, false), PipSpec(0.67f, 0.20f, false),
        PipSpec(0.33f, 0.80f, true), PipSpec(0.67f, 0.80f, true)
    )
    5 -> listOf(
        PipSpec(0.33f, 0.19f, false), PipSpec(0.67f, 0.19f, false),
        PipSpec(0.50f, 0.50f, false),
        PipSpec(0.33f, 0.81f, true), PipSpec(0.67f, 0.81f, true)
    )
    6 -> listOf(
        PipSpec(0.33f, 0.18f, false), PipSpec(0.67f, 0.18f, false),
        PipSpec(0.33f, 0.50f, false), PipSpec(0.67f, 0.50f, false),
        PipSpec(0.33f, 0.82f, true), PipSpec(0.67f, 0.82f, true)
    )
    7 -> listOf(
        PipSpec(0.33f, 0.18f, false), PipSpec(0.67f, 0.18f, false),
        PipSpec(0.50f, 0.34f, false),
        PipSpec(0.33f, 0.50f, false), PipSpec(0.67f, 0.50f, false),
        PipSpec(0.33f, 0.82f, true), PipSpec(0.67f, 0.82f, true)
    )
    8 -> listOf(
        PipSpec(0.33f, 0.18f, false), PipSpec(0.67f, 0.18f, false),
        PipSpec(0.50f, 0.34f, false),
        PipSpec(0.33f, 0.50f, false), PipSpec(0.67f, 0.50f, false),
        PipSpec(0.50f, 0.66f, true),
        PipSpec(0.33f, 0.82f, true), PipSpec(0.67f, 0.82f, true)
    )
    9 -> listOf(
        PipSpec(0.32f, 0.17f, false), PipSpec(0.68f, 0.17f, false),
        PipSpec(0.32f, 0.39f, false), PipSpec(0.68f, 0.39f, false),
        PipSpec(0.50f, 0.50f, false),
        PipSpec(0.32f, 0.61f, true), PipSpec(0.68f, 0.61f, true),
        PipSpec(0.32f, 0.83f, true), PipSpec(0.68f, 0.83f, true)
    )
    10 -> listOf(
        PipSpec(0.32f, 0.17f, false), PipSpec(0.68f, 0.17f, false),
        PipSpec(0.50f, 0.28f, false),
        PipSpec(0.32f, 0.39f, false), PipSpec(0.68f, 0.39f, false),
        PipSpec(0.32f, 0.61f, true), PipSpec(0.68f, 0.61f, true),
        PipSpec(0.50f, 0.72f, true),
        PipSpec(0.32f, 0.83f, true), PipSpec(0.68f, 0.83f, true)
    )
    else -> emptyList()
}

private fun DrawScope.drawClassicNumberPips(rank: Int, suit: DurakSuit, color: Color) {
    val pips = classicPipsForRank(rank)
    val radius = size.width * when (rank) {
        2, 3 -> 0.120f
        4, 5 -> 0.112f
        6 -> 0.104f
        7, 8 -> 0.096f
        else -> 0.088f
    }
    for (pip in pips) {
        val center = Offset(size.width * pip.x, size.height * pip.y)
        if (pip.inverted) {
            drawRotate(180f, pivot = center) {
                drawSuitSymbol(suit, center, radius, color)
            }
        } else {
            drawSuitSymbol(suit, center, radius, color)
        }
    }
}

private fun DrawScope.drawClassicAceCenter(
    suit: DurakSuit,
    suitColor: Color,
    cardFace: Color,
    accent: Color
) {
    val center = Offset(size.width * 0.5f, size.height * 0.5f)
    val radius = size.width * if (suit == DurakSuit.SPADES) 0.27f else 0.21f

    if (suit == DurakSuit.SPADES) {
        // Атласный венок / филигрань вокруг Туза Пик (как на референсе)
        val wreathR = radius * 1.18f
        drawCircle(
            color = suitColor.copy(alpha = 0.24f),
            radius = wreathR,
            center = center,
            style = Stroke(width = (size.width * 0.022f).coerceAtLeast(1.2f))
        )
        drawCircle(
            color = Color(0xFFD4A72C).copy(alpha = 0.55f),
            radius = wreathR * 0.88f,
            center = center,
            style = Stroke(width = (size.width * 0.014f).coerceAtLeast(0.9f))
        )
    } else if (suit == DurakSuit.DIAMONDS) {
        // Атласные декоративные завитки сверху и снизу Туза Бубен (как на первом фото)
        val flourishColor = suitColor.copy(alpha = 0.55f)
        val strokeW = (size.width * 0.016f).coerceAtLeast(1f)
        for (yFrac in listOf(0.13f, 0.87f)) {
            val y = size.height * yFrac
            val p = Path().apply {
                moveTo(size.width * 0.24f, y)
                quadraticTo(size.width * 0.37f, y - size.height * 0.03f, size.width * 0.50f, y)
                quadraticTo(size.width * 0.63f, y + size.height * 0.03f, size.width * 0.76f, y)
            }
            drawPath(p, color = flourishColor, style = Stroke(width = strokeW, cap = StrokeCap.Round))
        }
    }

    drawSuitSymbol(suit, center, radius, suitColor)

    if (suit == DurakSuit.SPADES) {
        val innerR = radius * 0.36f
        val cy = center.y - radius * 0.04f
        val ornament = Path().apply {
            moveTo(center.x, cy - innerR)
            lineTo(center.x + innerR * 0.70f, cy)
            lineTo(center.x, cy + innerR)
            lineTo(center.x - innerR * 0.70f, cy)
            close()
        }
        drawPath(ornament, color = Color(0xFFE5B73B), style = Stroke(width = (size.width * 0.018f).coerceAtLeast(1f)))
        drawCircle(color = cardFace, radius = innerR * 0.24f, center = Offset(center.x, cy))
    }
}

/**
 * Русские Атласные двусторонние фигуры (В, Д, К) с богатой геральдической палитрой:
 * алый, королевский синий, изумруд, золото и чёткая тушь.
 */
private fun DrawScope.drawClassicCourtPortrait(
    rank: Int,
    suit: DurakSuit,
    suitColor: Color,
    isNeon: Boolean
) {
    val w = size.width
    val h = size.height
    val fLeft = w * 0.195f
    val fRight = w * 0.805f
    val fTop = h * 0.09f
    val fBot = h * 0.91f
    val fw = fRight - fLeft
    val fh = fBot - fTop
    val cx = w * 0.5f
    val cy = h * 0.5f

    val gold = Color(0xFFE6B422)
    val redRobe = if (isNeon) Color(0xFFFF2E55) else Color(0xFFCC1E2D)
    val blueRobe = if (isNeon) Color(0xFF2D7BF6) else Color(0xFF1B56B8)
    val emerald = if (isNeon) Color(0xFF18C978) else Color(0xFF1A8454)
    val skin = if (isNeon) Color(0xFFF6E4CE) else Color(0xFFFFF3E0)
    val ink = if (isNeon) Color(0xFF0A0D18) else Color(0xFF171920)
    val parchment = if (isNeon) Color(0xFF1A223B) else Color(0xFFFFFDF7)
    val outlineW = (w * 0.013f).coerceAtLeast(0.8f)

    drawRect(color = parchment, topLeft = Offset(fLeft, fTop), size = Size(fw, fh))

    fun drawHalfPortrait() {
        clipRect(left = fLeft, top = fTop, right = fRight, bottom = cy) {
            val primaryGarb = when (suit) {
                DurakSuit.HEARTS -> redRobe
                DurakSuit.DIAMONDS -> if (rank == 12) blueRobe else redRobe
                DurakSuit.SPADES -> blueRobe
                DurakSuit.CLUBS -> if (rank == 11) emerald else blueRobe
            }
            val secondaryGarb = when (suit) {
                DurakSuit.HEARTS -> blueRobe
                DurakSuit.DIAMONDS -> gold
                DurakSuit.SPADES -> redRobe
                DurakSuit.CLUBS -> redRobe
            }

            // Мини-масть внутри верхнего левого угла портрета
            drawSuitSymbol(
                suit = suit,
                center = Offset(fLeft + fw * 0.16f, fTop + fh * 0.11f),
                radius = fw * 0.13f,
                color = suitColor
            )

            // 1. Мантия и плечи
            val robePath = Path().apply {
                moveTo(fLeft + fw * 0.02f, cy + fh * 0.02f)
                lineTo(fLeft + fw * 0.12f, fTop + fh * 0.30f)
                quadraticTo(cx, fTop + fh * 0.24f, fRight - fw * 0.12f, fTop + fh * 0.30f)
                lineTo(fRight - fw * 0.02f, cy + fh * 0.02f)
                close()
            }
            drawPath(robePath, color = primaryGarb)

            val robePanel = Path().apply {
                moveTo(cx - fw * 0.17f, fTop + fh * 0.29f)
                lineTo(cx + fw * 0.19f, fTop + fh * 0.29f)
                lineTo(cx + fw * 0.32f, cy + fh * 0.02f)
                lineTo(cx - fw * 0.24f, cy + fh * 0.02f)
                close()
            }
            drawPath(robePanel, color = secondaryGarb)

            // Золотая перевязь
            val sash = Path().apply {
                moveTo(fLeft + fw * 0.16f, fTop + fh * 0.31f)
                lineTo(fLeft + fw * 0.36f, fTop + fh * 0.28f)
                lineTo(fRight - fw * 0.08f, cy + fh * 0.01f)
                lineTo(fRight - fw * 0.28f, cy + fh * 0.01f)
                close()
            }
            drawPath(sash, color = gold)
            drawPath(sash, color = ink, style = Stroke(width = outlineW * 0.75f))

            for (k in 0..2) {
                val t = 0.24f + k * 0.26f
                val gx = fLeft + fw * (0.26f + t * 0.46f)
                val gy = fTop + fh * (0.31f + t * 0.17f)
                drawCircle(color = if (k == 1) emerald else redRobe, radius = fw * 0.035f, center = Offset(gx, gy))
            }

            // Белый горностаевый воротник
            val collarY = fTop + fh * 0.285f
            drawOval(
                color = Color.White,
                topLeft = Offset(cx - fw * 0.23f, collarY - fh * 0.03f),
                size = Size(fw * 0.46f, fh * 0.075f)
            )
            drawOval(
                color = ink,
                topLeft = Offset(cx - fw * 0.23f, collarY - fh * 0.03f),
                size = Size(fw * 0.46f, fh * 0.075f),
                style = Stroke(width = outlineW * 0.75f)
            )
            drawPath(robePath, color = ink, style = Stroke(width = outlineW))

            // 2. Атрибут фигуры справа (Меч Короля, Роза Дамы, Алебарда Валета)
            val propX = fRight - fw * 0.13f
            when (rank) {
                13 -> {
                    val blade = Path().apply {
                        moveTo(propX, fTop + fh * 0.055f)
                        lineTo(propX + fw * 0.048f, fTop + fh * 0.14f)
                        lineTo(propX + fw * 0.048f, fTop + fh * 0.37f)
                        lineTo(propX - fw * 0.048f, fTop + fh * 0.37f)
                        lineTo(propX - fw * 0.048f, fTop + fh * 0.14f)
                        close()
                    }
                    drawPath(blade, color = Color(0xFFDDE5F0))
                    drawPath(blade, color = ink, style = Stroke(width = outlineW * 0.8f))
                    drawLine(
                        color = gold,
                        start = Offset(propX - fw * 0.095f, fTop + fh * 0.37f),
                        end = Offset(propX + fw * 0.095f, fTop + fh * 0.37f),
                        strokeWidth = (fw * 0.055f).coerceAtLeast(1.8f),
                        cap = StrokeCap.Round
                    )
                }
                12 -> {
                    drawLine(
                        color = emerald,
                        start = Offset(propX, fTop + fh * 0.22f),
                        end = Offset(propX - fw * 0.03f, fTop + fh * 0.39f),
                        strokeWidth = outlineW * 1.5f
                    )
                    val flowerC = Offset(propX, fTop + fh * 0.18f)
                    drawCircle(color = redRobe, radius = fw * 0.095f, center = flowerC)
                    drawCircle(color = gold, radius = fw * 0.048f, center = flowerC)
                    drawCircle(color = ink, radius = fw * 0.095f, center = flowerC, style = Stroke(width = outlineW * 0.7f))
                }
                else -> {
                    drawLine(
                        color = gold,
                        start = Offset(propX, fTop + fh * 0.11f),
                        end = Offset(propX, fTop + fh * 0.45f),
                        strokeWidth = outlineW * 1.4f
                    )
                    val axe = Path().apply {
                        moveTo(propX, fTop + fh * 0.05f)
                        lineTo(propX + fw * 0.08f, fTop + fh * 0.15f)
                        lineTo(propX, fTop + fh * 0.22f)
                        lineTo(propX - fw * 0.08f, fTop + fh * 0.15f)
                        close()
                    }
                    drawPath(axe, color = Color(0xFF93C5FD))
                    drawPath(axe, color = ink, style = Stroke(width = outlineW * 0.75f))
                }
            }

            // 3. Волосы / вуаль
            val headCx = cx + fw * 0.02f
            val headCy = fTop + fh * 0.205f
            val headRx = fw * 0.178f
            val headRy = fh * 0.086f

            if (rank == 12) {
                val veil = Path().apply {
                    moveTo(headCx - headRx * 1.38f, headCy + headRy * 1.2f)
                    quadraticTo(headCx - headRx * 1.38f, headCy - headRy * 1.1f, headCx, headCy - headRy * 1.28f)
                    quadraticTo(headCx + headRx * 1.38f, headCy - headRy * 1.1f, headCx + headRx * 1.38f, headCy + headRy * 1.2f)
                    close()
                }
                drawPath(veil, color = if (suit.isRed) blueRobe else Color(0xFF47B5E8))
                drawPath(veil, color = gold, style = Stroke(width = outlineW * 1.25f))
            } else {
                val hairColor = if (rank == 13) Color(0xFFE9CB76) else Color(0xFFB47430)
                drawCircle(color = hairColor, radius = headRx * 0.58f, center = Offset(headCx - headRx * 0.95f, headCy + headRy * 0.26f))
                drawCircle(color = hairColor, radius = headRx * 0.58f, center = Offset(headCx + headRx * 0.95f, headCy + headRy * 0.26f))
                drawCircle(color = ink, radius = headRx * 0.58f, center = Offset(headCx - headRx * 0.95f, headCy + headRy * 0.26f), style = Stroke(width = outlineW * 0.7f))
                drawCircle(color = ink, radius = headRx * 0.58f, center = Offset(headCx + headRx * 0.95f, headCy + headRy * 0.26f), style = Stroke(width = outlineW * 0.7f))
            }

            // 4. Лицо
            drawOval(color = skin, topLeft = Offset(headCx - headRx, headCy - headRy), size = Size(headRx * 2f, headRy * 2f))
            drawOval(color = ink, topLeft = Offset(headCx - headRx, headCy - headRy), size = Size(headRx * 2f, headRy * 2f), style = Stroke(width = outlineW * 0.85f))

            val eyeY = headCy - headRy * 0.10f
            drawCircle(color = ink, radius = fw * 0.022f, center = Offset(headCx - headRx * 0.36f, eyeY))
            drawCircle(color = ink, radius = fw * 0.022f, center = Offset(headCx + headRx * 0.30f, eyeY))
            if (rank == 13) {
                val beard = Path().apply {
                    moveTo(headCx - headRx * 0.78f, headCy + headRy * 0.35f)
                    quadraticTo(headCx, headCy + headRy * 1.48f, headCx + headRx * 0.78f, headCy + headRy * 0.35f)
                    quadraticTo(headCx, headCy + headRy * 0.72f, headCx - headRx * 0.78f, headCy + headRy * 0.35f)
                    close()
                }
                drawPath(beard, color = Color(0xFFE9CB76))
                drawPath(beard, color = ink, style = Stroke(width = outlineW * 0.65f))
            } else {
                drawLine(
                    color = redRobe,
                    start = Offset(headCx - headRx * 0.24f, headCy + headRy * 0.42f),
                    end = Offset(headCx + headRx * 0.18f, headCy + headRy * 0.42f),
                    strokeWidth = outlineW * 1.0f,
                    cap = StrokeCap.Round
                )
            }

            // 5. Корона / тиара / атласный берет с пером
            val crownBaseY = headCy - headRy * 0.72f
            when (rank) {
                13 -> {
                    val crown = Path().apply {
                        moveTo(headCx - headRx * 1.08f, crownBaseY)
                        lineTo(headCx - headRx * 1.18f, fTop + fh * 0.042f)
                        lineTo(headCx - headRx * 0.45f, fTop + fh * 0.095f)
                        lineTo(headCx, fTop + fh * 0.022f)
                        lineTo(headCx + headRx * 0.45f, fTop + fh * 0.095f)
                        lineTo(headCx + headRx * 1.18f, fTop + fh * 0.042f)
                        lineTo(headCx + headRx * 1.08f, crownBaseY)
                        close()
                    }
                    drawPath(crown, color = gold)
                    drawPath(crown, color = ink, style = Stroke(width = outlineW * 0.85f, join = StrokeJoin.Round))
                    drawCircle(color = redRobe, radius = fw * 0.028f, center = Offset(headCx, crownBaseY - fh * 0.025f))
                }
                12 -> {
                    val tiara = Path().apply {
                        moveTo(headCx - headRx * 0.98f, crownBaseY)
                        lineTo(headCx - headRx * 0.88f, fTop + fh * 0.052f)
                        lineTo(headCx - headRx * 0.34f, fTop + fh * 0.10f)
                        lineTo(headCx, fTop + fh * 0.036f)
                        lineTo(headCx + headRx * 0.34f, fTop + fh * 0.10f)
                        lineTo(headCx + headRx * 0.88f, fTop + fh * 0.052f)
                        lineTo(headCx + headRx * 0.98f, crownBaseY)
                        close()
                    }
                    drawPath(tiara, color = gold)
                    drawPath(tiara, color = ink, style = Stroke(width = outlineW * 0.8f, join = StrokeJoin.Round))
                    drawCircle(color = Color.White, radius = fw * 0.024f, center = Offset(headCx, fTop + fh * 0.038f))
                }
                else -> {
                    val cap = Path().apply {
                        moveTo(headCx - headRx * 1.18f, crownBaseY + fh * 0.01f)
                        quadraticTo(headCx, fTop + fh * 0.012f, headCx + headRx * 1.18f, crownBaseY + fh * 0.01f)
                        close()
                    }
                    drawPath(cap, color = primaryGarb)
                    drawPath(cap, color = ink, style = Stroke(width = outlineW * 0.8f))
                    drawLine(
                        color = gold,
                        start = Offset(headCx - headRx * 1.12f, crownBaseY + fh * 0.006f),
                        end = Offset(headCx + headRx * 1.12f, crownBaseY + fh * 0.006f),
                        strokeWidth = (fh * 0.024f).coerceAtLeast(1.4f),
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    }

    drawHalfPortrait()
    drawRotate(180f, pivot = Offset(cx, cy)) {
        drawHalfPortrait()
    }

    drawLine(
        color = gold,
        start = Offset(fLeft, cy),
        end = Offset(fRight, cy),
        strokeWidth = (outlineW * 1.5f).coerceAtLeast(1.1f)
    )
    drawRect(
        color = ink.copy(alpha = 0.65f),
        topLeft = Offset(fLeft, fTop),
        size = Size(fw, fh),
        style = Stroke(width = outlineW)
    )
}

/**
 * Чёткая векторная отрисовка классических мастей ♠ ♥ ♦ ♣ (без системных шрифтовых артефактов и эмодзи).
 */
fun DrawScope.drawSuitSymbol(
    suit: DurakSuit,
    center: Offset,
    radius: Float,
    color: Color
) {
    val cx = center.x
    val cy = center.y
    val r = radius
    when (suit) {
        DurakSuit.DIAMONDS -> {
            val path = Path().apply {
                moveTo(cx, cy - r * 1.08f)
                quadraticTo(cx + r * 0.34f, cy - r * 0.34f, cx + r * 0.86f, cy)
                quadraticTo(cx + r * 0.34f, cy + r * 0.34f, cx, cy + r * 1.08f)
                quadraticTo(cx - r * 0.34f, cy + r * 0.34f, cx - r * 0.86f, cy)
                quadraticTo(cx - r * 0.34f, cy - r * 0.34f, cx, cy - r * 1.08f)
                close()
            }
            drawPath(path, color = color)
        }

        DurakSuit.HEARTS -> {
            val path = Path().apply {
                moveTo(cx, cy + r * 0.98f)
                cubicTo(
                    cx - r * 1.15f, cy + r * 0.25f,
                    cx - r * 1.18f, cy - r * 0.82f,
                    cx - r * 0.44f, cy - r * 0.86f
                )
                cubicTo(
                    cx - r * 0.12f, cy - r * 0.88f,
                    cx, cy - r * 0.56f,
                    cx, cy - r * 0.40f
                )
                cubicTo(
                    cx, cy - r * 0.56f,
                    cx + r * 0.12f, cy - r * 0.88f,
                    cx + r * 0.44f, cy - r * 0.86f
                )
                cubicTo(
                    cx + r * 1.18f, cy - r * 0.82f,
                    cx + r * 1.15f, cy + r * 0.25f,
                    cx, cy + r * 0.98f
                )
                close()
            }
            drawPath(path, color = color)
        }

        DurakSuit.SPADES -> {
            val body = Path().apply {
                moveTo(cx, cy - r * 1.02f)
                cubicTo(
                    cx + r * 1.12f, cy - r * 0.18f,
                    cx + r * 1.14f, cy + r * 0.66f,
                    cx + r * 0.44f, cy + r * 0.66f
                )
                cubicTo(
                    cx + r * 0.16f, cy + r * 0.66f,
                    cx + r * 0.04f, cy + r * 0.48f,
                    cx, cy + r * 0.36f
                )
                cubicTo(
                    cx - r * 0.04f, cy + r * 0.48f,
                    cx - r * 0.16f, cy + r * 0.66f,
                    cx - r * 0.44f, cy + r * 0.66f
                )
                cubicTo(
                    cx - r * 1.14f, cy + r * 0.66f,
                    cx - r * 1.12f, cy - r * 0.18f,
                    cx, cy - r * 1.02f
                )
                close()
            }
            val stem = Path().apply {
                moveTo(cx, cy + r * 0.30f)
                quadraticTo(cx + r * 0.08f, cy + r * 0.78f, cx + r * 0.34f, cy + r * 1.00f)
                lineTo(cx - r * 0.34f, cy + r * 1.00f)
                quadraticTo(cx - r * 0.08f, cy + r * 0.78f, cx, cy + r * 0.30f)
                close()
            }
            drawPath(body, color = color)
            drawPath(stem, color = color)
        }

        DurakSuit.CLUBS -> {
            val lobeR = r * 0.44f
            drawCircle(color = color, radius = lobeR, center = Offset(cx, cy - r * 0.44f))
            drawCircle(color = color, radius = lobeR, center = Offset(cx - r * 0.46f, cy + r * 0.14f))
            drawCircle(color = color, radius = lobeR, center = Offset(cx + r * 0.46f, cy + r * 0.14f))
            drawCircle(color = color, radius = r * 0.24f, center = Offset(cx, cy + r * 0.04f))
            val stem = Path().apply {
                moveTo(cx, cy + r * 0.16f)
                quadraticTo(cx + r * 0.08f, cy + r * 0.76f, cx + r * 0.34f, cy + r * 1.00f)
                lineTo(cx - r * 0.34f, cy + r * 1.00f)
                quadraticTo(cx - r * 0.08f, cy + r * 0.76f, cx, cy + r * 0.16f)
                close()
            }
            drawPath(stem, color = color)
        }
    }
}