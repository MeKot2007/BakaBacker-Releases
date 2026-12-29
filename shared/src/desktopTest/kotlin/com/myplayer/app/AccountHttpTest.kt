package com.myplayer.app

import android.content.Context
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.library.MusicLibrary
import com.myplayer.app.system.DesktopIdentity
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Аккаунт, рейтинг, облако и мессенджер на Desktop говорят с сервером теми же HTTP-запросами, что
 * Android-клиент. Собеседник — [LocalBakaServer] на 127.0.0.1: настоящий сервер проверки не трогают.
 */
class AccountHttpTest {
    private companion object {
        const val APP = "BakaBackerNetTest"
    }

    private lateinit var dir: File
    private lateinit var context: Context
    private lateinit var server: LocalBakaServer
    private var realAddress: String? = null
    private var realBridge: PlatformBridge? = null
    private var realAppContext: Context? = null

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("baka-net").toFile()
        AndroidCompatEnv.init(appName = APP, dataDir = dir)
        context = Context()
        realAppContext = AndroidCompatEnv.appContext
        AndroidCompatEnv.appContext = context
        realBridge = AppPlatform.bridge
        AppPlatform.bridge = DesktopPlatformBridge(
            appContext = context, library = MusicLibrary(context, "baka-net"),
            transport = { error("движок не нужен") }, previewTransport = { error("движок не нужен") }
        )
        server = LocalBakaServer()
        realAddress = OnlineServerConfig.serverAddress
        OnlineServerConfig.serverAddress = server.address
        GachaManager.resetToDefaultState(context)
        // сессия и облако — общие объекты процесса: проверка начинается без вошедшего аккаунта
        if (GlobalLeaderboardManager.authState.isLoggedIn) GlobalLeaderboardManager.logout(context)
        AccountCloudSyncManager.onAccountLoggedOut(context)
    }

    @AfterTest
    fun tearDown() {
        // отложенная отправка в облако не должна уйти на настоящий сервер после проверки
        if (GlobalLeaderboardManager.authState.isLoggedIn) GlobalLeaderboardManager.logout(context)
        AccountCloudSyncManager.onAccountLoggedOut(context)
        server.close()
        OnlineServerConfig.serverAddress = checkNotNull(realAddress)
        AppPlatform.bridge = realBridge
        AndroidCompatEnv.appContext = realAppContext
        dir.deleteRecursively()
    }

    private fun ok(body: String = """{"ok":true}""") = StubResponse.json(200, JSONObject(body))

    /** Сервер, который узнаёт Серёжу и принимает всё остальное. */
    private fun stubAccount(userId: Int = 7, username: String = "Серёжа", token: String = "tok-7", recoveryCode: String? = null) {
        server.respond = { request ->
            val extra = if (recoveryCode != null) ""","recoveryCode":"$recoveryCode"""" else ""
            when (request.path) {
                "/api/auth/login", "/api/auth/register" ->
                    ok("""{"ok":true,"userId":$userId,"username":"$username","token":"$token"$extra}""")
                "/api/scores/sync" -> ok()
                "/api/account/cloud" -> StubResponse.json(404, JSONObject("""{"ok":false}"""))
                "/api/account/cloud/sync" -> ok("""{"ok":true,"version":1,"cloudData":{}}""")
                else -> StubResponse.json(404, JSONObject("""{"ok":false,"error":"not_found"}"""))
            }
        }
    }

    private fun loginAs(username: String = "Серёжа"): Pair<Boolean, String?> {
        val result = AtomicReference<Pair<Boolean, String?>>()
        GlobalLeaderboardManager.login(context, username, "pw-123") { ok, err -> result.set(ok to err) }
        awaitMain { result.get() != null }
        return checkNotNull(result.get())
    }

    /** Вход тянет за собой сверку облака: ждём её конца, чтобы она не мешала следующим запросам. */
    private fun awaitIdleSync() {
        awaitMain(timeoutMs = 10_000) { !AccountCloudSyncManager.syncState.value.isSyncing }
    }

    /** Разбирает всё, что уже пришло на заглушку. */
    private fun drain() {
        while (server.requests.poll(0, TimeUnit.MILLISECONDS) != null) Unit
    }

    /** True, если за [ms] на заглушку ничего не пришло с началом пути [prefix]. */
    private fun nothingArrived(prefix: String, ms: Long = 400): Boolean {
        val deadline = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < deadline) {
            val request = server.requests.poll(100, TimeUnit.MILLISECONDS) ?: continue
            if (request.path.startsWith(prefix)) return false
        }
        return true
    }

    @Test
    fun `raw requests look exactly like the Android client's`() {
        val body = JSONObject().put("b", 2).put("a", "один")
        val resp = RawSocketHttp.request(server.address, "POST", "/api/probe?x=1", token = "tok-1", bodyJson = body)
        assertEquals(404, resp.statusCode)
        assertEquals("not_found", resp.json!!.getString("error"))

        val r = server.nextRequest()
        assertEquals("POST", r.method)
        assertEquals("/api/probe?x=1", r.path)
        assertEquals(server.address, r.header("host"))
        // представляется Android-клиентом: сервер не различает платформы по заголовкам
        assertEquals("BakaBackerAndroid/2.6", r.header("user-agent"))
        assertEquals("application/json", r.header("accept"))
        assertEquals("Bearer tok-1", r.header("authorization"))
        assertEquals("application/json; charset=utf-8", r.header("content-type"))
        assertEquals(body.toString().toByteArray(Charsets.UTF_8).size.toString(), r.header("content-length"))
        assertEquals("close", r.header("connection"))
        assertTrue(body.similar(checkNotNull(r.json)))
    }

    @Test
    fun `responses are read by length or until the server closes`() {
        server.respond = { ok("""{"ok":true,"v":3}""") }
        assertEquals(3, RawSocketHttp.request(server.address, "GET", "/a").json!!.getInt("v"))
        server.respond = { StubResponse(200, """{"ok":true,"v":4}""", untilClose = true) }
        assertEquals(4, RawSocketHttp.request(server.address, "GET", "/b").json!!.getInt("v"))
        // код состояния и тело без JSON проходят как есть
        server.respond = { StubResponse(418, "<html>teapot</html>", "text/html") }
        val plain = RawSocketHttp.request(server.address, "GET", "/c")
        assertEquals(418, plain.statusCode)
        assertNull(plain.json)
        server.respond = { StubResponse(200, "{broken") }
        assertNull(RawSocketHttp.request(server.address, "GET", "/d").json)
    }

    @Test
    fun `login sends credentials and the device name and keeps the session`() {
        stubAccount()
        val (ok, err) = loginAs("  Серёжа  ")
        assertTrue(ok)
        assertNull(err)

        val r = server.awaitRequest("/api/auth/login")
        assertEquals("POST", r.method)
        val body = checkNotNull(r.json)
        assertEquals(setOf("username", "password", "deviceName"), body.keys().asSequence().toSet())
        assertEquals("Серёжа", body.getString("username"))
        assertEquals("pw-123", body.getString("password"))
        // метка платформы — только имя устройства в том же поле, что у телефона
        assertEquals(DesktopIdentity.deviceName(), body.getString("deviceName"))
        assertFalse(body.getString("deviceName").contains("Android"), "на Desktop устройство не называется Android")

        val auth = GlobalLeaderboardManager.authState
        assertTrue(auth.isLoggedIn)
        assertEquals(7, auth.userId)
        assertEquals("Серёжа", auth.username)
        assertEquals("tok-7", auth.token)
        // сессия сохранена в настройках — после перезапуска она поднимется оттуда
        val prefs = context.getSharedPreferences("baka_leaderboard_auth_prefs", Context.MODE_PRIVATE)
        assertEquals("tok-7", prefs.getString("lb_token", null))
        assertEquals("Серёжа", prefs.getString("lb_username", null))
        // вошедший аккаунт сразу сверяет облако, подписавшись токеном
        assertEquals("Bearer tok-7", server.awaitRequest("/api/account/cloud/sync").header("authorization"))
    }

    @Test
    fun `register sends the local records along`() {
        context.getSharedPreferences("baka_backer_snake_prefs", Context.MODE_PRIVATE).edit()
            .putInt("snake_best_classic", 1200).putInt("snake_best_turbo", 900).commit()
        context.getSharedPreferences("baka_backer_tetris_prefs", Context.MODE_PRIVATE).edit().putInt("tetris_high_score", 3400).commit()
        stubAccount(userId = 9, username = "Новый", token = "tok-9", recoveryCode = "RC-1")

        val result = AtomicReference<Triple<Boolean, String?, String?>>()
        GlobalLeaderboardManager.register(context, "Новый", "pw-123") { ok, code, err -> result.set(Triple(ok, code, err)) }
        awaitMain { result.get() != null }
        assertEquals(Triple(true, "RC-1", null), result.get())

        assertEquals(setOf("username", "password", "deviceName"), server.awaitRequest("/api/auth/register").json!!.keys().asSequence().toSet())
        // лучшие результаты всех игр уходят одним пакетом, как с телефона
        val sync = server.awaitRequest("/api/scores/sync")
        assertTrue(JSONObject("""{"scores":{"SNAKE":1200,"TETRIS":3400}}""").similar(checkNotNull(sync.json)), sync.text)
        assertEquals("Bearer tok-9", sync.header("authorization"))
    }

    @Test
    fun `a rejected login explains why and stays signed out`() {
        server.respond = { StubResponse.json(401, JSONObject("""{"ok":false,"error":"invalid_credentials"}""")) }
        val (ok, err) = loginAs()
        assertFalse(ok)
        assertEquals("Неверный ник или пароль", err)
        assertFalse(GlobalLeaderboardManager.authState.isLoggedIn)
    }

    @Test
    fun `an unreachable server is reported without breaking the app`() {
        server.close()
        val (ok, err) = loginAs()
        assertFalse(ok)
        assertEquals("Не удалось подключиться к серверу", err)
    }

    @Test
    fun `logout tells the server and forgets the session`() {
        stubAccount()
        assertTrue(loginAs().first)
        GlobalLeaderboardManager.logout(context)
        assertFalse(GlobalLeaderboardManager.authState.isLoggedIn)
        val r = server.awaitRequest("/api/auth/logout")
        assertEquals("POST /api/auth/logout", "${r.method} ${r.path}")
        assertEquals("Bearer tok-7", r.header("authorization"))
        assertNull(context.getSharedPreferences("baka_leaderboard_auth_prefs", Context.MODE_PRIVATE).getString("lb_token", null))
    }

    @Test
    fun `session check refreshes the account from the server`() {
        stubAccount()
        assertTrue(loginAs().first)
        server.respond = { ok("""{"ok":true,"userId":7,"username":"Серёжа2","renameCooldownSec":3600,"activeSessions":3}""") }
        val verified = AtomicReference<Boolean>()
        GlobalLeaderboardManager.verifySession(context) { verified.set(it) }
        awaitMain { verified.get() != null }
        assertEquals(true, verified.get())
        val r = server.awaitRequest("/api/auth/me")
        assertEquals("GET", r.method)
        assertEquals("Bearer tok-7", r.header("authorization"))
        assertEquals("Серёжа2", GlobalLeaderboardManager.authState.username)
        assertEquals(3600, GlobalLeaderboardManager.authState.renameCooldownSec)
        assertEquals(3, GlobalLeaderboardManager.authState.activeSessionsCount)
    }

    @Test
    fun `leaderboard page is parsed for the rating screen`() {
        stubAccount()
        assertTrue(loginAs().first)
        server.respond = { request ->
            if (!request.path.startsWith("/api/leaderboard")) StubResponse.json(404, JSONObject("""{"ok":false}""")) else ok(
                """{"ok":true,"totalPlayers":42,"entries":[
                    {"rank":1,"userId":2,"username":"Аня","score":9000,"meta":"Турбо","updatedAt":1700000000000,"isMe":false},
                    {"rank":2,"userId":7,"username":"Серёжа","score":500,"meta":"","updatedAt":0,"isMe":true}],
                   "myEntry":{"rank":2,"userId":7,"username":"Серёжа","score":500,"meta":"","updatedAt":0,"isMe":true}}"""
            )
        }
        val result = AtomicReference<Pair<LeaderboardPage?, String?>>()
        GlobalLeaderboardManager.fetchLeaderboard(context, LeaderboardGame.DINO) { page, err -> result.set(page to err) }
        awaitMain { result.get() != null }

        val r = server.awaitRequest("/api/leaderboard")
        assertEquals("/api/leaderboard?game=DINO&limit=50", r.path)
        assertEquals("Bearer tok-7", r.header("authorization"))
        val (page, err) = checkNotNull(result.get())
        assertNull(err)
        page!!
        assertEquals(42, page.totalPlayers)
        assertEquals(LeaderboardEntry(1, 2, "Аня", 9000, "Турбо", 1700000000000L, false), page.entries.first())
        assertEquals(2, page.myEntry?.rank)
        assertTrue(page.myEntry!!.isMe)
    }

    @Test
    fun `records are signed and sent only when they improve`() {
        stubAccount()
        assertTrue(loginAs().first)
        server.respond = { ok() }

        GlobalLeaderboardManager.submitScore(context, LeaderboardGame.TETRIS, 500, "x".repeat(60))
        val body = checkNotNull(server.awaitRequest("/api/score").json)
        assertEquals("TETRIS", body.getString("game"))
        assertEquals(500, body.getInt("score"))
        assertEquals(40, body.getString("meta").length, "метаданные обрезаются до 40 символов")
        // подпись — HMAC-SHA256 от «userId:game:score:ts» с перцем клиента; сервер сверяет её той же формулой
        val mac = Mac.getInstance("HmacSHA256").apply {
            init(SecretKeySpec("BakaBacker#2026!ScoreGuard_v3".toByteArray(Charsets.UTF_8), "HmacSHA256"))
        }
        val expected = mac.doFinal("7:TETRIS:500:${body.getLong("ts")}".toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        assertEquals(expected, body.getString("sig"))

        // тот же и меньший счёт повторно не отправляется
        drain()
        GlobalLeaderboardManager.submitScore(context, LeaderboardGame.TETRIS, 500)
        GlobalLeaderboardManager.submitScore(context, LeaderboardGame.TETRIS, 300)
        assertTrue(nothingArrived("/api/score"), "повтор запроса с не лучшим счётом")
        GlobalLeaderboardManager.submitScore(context, LeaderboardGame.TETRIS, 600)
        assertEquals(600, server.awaitRequest("/api/score").json!!.getInt("score"))
    }

    @Test
    fun `an expired session logs the player out`() {
        stubAccount()
        assertTrue(loginAs().first)
        server.respond = { StubResponse.json(401, JSONObject("""{"ok":false,"error":"invalid_token"}""")) }
        GlobalLeaderboardManager.submitScore(context, LeaderboardGame.ZOMBIE, 100)
        server.awaitRequest("/api/score")
        awaitMain { !GlobalLeaderboardManager.authState.isLoggedIn }
    }

    @Test
    fun `cloud sync sends the whole profile and applies the server's merge`() {
        stubAccount()
        assertTrue(loginAs().first)
        awaitIdleSync()
        val baseVersion = AccountCloudSyncManager.syncState.value.cloudVersion
        drain()
        val card = GachaCatalog.ITEMS_5.first().id
        server.respond = { request ->
            if (request.path != "/api/account/cloud/sync") StubResponse.json(404, JSONObject("""{"ok":false}""")) else ok(
                """{"ok":true,"version":5,"updatedAt":1700000000000,"cloudData":{
                    "gacha":{"crystals":777,"shards":3,"pulls":12,"owned":["$card"],"hist":[]},
                    "boss":{"attempts":10,"victories":2,"bestTimeSec":41.5,"bestRank":"S","noHitCleared":true,"introSeen":true}}}"""
            )
        }

        val result = AtomicReference<Pair<Boolean, String?>>()
        AccountCloudSyncManager.syncNow(context) { ok, err -> result.set(ok to err) }
        awaitMain { result.get() != null }
        assertEquals(true to null, result.get())

        // запрос — снимок профиля целиком; слияние делает сервер и возвращает результат
        val r = server.awaitRequest("/api/account/cloud/sync")
        assertEquals("Bearer tok-7", r.header("authorization"))
        assertEquals(setOf("baseVersion", "gacha", "playlists", "deletedPlaylists", "boss", "likedTracks"), r.json!!.keys().asSequence().toSet())
        // слияние идёт от версии, полученной при прошлом обмене
        assertEquals(baseVersion, r.json!!.getInt("baseVersion"), r.text)

        val gacha = GachaManager.state.value
        assertEquals(777, gacha.crystals)
        assertEquals(3, gacha.shards)
        assertEquals(12, gacha.totalPulls)
        assertTrue(card in gacha.ownedItemIds)
        assertEquals(5, AccountCloudSyncManager.syncState.value.cloudVersion)
        val boss = NamelessDeityStatsStore.load(context)
        assertEquals(10, boss.attempts)
        assertEquals(2, boss.victories)
        assertEquals(41.5f, boss.bestTimeSec)
        assertEquals("S", boss.bestRank)
        assertTrue(boss.noHitCleared)
    }

    @Test
    fun `cloud sync explains an old server, a too-large profile and a lost session`() {
        fun sync(): String? {
            val result = AtomicReference<String?>()
            AccountCloudSyncManager.syncNow(context) { _, err -> result.set(err) }
            awaitMain { result.get() != null }
            return result.get()
        }
        stubAccount()
        assertTrue(loginAs().first)

        server.respond = { StubResponse.json(404, JSONObject("""{"ok":false}""")) }
        assertEquals("Обновите сервер BakaBacker для облачной синхронизации", sync())
        server.respond = { StubResponse.json(413, JSONObject("""{"ok":false,"error":"too_large"}""")) }
        assertEquals("Слишком большой объём плейлистов для облака", sync())
        server.respond = { StubResponse.json(401, JSONObject("""{"ok":false,"error":"invalid_token"}""")) }
        assertEquals("Сессия завершена — войдите заново", sync())
        server.close()
        assertEquals("Нет связи с сервером (сохранено офлайн)", sync())
    }

    @Test
    fun `messenger requests are signed and keep the message wire format`() = runBlocking {
        val client = MessengerClient(server.address)
        try {
            server.respond = { ok("""{"ok":true,"chats":[]}""") }
            assertTrue(client.fetchChats("tok-m").isOk)
            val chats = server.awaitRequest("/api/messenger/chats")
            assertEquals("GET /api/messenger/chats", "${chats.method} ${chats.path}")
            assertEquals("Bearer tok-m", chats.header("authorization"))
            assertEquals("application/json", chats.header("accept"))

            val message = MessengerMessage(
                id = 0, chatId = 7, senderId = 0, senderUsername = "",
                clientMsgId = "c-1", text = "привет", replyToId = 55, titleText = "Текст песни", titleColor = "#FF0000"
            )
            assertTrue(client.sendMessage("tok-m", message).isOk)
            val sent = server.awaitRequest("/api/messenger/messages/send")
            assertTrue(
                JSONObject(
                    """{"chatId":7,"clientMsgId":"c-1","kind":"text","text":"привет","payload":{},
                        "replyToId":55,"titleText":"Текст песни","titleColor":"#FF0000"}"""
                ).similar(checkNotNull(sent.json)),
                sent.text
            )
            assertTrue(client.markRead("tok-m", 7, 99).isOk)
            assertTrue(JSONObject("""{"chatId":7,"upToMessageId":99}""").similar(server.awaitRequest("/api/messenger/messages/read").json!!))

            // файл с сервера пишется потоково, адрес может быть полным
            server.respond = { StubResponse(200, "audio-bytes-of-flac", "audio/flac") }
            val out = ByteArrayOutputStream()
            assertEquals(true to "audio/flac", client.downloadMediaToStream("http://176.112.165.142:8765/api/media/abc123", out))
            assertEquals("audio-bytes-of-flac", out.toString("UTF-8"))
            assertEquals("/api/media/abc123", server.awaitRequest("/api/media/abc123").path)

            // файл на сервер уходит теми же байтами, что прочитаны с диска
            val bytes = ByteArray(150_000) { (it % 251).toByte() }
            server.respond = { ok("""{"ok":true,"mediaId":"m-9","url":"/api/media/m-9","sizeBytes":150000}""") }
            val progress = ArrayList<Float>()
            val upload = client.uploadMediaStream(
                "tok-m", "audio", "Песня.flac", "audio/flac", bytes.size.toLong(),
                { ByteArrayInputStream(bytes) }, chatId = 3, onProgress = { progress += it }
            )
            assertTrue(upload.ok, upload.error)
            assertEquals("m-9", upload.mediaId)
            val up = server.awaitRequest("/api/media/upload")
            assertEquals("/api/media/upload?kind=audio&filename=%D0%9F%D0%B5%D1%81%D0%BD%D1%8F.flac&chatId=3", up.path)
            assertEquals("audio/flac", up.header("content-type"))
            assertEquals("150000", up.header("content-length"))
            assertEquals("Bearer tok-m", up.header("authorization"))
            assertContentEquals(bytes, up.rawBody)
            assertEquals(1f, progress.last())
        } finally {
            client.stopRealtime()
        }
    }
}
