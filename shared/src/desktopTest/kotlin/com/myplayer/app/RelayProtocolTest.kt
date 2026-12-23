package com.myplayer.app

import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Протокол онлайн-мультиплеера на Desktop — тот же, что у Android-клиента: рукопожатие RFC 6455,
 * замаскированные кадры клиента, форматы пакетов комнат и ходов. Собеседник — [LocalBakaServer]
 * на 127.0.0.1; настоящий сервер проверки не трогают.
 */
class RelayProtocolTest {
    /** События клиента, разложенные по видам (колбэки приходят из потока чтения). */
    private class Events {
        val connected = CountDownLatch(1)
        val disconnected = LinkedBlockingQueue<String>()
        val rooms = LinkedBlockingQueue<List<OnlineRoomInfo>>()
        val created = LinkedBlockingQueue<String>()
        val joined = LinkedBlockingQueue<String>()
        val peers = LinkedBlockingQueue<String>()
        val left = LinkedBlockingQueue<String>()
        val closed = LinkedBlockingQueue<String>()
        val messages = LinkedBlockingQueue<String>()
        val errors = LinkedBlockingQueue<String>()

        fun attach(client: OnlineRelayClient): Events {
            client.onConnected = { connected.countDown() }
            client.onDisconnected = { disconnected.put(it) }
            client.onRoomsList = { rooms.put(it) }
            client.onRoomCreated = { code, peer, max, public -> created.put("$code|$peer|$max|$public") }
            client.onRoomJoined = { code, peer, host, players, max -> joined.put("$code|$peer|$host|$players|$max") }
            client.onPeerJoined = { peer, name, players, max -> peers.put("$peer|$name|$players|$max") }
            client.onPeerLeft = { peer, name, players -> left.put("$peer|$name|$players") }
            client.onRoomClosed = { closed.put(it) }
            client.onMessage = { from, data -> messages.put("$from|$data") }
            client.onError = { code, game -> errors.put("$code|$game") }
            return this
        }
    }

    /** Подключённый клиент и его события. */
    private data class Connected(val client: OnlineRelayClient, val events: Events, val server: LocalBakaServer, val session: LocalBakaServer.RelaySession)

    private fun connected(server: LocalBakaServer): Connected {
        val client = OnlineRelayClient(server.address)
        val events = Events().attach(client)
        client.connectAsync()
        assertTrue(events.connected.await(5, TimeUnit.SECONDS), "соединение реле не установилось")
        return Connected(client, events, server, server.awaitRelay())
    }

    private fun assertPacket(expected: String, actual: JSONObject) {
        assertTrue(JSONObject(expected).similar(actual), "ожидался $expected, пришло $actual")
    }

    private fun roomsJson(count: Int): JSONObject {
        val arr = JSONArray()
        repeat(count) { arr.put(JSONObject().put("code", "ROOM-${it.toString().padStart(6, '0')}").put("game", "DURAK").put("host", "Хост $it").put("players", 2).put("maxPlayers", 4)) }
        return JSONObject().put("t", "rooms").put("rooms", arr)
    }

    /** Очередь без тайм-аута ждала бы вечно: у события есть 5 секунд. */
    private fun <T> LinkedBlockingQueue<T>.next(): T = poll(5, TimeUnit.SECONDS) ?: error("событие не пришло")

    @Test
    fun `handshake is the Android client's RFC 6455 request`() = localServer { server ->
        val (client, _, _, session) = connected(server)
        try {
            val handshake = checkNotNull(server.handshake)
            assertEquals("GET", handshake.method)
            assertEquals("/", handshake.path)
            assertEquals(server.address, handshake.header("host"))
            assertEquals("websocket", handshake.header("upgrade"))
            assertTrue(handshake.header("connection").orEmpty().contains("Upgrade", ignoreCase = true))
            assertEquals("13", handshake.header("sec-websocket-version"))
            // представляется как Android-клиент: сервер различает платформы только по этому полю
            assertEquals("BakaBackerAndroid/2.6", handshake.header("user-agent"))
            // случайный ключ — 16 байт в base64, по одному на рукопожатие
            assertEquals(24, handshake.header("sec-websocket-key")!!.length)
            assertTrue(client.isConnected())
        } finally {
            client.close()
            session.close()
        }
    }

