package com.myplayer.app

import android.net.Uri

/**
 * Аудиотранспорт плеера — то подмножество интерфейса `androidx.media3.common.Player`, которым
 * пользуется [PlayerViewModel], игры и UI.
 *
 * На Android его реализуют обёртки над Media3 (MediaController к сервису [PlaybackService] и
 * отдельный ExoPlayer для ритм-игры), на Desktop — десктопный аудиодвижок. Имена членов и
 * значения констант совпадают с Media3, поэтому логика очереди, повтора и перемешивания
 * на обеих платформах дословно одна и та же.
 */
interface PlayerTransport {
    val mediaItemCount: Int
    val currentMediaItemIndex: Int
    val currentMediaItem: TransportItem?
    val duration: Long
    val currentPosition: Long
    val isPlaying: Boolean
    var playWhenReady: Boolean
    val playbackState: Int
    var repeatMode: Int
    var shuffleModeEnabled: Boolean

    fun play()
    fun pause()
    fun stop()
    fun prepare()

    /** Освобождает ресурсы плеера; после этого транспорт нельзя использовать. */
    fun release()

    fun setMediaItems(items: List<TransportItem>, startIndex: Int, startPositionMs: Long)
    fun addMediaItems(items: List<TransportItem>)
    fun addMediaItems(index: Int, items: List<TransportItem>)
    /** Индексы остаются абсолютными, даже когда старые элементы волны выгружены из декодера. */
    fun trimWaveHistory(itemAt: (Int) -> TransportItem) {}
    fun restoreWaveHistory() {}
    fun removeMediaItem(index: Int)
    fun getMediaItemAt(index: Int): TransportItem

    fun seekTo(positionMs: Long)
    fun seekTo(mediaItemIndex: Int, positionMs: Long)
    fun seekToNextMediaItem()
    fun seekToPreviousMediaItem()
    fun hasNextMediaItem(): Boolean
    fun hasPreviousMediaItem(): Boolean

    /**
     * Порядок воспроизведения элементов (индексы «окон» Timeline с учётом перемешивания).
     * Пустой список — если порядок определить нельзя, тогда вызывающий использует порядок 0..N-1.
     */
    fun getPlaybackOrder(): List<Int>

    fun addListener(listener: Listener)
    fun removeListener(listener: Listener)

    interface Listener {
        fun onPlaybackStateChanged(playbackState: Int) {}
        fun onIsPlayingChanged(isPlaying: Boolean) {}
        fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {}
        fun onRepeatModeChanged(repeatMode: Int) {}
        fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {}
        fun onTimelineChanged(reason: Int) {}
        fun onMediaItemTransition(mediaItem: TransportItem?, reason: Int) {}
        fun onPositionDiscontinuity(oldPosition: PositionInfo, newPosition: PositionInfo, reason: Int) {}
        fun onPlayerError(error: Throwable) {}
    }

    class PositionInfo(val positionMs: Long)

    companion object {
        const val STATE_IDLE = 1
        const val STATE_BUFFERING = 2
        const val STATE_READY = 3
        const val STATE_ENDED = 4

        const val REPEAT_MODE_OFF = 0
        const val REPEAT_MODE_ONE = 1
        const val REPEAT_MODE_ALL = 2

        const val TIMELINE_CHANGE_REASON_SOURCE_UPDATE = 0
        const val TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED = 1

        const val MEDIA_ITEM_TRANSITION_REASON_REPEAT = 0
        const val MEDIA_ITEM_TRANSITION_REASON_AUTO = 1
        const val MEDIA_ITEM_TRANSITION_REASON_SEEK = 2
        const val MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED = 3

        const val DISCONTINUITY_REASON_AUTO_TRANSITION = 0
        const val DISCONTINUITY_REASON_SEEK = 1
        const val DISCONTINUITY_REASON_REMOVE = 3
        const val DISCONTINUITY_REASON_INTERNAL = 4

        const val PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST = 1
        const val PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS = 2
        const val PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY = 3
        const val PLAY_WHEN_READY_CHANGE_REASON_REMOTE = 6
        const val PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM = 7
    }
}

/**
 * Элемент очереди транспорта (аналог androidx.media3.common.MediaItem):
 * источник звука плюс метаданные для системной медиасессии.
 */
data class TransportItem(
    val mediaId: String = "",
    val uri: Uri,
    val title: String? = null,
    val artist: String? = null,
    val albumTitle: String? = null,
    val artworkUri: Uri? = null
) {
    companion object {
        fun fromUri(uri: Uri): TransportItem = TransportItem(uri = uri)
    }
}
