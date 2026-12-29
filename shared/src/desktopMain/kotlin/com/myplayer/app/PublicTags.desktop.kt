package com.myplayer.app

import android.content.Context
import android.net.Uri
import com.myplayer.app.audio.FfmpegProbe
import com.myplayer.app.audio.HttpMediaInput

internal actual fun readPublicTags(context: Context, track: AudioTrack): PublicTags {
    fun source() = HttpMediaInput(track.uri.toString(), connectTimeoutMs = 5000, readTimeoutMs = 8000)
    val info = source().use { FfmpegProbe.read(it) }
    val cover = if (info.hasPicture) runCatching {
        publicArtwork(context, track, source().use { FfmpegProbe.readPicture(it) })
    }.getOrDefault(Uri.EMPTY) else Uri.EMPTY
    return PublicTags(info.tag("title"), info.tag("artist","album_artist"), info.tag("album"),
        info.tag("date","year")?.take(4), info.tag("genre"), info.tag("track"), cover)
}
