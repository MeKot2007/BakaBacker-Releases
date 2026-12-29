package com.myplayer.app.system

import android.net.Uri
import com.myplayer.app.PlayerTransport
import com.myplayer.app.TransportItem

/**
 * Транспорт, который только запоминает вызовы: горячие клавиши и системные кнопки
 * проверяются на нём — без движка и без звука.
 */
internal class ScriptedTransport : PlayerTransport {
    /** Вызовы по порядку: `play`, `pause`, `next`, `seek:<мс>`… */
    val calls = ArrayList<String>()
    var playing = false
    var position = 0L
    var length = 200_000L
    var state = PlayerTransport.STATE_READY
    var item: TransportItem? = TransportItem(uri = Uri.parse("file:///a.wav"), title = "A", artist = "B")
    val listeners = ArrayList<PlayerTransport.Listener>()

    override val mediaItemCount: Int get() = if (item == null) 0 else 1
    override val currentMediaItemIndex: Int get() = 0
    override val currentMediaItem: TransportItem? get() = item
    override val duration: Long get() = length
    override val currentPosition: Long get() = position
    override val isPlaying: Boolean get() = playing
    /** Намерение играть задаётся отдельно от факта: так воспроизводится буферизация. */
    override var playWhenReady: Boolean = false
    override val playbackState: Int get() = state
    override var repeatMode: Int = PlayerTransport.REPEAT_MODE_OFF
    override var shuffleModeEnabled: Boolean = false

    override fun play() { calls += "play"; playing = true }
    override fun pause() { calls += "pause"; playing = false }
    override fun stop() { calls += "stop" }
    override fun prepare() { calls += "prepare" }
    override fun release() { calls += "release" }
    override fun setMediaItems(items: List<TransportItem>, startIndex: Int, startPositionMs: Long) { calls += "set:${items.size}" }
    override fun addMediaItems(items: List<TransportItem>) { calls += "add" }
    override fun addMediaItems(index: Int, items: List<TransportItem>) { calls += "add" }
    override fun removeMediaItem(index: Int) { calls += "remove" }
    override fun getMediaItemAt(index: Int): TransportItem = item!!
    override fun seekTo(positionMs: Long) { calls += "seek:$positionMs"; position = positionMs.coerceIn(0L, length) }
    override fun seekTo(mediaItemIndex: Int, positionMs: Long) { calls += "seek:$mediaItemIndex" }
    override fun seekToNextMediaItem() { calls += "next" }
    override fun seekToPreviousMediaItem() { calls += "prev" }
    override fun hasNextMediaItem(): Boolean = true
    override fun hasPreviousMediaItem(): Boolean = true
    override fun getPlaybackOrder(): List<Int> = listOf(0)
    override fun addListener(listener: PlayerTransport.Listener) { listeners += listener }
    override fun removeListener(listener: PlayerTransport.Listener) { listeners -= listener }

    /** Событие всем подписчикам (оболочка, медиасессия). */
    fun emit(event: PlayerTransport.Listener.() -> Unit) { listeners.toList().forEach(event) }
}
