package com.myplayer.app

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Обёртка над Media3 [Player] (MediaController сервисного плеера или отдельный ExoPlayer),
 * представляющая его общему коду как [PlayerTransport].
 *
 * Значения констант Media3 и PlayerTransport совпадают, поэтому состояние и причины переходов
 * передаются без преобразований.
 */
@UnstableApi
class Media3PlayerTransport(private val player: Player) : PlayerTransport {

    // Храним только метаданные старых треков волны, без MediaSource и Timeline обеих дек.
    private val history = ArrayList<TransportItem>()
    private val listeners = CopyOnWriteArrayList<PlayerTransport.Listener>()

    private val mediaListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            for (listener in listeners) listener.onPlaybackStateChanged(playbackState)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            for (listener in listeners) listener.onIsPlayingChanged(isPlaying)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            for (listener in listeners) listener.onPlayWhenReadyChanged(playWhenReady, reason)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            if (repeatMode == Player.REPEAT_MODE_ALL) restoreWaveHistory()
            for (listener in listeners) listener.onRepeatModeChanged(repeatMode)
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (shuffleModeEnabled) restoreWaveHistory()
            for (listener in listeners) listener.onShuffleModeEnabledChanged(shuffleModeEnabled)
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (timeline.isEmpty) history.clear()
            for (listener in listeners) listener.onTimelineChanged(reason)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (player.currentMediaItemIndex in 0..4) restoreWaveHistory()
            val item = mediaItem?.let { toTransportItem(it) }
            for (listener in listeners) listener.onMediaItemTransition(item, reason)
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            val old = PlayerTransport.PositionInfo(oldPosition.positionMs)
            val new = PlayerTransport.PositionInfo(newPosition.positionMs)
            for (listener in listeners) listener.onPositionDiscontinuity(old, new, reason)
        }

        override fun onPlayerError(error: PlaybackException) {
            for (listener in listeners) listener.onPlayerError(error)
        }
    }

    override val mediaItemCount: Int get() = history.size + player.mediaItemCount
    override val currentMediaItemIndex: Int get() =
        player.currentMediaItemIndex.let { if (it < 0) it else it + history.size }
    override val currentMediaItem: TransportItem? get() = player.currentMediaItem?.let { toTransportItem(it) }
    override val duration: Long get() = player.duration
    override val currentPosition: Long get() = player.currentPosition
    override val isPlaying: Boolean get() = player.isPlaying
    override var playWhenReady: Boolean
        get() = player.playWhenReady
        set(value) {
            player.playWhenReady = value
        }
    override val playbackState: Int get() = player.playbackState
    override var repeatMode: Int
        get() = player.repeatMode
        set(value) {
            if (value == Player.REPEAT_MODE_ALL) restoreWaveHistory()
            player.repeatMode = value
        }
    override var shuffleModeEnabled: Boolean
        get() = player.shuffleModeEnabled
        set(value) {
            if (value) restoreWaveHistory()
            player.shuffleModeEnabled = value
        }

    override fun play() = player.play()
    override fun pause() = player.pause()
    override fun stop() = player.stop()
    override fun prepare() = player.prepare()
    override fun release() = player.release()

    override fun setMediaItems(items: List<TransportItem>, startIndex: Int, startPositionMs: Long) {
        history.clear()
        player.setMediaItems(items.map { toMediaItem(it) }, startIndex, startPositionMs)
    }

    override fun addMediaItems(items: List<TransportItem>) {
        player.addMediaItems(items.map { toMediaItem(it) })
    }

    override fun addMediaItems(index: Int, items: List<TransportItem>) {
        restoreWaveHistory()
        player.addMediaItems(index, items.map { toMediaItem(it) })
    }

    override fun trimWaveHistory(itemAt: (Int) -> TransportItem) {
        if (player.shuffleModeEnabled || player.repeatMode == Player.REPEAT_MODE_ALL ||
            !player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) return
        val current = player.currentMediaItemIndex
        if (current < 96 || current >= player.mediaItemCount) return
        val count = current - 48
        val offset = history.size
        val archived = List(count) { itemAt(offset + it) }
        // MediaController может синхронно вызвать onTimelineChanged из removeMediaItems.
        val mediaItemCountBeforeTrim = player.mediaItemCount
        history.addAll(archived)
        player.removeMediaItems(0, count)
        if (player.mediaItemCount == mediaItemCountBeforeTrim) history.subList(offset, history.size).clear()
    }

    override fun restoreWaveHistory() {
        if (history.isEmpty() || !player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) return
        val previous = history.toList()
        val activeCount = player.mediaItemCount
        history.clear()
        player.addMediaItems(0, previous.map { toMediaItem(it) })
        if (player.mediaItemCount == activeCount) history.addAll(previous)
    }

    override fun removeMediaItem(index: Int) {
        if (index < history.size) history.removeAt(index)
        else player.removeMediaItem(index - history.size)
    }

    override fun getMediaItemAt(index: Int): TransportItem =
        if (index < history.size) history[index] else toTransportItem(player.getMediaItemAt(index - history.size))

    override fun seekTo(positionMs: Long) = player.seekTo(positionMs)

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        if (mediaItemIndex < history.size) restoreWaveHistory()
        if (mediaItemIndex >= history.size) player.seekTo(mediaItemIndex - history.size, positionMs)
    }

    override fun seekToNextMediaItem() = player.seekToNextMediaItem()

    override fun seekToPreviousMediaItem() {
        if (player.currentMediaItemIndex <= 1) restoreWaveHistory()
        player.seekToPreviousMediaItem()
    }

    override fun hasNextMediaItem(): Boolean = player.hasNextMediaItem()

    override fun hasPreviousMediaItem(): Boolean = history.isNotEmpty() || player.hasPreviousMediaItem()

    /** Обход Timeline по порядку воспроизведения (с учётом перемешивания). */
    override fun getPlaybackOrder(): List<Int> {
        val count = player.mediaItemCount
        val timeline = player.currentTimeline
        val shuffle = player.shuffleModeEnabled
        if (timeline.isEmpty || timeline.windowCount != count) return emptyList()
        val order = ArrayList<Int>(mediaItemCount)
        order.addAll(history.indices)
        var index = timeline.getFirstWindowIndex(shuffle)
        var guard = 0
        while (index != C_INDEX_UNSET && guard < count) {
            if (index in 0 until count) order.add(index + history.size)
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffle)
            guard++
        }
        return if (order.size == mediaItemCount) order else emptyList()
    }

    override fun addListener(listener: PlayerTransport.Listener) {
        if (listeners.isEmpty()) player.addListener(mediaListener)
        if (listener !in listeners) listeners.add(listener)
    }

    override fun removeListener(listener: PlayerTransport.Listener) {
        listeners.remove(listener)
        if (listeners.isEmpty()) player.removeListener(mediaListener)
    }

    companion object {
        // androidx.media3.common.C.INDEX_UNSET
        private const val C_INDEX_UNSET = -1

        fun toMediaItem(item: TransportItem): MediaItem =
            MediaItem.Builder()
                .setMediaId(item.mediaId)
                .setUri(item.uri)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(item.title)
                        .setArtist(item.artist)
                        .setAlbumTitle(item.albumTitle)
                        .setArtworkUri(item.artworkUri)
                        .build()
                )
                .build()

        fun toTransportItem(item: MediaItem): TransportItem =
            TransportItem(
                mediaId = item.mediaId,
                uri = item.localConfiguration?.uri ?: item.requestMetadata.mediaUri ?: Uri.EMPTY,
                title = item.mediaMetadata.title?.toString(),
                artist = item.mediaMetadata.artist?.toString(),
                albumTitle = item.mediaMetadata.albumTitle?.toString(),
                artworkUri = item.mediaMetadata.artworkUri
            )
    }
}