    @Test
    fun `room and move packets are masked text frames in the relay format`() = localServer { server ->
        val (client, _, _, session) = connected(server)
        try {
            client.requestRoomList("DURAK")
            assertPacket("""{"t":"list","game":"DURAK"}""", server.nextPacket())

            client.createRoom("CHESS", "  Иван Петров  ", 2, true, "tok123")
            assertPacket("""{"t":"create","game":"CHESS","name":"Иван Петров","maxPlayers":2,"public":true,"token":"tok123"}""", server.nextPacket())

            // без токена поля нет; пустое имя заменяется; длинное обрезается до 20 символов
            client.createRoom("DURAK", "", 4, false)
            assertPacket("""{"t":"create","game":"DURAK","name":"Хост","maxPlayers":4,"public":false}""", server.nextPacket())
            client.createRoom("CHECKERS", "А".repeat(40), 2, true)
            assertEquals(20, server.nextPacket().getString("name").length)

            client.joinRoom("  A1B2 ", "CHECKERS", "Оля", "t2")
            assertPacket("""{"t":"join","code":"A1B2","game":"CHECKERS","name":"Оля","token":"t2"}""", server.nextPacket())
            client.joinRoom("B3", "BATTLESHIP", "")
            assertPacket("""{"t":"join","code":"B3","game":"BATTLESHIP","name":"Игрок"}""", server.nextPacket())

            // ход: адресату уходит та же строка, что и по Bluetooth
            client.sendPayload("g2", "MOVE|7|14|c7")
            assertPacket("""{"t":"send","to":"g2","d":"MOVE|7|14|c7"}""", server.nextPacket())
            client.leaveRoom()
            assertPacket("""{"t":"leave"}""", server.nextPacket())

            // каждый кадр клиента — завершённый текстовый с маской (RFC 6455 §5.1)
            repeat(8) {
                val frame = server.relayFrames.next()
                assertTrue(frame.fin && frame.masked, "кадр без FIN или без маски: fin=${frame.fin} masked=${frame.masked}")
                assertEquals(0x1, frame.opcode)
            }
        } finally {
            client.close()
            session.close()
        }
    }

    @Test
    fun `server packets reach the game callbacks`() = localServer { server ->
        val (client, events, _, session) = connected(server)
        try {
            session.send(JSONObject("""{"t":"rooms","rooms":[{"code":"A1","game":"DURAK","host":"Максим","players":2,"maxPlayers":4},{"code":"B2","game":"CHESS"}]}"""))
            assertEquals(
                listOf(OnlineRoomInfo("A1", "DURAK", "Максим", 2, 4), OnlineRoomInfo("B2", "CHESS", "Игрок", 1, 2)),
                events.rooms.next()
            )

            session.send(JSONObject("""{"t":"created","code":"C3","peerId":"host","maxPlayers":3,"public":false}"""))
            assertEquals("C3|host|3|false", events.created.next())
            session.send(JSONObject("""{"t":"created"}"""))
            assertEquals("|host|2|true", events.created.next())

            session.send(JSONObject("""{"t":"joined","code":"J1","peerId":"g1","hostName":"Хозяин","players":2,"maxPlayers":2}"""))
            assertEquals("J1|g1|Хозяин|2|2", events.joined.next())

            session.send(JSONObject("""{"t":"peer_joined","peerId":"p9","name":"Зоя","players":3,"maxPlayers":4}"""))
            assertEquals("p9|Зоя|3|4", events.peers.next())
            session.send(JSONObject("""{"t":"peer_left","peerId":"p9","name":"Зоя","players":2}"""))
            assertEquals("p9|Зоя|2", events.left.next())

            session.send(JSONObject("""{"t":"room_closed","reason":"server_full"}"""))
            assertEquals("server_full", events.closed.next())
            session.send(JSONObject("""{"t":"room_closed"}"""))
            assertEquals("host_left", events.closed.next())

            session.send(JSONObject("""{"t":"msg","from":"host","d":"MOVE|attack|c7"}"""))
            assertEquals("host|MOVE|attack|c7", events.messages.next())

            session.send(JSONObject("""{"t":"error","msg":"game_mismatch","expectedGame":"CHESS"}"""))
            assertEquals("game_mismatch|CHESS", events.errors.next())
            session.send(JSONObject("""{"t":"error"}"""))
            assertEquals("unknown|", events.errors.next())

            // не-JSON, pong и неизвестный тип не рвут соединение и не теряют следующие пакеты
            session.sendText("не JSON")
            session.send(JSONObject("""{"t":"pong"}"""))
            session.send(JSONObject("""{"t":"what_is_this"}"""))
            session.send(JSONObject("""{"t":"msg","from":"g2","d":"CHAT|привет"}"""))
            assertEquals("g2|CHAT|привет", events.messages.next())
            assertTrue(client.isConnected())
        } finally {
            client.close()
            session.close()
        }
    }

    @Test
    fun `long and fragmented server frames are assembled`() = localServer { server ->
        val (client, events, _, session) = connected(server)
        try {
            // тело длиннее 65535 байт: длина в кадре занимает 8 байт
            session.send(roomsJson(3_000))
            val big = events.rooms.next()
            assertEquals(3_000, big.size)
            assertEquals(OnlineRoomInfo("ROOM-002999", "DURAK", "Хост 2999", 2, 4), big.last())

            // сообщение, разрезанное сервером на три кадра: начало, продолжение, завершение
            session.sendFragmented(roomsJson(2).toString(), 3)
            assertEquals(listOf("ROOM-000000", "ROOM-000001"), events.rooms.next().map { it.code })
        } finally {
            client.close()
            session.close()
        }
    }

