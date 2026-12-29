package com.myplayer.app
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioAttributes as AndroidAudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.OptIn
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.myplayer.app.shared.R as SharedR
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.abs

/**
 * Общий LRU-дисковый кэш (~250 МБ) для треков Яндекс Музыки —
 * мгновенная перемотка, бесшовный Dual-Deck и экономия трафика.
 */
@OptIn(UnstableApi::class)
private object YandexAudioCacheHolder {
    private const val MAX_CACHE_BYTES = 250L * 1024L * 1024L

    @Volatile
    private var cache: SimpleCache? = null

    fun get(context: Context): SimpleCache {
        cache?.let { return it }
        synchronized(this) {
            cache?.let { return it }
            val appCtx = context.applicationContext
            val dir = File(appCtx.cacheDir, "ym_audio_cache")
            val evictor = LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES)
            val db = StandaloneDatabaseProvider(appCtx)
            return SimpleCache(dir, evictor, db).also { cache = it }
        }
    }
}

/**
 * Гибридный DataSource для локальных файлов, Яндекс Музыки (ym://track/{id})
 * и progressive-потоков SoundCloud (sc://prog/{id}) с общим 250 МБ SimpleCache.
 */
@OptIn(UnstableApi::class)
private class HybridYandexDataSource(
    private val appContext: Context,
    private val localFactory: DataSource.Factory,
    private val yandexFactory: DataSource.Factory,
    private val soundCloudProgressiveFactory: DataSource.Factory,
    private val youTubeFactory: DataSource.Factory
) : DataSource {
    private val listeners = ArrayList<TransferListener>()
    private var activeSource: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        listeners.add(transferListener)
        activeSource?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val scheme = dataSpec.uri.scheme
        val src = when (scheme) {
            "ym" -> {
                YandexMusicManager.ensureInitialized(appContext)
                yandexFactory.createDataSource()
            }
            "sc" -> {
                SoundCloudManager.ensureInitialized(appContext)
                soundCloudProgressiveFactory.createDataSource()
            }
            "yt" -> {
                YouTubeMusicManager.ensureInitialized(appContext)
                youTubeFactory.createDataSource()
            }
            else -> localFactory.createDataSource()
        }
        for (l in listeners) src.addTransferListener(l)
        activeSource = src
        return src.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        activeSource?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

    override fun getUri(): Uri? = activeSource?.uri

    override fun getResponseHeaders(): MutableMap<String, MutableList<String>> =
        activeSource?.responseHeaders ?: mutableMapOf()

    override fun close() {
        val src = activeSource
        activeSource = null
        src?.close()
    }
}

/**
 * Гибридная MediaSource.Factory:
 * - SoundCloud HLS (`sc://hls/{id}` и legacy `sc://track/{id}`) идёт напрямую через нативный
 *   Media3 `HlsMediaSource` — мгновенный старт, точная полная длительность из `#EXTINF`
 *   и мгновенная перемотка по сегментам fMP4/AAC/MP3;
 * - Локальные файлы, Яндекс Музыка (`ym://`) и progressive SoundCloud (`sc://prog/{id}`)
 *   идут через `DefaultMediaSourceFactory` + общий 250 МБ `SimpleCache`.
 */
@OptIn(UnstableApi::class)
private class HybridStreamingMediaSourceFactory(
    private val defaultFactory: DefaultMediaSourceFactory,
    private val soundCloudHlsFactory: HlsMediaSource.Factory
) : MediaSource.Factory {
    override fun setDrmSessionManagerProvider(drmSessionManagerProvider: DrmSessionManagerProvider): MediaSource.Factory {
        defaultFactory.setDrmSessionManagerProvider(drmSessionManagerProvider)
        soundCloudHlsFactory.setDrmSessionManagerProvider(drmSessionManagerProvider)
        return this
    }

    override fun setLoadErrorHandlingPolicy(loadErrorHandlingPolicy: LoadErrorHandlingPolicy): MediaSource.Factory {
        defaultFactory.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
        soundCloudHlsFactory.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
        return this
    }

    override fun getSupportedTypes(): IntArray = intArrayOf(C.CONTENT_TYPE_HLS, C.CONTENT_TYPE_OTHER)

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val uri = mediaItem.localConfiguration?.uri
        if (uri?.scheme == "sc" && uri.host != "prog") {
            return soundCloudHlsFactory.createMediaSource(mediaItem)
        }
        return defaultFactory.createMediaSource(mediaItem)
    }
}

@OptIn(UnstableApi::class)
private fun createHybridMediaSourceFactory(
    context: Context,
    extractorsFactory: DefaultExtractorsFactory
): MediaSource.Factory {
    val appCtx = context.applicationContext
    // Удаляем старую временную папку sc_hls_cache, если осталась от прошлых сборок
    runCatching { File(appCtx.cacheDir, "sc_hls_cache").deleteRecursively() }

    val localFactory = DefaultDataSource.Factory(appCtx)
    val yandexHttpFactory = DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(12_000)
        .setReadTimeoutMs(16_000)
        .setUserAgent("Yandex-Music-API")
    val scHttpFactory = DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(12_000)
        .setReadTimeoutMs(18_000)
        .setUserAgent(SoundCloudApi.DESKTOP_UA)
        .setDefaultRequestProperties(
            mapOf(
                "Origin" to "https://soundcloud.com",
                "Referer" to "https://soundcloud.com/"
            )
        )

    val yandexResolvingFactory = ResolvingDataSource.Factory(yandexHttpFactory) { spec ->
        val uri = spec.uri
        if (uri.scheme == "ym") {
            val trackId = uri.lastPathSegment?.takeIf { it.isNotBlank() }
                ?: throw IOException("Не указан ID трека Яндекс Музыки: $uri")
            val resolvedUrl = YandexMusicApi.resolveDirectAudioUrlBlocking(trackId)
                ?: throw IOException("Не удалось получить поток Яндекс Музыки для трека $trackId")
            spec.buildUpon()
                .setUri(Uri.parse(resolvedUrl))
                .setKey("ym_track_$trackId")
                .build()
        } else {
            spec
        }
    }

    val scProgressiveResolvingFactory = ResolvingDataSource.Factory(scHttpFactory) { spec ->
        val uri = spec.uri
        if (uri.scheme == "sc") {
            val trackId = uri.lastPathSegment?.takeIf { it.isNotBlank() }
                ?: throw IOException("Не указан ID трека SoundCloud: $uri")
            val resolvedUrl = SoundCloudApi.resolveDirectAudioUrlBlocking(trackId)
                ?: throw IOException("Не удалось получить progressive-поток SoundCloud для трека $trackId")
            spec.buildUpon()
                .setUri(Uri.parse(resolvedUrl))
                .setKey("sc_prog_$trackId")
                .build()
        } else {
            spec
        }
    }

    val sharedCache = YandexAudioCacheHolder.get(appCtx)
    val yandexCacheFactory = CacheDataSource.Factory()
        .setCache(sharedCache)
        .setCacheKeyFactory { spec ->
            val uri = spec.uri
            when (uri.scheme) {
                "ym" -> "ym_track_${uri.lastPathSegment.orEmpty()}"
                else -> spec.key ?: uri.toString()
            }
        }
        .setUpstreamDataSourceFactory(yandexResolvingFactory)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    val scProgressiveCacheFactory = CacheDataSource.Factory()
        .setCache(sharedCache)
        .setCacheKeyFactory { spec ->
            val uri = spec.uri
            when (uri.scheme) {
                "sc" -> "sc_prog_${uri.lastPathSegment.orEmpty()}"
                else -> spec.key ?: uri.toString()
            }
        }
        .setUpstreamDataSourceFactory(scProgressiveResolvingFactory)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    val ytHttpFactory = DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(12_000)
        .setReadTimeoutMs(18_000)

    val ytResolvingFactory = ResolvingDataSource.Factory(ytHttpFactory) { spec ->
        val uri = spec.uri
        if (uri.scheme == "yt") {
            val videoId = uri.lastPathSegment?.takeIf { it.isNotBlank() }
                ?: throw IOException("Не указан videoId YouTube Music: $uri")
            val resolved = YouTubeMusicApi.resolveAudioStreamBlocking(videoId)
                ?: throw IOException("Не удалось получить аудиопоток YouTube Music для $videoId")
            val headers = buildMap {
                put("User-Agent", resolved.userAgent)
                putAll(resolved.extraHeaders)
            }
            spec.buildUpon()
                .setUri(Uri.parse(resolved.url))
                .setKey("yt_track_$videoId")
                .setHttpRequestHeaders(headers)
                .build()
        } else {
            spec
        }
    }

    val ytCacheFactory = CacheDataSource.Factory()
        .setCache(sharedCache)
        .setCacheKeyFactory { spec ->
            val uri = spec.uri
            when (uri.scheme) {
                "yt" -> "yt_track_${uri.lastPathSegment.orEmpty()}"
                else -> spec.key ?: uri.toString()
            }
        }
        .setUpstreamDataSourceFactory(ytResolvingFactory)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    val hybridDataSourceFactory = DataSource.Factory {
        HybridYandexDataSource(appCtx, localFactory, yandexCacheFactory, scProgressiveCacheFactory, ytCacheFactory)
    }

    val scHlsResolvingFactory = ResolvingDataSource.Factory(scHttpFactory) { spec ->
        val uri = spec.uri
        if (uri.scheme == "sc") {
            SoundCloudManager.ensureInitialized(appCtx)
            val trackId = uri.lastPathSegment?.takeIf { it.isNotBlank() }
                ?: throw IOException("Не указан ID трека SoundCloud: $uri")
            val m3u8Url = SoundCloudApi.resolveHlsPlaylistUrlBlocking(trackId)
                ?: throw IOException("Не удалось получить HLS-плейлист SoundCloud для трека $trackId")
            spec.buildUpon()
                .setUri(Uri.parse(m3u8Url))
                .build()
        } else {
            spec
        }
    }

    val defaultFactory = DefaultMediaSourceFactory(hybridDataSourceFactory, extractorsFactory)
    val scHlsFactory = HlsMediaSource.Factory(scHlsResolvingFactory)
        .setAllowChunklessPreparation(true)

    return HybridStreamingMediaSourceFactory(defaultFactory, scHlsFactory)
}

