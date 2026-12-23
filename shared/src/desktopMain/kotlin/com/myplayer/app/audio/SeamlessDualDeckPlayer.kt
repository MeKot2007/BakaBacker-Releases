package com.myplayer.app.audio

import android.net.Uri
import android.util.Log
import com.myplayer.app.PlayerTransport
import com.myplayer.app.TransportItem
import com.myplayer.app.compat.AndroidCompatEnv
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

/** Пороги движка (мс); там, где они есть у Android-плеера, взяты оттуда. */
internal class EngineTuning(
    /** Предбуферизация фоновой декой дольше этого — и перемотка выполняется обычным способом. */
    val seekTimeoutMs: Long = 1_600L,

    /** Длительность кроссфейда при бесшовной перемотке. */
    val crossfadeMs: Int = 24,

    /** Нарастание при старте и возобновлении: убирает щелчок на первом кадре. */
    val startFadeMs: Int = 3,

    /** Буфер, с которого начинается воспроизведение. */
    val startBufferMs: Int = 60,

    /** Буфер, с которого возобновляется воспроизведение после недогрузки. */
    val rebufferMs: Int = 120,

    /** Запас вперёд от читателя. */
    val forwardBufferMs: Int = 5_000,

    /** RAM back-buffer позади читателя: перемотка назад в этих пределах не декодирует. */
    val backBufferMs: Int = 10_000,

    /** За столько до конца трека открывается следующий, чтобы стык был бесшовным. */
    val primeLeadMs: Long = 1_500L,

    /** Частоты, которые сводятся в один поток через ресемплирование (стики между ними бесшовные). */
    val seamlessBaseRates: Set<Int> = setOf(44_100, 48_000)
)

/**
 * Двухдечный плеер: бесшовная перемотка и бесшовные стыки треков.
 *
 * Во время перемотки текущий голос продолжает звучать, пока вторая дека открывает и
 * прогревает новое место; когда буфер готов, выполняется кроссфейд (~24 мс) и смена деки.
 * Перемотка назад в пределах back-buffer и вовсе не требует декодирования: новый голос
 * читает тот же буфер. Перед концом трека следующий открывается на свободной деке и
 * принимает очередь в том же куске, где закончился предыдущий.
 *
 * События и значения состояний совпадают с Media3, поэтому очередь, повторы и
 * перемешивание в общем коде работают на Desktop без изменений. Методы [PlayerTransport]
 * потокобезопасны; события слушателям доставляются через [events].
 */
