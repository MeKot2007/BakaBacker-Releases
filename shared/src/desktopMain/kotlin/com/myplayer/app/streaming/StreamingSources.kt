package com.myplayer.app.streaming

import android.net.Uri
import com.myplayer.app.SoundCloudApi
import com.myplayer.app.YouTubeMusicApi
import com.myplayer.app.YandexMusicApi
import com.myplayer.app.audio.HttpMediaInput
import com.myplayer.app.audio.MediaInput
import com.myplayer.app.audio.UrlMediaInput
import com.myplayer.app.audio.localMediaInput
import java.io.IOException

/** Ссылка стримингового сервиса, по которой движок читает звук: адрес, заголовки запроса и вид потока. */
internal data class ResolvedStream(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    /** true — HLS-плейлист: его открывает сам FFmpeg (читает и плейлист, и сегменты). */
    val hls: Boolean = false
)

/** Превращает URI трека сервиса (`ym://track/…`, `sc://prog/…`, `sc://hls/…`, `yt://track/…`) в ссылку потока. */
internal fun interface StreamResolver {
    fun resolve(uri: Uri): ResolvedStream?
}

/**
 * Источники для движка: треки стримингов разрешаются клиентами сервисов в прямые ссылки
 * (с кэшированием и повторным получением по тем же правилам, что и на Android), остальное —
 * локальные файлы. Заголовки запроса — как у Android-плеера: без них CDN сервисов не отдаёт поток.
 */
internal object StreamingSources {

    /** Схемы треков стримингов — для них сначала нужно запросить ссылку через клиент сервиса. */
    private val streamSchemes = setOf("ym", "sc", "yt")

    /** Прямые сетевые ссылки (треки из чата `/api/media/…`, внешние URL). */
    private val directHttpSchemes = setOf("http", "https")

    /** Разрешение ссылок; в проверках подменяется, чтобы не выходить в сеть. */
    @Volatile
    var resolver: StreamResolver? = null

    fun isStream(uri: Uri): Boolean = uri.scheme in streamSchemes

    fun input(uri: Uri): MediaInput {
        val scheme = uri.scheme?.lowercase()
        if (scheme in directHttpSchemes) {
            return HttpMediaInput(uri.toString())
        }
        if (!isStream(uri)) return localMediaInput(uri)
        val custom = resolver
        val stream = (if (custom != null) custom.resolve(uri) else resolveServiceStream(uri))
            ?: throw IOException("Сервис не выдал ссылку на поток: $uri")
        return if (stream.hls) {
            UrlMediaInput(stream.url, stream.headers, stream.headers["User-Agent"])
        } else {
            HttpMediaInput(stream.url, stream.headers)
        }
    }
}

/** Ссылка потока от клиента сервиса — тот же запрос, что делает плеер Android. */
internal fun resolveServiceStream(uri: Uri): ResolvedStream? = when (uri.scheme) {
    "ym" -> uri.lastPathSegment
        ?.let { YandexMusicApi.resolveDirectAudioUrlBlocking(it) }
        ?.let { ResolvedStream(it, mapOf("User-Agent" to YANDEX_USER_AGENT)) }

    "sc" -> uri.lastPathSegment?.let { trackId ->
        // и плейлист, и каждый сегмент HLS, и progressive-ссылка идут с одними заголовками SoundCloud
        if (uri.host == "hls") {
            SoundCloudApi.resolveHlsPlaylistUrlBlocking(trackId)
                ?.let { ResolvedStream(it, SOUNDCLOUD_HEADERS, hls = true) }
        } else {
            SoundCloudApi.resolveDirectAudioUrlBlocking(trackId)
                ?.let { ResolvedStream(it, SOUNDCLOUD_HEADERS) }
        }
    }

    "yt" -> uri.lastPathSegment
        ?.let { YouTubeMusicApi.resolveAudioStreamBlocking(it) }
        ?.let { ResolvedStream(it.url, mapOf("User-Agent" to it.userAgent) + it.extraHeaders) }

    else -> null
}

/** Заголовок клиента API Яндекс Музыки — под ним CDN отдаёт прямые ссылки. */
private const val YANDEX_USER_AGENT = "Yandex-Music-API"

/**
 * Заголовки потока SoundCloud — как у источника плеера Android: клиентский User-Agent
 * и Origin/Referer сайта, без которых CDN не отдаёт файл.
 */
internal val SOUNDCLOUD_HEADERS: Map<String, String> = mapOf(
    "User-Agent" to SoundCloudApi.DESKTOP_UA,
    "Origin" to "https://soundcloud.com",
    "Referer" to "https://soundcloud.com/"
)
