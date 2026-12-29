package com.myplayer.app

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import java.net.URI
import java.net.URLDecoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopOAuthTest {
    private val redirect = URI("http://127.0.0.1:0/oauth/spotify")
    private val http = HttpClient.newHttpClient()

    private fun request(url: String, status: Int) {
        val response = http.send(HttpRequest.newBuilder(URI(url)).build(), HttpResponse.BodyHandlers.ofString())
        assertEquals(status, response.statusCode())
        assertEquals("no-store", response.headers().firstValue("Cache-Control").get())
        assertFalse(response.body().contains("example-code"))
    }

    @Test
    fun `spotify uses desktop loopback redirect and PKCE without app secrets`() {
        val (verifier, challenge, state) = SpotifyApi.generatePkcePair()
        val url = URI(SpotifyApi.buildAuthorizeUrl("registered-test-app", challenge, state, SPOTIFY_DESKTOP_REDIRECT))
        assertEquals("https", url.scheme)
        assertEquals("accounts.spotify.com", url.host)
        val fields = url.rawQuery.split('&').associate {
            it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), Charsets.UTF_8)
        }
        assertEquals(SPOTIFY_DESKTOP_REDIRECT, fields["redirect_uri"])
        assertEquals("registered-test-app", fields["client_id"])
        assertEquals("code", fields["response_type"])
        assertEquals("S256", fields["code_challenge_method"])
        assertEquals(challenge, fields["code_challenge"])
        assertEquals(state, fields["state"])
        assertFalse(fields.containsKey("client_secret"))
        assertFalse(url.toString().contains(verifier))
    }

    @Test
    fun `only the matching callback completes login and query values are decoded once`() = runBlocking {
        val code = awaitLoginCode(redirect, "correct", 5000) { url ->
            request("$url/wrong?state=correct&code=example-code", 400)
            request("$url?state=unrelated&code=example-code", 400)
            request("$url?state=correct&code=a&code=b", 400)
            request("$url?state=correct&code=example-code%2B%25", 200)
        }
        assertEquals("example-code+%", code)
    }

    @Test
    fun `decline and timeout release the loopback address`() {
        var address = redirect
        assertFailsWith<LoginCancelled> {
            runBlocking { awaitLoginCode(redirect, "one") { address = it; request("$it?state=one&error=access_denied", 200) } }
        }
        assertFailsWith<TimeoutCancellationException> {
            runBlocking { awaitLoginCode(address, "two", 25) {} }
        }
        assertFailsWith<IllegalArgumentException> {
            runBlocking { awaitLoginCode(URI("http://0.0.0.0:0/test"), "unused") {} }
        }
    }
}