/**
 * Потокобезопасный арбитр общего 64-bit DSP-процессора между двумя деками плеера.
 * Активная дека прогоняет PCM через DspEngineConnector.processor, а фоновая (пока греет буфер
 * в тишине) пропускает PCM напрямую без блокировок и конфликтов состояния.
 */
@OptIn(UnstableApi::class)
private class DualDeckDspArbitrator(
    private val delegate: AudioProcessor
) {
    private val lock = Any()

    @Volatile
    var ownerDeckId: Int = 0

    private var configuredDeckId: Int = -1
    private var configuredFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET

    fun createProxy(deckId: Int, onFrameRendered: (Int) -> Unit): AudioProcessor {
        return object : BaseAudioProcessor() {
            override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
                return if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) {
                    inputAudioFormat
                } else {
                    AudioProcessor.AudioFormat.NOT_SET
                }
            }

            override fun queueInput(inputBuffer: ByteBuffer) {
                val remaining = inputBuffer.remaining()
                if (remaining == 0) return

                if (ownerDeckId == deckId) {
                    var handledByDelegate = false
                    synchronized(lock) {
                        if (ownerDeckId == deckId) {
                            val needsReconfigure = configuredDeckId != deckId ||
                                    configuredFormat != inputAudioFormat ||
                                    (!delegate.isActive && EqualizerManager.state.value.enabled)
                            if (needsReconfigure) {
                                runCatching {
                                    delegate.configure(inputAudioFormat)
                                    delegate.flush()
                                }
                                configuredDeckId = deckId
                                configuredFormat = inputAudioFormat
                            }
                            if (delegate.isActive) {
                                delegate.queueInput(inputBuffer)
                                val processed = delegate.output
                                val outBytes = processed.remaining()
                                if (outBytes > 0) {
                                    val out = replaceOutputBuffer(outBytes)
                                    out.put(processed)
                                    out.flip()
                                }
                                if (inputBuffer.hasRemaining()) {
                                    inputBuffer.position(inputBuffer.limit())
                                }
                                handledByDelegate = true
                            }
                        }
                    }
                    if (handledByDelegate) {
                        onFrameRendered(deckId)
                        return
                    }
                }

                // Фоновая дека (или выключенный DSP): чистый сквозной проход без задержек
                val out = replaceOutputBuffer(remaining)
                out.put(inputBuffer)
                out.flip()
                onFrameRendered(deckId)
            }
        }
    }
}

internal enum class AudioFocusEvent {
    GAIN,
    LOSS_TRANSIENT,
    LOSS_TRANSIENT_CAN_DUCK,
    LOSS
}

internal enum class VolumeReaction {
    NONE,
    PAUSE_FOR_ZERO_VOLUME,
    RESUME_FROM_ZERO_VOLUME
}

internal data class FocusReaction(
    val pauseInternal: Boolean = false,
    val resumePlayback: Boolean = false,
    val ducked: Boolean? = null
)

/**
 * Детерминированная машина состояний для аудиофокуса и автопаузы при громкости 0.
 * Гарантирует:
 * 1) Ручная пауза / отключение наушников сбрасывают автовозобновление и освобождают фокус —
 *    после ГС или TikTok музыка НЕ включится сама.
 * 2) Автовозобновление после временной потери фокуса (ГС/звонок) происходит ТОЛЬКО если музыка
 *    действительно играла в момент прерывания.
 * 3) При снижении громкости медиа (динамик/наушники/Bluetooth) до 0 музыка ставится на паузу
 *    и автоматически продолжает играть при поднятии громкости > 0 — но только если за это время
 *    её не перебило другое приложение, ручная пауза или отключение наушников.
 */
internal class PlaybackFocusVolumePolicy {
    var hasAudioFocus: Boolean = false
        private set
    var resumeOnFocusGain: Boolean = false
        private set
    var pausedByZeroVolume: Boolean = false
        private set
    var isDucked: Boolean = false
        private set

    fun onPlayRequested() {
        pausedByZeroVolume = false
        resumeOnFocusGain = false
    }

    fun onFocusRequestResult(granted: Boolean) {
        hasAudioFocus = granted
        if (granted) {
            isDucked = false
        }
    }

    /**
     * Вызывается при ручной паузе, остановке, завершении очереди или отключении наушников.
     * Возвращает true, если нужно освободить аудиофокус в системе.
     */
    fun onManualPauseOrStop(): Boolean {
        val shouldAbandon = hasAudioFocus || resumeOnFocusGain
        resumeOnFocusGain = false
        pausedByZeroVolume = false
        isDucked = false
        hasAudioFocus = false
        return shouldAbandon
    }

    fun onAudioBecomingNoisy(): Boolean = onManualPauseOrStop()

    fun onAudioOutputRemoved() {
        pausedByZeroVolume = false
    }

    fun onFocusChange(event: AudioFocusEvent, isActivelyPlaying: Boolean): FocusReaction {
        return when (event) {
            AudioFocusEvent.GAIN -> {
                hasAudioFocus = true
                isDucked = false
                val shouldResume = resumeOnFocusGain
                resumeOnFocusGain = false
                if (shouldResume) {
                    pausedByZeroVolume = false
                }
                FocusReaction(resumePlayback = shouldResume, ducked = false)
            }
            AudioFocusEvent.LOSS_TRANSIENT -> {
                hasAudioFocus = false
                isDucked = false
                // Ключевой фикс: запоминаем возобновление ТОЛЬКО если музыка реально играла!
                resumeOnFocusGain = isActivelyPlaying
                // Другое приложение (ГС/TikTok) перехватило звук — отменяем автозапуск по громкости
                pausedByZeroVolume = false
                FocusReaction(pauseInternal = isActivelyPlaying, ducked = false)
            }
            AudioFocusEvent.LOSS_TRANSIENT_CAN_DUCK -> {
                if (isActivelyPlaying) {
                    isDucked = true
                    FocusReaction(ducked = true)
                } else {
                    FocusReaction()
                }
            }
            AudioFocusEvent.LOSS -> {
                hasAudioFocus = false
                resumeOnFocusGain = false
                pausedByZeroVolume = false
                isDucked = false
                FocusReaction(pauseInternal = isActivelyPlaying, ducked = false)
            }
        }
    }

