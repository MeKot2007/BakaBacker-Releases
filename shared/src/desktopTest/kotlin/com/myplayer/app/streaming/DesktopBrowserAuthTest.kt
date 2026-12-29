package com.myplayer.app.streaming

import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.parseLenientJsonObject
import com.myplayer.app.resolveEffectiveSoundCloudToken
import com.myplayer.app.yandexTokenFrom
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopBrowserAuthTest {

    @Test
    fun `yandex token extraction handles fragment, query and raw token`() {
        assertEquals(
            "y0_AgAAAABakaTestToken123456",
            DesktopBrowserAuth.extractYandexAccessToken(
                "https://music.yandex.ru/#access_token=y0_AgAAAABakaTestToken123456&token_type=bearer&expires_in=31536000"
            )
        )
        assertEquals(
            "y0_QueryToken_987654321",
            DesktopBrowserAuth.extractYandexAccessToken(
                "https://oauth.yandex.ru/verification_code?access_token=y0_QueryToken_987654321#done"
            )
        )
        assertNull(DesktopBrowserAuth.extractYandexAccessToken("https://oauth.yandex.ru/authorize?response_type=token&client_id=23cabbbdc6cd418abb4b39c32c41195d"))
        assertNull(DesktopBrowserAuth.extractYandexAccessToken("https://music.yandex.ru/#access_token=short"))

        assertEquals("y0_ManualToken123456789", yandexTokenFrom("  y0_ManualToken123456789  "))
        assertEquals(
            "y0_FromUrlToken123456789",
            yandexTokenFrom("https://music.yandex.ru/#access_token=y0_FromUrlToken123456789&token_type=bearer")
        )
        assertNull(yandexTokenFrom("https://music.yandex.ru/home"))

        // API поиска Яндекс Музыки может отдавать дублирующийся ключ "albums" — на Desktop это не должно падать
        val dup = parseLenientJsonObject(
            """{"result":{"tracks":{"results":[{"id":1,"title":"Test","albums":[],"albums":[{"title":"Real Album"}]}]}}}"""
        )
        val albumTitle = dup.getJSONObject("result").getJSONObject("tracks").getJSONArray("results")
            .getJSONObject(0).getJSONArray("albums").getJSONObject(0).getString("title")
        assertEquals("Real Album", albumTitle)
    }

    @Test
    fun `soundcloud extracts client_id and oauth_token only from soundcloud domains`() {
        val validCid = "a1b2c3d4e5f6g7h8i9j0k1l2m3n4o5p6"
        assertEquals(
            validCid,
            DesktopBrowserAuth.extractSoundCloudClientId("https://api-v2.soundcloud.com/me?client_id=$validCid&app_version=1")
        )
        assertEquals(
            validCid,
            DesktopBrowserAuth.extractSoundCloudClientId("https://a-v2.sndcdn.com/assets/1.js?client_id=$validCid")
        )
        assertNull(DesktopBrowserAuth.extractSoundCloudClientId("https://evil.example/me?client_id=$validCid"))
        assertNull(DesktopBrowserAuth.extractSoundCloudClientId("https://api-v2.soundcloud.com/me?client_id=short"))

        val cookies = listOf(
            BrowserCookie("oauth_token", "fake-token-other-domain", ".example.com"),
            BrowserCookie("oauth_token", "\"2-298123-ValidSoundCloudTok\"", ".soundcloud.com")
        )
        assertEquals("2-298123-ValidSoundCloudTok", DesktopBrowserAuth.extractSoundCloudOAuthToken(cookies))
        assertNull(
            DesktopBrowserAuth.extractSoundCloudOAuthToken(
                listOf(BrowserCookie("oauth_token", "short", ".soundcloud.com"))
            )
        )

        // При перевходе (кнопка «Обновить») новый токен не должен затираться старым истёкшим currentToken
        assertEquals("fresh-tok", resolveEffectiveSoundCloudToken(previousToken = null, currentToken = null, candidateToken = "fresh-tok"))
        assertEquals("fresh-tok", resolveEffectiveSoundCloudToken(previousToken = "expired-tok", currentToken = "expired-tok", candidateToken = "fresh-tok"))
        assertEquals("auto-refreshed", resolveEffectiveSoundCloudToken(previousToken = "expired-tok", currentToken = "auto-refreshed", candidateToken = "fresh-tok"))
    }

    @Test
    fun `youtube cookie header prioritizes music host and requires sapisid`() {
        assertTrue(DesktopBrowserAuth.isYouTubeMusicHost("https://music.youtube.com/"))
        assertTrue(DesktopBrowserAuth.isYouTubeMusicHost("https://music.youtube.com/library?hl=ru"))
        assertFalse(DesktopBrowserAuth.isYouTubeMusicHost("https://accounts.google.com/ServiceLogin?continue=https://music.youtube.com/"))
        assertFalse(DesktopBrowserAuth.isYouTubeMusicHost("https://music.youtube.com.evil.example/"))

        val noAuth = listOf(
            BrowserCookie("VISITOR_INFO1_LIVE", "abc", ".youtube.com"),
            BrowserCookie("PREF", "hl=ru", ".youtube.com")
        )
        assertNull(DesktopBrowserAuth.buildYouTubeCookieHeader(noAuth))

        val cookies = listOf(
            BrowserCookie("SID", "ignored-other", ".google.com"),
            BrowserCookie("SAPISID", "www-sapisid", "www.youtube.com"),
            BrowserCookie("SAPISID", "music-sapisid", "music.youtube.com"),
            BrowserCookie("__Secure-3PSID", "psid-value", ".youtube.com")
        )
        val header = DesktopBrowserAuth.buildYouTubeCookieHeader(cookies)
        assertEquals("__Secure-3PSID=psid-value; SAPISID=music-sapisid", header)
    }

    @Test
    fun `firefox bidi cookie parser handles string and base64 bytes values`() {
        val strCookie = DesktopBrowserAuth.parseBiDiCookie(
            JSONObject("""{"name":"oauth_token","domain":".soundcloud.com","path":"/","value":{"type":"string","value":"2-123456-abcde"}}""")
        )
        assertEquals(BrowserCookie("oauth_token", "2-123456-abcde", ".soundcloud.com", "/"), strCookie)

        val encoded = Base64.getEncoder().encodeToString("sapisid-val-42".toByteArray(Charsets.UTF_8))
        val b64Cookie = DesktopBrowserAuth.parseBiDiCookie(
            JSONObject("""{"name":"SAPISID","domain":".youtube.com","value":{"type":"base64","value":"$encoded"}}""")
        )
        assertEquals(BrowserCookie("SAPISID", "sapisid-val-42", ".youtube.com", "/"), b64Cookie)
    }

    @Test
    fun `clearing service origins deletes only matching isolated profiles`() {
        val dataDir = Files.createTempDirectory("baka-auth-profiles").toFile()
        try {
            AndroidCompatEnv.init(appName = "BakaAuthProfileTest", dataDir = dataDir)
            val ymDirs = listOf(
                DesktopBrowserAuth.profileDir(BrowserAuthService.YANDEX),
                DesktopBrowserAuth.webView2ProfileDir(BrowserAuthService.YANDEX),
                DesktopBrowserAuth.firefoxProfileDir(BrowserAuthService.YANDEX)
            ).onEach { it.mkdirs(); File(it, "marker").writeText("1") }
            val sc = DesktopBrowserAuth.webView2ProfileDir(BrowserAuthService.SOUNDCLOUD).apply { mkdirs(); File(this, "marker").writeText("1") }
            val yt = DesktopBrowserAuth.webView2ProfileDir(BrowserAuthService.YOUTUBE).apply { mkdirs(); File(this, "marker").writeText("1") }

            DesktopBrowserAuth.clearProfilesForOrigins(listOf("https://yandex.ru", "https://oauth.yandex.ru"))
            assertTrue(ymDirs.none { it.exists() })
            assertTrue(sc.exists())
            assertTrue(yt.exists())

            DesktopBrowserAuth.clearProfilesForOrigins(listOf("https://music.youtube.com"))
            assertTrue(sc.exists())
            assertFalse(yt.exists())
        } finally {
            dataDir.deleteRecursively()
        }
    }

    @Test
    fun `launch args use isolated profiles without automation flags`() {
        val profile = File("C:/tmp/baka-auth-test")
        val args = DesktopBrowserAuth.buildLaunchArgs("chrome.exe", "https://example.test/login", profile)
        assertTrue(args.any { it == "--app=https://example.test/login" })
        assertTrue(args.any { it.startsWith("--user-data-dir=") })
        assertTrue(args.contains("--remote-debugging-port=0"))
        assertFalse(args.any { it.contains("enable-automation") })
        assertFalse(args.any { it.contains("--headless") })

        val ffArgs = DesktopBrowserAuth.buildFirefoxLaunchArgs("firefox.exe", "https://example.test/login", profile)
        assertTrue(ffArgs.contains("--no-remote"))
        assertTrue(ffArgs.contains("-profile"))
        assertTrue(ffArgs.contains("--remote-debugging-port=0"))
        assertTrue(ffArgs.contains("https://example.test/login"))
    }

    @Test
    fun `live webview2 auth host captures yandex, soundcloud, youtube and handles expired cookie reset`() = runBlocking {
        assumeTrue("BAKA_AUTH_BROWSER_TEST=true required", System.getenv("BAKA_AUTH_BROWSER_TEST") == "true")
        val host = DesktopBrowserAuth.findWebView2AuthHost()
        assumeTrue("BakaBacker.Auth.exe not built on this OS", host != null)
        assertNotNull(host)

        val expectedYm = "y0_AgAAAABakaWebView2Token_2026"
        val expectedCid = "a1b2c3d4e5f6g7h8i9j0k1l2m3n4o5p6"
        val staleSc = "2-000000-ExpiredToken_1111"
        val freshSc = "2-298123-FreshHttpOnlyTok_2026"
        val scHits = AtomicInteger(0)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 8)
        server.createContext("/ym-start") { ex ->
            ex.responseHeaders.add("Location", "/ym-done#access_token=$expectedYm&token_type=bearer")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        server.createContext("/ym-done") { ex ->
            val body = "<html><body>YM OK</body></html>".toByteArray()
            ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/sc-start") { ex ->
            val hit = scHits.incrementAndGet()
            val tok = if (hit == 1) staleSc else freshSc
            ex.responseHeaders.add("Set-Cookie", "oauth_token=$tok; HttpOnly; Path=/")
            val body = "<html><body><script>fetch('/sc-api?client_id=$expectedCid').catch(()=>{});</script>SC OK</body></html>".toByteArray()
            ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/sc-api") { ex ->
            val body = """{"ok":true}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/yt-start") { ex ->
            ex.responseHeaders.add("Set-Cookie", "SAPISID=wv2_sapisid_999; HttpOnly; Path=/")
            ex.responseHeaders.add("Set-Cookie", "SID=wv2_sid_888; HttpOnly; Path=/")
            ex.responseHeaders.add("Location", "/music")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        server.createContext("/music") { ex ->
            val body = "<html><body>YT Music OK</body></html>".toByteArray()
            ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()

        val root = Files.createTempDirectory("baka-live-wv2").toFile()
        try {
            val base = "http://127.0.0.1:${server.address.port}"

            // 1. Yandex redirect #access_token
            val ym = DesktopBrowserAuth.authenticateViaWebView2(
                service = BrowserAuthService.YANDEX,
                hostExe = host,
                startUrl = "$base/ym-start",
                profileOverride = File(root, "ym"),
                timeoutMs = 25_000L
            )
            assertEquals(expectedYm, assertIs<BrowserAuthOutcome.Captured>(ym.outcome).credential)

            // 2. SoundCloud HttpOnly oauth_token + client_id + expired-cookie auto-reset
            val seenCid = AtomicReference<String?>(null)
            val sc = DesktopBrowserAuth.authenticateViaWebView2(
                service = BrowserAuthService.SOUNDCLOUD,
                hostExe = host,
                startUrl = "$base/sc-start",
                profileOverride = File(root, "sc"),
                timeoutMs = 25_000L,
                onClientId = { seenCid.compareAndSet(null, it) },
                validateCredential = { tok ->
                    if (tok == staleSc) AuthCredentialCheck.EXPIRED else AuthCredentialCheck.VALID
                }
            )
            assertEquals(freshSc, assertIs<BrowserAuthOutcome.Captured>(sc.outcome).credential)
            assertEquals(expectedCid, seenCid.get())

            // 3. YouTube Music redirect + HttpOnly SAPISID cookie capture
            val yt = DesktopBrowserAuth.authenticateViaWebView2(
                service = BrowserAuthService.YOUTUBE,
                hostExe = host,
                startUrl = "$base/yt-start",
                profileOverride = File(root, "yt"),
                timeoutMs = 25_000L
            )
            val ytCookies = assertIs<BrowserAuthOutcome.Captured>(yt.outcome).credential
            assertTrue(ytCookies.contains("SAPISID=wv2_sapisid_999"), ytCookies)
            assertTrue(ytCookies.contains("SID=wv2_sid_888"), ytCookies)
        } finally {
            server.stop(0)
            root.deleteRecursively()
        }
    }

    @Test
    fun `live external browser fallback captures yandex redirect token via available browser`() = runBlocking {
        assumeTrue("BAKA_AUTH_BROWSER_TEST=true required", System.getenv("BAKA_AUTH_BROWSER_TEST") == "true")
        assumeTrue("No external browser installed", DesktopBrowserAuth.findExternalBrowsers().isNotEmpty())

        val expectedToken = "y0_AgAAAABakaExternalFallback_2026"
        val profile = Files.createTempDirectory("baka-live-ext-profile").toFile()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 4)
        try {
            server.createContext("/start") { ex ->
                ex.responseHeaders.add("Location", "/done#access_token=$expectedToken&token_type=bearer")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
            server.createContext("/done") { ex ->
                val body = "<html><body>OK</body></html>".toByteArray()
                ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            server.start()
            val outcome = DesktopBrowserAuth.authenticate(
                service = BrowserAuthService.YANDEX,
                startUrl = "http://127.0.0.1:${server.address.port}/start",
                profileOverride = profile,
                timeoutMs = 30_000L,
                preferExternalBrowser = true
            )
            val captured = assertIs<BrowserAuthOutcome.Captured>(outcome)
            assertEquals(expectedToken, captured.credential)
        } finally {
            server.stop(0)
            profile.deleteRecursively()
        }
    }
}