internal class SeamlessDualDeckPlayer(
    bridge: AudioOutputBridge,
    private val inputFactory: (Uri) -> MediaInput,
    private val events: Executor = AndroidCompatEnv.mainExecutor,
    scheduler: ScheduledExecutorService? = null,
    private val random: Random = Random(System.nanoTime()),
    private val tuning: EngineTuning = EngineTuning(),
    profile: OutputProfile = OutputProfile.DEFAULT
) : PlayerTransport {
    companion object {
        private const val TAG = "DualDeck"
        private const val TICK_MS = 10L

        /** media3 C.TIME_UNSET: длительность ещё неизвестна. */
        private const val TIME_UNSET = Long.MIN_VALUE + 1

        /** Переход не связан со сменой элемента: сообщать onMediaItemTransition не нужно. */
        private const val NO_TRANSITION = -1
    }

    private class PendingSeek(
        val requestId: Int,
        val deck: Deck,
        val itemIndex: Int,
        val positionMs: Long,
        val startedNanos: Long
    )

    private val lock = Object()
    private val ownsScheduler = scheduler == null
    private val scheduler: ScheduledExecutorService = scheduler ?: Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "baka-player").apply { isDaemon = true }
    }
    private val lineListener = object : AudioOutputLine.Listener {
        override fun onSourceExhausted(source: DeckVoice, successor: DeckVoice?) {
            // очередь перешла в потоке микшера: плеер разбирается с этим в ближайшем такте
            takeovers += source to successor
            scheduleTick(0)
        }

        override fun onOutputFailed(message: String) {
            outputFailure = message
            scheduleTick(0)
        }
    }

    /** Открытый в данный момент поток вывода; null — поток закрыт. */
    internal fun openStream(): AudioOutputLine.StreamInfo? = line.openStream

    /** Подписывает на сведения об открытом потоке (индикатор тракта, откат на запасное устройство). */
    fun addStreamListener(listener: AudioOutputLine.Listener) {
        line.addStreamListener(listener)
    }

    /** true — плеер освобождён и больше не воспроизводит. */
    val isReleased: Boolean get() = released

    /** Число голосов на линии вывода (диагностика и тесты). */
    val voiceCount: Int get() = line.sourceCount
    private val line = AudioOutputLine(bridge, lineListener)
    private val decks = arrayOf(Deck("baka-deck-A", inputFactory), Deck("baka-deck-B", inputFactory))

    /** Устройство и формат тракта: их задаёт Hi-Fi движок, плеер применяет к новым загрузкам. */
    @Volatile
    private var profile = profile

    init {
        line.setDevice(profile.deviceId, profile.direct, profile.fallbackDeviceId)
        line.setBuffer(profile.periodMs, profile.bufferMs)
        DspBus.bypassed = profile.dspBypass
    }

    private val listeners = CopyOnWriteArrayList<PlayerTransport.Listener>()
    private val items = ArrayList<TransportItem>()

    /** Длительности источников (uri → мкс), узнанные при открытии. */
    private val knownDurations = com.myplayer.app.boundedPlayerCache<String, Long>(512)

    /** Источники, которые не открылись при подготовке следующего трека: через них очередь перескакивает. */
    private val brokenUris = HashSet<String>()
    private val takeovers = ConcurrentLinkedQueue<Pair<DeckVoice, DeckVoice?>>()
    private val tickPending = AtomicBoolean(false)

    private var order = PlaybackOrder(0, false, random)
    private var startPositionMs = 0L
    private var pendingTransitionReason = NO_TRANSITION

    /** Позиция, которую нужно сообщить в onPositionDiscontinuity, когда загрузка закончится. */
    private var pendingDiscontinuityMs: Long? = null
    private var pendingDiscontinuityReason = PlayerTransport.DISCONTINUITY_REASON_SEEK

    /** Момент, когда плеер заметил конец последнего трека (устройство доигрывает хвост). */
    private var endNoticedNanos = 0L
    private var pendingSeek: PendingSeek? = null
    private var seekRequestId = 0

    @Volatile
    private var activeVoice: DeckVoice? = null

    private val fadingVoices = ArrayList<DeckVoice>()
    private var primedVoice: DeckVoice? = null
    private var primingDeck: Deck? = null
    private var loadingDeck: Deck? = null

    @Volatile
    private var outputFailure: String? = null

    @Volatile
    private var released = false

    @Volatile
    private var state = PlayerTransport.STATE_IDLE

    @Volatile
    private var playingNow = false

    /** Позиция, пока активного голоса нет (до загрузки, после остановки). */
    @Volatile
    private var lastPositionMs = 0L

    @Volatile
    private var currentIndex = 0

    @Volatile
    private var itemCount = 0

    @Volatile
    private var currentItem: TransportItem? = null

    @Volatile
    private var currentDurationUs = 0L

    @Volatile
    private var playWhenReadyValue = false

    @Volatile
    private var repeatModeValue = PlayerTransport.REPEAT_MODE_OFF

    @Volatile
    private var shuffleValue = false

    // ==================== Состояние ====================

    override val mediaItemCount: Int get() = itemCount
    override val currentMediaItemIndex: Int get() = currentIndex
    override val currentMediaItem: TransportItem? get() = currentItem
    override val playbackState: Int get() = state
    override val isPlaying: Boolean get() = playingNow

    override var playWhenReady: Boolean
        get() = playWhenReadyValue
        set(value) = withEvents { queue -> if (value) playLocked(queue) else pauseLocked(queue) }

    override var repeatMode: Int
        get() = repeatModeValue
        set(value) = withEvents { queue -> setRepeatModeLocked(queue, value) }

    override var shuffleModeEnabled: Boolean
        get() = shuffleValue
        set(value) = withEvents { queue -> setShuffleLocked(queue, value) }

    override val duration: Long
        get() = if (currentDurationUs > 0) currentDurationUs / 1000 else TIME_UNSET

    override val currentPosition: Long
        get() = synchronized(lock) { positionLocked() }

    override fun getMediaItemAt(index: Int): TransportItem = synchronized(lock) {
        items.getOrNull(index) ?: throw IndexOutOfBoundsException("Нет элемента очереди с индексом $index")
    }

    override fun getPlaybackOrder(): List<Int> = synchronized(lock) { order.orderList() }

    override fun hasNextMediaItem(): Boolean = synchronized(lock) {
        order.nextItem(currentIndex, repeatModeValue) != PlaybackOrder.INDEX_UNSET
    }

    override fun hasPreviousMediaItem(): Boolean = synchronized(lock) {
        order.previousItem(currentIndex, repeatModeValue) != PlaybackOrder.INDEX_UNSET
    }

    override fun addListener(listener: PlayerTransport.Listener) {
        listeners += listener
    }

    override fun removeListener(listener: PlayerTransport.Listener) {
        listeners -= listener
    }

    // ==================== Управление ====================

    override fun setMediaItems(items: List<TransportItem>, startIndex: Int, startPositionMs: Long) = withEvents { queue ->
        val wasIdle = state == PlayerTransport.STATE_IDLE
        stopEverythingLocked()
        this.items.clear()
        this.items.addAll(items)
        brokenUris.clear()
        order.reset(items.size, shuffleValue)
        currentIndex = startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        this.startPositionMs = startPositionMs.coerceAtLeast(0L)
        lastPositionMs = this.startPositionMs
        publishCurrentItem()
        queue += timelineEvent(PlayerTransport.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
        // подготовленный плеер после смены очереди сам начинает загрузку, как Media3
        if (!wasIdle && items.isNotEmpty()) {
            startLoadingCurrentLocked(queue, PlayerTransport.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        }
        scheduleTick()
    }

    override fun prepare() = withEvents { queue ->
        if (state != PlayerTransport.STATE_IDLE || items.isEmpty()) return@withEvents
        startLoadingCurrentLocked(queue, PlayerTransport.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        scheduleTick()
    }

    override fun play() = withEvents { queue -> playLocked(queue) }

    private fun playLocked(queue: MutableList<() -> Unit>) {
        if (!playWhenReadyValue) {
            playWhenReadyValue = true
            queue += playWhenReadyEvent(true, PlayerTransport.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        }
        val active = activeVoice
        when (state) {
            PlayerTransport.STATE_IDLE -> if (items.isNotEmpty()) {
                startLoadingCurrentLocked(queue, PlayerTransport.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
            }
            PlayerTransport.STATE_ENDED -> restartLocked(queue)
            else -> if (active != null && !active.finished) {
                if (active.starved) {
                    handleStarvationLocked(queue, active)
                } else {
                    active.play(tuning.startFadeMs)
                    setPlayingLocked(queue, true)
                }
            }
        }
        scheduleTick()
    }

    /** После конца очереди воспроизведение начинается с первого элемента порядка. */
    private fun restartLocked(queue: MutableList<() -> Unit>) {
        val first = order.firstItem()
        if (first == PlaybackOrder.INDEX_UNSET) return
        currentIndex = first
        startPositionMs = 0L
        publishCurrentItem()
        startLoadingCurrentLocked(queue, PlayerTransport.MEDIA_ITEM_TRANSITION_REASON_SEEK)
    }

    override fun pause() = withEvents { queue -> pauseLocked(queue) }

    private fun pauseLocked(queue: MutableList<() -> Unit>) {
        if (!playWhenReadyValue) return
        playWhenReadyValue = false
        queue += playWhenReadyEvent(false, PlayerTransport.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        cancelPendingSeekLocked(queue, applyToActive = true)
        val active = activeVoice
        if (active != null && !active.finished) {
            active.hold()
            finishFadesLocked()
            // несыгранное в устройстве отбрасывается: возобновление продолжит с действительно проигранного кадра
            val latency = line.pauseNow()
            active.rewindTo(active.submittedEndFrame - latency)
            lastPositionMs = frameToMs(active, active.readFrame)
        } else {
            line.pauseNow()
        }
        setPlayingLocked(queue, false)
    }

    override fun stop() = withEvents { queue ->
        stopEverythingLocked()
        startPositionMs = 0L
        lastPositionMs = 0L
        setStateLocked(queue, PlayerTransport.STATE_IDLE)
        setPlayingLocked(queue, false)
    }

    /** Общая громкость 0..1 (плавно применяется микшером; нужна в прямых режимах без системного микшера). */
    fun setVolume(volume: Double) = line.setVolume(volume)

    /**
     * Применяет устройство и формат тракта: новая загрузка пойдёт уже по ним, а звучащее
     * подгоняется на ходу — см. [adaptToProfileLocked].
     */
    fun applyProfile(profile: OutputProfile) {
        val queue = ArrayList<() -> Unit>()
        synchronized(lock) {
            if (released) return
            this.profile = profile
            DspBus.bypassed = profile.dspBypass
            if (!profile.seamlessSeek && pendingSeek != null) cancelPendingSeekLocked(queue, applyToActive = true)
            // сначала голоса подгоняются под новое устройство и лишь затем линия переходит на него:
            // иначе микшер между этими шагами успевает открыть устройство со прежним форматом источника
            adaptToProfileLocked(queue)
            line.setDevice(profile.deviceId, profile.direct, profile.fallbackDeviceId)
            line.setBuffer(profile.periodMs, profile.bufferMs)
            line.wakeup()
            scheduleTick()
        }
        for (event in queue) dispatchEvent(event)
    }

    override fun release() {
        synchronized(lock) {
            if (released) return
            released = true
            stopEverythingLocked()
            listeners.clear()
        }
        line.close()
        for (deck in decks) deck.close()
        if (ownsScheduler) scheduler.shutdownNow()
    }

    private fun setRepeatModeLocked(queue: MutableList<() -> Unit>, value: Int) {
        if (value == repeatModeValue) return
        repeatModeValue = value
        queue += { for (listener in listeners) listener.onRepeatModeChanged(value) }
        // подготовленный сосед мог стать не тем, кто нужен теперь
        dropPrimedUnlessNextLocked()
        scheduleTick()
    }

    private fun setShuffleLocked(queue: MutableList<() -> Unit>, value: Boolean) {
        if (!order.setShuffled(value, currentIndex)) return
        shuffleValue = value
        queue += { for (listener in listeners) listener.onShuffleModeEnabledChanged(value) }
        dropPrimedUnlessNextLocked()
        scheduleTick()
    }

    // ==================== Перемотка и очередь ====================

    override fun seekTo(positionMs: Long) = withEvents { queue ->
        seekLocked(queue, currentIndex, positionMs)
    }

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) = withEvents { queue ->
        seekLocked(queue, mediaItemIndex, positionMs)
    }

    private fun seekLocked(queue: MutableList<() -> Unit>, mediaItemIndex: Int, positionMs: Long) {
        if (items.isEmpty()) return
        val index = mediaItemIndex.coerceIn(0, items.lastIndex)
        val position = positionMs.coerceAtLeast(0L)
        if (state == PlayerTransport.STATE_IDLE) {
            // до подготовки перемотка лишь выбирает начальное место
            currentIndex = index
            startPositionMs = position
            lastPositionMs = position
            publishCurrentItem()
            return
        }
        if (index == currentIndex && canUseSeamlessSeekLocked()) {
            seamlessSeekLocked(queue, position)
        } else {
            hardSeekLocked(queue, index, position)
        }
        scheduleTick()
    }

    /** Бесшовная предбуферизация нужна, когда музыка звучит: на паузе обрывать нечего. */
    private fun canUseSeamlessSeekLocked(): Boolean {
        val active = activeVoice ?: return false
        return profile.seamlessSeek && playWhenReadyValue &&
            (playingNow || state == PlayerTransport.STATE_BUFFERING) &&
            !active.finished
    }

    private fun seamlessSeekLocked(queue: MutableList<() -> Unit>, positionMs: Long) {
        // хвост прошлого кроссфейда завершается мгновенно
        finishFadesLocked()
        cancelPendingSeekLocked(queue, applyToActive = false)
        val active = activeVoice ?: return
        val deck = active.deck
        val targetFrame = deck.frameFor(positionMs * 1000L)
        if (targetFrame >= 0 && deck.ring.contains(targetFrame)) {
            // место уже в back-buffer: новый голос на той же деке, без декодирования
            val oldPosition = positionVoiceMs(active)
            val fresh = attachVoice(deck, currentIndex, targetFrame)
            if (playWhenReadyValue) fresh.play(tuning.crossfadeMs) else fresh.hold()
            retireLocked(queue, active, tuning.crossfadeMs)
            activeVoice = fresh
            fresh.active = true
            lastPositionMs = positionMs
            emitDiscontinuity(queue, oldPosition, positionMs, PlayerTransport.DISCONTINUITY_REASON_SEEK)
            return
        }
        // через вторую деку: текущая продолжает звучать, пока та прогревает новое место
        val standby = otherDeck(deck)
        releaseDeckLocked(standby)
        standby.load(requestFor(currentIndex, positionMs, companion = active))
        val pending = PendingSeek(++seekRequestId, standby, currentIndex, positionMs, System.nanoTime())
        pendingSeek = pending
    }

    private fun hardSeekLocked(queue: MutableList<() -> Unit>, index: Int, positionMs: Long) {
        cancelPendingSeekLocked(queue, applyToActive = false)
        val active = activeVoice
        val primed = primedVoice
        // следующий трек уже подготовлен: переключение без паузы на загрузку
        if (primed != null && primed.itemIndex == index && positionMs == 0L && primed.canTakeOver() &&
            (active == null || active.deck !== primed.deck)
        ) {
            val oldPosition = active?.let { positionVoiceMs(it) }
            if (active != null) retireLocked(queue, active, tuning.crossfadeMs)
            primedVoice = null
            if (playWhenReadyValue) primed.play(tuning.crossfadeMs) else primed.hold()
            currentIndex = index
            startPositionMs = 0L
            lastPositionMs = 0L
            publishCurrentItem()
            startVoiceLocked(queue, primed, index, PlayerTransport.MEDIA_ITEM_TRANSITION_REASON_SEEK)
            if (oldPosition != null) {
                emitDiscontinuity(queue, oldPosition, 0L, PlayerTransport.DISCONTINUITY_REASON_SEEK)
            }
            return
        }
        val oldPosition = if (index == currentIndex) active?.let { positionVoiceMs(it) } else null
        currentIndex = index
        startPositionMs = positionMs
        lastPositionMs = positionMs
        publishCurrentItem()
        startLoadingCurrentLocked(queue, PlayerTransport.MEDIA_ITEM_TRANSITION_REASON_SEEK)
        pendingDiscontinuityMs = oldPosition
    }

    override fun seekToNextMediaItem() = withEvents { queue ->
        val next = order.nextItem(currentIndex, repeatModeValue)
        if (next != PlaybackOrder.INDEX_UNSET) seekLocked(queue, next, 0L)
    }

    override fun seekToPreviousMediaItem() = withEvents { queue ->
        val previous = order.previousItem(currentIndex, repeatModeValue)
        if (previous != PlaybackOrder.INDEX_UNSET) seekLocked(queue, previous, 0L)
    }

    override fun addMediaItems(items: List<TransportItem>) = addMediaItems(this.items.size, items)

    override fun addMediaItems(index: Int, items: List<TransportItem>) = withEvents { queue ->
        if (items.isEmpty()) return@withEvents
        val at = index.coerceIn(0, this.items.size)
        val currentPlayPosition = order.positionOf(currentIndex)
        if (pendingSeek != null && pendingSeek!!.itemIndex >= at) cancelPendingSeekLocked(queue, applyToActive = false)
        this.items.addAll(at, items)
        order.insert(at, items.size, currentPlayPosition)
        if (at <= currentIndex) currentIndex += items.size
        for (voice in voicesLocked()) if (voice.itemIndex >= at) voice.itemIndex += items.size
        publishCurrentItem()
        queue += timelineEvent(PlayerTransport.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
        scheduleTick()
    }

    override fun removeMediaItem(index: Int) = withEvents { queue ->
        if (index !in items.indices) return@withEvents
        val wasCurrent = index == currentIndex
        cancelPendingSeekLocked(queue, applyToActive = false)
        items.removeAt(index)
        order.remove(index)
        for (voice in voicesLocked()) {
            when {
                voice.itemIndex == index -> detachLocked(voice)
                voice.itemIndex > index -> voice.itemIndex--
            }
        }
        if (items.isEmpty()) {
            stopEverythingLocked()
            currentIndex = 0
            startPositionMs = 0L
            lastPositionMs = 0L
            publishCurrentItem()
            setStateLocked(queue, PlayerTransport.STATE_IDLE)
            setPlayingLocked(queue, false)
        } else {
            if (index < currentIndex || (wasCurrent && currentIndex >= items.size)) currentIndex--
            publishCurrentItem()
            if (wasCurrent) {
                // на месте удалённого продолжает звучать вставший сюда элемент
                startPositionMs = 0L
                lastPositionMs = 0L
                startLoadingCurrentLocked(queue, PlayerTransport.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
                pendingDiscontinuityReason = PlayerTransport.DISCONTINUITY_REASON_REMOVE
            }
        }
        queue += timelineEvent(PlayerTransport.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
        scheduleTick()
    }

    // ==================== Внутренняя механика ====================

    private inline fun withEvents(crossinline block: (MutableList<() -> Unit>) -> Unit) {
        val queue = ArrayList<() -> Unit>()
        synchronized(lock) { block(queue) }
        for (event in queue) dispatchEvent(event)
    }

    private fun dispatchEvent(event: () -> Unit) {
        try {
            events.execute(Runnable { event() })
        } catch (e: Throwable) {
            Log.w(TAG, "Не удалось доставить событие плеера", e)
        }
    }

    private fun timelineEvent(reason: Int): () -> Unit =
        { for (listener in listeners) listener.onTimelineChanged(reason) }

    private fun playWhenReadyEvent(value: Boolean, reason: Int): () -> Unit =
        { for (listener in listeners) listener.onPlayWhenReadyChanged(value, reason) }

    private fun setStateLocked(queue: MutableList<() -> Unit>, value: Int) {
        if (state == value) return
        state = value
        queue += { for (listener in listeners) listener.onPlaybackStateChanged(value) }
    }

    private fun setPlayingLocked(queue: MutableList<() -> Unit>, value: Boolean) {
        if (playingNow == value) return
        playingNow = value
        queue += { for (listener in listeners) listener.onIsPlayingChanged(value) }
    }

    private fun emitDiscontinuity(queue: MutableList<() -> Unit>, oldMs: Long, newMs: Long, reason: Int) {
        queue += {
            for (listener in listeners) {
                listener.onPositionDiscontinuity(
                    PlayerTransport.PositionInfo(oldMs.coerceAtLeast(0L)),
                    PlayerTransport.PositionInfo(newMs.coerceAtLeast(0L)),
                    reason
                )
            }
        }
    }

    private fun emitTransition(queue: MutableList<() -> Unit>, item: TransportItem?, reason: Int) {
        queue += { for (listener in listeners) listener.onMediaItemTransition(item, reason) }
    }

    /** Публикует текущий элемент и его известную длительность для чтения без блокировки. */
    private fun publishCurrentItem() {
        itemCount = items.size
        val item = items.getOrNull(currentIndex)
        currentItem = item
        currentDurationUs = item?.let { knownDurations[it.uri.toString()] } ?: 0L
    }

    private fun frameToMs(voice: DeckVoice, frame: Long): Long = voice.deck.positionUsOf(frame) / 1000

    /** Проигранная позиция голоса: отданное в устройство минус задержка вывода. */
    private fun playedFrame(voice: DeckVoice): Long =
        maxOf(voice.startFrame, voice.submittedEndFrame - line.latencyAt(System.nanoTime(), voice.sampleRate))

    private fun positionVoiceMs(voice: DeckVoice): Long =
        if (playingNow) frameToMs(voice, playedFrame(voice)) else frameToMs(voice, voice.readFrame)

    private fun positionLocked(): Long {
        pendingSeek?.let { return it.positionMs }
        val active = activeVoice ?: return lastPositionMs
        if (active.finished) {
            val durationMs = currentDurationUs / 1000
            return (if (durationMs > 0) durationMs else frameToMs(active, active.submittedEndFrame)).coerceAtLeast(0L)
        }
        return positionVoiceMs(active).coerceAtLeast(0L)
    }

    private fun otherDeck(deck: Deck): Deck = if (deck === decks[0]) decks[1] else decks[0]

    private fun voicesLocked(): List<DeckVoice> = ArrayList<DeckVoice>().apply {
        activeVoice?.let { add(it) }
        addAll(fadingVoices)
        primedVoice?.let { add(it) }
    }

    private fun attachVoice(deck: Deck, index: Int, startFrame: Long): DeckVoice =
        DeckVoice(deck, index, startFrame).also { line.addSource(it) }

    /** Снимает голос с линии и очищает все ссылки на него. */
    private fun detachLocked(voice: DeckVoice) {
        voice.silence()
        line.removeSource(voice)
        voice.deck.unregisterVoice(voice)
        voice.active = false
        if (activeVoice === voice) activeVoice = null
        if (primedVoice === voice) primedVoice = null
        fadingVoices.remove(voice)
        // После кроссфейда у той же деки может остаться новый голос.
        if (!deckInUseLocked(voice.deck)) voice.deck.cancelIfUnused()
    }

    /** Голос уступает место новому: затихает за [fadeMs] и снимается с линии. */
    private fun retireLocked(queue: MutableList<() -> Unit>, voice: DeckVoice, fadeMs: Int) {
        voice.active = false
        if (fadeMs > 0) {
            voice.fadeOut(fadeMs)
            fadingVoices += voice
        } else {
            detachLocked(voice)
        }
    }

    /** Мгновенно завершает идущие кроссфейды. */
    private fun finishFadesLocked() {
        for (voice in fadingVoices.toList()) detachLocked(voice)
    }

    /** Снимает с деки подготовленный и затихающие голоса: она нужна под другую работу. */
    private fun releaseDeckLocked(deck: Deck) {
        primedVoice?.let { if (it.deck === deck) detachLocked(it) }
        if (primingDeck === deck) primingDeck = null
        for (voice in fadingVoices.toList()) if (voice.deck === deck) detachLocked(voice)
    }

    private fun deckInUseLocked(deck: Deck): Boolean =
        voicesLocked().any { it.deck === deck } || loadingDeck === deck || primingDeck === deck ||
            pendingSeek?.deck === deck

    private fun freeDeckLocked(): Deck? = decks.firstOrNull { !deckInUseLocked(it) }

    /** Запрос деке; [companion] — звучащий голос, чей формат потока нужно сохранить для бесшовного стыка. */
    private fun requestFor(index: Int, positionMs: Long, companion: DeckVoice?): DeckRequest {
        val item = items.getOrNull(index) ?: throw IllegalStateException("В очереди нет элемента $index")
        val current = profile
        val referenceRate = companion?.sampleRate ?: 0
        return DeckRequest(
            itemIndex = index,
            uri = item.uri,
            startUs = positionMs * 1000L,
            formatPolicy = current.formatPolicy,
            deviceMask = current.deviceMask,
            outputRateFor = { source -> outputRateFor(source, referenceRate, current) },
            forwardMs = tuning.forwardBufferMs,
            backBufferMs = tuning.backBufferMs,
            startBufferMs = tuning.startBufferMs,
            profile = current
        )
    }

    /** Частота потока для источника с частотой [source]: 0 — естественная. */
    private fun outputRateFor(source: Int, referenceRate: Int, current: OutputProfile): Int {
        val device = current.device
        return when {
            // железо не принимает частоту источника: пересэмплирует сам движок, без системного микшера
            device != null && !device.supportsRate(source) -> device.nearestRate(source)
            // базовые частоты сводятся в один поток ресемплированием; Hi-Res остаётся нативным
            referenceRate > 0 && source != referenceRate &&
                source in tuning.seamlessBaseRates && referenceRate in tuning.seamlessBaseRates -> referenceRate
            else -> 0
        }
    }

    /**
     * Подходит ли дека к профилю тракта: частота, с которой она читает, допустима для нового
     * устройства, а целочисленный тракт не требует данных, которые уже прошли через float.
     */
    private fun deckFitsProfileLocked(deck: Deck, companion: DeckVoice?): Boolean {
        val current = profile
        val request = deck.request
        if (request == null) return deck.info == null
        // запрос построен уже под этот профиль: его частота и формат верны по построению
        if (request.profile.formatPolicy == current.formatPolicy && request.profile.deviceMask == current.deviceMask &&
            request.profile.device === current.device
        ) {
            return true
        }
        // дека ещё открывается по прежнему профилю: неизвестно, что она прочтёт, — надёжнее перезапустить
        val info = deck.info ?: return false
        val source = deck.sourceSampleRate
        val wantedRate = outputRateFor(source, companion?.sampleRate ?: 0, current)
        val device = current.device
        val rateOk = when {
            source <= 0 -> true
            wantedRate > 0 -> deck.sampleRate == wantedRate
            // новая частота не требуется: звучит родная либо сведённая с играющим треком (стык базовых частот)
            deck.sampleRate == source -> true
            companion != null && deck.sampleRate == companion.sampleRate &&
                (device == null || device.supportsRate(deck.sampleRate)) -> true
            else -> false
        }
        if (!rateOk) return false
        // 32-битный целый источник, округлённый до float, целым уже не станет: нужен новый разбор
        return !(info.integerSource && info.bitsPerSample >= 32 && deck.format == PcmSampleFormat.F32 &&
            OutputFormat.resolve(deck.naturalFormat, current.formatPolicy, current.deviceMask) != PcmSampleFormat.F32)
    }

    /**
     * Подгоняет звучащее под новый профиль тракта. Голосу, которому подходит частота, меняется лишь
     * формат кодирования — звук не прерывается. Если новое устройство не принимает частоту источника,
     * текущий трек перезагружается на своём месте (короткий разрыв, как у обычной перемотки);
     * подготовленные по прежнему профилю следующий трек и перемотка начинаются заново.
     */
    private fun adaptToProfileLocked(queue: MutableList<() -> Unit>) {
        val active = activeVoice
        // перемотка, которая готовилась по прежнему профилю, начинается заново уже по новому
        var redoSeek: Pair<Int, Long>? = null
        pendingSeek?.let { pending ->
            if (!deckFitsProfileLocked(pending.deck, active)) {
                redoSeek = pending.itemIndex to pending.positionMs
                cancelPendingSeekLocked(queue, applyToActive = false)
            }
        }
        val loading = loadingDeck
        val priming = primingDeck
        val primed = primedVoice
        if (active != null && !active.finished && !deckFitsProfileLocked(active.deck, null)) {
            reloadCurrentLocked(queue)
        } else if (active == null && loading != null && !deckFitsProfileLocked(loading, null)) {
            // текущий трек ещё грузится по прежнему профилю
            reloadCurrentLocked(queue)
        }
        // сосед, который готовился по прежнему профилю, готовится заново уже по новому
        if (priming != null && !deckFitsProfileLocked(priming, active)) {
            priming.cancel()
            if (primingDeck === priming) primingDeck = null
        }
        if (primedVoice === primed && primed != null && !deckFitsProfileLocked(primed.deck, activeVoice)) {
            detachLocked(primed)
        }
        val applied = profile
        for (voice in voicesLocked()) {
            voice.format = OutputFormat.resolve(voice.deck.naturalFormat, applied.formatPolicy, applied.deviceMask)
        }
        redoSeek?.let { (index, position) -> seekLocked(queue, index, position) }
    }

    /** Перезагружает текущий трек с проигрываемой позиции; смена элемента не сообщается. */
    private fun reloadCurrentLocked(queue: MutableList<() -> Unit>) {
        val position = positionLocked()
        startPositionMs = position
        lastPositionMs = position
        startLoadingCurrentLocked(queue, NO_TRANSITION)
        pendingDiscontinuityMs = position
        pendingDiscontinuityReason = PlayerTransport.DISCONTINUITY_REASON_INTERNAL
    }

    /** Достаточно ли деке данных с кадра [startFrame], чтобы начать с ним работать. */
    private fun deckReadyLocked(deck: Deck, startFrame: Long, bufferMs: Int): Boolean =
        deck.endOfInput || deck.framesAhead(startFrame) >= bufferMs.toLong() * deck.sampleRate / 1000

    /** Останавливает всё звучащее и загружает текущий элемент с [startPositionMs]. */
    private fun startLoadingCurrentLocked(queue: MutableList<() -> Unit>, transitionReason: Int) {
        cancelPendingSeekLocked(queue, applyToActive = false)
        stopVoicesLocked()
        line.flushNow()
        pendingTransitionReason = transitionReason
        pendingDiscontinuityMs = null
        pendingDiscontinuityReason = PlayerTransport.DISCONTINUITY_REASON_SEEK
        setStateLocked(queue, PlayerTransport.STATE_BUFFERING)
        setPlayingLocked(queue, false)
        val deck = freeDeckLocked() ?: decks[0]
        loadingDeck = deck
        deck.load(requestFor(currentIndex, startPositionMs, companion = null))
    }

    private fun stopVoicesLocked() {
        for (voice in voicesLocked().toList()) detachLocked(voice)
        loadingDeck = null
        primingDeck = null
    }

    private fun stopEverythingLocked() {
        pendingSeek = null
        stopVoicesLocked()
        for (deck in decks) deck.cancel()
        line.flushNow()
        outputFailure = null
        endNoticedNanos = 0L
    }

    /** Голос готов: он становится текущим и звучит, если включено воспроизведение. */
    private fun startVoiceLocked(queue: MutableList<() -> Unit>, voice: DeckVoice, index: Int, transitionReason: Int) {
        if (primedVoice === voice) primedVoice = null
        if (primingDeck === voice.deck) primingDeck = null
        voice.active = true
        activeVoice = voice
        currentIndex = index
        startPositionMs = frameToMs(voice, voice.startFrame)
        lastPositionMs = startPositionMs
        rememberDuration(queue, index, voice.deck)
        publishCurrentItem()
        if (playWhenReadyValue && !voice.finished) {
            if (!voice.sounding) voice.play(tuning.startFadeMs)
        } else {
            voice.hold()
        }
        pendingDiscontinuityMs?.let { oldPosition ->
            pendingDiscontinuityMs = null
            // номинальная позиция старта: микшер мог уже уйти вперёд на буфер
            emitDiscontinuity(queue, oldPosition, startPositionMs, pendingDiscontinuityReason)
        }
        setStateLocked(queue, PlayerTransport.STATE_READY)
        setPlayingLocked(queue, playWhenReadyValue && !voice.finished && !voice.starved)
        if (transitionReason != NO_TRANSITION) emitTransition(queue, items.getOrNull(index), transitionReason)
    }

    private fun rememberDuration(queue: MutableList<() -> Unit>, index: Int, deck: Deck) {
        val item = items.getOrNull(index) ?: return
        val durationUs = deck.info?.durationUs?.takeIf { it > 0 } ?: return
        val key = item.uri.toString()
        if (knownDurations[key] == durationUs) return
        knownDurations[key] = durationUs
        if (index == currentIndex) {
            publishCurrentItem()
            queue += timelineEvent(PlayerTransport.TIMELINE_CHANGE_REASON_SOURCE_UPDATE)
        }
    }

    private fun scheduleTick(delayMs: Long = TICK_MS) {
        if (released) return
        if (!tickPending.compareAndSet(false, true)) return
        try {
            scheduler.schedule({ tick() }, delayMs, TimeUnit.MILLISECONDS)
        } catch (e: RejectedExecutionException) {
            tickPending.set(false)
        }
    }

    /** Один такт плеера: разбор смен дек, недогрузок, загрузок и подготовки стыков. */
    private fun tick() {
        tickPending.set(false)
        val queue = ArrayList<() -> Unit>()
        synchronized(lock) {
            if (released) return
            val failure = outputFailure
            if (failure != null) {
                outputFailure = null
                failCurrentLocked(queue, IOException("Устройство вывода недоступно: $failure"))
            } else {
                while (true) {
                    val takeover = takeovers.poll() ?: break
                    onTakeoverLocked(queue, takeover.first, takeover.second)
                }
                val active = activeVoice
                if (active != null && active.starved) handleStarvationLocked(queue, active)
                processPrimingLocked()
                if (activeVoice?.finished == true && pendingSeek == null) handleEndOfItemLocked(queue)
                if (activeVoice == null && loadingDeck != null) checkLoadingLocked(queue)
                pendingSeek?.let { checkPendingSeekLocked(queue, it) }
                dropPrimedUnlessNextLocked()
                startPrimingIfNeededLocked()
                for (voice in fadingVoices.toList()) if (!voice.wantsAudio()) detachLocked(voice)
                val busy = playingNow || pendingSeek != null || loadingDeck != null || primingDeck != null ||
                    fadingVoices.isNotEmpty() || activeVoice?.starved == true
                if (busy) scheduleTick(if (takeovers.isNotEmpty()) 0L else TICK_MS)
            }
        }
        for (event in queue) dispatchEvent(event)
    }

    private fun failCurrentLocked(queue: MutableList<() -> Unit>, error: Throwable) {
        Log.w(TAG, "Воспроизведение прервано", error)
        stopEverythingLocked()
        setStateLocked(queue, PlayerTransport.STATE_IDLE)
        setPlayingLocked(queue, false)
        queue += { for (listener in listeners) listener.onPlayerError(error) }
    }

    /** Микшер передал очередь: подготовленный голос стал текущим. */
    private fun onTakeoverLocked(queue: MutableList<() -> Unit>, old: DeckVoice, successor: DeckVoice?) {
        if (successor == null || activeVoice !== old) return
        val repeated = successor.itemIndex == old.itemIndex
        val oldPosition = frameToMs(old, old.submittedEndFrame)
        detachLocked(old)
        currentIndex = successor.itemIndex
        publishCurrentItem()
        startVoiceLocked(queue, successor, successor.itemIndex, NO_TRANSITION)
        emitTransition(
            queue,
            items.getOrNull(successor.itemIndex),
            if (repeated) PlayerTransport.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            else PlayerTransport.MEDIA_ITEM_TRANSITION_REASON_AUTO
        )
        emitDiscontinuity(
            queue,
            oldPosition,
            frameToMs(successor, successor.startFrame),
            PlayerTransport.DISCONTINUITY_REASON_AUTO_TRANSITION
        )
    }

    /** Буфер опустел раньше конца источника: BUFFERING, пока деки не наберётся буфер возобновления. */
    private fun handleStarvationLocked(queue: MutableList<() -> Unit>, voice: DeckVoice) {
        if (voice.finished) return
        setStateLocked(queue, PlayerTransport.STATE_BUFFERING)
        setPlayingLocked(queue, false)
        val deck = voice.deck
        val rebuffered = deck.endOfInput ||
            deck.framesAhead(voice.readFrame) >= tuning.rebufferMs.toLong() * voice.sampleRate / 1000
        if (rebuffered) {
            voice.clearStarvation()
            setStateLocked(queue, PlayerTransport.STATE_READY)
            if (playWhenReadyValue) {
                voice.play(tuning.startFadeMs)
                setPlayingLocked(queue, true)
            }
        }
    }

    /** Текущий трек доигран: повтор, следующий или конец очереди. */
    private fun handleEndOfItemLocked(queue: MutableList<() -> Unit>) {
        val active = activeVoice ?: return
        val next = nextPlayableLocked(order.nextItem(currentIndex, repeatModeValue))
        if (next == PlaybackOrder.INDEX_UNSET) {
            // конец очереди: даём устройству доиграть хвост
            val now = System.nanoTime()
            if (endNoticedNanos == 0L) endNoticedNanos = now
            if (line.latencyAt(now, active.sampleRate) > 0 && now - endNoticedNanos < 200_000_000L) {
                scheduleTick()
                return
            }
            val durationMs = currentDurationUs / 1000
            detachLocked(active)
            lastPositionMs = durationMs.coerceAtLeast(0L)
            endNoticedNanos = 0L
            setStateLocked(queue, PlayerTransport.STATE_ENDED)
            setPlayingLocked(queue, false)
            return
        }
        val primed = primedVoice
        if (primed != null && primed.itemIndex == next && (primed.canTakeOver() || primed.sounding)) {
            // очередь переходит в микшере; событие о смене уже в пути (микшер мог уже запустить
            // подготовленный голос и стоять в записи периода — тогда canTakeOver уже ложен)
            return
        }
        // следующий ещё не готов: тишина, пока он не откроется
        val repeated = next == currentIndex
        val reason = if (repeated) PlayerTransport.MEDIA_ITEM_TRANSITION_REASON_REPEAT
        else PlayerTransport.MEDIA_ITEM_TRANSITION_REASON_AUTO
        val oldPosition = frameToMs(active, active.submittedEndFrame)
        detachLocked(active)
        currentIndex = next
        startPositionMs = 0L
        lastPositionMs = 0L
        publishCurrentItem()
        if (primed != null && primed.itemIndex == next) {
            pendingTransitionReason = reason
            loadingDeck = primed.deck
            setStateLocked(queue, PlayerTransport.STATE_BUFFERING)
            setPlayingLocked(queue, false)
        } else {
            startLoadingCurrentLocked(queue, reason)
            pendingDiscontinuityMs = oldPosition
            pendingDiscontinuityReason = PlayerTransport.DISCONTINUITY_REASON_AUTO_TRANSITION
        }
    }

    /** Следующий за [start] элемент, пропуская источники, которые не открылись при подготовке. */
    private fun nextPlayableLocked(start: Int): Int {
        var candidate = start
        var guard = 0
        while (candidate != PlaybackOrder.INDEX_UNSET && guard <= order.size) {
            val item = items.getOrNull(candidate) ?: return PlaybackOrder.INDEX_UNSET
            if (item.uri.toString() !in brokenUris) return candidate
            candidate = order.nextItem(candidate, repeatModeValue)
            if (candidate == start) break
            guard++
        }
        return PlaybackOrder.INDEX_UNSET
    }

    /** Ждёт готовности деки с текущим элементом и запускает голос. */
    private fun checkLoadingLocked(queue: MutableList<() -> Unit>) {
        val deck = loadingDeck ?: return
        val request = deck.request
        if (request == null || request.generation != deck.generation) {
            loadingDeck = null
            return
        }
        when (deck.status) {
            Deck.STATUS_FAILED -> {
                loadingDeck = null
                failCurrentLocked(queue, deck.error ?: IOException("Не удалось открыть источник"))
            }
            Deck.STATUS_LOADING, Deck.STATUS_BUFFERING -> scheduleTick()
            else -> {
                val existing = primedVoice?.takeIf { it.deck === deck }
                val startFrame = existing?.startFrame ?: deck.frameFor(request.startUs)
                if (!deckReadyLocked(deck, startFrame, tuning.startBufferMs)) {
                    scheduleTick()
                    return
                }
                loadingDeck = null
                startVoiceLocked(
                    queue,
                    existing ?: attachVoice(deck, request.itemIndex, startFrame),
                    request.itemIndex,
                    pendingTransitionReason
                )
            }
        }
    }

    private fun checkPendingSeekLocked(queue: MutableList<() -> Unit>, pending: PendingSeek) {
        val deck = pending.deck
        val ready = deck.status == Deck.STATUS_READY &&
            deckReadyLocked(deck, deck.frameFor(pending.positionMs * 1000L), DeckVoice.MIN_TAKEOVER_MS)
        when {
            deck.status == Deck.STATUS_FAILED -> cancelPendingSeekLocked(queue, applyToActive = true)
            ready -> handoffLocked(queue, pending)
            System.nanoTime() - pending.startedNanos >= tuning.seekTimeoutMs * 1_000_000L ->
                cancelPendingSeekLocked(queue, applyToActive = true)
            else -> scheduleTick()
        }
    }

    /** Фоновая дека готова: кроссфейд и смена деки. */
    private fun handoffLocked(queue: MutableList<() -> Unit>, pending: PendingSeek) {
        pendingSeek = null
        val old = activeVoice
        val deck = pending.deck
        val fresh = attachVoice(deck, pending.itemIndex, deck.frameFor(pending.positionMs * 1000L))
        if (playWhenReadyValue) fresh.play(tuning.crossfadeMs) else fresh.hold()
        if (old != null) retireLocked(queue, old, tuning.crossfadeMs)
        activeVoice = fresh
        fresh.active = true
        currentIndex = pending.itemIndex
        lastPositionMs = pending.positionMs
        publishCurrentItem()
        emitDiscontinuity(
            queue,
            old?.let { positionVoiceMs(it) } ?: pending.positionMs,
            pending.positionMs,
            PlayerTransport.DISCONTINUITY_REASON_SEEK
        )
    }

    private fun cancelPendingSeekLocked(queue: MutableList<() -> Unit>, applyToActive: Boolean) {
        val pending = pendingSeek ?: return
        pendingSeek = null
        if (!applyToActive) {
            if (loadingDeck !== pending.deck) pending.deck.cancel()
            return
        }
        // перемотка всё равно нужна: не ждать кроссфейда — звук сразу переходит на готовую деку
        val old = activeVoice
        val oldPosition = old?.let { positionVoiceMs(it) }
        if (old != null) retireLocked(queue, old, 0)
        currentIndex = pending.itemIndex
        startPositionMs = pending.positionMs
        lastPositionMs = pending.positionMs
        publishCurrentItem()
        pendingTransitionReason = NO_TRANSITION
        pendingDiscontinuityMs = oldPosition
        pendingDiscontinuityReason = PlayerTransport.DISCONTINUITY_REASON_SEEK
        loadingDeck = pending.deck
        setStateLocked(queue, PlayerTransport.STATE_BUFFERING)
        setPlayingLocked(queue, false)
        scheduleTick()
    }

    /** Разбирает готовность деки, готовившей следующий трек. */
    private fun processPrimingLocked() {
        val deck = primingDeck ?: return
        when (deck.status) {
            Deck.STATUS_FAILED -> {
                deck.request?.let { request ->
                    brokenUris += request.uri.toString()
                    Log.w(TAG, "Следующий трек не открывается, очередь его перескочит: ${request.uri}", deck.error)
                }
                primingDeck = null
            }
            Deck.STATUS_READY -> {
                primingDeck = null
                val request = deck.request
                if (request != null && !deckFitsProfileLocked(deck, activeVoice)) {
                    // профиль тракта сменился, пока декодер открывался: голос в прежнем формате не годится
                    deck.cancel()
                } else if (request != null && deck.sampleRate > 0 && deck.channels > 0) {
                    // первый кадр декодера может лежать до начала трека (задержка кодера MP3/AAC)
                    val voice = attachVoice(deck, request.itemIndex, deck.frameFor(0L).coerceAtLeast(0L))
                    voice.prime()
                    primedVoice = voice
                }
            }
        }
    }

    /** Готовит следующий трек, когда текущий близок к концу. */
    private fun startPrimingIfNeededLocked() {
        val active = activeVoice ?: return
        if (primedVoice != null || primingDeck != null || pendingSeek != null || active.finished) return
        val deck = active.deck
        val nearEnd = deck.endOfInput || withinPrimeLeadLocked(active)
        if (!nearEnd) return
        val next = nextPlayableLocked(order.nextItem(currentIndex, repeatModeValue))
        if (next == PlaybackOrder.INDEX_UNSET) return
        val standby = freeDeckLocked() ?: return
        standby.load(requestFor(next, 0L, companion = active))
        primingDeck = standby
    }

    /** Осталось ли до конца трека меньше [EngineTuning.primeLeadMs]. */
    private fun withinPrimeLeadLocked(voice: DeckVoice): Boolean {
        val durationUs = knownDurations[items.getOrNull(voice.itemIndex)?.uri.toString()] ?: return false
        return durationUs - voice.deck.positionUsOf(voice.submittedEndFrame) < tuning.primeLeadMs * 1000
    }

    /** После смены повтора или очереди подготовленный голос может оказаться уже не следующим. */
    private fun dropPrimedUnlessNextLocked() {
        val next = order.nextItem(currentIndex, repeatModeValue)
        primedVoice?.let { if (activeVoice == null || it.itemIndex != next) detachLocked(it) }
        primingDeck?.let { deck ->
            val request = deck.request
            if (activeVoice == null || request == null || request.itemIndex != next) primingDeck = null
        }
    }
}
