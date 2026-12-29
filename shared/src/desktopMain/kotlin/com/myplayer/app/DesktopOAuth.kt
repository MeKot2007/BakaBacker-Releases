package com.myplayer.app

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder

internal const val SPOTIFY_DESKTOP_REDIRECT = "http://127.0.0.1:43821/oauth/spotify"

internal fun spotifyBuildClientId(): String =
    System.getProperty("baka.oauth.spotify.clientId", "").trim()
        .ifBlank { SpotifyApi.DEFAULT_SPOTIFY_CLIENT_ID }

// Один локальный сервер на одну попытку входа в Spotify через официальный OAuth 2.0 PKCE.
// Лишние обращения браузера (например, за favicon) и ответы с неверным state игнорируются.
internal suspend fun awaitLoginCode(
    redirect: URI, state: String, timeoutMillis: Long = 180_000,
    open: (URI) -> Unit
): String {
    require(redirect.host == "127.0.0.1" && redirect.scheme == "http" && redirect.port >= 0)
    val result = CompletableDeferred<String?>()
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", redirect.port), 4)
    val address = URI("http://127.0.0.1:${server.address.port}${redirect.path}")
    try {
        server.createContext("/") { exchange ->
            exchange.use {
                val uri = it.requestURI
                val fields = runCatching {
                    val pairs = uri.rawQuery.orEmpty().split('&').map { pair ->
                        URLDecoder.decode(pair.substringBefore('='), Charsets.UTF_8) to
                            URLDecoder.decode(pair.substringAfter('=', ""), Charsets.UTF_8)
                    }
                    pairs.toMap().also { values -> require(values.size == pairs.size) }
                }.getOrNull()
                val code = fields?.get("code")?.takeIf(String::isNotBlank)
                val denied = fields?.containsKey("error") == true
                val valid = it.requestMethod == "GET" && it.requestHeaders.getFirst("Host") == address.authority &&
                    uri.rawPath == address.path && fields?.get("state") == state && (denied xor (code != null))
                val message = when {
                    !valid -> "Запрос не принят. Вернитесь в плеер."
                    denied -> "Вход отменён. Вкладку можно закрыть."
                    else -> "Ответ получен. Вернитесь в Baka Backer. Эту вкладку можно закрыть."
                }.toByteArray()
                it.responseHeaders.add("Content-Type", "text/plain; charset=utf-8")
                it.responseHeaders.add("Cache-Control", "no-store")
                it.responseHeaders.add("Referrer-Policy", "no-referrer")
                it.responseHeaders.add("Content-Security-Policy", "default-src 'none'")
                it.sendResponseHeaders(if (valid) 200 else 400, message.size.toLong())
                it.responseBody.use { out -> out.write(message) }
                if (valid) result.complete(code)
            }
        }
        server.start()
        open(address)
        return withTimeout(timeoutMillis) { result.await() } ?: throw LoginCancelled()
    } finally {
        server.stop(0)
    }
}

internal class LoginCancelled : Exception()