    fun onVolumeStateChanged(
        isVolumeZero: Boolean,
        isActivelyPlaying: Boolean,
        isOtherMusicActive: Boolean,
        hasMediaItems: Boolean
    ): VolumeReaction {
        if (isVolumeZero) {
            if (isActivelyPlaying) {
                pausedByZeroVolume = true
                resumeOnFocusGain = false
                return VolumeReaction.PAUSE_FOR_ZERO_VOLUME
            }
            return VolumeReaction.NONE
        } else {
            if (pausedByZeroVolume) {
                pausedByZeroVolume = false
                if (!isActivelyPlaying && !isOtherMusicActive && hasMediaItems) {
                    return VolumeReaction.RESUME_FROM_ZERO_VOLUME
                }
            }
            return VolumeReaction.NONE
        }
    }
}

/**
 * Единый менеджер аудиофокуса и контроля нулевой громкости для обеих дек:
 * - координирует фокус между деками при бесшовной перемотке;
 * - освобождает фокус при ручной паузе (чтобы после ГС/TikTok музыка не включалась сама);
 * - ставит на паузу при снижении громкости устройства/наушников до 0 и возобновляет при подъёме > 0.
 */
private class DualDeckAudioFocusController(
    context: Context,
    private val mainHandler: Handler,
    private val isActivelyPlaying: () -> Boolean,
    private val hasMediaItems: () -> Boolean,
    private val onPauseInternal: () -> Unit,
    private val onResumePlayback: () -> Unit,
    private val onDuckVolumeChange: (ducked: Boolean) -> Unit,
    private val onNoisyPause: () -> Unit
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val policy = PlaybackFocusVolumePolicy()
    private var focusRequest: AudioFocusRequest? = null
    private var isReleased: Boolean = false
    private var lastObservedVolumeZero: Boolean = isCurrentMediaVolumeZero()

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        mainHandler.post {
            if (isReleased) return@post
            val event = when (change) {
                AudioManager.AUDIOFOCUS_GAIN -> AudioFocusEvent.GAIN
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> AudioFocusEvent.LOSS_TRANSIENT
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> AudioFocusEvent.LOSS_TRANSIENT_CAN_DUCK
                AudioManager.AUDIOFOCUS_LOSS -> AudioFocusEvent.LOSS
                else -> return@post
            }
            val reaction = policy.onFocusChange(event, isActivelyPlaying = isActivelyPlaying())
            reaction.ducked?.let { onDuckVolumeChange(it) }
            if (reaction.pauseInternal) {
                onPauseInternal()
            } else if (reaction.resumePlayback) {
                if (isCurrentMediaVolumeZero()) {
                    lastObservedVolumeZero = true
                    policy.onVolumeStateChanged(
                        isVolumeZero = true,
                        isActivelyPlaying = true,
                        isOtherMusicActive = false,
                        hasMediaItems = hasMediaItems()
                    )
                } else {
                    onResumePlayback()
                }
            }
        }
    }

    private val volumeAndNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                AudioManager.ACTION_AUDIO_BECOMING_NOISY -> {
                    mainHandler.post {
                        if (isReleased) return@post
                        if (policy.onAudioBecomingNoisy()) {
                            abandonFocusSystem()
                        }
                        onDuckVolumeChange(false)
                        onNoisyPause()
                    }
                }
                VOLUME_CHANGED_ACTION, STREAM_MUTE_CHANGED_ACTION -> {
                    val streamType = intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, AudioManager.STREAM_MUSIC)
                    if (streamType == AudioManager.STREAM_MUSIC) {
                        mainHandler.post { checkSystemVolume(forceWhenPlaying = true) }
                    }
                }
            }
        }
    }

    private val volumeSettingsObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            if (!isReleased) {
                checkSystemVolume(forceWhenPlaying = false)
            }
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            if (isReleased) return
            // После подключения наушников Android применяет их сохранённую громкость с небольшой задержкой
            mainHandler.postDelayed({
                if (!isReleased) checkSystemVolume(forceWhenPlaying = true)
            }, 180L)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            if (isReleased) return
            mainHandler.post {
                if (isReleased) return@post
                policy.onAudioOutputRemoved()
                lastObservedVolumeZero = isCurrentMediaVolumeZero()
            }
        }
    }

    init {
        runCatching {
            val filter = IntentFilter().apply {
                addAction(VOLUME_CHANGED_ACTION)
                addAction(STREAM_MUTE_CHANGED_ACTION)
                addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            }
            ContextCompat.registerReceiver(appContext, volumeAndNoisyReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        }
        runCatching {
            appContext.contentResolver.registerContentObserver(
                Settings.System.CONTENT_URI,
                true,
                volumeSettingsObserver
            )
        }
        runCatching {
            audioManager?.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
        }
    }

    fun isCurrentMediaVolumeZero(): Boolean {
        val am = audioManager ?: return false
        return runCatching {
            am.getStreamVolume(AudioManager.STREAM_MUSIC) <= 0 ||
                am.isStreamMute(AudioManager.STREAM_MUSIC)
        }.getOrDefault(false)
    }

    fun onDeviceVolumeEventFromPlayer() {
        if (!isReleased) {
            checkSystemVolume(forceWhenPlaying = true)
        }
    }

    private fun checkSystemVolume(forceWhenPlaying: Boolean) {
        val isZero = isCurrentMediaVolumeZero()
        val wasZero = lastObservedVolumeZero
        lastObservedVolumeZero = isZero

        val playingNow = isActivelyPlaying()
        if (isZero == wasZero && !(forceWhenPlaying && isZero && playingNow)) {
            return
        }

        val otherMusicActive = runCatching {
            !playingNow && (audioManager?.isMusicActive == true)
        }.getOrDefault(false)

        when (
            policy.onVolumeStateChanged(
                isVolumeZero = isZero,
                isActivelyPlaying = playingNow,
                isOtherMusicActive = otherMusicActive,
                hasMediaItems = hasMediaItems()
            )
        ) {
            VolumeReaction.PAUSE_FOR_ZERO_VOLUME -> {
                onPauseInternal()
            }
            VolumeReaction.RESUME_FROM_ZERO_VOLUME -> {
                if (requestFocusInternal()) {
                    onResumePlayback()
                }
            }
            VolumeReaction.NONE -> {}
        }
    }

    fun requestFocusForUserPlay(): Boolean {
        policy.onPlayRequested()
        lastObservedVolumeZero = isCurrentMediaVolumeZero()
        return requestFocusInternal()
    }

    @Suppress("DEPRECATION")
    private fun requestFocusInternal(): Boolean {
        if (policy.hasAudioFocus) return true
        val am = audioManager ?: return true
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AndroidAudioAttributes.Builder()
                        .setUsage(AndroidAudioAttributes.USAGE_MEDIA)
                        .setContentType(AndroidAudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener(focusChangeListener, mainHandler)
                .build()
                .also { focusRequest = it }
            am.requestAudioFocus(req)
        } else {
            am.requestAudioFocus(
                focusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
        val granted = (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        policy.onFocusRequestResult(granted)
        if (granted) onDuckVolumeChange(false)
        return granted
    }

    fun onManualPauseOrStop() {
        val shouldAbandon = policy.onManualPauseOrStop()
        onDuckVolumeChange(false)
        if (shouldAbandon) {
            abandonFocusSystem()
        }
    }

    fun onBecomingNoisyDetected() {
        val shouldAbandon = policy.onAudioBecomingNoisy()
        onDuckVolumeChange(false)
        if (shouldAbandon) {
            abandonFocusSystem()
        }
    }

    @Suppress("DEPRECATION")
    private fun abandonFocusSystem() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                am.abandonAudioFocus(focusChangeListener)
            }
        }
    }

    fun release() {
        if (isReleased) return
        isReleased = true
        policy.onManualPauseOrStop()
        abandonFocusSystem()
        runCatching { appContext.unregisterReceiver(volumeAndNoisyReceiver) }
        runCatching { appContext.contentResolver.unregisterContentObserver(volumeSettingsObserver) }
        runCatching { audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback) }
    }

    companion object {
        private const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        private const val STREAM_MUTE_CHANGED_ACTION = "android.media.STREAM_MUTE_CHANGED_ACTION"
        private const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
    }
}

