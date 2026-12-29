package com.myplayer.app

import android.content.Context
import android.net.Uri

internal actual fun readPublicTags(context: Context, track: AudioTrack): PublicTags {
    val reader = android.media.MediaMetadataRetriever()
    try {
        reader.setDataSource(track.uri.toString(), emptyMap<String,String>())
        fun tag(key: Int) = reader.extractMetadata(key)
        return PublicTags(tag(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE), tag(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: tag(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST), tag(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUM), tag(android.media.MediaMetadataRetriever.METADATA_KEY_YEAR) ?: tag(android.media.MediaMetadataRetriever.METADATA_KEY_DATE)?.take(4), tag(android.media.MediaMetadataRetriever.METADATA_KEY_GENRE), tag(android.media.MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER),
            runCatching { publicArtwork(context, track, reader.embeddedPicture) }.getOrDefault(Uri.EMPTY))
    } finally { reader.release() }
}