    @Test
    fun `a server ping is answered with a pong of the same payload`() = localServer { server ->
        val (client, _, _, session) = connected(server)
        try {
            session.ping("keepalive-42".toByteArray())
            assertEquals(0xA to "keepalive-42", server.controlFrames.next())
            assertTrue(client.isConnected())
        } finally {
            client.close()
            session.close()
        }
    }

    @Test
    fun `closing with leave sends the leave packet then a close frame`() = localServer { server ->
        val (client, events, _, session) = connected(server)
        client.close(sendLeave = true)
        assertPacket("""{"t":"leave"}""", server.nextPacket())
        assertEquals(0x8 to "", server.controlFrames.next())
        // закрытие по желанию игрока — не обрыв: игра не получает «соединение потеряно»
        assertNull(events.disconnected.poll(300, TimeUnit.MILLISECONDS))
        assertFalse(client.isConnected())
        session.close()
    }

    @Test
    fun `a refused connection and a rejected handshake report why`() = localServer { server ->
        server.rejectHandshake = true
        val rejected = OnlineRelayClient(server.address)
        val events = Events().attach(rejected)
        rejected.connectAsync()
        assertEquals("Неверный ответ сервера: HTTP/1.1 503 Service Unavailable", events.disconnected.next())
        assertFalse(rejected.isConnected())

        server.close()
        val refused = OnlineRelayClient("127.0.0.1:${server.address.substringAfter(':').toInt()}")
        val refusedEvents = Events().attach(refused)
        refused.connectAsync()
        assertEquals("Нет связи с сервером. Возможно, сервер лёг или нет интернета.", refusedEvents.disconnected.next())
    }

    @Test
    fun `a one-off room list asks and closes`() = localServer { server ->
        server.onRelayPacket = { packet, session ->
            if (packet.optString("t") == "list") session.send(roomsJson(2))
        }
        val rooms = LinkedBlockingQueue<List<OnlineRoomInfo>>()
        val failures = LinkedBlockingQueue<String>()
        OnlineRelayClient.fetchRoomsOnce(server.address, "DURAK", rooms::put, failures::put)
        assertEquals(2, rooms.next().size)
        assertNull(failures.poll(300, TimeUnit.MILLISECONDS))
    }

    @Test
    fun `health reports players per game with upper-case keys`() = localServer { server ->
        server.respond = { StubResponse.json(200, JSONObject("""{"ok":true,"playersByGame":{"durak":2,"Chess":1}}""")) }
        assertEquals(mapOf("DURAK" to 2, "CHESS" to 1), OnlineServerConfig.fetchPlayersByGame(server.address))
        // старый сервер отдаёт число комнат вместо игроков — тоже читается
        server.respond = { StubResponse.json(200, JSONObject("""{"ok":true,"roomsByGame":{"durak":2}}""")) }
        assertEquals(mapOf("DURAK" to 2), OnlineServerConfig.fetchPlayersByGame(server.address))
        server.respond = { StubResponse(200, "not json") }
        assertNull(OnlineServerConfig.fetchPlayersByGame(server.address))
        server.respond = { StubResponse.json(200, JSONObject("""{"ok":true}""")) }
        assertEquals(emptyMap(), OnlineServerConfig.fetchPlayersByGame(server.address))
        server.close()
        assertNull(OnlineServerConfig.fetchPlayersByGame(server.address))
    }

    @Test
    fun `messenger realtime channel signs in with its token`() = localServer { server ->
        val client = MessengerClient(server.address)
        val states = LinkedBlockingQueue<MessengerConnectionState>()
        val events = LinkedBlockingQueue<JSONObject>()
        client.onConnectionState = { states.put(it) }
        client.onWsEvent = { events.put(it) }
        try {
            client.startRealtime("tok42")
            val session = server.awaitRelay()
            assertPacket("""{"t":"msg_auth","token":"tok42"}""", server.nextPacket())
            // состояния идут по порядку: сначала «подключается», затем «подключено»
            assertEquals(listOf(MessengerConnectionState.CONNECTING, MessengerConnectionState.CONNECTED), List(2) { states.next() })

            session.send(JSONObject("""{"t":"msg_new","chatId":7,"messageId":100}"""))
            assertTrue(events.next().similar(JSONObject("""{"t":"msg_new","chatId":7,"messageId":100}""")))

            client.sendTyping(7, true)
            assertPacket("""{"t":"msg_typing","chatId":7,"isTyping":true}""", server.nextPacket())
        } finally {
            client.stopRealtime()
            releaseRealtimeThreads(client)
        }
    }

    /**
     * Потоки реалтайм-канала мессенджера живут до конца процесса (в приложении он один) — в проверке
     * их останавливаем, иначе виртуальная машина не завершится.
     */
    private fun releaseRealtimeThreads(client: MessengerClient) {
        for (name in listOf("wsExecutor", "wsWriteExecutor")) {
            val field = MessengerClient::class.java.getDeclaredField(name).also { it.isAccessible = true }
            (field.get(client) as ExecutorService).shutdownNow()
        }
    }
}