/**
 * Двухдековая обёртка над ExoPlayer для бесшовной перемотки:
 * во время seek текущая дека продолжает играть без обрыва, пока вторая дека
 * открывает и предбуферизует новое место; как только буфер готов — выполняется
 * мгновенный кроссфейд (~24 мс) и смена активной деки.
 */
@OptIn(UnstableApi::class)
private class SeamlessDualDeckPlayer private constructor(
    private val deckA: ExoPlayer,
    private val deckB: ExoPlayer,
    private val dspArbitrator: DualDeckDspArbitrator,
    context: Context
) : ForwardingPlayer(deckA) {

    companion object {
        private const val DECK_A = 0
        private const val DECK_B = 1
        private const val SEEK_TIMEOUT_MS = 1_600L
        private const val DSP_WARMUP_BEFORE_FADE_MS = 22L
        private const val CROSSFADE_STEP_MS = 8L
        private const val CROSSFADE_STEPS = 3

        fun create(context: Context, audioAttributes: AudioAttributes): SeamlessDualDeckPlayer {
            val dspArbitrator = DualDeckDspArbitrator(DspEngineConnector.processor)
            var frameCallback: ((Int) -> Unit)? = null

            fun buildDeck(deckId: Int): ExoPlayer {
                val renderersFactory = object : DefaultRenderersFactory(context) {
                    override fun buildAudioSink(
                        ctx: Context,
                        enableFloatOutput: Boolean,
                        enableAudioOutputPlaybackParams: Boolean
                    ): AudioSink {
                        if (HiFiAudioEngine.systemOutput) {
                            return DefaultAudioSink.Builder(ctx)
                                .setEnableFloatOutput(false)
                                .setEnableAudioOutputPlaybackParameters(false)
                                .build()
                        }
                        return DefaultAudioSink.Builder(ctx)
                            .setEnableFloatOutput(false)
                            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                            .setAudioTrackProvider(HiFiAudioEngine.directAudioTrackProvider)
                            .setAudioProcessors(arrayOf(dspArbitrator.createProxy(deckId) { id ->
                                frameCallback?.invoke(id)
                            }))
                            .build()
                    }
                }.setEnableAudioFloatOutput(false)
                    .setEnableDecoderFallback(true)
                if (HiFiAudioEngine.mediaTek || HiFiAudioEngine.systemOutput) {
                    renderersFactory.setMediaCodecSelector { mime, secure, tunneled ->
                        val codecs = MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneled)
                        codecs.sortedByDescending {
                            PlaybackCompatibility.preferPlatformCodec(mime, secure, tunneled, it.name)
                        }
                    }
                }

                val localLoadControl = DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        /* minBufferMs = */ 2_500,
                        /* maxBufferMs = */ 15_000,
                        /* bufferForPlaybackMs = */ 60,
                        /* bufferForPlaybackAfterRebufferMs = */ 120
                    )
                    .setBackBuffer(
                        /* backBufferDurationMs = */ 10_000,
                        /* retainBackBufferFromKeyframe = */ true
                    )
                    .build()

                val extractorsFactory = DefaultExtractorsFactory()
                    .setConstantBitrateSeekingEnabled(true)
                    .setConstantBitrateSeekingAlwaysEnabled(true)

                val mediaSourceFactory = createHybridMediaSourceFactory(context, extractorsFactory)

                // Аудиофокусом управляет общий DualDeckAudioFocusController,
                // чтобы фоновая дека при предбуферизации не ставила активную на паузу
                return ExoPlayer.Builder(context, renderersFactory)
                    .setMediaSourceFactory(mediaSourceFactory)
                    .setLoadControl(localLoadControl)
                    .setAudioAttributes(audioAttributes, false)
                    .setHandleAudioBecomingNoisy(true)
                    .build()
                    .apply {
                        setSeekParameters(SeekParameters.CLOSEST_SYNC)
                    }
            }

            val deckA = buildDeck(DECK_A)
            val deckB = buildDeck(DECK_B)
            val dual = SeamlessDualDeckPlayer(deckA, deckB, dspArbitrator, context)
            frameCallback = { deckId -> dual.onAudioFrameFromDeck(deckId) }
            return dual
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<Player.Listener>()

    private var activeDeckId: Int = DECK_A
    private val activePlayer: ExoPlayer get() = if (activeDeckId == DECK_A) deckA else deckB
    private val standbyPlayer: ExoPlayer get() = if (activeDeckId == DECK_A) deckB else deckA
    private val standbyDeckId: Int get() = if (activeDeckId == DECK_A) DECK_B else DECK_A

    private var masterVolume: Float = 1f
    private var isDucked: Boolean = false
    private val effectiveVolume: Float get() = if (isDucked) masterVolume * 0.25f else masterVolume

    private var masterPlaylistVersion: Int = 0
    private var masterShuffleVersion: Int = 0
    private val deckPlaylistVersions = IntArray(2)
    private val deckShuffleVersions = IntArray(2)

    private var offloadEnabled: Boolean = false
    private var seekRequestId: Int = 0
    private var pendingSeekRequestId: Int = -1
    private var pendingSeekTargetMs: Long? = null
    private var pendingSeekMediaIndex: Int = C.INDEX_UNSET
    private var handoffScheduledForReqId: Int = -1

    @Volatile
    private var standbyFramesRenderedForReqId: Int = -1
    @Volatile
    private var standbyFrameCount: Int = 0

    private var fadingOutDeck: ExoPlayer? = null
    private var seekTimeoutRunnable: Runnable? = null
    private var handoffWarmupRunnable: Runnable? = null
    private var crossfadeRunnable: Runnable? = null

    private fun isPlayerActivelyPlaying(): Boolean {
        val p = activePlayer
        return p.playWhenReady &&
            p.playbackState != Player.STATE_IDLE &&
            p.playbackState != Player.STATE_ENDED
    }

    private fun pauseInternalWithoutAbandoningFocus() {
        cancelPendingSeamlessSeek(applyToActive = true)
        stopFadingOutDeck()
        activePlayer.pause()
    }

    private val focusController = DualDeckAudioFocusController(
        context = context,
        mainHandler = mainHandler,
        isActivelyPlaying = { isPlayerActivelyPlaying() },
        hasMediaItems = { activePlayer.mediaItemCount > 0 },
        onPauseInternal = {
            pauseInternalWithoutAbandoningFocus()
        },
        onResumePlayback = {
            if (activePlayer.mediaItemCount > 0) {
                activePlayer.volume = effectiveVolume
                activePlayer.play()
            }
        },
        onDuckVolumeChange = { ducked ->
            isDucked = ducked
            if (fadingOutDeck == null) {
                activePlayer.volume = effectiveVolume
            }
        },
        onNoisyPause = {
            pauseInternalWithoutAbandoningFocus()
        }
    )

    init {
        dspArbitrator.ownerDeckId = DECK_A
        deckA.addListener(DeckListener(DECK_A))
        deckB.addListener(DeckListener(DECK_B))
    }

    fun applyOffloadPreferences(enabled: Boolean) {
        offloadEnabled = enabled
        val offloadPrefs = TrackSelectionParameters.AudioOffloadPreferences.Builder()
            .setAudioOffloadMode(
                if (enabled) {
                    TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
                } else {
                    TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
                }
            )
            .setIsGaplessSupportRequired(!enabled)
            .build()
        val applyTo: (ExoPlayer) -> Unit = { p ->
            p.trackSelectionParameters = p.trackSelectionParameters
                .buildUpon()
                .setAudioOffloadPreferences(offloadPrefs)
                .build()
        }
        applyTo(deckA)
        applyTo(deckB)
    }

    private fun onAudioFrameFromDeck(deckId: Int) {
        val reqId = pendingSeekRequestId
        if (reqId > 0 && deckId == standbyDeckId) {
            if (standbyFramesRenderedForReqId != reqId) {
                standbyFramesRenderedForReqId = reqId
                standbyFrameCount = 1
            } else {
                standbyFrameCount++
            }
            if (standbyFrameCount == 1 && handoffScheduledForReqId != reqId) {
                mainHandler.post { checkStandbyReadyForHandoff(reqId) }
            }
        }
    }

    private fun canUseSeamlessSeek(targetMediaIndex: Int): Boolean {
        // The standard sink has no DSP callback to signal standby readiness.
        if (offloadEnabled || HiFiAudioEngine.systemOutput) return false
        val active = activePlayer
        if (active.mediaItemCount == 0) return false
        if (targetMediaIndex != active.currentMediaItemIndex) return false
        // Бесшовная предбуферизация нужна именно когда музыка играет (на паузе обрывать нечего)
        return active.playWhenReady && (active.isPlaying || active.playbackState == Player.STATE_BUFFERING)
    }

    private fun performSeek(mediaItemIndex: Int, positionMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        if (!canUseSeamlessSeek(mediaItemIndex)) {
            cancelPendingSeamlessSeek(applyToActive = false)
            stopFadingOutDeck()
            activePlayer.seekTo(mediaItemIndex, safePos)
            return
        }

        // Если прямо сейчас шёл хвост прошлого кроссфейда — мгновенно его завершаем
        stopFadingOutDeck()
        cancelPendingSeekTimers()

        val reqId = ++seekRequestId
        pendingSeekRequestId = reqId
        pendingSeekTargetMs = safePos
        pendingSeekMediaIndex = mediaItemIndex
        handoffScheduledForReqId = -1
        standbyFramesRenderedForReqId = reqId
        standbyFrameCount = 0

        val active = activePlayer
        val standby = standbyPlayer
        val sDeckId = standbyDeckId

        // Готовим фоновую деку в тишине (volume = 0), не трогая активную деку!
        standby.volume = 0f
        standby.repeatMode = active.repeatMode
        standby.playbackParameters = active.playbackParameters
        standby.trackSelectionParameters = active.trackSelectionParameters

        val needPlaylistSync = deckPlaylistVersions[sDeckId] != masterPlaylistVersion ||
                standby.mediaItemCount != active.mediaItemCount
        if (needPlaylistSync) {
            val items = List(active.mediaItemCount) { idx -> active.getMediaItemAt(idx) }
            standby.setMediaItems(items, mediaItemIndex, safePos)
            deckPlaylistVersions[sDeckId] = masterPlaylistVersion
            deckShuffleVersions[sDeckId] = -1
        } else {
            standby.seekTo(mediaItemIndex, safePos)
        }

        if (deckShuffleVersions[sDeckId] != masterShuffleVersion ||
            standby.shuffleModeEnabled != active.shuffleModeEnabled
        ) {
            standby.shuffleModeEnabled = active.shuffleModeEnabled
            if (active.shuffleModeEnabled && active.mediaItemCount > 0) {
                copyShuffleOrderFromActive(active, standby)
            }
            deckShuffleVersions[sDeckId] = masterShuffleVersion
        }

        standby.playWhenReady = true
        standby.prepare()

        // Защитный таймаут: если файл/кодек не успел прогреться за 1.6 сек, делаем обычный seek
        val timeout = Runnable {
            if (pendingSeekRequestId == reqId) {
                val target = pendingSeekTargetMs ?: safePos
                val idx = pendingSeekMediaIndex.takeIf { it != C.INDEX_UNSET } ?: activePlayer.currentMediaItemIndex
                cancelPendingSeamlessSeek(applyToActive = false)
                activePlayer.seekTo(idx, target)
            }
        }
        seekTimeoutRunnable = timeout
        mainHandler.postDelayed(timeout, SEEK_TIMEOUT_MS)

        // На случай если фоновая дека уже была готова в этом же сегменте
        checkStandbyReadyForHandoff(reqId)
    }

    private fun copyShuffleOrderFromActive(source: ExoPlayer, target: ExoPlayer) {
        val timeline = source.currentTimeline
        val count = source.mediaItemCount
        if (timeline.isEmpty || timeline.windowCount != count || count <= 0) return
        val order = IntArray(count)
        var outIdx = 0
        var winIdx = timeline.getFirstWindowIndex(true)
        while (winIdx != C.INDEX_UNSET && outIdx < count) {
            order[outIdx++] = winIdx
            winIdx = timeline.getNextWindowIndex(winIdx, Player.REPEAT_MODE_OFF, true)
        }
        if (outIdx == count) {
            target.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, 0L))
        }
    }

    private fun checkStandbyReadyForHandoff(reqId: Int) {
        if (pendingSeekRequestId != reqId || handoffScheduledForReqId == reqId) return
        val standby = standbyPlayer
        val readyToPlay = standby.playbackState == Player.STATE_READY && standby.isPlaying
        if (!readyToPlay) return

        handoffScheduledForReqId = reqId
        seekTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        seekTimeoutRunnable = null

        // Передаём владение 64-bit DSP новой деке за ~22 мс до кроссфейда:
        // старая дека доигрывает уже обработанный хвост из буфера AudioTrack,
        // а новая успевает наполнить AudioTrack сигналом с EQ до появления звука!
        dspArbitrator.ownerDeckId = standbyDeckId

        val warmup = Runnable {
            if (pendingSeekRequestId == reqId) {
                executeCrossfadeSwap(reqId)
            }
        }
        handoffWarmupRunnable = warmup
        mainHandler.postDelayed(warmup, DSP_WARMUP_BEFORE_FADE_MS)
    }

    private fun executeCrossfadeSwap(reqId: Int) {
        if (pendingSeekRequestId != reqId) return

        val oldDeck = activePlayer
        val newDeck = standbyPlayer
        val oldIndex = oldDeck.currentMediaItemIndex
        val oldItem = oldDeck.currentMediaItem
        val oldPeriod = oldDeck.currentPeriodIndex
        val oldPosMs = oldDeck.currentPosition.coerceAtLeast(0L)

        // Переключаем активную деку
        activeDeckId = standbyDeckId
        pendingSeekRequestId = -1
        pendingSeekTargetMs = null
        pendingSeekMediaIndex = C.INDEX_UNSET
        handoffScheduledForReqId = -1
        handoffWarmupRunnable = null

        val newIndex = newDeck.currentMediaItemIndex
        val newItem = newDeck.currentMediaItem
        val newPeriod = newDeck.currentPeriodIndex
        val newPosMs = newDeck.currentPosition.coerceAtLeast(0L)

        // Запускаем короткий бесшовный кроссфейд (~24 мс) без щелчков и пауз
        fadingOutDeck = oldDeck
        var step = 1
        val fadeTask = object : Runnable {
            override fun run() {
                val frac = (step.toFloat() / CROSSFADE_STEPS.toFloat()).coerceIn(0f, 1f)
                val targetVol = effectiveVolume
                oldDeck.volume = targetVol * (1f - frac)
                newDeck.volume = targetVol * frac
                if (step < CROSSFADE_STEPS) {
                    step++
                    mainHandler.postDelayed(this, CROSSFADE_STEP_MS)
                } else {
                    crossfadeRunnable = null
                    stopFadingOutDeck()
                }
            }
        }
        crossfadeRunnable = fadeTask
        fadeTask.run()

        // Сообщаем MediaSession и PlayerViewModel, что переход на новую позицию завершён
        val oldPosInfo = Player.PositionInfo(
            null, oldIndex, oldItem, null, oldPeriod, oldPosMs, oldPosMs, C.INDEX_UNSET, C.INDEX_UNSET
        )
        val newPosInfo = Player.PositionInfo(
            null, newIndex, newItem, null, newPeriod, newPosMs, newPosMs, C.INDEX_UNSET, C.INDEX_UNSET
        )
        val events = Player.Events(
            FlagSet.Builder()
                .add(Player.EVENT_POSITION_DISCONTINUITY)
                .apply {
                    if (oldIndex != newIndex) add(Player.EVENT_MEDIA_ITEM_TRANSITION)
                }
                .build()
        )
        for (l in listeners) {
            l.onPositionDiscontinuity(oldPosInfo, newPosInfo, Player.DISCONTINUITY_REASON_SEEK)
            if (oldIndex != newIndex) {
                l.onMediaItemTransition(newItem, Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
            }
            l.onEvents(this, events)
        }
    }

    private fun cancelPendingSeekTimers() {
        seekTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        seekTimeoutRunnable = null
        handoffWarmupRunnable?.let { mainHandler.removeCallbacks(it) }
        handoffWarmupRunnable = null
    }

    private fun cancelPendingSeamlessSeek(applyToActive: Boolean) {
        val target = pendingSeekTargetMs
        val targetIdx = pendingSeekMediaIndex
        cancelPendingSeekTimers()
        if (pendingSeekRequestId != -1) {
            pendingSeekRequestId = -1
            pendingSeekTargetMs = null
            pendingSeekMediaIndex = C.INDEX_UNSET
            handoffScheduledForReqId = -1
            dspArbitrator.ownerDeckId = activeDeckId
            runCatching {
                standbyPlayer.volume = 0f
                standbyPlayer.playWhenReady = false
                standbyPlayer.pause()
                standbyPlayer.stop()
            }
            if (applyToActive && target != null) {
                if (targetIdx != C.INDEX_UNSET && targetIdx in 0 until activePlayer.mediaItemCount) {
                    activePlayer.seekTo(targetIdx, target)
                } else {
                    activePlayer.seekTo(target)
                }
            }
        }
    }

    private fun stopFadingOutDeck() {
        crossfadeRunnable?.let { mainHandler.removeCallbacks(it) }
        crossfadeRunnable = null
        fadingOutDeck?.let { old ->
            runCatching {
                old.volume = 0f
                old.playWhenReady = false
                old.pause()
                old.stop()
            }
        }
        fadingOutDeck = null
        activePlayer.volume = effectiveVolume
    }

    private fun markPlaylistMutated() {
        cancelPendingSeamlessSeek(applyToActive = false)
        stopFadingOutDeck()
        masterPlaylistVersion++
        deckPlaylistVersions[activeDeckId] = masterPlaylistVersion
    }

    private inner class DeckListener(private val deckId: Int) : Player.Listener {
        private val isActive: Boolean get() = deckId == activeDeckId

        override fun onEvents(player: Player, events: Player.Events) {
            if (isActive) listeners.forEach { it.onEvents(this@SeamlessDualDeckPlayer, events) }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (isActive) listeners.forEach { it.onTimelineChanged(timeline, reason) }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (isActive) {
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    cancelPendingSeamlessSeek(applyToActive = false)
                }
                listeners.forEach { it.onMediaItemTransition(mediaItem, reason) }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            if (isActive) listeners.forEach { it.onTracksChanged(tracks) }
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            if (isActive) listeners.forEach { it.onMediaMetadataChanged(mediaMetadata) }
        }

        override fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) {
            if (isActive) listeners.forEach { it.onPlaylistMetadataChanged(mediaMetadata) }
        }

        override fun onIsLoadingChanged(isLoading: Boolean) {
            if (isActive) listeners.forEach { it.onIsLoadingChanged(isLoading) }
        }

        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
            if (isActive) listeners.forEach { it.onAvailableCommandsChanged(availableCommands) }
        }

        override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) {
            if (isActive) listeners.forEach { it.onTrackSelectionParametersChanged(parameters) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (isActive) {
                listeners.forEach { it.onPlaybackStateChanged(playbackState) }
            } else {
                val reqId = pendingSeekRequestId
                if (reqId > 0) {
                    if (playbackState == Player.STATE_READY) {
                        checkStandbyReadyForHandoff(reqId)
                    } else if (playbackState == Player.STATE_ENDED) {
                        // Пользователь ткнул в самый конец трека — откатываемся на обычный seek
                        cancelPendingSeamlessSeek(applyToActive = true)
                    }
                }
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (isActive) {
                if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) {
                    focusController.onBecomingNoisyDetected()
                }
                listeners.forEach { it.onPlayWhenReadyChanged(playWhenReady, reason) }
            }
        }

        override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
            if (isActive) listeners.forEach { it.onPlaybackSuppressionReasonChanged(playbackSuppressionReason) }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isActive) {
                listeners.forEach { it.onIsPlayingChanged(isPlaying) }
            } else if (isPlaying) {
                val reqId = pendingSeekRequestId
                if (reqId > 0) checkStandbyReadyForHandoff(reqId)
            }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            if (isActive) listeners.forEach { it.onRepeatModeChanged(repeatMode) }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (isActive) listeners.forEach { it.onShuffleModeEnabledChanged(shuffleModeEnabled) }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (isActive) {
                listeners.forEach { it.onPlayerError(error) }
            } else if (pendingSeekRequestId > 0) {
                // Ошибка предбуферизации фоновой деки — тихо откатываемся на обычный seek
                cancelPendingSeamlessSeek(applyToActive = true)
            }
        }

        override fun onPlayerErrorChanged(error: PlaybackException?) {
            if (isActive) listeners.forEach { it.onPlayerErrorChanged(error) }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (isActive) listeners.forEach { it.onPositionDiscontinuity(oldPosition, newPosition, reason) }
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            if (isActive) listeners.forEach { it.onPlaybackParametersChanged(playbackParameters) }
        }

        override fun onSeekBackIncrementChanged(seekBackIncrementMs: Long) {
            if (isActive) listeners.forEach { it.onSeekBackIncrementChanged(seekBackIncrementMs) }
        }

        override fun onSeekForwardIncrementChanged(seekForwardIncrementMs: Long) {
            if (isActive) listeners.forEach { it.onSeekForwardIncrementChanged(seekForwardIncrementMs) }
        }

        override fun onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs: Long) {
            if (isActive) listeners.forEach { it.onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs) }
        }

        override fun onAudioAttributesChanged(audioAttributes: AudioAttributes) {
            if (isActive) listeners.forEach { it.onAudioAttributesChanged(audioAttributes) }
        }

        override fun onVolumeChanged(volume: Float) {
            if (isActive && fadingOutDeck == null) listeners.forEach { it.onVolumeChanged(volume) }
        }

        override fun onDeviceInfoChanged(deviceInfo: DeviceInfo) {
            if (isActive) listeners.forEach { it.onDeviceInfoChanged(deviceInfo) }
        }

        override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) {
            if (isActive) {
                focusController.onDeviceVolumeEventFromPlayer()
                listeners.forEach { it.onDeviceVolumeChanged(volume, muted) }
            }
        }
    }

    // ==================== Делегирование всех методов Player в текущую activePlayer ====================

    override fun getApplicationLooper(): Looper = activePlayer.applicationLooper

    override fun addListener(listener: Player.Listener) {
        listeners.add(listener)
    }

    override fun removeListener(listener: Player.Listener) {
        listeners.remove(listener)
    }

    override fun setMediaItems(mediaItems: MutableList<MediaItem>) {
        markPlaylistMutated()
        activePlayer.setMediaItems(mediaItems)
    }

    override fun setMediaItems(mediaItems: MutableList<MediaItem>, resetPosition: Boolean) {
        markPlaylistMutated()
        activePlayer.setMediaItems(mediaItems, resetPosition)
    }

    override fun setMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long) {
        markPlaylistMutated()
        activePlayer.setMediaItems(mediaItems, startIndex, startPositionMs)
    }

    override fun setMediaItem(mediaItem: MediaItem) {
        markPlaylistMutated()
        activePlayer.setMediaItem(mediaItem)
    }

    override fun setMediaItem(mediaItem: MediaItem, startPositionMs: Long) {
        markPlaylistMutated()
        activePlayer.setMediaItem(mediaItem, startPositionMs)
    }

    override fun setMediaItem(mediaItem: MediaItem, resetPosition: Boolean) {
        markPlaylistMutated()
        activePlayer.setMediaItem(mediaItem, resetPosition)
    }

    override fun addMediaItem(mediaItem: MediaItem) {
        markPlaylistMutated()
        activePlayer.addMediaItem(mediaItem)
    }

    override fun addMediaItem(index: Int, mediaItem: MediaItem) {
        markPlaylistMutated()
        activePlayer.addMediaItem(index, mediaItem)
    }

    override fun addMediaItems(mediaItems: MutableList<MediaItem>) {
        markPlaylistMutated()
        activePlayer.addMediaItems(mediaItems)
    }

    override fun addMediaItems(index: Int, mediaItems: MutableList<MediaItem>) {
        markPlaylistMutated()
        activePlayer.addMediaItems(index, mediaItems)
    }

    override fun moveMediaItem(currentIndex: Int, newIndex: Int) {
        markPlaylistMutated()
        activePlayer.moveMediaItem(currentIndex, newIndex)
    }

    override fun moveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int) {
        markPlaylistMutated()
        activePlayer.moveMediaItems(fromIndex, toIndex, newIndex)
    }

    override fun replaceMediaItem(index: Int, mediaItem: MediaItem) {
        markPlaylistMutated()
        activePlayer.replaceMediaItem(index, mediaItem)
    }

    override fun replaceMediaItems(fromIndex: Int, toIndex: Int, mediaItems: MutableList<MediaItem>) {
        markPlaylistMutated()
        activePlayer.replaceMediaItems(fromIndex, toIndex, mediaItems)
    }

    override fun removeMediaItem(index: Int) {
        markPlaylistMutated()
        activePlayer.removeMediaItem(index)
    }

    override fun removeMediaItems(fromIndex: Int, toIndex: Int) {
        markPlaylistMutated()
        activePlayer.removeMediaItems(fromIndex, toIndex)
    }

    override fun clearMediaItems() {
        markPlaylistMutated()
        activePlayer.clearMediaItems()
    }

    override fun isCommandAvailable(command: Int): Boolean = activePlayer.isCommandAvailable(command)
    override fun canAdvertiseSession(): Boolean = activePlayer.canAdvertiseSession()
    override fun getAvailableCommands(): Player.Commands = activePlayer.availableCommands

    override fun prepare() = activePlayer.prepare()
    override fun getPlaybackState(): Int = activePlayer.playbackState
    override fun getPlaybackSuppressionReason(): Int = activePlayer.playbackSuppressionReason
    override fun isPlaying(): Boolean = activePlayer.isPlaying
    override fun getPlayerError(): PlaybackException? = activePlayer.playerError

    override fun play() {
        if (focusController.requestFocusForUserPlay()) {
            activePlayer.volume = effectiveVolume
            activePlayer.play()
        }
    }

    override fun pause() {
        cancelPendingSeamlessSeek(applyToActive = true)
        stopFadingOutDeck()
        focusController.onManualPauseOrStop()
        activePlayer.pause()
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (playWhenReady) {
            if (focusController.requestFocusForUserPlay()) {
                activePlayer.volume = effectiveVolume
                activePlayer.playWhenReady = true
            }
        } else {
            cancelPendingSeamlessSeek(applyToActive = true)
            stopFadingOutDeck()
            focusController.onManualPauseOrStop()
            activePlayer.playWhenReady = false
        }
    }

    override fun getPlayWhenReady(): Boolean = activePlayer.playWhenReady

    override fun setRepeatMode(repeatMode: Int) {
        activePlayer.repeatMode = repeatMode
        standbyPlayer.repeatMode = repeatMode
    }

    override fun getRepeatMode(): Int = activePlayer.repeatMode

    override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) {
        masterShuffleVersion++
        activePlayer.shuffleModeEnabled = shuffleModeEnabled
        deckShuffleVersions[activeDeckId] = masterShuffleVersion
    }

    override fun getShuffleModeEnabled(): Boolean = activePlayer.shuffleModeEnabled
    override fun isLoading(): Boolean = activePlayer.isLoading

    override fun seekToDefaultPosition() {
        performSeek(activePlayer.currentMediaItemIndex, 0L)
    }

    override fun seekToDefaultPosition(mediaItemIndex: Int) {
        cancelPendingSeamlessSeek(applyToActive = false)
        stopFadingOutDeck()
        activePlayer.seekToDefaultPosition(mediaItemIndex)
    }

    override fun seekTo(positionMs: Long) {
        performSeek(activePlayer.currentMediaItemIndex, positionMs)
    }

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        performSeek(mediaItemIndex, positionMs)
    }

    override fun getSeekBackIncrement(): Long = activePlayer.seekBackIncrement
    override fun seekBack() {
        val base = pendingSeekTargetMs ?: activePlayer.currentPosition
        performSeek(activePlayer.currentMediaItemIndex, (base - seekBackIncrement).coerceAtLeast(0L))
    }

    override fun getSeekForwardIncrement(): Long = activePlayer.seekForwardIncrement
    override fun seekForward() {
        val base = pendingSeekTargetMs ?: activePlayer.currentPosition
        val dur = activePlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        performSeek(activePlayer.currentMediaItemIndex, (base + seekForwardIncrement).coerceAtMost(dur))
    }

    override fun hasPreviousMediaItem(): Boolean = activePlayer.hasPreviousMediaItem()
    override fun seekToPreviousMediaItem() {
        cancelPendingSeamlessSeek(applyToActive = false)
        stopFadingOutDeck()
        activePlayer.seekToPreviousMediaItem()
    }

    override fun seekToPrevious() {
        cancelPendingSeamlessSeek(applyToActive = false)
        stopFadingOutDeck()
        activePlayer.seekToPrevious()
    }

    override fun getMaxSeekToPreviousPosition(): Long = activePlayer.maxSeekToPreviousPosition

    override fun hasNextMediaItem(): Boolean = activePlayer.hasNextMediaItem()
    override fun seekToNextMediaItem() {
        cancelPendingSeamlessSeek(applyToActive = false)
        stopFadingOutDeck()
        activePlayer.seekToNextMediaItem()
    }

    override fun seekToNext() {
        cancelPendingSeamlessSeek(applyToActive = false)
        stopFadingOutDeck()
        activePlayer.seekToNext()
    }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        activePlayer.playbackParameters = playbackParameters
        standbyPlayer.playbackParameters = playbackParameters
    }

    override fun setPlaybackSpeed(speed: Float) {
        activePlayer.setPlaybackSpeed(speed)
        standbyPlayer.setPlaybackSpeed(speed)
    }

    override fun getPlaybackParameters(): PlaybackParameters = activePlayer.playbackParameters

    override fun stop() {
        cancelPendingSeamlessSeek(applyToActive = false)
        stopFadingOutDeck()
        focusController.onManualPauseOrStop()
        activePlayer.stop()
    }

    override fun release() {
        cancelPendingSeamlessSeek(applyToActive = false)
        stopFadingOutDeck()
        focusController.release()
        listeners.clear()
        runCatching { deckA.release() }
        runCatching { deckB.release() }
    }

    override fun getCurrentTracks(): Tracks = activePlayer.currentTracks
    override fun getTrackSelectionParameters(): TrackSelectionParameters = activePlayer.trackSelectionParameters
    override fun setTrackSelectionParameters(parameters: TrackSelectionParameters) {
        activePlayer.trackSelectionParameters = parameters
        standbyPlayer.trackSelectionParameters = parameters
    }

    override fun getMediaMetadata(): MediaMetadata = activePlayer.mediaMetadata
    override fun getPlaylistMetadata(): MediaMetadata = activePlayer.playlistMetadata
    override fun setPlaylistMetadata(mediaMetadata: MediaMetadata) {
        activePlayer.playlistMetadata = mediaMetadata
    }

    override fun getCurrentTimeline(): Timeline = activePlayer.currentTimeline
    override fun getCurrentPeriodIndex(): Int = activePlayer.currentPeriodIndex
    override fun getCurrentMediaItemIndex(): Int = activePlayer.currentMediaItemIndex
    override fun getNextMediaItemIndex(): Int = activePlayer.nextMediaItemIndex
    override fun getPreviousMediaItemIndex(): Int = activePlayer.previousMediaItemIndex
    override fun getCurrentMediaItem(): MediaItem? = activePlayer.currentMediaItem
    override fun getMediaItemCount(): Int = activePlayer.mediaItemCount
    override fun getMediaItemAt(index: Int): MediaItem = activePlayer.getMediaItemAt(index)

    override fun getDuration(): Long = activePlayer.duration
    override fun getCurrentPosition(): Long = pendingSeekTargetMs ?: activePlayer.currentPosition
    override fun getBufferedPosition(): Long = activePlayer.bufferedPosition
    override fun getBufferedPercentage(): Int = activePlayer.bufferedPercentage
    override fun getTotalBufferedDuration(): Long = activePlayer.totalBufferedDuration

    override fun isCurrentMediaItemDynamic(): Boolean = activePlayer.isCurrentMediaItemDynamic
    override fun isCurrentMediaItemLive(): Boolean = activePlayer.isCurrentMediaItemLive
    override fun getCurrentLiveOffset(): Long = activePlayer.currentLiveOffset
    override fun isCurrentMediaItemSeekable(): Boolean = activePlayer.isCurrentMediaItemSeekable

    override fun isPlayingAd(): Boolean = activePlayer.isPlayingAd
    override fun getCurrentAdGroupIndex(): Int = activePlayer.currentAdGroupIndex
    override fun getCurrentAdIndexInAdGroup(): Int = activePlayer.currentAdIndexInAdGroup

    override fun getContentDuration(): Long = activePlayer.contentDuration
    override fun getContentPosition(): Long = pendingSeekTargetMs ?: activePlayer.contentPosition
    override fun getContentBufferedPosition(): Long = activePlayer.contentBufferedPosition

    override fun getAudioAttributes(): AudioAttributes = activePlayer.audioAttributes
    override fun setAudioAttributes(audioAttributes: AudioAttributes, handleAudioFocus: Boolean) {
        deckA.setAudioAttributes(audioAttributes, false)
        deckB.setAudioAttributes(audioAttributes, false)
    }

    override fun setVolume(volume: Float) {
        masterVolume = volume.coerceIn(0f, 1f)
        if (fadingOutDeck == null) {
            activePlayer.volume = effectiveVolume
        }
    }

    override fun getVolume(): Float = masterVolume
    override fun getDeviceInfo(): DeviceInfo = activePlayer.deviceInfo
    override fun getDeviceVolume(): Int = activePlayer.deviceVolume
    override fun isDeviceMuted(): Boolean = activePlayer.isDeviceMuted
}

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private val closeCommand by lazy { buildCloseCommand() }
    private val closeButton: CommandButton by lazy { buildCloseButton(closeCommand) }

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        // При паузе сразу снимаем foreground-статус (без 10-минутного таймаута Media3),
        // чтобы уведомление свободно убиралось свайпом, и не держим уведомление для пустого/остановленного плеера.
        setForegroundServiceTimeoutMs(0L)
        setShowNotificationForIdlePlayer(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_NEVER)
        EqualizerManager.ensureInitialized(this)
        HiFiAudioEngine.ensureInitialized(this)
        YandexMusicManager.ensureInitialized(this)
        SoundCloudManager.ensureInitialized(this)
        YouTubeMusicManager.ensureInitialized(this)
        MessengerNotificationManager.ensureInitialized(this)
        MessengerViewModel.ensureStarted(this)

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        val player = SeamlessDualDeckPlayer.create(this, audioAttributes)

        fun syncOffloadMode() {
            val offloadRequested = !HiFiAudioEngine.systemOutput &&
                HiFiAudioEngine.state.value.driverMode == HiFiDriverMode.HARDWARE_OFFLOAD
            player.applyOffloadPreferences(offloadRequested)
        }
        syncOffloadMode()
        HiFiAudioEngine.onDriverReconfigureRequested = {
            Handler(Looper.getMainLooper()).post {
                if (activeInstance === this) {
                    runCatching { syncOffloadMode() }
                }
            }
        }

        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                android.util.Log.w("BakaAudio", "Playback error=${error.errorCodeName} system=${HiFiAudioEngine.systemOutput}")
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    val am = getSystemService(AudioManager::class.java)
                    android.util.Log.i("BakaAudio", "system=${HiFiAudioEngine.systemOutput} mtk=${HiFiAudioEngine.mediaTek} " +
                        "playerVolume=${player.volume} mediaVolume=${runCatching { am?.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrNull()}")
                }
                PlayerWidgetUpdater.syncFromPlayer(this@PlaybackService, player)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                PlayerWidgetUpdater.syncFromPlayer(this@PlaybackService, player)
            }

            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                PlayerWidgetUpdater.syncFromPlayer(this@PlaybackService, player)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                PlayerWidgetUpdater.syncFromPlayer(this@PlaybackService, player)
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                PlayerWidgetUpdater.syncFromPlayer(this@PlaybackService, player)
            }
        })

        val openAppPi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val sessionCallback = PlaybackSessionCallback(
            closeCommand = closeCommand,
            closeButton = closeButton,
            onCloseRequested = ::dismissAndStopPlayback
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(openAppPi)
            .setCallback(sessionCallback)
            .setMediaButtonPreferences(listOf(closeButton))
            .build()
        PlayerWidgetUpdater.syncFromPlayer(this, player, immediate = true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.getBooleanExtra(MediaNotification.NOTIFICATION_DISMISSED_EVENT_KEY, false) == true) {
            dismissAndStopPlayback()
            return START_NOT_STICKY
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    private fun dismissAndStopPlayback() {
        val player = mediaSession?.player
        if (player != null) {
            runCatching { player.pause() }
            runCatching { player.stop() }
            runCatching { player.clearMediaItems() }
            PlayerWidgetUpdater.syncFromPlayer(this, player, immediate = true)
        }
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        runCatching {
            NotificationManagerCompat.from(this)
                .cancel(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID)
        }
        pauseAllPlayersAndStopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            dismissAndStopPlayback()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
            HiFiAudioEngine.onDriverReconfigureRequested = null
        }
        mediaSession?.run { player.release(); release(); mediaSession = null }
        super.onDestroy()
    }

    // В Media3 1.11.1 super.onConnect() возвращает заглушку CALLBACK_NOT_IMPLEMENTED с Player.Commands.EMPTY,
    // поэтому переопределяем только onConnectAsync поверх AcceptedResultBuilder(session, controller).
    internal class PlaybackSessionCallback(
        private val closeCommand: SessionCommand,
        private val closeButton: CommandButton,
        private val onCloseRequested: () -> Unit
    ) : MediaSession.Callback {
        override fun onConnectAsync(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.ConnectionResult> {
            return Futures.immediateFuture(
                buildConnectionResult(
                    base = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller).build(),
                    closeCommand = closeCommand,
                    closeButton = closeButton
                )
            )
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == CUSTOM_ACTION_CLOSE_PLAYER) {
                onCloseRequested()
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }
    }

    companion object {
        const val CUSTOM_ACTION_CLOSE_PLAYER = "com.myplayer.app.action.CLOSE_PLAYER"

        internal fun buildCloseCommand(extras: Bundle = Bundle()): SessionCommand =
            SessionCommand(CUSTOM_ACTION_CLOSE_PLAYER, extras)

        internal fun buildCloseButton(
            closeCommand: SessionCommand = buildCloseCommand(),
            iconResId: Int = SharedR.drawable.ic_notif_close
        ): CommandButton = CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setCustomIconResId(iconResId)
            .setDisplayName("Закрыть плеер")
            .setSessionCommand(closeCommand)
            .setExtras(Bundle())
            .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW)
            .setEnabled(true)
            .build()

        internal fun buildConnectionResult(
            base: MediaSession.ConnectionResult,
            closeCommand: SessionCommand,
            closeButton: CommandButton
        ): MediaSession.ConnectionResult {
            val sessionCommands = base.availableSessionCommands
                .buildUpon()
                .add(closeCommand)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder()
                .setAvailableSessionCommands(sessionCommands)
                .setAvailablePlayerCommands(base.availablePlayerCommands)
                .setMediaButtonPreferences(listOf(closeButton))
                .build()
        }

        @Volatile
        var activeInstance: PlaybackService? = null

        fun handleWidgetAction(context: Context, action: String) {
            val service = activeInstance
            val player = service?.mediaSession?.player
            if (service == null || player == null) {
                runCatching {
                    context.startActivity(
                        Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }
                    )
                }
                return
            }

            Handler(Looper.getMainLooper()).post {
                if (player.mediaItemCount == 0) {
                    runCatching {
                        context.startActivity(
                            Intent(context, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            }
                        )
                    }
                    return@post
                }

                when (action) {
                    ACTION_WIDGET_PLAY_PAUSE -> if (player.isPlaying) player.pause() else player.play()
                    ACTION_WIDGET_NEXT -> if (player.hasNextMediaItem()) player.seekToNextMediaItem() else player.seekTo(0, 0L)
                    ACTION_WIDGET_PREV -> {
                        if (player.currentPosition > 3000L) player.seekTo(0L)
                        else if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem()
                        else player.seekTo(player.mediaItemCount - 1, 0L)
                    }
                    ACTION_WIDGET_SHUFFLE -> player.shuffleModeEnabled = !player.shuffleModeEnabled
                    ACTION_WIDGET_REPEAT -> {
                        player.repeatMode = when (player.repeatMode) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                            else -> Player.REPEAT_MODE_OFF
                        }
                    }
                }
                PlayerWidgetUpdater.syncFromPlayer(service, player, immediate = true)
            }
        }
    }
}
